package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;

public final class QuickReadSettings {
    public static final String ID = "quick_read";
    public static final String TITLE = "快捷已读";
    public static final String ROUTE = "quick-read";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".drag_enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);

    private QuickReadSettings() { }
}
