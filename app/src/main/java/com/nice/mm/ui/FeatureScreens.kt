package com.nice.mm.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** Future features register their real destination together with catalog metadata and runtime definition. */
internal object FeatureScreens {
    // Intentionally empty: removed features must not leave navigable or searchable stubs.
    private val destinations: Map<String, @Composable () -> Unit> = emptyMap()

    @Composable
    fun Content(route: String) {
        val screen = destinations[route]
        if (screen != null) screen() else Text("该功能入口不可用")
    }
}