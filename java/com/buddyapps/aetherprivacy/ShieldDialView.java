package com.buddyapps.aetherprivacy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * The dashboard hero: a 270-degree ring that fills with the privacy intensity, with the
 * live tilt marker riding the ring and the on/off state reflected in the glow.
 */
public class ShieldDialView extends View {

    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final RectF glyphBox = new RectF();

    private float angle;
    private float darkness;
    private boolean active;
    private boolean calibrating;

    private SweepGradient progressShader;
    private RadialGradient glassShader;
    private int cachedSize;

    private long lastInvalidate;

    public ShieldDialView(Context c) {
        this(c, null);
    }

    public ShieldDialView(Context c, AttributeSet attrs) {
        super(c, attrs);
        setClickable(true);
        setFocusable(true);
        setContentDescription("Privacy shield dial. Tap to turn the shield on or off.");
        glyph.setStyle(Paint.Style.STROKE);
        glyph.setStrokeCap(Paint.Cap.ROUND);
        initPaints();
    }

    private void initPaints() {
        halo.setStyle(Paint.Style.STROKE);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
        dot.setStyle(Paint.Style.FILL);
    }

    public void setState(boolean active, boolean calibrating) {
        if (this.active != active || this.calibrating != calibrating) {
            this.active = active;
            this.calibrating = calibrating;
            invalidate();
        }
    }

    public void setTilt(float angleDeg, float darknessFraction) {
        this.angle = angleDeg;
        this.darkness = Math.max(0f, Math.min(1f, darknessFraction));
        long now = SystemClock.uptimeMillis();
        if (now - lastInvalidate >= 33) {
            lastInvalidate = now;
            invalidate();
        }
    }

    private void buildShaders(int w, int h) {
        if (w == cachedSize && progressShader != null) return;
        cachedSize = w;
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f - dp(4);
        int[] colors = {
                Theme.cyan, Theme.purple, 0xFFFF6FE0, Theme.cyan
        };
        float[] stops = {0f, 0.38f, 0.68f, 1f};
        progressShader = new SweepGradient(cx, cy, colors, stops);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.postRotate(135f, cx, cy);
        progressShader.setLocalMatrix(m);
        glassShader = new RadialGradient(cx, cy - r * 0.25f, r * 1.15f,
                new int[]{Theme.light ? 0x33FFFFFF : 0x1AFFFFFF,
                        Theme.light ? 0x11FFFFFF : 0x0AFFFFFF,
                        0x00000000},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        buildShaders(w, h);

        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f - dp(4);
        oval.set(cx - r, cy - r, cx + r, cy + r);
        final float start = 135f;
        final float sweep = 270f;

        // ambient halo
        if (active) {
            halo.setStrokeWidth(dp(24));
            halo.setColor(Theme.a(Theme.purple, 0.10f));
            canvas.drawArc(oval, start, sweep, false, halo);
            halo.setStrokeWidth(dp(12));
            halo.setColor(Theme.a(Theme.cyan, 0.06f));
            canvas.drawArc(oval, start, sweep, false, halo);
        } else {
            halo.setStrokeWidth(dp(20));
            halo.setColor(Theme.a(Theme.purple, 0.035f));
            canvas.drawArc(oval, start, sweep, false, halo);
        }

        // track
        arc.setShader(null);
        arc.setStrokeWidth(dp(8));
        arc.setColor(Theme.light ? 0x14000000 : 0x1AFFFFFF);
        canvas.drawArc(oval, start, sweep, false, arc);

        // ticks
        tick.setStrokeWidth(dp(1));
        tick.setColor(Theme.light ? 0x22000000 : 0x24FFFFFF);
        for (int i = 0; i <= 40; i++) {
            double rad = Math.toRadians(start + sweep * i / 40.0);
            float r1 = r - dp(17);
            float r2 = r - dp(12);
            float x1 = (float) (cx + Math.cos(rad) * r1);
            float y1 = (float) (cy + Math.sin(rad) * r1);
            float x2 = (float) (cx + Math.cos(rad) * r2);
            float y2 = (float) (cy + Math.sin(rad) * r2);
            canvas.drawLine(x1, y1, x2, y2, tick);
        }

        // intensity arc
        if (darkness > 0.001f) {
            arc.setShader(progressShader);
            arc.setStrokeWidth(dp(8));
            canvas.drawArc(oval, start, sweep * darkness, false, arc);
            arc.setShader(null);
        }

        // inner glass disc
        glass.setShader(glassShader);
        canvas.drawCircle(cx, cy, r - dp(27), glass);
        glass.setShader(null);
        glass.setStyle(Paint.Style.STROKE);
        glass.setStrokeWidth(dp(1));
        glass.setColor(Theme.light ? 0x14000000 : 0x14FFFFFF);
        canvas.drawCircle(cx, cy, r - dp(27), glass);
        glass.setStyle(Paint.Style.FILL);

        // live tilt marker
        float clamped = Math.max(0f, Math.min(1f, angle / 60f));
        double arad = Math.toRadians(start + sweep * clamped);
        float dx = (float) (cx + Math.cos(arad) * r);
        float dy = (float) (cy + Math.sin(arad) * r);
        dot.setColor(Theme.a(Theme.cyan, 0.28f));
        canvas.drawCircle(dx, dy, dp(7), dot);
        dot.setColor(Theme.cyan);
        canvas.drawCircle(dx, dy, dp(3.2f), dot);

        // power glyph
        float gx = cx;
        float gy = cy - dp(58);
        float gr = dp(13);
        glyphBox.set(gx - gr, gy - gr, gx + gr, gy + gr);
        glyph.setStrokeWidth(dp(2.6f));
        glyph.setColor(active ? Theme.cyan : Theme.textDim);
        canvas.drawArc(glyphBox, -60f, 300f, false, glyph);
        canvas.drawLine(gx, gy - gr - dp(3), gx, gy - dp(2), glyph);

        // intensity value
        int pct = Math.round(darkness * 100f);
        txt.setTypeface(Ui.THIN);
        txt.setColor(calibrating ? Theme.cyan : (active ? Theme.text : Theme.textDim));
        txt.setTextSize(dp(52));
        txt.setLetterSpacing(0f);
        canvas.drawText(pct + "%", cx, cy + dp(24), txt);

        // caption
        txt.setTypeface(Ui.MED);
        txt.setColor(calibrating ? Theme.cyan : Theme.textDim);
        txt.setTextSize(dp(9.5f));
        txt.setLetterSpacing(0.30f);
        canvas.drawText(calibrating ? "CALIBRATING" : "PRIVACY", cx + dp(2), cy + dp(44), txt);

        // small angle readout under the caption
        txt.setTypeface(Ui.REG);
        txt.setColor(Theme.a(Theme.textDim, 0.9f));
        txt.setTextSize(dp(10.5f));
        txt.setLetterSpacing(0.05f);
        canvas.drawText(String.format(java.util.Locale.US, "TILT %.1f°", angle), cx, cy + dp(62), txt);
    }

    private float dp(float v) {
        return Theme.dp(getContext(), v);
    }
}
