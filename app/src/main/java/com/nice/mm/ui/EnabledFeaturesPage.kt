package com.nice.mm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal fun EnabledFeaturesPage(modifier: Modifier) {
    Page(modifier) {
        Text("已开启功能", style = MaterialTheme.typography.headlineLarge)
        Text("暂无已开启功能", style = MaterialTheme.typography.bodyMedium)
    }
}
