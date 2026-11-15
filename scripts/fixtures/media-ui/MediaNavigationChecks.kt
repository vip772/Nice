package com.nice.mm.ui

import com.nice.mm.core.feature.AutoCacheSettings
import com.nice.mm.core.feature.AutoMergeSettings
import com.nice.mm.core.feature.AutoOriginalImageSettings
import com.nice.mm.core.feature.AutoViewOriginalSettings
import com.nice.mm.core.feature.FeatureCatalog

fun main() {
    val routes = setOf("auto-cache", "auto-view-original", "auto-original-image", "auto-merge")
    check(MediaFeatureNavigation.featureRoutes == routes)
    for (route in routes) {
        check(MediaFeatureNavigation.isSettingsPage(route))
        check(MediaFeatureNavigation.parent(route) == null)
    }
    check(MediaFeatureNavigation.CACHE_CHATS_ROUTE == "auto-cache/chats")
    check(MediaFeatureNavigation.parent("auto-cache/chats") == "automatic-extension")
    check(MediaFeatureNavigation.isSettingsPage("automatic-extension"))
    check(!MediaFeatureNavigation.isSettingsPage("auto-cache/chats"))
    check(MediaFeatureNavigation.parent("automatic-extension") == null)
    for (route in listOf(null, "message-details", "auto-transfer", "profile-extension", "category-chat")) {
        check(MediaFeatureNavigation.parent(route) == null)
        check(!MediaFeatureNavigation.isSettingsPage(route))
    }
    val featureIds = setOf(AutoCacheSettings.ID, AutoViewOriginalSettings.ID,
        AutoOriginalImageSettings.ID, AutoMergeSettings.ID)
    val matches = FeatureCatalog.search("自动类扩展")
    check(matches.map { it.id() }.toSet() == featureIds)
    check(matches.map { it.route() }.toSet() == routes)
    check(FeatureCatalog.all().size == com.nice.mm.core.feature.FeatureDefinitions.all().size)
    for (feature in matches) {
        check(FeatureCatalog.search(feature.title()).any { it.route() == feature.route() })
    }
    println("PASS production media navigation: group and all four legacy catalog routes share one settings page; chat picker returns directly to group; unrelated routes, searches and generated independent feature definitions remain compatible")
}
