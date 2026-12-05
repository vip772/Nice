package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
/** pl/dev recorder duration rules; persistence and backup belong to Nice. */
public final class FakeVoiceDurationSettings {
    public static final String ID = "fake_voice_duration";
    public static final String TITLE = "伪造语音时长";
    public static final String ROUTE = "fake-voice-duration";
    public static final int DEFAULT_SECONDS = 5;
    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 60;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Integer> SECONDS = new SettingKey<>(ID + ".seconds", ID,
            Integer.class, DEFAULT_SECONDS, 4, BackupPolicy.INCLUDE,
            value -> value >= MIN_SECONDS && value <= MAX_SECONDS);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, SECONDS);
    public static long durationMillis(int seconds) {
        return (long) Math.max(MIN_SECONDS, Math.min(MAX_SECONDS, seconds)) * 1000;
    }
    private FakeVoiceDurationSettings() { }
}
