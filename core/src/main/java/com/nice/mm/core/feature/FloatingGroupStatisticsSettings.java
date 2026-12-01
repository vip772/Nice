package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent floating group statistics; runtime snapshots are never persisted or backed up. */
public final class FloatingGroupStatisticsSettings {
    public static final String ID = "floating_group_statistics";
    public static final String TITLE = "悬浮群聊统计";
    public static final String ROUTE = "floating-extension/group-statistics";
    public static final String FRIEND_DIRECT_ID = "friend_direct";
    public static final String FRIEND_DIRECT_TITLE = "好友直达";
    public static final String FRIEND_DIRECT_ROUTE = ROUTE + "/friend-direct";
    public static final long QUERY_BYTES = 16L * 1024 * 1024;
    public static final long UI_BYTES = 1024L * 1024;
    public static final long STATE_BYTES = QUERY_BYTES + UI_BYTES;
    public static final long FRIEND_DIRECT_WORK_BYTES = 16L * 1024 * 1024;
    public static final long FRIEND_DIRECT_UI_BYTES = 1024L * 1024;
    public static final long FRIEND_DIRECT_STATE_BYTES = FRIEND_DIRECT_WORK_BYTES + FRIEND_DIRECT_UI_BYTES;
    public static final int MAX_SURFACES = 16;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, ignored -> true);
    public static final SettingKey<Boolean> FRIEND_DIRECT_ENABLED = new SettingKey<>(
            FRIEND_DIRECT_ID + ".enabled", FRIEND_DIRECT_ID, Boolean.class, false, 1,
            BackupPolicy.INCLUDE, ignored -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    public static final List<SettingKey<?>> FRIEND_DIRECT_SETTINGS = List.of(FRIEND_DIRECT_ENABLED);
    private FloatingGroupStatisticsSettings() { }
}
