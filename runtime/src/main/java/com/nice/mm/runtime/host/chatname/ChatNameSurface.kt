package com.nice.mm.runtime.host.chatname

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
import com.nice.mm.runtime.host.membertitle.MemberTitleBadgeSpan
import java.util.WeakHashMap

/** One native username surface, with independent title/tail contributions and restoration ownership.
 * Main-thread only. Values and spans never retain their weak TextView key. Each owner reserves its
 * own 128-row ledger before attaching; at most two owners can contribute to one native row.
 */
internal object ChatNameSurface {
    class Token(val owner: Any, val room: String, val member: String)
    private class Slot(val token: Token) {
        var badge: Badge? = null
        var suffix: CharSequence? = null
        var fallback = ""
        var edit: ((View) -> Unit)? = null
    }
    private class Original(view: TextView) {
        var text: CharSequence = view.text ?: ""
        var visibility = view.visibility
        val maxLines = view.maxLines
        val ellipsize = view.ellipsize
        val movement: MovementMethod? = view.movementMethod
        val highlight = view.highlightColor
        val horizontal = if (Build.VERSION.SDK_INT >= 29) view.isHorizontallyScrollable else null
        val clickable = view.isClickable
        val longClickable = view.isLongClickable
        val focusable = view.isFocusable
        val focusableInTouchMode = view.isFocusableInTouchMode
    }
    private class Row(view: TextView) {
        val original = Original(view)
        val slots = ArrayList<Slot>(2)
        val marker = Any()
        var rendered: CharSequence? = null
        var touched = false
        var visibilityWritten: Int? = null
        var nativeAllowed = true
        var retiring: Token? = null
        var lastBadge: Badge? = null
        var lastSuffix: CharSequence? = null
        var lastName: String? = null
    }
    private val rows = WeakHashMap<TextView, Row>()

    fun attach(view: TextView, token: Token): Boolean {
        if (view.text.length > MAX_NAME_CHARS + MAX_DECORATION_CHARS) return false
        val row = rows[view] ?: run {
            if (rows.size >= MAX_ROWS) return false
            Row(view).also { rows[view] = it }
        }
        if (row.retiring != null) return false
        if (row.slots.any { it.token === token }) return true
        if (row.slots.size >= 2 || row.slots.any { it.token.owner === token.owner || it.token.room != token.room || it.token.member != token.member }) return false
        row.slots.add(Slot(token))
        return true
    }

    fun needsName(view: TextView, token: Token): Boolean = rows[view]?.takeIf { row -> row.slots.any { it.token === token } }
        ?.let { it.original.visibility != View.VISIBLE || it.original.text.isBlank() } == true

    fun renderTitle(view: TextView, token: Token, badge: Badge?, fallback: String, nativeAllowed: Boolean, onEdit: (View) -> Unit) {
        val row = rows[view] ?: return
        val slot = row.slots.firstOrNull { it.token === token } ?: return
        slot.badge = badge
        slot.fallback = fallback.take(MAX_NAME_CHARS)
        slot.edit = onEdit
        row.nativeAllowed = nativeAllowed
        apply(view, row)
    }

    fun renderTail(view: TextView, token: Token, suffix: CharSequence?, fallback: String, nativeAllowed: Boolean): Boolean {
        val row = rows[view] ?: return false
        val slot = row.slots.firstOrNull { it.token === token } ?: return false
        require(suffix == null || suffix.length <= MAX_DECORATION_CHARS)
        slot.suffix = suffix
        slot.fallback = fallback.take(MAX_NAME_CHARS)
        row.nativeAllowed = nativeAllowed
        apply(view, row)
        return !nativeAllowed || !suffix.isNullOrEmpty() && row.lastSuffix === suffix && ownsText(view, row)
    }

    /** A failed restore/recomposition retains this token for retry and blocks a fresh binding. */
    fun remove(view: TextView, token: Token, nativeAllowed: Boolean = true) {
        val row = rows[view] ?: return
        val slot = row.slots.firstOrNull { it.token === token } ?: return
        row.retiring = token
        val badge = slot.badge
        val suffix = slot.suffix
        val fallback = slot.fallback
        val edit = slot.edit
        slot.badge = null; slot.suffix = null; slot.fallback = ""; slot.edit = null
        row.nativeAllowed = nativeAllowed
        try {
            apply(view, row)
            row.slots.remove(slot)
            row.retiring = null
            if (row.slots.isEmpty()) rows.remove(view)
        } catch (failure: Throwable) {
            slot.badge = badge; slot.suffix = suffix; slot.fallback = fallback; slot.edit = edit
            throw failure
        }
    }

    private fun ownsText(view: TextView, row: Row): Boolean {
        if (view.text === row.rendered && row.rendered != null) return true
        val text = view.text as? Spanned ?: return false
        return text.getSpans(0, text.length, Any::class.java).any { it === row.marker }
    }

