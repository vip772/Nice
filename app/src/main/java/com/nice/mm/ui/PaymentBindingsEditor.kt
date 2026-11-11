package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import org.json.JSONArray
import org.json.JSONObject

/** Edits binding records without discarding imported custom rule objects. */
@Composable
internal fun PaymentBindingsEditor(current: String, model: SettingsModel) {
    var draft by rememberSaveable(current) { mutableStateOf(current.ifBlank { "[]" }) }
    val entries = remember(draft) { runCatching { JSONArray(draft) }.getOrNull() }
    if (entries == null) {
        Text("绑定数据无法解析，请保留原始备份。", color = MaterialTheme.colorScheme.error)
        return
    }
    fun replace(index: Int, item: JSONObject?) {
        val next = JSONArray()
        for (i in 0 until entries.length()) {
            if (i != index) next.put(entries.getJSONObject(i)) else if (item != null) next.put(item)
        }
        draft = next.toString()
    }
    Text("聊天与群绑定", style = MaterialTheme.typography.titleMedium)
    Text("填写微信聊天 ID 或以 @chatroom 结尾的群 ID。空模板 ID 使用默认规则。")
    for (index in 0 until entries.length()) {
        val item = entries.getJSONObject(index)
        for ((field, label) in linkedMapOf("targetId" to "聊天或群 ID", "label" to "名称", "templateId" to "模板 ID")) {
            OutlinedTextField(value = item.optString(field), onValueChange = {
                if (it.length <= 512) replace(index, JSONObject(item.toString()).put(field, it))
            }, label = { Text(label) }, enabled = !model.busy, modifier = Modifier.fillMaxWidth())
        }
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("启用绑定")
            Switch(checked = item.optBoolean("enabled"), enabled = !model.busy,
                onCheckedChange = { replace(index, JSONObject(item.toString()).put("enabled", it)) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("使用独立规则")
            Switch(checked = item.optBoolean("customRules"), enabled = !model.busy, onCheckedChange = {
                val copy = JSONObject(item.toString()).put("customRules", it)
                if (it && !copy.has("overrideRule")) copy.put("overrideRule", JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("enabled", false))
                replace(index, copy)
            })
        }
        if (item.optBoolean("customRules")) {
            val rule = item.optJSONObject("overrideRule") ?: JSONObject().put("id", item.optString("id"))
            PaymentTemplatesEditor(JSONArray().put(rule).toString(), model) { encoded ->
                val updated = JSONArray(encoded)
                if (updated.length() == 1) replace(index, JSONObject(item.toString()).put("overrideRule", updated.getJSONObject(0)))
            }
        }
        TextButton(enabled = !model.busy, onClick = { replace(index, null) }) { Text("删除绑定") }
    }
    OutlinedButton(enabled = !model.busy && entries.length() < 512, onClick = {
        entries.put(JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("targetId", "")
            .put("label", "").put("templateId", "").put("enabled", false).put("customRules", false))
        draft = entries.toString()
    }) { Text("添加绑定") }
    val targets = (0 until entries.length()).map { entries.getJSONObject(it).optString("targetId").trim() }
    val valid = targets.all { it.isNotBlank() } && targets.distinct().size == targets.size
    if (!valid) Text("聊天 ID 不能为空或重复。", color = MaterialTheme.colorScheme.error)
    TextButton(enabled = valid && !model.busy && draft != current,
        onClick = { model.savePaymentSettings(mapOf("hb_rule_bindings_v1" to draft)) }) { Text("保存绑定") }
}
