package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nice.mm.SettingsModel
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun TransferTemplatesEditor(model: SettingsModel) {
    val current = transferValue(model, "transfer_rule_templates_v1").toString()
    var draft by rememberSaveable(current) { mutableStateOf(current.ifBlank { "[]" }) }
    var selected by rememberSaveable { mutableStateOf("") }
    val entries = remember(draft) { runCatching { JSONArray(draft) }.getOrNull() }
    if (entries == null) {
        Text("模板无法解析，请保留原始备份。", color = MaterialTheme.colorScheme.error)
        return
    }
    fun replace(index: Int, item: JSONObject?) {
        draft = JSONArray().apply {
            for (i in 0 until entries.length()) {
                if (i != index) put(entries.getJSONObject(i)) else if (item != null) put(item)
            }
        }.toString()
    }
    for (index in 0 until entries.length()) {
        val item = entries.getJSONObject(index)
        val id = item.optString("id")
        OutlinedButton(onClick = { selected = if (selected == id) "" else id }, modifier = Modifier.fillMaxWidth()) {
            Text(item.optString("name", id))
        }
        if (selected != id) continue
        TransferTextField("规则名称", item.optString("name"), model, { it.isNotBlank() && it.length <= 512 }) {
            replace(index, JSONObject(item.toString()).put("name", it))
        }
        PaymentSwitchRow("启用规则", item.optBoolean("enabled"), !model.busy) {
            replace(index, JSONObject(item.toString()).put("enabled", it))
        }
        for ((section, title) in linkedMapOf("general" to "收款与过滤", "notify" to "成功提醒")) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            TransferRuleFields(item, model, section) { changes ->
                val next = JSONObject(item.toString())
                changes.forEach { (field, value) -> next.put(field, value) }
                replace(index, next)
            }
        }
        for ((field, title) in linkedMapOf("replySteps" to "私聊回复步骤", "groupReplySteps" to "群聊回复步骤")) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            PaymentStepsEditor("transfer-template/$id/$field", item.optJSONArray(field)?.toString() ?: "[]", model) {
                replace(index, JSONObject(item.toString()).put(field, JSONArray(it)))
            }
            if (field == "groupReplySteps" && item.has(field)) {
                TextButton(enabled = !model.busy, onClick = {
                    val next = JSONObject(item.toString())
                    next.remove(field)
                    replace(index, next)
                }) { Text("群聊继承私聊回复") }
            }
        }
        TextButton(enabled = !model.busy, onClick = { replace(index, null); selected = "" }) { Text("删除模板") }
    }
    OutlinedButton(enabled = !model.busy && entries.length() < 128, onClick = {
        val item = JSONObject(transferRuleDefaults as Map<*, *>).put("id", java.util.UUID.randomUUID().toString())
        entries.put(item)
        draft = entries.toString()
        selected = item.getString("id")
    }) { Text("添加规则模板") }
    val valid = draft.length <= 262144 && (0 until entries.length()).all {
        val item = entries.getJSONObject(it)
        item.optLong("randomMinMs") <= item.optLong("randomMaxMs")
    }
    if (!valid) Text("请检查随机延迟范围和模板容量。", color = MaterialTheme.colorScheme.error)
    TextButton(enabled = valid && !model.busy && draft != current, onClick = {
        model.saveTransferSettings(mapOf("transfer_rule_templates_v1" to draft))
    }) { Text("保存模板集合") }
}

@Composable
internal fun TransferBindingsEditor(model: SettingsModel) {
    val current = transferValue(model, "transfer_rule_bindings_v1").toString()
    var draft by rememberSaveable(current) { mutableStateOf(current.ifBlank { "[]" }) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    val entries = remember(draft) { runCatching { JSONArray(draft) }.getOrNull() }
    if (entries == null) {
        Text("聊天规则无法解析，请保留原始备份。", color = MaterialTheme.colorScheme.error)
        return
    }
    fun replace(index: Int, item: JSONObject?) {
        draft = JSONArray().apply {
            for (i in 0 until entries.length()) {
                if (i != index) put(entries.getJSONObject(i)) else if (item != null) put(item)
            }
        }.toString()
    }
    if (selecting) Dialog(onDismissRequest = { selecting = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        NiceDialogSurface(Modifier.fillMaxSize()) {
            PaymentContactSelection(model, "transfer_whitelist", "", { selecting = false }, title = "选择适用聊天") { chosen ->
                val known = (0 until entries.length()).map { entries.getJSONObject(it).optString("targetId") }.toHashSet()
                for (target in chosen.split('|').filter(String::isNotBlank)) {
                    if (entries.length() >= 512) break
                    if (known.add(target)) entries.put(JSONObject().put("id", target).put("targetId", target)
                        .put("label", model.paymentContacts.firstOrNull { it.id == target }?.name ?: target)
                        .put("enabled", false).put("templateId", ""))
                }
                draft = entries.toString()
                selecting = false
            }
        }
    }
    Text("聊天绑定优先于默认规则；关闭某条聊天规则后，该聊天不自动收款。", style = MaterialTheme.typography.bodySmall)
    for (index in 0 until entries.length()) {
        val item = entries.getJSONObject(index)
        Text(item.optString("label").ifBlank { item.optString("targetId") }, style = MaterialTheme.typography.titleMedium)
        TransferTextField("聊天 ID", item.optString("targetId"), model, { it.isNotBlank() && it.length <= 512 }) {
            replace(index, JSONObject(item.toString()).put("id", it.trim()).put("targetId", it.trim()))
        }
        TransferTextField("名称", item.optString("label"), model, { it.length <= 512 }) {
            replace(index, JSONObject(item.toString()).put("label", it))
        }
        PaymentSwitchRow("启用聊天规则", item.optBoolean("enabled"), !model.busy) {
            replace(index, JSONObject(item.toString()).put("enabled", it))
        }
        TransferTemplateChoice("使用规则", item.optString("templateId"), model) {
            replace(index, JSONObject(item.toString()).put("templateId", it))
        }
        TextButton(enabled = !model.busy, onClick = { replace(index, null) }) { Text("删除聊天规则") }
    }
    OutlinedButton(enabled = !model.busy && entries.length() < 512, onClick = { selecting = true }) { Text("从好友／群聊添加") }
    OutlinedButton(enabled = !model.busy && entries.length() < 512, onClick = {
        entries.put(JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("targetId", "")
            .put("label", "").put("enabled", false).put("templateId", ""))
        draft = entries.toString()
    }) { Text("手动添加聊天") }
    val targets = (0 until entries.length()).map { entries.getJSONObject(it).optString("targetId").trim() }
    val valid = draft.length <= 262144 && targets.all(String::isNotBlank) && targets.distinct().size == targets.size
    if (!valid) Text("聊天 ID 不能为空或重复，集合不能超过容量。", color = MaterialTheme.colorScheme.error)
    TextButton(enabled = valid && !model.busy && draft != current, onClick = {
        model.saveTransferSettings(mapOf("transfer_rule_bindings_v1" to draft))
    }) { Text("保存聊天规则") }
}
