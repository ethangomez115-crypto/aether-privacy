package com.buddyapps.aetherprivacy;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared tilt pipeline. One sensor registration serves both the dashboard and the overlay.
 *
 * Rotation vector: the angle between the current screen normal and the calibrated normal.
 * Accelerometer fallback: pitch/roll deviation from the calibrated pitch/roll.
 * A time-constant based exponential filter gives continuous, flash-free interpolation.
 */
public final class TiltEngine implements SensorEventListener {

    public interface Listener {
        void onTilt(float angleDeg, float darkness, float rollDeg, boolean calibrated);

        void onSensor(int kind);
    }

    public static final int KIND_NONE = 0;
    public static final int KIND_ROTATION = 1;
    public static final int KIND_ACCEL = 2;

    private static TiltEngine sInstance;

    public static synchronized TiltEngine get(Context c) {
        if (sInstance == null) sInstance = new TiltEngine(c.getApplicationContext());
        return sInstance;
    }

    private static final int CAL_SAMPLES = 12;

    private final Context app;
    private final SensorManager sm;
    private final Sensor rotationSensor;
    private final Sensor accelSensor;
    private final List<Listener> listeners = new ArrayList<>();

    private Prefs prefs;
    private boolean prefsBound;
    private int kind = KIND_NONE;
    private int users;
    private boolean running;

    /* reference pose */
    private boolean hasRef;
    private float refNx, refNy, refNz;
    private float refPitch, refRoll;

    /* calibration collection */
    private boolean calibrating;
    private long calibrateAfter;
    private boolean collecting;
    private int calCount;
    private float accNx, accNy, accNz;
    private float accPitch, accRoll;

    /* output */
    private float outAngle;
    private float outDark;
    private float outRoll;
    private float smoothedAngle;
    private long lastSampleMs;

    private final float[] rotMat = new float[9];
    private final float[] orient = new float[3];

