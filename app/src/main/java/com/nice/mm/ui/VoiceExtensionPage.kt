package com.nice.mm.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nice.mm.SettingsModel
import com.nice.mm.VOICE_HOST_RESTART_HINT
import com.nice.mm.voiceHostNeedsRestart
import com.nice.mm.runtime.config.RuntimeDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nice.mm.core.feature.ChatVoiceSaveSettings
import com.nice.mm.core.feature.MultiVoiceForwardSettings
import com.nice.mm.core.feature.MultiVoiceMergeSettings
import com.nice.mm.core.feature.FakeVoiceDurationSettings
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.core.feature.VoiceToTextSettings

internal object VoiceExtensionNavigation {
    const val ROUTE = "voice-extension"
    const val TITLE = "语音扩展"
    const val CHATS = "voice-to-text/chats"
    // Catalog routes open the same inline page, including restored routes from earlier versions.
    fun owns(route: String?) = route == ROUTE || route == VoiceToTextSettings.ROUTE ||
        route == VoicePreviewSettings.ROUTE || route == VoicePlaybackTakeoverSettings.ROUTE || route == FakeVoiceDurationSettings.ROUTE ||
        route == ChatVoiceSaveSettings.ROUTE || route == MultiVoiceForwardSettings.ROUTE || route == MultiVoiceMergeSettings.ROUTE
    fun parent(route: String?): String? = when (route) {
        CHATS -> ROUTE
        ROUTE, VoiceToTextSettings.ROUTE, VoicePreviewSettings.ROUTE, VoicePlaybackTakeoverSettings.ROUTE, FakeVoiceDurationSettings.ROUTE,
        ChatVoiceSaveSettings.ROUTE, MultiVoiceForwardSettings.ROUTE, MultiVoiceMergeSettings.ROUTE -> Categories.CHAT.route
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
    if (converting) {
        val chats = model.value(VoiceToTextSettings.CHATS)
        MonitorAction("指定联系人和群聊", if (chats.isEmpty()) "未选择" else "已选择 ${chats.split('|').size} 个聊天",
            enabled = !model.busy) { navigate(VoiceExtensionNavigation.CHATS) }
    }
    val preview = model.value(VoicePreviewSettings.ENABLED)
    val takeover = model.value(VoicePlaybackTakeoverSettings.ENABLED)
    PaymentSwitchRow(VoicePreviewSettings.TITLE, preview, !model.busy) {
        model.update(VoicePreviewSettings.ENABLED, it)
    }
    PaymentSwitchRow(VoicePlaybackTakeoverSettings.TITLE, takeover, !model.busy) {
        model.update(VoicePlaybackTakeoverSettings.ENABLED, it)
    }
    if (preview || takeover) {
        val app = LocalContext.current.applicationContext
        val startedAt = model.diagnostics.getLong(RuntimeDiagnostics.HOST_STARTED_AT)
        var olderHost by remember(app, startedAt) { mutableStateOf(false) }
        LaunchedEffect(app, startedAt) {
            olderHost = withContext(Dispatchers.IO) { voiceHostNeedsRestart(app, startedAt) }
        }
        if (olderHost) Text(VOICE_HOST_RESTART_HINT, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val faking = model.value(FakeVoiceDurationSettings.ENABLED)
    PaymentSwitchRow(FakeVoiceDurationSettings.TITLE, faking, !model.busy) {
        model.update(FakeVoiceDurationSettings.ENABLED, it)
    }
    if (faking) {
        val saved = model.value(FakeVoiceDurationSettings.SECONDS)
        var draft by rememberSaveable(saved) { mutableStateOf(saved.toString()) }
        OutlinedTextField(value = draft, onValueChange = { next ->
            val seconds = next.toIntOrNull()?.coerceIn(FakeVoiceDurationSettings.MIN_SECONDS, FakeVoiceDurationSettings.MAX_SECONDS)
            draft = seconds?.toString() ?: next
            if (seconds != null && seconds != saved) model.update(FakeVoiceDurationSettings.SECONDS, seconds)
        }, modifier = Modifier.fillMaxWidth(), enabled = !model.busy, singleLine = true,
            label = { Text("显示时长（秒）") },
            supportingText = { Text("1～60") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    PaymentSwitchRow(ChatVoiceSaveSettings.TITLE, model.value(ChatVoiceSaveSettings.ENABLED), !model.busy) {
        model.update(ChatVoiceSaveSettings.ENABLED, it)
    }
    PaymentSwitchRow(MultiVoiceForwardSettings.TITLE, model.value(MultiVoiceForwardSettings.ENABLED), !model.busy) {
        model.update(MultiVoiceForwardSettings.ENABLED, it)
    }
    PaymentSwitchRow(MultiVoiceMergeSettings.TITLE, model.value(MultiVoiceMergeSettings.ENABLED), !model.busy) {
        model.update(MultiVoiceMergeSettings.ENABLED, it)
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
