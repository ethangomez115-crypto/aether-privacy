package com.buddyapps.aetherprivacy;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small programmatic UI kit: glass cards, labels, pill buttons. */
public final class Ui {

    public static final Typeface THIN = Typeface.create("sans-serif-light", Typeface.NORMAL);
    public static final Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);
    public static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Ui() {
    }

    public static int dp(Context c, float v) {
        return Theme.dp(c, v);
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView label(Context c, String s, float sp, int color) {
        TextView t = text(c, s, sp, color, MED);
        t.setAllCaps(true);
        t.setLetterSpacing(0.16f);
        return t;
    }

    public static GradientDrawable cardBg(Context c) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Theme.card, Theme.light ? 0x99FFFFFF : 0x0AFFFFFF});
        g.setCornerRadius(dp(c, 22));
        g.setStroke(dp(c, 1), Theme.stroke);
        return g;
    }

    public static GradientDrawable pillBg(Context c) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Theme.light ? 0xFFFFFFFF : 0x1AFFFFFF, Theme.light ? 0xFFFFFFFF : 0x0DFFFFFF});
        g.setCornerRadius(dp(c, 18));
        g.setStroke(dp(c, 1), Theme.stroke);
        return g;
    }

    public static LinearLayout card(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(cardBg(c));
        box.setPadding(dp(c, 18), dp(c, 18), dp(c, 18), dp(c, 18));
        return box;
    }

    public static TextView button(Context c, String label, boolean primary) {
        TextView t = new TextView(c);
        t.setText(label);
        t.setAllCaps(true);
        t.setLetterSpacing(0.14f);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t.setTypeface(MED);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 18), dp(c, 15), dp(c, 18), dp(c, 15));
        GradientDrawable g;
        if (primary) {
            g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{Theme.purple, Theme.cyan});
            t.setTextColor(0xFF0A0312);
        } else {
            g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Theme.cardHi, Theme.card});
            g.setStroke(dp(c, 1), Theme.strokeStrong);
            t.setTextColor(Theme.text);
        }
        g.setCornerRadius(dp(c, 16));
        t.setBackground(g);
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    public static LinearLayout.LayoutParams lp(int w, int h, int topMargin, Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(c, topMargin);
        return p;
    }

    public static LinearLayout.LayoutParams weight(Context c, int topMargin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.topMargin = dp(c, topMargin);
        return p;
    }

    public static View spacer(Context c, int w, int h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, w), dp(c, h)));
        return v;
    }

    public static void margins(View v, int l, int t, int r, int b) {
        if (v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            Context c = v.getContext();
            p.leftMargin = dp(c, l);
            p.topMargin = dp(c, t);
            p.rightMargin = dp(c, r);
            p.bottomMargin = dp(c, b);
            v.setLayoutParams(p);
        }
    }
}