    private final SharedPreferences.OnSharedPreferenceChangeListener prefWatcher =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
                    prefs = Prefs.load(app);
                    if (running) {
                        outDark = prefs.darkness(outAngle);
                        dispatch();
                    }
                }
            };

    private TiltEngine(Context app) {
        this.app = app;
        this.sm = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
        this.rotationSensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        this.accelSensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.prefs = Prefs.load(app);
    }

    /* ------------------------------------------------------------------ lifecycle */

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void acquire() {
        users++;
        if (users == 1) start();
    }

    public void release() {
        if (users <= 0) return;
        users--;
        if (users == 0) stop();
    }

    private void start() {
        prefs = Prefs.load(app);
        if (!prefsBound) {
            Prefs.sp(app).registerOnSharedPreferenceChangeListener(prefWatcher);
            prefsBound = true;
        }
        if (rotationSensor != null) {
            kind = KIND_ROTATION;
            try {
                sm.registerListener(this, rotationSensor, 20000);
            } catch (Throwable t) {
                kind = accelSensor == null ? KIND_NONE : KIND_ACCEL;
            }
        }
        if (kind == KIND_ACCEL && accelSensor != null) {
            try {
                sm.registerListener(this, accelSensor, 20000);
            } catch (Throwable t) {
                kind = KIND_NONE;
            }
        }
        if (rotationSensor == null && accelSensor == null) {
            kind = KIND_NONE;
        }
        running = true;
        hasRef = false;
        calibrating = false;
        collecting = false;
        smoothedAngle = 0f;
        outAngle = 0f;
        outDark = 0f;
        outRoll = 0f;
        lastSampleMs = 0L;
        if (kind != KIND_NONE) {
            if (prefs.calValid && prefs.calKind == kind && restoreReference()) {
                outDark = prefs.darkness(0f);
            } else {
                calibrate(140);
            }
        }
        notifySensor();
        dispatch();
    }

    private void stop() {
        if (sm != null) sm.unregisterListener(this);
        if (prefsBound) {
            Prefs.sp(app).unregisterOnSharedPreferenceChangeListener(prefWatcher);
            prefsBound = false;
        }
        running = false;
        users = 0;
    }

    /** Re-captures the neutral pose after {@code delayMs}; the reading is averaged for stability. */
    public void calibrate(int delayMs) {
        calibrating = true;
        collecting = false;
        calCount = 0;
        calibDelay(delayMs);
    }

    private void calibDelay(int delayMs) {
        calibrateAfter = SystemClock.elapsedRealtime() + Math.max(0, delayMs);
    }

    /* ------------------------------------------------------------------ sensors */

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) {
            handleRotation(event);
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            handleAccel(event);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void handleRotation(SensorEvent event) {
        SensorManager.getRotationMatrixFromVector(rotMat, event.values);
        // Screen normal = R * (0,0,1)
        float nx = rotMat[2];
        float ny = rotMat[5];
        float nz = rotMat[8];
        SensorManager.getOrientation(rotMat, orient);
        float roll = (float) Math.toDegrees(orient[2]);
        long now = SystemClock.elapsedRealtime();

        if (calibrating) {
            if (now < calibrateAfter) {
                emit(0f, 0f, roll);
                return;
            }
            if (!collecting) {
                collecting = true;
                calCount = 0;
                accNx = accNy = accNz = 0f;
            }
            if (calCount == 0 || (accNx * nx + accNy * ny + accNz * nz) >= 0f) {
                accNx += nx;
                accNy += ny;
                accNz += nz;
            } else {
                accNx -= nx;
                accNy -= ny;
                accNz -= nz;
            }
            calCount++;
            if (calCount >= CAL_SAMPLES) {
                float len = (float) Math.sqrt(accNx * accNx + accNy * accNy + accNz * accNz);
                if (len > 1e-4f) {
                    refNx = accNx / len;
                    refNy = accNy / len;
                    refNz = accNz / len;
                    hasRef = true;
                }
                finishCalibration();
            }
            emit(0f, 0f, roll);
            return;
        }

        if (!hasRef) {
            calibrate(0);
            emit(0f, 0f, roll);
            return;
        }

        float dot = nx * refNx + ny * refNy + nz * refNz;
        if (dot > 1f) dot = 1f;
        if (dot < -1f) dot = -1f;
        float angle = (float) Math.toDegrees(Math.acos(dot));
        if (angle < 0.6f) angle = 0f;

        long dtMs = lastSampleMs == 0L ? 25L : Math.min(160L, now - lastSampleMs);
        lastSampleMs = now;
        float dt = dtMs / 1000f;

        float tau = 0.045f + (prefs.smooth / 100f) * 0.55f;
        float k = (float) (1.0 - Math.exp(-dt / tau));
        smoothedAngle += (angle - smoothedAngle) * k;

        outAngle = smoothedAngle;
        outDark = prefs.darkness(outAngle);
        outRoll = roll;
        dispatch();
    }

    private void handleAccel(SensorEvent event) {
        float gx = event.values[0];
        float gy = event.values[1];
        float gz = event.values[2];
        float pitch = (float) Math.toDegrees(Math.atan2(gz, -gy));
        float roll = (float) Math.toDegrees(Math.atan2(gx, -gy));
        long now = SystemClock.elapsedRealtime();

        if (calibrating) {
            if (now < calibrateAfter) {
                emit(0f, 0f, roll);
                return;
            }
            if (!collecting) {
                collecting = true;
                calCount = 0;
                accPitch = accRoll = 0f;
            }
            accPitch += pitch;
            accRoll += roll;
            calCount++;
            if (calCount >= CAL_SAMPLES) {
                refPitch = accPitch / calCount;
                refRoll = accRoll / calCount;
                hasRef = true;
                finishCalibration();
            }
            emit(0f, 0f, roll);
            return;
        }

        if (!hasRef) {
            calibrate(0);
            emit(0f, 0f, roll);
            return;
        }

        float dPitch = normalizeDeg(pitch - refPitch);
        float dRoll = normalizeDeg(roll - refRoll);
        float angle = (float) Math.sqrt(dPitch * dPitch + dRoll * dRoll);
        if (angle > 120f) angle = 120f;
        if (angle < 0.6f) angle = 0f;

        long dtMs = lastSampleMs == 0L ? 25L : Math.min(160L, now - lastSampleMs);
        lastSampleMs = now;
        float dt = dtMs / 1000f;

        float tau = 0.045f + (prefs.smooth / 100f) * 0.55f;
        float k = (float) (1.0 - Math.exp(-dt / tau));
        smoothedAngle += (angle - smoothedAngle) * k;

        outAngle = smoothedAngle;
        outDark = prefs.darkness(outAngle);
        outRoll = roll;
        dispatch();
    }

    private static float normalizeDeg(float d) {
        while (d > 180f) d -= 360f;
        while (d < -180f) d += 360f;
        return d;
    }

    private void finishCalibration() {
        calibrating = false;
        collecting = false;
        calCount = 0;
        smoothedAngle = 0f;
        outAngle = 0f;
        outDark = 0f;
        lastSampleMs = 0L;
        persistCalibration();
        notifySensor();
        dispatch();
    }

    private boolean restoreReference() {
        if (prefs.calKind == KIND_ROTATION) {
            float len = (float) Math.sqrt(prefs.calNx * prefs.calNx
                    + prefs.calNy * prefs.calNy + prefs.calNz * prefs.calNz);
            if (len < 0.5f) return false;
            refNx = prefs.calNx / len;
            refNy = prefs.calNy / len;
            refNz = prefs.calNz / len;
        } else {
            refPitch = prefs.calPitch;
            refRoll = prefs.calRoll;
        }
        return true;
    }

    private void persistCalibration() {
        SharedPreferences.Editor e = Prefs.sp(app).edit()
                .putBoolean(Prefs.K_CAL_VALID, true)
                .putInt(Prefs.K_CAL_KIND, kind)
                .putLong(Prefs.K_CAL_TIME, System.currentTimeMillis());
        if (kind == KIND_ROTATION) {
            e.putFloat(Prefs.K_CAL_NX, refNx)
                    .putFloat(Prefs.K_CAL_NY, refNy)
                    .putFloat(Prefs.K_CAL_NZ, refNz);
        } else {
            e.putFloat(Prefs.K_CAL_PITCH, refPitch)
                    .putFloat(Prefs.K_CAL_ROLL, refRoll);
        }
        e.apply();
    }

    private void emit(float angle, float dark, float roll) {
        outAngle = angle;
        outDark = dark;
        outRoll = roll;
        dispatch();
    }

    private void dispatch() {
        boolean cal = hasRef && !calibrating;
        List<Listener> copy;
        synchronized (listeners) {
            copy = new ArrayList<>(listeners);
        }
        for (int i = 0; i < copy.size(); i++) {
            copy.get(i).onTilt(outAngle, outDark, outRoll, cal);
        }
    }

    private void notifySensor() {
        List<Listener> copy;
        synchronized (listeners) {
            copy = new ArrayList<>(listeners);
        }
        for (int i = 0; i < copy.size(); i++) {
            copy.get(i).onSensor(kind);
        }
    }

    /* ------------------------------------------------------------------ readouts */

    public int sensorKind() {
        return kind;
    }

    public boolean isCalibrating() {
        return calibrating;
    }

    public boolean isCalibrated() {
        return hasRef && !calibrating;
    }

    public float getAngle() {
        return outAngle;
    }

    public float getDarkness() {
        return outDark;
    }

    public float getRoll() {
        return outRoll;
    }

    public boolean isRunning() {
        return running;
    }
}
