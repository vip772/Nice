package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** The command and generated images belong to an operation, never to persisted settings. */
public final class QuoteXiaoweiSettings {
    public static final String ID = "quote_xiaowei";
    public static final String TITLE = "引用问小薇";
    public static final String ROUTE = "quote-xiaowei";
    public static final String COMMAND = "#小薇";
    public static final String PLACEHOLDER = "小薇";
    // Admission weight: one 5 MiB SQLite reader/window, 512 KiB native bridge state,
    // and 256 KiB command/window state. Encoded files and app previews have separate owners.
    public static final long STATE_BYTES = 5L * 1024 * 1024 + 512L * 1024 + 256L * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);

    private QuoteXiaoweiSettings() { }
}
