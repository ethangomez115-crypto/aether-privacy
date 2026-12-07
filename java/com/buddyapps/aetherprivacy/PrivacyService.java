package com.buddyapps.aetherprivacy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/**
 * Foreground service that owns the SYSTEM_ALERT_WINDOW privacy shield.
 *
 * The overlay is a plain, fully transparent black view: NOT_FOCUSABLE (keyboard untouched)
 * and NOT_TOUCHABLE (every touch falls through to the app underneath). Only its alpha
 * changes, which never triggers a relayout.
 */
public class PrivacyService extends Service implements TiltEngine.Listener, CameraEngine.Listener {

    public static final String ACTION_START = "com.buddyapps.aetherprivacy.action.START";
    public static final String ACTION_STOP = "com.buddyapps.aetherprivacy.action.STOP";
    public static final String ACTION_CALIBRATE = "com.buddyapps.aetherprivacy.action.CALIBRATE";
    public static final String ACTION_HIDE = "com.buddyapps.aetherprivacy.action.HIDE";
    public static final String ACTION_SHOW = "com.buddyapps.aetherprivacy.action.SHOW";
    public static final String ACTION_PREVIEW = "com.buddyapps.aetherprivacy.action.PREVIEW";
    public static final String ACTION_REFRESH = "com.buddyapps.aetherprivacy.action.REFRESH";

    private static final String CHANNEL_ID = "aether_shield";
    private static final int NOTIF_ID = 41;

    private static volatile boolean sRunning;
    private static volatile PrivacyService sInstance;
    private static final java.util.LinkedHashSet<Object> sUiTokens = new java.util.LinkedHashSet<>();
    private static final long PREVIEW_MS = 2600L;

    public static boolean isRunning() {
        return sRunning;
    }

    /** Hides the shield while one of our own activities is on screen. Token based: no drift. */
    public static void uiVisible(Object token, boolean visible) {
        synchronized (sUiTokens) {
            if (visible) sUiTokens.add(token);
            else sUiTokens.remove(token);
        }
        PrivacyService svc = sInstance;
        if (svc != null) svc.applyHidden(!sUiTokens.isEmpty());
    }

    private void applyHidden(boolean hide) {
        hidden = hide;
        updateAlpha(engine == null ? 0f : engine.getDarkness());
    }

    /** The window is always attached; only its alpha changes, so nothing can get stuck hidden. */
    private void updateAlpha(float darkness) {
        if (overlay == null) return;
        float target = (hidden || !screenOn) ? 0f : Math.max(0f, Math.min(1f, darkness));
        if (previewUntil > SystemClock.elapsedRealtime()) target = 0.55f;
        if (Math.abs(overlay.getAlpha() - target) >= 0.004f) overlay.setAlpha(target);
    }

    private WindowManager wm;
    private View overlay;
    private TiltEngine engine;
    private CameraEngine camera;
    private float cameraDark;
    private Prefs prefs;
    private boolean added;
    private boolean shieldOn;
    private boolean engineHeld;
    private boolean screenOn = true;
    private boolean hidden;
    private boolean previewOnly;
    private long previewUntil;
    private final android.os.Handler ui =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private BroadcastReceiver screenReceiver;

