package com.nice.mm.core.config;

import com.nice.mm.core.feature.AutoRedPacketSettings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Map;

/** Read-only compatibility for wish settings removed in 1.0.26; never registers live settings. */
final class RetiredPaymentSettings {
    private static final String PREFIX = AutoRedPacketSettings.ID + ".";
    private static final Map<String, Class<?>> WISH_TYPES = Map.of(
            PREFIX + "hb_wish_enable", Boolean.class,
            PREFIX + "hb_wish_text", String.class,
            PREFIX + "hb_wish_random", Boolean.class,
            PREFIX + "hb_wish_templates", String.class);

    private RetiredPaymentSettings() { }

    /** Only a current payment schema may discard these exact, previously valid fields. */
    static void discard(ConfigSchema schema, Map<String, Object> values) throws IOException {
        Object rawPresence = values.get(AutoRedPacketSettings.PRESENT.id());
        boolean retiredPresent = rawPresence instanceof String text && text.contains("hb_wish_");
        boolean retiredValues = false;
        for (String id : WISH_TYPES.keySet()) retiredValues |= values.containsKey(id);
        if (!retiredValues && !retiredPresent) return;

        boolean paymentRegistered = false;
        for (SettingKey<?> key : schema.keys()) {
            if (key.id().equals(AutoRedPacketSettings.PRESENT.id())) paymentRegistered = true;
            if (WISH_TYPES.containsKey(key.id()))
                return; // A caller explicitly validating an older schema keeps its original semantics.
        }
        if (!paymentRegistered) return;

        for (var entry : WISH_TYPES.entrySet()) {
            String id = entry.getKey();
            if (!values.containsKey(id)) continue;
            Object value = values.get(id);
            if (!entry.getValue().isInstance(value)
                    || (value instanceof String text && (text.length() > 4096 || text.indexOf(0) >= 0)))
                throw new IOException("Invalid retired payment setting");
            values.remove(id);
        }

        if (!(rawPresence instanceof String text)) return; // The schema rejects incorrect scalar types below.
        if (!AutoRedPacketSettings.PRESENT.accepts(text))
            throw new IOException("Invalid payment presence");
        if (!retiredPresent) return;
        String[] sources = text.split(",", -1);

        var retained = new ArrayList<String>(sources.length);
        for (String source : sources) {
            if (WISH_TYPES.containsKey(PREFIX + source)) continue;
            SettingKey<?> key = AutoRedPacketSettings.BY_SOURCE_KEY.get(source);
            if (key == null || key.backupPolicy() != BackupPolicy.INCLUDE)
                throw new IOException("Invalid payment presence key");
            retained.add(source);
        }
        values.put(AutoRedPacketSettings.PRESENT.id(), String.join(",", retained));
    }
}
