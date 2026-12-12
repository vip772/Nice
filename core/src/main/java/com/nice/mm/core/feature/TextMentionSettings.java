package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;

/** The legacy Boolean is retained for downgrades; the specified carrier is a separate setting. */
public final class TextMentionSettings {
    public static final String ID = "mention_text";
    public static final String TITLE = "艾特文本";
    public static final String ROUTE = MentionExtensionSettings.ROUTE + "/text";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", MentionExtensionSettings.ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);

    public static final SettingKey<Integer> CARRIER = new SettingKey<>(MentionExtensionSettings.ID + ".hidden_carrier",
            MentionExtensionSettings.ID, Integer.class, 0, 1, BackupPolicy.INCLUDE,
            value -> value == 0 || value == SpecifiedMentionTargets.CARRIER);
    private TextMentionSettings() { }
}
