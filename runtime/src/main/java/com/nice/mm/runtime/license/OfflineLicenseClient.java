package com.nice.mm.runtime.license;

import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import com.nice.mm.core.license.OfflineLicenseDeadline;
import com.nice.mm.runtime.config.ConfigStore;

/** Worker-only restricted IPC helper; malformed replies and transport failures deny access. */
public final class OfflineLicenseClient {
    public static final int MAX_CODE_CHARS = 1400;
    private OfflineLicenseClient() { }
    public record Status(boolean authorized, long expiresAtMillis, long deadlineElapsedMillis,
                         String deviceId, String failure, long activatedAtMillis) { }

    public static Status read(Context context) {
        long started = SystemClock.elapsedRealtime();
        Bundle reply = context.getContentResolver().call(ConfigStore.URI, "license-status", null, null);
        return parse(reply, false, started);
    }
    public static Status install(Context context, String code) {
        if (code == null || code.isBlank() || code.length() > MAX_CODE_CHARS) throw new IllegalArgumentException("Invalid license");
        Bundle request = new Bundle(); request.putString("code", code);
        long started = SystemClock.elapsedRealtime();
        Bundle reply = context.getContentResolver().call(ConfigStore.URI, "license-install", null, request);
        Status status = parse(reply, true, started);
        if (!status.authorized()) throw new IllegalArgumentException("License rejected");
        return status;
    }
    private static Status parse(Bundle reply, boolean requireDevice, long started) {
        if (reply == null || !reply.getBoolean("ok") || reply.getInt("licenseProtocol", -1) != 1)
            throw new IllegalStateException("License authority unavailable");
        boolean authorized = reply.getBoolean("authorized");
        long expires = reply.getLong("expiresAt", 0L);
        long verified = reply.getLong("verifiedAt", 0L);
        String device = reply.getString("deviceId", "");
        String failure = reply.getString("failure", authorized ? "NONE" : "UNAVAILABLE");
        if (verified <= 0L || authorized && expires <= verified
                || !device.isEmpty() && !device.matches("[0-9a-f]{64}")
                || requireDevice && !device.matches("[0-9a-f]{64}"))
            throw new IllegalStateException("Malformed license authority response");
        // A delayed IPC reply or UI dispatch must not extend the remaining lifetime.
        long deadline = OfflineLicenseDeadline.elapsedDeadline(authorized, expires, verified, started);
        long activatedAt = reply.getLong("activatedAt", 0L);
        if (!authorized || activatedAt < 0 || activatedAt > verified) activatedAt = 0L;
        return new Status(authorized, expires, deadline, device, failure, activatedAt);
    }
}
