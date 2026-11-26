package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Source-equivalent 14 slots and two switches, all under the unified configuration/backup schema. */
public final class MessageBubbleSettings {
    public static final String ID = "message_bubble";
    public static final String TITLE = "消息气泡";
    public static final String ROUTE = MessageTextColorSettings.GROUP_ROUTE + "/bubble";
    public static final long MAX_FILE_BYTES = 32L * 1024 * 1024;
    public static final int MAX_DIMENSION = 2048;
    public static final long MAX_PIXELS = 2_000_000L;
    private static final Pattern MEDIA_REFERENCE = Pattern.compile("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}");
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Boolean> SEPARATE_DARK_MODE = new SettingKey<>(ID + ".separate_dark_mode", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);

    public enum Kind {
        GENERAL("普通消息"), RED_PACKET("红包消息"), TRANSFER("转账消息"), SYSTEM("系统消息");
        private final String title;
        Kind(String title) { this.title = title; }
        public String title() { return title; }
    }
    public enum Slot {
        LEFT_LIGHT("left_light.image", "左侧浅色气泡", Kind.GENERAL, false, false),
        RIGHT_LIGHT("right_light.image", "右侧浅色气泡", Kind.GENERAL, true, false),
        LEFT_DARK("left_dark.image", "左侧深色气泡", Kind.GENERAL, false, true),
        RIGHT_DARK("right_dark.image", "右侧深色气泡", Kind.GENERAL, true, true),
        RED_PACKET_LEFT_LIGHT("red_packet_left_light.image", "红包左侧浅色气泡", Kind.RED_PACKET, false, false),
        RED_PACKET_RIGHT_LIGHT("red_packet_right_light.image", "红包右侧浅色气泡", Kind.RED_PACKET, true, false),
        RED_PACKET_LEFT_DARK("red_packet_left_dark.image", "红包左侧深色气泡", Kind.RED_PACKET, false, true),
        RED_PACKET_RIGHT_DARK("red_packet_right_dark.image", "红包右侧深色气泡", Kind.RED_PACKET, true, true),
        TRANSFER_LEFT_LIGHT("transfer_left_light.image", "转账左侧浅色气泡", Kind.TRANSFER, false, false),
        TRANSFER_RIGHT_LIGHT("transfer_right_light.image", "转账右侧浅色气泡", Kind.TRANSFER, true, false),
        TRANSFER_LEFT_DARK("transfer_left_dark.image", "转账左侧深色气泡", Kind.TRANSFER, false, true),
        TRANSFER_RIGHT_DARK("transfer_right_dark.image", "转账右侧深色气泡", Kind.TRANSFER, true, true),
        SYSTEM_LIGHT("system_light.image", "系统消息浅色气泡", Kind.SYSTEM, false, false),
        SYSTEM_DARK("system_dark.image", "系统消息深色气泡", Kind.SYSTEM, false, true);

        private final String sourceFileName;
        private final String title;
        private final Kind kind;
        private final boolean outgoing;
        private final boolean dark;
        private final SettingKey<String> setting;
        Slot(String sourceFileName, String title, Kind kind, boolean outgoing, boolean dark) {
            this.sourceFileName = sourceFileName;
            this.title = title;
            this.kind = kind;
            this.outgoing = outgoing;
            this.dark = dark;
            setting = new SettingKey<>(ID + "." + sourceFileName.substring(0, sourceFileName.indexOf('.')), ID,
                    String.class, "", 1, BackupPolicy.INCLUDE,
                    value -> value.isEmpty() || MEDIA_REFERENCE.matcher(value).matches());
        }
        public String sourceFileName() { return sourceFileName; }
        public String title() { return title; }
        public Kind kind() { return kind; }
        public boolean outgoing() { return outgoing; }
        public boolean dark() { return dark; }
        public SettingKey<String> setting() { return setting; }
    }
    public static final List<SettingKey<?>> ALL_SETTINGS;
    static {
        var settings = new ArrayList<SettingKey<?>>();
        settings.add(ENABLED);
        settings.add(SEPARATE_DARK_MODE);
        for (Slot slot : Slot.values()) settings.add(slot.setting());
        ALL_SETTINGS = List.copyOf(settings);
    }
    public static Slot resolve(Kind kind, boolean outgoing, boolean dark) {
        for (Slot slot : Slot.values()) {
            if (slot.kind() == kind && slot.dark() == dark && (kind == Kind.SYSTEM || slot.outgoing() == outgoing))
                return slot;
        }
        throw new IllegalArgumentException("Unknown bubble kind");
    }
    /** Only the source's same-kind dark-to-light fallback; never substitute another category. */
    public static List<Slot> candidates(Kind kind, boolean outgoing, boolean dark, boolean separateDark) {
        boolean useDark = dark && separateDark;
        Slot requested = resolve(kind, outgoing, useDark);
        return useDark ? List.of(requested, resolve(kind, outgoing, false)) : List.of(requested);
    }
    private MessageBubbleSettings() { }
}
