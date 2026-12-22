package com.nice.mm.runtime.config;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Re-establish the same read grant once on Nice replacement, before the next host start. */
public final class ConfigUpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))
            ConfigConnectionReceiver.grantHostRead(context);
    }
}
