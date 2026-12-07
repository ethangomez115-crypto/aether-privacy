package com.buddyapps.aetherprivacy;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/** Restores the shield after a reboot or an app update when the user enabled that option. */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        Prefs prefs = Prefs.load(context);
        if (!prefs.boot) return;
        if (!Settings.canDrawOverlays(context)) return;
        Intent service = new Intent(context, PrivacyService.class)
                .setAction(PrivacyService.ACTION_START);
        context.startForegroundService(service);
    }
}
