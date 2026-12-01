package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent, default-off native group-member history entry. */
public final class GroupMemberHistorySettings {
    public static final String ID = "group_member_history";
    public static final String ROUTE = "group-member-history";
    public static final String TITLE = "历史发言记录";
    public static final long STATE_BYTES = 64L * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private GroupMemberHistorySettings() { }
}
