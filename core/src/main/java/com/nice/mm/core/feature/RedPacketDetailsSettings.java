package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent, opt-in enhancement of native red-packet details. */
public final class RedPacketDetailsSettings {
    public static final String ID = "red_packet_details";
    public static final String TITLE = "红包显示详情";
    public static final String ROUTE = "red-packet-details";
    // Admission weight for bounded metadata, weak row snapshots and queued rewrites; not eager RAM.
    public static final long STATE_BYTES = 1024L * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);
    private RedPacketDetailsSettings() { }
}
