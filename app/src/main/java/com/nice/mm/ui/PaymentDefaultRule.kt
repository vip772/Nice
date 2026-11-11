package com.nice.mm.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoRedPacketSettings
import org.json.JSONArray

/** Display template names while persisting stable IDs used by the runtime resolver. */
@Composable
internal fun PaymentDefaultRule(current: String, model: SettingsModel) {
    val encoded = AutoRedPacketSettings.snapshot(model.configuration).getString("hb_rule_templates_v1", "[]")
    val templates = remember(encoded) {
        runCatching {
            val array = JSONArray(encoded.ifBlank { "[]" })
            (0 until array.length()).map { index ->
                val template = array.getJSONObject(index)
                template.getString("id") to template.optString("name", "未命名规则").ifBlank { "未命名规则" }
            }
        }.getOrDefault(emptyList())
    }
    val options = listOf("" to "全局设置") + templates +
        if (current.isNotBlank() && templates.none { it.first == current }) listOf(current to "原规则已不可用") else emptyList()
    PaymentChoiceRow("默认规则", options.indexOfFirst { it.first == current }.coerceAtLeast(0),
        options.map { it.second }, !model.busy) { index ->
        model.savePaymentSettings(mapOf("hb_rule_default_template_id" to options[index].first))
    }
}