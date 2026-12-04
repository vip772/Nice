package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Chat attachment picker presentation only; media selection remains native. */
public final class HalfScreenAlbumSettings {
    public static final String ID = "half_screen_album";
    public static final String TITLE = "半屏相册";
    public static final String ROUTE = "half-screen-album";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private HalfScreenAlbumSettings() { }
}
