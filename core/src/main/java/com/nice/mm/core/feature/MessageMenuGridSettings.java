package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Settings for the native single-message menu grid; all values are persisted by Nice. */
public final class MessageMenuGridSettings {
    public static final String ID = "message_menu_grid";
    public static final String TITLE = "消息菜单扩展";
    public static final String ROUTE = "message-menu-grid";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Integer> COLUMNS = new SettingKey<>(
            ID + ".columns", ID, Integer.class, 5, 1, BackupPolicy.INCLUDE,
            value -> value >= 5 && value <= 8);
    public static final SettingKey<Integer> MAX_ROWS = new SettingKey<>(
            ID + ".max_rows", ID, Integer.class, 3, 1, BackupPolicy.INCLUDE,
            value -> value >= 3 && value <= 5);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, COLUMNS, MAX_ROWS);
    private MessageMenuGridSettings() { }
}
