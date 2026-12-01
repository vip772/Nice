package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.FeatureResourcePlan;
import com.nice.mm.core.feature.MeEntryVisibilitySettings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Real Nice schema/catalog/codec coverage; no device or native rendering assertions. */
public final class MeEntryVisibilitySettingChecks {
    private MeEntryVisibilitySettingChecks() { }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void installationLifecycle(ConfigSchema schema, FeatureDefinition definition) throws Exception {
        var values = new HashMap<String, Object>(schema.defaults());
        var generations = new ArrayList<FeatureContext>();
        var released = new java.util.concurrent.atomic.AtomicInteger();
        var errors = new ArrayList<Throwable>();
        try (var resources = new FeatureContextChecks.Services()) {
            try (var registry = new FeatureRegistry(schema, resources, "com.tencent.mm", errors::add)) {
                registry.register(definition, context -> {
                    generations.add(context);
                    context.own(released::incrementAndGet);
                });
                registry.apply(values, 3180L);
                check(generations.isEmpty() && registry.states().get(definition.id()).equals("DISABLED"),
                        "all-off configuration does not install");
                for (int mask = 1; mask < 128; mask++) {
                    for (int index = 0; index < MeEntryVisibilitySettings.SWITCHES.size(); index++)
                        values.put(MeEntryVisibilitySettings.SWITCHES.get(index).id(), (mask & (1 << index)) != 0);
                    registry.apply(values, 3180L);
                    check(generations.size() == 1 && released.get() == 0 && generations.get(0).isActive(),
                            "nonempty switch changes retain the same owner generation " + mask);
                    check(registry.states().get(definition.id()).equals("ENABLED"), "hot configuration stays enabled");
                }
                for (var key : MeEntryVisibilitySettings.SWITCHES) values.put(key.id(), false);
                registry.apply(values, 3180L);
                check(released.get() == 1 && !generations.get(0).isActive()
                        && registry.states().get(definition.id()).equals("DISABLED"), "all-off releases the owner");
                values.put(MeEntryVisibilitySettings.VOICE.id(), true);
                registry.apply(values, 3180L);
                check(generations.size() == 2 && generations.get(1).isActive(), "reenabling opens a fresh generation");
                registry.invalidate(definition.id());
                registry.apply(values, 3180L);
                check(generations.size() == 3 && released.get() == 2 && !generations.get(1).isActive()
                        && generations.get(2).isActive(), "explicit recovery still reinstalls the owner");
            }
            check(released.get() == 3 && errors.isEmpty(), "each owner closes once without registry errors");
        }
    }

    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var switches = MeEntryVisibilitySettings.SWITCHES;
        var definition = FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(MeEntryVisibilitySettings.ID)).findFirst().orElseThrow();
        check(definition.title().equals("隐藏条目") && definition.route().equals("hidden-entries"), "catalog identity");
        check(switches.equals(List.of(MeEntryVisibilitySettings.FAVORITE, MeEntryVisibilitySettings.MOMENTS,
                MeEntryVisibilitySettings.WORKS, MeEntryVisibilitySettings.CARDS, MeEntryVisibilitySettings.EMOJI,
                MeEntryVisibilitySettings.COMPUTER, MeEntryVisibilitySettings.VOICE)), "seven source switches");
        check(definition.activationSwitches().equals(switches), "every switch activates the one feature");
        check(definition.settings().equals(MeEntryVisibilitySettings.ALL_SETTINGS)
                && definition.settings().size() == 7, "no extra master switch");
        check(schema.keys().stream().filter(key -> key.featureId().equals(MeEntryVisibilitySettings.ID)).count() == 7,
                "all seven fields registered");
        for (var key : switches) {
            check(key.type() == Boolean.class && !key.defaultValue() && key.backupPolicy() == BackupPolicy.INCLUDE,
                    "default-off included Boolean " + key.id());
            check(key.accepts(true) && key.accepts(false) && !key.accepts(null), "strict Boolean " + key.id());
        }
        check(!definition.enabledIn(schema.defaults()), "disabled by default");
        var budget = new FeatureResourcePlan(FeatureDefinitions.all()).budget(MeEntryVisibilitySettings.ID);
        check(budget.modifyingTargets() == 6 && budget.handles() == 11 && budget.ownedHandles() == 1
                && budget.observations() == 0 && budget.afterTargets() == 0 && budget.scopedTargets() == 0
                && budget.taskSlots() == 0 && budget.capabilityLeases() == 0, "bounded selected runtime targets");
        check(budget.cacheEntries() == 1 && budget.cacheBytes() == MeEntryVisibilitySettings.STATE_BYTES
                && MeEntryVisibilitySettings.STATE_BYTES == 128L * 1024 && definition.resourceLimit() == 12,
                "single 128 KiB state owner budget");
        check(FeatureCatalog.search("隐藏条目").stream()
                .anyMatch(item -> item.id().equals(MeEntryVisibilitySettings.ID)
                        && item.route().equals(MeEntryVisibilitySettings.ROUTE)), "search uses real route");
        installationLifecycle(schema, definition);

        // Expected source mapping is independent of the production enum/helper under test.
        List<Set<String>> nativeKeys = List.of(Set.of("settings_mm_favorite"), Set.of("settings_my_album"),
                Set.of("settings_my_finder_album", "settings_my_finder_and_biz"),
                Set.of("settings_mm_cardpackage", "settings_mm_cardpackage_new"), Set.of("settings_emoji_store"));
        check(MeEntryVisibilitySettings.Entry.values().length == 5, "only the five Me-page entries");
        List<String> titles = List.of("收藏", "朋友圈", "作品", "小店与卡包", "表情");
        for (int index = 0; index < nativeKeys.size(); index++) {
            var entry = MeEntryVisibilitySettings.Entry.values()[index];
            check(entry.key == switches.get(index) && entry.title.equals(titles.get(index)), "entry identity");
            check(Set.copyOf(entry.nativeKeys).equals(nativeKeys.get(index)), "verified native preference keys");
        }
        for (int mask = 0; mask < 128; mask++) {
            var values = new HashMap<String, Object>(schema.defaults());
            var expectedKeys = new HashSet<String>();
            for (int index = 0; index < switches.size(); index++) {
                boolean enabled = (mask & (1 << index)) != 0;
                values.put(switches.get(index).id(), enabled);
                if (enabled && index < nativeKeys.size()) expectedKeys.addAll(nativeKeys.get(index));
            }
            check(definition.enabledIn(values) == (mask != 0), "activation mask " + mask);
            check(FeatureCatalog.enabled(schema, values).stream()
                    .filter(item -> item.id().equals(MeEntryVisibilitySettings.ID)).count() == (mask == 0 ? 0 : 1),
                    "one enabled feature regardless of switch count " + mask);
            check(MeEntryVisibilitySettings.hiddenKeys(key -> (Boolean) values.get(key.id())).equals(expectedKeys),
                    "source mapping mask " + mask);
            for (boolean backup : new boolean[]{false, true}) {
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                for (var key : switches)
                    check(restored.get(key.id()).equals(values.get(key.id())), "local/backup switch round trip");
                check(definition.enabledIn(restored) == (mask != 0), "restored activation");
            }
        }

        for (boolean backup : new boolean[]{false, true}) {
            var old = new ConfigSchema(schema.keys().stream()
                    .filter(key -> !key.featureId().equals(MeEntryVisibilitySettings.ID)).toList());
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, Map.of(), backup), backup);
            for (var key : switches) check(Boolean.FALSE.equals(migrated.get(key.id())), "old config defaults");
            check(!definition.enabledIn(migrated), "old config stays disabled");
            for (var missing : switches) {
                var previous = new ConfigSchema(schema.keys().stream().filter(key -> key != missing).toList());
                var values = new HashMap<String, Object>(previous.defaults());
                for (var key : switches) if (key != missing) values.put(key.id(), true);
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, values, backup), backup);
                for (var key : switches)
                    check(restored.get(key.id()).equals(key != missing), "missing field defaults without altering peers");
            }
            for (var key : switches) {
                // A valid binary payload with an incorrect declared value type must fail import.
                for (Object bad : List.of("true", 1)) {
                    check(!key.accepts(bad), "invalid type rejected by key");
                    try {
                        schema.validate(Map.of(key.id(), bad));
                        throw new AssertionError("invalid type accepted by schema");
                    } catch (IllegalArgumentException expected) { /* Strict schema validation. */ }
                    SettingKey<?> wrongType = bad instanceof String
                            ? new SettingKey<>(key.id(), key.featureId(), String.class, "true", 1, BackupPolicy.INCLUDE, value -> true)
                            : new SettingKey<>(key.id(), key.featureId(), Integer.class, 1, 1, BackupPolicy.INCLUDE, value -> true);
                    byte[] invalid = ConfigCodec.encode(new ConfigSchema(List.of(wrongType)), Map.of(), backup);
                    try {
                        ConfigCodec.decodeCurrentOrLegacy(invalid, backup);
                        throw new AssertionError("invalid type accepted by import");
                    } catch (IOException expected) { /* Existing strict local/backup decoder. */ }
                }
            }
        }
        System.out.println("PASS hidden entries: seven default-off INCLUDE switches, 128 activation/mapping states, retained hot-update owner, all-off cleanup, local+backup round trips, old/missing fields and invalid types");
    }
}
