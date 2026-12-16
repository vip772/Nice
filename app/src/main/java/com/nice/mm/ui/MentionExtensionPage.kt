package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.TextMentionSettings
import com.nice.mm.core.feature.MentionExtensionSettings as Settings

/** Uses the surrounding Nice theme, including dark mode and dynamic color. */
@Composable
internal fun MentionExtensionPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("艾特扩展", style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard("启用艾特扩展", model.value(Settings.ENABLED), !model.busy) {
            model.update(Settings.ENABLED, it)
        }
        if (!model.value(Settings.ENABLED)) {
            if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
            return@Column
        }

        MentionSwitch(model, Settings.ALL, "艾特全体")
        if (model.value(Settings.ALL)) {
            MentionInput(model, Settings.COMMAND, "触发指令")
        }
        MentionSwitch(model, Settings.HIDDEN, "隐藏艾特")
        if (model.value(Settings.HIDDEN)) {
            val specified = com.nice.mm.core.feature.SpecifiedMentionTargets.CARRIER
            MonitorSwitchRow(TextMentionSettings.TITLE, model.value(TextMentionSettings.CARRIER) == specified, !model.busy) {
                model.update(TextMentionSettings.CARRIER, if (it) specified else 0)
            }
        }
        MentionSwitch(model, Settings.EMOJI, "表情艾特")
        MentionSwitch(model, Settings.HIGHLIGHT, "艾特高亮")
        if (model.value(Settings.HIGHLIGHT)) {
            GradientEditor(model, Settings.HIGHLIGHT_COLOR, "高亮渐变颜色", colorStops = 2, compact = true)
        }
        MentionSwitch(model, Settings.NOTICE, "艾特提醒")
        if (model.value(Settings.NOTICE)) {
            GradientEditor(model, Settings.NOTICE_COLOR, "提醒渐变颜色", compact = true)
        }
        MentionSwitch(model, Settings.AVATAR, "头像提醒")
        if (model.value(Settings.AVATAR)) {
            val positions = listOf("above", "below")
            PaymentChoiceRow("提醒位置", positions.indexOf(model.value(Settings.POSITION)),
                listOf("头像上方", "头像下方"), !model.busy) { index ->
                model.update(Settings.POSITION, positions[index])
            }
            GradientEditor(model, Settings.AVATAR_COLOR, "头像提醒渐变颜色", compact = true)
        }
        if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MentionSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String) {
    MonitorSwitchRow(title, model.value(key), !model.busy) { model.update(key, it) }
}

@Composable
private fun MentionInput(model: SettingsModel, key: SettingKey<String>, title: String) {
    val saved = model.value(key)
    var text by remember(saved) { mutableStateOf(saved) }
    val valid = key.accepts(text)
    OutlinedTextField(value = text, onValueChange = { text = it.take(128) }, modifier = Modifier.fillMaxWidth(),
        label = { Text(title) }, singleLine = true, isError = !valid, enabled = !model.busy)
    TextButton(onClick = { model.update(key, text) }, enabled = valid && text != saved && !model.busy) {
        Text("保存$title")
    }
}
