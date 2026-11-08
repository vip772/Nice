package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.FeatureCatalog

internal enum class Categories(val title: String, val route: String) {
    CHAT("聊天功能", "category-chat"),
    APPEARANCE("美化功能", "category-appearance"),
    GROUP("群聊功能", "category-group"),
    TRANSFER("红包转账", "category-transfer"),
    MOMENTS("朋友圈", "category-moments"),
    ADVANCED("黑科技", "category-advanced")
}

@Composable
internal fun FeaturesPage(route: String?, navigate: (String) -> Unit, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { FeatureCatalog.search(query) }
    Page(modifier) {
        OutlinedTextField(value = query, onValueChange = { query = it.take(128) },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
            placeholder = { Text("搜索功能") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) })
        if (route != null) {
            FeatureScreens.Content(route)
            return@Page
        }
        Text("已开启功能", style = MaterialTheme.typography.titleMedium)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxWidth().height(204.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(Categories.entries.size) { index ->
                val category = Categories.entries[index]
                OutlinedButton(
                    onClick = { navigate(category.route) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) { Text(category.title) }
            }
        }
        Text("功能目录", style = MaterialTheme.typography.titleMedium)
        results.forEach { entry ->
            Card(Modifier.fillMaxWidth().clickable { navigate(entry.route()) }) {
                Text(entry.title(), Modifier.padding(20.dp))
            }
        }
        if (results.isEmpty()) Text(if (query.isBlank()) "暂无其他功能" else "未找到相关功能",
            style = MaterialTheme.typography.bodyMedium)
    }
}
