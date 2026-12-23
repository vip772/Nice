package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.SnsFakeSettings as S
import org.json.JSONArray

internal object SnsFakeNavigation {
    val entries = listOf(S.LIKE_ROUTE to S.LIKE_TITLE, S.COMMENT_ROUTE to S.COMMENT_TITLE, S.FORWARD_ROUTE to S.FORWARD_TITLE)
    const val EXCLUDED = "sns-fake-like/excluded"
    const val CONTENTS = "sns-fake-comment/contents"
    fun owns(route: String?) = entries.any { route == it.first }
}

internal fun snsStrings(raw: String): List<String>? = runCatching {
    val array = JSONArray(raw)
    List(array.length()) { index -> (array.get(index) as? String) ?: error("Invalid string") }
}.getOrNull()
internal fun snsEncode(values: Collection<String>): String = JSONArray(values).toString()

@Composable
internal fun SnsFakePage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    DisposableEffect(model) { onDispose { model.flushEdits() } }
    val like = route == S.LIKE_ROUTE
    val forward = route == S.FORWARD_ROUTE
    val id = if (like) S.LIKE_ID else if (forward) S.FORWARD_ID else S.COMMENT_ID
    val title = if (like) S.LIKE_TITLE else if (forward) S.FORWARD_TITLE else S.COMMENT_TITLE
    val enabled = if (like) S.LIKE_ENABLED else if (forward) S.FORWARD_ENABLED else S.COMMENT_ENABLED
    val hidden = if (like) S.LIKE_HIDE_MENU else if (forward) S.FORWARD_HIDE_MENU else S.COMMENT_HIDE_MENU
    val menu = if (like) S.LIKE_MENU_TEXT else if (forward) S.FORWARD_MENU_TEXT else S.COMMENT_MENU_TEXT
    var action by remember(route) { mutableStateOf<String?>(null) }
    Text(title, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard(
        title = title,
        checked = model.value(enabled),
        enabled = !model.busy,
        summary = if (forward) "仅保存在本机。关闭入口后，已保存的本地朋友圈仍会保留。"
            else "关闭后隐藏本地伪互动，保留记录供再次开启。",
    ) { model.update(enabled, it) }
    if (like) DetailCard("生成方式") {
        SnsSwitch(model, S.LIKE_USE_NON_FRIENDS, "使用非好友")
        Text("仅在本功能选择器中额外加入群成员。")
        SnsSwitch(model, S.LIKE_RANDOM_ORDER, "保存时随机排序")
        SnsSwitch(model, S.LIKE_AUTO_SELECT, "自动勾选好友")
        if (model.value(S.LIKE_AUTO_SELECT)) {
            val saved = model.value(S.LIKE_AUTO_SELECT_COUNT)
            var number by remember(saved) { mutableStateOf(saved.toString()) }
            val parsed = number.toIntOrNull()
            OutlinedTextField(value = number, onValueChange = { next ->
                if (next.length <= 10 && next.all { it in '0'..'9' }) {
                    number = next
                    next.toIntOrNull()?.takeIf { it >= 1 }?.let { model.update(S.LIKE_AUTO_SELECT_COUNT, it, deferred = true) }
                }
            }, label = { Text("自动勾选数量") }, singleLine = true, enabled = !model.busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = parsed == null || parsed < 1, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("最少 1 人；默认 50。勾选后仍需确认。") })
        }
        val count = snsStrings(model.value(S.LIKE_EXCLUDED_IDS))?.size
        OutlinedButton(onClick = { navigate(SnsFakeNavigation.EXCLUDED) }, enabled = !model.busy) {
            Text("排除名单 · ${count?.toString() ?: "数据异常"}")
        }
        Text("仅影响随机和自动勾选，不限制手动选择。")
    }
    if (!like && !forward) DetailCard("评论人和内容") {
        SnsSwitch(model, S.COMMENT_USE_NON_FRIENDS, "使用非好友")
        Text("仅在本功能选择器中额外加入群成员。")
        SnsSwitch(model, S.COMMENT_RANDOM_CONTENT, "从评论池随机选择")
        Text("为每人独立选择内容；评论池为空时手动输入。")
        OutlinedButton(onClick = { navigate(SnsFakeNavigation.CONTENTS) }, enabled = !model.busy) {
            Text("编辑评论池 · ${snsStrings(model.value(S.COMMENT_CONTENTS))?.size ?: 0} 条")
        }
    }
    DetailCard("长按菜单") {
        SnsSwitch(model, hidden, "隐藏长按菜单")
        Text("隐藏入口不会清除已保存的本地记录。")
        if (!model.value(hidden)) {
            val saved = model.value(menu)
            var text by remember(menu.id(), saved) { mutableStateOf(saved) }
            OutlinedTextField(value = text, onValueChange = { next ->
                if (menu.accepts(next)) { text = next; model.update(menu, next, deferred = true) }
            }, singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !model.busy,
                label = { Text("完整菜单文字") },
                supportingText = { Text("自动保存；留空使用 ${menu.defaultValue()}") })
        }
    }
    if (forward) DetailCard("诊断") { SnsSwitch(model, S.FORWARD_DEBUG_LOG, "调试日志") }
    DetailCard("数据管理") {
        Text("清理需由微信处理；失败或尚未就绪时保留记录供重试。")
        OutlinedButton(onClick = { action = "clear" }, enabled = !model.busy) { Text("清除本功能记录") }
        OutlinedButton(onClick = { action = "reset" }, enabled = !model.busy) { Text("恢复默认") }
    }
    if (action != null) NiceAlertDialog(purpose = DialogPurpose.Destructive, onDismissRequest = { action = null },
        title = { Text(if (action == "reset") "恢复默认？" else "请求清理本地记录？") },
        text = { Text(if (action == "reset") "关闭本功能并恢复设置，同时请求微信清理该功能记录。其他功能不受影响。" else "仅请求清理本功能的本地记录，保留当前设置。") },
        confirmButton = { NiceDialogButton(danger = true, enabled = !model.busy, onClick = {
            model.requestSnsFakeClear(id, action == "reset"); action = null
        }) { Text("确定") } }, dismissButton = { NiceDialogButton(secondary = true, onClick = { action = null }) { Text("取消") } })
}

@Composable
private fun SnsSwitch(model: SettingsModel, key: SettingKey<Boolean>, title: String) {
    PaymentSwitchRow(title, model.value(key), !model.busy) { model.update(key, it) }
}
