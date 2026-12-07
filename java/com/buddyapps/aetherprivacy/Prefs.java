package com.buddyapps.aetherprivacy;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Immutable snapshot of all user preferences plus the tilt->darkness response curve.
 *
 * Default curve (exactly as specified):
 *   0 deg -> 0%, 15 deg -> 15%, 30 deg -> 50%, 45 deg -> 85%, 60 deg -> 100%.
 * The anchors live at 0 / 25 / 50 / 75 / 100% of the active range [startAngle, fullAngle],
 * so the defaults reproduce the spec while the user can retune every point.
 */
public final class Prefs {

    public static final String FILE = "aether_prefs";

    public static final String K_BOOT = "boot_enabled";
    public static final String K_WAKE_CAL = "wake_calibrate";
    public static final String K_LIGHT = "light_theme";
    public static final String K_SENS = "sensitivity";
    public static final String K_MAX = "max_darkness";
    public static final String K_START = "start_angle";
    public static final String K_FULL = "full_angle";
    public static final String K_SMOOTH = "smoothness";
    public static final String K_C15 = "curve_15";
    public static final String K_C30 = "curve_30";
    public static final String K_C45 = "curve_45";
    public static final String K_C60 = "curve_60";
    public static final String K_MODE = "privacy_mode";
    public static final String K_OFFSET = "angle_offset";

    /* camera face tracking */
    public static final String K_SOURCE = "privacy_source";
    public static final String K_FACE_SENS = "face_sensitivity";
    public static final String K_FACE_MIN = "face_min_dark";
    public static final String K_FACE_MAX = "face_max_dark";
    public static final String K_FACE_SPEED = "face_speed";
    public static final String K_FACE_BASE = "face_baseline";

    public static final String K_CAL_VALID = "cal_valid";
    public static final String K_CAL_KIND = "cal_kind";
    public static final String K_CAL_TIME = "cal_time";
    public static final String K_CAL_NX = "cal_nx";
    public static final String K_CAL_NY = "cal_ny";
    public static final String K_CAL_NZ = "cal_nz";
    public static final String K_CAL_PITCH = "cal_pitch";
    public static final String K_CAL_ROLL = "cal_roll";

    public static final int MODE_STANDARD = 0;
    public static final int MODE_MAXIMUM = 1;
    public static final int MODE_CUSTOM = 2;
    public static final int MODE_AUTO = 3;

    public final boolean boot;
    public final boolean wakeCal;
    public final boolean light;
    public final int sens;
    public final int maxDark;
    public final int startAngle;
    public final int fullAngle;
    public final int smooth;
    public final int c15;
    public final int c30;
    public final int c45;
    public final int c60;
    public final int mode;
    public final int offset;
    public final int source;
    public final int faceSens;
    public final int faceMin;
    public final int faceMax;
    public final int faceSpeed;
    public final float faceBase;
    public final boolean calValid;
    public final int calKind;
    public final long calTime;
    public final float calNx, calNy, calNz;
    public final float calPitch, calRoll;

    private Prefs(SharedPreferences p) {
        boot = p.getBoolean(K_BOOT, true);
        wakeCal = p.getBoolean(K_WAKE_CAL, true);
        light = p.getBoolean(K_LIGHT, false);
        sens = clamp(p.getInt(K_SENS, 100), 20, 250);
        maxDark = clamp(p.getInt(K_MAX, 100), 10, 100);
        startAngle = clamp(p.getInt(K_START, 0), 0, 30);
        fullAngle = clamp(p.getInt(K_FULL, 60), 30, 90);
        smooth = clamp(p.getInt(K_SMOOTH, 55), 0, 100);
        c15 = clamp(p.getInt(K_C15, 15), 0, 100);
        c30 = clamp(p.getInt(K_C30, 50), 0, 100);
        c45 = clamp(p.getInt(K_C45, 85), 0, 100);
        c60 = clamp(p.getInt(K_C60, 100), 0, 100);
        mode = clamp(p.getInt(K_MODE, MODE_STANDARD), 0, 3);
        offset = clamp(p.getInt(K_OFFSET, 0), -15, 15);
        source = clamp(p.getInt(K_SOURCE, 0), 0, 1);
        faceSens = clamp(p.getInt(K_FACE_SENS, 100), 50, 150);
        faceMin = clamp(p.getInt(K_FACE_MIN, 0), 0, 60);
        faceMax = clamp(p.getInt(K_FACE_MAX, 85), 40, 100);
        faceSpeed = clamp(p.getInt(K_FACE_SPEED, 55), 0, 100);
        faceBase = p.getFloat(K_FACE_BASE, 0f);
        calValid = p.getBoolean(K_CAL_VALID, false);
        calKind = p.getInt(K_CAL_KIND, 0);
        calTime = p.getLong(K_CAL_TIME, 0L);
        calNx = p.getFloat(K_CAL_NX, 0f);
        calNy = p.getFloat(K_CAL_NY, 0f);
        calNz = p.getFloat(K_CAL_NZ, 0f);
        calPitch = p.getFloat(K_CAL_PITCH, 0f);
        calRoll = p.getFloat(K_CAL_ROLL, 0f);
    }

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static Prefs load(Context c) {
        return new Prefs(sp(c));
    }

