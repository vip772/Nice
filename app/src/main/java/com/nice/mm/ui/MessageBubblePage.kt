package com.nice.mm.ui
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.MessageBubbleSettings as S
/** Nice pages; the document picker belongs to this composition, never a global host Activity hook. */
@Composable
internal fun MessageBubblePage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    val kind = S.Kind.values().firstOrNull { route == S.ROUTE + "/" + it.name.lowercase() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(kind?.title() ?: S.TITLE, style = MaterialTheme.typography.headlineSmall)
        if (kind == null) {
            FeatureSwitchCard(S.TITLE, model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
            PaymentSwitchRow("独立深色气泡", model.value(S.SEPARATE_DARK_MODE), !model.busy) { model.update(S.SEPARATE_DARK_MODE, it) }
            Text("支持普通图片和九宫格图片。单张不超过32 MiB、最长边2048像素、总像素200万；移除图片恢复微信气泡。深色图片未设置时回退同类浅色图片。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            S.Kind.values().forEach { category ->
                OutlinedCard(onClick = { navigate(S.ROUTE + "/" + category.name.lowercase()) }, modifier = Modifier.fillMaxWidth()) {
                    Text(category.title(), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            S.Slot.values().filter { it.kind() == kind && (!it.dark() || model.value(S.SEPARATE_DARK_MODE)) }.forEach { slot ->
                BubbleAssetRow(model, slot)
            }
        }
    }
}
@Composable
private fun BubbleAssetRow(model: SettingsModel, slot: S.Slot) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.importBubbleImage(slot, uri)
    }
    val value = model.value(slot.setting())
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(slot.title(), style = MaterialTheme.typography.titleMedium)
            Text(if (value.isEmpty()) (if (slot.dark()) "未选择，沿用同类浅色气泡" else "未选择，跟随微信") else "已选择，随统一备份保存", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !model.busy) { Text("选择图片") }
                TextButton(onClick = { model.update(slot.setting(), "") }, enabled = !model.busy && value.isNotEmpty()) { Text("移除") }
            }
        }
    }
}
