package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent, default-off menu action, persisted and backed up through Nice configuration. */
public final class QuickTerminateSettings {
    public static final String ID = "quick_terminate";
    public static final String ROUTE = "quick-terminate";
    public static final String TITLE = "一键强停";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private QuickTerminateSettings() { }
}
