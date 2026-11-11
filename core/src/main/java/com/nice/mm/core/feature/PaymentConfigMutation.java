package com.nice.mm.core.feature;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Pure transaction logic. Persistence must read, apply and commit under its own lock. */
public final class PaymentConfigMutation {
    private static final java.util.Set<String> HOST_WRITABLE = java.util.Set.of("hb_stats_count",
            "hb_stats_amount", "hb_stats_failed", "hb_stats_today", "hb_block_new_group_known",
            "hb_rule_bindings_v1");
    public static final int MAX_HOST_FIELDS = HOST_WRITABLE.size();
    private PaymentConfigMutation() { }

    /** Validate the same restricted source-field protocol before either sending or committing IPC. */
    public static void validateHost(Map<String, ?> expected, Map<String, ?> changes) {
        if (changes.isEmpty() || changes.size() > MAX_HOST_FIELDS ||
                !expected.keySet().containsAll(changes.keySet()))
            throw new IllegalArgumentException("Invalid payment transaction");
        if (expected.size() > AutoRedPacketSettings.BY_SOURCE_KEY.size())
            throw new IllegalArgumentException("Too many payment expectations");
        for (String key : changes.keySet()) {
            var definition = AutoRedPacketSettings.BY_SOURCE_KEY.get(key);
            if (!HOST_WRITABLE.contains(key) || definition == null || !definition.accepts(changes.get(key)))
                throw new IllegalArgumentException("Invalid payment field");
        }
        for (String key : expected.keySet()) {
            var definition = AutoRedPacketSettings.BY_SOURCE_KEY.get(key);
            if (definition == null || (expected.get(key) != null && !definition.accepts(expected.get(key))))
                throw new IllegalArgumentException("Invalid payment expectation");
        }
    }
    /**
     * Compare the source values used to derive a change before merging it. An absent
     * preference differs from its schema default. A conflict leaves persistence untouched.
     * Callers must recompute from the latest snapshot; never blindly retry stale bindings.
     */
    public static Map<String, Object> apply(Map<String, ?> current,
                                            Map<String, ?> expected,
                                            Map<String, ?> changes) {
        Objects.requireNonNull(current);
        Objects.requireNonNull(expected);
        Objects.requireNonNull(changes);
        if (changes.isEmpty() || !expected.keySet().containsAll(changes.keySet()))
            throw new IllegalArgumentException("Payment transaction requires expectations");
        PaymentSettingSnapshot snapshot = AutoRedPacketSettings.snapshot(current);
        for (Map.Entry<String, ?> entry : expected.entrySet()) {
            var definition = AutoRedPacketSettings.BY_SOURCE_KEY.get(entry.getKey());
            if (definition == null || (entry.getValue() != null && !definition.accepts(entry.getValue())))
                throw new IllegalArgumentException("Invalid payment expectation");
            Object actual = snapshot.contains(entry.getKey()) ? current.get(definition.id()) : null;
            if (!Objects.equals(actual, entry.getValue()))
                throw new ConflictException();
        }
        Map<String, Object> result = new TreeMap<>(current);
        result.putAll(AutoRedPacketSettings.patch(current, changes));
        return Map.copyOf(result);
    }

    /** Deliberately contains no configuration values or user content. */
    public static final class ConflictException extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        public ConflictException() { super("Payment configuration changed"); }
    }
}
