package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal object FeatureScreens {
    @Composable
    fun Content(route: String) {
        val category = Categories.entries.firstOrNull { it.route == route }
        if (category == null) {
            Text("该功能入口不可用")
            return
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(category.title, style = MaterialTheme.typography.headlineSmall)
            Text("功能正在规划中，当前未启用宿主 Hook 或后台资源。",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}