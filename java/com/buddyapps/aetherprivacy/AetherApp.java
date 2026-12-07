package com.buddyapps.aetherprivacy;

import android.app.Application;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;

/**
 * Shows what went wrong instead of dying silently: any uncaught exception is written to a
 * file and displayed in {@link CrashActivity}, so the trace can be copied and sent on.
 */
public class AetherApp extends Application {

    private static final String TAG = "AetherPrivacy";
    private static final String CRASH_FILE = "last-crash.txt";

    private long lastCrashAt;
    private boolean crashScreenShown;

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                handle(error);
                if (previous != null) previous.uncaughtException(thread, error);
            }
        });
    }

    private void handle(Throwable error) {
        String trace = describe(error);
        Log.e(TAG, "Uncaught exception", error);
        writeToFile(trace);

        long now = SystemClock.elapsedRealtime();
        boolean looping = crashScreenShown && now - lastCrashAt < 2500L;
        lastCrashAt = now;
        if (looping) return;
        crashScreenShown = true;

        try {
            Intent i = new Intent(this, CrashActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra(CrashActivity.EXTRA_TRACE, trace);
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private static String describe(Throwable error) {
        StringBuilder sb = new StringBuilder();
        sb.append(error.toString()).append('\n');
        for (StackTraceElement e : error.getStackTrace()) {
            sb.append("    at ").append(e).append('\n');
        }
        Throwable cause = error.getCause();
        int depth = 0;
        while (cause != null && depth < 4) {
            sb.append("Caused by: ").append(cause.toString()).append('\n');
            for (StackTraceElement e : cause.getStackTrace()) {
                sb.append("    at ").append(e).append('\n');
            }
            cause = cause.getCause();
            depth++;
        }
        return sb.toString();
    }

    private void writeToFile(String trace) {
        try {
            File dir = getExternalFilesDir(null);
            if (dir == null) dir = getFilesDir();
            if (dir == null) return;
            File f = new File(dir, CRASH_FILE);
            Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8");
            try {
                w.write(trace);
            } finally {
                w.close();
            }
        } catch (Throwable ignored) {
        }
    }
}
