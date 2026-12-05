package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.core.feature.VoiceToTextSettings

internal object VoiceExtensionNavigation {
    const val ROUTE = "voice-extension"
    const val TITLE = "语音扩展"
    const val CHATS = "voice-to-text/chats"
    // Catalog routes open the same inline page, including restored routes from earlier versions.
    fun owns(route: String?) = route == ROUTE || route == VoiceToTextSettings.ROUTE || route == VoicePreviewSettings.ROUTE
    fun parent(route: String?): String? = when (route) {
        CHATS -> ROUTE
        ROUTE, VoiceToTextSettings.ROUTE, VoicePreviewSettings.ROUTE -> Categories.CHAT.route
        else -> null
    }
}

@Composable
internal fun VoiceExtensionPage(model: SettingsModel, navigate: (String) -> Unit) {
    Text(VoiceExtensionNavigation.TITLE, style = MaterialTheme.typography.headlineSmall)
    val converting = model.value(VoiceToTextSettings.ENABLED)
    PaymentSwitchRow(VoiceToTextSettings.TITLE, converting, !model.busy) {
        model.update(VoiceToTextSettings.ENABLED, it)
    }
    PaymentSwitchRow(VoicePreviewSettings.TITLE, model.value(VoicePreviewSettings.ENABLED), !model.busy) {
        model.update(VoicePreviewSettings.ENABLED, it)
    }
    if (converting) {
        val chats = model.value(VoiceToTextSettings.CHATS)
        MonitorAction("指定联系人和群聊", if (chats.isEmpty()) "未选择" else "已选择 ${chats.split('|').size} 个聊天",
            enabled = !model.busy) { navigate(VoiceExtensionNavigation.CHATS) }
    }
}

@Composable
internal fun VoiceToTextChatSelection(model: SettingsModel, navigate: (String) -> Unit, modifier: Modifier) {
    val enabled = model.value(VoiceToTextSettings.ENABLED)
    LaunchedEffect(enabled) { if (!enabled) navigate(VoiceExtensionNavigation.ROUTE) }
    if (!enabled) return
    PaymentContactSelection(model, VoiceToTextSettings.CHATS.id(), model.value(VoiceToTextSettings.CHATS),
        dismiss = { navigate(VoiceExtensionNavigation.ROUTE) }, modifier = modifier,
        title = "指定联系人和群聊", selectionKey = VoiceToTextSettings.CHATS) { selected ->
        model.update(VoiceToTextSettings.CHATS, selected)
        navigate(VoiceExtensionNavigation.ROUTE)
    }
}
