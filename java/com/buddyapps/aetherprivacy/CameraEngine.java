package com.buddyapps.aetherprivacy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.FaceDetector;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Front-camera face tracking, entirely on the device.
 *
 * Frames are read as YUV, reduced to a small grey bitmap and handed to Android's built-in
 * {@link FaceDetector}. Nothing is stored, nothing leaves the phone, and the camera is closed
 * the moment the shield stops.
 *
 * The reported darkness grows when the face shrinks (the user moved away), disappears, or
 * drifts far off the centre — smoothed with an exponential filter and a hysteresis band so the
 * screen never flickers.
 */
public final class CameraEngine {

    public interface Listener {
        /**
         * @param state   one of the STATE_* constants
         * @param status  short human readable status
         * @param faces   number of faces in the last analysed frame
         * @param size    face width as a fraction of the frame (0 when no face)
         * @param offset  normalised distance of the face from the frame centre (0..1)
         * @param darkness suggested privacy darkness, 0..1
         */
        void onCamera(int state, String status, int faces, float size, float offset,
                      float darkness);
    }

    public static final int STATE_OFF = 0;
    public static final int STATE_NO_PERMISSION = 1;
    public static final int STATE_NO_CAMERA = 2;
    public static final int STATE_STARTING = 3;
    public static final int STATE_RUNNING = 4;
    public static final int STATE_ERROR = 5;

    private static final int ANALYSIS_WIDTH = 320;
    private static final long MIN_FRAME_GAP_MS = 170L;
    private static final int MAX_FACES = 3;

    private static CameraEngine sInstance;

