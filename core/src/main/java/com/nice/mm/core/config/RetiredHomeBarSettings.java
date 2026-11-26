package com.nice.mm.core.config;

import com.nice.mm.core.feature.FloatingHomeBarSettings;
import java.io.IOException;
import java.util.Map;

/** Read-only compatibility for home-bar page-order/visibility fields removed from the live schema. */
final class RetiredHomeBarSettings {
    private static final String PREFIX = FloatingHomeBarSettings.ID + ".";
    private static final Map<String, Boolean> SEQUENCES = Map.of(
            PREFIX + "tab_order", true,
            PREFIX + "enabled_tabs", false);

    private RetiredHomeBarSettings() { }

    /** Current schemas discard only the exact former keys; old schemas retaining them stay readable. */
    static void discard(ConfigSchema schema, Map<String, Object> values) throws IOException {
        boolean currentHomeBar = schema.keys().stream()
                .anyMatch(key -> key.id().equals(FloatingHomeBarSettings.ENABLED.id()));
        if (!currentHomeBar) return;
        for (String id : SEQUENCES.keySet()) {
            if (schema.keys().stream().anyMatch(key -> key.id().equals(id))) return;
        }
        for (String id : SEQUENCES.keySet()) {
            if (!values.containsKey(id)) continue;
            Object value = values.get(id);
            if (!(value instanceof String text) || !validSequence(text, SEQUENCES.get(id)))
                throw new IOException("Invalid retired home-bar page setting");
            values.remove(id);
        }
    }

    private static boolean validSequence(String value, boolean complete) {
        if (value.length() > 7 || value.isEmpty() && complete) return false;
        if (value.isEmpty()) return true;
        String[] tokens = value.split(",", -1);
        if (complete && tokens.length != 4) return false;
        int seen = 0;
        for (String token : tokens) {
            if (token.length() != 1 || token.charAt(0) < '0' || token.charAt(0) > '3') return false;
            int mask = 1 << (token.charAt(0) - '0');
            if ((seen & mask) != 0) return false;
            seen |= mask;
        }
        return !complete || seen == 0b1111;
    }
}
