package com.nice.mm.core;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
/** Source precision/range and Nice real configuration/backup validation, not device acceptance. */
public final class RoundAvatarSettingChecks {
    private RoundAvatarSettingChecks() { }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(!RoundAvatarSettings.ENABLED.defaultValue());
        check(RoundAvatarSettings.RADIUS_PERCENT.defaultValue() == 50);
        check(RoundAvatarSettings.ALL_SETTINGS.size() == 2);
        check(FeatureCatalog.search("圆形头像").size() == 1);
        var schema = ConfigSchema.standard();
        for (int percent = 10; percent <= 50; percent++) {
            check(RoundAvatarSettings.factor(percent) == Math.round((percent / 100f) * 100f) / 100f);
            for (boolean backup : new boolean[]{false, true}) {
                Map<String,Object> input = new HashMap<>(schema.defaults());
                input.put(RoundAvatarSettings.ENABLED.id(), true);
                input.put(RoundAvatarSettings.RADIUS_PERCENT.id(), percent);
                check(ConfigCodec.decode(schema, ConfigCodec.encode(schema, input, backup), backup).equals(input));
            }
        }
        for (int rejected : new int[]{Integer.MIN_VALUE, -1, 0, 9, 51, Integer.MAX_VALUE})
            check(!RoundAvatarSettings.RADIUS_PERCENT.accepts(rejected));
        check(!RoundAvatarSettings.RADIUS_PERCENT.accepts(.5f));
        check(RoundAvatarSettings.normalize(-1f) == .1f && RoundAvatarSettings.normalize(1f) == .5f);
        for (var key : RoundAvatarSettings.ALL_SETTINGS) check(key.backupPolicy() == BackupPolicy.INCLUDE);
        var old = new ConfigSchema(schema.keys().stream().filter(k -> !k.featureId().equals(RoundAvatarSettings.ID)).toList());
        var imported = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(old, old.defaults(), true), true);
        check(imported.get(RoundAvatarSettings.ENABLED.id()).equals(false));
        check(imported.get(RoundAvatarSettings.RADIUS_PERCENT.id()).equals(50));
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.budget(RoundAvatarSettings.ID).cacheBytes() == RoundAvatarSettings.STATE_BYTES);
        check(plan.modifyingPartitions().get("avatar_shape_sharing") == 5);
        check(plan.total(FeatureBudget::cacheBytes) <= FeatureResourcePlan.MAX_CACHE_BYTES);
        System.out.println("PASS round avatar: 41 values/config+backup, old config defaults, invalid type/range, exact shared partition and resource totals");
    }
}
