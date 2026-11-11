package com.nice.mm.core.feature;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Immutable installation-time values with source preference absence semantics. */
public final class PaymentSettingSnapshot {
    private final Map<String, Object> values;
    private final Set<String> present;
    public PaymentSettingSnapshot(Map<String, ?> values, Set<String> present) {
        Objects.requireNonNull(values);
        Objects.requireNonNull(present);
        for (Map.Entry<String, ?> item : values.entrySet()) {
            if (!item.getKey().startsWith("hb_") || !(item.getValue() instanceof Boolean ||
                    item.getValue() instanceof Integer || item.getValue() instanceof String))
                throw new IllegalArgumentException("Invalid payment value");
        }
        if (!values.keySet().containsAll(present))
            throw new IllegalArgumentException("Present payment setting has no value");
        this.values = Map.copyOf(values);
        this.present = Set.copyOf(present);
    }
    public boolean contains(String key) { return present.contains(key); }
    /** Null means absent, including a schema default which has never been explicitly written. */
    public Object explicitValue(String key) { return contains(key) ? values.get(key) : null; }
    public boolean getBoolean(String key, boolean fallback) { return read(key, Boolean.class, fallback); }
    public int getInt(String key, int fallback) { return read(key, Integer.class, fallback); }
    public String getString(String key, String fallback) { return read(key, String.class, fallback); }
    private <T> T read(String key, Class<T> type, T fallback) {
        if (!contains(key)) return fallback;
        Object value = values.get(key);
        return type.isInstance(value) ? type.cast(value) : fallback;
    }
}
