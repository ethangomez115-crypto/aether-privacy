package com.buddyapps.aetherprivacy;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Fallback screen that turns a crash into readable text the user can copy or share.
 * Deliberately plain: no shared theme, no custom views, nothing that can fail again.
 */
public class CrashActivity extends Activity {

    public static final String EXTRA_TRACE = "com.buddyapps.aetherprivacy.extra.TRACE";

    private String trace = "No trace";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String extra = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_TRACE);
        if (extra != null && extra.length() > 0) trace = extra;

        int pad = Math.round(20 * getResources().getDisplayMetrics().density);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF08040F);
        col.setPadding(pad, pad * 2, pad, pad);

        TextView title = new TextView(this);
        title.setText("ÆTHER PRIVACY stopped");
        title.setTextColor(0xFFFF7A99);
        title.setTextSize(19f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        col.addView(title);

        TextView hint = new TextView(this);
        hint.setText("The details below are what went wrong. Copy them and send them to Buddy.");
        hint.setTextColor(0xFFB9AED0);
        hint.setTextSize(13f);
        hint.setPadding(0, pad / 2, 0, pad / 2);
        col.addView(hint);

        TextView body = new TextView(this);
        body.setText(trace);
        body.setTextColor(0xFFE9E2FF);
        body.setTextSize(10.5f);
        body.setTypeface(Typeface.MONOSPACE);
        body.setPadding(pad / 2, pad / 2, pad / 2, pad / 2);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF100A1C);
        scroll.addView(body);
        col.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);

        Button copy = new Button(this);
        copy.setText("Copy");
        copy.setAllCaps(false);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Aether crash", trace));
                    Toast.makeText(CrashActivity.this, "Copied", Toast.LENGTH_SHORT).show();
                }
            }
        });
        buttons.addView(copy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button share = new Button(this);
        share.setText("Share");
        share.setAllCaps(false);
        share.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "ÆTHER PRIVACY crash report")
                        .putExtra(Intent.EXTRA_TEXT, trace);
                startActivity(Intent.createChooser(i, "Send crash details"));
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = pad / 2;
        buttons.addView(share, slp);

        Button close = new Button(this);
        close.setText("Close");
        close.setAllCaps(false);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = pad / 2;
        buttons.addView(close, clp);

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = pad / 2;
        col.addView(buttons, blp);

        setContentView(col);
    }
}
