package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import org.json.JSONArray
import org.json.JSONObject

private val ruleDefaults = linkedMapOf<String, Any>(
    "name" to "新规则", "enabled" to false, "grabMode" to 0, "delayMode" to 0,
    "delayMs" to 0, "randomMinMs" to 0, "randomMaxMs" to 0, "skipSelf" to false,
    "listMode" to 0, "whitelist" to "", "blacklist" to "", "keywordMode" to 0,
    "keywords" to "", "quietEnabled" to false, "quietStartSecond" to 0,
    "quietEndSecond" to 0, "replyMode" to 0, "replyText" to "", "replyDelayMs" to 0,
    "replyRandom" to false, "notificationConfigured" to false,
    "notifySystemEnabled" to false, "notifyToastEnabled" to false, "notifySoundEnabled" to false,
    "notifySoundMode" to 0, "notifyVibrateEnabled" to false, "notifySoundUri" to "",
    "notifyText" to "抢到红包 {amount} 元", "notifyToastText" to "抢到红包 {amount} 元",
    "notifyFailedSystemEnabled" to false, "notifyFailedToastEnabled" to false,
    "notifyFailedText" to "未抢到红包", "notifyFailedToastText" to "未抢到红包"
)
private val ruleLabels = mapOf(
    "name" to "名称", "enabled" to "启用规则", "grabMode" to "领取方式",
    "delayMode" to "延迟方式", "delayMs" to "固定延迟毫秒",
    "randomMinMs" to "随机延迟最小毫秒", "randomMaxMs" to "随机延迟最大毫秒",
    "skipSelf" to "跳过自己", "listMode" to "名单模式", "whitelist" to "白名单",
    "blacklist" to "黑名单", "keywordMode" to "关键词模式", "keywords" to "关键词",
    "quietEnabled" to "启用免打扰", "quietStartSecond" to "免打扰开始时间",
    "quietEndSecond" to "免打扰结束时间", "replyMode" to "回复类型",
    "replyText" to "回复内容", "replyDelayMs" to "回复延迟毫秒", "replyRandom" to "回复随机延迟",
    "notificationConfigured" to "覆盖全局通知", "notifySystemEnabled" to "系统通知",
    "notifyToastEnabled" to "浮动提示", "notifySoundEnabled" to "铃声", "notifySoundMode" to "铃声模式",
    "notifyVibrateEnabled" to "振动", "notifySoundUri" to "铃声媒体引用", "notifyText" to "成功通知内容",
    "notifyToastText" to "成功提示内容", "notifyFailedSystemEnabled" to "失败系统通知",
    "notifyFailedToastEnabled" to "失败浮动提示", "notifyFailedText" to "失败通知内容",
    "notifyFailedToastText" to "失败提示内容"
)

