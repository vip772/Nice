package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FloatingChatFooterSettings;
import com.nice.mm.core.feature.FloatingChatHeaderSettings;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.core.feature.QuickReadSettings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Production schema/codec checks; Android drawing and gestures require separate device acceptance. */
public final class FloatingHomeBarSettingChecks {
    private static final ConfigSchema SCHEMA = ConfigSchema.standard();
    private static final Set<String> FLOATING_IDS = Set.of(FloatingHomeBarSettings.ID,
            FloatingChatHeaderSettings.ID, FloatingChatFooterSettings.ID);

    public static void main(String[] args) throws Exception {
        defaultsAndValidation();
        pageIdentityAndNormalization();
        completeRestoreAndMigration();
        rejectedInputPreservesConfirmedValues();
        independentActivationAndCatalog();
        System.out.println("PASS floating home bar settings: 13 registered INCLUDE keys, source defaults/limits, "
                + "24 page orders x 16 selections including all hidden, complete persistence/backup and old-config restore, "
                + "invalid/corrupt input rejection, eight independent floating activation states and real search/routes");
    }

    private static void defaultsAndValidation() {
        var expected = Map.<String, Object>ofEntries(
                Map.entry("enabled", false), Map.entry("floating", true), Map.entry("auto_hide", false),
                Map.entry("backdrop", true), Map.entry("animate_page_change", true), Map.entry("finder_badge", true),
                Map.entry("native_icons", false), Map.entry("hide_labels", false), Map.entry("blur_radius", 8),
                Map.entry("gravity_highlight", false), Map.entry("scale_percent", 100),
                Map.entry("tab_order", "0,1,2,3"), Map.entry("enabled_tabs", "0,1,2,3"));
        var actual = new HashMap<String, Object>();
        for (var setting : FloatingHomeBarSettings.ALL_SETTINGS) {
            check(setting.featureId().equals(FloatingHomeBarSettings.ID), "independent setting owner");
            check(setting.id().startsWith(FloatingHomeBarSettings.ID + "."), "independent setting namespace");
            check(SCHEMA.keys().contains(setting), "registered setting " + setting.id());
            check(setting.backupPolicy() == BackupPolicy.INCLUDE, "explicit complete backup " + setting.id());
            check(!setting.accepts(null) && !setting.accepts(new Object()), "null/wrong type rejected");
            actual.put(setting.id().substring(FloatingHomeBarSettings.ID.length() + 1), setting.defaultValue());
            if (setting.type() == Boolean.class) reject(setting, "true");
        }
        check(FloatingHomeBarSettings.ALL_SETTINGS.size() == 13
                && new HashSet<>(FloatingHomeBarSettings.ALL_SETTINGS).size() == 13, "all unique source settings");
        check(actual.equals(expected), "source defaults retained and feature disabled by default");
        for (int radius = 0; radius <= 40; radius++) check(FloatingHomeBarSettings.BLUR_RADIUS.accepts(radius), "blur range");
        for (Object invalid : List.of(-1, 41, Integer.MAX_VALUE, Integer.MIN_VALUE, 8.0, "8", true)) {
            reject(FloatingHomeBarSettings.BLUR_RADIUS, invalid);
        }
        for (int scale = 0; scale <= 200; scale++) {
            check(FloatingHomeBarSettings.SCALE_PERCENT.accepts(scale)
                    == (scale >= 50 && scale <= 150 && scale % 5 == 0), "source scale range/step " + scale);
        }
        for (Object invalid : List.of(-1, 49, 51, 149, 151, Integer.MAX_VALUE, Integer.MIN_VALUE, 100.0, "100", true)) {
            reject(FloatingHomeBarSettings.SCALE_PERCENT, invalid);
        }
        for (String invalid : List.of("", "0", "0,1,2", "0,1,2,2", "0,1,2,4", "3,2,1,0,", "0, 1,2,3", "0,1,2,+3", "0,1,2,03")) {
            reject(FloatingHomeBarSettings.TAB_ORDER, invalid);
        }
        for (String invalid : List.of("4", "-1", "0,0", "0,1,", ",0", "0,,1", "0, 1", "+1", "01", "0,1,2,3,0")) {
            reject(FloatingHomeBarSettings.ENABLED_TABS, invalid);
        }
        reject(FloatingHomeBarSettings.TAB_ORDER, 123);
        reject(FloatingHomeBarSettings.ENABLED_TABS, true);
    }