    private fun apply(view: TextView, row: Row) {
        val owned = ownsText(view, row)
        // Adopt a native replacement, rather than treating a different feature's contribution as
        // the base name. All module contributions share this single marker and baseline.
        if (row.rendered != null && !owned) {
            row.original.text = view.text ?: ""
            if (row.visibilityWritten == null || view.visibility != row.visibilityWritten) row.original.visibility = view.visibility
        }
        val title = row.slots.firstOrNull { it.badge != null }
        val tail = row.slots.firstOrNull { !it.suffix.isNullOrEmpty() }
        if (!row.nativeAllowed) {
            restore(view, row, false)
            row.visibilityWritten = View.GONE
            view.visibility = View.GONE
            return
        }
        if (title == null && tail == null) {
            restore(view, row, true)
            return
        }
        var base = normalize(if (row.original.visibility == View.VISIBLE) row.original.text else "")
        if (base.isBlank()) {
            val fallback = title?.fallback?.takeIf { it.isNotBlank() } ?: tail?.fallback.orEmpty()
            base = SpannableStringBuilder(normalize(fallback).ifBlank { "\u00A0" })
        }
        if (base.length > MAX_NAME_CHARS) return
        // The source does not append identity data to native anonymous-user placeholders.
        val suffix = if (base.startsWith("微信用户(") || base.startsWith("微信用户（")) null else tail?.suffix
        if (title == null && suffix.isNullOrEmpty()) { restore(view, row, true); return }
        if (owned && row.lastBadge == title?.badge && row.lastSuffix === suffix && row.lastName == base.toString() && view.visibility == View.VISIBLE) return
        val text = SpannableStringBuilder()
        title?.badge?.let { badge ->
            text.append(badge.title()).append(' ')
            text.setSpan(MemberTitleBadgeSpan(badge.background(), badge.foreground()), 0, badge.title().length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val click = title.edit
            text.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) { click?.invoke(widget) }
                override fun updateDrawState(ds: TextPaint) { ds.isUnderlineText = false }
            }, 0, badge.title().length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        text.append(base)
        if (!suffix.isNullOrEmpty()) text.append(' ').append(suffix)
        text.setSpan(row.marker, 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        // Record ownership before the first setter, retaining partial-write cleanup responsibility.
        row.touched = true
        if (row.original.horizontal != null) view.setHorizontallyScrolling(false)
        view.maxLines = Int.MAX_VALUE
        view.ellipsize = null
        if (title != null) {
            view.highlightColor = 0
            view.movementMethod = LinkMovementMethod.getInstance()
        } else restoreMovement(view, row)
        row.visibilityWritten = View.VISIBLE
        view.visibility = View.VISIBLE
        view.text = text
        row.rendered = view.text
        row.lastBadge = title?.badge
        row.lastSuffix = suffix
        row.lastName = base.toString()
    }
    private fun restoreMovement(view: TextView, row: Row) {
        if (view.movementMethod === LinkMovementMethod.getInstance()) {
            view.movementMethod = row.original.movement
            view.isClickable = row.original.clickable
            view.isLongClickable = row.original.longClickable
            view.isFocusableInTouchMode = row.original.focusableInTouchMode
            view.isFocusable = row.original.focusable
        }
        if (view.highlightColor == 0) view.highlightColor = row.original.highlight
    }
    private fun restore(view: TextView, row: Row, nativeAllowed: Boolean) {
        if (row.touched) {
            if (ownsText(view, row)) view.text = row.original.text
            if (view.maxLines == Int.MAX_VALUE) view.maxLines = row.original.maxLines
            if (view.ellipsize == null) view.ellipsize = row.original.ellipsize
            if (Build.VERSION.SDK_INT >= 29 && !view.isHorizontallyScrollable && row.original.horizontal != null) view.setHorizontallyScrolling(row.original.horizontal)
            restoreMovement(view, row)
        }
        if (nativeAllowed && row.visibilityWritten != null && view.visibility == row.visibilityWritten) view.visibility = row.original.visibility
        row.touched = false
        row.rendered = null
        row.lastBadge = null; row.lastSuffix = null; row.lastName = null
        if (nativeAllowed) row.visibilityWritten = null
    }

    private fun normalize(value: CharSequence): SpannableStringBuilder {
        val text = SpannableStringBuilder(value)
        var previousSpace = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val space = c == '\n' || c == '\r' || c == '\t' || c == ' ' || c == '\u3000'
            if (space && previousSpace) text.delete(i, i + 1)
            else { if (space) text.replace(i, i + 1, " "); previousSpace = space; i++ }
        }
        while (text.isNotEmpty() && text[0] == ' ') text.delete(0, 1)
        while (text.isNotEmpty() && text[text.lastIndex] == ' ') text.delete(text.lastIndex, text.length)
        return text
    }
    private const val MAX_ROWS = 256
    private const val MAX_NAME_CHARS = 1024
    const val MAX_DECORATION_CHARS = 1024
}
