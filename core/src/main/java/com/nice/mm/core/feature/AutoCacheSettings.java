package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

public final class AutoCacheSettings {
    public static final String ID = "auto_cache", ROUTE = "auto-cache";
    public static final String TYPE_MEDIA = "media", TYPE_MEDIA_PDF = "media_pdf", TYPE_ALL = "all";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID, Boolean.class,
            false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<String> TYPE = new SettingKey<>(ID + ".cache_type", ID, String.class,
            TYPE_ALL, 1, BackupPolicy.INCLUDE, value -> List.of(TYPE_MEDIA, TYPE_MEDIA_PDF, TYPE_ALL).contains(value));
    public static final SettingKey<String> CHATS = new SettingKey<>(ID + ".applicable_chats", ID, String.class,
            "", 1, BackupPolicy.INCLUDE, AutoCacheSettings::validChats);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, TYPE, CHATS);
    private AutoCacheSettings() { }
    private static boolean validChats(String value) {
        if (value.isEmpty()) return true;
        if (value.length() > 64 * 1024) return false;
        String[] ids = value.split("\\|", -1);
        if (ids.length > 512) return false;
        for (String id : ids) if (id.isBlank() || id.length() > 512 || id.indexOf('\n') >= 0 || id.indexOf('\r') >= 0) return false;
        return true;
    }
}