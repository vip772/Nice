package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nice.mm.core.feature.FeatureCatalog

private const val ENABLED_FEATURE_COLUMNS = 3

@Composable
internal fun EnabledFeaturesPage(
    features: List<FeatureCatalog.Entry>,
    modifier: Modifier,
    navigate: (String) -> Unit
) {
    Page(modifier) {
        Text("已开启功能（${features.size}）", style = MaterialTheme.typography.headlineLarge)
        if (features.isEmpty()) {
            Text("暂无已开启功能", style = MaterialTheme.typography.bodyMedium)
        } else {
            features.chunked(ENABLED_FEATURE_COLUMNS).forEach { rowFeatures ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowFeatures.forEach { feature ->
                        OutlinedButton(
                            onClick = { navigate(feature.route()) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).fillMaxHeight(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                        ) {
                            Box(Modifier.fillMaxWidth()) {
                                Text(
                                    feature.title(),
                                    modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center
                                )
                                FeatureNavigationIndicator(Modifier.align(Alignment.CenterEnd).size(16.dp))
                            }
                        }
                    }
                    // Empty cells keep the last row aligned to the same three equal-width columns.
                    repeat(ENABLED_FEATURE_COLUMNS - rowFeatures.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
