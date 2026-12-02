package com.nice.mm.runtime.host.membertitle

import android.view.View
import android.widget.TextView
import com.nice.mm.core.membertitle.MemberTitleModel.Badge
import com.nice.mm.runtime.host.chatname.ChatNameSurface
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Independent, bounded title bindings; native text/properties have one shared restoration owner. */
internal class MemberTitleRows(
    private val nativeAllowed: (Any) -> Boolean = { true },
    private val edit: (TextView, Binding) -> Unit,
) {
    class Binding(val room: String, val member: String, chat: Any, component: Any, val epoch: Long,
                  internal val surface: ChatNameSurface.Token) {
        val chat = WeakReference(chat)
        val component = WeakReference(component)
    }
    private val owner = Any()
    private val rows = WeakHashMap<TextView, Binding>()
    private var sequence = 0L

    fun bind(view: TextView, room: String, member: String, chat: Any, component: Any): Binding? {
        remove(view)
        if (rows.size >= MAX_ROWS) return null
        val token = ChatNameSurface.Token(owner, room, member)
        if (!ChatNameSurface.attach(view, token)) return null
        return Binding(room, member, chat, component, ++sequence, token).also { rows[view] = it }
    }
    fun binding(view: TextView): Binding? = rows[view]
    fun snapshot(): List<Pair<TextView, Binding>> = rows.entries.map { it.key to it.value }
    fun isCurrent(view: TextView, binding: Binding) = rows[view] === binding
    fun needsName(view: TextView) = rows[view]?.let { ChatNameSurface.needsName(view, it.surface) } == true

    fun render(view: TextView, binding: Binding, badge: Badge?, fallbackName: String, nativeAllowed: Boolean) {
        if (!isCurrent(view, binding)) return
        val weak = WeakReference(this)
        ChatNameSurface.renderTitle(view, binding.surface, badge, fallbackName, nativeAllowed) { widget: View ->
            val ledger = weak.get()
            val target = widget as? TextView
            if (ledger != null && target != null && ledger.isCurrent(target, binding)) ledger.edit(target, binding)
        }
    }
    fun remove(view: TextView) {
        val binding = rows[view] ?: return
        val component = binding.component.get()
        val allowed = component != null && try { nativeAllowed(component) } catch (_: Exception) { false }
        ChatNameSurface.remove(view, binding.surface, allowed)
        rows.remove(view)
    }
    fun remove(view: TextView, expected: Binding) { if (isCurrent(view, expected)) remove(view) }
    fun close() = close { binding -> binding.component.get()?.let { try { nativeAllowed(it) } catch (_: Exception) { false } } ?: false }
    fun close(nativeAllows: (Binding) -> Boolean) {
        var failure: Throwable? = null
        snapshot().forEach { (view, binding) ->
            try { ChatNameSurface.remove(view, binding.surface, nativeAllows(binding)); rows.remove(view) }
            catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
    }
    companion object { const val MAX_ROWS = 128; const val MAX_NAME_CHARS = 1024 }
}
