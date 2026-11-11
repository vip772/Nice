package com.nice.mm.runtime.config;

import android.os.Bundle;
import com.nice.mm.core.feature.PaymentConfigMutation;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Restricted host transaction transport; master switch and user settings are never host-writable. */
public final class PaymentConfigProtocol {
    public static final String METHOD = "payment-update";
    private PaymentConfigProtocol() { }

    public record Request(Map<String, Object> expected, Map<String, Object> changes) { }

    public static Bundle encode(Map<String, ?> expected, Map<String, ?> changes) {
        Bundle result = new Bundle();
        result.putBundle("expected", fields(expected, com.nice.mm.core.feature.AutoRedPacketSettings.BY_SOURCE_KEY.size()));
        result.putBundle("changes", fields(changes, PaymentConfigMutation.MAX_HOST_FIELDS));
        decode(result); // Enforce the same allowlist and bounds on both sides of IPC.
        return result;
    }

    private static Bundle fields(Map<String, ?> values, int limit) {
        if (values.size() > limit) throw new IllegalArgumentException("Too many payment fields");
        Bundle result = new Bundle();
        for (Map.Entry<String, ?> entry : values.entrySet()) {
            Object value = entry.getValue();
            if (value == null || value instanceof String) result.putString(entry.getKey(), (String) value);
            else if (value instanceof Boolean flag) result.putBoolean(entry.getKey(), flag);
            else if (value instanceof Integer number) result.putInt(entry.getKey(), number);
            else throw new IllegalArgumentException("Invalid payment transport type");
        }
        return result;
    }

    public static Request decode(Bundle extras) {
        if (extras == null || extras.size() != 2 || !extras.containsKey("expected") ||
                !extras.containsKey("changes")) throw new IllegalArgumentException("Invalid payment request");
        Bundle expected = extras.getBundle("expected");
        Bundle changes = extras.getBundle("changes");
        if (expected == null || changes == null || changes.isEmpty() || changes.size() > PaymentConfigMutation.MAX_HOST_FIELDS ||
                !expected.keySet().containsAll(changes.keySet()) ||
                expected.size() > com.nice.mm.core.feature.AutoRedPacketSettings.BY_SOURCE_KEY.size())
            throw new IllegalArgumentException("Invalid payment transaction");
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        for (String key : expected.keySet()) before.put(key, value(expected, key));
        for (String key : changes.keySet()) after.put(key, value(changes, key));
        PaymentConfigMutation.validateHost(before, after);
        // Map.copyOf rejects null, but null is the intentional absent-preference expectation.
        return new Request(Collections.unmodifiableMap(before), Map.copyOf(after));
    }

    @SuppressWarnings("deprecation")
    private static Object value(Bundle bundle, String key) { return bundle.get(key); }
}
