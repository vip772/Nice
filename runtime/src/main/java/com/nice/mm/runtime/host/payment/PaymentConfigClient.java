package com.nice.mm.runtime.host.payment;

import android.content.ContentResolver;
import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.config.ConfigStore;
import com.nice.mm.runtime.config.PaymentConfigProtocol;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/** Worker-only persistence acknowledgement. Queue acceptance is never reported as commit success. */
public final class PaymentConfigClient {
    public enum Result { COMMITTED, CONFLICT, REFUSED, CLOSED, UNKNOWN }
    private final FeatureContext feature;
    private final ContentResolver resolver;
    private String epoch;

    public PaymentConfigClient(FeatureContext feature, Context hostContext) {
        this.feature = feature;
        resolver = hostContext.getApplicationContext().getContentResolver();
    }

    private void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new RejectedExecutionException("Payment IPC requires worker");
    }
    public boolean recordCounter(String identity, boolean success) {
        requireWorker();
        com.nice.mm.core.feature.PaymentStatistics.validateIdentity(identity);
        if (!feature.isActive()) return false;
        Bundle request = new Bundle();
        request.putString("identity", identity);
        if (epoch == null) throw new IllegalStateException("Payment epoch uninitialized");
        request.putString("epoch", epoch);
        request.putBoolean("success", success);
        Bundle reply = resolver.call(ConfigStore.URI, "payment-counter", null, request);
        return feature.isActive() && reply != null && reply.getBoolean("ok", false);
    }
    public boolean recordAmount(String identity, int fen) {
        requireWorker();
        com.nice.mm.core.feature.PaymentStatistics.validateIdentity(identity);
        if (fen <= 0) throw new IllegalArgumentException("Invalid amount");
        if (!feature.isActive()) return false;
        Bundle request = new Bundle();
        request.putString("identity", identity);
        if (epoch == null) throw new IllegalStateException("Payment epoch uninitialized");
        request.putString("epoch", epoch);
        request.putInt("fen", fen);
        Bundle reply = resolver.call(ConfigStore.URI, "payment-amount", null, request);
        return feature.isActive() && reply != null && reply.getBoolean("ok", false);
    }
    public boolean hasAmount(String identity) {
        requireWorker();
        com.nice.mm.core.feature.PaymentStatistics.validateIdentity(identity);
        if (!feature.isActive()) return false;
        Bundle reply = resolver.call(ConfigStore.URI, "payment-has-amount", identity, null);
        if (!feature.isActive()) return false;
        if (reply == null || !reply.getBoolean("ok", false))
            throw new IllegalStateException("Amount lookup unavailable");
        return reply.getBoolean("known", false);
    }
    /** Worker-only fresh local configuration, including excluded-from-backup runtime fields. */
    public com.nice.mm.core.feature.PaymentSettingSnapshot read() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new RejectedExecutionException("Payment IPC requires worker");
        if (!feature.isActive()) return null;
        Bundle reply = resolver.call(ConfigStore.URI, "payment-snapshot", null, null);
        if (!feature.isActive() || reply == null || !reply.getBoolean("ok", false)) return null;
        String token = reply.getString("epoch");
        if (token == null || token.length() != 36) throw new IllegalStateException("Payment epoch invalid");
        // Never rebind old captured operations to a reset database. Reinstallation opens a new client.
        if (epoch != null && !epoch.equals(token)) throw new RejectedExecutionException("Payment storage reset; reinstall required");
        byte[] bytes = reply.getByteArray("config");
        if (bytes == null) return null;
        try {
            var values = com.nice.mm.core.config.ConfigCodec.decode(ConfigStore.SCHEMA, bytes, false);
            if (!feature.isActive()) return null;
            epoch = token;
            return com.nice.mm.core.feature.AutoRedPacketSettings.snapshot(values);
        } catch (java.io.IOException invalid) {
            throw new IllegalStateException("Invalid payment configuration", invalid);
        }
    }

    /** Run through FeatureContext.submit; never invoke synchronously in a Hook or on the UI thread. */
    public Result commit(Map<String, ?> expected, Map<String, ?> changes) {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new RejectedExecutionException("Payment IPC requires worker");
        if (!feature.isActive()) return Result.CLOSED;
        Bundle request = PaymentConfigProtocol.encode(expected, changes);
        if (!feature.isActive()) return Result.CLOSED;
        Bundle reply = resolver.call(ConfigStore.URI, PaymentConfigProtocol.METHOD, null, request);
        // IPC already in flight cannot be undone. Do not apply its reply to a closed generation.
        if (!feature.isActive()) return Result.CLOSED;
        if (reply == null) return Result.UNKNOWN;
        if (reply.getBoolean("ok", false)) return Result.COMMITTED;
        return reply.getBoolean("conflict", false) ? Result.CONFLICT : Result.REFUSED;
    }
}