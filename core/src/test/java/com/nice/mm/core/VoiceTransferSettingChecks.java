package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;

/** Production schema and backup preserve every combination of the two independent switches and the retired key. */
public final class VoiceTransferSettingChecks {
    private static final String RETIRED = "chat_voice_save.enabled";
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var keys = List.of(MultiVoiceForwardSettings.ENABLED, MultiVoiceMergeSettings.ENABLED);
        var ids = keys.stream().map(SettingKey::featureId).collect(java.util.stream.Collectors.toSet());
        for (var key : keys) {
            check(Boolean.FALSE.equals(schema.defaults().get(key.id())), "Default off");
            check(key.backupPolicy() == BackupPolicy.INCLUDE, "Backed up");
        }
        var retired = schema.keys().stream().filter(key -> key.id().equals(RETIRED)).findFirst().orElseThrow();
        check(retired.type() == Boolean.class && Boolean.FALSE.equals(retired.defaultValue()) &&
                retired.backupPolicy() == BackupPolicy.INCLUDE, "Retired field keeps its exact previous storage contract");
        check(FeatureCatalog.all().stream().noneMatch(e -> e.id().equals("chat_voice_save") || e.route().equals("chat-voice-save")) &&
                FeatureCatalog.search("聊天语音保存").isEmpty(), "Removed from routes and search");
        var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !ids.contains(d.id())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, old.defaults(), backup), backup);
            for (var key : keys) check(Boolean.FALSE.equals(migrated.get(key.id())), "Old backup defaults off");
            for (int bits = 0; bits < 8; bits++) {
                var values = new HashMap<String, Object>(schema.defaults());
                values.put(RETIRED, (bits & 4) != 0);
                values.put(VoiceToTextSettings.CHATS.id(), "friend|room@chatroom");
                values.put(FakeVoiceDurationSettings.SECONDS.id(), 60);
                for (int i = 0; i < keys.size(); i++) values.put(keys.get(i).id(), (bits & (1 << i)) != 0);
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                for (var key : keys) check(restored.get(key.id()).equals(values.get(key.id())), "Independent backup round trip");
                check(restored.get(VoiceToTextSettings.CHATS.id()).equals("friend|room@chatroom"), "Existing scope retained");
                check(restored.get(FakeVoiceDurationSettings.SECONDS.id()).equals(60), "Existing duration retained");
                var enabled = FeatureCatalog.enabled(schema, restored);
                check(restored.get(RETIRED).equals(values.get(RETIRED)), "Retired flag preserved on disk and in backup");
                check(enabled.stream().filter(e -> ids.contains(e.id())).count() == Integer.bitCount(bits & 3) &&
                        enabled.stream().noneMatch(e -> e.id().equals("chat_voice_save")), "Retired true flag cannot activate anything");
            }
        }
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.features() == 67 && FeatureCatalog.count(FeatureCategory.CHAT) == 25, "Catalog membership");
        for (var d : FeatureDefinitions.all()) if (ids.contains(d.id())) {
            check(d.category() == FeatureCategory.CHAT && d.processes().equals(Set.of("com.tencent.mm")), "Host scope");
            check(d.versions().equals(Set.of(3180L)), "Host version");
            check(FeatureCatalog.search(d.title()).stream().anyMatch(e -> e.id().equals(d.id())), "Search route");
        }
        check(!plan.modifyingPartitions().containsKey("chat_voice_save") &&
                !plan.partitions(FeatureBudget::cacheBytes).containsKey("chat_voice_save"), "No retired resource partition");
        check(plan.modifyingPartitions().get("forward_menu_sharing") == 11, "Three reviewed native targets added");
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES, "Global admission");
        System.out.println("PASS two voice transfers and retired flag: all eight stored combinations, no retired route/search/activation/partition, persistence and backup");
    }
}
