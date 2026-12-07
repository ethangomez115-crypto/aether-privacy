package com.buddyapps.aetherprivacy;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** Runtime palette: deep black + electric purple + neon blue, or a light variant. */
public final class Theme {

    public static boolean light;

    public static int bg;
    public static int bgTop;
    public static int card;
    public static int cardHi;
    public static int stroke;
    public static int strokeStrong;
    public static int text;
    public static int textDim;
    public static int purple;
    public static int cyan;
    public static int good;
    public static int warn;
    public static int danger;

    private Theme() {
    }

    public static void refresh(Context c) {
        light = Prefs.load(c).light;
        if (light) {
            bg = 0xFFF4F1FA;
            bgTop = 0xFFFBF9FE;
            card = 0xE6FFFFFF;
            cardHi = 0xFFFFFFFF;
            stroke = 0x1A2A0F45;
            strokeStrong = 0x4DB44BFF;
            text = 0xFF140A20;
            textDim = 0xFF6E6480;
            purple = 0xFF7B1FD1;
            cyan = 0xFF007E9B;
            good = 0xFF0E8F62;
            warn = 0xFFB26A00;
            danger = 0xFFC0273D;
        } else {
            bg = 0xFF050208;
            bgTop = 0xFF0C0618;
            card = 0x14FFFFFF;
            cardHi = 0x1FFFFFFF;
            stroke = 0x1AFFFFFF;
            strokeStrong = 0x38B44BFF;
            text = 0xFFF3EEFF;
            textDim = 0xFF8D85A6;
            purple = 0xFFB44BFF;
            cyan = 0xFF3FE0FF;
            good = 0xFF4BE3A2;
            warn = 0xFFFFB84D;
            danger = 0xFFFF5D7A;
        }
    }

    public static void applyWindow(Activity a) {
        try {
            Window w = a.getWindow();
            w.setBackgroundDrawable(new ColorDrawable(bg));
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
                WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    c.setSystemBarsAppearance(light ? mask : 0, mask);
                }
            }
        } catch (Throwable ignored) {
            // Customised ROMs occasionally reject window flags; the screen still works.
        }
    }

    /** Applies system-bar + cutout insets as padding so content stays clear of the edges. */
    public static void insets(View v, int padH, int padTop, int padBottom) {
        final int h = dp(v.getContext(), padH);
        final int t = dp(v.getContext(), padTop);
        final int b = dp(v.getContext(), padBottom);
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                android.graphics.Insets sys = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(h + sys.left, t + sys.top, h + sys.right, b + sys.bottom);
                return insets;
            }
        });
        v.requestApplyInsets();
    }

    public static int a(int color, float fraction) {
        int alpha = Math.round(255f * Math.max(0f, Math.min(1f, fraction)));
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