    public static void set(Context c, String key, int value) {
        sp(c).edit().putInt(key, value).apply();
    }

    public static void set(Context c, String key, boolean value) {
        sp(c).edit().putBoolean(key, value).apply();
    }

    public static void setFloat(Context c, String key, float value) {
        sp(c).edit().putFloat(key, value).apply();
    }

    public static void resetCurve(Context c) {
        sp(c).edit()
                .putInt(K_C15, 15)
                .putInt(K_C30, 50)
                .putInt(K_C45, 85)
                .putInt(K_C60, 100)
                .putInt(K_SENS, 100)
                .putInt(K_MAX, 100)
                .putInt(K_START, 0)
                .putInt(K_FULL, 60)
                .putInt(K_SMOOTH, 55)
                .apply();
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    /** Darkness for a measured tilt angle, 0..1, honouring the active smart mode. */
    public float darkness(float angleDeg) {
        float a = Math.max(0f, angleDeg + offset);
        switch (mode) {
            case MODE_MAXIMUM:
                return clamp01(curve01(a, 0, 45, 30, 70, 95, 100));
            case MODE_AUTO: {
                float t = clamp01(a / 60f);
                float gentle = curve01(a, 0, 60, 15, 50, 85, 100);
                float strong = curve01(a, 0, 45, 30, 70, 95, 100);
                float blend = gentle + (strong - gentle) * t;
                return clamp01(blend) * (maxDark / 100f);
            }
            case MODE_CUSTOM: {
                float f = curve01(a * (sens / 100f), startAngle, fullAngle, c15, c30, c45, c60);
                return clamp01(f) * (maxDark / 100f);
            }
            case MODE_STANDARD:
            default:
                return clamp01(curve01(a, 0, 60, 15, 50, 85, 100));
        }
    }

    public static String modeName(int mode) {
        switch (mode) {
            case MODE_MAXIMUM:
                return "MAXIMUM";
            case MODE_CUSTOM:
                return "CUSTOM";
            case MODE_AUTO:
                return "AUTOMATIC";
            case MODE_STANDARD:
            default:
                return "STANDARD";
        }
    }

    public static String modeDescription(int mode) {
        switch (mode) {
            case MODE_MAXIMUM:
                return "Reaches full darkness at 45° — for crowded spaces.";
            case MODE_CUSTOM:
                return "Your own response curve, tuned below.";
            case MODE_AUTO:
                return "Gentle near your neutral pose, aggressive beyond 30°.";
            case MODE_STANDARD:
            default:
                return "The calibrated 15 / 50 / 85 / 100 curve at 15 / 30 / 45 / 60°.";
        }
    }

    /** Piecewise linear response over the five anchor points. */
    public static float curve01(float angle, int start, int full, int p15, int p30, int p45, int p60) {
        float span = Math.max(4f, full - start);
        float t = (angle - start) / span;
        if (t <= 0f) return 0f;
        if (t >= 1f) return p60 / 100f;
        float[] xs = {0f, 0.25f, 0.5f, 0.75f, 1f};
        float[] ys = {0f, p15 / 100f, p30 / 100f, p45 / 100f, p60 / 100f};
        for (int i = 1; i < ys.length; i++) {
            if (ys[i] < ys[i - 1]) ys[i] = ys[i - 1];
        }
        for (int i = 1; i < xs.length; i++) {
            if (t <= xs[i]) {
                float f = (t - xs[i - 1]) / (xs[i] - xs[i - 1]);
                return ys[i - 1] + (ys[i] - ys[i - 1]) * f;
            }
        }
        return ys[4];
    }
}
