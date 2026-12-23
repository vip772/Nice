package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.PinnedGroupSettings as S
import com.nice.mm.runtime.host.groupbar.BarGroup
import com.nice.mm.runtime.host.groupbar.GroupBarStore as Store
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object PinnedGroupNavigation {
    val manageRoute = "${S.ROUTE}/manage"
    private val memberPrefix = "$manageRoute/"

    fun membersRoute(id: String) = "$memberPrefix$id"

    fun memberId(route: String?): String? =
        route
            ?.takeIf { it.startsWith(memberPrefix) }
            ?.removePrefix(memberPrefix)
            ?.takeIf { it.isNotEmpty() && '/' !in it }

    fun parent(route: String?): String? =
        when {
            memberId(route) != null -> manageRoute
            route == manageRoute -> S.ROUTE
            route == S.ROUTE -> Categories.CHAT.route
            else -> null
        }
}

/** All decoding and potentially large member encoding stays off the UI thread. */
@Composable
internal fun pinnedGroups(text: String): List<BarGroup>? {
    val result by
        produceState<Pair<String, List<BarGroup>>?>(null, text) {
            value = withContext(Dispatchers.Default) { text to Store.decode(text) }
        }
    return result?.takeIf { it.first == text }?.second
}

private data class PinnedGroupEdit(
    val original: String,
    val nextNumber: Int,
    val groups: List<BarGroup>,
    val advanceNumber: Boolean = false,
)

