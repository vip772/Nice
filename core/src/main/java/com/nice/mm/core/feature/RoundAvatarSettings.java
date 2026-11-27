package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
/** Source's two-decimal factor stored losslessly as an integer percent by Nice's schema. */
public final class RoundAvatarSettings {
    public static final String ID = "round_avatar", TITLE = "圆形头像", ROUTE = "round-avatar";
    public static final int MIN_PERCENT = 10, MAX_PERCENT = 50, DEFAULT_PERCENT = 50;
    public static final long STATE_BYTES = 33L * 1024 * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Integer> RADIUS_PERCENT = new SettingKey<>(ID + ".radius_percent", ID,
            Integer.class, DEFAULT_PERCENT, 1, BackupPolicy.INCLUDE,
            value -> value >= MIN_PERCENT && value <= MAX_PERCENT);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, RADIUS_PERCENT);
    public static float normalize(float factor) {
        return Math.round(Math.max(.1f, Math.min(.5f, factor)) * 100f) / 100f;
    }
    public static float factor(int percent) { return normalize(percent / 100f); }
    private RoundAvatarSettings() { }
}
