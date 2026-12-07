package com.buddyapps.aetherprivacy;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Dashboard: live tilt, privacy intensity, sensor state and the master dial.
 * Real sensor values, real service state, no simulated readings.
 */
public class MainActivity extends Activity implements TiltEngine.Listener {

    private static final int REQ_NOTIF = 12;
    private static final int REQ_CAMERA = 13;

    private TiltEngine engine;
    private ShieldDialView dial;
    private LevelView level;

    private TextView statusTitle;
    private TextView statusSub;
    private View statusDot;
    private TextView powerHint;
    private TextView statTilt;
    private TextView statDark;
    private TextView statSensor;
    private TextView rollValue;
    private TextView permOverlayState;
    private TextView permNotifState;
    private TextView permBatteryState;
    private final TextView[] modeChips = new TextView[4];
    private TextView modeDesc;
    private TextView faceStatus;
    private TextView faceDetail;
    private TextView cameraToggle;
    private int lastMode = -1;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private boolean pendingEnable;
    private boolean lightAtBuild;
    private boolean uiEngineHeld;
    private boolean uiCounted;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.refresh(this);
        lightAtBuild = Theme.light;
        Theme.applyWindow(this);
        engine = TiltEngine.get(this);
        setContentView(build());
    }

    /* ------------------------------------------------------------------ lifecycle */

    @Override
    protected void onResume() {
        super.onResume();
        if (Theme.light != lightAtBuild) {
            recreate();
            return;
        }
        try {
            engine.addListener(this);
            engine.acquire();
            uiEngineHeld = true;
        } catch (Throwable ignored) {
            uiEngineHeld = false;
        }
        PrivacyService.uiVisible(this, true);
        uiCounted = true;

        try {
            refreshPermissions();
            dial.setState(PrivacyService.isRunning(), engine.isCalibrating());
        } catch (Throwable ignored) {
        }

        if (pendingEnable) {
            pendingEnable = false;
            if (Settings.canDrawOverlays(this)) {
                startShield();
            } else {
                toast("Overlay permission is required for the shield");
            }
        }

        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
        if (uiEngineHeld) {
            engine.removeListener(this);
            engine.release();
            uiEngineHeld = false;
        }
        if (uiCounted) {
            PrivacyService.uiVisible(this, false);
            uiCounted = false;
        }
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
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Theme.insets(col, 20, 14, 30);

        col.addView(header(), margins(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 4));

        LinearLayout statusPill = new LinearLayout(this);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setBackground(Ui.pillBg(this));
        statusPill.setPadding(dp(14), dp(10), dp(16), dp(10));

        statusDot = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Theme.warn);
        statusDot.setBackground(dot);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        statusPill.addView(statusDot, dotLp);

        LinearLayout statusTexts = new LinearLayout(this);
        statusTexts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        stLp.leftMargin = dp(12);
        statusPill.addView(statusTexts, stLp);

        statusTitle = Ui.label(this, "SHIELD STANDBY", 11f, Theme.text);
        statusTexts.addView(statusTitle);
        statusSub = Ui.text(this, "Live preview", 11.5f, Theme.textDim, Ui.REG);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(3);
        statusTexts.addView(statusSub, subLp);

        TextView settingsChip = Ui.label(this, "SETTINGS", 10f, Theme.cyan);
        settingsChip.setPadding(dp(10), dp(8), dp(4), dp(8));
        settingsChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings();
            }
        });
        statusPill.addView(settingsChip);

        col.addView(statusPill, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));

        col.addView(heroCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 16, this));
        col.addView(modeCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));
        col.addView(faceCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));
        col.addView(statsRow(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));
        col.addView(levelCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));
        col.addView(actionRow(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 16, this));
        col.addView(permissionsCard(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, this));
        col.addView(footer(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 20, this));

        return root;
    }

    private View header() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);

        TextView brand = new TextView(this);
        SpannableString s = new SpannableString("ÆTHER PRIVACY");
        s.setSpan(new ForegroundColorSpan(Theme.purple), 6, s.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        brand.setText(s);
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f);
        brand.setLetterSpacing(0.22f);
        brand.setTypeface(Ui.THIN);
        brand.setTextColor(Theme.text);
        brand.setIncludeFontPadding(false);
        h.addView(brand);

        TextView tag = Ui.text(this, getString(R.string.tagline), 12f, Theme.textDim, Ui.REG);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(7);
        h.addView(tag, lp);
        return h;
    }

    private View heroCard() {
        LinearLayout card = Ui.card(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(10), dp(16), dp(10), dp(12));

        FrameLayout aura = new FrameLayout(this);
        GradientDrawable glow = new GradientDrawable();
        glow.setShape(GradientDrawable.OVAL);
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(dp(155));
        glow.setGradientCenter(0.5f, 0.5f);
        glow.setColors(new int[]{Theme.a(Theme.purple, 0.16f), 0x00000000});
        aura.setBackground(glow);

        dial = new ShieldDialView(this);
        FrameLayout.LayoutParams dialLp = new FrameLayout.LayoutParams(dp(300), dp(300));
        dialLp.gravity = Gravity.CENTER;
        aura.addView(dial, dialLp);
        card.addView(aura, new LinearLayout.LayoutParams(dp(310), dp(310)));

        dial.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleShield();
            }
        });
        dial.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                calibrate(true);
                return true;
            }
        });

        powerHint = Ui.label(this, "TAP TO ACTIVATE THE SHIELD", 9.5f, Theme.textDim);
        powerHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        card.addView(powerHint, lp);
        return card;
    }

    private View modeCard() {
        LinearLayout card = Ui.card(this);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.label(this, "PRIVACY MODE", 9f, Theme.textDim),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tag = Ui.label(this, "SMART", 8.5f, Theme.cyan);
        top.addView(tag);
        card.addView(top);

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(10);
        card.addView(chips, clp);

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
                    selectMode(mode);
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
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(9);
        card.addView(modeDesc, dlp);

        refreshMode();
        return card;
    }

    private void selectMode(int mode) {
        Prefs.set(this, Prefs.K_MODE, mode);
        refreshMode();
    }

    private void refreshMode() {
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
        modeDesc.setText(Prefs.modeDescription(mode));
    }

    private View faceCard() {
        LinearLayout card = Ui.card(this);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.label(this, "FACE PRIVACY", 9f, Theme.textDim),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        faceStatus = Ui.label(this, "CAMERA OFF", 8.5f, Theme.textDim);
        top.addView(faceStatus);
        card.addView(top);

        faceDetail = Ui.text(this,
                "Front camera, on-device only. Frames are analysed once and dropped — "
                        + "nothing is stored, nothing is sent.",
                10.5f, Theme.textDim, Ui.REG);
        faceDetail.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(9);
        card.addView(faceDetail, dlp);

        cameraToggle = Ui.button(this, "Enable face privacy", false);
        cameraToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleCameraSource();
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        card.addView(cameraToggle, blp);
        return card;
    }

    private void toggleCameraSource() {
        Prefs p = Prefs.load(this);
        if (p.source == 1) {
            Prefs.set(this, Prefs.K_SOURCE, 0);
            refreshService();
            toast("Face privacy off · tilt shield only");
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
            return;
        }
        enableCameraSource();
    }

    private void enableCameraSource() {
        Prefs.set(this, Prefs.K_SOURCE, 1);
        refreshService();
        if (PrivacyService.isRunning()) {
            toast("Face privacy on · keep your face in view");
        } else {
            toast("Face privacy on · tap the dial to start the shield");
        }
        updateUi();
    }

    private void refreshService() {
        if (PrivacyService.isRunning()) {
            startService(new Intent(this, PrivacyService.class)
                    .setAction(PrivacyService.ACTION_REFRESH));
        }
    }

    private View statsRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        statTilt = Ui.text(this, "0.0°", 17f, Theme.text, Ui.MED);
        statDark = Ui.text(this, "0%", 17f, Theme.cyan, Ui.MED);
        statSensor = Ui.text(this, "—", 12.5f, Theme.text, Ui.MED);

        row.addView(statCard("TILT", statTilt), weight(0, 0));
        row.addView(statCard("PRIVACY", statDark), weight(8, 0));
        row.addView(statCard("SENSOR", statSensor), weight(0, 0));
        return row;
    }

    private LinearLayout statCard(String caption, TextView value) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Ui.cardBg(this));
        box.setPadding(dp(6), dp(14), dp(6), dp(13));

        TextView cap = Ui.label(this, caption, 8.5f, Theme.textDim);
        box.addView(cap);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        box.addView(value, lp);
        return box;
    }

    private LinearLayout.LayoutParams weight(int leftMarginDp, int rightMarginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.leftMargin = dp(leftMarginDp);
        p.rightMargin = dp(rightMarginDp);
        return p;
    }

    private View levelCard() {
        LinearLayout card = Ui.card(this);
        card.setPadding(dp(18), dp(14), dp(18), dp(16));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.label(this, "LIVE TILT", 9f, Theme.textDim),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rollValue = Ui.text(this, "ROLL 0.0°", 10.5f, Theme.cyan, Ui.MED);
        top.addView(rollValue);
        card.addView(top);

        level = new LevelView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(30));
        lp.topMargin = dp(6);
        card.addView(level, lp);
        return card;
    }

    private View actionRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView cal = Ui.button(this, "Recalibrate", false);
        cal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                calibrate(true);
            }
        });
        TextView set = Ui.button(this, "Preview shield", false);
        set.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                previewShield();
            }
        });

        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b.leftMargin = dp(10);
        row.addView(cal, a);
        row.addView(set, b);
        return row;
    }

    private View permissionsCard() {
        LinearLayout card = Ui.card(this);
        card.setPadding(dp(18), dp(16), dp(18), dp(8));

        TextView title = Ui.label(this, "ACCESS", 9f, Theme.textDim);
        card.addView(title);

        permOverlayState = Ui.label(this, "CHECKING", 9f, Theme.textDim);
        card.addView(permRow("Display over other apps",
                "Required for the shield. A transparent layer that never takes touches.",
                permOverlayState, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openOverlayPermission();
                    }
                }));

        permNotifState = Ui.label(this, "CHECKING", 9f, Theme.textDim);
        card.addView(permRow("Notifications",
                "The persistent shield notification with calibrate and stop actions.",
                permNotifState, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestNotifPermission();
                    }
                }));

        permBatteryState = Ui.label(this, "CHECKING", 9f, Theme.textDim);
        card.addView(permRow("Battery optimisation",
                "Set to unrestricted so the shield survives deep sleep.",
                permBatteryState, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openBatterySettings();
                    }
                }));

        LinearLayout.LayoutParams last = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        last.bottomMargin = dp(2);
        card.setLayoutParams(last);
        return card;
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
        TextView t = Ui.text(this, title, 13.5f, Theme.text, Ui.REG);
        texts.addView(t);
        TextView d = Ui.text(this, desc, 10.5f, Theme.textDim, Ui.REG);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(3);
        texts.addView(d, dlp);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(state);
        return row;
    }

    private View footer() {
        TextView t = Ui.text(this,
                "100% on-device · no analytics · no ads · no tracking\nÆTHER PRIVACY " + versionName(),
                10.5f, Theme.a(Theme.textDim, 0.85f), Ui.REG);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(dp(4), 1f);
        return t;
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "1.0";
        }
    }

    /* ------------------------------------------------------------------ state */

    @Override
    public void onTilt(float angleDeg, float darkness, float rollDeg, boolean calibrated) {
        if (dial != null) dial.setTilt(angleDeg, darkness);
        if (level != null) level.setData(rollDeg, darkness);
    }

    @Override
    public void onSensor(int kind) {
        // reflected by the tick
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateUi();
            ui.postDelayed(this, 160);
        }
    };

    private void updateUi() {
        if (dial == null) return;
        boolean active = PrivacyService.isRunning();
        boolean calibrating = engine.isCalibrating();
        int kind = engine.sensorKind();

        dial.setState(active, calibrating);

        if (faceStatus != null) updateFaceUi();

        if (Prefs.load(this).mode != lastMode) refreshMode();

        float angle = engine.getAngle();
        float dark = engine.getDarkness();
        float roll = engine.getRoll();

        statTilt.setText(String.format(Locale.US, "%.1f°", angle));
        statDark.setText(Math.round(dark * 100f) + "%");
        rollValue.setText(String.format(Locale.US, "ROLL %.1f°", roll));

        String sensor;
        if (kind == TiltEngine.KIND_ROTATION) sensor = "ROT VEC";
        else if (kind == TiltEngine.KIND_ACCEL) sensor = "ACCEL";
        else sensor = "NONE";
        statSensor.setText(sensor);

        int dotColor;
        if (kind == TiltEngine.KIND_NONE) {
            statusTitle.setText("NO MOTION SENSOR");
            statusSub.setText("This phone reports no usable sensor");
            dotColor = Theme.danger;
        } else if (active) {
            statusTitle.setText("SHIELD ACTIVE");
            statusSub.setText(calibrating
                    ? "Calibrating — hold the phone naturally"
                    : "Covering other apps · tilt to dim");
            dotColor = Theme.good;
        } else {
            statusTitle.setText("SHIELD STANDBY");
            statusSub.setText(calibrating
                    ? "Calibrating the neutral pose"
                    : "Live preview · tap the dial to protect");
            dotColor = Theme.textDim;
        }
        statusTitle.setTextColor(kind == TiltEngine.KIND_NONE ? Theme.danger : Theme.text);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(dotColor);
        statusDot.setBackground(dot);

        powerHint.setText(active ? "PROTECTION ON · TAP TO DISABLE" : "TAP TO ACTIVATE THE SHIELD");
        powerHint.setTextColor(active ? Theme.cyan : Theme.textDim);
    }

    private void updateFaceUi() {
        CameraEngine cam = CameraEngine.get(this);
        boolean source = Prefs.load(this).source == 1;
        cameraToggle.setText(source ? "Disable face privacy" : "Enable face privacy");

        int state = cam.getState();
        String label;
        int color;
        switch (state) {
            case CameraEngine.STATE_RUNNING:
                if (!cam.isFacePresent()) {
                    label = "NO FACE";
                    color = Theme.warn;
                } else if (cam.getFaceCount() > 1) {
                    label = cam.getFaceCount() + " FACES";
                    color = Theme.cyan;
                } else {
                    label = "FACE LOCKED";
                    color = Theme.good;
                }
                break;
            case CameraEngine.STATE_STARTING:
                label = "STARTING";
                color = Theme.textDim;
                break;
            case CameraEngine.STATE_NO_PERMISSION:
                label = "PERMISSION";
                color = Theme.warn;
                break;
            case CameraEngine.STATE_NO_CAMERA:
                label = "NO CAMERA";
                color = Theme.danger;
                break;
            case CameraEngine.STATE_ERROR:
                label = "CAMERA ERROR";
                color = Theme.danger;
                break;
            default:
                label = source ? "SHIELD OFF" : "CAMERA OFF";
                color = Theme.textDim;
                break;
        }
        faceStatus.setText(label);
        faceStatus.setTextColor(color);

        if (state == CameraEngine.STATE_RUNNING) {
            faceDetail.setText(cam.getStatus()
                    + " · size " + Math.round(cam.getFaceSize() * 100f) + "%"
                    + " · off-centre " + Math.round(cam.getFaceOffset() * 100f) + "%");
        } else if (source) {
            faceDetail.setText(cam.getStatus());
        } else {
            faceDetail.setText("Front camera, on-device only. Frames are analysed once and "
                    + "dropped — nothing is stored, nothing is sent.");
        }
    }

    private void refreshPermissions() {
        if (permOverlayState == null) return;

        boolean overlay = Settings.canDrawOverlays(this);
        setPermState(permOverlayState, overlay ? "ALLOWED" : "REQUIRED", overlay);

        boolean notif = notifGranted();
        setPermState(permNotifState, notif ? "ALLOWED" : "REQUIRED", notif);

        boolean battery;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        setPermState(permBatteryState, battery ? "UNRESTRICTED" : "OPTIMISED", battery);
    }

    private void setPermState(TextView view, String text, boolean ok) {
        view.setText(text);
        view.setTextColor(ok ? Theme.cyan : Theme.warn);
    }

    /* ------------------------------------------------------------------ actions */

    private void toggleShield() {
        if (PrivacyService.isRunning()) {
            Intent i = new Intent(this, PrivacyService.class).setAction(PrivacyService.ACTION_STOP);
            startService(i);
            toast("Shield disabled");
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    updateUi();
                }
            }, 250);
            return;
        }

        if (engine.sensorKind() == TiltEngine.KIND_NONE) {
            toast("No accelerometer or rotation sensor on this device");
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            pendingEnable = true;
            overlayDialog();
            return;
        }
        if (!notifGranted()) {
            pendingEnable = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        startShield();
    }

    private void startShield() {
        Intent i = new Intent(this, PrivacyService.class).setAction(PrivacyService.ACTION_START);
        startForegroundService(i);
        toast("Privacy shield active");
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateUi();
            }
        }, 300);
    }

    private void calibrate(boolean announce) {
        engine.calibrate(0);
        dial.setState(PrivacyService.isRunning(), true);
        if (announce) toast("Recalibrating — hold the phone naturally");
        updateUi();
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    /** Shows the layer at 55 % for a couple of seconds, whether or not the shield is on. */
    private void previewShield() {
        Intent i = new Intent(this, PrivacyService.class).setAction(PrivacyService.ACTION_PREVIEW);
        startForegroundService(i);
        toast("Previewing the shield at 55 %");
    }

    private boolean notifGranted() {
        if (android.os.Build.VERSION.SDK_INT < 33) return true;
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestNotifPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } else if (!notifGranted()) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        } else {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        }
    }

    private void overlayDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Display over other apps")
                .setMessage("The privacy shield is a transparent black layer drawn above other apps. "
                        + "It never reads the screen, never takes touches and needs no internet.\n\n"
                        + "Allow \u201cDisplay over other apps\u201d for ÆTHER PRIVACY to continue.")
                .setPositiveButton("Open settings", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        openOverlayPermission();
                    }
                })
                .setNegativeButton("Not now", null)
                .show();
    }

    private void openOverlayPermission() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                enableCameraSource();
            } else {
                toast("Camera permission denied · face privacy stays off");
            }
            return;
        }
        if (requestCode == REQ_NOTIF) {
            boolean enabled = pendingEnable;
            pendingEnable = false;
            if (enabled && Settings.canDrawOverlays(this)) {
                startShield();
            }
            refreshPermissions();
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(float v) {
        return Theme.dp(this, v);
    }

    private LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p,
                                              int l, int t, int r, int b) {
        p.leftMargin = dp(l);
        p.topMargin = dp(t);
        p.rightMargin = dp(r);
        p.bottomMargin = dp(b);
        return p;
    }
}
