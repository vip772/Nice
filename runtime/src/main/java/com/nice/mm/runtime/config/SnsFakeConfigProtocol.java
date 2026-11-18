package com.nice.mm.runtime.config;

import android.os.Bundle;
import com.nice.mm.core.feature.SnsFakeSettings;
import java.util.Map;
import java.util.TreeMap;

/** A record and cleanup acknowledgement commit against the same feature snapshot. */
public final class SnsFakeConfigProtocol {
    public static final String METHOD = "sns-fake-update";
    public record Request(String feature, String before, String after, boolean enabled, int token, boolean acknowledge) { }
    @SuppressWarnings("deprecation")
    public static Request decode(Bundle data) {
        if (data == null || data.size() != 6 || !(data.get("before") instanceof String) ||
                !(data.get("after") instanceof String) || !(data.get("enabled") instanceof Boolean) ||
                !(data.get("token") instanceof Integer) || !(data.get("acknowledge") instanceof Boolean) ||
                !(data.get("feature") instanceof String)) throw new IllegalArgumentException("Invalid moments transaction");
        var request = new Request(data.getString("feature"), data.getString("before"), data.getString("after"),
                data.getBoolean("enabled"), data.getInt("token"), data.getBoolean("acknowledge"));
        var keys = SnsFakeSettings.keys(request.feature());
        if (!keys.records().accepts(request.before()) || !keys.records().accepts(request.after()) || request.token() < 0)
            throw new IllegalArgumentException("Moments transaction capacity");
        return request;
    }
    public static Map<String,Object> apply(Map<String,Object> current, Request request) {
        var keys = SnsFakeSettings.keys(request.feature());
        if (!request.before().equals(current.get(keys.records().id())) ||
                !Boolean.valueOf(request.enabled()).equals(current.get(keys.enabled().id())) ||
                !Integer.valueOf(request.token()).equals(current.get(keys.clear().id()))) return null;
        var next = new TreeMap<>(current);
        next.put(keys.records().id(), request.after());
        if (request.acknowledge()) next.put(keys.clear().id(), 0);
        return next;
    }
    private SnsFakeConfigProtocol() { }
}
