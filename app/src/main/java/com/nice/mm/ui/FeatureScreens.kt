package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.HomeTextColorSettings
import com.nice.mm.core.feature.MessageTextColorSettings
import com.nice.mm.core.feature.MessageMenuGridSettings
import com.nice.mm.core.feature.ChatTimeStyleSettings
import com.nice.mm.core.feature.AntiRecallSettings
import com.nice.mm.core.feature.GroupMemberHistorySettings
import com.nice.mm.core.feature.GroupRealNameTailSettings
import com.nice.mm.core.feature.GroupNicknameWidthSettings
import com.nice.mm.core.feature.MemberTitleSettings
import com.nice.mm.core.feature.MeEntryVisibilitySettings
import com.nice.mm.core.feature.MentionExtensionSettings
import com.nice.mm.core.feature.TextMentionSettings
import com.nice.mm.core.feature.MonetSettings
import com.nice.mm.core.feature.PinnedGroupSettings
import com.nice.mm.core.feature.QuickReadSettings
import com.nice.mm.core.feature.VoicePanelSettings
import com.nice.mm.core.feature.QuoteXiaoweiSettings
import com.nice.mm.core.feature.RemoveRestrictionsSettings
import com.nice.mm.core.feature.SnsAntiRecallSettings

internal object FeatureScreens {
    @Composable
    fun Content(route: String, model: SettingsModel, navigate: (String) -> Unit) {
        if (GroupRenameNavigation.owns(route)) {
            GroupRenameMonitorPage(model, route, navigate)
            return
        }
        if (CustomNotificationNavigation.owns(route)) {
            CustomNotificationPage(model, route, navigate)
            return
        }
        if (route == com.nice.mm.core.feature.RoundAvatarSettings.ROUTE) {
            RoundAvatarPage(model)
            return
        }
        if (CustomAvatarNavigation.owns(route)) {
            CustomAvatarPage(model, route, navigate)
            return
        }
        if (VoiceExtensionNavigation.owns(route)) {
            VoiceExtensionPage(model, navigate)
            return
        }
        if (route == com.nice.mm.core.feature.MessageBubbleSettings.ROUTE || route.startsWith(com.nice.mm.core.feature.MessageBubbleSettings.ROUTE + "/")) {
            MessageBubblePage(model, route, navigate)
            return
        }
        if (route == HomeTextColorSettings.ROUTE) {
            HomeTextColorPage(model)
            return
        }
        if (route == MessageTextColorSettings.GROUP_ROUTE || route == MessageTextColorSettings.ROUTE) {
            TextColorPage(model, route == MessageTextColorSettings.ROUTE, navigate)
            return
        }
        if (route == com.nice.mm.core.feature.InputHintSettings.ROUTE || route.startsWith(com.nice.mm.core.feature.InputHintSettings.ROUTE + "/")) {
            InputHintPage(model, route, navigate)
            return
        }
        if (route == com.nice.mm.core.feature.EditMessageSettings.ROUTE) {
            EditMessagePage(model)
            return
        }
        if (route == com.nice.mm.core.feature.SecureMessageSettings.ROUTE) {
            SecureMessagePage(model)
            return
        }
        if (MessageMenuGridNavigation.owns(route)) {
            MessageMenuGridPage(model, route, navigate)
            return
        }
        if (route == ChatTimeStyleSettings.ROUTE || route == ChatTimeStyleSettings.ROUTE + "/format") {
            ChatTimeStylePage(model, route.endsWith("/format"), navigate)
            return
        }
        if (SnsFakeNavigation.owns(route)) {
            SnsFakePage(model, route, navigate)
            return
        }
        if (route == com.nice.mm.core.feature.SnsCardSettings.ROUTE) {
            SnsCardPage(model)
            return
        }
        if (route == SnsAntiRecallSettings.ROUTE || route.startsWith(SnsAntiRecallSettings.ROUTE + "/")) {
            SnsAntiRecallPage(model)
            return
        }
        if (route == PinnedGroupSettings.ROUTE || route == PinnedGroupNavigation.manageRoute) {
            PinnedGroupPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == MonetSettings.ROUTE) {
            MonetPage(model)
            return
        }
        if (route == MeEntryVisibilitySettings.ROUTE) {
            MeEntryVisibilityPage(model)
            return
        }
        if (route == "home-side-panel" || route.startsWith("home-side-panel/")) {
            HomeSidePanelPage(model,route.substringAfter('/',""),navigate)
            return
        }
        if (route == "four-page-immersive" || route.startsWith("four-page-immersive/")) {
            ImmersivePage(model,route.substringAfter('/',""),navigate)
            return
        }
        if (route == "home-extension" || route.startsWith("home-extension/")) {
            HomeExtensionPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == com.nice.mm.core.feature.FloatingGroupStatisticsSettings.FRIEND_DIRECT_ROUTE) {
            FloatingExtensionPage(model, "group-statistics", navigate)
            return
        }
        if (route == FLOATING_EXTENSION_ROUTE || route.startsWith("$FLOATING_EXTENSION_ROUTE/")) {
            FloatingExtensionPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == com.nice.mm.core.feature.HomeCapsuleSettings.ROUTE) {
            HomeCapsulePage(model)
            return
        }
        if (route == com.nice.mm.core.feature.DisableHotUpdateSettings.ROUTE) {
            DisableHotUpdatePage(model)
            return
        }
        if (route == com.nice.mm.core.feature.FakeScanCameraSettings.ROUTE) {
            FakeScanCameraPage(model)
            return
        }
        if (ChatToolbarNavigation.owns(route)) {
            ChatToolbarPage(model, route, navigate)
            return
        }
        if (route == VoicePanelSettings.ROUTE) {
            Text(VoicePanelSettings.TITLE, style = MaterialTheme.typography.headlineSmall)
            FeatureSwitchCard(VoicePanelSettings.TITLE, model.value(VoicePanelSettings.ENABLED), !model.busy) {
                model.update(VoicePanelSettings.ENABLED, it)
            }
            return
        }
        if (route == com.nice.mm.core.feature.DpiSettings.ROUTE) {
            DpiPage(model)
            return
        }
        if (route == com.nice.mm.core.feature.QuickTerminateSettings.ROUTE
                || route == com.nice.mm.core.feature.QuickSettingsSettings.ROUTE) {
            QuickTerminatePage(model)
            return
        }
        if (route == "game-emoji" || route.startsWith("game-emoji/")) {
            GameEmojiPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == MentionExtensionSettings.ROUTE || route == TextMentionSettings.ROUTE) {
            MentionExtensionPage(model)
            return
        }
        if (route == AntiRecallSettings.ROUTE) {
            AntiRecallPage(model)
            return
        }
        if (route == "auto-redpacket" || route.startsWith("auto-redpacket/")) {
            AutoRedPacketPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == com.nice.mm.core.feature.RedPacketDetailsSettings.ROUTE) {
            RedPacketDetailsPage(model)
            return
        }
        if (route == "auto-transfer" || route.startsWith("auto-transfer/")) {
            AutoTransferPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == "custom-balance" || route.startsWith("custom-balance/")) {
            CustomBalancePage(model, route.substringAfter('/', ""))
            return
        }
        if (route == "profile-extension" || route.startsWith("profile-extension/")) {
            ProfileExtensionPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == com.nice.mm.core.feature.MessageForwardSettings.ROUTE) {
            MessageForwardPage(model)
            return
        }
        if (route == com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE ||
            route.startsWith(com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/")) {
            GroupLeaveMonitorPage(model, route, navigate)
            return
        }
        if (route == com.nice.mm.core.feature.NewGroupMuteSettings.ROUTE) {
            NewGroupMutePage(model)
            return
        }
        if (route == GroupMemberHistorySettings.ROUTE) {
            GroupMemberHistoryPage(model)
            return
        }
        if (route == GroupNicknameWidthSettings.ROUTE) {
            GroupNicknameWidthPage(model)
            return
        }
        if (route == GroupRealNameTailSettings.ROUTE) {
            GroupRealNameTailPage(model)
            return
        }
        if (route == MemberTitleSettings.ROUTE) {
            MemberTitlePage(model)
            return
        }
        if (route == com.nice.mm.core.feature.ConversationAnalysisSettings.ROUTE ||
            route.startsWith(com.nice.mm.core.feature.ConversationAnalysisSettings.ROUTE + "/")) {
            ConversationAnalysisPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == com.nice.mm.core.feature.HalfScreenAlbumSettings.ROUTE) {
            HalfScreenAlbumPage(model)
            return
        }
        if (route == QuickReadSettings.ROUTE) {
            QuickReadPage(model)
            return
        }
        if (route == RemoveRestrictionsSettings.ROUTE || route.startsWith(RemoveRestrictionsSettings.ROUTE + "/")) {
            RemoveRestrictionsPage(model)
            return
        }
        if (route == "swipe-quote") {
            SwipeQuotePage(model)
            return
        }
        if (route == QuoteXiaoweiSettings.ROUTE) {
            QuoteXiaoweiPage(model)
            return
        }
        if (route == "message-details" || route.startsWith("message-details/")) {
            MessageDetailsPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (MediaFeatureNavigation.isSettingsPage(route)) {
            AutomaticExtensionPage(model, navigate)
            return
        }
        val category = Categories.entries.firstOrNull { it.route == route }
        if (category == null) { Text("该功能入口不可用"); return }
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(category.title, style = MaterialTheme.typography.headlineSmall)
            if (category == Categories.ADVANCED) {
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.DisableHotUpdateSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(com.nice.mm.core.feature.DisableHotUpdateSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.FakeScanCameraSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(com.nice.mm.core.feature.FakeScanCameraSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.ChatToolbarSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(com.nice.mm.core.feature.ChatToolbarSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(VoicePanelSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(VoicePanelSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.DpiSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(com.nice.mm.core.feature.DpiSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.QuickTerminateSettings.ROUTE) },
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(com.nice.mm.core.feature.QuickTerminateSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate("game-emoji") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("筛子猜拳", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(QuoteXiaoweiSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Text(QuoteXiaoweiSettings.TITLE, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
                FeatureNavigationCard(onClick = { navigate(MentionExtensionSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("艾特扩展", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(AntiRecallSettings.ROUTE) },
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("无视撤回", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.SecureMessageSettings.ROUTE) },
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(com.nice.mm.core.feature.SecureMessageSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate("profile-extension") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("资料页扩展", style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else if (category == Categories.APPEARANCE) {
                FeatureNavigationCard(onClick = { navigate(MeEntryVisibilitySettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(MeEntryVisibilitySettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.CustomFriendAvatarSettings.GROUP_ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Text(CustomAvatarNavigation.GROUP_TITLE, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
                listOf(com.nice.mm.core.feature.HomeCapsuleSettings.ROUTE to com.nice.mm.core.feature.HomeCapsuleSettings.TITLE,
                    MonetSettings.ROUTE to MonetSettings.TITLE,
                    "home-side-panel" to "首页侧屏", "four-page-immersive" to "四页沉浸").forEach { (route,title) ->
                    FeatureNavigationCard(onClick = { navigate(route) }, modifier = Modifier.fillMaxWidth()) {
                        Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(FLOATING_EXTENSION_ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Text(FLOATING_EXTENSION_TITLE, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
                FeatureNavigationCard(onClick = { navigate("home-extension") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("首页扩展", style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else if (category == Categories.GROUP) {
                FeatureNavigationCard(onClick = { navigate(MemberTitleSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(MemberTitleSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.NewGroupMuteSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(com.nice.mm.core.feature.NewGroupMuteSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(GroupNicknameWidthSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(GroupNicknameWidthSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.GroupRenameMonitorSettings.ROUTE) }) {
                    Text(com.nice.mm.core.feature.GroupRenameMonitorSettings.TITLE,
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
                }
                FeatureNavigationCard(onClick = { navigate(GroupRealNameTailSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(GroupRealNameTailSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.ConversationAnalysisSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) { Text(com.nice.mm.core.feature.ConversationAnalysisSettings.TITLE, style = MaterialTheme.typography.titleMedium) }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(com.nice.mm.core.feature.GroupLeaveMonitorSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(GroupMemberHistorySettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(GroupMemberHistorySettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else if (category == Categories.CHAT) {
                FeatureNavigationCard(onClick = { navigate(MessageMenuGridSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                        contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                        Text(MessageMenuGridSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                listOf(VoiceExtensionNavigation.ROUTE to VoiceExtensionNavigation.TITLE,
                    com.nice.mm.core.feature.HalfScreenAlbumSettings.ROUTE to com.nice.mm.core.feature.HalfScreenAlbumSettings.TITLE,
                    MessageTextColorSettings.GROUP_ROUTE to MessageTextColorSettings.GROUP_TITLE,
                    ChatTimeStyleSettings.ROUTE to ChatTimeStyleSettings.TITLE,
                    com.nice.mm.core.feature.InputHintSettings.ROUTE to com.nice.mm.core.feature.InputHintSettings.TITLE,
                    com.nice.mm.core.feature.EditMessageSettings.ROUTE to com.nice.mm.core.feature.EditMessageSettings.TITLE,
                    com.nice.mm.core.feature.CustomNotificationSettings.ROUTE to com.nice.mm.core.feature.CustomNotificationSettings.TITLE,
                    QuickReadSettings.ROUTE to QuickReadSettings.TITLE,
                    RemoveRestrictionsSettings.ROUTE to RemoveRestrictionsSettings.TITLE).forEach { (target, title) ->
                    FeatureNavigationCard(onClick = { navigate(target) }, modifier = Modifier.fillMaxWidth()) {
                        Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(PinnedGroupSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(PinnedGroupSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.MessageForwardSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("N转发", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate("swipe-quote") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("快捷引用复读", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate("message-details") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("消息详情", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(MediaFeatureNavigation.GROUP_ROUTE) },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(MediaFeatureNavigation.GROUP_TITLE, modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium)
                }
            } else if (category == Categories.MOMENTS) {
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.SnsCardSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Text(com.nice.mm.core.feature.SnsCardSettings.TITLE, Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium)
                }
                SnsFakeNavigation.entries.forEach { (route, title) ->
                    FeatureNavigationCard(onClick = { navigate(route) }, modifier = Modifier.fillMaxWidth()) {
                        Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(SnsAntiRecallSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Text(SnsAntiRecallSettings.TITLE, modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium)
                }
            } else if (category == Categories.TRANSFER) {
                FeatureNavigationCard(onClick = { navigate("auto-redpacket") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("自动抢红包", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate(com.nice.mm.core.feature.RedPacketDetailsSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Text(com.nice.mm.core.feature.RedPacketDetailsSettings.TITLE, Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium)
                }
                FeatureNavigationCard(onClick = { navigate("auto-transfer") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("自动收款", style = MaterialTheme.typography.titleMedium)
                    }
                }
                FeatureNavigationCard(onClick = { navigate("custom-balance") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("自定义余额", style = MaterialTheme.typography.titleMedium)
                    }
                }
            } else Text("暂无可用功能", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
