package com.nice.mm.runtime.host.floating

import android.os.Build
import android.view.View
import android.view.WindowInsets

/** Status-bar top inset on both modern and legacy Android window APIs. */
internal object FloatingStatusBarInsets {
    @JvmStatic fun top(view: View, sdkInt: Int = Build.VERSION.SDK_INT): Int {
        val insets = view.rootWindowInsets ?: return 0
        return if (sdkInt >= Build.VERSION_CODES.R) {
            insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        } else {
            insets.systemWindowInsetTop.coerceAtLeast(0)
        }
    }
}
