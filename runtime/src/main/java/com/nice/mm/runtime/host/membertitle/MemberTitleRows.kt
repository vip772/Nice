package com.nice.mm.runtime.host.membertitle

import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.method.MovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import com.nice.mm.core.membertitle.MemberTitleModel.Badge
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Main-thread-only bounded ledger. Values and click spans never retain a View or Activity. */
internal class MemberTitleRows(private val edit: (TextView, Binding) -> Unit) {
    class Binding(val room: String, val member: String, chat: Any, component: Any, val epoch: Long) {
        val chat = WeakReference(chat)
        val component = WeakReference(component)
    }
    private class Row(val binding: Binding, val original: Original) {
        var rendered: CharSequence? = null
        var span: MemberTitleBadgeSpan? = null
        var badge: Badge? = null
        var name: String? = null
        var touched = false
        var visibilityWritten: Int? = null
    }
    private class Original(view: TextView) {
        var text: CharSequence = view.text ?: ""
        val maxLines = view.maxLines
        val ellipsize = view.ellipsize
        val movement: MovementMethod? = view.movementMethod
        val highlight = view.highlightColor
        val horizontallyScrolling = if (Build.VERSION.SDK_INT >= 29) view.isHorizontallyScrollable else null
        val visibility = view.visibility
        val clickable = view.isClickable
        val longClickable = view.isLongClickable
        val focusable = view.isFocusable
        val focusableInTouchMode = view.isFocusableInTouchMode
    }
    private val rows = WeakHashMap<TextView, Row>()
    private var sequence = 0L

    fun bind(view: TextView, room: String, member: String, chat: Any, component: Any): Binding? {
        remove(view)
        if (view.text.length > MAX_NAME_CHARS || rows.size >= MAX_ROWS) return null
        val binding = Binding(room, member, chat, component, ++sequence)
        rows[view] = Row(binding, Original(view))
        return binding
    }
    fun binding(view: TextView): Binding? = rows[view]?.binding
    fun snapshot(): List<Pair<TextView, Binding>> = rows.entries.map { it.key to it.value.binding }
    fun isCurrent(view: TextView, binding: Binding) = rows[view]?.binding === binding
    fun needsName(view: TextView) = rows[view]?.let { it.original.visibility != View.VISIBLE || it.original.text.isBlank() } == true

    fun render(view: TextView, binding: Binding, badge: Badge?, fallbackName: String, nativeAllowed: Boolean) {
        val row = rows[view]?.takeIf { it.binding === binding } ?: return
        if (!nativeAllowed) {
            restore(view, row, false)
            row.visibilityWritten = View.GONE
            view.visibility = View.GONE
            return
        }
        if (badge == null) {
            restore(view, row, true)
            return
        }
        if (row.rendered != null && view.text !== row.rendered && !ownsText(view, row)) row.original.text = view.text
        val nativeName = if (row.original.visibility == View.VISIBLE) row.original.text else ""
        val base = normalize(nativeName).takeIf { it.isNotBlank() } ?: fallbackName.ifBlank { "\u00A0" }
        if (base.length > MAX_NAME_CHARS) return
        if (row.badge == badge && row.name == base.toString() && view.text === row.rendered && view.visibility == View.VISIBLE) return
        val text = SpannableStringBuilder().append(badge.title()).append(' ').append(base)
        val span = MemberTitleBadgeSpan(badge.background(), badge.foreground())
        text.setSpan(span, 0, badge.title().length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val owner = WeakReference(this)
        text.setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) {
                val ledger = owner.get() ?: return
                val target = widget as? TextView ?: return
                if (ledger.isCurrent(target, binding)) ledger.edit(target, binding)
            }
            override fun updateDrawState(ds: TextPaint) { ds.isUnderlineText = false }
        }, 0, badge.title().length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        // Record ownership before the first setter, so even a partially applied write can be undone.
        row.touched = true
        row.span = span
        row.badge = null
        if (row.original.horizontallyScrolling != null) view.setHorizontallyScrolling(false)
        view.maxLines = Int.MAX_VALUE
        view.ellipsize = null
        view.highlightColor = 0
        view.movementMethod = LinkMovementMethod.getInstance()
        row.visibilityWritten = View.VISIBLE
        view.visibility = View.VISIBLE
        view.text = text
        row.rendered = view.text
        row.badge = badge
        row.name = base.toString()
    }

    fun remove(view: TextView) {
        val row = rows[view] ?: return
        restore(view, row, true)
        rows.remove(view)
    }
    fun remove(view: TextView, expected: Binding) { if (isCurrent(view, expected)) remove(view) }
    fun close() = close { true }
    fun close(nativeAllows: (Binding) -> Boolean) {
        val snapshot = rows.entries.map { it.key to it.value }
        var failure: Throwable? = null
        snapshot.forEach { (view, row) ->
            try { restore(view, row, nativeAllows(row.binding)); rows.remove(view) }
            catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
    }

    private fun ownsText(view: TextView, row: Row): Boolean {
        val text = view.text as? Spanned ?: return false
        val span = row.span ?: return false
        return text.getSpans(0, text.length, MemberTitleBadgeSpan::class.java).any { it === span }
    }
    private fun restore(view: TextView, row: Row, nativeAllowed: Boolean) {
        if (row.touched) {
            if (view.text === row.rendered || ownsText(view, row)) view.text = row.original.text
            if (view.maxLines == Int.MAX_VALUE) view.maxLines = row.original.maxLines
            if (view.ellipsize == null) view.ellipsize = row.original.ellipsize
            if (Build.VERSION.SDK_INT >= 29 && !view.isHorizontallyScrollable && row.original.horizontallyScrolling != null)
                view.setHorizontallyScrolling(row.original.horizontallyScrolling)
            if (view.movementMethod === LinkMovementMethod.getInstance()) {
                view.movementMethod = row.original.movement
                view.isClickable = row.original.clickable
                view.isLongClickable = row.original.longClickable
                view.isFocusableInTouchMode = row.original.focusableInTouchMode
                view.isFocusable = row.original.focusable
            }
            if (view.highlightColor == 0) view.highlightColor = row.original.highlight
        }
        val visibility = row.visibilityWritten
        if (nativeAllowed && visibility != null && view.visibility == visibility) view.visibility = row.original.visibility
        // Clear the ledger only after all restores succeed; failed cleanup remains retryable.
        row.touched = false
        row.rendered = null
        row.span = null
        row.badge = null
        row.name = null
        if (nativeAllowed) row.visibilityWritten = null
    }

    private fun normalize(value: CharSequence): CharSequence {
        val text = SpannableStringBuilder(value)
        var previousSpace = false
        var i = 0
        while (i < text.length) {
            val char = text[i]
            val space = char == '\n' || char == '\r' || char == '\t' || char == ' ' || char == '\u3000'
            if (space && previousSpace) text.delete(i, i + 1)
            else { if (space) text.replace(i, i + 1, " "); previousSpace = space; i++ }
        }
        while (text.isNotEmpty() && text[0] == ' ') text.delete(0, 1)
        while (text.isNotEmpty() && text[text.lastIndex] == ' ') text.delete(text.lastIndex, text.length)
        return text
    }
    companion object { const val MAX_ROWS = 128; const val MAX_NAME_CHARS = 1024 }
}
