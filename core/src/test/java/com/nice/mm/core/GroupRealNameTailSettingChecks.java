package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.GroupRealNameTailSettings;
import com.nice.mm.core.feature.ProfileExtensionSettings;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Source settings semantics and the real configuration/backup codec; no host or UI acceptance. */
public final class GroupRealNameTailSettingChecks {
    private static int assertions;
    private static final List<SettingKey<Boolean>> FLAGS = List.of(
            GroupRealNameTailSettings.ENABLED, GroupRealNameTailSettings.MESSAGE_QUERY,
            GroupRealNameTailSettings.VISIBLE_QUERY, GroupRealNameTailSettings.GLOBAL_PREFIX_ENABLED,
            GroupRealNameTailSettings.SHOW_GENDER, GroupRealNameTailSettings.SHOW_REGION);
    private static final List<SettingKey<String>> TEXTS = List.of(
            GroupRealNameTailSettings.GLOBAL_PREFIX, GroupRealNameTailSettings.GENDER_MALE_TEXT,
            GroupRealNameTailSettings.GENDER_FEMALE_TEXT, GroupRealNameTailSettings.GENDER_UNKNOWN_TEXT);
    private static final List<SettingKey<String>> COLORS = List.of(
            GroupRealNameTailSettings.TAIL_COLOR, GroupRealNameTailSettings.BRACKET_COLOR,
            GroupRealNameTailSettings.GENDER_COLOR, GroupRealNameTailSettings.REGION_COLOR);
    private static final List<SettingKey<Integer>> WEIGHTS = List.of(
            GroupRealNameTailSettings.TAIL_WEIGHT, GroupRealNameTailSettings.BRACKET_WEIGHT,
            GroupRealNameTailSettings.GENDER_WEIGHT, GroupRealNameTailSettings.REGION_WEIGHT);

