package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent settings; no messages or host identities enter backup. */
public final class AntiRecallSettings {
    public static final String ID = "anti_recall";
    public static final String ROUTE = "anti-recall";
    public static final SettingKey<Boolean> ENABLED = flag("enabled", false);
    public static final SettingKey<Boolean> NOTICE = flag("notice", true);
    public static final SettingKey<String> NOTICE_TEXT = new SettingKey<>(ID + ".notice_text", ID,
            String.class, "有人尝试撤回一条消息，原消息已保留", 1, BackupPolicy.INCLUDE,
            value -> !value.isBlank() && value.length() <= 200 &&
                    value.chars().noneMatch(Character::isISOControl));
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, NOTICE, NOTICE_TEXT);

    private AntiRecallSettings() { }

    private static SettingKey<Boolean> flag(String name, boolean defaults) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, defaults, 1,
                BackupPolicy.INCLUDE, value -> true);
    }
}
