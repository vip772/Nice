package com.nice.mm.runtime.host.homecolor
import android.graphics.Color
import com.nice.mm.core.feature.HomeTextColorSettings
/** Same two-stop parse and gradient decision as pl MemberTitleStore. */
internal data class HomeColorSpec(val startColor: Int, val endColor: Int = startColor) {
    val isGradient: Boolean get() = startColor != endColor
    companion object {
        fun parse(value: String?): HomeColorSpec? {
            val cleaned = HomeTextColorSettings.cleanColorSpec(value)
            if (cleaned.isEmpty()) return null
            val colors = cleaned.split(',').mapNotNull { runCatching { Color.parseColor(it) }.getOrNull() }.take(2)
            if (colors.isEmpty()) return null
            return if (colors.size == 1) HomeColorSpec(colors[0]) else HomeColorSpec(colors[0], colors[1])
        }
    }
}
