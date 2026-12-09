package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
/** Independent source switches, included in unified backup and activation. */
public final class MessageForwardSettings {
    public static final String ID = "message_forward", ROUTE = "message-forward";
    public static final SettingKey<Boolean> CHAT_ENABLED = flag("chat_enabled");
    // Keep the persisted ID so the old switch value and backups continue to work.
    public static final SettingKey<Boolean> MULTI_ENABLED = flag("multi_moments_enabled");
    public static final SettingKey<Boolean> FAVORITE_ENABLED = flag("favorite_enabled");
    public static final SettingKey<Boolean> SNS_ENABLED = flag("sns_enabled");
    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(CHAT_ENABLED, MULTI_ENABLED, FAVORITE_ENABLED, SNS_ENABLED);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(CHAT_ENABLED, MULTI_ENABLED, FAVORITE_ENABLED, SNS_ENABLED);
    private MessageForwardSettings() { }
    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }
}
