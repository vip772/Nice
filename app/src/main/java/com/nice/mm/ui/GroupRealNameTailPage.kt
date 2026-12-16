package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupRealNameTailSettings as S
import java.util.Locale

/** Settings content inside the shared Page; the outer Page owns the only scroll viewport. */
@Composable
internal fun GroupRealNameTailPage(model: SettingsModel) {
    val savedPrefix = model.value(S.GLOBAL_PREFIX)
    val savedMale = model.value(S.GENDER_MALE_TEXT)
    val savedFemale = model.value(S.GENDER_FEMALE_TEXT)
    val savedUnknown = model.value(S.GENDER_UNKNOWN_TEXT)
    val savedTailColor = model.value(S.TAIL_COLOR)
    val savedBracketColor = model.value(S.BRACKET_COLOR)
    val savedGenderColor = model.value(S.GENDER_COLOR)
    val savedRegionColor = model.value(S.REGION_COLOR)
    val savedTailWeight = model.value(S.TAIL_WEIGHT)
    val savedBracketWeight = model.value(S.BRACKET_WEIGHT)
    val savedGenderWeight = model.value(S.GENDER_WEIGHT)
    val savedRegionWeight = model.value(S.REGION_WEIGHT)

    var prefix by remember(savedPrefix) { mutableStateOf(savedPrefix) }
    var male by remember(savedMale) { mutableStateOf(savedMale) }
    var female by remember(savedFemale) { mutableStateOf(savedFemale) }
    var unknown by remember(savedUnknown) { mutableStateOf(savedUnknown) }
    var tailColor by remember(savedTailColor) { mutableStateOf(savedTailColor) }
    var bracketColor by remember(savedBracketColor) { mutableStateOf(savedBracketColor) }
    var genderColor by remember(savedGenderColor) { mutableStateOf(savedGenderColor) }
    var regionColor by remember(savedRegionColor) { mutableStateOf(savedRegionColor) }
    var tailWeight by remember(savedTailWeight) { mutableStateOf(savedTailWeight) }
    var bracketWeight by remember(savedBracketWeight) { mutableStateOf(savedBracketWeight) }
    var genderWeight by remember(savedGenderWeight) { mutableStateOf(savedGenderWeight) }
    var regionWeight by remember(savedRegionWeight) { mutableStateOf(savedRegionWeight) }

    val previewColor = String.format(
        Locale.ROOT,
        "#%08X",
        MaterialTheme.colorScheme.primary.toArgb(),
    )
    val genderVisible = model.value(S.SHOW_GENDER)
    val regionVisible = model.value(S.SHOW_REGION)
    val prefixVisible = model.value(S.GLOBAL_PREFIX_ENABLED)
    val dirty = prefix != savedPrefix || male != savedMale || female != savedFemale || unknown != savedUnknown ||
        tailColor != savedTailColor || bracketColor != savedBracketColor ||
        genderColor != savedGenderColor || regionColor != savedRegionColor ||
        tailWeight != savedTailWeight || bracketWeight != savedBracketWeight ||
        genderWeight != savedGenderWeight || regionWeight != savedRegionWeight

    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard(
            title = "启用群聊实名尾字",
            checked = model.value(S.ENABLED),
            enabled = !model.busy,
        ) {
            model.update(S.ENABLED, it)
        }
        PaymentSwitchRow("收到群聊消息时查询实名", model.value(S.MESSAGE_QUERY), !model.busy) {
            model.update(S.MESSAGE_QUERY, it)
        }
        PaymentSwitchRow("查询当前可见群成员", model.value(S.VISIBLE_QUERY), !model.busy) {
            model.update(S.VISIBLE_QUERY, it)
        }
        PaymentSwitchRow("使用全局前缀", model.value(S.GLOBAL_PREFIX_ENABLED), !model.busy) {
            model.update(S.GLOBAL_PREFIX_ENABLED, it)
        }
        PaymentSwitchRow("显示性别", model.value(S.SHOW_GENDER), !model.busy) {
            model.update(S.SHOW_GENDER, it)
        }
        PaymentSwitchRow("显示地区", model.value(S.SHOW_REGION), !model.busy) {
            model.update(S.SHOW_REGION, it)
        }

        if (prefixVisible || genderVisible) {
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("显示文案", style = MaterialTheme.typography.titleMedium)
                    if (prefixVisible) DraftTextField("全局前缀", prefix, 8, !model.busy) { prefix = it }
                    if (genderVisible) {
                        DraftTextField("男性文案", male, 12, !model.busy) { male = it }
                        DraftTextField("女性文案", female, 12, !model.busy) { female = it }
                        DraftTextField("未知性别文案", unknown, 12, !model.busy) { unknown = it }
                    }
                }
            }
        }

        Text("尾字样式", style = MaterialTheme.typography.titleMedium)
        DraftColorEditor("尾字颜色", tailColor, previewColor, !model.busy, { tailColor = it })
        PaymentChoiceRow("尾字字重", (tailWeight / 100 - 1).coerceIn(0, 8), WEIGHTS, !model.busy) {
            tailWeight = (it + 1) * 100
        }
        DraftColorEditor("括号颜色", bracketColor, previewColor, !model.busy, { bracketColor = it })
        PaymentChoiceRow("括号字重", (bracketWeight / 100 - 1).coerceIn(0, 8), WEIGHTS, !model.busy) {
            bracketWeight = (it + 1) * 100
        }

        if (genderVisible) {
            Text("性别样式", style = MaterialTheme.typography.titleMedium)
            DraftColorEditor("性别颜色", genderColor, previewColor, !model.busy, { genderColor = it })
            PaymentChoiceRow("性别字重", (genderWeight / 100 - 1).coerceIn(0, 8), WEIGHTS, !model.busy) {
                genderWeight = (it + 1) * 100
            }
        }
        if (regionVisible) {
            Text("地区样式", style = MaterialTheme.typography.titleMedium)
            DraftColorEditor("地区颜色", regionColor, previewColor, !model.busy, { regionColor = it })
            PaymentChoiceRow("地区字重", (regionWeight / 100 - 1).coerceIn(0, 8), WEIGHTS, !model.busy) {
                regionWeight = (it + 1) * 100
            }
        }

        OutlinedButton(
            onClick = {
                model.updateAll(
                    mapOf<SettingKey<*>, Any>(
                        S.GLOBAL_PREFIX to S.cleanText(prefix, 8),
                        S.GENDER_MALE_TEXT to S.cleanText(male, 12),
                        S.GENDER_FEMALE_TEXT to S.cleanText(female, 12),
                        S.GENDER_UNKNOWN_TEXT to S.cleanText(unknown, 12),
                        S.TAIL_COLOR to S.cleanColor(tailColor),
                        S.BRACKET_COLOR to S.cleanColor(bracketColor),
                        S.GENDER_COLOR to S.cleanColor(genderColor),
                        S.REGION_COLOR to S.cleanColor(regionColor),
                        S.TAIL_WEIGHT to S.cleanWeight(tailWeight),
                        S.BRACKET_WEIGHT to S.cleanWeight(bracketWeight),
                        S.GENDER_WEIGHT to S.cleanWeight(genderWeight),
                        S.REGION_WEIGHT to S.cleanWeight(regionWeight),
                    ),
                )
            },
            enabled = !model.busy && dirty,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("保存设置") }
    }
}

@Composable
private fun DraftTextField(label: String, value: String, limit: Int, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(limit)) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        supportingText = { Text("${value.length} / $limit") },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DraftColorEditor(
    title: String,
    value: String,
    previewColor: String,
    enabled: Boolean,
    onDraftChange: (String) -> Unit,
) {
    Text(
        "$title：${if (value.isEmpty()) "跟随微信原色" else "自定义"}",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    GradientEditor(
        value = value.ifEmpty { previewColor },
        defaultValue = previewColor,
        title = title,
        colorStops = 2,
        enabled = enabled,
        collapseDuplicate = true,
        onRestoreDefault = { onDraftChange("") },
    ) { raw ->
        val cleaned = S.cleanColor(raw)
        // Opening and confirming an untouched preview must not turn the native color into a saved color.
        onDraftChange(if (value.isEmpty() && cleaned == previewColor) "" else cleaned)
    }
}

private val WEIGHTS = (1..9).map { (it * 100).toString() }
