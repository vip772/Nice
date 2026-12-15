package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.widget.ListView
import com.nice.mm.core.host.HostReflection

/** Exact rows/listeners for each build. Never guesses adjacent rows or walks arbitrary page fields. */
internal class FavoriteMenuItemResolver(private val host: ForwardHost) {
    private val modern = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    private val item = host.targets.type(if (modern) "be2.u3" else "tc2.m3")
    private val holder = host.targets.type(if (modern) "hf2.h" else "zd2.g")
    private val held = holder.getField("a")
    private val id = item.getField("field_localId")
    private val type = item.getField("field_type")
    private val proto = item.getField("field_favProto")
    private val adapterItem = host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/adapter/c;->i(I)L${if (modern) "be2/u3" else "tc2/m3"};")
    private val topList = host.targets.exact(if (modern) "Lcom/tencent/mm/plugin/fav/ui/fb;->N7()Landroid/widget/ListView;"
        else "Lcom/tencent/mm/plugin/fav/ui/la;->J7()Landroid/widget/ListView;")
    private fun valid(value: Any?): Any? = value?.takeIf {
        item.isInstance(it) && id.getLong(it) > 0 && type.getInt(it) > 0 && proto.get(it) != null
    }
    fun localId(value: Any?): Long = valid(value)?.let(id::getLong) ?: 0L
    fun isVoice(value: Any?): Boolean = valid(value)?.let { type.getInt(it) == 3 } == true
    fun rowItem(view: View?): Any? {
        val tag = view?.tag ?: return null
        return if (holder.isInstance(tag)) valid(held.get(tag)) else valid(tag)
    }
    fun menuItem(owner: Any?, view: View?): Any? {
        owner ?: return rowItem(view)
        if (owner.javaClass.name == (if (modern) "lf2.m" else "de2.m")) return valid(KavaReflector.readField(owner, "b"))
        val (pageField, positionField, adapterField, listField, offset) = when (owner.javaClass.name) {
            (if (modern) "com.tencent.mm.plugin.fav.ui.cd" else "com.tencent.mm.plugin.fav.ui.gc") -> arrayOf("c", "a", if (modern) "Z" else "W", "h", "0")
            (if (modern) "com.tencent.mm.plugin.fav.ui.ya" else "com.tencent.mm.plugin.fav.ui.ea") -> arrayOf("a", "b", "n", "", "0")
            (if (modern) "com.tencent.mm.plugin.fav.ui.c2" else "com.tencent.mm.plugin.fav.ui.v1") -> arrayOf("e", "d", "o", "p", "1")
            (if (modern) "com.tencent.mm.plugin.fav.ui.d5" else "com.tencent.mm.plugin.fav.ui.w4") -> arrayOf("e", "d", "n", "q", "1")
            else -> return rowItem(view)
        }
        val page = KavaReflector.readField(owner, pageField) ?: return null
        val position = (KavaReflector.readField(owner, positionField) as? Number)?.toInt() ?: return null
        val adapter = KavaReflector.readField(page, adapterField) ?: return null
        val list = if (listField.isEmpty()) HostReflection.invoke(topList, page) as? ListView
            else KavaReflector.readField(page, listField) as? ListView
        list ?: return null
        val index = position - list.headerViewsCount - offset.toInt()
        if (index < 0 || !adapterItem.declaringClass.isInstance(adapter)) return null
        return valid(HostReflection.invoke(adapterItem, adapter, index))
    }
    fun activity(source: Context?): Activity? {
        var current = source
        repeat(8) {
            if (current is Activity) return current as Activity
            val wrapper = current as? ContextWrapper ?: return null
            val next = wrapper.baseContext
            if (next === current) return null
            current = next
        }
        return null
    }
}
