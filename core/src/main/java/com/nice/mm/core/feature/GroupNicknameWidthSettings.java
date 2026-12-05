package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent, default-off group chat nickname width setting. */
public final class GroupNicknameWidthSettings {
    public static final String ID = "group_nickname_width";
    public static final String TITLE = "解除群成员昵称长度上限";
    public static final String ROUTE = "group-nickname-width";
    public static final long STATE_BYTES = 64L * 1024;

    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);

    private GroupNicknameWidthSettings() { }
}
