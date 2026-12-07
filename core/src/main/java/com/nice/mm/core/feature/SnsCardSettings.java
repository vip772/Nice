package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Consecutive posts by one author share visual edges; native posts remain separate. */
public final class SnsCardSettings {
    public static final String ID = "sns_card";
    public static final String TITLE = "朋友圈卡片";
    public static final String ROUTE = "sns-card";
    public static final int MAX_ROWS = 128, MAX_LISTS = 2;
    // Row-owned outline/border/six-layer shadow/listeners plus weak indexes and two callback lanes.
    // No retained author/model/content/bitmap; includes cleanup debt. Admission weight, not RAM.
    public static final long STATE_BYTES = MAX_ROWS * 4096L + 8192L;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(
            ID + ".enabled", ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED);

    private SnsCardSettings() { }
}
