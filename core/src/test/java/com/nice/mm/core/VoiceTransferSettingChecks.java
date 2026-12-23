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
        panel(schema);
        hifi(schema);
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
        check(plan.features() == 69 && FeatureCatalog.count(FeatureCategory.CHAT) == 25, "Catalog membership");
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
    private static void hifi(ConfigSchema schema) throws Exception {
        var enabled = VoicePanelSettings.HIFI;
        var local = VoicePanelSettings.LOCAL_TONE;
        var music = VoicePanelSettings.MUSIC_TONE;
        var added = List.of(enabled, local, music);
        var prior = new ConfigSchema(schema.keys().stream().filter(k -> !added.contains(k)).toList());
        String manual = "5,100,100,100,100,100,0";
        check(added.stream().allMatch(k -> k.backupPolicy() == BackupPolicy.INCLUDE), "Back up both voices");
        for (int i = 0; i < 5; i++) {
            var fixed = VoiceHiFi.preset(i);
            check(fixed.equals(VoiceHiFi.parse(fixed.encode())), "Preset round trip");
        }
        check(VoiceHiFi.parse(manual).encode().equals(manual), "Canonical manual recipe");
        for (Object bad : List.of(1, true, "", "-1", "5", "6", "00", "5,0,1,2,3,101,0", "5,0,1,2,3,4,2",
                "5,00,1,2,3,4,1", "5,1,2,3,-1,4,0", manual + ","))
            check(!local.accepts(bad) && !music.accepts(bad), "Invalid tone");
        for (boolean backup : new boolean[]{false, true}) {
            var upgraded = ConfigCodec.decode(schema, ConfigCodec.encode(prior, prior.defaults(), backup), backup);
            check(Boolean.FALSE.equals(upgraded.get(enabled.id())) && "0".equals(upgraded.get(local.id())) &&
                    "2".equals(upgraded.get(music.id())), "Old panel keeps original sound");
            for (boolean on : new boolean[]{false, true}) {
                var values = new HashMap<>(schema.defaults());
                values.put(enabled.id(), on); values.put(local.id(), manual); values.put(music.id(), "3");
                var old = new HashMap<>(ConfigCodec.decode(prior, ConfigCodec.encode(schema, values, backup), backup));
                old.put(VoicePanelSettings.ENABLED.id(), true);
                var restored = ConfigCodec.decode(schema, ConfigCodec.encode(prior, old, backup), backup);
                check(restored.get(enabled.id()).equals(on) && manual.equals(restored.get(local.id())) &&
                        "3".equals(restored.get(music.id())) && Boolean.TRUE.equals(restored.get(VoicePanelSettings.ENABLED.id())),
                        "Older panel edits preserve inactive and active settings");
            }
        }
        System.out.println("PASS HiFi presets, independent tones, defaults, validation, downgrade/edit/upgrade and backup");
    }
    private static void panel(ConfigSchema schema) throws Exception {
        var key = VoicePanelSettings.ENABLED;
        var defs = FeatureDefinitions.all();
        var plan = new FeatureResourcePlan(defs);
        var previous = defs.stream().filter(d -> !d.id().equals(VoicePanelSettings.ID)).toList();
        var old = FeatureDefinitions.schema(previous);
        check(key.backupPolicy() == BackupPolicy.INCLUDE && Boolean.FALSE.equals(schema.defaults().get(key.id())),
                "Panel independently off and restorable");
        check(FeatureCatalog.search("Nice收藏").stream().anyMatch(entry -> entry.id().equals(key.featureId()) &&
                entry.category() == FeatureCategory.ADVANCED && entry.route().equals(VoicePanelSettings.ROUTE)), "Panel catalog");
        check(plan.budget(key.featureId()).equals(new FeatureBudget(2, 9, 5, 0, 1, 1, 4L * 1024 * 1024, 1, 2, 0)),
                "Exact panel admission");
        check(plan.total(FeatureBudget::cacheBytes) - new FeatureResourcePlan(previous).total(FeatureBudget::cacheBytes)
                == VoicePanelSettings.STATE_BYTES, "No peer partition reused by panel");
        for (boolean backup : new boolean[]{false, true}) {
            var upgraded = ConfigCodec.decode(schema, ConfigCodec.encode(old, old.defaults(), backup), backup);
            check(Boolean.FALSE.equals(upgraded.get(key.id())), "Old schema upgrade");
            for (boolean on : new boolean[]{false, true}) {
                var values = new HashMap<String,Object>(schema.defaults());
                values.put(key.id(), on);
                var downgraded = new HashMap<>(ConfigCodec.decode(old, ConfigCodec.encode(schema, values, backup), backup));
                downgraded.put(VoicePreviewSettings.ENABLED.id(), true);
                var restored = ConfigCodec.decode(schema, ConfigCodec.encode(old, downgraded, backup), backup);
                check(restored.get(key.id()).equals(on) && Boolean.TRUE.equals(restored.get(VoicePreviewSettings.ENABLED.id())),
                        "Old edit preserves panel on and off");
                check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(e -> e.id().equals(key.featureId())) == on,
                        "Player cannot enable panel");
            }
        }
        System.out.println("PASS voice panel search, independent switch, exact state and local/backup upgrade-edit-reupgrade");
    }
}