    @Override
    public void onCreate() {
        super.onCreate();
        sRunning = true;
        sInstance = this;
        prefs = Prefs.load(this);
        engine = TiltEngine.get(this);
        engine.addListener(this);
        camera = CameraEngine.get(this);
        camera.addListener(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        createChannel();
        registerScreenReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null || intent.getAction() == null ? ACTION_START : intent.getAction();

        if (ACTION_STOP.equals(action)) {
            stopShield();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_CALIBRATE.equals(action)) {
            engine.calibrate(0);
            return START_STICKY;
        }
        if (ACTION_HIDE.equals(action)) {
            applyHidden(true);
            return START_STICKY;
        }
        if (ACTION_SHOW.equals(action)) {
            applyHidden(false);
            return START_STICKY;
        }
        if (ACTION_REFRESH.equals(action)) {
            prefs = Prefs.load(this);
            startForegroundCompat();
            if (shieldOn && camera != null) {
                if (prefs.source == 1) camera.start();
                else camera.stop();
            }
            return START_STICKY;
        }
        if (ACTION_PREVIEW.equals(action)) {
            // Proof that the layer really draws: 55 % for a moment, then back to normal.
            startForegroundCompat();
            prefs = Prefs.load(this);
            if (!Settings.canDrawOverlays(this)) {
                toast("Display over other apps is not allowed yet");
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                return START_NOT_STICKY;
            }
            boolean wasOn = shieldOn;
            enableShield();
            if (!shieldOn) return START_NOT_STICKY;
            previewOnly = !wasOn;
            previewUntil = SystemClock.elapsedRealtime() + PREVIEW_MS;
            updateAlpha(0f);
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    previewUntil = 0L;
                    if (previewOnly) {
                        previewOnly = false;
                        stopShield();
                        stopForeground(STOP_FOREGROUND_REMOVE);
                        stopSelf();
                    } else {
                        updateAlpha(engine.getDarkness());
                    }
                }
            }, PREVIEW_MS);
            return START_STICKY;
        }

        // ACTION_START (or a sticky restart with a null intent)
        startForegroundCompat();
        prefs = Prefs.load(this);
        if (!Settings.canDrawOverlays(this)) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        enableShield();
        return START_STICKY;
    }

    private void startForegroundCompat() {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            if (checkSelfPermission(android.Manifest.permission.CAMERA)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED
                    && Prefs.load(this).source == 1) {
                type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA;
            }
            startForeground(NOTIF_ID, n, type);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void enableShield() {
        if (shieldOn) return;
        hidden = !sUiTokens.isEmpty();
        try {
            overlay = new View(this);
            overlay.setBackgroundColor(0xFF000000);
            overlay.setAlpha(0f);
            overlay.setVisibility(View.VISIBLE);

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = 0;
            lp.y = 0;
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            lp.setTitle("AetherPrivacyShield");
            wm.addView(overlay, lp);
            added = true;
            shieldOn = true;
            engine.acquire();
            engineHeld = true;
            if (!engine.isCalibrated()) engine.calibrate(400);
            updateAlpha(engine.getDarkness());
            if (prefs.source == 1) camera.start();
        } catch (Exception e) {
            added = false;
            shieldOn = false;
            if (overlay != null) {
                try {
                    wm.removeView(overlay);
                } catch (Exception ignored) {
                }
                overlay = null;
            }
            toast("Shield could not be drawn: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " — " + e.getMessage()));
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    private void toast(String text) {
        try {
            android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {
        }
    }

    private void stopShield() {
        previewUntil = 0L;
        previewOnly = false;
        cameraDark = 0f;
        if (camera != null) camera.stop();
        if (engineHeld) {
            engine.release();
            engineHeld = false;
        }
        shieldOn = false;
        if (overlay != null) {
            try {
                if (added) wm.removeView(overlay);
            } catch (Exception ignored) {
            }
            overlay = null;
            added = false;
        }
    }

    /* ------------------------------------------------------------------ tilt */

    @Override
    public void onTilt(float angleDeg, float darkness, float rollDeg, boolean calibrated) {
        if (!shieldOn || overlay == null) return;
        updateAlpha(Math.max(darkness, cameraDark));
    }

    @Override
    public void onCamera(int state, String status, int faces, float size, float offset,
                         float darkness) {
        cameraDark = (camera != null && camera.isRunning()) ? darkness : 0f;
        if (shieldOn && overlay != null) updateAlpha(Math.max(engine.getDarkness(), cameraDark));
    }

    @Override
    public void onSensor(int kind) {
        if (kind == TiltEngine.KIND_NONE) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildNotification("No motion sensor found on this device"));
            }
        }
    }

    /* ------------------------------------------------------------------ screen state */

    private void registerScreenReceiver() {
        screenReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String a = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    screenOn = false;
                    updateAlpha(0f);
                    cameraDark = 0f;
                    if (camera != null) camera.stop();
                    if (engineHeld) {
                        engine.release();
                        engineHeld = false;
                    }
                } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                    screenOn = true;
                    if (shieldOn && !engineHeld) {
                        engine.acquire();
                        engineHeld = true;
                        if (Prefs.load(PrivacyService.this).wakeCal) engine.calibrate(650);
                    }
                    if (shieldOn && camera != null && Prefs.load(PrivacyService.this).source == 1) {
                        camera.start();
                    }
                    updateAlpha(engine.getDarkness());
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenReceiver, f);
    }

    /* ------------------------------------------------------------------ notification */

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Shown while the tilt privacy shield is covering the screen");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification() {
        return buildNotification("Privacy shield active · tilt to dim");
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent piOpen = PendingIntent.getActivity(
                this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent cal = new Intent(this, PrivacyService.class).setAction(ACTION_CALIBRATE);
        PendingIntent piCal = PendingIntent.getService(
                this, 2, cal, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stop = new Intent(this, PrivacyService.class).setAction(ACTION_STOP);
        PendingIntent piStop = PendingIntent.getService(
                this, 3, stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setContentIntent(piOpen)
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setColor(0xFFB44BFF)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        b.addAction(R.drawable.ic_stat, "Calibrate", piCal);
        b.addAction(R.drawable.ic_stat, "Turn off", piStop);
        return b.build();
    }

    /* ------------------------------------------------------------------ teardown */

    @Override
    public void onDestroy() {
        stopShield();
        ui.removeCallbacksAndMessages(null);
        engine.removeListener(this);
        if (camera != null) {
            camera.removeListener(this);
            camera.stop();
        }
        if (screenReceiver != null) {
            try {
                unregisterReceiver(screenReceiver);
            } catch (Exception ignored) {
            }
            screenReceiver = null;
        }
        sRunning = false;
        if (sInstance == this) sInstance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
