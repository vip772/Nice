package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.HashMap;
import java.util.Map;

/** Real schema, persistence, complete result/mode backups and previous Nice schema migration. */
public final class GameEmojiSettingChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(GameEmojiSettings.ID)).findFirst().orElseThrow();
        check(!definition.enabledIn(schema.defaults()));
        check(FeatureCatalog.search("筛子猜拳").stream().anyMatch(e -> e.id().equals(definition.id())));
        check(FeatureCatalog.search("骰子").stream().anyMatch(e -> e.id().equals(definition.id())));
        check(definition.route().equals("game-emoji"));
        check(!GameEmojiSettings.DICE_RESULT.accepts(0) && !GameEmojiSettings.DICE_RESULT.accepts(7));
        check(!GameEmojiSettings.RPS_RESULT.accepts(0) && !GameEmojiSettings.RPS_RESULT.accepts(4));
        for (var key : GameEmojiSettings.ALL_SETTINGS) check(key.backupPolicy() == BackupPolicy.INCLUDE);
        for (int modes = 0; modes < 4; modes++) for (int dice = 1; dice <= 6; dice++) for (int rps = 1; rps <= 3; rps++) {
            var values = new HashMap<String, Object>(schema.defaults());
            values.put(GameEmojiSettings.FIXED_RESULT.id(), (modes & 1) != 0);
            values.put(GameEmojiSettings.PICK_BEFORE_SEND.id(), (modes & 2) != 0);
            values.put(GameEmojiSettings.DICE_RESULT.id(), dice);
            values.put(GameEmojiSettings.RPS_RESULT.id(), rps);
            check(definition.enabledIn(values) == (modes != 0));
            for (boolean backup : new boolean[]{false, true}) {
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                for (var key : GameEmojiSettings.ALL_SETTINGS) check(restored.get(key.id()).equals(values.get(key.id())));
                check(FeatureCatalog.enabled(schema, restored).stream().filter(e -> e.id().equals(definition.id())).count() == (modes == 0 ? 0 : 1));
            }
        }
        var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(definition.id())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, Map.of(), backup), backup);
            check(!definition.enabledIn(restored));
            check(restored.get(GameEmojiSettings.DICE_RESULT.id()).equals(1));
            check(restored.get(GameEmojiSettings.RPS_RESULT.id()).equals(1));
        }
        System.out.println("PASS game result default-off activation/count/search, all 72 mode/result combinations, full persistence/backup and previous Nice schema migration");
    }
}