    private static void pageIdentityAndNormalization() {
        check(FloatingHomeBarSettings.normalizedTabOrder("3,3,invalid,8,1").equals(List.of(3, 1, 0, 2)),
                "source order keeps valid first occurrences then appends missing pages");
        check(FloatingHomeBarSettings.normalizedTabOrder("").equals(List.of(0, 1, 2, 3)), "empty order defaults");
        check(FloatingHomeBarSettings.normalizedTabOrder(null).equals(List.of(0, 1, 2, 3)), "missing order defaults");
        check(new ArrayList<>(FloatingHomeBarSettings.normalizedEnabledTabIndices("3,1,invalid,3,9"))
                .equals(List.of(3, 1)), "source enabled set keeps insertion order without missing-page fallback");
        check(FloatingHomeBarSettings.normalizedEnabledTabIndices("").isEmpty(), "all hidden stays empty");
        check(FloatingHomeBarSettings.normalizedEnabledTabIndices(null).isEmpty(), "missing enabled selection is empty");
        var orders = new ArrayList<List<Integer>>();
        permutations(new ArrayList<>(), new LinkedHashSet<>(FloatingHomeBarSettings.TAB_INDICES), orders);
        check(orders.size() == 24, "all source page permutations");
        for (var order : orders) {
            String rawOrder = FloatingHomeBarSettings.tabOrder(order);
            check(FloatingHomeBarSettings.TAB_ORDER.accepts(rawOrder), "every complete order accepted");
            check(FloatingHomeBarSettings.normalizedTabOrder(rawOrder).equals(order), "logical identities survive order");
            for (int mask = 0; mask < 16; mask++) {
                var selected = new ArrayList<Integer>();
                for (int index : order) if ((mask & (1 << index)) != 0) selected.add(index);
                String rawEnabled = FloatingHomeBarSettings.enabledTabs(selected);
                check(FloatingHomeBarSettings.ENABLED_TABS.accepts(rawEnabled), "every ordered subset accepted");
                check(FloatingHomeBarSettings.visibleTabIndices(rawOrder, rawEnabled).equals(selected),
                        "visible pages retain logical identities and requested order");
            }
        }
        check(List.of(0, 1, 2, 3).stream().map(FloatingHomeBarSettings::tabLabel).toList()
                .equals(List.of("主页", "通讯录", "发现", "我")), "source tab labels retained");
        expectIllegalArgument(() -> FloatingHomeBarSettings.tabOrder(List.of(0, 1, 2)));
        expectIllegalArgument(() -> FloatingHomeBarSettings.enabledTabs(List.of(1, 1)));
        expectIllegalArgument(() -> FloatingHomeBarSettings.enabledTabs(Arrays.asList(0, null)));
        expectIllegalArgument(() -> FloatingHomeBarSettings.tabLabel(4));
        try {
            FloatingHomeBarSettings.normalizedTabOrder("3").add(0);
            throw new AssertionError("mutable normalized page order");
        } catch (UnsupportedOperationException expected) { }
        try {
            FloatingHomeBarSettings.normalizedEnabledTabIndices("1").add(0);
            throw new AssertionError("mutable normalized page selection");
        } catch (UnsupportedOperationException expected) { }
    }

    private static void permutations(List<Integer> prefix, Set<Integer> remaining, List<List<Integer>> result) {
        if (remaining.isEmpty()) {
            result.add(List.copyOf(prefix));
            return;
        }
        for (int value : remaining) {
            var nextPrefix = new ArrayList<>(prefix);
            nextPrefix.add(value);
            var nextRemaining = new LinkedHashSet<>(remaining);
            nextRemaining.remove(value);
            permutations(nextPrefix, nextRemaining, result);
        }
    }

