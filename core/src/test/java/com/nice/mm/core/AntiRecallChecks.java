package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Backup upgrade and independent runtime generations, without host/user data. */
public final class AntiRecallChecks {
    private AntiRecallChecks() { }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }

    public static void main(String[] args) throws Exception {
        check(AntiRecallPolicy.shouldBlock("wxid_test", 123, "甲撤回了一条消息"));
        check(AntiRecallPolicy.shouldBlock("test@chatroom", 123, ""));
        check(!AntiRecallPolicy.shouldBlock("", 123, ""));
        check(!AntiRecallPolicy.shouldBlock("wxid_test", 0, ""));
        check(!AntiRecallPolicy.shouldBlock("x".repeat(257), 123, ""));
        for (String self : List.of("你撤回了一条消息", "\"你\"撤回了一条消息", "“你”撤回了消息", "You recalled a message"))
            check(!AntiRecallPolicy.shouldBlock("wxid_test", 123, self));
        check(!AntiRecallSettings.ENABLED.defaultValue());
        check(!AntiRecallSettings.KEEP_SELF.defaultValue());
        check(AntiRecallPolicy.shouldBlock("wxid_test", 123, "你撤回了一条消息", true));
        check(!AntiRecallPolicy.shouldBlock("", 123, "你撤回了一条消息", true));
        check(NoticeTemplate.expand("{name}|{content}|{sendTime}|{recallTime}|{name}", "甲", "正文", 1, 2,
                "yyyy", Locale.ROOT).equals("甲|正文|1970|1970|甲"));
        check(NoticeTemplate.expand("{name}:{content}", "{content}", "$1\\正文\n下一行", 0, 0,
                "invalid", Locale.ROOT).equals("{content}:$1\\正文 下一行"));
        check(NoticeTemplate.expand("{sendTime}/{recallTime}/{other}", null, null, 0, 0,
                null, Locale.ROOT).equals("//{other}"));
        check(!AntiRecallSettings.NOTICE_TIME_FORMAT.accepts("bad-format"));
        check(AntiRecallSettings.NOTICE_TIME_FORMAT.accepts("yyyy-MM-dd HH:mm:ss"));
        check(!AntiRecallSettings.NOTICE_TEXT.accepts("\n"));
        check(!AntiRecallSettings.NOTICE_TEXT.accepts("x".repeat(201)));
        check(FeatureCatalog.search("无视撤回").size() == 1);
        ConfigSchema schema = ConfigSchema.standard();
        Map<String, Object> config = new HashMap<>(schema.defaults());
        config.put(AntiRecallSettings.ENABLED.id(), true);
        config.put(AntiRecallSettings.NOTICE.id(), false);
        config.put(AntiRecallSettings.KEEP_SELF.id(), true);
        config.put(AntiRecallSettings.NOTICE_MARKER.id(), true);
        config.put(AntiRecallSettings.NOTICE_TIME_FORMAT.id(), "HH:mm:ss");
        config.put(AntiRecallSettings.NOTICE_TEXT.id(), "消息已保留");
        check(FeatureCatalog.enabled(schema, config).size() == 2);
        check(FeatureCatalog.enabled(schema, config).stream().anyMatch(entry -> entry.id().equals(AntiRecallSettings.ID)));
        for (boolean backup : new boolean[]{true, false}) {
            check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, config, backup), backup).equals(config));
            List<SettingKey<?>> oldRecallKeys = new ArrayList<>(MentionExtensionSettings.ALL_SETTINGS);
            oldRecallKeys.addAll(List.of(ConfigSchema.LOGGING_ENABLED, AntiRecallSettings.ENABLED, AntiRecallSettings.NOTICE, AntiRecallSettings.NOTICE_TEXT));
            var oldRecall = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(new ConfigSchema(oldRecallKeys),
                    Map.of(AntiRecallSettings.ENABLED.id(), true, AntiRecallSettings.NOTICE_TEXT.id(), "旧自定义提示"), backup), backup);
            check(oldRecall.get(AntiRecallSettings.NOTICE_TEXT.id()).equals("旧自定义提示"));
            check(oldRecall.get(AntiRecallSettings.KEEP_SELF.id()).equals(false));
            check(oldRecall.get(AntiRecallSettings.NOTICE_TIME_FORMAT.id()).equals("yyyy-MM-dd HH:mm:ss"));
            List<SettingKey<?>> previousKeys = new ArrayList<>(MentionExtensionSettings.ALL_SETTINGS);
            previousKeys.add(ConfigSchema.LOGGING_ENABLED);
            ConfigSchema previous = new ConfigSchema(previousKeys);
            var restored = ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(previous,
                    Map.of(MentionExtensionSettings.ENABLED.id(), true), backup), backup);
            check(Boolean.TRUE.equals(restored.get(MentionExtensionSettings.ENABLED.id())));
            check(Boolean.FALSE.equals(restored.get(AntiRecallSettings.ENABLED.id())));
        }
        check(AntiRecallSettings.NOTICE.defaultValue() && AntiRecallSettings.NOTICE_MARKER.defaultValue());
        check(!AntiRecallSettings.DYNAMIC.defaultValue());
        check(AntiRecallSettings.PERIOD.defaultValue() == 2400 && AntiRecallSettings.WIDTH.defaultValue() == 3);
        check(AntiRecallSettings.STYLE.accepts(2) && !AntiRecallSettings.STYLE.accepts(3));
        check(AntiRecallSettings.PERIOD.accepts(300) && AntiRecallSettings.PERIOD.accepts(5000));
        check(!AntiRecallSettings.PERIOD.accepts(299) && !AntiRecallSettings.PERIOD.accepts(5001));
        check(AntiRecallSettings.WIDTH.accepts(1) && AntiRecallSettings.WIDTH.accepts(12));
        check(!AntiRecallSettings.WIDTH.accepts(0) && !AntiRecallSettings.WIDTH.accepts(13));
        check(AntiRecallSettings.COLORS.accepts("#aabbcc,#12345678,#fedcba"));
        for (String raw : List.of("", "#ffffff,#123456", "#123456,#123456,#GGGGGG", "#123456,#123456,#123456,"))
            check(!AntiRecallSettings.COLORS.accepts(raw));
        config.put(AntiRecallSettings.STYLE.id(), 2);
        config.put(AntiRecallSettings.COLORS.id(), "#aabbcc,#12345678,#fedcba");
        config.put(AntiRecallSettings.WIDTH.id(), 12);
        config.put(AntiRecallSettings.PERIOD.id(), 300);
        var flags = List.of(AntiRecallSettings.ENABLED, AntiRecallSettings.KEEP_SELF,
                AntiRecallSettings.NOTICE, AntiRecallSettings.NOTICE_MARKER, AntiRecallSettings.DYNAMIC);
        for (int mask = 0; mask < (1 << flags.size()); mask++) {
            Map<String, Object> state = new HashMap<>(config);
            for (int index = 0; index < flags.size(); index++) state.put(flags.get(index).id(), (mask & (1 << index)) != 0);
            for (boolean backup : new boolean[]{true, false})
                check(ConfigCodec.decodeCurrentOrLegacy(ConfigCodec.encode(schema, state, backup), backup).equals(state));
            check(state.get(AntiRecallSettings.NOTICE_TEXT.id()).equals("消息已保留"));
            check(state.get(AntiRecallSettings.NOTICE_TIME_FORMAT.id()).equals("HH:mm:ss"));
        }
        AtomicInteger recallInstalls = new AtomicInteger(), recallCloses = new AtomicInteger();
        AtomicInteger mentionInstalls = new AtomicInteger();
        FeatureContext[] old = new FeatureContext[1];
        try (FeatureContextChecks.Services resources = new FeatureContextChecks.Services()) {
            FeatureRegistry registry = new FeatureRegistry(schema, resources, "com.tencent.mm",
                    error -> { throw new AssertionError(error); });
            for (FeatureDefinition definition : FeatureDefinitions.all()) {
                registry.register(definition, context -> {
                    if (context.id().equals(AntiRecallSettings.ID)) {
                        recallInstalls.incrementAndGet(); old[0] = context;
                        context.own(recallCloses::incrementAndGet);
                    } else if (context.id().equals(MentionExtensionSettings.ID)) mentionInstalls.incrementAndGet();
                });
            }
            registry.apply(config, 3180);
            check(recallInstalls.get() == 1 && mentionInstalls.get() == 0);
            FeatureContext previous = old[0];
            config.put(MentionExtensionSettings.ENABLED.id(), true);
            registry.apply(config, 3180);
            check(recallInstalls.get() == 1 && mentionInstalls.get() == 1);
            config.put(AntiRecallSettings.NOTICE.id(), true);
            registry.apply(config, 3180);
            check(!previous.isActive() && recallInstalls.get() == 2 && recallCloses.get() == 1);
            check(mentionInstalls.get() == 1);
            config.put(AntiRecallSettings.ENABLED.id(), false);
            registry.apply(config, 3180);
            check(!old[0].isActive() && recallCloses.get() == 2 && mentionInstalls.get() == 1);
            registry.close();
        }
        System.out.println("PASS: revoke/self/invalid target policy, settings backup/upgrade, 16 flag combinations retain hidden notice text/format and original defaults, independent enable/reload/close generations");
    }
}