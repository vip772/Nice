package com.nice.mm.runtime.config;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.ResultReceiver;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
/** Explicit startup handshake; grants only the fixed supported host, never the caller. */
public final class ConfigConnectionReceiver extends BroadcastReceiver {
    public static final String REPLY = "com.nice.mm.CONFIG_READY";
    /** Ask Android about the current process only; the provider still validates its caller. */
    public static boolean hasReadGrant(Context context) {
        return context.checkUriPermission(ConfigStore.URI, android.os.Process.myPid(), android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    /** The ordered completion also covers an unavailable receiver or a missing explicit reply. */
    public static void requestReadGrant(Context context, IntConsumer onComplete) {
        // Called only on the runtime control worker. A visible provider can grant access even
        // when another app cannot start the broadcast receiver on this device.
        if (connectProvider(context)) {
            onComplete.accept(0);
            return;
        }
        AtomicBoolean delivered = new AtomicBoolean();
        IntConsumer complete = result -> {
            if (delivered.compareAndSet(false, true)) onComplete.accept(result);
        };
        try {
            ResultReceiver callback = new ResultReceiver(null) {
                @Override protected void onReceiveResult(int result, Bundle data) { complete.accept(result); }
            };
            Intent intent = new Intent();
            intent.setComponent(new ComponentName("com.nice.mm", "com.nice.mm.runtime.config.ConfigConnectionReceiver"));
            intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND);
            intent.putExtra(REPLY, ReceiverTransport.remote(callback));
            context.sendOrderedBroadcast(intent, null, new BroadcastReceiver() {
                @Override public void onReceive(Context ignored, Intent request) { complete.accept(getResultCode()); }
            }, null, 1, null, null);
        } catch (RuntimeException failure) { complete.accept(1); }
    }
    private static boolean connectProvider(Context context) {
        try {
            Bundle reply = context.getContentResolver().call(ConfigStore.URI, "connect", null, null);
            return reply != null && reply.getBoolean("ok", false);
        } catch (RuntimeException unavailable) {
            return false; // Includes older Nice versions and providers hidden before the grant.
        }
    }
    static boolean grantHostRead(Context context) {
        try {
            context.grantUriPermission("com.tencent.mm", ConfigStore.URI, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
    @Override @SuppressWarnings("deprecation") public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        ResultReceiver reply = intent.getParcelableExtra(REPLY);
        int result = grantHostRead(context) ? 0 : 1;
        if (isOrderedBroadcast()) setResultCode(result);
        if (reply != null) reply.send(result, null);
    }
}