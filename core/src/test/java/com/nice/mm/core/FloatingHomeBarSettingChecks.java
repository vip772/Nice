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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Production schema/codec checks; Android drawing and gestures require separate device acceptance. */
public final class FloatingHomeBarSettingChecks {
    private static final ConfigSchema SCHEMA = ConfigSchema.standard();
    private static final Set<String> FLOATING_IDS = Set.of(FloatingHomeBarSettings.ID,
            FloatingChatHeaderSettings.ID, FloatingChatFooterSettings.ID);
    private static final String TAB_ORDER = FloatingHomeBarSettings.ID + ".tab_order";
    private static final String ENABLED_TABS = FloatingHomeBarSettings.ID + ".enabled_tabs";

    public static void main(String[] args) throws Exception {
        defaultsAndValidation();
        fixedPageIdentity();
        customAppearanceValidationAndMigration();
        customIconsSwitchMigration();
        retiredBooleanMigration();
        completeRestoreAndRetiredMigration();
        rejectsRetiredWritesAndInvalidLegacyValues();
        independentActivationAndCatalog();
        System.out.println("PASS floating home bar settings: 18 live INCLUDE keys, fixed four-page identity, "
                + "retired page settings read-and-discard from old local/backup formats, "
                + "invalid/corrupt input rejection, independent activation and catalog");
    }

    private static void retiredBooleanMigration() throws IOException {
        var keys = new ArrayList<>(SCHEMA.keys());
        var ids = List.of("floating_home_bar.animate_page_change", "floating_home_bar.gravity_highlight");
        for (String id : ids) keys.add(new SettingKey<>(id, FloatingHomeBarSettings.ID, Boolean.class,
                false, 1, BackupPolicy.INCLUDE, value -> true));
        var old = new ConfigSchema(keys);
        for (boolean backup : List.of(false, true)) for (boolean enabled : List.of(false, true)) {
            var values = new HashMap<String, Object>(old.defaults());
            values.putAll(configured());
            for (String id : ids) values.put(id, enabled);
            byte[] encoded = ConfigCodec.encode(old, values, backup);
            check(ConfigCodec.decode(old, encoded, backup).equals(values), "old schema retains removed booleans");
            var decoded = ConfigCodec.decode(SCHEMA, encoded, backup);
            check(decoded.equals(configured()), "removed booleans discarded without losing other settings");
            for (String id : ids) {
                check(!decoded.containsKey(id), "retired boolean absent from current schema");
                var invalid = new HashMap<String, Object>(decoded); invalid.put(id, true);
                expectIllegalArgument(() -> SCHEMA.validate(invalid));
            }
        }
        var malformedKeys = new ArrayList<>(SCHEMA.keys());
        malformedKeys.add(new SettingKey<>(ids.get(0), FloatingHomeBarSettings.ID, String.class,
                "true", 1, BackupPolicy.INCLUDE, value -> true));
        var malformed = new ConfigSchema(malformedKeys);
        try {
            ConfigCodec.decode(SCHEMA, ConfigCodec.encode(malformed, malformed.defaults(), true), true);
            throw new AssertionError("wrong retired boolean type accepted");
        } catch (IOException expected) { }
    }

    private static void defaultsAndValidation() {
        var expected = new HashMap<String, Object>(Map.<String, Object>ofEntries(
                Map.entry("enabled", false), Map.entry("floating", true), Map.entry("auto_hide", false),
                Map.entry("backdrop", true), Map.entry("finder_badge", true),
                Map.entry("native_icons", false), Map.entry("custom_icons", false),
                Map.entry("hide_labels", false), Map.entry("blur_radius", 8),
                Map.entry("scale_percent", 100)));
        for (var slot : FloatingHomeBarSettings.SLOTS) {
            expected.put(slot.icon().id().substring(FloatingHomeBarSettings.ID.length() + 1), "");
            expected.put(slot.label().id().substring(FloatingHomeBarSettings.ID.length() + 1), slot.title());
        }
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
        check(FloatingHomeBarSettings.ALL_SETTINGS.size() == 18
                && new HashSet<>(FloatingHomeBarSettings.ALL_SETTINGS).size() == 18, "eighteen unique live settings");
        check(FloatingHomeBarSettings.CUSTOM_ICONS_TITLE.equals("自定义图标")
                && FloatingHomeBarSettings.CUSTOM_ICONS_ROUTE.equals(FloatingHomeBarSettings.ROUTE + "/custom-icons"),
                "custom icon settings have their own title and child route");
        check(actual.equals(expected), "appearance defaults retained and feature disabled by default");
        check(!SCHEMA.keys().stream().anyMatch(key -> key.id().equals(TAB_ORDER) || key.id().equals(ENABLED_TABS)),
                "page order and visibility are not live schema settings");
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
        check(!FloatingHomeBarSettings.TAB_INDICES.equals(List.of(3, 1, 0, 2)), "fixed logical tab identity/order");
    }

