package com.nice.mm.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoCacheSettings
import com.nice.mm.core.feature.AutoMergeSettings
import com.nice.mm.core.feature.AutoOriginalImageSettings
import com.nice.mm.core.feature.AutoViewOriginalSettings

private val cacheTypes = listOf(
    "图片和视频" to AutoCacheSettings.TYPE_MEDIA,
    "图片、视频和 PDF" to AutoCacheSettings.TYPE_MEDIA_PDF,
    "图片、视频和所有文件" to AutoCacheSettings.TYPE_ALL
)
private val cacheTypeLabels = cacheTypes.map { it.first }

@Composable
internal fun AutomaticExtensionPage(model: SettingsModel, navigate: (String) -> Unit) {
    Text(MediaFeatureNavigation.GROUP_TITLE, style = MaterialTheme.typography.headlineSmall)
    FeatureSwitchCard("自动缓存", model.value(AutoCacheSettings.ENABLED), !model.busy) {
        model.update(AutoCacheSettings.ENABLED, it)
    }
    FeatureSwitchCard("自动查看原图", model.value(AutoViewOriginalSettings.ENABLED), !model.busy) {
        model.update(AutoViewOriginalSettings.ENABLED, it)
    }
    FeatureSwitchCard("自动勾选原图", model.value(AutoOriginalImageSettings.ENABLED), !model.busy) {
        model.update(AutoOriginalImageSettings.ENABLED, it)
    }
    FeatureSwitchCard("自动勾选合并", model.value(AutoMergeSettings.ENABLED), !model.busy) {
        model.update(AutoMergeSettings.ENABLED, it)
    }
    HorizontalDivider()
    Text("自动缓存设置", style = MaterialTheme.typography.titleMedium)
    AutoCacheOptions(model, navigate)
}

@Composable
private fun AutoCacheOptions(model: SettingsModel, navigate: (String) -> Unit) {
    val currentType = model.value(AutoCacheSettings.TYPE)
    PaymentChoiceRow("缓存类型", cacheTypes.indexOfFirst { it.second == currentType }.coerceAtLeast(0),
        cacheTypeLabels, !model.busy) { selected ->
        model.update(AutoCacheSettings.TYPE, cacheTypes[selected].second)
    }
    val selected = model.value(AutoCacheSettings.CHATS)
    OutlinedCard(onClick = { navigate(MediaFeatureNavigation.CACHE_CHATS_ROUTE) },
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("适用聊天", style = MaterialTheme.typography.titleMedium)
            Text(if (selected.isEmpty()) "全部聊天" else "已选择 ${selected.split('|').size} 个聊天")
        }
    }
}

/** Full-height picker, hosted outside Page's vertical scrolling container. */
@Composable
internal fun AutoCacheChatSelectionPage(
    model: SettingsModel,
    navigate: (String) -> Unit,
    modifier: Modifier
) {
    PaymentContactSelection(
        model = model,
        source = AutoCacheSettings.CHATS.id(),
        original = model.value(AutoCacheSettings.CHATS),
        dismiss = { navigate(MediaFeatureNavigation.GROUP_ROUTE) },
        modifier = modifier,
        title = "适用聊天（不选表示全部）",
        selectionKey = AutoCacheSettings.CHATS
    ) { selected ->
        model.update(AutoCacheSettings.CHATS, selected)
        navigate(MediaFeatureNavigation.GROUP_ROUTE)
    }
}
