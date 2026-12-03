package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.grouprename.GroupRenameConfig;
import java.util.List;

/** Independent source-compatible notice/send switches; every user setting is backed up. */
public final class GroupRenameMonitorSettings {
    public static final String ID = "group_rename_monitor";
    public static final String TITLE = "改名监控";
    public static final String ROUTE = "group-rename-monitor";
    public static final int STATE_BYTES = 40 * 1024 * 1024;
    public static final String DEFAULT_NOTICE = "%oldGroupNickname% 改名为 %newGroupNickname%(%userWxid%)";
    public static final String DEFAULT_TEXT = "%userName% 将群内昵称从“%oldGroupNickname%”修改为“%newGroupNickname%”";
    public static final String DEFAULT_CARD_TITLE = "%userName% 修改了群内昵称";
    public static final String DEFAULT_CARD_DESC = "旧昵称：%oldGroupNickname%\n新昵称：%newGroupNickname%\n时间：%time%";
    public static final SettingKey<Boolean> NOTICE_ENABLE = flag("notice_enable");
    public static final SettingKey<Boolean> SEND_ENABLE = flag("send_enable");
    public static final SettingKey<String> NOTICE_TEXT = text("notice_text", DEFAULT_NOTICE);
    public static final SettingKey<String> NOTICE_SCOPE = choice("notice_scope", "all", List.of("all", "specific"));
    public static final SettingKey<String> NOTICE_GROUPS = groups("notice_groups");
    public static final SettingKey<String> LISTEN_GROUPS = groups("listen_groups");
    public static final SettingKey<Integer> DELAY_SECONDS = new SettingKey<>(ID + ".delay_seconds", ID,
            Integer.class, 0, 1, BackupPolicy.INCLUDE, value -> value >= 0 && value <= 600);
    public static final SettingKey<String> PROMPT_TYPE = choice("prompt_type", "text", List.of("text", "card", "both"));
    public static final SettingKey<String> BOTH_ORDER = choice("both_order", "text_first", List.of("text_first", "card_first"));
    public static final SettingKey<String> TEXT = text("text", DEFAULT_TEXT);
    public static final SettingKey<String> CARD_TITLE = text("card_title", DEFAULT_CARD_TITLE);
    public static final SettingKey<String> CARD_DESC = text("card_desc", DEFAULT_CARD_DESC);
    public static final SettingKey<String> WXID_COLOR = new SettingKey<>(ID + ".wxid_color", ID, String.class,
            "#576B95", 1, BackupPolicy.INCLUDE, value -> value.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"));
    public static final SettingKey<String> TEMPLATES = new SettingKey<>(ID + ".templates", ID, String.class,
            "", 1, BackupPolicy.INCLUDE, GroupRenameConfig::validTemplates);
    public static final SettingKey<String> GROUP_RULES = new SettingKey<>(ID + ".group_rules", ID, String.class,
            "", 1, BackupPolicy.INCLUDE, GroupRenameConfig::validRules);
    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(NOTICE_ENABLE, SEND_ENABLE);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(NOTICE_ENABLE, SEND_ENABLE, NOTICE_TEXT,
            NOTICE_SCOPE, NOTICE_GROUPS, LISTEN_GROUPS, DELAY_SECONDS, PROMPT_TYPE, BOTH_ORDER,
            TEXT, CARD_TITLE, CARD_DESC, WXID_COLOR, TEMPLATES, GROUP_RULES);
    private GroupRenameMonitorSettings() { }
    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }
    private static SettingKey<String> text(String name, String initial) {
        return new SettingKey<>(ID + "." + name, ID, String.class, initial, 1,
                BackupPolicy.INCLUDE, value -> value.length() <= GroupRenameConfig.MAX_TEXT);
    }
    private static SettingKey<String> choice(String name, String initial, List<String> values) {
        return new SettingKey<>(ID + "." + name, ID, String.class, initial, 1,
                BackupPolicy.INCLUDE, values::contains);
    }
    private static SettingKey<String> groups(String name) {
        return new SettingKey<>(ID + "." + name, ID, String.class, "", 1,
                BackupPolicy.INCLUDE, GroupRenameConfig::validGroups);
    }
}