    private static void fixedPageIdentity() {
        check(FloatingHomeBarSettings.TAB_INDICES.equals(List.of(0, 1, 2, 3)), "fixed four native page indices");
        check(FloatingHomeBarSettings.TAB_INDICES.stream().map(FloatingHomeBarSettings::tabLabel).toList()
                .equals(List.of("主页", "通讯录", "发现", "我")), "fixed labels in native order");
        expectIllegalArgument(() -> FloatingHomeBarSettings.tabLabel(4));
        try {
            FloatingHomeBarSettings.TAB_INDICES.add(4);
            throw new AssertionError("mutable fixed tab identities");
        } catch (UnsupportedOperationException expected) { }
    }

    private static void customAppearanceValidationAndMigration() throws IOException {
        var appearance = new ArrayList<SettingKey<?>>();
        check(FloatingHomeBarSettings.SLOTS.stream().map(slot -> slot.index()).toList()
                .equals(FloatingHomeBarSettings.TAB_INDICES), "appearance slots retain native page identities");
        for (var slot : FloatingHomeBarSettings.SLOTS) {
            appearance.add(slot.icon()); appearance.add(slot.label());
            String png = "nice-media:" + Integer.toString(slot.index() + 1).repeat(64) + ".png";
            check(slot.icon().accepts(png) && slot.icon().accepts(""), "PNG reference/default accepted");
            for (String invalid : List.of("/sdcard/icon.png", "content://foreign/icon.png", png + ".jpg",
                    png.replace(".png", ".jpeg"), "nice-media:../icon.png", "nice-media:" + "f".repeat(63) + ".png"))
                reject(slot.icon(), invalid);
            for (String valid : List.of("", "首页", "📨".repeat(FloatingHomeBarSettings.MAX_LABEL_LENGTH), "自定义 文字"))
                check(slot.label().accepts(valid), "single-line Unicode label accepted");
            for (String invalid : List.of("字".repeat(FloatingHomeBarSettings.MAX_LABEL_LENGTH + 1),
                    "📨".repeat(FloatingHomeBarSettings.MAX_LABEL_LENGTH + 1), "A\nB", "A\tB", "A\u2028B", "A\u2029B", "\uD83D", "\uDC00"))
                reject(slot.label(), invalid);
        }
        var old = new ConfigSchema(SCHEMA.keys().stream().filter(key -> !appearance.contains(key)
                && !key.id().equals(FloatingHomeBarSettings.CUSTOM_ICONS.id())).toList());
        for (boolean backup : List.of(false, true)) {
            var legacy = ConfigCodec.decode(SCHEMA, ConfigCodec.encode(old, old.defaults(), backup), backup);
            for (var setting : appearance) check(legacy.get(setting.id()).equals(setting.defaultValue()), "old appearance gains defaults");
            var customized = configured();
            var restored = ConfigCodec.decode(SCHEMA, ConfigCodec.encode(SCHEMA, customized, backup), backup);
            check(restored.equals(customized), "all four icons and labels round-trip");
        }
    }

