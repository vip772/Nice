package com.nice.mm.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.GroupNicknameWidthSettings
import com.nice.mm.core.feature.GroupRealNameTailSettings
import com.nice.mm.core.feature.MemberTitleSettings
import com.nice.mm.core.feature.MeEntryVisibilitySettings
import com.nice.mm.core.feature.QuickReadSettings
import com.nice.mm.core.feature.RemoveRestrictionsSettings

internal const val NICE_AUTHOR = "Have"

private enum class Destination(val label: String, val icon: ImageVector) {
    HOME("首页", Icons.Outlined.Home), FEATURES("功能", Icons.Outlined.Widgets),
    PLUGINS("插件", Icons.Outlined.Extension), SETTINGS("设置", Icons.Outlined.Settings)
}

@Composable
fun NiceApp(model: SettingsModel, initialRoute: String? = null) {
    var selected by rememberSaveable { mutableStateOf(if(initialRoute==null) Destination.HOME else Destination.FEATURES) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var featureRoute by rememberSaveable { mutableStateOf<String?>(initialRoute) }
    LaunchedEffect(initialRoute) { if(initialRoute!=null){ selected=Destination.FEATURES;featureRoute=initialRoute } }
    var showEnabledFeatures by rememberSaveable { mutableStateOf(false) }
    val licenseRequired = !model.licenseChecked || !model.licenseIsActive
    if (model.licenseChecked && licenseRequired) SideEffect {
        selected = Destination.SETTINGS
        featureRoute = null
        showLogs = false
        showEnabledFeatures = false
    }
    if (model.hostConnectionUnavailable && !licenseRequired) {
        NiceAlertDialog(
            onDismissRequest = model::dismissConnectionWarning,
            title = { Text("微信连接暂不可用") },
            text = { Text("Nice 设置入口仍可打开，但配置尚未同步。可重试授权连接；若仍失败，请返回微信后重新打开 Nice。现有配置不会被清除。") },
            confirmButton = {
                NiceDialogButton(onClick = model::retryHostConnection, enabled = !model.hostConnectionRetrying) {
                    Text(if (model.hostConnectionRetrying) "正在连接…" else "重试连接")
                }
            },
            dismissButton = { NiceDialogButton(secondary = true, onClick = model::dismissConnectionWarning) { Text("稍后") } }
        )
    }
    BackHandler(!licenseRequired && (showLogs || featureRoute != null || showEnabledFeatures)) {
        showLogs = false
        val voiceParent = VoiceExtensionNavigation.parent(featureRoute)
        val mediaParent = MediaFeatureNavigation.parent(featureRoute)
        val pinnedParent = PinnedGroupNavigation.parent(featureRoute)
        val avatarParent = CustomAvatarNavigation.parent(featureRoute)
        val notificationParent = CustomNotificationNavigation.parent(featureRoute)
        val messageMenuParent = MessageMenuGridNavigation.parent(featureRoute)
        val chatToolbarParent = ChatToolbarNavigation.parent(featureRoute)
        val renameParent = GroupRenameNavigation.parent(featureRoute)
        featureRoute = when {
            voiceParent != null -> voiceParent
            chatToolbarParent != null -> chatToolbarParent
            renameParent != null -> renameParent
            messageMenuParent != null -> messageMenuParent
            notificationParent != null -> notificationParent
            featureRoute == com.nice.mm.core.feature.RoundAvatarSettings.ROUTE -> com.nice.mm.core.feature.CustomFriendAvatarSettings.GROUP_ROUTE
            avatarParent != null -> avatarParent
            featureRoute == com.nice.mm.core.feature.CustomFriendAvatarSettings.GROUP_ROUTE -> Categories.APPEARANCE.route
            pinnedParent != null -> pinnedParent
            mediaParent != null -> mediaParent
            featureRoute?.startsWith(com.nice.mm.core.feature.InputHintSettings.ROUTE + "/") == true -> com.nice.mm.core.feature.InputHintSettings.ROUTE
            featureRoute?.startsWith(com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/group/") == true ->
                com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/groups"
            featureRoute?.startsWith(com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/template/") == true ->
                com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/templates"
            featureRoute == com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/groups" ||
                featureRoute == com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/templates" ||
                featureRoute == com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE + "/batch" ->
                com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE
            featureRoute == com.nice.mm.core.feature.GroupLeaveMonitorSettings.ROUTE -> Categories.GROUP.route
            featureRoute?.contains('/') == true -> featureRoute?.substringBeforeLast('/')
            SnsFakeNavigation.owns(featureRoute) -> Categories.MOMENTS.route
            featureRoute == com.nice.mm.core.feature.SnsAntiRecallSettings.ROUTE -> Categories.MOMENTS.route
            featureRoute in listOf("home-extension", "home-side-panel", "four-page-immersive",
                FLOATING_EXTENSION_ROUTE, com.nice.mm.core.feature.MonetSettings.ROUTE,
                MeEntryVisibilitySettings.ROUTE) -> Categories.APPEARANCE.route
            featureRoute == "auto-redpacket" || featureRoute == "auto-transfer" ||
                featureRoute == "custom-balance" || featureRoute == com.nice.mm.core.feature.RedPacketDetailsSettings.ROUTE -> Categories.TRANSFER.route
            featureRoute == com.nice.mm.core.feature.MessageTextColorSettings.GROUP_ROUTE -> Categories.CHAT.route
            featureRoute == com.nice.mm.core.feature.InputHintSettings.ROUTE || featureRoute == com.nice.mm.core.feature.EditMessageSettings.ROUTE || featureRoute == com.nice.mm.core.feature.ChatTimeStyleSettings.ROUTE || featureRoute == QuickReadSettings.ROUTE || featureRoute == RemoveRestrictionsSettings.ROUTE -> Categories.CHAT.route
            featureRoute == com.nice.mm.core.feature.HalfScreenAlbumSettings.ROUTE -> Categories.CHAT.route
            featureRoute == "swipe-quote" || featureRoute == "message-details" || MediaFeatureNavigation.isSettingsPage(featureRoute) -> Categories.CHAT.route
            featureRoute == com.nice.mm.core.feature.NewGroupMuteSettings.ROUTE ||
                featureRoute == com.nice.mm.core.feature.GroupMemberHistorySettings.ROUTE ||
                featureRoute == GroupNicknameWidthSettings.ROUTE ||
                featureRoute == GroupRealNameTailSettings.ROUTE ||
                featureRoute == MemberTitleSettings.ROUTE ||
                featureRoute == com.nice.mm.core.feature.ConversationAnalysisSettings.ROUTE ||
                featureRoute?.startsWith(com.nice.mm.core.feature.ConversationAnalysisSettings.ROUTE + "/") == true -> Categories.GROUP.route
            featureRoute == "profile-extension" || featureRoute == "game-emoji" ||
                    featureRoute == com.nice.mm.core.feature.VoicePanelSettings.ROUTE ||
                    featureRoute == com.nice.mm.core.feature.DpiSettings.ROUTE ||
                    featureRoute == com.nice.mm.core.feature.QuoteXiaoweiSettings.ROUTE ||
                    featureRoute == com.nice.mm.core.feature.QuickTerminateSettings.ROUTE ||
                    featureRoute == com.nice.mm.core.feature.QuickSettingsSettings.ROUTE ||
                    featureRoute == com.nice.mm.core.feature.SecureMessageSettings.ROUTE -> Categories.ADVANCED.route
            else -> null
        }
        showEnabledFeatures = false
    }
    Scaffold(bottomBar = {
        if (!licenseRequired) NavigationBar {
            Destination.entries.forEach { destination ->
                NavigationBarItem(selected = selected == destination,
                    onClick = {
                        if (licenseRequired) return@NavigationBarItem
                        selected = destination
                        showLogs = false
                        featureRoute = null
                        showEnabledFeatures = false
                    },
                    icon = { Icon(destination.icon, contentDescription = null) },
                    label = { Text(destination.label) })
            }
        }
    }) { padding ->
        if (licenseRequired) {
            LicenseRequiredPage(model, Modifier.padding(padding).consumeWindowInsets(padding))
        } else when (selected) {
            Destination.HOME -> HomePage(model, Modifier.padding(padding))
            Destination.FEATURES -> when {
                showEnabledFeatures -> EnabledFeaturesPage(model.enabledFeatures, Modifier.padding(padding)) {
                    showEnabledFeatures = false
                    featureRoute = it
                }
                else -> FeaturesPage(model, model.enabledFeatureCount, featureRoute, {
                    if (it == ENABLED_FEATURES_ROUTE) showEnabledFeatures = true
                    else featureRoute = it
                }, Modifier.padding(padding))
            }
            Destination.PLUGINS -> PluginsPage(model, Modifier.padding(padding))
            Destination.SETTINGS -> if (showLogs) LogPage(model, Modifier.padding(padding))
                else SettingsPage(model, { showLogs = true }, Modifier.padding(padding))
        }
    }
}
