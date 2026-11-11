package com.nice.mm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoTransferSettings
import org.json.JSONArray
import org.json.JSONObject

internal val transferRuleDefaults = linkedMapOf<String, Any>(
    "name" to "新规则", "enabled" to false, "receiveAccount" to "default", "delayMode" to 0,
    "delayMs" to 0, "randomMinMs" to 0, "randomMaxMs" to 0, "listMode" to 0,
    "whitelist" to "", "blacklist" to "", "amountEnabled" to false, "amountCondition" to 1,
    "amountValue" to "0", "amountAction" to 0, "keywordMode" to 0, "keywords" to "",
    "quietEnabled" to false, "quietStartSecond" to 0, "quietEndSecond" to 0, "refundRejected" to false,
    "notificationConfigured" to false, "notifySystemEnabled" to false, "notifyToastEnabled" to false,
    "notifySoundEnabled" to false, "notifySoundMode" to 0, "notifySoundUri" to "",
    "notifyText" to "已收款 {amount} 元", "notifyToastText" to "已收款 {amount} 元"
)
private val transferFields = linkedMapOf(
    "receiveAccount" to "receive_account", "delayMode" to "delay_mode", "delayMs" to "delay_ms",
    "randomMinMs" to "delay_random_min", "randomMaxMs" to "delay_random_max", "listMode" to "mode",
    "whitelist" to "whitelist", "blacklist" to "blacklist", "amountEnabled" to "amount_enable",
    "amountCondition" to "amount_cond", "amountValue" to "amount_value", "amountAction" to "amount_action",
    "keywordMode" to "keyword_mode", "keywords" to "keywords", "quietEnabled" to "quiet_enable",
    "quietStartSecond" to "quiet_start_second", "quietEndSecond" to "quiet_end_second",
    "refundRejected" to "refund_rejected", "notifySystemEnabled" to "notify_system_enable",
    "notifyToastEnabled" to "notify_toast_enable", "notifySoundEnabled" to "notify_sound_enable",
    "notifySoundMode" to "notify_sound_mode", "notifySoundUri" to "notify_sound_uri",
    "notifyText" to "notify_text", "notifyToastText" to "notify_toast_text"
)
private val transferLabels = mapOf(
    "name" to "名称", "enabled" to "启用规则", "receiveAccount" to "收款位置",
    "delayMode" to "延迟方式", "delayMs" to "固定／自定义延迟（毫秒）", "randomMinMs" to "随机延迟最小值（毫秒）",
    "randomMaxMs" to "随机延迟最大值（毫秒）", "listMode" to "名单模式", "whitelist" to "白名单",
    "blacklist" to "黑名单", "amountEnabled" to "启用金额条件", "amountCondition" to "金额比较",
    "amountValue" to "金额（元）", "amountAction" to "金额规则动作", "keywordMode" to "关键词模式",
    "keywords" to "关键词（用 | 分隔）", "quietEnabled" to "启用禁收时段", "quietStartSecond" to "禁收开始",
    "quietEndSecond" to "禁收结束", "refundRejected" to "不符合条件时自动退回", "notificationConfigured" to "覆盖全局提醒",
    "notifySystemEnabled" to "系统通知", "notifyToastEnabled" to "浮动提示", "notifySoundEnabled" to "通知铃声",
    "notifySoundMode" to "铃声模式", "notifySoundUri" to "铃声", "notifyText" to "通知内容", "notifyToastText" to "提示内容"
)

internal fun transferValue(model: SettingsModel, source: String): Any {
    val key = AutoTransferSettings.BY_SOURCE_KEY.getValue(source)
    return model.configuration[key.id()] ?: key.defaultValue()
}

