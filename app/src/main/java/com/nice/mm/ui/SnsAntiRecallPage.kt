package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.SnsAntiRecallSettings as S

@Composable
internal fun SnsAntiRecallPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    when (section) {
        "moment-mark" -> {
            SnsMarkEditor(model, S.CUSTOM_MARK_TEXT, "朋友圈提示文案", navigate)
            return
        }
        "comment-mark" -> {
            SnsMarkEditor(model, S.COMMENT_CUSTOM_MARK_TEXT, "评论提示文案", navigate)
            return
        }
        "" -> Unit
        else -> {
            Text("该功能入口不可用")
            return
        }
    }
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
            SnsMarkEntry(model, "朋友圈提示文案", "moment-mark", navigate)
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
            SnsMarkEntry(model, "评论提示文案", "comment-mark", navigate)
        }
    }
}

@Composable
private fun SnsMarkEntry(model: SettingsModel, title: String, section: String, navigate: (String) -> Unit) {
    OutlinedCard(
        onClick = { navigate(S.ROUTE + "/" + section) },
        enabled = !model.busy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(title, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SnsMarkEditor(
    model: SettingsModel,
    key: SettingKey<String>,
    title: String,
    navigate: (String) -> Unit,
) {
    val saved = model.value(key)
    var draft by rememberSaveable(key.id(), saved) { mutableStateOf(S.normalizeMarkText(saved)) }
    val value = S.normalizeMarkText(draft)
    Text(title, style = MaterialTheme.typography.headlineSmall)
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it.take(S.MAX_MARK_LENGTH) },
        enabled = !model.busy,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text("提示文案") },
        supportingText = { Text("留空使用 ${S.DEFAULT_MARK_TEXT} · ${draft.length}/${S.MAX_MARK_LENGTH}") },
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = { navigate(S.ROUTE) }, modifier = Modifier.weight(1f)) {
            Text("取消")
        }
        Button(
            onClick = {
                model.update(key, value)
                navigate(S.ROUTE)
            },
            enabled = !model.busy && key.accepts(value),
            modifier = Modifier.weight(1f),
        ) {
            Text("保存")
        }
    }
}
