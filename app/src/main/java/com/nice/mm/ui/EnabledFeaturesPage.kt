package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nice.mm.core.feature.FeatureCatalog

@Composable
internal fun EnabledFeaturesPage(features: List<FeatureCatalog.Entry>, modifier: Modifier, navigate: (String) -> Unit) {
    Page(modifier) {
        Text("已开启功能（${features.size}）", style = MaterialTheme.typography.headlineLarge)
        if (features.isEmpty()) {
            Text("暂无已开启功能", style = MaterialTheme.typography.bodyMedium)
        } else {
            features.forEach { feature ->
                androidx.compose.material3.OutlinedButton(onClick = { navigate(feature.route()) }) {
                    Text(feature.title(), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