@Composable
internal fun AutoTransferPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    val sections = linkedMapOf("general" to "收款与过滤", "reply" to "收款后回复", "notify" to "成功提醒", "rules" to "收款规则")
    DisposableEffect(model) { model.loadTransferAccounts(); onDispose { model.cancelTransferAccounts() } }
    Text(if (section.isEmpty()) "自动收款" else sections[section] ?: "收款规则", style = MaterialTheme.typography.headlineSmall)
    if (section.isEmpty()) {
        PaymentSwitchRow("自动收款", model.value(AutoTransferSettings.ENABLED), !model.busy) {
            model.saveTransferSettings(mapOf("transfer_auto_enable" to it))
        }
        sections.forEach { (id, label) ->
            OutlinedButton(onClick = { navigate("auto-transfer/$id") }, modifier = Modifier.fillMaxWidth()) { Text(label) }
        }
        Text("状态", style = MaterialTheme.typography.titleMedium)
        Text("当前配置：" + if (model.value(AutoTransferSettings.ENABLED)) "已开启" else "已关闭")
        val runtimeState = when (model.diagnostics.getString("feature.auto_transfer")) {
            "ENABLED" -> "运行中"
            "DISABLED" -> "未启用"
            "FAILED" -> "安装异常"
            "STARTING" -> "正在启动"
            "STOPPING" -> "正在停止"
            else -> "等待微信上报"
        }
        Text("运行状态：$runtimeState")
        Text("成功记录以微信收款成功回执为准。", style = MaterialTheme.typography.bodySmall)
        PaymentRecords(model, transfer = true)
        return
    }
    when (section) {
        "general", "notify" -> {
            val values = JSONObject()
            transferFields.forEach { (field, source) -> values.put(field, transferValue(model, "transfer_$source")) }
            TransferRuleFields(values, model, section) { changes ->
                model.saveTransferSettings(changes.mapKeys { (field, _) -> "transfer_${transferFields.getValue(field)}" })
            }
            if (section == "notify") TransferTextField("时间格式", transferValue(model, "transfer_time_format").toString(), model,
                valid = { AutoTransferSettings.valid("transfer_time_format", it) }) {
                model.saveTransferSettings(mapOf("transfer_time_format" to it))
            }
        }
        "reply" -> {
            PaymentSwitchRow("启用文字回复", transferValue(model, "transfer_reply_enable") as Boolean, !model.busy) {
                model.saveTransferSettings(mapOf("transfer_reply_enable" to it))
            }
            TransferTextField("无步骤时的回复文字", transferValue(model, "transfer_reply_text").toString(), model,
                valid = { AutoTransferSettings.valid("transfer_reply_text", it) }) {
                model.saveTransferSettings(mapOf("transfer_reply_text" to it))
            }
            Text("支持 {amount}、{talker}、{sender}、{time}；{@转账的人} 可生成群聊艾特。", style = MaterialTheme.typography.bodySmall)
            for ((source, label) in linkedMapOf("transfer_reply_items_v1" to "私聊回复步骤", "transfer_reply_group_items_v1" to "群聊回复步骤")) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                PaymentStepsEditor(source, transferValue(model, source).toString(), model) {
                    model.saveTransferSettings(mapOf(source to it))
                }
            }
            Text("群聊回复未单独设置时，继承私聊回复。", style = MaterialTheme.typography.bodySmall)
        }
        "rules" -> {
            TransferTemplateChoice("默认规则", transferValue(model, "transfer_rule_default_template_id").toString(), model) {
                model.saveTransferSettings(mapOf("transfer_rule_default_template_id" to it))
            }
            OutlinedButton(onClick = { navigate("auto-transfer/rules/templates") }, modifier = Modifier.fillMaxWidth()) { Text("规则模板") }
            OutlinedButton(onClick = { navigate("auto-transfer/rules/bindings") }, modifier = Modifier.fillMaxWidth()) { Text("适用聊天") }
        }
        "rules/templates" -> TransferTemplatesEditor(model)
        "rules/bindings" -> TransferBindingsEditor(model)
    }
}

