package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

public final class MemberStatisticsSettings {
    public static final String ID = "member_statistics";
    public static final String ROUTE = "member-statistics";
    public static final SettingKey<Boolean> ENABLED = flag("enabled", false);
    
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    
    private MemberStatisticsSettings() { }
    
    private static SettingKey<Boolean> flag(String name, boolean defaults) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, defaults, 1,
                BackupPolicy.INCLUDE, value -> true);
    }
}
