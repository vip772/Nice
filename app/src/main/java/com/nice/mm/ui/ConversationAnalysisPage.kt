package com.nice.mm.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.ConversationAnalysisSettings as S

private val analysisContextWindows = listOf("128k", "256k", "512k", "1m", "2m")

@Composable
internal fun ConversationAnalysisPage(
    model: SettingsModel,
    section: String,
    navigate: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (section == "ai") ConversationAnalysisAiSettings(model)
        else {
            Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
            PaymentSwitchRow("启用群聊分析", model.value(S.ENABLED), !model.busy) {
                model.update(S.ENABLED, it)
            }
            OutlinedCard(
                onClick = { if (!model.busy) navigate("${S.ROUTE}/ai") },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("AI 总结设置", style = MaterialTheme.typography.titleMedium)
                    Text("接口地址、模型、密钥与消息采样", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

private class AnalysisProbeState {
    var busy by mutableStateOf(false)
    var message by mutableStateOf("")
    var models by mutableStateOf<List<String>>(emptyList())
    var generation = 0L
    var alive = true

    fun invalidate() {
        generation++
        busy = false
        message = ""
        models = emptyList()
    }
}

@Composable
private fun ConversationAnalysisAiSettings(model: SettingsModel) {
    val profile = model.value(S.ACTIVE_PROFILE).coerceIn(1, S.PROFILE_COUNT)
    val keys = S.profile(profile)
    val config =
        AnalysisApiProbe.Config(model.value(keys[1]), model.value(keys[2]), model.value(keys[3]))
    val main = remember(model) { Handler(Looper.getMainLooper()) }
    val probe = remember(model) { AnalysisApiProbe(dispatch = { block -> main.post { block() } }) }
    val state = remember(probe) { AnalysisProbeState() }
    DisposableEffect(probe) {
        onDispose {
            state.alive = false
            state.invalidate()
            probe.close()
            main.removeCallbacksAndMessages(null)
        }
    }
    DisposableEffect(probe, profile, config) {
        onDispose {
            state.invalidate()
            probe.cancel()
        }
    }
    fun cancel() {
        state.invalidate()
        probe.cancel()
    }
    fun request(models: Boolean) {
        if (model.busy || state.busy || !state.alive) return
        state.models = emptyList()
        state.busy = true
        state.message = if (models) "正在获取模型…" else "正在测试连接…"
        val generation = ++state.generation
        val complete: (AnalysisApiProbe.Result) -> Unit = { result ->
            if (
                state.alive &&
                    generation == state.generation &&
                    model.value(S.ACTIVE_PROFILE) == profile &&
                    model.value(keys[1]) == config.address &&
                    model.value(keys[2]) == config.path &&
                    model.value(keys[3]) == config.key
            ) {
                state.busy = false
                state.message = result.message
                state.models = result.models
            }
        }
        val accepted =
            if (models) probe.fetchModels(config, complete)
            else probe.testConnection(config, complete)
        if (!accepted) {
            state.busy = false
            state.message = "上次请求仍在退出或页面已关闭，请稍后重试。"
        }
    }
    Text("AI 总结设置", style = MaterialTheme.typography.headlineSmall)
    PaymentChoiceRow(
        "配置方案",
        profile - 1,
        listOf("方案 1 · ${model.value(S.NAME_1)}", "方案 2 · ${model.value(S.NAME_2)}"),
        !model.busy,
    ) { index ->
        if (index in 0 until S.PROFILE_COUNT && !model.busy) {
            cancel()
            model.update(S.ACTIVE_PROFILE, index + 1)
        }
    }
    val editable = !model.busy && !state.busy
    // Recreate field dialogs on a profile change; a secret draft never enters saved instance state.
    key(profile) {
        AnalysisTextSetting(model, keys[0], "方案名称", 80, editable)
        AnalysisTextSetting(
            model,
            keys[1],
            "API 地址",
            2048,
            editable,
            hint = "例如 https://api.example.com/v1",
        )
        AnalysisTextSetting(model, keys[2], "API 路径", 512, editable, hint = "/chat/completions")
        AnalysisTextSetting(
            model,
            keys[3],
            "API 密钥",
            4096,
            editable,
            secret = true,
            hint = "Bearer Token",
        )
        AnalysisTextSetting(model, keys[4], "模型名称", 512, editable, hint = "可手动填写，或获取模型后选择")
    }
    Text(
        "API 密钥仅保存在本机配置中，不纳入备份；导入备份后请重新填写。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { request(false) },
            enabled = editable,
            modifier = Modifier.weight(1f),
        ) {
            Text("测试连接")
        }
        OutlinedButton(
            onClick = { request(true) },
            enabled = editable,
            modifier = Modifier.weight(1f),
        ) {
            Text("获取模型")
        }
    }
    if (state.busy) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick = { cancel() }) { Text("取消请求") }
    }
    if (state.message.isNotEmpty()) Text(state.message, style = MaterialTheme.typography.bodyMedium)
    if (state.models.isNotEmpty()) {
        val models = state.models
        PaymentChoiceRow(
            "选择获取的模型",
            models.indexOf(model.value(keys[4])) + 1,
            listOf("请选择模型") + models,
            editable,
        ) { index ->
            val selected = models.getOrNull(index - 1)
            if (
                selected != null &&
                    editable &&
                    !model.busy &&
                    model.value(S.ACTIVE_PROFILE) == profile &&
                    model.value(keys[1]) == config.address &&
                    model.value(keys[3]) == config.key &&
                    keys[4].accepts(selected)
            ) {
                model.update(keys[4], selected)
            }
        }
    }
    PaymentChoiceRow(
        "模型上下文容量",
        analysisContextWindows.indexOf(model.value(S.CONTEXT_WINDOW)),
        analysisContextWindows,
        !model.busy,
    ) { index ->
        analysisContextWindows.getOrNull(index)?.let {
            if (!model.busy) model.update(S.CONTEXT_WINDOW, it)
        }
    }
    AnalysisSampleSetting(model)
}

@Composable
private fun AnalysisTextSetting(
    model: SettingsModel,
    setting: SettingKey<String>,
    title: String,
    maxLength: Int,
    enabled: Boolean,
    secret: Boolean = false,
    hint: String = "",
) {
    var open by remember(setting) { mutableStateOf(false) }
    var draft by remember(setting) { mutableStateOf("") }
    val saved = model.value(setting)
    fun dismiss() {
        open = false
        draft = ""
    }
    OutlinedCard(
        onClick = {
            if (enabled && !model.busy) {
                draft = saved
                open = true
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                if (secret && saved.isNotEmpty()) "••••••••" else saved.ifBlank { "未设置" },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (open) {
        val value =
            draft.trim().let {
                if (
                    it.isBlank() &&
                        (setting == S.NAME_1 ||
                            setting == S.NAME_2 ||
                            setting == S.PATH_1 ||
                            setting == S.PATH_2)
                )
                    setting.defaultValue()
                else it
            }
        val valid =
            draft.length <= maxLength && setting.accepts(value) && value.none { it.isISOControl() }
        AlertDialog(
            onDismissRequest = { dismiss() },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(maxLength + 1) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = enabled && !model.busy,
                    label = { Text(hint.ifBlank { title }) },
                    isError = !valid,
                    supportingText = {
                        Text(
                            if (!valid) "最多 $maxLength 个字符，不能包含控制字符"
                            else if (secret) "密钥不纳入备份" else "最多 $maxLength 个字符"
                        )
                    },
                    visualTransformation =
                        if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text
                        ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (valid && enabled && !model.busy) {
                            model.update(setting, value)
                            dismiss()
                        }
                    },
                    enabled = valid && enabled && !model.busy,
                ) {
                    Text("确定")
                }
            },
            dismissButton = { TextButton(onClick = { dismiss() }) { Text("取消") } },
        )
    }
}

@Composable
private fun AnalysisSampleSetting(model: SettingsModel) {
    var open by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    OutlinedButton(
        onClick = {
            draft = model.value(S.SAMPLE_LIMIT).toString()
            open = true
        },
        enabled = !model.busy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("消息采样上限：${model.value(S.SAMPLE_LIMIT)} 条")
    }
    if (open) {
        val number = draft.toIntOrNull()
        val valid = number != null && S.SAMPLE_LIMIT.accepts(number)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("消息采样上限") },
            text = {
                OutlinedTextField(
                    draft,
                    { draft = it.take(6) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !model.busy,
                    label = { Text("1～1500 条") },
                    isError = !valid,
                    supportingText = { Text("请输入 1～1500 的整数") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (number != null && valid && !model.busy) {
                            model.update(S.SAMPLE_LIMIT, number)
                            open = false
                        }
                    },
                    enabled = valid && !model.busy,
                ) {
                    Text("确定")
                }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } },
        )
    }
}
