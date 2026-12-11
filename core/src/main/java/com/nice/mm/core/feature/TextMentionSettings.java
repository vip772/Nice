package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;

/** Independent switch on the existing mention settings page. */
public final class TextMentionSettings {
    public static final String ID = "mention_text";
    public static final String TITLE = "艾特文本";
    public static final String ROUTE = MentionExtensionSettings.ROUTE + "/text";
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);

    private TextMentionSettings() { }
}
