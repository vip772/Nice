package com.nice.mm.core;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
/** Real schema/codec/catalog and pl parameter boundaries; no host or UI acceptance. */
public final class FakeVoiceDurationSettingChecks {
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var enabled = FakeVoiceDurationSettings.ENABLED;
        var seconds = FakeVoiceDurationSettings.SECONDS;
        check(Boolean.FALSE.equals(schema.defaults().get(enabled.id())) && schema.defaults().get(seconds.id()).equals(5), "Default off, five seconds");
        check(seconds.accepts(1) && seconds.accepts(60) && !seconds.accepts(0) && !seconds.accepts(61)
                && !seconds.accepts(Integer.MAX_VALUE), "Persisted seconds have exact bounds");
        check(FakeVoiceDurationSettings.durationMillis(-1) == 1000L && FakeVoiceDurationSettings.durationMillis(5) == 5000L
                && FakeVoiceDurationSettings.durationMillis(61) == 60000L, "Original clamp and long milliseconds");
        var def = FeatureDefinitions.all().stream().filter(d -> d.id().equals(FakeVoiceDurationSettings.ID)).findFirst().orElseThrow();
        check(def.category() == FeatureCategory.CHAT && def.route().equals(FakeVoiceDurationSettings.ROUTE), "Catalog route/category");
        check(def.processes().equals(Set.of("com.tencent.mm")) && def.versions().equals(Set.of(3180L)), "Verified host scope");
        check(def.budget().equals(new FeatureBudget(1, 2, 1, 0, 0, 0, 0, 1, 0, 0)) && def.resourceLimit() == 2, "Getter and DEX lease only");
        check(def.settings().stream().allMatch(k -> k.backupPolicy() == BackupPolicy.INCLUDE), "Both fields backed up");
        var keys = List.of(VoiceToTextSettings.ENABLED, VoicePreviewSettings.ENABLED, enabled);
        for (int mask = 0; mask < 8; mask++) for (int value : new int[]{1, 5, 60}) {
            var values = new HashMap<String, Object>(schema.defaults());
            for (int i = 0; i < keys.size(); i++) values.put(keys.get(i).id(), (mask & (1 << i)) != 0);
            values.put(seconds.id(), value); values.put(VoiceToTextSettings.CHATS.id(), "friend|room@chatroom");
            for (boolean backup : new boolean[]{false, true}) {
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                for (var key : keys) check(restored.get(key.id()).equals(values.get(key.id())), "Independent voice switches round trip");
                check(restored.get(seconds.id()).equals(value), "Seconds round trip");
                var disabled = new HashMap<>(values); disabled.put(enabled.id(), false);
                var kept = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, disabled, backup), backup);
                check(kept.get(seconds.id()).equals(value) && kept.get(VoiceToTextSettings.CHATS.id()).equals("friend|room@chatroom"), "Disable retains duration/scope");
            }
        }
        var old = FeatureDefinitions.schema(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(def.id())).toList());
        for (boolean backup : new boolean[]{false, true}) {
            var existing = new HashMap<String, Object>(old.defaults()); existing.put(VoicePreviewSettings.ENABLED.id(), true);
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, existing, backup), backup);
            check(Boolean.FALSE.equals(migrated.get(enabled.id())) && migrated.get(seconds.id()).equals(5)
                    && Boolean.TRUE.equals(migrated.get(VoicePreviewSettings.ENABLED.id())), "Previous schema preserves other feature and defaults new one off");
        }
        check(FeatureCatalog.search("伪造语音时长").size() == 1 && FeatureCatalog.search("语音扩展").size() == 6, "Searchable unique entries");
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        var prior = new FeatureResourcePlan(FeatureDefinitions.all().stream().filter(d -> !d.id().equals(def.id())).toList());
        check(plan.total(FeatureBudget::cacheBytes) == prior.total(FeatureBudget::cacheBytes), "Cache total unchanged");
        check(plan.total(FeatureBudget::modifyingTargets) == prior.total(FeatureBudget::modifyingTargets) + 1
                && plan.total(FeatureBudget::handles) == prior.total(FeatureBudget::handles) + 2, "Exact new partitions");
        System.out.println("PASS fake voice settings, eight independent states, 1/5/60 bounds, persistence/backup, prior-schema migration and catalog");
        System.out.println("RESOURCE_TOTAL features=" + plan.features() + " modifying=" + prior.total(FeatureBudget::modifyingTargets) + "->" + plan.total(FeatureBudget::modifyingTargets)
                + " handles=" + prior.total(FeatureBudget::handles) + "->" + plan.total(FeatureBudget::handles)
                + " owned=" + prior.total(FeatureBudget::ownedHandles) + "->" + plan.total(FeatureBudget::ownedHandles)
                + " leases=" + prior.total(FeatureBudget::capabilityLeases) + "->" + plan.total(FeatureBudget::capabilityLeases)
                + " cacheBytes=" + plan.total(FeatureBudget::cacheBytes) + " cacheLimit=" + FeatureResourcePlan.MAX_CACHE_BYTES);
    }
}