    private static Map<String, Object> configured() {
        var values = new HashMap<String, Object>(SCHEMA.defaults());
        for (var setting : FloatingHomeBarSettings.ALL_SETTINGS) {
            if (setting.type() == Boolean.class) values.put(setting.id(), !(Boolean) setting.defaultValue());
        }
        values.put(FloatingHomeBarSettings.BLUR_RADIUS.id(), 40);
        values.put(FloatingHomeBarSettings.SCALE_PERCENT.id(), 150);
        values.put(FloatingHomeBarSettings.TAB_ORDER.id(), "3,1,0,2");
        values.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "3,0");
        values.put(QuickReadSettings.ENABLED.id(), true);
        return values;
    }

    private static void completeRestoreAndMigration() throws IOException {
        var values = configured();
        for (var setting : FloatingHomeBarSettings.ALL_SETTINGS) {
            check(!values.get(setting.id()).equals(setting.defaultValue()), "nondefault restore fixture " + setting.id());
        }
        var previousSchema = FeatureDefinitions.schema(FeatureDefinitions.all().stream()
                .filter(definition -> !definition.id().equals(FloatingHomeBarSettings.ID)).toList());
        var previous = new HashMap<String, Object>(previousSchema.defaults());
        previous.put(FloatingChatHeaderSettings.ENABLED.id(), true);
        previous.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), false);
        previous.put(QuickReadSettings.ENABLED.id(), true);
        for (boolean backup : List.of(false, true)) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(SCHEMA, values, backup), backup);
            check(restored.equals(values), "all appearance and page fields survive persistence/backup");
            check(FeatureCatalog.enabled(SCHEMA, restored).equals(FeatureCatalog.enabled(SCHEMA, values)),
                    "enabled directory uses restored configuration");
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previousSchema, previous, backup), backup);
            for (var setting : FloatingHomeBarSettings.ALL_SETTINGS) {
                check(migrated.get(setting.id()).equals(setting.defaultValue()), "old configuration adds source default");
            }
            for (var setting : previousSchema.keys()) {
                check(migrated.get(setting.id()).equals(previous.get(setting.id())), "migration preserves existing setting");
            }
            values.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "");
            var allHidden = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(SCHEMA, values, backup), backup);
            check(allHidden.get(FloatingHomeBarSettings.ENABLED_TABS.id()).equals(""), "backup keeps intentional all-hidden selection");
            values.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "3,0");
        }
    }

    private static void rejectedInputPreservesConfirmedValues() throws IOException {
        var confirmed = SCHEMA.validate(configured());
        var candidate = new HashMap<String, Object>(confirmed);
        candidate.put(FloatingHomeBarSettings.TAB_ORDER.id(), "0,0,2,3");
        expectIllegalArgument(() -> SCHEMA.validate(candidate));
        check(confirmed.equals(SCHEMA.validate(configured())), "failed edit leaves previous confirmed values intact");
        byte[] backup = ConfigCodec.encode(SCHEMA, confirmed, true);
        backup[backup.length - 1] ^= 1;
        try {
            ConfigCodec.decodeCurrentOrLegacy(backup, true);
            throw new AssertionError("corrupt backup accepted");
        } catch (IOException expected) { }
        check(confirmed.equals(SCHEMA.validate(configured())), "failed restore leaves confirmed values intact");
    }

    private static void independentActivationAndCatalog() throws IOException {
        FeatureDefinition homeBar = definition(FloatingHomeBarSettings.ID);
        FeatureDefinition header = definition(FloatingChatHeaderSettings.ID);
        FeatureDefinition footer = definition(FloatingChatFooterSettings.ID);
        for (int state = 0; state < 8; state++) {
            var values = configured();
            boolean homeBarEnabled = (state & 1) != 0;
            boolean headerEnabled = (state & 2) != 0;
            boolean footerEnabled = (state & 4) != 0;
            values.put(FloatingHomeBarSettings.ENABLED.id(), homeBarEnabled);
            values.put(FloatingChatHeaderSettings.ENABLED.id(), headerEnabled);
            values.put(FloatingChatFooterSettings.ENABLED.id(), footerEnabled);
            for (String selection : List.of("", "3", "3,0,2,1")) {
                values.put(FloatingHomeBarSettings.ENABLED_TABS.id(), selection);
                check(homeBar.enabledIn(values) == homeBarEnabled, "home bar activation is independent");
                check(header.enabledIn(values) == headerEnabled, "header activation unchanged");
                check(footer.enabledIn(values) == footerEnabled, "footer activation unchanged");
                Set<String> expected = new HashSet<>();
                if (homeBarEnabled) expected.add(homeBar.id());
                if (headerEnabled) expected.add(header.id());
                if (footerEnabled) expected.add(footer.id());
                Set<String> enabled = FeatureCatalog.enabled(SCHEMA, values).stream()
                        .map(FeatureCatalog.Entry::id).filter(FLOATING_IDS::contains).collect(Collectors.toSet());
                check(enabled.equals(expected), "page options never activate other floating features");
                for (boolean backup : List.of(false, true)) {
                    var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(SCHEMA, values, backup), backup);
                    check(restored.equals(values), "independent activations and all-hidden option restore");
                }
            }
        }
        check(homeBar.title().equals(FloatingHomeBarSettings.TITLE)
                && homeBar.route().equals(FloatingHomeBarSettings.ROUTE), "consistent registered title and real route");
        check(homeBar.settings().equals(FloatingHomeBarSettings.ALL_SETTINGS), "all settings registered on one independent definition");
        check(homeBar.activationSwitches().equals(List.of(FloatingHomeBarSettings.ENABLED)), "only explicit enabled switch activates");
        check(FeatureCatalog.search(FloatingHomeBarSettings.TITLE).equals(List.of(homeBar.catalogEntry())), "unique direct search");
        for (String query : List.of("美化功能", "悬浮扩展")) {
            check(FeatureCatalog.search(query).stream().anyMatch(entry -> entry.id().equals(homeBar.id())),
                    "parent category and group search " + query);
        }
    }

    private static void reject(SettingKey<?> setting, Object value) {
        check(!setting.accepts(value), "invalid value rejected " + setting.id());
        var input = new HashMap<String, Object>(SCHEMA.defaults());
        input.put(setting.id(), value);
        expectIllegalArgument(() -> SCHEMA.validate(input));
        check(input.get(setting.id()).equals(value), "validation never mutates caller input");
    }

    private static void expectIllegalArgument(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("invalid home bar input accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(definition -> definition.id().equals(id)).findFirst().orElseThrow();
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private FloatingHomeBarSettingChecks() { }
}
