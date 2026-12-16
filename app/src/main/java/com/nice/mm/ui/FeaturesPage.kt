package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

internal const val ENABLED_FEATURES_ROUTE = "enabled-features"

internal enum class Categories(val title: String, val route: String, val catalogCategory: com.nice.mm.core.feature.FeatureCategory) {
    CHAT("聊天功能", "category-chat", com.nice.mm.core.feature.FeatureCategory.CHAT),
    APPEARANCE("美化功能", "category-appearance", com.nice.mm.core.feature.FeatureCategory.APPEARANCE),
    GROUP("群聊功能", "category-group", com.nice.mm.core.feature.FeatureCategory.GROUP),
    TRANSFER("红包转账", "category-transfer", com.nice.mm.core.feature.FeatureCategory.TRANSFER),
    MOMENTS("朋友圈", "category-moments", com.nice.mm.core.feature.FeatureCategory.MOMENTS),
    ADVANCED("黑科技", "category-advanced", com.nice.mm.core.feature.FeatureCategory.ADVANCED)
}

@Composable
internal fun FeaturesPage(model: com.nice.mm.SettingsModel, enabledCount: Int, route: String?, navigate: (String) -> Unit, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    val normalizedQuery = query.trim()
    val visibleCategories = remember(normalizedQuery) {
        Categories.entries.filter { it.title.contains(normalizedQuery, ignoreCase = true) }
    }

    if (ChatToolbarNavigation.owns(route)) {
        ChatToolbarPage(model, requireNotNull(route), navigate, modifier)
        return
    }
    if (route == "group-leave-monitor" || route?.startsWith("group-leave-monitor/") == true) {
        GroupLeaveMonitorPage(model, requireNotNull(route), navigate, modifier)
        return
    }
    if (GroupRenameNavigation.owns(route)) {
        GroupRenameMonitorPage(model, requireNotNull(route), navigate, modifier)
        return
    }
    if (CustomNotificationNavigation.owns(route)) {
        CustomNotificationPage(model, requireNotNull(route), navigate, modifier)
        return
    }
    if (CustomAvatarNavigation.isContactPicker(route)) {
        CustomAvatarContactPicker(model, requireNotNull(route), navigate, modifier)
        return
    }
    if (route == SnsFakeNavigation.EXCLUDED) {
        SnsExcludedContacts(model, navigate, modifier)
        return
    }
    if (route == SnsFakeNavigation.CONTENTS) {
        SnsCommentPool(model, navigate, modifier)
        return
    }
    val pinnedMemberId = PinnedGroupNavigation.memberId(route)
    if (pinnedMemberId != null) {
        PinnedGroupMemberPage(model, pinnedMemberId, navigate, modifier)
        return
    }
    if (route == "home-extension/contacts/select") {
        HomeContactSelection(model, navigate, modifier)
        return
    }
    if (route == VoiceExtensionNavigation.CHATS) {
        VoiceToTextChatSelection(model, navigate, modifier)
        return
    }
    if (route == MediaFeatureNavigation.CACHE_CHATS_ROUTE) {
        AutoCacheChatSelectionPage(model, navigate, modifier)
        return
    }
    if (route == "auto-redpacket/general/hb_auto_whitelist" || route == "auto-redpacket/general/hb_auto_blacklist") {
        PaymentContactPicker(model, route.substringAfterLast('/'), { navigate("auto-redpacket/general") }, modifier)
        return
    }
    if (route == com.nice.mm.core.feature.ScriptPluginSettings.ROUTE) {
        PluginsPage(model, modifier)
        return
    }
    Page(modifier) {
        OutlinedTextField(value = query, onValueChange = { query = it.take(128) },
            modifier = Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
            placeholder = { Text("搜索功能") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) })
        if (normalizedQuery.isNotEmpty() && route == null) {
            com.nice.mm.core.feature.FeatureCatalog.search(normalizedQuery).forEach { feature ->
                OutlinedButton(onClick = { navigate(feature.route()) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(feature.title(), modifier = Modifier.weight(1f), textAlign = TextAlign.Start)
                        FeatureNavigationIndicator(Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        if (route != null) {
            FeatureScreens.Content(route, model, navigate)
            return@Page
        }
        OutlinedButton(
            onClick = { navigate(ENABLED_FEATURES_ROUTE) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "总功能（${com.nice.mm.core.feature.FeatureCatalog.all().size}） · 已开启（$enabledCount）",
                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center
                )
                FeatureNavigationIndicator(Modifier.padding(start = 8.dp))
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxWidth().height(204.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(visibleCategories.size) { index ->
                val category = visibleCategories[index]
                OutlinedButton(
                    onClick = { navigate(category.route) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${category.title}（${com.nice.mm.core.feature.FeatureCatalog.count(category.catalogCategory)}）",
                            modifier = Modifier.weight(1f), textAlign = TextAlign.Center
                        )
                        FeatureNavigationIndicator(Modifier.padding(start = 4.dp).size(16.dp))
                    }
                }
            }
        }
    }
}
