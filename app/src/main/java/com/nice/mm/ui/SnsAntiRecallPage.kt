package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.SnsAntiRecallSettings as S

@Composable
internal fun SnsAntiRecallPage(model: SettingsModel) {
    DisposableEffect(model) { onDispose { model.flushEdits() } }
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    DetailCard("朋友圈动态") {
        PaymentSwitchRow("朋友圈防撤回", model.value(S.ENABLED), !model.busy) {
            model.update(S.ENABLED, it)
        }
        Text("已缓存的朋友圈在对方删除或限制可见范围后继续显示", style = MaterialTheme.typography.bodyMedium)
        PaymentSwitchRow("自定义朋友圈撤回提示", model.value(S.CUSTOM_MARK_ENABLED), !model.busy) {
            model.update(S.CUSTOM_MARK_ENABLED, it)
        }
        if (model.value(S.CUSTOM_MARK_ENABLED)) {
            SnsMarkInput(model, S.CUSTOM_MARK_TEXT, "朋友圈提示文案")
        }
        PaymentSwitchRow("强制旧版个人主页朋友圈", model.value(S.FORCE_LEGACY_PROFILE),
            !model.busy && model.value(S.ENABLED)) {
            model.update(S.FORCE_LEGACY_PROFILE, it)
        }
        Text("仅在朋友圈动态防撤回开启时生效", style = MaterialTheme.typography.bodyMedium)
    }
    DetailCard("朋友圈评论") {
        PaymentSwitchRow("朋友圈评论防撤回", model.value(S.COMMENT_ENABLED), !model.busy) {
            model.update(S.COMMENT_ENABLED, it)
        }
        Text("已缓存的朋友圈评论被删除后继续显示，并标记已删除", style = MaterialTheme.typography.bodyMedium)
        PaymentSwitchRow("自定义评论撤回提示", model.value(S.COMMENT_CUSTOM_MARK_ENABLED), !model.busy) {
            model.update(S.COMMENT_CUSTOM_MARK_ENABLED, it)
        }
        if (model.value(S.COMMENT_CUSTOM_MARK_ENABLED)) {
            SnsMarkInput(model, S.COMMENT_CUSTOM_MARK_TEXT, "评论提示文案")
        }
    }
}

@Composable
private fun SnsMarkInput(model: SettingsModel, key: SettingKey<String>, title: String) {
    val saved = model.value(key)
    var input by remember(key.id()) { mutableStateOf(TextFieldValue(saved, TextRange(saved.length))) }
    LaunchedEffect(saved) {
        if (saved != input.text) input = TextFieldValue(saved, TextRange(saved.length))
    }
    OutlinedTextField(
        value = input,
        onValueChange = { next ->
            if (next.text.length <= S.MAX_MARK_LENGTH) {
                input = next
                if (key.accepts(next.text) && next.text != model.value(key)) {
                    model.update(key, next.text, deferred = true)
                }
            }
        },
        enabled = !model.busy,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(title) },
        supportingText = { Text("自动保存，留空使用 ${S.DEFAULT_MARK_TEXT} · ${input.text.length}/${S.MAX_MARK_LENGTH}") },
    )
}
