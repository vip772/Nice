package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Source-compatible modes and results; all four settings are included in backups. */
public final class GameEmojiSettings {
    public static final String ID = "game_emoji_result";
    public static final String ROUTE = "game-emoji";
    public static final SettingKey<Boolean> FIXED_RESULT = flag("fixed_result");
    public static final SettingKey<Boolean> PICK_BEFORE_SEND = flag("pick_before_send");
    public static final SettingKey<Integer> DICE_RESULT = result("dice_result", 6);
    public static final SettingKey<Integer> RPS_RESULT = result("rps_result", 3);
    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(FIXED_RESULT, PICK_BEFORE_SEND);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(FIXED_RESULT, PICK_BEFORE_SEND, DICE_RESULT, RPS_RESULT);

    private GameEmojiSettings() { }

    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    }

    private static SettingKey<Integer> result(String name, int maximum) {
        return new SettingKey<>(ID + "." + name, ID, Integer.class, 1, 1, BackupPolicy.INCLUDE,
                value -> value >= 1 && value <= maximum);
    }
}
