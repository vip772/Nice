package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Two source switches, independently enabled; every persistent setting participates in backup. */
public final class SwipeQuoteSettings {
    public static final String ID = "swipe_quote";
    public static final String ROUTE = "swipe-quote";
    public static final SettingKey<Boolean> QUOTE_ENABLED = flag("quote_enabled");
    public static final SettingKey<Boolean> REPEAT_ENABLED = flag("repeat_enabled");
    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(QUOTE_ENABLED, REPEAT_ENABLED);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(QUOTE_ENABLED, REPEAT_ENABLED);
    private SwipeQuoteSettings() { }
    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }
}
