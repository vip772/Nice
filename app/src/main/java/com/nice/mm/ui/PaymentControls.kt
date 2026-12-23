package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

internal val paymentReplyModes = listOf("关闭", "文字", "艾特", "图片", "语音", "视频", "表情", "文件", "XML", "收藏")
internal fun paymentChoices(field: String): List<String>? = when (field) {
    "hb_grab_mode", "grabMode" -> listOf("打开红包页面", "静默抢包（后台）")
    "hb_auto_mode", "listMode" -> listOf("不过滤", "仅白名单", "排除黑名单")
    "hb_kw_mode", "keywordMode" -> listOf("不过滤", "仅领取包含关键词", "跳过包含关键词")
    "hb_auto_delay_mode", "delayMode" -> listOf("固定延迟", "随机延迟", "自定义延迟")
    "hb_auto_delay_unit", "hb_reply_delay_unit" -> listOf("毫秒", "秒")
    "hb_reply_type", "replyMode" -> paymentReplyModes
    "hb_notify_sound_mode", "notifySoundMode" -> listOf("系统铃声", "自定义铃声")
    else -> null
}

@Composable
internal fun PaymentSwitchRow(title: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
internal fun PaymentChoiceRow(title: String, selected: Int, choices: List<String>, enabled: Boolean, onChange: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .clickable(enabled = enabled) { expanded = true }, verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f).padding(end = 12.dp))
            Text(choices.getOrElse(selected) { "未选择" }, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 190.dp))
            Icon(Icons.Default.UnfoldMore, contentDescription = null, modifier = Modifier.padding(start = 8.dp).size(20.dp))
        }
        Box(Modifier.width(1.dp).align(Alignment.CenterEnd)) {
            NiceDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, offset = DpOffset(0.dp, 0.dp)) {
                choices.forEachIndexed { index, label ->
                    DropdownMenuItem(
                        text = { Text(label, color = if (selected == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                        trailingIcon = { if (selected == index) Icon(Icons.Default.Check, contentDescription = "已选择", tint = MaterialTheme.colorScheme.primary) },
                        onClick = { expanded = false; onChange(index) }
                    )
                }
            }
        }
    }
}
