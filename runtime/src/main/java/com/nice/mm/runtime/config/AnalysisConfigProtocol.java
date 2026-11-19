package com.nice.mm.runtime.config;

import android.os.Bundle;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.ConversationAnalysisSettings;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Field-level compare-and-merge; only existing AI settings are writable by this popup. */
public final class AnalysisConfigProtocol {
    public static final String METHOD = "conversation-analysis-update";
    public static final List<SettingKey<?>> KEYS = ConversationAnalysisSettings.ALL_SETTINGS.stream()
            .filter(key -> key != ConversationAnalysisSettings.ENABLED).toList();
    public record Request(Map<String,Object> expected, Map<String,Object> changes) {
        public Request {
            if (expected == null || changes == null || changes.isEmpty() || changes.size() > KEYS.size()
                    || !expected.keySet().equals(changes.keySet())) throw new IllegalArgumentException("Analysis fields");
            for (var entry : changes.entrySet()) {
                var key = KEYS.stream().filter(value -> value.id().equals(entry.getKey())).findFirst().orElse(null);
                Object value = entry.getValue();
                if (key == null || !key.accepts(expected.get(entry.getKey())) || !key.accepts(value)
                        || value instanceof String text && text.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException("Invalid analysis setting");
            }
            expected = Map.copyOf(expected); changes = Map.copyOf(changes);
        }
    }
    private AnalysisConfigProtocol() { }

    @SuppressWarnings("deprecation")
    public static Request decode(Bundle request) {
        if (request == null || request.size() != 2) throw new IllegalArgumentException("Analysis request");
        Bundle expected = request.getBundle("expected"), changes = request.getBundle("changes");
        if (expected == null || changes == null || changes.isEmpty() || changes.size() > KEYS.size()
                || !expected.keySet().equals(changes.keySet())) throw new IllegalArgumentException("Analysis fields");
        var before = new HashMap<String,Object>();
        var patch = new HashMap<String,Object>();
        for (String id : changes.keySet()) {
            before.put(id, expected.get(id)); patch.put(id, changes.get(id));
        }
        return new Request(Map.copyOf(before), Map.copyOf(patch));
    }

    /** Returns null on conflict and never mutates the supplied committed map. */
    public static Map<String,Object> apply(Map<String,Object> current, Request request) {
        for (var entry : request.expected().entrySet())
            if (!Objects.equals(current.get(entry.getKey()), entry.getValue())) return null;
        var next = new TreeMap<>(current);
        next.putAll(request.changes());
        return next;
    }

    public static Bundle snapshot(Map<String,Object> values) {
        var result = new Bundle();
        for (var key : ConversationAnalysisSettings.ALL_SETTINGS) {
            Object value = values.getOrDefault(key.id(), key.defaultValue());
            if (value instanceof String text) result.putString(key.id(), text);
            else if (value instanceof Integer number) result.putInt(key.id(), number);
            else if (value instanceof Boolean flag) result.putBoolean(key.id(), flag);
        }
        return result;
    }
}
