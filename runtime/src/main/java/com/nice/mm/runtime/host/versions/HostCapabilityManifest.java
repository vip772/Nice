package com.nice.mm.runtime.host.versions;

import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import java.util.Set;

/** Only explicitly reviewed compatibility contracts are exposed for each exact build profile. */
public final class HostCapabilityManifest {
    private HostCapabilityManifest() { }

    public static FeatureEnvironment environment(HostProfile profile) {
        Set<HostCapability> capabilities = switch (profile) {
            case V8078_3180 -> Set.of(HostCapability.LEGACY_CONTRACTS, HostCapability.DIRECTORY,
                    HostCapability.DEX, HostCapability.HOME_BAR_RENDER, HostCapability.GAME_EMOJI_SEND,
                    HostCapability.AUTO_ORIGINAL_IMAGE, HostCapability.FAKE_VOICE_DURATION,
                    HostCapability.FAKE_SCAN_CAMERA, HostCapability.DISABLE_HOT_UPDATE,
                    HostCapability.QUICK_TERMINATE_MENU, HostCapability.REMOVE_RESTRICTIONS,
                    HostCapability.GROUP_NICKNAME_WIDTH, HostCapability.SNS_CARD,
                    HostCapability.ENTRY_VISIBILITY, HostCapability.GROUP_MEMBER_HISTORY,
                    HostCapability.DPI_ADJUST, HostCapability.CHAT_TIME_STYLE,
                    HostCapability.MESSAGE_BUBBLE, HostCapability.MESSAGE_TEXT_COLOR,
                    HostCapability.CUSTOM_BALANCE, HostCapability.HOME_CAPSULE_LIST,
                    HostCapability.GROUP_LEAVE_MONITOR, HostCapability.GROUP_RENAME_MONITOR,
                    HostCapability.RED_PACKET_DETAILS, HostCapability.HOME_TEXT_COLOR,
                    HostCapability.SNS_ANTI_RECALL, HostCapability.MESSAGE_DETAILS,
                    HostCapability.NEW_GROUP_MUTE, HostCapability.FLOATING_CHAT_HEADER,
                    HostCapability.FLOATING_CHAT_FOOTER, HostCapability.FLOATING_GROUP_STATISTICS,
                    HostCapability.INPUT_HINT, HostCapability.EDIT_MESSAGE,
                    HostCapability.PROFILE_EXTENSION, HostCapability.AUTO_CACHE,
                    HostCapability.VOICE_TO_TEXT, HostCapability.MONET_COLORS,
                    HostCapability.FOUR_PAGE_IMMERSIVE, HostCapability.PAYMENT_AUTO_REDPACKET,
                    HostCapability.PAYMENT_AUTO_TRANSFER, HostCapability.SETTINGS_ENTRY);
            case V8080_3220 -> Set.of(HostCapability.DEX, HostCapability.AUTO_ORIGINAL_IMAGE,
                    HostCapability.FAKE_VOICE_DURATION, HostCapability.DISABLE_HOT_UPDATE,
                    HostCapability.QUICK_TERMINATE_MENU, HostCapability.REMOVE_RESTRICTIONS,
                    HostCapability.GROUP_NICKNAME_WIDTH, HostCapability.DIRECTORY,
                    HostCapability.SNS_CARD, HostCapability.FAKE_SCAN_CAMERA,
                    HostCapability.ENTRY_VISIBILITY, HostCapability.GROUP_MEMBER_HISTORY,
                    HostCapability.GAME_EMOJI_SEND, HostCapability.DPI_ADJUST,
                    HostCapability.CHAT_TIME_STYLE, HostCapability.MESSAGE_BUBBLE,
                    HostCapability.MESSAGE_TEXT_COLOR, HostCapability.HOME_CAPSULE_LIST,
                    HostCapability.GROUP_LEAVE_MONITOR, HostCapability.GROUP_RENAME_MONITOR,
                    HostCapability.CUSTOM_BALANCE, HostCapability.RED_PACKET_DETAILS,
                    HostCapability.MESSAGE_DETAILS, HostCapability.NEW_GROUP_MUTE,
                    HostCapability.HOME_TEXT_COLOR, HostCapability.SNS_ANTI_RECALL,
                    HostCapability.INPUT_HINT, HostCapability.EDIT_MESSAGE,
                    HostCapability.FLOATING_CHAT_HEADER, HostCapability.FLOATING_CHAT_FOOTER,
                    HostCapability.FLOATING_GROUP_STATISTICS, HostCapability.PROFILE_EXTENSION,
                    HostCapability.AUTO_CACHE, HostCapability.SETTINGS_ENTRY);
            default -> Set.of();
        };
        return new FeatureEnvironment(profile, capabilities);
    }
}
