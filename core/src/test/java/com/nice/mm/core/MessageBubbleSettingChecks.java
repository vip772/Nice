package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.MessageBubbleSettings;
import com.nice.mm.core.feature.MessageBubbleSettings.Kind;
import com.nice.mm.core.feature.MessageBubbleSettings.Slot;
import java.util.*;

/** Leaf-model checks only; the feature is deliberately not registered before runtime completion. */
public final class MessageBubbleSettingChecks {
    static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(Slot.values().length == 14); // Exercise slot-first static initialization too.
        check(MessageBubbleSettings.ALL_SETTINGS.size() == 16);
        check(!MessageBubbleSettings.ENABLED.defaultValue());
        check(!MessageBubbleSettings.SEPARATE_DARK_MODE.defaultValue());
        Set<String> names = new HashSet<>(), keys = new HashSet<>();
        String media = "nice-media:" + "a".repeat(64) + ".png";
        for (Slot slot : Slot.values()) {
            check(names.add(slot.sourceFileName()) && keys.add(slot.setting().id()));
            check(slot.setting().backupPolicy() == BackupPolicy.INCLUDE);
            check(slot.setting().accepts("") && slot.setting().accepts(media));
            for (String bad : List.of("/sdcard/test.png", "content://untrusted", "nice-media:../a",
                    "nice-media:" + "A".repeat(64) + ".png", media + "/x", media + ".bak"))
                check(!slot.setting().accepts(bad));
        }
        for (Kind kind : Kind.values()) for (boolean outgoing : new boolean[]{false, true})
            for (boolean dark : new boolean[]{false, true}) for (boolean separate : new boolean[]{false, true}) {
                var candidates = MessageBubbleSettings.candidates(kind, outgoing, dark, separate);
                check(candidates.size() == (dark && separate ? 2 : 1));
                check(candidates.get(0) == MessageBubbleSettings.resolve(kind, outgoing, dark && separate));
                for (Slot slot : candidates) check(slot.kind() == kind &&
                        (kind == Kind.SYSTEM || slot.outgoing() == outgoing));
                if (candidates.size() == 2) check(!candidates.get(1).dark());
            }
        check(MessageBubbleSettings.resolve(Kind.SYSTEM, true, false) == Slot.SYSTEM_LIGHT);
        var schema = new ConfigSchema(MessageBubbleSettings.ALL_SETTINGS);
        Map<String,Object> values = new LinkedHashMap<>();
        for (var key : MessageBubbleSettings.ALL_SETTINGS) values.put(key.id(), key.defaultValue());
        values.put(MessageBubbleSettings.ENABLED.id(), true);
        values.put(MessageBubbleSettings.SEPARATE_DARK_MODE.id(), true);
        for (Slot slot : Slot.values()) values.put(slot.setting().id(), media);
        check(ConfigCodec.decode(schema, ConfigCodec.encode(schema, values, true), true).equals(values));
        check(MessageBubbleSettings.MAX_FILE_BYTES == 32L * 1024 * 1024);
        check(MessageBubbleSettings.MAX_DIMENSION == 2048 && MessageBubbleSettings.MAX_PIXELS == 2_000_000L);
        System.out.println("PASS leaf bubble model: 14 source slots, 16 INCLUDE settings, default-off, all 32 mode/direction/category combinations, same-kind fallback and config binary round-trip");
        System.out.println("Boundary: not attachment archive, feature registration, Hook installation, UI or device acceptance");
    }
}