package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.FeatureCatalog

@Composable
internal fun FeaturesPage(route: String?, navigate: (String) -> Unit, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query) { FeatureCatalog.search(query) }
    Page(modifier) {
        OutlinedTextField(value = query, onValueChange = { query = it.take(128) },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
            placeholder = { Text("搜索功能") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) })
        // The same catalog supplies listings and direct routes; no disconnected search registry.
        if (route != null) {
            FeatureScreens.Content(route)
            return@Page
        }
        results.forEach { entry ->
            Card(Modifier.fillMaxWidth().clickable { navigate(entry.route()) }) {
                Text(entry.title(), Modifier.padding(20.dp))
            }
        }
        if (results.isEmpty()) Text(if (query.isBlank()) "暂无功能" else "未找到相关功能",
            style = MaterialTheme.typography.bodyMedium)
    }
}
