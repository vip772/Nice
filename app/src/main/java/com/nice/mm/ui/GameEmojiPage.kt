package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.GameEmojiResults
import com.nice.mm.core.feature.GameEmojiSettings as S

/** Existing settings dropdowns; old selection routes remain compatible and save immediately. */
@Composable
internal fun GameEmojiPage(model: SettingsModel, section: String, navigate: (String) -> Unit) {
    if (section == "dice" || section == "rps") {
        val dice = section == "dice"
        Text(if (dice) "骰子点数" else "猜拳结果", style = MaterialTheme.typography.headlineSmall)
        GameResultChoice(model, if (dice) GameEmojiResults.DICE else GameEmojiResults.RPS) { navigate(S.ROUTE) }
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
            GameResultChoice(model, GameEmojiResults.DICE)
            GameResultChoice(model, GameEmojiResults.RPS)
        }
    }
}

@Composable
private fun GameResultChoice(model: SettingsModel, type: Int, onSaved: () -> Unit = {}) {
    val dice = type == GameEmojiResults.DICE
    val key = if (dice) S.DICE_RESULT else S.RPS_RESULT
    val results = GameEmojiResults.forType(type)
    PaymentChoiceRow(
        title = if (dice) "骰子点数" else "猜拳结果",
        selected = results.indexOfFirst { it.value() == model.value(key) },
        choices = results.map { it.label() },
        enabled = !model.busy
    ) { index ->
        model.update(key, results[index].value())
        onSaved()
    }
}
