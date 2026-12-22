package com.nice.mm.runtime.license;

import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import com.nice.mm.runtime.config.ConfigStore;
import java.io.IOException;
import java.util.concurrent.RejectedExecutionException;

/** Private authority. Host callers can only read a minimal, bounded authorization result. */
public final class OfflineLicenseProtocol {
    private OfflineLicenseProtocol() { }

    @SuppressWarnings("deprecation")
    public static Bundle call(Context context, String method, String arg, Bundle extras, boolean self)
            throws IOException {
        if (arg != null) throw new IllegalArgumentException("Unexpected license argument");
        boolean install = "license-install".equals(method);
        if (!install && !"license-status".equals(method))
            throw new IllegalArgumentException("Unsupported license method");
        if (install && !self) throw new SecurityException("Private license operation");
        String candidate = null;
        if (install) {
            if (extras == null || extras.size() != 1 || !(extras.get("code") instanceof String value)
                    || value.length() > 1400)
                throw new IllegalArgumentException("Invalid license request");
            candidate = value;
        } else if (extras != null && !extras.isEmpty()) {
            throw new IllegalArgumentException("Unexpected license request data");
        }
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new RejectedExecutionException("License storage requires worker");
        OfflineLicenseStore store = new OfflineLicenseStore(context);
        if (install) {
            store.save(candidate, System.currentTimeMillis());
            context.getContentResolver().notifyChange(ConfigStore.URI, null);
        }
        OfflineLicenseStore.Snapshot snapshot = store.snapshot(System.currentTimeMillis());
        Bundle reply = new Bundle();
        reply.putBoolean("ok", true);
        reply.putInt("licenseProtocol", 1);
        reply.putBoolean("authorized", snapshot.result().authorized());
        reply.putLong("expiresAt", snapshot.result().expiresAtMillis());
        reply.putLong("verifiedAt", snapshot.effectiveNowMillis());
        if (self) {
            reply.putLong("activatedAt", store.activatedAtMillis(snapshot));
            reply.putString("deviceId", snapshot.deviceId());
            reply.putString("failure", snapshot.result().failure().name());
        }
        return reply;
    }
}
