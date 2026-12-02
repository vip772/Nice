package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/** Independent group membership monitor settings. Source semantics are retained; storage is Nice-owned. */
public final class GroupLeaveMonitorSettings {
    public static final String ID = "group_leave_monitor";
    public static final String TITLE = "进退群监控";
    public static final String ROUTE = "group-leave-monitor";
    public static final long STATE_BYTES = 38L * 1024 * 1024;
    public static final int MAX_MEDIA_ATTACHMENTS = 64;
    public static final long MAX_MEDIA_TOTAL_BYTES = 256L * 1024 * 1024;

    /** Bounded feature-owned state allocations; not a process-RAM measurement. */
    public static final int MAX_MEMBERS_PER_SNAPSHOT = 5000;
    public static final int MAX_CONCURRENT_MEMBERSHIP_SNAPSHOTS = 2;
    /** Detached snapshot admission weights; provider raw text and parse trees use WORKSPACE_BYTES. */
    public static final long MAX_MEMBERSHIP_SNAPSHOT_BYTES = 3L * 1024 * 1024;
    public static final long MEMBERSHIP_SNAPSHOT_BYTES = MAX_CONCURRENT_MEMBERSHIP_SNAPSHOTS
            * MAX_MEMBERSHIP_SNAPSHOT_BYTES;
    public static final long NOTICE_STATE_BYTES = 384L * 1024;
    public static final long REPLY_CHAIN_STATE_BYTES = 512L * 1024;
    public static final long REPLY_CONFIGURATION_BYTES = 16L * 1024 * 1024;
    public static final long FAVORITE_STATE_BYTES = 128L * 1024;
    public static final long FRAMEWORK_CONFIGURATION_BYTES = 4L * 1024 * 1024;
    public static final long COORDINATOR_QUEUE_BYTES = 256L * 1024;
    /** Lifetime reservation for serialized provider/config parsing plus a concurrent reply worker. */
    public static final long WORKSPACE_BYTES = 12L * 1024 * 1024;
    /** Combined transaction journal (512 KiB) and bounded callbacks/sender records (512 KiB). */
    public static final long ADAPTER_STATE_BYTES = 1024L * 1024;
    public static final long REAL_TAIL_READ_BYTES = 2L * com.nice.mm.core.realtail.GroupRealNameTailStore.MAX_WEIGHT_BYTES
            + com.nice.mm.core.realtail.GroupRealNameTailStore.MAX_SERIALIZED_BYTES;
    public static final long STATE_HEADROOM_BYTES = STATE_BYTES - MEMBERSHIP_SNAPSHOT_BYTES - NOTICE_STATE_BYTES
            - REPLY_CHAIN_STATE_BYTES - COORDINATOR_QUEUE_BYTES - WORKSPACE_BYTES - ADAPTER_STATE_BYTES
            - REAL_TAIL_READ_BYTES - REPLY_CONFIGURATION_BYTES - FAVORITE_STATE_BYTES;

    public static final String DEFAULT_JOIN_TEXT = String.join(String.valueOf((char) 10),
            "[AtWx=%userWxid%]", "欢迎进群", "时间：%time%", "群昵称：%groupName%",
            "进群者微信昵称：%userName%", "进群者群内昵称：%groupNickname%", "进群者ID：%userWxid%");
    public static final String DEFAULT_LEFT_TEXT = String.join(String.valueOf((char) 10),
            "退群通知：", "时间：%time%", "群昵称：%groupName%", "退群者微信昵称：%userName%",
            "退群者群内昵称：%groupNickname%", "退群者ID：%userWxid%");

