package com.nice.mm.ui

import com.nice.mm.core.feature.AutoCacheSettings
import com.nice.mm.core.feature.AutoMergeSettings
import com.nice.mm.core.feature.AutoOriginalImageSettings
import com.nice.mm.core.feature.AutoViewOriginalSettings

/** UI grouping keeps persisted feature routes and settings compatible with earlier versions. */
internal object MediaFeatureNavigation {
    const val GROUP_ROUTE = "automatic-extension"
    const val GROUP_TITLE = "自动类扩展"
    val CACHE_CHATS_ROUTE = "${AutoCacheSettings.ROUTE}/chats"
    val featureRoutes = setOf(
        AutoCacheSettings.ROUTE,
        AutoViewOriginalSettings.ROUTE,
        AutoOriginalImageSettings.ROUTE,
        AutoMergeSettings.ROUTE
    )

    fun parent(route: String?): String? = when {
        route == CACHE_CHATS_ROUTE -> AutoCacheSettings.ROUTE
        route in featureRoutes -> GROUP_ROUTE
        else -> null
    }
}