@Composable
internal fun PaymentTemplatesEditor(current: String, model: SettingsModel, onSave: ((String) -> Unit)? = null) {
    var draft by rememberSaveable(current) { mutableStateOf(current.ifBlank { "[]" }) }
    var selected by rememberSaveable { mutableStateOf("") }
    var listTarget by rememberSaveable { mutableStateOf("") }
    var listField by rememberSaveable { mutableStateOf("") }
    val entries = remember(draft) { runCatching { JSONArray(draft) }.getOrNull() }
    if (entries == null) { Text("模板无法解析，请保留原始备份。"); return }
    fun replace(index: Int, item: JSONObject?) {
        val next = JSONArray()
        for (i in 0 until entries.length()) {
            if (i != index) next.put(entries.getJSONObject(i)) else if (item != null) next.put(item)
        }
        draft = next.toString()
    }
    if (listTarget.isNotEmpty()) {
        val target = (0 until entries.length()).firstOrNull { entries.getJSONObject(it).optString("id") == listTarget }
        if (target != null) {
            val item = entries.getJSONObject(target)
            androidx.compose.ui.window.Dialog(onDismissRequest = { listTarget = "" },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PaymentContactSelection(model, "hb_auto_$listField", item.optString(listField),
                        dismiss = { listTarget = "" }) { value ->
                        replace(target, JSONObject(item.toString()).put(listField, value))
                        listTarget = ""
                    }
                }
            }
        }
    }
    for (index in 0 until entries.length()) {
        val item = entries.getJSONObject(index)
        val id = item.optString("id")
        OutlinedButton(onClick = { selected = if (selected == id) "" else id }) { Text(item.optString("name", id)) }
        if (selected != id) continue
        ruleDefaults.forEach { (field, default) ->
            if (field == "notifyVibrateEnabled") return@forEach
            if (field == "replyText") {
                PaymentReplyContent(item.optInt("replyMode"), item.optString(field), model) {
                    replace(index, JSONObject(item.toString()).put(field, it))
                }
                return@forEach
            }
            if (field == "whitelist" || field == "blacklist") {
                OutlinedButton(enabled = !model.busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    listTarget = id; listField = field
                }) { Text("${ruleLabels[field]} · ${item.optString(field).split('|').count { it.isNotBlank() }} 项") }
            } else if (default is Boolean) {
                PaymentSwitchRow(ruleLabels[field] ?: field, item.optBoolean(field, default), !model.busy) {
                    replace(index, JSONObject(item.toString()).put(field, it))
                }
            } else if (paymentChoices(field) != null) {
                PaymentChoiceRow(ruleLabels[field] ?: field, item.optInt(field), paymentChoices(field)!!, !model.busy) {
                    replace(index, JSONObject(item.toString()).put(field, it))
                }
            } else {
                var text by rememberSaveable(id, field, draft) { mutableStateOf(item.optString(field, default.toString())) }
                val number = text.toLongOrNull()
                val maximum = when (field) {
                    "grabMode", "notifySoundMode" -> 1L
                    "delayMode", "listMode", "keywordMode" -> 2L
                    "replyMode" -> 9L
                    "quietStartSecond", "quietEndSecond" -> 86399L
                    else -> 86400000L
                }
                val valid = if (default is Int) number != null && number in 0L..maximum else text.length <= 32768
                OutlinedTextField(value = text, onValueChange = { if (it.length <= 32768) text = it },
                    label = { Text(ruleLabels[field] ?: field) }, isError = !valid, enabled = !model.busy,
                    modifier = Modifier.fillMaxWidth())
                if (text != item.optString(field, default.toString())) TextButton(enabled = valid && !model.busy && text != item.optString(field, default.toString()), onClick = {
                    replace(index, JSONObject(item.toString()).put(field, if (default is Int) number else text))
                }) { Text("应用字段") }
            }
        }
        for ((field, label) in linkedMapOf("replySteps" to "普通回复步骤", "groupReplySteps" to "群聊回复步骤")) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            PaymentStepsEditor("template/$id/$field", item.optJSONArray(field)?.toString() ?: "[]", model) { encoded ->
                replace(index, JSONObject(item.toString()).put(field, JSONArray(encoded)))
            }
            if (field == "groupReplySteps" && item.has(field)) TextButton(enabled = !model.busy, onClick = {
                val copy = JSONObject(item.toString()); copy.remove(field); replace(index, copy)
            }) { Text("群聊继承普通回复") }
        }
        TextButton(enabled = !model.busy, onClick = { replace(index, null); selected = "" }) { Text("删除模板") }
    }
    OutlinedButton(enabled = !model.busy && entries.length() < 128, onClick = {
        val item = JSONObject(ruleDefaults as Map<*, *>).put("id", java.util.UUID.randomUUID().toString())
        entries.put(item); draft = entries.toString(); selected = item.getString("id")
    }) { Text("添加规则模板") }
    TextButton(enabled = !model.busy && draft != current,
        onClick = { if (onSave != null) onSave(draft) else model.savePaymentSettings(mapOf("hb_rule_templates_v1" to draft)) }) { Text("保存模板集合") }
}
