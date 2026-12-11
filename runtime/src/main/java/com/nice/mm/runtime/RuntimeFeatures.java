package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Installer bindings contain no duplicate metadata; missing or extra bindings fail closed. */
final class RuntimeFeatures {
    private RuntimeFeatures() { }
    static void register(FeatureRegistry registry, android.app.Application application) {
        var mentionRouting = new com.nice.mm.runtime.features.mention.TextMentionRouting();
        Map<String, FeatureRegistry.Installer> installers = Map.ofEntries(
                Map.entry(com.nice.mm.core.feature.DisableHotUpdateSettings.ID,
                        context -> com.nice.mm.runtime.features.hotupdate.DisableHotUpdateFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.FakeScanCameraSettings.ID,
                        context -> com.nice.mm.runtime.features.scan.FakeScanCameraFeature.install(context)),
                Map.entry(com.nice.mm.core.feature.ChatToolbarSettings.ID,
                        context -> com.nice.mm.runtime.features.chattoolbar.ChatToolbarFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.DpiSettings.ID,
                        context -> com.nice.mm.runtime.features.dpi.DpiFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.HalfScreenAlbumSettings.ID,
                        context -> com.nice.mm.runtime.features.media.HalfScreenAlbumFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MessageMenuGridSettings.ID,
                        context -> com.nice.mm.runtime.features.menugrid.MessageMenuGridFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.RedPacketDetailsSettings.ID,
                        context -> com.nice.mm.runtime.features.redpacketdetails.RedPacketDetailsFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.NewGroupMuteSettings.ID,
                        context -> com.nice.mm.runtime.features.groupmute.NewGroupMuteFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.GroupMemberHistorySettings.ID,
                        context -> com.nice.mm.runtime.features.grouphistory.GroupMemberHistoryFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MeEntryVisibilitySettings.ID,
                        context -> com.nice.mm.runtime.features.entryvisibility.MeEntryVisibilityFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.CustomNotificationSettings.ID,
                        context -> com.nice.mm.runtime.features.customnotification.CustomNotificationFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.RoundAvatarSettings.ID,
                        context -> com.nice.mm.runtime.features.roundavatar.RoundAvatarFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.CustomFriendAvatarSettings.ID,
                        context -> com.nice.mm.runtime.features.avatar.CustomAvatarFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MessageBubbleSettings.ID,
                        context -> com.nice.mm.runtime.features.bubble.MessageBubbleFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.HomeCapsuleSettings.ID,
                        context -> com.nice.mm.runtime.features.homecapsule.HomeCapsuleFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.HomeTextColorSettings.ID,
                        context -> com.nice.mm.runtime.features.homecolor.HomeTextColorFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MessageTextColorSettings.ID,
                        context -> com.nice.mm.runtime.features.textcolor.MessageTextColorFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.FloatingHomeBarSettings.ID,
                        context -> com.nice.mm.runtime.features.floating.FloatingHomeBarFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.FloatingGroupStatisticsSettings.FRIEND_DIRECT_ID,
                        context -> com.nice.mm.runtime.features.frienddirect.FriendDirectFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.FloatingGroupStatisticsSettings.ID,
                        context -> com.nice.mm.runtime.features.floating.FloatingGroupStatisticsFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.FloatingChatHeaderSettings.ID,
                        context -> com.nice.mm.runtime.features.floating.FloatingExtensionFeature.installHeader(context, application)),
                Map.entry(com.nice.mm.core.feature.FloatingChatFooterSettings.ID,
                        context -> com.nice.mm.runtime.features.floating.FloatingExtensionFeature.installFooter(context, application)),
                Map.entry(com.nice.mm.core.feature.MonetSettings.ID,
                        context -> com.nice.mm.runtime.features.monet.MonetFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.SnsFakeSettings.LIKE_ID,
                        context -> com.nice.mm.runtime.features.snsfake.SnsFakeFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.SnsFakeSettings.COMMENT_ID,
                        context -> com.nice.mm.runtime.features.snsfake.SnsFakeFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.SnsFakeSettings.FORWARD_ID,
                        context -> com.nice.mm.runtime.features.snsfake.SnsFakeFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.SnsCardSettings.ID,
                        context -> com.nice.mm.runtime.features.snscard.SnsCardFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.SnsAntiRecallSettings.ID,
                        context -> com.nice.mm.runtime.features.sns.SnsAntiRecallFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.PinnedGroupSettings.ID,
                        context -> com.nice.mm.runtime.features.groupbar.PinnedGroupFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.HomeSidePanelSettings.ID,
                        context -> com.nice.mm.runtime.features.home.HomeSidePanelFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.ImmersiveSettings.ID,
                        context -> com.nice.mm.runtime.features.home.ImmersiveFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.HomeExtensionSettings.ID,
                        context -> com.nice.mm.runtime.features.home.HomeExtensionFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.QuickTerminateSettings.ID,
                        context -> com.nice.mm.runtime.features.terminate.QuickTerminateFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.QuickSettingsSettings.ID,
                        context -> com.nice.mm.runtime.features.terminate.QuickSettingsFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.GameEmojiSettings.ID,
                        context -> com.nice.mm.runtime.features.gameemoji.GameEmojiFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MessageForwardSettings.ID,
                        context -> com.nice.mm.runtime.features.forward.MessageForwardFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.SwipeQuoteSettings.ID,
                        context -> com.nice.mm.runtime.features.swipe.SwipeQuoteFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MentionExtensionSettings.ID,
                        context -> com.nice.mm.runtime.features.mention.MentionExtensionFeature.install(context, application, mentionRouting)),
                Map.entry(com.nice.mm.core.feature.TextMentionSettings.ID,
                        context -> com.nice.mm.runtime.features.mention.TextMentionFeature.install(context, application, mentionRouting)),
                Map.entry(com.nice.mm.core.feature.AntiRecallSettings.ID,
                        context -> com.nice.mm.runtime.features.antirecall.AntiRecallFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.AutoRedPacketSettings.ID,
                        context -> com.nice.mm.runtime.features.redpacket.core.AutoRedPacketFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.AutoTransferSettings.ID,
                        context -> com.nice.mm.runtime.features.transfer.AutoTransferFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.CustomBalanceSettings.ID,
                        context -> com.nice.mm.runtime.features.balance.CustomBalanceFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.QuickReadSettings.ID,
                        context -> com.nice.mm.runtime.features.quickread.QuickReadFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.RemoveRestrictionsSettings.ID,
                        context -> com.nice.mm.runtime.features.restrictions.RemoveRestrictionsFeature.install(context, application.getClassLoader())),
                Map.entry(com.nice.mm.core.feature.MemberTitleSettings.ID,
                        context -> com.nice.mm.runtime.features.membertitle.MemberTitleFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.GroupNicknameWidthSettings.ID,
                        context -> com.nice.mm.runtime.features.nicknamewidth.GroupNicknameWidthFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.GroupRenameMonitorSettings.ID,
                        context -> com.nice.mm.runtime.features.grouprename.GroupRenameMonitorFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.GroupRealNameTailSettings.ID,
                        context -> com.nice.mm.runtime.features.realtail.GroupRealNameTailFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.GroupLeaveMonitorSettings.ID,
                        context -> com.nice.mm.runtime.features.groupleave.GroupLeaveMonitorFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.ConversationAnalysisSettings.ID,
                        context -> com.nice.mm.runtime.features.conversationanalysis.ConversationAnalysisFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.ScriptPluginSettings.ID,
                        context -> com.nice.mm.runtime.features.plugin.ScriptPluginFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.ProfileExtensionSettings.ID,
                        context -> com.nice.mm.runtime.features.profile.ProfileExtensionFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.FakeVoiceDurationSettings.ID,
                        context -> com.nice.mm.runtime.features.voice.FakeVoiceDurationFeature.install(context)),
                Map.entry(com.nice.mm.core.feature.VoiceToTextSettings.ID,
                        context -> com.nice.mm.runtime.features.voice.VoiceToTextFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MultiVoiceForwardSettings.ID,
                        context -> com.nice.mm.runtime.features.voice.VoiceTransferFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MultiVoiceMergeSettings.ID,
                        context -> com.nice.mm.runtime.features.voice.VoiceTransferFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.VoicePreviewSettings.ID,
                        context -> com.nice.mm.runtime.features.voice.VoicePreviewFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.VoicePlaybackTakeoverSettings.ID,
                        context -> com.nice.mm.runtime.features.voice.VoicePreviewFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.InputHintSettings.ID,
                        context -> com.nice.mm.runtime.features.inputhint.InputHintFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.EditMessageSettings.ID,
                        context -> com.nice.mm.runtime.features.editmsg.EditMessageFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.ChatTimeStyleSettings.ID,
                        context -> com.nice.mm.runtime.features.chattime.ChatTimeStyleFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.MessageDetailsSettings.ID,
                        context -> com.nice.mm.runtime.features.message.MessageDetailsFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.AutoCacheSettings.ID,
                        context -> com.nice.mm.runtime.features.media.AutoCacheFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.AutoOriginalImageSettings.ID,
                        context -> com.nice.mm.runtime.features.media.AutoOriginalImageFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.AutoMergeSettings.ID,
                        context -> com.nice.mm.runtime.features.media.AutoMergeFeature.install(context, application)),
                Map.entry(com.nice.mm.core.feature.AutoViewOriginalSettings.ID,
                        context -> com.nice.mm.runtime.features.media.AutoViewOriginalFeature.install(context, application)));
        Set<String> expected = FeatureDefinitions.all().stream().map(FeatureDefinition::id).collect(Collectors.toSet());
        if (!installers.keySet().equals(expected)) throw new IllegalStateException("Feature bindings incomplete");
        // Restart-bound density is a resource prerequisite; first-visible navigation follows immediately,
        // ahead of chat binding/resource discovery.
        // Change installation order only: metadata/catalog order and all other relative order stay intact.
        var definitions = FeatureDefinitions.all();
        var homeBar = definitions.stream()
                .filter(definition -> definition.id().equals(com.nice.mm.core.feature.FloatingHomeBarSettings.ID))
                .findFirst().orElseThrow();
        var dpi = definitions.stream().filter(definition -> definition.id().equals(com.nice.mm.core.feature.DpiSettings.ID))
                .findFirst().orElseThrow();
        registry.register(dpi, installers.get(dpi.id()));
        registry.register(homeBar, installers.get(homeBar.id()));
        for (FeatureDefinition definition : definitions)
            if (!definition.id().equals(homeBar.id()) && !definition.id().equals(dpi.id()))
                registry.register(definition, installers.get(definition.id()));
    }
}
