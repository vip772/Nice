package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AntiRecallSettings
import com.nice.mm.core.feature.MentionExtensionSettings
import com.nice.mm.core.feature.PinnedGroupSettings

internal object FeatureScreens {
    @Composable
    fun Content(route: String, model: SettingsModel, navigate: (String) -> Unit) {
        if (route == PinnedGroupSettings.ROUTE || route == PinnedGroupNavigation.manageRoute) {
            PinnedGroupPage(model, route.substringAfter('/', ""), navigate)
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
        if (route == com.nice.mm.core.feature.QuickTerminateSettings.ROUTE) {
            QuickTerminatePage(model)
            return
        }
        if (route == "game-emoji" || route.startsWith("game-emoji/")) {
            GameEmojiPage(model, route.substringAfter('/', ""), navigate)
            return
        }
        if (route == MentionExtensionSettings.ROUTE) {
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
        if (route == "swipe-quote") {
            SwipeQuotePage(model)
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
                OutlinedCard(onClick = { navigate(com.nice.mm.core.feature.QuickTerminateSettings.ROUTE) },
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(com.nice.mm.core.feature.QuickTerminateSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                        Text("从微信首页「＋」菜单结束当前微信进程", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate("game-emoji") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("筛子猜拳", style = MaterialTheme.typography.titleMedium)
                        Text("固定骰子点数、猜拳结果或发送时选择", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate(MentionExtensionSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("艾特扩展", style = MaterialTheme.typography.titleMedium)
                        Text("艾特全体、隐藏艾特、表情艾特、高亮及提醒", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate(AntiRecallSettings.ROUTE) },
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("无视撤回", style = MaterialTheme.typography.titleMedium)
                        Text("保留他人撤回的消息，可选本地撤回提示", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate("profile-extension") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("资料页扩展", style = MaterialTheme.typography.titleMedium)
                        Text("微信 ID、添加时间、实名尾字、进群时间及邀请人", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else if (category == Categories.APPEARANCE) {
                listOf("home-side-panel" to "首页侧屏", "four-page-immersive" to "四页沉浸").forEach { (route,title) ->
                    OutlinedCard(onClick = { navigate(route) }, modifier = Modifier.fillMaxWidth()) {
                        Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
                OutlinedCard(onClick = { navigate("home-extension") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("首页扩展", style = MaterialTheme.typography.titleMedium)
                        Text("日历、快捷联系人、照片视频、天气与音乐", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else if (category == Categories.CHAT) {
                OutlinedCard(onClick = { navigate(PinnedGroupSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(PinnedGroupSettings.TITLE, style = MaterialTheme.typography.titleMedium)
                        Text("首页固定分组与自定义好友、群聊", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate(com.nice.mm.core.feature.MessageForwardSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("N转发", style = MaterialTheme.typography.titleMedium)
                        Text("聊天、收藏、朋友圈与好友标签转发", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate("swipe-quote") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("快捷引用复读", style = MaterialTheme.typography.titleMedium)
                        Text("左划引用、右划指纹确认复读", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate("message-details") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("消息详情", style = MaterialTheme.typography.titleMedium)
                        Text("消息时间、类型及消息内容详情", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedCard(onClick = { navigate(MediaFeatureNavigation.GROUP_ROUTE) },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(MediaFeatureNavigation.GROUP_TITLE, modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium)
                }
            } else if (category == Categories.TRANSFER) {
                OutlinedCard(onClick = { navigate("auto-redpacket") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("自动抢红包", style = MaterialTheme.typography.titleMedium)
                        Text("领取、过滤、规则、自动回复及通知")
                    }
                }
                OutlinedCard(onClick = { navigate("auto-transfer") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("自动收款", style = MaterialTheme.typography.titleMedium)
                        Text("收款、退回、账户选择、规则及自动回复")
                    }
                }
                OutlinedCard(onClick = { navigate("custom-balance") }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("自定义余额", style = MaterialTheme.typography.titleMedium)
                        Text("自定义零钱、零钱通和经营账户显示")
                    }
                }
            } else Text("暂无可用功能", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
