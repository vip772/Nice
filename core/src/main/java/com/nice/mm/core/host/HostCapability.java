package com.nice.mm.core.host;

/** Compatibility contracts, distinct from the lifecycle of lazily leased host services. */
public enum HostCapability {
    /** Existing version-bound adapters; their individual signatures remain migration work. */
    LEGACY_CONTRACTS("host.legacy_contracts"),
    DIRECTORY("host.directory.v1"),
    DEX("host.dex.v1"),
    HOME_BAR_RENDER("host.home_bar_render.v1"),
    GAME_EMOJI_SEND("host.game_emoji_send.v1"),
    AUTO_ORIGINAL_IMAGE("host.media.auto_original_image.v1"),
    FAKE_VOICE_DURATION("host.voice.fake_duration.v1"),
    FAKE_SCAN_CAMERA("host.scan.fake_camera.v1"),
    DISABLE_HOT_UPDATE("host.update.disable.v1"),
    QUICK_TERMINATE_MENU("host.plus_menu.quick_terminate.v1"),
    SETTINGS_ENTRY("host.settings.entry.v1"),
    REMOVE_RESTRICTIONS("host.utilities.remove_restrictions.v1"),
    GROUP_NICKNAME_WIDTH("host.chat.group_nickname_width.v1"),
    CHAT_TIME_STYLE("host.chat.time_style.v1"),
    SNS_CARD("host.sns.card.v1"),
    SNS_ANTI_RECALL("host.sns.anti_recall.v1"),
    MESSAGE_BUBBLE("host.chat.message_bubble.v1"),
    MESSAGE_TEXT_COLOR("host.chat.message_text_color.v1"),
    ENTRY_VISIBILITY("host.home.entry_visibility.v1"),
    GROUP_MEMBER_HISTORY("host.group.member_history.v1"),
    PROFILE_EXTENSION("host.profile.extension.v1"),
    AUTO_CACHE("host.media.auto_cache.v1"),
    GROUP_LEAVE_MONITOR("host.group.leave_monitor.v1"),
    GROUP_RENAME_MONITOR("host.group.rename_monitor.v1"),
    NEW_GROUP_MUTE("host.group.new_group_mute.v1"),
    DPI_ADJUST("host.display.dpi_adjust.v1"),
    HOME_CAPSULE_LIST("host.home.capsule_list.v1"),
    HOME_TEXT_COLOR("host.home.text_color.v1"),
    FOUR_PAGE_IMMERSIVE("host.home.four_page_immersive.v1"),
    FLOATING_CHAT_HEADER("host.chat.floating_header.v1"),
    FLOATING_CHAT_FOOTER("host.chat.floating_footer.v1"),
    FLOATING_GROUP_STATISTICS("host.group.floating_statistics.v1"),
    CUSTOM_BALANCE("host.payment.custom_balance.v1"),
    RED_PACKET_DETAILS("host.payment.red_packet_details.v1"),
    MESSAGE_DETAILS("host.chat.message_details.v1"),
    INPUT_HINT("host.chat.input_hint.v1"),
    EDIT_MESSAGE("host.chat.edit_message.v1"),
    VOICE_TO_TEXT("host.voice.to_text.v1"),
    PAYMENT_AUTO_REDPACKET("host.payment.auto_redpacket.v1"),
    PAYMENT_AUTO_TRANSFER("host.payment.auto_transfer.v1"),
    MONET_COLORS("host.appearance.monet_colors.v1");

    private final String id;
    HostCapability(String id) { this.id = id; }
    public String id() { return id; }
}
