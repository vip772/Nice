package com.nice.mm.runtime.host.message

import android.view.View
import android.view.ViewGroup
import java.util.Collections
import java.util.IdentityHashMap

/** Resolves native content without reparenting host views or excluding shared avatar branches. */
internal object MessageDetailsCardHierarchy {
    /** Match the verified template declaring class (8078 cs, 8080 hs), including service subclasses.
     * Read its own body field so a subclass's unrelated field named b cannot shadow it. */
    fun templateHolderClass(type: Class<*>, modern: Boolean = false): Class<*>? {
        val expected = if (modern) "com.tencent.mm.ui.chatting.viewitems.hs"
            else "com.tencent.mm.ui.chatting.viewitems.cs"
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            if (current.name == expected) return current
            current = current.superclass
        }
        return null
    }
    fun contentBranch(row: ViewGroup, content: View): View? {
        if (content === row) return null
        var current = content
        val visited = Collections.newSetFromMap(IdentityHashMap<View, Boolean>())
        while (visited.add(current)) {
            val parent = current.parent as? View ?: return null
            if (parent === row) return current
            current = parent
        }
        return null
    }

    fun isCardMessage(type: Int, appSubtype: Int?): Boolean {
        val normalized = WeChatMessageTypes.normalize(type)
        // Personal/recommended contact cards are native types, not app-message subtypes.
        if (normalized == 42 || normalized == 66) return true
        if (normalized == WeChatMessageTypes.LOCATION) return true
        if (normalized != WeChatMessageTypes.APP && type != 44 && type != 82 && appSubtype == null) {
            return false
        }
        // Text/media/reference rows retain their native time/content anchor.
        return when (appSubtype) {
            1, 2, 8, 57, 87 -> false
            else -> true
        }
    }
}
