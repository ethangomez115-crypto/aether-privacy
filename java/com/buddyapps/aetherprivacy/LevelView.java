package com.buddyapps.aetherprivacy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** Thin live level: the bubble tracks roll, the fill tracks privacy intensity. */
public class LevelView extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubble = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    private float roll;
    private float darkness;

    public LevelView(Context c) {
        this(c, null);
    }

    public LevelView(Context c, AttributeSet attrs) {
        super(c, attrs);
        fill.setStyle(Paint.Style.FILL);
        track.setStyle(Paint.Style.FILL);
    }

    public void setData(float rollDeg, float darknessFraction) {
        float d = Math.max(0f, Math.min(1f, darknessFraction));
        float r = rollDeg;
        if (Math.abs(roll - r) < 0.15f && Math.abs(darkness - d) < 0.004f) return;
        roll = r;
        darkness = d;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        float cy = h / 2f;
        float inset = dp(6);
        float trackH = dp(6);
        box.set(inset, cy - trackH / 2f, w - inset, cy + trackH / 2f);
        float radius = trackH / 2f;

        track.setColor(Theme.light ? 0x1A000000 : 0x1FFFFFFF);
        canvas.drawRoundRect(box, radius, radius, track);

        if (darkness > 0.001f) {
            float right = box.left + (box.width()) * darkness;
            android.graphics.RectF fb = new android.graphics.RectF(
                    box.left, box.top, Math.max(box.left + trackH, right), box.bottom);
            fill.setShader(new LinearGradient(box.left, 0f, box.right, 0f,
                    new int[]{Theme.cyan, Theme.purple, 0xFFFF6FE0}, null, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(fb, radius, radius, fill);
            fill.setShader(null);
        }

        float ratio = Math.max(-1f, Math.min(1f, roll / 60f));
        float bx = Math.max(box.left + dp(8), Math.min(box.right - dp(8), (w / 2f) + ratio * (w / 2f - dp(14))));
        float br = dp(6.5f);
        glow.setColor(Theme.a(Theme.cyan, 0.30f));
        canvas.drawCircle(bx, cy, br + dp(4), glow);
        bubble.setColor(Theme.light ? 0xFF7B1FD1 : 0xFFFFFFFF);
        canvas.drawCircle(bx, cy, br, bubble);
        bubble.setColor(Theme.cyan);
        canvas.drawCircle(bx, cy, dp(2.6f), bubble);

        // centre tick
        track.setColor(Theme.light ? 0x40000000 : 0x55FFFFFF);
        canvas.drawRect(w / 2f - dp(0.7f), cy - dp(9), w / 2f + dp(0.7f), cy + dp(9), track);
    }

    private float dp(float v) {
        return Theme.dp(getContext(), v);
    }
}