    private static void customIconsSwitchMigration() throws IOException {
        var previous = new ConfigSchema(SCHEMA.keys().stream()
                .filter(key -> !key.id().equals(FloatingHomeBarSettings.CUSTOM_ICONS.id())).toList());
        check(previous.keys().stream().filter(key -> key.featureId().equals(FloatingHomeBarSettings.ID)).count() == 17,
                "previous home-bar schema retains seventeen settings");
        for (boolean backup : List.of(false, true)) {
            byte[] defaults = ConfigCodec.encode(previous, previous.defaults(), backup);
            check(ConfigCodec.decode(previous, defaults, backup).equals(previous.defaults()),
                    "schema without the new switch is not migrated");
            check(ConfigCodec.decode(SCHEMA, defaults, backup).equals(SCHEMA.defaults()),
                    "old default appearance keeps customization disabled");
            var builtInAppearance = new HashMap<String, Object>(previous.defaults());
            builtInAppearance.put(FloatingHomeBarSettings.ENABLED.id(), true);
            builtInAppearance.put(FloatingHomeBarSettings.NATIVE_ICONS.id(), true);
            builtInAppearance.put(FloatingHomeBarSettings.HIDE_LABELS.id(), true);
            var builtInRestored = ConfigCodec.decode(SCHEMA,
                    ConfigCodec.encode(previous, builtInAppearance, backup), backup);
            check(Boolean.FALSE.equals(builtInRestored.get(FloatingHomeBarSettings.CUSTOM_ICONS.id())),
                    "existing built-in appearance switches do not enable customization");

            for (var slot : FloatingHomeBarSettings.SLOTS) {
                for (var setting : List.of(slot.icon(), slot.label())) {
                    var oldValues = new HashMap<String, Object>(previous.defaults());
                    oldValues.put(setting.id(), setting == slot.icon()
                            ? "nice-media:" + Integer.toString(slot.index() + 1).repeat(64) + ".png" : "");
                    byte[] encoded = ConfigCodec.encode(previous, oldValues, backup);
                    check(ConfigCodec.decode(previous, encoded, backup).equals(oldValues),
                            "unregistered new switch leaves old custom appearance unchanged");
                    var expected = new HashMap<String, Object>(SCHEMA.defaults());
                    expected.putAll(oldValues);
                    expected.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), true);
                    var restored = ConfigCodec.decode(SCHEMA, encoded, backup);
                    check(restored.equals(expected), "single old icon or label migrates: " + setting.id());
                    check(restored.equals(ConfigCodec.decodeCurrentOrLegacy(encoded, backup)),
                            "local and backup entrypoints retain old custom appearance");
                    check(ConfigCodec.decode(SCHEMA, ConfigCodec.encode(SCHEMA, restored, backup), backup)
                            .equals(restored), "migrated switch persists on the next round-trip");
                }
            }
            var values = configured();
            for (boolean enabled : List.of(true, false, true, false)) {
                values.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), enabled);
                var restored = ConfigCodec.decode(SCHEMA, ConfigCodec.encode(SCHEMA, values, backup), backup);
                check(restored.equals(values), "explicit custom icon switch round-trips with four saved icons and labels");
                check(Boolean.valueOf(enabled).equals(restored.get(FloatingHomeBarSettings.CUSTOM_ICONS.id())),
                        "explicit false is never inferred back to true");
            }
        }
    }

    private static Map<String, Object> configured() {
        var values = new HashMap<String, Object>(SCHEMA.defaults());
        values.put(FloatingHomeBarSettings.ENABLED.id(), true);
        values.put(FloatingHomeBarSettings.FLOATING.id(), false);
        values.put(FloatingHomeBarSettings.AUTO_HIDE.id(), true);
        values.put(FloatingHomeBarSettings.BACKDROP.id(), false);
        values.put(FloatingHomeBarSettings.FINDER_BADGE.id(), false);
        values.put(FloatingHomeBarSettings.NATIVE_ICONS.id(), true);
        values.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), true);
        values.put(FloatingHomeBarSettings.HIDE_LABELS.id(), true);
        values.put(FloatingHomeBarSettings.BLUR_RADIUS.id(), 40);
        values.put(FloatingHomeBarSettings.SCALE_PERCENT.id(), 150);
        for (var slot : FloatingHomeBarSettings.SLOTS) {
            values.put(slot.icon().id(), "nice-media:" + Integer.toString(slot.index() + 1).repeat(64) + ".png");
            values.put(slot.label().id(), "自定义" + slot.index());
        }
        values.put(QuickReadSettings.ENABLED.id(), true);
        return values;
    }

    private static void completeRestoreAndRetiredMigration() throws IOException {
        var oldSchema = oldHomeBarSchema(false);
        var values = new HashMap<String, Object>(oldSchema.defaults());
        values.putAll(configured());
        values.put(TAB_ORDER, "3,1,0,2");
        values.put(ENABLED_TABS, "3,0");
        values.put(FloatingChatHeaderSettings.ENABLED.id(), true);
        values.put(FloatingChatFooterSettings.PANEL_ABOVE.id(), false);
        String retainedOrder = values.get(TAB_ORDER).toString();
        String retainedEnabled = values.get(ENABLED_TABS).toString();

        for (boolean backup : List.of(false, true)) {
            byte[] bytes = ConfigCodec.encode(oldSchema, values, backup);
            check(ConfigCodec.decode(oldSchema, bytes, backup).get(TAB_ORDER).equals(retainedOrder),
                    "explicit old schema keeps its original page order semantics");
            check(ConfigCodec.decode(oldSchema, bytes, backup).get(ENABLED_TABS).equals(retainedEnabled),
                    "explicit old schema keeps its original page visibility semantics");
            Map<String, Object> restored = ConfigCodec.decode(SCHEMA, bytes, backup);
            check(restored.equals(ConfigCodec.decodeCurrentOrLegacy(bytes, backup)), "current and fallback decoding agree");
            check(!restored.containsKey(TAB_ORDER) && !restored.containsKey(ENABLED_TABS),
                    "retired page settings are discarded");
            check(restored.keySet().stream().noneMatch(id -> id.startsWith(FloatingHomeBarSettings.ID + ".")
                    && !FloatingHomeBarSettings.ALL_SETTINGS.stream().anyMatch(key -> key.id().equals(id))),
                    "only the registered live home-bar settings remain");
            for (var setting : FloatingHomeBarSettings.ALL_SETTINGS) {
                check(restored.get(setting.id()).equals(values.get(setting.id())),
                        "remaining setting restored " + setting.id());
            }
            check(Boolean.TRUE.equals(restored.get(FloatingChatHeaderSettings.ENABLED.id())),
                    "unrelated feature preserved");
            check(Boolean.FALSE.equals(restored.get(FloatingChatFooterSettings.PANEL_ABOVE.id())),
                    "unrelated feature parameter preserved");
            check(Boolean.TRUE.equals(restored.get(QuickReadSettings.ENABLED.id())), "other feature preserved");
            byte[] exported = ConfigCodec.encode(SCHEMA, restored, backup);
            check(ConfigCodec.decode(SCHEMA, exported, backup).equals(restored), "new backup round-trip");
            String exportedText = new String(exported, java.nio.charset.StandardCharsets.ISO_8859_1);
            check(!exportedText.contains("tab_order") && !exportedText.contains("enabled_tabs"),
                    "new exports do not re-emit retired fields");
        }

        // A prior backup without the entire feature still gains defaults while preserving other settings.
        var previous = FeatureDefinitions.schema(FeatureDefinitions.all().stream()
                .filter(definition -> !definition.id().equals(FloatingHomeBarSettings.ID)).toList());
        var previousValues = new HashMap<String, Object>(previous.defaults());
        previousValues.put(FloatingChatHeaderSettings.ENABLED.id(), true);
        previousValues.put(QuickReadSettings.ENABLED.id(), true);
        for (boolean backup : List.of(false, true)) {
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, previousValues, backup), backup);
            for (var setting : FloatingHomeBarSettings.ALL_SETTINGS) {
                check(migrated.get(setting.id()).equals(setting.defaultValue()), "missing old feature uses current default");
            }
            check(Boolean.TRUE.equals(migrated.get(FloatingChatHeaderSettings.ENABLED.id())),
                    "pre-feature configuration preserves unrelated settings");
        }
    }

    private static ConfigSchema oldHomeBarSchema(boolean permissive) {
        var keys = new ArrayList<>(SCHEMA.keys());
        java.util.function.Predicate<String> orderValidator = permissive
                ? ignored -> true : value -> validLegacySequence(value, true);
        java.util.function.Predicate<String> enabledValidator = permissive
                ? ignored -> true : value -> validLegacySequence(value, false);
        keys.add(new SettingKey<>(TAB_ORDER, FloatingHomeBarSettings.ID, String.class, "0,1,2,3", 1,
                BackupPolicy.INCLUDE, orderValidator));
        keys.add(new SettingKey<>(ENABLED_TABS, FloatingHomeBarSettings.ID, String.class, "0,1,2,3", 1,
                BackupPolicy.INCLUDE, enabledValidator));
        return new ConfigSchema(keys);
    }

    private static boolean validLegacySequence(String value, boolean complete) {
        if (value.length() > 7 || value.isEmpty() && complete) return false;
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

    private static void rejectsRetiredWritesAndInvalidLegacyValues() throws IOException {
        for (Map.Entry<String, String> retired : List.of(Map.entry(TAB_ORDER, "3,1,0,2"),
                Map.entry(ENABLED_TABS, "3,0"))) {
            var input = new HashMap<String, Object>(SCHEMA.defaults());
            input.put(retired.getKey(), retired.getValue());
            expectIllegalArgument(() -> SCHEMA.validate(input));
            try {
                ConfigCodec.encode(SCHEMA, input, true);
                throw new AssertionError("retired home-bar setting accepted for writing: " + retired.getKey());
            } catch (IllegalArgumentException expected) { }
        }
        var oldSchema = oldHomeBarSchema(true);
        for (Map.Entry<String, String> invalid : List.of(
                Map.entry(TAB_ORDER, ""), Map.entry(TAB_ORDER, "0,0,1,2"),
                Map.entry(TAB_ORDER, "0,1,2,4"), Map.entry(TAB_ORDER, "0, 1,2,3"),
                Map.entry(ENABLED_TABS, "0,0"), Map.entry(ENABLED_TABS, "4"),
                Map.entry(ENABLED_TABS, "0,1,"), Map.entry(ENABLED_TABS, "0,1,2,3,0"))) {
            var oldValues = new HashMap<String, Object>(oldSchema.defaults());
            oldValues.put(invalid.getKey(), invalid.getValue());
            byte[] bytes = ConfigCodec.encode(oldSchema, oldValues, true);
            try {
                ConfigCodec.decode(SCHEMA, bytes, true);
                throw new AssertionError("invalid retired home-bar setting accepted: " + invalid);
            } catch (IOException expected) { }
        }
        var validEmpty = new HashMap<String, Object>(oldSchema.defaults());
        validEmpty.put(ENABLED_TABS, "");
        var restored = ConfigCodec.decode(SCHEMA,
                ConfigCodec.encode(oldSchema, validEmpty, false), false);
        check(!restored.containsKey(ENABLED_TABS), "valid historical all-hidden setting is discarded, not applied");

        byte[] corrupt = ConfigCodec.encode(SCHEMA, configured(), true);
        corrupt[corrupt.length - 1] ^= 1;
        try {
            ConfigCodec.decodeCurrentOrLegacy(corrupt, true);
            throw new AssertionError("corrupt backup accepted");
        } catch (IOException expected) { }
    }

    private static void independentActivationAndCatalog() throws IOException {
        FeatureDefinition homeBar = definition(FloatingHomeBarSettings.ID);
        FeatureDefinition header = definition(FloatingChatHeaderSettings.ID);
        FeatureDefinition footer = definition(FloatingChatFooterSettings.ID);
        for (int state = 0; state < 16; state++) {
            var values = configured();
            boolean homeBarEnabled = (state & 1) != 0;
            boolean headerEnabled = (state & 2) != 0;
            boolean footerEnabled = (state & 4) != 0;
            boolean customIconsEnabled = (state & 8) != 0;
            values.put(FloatingHomeBarSettings.ENABLED.id(), homeBarEnabled);
            values.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), customIconsEnabled);
            values.put(FloatingChatHeaderSettings.ENABLED.id(), headerEnabled);
            values.put(FloatingChatFooterSettings.ENABLED.id(), footerEnabled);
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
                check(restored.equals(values), "all live settings and independent activations restore");
            }
        }
        check(homeBar.title().equals(FloatingHomeBarSettings.TITLE)
                && homeBar.route().equals(FloatingHomeBarSettings.ROUTE), "consistent registered title and real route");
        check(homeBar.settings().equals(FloatingHomeBarSettings.ALL_SETTINGS), "all live settings registered");
        check(homeBar.activationSwitches().equals(List.of(FloatingHomeBarSettings.ENABLED)), "only explicit enabled switch activates");
        check(FeatureCatalog.search(FloatingHomeBarSettings.TITLE).equals(List.of(homeBar.catalogEntry())), "unique direct search");
        for (String query : List.of("美化功能", "悬浮扩展", "页面排序", "隐藏页面")) {
            boolean found = FeatureCatalog.search(query).stream().anyMatch(entry -> entry.id().equals(homeBar.id()));
            boolean retiredSearch = query.equals("页面排序") || query.equals("隐藏页面");
            check(found != retiredSearch, "catalog search phrase retirement: " + query);
        }
        check(homeBar.budget().modifyingTargets() == 8 && homeBar.budget().afterTargets() == 10
                && homeBar.budget().handles() == 23
                && homeBar.budget().ownedHandles() == 3 && homeBar.budget().capabilityLeases() == 2
                && homeBar.budget().cacheEntries() == 34 && homeBar.budget().cacheBytes() == 136 * 1024 * 1024
                && homeBar.resourceLimit() == 23, "updated resource/cleanup budget follows fixed-page installer");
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
