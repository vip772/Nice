package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoRedPacketSettings
import com.nice.mm.core.config.BackupPolicy

/** Uses the same typed definitions as persistence. Collection editors are separate destinations. */
@Composable
internal fun AutoRedPacketPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    val sections = linkedMapOf(
        "general" to "领取与过滤", "reply" to "自动回复", "notify" to "领取通知",
        "rules" to "规则与群绑定"
    )
    Text("自动抢红包", style = MaterialTheme.typography.headlineSmall)
    if (section.isEmpty()) {
        sections.forEach { (id, title) ->
            OutlinedButton(onClick = { navigate("auto-redpacket/$id") }, modifier = Modifier.fillMaxWidth()) { Text(title) }
        }
        val snapshot = AutoRedPacketSettings.snapshot(model.configuration)
        Text("领取 ${snapshot.getInt("hb_stats_count", 0)} 次 · 失败 ${snapshot.getInt("hb_stats_failed", 0)} 次")
        Text("累计 ${snapshot.getInt("hb_stats_amount", 0)} 分")
        var confirm by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { confirm = true }, enabled = !model.busy) { Text("清零红包统计") }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("清零红包统计？") },
            text = { Text("同时清除统计去重记录，保留领取规则和其他设置。") },
            confirmButton = { TextButton(onClick = { confirm = false; model.resetPaymentStatistics() }) { Text("清零") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
        return
    }
    Text(sections[section] ?: "设置", style = MaterialTheme.typography.titleLarge)
    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::importPaymentMedia)
    }
    if (section == "reply" || section == "notify" || section == "rules") {
        OutlinedButton(enabled = !model.busy, onClick = { mediaPicker.launch(arrayOf("*/*")) }) { Text("导入媒体附件") }
        Text("附件最多64个、单个100 MiB、合计256 MiB。微信发送输入按相同上限持久保存，关闭功能会停止新读取，但保留已发布文件供异步发送使用；容量满后拒绝新附件。", style = MaterialTheme.typography.bodySmall)
        if (model.importedPaymentMedia.isNotEmpty()) Text("已导入：${model.importedPaymentMedia}")
    }

    val names = mapOf(
        "hb_auto_enable" to "自动抢红包", "hb_skip_private" to "跳过私聊", "hb_skip_self" to "跳过自己",
        "hb_auto_close" to "领取后关闭页面", "hb_grab_mode" to "领取方式（0 页面，1 静默）",
        "hb_auto_mode" to "名单模式", "hb_auto_whitelist" to "白名单", "hb_auto_blacklist" to "黑名单",
        "hb_auto_delay_mode" to "延迟模式（0 默认，1 随机，2 自定义）",
        "hb_auto_delay_value" to "延迟数值", "hb_auto_delay_unit" to "延迟单位（0 毫秒，1 秒）",
        "hb_reply_enable" to "开启自动回复", "hb_reply_text" to "回复文字",
        "hb_reply_type" to "回复类型（0关闭 1文字 2艾特 3图片 4语音 5视频 6表情 7文件 8XML 9收藏）", "hb_reply_items_v1" to "普通回复步骤",
        "hb_reply_group_items_v1" to "群聊回复步骤", "hb_rule_templates_v1" to "规则模板",
        "hb_rule_bindings_v1" to "聊天与群绑定", "hb_rule_default_template_id" to "默认模板编号",
        "hb_auto_delay_random_min" to "随机延迟最小值", "hb_auto_delay_random_max" to "随机延迟最大值",
        "hb_kw_mode" to "关键词模式", "hb_keywords" to "关键词", "hb_block_new_group_enable" to "过滤新加入的群",
        "hb_log_enable" to "红包错误诊断", "hb_check_times" to "页面检查次数",
        "hb_wish_enable" to "发送祝福语", "hb_wish_text" to "祝福语内容", "hb_wish_random" to "随机祝福语",
        "hb_wish_templates" to "祝福语候选", "hb_notify_system_enable" to "成功系统通知",
        "hb_notify_toast_enable" to "成功浮动提示", "hb_notify_text" to "成功通知内容",
        "hb_notify_title" to "成功通知标题", "hb_notify_toast_text" to "成功提示内容",
        "hb_notify_sound_enable" to "播放铃声", "hb_notify_sound_mode" to "铃声模式（0系统 1自定义）",
        "hb_notify_vibrate_enable" to "振动", "hb_notify_sound_uri" to "自定义铃声媒体引用",
        "hb_time_format" to "时间格式", "hb_notify_failed_system_enable" to "失败系统通知",
        "hb_notify_failed_toast_enable" to "失败浮动提示", "hb_notify_failed_text" to "失败通知内容",
        "hb_notify_failed_title" to "失败通知标题", "hb_notify_failed_toast_text" to "失败提示内容",
        "hb_reply_random" to "回复随机延迟", "hb_reply_templates" to "回复候选文字",
        "hb_reply_custom_enable" to "自定义回复延迟", "hb_reply_delay_value" to "回复延迟值",
        "hb_reply_delay_unit" to "回复延迟单位（0毫秒 1秒）", "hb_reply_media_paths" to "回复媒体引用",
        "hb_reply_media_delay" to "媒体间隔毫秒"
    )
    AutoRedPacketSettings.BY_SOURCE_KEY.forEach { (source, key) ->
        if (key.backupPolicy() != BackupPolicy.INCLUDE) return@forEach
        val group = when {
            source.startsWith("hb_rule_") -> "rules"
            source.startsWith("hb_reply_") -> "reply"
            source.startsWith("hb_notify_") || source == "hb_time_format" -> "notify"
            else -> "general"
        }
        if (group != section) return@forEach
        val title = names[source] ?: source.removePrefix("hb_").replace('_', ' ')
        val current = model.configuration[key.id()] ?: key.defaultValue()
        if (current is Boolean) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, modifier = Modifier.weight(1f).padding(end = 12.dp))
                Switch(checked = current, enabled = !model.busy,
                    onCheckedChange = { model.savePaymentSettings(mapOf(source to it)) })
            }
        } else if (source == "hb_rule_templates_v1") {
            PaymentTemplatesEditor(current.toString(), model)
        } else if (source == "hb_rule_bindings_v1") {
            PaymentBindingsEditor(current.toString(), model)
        } else if (source == "hb_reply_items_v1" || source == "hb_reply_group_items_v1") {
            Text(title, style = MaterialTheme.typography.titleMedium)
            PaymentStepsEditor(source, current.toString(), model)
        } else {
            var draft by rememberSaveable(source, current) { mutableStateOf(current.toString()) }
            val parsed: Any? = if (current is Int) draft.toIntOrNull() else draft
            val valid = parsed != null && key.accepts(parsed)
            OutlinedTextField(value = draft, onValueChange = { if (it.length <= 262144) draft = it },
                label = { Text(title) }, modifier = Modifier.fillMaxWidth(), isError = !valid,
                minLines = 1, maxLines = 6, enabled = !model.busy)
            TextButton(enabled = valid && draft != current.toString() && !model.busy,
                onClick = { parsed?.let { model.savePaymentSettings(mapOf(source to it)) } }) { Text("保存") }
        }
    }
}