    private GroupRealNameTailSettingChecks() { }

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    private static FeatureDefinition definition() {
        return FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(GroupRealNameTailSettings.ID)).findFirst().orElseThrow();
    }

    private static void metadata(ConfigSchema schema, FeatureDefinition definition) {
        Map<String, Object> expected = Map.ofEntries(
                Map.entry("enable", false), Map.entry("message_query", true), Map.entry("visible_query", true),
                Map.entry("global_prefix_enable", false), Map.entry("show_gender", false), Map.entry("show_region", false),
                Map.entry("global_prefix", ""), Map.entry("gender_male_text", "男"),
                Map.entry("gender_female_text", "女"), Map.entry("gender_unknown_text", ""),
                Map.entry("tail_color", ""), Map.entry("bracket_color", ""),
                Map.entry("gender_color", ""), Map.entry("region_color", ""),
                Map.entry("tail_weight", 400), Map.entry("bracket_weight", 400),
                Map.entry("gender_weight", 400), Map.entry("region_weight", 400));
        check(definition.title().equals("实名尾字") && definition.route().equals("group-real-name-tail"),
                "Independent group feature title and route");
        check(definition.settings().equals(GroupRealNameTailSettings.ALL_SETTINGS)
                && definition.settings().size() == 18, "Exactly the 18 source settings");
        check(new HashSet<>(definition.settings().stream().map(SettingKey::id).toList()).size() == 18,
                "No duplicate field IDs");
        check(definition.activationSwitches().equals(List.of(GroupRealNameTailSettings.ENABLED)),
                "Only the source master switch activates the feature");
        check(definition.budget().modifyingTargets() == 5 && definition.budget().handles() == 9
                && definition.budget().ownedHandles() == 4 && definition.budget().cacheBytes() == 6L * 1024 * 1024,
                "Dedicated Pat-before target and handle are admitted without new owned/cache capacity");
        check(!definition.enabledIn(schema.defaults()), "Group real-name suffix defaults off");
        check(FeatureCatalog.search("实名尾字").stream().filter(item -> item.id().equals(definition.id())
                && item.route().equals(definition.route())).count() == 1, "Search reaches the independent group route");
        for (var key : definition.settings()) {
            check(key.id().startsWith("real_name_tail.") && key.featureId().equals(definition.id()),
                    "Every field belongs to this feature");
            check(key.backupPolicy() == BackupPolicy.INCLUDE && key.sinceVersion() == 1,
                    "Every field has explicit version and backup metadata");
            check(schema.keys().contains(key) && expected.get(key.id().substring("real_name_tail.".length()))
                    .equals(key.defaultValue()), "Registered source default: " + key.id());
            check(!ProfileExtensionSettings.ALL_SETTINGS.contains(key), "No alias to the profile real-name feature");
        }
    }

    private static void rejectValue(ConfigSchema schema, SettingKey<?> key, Object value) {
        check(!key.accepts(value), "Reject invalid value for " + key.id());
        var input = new HashMap<String, Object>();
        input.put(key.id(), value);
        try { schema.validate(input); }
        catch (IllegalArgumentException expected) { assertions++; return; }
        throw new AssertionError("Schema accepted invalid " + key.id());
    }

    /** Make a checksummed, otherwise valid old payload to test real decoder validation. */
    private static byte[] uncheckedValue(SettingKey<?> key, Object value, boolean backup) throws IOException {
        SettingKey<?> unchecked;
        if (value instanceof Boolean flag) {
            unchecked = new SettingKey<>(key.id(), key.featureId(), Boolean.class, flag,
                    1, BackupPolicy.INCLUDE, candidate -> true);
        } else if (value instanceof Integer number) {
            unchecked = new SettingKey<>(key.id(), key.featureId(), Integer.class, number,
                    1, BackupPolicy.INCLUDE, candidate -> true);
        } else if (value instanceof String text) {
            unchecked = new SettingKey<>(key.id(), key.featureId(), String.class, text,
                    1, BackupPolicy.INCLUDE, candidate -> true);
        } else throw new AssertionError("Unsupported fixture type");
        return ConfigCodec.encode(new ConfigSchema(List.of(unchecked)), Map.of(), backup);
    }

    private static void rejectStored(SettingKey<?> key, Object value, boolean backup) throws IOException {
        byte[] data = uncheckedValue(key, value, backup);
        try { ConfigCodec.decodeCurrentOrLegacy(data, backup); }
        catch (IOException expected) { assertions++; return; }
        throw new AssertionError("Decoder accepted invalid " + key.id());
    }

    private static void invalidTypes(ConfigSchema schema) throws IOException {
        for (var key : GroupRealNameTailSettings.ALL_SETTINGS) {
            rejectValue(schema, key, null);
            List<Object> invalid = key.type() == Boolean.class ? List.of("false", 0)
                    : key.type() == String.class ? List.of(false, 100) : List.of("400", true);
            for (Object value : invalid) {
                rejectValue(schema, key, value);
                for (boolean backup : new boolean[]{false, true}) rejectStored(key, value, backup);
            }
        }
    }

    private static void text(ConfigSchema schema) throws IOException {
        for (var key : TEXTS) {
            int max = key == GroupRealNameTailSettings.GLOBAL_PREFIX ? 8 : 12;
            check(key.accepts("") && key.accepts("字".repeat(max)), "Empty and exact UTF-16 text boundary");
            for (String value : List.of("字".repeat(max + 1), " a", "a ", "a\nb", "a\rb", "a\tb", "\u00A0a")) {
                rejectValue(schema, key, value);
                for (boolean backup : new boolean[]{false, true}) rejectStored(key, value, backup);
            }
            check(GroupRealNameTailSettings.cleanText("字".repeat(max + 1), max).equals("字".repeat(max)),
                    "Source take keeps the configured UTF-16 limit");
        }
        char[] spaces = {'\t', '\n', '\u000B', '\f', '\r', '\u001C', '\u001D', '\u001E', '\u001F',
                ' ', '\u00A0', '\u1680', '\u2000', '\u2001', '\u2002', '\u2003', '\u2004', '\u2005',
                '\u2006', '\u2007', '\u2008', '\u2009', '\u200A', '\u2028', '\u2029', '\u202F', '\u205F', '\u3000'};
        for (char space : spaces)
            check(GroupRealNameTailSettings.cleanText(space + "甲" + space, 8).equals("甲"),
                    "Kotlin trim includes whitespace/space-char U+" + Integer.toHexString(space));
        check(GroupRealNameTailSettings.cleanText(null, 8).isEmpty(), "Null UI input normalizes to empty");
        check(GroupRealNameTailSettings.cleanText(" a\nb\rc\td ", 8).equals("a b c d"),
                "Replace only newline, carriage return and tab after trimming");
        check(GroupRealNameTailSettings.cleanText("a\u00A0b", 8).equals("a\u00A0b"), "Internal Unicode space is retained");
        check(GroupRealNameTailSettings.cleanText("\u0000a\u0000", 8).equals("\u0000a\u0000"),
                "Kotlin trim does not discard arbitrary low control characters");
        check(GroupRealNameTailSettings.cleanText("1234567 x", 8).equals("1234567 "),
                "Source takes after trimming without adding a second trim");
        check(GroupRealNameTailSettings.cleanText("123456\uD83D\uDE00x", 8).equals("123456\uD83D\uDE00"),
                "Source limit counts supplementary characters as two UTF-16 units");
    }

    private static void colorsAndWeights(ConfigSchema schema) throws IOException {
        for (var key : COLORS) {
            for (String value : List.of("", "#AABBCC", "#00112233", "#AABBCC,#DDEEFF", "#00112233,#44556677"))
                check(key.accepts(value), "Default, RGB, ARGB and two-color endpoints accepted");
            for (String value : List.of("abc123", "#aabbcc", " #AABBCC", "#ABC", "#12345G", "#AABBCC-#DDEEFF",
                    "#AABBCC，#DDEEFF", "#AABBCC,#DDEEFF,#112233")) {
                rejectValue(schema, key, value);
                for (boolean backup : new boolean[]{false, true}) rejectStored(key, value, backup);
            }
        }
        String[][] colors = {{" 11aa33 ", "#11AA33"}, {"#0011aAbB，112233,445566", "#0011AABB,#112233"},
                {"bad-ff00aa", "#FF00AA"}, {"FFAABBCC-00112233", "#FFAABBCC,#00112233"},
                {"\u00A0abcDef\u3000", "#ABCDEF"}, {"#12345", ""}, {"", ""}};
        for (var pair : colors)
            check(GroupRealNameTailSettings.cleanColor(pair[0]).equals(pair[1]), "Source color normalizer: " + pair[0]);
        check(GroupRealNameTailSettings.cleanColor(null).isEmpty(), "Null color uses native default");
        for (var key : WEIGHTS) {
            for (int value = 100; value <= 900; value += 100) check(key.accepts(value), "All nine source font weights");
            for (int value : new int[]{Integer.MIN_VALUE, 0, 99, 101, 149, 450, 901, Integer.MAX_VALUE}) {
                rejectValue(schema, key, value);
                for (boolean backup : new boolean[]{false, true}) rejectStored(key, value, backup);
            }
        }
        int[][] weights = {{Integer.MIN_VALUE, 100}, {99, 100}, {100, 100}, {149, 100}, {150, 200},
                {449, 400}, {450, 500}, {899, 900}, {900, 900}, {901, 900}, {Integer.MAX_VALUE, 900}};
        for (var pair : weights)
            check(GroupRealNameTailSettings.cleanWeight(pair[0]) == pair[1], "Source clamp and half-up weight rounding");
        check(!GroupRealNameTailSettings.isCleanWeight(null), "Null font weight rejected");
    }

    private static void roundTrips(ConfigSchema schema, FeatureDefinition definition) throws IOException {
        for (int mask = 0; mask < 64; mask++) {
            var values = new HashMap<String, Object>(schema.defaults());
            for (int index = 0; index < FLAGS.size(); index++) values.put(FLAGS.get(index).id(), (mask & (1 << index)) != 0);
            values.put(ProfileExtensionSettings.REAL_NAME.id(), true);
            check(definition.enabledIn(values) == ((mask & 1) != 0), "Sub-options and profile flag do not activate the group feature");
            for (boolean backup : new boolean[]{false, true}) {
                var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, values, backup), backup);
                for (var key : GroupRealNameTailSettings.ALL_SETTINGS)
                    check(restored.get(key.id()).equals(values.get(key.id())), "All 64 flag states retain explicit false locally/in backup");
                check(Boolean.TRUE.equals(restored.get(ProfileExtensionSettings.REAL_NAME.id())), "Profile real-name option stays independent");
            }
        }
        var custom = new HashMap<String, Object>(schema.defaults());
        for (var flag : FLAGS) custom.put(flag.id(), true);
        custom.put(GroupRealNameTailSettings.MESSAGE_QUERY.id(), false);
        custom.put(GroupRealNameTailSettings.VISIBLE_QUERY.id(), false);
        for (var key : TEXTS) custom.put(key.id(), "实名 自定义");
        for (int index = 0; index < COLORS.size(); index++) {
            custom.put(COLORS.get(index).id(), index % 2 == 0 ? "#00112233,#44556677" : "#ABCDEF");
            custom.put(WEIGHTS.get(index).id(), 100 + index * 200);
        }
        for (boolean backup : new boolean[]{false, true}) {
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, custom, backup), backup);
            for (var key : GroupRealNameTailSettings.ALL_SETTINGS)
                check(restored.get(key.id()).equals(custom.get(key.id())), "All 18 customized fields round-trip");
            var old = new ConfigSchema(schema.keys().stream()
                    .filter(key -> !key.featureId().equals(definition.id())).toList());
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, Map.of(), backup), backup).equals(schema.defaults()),
                    "Old configuration/backup adds all 18 source defaults");
            for (var missing : GroupRealNameTailSettings.ALL_SETTINGS) {
                var partial = new ConfigSchema(schema.keys().stream().filter(key -> key != missing).toList());
                var input = new HashMap<>(custom);
                input.remove(missing.id());
                var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(partial, input, backup), backup);
                for (var key : GroupRealNameTailSettings.ALL_SETTINGS)
                    check(migrated.get(key.id()).equals(key == missing ? key.defaultValue() : custom.get(key.id())),
                            "A missing field defaults without changing other options");
            }
            byte[] damaged = ConfigCodec.encode(schema, custom, backup);
            damaged[damaged.length - 1] ^= 1;
            try { ConfigCodec.decodeCurrentOrLegacy(damaged, backup); }
            catch (IOException expected) { assertions++; continue; }
            throw new AssertionError("Corrupt real-name suffix backup accepted");
        }
    }

    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var definition = definition();
        metadata(schema, definition);
        invalidTypes(schema);
        text(schema);
        colorsAndWeights(schema);
        roundTrips(schema, definition);
        System.out.println("PASS group real-name suffix core: " + assertions
                + " assertions; 18 settings, 64 flag states, Kotlin text/color/weight semantics, local/backup round trips,"
                + " missing-field migration and invalid/corrupt payload rejection; no native/UI acceptance");
    }
}
