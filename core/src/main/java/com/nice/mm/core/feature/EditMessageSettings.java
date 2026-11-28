package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
/** Local-only edits; original bodies stay in an account-scoped host-private journal. */
public final class EditMessageSettings {
    public static final String ID = "edit_message", TITLE = "修改聊天记录", ROUTE = "edit-message";
    public static final long STATE_BYTES = 8L * 1024 * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private EditMessageSettings() { }
}