    public static synchronized CameraEngine get(Context c) {
        if (sInstance == null) sInstance = new CameraEngine(c.getApplicationContext());
        return sInstance;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();

    private HandlerThread thread;
    private Handler worker;
    private CameraManager manager;
    private CameraDevice device;
    private CameraCaptureSession session;
    private ImageReader reader;
    private String cameraId;
    private boolean running;
    private int state = STATE_OFF;
    private String status = "Camera off";

    private Prefs prefs;
    private boolean prefsBound;

    /* last analysed frame */
    private boolean facePresent;
    private int faceCount;
    private float faceSize;
    private float faceOffset;
    private long lastFaceAt;
    private long lastAnalysisAt;

    /* smoothing / hysteresis */
    private float darkness;
    private long lastFrameMs;

    private final SharedPreferences.OnSharedPreferenceChangeListener prefWatcher =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
                    prefs = Prefs.load(app);
                }
            };

    private CameraEngine(Context app) {
        this.app = app;
        this.prefs = Prefs.load(app);
        this.manager = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
    }

    /* ------------------------------------------------------------------ listeners */

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public boolean isRunning() {
        return running;
    }

    public int getState() {
        return state;
    }

    public String getStatus() {
        return status;
    }

    public float getDarkness() {
        return darkness;
    }

    public boolean isFacePresent() {
        return facePresent;
    }

    public int getFaceCount() {
        return faceCount;
    }

    public float getFaceSize() {
        return faceSize;
    }

    public float getFaceOffset() {
        return faceOffset;
    }

    public boolean hasPermission() {
        return app.checkSelfPermission(android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /* ------------------------------------------------------------------ lifecycle */

    public void start() {
        if (running) return;
        if (manager == null) {
            publish(STATE_NO_CAMERA, "No camera service", 0, 0f, 0f, 0f);
            return;
        }
        if (!hasPermission()) {
            publish(STATE_NO_PERMISSION, "Camera permission needed", 0, 0f, 0f, 0f);
            return;
        }
        cameraId = findFrontCamera();
        if (cameraId == null) {
            publish(STATE_NO_CAMERA, "No front camera", 0, 0f, 0f, 0f);
            return;
        }

        prefs = Prefs.load(app);
        if (!prefsBound) {
            Prefs.sp(app).registerOnSharedPreferenceChangeListener(prefWatcher);
            prefsBound = true;
        }
        thread = new HandlerThread("aether-face");
        thread.start();
        worker = new Handler(thread.getLooper());
        running = true;
        darkness = 0f;
        facePresent = false;
        faceCount = 0;
        faceSize = 0f;
        faceOffset = 0f;
        lastFaceAt = 0L;
        lastAnalysisAt = 0L;
        lastFrameMs = 0L;
        publish(STATE_STARTING, "Starting camera", 0, 0f, 0f, 0f);

        try {
            open();
        } catch (Throwable t) {
            fail(t);
        }
    }

    public void stop() {
        running = false;
        closeSession();
        closeReader();
        closeDevice();
        if (thread != null) {
            thread.quitSafely();
            thread = null;
            worker = null;
        }
        if (prefsBound) {
            Prefs.sp(app).unregisterOnSharedPreferenceChangeListener(prefWatcher);
            prefsBound = false;
        }
        darkness = 0f;
        facePresent = false;
        faceCount = 0;
        publish(STATE_OFF, "Camera off", 0, 0f, 0f, 0f);
    }

    /** Records the current face size as "normal viewing distance". */
    public boolean calibrate() {
        if (!facePresent || faceSize <= 0.02f) return false;
        Prefs.setFloat(app, Prefs.K_FACE_BASE, faceSize);
        prefs = Prefs.load(app);
        return true;
    }

    public boolean hasBaseline() {
        return prefs.faceBase > 0.02f;
    }

    /* ------------------------------------------------------------------ camera plumbing */

    private String findFrontCamera() {
        try {
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) return id;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void open() throws CameraAccessException {
        CameraCharacteristics chars = manager.getCameraCharacteristics(cameraId);
        StreamConfigurationMap map =
                chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);

        Size chosen = new Size(640, 480);
        if (map != null) {
            Size[] sizes = map.getOutputSizes(android.graphics.ImageFormat.YUV_420_888);
            Size best = null;
            if (sizes != null) {
                for (Size s : sizes) {
                    int w = s.getWidth();
                    if (w < 320 || w > 1280) continue;
                    float aspect = w / (float) s.getHeight();
                    if (aspect < 1.2f || aspect > 1.85f) continue;
                    if (best == null || Math.abs(w - 640) < Math.abs(best.getWidth() - 640)) {
                        best = s;
                    }
                }
            }
            if (best != null) chosen = best;
        }

        reader = ImageReader.newInstance(chosen.getWidth(), chosen.getHeight(),
                android.graphics.ImageFormat.YUV_420_888, 2);
        reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader r) {
                Image img = null;
                try {
                    img = r.acquireLatestImage();
                    if (img == null) return;
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastAnalysisAt < MIN_FRAME_GAP_MS) return;
                    lastAnalysisAt = now;
                    analyse(img);
                } catch (Throwable ignored) {
                } finally {
                    if (img != null) {
                        try {
                            img.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }, worker);

        manager.openCamera(cameraId, new CameraDevice.StateCallback() {
            @Override
            public void onOpened(CameraDevice camera) {
                device = camera;
                createSession();
            }

            @Override
            public void onDisconnected(CameraDevice camera) {
                camera.close();
                device = null;
                publish(STATE_ERROR, "Camera disconnected", 0, 0f, 0f, 0f);
            }

            @Override
            public void onError(CameraDevice camera, int error) {
                camera.close();
                device = null;
                publish(STATE_ERROR, "Camera error " + error, 0, 0f, 0f, 0f);
            }
        }, worker);
    }

    private void createSession() {
        try {
            if (device == null || reader == null) return;
            Surface surface = reader.getSurface();
            final List<Surface> targets = new ArrayList<>();
            targets.add(surface);
            device.createCaptureSession(targets, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession s) {
                    session = s;
                    try {
                        CaptureRequest.Builder b = device.createCaptureRequest(
                                CameraDevice.TEMPLATE_PREVIEW);
                        b.addTarget(reader.getSurface());
                        b.set(CaptureRequest.CONTROL_AE_MODE,
                                CaptureRequest.CONTROL_AE_MODE_ON);
                        b.set(CaptureRequest.CONTROL_AF_MODE,
                                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        s.setRepeatingRequest(b.build(), null, worker);
                        publish(STATE_RUNNING, "Looking for a face", 0, 0f, 0f, 0f);
                    } catch (Throwable t) {
                        fail(t);
                    }
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession s) {
                    publish(STATE_ERROR, "Camera could not be configured", 0, 0f, 0f, 0f);
                }
            }, worker);
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void closeSession() {
        try {
            if (session != null) session.close();
        } catch (Throwable ignored) {
        }
        session = null;
    }

    private void closeReader() {
        try {
            if (reader != null) reader.close();
        } catch (Throwable ignored) {
        }
        reader = null;
    }

    private void closeDevice() {
        try {
            if (device != null) device.close();
        } catch (Throwable ignored) {
        }
        device = null;
    }

    private void fail(Throwable t) {
        String msg = t.getClass().getSimpleName()
                + (t.getMessage() == null ? "" : ": " + t.getMessage());
        closeSession();
        closeReader();
        closeDevice();
        running = false;
        publish(STATE_ERROR, "Camera unavailable (" + msg + ")", 0, 0f, 0f, 0f);
    }

    /* ------------------------------------------------------------------ analysis */

    private void analyse(Image image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int step = Math.max(1, w / ANALYSIS_WIDTH);
        int aw = w / step;
        int ah = h / step;
        if (aw < 32 || ah < 32) return;
        if ((aw & 1) == 1) aw--;   // FaceDetector wants even widths
        if ((ah & 1) == 1) ah--;

        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer y = plane.getBuffer();
        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();

        int[] pixels = new int[aw * ah];
        for (int row = 0; row < ah; row++) {
            int srcRow = row * step * rowStride;
            int base = row * aw;
            for (int col = 0; col < aw; col++) {
                int idx = srcRow + col * step * pixelStride;
                int g = 0;
                if (idx >= 0 && idx < y.limit()) g = y.get(idx) & 0xFF;
                pixels[base + col] = 0xFF000000 | (g << 16) | (g << 8) | g;
            }
        }

        Bitmap bitmap = Bitmap.createBitmap(pixels, aw, ah, Bitmap.Config.RGB_565);
        FaceDetector detector = new FaceDetector(aw, ah, MAX_FACES);
        FaceDetector.Face[] faces = new FaceDetector.Face[MAX_FACES];
        int found;
        try {
            found = detector.findFaces(bitmap, faces);
        } catch (Throwable t) {
            found = 0;
        }
        bitmap.recycle();

        long now = SystemClock.elapsedRealtime();
        int count = Math.max(0, Math.min(found, MAX_FACES));
        float bestSize = 0f;
        float bestX = 0.5f;
        float bestY = 0.5f;

        for (int i = 0; i < count; i++) {
            FaceDetector.Face f = faces[i];
            if (f == null) continue;
            if (f.confidence() < FaceDetector.Face.CONFIDENCE_THRESHOLD) continue;
            android.graphics.PointF mid = new android.graphics.PointF();
            f.getMidPoint(mid);
            float eyes = f.eyesDistance();
            float size = (eyes * 2.2f) / aw;          // approximate face width fraction
            if (size > bestSize) {
                bestSize = size;
                bestX = mid.x / aw;
                bestY = mid.y / ah;
            }
        }

        boolean present = bestSize > 0.02f;
        if (present) lastFaceAt = now;

        float dx = (bestX - 0.5f) * 2f;
        float dy = (bestY - 0.5f) * 2f;
        float offset = (float) Math.min(1.0, Math.sqrt(dx * dx + dy * dy));

        facePresent = present;
        faceCount = present ? Math.max(1, count) : 0;
        faceSize = bestSize;
        faceOffset = offset;

        if (present && !hasBaseline() && bestSize > 0.05f) {
            // First good look at the user becomes "normal viewing distance".
            Prefs.setFloat(app, Prefs.K_FACE_BASE, bestSize);
            prefs = Prefs.load(app);
        }

        float target = targetDarkness(present, count, bestSize, offset, now);
        float speed = prefs.faceSpeed / 100f;                  // 0..1
        float tau = 0.28f - 0.20f * speed;                     // 80..280 ms
        long dtMs = lastFrameMs == 0L ? MIN_FRAME_GAP_MS
                : Math.min(500L, now - lastFrameMs);
        lastFrameMs = now;
        float k = (float) (1.0 - Math.exp(-(dtMs / 1000f) / tau));
        darkness += (target - darkness) * k;

        String label;
        if (!present) label = "No face in view";
        else if (count > 1) label = count + " faces — conservative";
        else if (offset > 0.55f) label = "Face off to the side";
        else if (hasBaseline() && bestSize < prefs.faceBase * 0.75f) label = "Face moved away";
        else label = "Face locked";

        publish(STATE_RUNNING, label, faceCount, faceSize, faceOffset, darkness);
    }

    private float targetDarkness(boolean present, int count, float size, float offset, long now) {
        int sens = prefs.faceSens;                       // 50..150
        float gain = sens / 100f;
        float min = prefs.faceMin / 100f;
        float max = prefs.faceMax / 100f;
        if (max < min) max = min;

        float base = hasBaseline() ? prefs.faceBase : 0.30f;
        float away = 0f;
        if (!present) {
            long gone = lastFaceAt == 0L ? 600L : now - lastFaceAt;
            away = clamp01((gone - 900f) / 1400f);       // grace period, then full
        } else {
            float shrink = clamp01((base - size) / Math.max(0.06f, base * 0.55f));
            float off = clamp01((offset - 0.28f) / 0.5f);
            away = Math.max(shrink, off * 0.75f);
            if (count > 1) away = Math.max(away, 0.85f);
        }

        float value = clamp01(away * gain);
        value = min + value * Math.max(0f, max - min);

        // hysteresis: ignore tiny moves, never jump backwards abruptly
        if (Math.abs(value - darkness) < 0.012f) return darkness;
        return value;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /* ------------------------------------------------------------------ dispatch */

    private void publish(final int newState, final String newStatus, final int faces,
                         final float size, final float offset, final float level) {
        state = newState;
        status = newStatus;
        main.post(new Runnable() {
            @Override
            public void run() {
                List<Listener> copy;
                synchronized (listeners) {
                    copy = new ArrayList<>(listeners);
                }
                for (int i = 0; i < copy.size(); i++) {
                    copy.get(i).onCamera(newState, newStatus, faces, size, offset, level);
                }
            }
        });
    }
}
