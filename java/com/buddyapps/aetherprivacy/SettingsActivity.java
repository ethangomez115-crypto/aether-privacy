package com.buddyapps.aetherprivacy;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Advanced settings: engine tuning, response curve, access and privacy details. */
public class SettingsActivity extends Activity {

    private static final int REQ_NOTIF_SETTINGS = 21;

    private Prefs prefs;
    private CurvePreviewView preview;
    private TextView permOverlayState;
    private TextView permNotifState;
    private TextView permBatteryState;
    private boolean lightAtBuild;

    private TiltEngine engine;
    private final TextView[] modeChips = new TextView[4];
    private TextView modeDesc;
    private TextView calibStatus;
    private boolean engineHeld;
    private boolean uiCounted;
    private int lastMode = -1;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.refresh(this);
        lightAtBuild = Theme.light;
        Theme.applyWindow(this);
        prefs = Prefs.load(this);
        engine = TiltEngine.get(this);
        setContentView(build());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Theme.light != lightAtBuild) {
            recreate();
            return;
        }
        engine.acquire();
        engineHeld = true;
        PrivacyService.uiVisible(this, true);
        uiCounted = true;
        refreshPermissions();
        refreshCalibrationLabel();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacksAndMessages(null);
        if (uiCounted) {
            PrivacyService.uiVisible(this, false);
            uiCounted = false;
        }
        if (engineHeld) {
            engine.release();
            engineHeld = false;
        }
    }

    private interface IntSetter {
        void set(int value);
    }

    /* ------------------------------------------------------------------ build */

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Theme.bgTop, Theme.bg, Theme.bg}));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Theme.insets(col, 20, 12, 30);

        col.addView(header(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, this));

        /* ---------------- smart modes ---------------- */
        LinearLayout modes = Ui.card(this);
        modes.addView(Ui.label(this, "SMART MODE", 9.5f, Theme.textDim));
        modes.addView(sectionNote("Presets retune the response instantly. "
                + "Custom uses the sliders further down."));

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(12);
        modes.addView(chips, clp);

        String[] names = {"STANDARD", "MAX", "AUTO", "CUSTOM"};
        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            TextView chip = Ui.label(this, names[i], 8.5f, Theme.textDim);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(4), dp(11), dp(4), dp(11));
            chip.setClickable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Prefs.set(SettingsActivity.this, Prefs.K_MODE, mode);
                    refreshModes();
                    syncPreview();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            chips.addView(chip, lp);
            modeChips[i] = chip;
        }

        modeDesc = Ui.text(this, "", 10.5f, Theme.textDim, Ui.REG);
        modeDesc.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams mdlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mdlp.topMargin = dp(10);
        modes.addView(modeDesc, mdlp);
        refreshModes();
        col.addView(modes, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 18, this));

        /* ---------------- response ---------------- */
        LinearLayout response = Ui.card(this);
        response.addView(Ui.label(this, "CUSTOM RESPONSE", 9.5f, Theme.textDim));
        response.addView(sectionNote("Applies in Custom mode; moving a slider switches to Custom."));

        addSlider(response, "Sensitivity",
                "Higher reacts to smaller tilts.", 20, 250, prefs.sens, "%",
                new IntSetter() {
                    @Override
                    public void set(int value) {
                        Prefs.set(SettingsActivity.this, Prefs.K_SENS, value);
                        tuneCustom();
                    }
                });
        addSlider(response, "Maximum darkness",
                "Caps how dark the shield can get.", 10, 100, prefs.maxDark, "%",
                new IntSetter() {
                    @Override
                    public void set(int value) {
                        Prefs.set(SettingsActivity.this, Prefs.K_MAX, value);
                        tuneCustom();
                    }
                });
        addSlider(response, "Darkness begins at",
                "A dead zone around your neutral pose.", 0, 25, prefs.startAngle, "°",
                new IntSetter() {
                    @Override
                    public void set(int value) {
                        Prefs.set(SettingsActivity.this, Prefs.K_START, value);
                        tuneCustom();
                    }
                });
        addSlider(response, "Full darkness at",
                "Tilt at which the maximum is reached.", 30, 90, prefs.fullAngle, "°",
                new IntSetter() {
                    @Override
                    public void set(int value) {
                        Prefs.set(SettingsActivity.this, Prefs.K_FULL, value);
                        tuneCustom();
                    }
                });
        addSlider(response, "Smoothness",
                "Higher gives a slower, softer fade.", 0, 100, prefs.smooth, "%",
                new IntSetter() {
                    @Override
                    public void set(int value) {
                        Prefs.set(SettingsActivity.this, Prefs.K_SMOOTH, value);
                    }
                });
        col.addView(response, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 18, this));

        /* ---------------- curve ---------------- */
        LinearLayout curve = Ui.card(this);
        curve.addView(Ui.label(this, "RESPONSE CURVE", 9.5f, Theme.textDim));
        curve.addView(sectionNote("Darkness at the four calibration angles. "
                + "Defaults: 15 / 50 / 85 / 100."));

        preview = new CurvePreviewView(this);
        preview.setPrefs(prefs);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(116));
        plp.topMargin = dp(14);
        curve.addView(preview, plp);

        addSlider(curve, "At 15°", null, 0, 100, prefs.c15, "%", new IntSetter() {
            @Override
            public void set(int value) {
                Prefs.set(SettingsActivity.this, Prefs.K_C15, value);
                tuneCustom();
            }
        });
        addSlider(curve, "At 30°", null, 0, 100, prefs.c30, "%", new IntSetter() {
            @Override
            public void set(int value) {
                Prefs.set(SettingsActivity.this, Prefs.K_C30, value);
                tuneCustom();
            }
        });
        addSlider(curve, "At 45°", null, 0, 100, prefs.c45, "%", new IntSetter() {
            @Override
            public void set(int value) {
                Prefs.set(SettingsActivity.this, Prefs.K_C45, value);
                tuneCustom();
            }
        });
        addSlider(curve, "At 60°", null, 0, 100, prefs.c60, "%", new IntSetter() {
            @Override
            public void set(int value) {
                Prefs.set(SettingsActivity.this, Prefs.K_C60, value);
                tuneCustom();
            }
        });

        TextView reset = Ui.button(this, "Reset to spec curve", false);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(12);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Prefs.resetCurve(SettingsActivity.this);
                recreate();
            }
        });
        curve.addView(reset, rlp);
        col.addView(curve, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        /* ---------------- calibration ---------------- */
        LinearLayout calib = Ui.card(this);
        calib.addView(Ui.label(this, "CALIBRATION", 9.5f, Theme.textDim));
        calib.addView(sectionNote("Your neutral pose is stored on this device only."));

        calibStatus = Ui.text(this, "", 12f, Theme.text, Ui.REG);
        LinearLayout.LayoutParams cslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cslp.topMargin = dp(10);
        calib.addView(calibStatus, cslp);

        TextView calBtn = Ui.button(this, "Calibrate neutral pose", true);
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cblp.topMargin = dp(12);
        calBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                engine.calibrate(0);
                Toast.makeText(SettingsActivity.this,
                        "Hold the phone the way you normally view it", Toast.LENGTH_SHORT).show();
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        refreshCalibrationLabel();
                    }
                }, 1200);
            }
        });
        calib.addView(calBtn, cblp);

        addSlider(calib, "Preferred viewing angle",
                "Shifts the neutral pose if you hold the phone slightly tilted.",
                -15, 15, prefs.offset, "°", new IntSetter() {
                    @Override
                    public void set(int value) {
                        Prefs.set(SettingsActivity.this, Prefs.K_OFFSET, value);
                        syncPreview();
                    }
                });
        col.addView(calib, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        /* ---------------- behaviour ---------------- */
        LinearLayout behaviour = Ui.card(this);
        behaviour.addView(Ui.label(this, "BEHAVIOUR", 9.5f, Theme.textDim));
        behaviour.addView(sectionNote("Sensors are unregistered while the screen is off."));

        behaviour.addView(switchRow("Enable on startup",
                "Restores the shield after a reboot.",
                Prefs.K_BOOT, prefs.boot));
        behaviour.addView(divider());
        behaviour.addView(switchRow("Recalibrate on screen wake",
                "Re-learns your neutral pose with the phone in hand.",
                Prefs.K_WAKE_CAL, prefs.wakeCal));
        col.addView(behaviour, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        /* ---------------- appearance ---------------- */
        LinearLayout appearance = Ui.card(this);
        appearance.addView(Ui.label(this, "APPEARANCE", 9.5f, Theme.textDim));
        appearance.addView(switchRow("Light theme",
                "Applies to ÆTHER itself; the shield stays black.",
                Prefs.K_LIGHT, prefs.light));
        col.addView(appearance, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        /* ---------------- access ---------------- */
        LinearLayout access = Ui.card(this);
        access.setPadding(dp(18), dp(16), dp(18), dp(10));
        access.addView(Ui.label(this, "ACCESS", 9.5f, Theme.textDim));
        access.addView(sectionNote("Every permission has exactly one job."));

        permOverlayState = Ui.label(this, "CHECKING", 9f, Theme.textDim);
        access.addView(permRow("Display over other apps",
                "Draws the transparent shield above other apps.",
                permOverlayState, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOverlaySettings();
                    }
                }));

        permNotifState = Ui.label(this, "CHECKING", 9f, Theme.textDim);
        access.addView(permRow("Notifications",
                "Foreground notification with calibrate and stop.",
                permNotifState, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openNotifSettings();
                    }
                }));

        permBatteryState = Ui.label(this, "CHECKING", 9f, Theme.textDim);
        access.addView(permRow("Battery optimisation",
                "Unrestricted keeps the shield alive in deep sleep.",
                permBatteryState, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openBatterySettings();
                    }
                }));

        TextView guidance = Ui.text(this,
                "On One UI: Settings › Battery › Background usage limits › "
                        + "make sure ÆTHER PRIVACY is not in \u201cDeep sleeping apps\u201d, "
                        + "and set it to Unrestricted here.",
                10.5f, Theme.textDim, Ui.REG);
        guidance.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = dp(6);
        glp.bottomMargin = dp(6);
        access.addView(guidance, glp);
        col.addView(access, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        /* ---------------- disclaimer ---------------- */
        LinearLayout hardware = Ui.card(this);
        hardware.addView(Ui.label(this, "SOFTWARE PRIVACY, NOT HARDWARE", 9.5f, Theme.warn));
        TextView hwBody = Ui.text(this,
                "Samsung's Privacy Display narrows the OLED panel's physical viewing angle. "
                        + "No Android app can reproduce that hardware. ÆTHER approximates the effect: "
                        + "a calibrated black overlay fades in as the phone turns away. "
                        + "It is strong against glances, but it is not a hardware privacy filter.",
                11.5f, Theme.text, Ui.REG);
        hwBody.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams hwlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hwlp.topMargin = dp(8);
        hardware.addView(hwBody, hwlp);
        col.addView(hardware, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        /* ---------------- privacy ---------------- */
        LinearLayout privacy = Ui.card(this);
        privacy.addView(Ui.label(this, "PRIVACY BY DESIGN", 9.5f, Theme.cyan));
        TextView body = Ui.text(this,
                "No internet permission, so nothing can leave this phone. "
                        + "No analytics, no ads, no accounts, no cloud, no tracking. "
                        + "Tilt readings are processed in memory and never stored or shared. "
                        + "The app collects no personal data at all.",
                12f, Theme.text, Ui.REG);
        body.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(8);
        privacy.addView(body, blp);
        col.addView(privacy, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        /* ---------------- about ---------------- */
        LinearLayout about = Ui.card(this);
        about.addView(Ui.label(this, "ABOUT", 9.5f, Theme.textDim));
        TextView aboutBody = Ui.text(this,
                "ÆTHER PRIVACY " + versionName()
                        + "\nNative Android · Android 12+\nRotation vector with accelerometer fallback",
                11.5f, Theme.textDim, Ui.REG);
        aboutBody.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(8);
        about.addView(aboutBody, alp);
        col.addView(about, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        return root;
    }

    private View header() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);

        TextView back = Ui.label(this, "‹  BACK", 10f, Theme.purple);
        back.setPadding(0, dp(8), dp(12), dp(8));
        back.setClickable(true);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        h.addView(back);

        TextView title = new TextView(this);
        title.setText("SETTINGS");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        title.setLetterSpacing(0.22f);
        title.setTypeface(Ui.THIN);
        title.setTextColor(Theme.text);
        title.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(2);
        h.addView(title, tlp);

        TextView sub = Ui.text(this, "Tilt engine · curve · access", 11.5f, Theme.textDim, Ui.REG);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(6);
        h.addView(sub, slp);
        return h;
    }

    private TextView sectionNote(String text) {
        TextView t = Ui.text(this, text, 11f, Theme.textDim, Ui.REG);
        t.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        t.setLayoutParams(lp);
        return t;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(Theme.stroke);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    private TextView addSlider(LinearLayout parent, String title, String desc,
                               final int min, final int max, int value,
                               final String suffix, final IntSetter setter) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.topMargin = dp(12);
        parent.addView(box, boxLp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, title, 13.5f, Theme.text, Ui.REG);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView valueLabel = Ui.text(this, value + suffix, 13f, Theme.cyan, Ui.MED);
        top.addView(valueLabel);
        box.addView(top);

        if (desc != null) {
            TextView d = Ui.text(this, desc, 10.5f, Theme.textDim, Ui.REG);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(3);
            box.addView(d, dlp);
        }

        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, value - min)));
        bar.setProgressTintList(ColorStateList.valueOf(Theme.purple));
        bar.setThumbTintList(ColorStateList.valueOf(Theme.cyan));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(
                Theme.light ? 0x22000000 : 0x26FFFFFF));
        bar.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        box.addView(bar, blp);

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = min + progress;
                valueLabel.setText(v + suffix);
                setter.set(v);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        return valueLabel;
    }

    private View switchRow(String title, String desc, final String key, boolean checked) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(this, title, 13.5f, Theme.text, Ui.REG));
        TextView d = Ui.text(this, desc, 10.5f, Theme.textDim, Ui.REG);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(3);
        texts.addView(d, dlp);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setThumbTintList(ColorStateList.valueOf(Theme.purple));
        sw.setTrackTintList(ColorStateList.valueOf(Theme.light ? 0x22000000 : 0x33FFFFFF));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                if (key == null) return;
                Prefs.set(SettingsActivity.this, key, isChecked);
                if (Prefs.K_LIGHT.equals(key)) {
                    Theme.refresh(SettingsActivity.this);
                    recreate();
                }
            }
        });
        row.addView(sw);
        return row;
    }

    private View permRow(String title, String desc, TextView state, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        row.setClickable(true);
        row.setOnClickListener(click);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(this, title, 13.5f, Theme.text, Ui.REG));
        TextView d = Ui.text(this, desc, 10.5f, Theme.textDim, Ui.REG);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(3);
        texts.addView(d, dlp);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(state);
        return row;
    }

    private void syncPreview() {
        Prefs fresh = Prefs.load(this);
        if (preview != null) preview.setPrefs(fresh);
    }

    private void tuneCustom() {
        Prefs.set(this, Prefs.K_MODE, Prefs.MODE_CUSTOM);
        refreshModes();
        syncPreview();
    }

    private void refreshModes() {
        if (modeChips[0] == null) return;
        int mode = Prefs.load(this).mode;
        lastMode = mode;
        for (int i = 0; i < modeChips.length; i++) {
            boolean selected = i == mode;
            GradientDrawable g;
            if (selected) {
                g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{Theme.purple, Theme.cyan});
                modeChips[i].setTextColor(0xFF0A0312);
            } else {
                g = new GradientDrawable();
                g.setColor(Theme.light ? 0x0F000000 : 0x0FFFFFFF);
                g.setStroke(dp(1), Theme.stroke);
                modeChips[i].setTextColor(Theme.textDim);
            }
            g.setCornerRadius(dp(11));
            modeChips[i].setBackground(g);
        }
        if (modeDesc != null) modeDesc.setText(Prefs.modeDescription(mode));
    }

    private void refreshCalibrationLabel() {
        if (calibStatus == null) return;
        Prefs p = Prefs.load(this);
        if (!p.calValid || p.calTime <= 0L) {
            calibStatus.setText("Neutral pose not calibrated yet");
            calibStatus.setTextColor(Theme.warn);
            return;
        }
        long delta = Math.max(0L, System.currentTimeMillis() - p.calTime);
        String ago;
        if (delta < 60_000L) {
            ago = "just now";
        } else if (delta < 3_600_000L) {
            ago = (delta / 60_000L) + " min ago";
        } else if (delta < 86_400_000L) {
            ago = (delta / 3_600_000L) + " h ago";
        } else {
            ago = (delta / 86_400_000L) + " d ago";
        }
        String sensor = p.calKind == TiltEngine.KIND_ROTATION ? "rotation vector" : "accelerometer";
        calibStatus.setText("Saved " + ago + " · " + sensor);
        calibStatus.setTextColor(Theme.cyan);
    }

    /* ------------------------------------------------------------------ permissions */

    private void refreshPermissions() {
        if (permOverlayState == null) return;

        boolean overlay = Settings.canDrawOverlays(this);
        permOverlayState.setText(overlay ? "ALLOWED" : "REQUIRED");
        permOverlayState.setTextColor(overlay ? Theme.cyan : Theme.warn);

        boolean notif;
        if (Build.VERSION.SDK_INT < 33) {
            notif = true;
        } else {
            notif = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        permNotifState.setText(notif ? "ALLOWED" : "REQUIRED");
        permNotifState.setTextColor(notif ? Theme.cyan : Theme.warn);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        permBatteryState.setText(battery ? "UNRESTRICTED" : "OPTIMISED");
        permBatteryState.setTextColor(battery ? Theme.cyan : Theme.warn);
    }

    private void openOverlaySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    private void openNotifSettings() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_SETTINGS);
        } else {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
        Toast.makeText(this,
                "Choose ÆTHER PRIVACY, then Unrestricted / Don't optimise.",
                Toast.LENGTH_LONG).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshPermissions();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0";
        }
    }

    private int dp(float v) {
        return Theme.dp(this, v);
    }
}
