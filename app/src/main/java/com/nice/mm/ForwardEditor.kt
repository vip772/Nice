package com.nice.mm

import android.os.Bundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Calendar

/** App end of the PAGE extra / EDIT(7) wire contract. No new Activity or host action. */
internal data class ForwardEditSpec(
    val kind: Int,
    val initial: String,
    val maxLength: Int = 10000,
    val allowEmpty: Boolean = false,
    val minValue: Int = 1,
    val maxValue: Int = Int.MAX_VALUE,
    val timeMillis: Long = 1000L,
) {
    companion object {
        const val TEXT = 5
        const val NUMBER = 6
        const val DATETIME = 7
        const val EDIT = 7
        const val MAX_TIME = 2147483647000L
        fun read(kind: Int, data: Bundle): ForwardEditSpec? = runCatching {
            val extra = data.getBundle("extra") ?: data
            when (kind) {
                TEXT -> {
                    val initial = extra.getString("initial").orEmpty()
                    val limit = extra.getInt("maxLength", 10000)
                    require(limit in 1..10000 && initial.length <= limit)
                    ForwardEditSpec(kind, initial, limit, extra.getBoolean("allowEmpty"))
                }
                NUMBER -> {
                    val minimum = extra.getInt("minValue", 1)
                    val maximum = extra.getInt("maxValue", Int.MAX_VALUE)
                    require(minimum <= maximum)
                    val initial = extra.get("initial")?.toString() ?: minimum.toString()
                    require(initial.toIntOrNull()?.let { it in minimum..maximum } == true)
                    ForwardEditSpec(kind, initial, minValue = minimum, maxValue = maximum)
                }
                DATETIME -> {
                    val time = (extra.get("initial") as? Number)?.toLong()
                        ?: extra.getLong("timeMillis", 1000L)
                    require(time in 1000L..MAX_TIME)
                    ForwardEditSpec(kind, "", timeMillis = time / 1000L * 1000L)
                }
                else -> error("Unknown editor")
            }
        }.getOrNull()
    }
}

/** Strict calendar validation rejects overflow dates, invalid leap days and DST gaps. */
internal fun forwardDateMillis(fields: List<String>): Long? = runCatching {
    require(fields.size == 6 && fields.all { it.isNotEmpty() && it.all { char -> char in '0'..'9' } })
    val values = fields.map { it.toInt() }
    require(values[0] in 1970..2038 && values[1] in 1..12 && values[2] in 1..31 &&
        values[3] in 0..23 && values[4] in 0..59 && values[5] in 0..59)
    val calendar = Calendar.getInstance().apply {
        isLenient = false
        clear()
        set(values[0], values[1] - 1, values[2], values[3], values[4], values[5])
        set(Calendar.MILLISECOND, 0)
    }
    calendar.timeInMillis.also { require(it in 1000L..ForwardEditSpec.MAX_TIME) }
}.getOrNull()

@Composable
internal fun ForwardEditor(spec: ForwardEditSpec, confirm: String, onConfirm: (Bundle) -> Unit) {
    var text by remember(spec) { mutableStateOf(spec.initial) }
    var fields by remember(spec) {
        val time = Calendar.getInstance().apply { timeInMillis = spec.timeMillis }
        mutableStateOf(listOf(time.get(Calendar.YEAR), time.get(Calendar.MONTH) + 1, time.get(Calendar.DAY_OF_MONTH),
            time.get(Calendar.HOUR_OF_DAY), time.get(Calendar.MINUTE), time.get(Calendar.SECOND)).map { it.toString() })
    }
    val number = if (spec.kind == ForwardEditSpec.NUMBER) text.toIntOrNull() else null
    val millis = if (spec.kind == ForwardEditSpec.DATETIME) forwardDateMillis(fields) else null
    val valid = when (spec.kind) {
        ForwardEditSpec.TEXT -> text.length <= spec.maxLength && (spec.allowEmpty || text.isNotBlank())
        ForwardEditSpec.NUMBER -> number != null && number in spec.minValue..spec.maxValue
        else -> millis != null
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (spec.kind) {
            ForwardEditSpec.TEXT -> OutlinedTextField(value = text, onValueChange = { if (it.length <= spec.maxLength) text = it },
                modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
                label = { Text("文字内容") }, supportingText = { Text("${text.length}/${spec.maxLength}" + if (spec.allowEmpty) " · 可留空" else "") })
            ForwardEditSpec.NUMBER -> OutlinedTextField(value = text, onValueChange = { next ->
                if (next.length <= 11 && next.withIndex().all { (i, char) -> char in '0'..'9' || i == 0 && char == '-' }) text = next
            }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = !valid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text("数量") }, supportingText = { Text("范围 ${spec.minValue}～${spec.maxValue}") })
            ForwardEditSpec.DATETIME -> {
                val labels = listOf("年", "月", "日", "时", "分", "秒")
                repeat(2) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) { col ->
                            val index = row * 3 + col
                            OutlinedTextField(value = fields[index], onValueChange = { next ->
                                if (next.length <= (if (index == 0) 4 else 2) && next.all { it in '0'..'9' })
                                    fields = fields.toMutableList().also { it[index] = next }
                            }, modifier = Modifier.weight(1f), singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(labels[index]) })
                        }
                    }
                }
                Text("使用当前时区，精确到秒。")
                if (!valid) Text("请输入有效日期与时间，且须在 Unix 秒 1～2147483647 范围内。", color = MaterialTheme.colorScheme.error)
            }
        }
        Button(enabled = valid, onClick = {
            onConfirm(Bundle().apply {
                when (spec.kind) {
                    ForwardEditSpec.TEXT -> putString("text", text)
                    ForwardEditSpec.NUMBER -> putInt("number", number!!)
                    else -> putLong("timeMillis", millis!!)
                }
            })
        }, modifier = Modifier.fillMaxWidth()) { Text(confirm) }
    }
}
