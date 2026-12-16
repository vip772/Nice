package com.nice.mm.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.CustomBalanceSettings

private data class BalanceAccount(
    val title: String,
    val enabled: SettingKey<Boolean>,
    val amount: SettingKey<String>,
    val mode: SettingKey<String>
)

private val balanceAccounts = listOf(
    BalanceAccount("余额", CustomBalanceSettings.BALANCE_ENABLED,
        CustomBalanceSettings.BALANCE_AMOUNT, CustomBalanceSettings.BALANCE_MODE),
    BalanceAccount("零钱通", CustomBalanceSettings.LQT_ENABLED,
        CustomBalanceSettings.LQT_AMOUNT, CustomBalanceSettings.LQT_MODE),
    BalanceAccount("经营账户", CustomBalanceSettings.BUSINESS_ENABLED,
        CustomBalanceSettings.BUSINESS_AMOUNT, CustomBalanceSettings.BUSINESS_MODE)
)
private val balanceModeValues = listOf(CustomBalanceSettings.MODE_FIXED,
    CustomBalanceSettings.MODE_INCREASE, CustomBalanceSettings.MODE_DECREASE)
private val balanceModeLabels = listOf("固定金额", "增加金额", "减少金额")

/** Switches and mode selections commit immediately; amounts commit on dialog confirmation. */
@Composable
internal fun CustomBalancePage(model: SettingsModel, section: String) {
    if (section.isNotEmpty()) {
        Text("该功能入口不可用")
        return
    }
    Text("自定义余额", style = MaterialTheme.typography.headlineSmall)
    Text("显示", style = MaterialTheme.typography.titleMedium)
    balanceAccounts.forEach { account ->
        FeatureSwitchCard(
            title = account.title,
            checked = model.value(account.enabled),
            enabled = !model.busy,
        ) {
            model.update(account.enabled, it)
        }
    }
    if (balanceAccounts.any { model.value(it.enabled) }) {
        Text("金额", style = MaterialTheme.typography.titleMedium)
        balanceAccounts.forEach { account ->
            if (model.value(account.enabled)) {
                val mode = model.value(account.mode)
                val amount = CustomBalanceSettings.normalizeAmount(model.value(account.amount))
                PaymentChoiceRow("${account.title}显示方式", balanceModeValues.indexOf(mode).coerceAtLeast(0),
                    balanceModeLabels, !model.busy) { selected ->
                    model.update(account.mode, balanceModeValues[selected])
                }
                val title = account.title + when (mode) {
                    CustomBalanceSettings.MODE_INCREASE -> "增加金额"
                    CustomBalanceSettings.MODE_DECREASE -> "减少金额"
                    else -> "金额"
                }
                BalanceAmountInput(title, amount, !model.busy) {
                    model.update(account.amount, it)
                }
                Text(if (mode == CustomBalanceSettings.MODE_FIXED) "直接显示该金额" else "基于微信真实金额计算",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun BalanceAmountInput(title: String, amount: String, enabled: Boolean, changed: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    OutlinedButton(onClick = { draft = amount; editing = true }, enabled = enabled,
        modifier = Modifier.fillMaxWidth()) { Text("$title：$amount") }
    if (editing) AlertDialog(
        onDismissRequest = { editing = false }, title = { Text(title) },
        text = {
            OutlinedTextField(value = draft, onValueChange = {
                // Reserve room for normalization to append a decimal point and two places.
                draft = it.filter { character -> character in '0'..'9' || character == '.' || character == ',' }
                    .take(CustomBalanceSettings.MAX_AMOUNT_LENGTH - 3)
            }, enabled = enabled, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = {
            changed(CustomBalanceSettings.normalizeAmount(draft)); editing = false
        }, enabled = enabled) { Text("确定") } },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } }
    )
}
