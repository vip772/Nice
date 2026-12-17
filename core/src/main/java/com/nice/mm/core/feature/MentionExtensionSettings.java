package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Restorable preferences; specified recipients are stored by account and group, never by message. */
public final class MentionExtensionSettings {
    public static final String ID = "mention_extension";
    public static final int NOTICE_QUEUE = 32;
    public static final int NOTICE_HISTORY = 64;
    public static final int SPECIFIED_WORKERS = 16;
    // Preserve the existing 64 reflection/room/transport slots while a full notice drain and
    // one admitted batch of specified replies overlap. All still share the same byte limit.
    static final int CACHE_ENTRIES = 64 + NOTICE_HISTORY + NOTICE_QUEUE + 1 + SPECIFIED_WORKERS;
    public static final String ROUTE = "mention-extension";
    public static final SettingKey<Boolean> ENABLED = flag("enabled");
    public static final SettingKey<Boolean> ALL = flag("all");
    public static final SettingKey<Boolean> HIDDEN = flag("hidden");
    public static final SettingKey<Boolean> EMOJI = flag("emoji");
    public static final SettingKey<Boolean> HIGHLIGHT = flag("highlight");
    public static final SettingKey<Boolean> NOTICE = flag("notice");
    public static final SettingKey<Boolean> AVATAR = flag("avatar");
    public static final SettingKey<String> COMMAND = new SettingKey<>(ID + ".command", ID,
            String.class, "#aa", 1, BackupPolicy.INCLUDE, MentionExtensionSettings::validCommand);
    public static final SettingKey<String> HIGHLIGHT_COLOR = color("highlight_color", "#FFFF0000,#FFFF0000", 2);
    public static final SettingKey<String> NOTICE_COLOR = color("notice_color", "#E53935,#E53935,#E53935", 3);
    public static final SettingKey<String> AVATAR_COLOR = color("avatar_color", "#FF0000,#FF0000,#FF0000", 3);
    public static final SettingKey<String> POSITION = new SettingKey<>(ID + ".position", ID,
            String.class, "above", 1, BackupPolicy.INCLUDE, v -> v.equals("above") || v.equals("below"));
    public static final SettingKey<String> SPECIFIED_TARGETS = new SettingKey<>(ID + ".specified_targets", ID,
            String.class, "", 1, BackupPolicy.INCLUDE, SpecifiedMentionTargets::valid);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, ALL, HIDDEN, EMOJI,
            HIGHLIGHT, NOTICE, AVATAR, COMMAND, HIGHLIGHT_COLOR, NOTICE_COLOR, AVATAR_COLOR, POSITION,
            TextMentionSettings.ENABLED, TextMentionSettings.CARRIER, SPECIFIED_TARGETS);
    private MentionExtensionSettings() { }
    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1, BackupPolicy.INCLUDE, v -> true);
    }
    private static SettingKey<String> color(String name, String defaults, int stops) {
        return new SettingKey<>(ID + "." + name, ID, String.class, defaults, 1, BackupPolicy.INCLUDE,
                value -> value.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?(,#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?){" + (stops - 1) + "}"));
    }
    public static boolean validCommand(String command) {
        return !command.isBlank() && command.length() <= 64 && command.indexOf(0x200B) < 0 &&
                command.chars().noneMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c));
    }
}
