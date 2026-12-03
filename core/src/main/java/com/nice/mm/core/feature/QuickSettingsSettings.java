package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** User-requested default-on shortcut, independent of the termination action. */
public final class QuickSettingsSettings {
    public static final String ID = "quick_settings";
    // Search/enabled-list navigation reuses the existing page, not a new submenu.
    public static final String ROUTE = "quick-settings";
    public static final String TITLE = "快捷设置";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, true, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);

    private QuickSettingsSettings() { }
}
