package com.nice.mm.runtime.host.sidepanel

import android.view.View

internal object PanelSurface {
    interface Root

    fun contains(view: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current is Root) return true
            current = current.parent as? View
        }
        return false
    }
}
