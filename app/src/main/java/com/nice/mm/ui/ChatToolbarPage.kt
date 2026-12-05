package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.ChatToolbarSettings as S

internal object ChatToolbarNavigation {
    const val ITEMS = "${S.ROUTE}/items"
    const val QUICK_REPLIES = "${S.ROUTE}/quick-replies"

    fun owns(route: String?) = route == S.ROUTE || route == ITEMS || route == QUICK_REPLIES

    fun parent(route: String?): String? = when (route) {
        S.ROUTE -> Categories.ADVANCED.route
        ITEMS, QUICK_REPLIES -> S.ROUTE
        else -> null
    }
}

/** One draft spans all toolbar routes; only Save publishes the four settings together. */
@Composable
internal fun ChatToolbarPage(
    model: SettingsModel,
    route: String,
    navigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var enabled by remember { mutableStateOf(model.value(S.ENABLED)) }
    var displayMode by remember { mutableStateOf(model.value(S.DISPLAY_MODE)) }
    var itemDraft by remember { mutableStateOf(model.value(S.ITEMS)) }
    var quickReplies by remember {
        mutableStateOf(S.loadQuickReplies(model.value(S.QUICK_REPLIES)).joinToString("\n"))
    }
    val items = remember(itemDraft) { S.loadItems(itemDraft) }
    val encodedItems = remember(items) { S.saveItems(items) }
    val encodedReplies = remember(quickReplies) {
        try {
            S.saveQuickReplies(quickReplies.lines().map { it.trim() }.filter { it.isNotEmpty() })
        } catch (_: IllegalArgumentException) {
            null
        }
    }
    val validReplies = remember(encodedReplies) {
        encodedReplies != null && S.QUICK_REPLIES.accepts(encodedReplies)
    }
    val canSave = !model.busy && S.DISPLAY_MODE.accepts(displayMode) &&
        S.ITEMS.accepts(encodedItems) && validReplies
    val quickReplyEnabled = items.any { it.id() == S.QUICK_REPLY_ID && it.enabled() }
    val pageRoute = when {
        !enabled -> S.ROUTE
        route == ChatToolbarNavigation.QUICK_REPLIES && !quickReplyEnabled -> S.ROUTE
        else -> route
    }

    fun moveItem(index: Int, delta: Int) {
        val target = index + delta
        if (index !in items.indices || target !in items.indices) return
        val reordered = items.toMutableList()
        val moved = reordered.removeAt(index)
        reordered.add(target, moved)
        itemDraft = S.saveItems(reordered)
    }

    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            when (pageRoute) {
                ChatToolbarNavigation.ITEMS -> "工具与顺序"
                ChatToolbarNavigation.QUICK_REPLIES -> "快捷回复"
                else -> S.TITLE
            },
            style = MaterialTheme.typography.headlineSmall,
        )
        if (model.message.isNotBlank()) {
            Text(model.message, style = MaterialTheme.typography.bodySmall)
        }
        key(pageRoute) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (pageRoute) {
                    ChatToolbarNavigation.ITEMS -> MonitorSection("工具与顺序") {
                        items.forEachIndexed { index, item ->
                            if (index > 0) HorizontalDivider()
                            key(item.id()) {
                                ChatToolbarItemRow(
                                    item = item,
                                    enabled = !model.busy,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < items.lastIndex,
                                    onEnabledChange = { checked ->
                                        itemDraft = S.saveItems(items.toMutableList().also { list ->
                                            list[index] = S.Item(item.id(), checked)
                                        })
                                    },
                                    onMoveUp = { moveItem(index, -1) },
                                    onMoveDown = { moveItem(index, 1) },
                                )
                            }
                        }
                    }
                    ChatToolbarNavigation.QUICK_REPLIES -> MonitorSection("快捷回复") {
                        OutlinedTextField(
                            value = quickReplies,
                            onValueChange = { quickReplies = it },
                            label = { Text("回复内容") },
                            supportingText = { Text("每行一条，点击工具栏的快捷回复后直接发送") },
                            minLines = 4,
                            maxLines = 12,
                            enabled = !model.busy,
                            isError = !validReplies,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        MonitorSection("聊天输入区") {
                            MonitorSwitchRow(
                                title = S.TITLE,
                                checked = enabled,
                                enabled = !model.busy,
                                summary = "在输入框上方显示当前会话可用的微信工具",
                            ) { enabled = it }
                            if (enabled) {
                                HorizontalDivider()
                                val modes = listOf(S.DISPLAY_BOTH, S.DISPLAY_ICON, S.DISPLAY_TEXT)
                                PaymentChoiceRow(
                                    title = "显示方式",
                                    selected = modes.indexOf(displayMode),
                                    choices = listOf("图标和文字", "仅图标", "仅文字"),
                                    enabled = !model.busy,
                                ) { displayMode = modes[it] }
                                HorizontalDivider()
                                Text("工具来源", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "按当前聊天的微信原生“+”面板动态显示",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (enabled) {
                            MonitorSection("工具与顺序") {
                                MonitorAction("工具与顺序", enabled = !model.busy) {
                                    navigate(ChatToolbarNavigation.ITEMS)
                                }
                                if (quickReplyEnabled) {
                                    HorizontalDivider()
                                    MonitorAction("快捷回复", enabled = !model.busy) {
                                        navigate(ChatToolbarNavigation.QUICK_REPLIES)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!validReplies) {
            Text(
                "快捷回复内容超出配置容量，请缩减后保存。",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    enabled = S.ENABLED.defaultValue()
                    displayMode = S.DISPLAY_MODE.defaultValue()
                    itemDraft = S.saveItems(S.defaultItems())
                    quickReplies = ""
                    if (route != S.ROUTE) navigate(S.ROUTE)
                },
                enabled = !model.busy,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text("重置") }
            OutlinedButton(
                onClick = { navigate(Categories.ADVANCED.route) },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text("取消") }
            Button(
                onClick = {
                    if (canSave && encodedReplies != null) {
                        model.updateAll(
                            mapOf<SettingKey<*>, Any>(
                                S.ENABLED to enabled,
                                S.DISPLAY_MODE to displayMode,
                                S.ITEMS to encodedItems,
                                S.QUICK_REPLIES to encodedReplies,
                            ),
                        )
                    }
                },
                enabled = canSave,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text("保存") }
        }
    }
}

@Composable
private fun ChatToolbarItemRow(
    item: S.Item,
    enabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val title = S.tool(item.id())?.title() ?: item.id()
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            MonitorSwitchRow(
                title = title,
                checked = item.enabled(),
                enabled = enabled,
                summary = when (item.id()) {
                    S.QUICK_REPLY_ID -> "从自定义文本中选择并发送"
                    S.SYSTEM_CAMERA_ID -> "调用微信相册入口的长按拍摄动作"
                    else -> "调用微信原生工具"
                },
                change = onEnabledChange,
            )
        }
        IconButton(onClick = onMoveUp, enabled = enabled && canMoveUp) {
            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "上移$title")
        }
        IconButton(onClick = onMoveDown, enabled = enabled && canMoveDown) {
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "下移$title")
        }
    }
}
