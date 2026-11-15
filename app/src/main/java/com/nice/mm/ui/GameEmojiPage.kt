package com.nice.mm.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.GameEmojiResults
import com.nice.mm.core.feature.GameEmojiSettings as S

/** Nice's regular settings surface and third-level selection pages; each change persists immediately. */
@Composable
internal fun GameEmojiPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    if (section == "dice" || section == "rps") {
        val dice = section == "dice"
        val key = if (dice) S.DICE_RESULT else S.RPS_RESULT
        Text(if (dice) "骰子点数" else "猜拳结果", style = MaterialTheme.typography.headlineSmall)
        GameEmojiResults.forType(if (dice) 2 else 1).forEach { result ->
            OutlinedCard(onClick = {
                if (!model.busy) {
                    model.update(key, result.value())
                    navigate(S.ROUTE)
                }
            }, modifier = Modifier.fillMaxWidth()) {
                androidx.compose.foundation.layout.Row(Modifier.padding(12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(selected = model.value(key) == result.value(), onClick = null)
                    Text(result.label(), modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        return
    }
    Text("筛子猜拳", style = MaterialTheme.typography.headlineSmall)
    DetailCard("发送方式") {
        PaymentSwitchRow("使用固定结果", model.value(S.FIXED_RESULT), !model.busy) { enabled ->
            // Stage both mode values before one configuration commit, as in the original editor.
            model.update(S.PICK_BEFORE_SEND, if (enabled) false else model.value(S.PICK_BEFORE_SEND), deferred = true)
            model.update(S.FIXED_RESULT, enabled)
        }
        PaymentSwitchRow("发送时选择", model.value(S.PICK_BEFORE_SEND), !model.busy) { enabled ->
            model.update(S.FIXED_RESULT, if (enabled) false else model.value(S.FIXED_RESULT), deferred = true)
            model.update(S.PICK_BEFORE_SEND, enabled)
        }
    }
    if (model.value(S.FIXED_RESULT)) {
        DetailCard("固定结果") {
            OutlinedButton(onClick = { navigate("${S.ROUTE}/dice") }, enabled = !model.busy,
                modifier = Modifier.fillMaxWidth()) {
                Text("骰子点数：${GameEmojiResults.result(2, model.value(S.DICE_RESULT)).label()}")
            }
            OutlinedButton(onClick = { navigate("${S.ROUTE}/rps") }, enabled = !model.busy,
                modifier = Modifier.fillMaxWidth()) {
                Text("猜拳结果：${GameEmojiResults.result(1, model.value(S.RPS_RESULT)).label()}")
            }
        }
    }
}
