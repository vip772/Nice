package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
internal fun PaymentRecords(model: SettingsModel) {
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
    val snapshot = AutoRedPacketSettings.snapshot(model.configuration)
    val isToday = snapshot.getString("hb_stats_day", "") == today
    Text("红包记录", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    PaymentRecordRow("今日已抢", if (isToday) snapshot.getInt("hb_stats_today", 0) else 0,
        if (isToday) snapshot.getInt("hb_stats_today_amount", 0) else 0)
    PaymentRecordRow("历史已抢", snapshot.getInt("hb_stats_count", 0), snapshot.getInt("hb_stats_amount", 0))
}

@Composable
private fun PaymentRecordRow(title: String, count: Int, fen: Int) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f))
        Text("${count}个 共${BigDecimal.valueOf(fen.toLong(), 2).toPlainString()}元",
            textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}