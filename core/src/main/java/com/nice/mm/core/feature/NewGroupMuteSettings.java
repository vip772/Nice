package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Opt-in, one-shot use of WeChat's native group notification setting. */
public final class NewGroupMuteSettings {
    public static final String ID = "new_group_mute";
    public static final String TITLE = "新加群免打扰";
    public static final String ROUTE = "new-group-mute";
    // Includes eight native member-list read/parse peaks, not just the tiny Join records.
    // Admission weight; no eager 32 MiB allocation. See docs/NEW_GROUP_MUTE.md.
    public static final long STATE_BYTES = 32L * 1024 * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);

    private NewGroupMuteSettings() { }
}
