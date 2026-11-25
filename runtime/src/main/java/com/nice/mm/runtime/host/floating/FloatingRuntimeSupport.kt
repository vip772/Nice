package com.nice.mm.runtime.host.floating

import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import java.util.ArrayDeque

internal val Context.isDarkMode: Boolean
    get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

internal val View.isVisible: Boolean get() = visibility == View.VISIBLE
internal val View.isGone: Boolean get() = visibility == View.GONE

/** Used only for structural discovery; never walks past 4096 nodes. */
internal val View.allViews: Sequence<View>
    get() = sequence {
        val stack = ArrayDeque<View>()
        stack.add(this@allViews)
        var visited = 0
        while (stack.isNotEmpty() && visited++ < 4096) {
            val view = stack.removeLast()
            yield(view)
            if (view is ViewGroup) for (index in view.childCount - 1 downTo 0) {
                if (stack.size + visited >= 4096) break
                stack.addLast(view.getChildAt(index))
            }
        }
    }

internal fun View.findViewWhich(predicate: (View) -> Boolean): View? = allViews.firstOrNull(predicate)
internal fun View.findViewsWhich(predicate: (View) -> Boolean): Sequence<View> = allViews.filter(predicate)
