package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Homepage conversation decoration; no dependency on another appearance switch. */
public final class HomeCapsuleSettings {
    public static final String ID = "home_capsule_list";
    public static final String ROUTE = "home-capsule-list";
    public static final String TITLE = "首页胶囊列表";
    public static final int MAX_ROWS = 128;
    public static final int MAX_LISTS = 2;
    // Weak indexes, row-owned outline/elevation/drawable/listener, two callback lanes,
    // and one cached native gradient per glass row (including retained cleanup debt).
    // Admission weight, not measured process RAM; no retained bitmap or Activity.
    public static final long STATE_BYTES = MAX_ROWS * 4096L + 8192L;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Integer> SHADOW = new SettingKey<>(
            ID + ".shadow", ID, Integer.class, 2, 1, BackupPolicy.INCLUDE, value -> value >= 0 && value <= 4);
    public static final SettingKey<Boolean> GLASS = new SettingKey<>(
            ID + ".glass", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, SHADOW, GLASS);

    private HomeCapsuleSettings() { }
}
