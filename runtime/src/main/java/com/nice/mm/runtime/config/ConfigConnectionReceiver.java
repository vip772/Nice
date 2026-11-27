package com.nice.mm.runtime.config;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.ResultReceiver;
/** Explicit startup handshake; grants only the fixed supported host, never the caller. */
public final class ConfigConnectionReceiver extends BroadcastReceiver {
    public static final String REPLY = "com.nice.mm.CONFIG_READY";
    /** Reuse only an existing Android read grant; never bypass provider or package validation. */
    public static boolean connectIfGranted(Context context, java.util.function.BooleanSupplier connect) {
        if (context.checkUriPermission(ConfigStore.URI, android.os.Process.myPid(), android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            return false;
        return connect.getAsBoolean();
    }
    @Override @SuppressWarnings("deprecation") public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        ResultReceiver reply = intent.getParcelableExtra(REPLY);
        int result = 1;
        try {
            context.grantUriPermission("com.tencent.mm", ConfigStore.URI, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            result = 0;
        } catch (RuntimeException ignored) { /* Host reports a bounded connection error. */ }
        if (isOrderedBroadcast()) setResultCode(result);
        if (reply != null) reply.send(result, null);
    }
}