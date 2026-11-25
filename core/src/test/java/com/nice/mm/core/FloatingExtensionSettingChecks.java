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
import com.nice.mm.core.feature.QuickReadSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Portable settings, full restore and independent activation checks for both floating cards. */
public final class FloatingExtensionSettingChecks {
    private static final Set<String> IDS = Set.of(FloatingChatHeaderSettings.ID, FloatingChatFooterSettings.ID);
    private static final List<SettingKey<?>> SETTINGS = settings();
    private static final ConfigSchema SCHEMA = ConfigSchema.standard();

    public static void main(String[] args) throws Exception {
        defaultsAndValidation();
        completeRestore();
        independentActivation();
        catalog();
        System.out.println("PASS floating extension: 14 registered settings, numeric/type/layout validation, "
                + "complete persistence/backup and old-config restore, four independent activation states, search/routes");
    }

    private static List<SettingKey<?>> settings() {
        var keys = new ArrayList<>(FloatingChatHeaderSettings.ALL_SETTINGS);
        keys.addAll(FloatingChatFooterSettings.ALL_SETTINGS);
        return List.copyOf(keys);
    }

    private static void defaultsAndValidation() {
        Map<String, Object> expectedHeader = Map.of(
                "enabled", false, "corner_radius", 24, "side_margin", 12, "top_gap", 4,
                "card_gap", 8, "elevation", 4, "component_gap", 8, "layout_style", "INTEGRATED");
        Map<String, Object> expectedFooter = Map.of(
                "enabled", false, "panel_above", true, "corner_radius", 24,
                "side_margin", 12, "bottom_gap", 8, "elevation", 4);
        checkDefaults(FloatingChatHeaderSettings.ID, FloatingChatHeaderSettings.ALL_SETTINGS, expectedHeader);
        checkDefaults(FloatingChatFooterSettings.ID, FloatingChatFooterSettings.ALL_SETTINGS, expectedFooter);
        check(SETTINGS.size() == 14 && new HashSet<>(SETTINGS).size() == 14, "unique complete settings");
        for (var key : SETTINGS) {
            check(SCHEMA.keys().contains(key), "registered key " + key.id());
            check(key.backupPolicy() == BackupPolicy.INCLUDE, "explicit complete backup " + key.id());
            check(!key.accepts(null), "null rejected " + key.id());
            check(!key.accepts(new Object()), "wrong type rejected " + key.id());
            if (key.type() == Boolean.class) check(!key.accepts("true"), "boolean text rejected");
        }
        for (var key : List.of(FloatingChatHeaderSettings.CORNER_RADIUS, FloatingChatHeaderSettings.SIDE_MARGIN,
                FloatingChatFooterSettings.CORNER_RADIUS, FloatingChatFooterSettings.SIDE_MARGIN)) {
            checkRange(key, 32);
        }
        for (var key : List.of(FloatingChatHeaderSettings.TOP_GAP, FloatingChatHeaderSettings.CARD_GAP,
                FloatingChatHeaderSettings.COMPONENT_GAP, FloatingChatFooterSettings.BOTTOM_GAP)) {
            checkRange(key, 24);
        }
        checkRange(FloatingChatHeaderSettings.ELEVATION, 16);
        checkRange(FloatingChatFooterSettings.ELEVATION, 16);
        check(FloatingChatHeaderSettings.LAYOUT_STYLE.accepts("INTEGRATED"), "integrated supported");
        check(FloatingChatHeaderSettings.LAYOUT_STYLE.accepts("SEPARATED"), "separated supported");
        for (String invalid : List.of("", "integrated", "SEPARATED ", "FLOATING", "AUTO")) {
            reject(FloatingChatHeaderSettings.LAYOUT_STYLE, invalid);
        }
    }

    private static void checkDefaults(String owner, List<SettingKey<?>> keys, Map<String, Object> expected) {
        check(keys.size() == expected.size(), "complete owner settings " + owner);
        var actual = new HashMap<String, Object>();
        for (var key : keys) {
            check(key.featureId().equals(owner) && key.id().startsWith(owner + "."), "independent owner");
            actual.put(key.id().substring(owner.length() + 1), key.defaultValue());
        }
        check(actual.equals(expected), "original defaults preserved " + owner);
    }

    private static void checkRange(SettingKey<Integer> key, int max) {
        for (int value = 0; value <= max; value++) check(key.accepts(value), "valid size " + key.id());
        for (Object invalid : List.of(-1, max + 1, Integer.MIN_VALUE, Integer.MAX_VALUE, 4.5, "4", true)) {
            reject(key, invalid);
        }
    }

    private static void reject(SettingKey<?> key, Object value) {
        check(!key.accepts(value), "invalid value rejected " + key.id());
        var input = new HashMap<String, Object>(SCHEMA.defaults());
        input.put(key.id(), value);
        try {
            SCHEMA.validate(input);
            throw new AssertionError("schema accepted invalid setting " + key.id());
        } catch (IllegalArgumentException expected) { }
        check(input.get(key.id()).equals(value), "validation never mutates input");
    }

