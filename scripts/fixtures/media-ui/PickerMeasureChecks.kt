// Internal Compose API is used only by this regression.
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnMeasurePolicy
import androidx.compose.foundation.layout.RowColumnParentData
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

private class Row(private val height: Int, weight: Float = 0f) : Measurable {
    override val parentData = RowColumnParentData(weight = weight, fill = true)
    var measuredHeight = -1
    override fun measure(constraints: Constraints): Placeable {
        val rowHeight = height.coerceIn(constraints.minHeight, constraints.maxHeight)
        measuredHeight = rowHeight
        return object : Placeable() {
            init { measuredSize = IntSize(100, rowHeight) }
            override fun get(alignmentLine: AlignmentLine) = AlignmentLine.Unspecified
            override fun placeAt(position: IntOffset, zIndex: Float, layerBlock: (GraphicsLayerScope.() -> Unit)?) = Unit
        }
    }
    override fun minIntrinsicWidth(height: Int) = 100
    override fun maxIntrinsicWidth(height: Int) = 100
    override fun minIntrinsicHeight(width: Int) = height
    override fun maxIntrinsicHeight(width: Int) = height
}

private val scope = object : MeasureScope {
    override val density = 1f
    override val fontScale = 1f
    override val layoutDirection = LayoutDirection.Ltr
}

private fun listHeight(maximumHeight: Int): Int {
    val list = Row(0, 1f)
    val rows = listOf(Row(240), list, Row(64))
    with(ColumnMeasurePolicy(Arrangement.Top, Alignment.Start)) {
        scope.measure(rows, Constraints(maxWidth = 400, maxHeight = maximumHeight))
    }
    return list.measuredHeight
}

fun main() {
    val unbounded = listHeight(Constraints.Infinity)
    val bounded = listHeight(800)
    check(unbounded == 0) { "Expected old unbounded weighted list to collapse: $unbounded" }
    check(bounded == 496) { "Expected bounded frame to reserve remaining height: $bounded" }
    println("PASS actual Compose ColumnMeasurePolicy: unbounded weighted list=$unbounded px; full-height bounded list=$bounded px. Measurement logic only, not Android rendering.")
}
