package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureCategory;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.InputHintSettings;
import com.nice.mm.core.feature.EditMessageSettings;
import com.nice.mm.core.feature.SnsAntiRecallSettings;
import java.io.IOException;
import java.util.Map;

public final class UiFoundationChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        var mention = FeatureCatalog.search("艾特文本");
        check(mention.size() == 1 && mention.get(0).route().equals("mention-extension"));
        // Logging and the retired voice save flag are stored without feature catalog entries.
        check(ConfigSchema.standard().keys().size() == 2 + FeatureDefinitions.all().stream().mapToInt(d -> d.settings().size()).sum());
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
        check(FeatureCatalog.all().size() == 67 && FeatureCatalog.search("朋友圈卡片").size() == 1 && FeatureCatalog.search("新加群免打扰").size() == 1 && FeatureCatalog.search("屏蔽热更新").size() == 1 && FeatureCatalog.search("伪造语音时长").size() == 1 && FeatureCatalog.search("解除群成员昵称长度上限").size() == 1 && FeatureCatalog.search("聊天工具栏").size() == 1 && FeatureCatalog.search("模拟相机扫码").size() == 1 && FeatureCatalog.search("Dpi调节").size() == 1 && FeatureCatalog.search("半屏相册").size() == 1 && FeatureCatalog.search("进退群监控").size() == 1 && FeatureCatalog.search("改名监控").size() == 1 && FeatureCatalog.search("好友直达").size() == 1 && FeatureCatalog.search("消息菜单扩展").size() == 1 && FeatureCatalog.search("历史发言记录").size() == 1 && FeatureCatalog.search("自定义通知").size() == 1 && FeatureCatalog.search("聊天功能").size() >= 2 && FeatureCatalog.search("输入框提示").size() == 1 && FeatureCatalog.search("修改聊天记录").size() == 1 && FeatureCatalog.search("头像扩展").size() == 2 && FeatureCatalog.search("圆形头像").size() == 1 && FeatureCatalog.search("圆角头像").size() == 1 && FeatureCatalog.search("自定义头像").size() == 1 && FeatureCatalog.search("首页悬浮底栏").size() == 1 && FeatureCatalog.search("消息气泡").size() == 1 && FeatureCatalog.search("首页文字颜色").size() == 1 && FeatureCatalog.search("消息文本颜色").size() == 1 && FeatureCatalog.search("系统时间样式").size() == 1 && FeatureCatalog.search("悬浮扩展").size() == 4 && FeatureCatalog.search("悬浮群聊统计").size() == 1 && FeatureCatalog.search("悬浮标题栏").size() == 1 && FeatureCatalog.search("悬浮输入框").size() == 1 && FeatureCatalog.search("群员头衔").size() == 1 && FeatureCatalog.search("群成员头衔").size() == 1 && FeatureCatalog.search("莫奈取色").size() == 1 && FeatureCatalog.search("快捷已读").size() == 1 && FeatureCatalog.search("移除转发限制").size() == 1 && FeatureCatalog.search("群聊分析").size() == 1 && FeatureCatalog.search("AI总结").size() == 1 && FeatureCatalog.search("朋友圈防撤回").size() == 1 && FeatureCatalog.search("朋友圈伪集赞").size() == 1 && FeatureCatalog.search("朋友圈伪评论").size() == 1 && FeatureCatalog.search("朋友圈伪转发").size() == 1 && FeatureCatalog.search("旧版个人主页").size() == 1 && FeatureCatalog.search("置顶分组").size() == 1 && FeatureCatalog.search("分组横栏").size() == 1 && FeatureCatalog.search("首页扩展").size() == 1 && FeatureCatalog.search("一键强停").size() == 1 && FeatureCatalog.search("快捷终止").size() == 1 && FeatureCatalog.search("筛子猜拳").size() == 1 && FeatureCatalog.search("N转发").size() == 1 && FeatureCatalog.search("快捷引用复读").size() == 1 && FeatureCatalog.search("消息详情").size() == 1 && FeatureCatalog.search("消息显示时间").size() == 1 && FeatureCatalog.search("资料页扩展").size() == 1 && FeatureCatalog.search("脚本插件").size() == 1 && FeatureCatalog.search("自定义余额").size() == 1 && FeatureCatalog.search("自动收款").size() == 1 && FeatureCatalog.search("自动抢红包").size() == 1 && FeatureCatalog.search("红包显示详情").size() == 1 && FeatureCatalog.search("亮屏").isEmpty() && FeatureCatalog.search("艾特").size() == 1);
        var quote = FeatureCatalog.search("引用问小薇");
        check(quote.size() == 1 && quote.get(0).id().equals("quote_xiaowei")
                && quote.get(0).route().equals("quote-xiaowei") && quote.get(0).category() == FeatureCategory.ADVANCED);
        check(FeatureCatalog.search("引用问小微").equals(quote));
        check(FeatureCatalog.search("黑科技").contains(quote.get(0)) && !FeatureCatalog.search("聊天功能").contains(quote.get(0)));
        check(!FeatureCatalog.enabled(ConfigSchema.standard(), Map.of()).contains(quote.get(0)));
        check(FeatureCatalog.enabled(ConfigSchema.standard(), Map.of("quote_xiaowei.enabled", true)).contains(quote.get(0)));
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
        var forward = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(unknown, Map.of("unknown", true), true), true);
        check(forward.containsKey("unknown") && !(forward.get("unknown") instanceof Boolean));
        check(!ConfigSchema.standard().knownValues(forward).containsKey("unknown"));
        check(Boolean.TRUE.equals(ConfigCodec.decode(unknown, ConfigCodec.encode(ConfigSchema.standard(), forward, true), true).get("unknown")));
        var grid = FeatureCatalog.search("消息菜单扩展").get(0);
        check(grid.id().equals("message_menu_grid") && grid.route().equals("message-menu-grid"));
        chatRecordFeatureConfiguration();
        snsAntiRecallConfiguration();
        GroupRealNameTailSettingChecks.main(args);
        System.out.println("PASS: removed features/toggles absent, explicit legacy migration, corrupted backup rejection and opaque format-3 preservation, search catalog, logging and SNS defaults/persistence/backup/migration");
    }

    private static void chatRecordFeatureConfiguration() throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        var input = FeatureDefinitions.all().stream().filter(item -> item.id().equals(InputHintSettings.ID)).findFirst().orElseThrow();
        var edit = FeatureDefinitions.all().stream().filter(item -> item.id().equals(EditMessageSettings.ID)).findFirst().orElseThrow();
        check(input.title().equals("输入框提示") && input.route().equals("input-hint"));
        check(edit.title().equals("修改聊天记录") && edit.route().equals("edit-message"));
        check(input.settings().equals(InputHintSettings.ALL_SETTINGS) && InputHintSettings.ALL_SETTINGS.size() == 17);
        check(edit.settings().equals(EditMessageSettings.ALL_SETTINGS) && EditMessageSettings.ALL_SETTINGS.size() == 1);
        check(InputHintSettings.ENABLED.defaultValue().equals(false));
        check(InputHintSettings.STATISTICS.defaultValue().equals(true));
        check(InputHintSettings.TEMPLATE.defaultValue().equals(InputHintSettings.DEFAULT_TEMPLATE));
        check(InputHintSettings.VARIABLES.size() == 7 && InputHintSettings.COLORS.size() == 14);
        check(EditMessageSettings.ENABLED.defaultValue().equals(false));
        for (SettingKey<?> key : java.util.stream.Stream.concat(InputHintSettings.ALL_SETTINGS.stream(), EditMessageSettings.ALL_SETTINGS.stream()).toList()) {
            check(schema.keys().contains(key) && key.backupPolicy() == BackupPolicy.INCLUDE);
        }
        for (SettingKey<String> color : InputHintSettings.COLORS)
            check(color.defaultValue().equals(InputHintSettings.DEFAULT_COLOR) && color.accepts("#FF112233") && !color.accepts("#112233"));
        var oldKeys = new java.util.ArrayList<>(schema.keys());
        oldKeys.removeAll(InputHintSettings.ALL_SETTINGS);
        oldKeys.removeAll(EditMessageSettings.ALL_SETTINGS);
        ConfigSchema previous = new ConfigSchema(oldKeys);
        for (boolean backup : new boolean[] {false, true}) {
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), backup), backup).equals(schema.defaults()));
            var configured = new java.util.HashMap<>(schema.defaults());
            configured.put(InputHintSettings.ENABLED.id(), true);
            configured.put(InputHintSettings.STATISTICS.id(), false);
            configured.put(InputHintSettings.TEMPLATE.id(), "${totalMsg}:${textWord}");
            configured.put(InputHintSettings.COLORS.get(0).id(), "#FF123456");
            configured.put(EditMessageSettings.ENABLED.id(), true);
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, configured, backup), backup).equals(configured));
        }
        check(input.budget().cacheBytes() == InputHintSettings.STATE_BYTES);
        check(edit.budget().cacheBytes() == EditMessageSettings.STATE_BYTES);
    }
    private static void snsAntiRecallConfiguration() throws Exception {
        ConfigSchema schema = ConfigSchema.standard();
        var definition = FeatureDefinitions.all().stream()
                .filter(item -> item.id().equals(SnsAntiRecallSettings.ID)).findFirst().orElseThrow();
        check(definition.title().equals(SnsAntiRecallSettings.TITLE)
                && definition.route().equals(SnsAntiRecallSettings.ROUTE));
        check(definition.activationSwitches().equals(SnsAntiRecallSettings.ACTIVATION_SWITCHES));
        check(SnsAntiRecallSettings.ALL_SETTINGS.size() == 7);
        for (SettingKey<?> key : SnsAntiRecallSettings.ALL_SETTINGS) {
            check(schema.keys().contains(key) && key.backupPolicy() == BackupPolicy.INCLUDE);
            check(key.featureId().equals(SnsAntiRecallSettings.ID));
            check(key.defaultValue().equals(key.type() == Boolean.class ? false : "[已删除]"));
        }
        var previousKeys = new java.util.ArrayList<>(schema.keys());
        previousKeys.removeAll(SnsAntiRecallSettings.ALL_SETTINGS);
        ConfigSchema previous = new ConfigSchema(previousKeys);
        for (boolean backup : new boolean[] {false, true}) {
            var migrated = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous, Map.of(), backup), backup);
            check(migrated.equals(schema.defaults()));
            var configured = new java.util.HashMap<>(schema.defaults());
            for (SettingKey<?> key : SnsAntiRecallSettings.ALL_SETTINGS) {
                configured.put(key.id(), key.type() == Boolean.class ? true
                        : key == SnsAntiRecallSettings.CUSTOM_MARK_TEXT ? "[动态已删除]" : "[评论已删除]");
            }
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, configured, backup), backup);
            check(restored.equals(configured));
            check(FeatureCatalog.enabled(schema, restored).size() == 2);
            check(FeatureCatalog.enabled(schema, restored).stream().anyMatch(entry -> entry.id().equals(SnsAntiRecallSettings.ID)));
        }
        for (boolean moment : new boolean[] {false, true}) {
            for (boolean comment : new boolean[] {false, true}) {
                var values = new java.util.HashMap<>(schema.defaults());
                values.put(SnsAntiRecallSettings.ENABLED.id(), moment);
                values.put(SnsAntiRecallSettings.COMMENT_ENABLED.id(), comment);
                values.put(SnsAntiRecallSettings.CUSTOM_MARK_ENABLED.id(), true);
                values.put(SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_ENABLED.id(), true);
                values.put(SnsAntiRecallSettings.FORCE_LEGACY_PROFILE.id(), true);
                check(definition.enabledIn(values) == (moment || comment));
                check(FeatureCatalog.enabled(schema, values).size() == (moment || comment ? 2 : 1));
            }
        }
        check(SnsAntiRecallSettings.normalizeMarkText(null).equals("[已删除]"));
        check(SnsAntiRecallSettings.normalizeMarkText(" \t\u3000\u00a0 ").equals("[已删除]"));
        check(SnsAntiRecallSettings.normalizeMarkText(" \u3000 [保 留] \u00a0").equals("[保 留]"));
        for (SettingKey<String> key : java.util.List.of(
                SnsAntiRecallSettings.CUSTOM_MARK_TEXT, SnsAntiRecallSettings.COMMENT_CUSTOM_MARK_TEXT)) {
            check(key.accepts("文".repeat(64)) && !key.accepts("文".repeat(65)));
            check(!key.accepts(null) && !key.accepts(true));
            var excessive = new java.util.HashMap<>(schema.defaults());
            excessive.put(key.id(), "文".repeat(65));
            boolean rejected = false;
            try { ConfigCodec.encode(schema, excessive, true); }
            catch (IllegalArgumentException expected) { rejected = true; }
            check(rejected);
        }
    }
}
