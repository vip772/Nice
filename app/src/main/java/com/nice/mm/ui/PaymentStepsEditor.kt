package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.nice.mm.SettingsModel
import org.json.JSONArray
import org.json.JSONObject

/** Preserve imported fields when changing individual steps. */
@Composable
internal fun PaymentStepsEditor(source: String, current: String, model: SettingsModel, onSave: ((String) -> Unit)? = null) {
    var draft by rememberSaveable(source, current) { mutableStateOf(current.ifBlank { "[]" }) }
    val entries = remember(draft) { runCatching { JSONArray(draft) }.getOrNull() }
    if (entries == null) {
        Text("步骤数据无法解析，请保留备份后修复。", color = MaterialTheme.colorScheme.error)
        return
    }
    fun replace(index: Int, item: JSONObject?) {
        val next = JSONArray()
        for (i in 0 until entries.length()) {
            if (i != index) next.put(entries.getJSONObject(i)) else if (item != null) next.put(item)
        }
        draft = next.toString()
    }
    for (index in 0 until entries.length()) {
        val item = entries.getJSONObject(index)
        Text("步骤 ${index + 1}")
        Text("1文字 · 2艾特 · 3图片 · 4语音 · 5视频 · 6表情 · 7文件 · 8XML · 9收藏")
        for ((field, label) in linkedMapOf("mode" to "类型", "content" to "内容或媒体引用", "delayMs" to "等待毫秒")) {
            var text by rememberSaveable(source, index, field, draft) { mutableStateOf(item.optString(field)) }
            val number = text.toLongOrNull()
            val valid = when (field) {
                "mode" -> number != null && number in 1L..9L
                "delayMs" -> number != null && number in 0L..86400000L
                else -> text.isNotBlank() && text.length <= 32768
            }
            OutlinedTextField(value = text, onValueChange = { if (it.length <= 32768) text = it },
                label = { Text(label) }, isError = !valid, enabled = !model.busy, modifier = Modifier.fillMaxWidth())
            TextButton(enabled = valid && !model.busy && text != item.optString(field), onClick = {
                val copy = JSONObject(item.toString())
                copy.put(field, if (field == "content") text else number)
                replace(index, copy)
            }) { Text("应用字段") }
        }
        if (item.optInt("mode") in 3..7 && model.importedPaymentMedia.isNotEmpty()) {
            TextButton(enabled = !model.busy, onClick = {
                replace(index, JSONObject(item.toString()).put("content", model.importedPaymentMedia))
            }) { Text("使用刚导入的媒体") }
        }
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("增加随机延迟")
            Switch(checked = item.optBoolean("random"), enabled = !model.busy, onCheckedChange = {
                replace(index, JSONObject(item.toString()).put("random", it))
            })
        }
        Row {
            TextButton(enabled = !model.busy, onClick = { replace(index, null) }) { Text("删除") }
            if (index > 0) TextButton(enabled = !model.busy, onClick = {
                val next = JSONArray()
                for (i in 0 until entries.length()) next.put(entries.getJSONObject(when (i) {
                    index -> index - 1
                    index - 1 -> index
                    else -> i
                }))
                draft = next.toString()
            }) { Text("上移") }
        }
    }
    OutlinedButton(enabled = !model.busy && entries.length() < 64, onClick = {
        entries.put(JSONObject().put("id", java.util.UUID.randomUUID().toString()).put("mode", 1)
            .put("content", "").put("delayMs", 0).put("random", false))
        draft = entries.toString()
    }) { Text("添加回复步骤") }
    TextButton(enabled = !model.busy && draft != current && (0 until entries.length()).all {
        val item = entries.getJSONObject(it)
        item.optInt("mode") in 1..9 && item.optString("content").isNotBlank() && item.optLong("delayMs") in 0L..86400000L
    }, onClick = { if (onSave != null) onSave(draft) else model.savePaymentSettings(mapOf(source to draft)) }) { Text("保存全部步骤") }
}
