package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.ProfileExtensionSettings;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** End-user activation, normalization, migration and complete backup contracts. */
public final class ProfileExtensionSettingChecks {
    private ProfileExtensionSettingChecks() {}

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] arguments) throws Exception {
        var schema = ConfigSchema.standard();
        var definition =
                FeatureDefinitions.all().stream()
                        .filter(d -> d.id().equals(ProfileExtensionSettings.ID))
                        .findFirst()
                        .orElseThrow();
        var values = new HashMap<String, Object>(schema.defaults());
        check(!definition.enabledIn(values));
        check(ProfileExtensionSettings.ALL_SETTINGS.size() == 10);
        for (var key : ProfileExtensionSettings.ALL_SETTINGS)
            check(schema.keys().contains(key) && key.backupPolicy() == BackupPolicy.INCLUDE);
        for (var toggle : ProfileExtensionSettings.ACTIVATION_SWITCHES) {
            values.put(toggle.id(), true);
            check(definition.enabledIn(values));
            check(
                    FeatureCatalog.enabled(schema, values).stream()
                                    .filter(e -> e.id().equals(definition.id()))
                                    .count()
                            == 1);
            values.put(toggle.id(), false);
            check(!definition.enabledIn(values));
        }
        ProfileExtensionSettings.ACTIVATION_SWITCHES.forEach(key -> values.put(key.id(), true));
        values.put(ProfileExtensionSettings.PREFIX.id(), "此人姓");
        values.put(ProfileExtensionSettings.ADD_COLOR.id(), "#FF000000,#FF112233");
        values.put(ProfileExtensionSettings.REAL_COLOR.id(), "#123456,#112233,#AABBCC");
        values.put(ProfileExtensionSettings.JOIN_COLOR.id(), "#123456");
        values.put(ProfileExtensionSettings.INVITER_COLOR.id(), "");
        for (boolean backup : List.of(true, false)) {
            check(
                    ConfigCodec.decodeCurrentOrLegacy(
                                    ConfigCodec.encode(schema, values, backup), backup)
                            .equals(schema.validate(values)));
            var previous =
                    new ConfigSchema(
                            schema.keys().stream()
                                    .filter(k -> !k.featureId().equals(ProfileExtensionSettings.ID))
                                    .toList());
            var old =
                    ConfigCodec.decodeCurrentOrLegacy(
                            ConfigCodec.encode(previous, Map.of(), backup), backup);
            for (var key : ProfileExtensionSettings.ALL_SETTINGS)
                check(old.get(key.id()).equals(key.defaultValue()));
        }
        check(
                ProfileExtensionSettings.cleanColorSpec("invalid,123456,#AABBCC,#112233", 2)
                        .equals("#123456,#AABBCC"));
        check(ProfileExtensionSettings.cleanColorSpec("#123456,#123456", 2).equals("#123456"));
        check(ProfileExtensionSettings.headerText("**王", "").equals("实名尾字：可能是个王"));
        check(ProfileExtensionSettings.headerText("**A", "  姓  ").equals("实名尾字：姓A"));
        check(ProfileExtensionSettings.headerText("**𠀀", "").equals("实名尾字：可能是个𠀀"));
        check(ProfileExtensionSettings.headerText("**9", "前缀").equals("实名尾字：未知"));
        check(ProfileExtensionSettings.headerText("", "").equals("实名尾字：未知"));
        for (String word : List.of("资料页扩展", "资料页显示", "实名尾字", "进群时间", "邀请人"))
            check(
                    FeatureCatalog.search(word).stream()
                            .anyMatch(e -> e.id().equals(definition.id())));
        boolean rejected = false;
        try {
            schema.validate(
                    Map.of(
                            ProfileExtensionSettings.ADD_COLOR.id(),
                            "#FF000000,#FF000000,#FF000000"));
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        check(rejected);
        System.out.println(
                "PASS profile settings: five independent activators, ten backup settings,"
                    + " previous-version migration, Unicode tails, colors, validation and search");
    }
}
