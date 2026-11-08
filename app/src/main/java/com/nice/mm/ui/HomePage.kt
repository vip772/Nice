package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nice.mm.BuildConfig
import com.nice.mm.SettingsModel

@Composable
internal fun HomePage(model: SettingsModel, modifier: Modifier) {
    val data = model.diagnostics
    fun value(key: String) = data.getString(key)?.takeIf { it.isNotBlank() } ?: "尚未读取"
    Page(modifier) {
        Text("Nice", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "君子前行，看淡世间七情六欲。\n" +
                    "花开花落，道尽无数世道沧桑。\n" +
                    "念随心动，无畏前方道路忐忑。\n" +
                    "繁华落尽，独享极乐无病安康。",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "＿＿＿＿浪浪",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.titleMedium
            )
        }
        DetailCard("版本信息") {
            Text("版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            Text("状态：${value("state")}")
            Text("包名：${BuildConfig.APPLICATION_ID}")
        }
        DetailCard("宿主信息") {
            for ((label, key) in listOf("应用" to "hostName", "包名" to "hostPackage",
                "版本" to "hostVersion", "版本码" to "hostCode", "进程" to "process")) {
                Text("$label：${value(key)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
