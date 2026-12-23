package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoRedPacketSettings
import com.nice.mm.core.feature.PaymentDailyStatistics
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.ZonedDateTime

@Composable
internal fun PaymentRecords(model: SettingsModel, transfer: Boolean = false) {
    var today by remember { mutableStateOf(PaymentDailyStatistics.today()) }
    // One wake-up at the next local midnight; no periodic database reads.
    LaunchedEffect(Unit) {
        while (true) {
            today = PaymentDailyStatistics.today()
            val now = ZonedDateTime.now()
            val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            delay(java.time.Duration.between(now, next).toMillis().coerceAtLeast(1000))
        }
    }
    val title = if (transfer) "收款记录" else "红包记录"
    var confirming by rememberSaveable(transfer) { mutableStateOf(false) }
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    if (transfer) {
        val data = model.diagnostics.getBundle("transferRecords")
        val isToday = data?.getString("day") == today
        PaymentRecordRow("今日已收", if (isToday) data.getLong("todayCount") else 0L,
            if (isToday) data.getLong("todayFen") else 0L, "笔")
        PaymentRecordRow("历史已收", data?.getLong("totalCount") ?: 0L, data?.getLong("totalFen") ?: 0L, "笔")
    } else {
        val snapshot = AutoRedPacketSettings.snapshot(model.configuration)
        val isToday = snapshot.getString("hb_stats_day", "") == today
        PaymentRecordRow("今日已抢", (if (isToday) snapshot.getInt("hb_stats_today", 0) else 0).toLong(),
            (if (isToday) snapshot.getInt("hb_stats_today_amount", 0) else 0).toLong(), "个")
        PaymentRecordRow("历史已抢", snapshot.getInt("hb_stats_count", 0).toLong(), snapshot.getInt("hb_stats_amount", 0).toLong(), "个")
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { confirming = true }, enabled = !model.busy) { Text("清空记录") }
    }
    if (confirming) NiceAlertDialog(
        purpose = DialogPurpose.Destructive,
        onDismissRequest = { confirming = false }, title = { Text("清空$title") },
        text = { Text("清空今日和历史记录后无法恢复，功能设置保持不变。") },
        confirmButton = { NiceDialogButton(danger = true, enabled = !model.busy, onClick = {
            confirming = false
            if (transfer) model.resetTransferStatistics() else model.resetPaymentStatistics()
        }) { Text("清空") } },
        dismissButton = { NiceDialogButton(secondary = true, onClick = { confirming = false }) { Text("取消") } }
    )
}

@Composable
private fun PaymentRecordRow(title: String, count: Long, fen: Long, unit: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f))
        Text("${count}${unit} 共${BigDecimal.valueOf(fen, 2).toPlainString()}元",
            textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}