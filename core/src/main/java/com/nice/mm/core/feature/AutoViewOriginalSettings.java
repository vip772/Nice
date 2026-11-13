package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent, default-off setting included in Nice configuration and backup. */
public final class AutoViewOriginalSettings {
    public static final String ID = "auto_view_original";
    public static final String ROUTE = "auto-view-original";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private AutoViewOriginalSettings() { }
}
