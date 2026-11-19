package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

public final class RemoveRestrictionsSettings {
    public static final String ID = "remove_restrictions";
    public static final String TITLE = "移除拦截";
    public static final String ROUTE = "remove-restrictions";
    public static final SettingKey<Boolean> TYPING = toggle("typing");
    public static final SettingKey<Boolean> CALL_MEDIA = toggle("call_media");
    public static final SettingKey<Boolean> FORWARD = toggle("forward");
    public static final List<SettingKey<Boolean>> SWITCHES = List.of(TYPING, CALL_MEDIA, FORWARD);

    private static SettingKey<Boolean> toggle(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1,
                BackupPolicy.INCLUDE, value -> true);
    }

    private RemoveRestrictionsSettings() { }
}
