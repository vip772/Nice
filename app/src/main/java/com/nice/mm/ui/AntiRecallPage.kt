package com.nice.mm.ui
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.AntiRecallSettings as Settings
@Composable
internal fun AntiRecallPage(model: SettingsModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("无视撤回", style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard("启用无视撤回", model.value(Settings.ENABLED), !model.busy) {
            model.update(Settings.ENABLED, it)
        }
        if (!model.value(Settings.ENABLED)) return@Column

        RecallSwitch(model, Settings.KEEP_SELF, "保留自己撤回")
        RecallSwitch(model, Settings.NOTICE_MARKER, "撤回标记")
        RecallSwitch(model, Settings.DYNAMIC, "动态撤回")
        if (model.value(Settings.DYNAMIC)) {
            PaymentChoiceRow("特效样式", model.value(Settings.STYLE),
                listOf("流光环绕", "闪电环绕", "蝌蚪环绕"), !model.busy) { model.update(Settings.STYLE, it) }
            GradientEditor(model, Settings.COLORS, "渐变颜色", colorStops = 3, compact = true)
            FloatingIntegerSlider(model, Settings.PERIOD, "描边旋转周期",
                Settings.MIN_PERIOD..Settings.MAX_PERIOD, "ms", step = 50)
            FloatingIntegerSlider(model, Settings.WIDTH, "描边宽度", Settings.MIN_WIDTH..Settings.MAX_WIDTH)
        }
        RecallSwitch(model, Settings.NOTICE, "撤回提示")
        if (model.value(Settings.NOTICE)) {
            RecallInput(model, Settings.NOTICE_TEXT, "提示文字", 200)
        }
        if (model.message.isNotEmpty()) Text(model.message, style = MaterialTheme.typography.bodyMedium)
    }
}
@Composable
private fun RecallInput(model: SettingsModel, key: SettingKey<String>, title: String, limit: Int) {
    val saved = model.value(key)
    var input by remember { mutableStateOf(TextFieldValue(saved, TextRange(saved.length))) }
    val text = input.text
    LaunchedEffect(saved) {
        if (saved != input.text) input = TextFieldValue(saved, TextRange(saved.length))
    }
    DisposableEffect(model) { onDispose { model.flushEdits() } }
    val valid = key.accepts(text)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedTextField(value = input, onValueChange = { next ->
            if (next.text.length <= limit) {
                input = next
                if (key.accepts(next.text) && next.text != model.value(key)) model.update(key, next.text, deferred = true)
            }
        },
            modifier = Modifier.fillMaxWidth(), label = { Text(title) }, singleLine = true, isError = !valid, enabled = !model.busy,
            supportingText = if (!valid) { { Text("请输入 1 至 200 字的有效提示文字，空白内容不会保存") } } else null)
        if (key == Settings.NOTICE_TEXT) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    "姓名" to "{name}",
                    "消息内容" to "{content}",
                    "发送时间" to "{sendTime}",
                    "撤回时间" to "{recallTime}"
                ).forEach { (label, token) ->
                    TextButton(onClick = {
                        val start = input.selection.min
                        val end = input.selection.max
                        val next = text.replaceRange(start, end, token)
                        if (next.length <= limit) {
                            input = TextFieldValue(next, TextRange(start + token.length))
                            if (key.accepts(next)) model.update(key, next, deferred = true)
                        }
                    }, enabled = !model.busy,
                        contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(label, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
@Composable
private fun RecallSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String) {
    MonitorSwitchRow(title, model.value(key), !model.busy) { model.update(key, it) }
}