@Composable
internal fun TransferRuleFields(item: JSONObject, model: SettingsModel, section: String, apply: (Map<String, Any>) -> Unit) {
    fun change(field: String, value: Any) = apply(mapOf(field to value))
    var listField by rememberSaveable { mutableStateOf("") }
    val sound = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importReplyMedia(uri, 4) { reference -> apply(mapOf("notifySoundUri" to reference, "notifySoundMode" to 1)) }
    }
    if (listField.isNotEmpty()) Dialog(onDismissRequest = { listField = "" }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            PaymentContactSelection(model, "transfer_$listField", item.optString(listField), { listField = "" }) {
                change(listField, it); listField = ""
            }
        }
    }
    transferRuleDefaults.forEach { (field, default) ->
        if (field in setOf("name", "enabled")) return@forEach
        val notification = field.startsWith("notify") || field == "notificationConfigured"
        if ((section == "notify") != notification) return@forEach
        if (field == "notificationConfigured" && !item.has("id")) return@forEach
        val title = transferLabels.getValue(field)
        val value = item.opt(field) ?: default
        when {
            field == "receiveAccount" -> TransferAccountChoice(value.toString(), model) { change(field, it) }
            field == "whitelist" || field == "blacklist" -> OutlinedButton(onClick = { listField = field }, modifier = Modifier.fillMaxWidth()) {
                Text("$title · ${value.toString().split('|').count { it.isNotBlank() }} 项")
            }
            field == "notifySoundUri" -> {
                OutlinedButton(onClick = { sound.launch(arrayOf("audio/*")) }, enabled = !model.busy) {
                    Text(if (value.toString().isEmpty()) "选择自定义铃声" else "更换自定义铃声")
                }
                TextButton(onClick = { apply(mapOf(field to "", "notifySoundMode" to 0)) }, enabled = !model.busy) { Text("恢复系统通知铃声") }
            }
            value is Boolean -> PaymentSwitchRow(title, value, !model.busy) { change(field, it) }
            transferChoices(field) != null -> PaymentChoiceRow(title, item.optInt(field, (default as? Int) ?: 0), transferChoices(field)!!, !model.busy) { change(field, it) }
            field.endsWith("Second") -> TransferTimeField(title, item.optInt(field), model) { change(field, it) }
            else -> TransferTextField(title, value.toString(), model,
                valid = { text -> if (default is Int) text.toIntOrNull()?.let { it in 0..86400000 } == true
                    else text.length <= (if (item.has("id")) 32768 else 4096) &&
                        (field != "amountValue" || text.toDoubleOrNull()?.let { it >= 0 && it.isFinite() } == true) }) {
                change(field, if (default is Int) it.toInt() else it)
            }
        }
    }
}
private fun transferChoices(field: String): List<String>? = when (field) {
    "delayMode" -> listOf("固定延迟", "随机延迟", "自定义延迟")
    "listMode" -> listOf("不过滤", "仅白名单", "排除黑名单")
    "keywordMode" -> listOf("不过滤", "仅收包含关键词", "拒收包含关键词")
    "amountCondition" -> listOf("大于", "小于", "等于")
    "amountAction" -> listOf("匹配时拒收", "仅收匹配金额")
    "notifySoundMode" -> listOf("系统通知铃声", "自定义铃声")
    else -> null
}
@Composable
internal fun TransferTextField(title: String, value: String, model: SettingsModel,
    valid: (String) -> Boolean = { it.length <= 32768 }, save: (String) -> Unit) {
    var draft by rememberSaveable(title, value) { mutableStateOf(value) }
    val accepted = valid(draft)
    OutlinedTextField(draft, { if (it.length <= 65536) draft = it }, label = { Text(title) },
        modifier = Modifier.fillMaxWidth(), enabled = !model.busy, isError = !accepted, maxLines = 6)
    if (draft != value) TextButton(enabled = accepted && !model.busy, onClick = { save(draft) }) { Text("保存") }
}
@Composable
private fun TransferTimeField(title: String, seconds: Int, model: SettingsModel, save: (Int) -> Unit) {
    val time = "%02d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    fun parse(value: String): Int? {
        val parts = value.split(':').map { it.toIntOrNull() }
        if (parts.size != 3 || parts.any { it == null }) return null
        val hour = parts[0]!!; val minute = parts[1]!!; val second = parts[2]!!
        return if (hour in 0..23 && minute in 0..59 && second in 0..59) hour * 3600 + minute * 60 + second else null
    }
    TransferTextField("$title（时:分:秒）", time, model, { parse(it) != null }) { parse(it)?.let(save) }
}
@Composable
private fun TransferAccountChoice(current: String, model: SettingsModel, save: (String) -> Unit) {
    val options = (listOf("default" to "零钱", "preset:lqt" to "零钱通", "preset:business" to "经营账户") +
        model.transferAccountChoices).distinctBy { it.first }.toMutableList()
    if (options.none { it.first == current }) options.add(current to "已保存的收款账户")
    PaymentChoiceRow("收款位置", options.indexOfFirst { it.first == current }, options.map { it.second }, !model.busy) { save(options[it].first) }
}
@Composable
internal fun TransferTemplateChoice(title: String, current: String, model: SettingsModel, save: (String) -> Unit) {
    val array = remember(model.configuration) { runCatching { JSONArray(transferValue(model, "transfer_rule_templates_v1").toString().ifBlank { "[]" }) }.getOrDefault(JSONArray()) }
    val options = mutableListOf("" to "使用全局／默认规则")
    for (index in 0 until array.length()) array.optJSONObject(index)?.let { options.add(it.optString("id") to it.optString("name")) }
    if (options.none { it.first == current }) options.add(current to "模板已不存在")
    PaymentChoiceRow(title, options.indexOfFirst { it.first == current }, options.map { it.second }, !model.busy) { save(options[it].first) }
}