/** A single in-flight edit is cancelled when its page closes; stale snapshots never overwrite. */
@Composable
internal fun rememberPinnedGroupSave(
    model: SettingsModel
): Pair<Boolean, (List<BarGroup>, Boolean) -> Unit> {
    var request by remember { mutableStateOf<PinnedGroupEdit?>(null) }
    var error by remember { mutableStateOf("") }
    val current = request
    LaunchedEffect(current) {
        if (current != null) {
            val encoded = withContext(Dispatchers.Default) { Store.encode(current.groups) }
            if (
                model.value(S.GROUPS) != current.original ||
                    model.value(S.NEXT_NUMBER) != current.nextNumber
            ) {
                error = "分组已更新，请重新操作。"
            } else if (!S.GROUPS.accepts(encoded)) {
                error = "分组成员超出容量，请减少选择。"
            } else if (!model.busy) {
                val patch = linkedMapOf<SettingKey<*>, Any>(S.GROUPS to encoded)
                if (current.advanceNumber) patch[S.NEXT_NUMBER] = current.nextNumber + 1
                model.updateAll(patch)
                error = ""
            }
            request = null
        }
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    return (current != null) to
        { groups, advance ->
            if (
                request == null &&
                    !model.busy &&
                    (!advance || model.value(S.NEXT_NUMBER) < Int.MAX_VALUE)
            ) {
                error = ""
                request =
                    PinnedGroupEdit(
                        model.value(S.GROUPS),
                        model.value(S.NEXT_NUMBER),
                        groups,
                        advance,
                    )
            }
        }
}

@Composable
internal fun PinnedGroupPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    if (section == "manage") {
        PinnedGroupManagement(model, navigate)
        return
    }
    var transparencyInput by rememberSaveable { mutableStateOf(false) }
    if (transparencyInput) {
        var draft by rememberSaveable { mutableStateOf(model.value(S.TRANSPARENCY).toString()) }
        val number = draft.toIntOrNull()
        NiceAlertDialog(
            purpose = DialogPurpose.Edit,
            onDismissRequest = { transparencyInput = false },
            title = { Text("背景透明度") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    label = { Text("0～100%") },
                )
            },
            confirmButton = {
                NiceDialogButton(
                    enabled = !model.busy && number != null && number in 0..100,
                    onClick = {
                        number?.let { model.update(S.TRANSPARENCY, it) }
                        transparencyInput = false
                    },
                ) {
                    Text("确定")
                }
            },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { transparencyInput = false }) { Text("取消") } },
        )
    }
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchNavigationCard(
        title = "启用置顶分组",
        checked = model.value(S.ENABLED),
        enabled = !model.busy,
        summary = "管理固定与自定义分组",
        onNavigate = { if (!model.busy) navigate(PinnedGroupNavigation.manageRoute) },
    ) { model.update(S.ENABLED, it) }
    PaymentChoiceRow("分组样式", model.value(S.STYLE), listOf("标准分组", "悬浮分组"), !model.busy) {
        model.update(S.STYLE, it)
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            TextButton(onClick = { transparencyInput = true }, enabled = !model.busy) {
                Text("背景透明度：${model.value(S.TRANSPARENCY)}% · 点击输入")
            }
            Slider(
                value = model.value(S.TRANSPARENCY).toFloat(),
                valueRange = 0f..100f,
                enabled = !model.busy,
                onValueChange = {
                    model.update(S.TRANSPARENCY, it.roundToInt().coerceIn(0, 100), deferred = true)
                },
                onValueChangeFinished = model::flushEdits,
            )
        }
    }
    Text(
        "五个固定分组，最多添加五个自定义分组；一屏显示六组，可左右滑动。长按微信首页分组拖动排序，松手保存。",
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun PinnedGroupManagement(model: SettingsModel, navigate: (String) -> Unit) {
    Text("管理分组", style = MaterialTheme.typography.headlineSmall)
    val groups = pinnedGroups(model.value(S.GROUPS))
    val (saving, save) = rememberPinnedGroupSave(model)
    if (groups == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        return
    }
    val editable = !model.busy && !saving
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    Text("固定分组", style = MaterialTheme.typography.titleMedium)
    groups
        .filter { it.fixed }
        .forEach { group ->
            PaymentSwitchRow(group.name, group.enabled, editable) { enabled ->
                save(
                    groups.map { if (it.id == group.id) it.copy(enabled = enabled) else it },
                    false,
                )
            }
        }
    HorizontalDivider()
    Text("自定义分组（${groups.count { !it.fixed }}/5）", style = MaterialTheme.typography.titleMedium)
    groups
        .filterNot { it.fixed }
        .forEach { group ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaymentSwitchRow(group.name, group.enabled, editable) { enabled ->
                        save(
                            groups.map {
                                if (it.id == group.id) it.copy(enabled = enabled) else it
                            },
                            false,
                        )
                    }
                    OutlinedButton(
                        onClick = { navigate(PinnedGroupNavigation.membersRoute(group.id)) },
                        enabled = editable,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("选择好友或群聊（${group.members.size}）")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { renameId = group.id }, enabled = editable) {
                            Text("重命名")
                        }
                        TextButton(onClick = { removeId = group.id }, enabled = editable) {
                            Text("移除")
                        }
                    }
                }
            }
        }
    OutlinedButton(
        onClick = {
            val number = model.value(S.NEXT_NUMBER)
            save(groups + BarGroup("custom_${UUID.randomUUID()}", "分组$number"), true)
        },
        enabled = editable && groups.size < Store.MAX && model.value(S.NEXT_NUMBER) < Int.MAX_VALUE,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("添加分组（${groups.size}/${Store.MAX}）")
    }
    Text("排序请在微信首页长按分组后拖动。", style = MaterialTheme.typography.bodyMedium)
    val renaming = groups.firstOrNull { it.id == renameId && !it.fixed }
    if (renaming != null) {
        var draft by rememberSaveable(renaming.id) { mutableStateOf(renaming.name) }
        NiceAlertDialog(
            purpose = DialogPurpose.Edit,
            onDismissRequest = { renameId = null },
            title = { Text("重命名分组") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(20) },
                    singleLine = true,
                    label = { Text("分组名称") },
                    supportingText = { Text("${draft.length}/20") },
                )
            },
            confirmButton = {
                NiceDialogButton(
                    enabled = editable && draft.isNotBlank(),
                    onClick = {
                        save(
                            groups.map {
                                if (it.id == renaming.id) it.copy(name = draft.trim()) else it
                            },
                            false,
                        )
                        renameId = null
                    },
                ) {
                    Text("确定")
                }
            },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { renameId = null }) { Text("取消") } },
        )
    }
    val removing = groups.firstOrNull { it.id == removeId && !it.fixed }
    if (removing != null)
        NiceAlertDialog(
            purpose = DialogPurpose.Destructive,
            onDismissRequest = { removeId = null },
            title = { Text("移除分组") },
            text = { Text("移除“${removing.name}”？好友和群聊不会被删除。") },
            confirmButton = {
                NiceDialogButton(danger = true,
                    enabled = editable,
                    onClick = {
                        save(groups.filterNot { it.id == removing.id }, false)
                        removeId = null
                    },
                ) {
                    Text("移除")
                }
            },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { removeId = null }) { Text("取消") } },
        )
}
