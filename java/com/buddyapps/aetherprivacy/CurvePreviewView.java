package com.buddyapps.aetherprivacy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Mini graph of the active tilt -> darkness response curve. */
public class CurvePreviewView extends View {

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve = new Path();
    private final Path fillPath = new Path();
    private final RectF box = new RectF();

    private Prefs prefs;

    public CurvePreviewView(Context c) {
        this(c, null);
    }

    public CurvePreviewView(Context c, AttributeSet attrs) {
        super(c, attrs);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(2.2f));
        line.setStrokeCap(Paint.Cap.ROUND);
        grid.setStyle(Paint.Style.STROKE);
        grid.setStrokeWidth(dp(1));
        label.setTextAlign(Paint.Align.LEFT);
        label.setTextSize(dp(9f));
        marker.setStyle(Paint.Style.FILL);
    }

    public void setPrefs(Prefs p) {
        prefs = p;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        box.set(dp(10), dp(10), w - dp(10), h - dp(26));
        float radius = dp(12);
        grid.setColor(Theme.light ? 0x10000000 : 0x12FFFFFF);
        canvas.drawRoundRect(box, radius, radius, grid);

        float maxAngle = 75f;
        for (int i = 1; i <= 3; i++) {
            float y = box.top + box.height() * i / 4f;
            canvas.drawLine(box.left, y, box.right, y, grid);
        }
        for (int i = 1; i <= 4; i++) {
            float x = box.left + box.width() * i / 5f;
            canvas.drawLine(x, box.top, x, box.bottom, grid);
        }

        if (prefs == null) return;

        curve.reset();
        fillPath.reset();
        int steps = 90;
        for (int i = 0; i <= steps; i++) {
            float a = maxAngle * i / steps;
            float d = prefs.darkness(a);
            float x = box.left + box.width() * (a / maxAngle);
            float y = box.bottom - box.height() * d;
            if (i == 0) {
                curve.moveTo(x, y);
                fillPath.moveTo(x, box.bottom);
                fillPath.lineTo(x, y);
            } else {
                curve.lineTo(x, y);
                fillPath.lineTo(x, y);
            }
        }
        fillPath.lineTo(box.right, box.bottom);
        fillPath.close();

        area.setShader(new android.graphics.LinearGradient(0f, box.top, 0f, box.bottom,
                new int[]{Theme.a(Theme.purple, 0.34f), Theme.a(Theme.cyan, 0.03f)},
                null, android.graphics.Shader.TileMode.CLAMP));
        canvas.drawPath(fillPath, area);
        area.setShader(null);

        line.setColor(Theme.cyan);
        canvas.drawPath(curve, line);
        line.setColor(Theme.a(Theme.purple, 0.65f));
        line.setStrokeWidth(dp(1f));
        canvas.drawLine(box.left, box.bottom, box.right, box.bottom, line);

        label.setColor(Theme.textDim);
        canvas.drawText("0°", box.left, h - dp(7), label);
        label.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(Math.round(maxAngle) + "°", box.right, h - dp(7), label);

        // anchor dots at 15 / 30 / 45 degrees
        float[] anchors = {15f, 30f, 45f};
        marker.setColor(Theme.text);
        for (float a : anchors) {
            float d = prefs.darkness(a);
            float x = box.left + box.width() * (a / maxAngle);
            float y = box.bottom - box.height() * d;
            marker.setColor(Theme.a(Theme.purple, 0.30f));
            canvas.drawCircle(x, y, dp(5.5f), marker);
            marker.setColor(Theme.text);
            canvas.drawCircle(x, y, dp(2.4f), marker);
        }
    }

    private float dp(float v) {
        return Theme.dp(getContext(), v);
    }
}
