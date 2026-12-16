package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun Page(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

@Composable
internal fun DetailCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun FeatureSwitchCard(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    summary: String = "",
    modifier: Modifier = Modifier.fillMaxWidth(),
    onChange: (Boolean) -> Unit
) {
    OutlinedCard(modifier = modifier) {
        FeatureSwitchCardContent(title, checked, enabled, summary, onChange)
    }
}

@Composable
internal fun FeatureSwitchNavigationCard(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    summary: String = "",
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onChange: (Boolean) -> Unit
) {
    OutlinedCard(onClick = onNavigate, modifier = modifier) {
        FeatureSwitchCardContent(title, checked, enabled, summary, onChange, showNavigation = true)
    }
}

@Composable
private fun FeatureSwitchCardContent(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    summary: String,
    onChange: (Boolean) -> Unit,
    showNavigation: Boolean = false
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (summary.isNotBlank()) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
        if (showNavigation) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                modifier = Modifier.padding(start = 8.dp).size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun FeatureNavigationCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    OutlinedCard(onClick = onClick, modifier = modifier) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}
