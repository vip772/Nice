package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.FeatureCatalog;
import java.io.IOException;
import java.util.Map;

public final class UiFoundationChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(ConfigSchema.standard().keys().size() == 1 + com.nice.mm.core.feature.FeatureDefinitions.all().stream().mapToInt(d -> d.settings().size()).sum());
        SettingKey<Boolean> logging = ConfigSchema.LOGGING_ENABLED;
        check(!logging.defaultValue() && logging.backupPolicy() == BackupPolicy.INCLUDE);
        for (boolean backup : new boolean[] {true, false}) {
            for (boolean enabled : new boolean[] {true, false}) {
                byte[] saved = ConfigCodec.encode(ConfigSchema.standard(), Map.of(logging.id(), enabled), backup);
                check(ConfigCodec.decodeCurrentOrLegacy(saved, backup).get(logging.id()).equals(enabled));
            }
            byte[] previous = ConfigCodec.encode(new ConfigSchema(java.util.List.of()), Map.of(), backup);
            check(Boolean.FALSE.equals(ConfigCodec.decodeCurrentOrLegacy(previous, backup).get(logging.id())));
        }
        check(FeatureCatalog.all().size() == 20 && FeatureCatalog.search("置顶分组").size() == 1 && FeatureCatalog.search("分组横栏").size() == 1 && FeatureCatalog.search("首页扩展").size() == 1 && FeatureCatalog.search("一键强停").size() == 1 && FeatureCatalog.search("快捷终止").size() == 1 && FeatureCatalog.search("筛子猜拳").size() == 1 && FeatureCatalog.search("N转发").size() == 1 && FeatureCatalog.search("快捷引用复读").size() == 1 && FeatureCatalog.search("消息详情").size() == 1 && FeatureCatalog.search("消息显示时间").size() == 1 && FeatureCatalog.search("资料页扩展").size() == 1 && FeatureCatalog.search("脚本插件").size() == 1 && FeatureCatalog.search("自定义余额").size() == 1 && FeatureCatalog.search("自动收款").size() == 1 && FeatureCatalog.search("自动抢红包").size() == 1 && FeatureCatalog.search("亮屏").isEmpty() && FeatureCatalog.search("艾特").size() == 1);
        for (boolean backup : new boolean[] {true, false}) {
            byte[] old = ConfigCodec.encode(ConfigSchema.legacy(), Map.of("keep_screen_on.enabled", true), backup);
            check(ConfigCodec.decodeCurrentOrLegacy(old, backup).equals(ConfigSchema.standard().defaults()));
            byte[] current = ConfigCodec.encode(ConfigSchema.standard(), Map.of(), backup);
            check(ConfigCodec.decodeCurrentOrLegacy(current, backup).equals(ConfigSchema.standard().defaults()));
            old[10] ^= 1;
            boolean rejected = false;
            try { ConfigCodec.decodeCurrentOrLegacy(old, backup); } catch (IOException expected) { rejected = true; }
            check(rejected);
        }
        boolean rejected = false;
        ConfigSchema unknown = new ConfigSchema(java.util.List.of(new SettingKey<>("unknown", "test", Boolean.class,
                false, 1, BackupPolicy.INCLUDE, value -> true)));
        try { ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(unknown, Map.of(), true), true); }
        catch (IOException expected) { rejected = true; }
        check(rejected);
        System.out.println("PASS: removed features/toggles absent, explicit legacy migration, corrupted/unknown backup rejection, mention search catalog, logging defaults/persistence/backup/migration");
    }
}