    public static final SettingKey<Boolean> ENABLED = flag("enable", false);
    public static final SettingKey<String> LEAVE_NOTICE_TEXT = text("leave_notice_text", "%displayName%(%userWxid%) 退出了群聊", 32768);
    public static final SettingKey<String> NOTICE_SCOPE = text("notice_scope", "all", 16);
    public static final SettingKey<String> NOTICE_GROUPS = text("notice_groups", "", 32768);
    public static final SettingKey<String> WXID_COLOR = text("wxid_color", "#576B95", 64);
    public static final SettingKey<Boolean> INVITE_DETAIL_ENABLE = flag("invite_detail_enable", false);
    public static final SettingKey<String> INVITE_NOTICE_TEXT = text("invite_notice_text",
            "邀请者：%inviterName% (%inviterWxid%)\n被邀请者：%inviteeName% (%inviteeWxid%)\n累计邀请：%inviteCount%", 32768);
    public static final SettingKey<Boolean> REPLY_ENABLE = flag("reply_enable", false);
    public static final SettingKey<String> LISTEN_GROUPS = text("listen_groups", "", 32768);
    /** Local cleanup journal. Never import/export a different installation's callback generation. */
    public static final SettingKey<String> COUNT_EPOCH = new SettingKey<>(ID + ".count_epoch", ID,
            String.class, "legacy", 1, BackupPolicy.EXCLUDE_EPHEMERAL,
            value -> value.equals("legacy") || value.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"));
    public static final SettingKey<String> COUNT_RESET_ROOMS = new SettingKey<>(ID + ".count_reset_rooms", ID,
            String.class, "", 1, BackupPolicy.EXCLUDE_EPHEMERAL, GroupLeaveMonitorSettings::validResetRooms);
    public static final SettingKey<Boolean> JOIN_REPLY_ENABLE = flag("join_reply_enable", true);
    public static final SettingKey<Boolean> LEFT_REPLY_ENABLE = flag("left_reply_enable", true);
    public static final SettingKey<String> JOIN_DISABLED_GROUPS = text("join_disabled_groups", "", 32768);
    public static final SettingKey<String> LEFT_DISABLED_GROUPS = text("left_disabled_groups", "", 32768);
    public static final SettingKey<Integer> DELAY_SECONDS = integer("delay_seconds", 0, 0, 600);
    public static final SettingKey<String> PROMPT_TYPE = text("prompt_type", "text", 16);
    public static final SettingKey<String> BOTH_ORDER = text("both_order", "text_first", 16);
    public static final SettingKey<String> JOIN_TEXT = text("join_text", DEFAULT_JOIN_TEXT, 32768);
    public static final SettingKey<String> LEFT_TEXT = text("left_text", DEFAULT_LEFT_TEXT, 32768);
    public static final SettingKey<String> JOIN_CARD_TITLE = text("join_card_title", "欢迎：%userName%", 4096);
    public static final SettingKey<String> JOIN_CARD_DESC = text("join_card_desc", "ID：%userWxid%\n名片：%groupNickname%\n时间：%time%", 8192);
    public static final SettingKey<String> LEFT_CARD_TITLE = text("left_card_title", "离群：%userName%", 4096);
    public static final SettingKey<String> LEFT_CARD_DESC = text("left_card_desc", "ID：%userWxid%\n名片：%groupNickname%\n时间：%time%", 8192);
    public static final SettingKey<String> MEDIA_ORDER = text("media_order", "none", 16);
    public static final SettingKey<String> MEDIA_SEQUENCE = text("media_sequence", "image,voice,emoji,video,file,favorite", 1024);

    public static final SettingKey<String> JOIN_IMAGES = text("join_images", "", 65536);
    public static final SettingKey<String> LEFT_IMAGES = text("left_images", "", 65536);
    public static final SettingKey<String> JOIN_VOICES = text("join_voices", "", 65536);
    public static final SettingKey<String> LEFT_VOICES = text("left_voices", "", 65536);
    public static final SettingKey<String> JOIN_EMOJIS = text("join_emojis", "", 65536);
    public static final SettingKey<String> LEFT_EMOJIS = text("left_emojis", "", 65536);
    public static final SettingKey<String> JOIN_VIDEOS = text("join_videos", "", 65536);
    public static final SettingKey<String> LEFT_VIDEOS = text("left_videos", "", 65536);
    public static final SettingKey<String> JOIN_FILES = text("join_files", "", 65536);
    public static final SettingKey<String> LEFT_FILES = text("left_files", "", 65536);
    public static final SettingKey<String> JOIN_FAVORITES = text("join_favorites", "", 65536);
    public static final SettingKey<String> LEFT_FAVORITES = text("left_favorites", "", 65536);

    public static final SettingKey<Integer> PROMPT_DELAY_MS = integer("prompt_delay_ms", 0, 0, 600000);
    public static final SettingKey<Integer> IMAGE_DELAY_MS = integer("image_delay_ms", 100, 0, 600000);
    public static final SettingKey<Integer> VOICE_DELAY_MS = integer("voice_delay_ms", 100, 0, 600000);
    public static final SettingKey<Integer> EMOJI_DELAY_MS = integer("emoji_delay_ms", 100, 0, 600000);
    public static final SettingKey<Integer> VIDEO_DELAY_MS = integer("video_delay_ms", 100, 0, 600000);
    public static final SettingKey<Integer> FILE_DELAY_MS = integer("file_delay_ms", 100, 0, 600000);
    public static final SettingKey<Integer> FAVORITE_DELAY_MS = integer("favorite_delay_ms", 100, 0, 600000);

    /** JSON for per-group overrides; it replaces the source's unbounded dynamic preference keys. */
    public static final SettingKey<String> GROUP_OVERRIDES = text("group_overrides", "{}", 262144);
    public static final SettingKey<String> REPLY_TEMPLATES = text("reply_templates", "[]", 262144);
    public static final SettingKey<String> REPLY_TEMPLATE_BINDINGS = text("reply_template_bindings", "[]", 131072);

    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(ENABLED, INVITE_DETAIL_ENABLE, REPLY_ENABLE);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, LEAVE_NOTICE_TEXT, NOTICE_SCOPE, NOTICE_GROUPS, WXID_COLOR,
            INVITE_DETAIL_ENABLE, INVITE_NOTICE_TEXT, REPLY_ENABLE, LISTEN_GROUPS,
            JOIN_REPLY_ENABLE, LEFT_REPLY_ENABLE, JOIN_DISABLED_GROUPS, LEFT_DISABLED_GROUPS,
            DELAY_SECONDS, PROMPT_TYPE, BOTH_ORDER, JOIN_TEXT, LEFT_TEXT,
            JOIN_CARD_TITLE, JOIN_CARD_DESC, LEFT_CARD_TITLE, LEFT_CARD_DESC,
            MEDIA_ORDER, MEDIA_SEQUENCE, JOIN_IMAGES, LEFT_IMAGES, JOIN_VOICES, LEFT_VOICES,
            JOIN_EMOJIS, LEFT_EMOJIS, JOIN_VIDEOS, LEFT_VIDEOS, JOIN_FILES, LEFT_FILES,
            JOIN_FAVORITES, LEFT_FAVORITES, PROMPT_DELAY_MS, IMAGE_DELAY_MS, VOICE_DELAY_MS,
            EMOJI_DELAY_MS, VIDEO_DELAY_MS, FILE_DELAY_MS, FAVORITE_DELAY_MS,
            GROUP_OVERRIDES, REPLY_TEMPLATES, REPLY_TEMPLATE_BINDINGS, COUNT_EPOCH, COUNT_RESET_ROOMS);

    private static boolean validResetRooms(String value) {
        if (value.isEmpty()) return true;
        if (value.length() > 32768) return false;
        var rooms = new java.util.HashSet<String>();
        for (String room : value.split("\\|", -1)) {
            if (room.length() > 256 || !(room.endsWith("@chatroom") || room.endsWith("@im.chatroom"))
                    || !room.matches("[^\\p{Cntrl}\\s]+") || !rooms.add(room) || rooms.size() > 512) return false;
        }
        return true;
    }
    private static SettingKey<Boolean> flag(String name, boolean value) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, value, 1, BackupPolicy.INCLUDE, v -> true);
    }
    private static SettingKey<String> text(String name, String value, int max) {
        return new SettingKey<>(ID + "." + name, ID, String.class, value, 1, BackupPolicy.INCLUDE,
                v -> v.length() <= max && v.indexOf('\u0000') < 0);
    }
    private static SettingKey<Integer> integer(String name, int value, int min, int max) {
        return new SettingKey<>(ID + "." + name, ID, Integer.class, value, 1, BackupPolicy.INCLUDE,
                v -> v >= min && v <= max);
    }
    private GroupLeaveMonitorSettings() { }
}