    private static Map<String, Object> configured() {
        var values = new HashMap<String, Object>(SCHEMA.defaults());
        values.put(FloatingChatHeaderSettings.ENABLED.id(), true);
        values.put(FloatingChatHeaderSettings.CORNER_RADIUS.id(), 32);
        values.put(FloatingChatHeaderSettings.SIDE_MARGIN.id(), 0);
        values.put(FloatingChatHeaderSettings.TOP_GAP.id(), 24);
        values.put(FloatingChatHeaderSettings.CARD_GAP.id(), 1);
        values.put(FloatingChatHeaderSettings.ELEVATION.id(), 16);
        values.put(FloatingChatHeaderSettings.COMPONENT_GAP.id(), 23);
        values.put(FloatingChatHeaderSettings.LAYOUT_STYLE.id(), "SEPARATED");
        values.put(FloatingChatFooterSettings.ENABLED.id(), true);
        values.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), false);
        values.put(FloatingChatFooterSettings.CORNER_RADIUS.id(), 1);
        values.put(FloatingChatFooterSettings.SIDE_MARGIN.id(), 31);
        values.put(FloatingChatFooterSettings.BOTTOM_GAP.id(), 0);
        values.put(FloatingChatFooterSettings.ELEVATION.id(), 15);
        values.put(QuickReadSettings.ENABLED.id(), true);
        return values;
    }

    private static void completeRestore() throws Exception {
        var configured = configured();
        for (var key : SETTINGS) check(!configured.get(key.id()).equals(key.defaultValue()), "nondefault fixture " + key.id());
        var previousSchema = FeatureDefinitions.schema(FeatureDefinitions.all().stream()
                .filter(definition -> !IDS.contains(definition.id())).toList());
        var previous = new HashMap<String, Object>(previousSchema.defaults());
        previous.put(QuickReadSettings.ENABLED.id(), true);
        for (boolean backup : List.of(false, true)) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(SCHEMA, configured, backup), backup);
            check(restored.equals(configured), "all fields survive " + (backup ? "backup" : "persistence"));
            check(FeatureCatalog.enabled(SCHEMA, restored).equals(FeatureCatalog.enabled(SCHEMA, configured)),
                    "restore preserves enabled directory");
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previousSchema, previous, backup), backup);
            for (var key : SETTINGS) check(migrated.get(key.id()).equals(key.defaultValue()), "old config gains default");
            for (var key : previousSchema.keys()) {
                check(migrated.get(key.id()).equals(previous.get(key.id())), "old setting preserved " + key.id());
            }
        }
    }

    private static void independentActivation() throws Exception {
        FeatureDefinition header = definition(FloatingChatHeaderSettings.ID);
        FeatureDefinition footer = definition(FloatingChatFooterSettings.ID);
        for (int state = 0; state < 4; state++) {
            boolean headerEnabled = (state & 1) != 0;
            boolean footerEnabled = (state & 2) != 0;
            var values = configured();
            values.put(FloatingChatHeaderSettings.ENABLED.id(), headerEnabled);
            values.put(FloatingChatFooterSettings.ENABLED.id(), footerEnabled);
            for (boolean panelAbove : List.of(false, true)) {
                values.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), panelAbove);
                check(header.enabledIn(values) == headerEnabled, "header independent activation");
                check(footer.enabledIn(values) == footerEnabled, "footer independent activation");
                var enabled = FeatureCatalog.enabled(SCHEMA, values).stream()
                        .filter(entry -> IDS.contains(entry.id())).map(FeatureCatalog.Entry::id).collect(Collectors.toSet());
                var expected = new HashSet<String>();
                if (headerEnabled) expected.add(header.id());
                if (footerEnabled) expected.add(footer.id());
                check(enabled.equals(expected), "options never activate either switch");
                for (boolean backup : List.of(false, true)) {
                    var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(SCHEMA, values, backup), backup);
                    check(restored.equals(values), "independent switches/options survive restore");
                }
            }
        }
    }

    private static void catalog() {
        checkCatalog(FloatingChatHeaderSettings.ID, FloatingChatHeaderSettings.TITLE, FloatingChatHeaderSettings.ROUTE,
                FloatingChatHeaderSettings.ENABLED, FloatingChatHeaderSettings.ALL_SETTINGS);
        checkCatalog(FloatingChatFooterSettings.ID, FloatingChatFooterSettings.TITLE, FloatingChatFooterSettings.ROUTE,
                FloatingChatFooterSettings.ENABLED, FloatingChatFooterSettings.ALL_SETTINGS);
        for (String query : List.of("美化功能", "悬浮扩展")) {
            Set<String> matches = FeatureCatalog.search(query).stream().map(FeatureCatalog.Entry::id).collect(Collectors.toSet());
            check(matches.containsAll(IDS), "shared category/group search " + query);
        }
    }

    private static void checkCatalog(String id, String title, String route, SettingKey<Boolean> enabled,
                                     List<SettingKey<?>> keys) {
        var definition = definition(id);
        check(definition.title().equals(title) && definition.route().equals(route), "consistent route and title");
        check(definition.settings().equals(keys), "complete definition settings");
        check(definition.activationSwitches().equals(List.of(enabled)), "one independent activation switch");
        var matches = FeatureCatalog.search(title);
        check(matches.size() == 1 && matches.get(0).equals(definition.catalogEntry()), "direct search identity");
    }

    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(definition -> definition.id().equals(id)).findFirst().orElseThrow();
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private FloatingExtensionSettingChecks() { }
}
