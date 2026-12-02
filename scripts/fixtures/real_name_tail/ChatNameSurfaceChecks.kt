package com.nice.mm.runtime.host.chatname

import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.method.MovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import com.nice.mm.core.membertitle.MemberTitleModel.Badge
import com.nice.mm.core.membertitle.MemberTitleModel.ColorSpec
import com.nice.mm.runtime.host.membertitle.MemberTitleRows
import java.lang.ref.WeakReference

private val badge = Badge("Owner", ColorSpec(0xFF112233.toInt(), 0xFF445566.toInt()), ColorSpec(-1, -1))
private val movement = object : MovementMethod { }
private const val suffix = "(**东 男 中国 上海)"

fun main() {
    Build.VERSION.SDK_INT = 36
    coexistence()
    titleWrapperCoexistence()
    admissionAndStaleTokens()
    nativeVisibility()
    nativeReplacementAndProperties()
    styledSuffix()
    failedWritesAndRemoval()
    boundedRows()
    wrapperCapacity()
    tailDoesNotRetainView()
    println("PASS real ChatNameSurface: both owner orders, independent removal, native gate/rebind, styled suffix, failure retry, 256 rows/128 title bindings and weak tail view")
}

private fun row(name: String = "Native", visibility: Int = View.VISIBLE) = TextView().apply {
    text = name
    this.visibility = visibility
    movementMethod = movement
    isClickable = false
    isLongClickable = true
    isFocusable = true
    isFocusableInTouchMode = false
}

private fun token(owner: Any = Any(), room: String = "1@chatroom", member: String = "wxid_a") =
    ChatNameSurface.Token(owner, room, member)

private fun title(view: TextView, token: ChatNameSurface.Token, allowed: Boolean = true, edit: (View) -> Unit = {}) {
    ChatNameSurface.renderTitle(view, token, badge, "Fallback", allowed, edit)
}

private fun tail(view: TextView, token: ChatNameSurface.Token, allowed: Boolean = true) {
    ChatNameSurface.renderTail(view, token, suffix, "Fallback", allowed)
}

private fun native(view: TextView, name: String = "Native", visibility: Int = View.VISIBLE) {
    check(view.text.toString() == name && view.visibility == visibility) { "Native text/visibility lost: ${view.text}/${view.visibility}" }
    check(view.maxLines == 1 && view.ellipsize == TextUtils.TruncateAt.END && view.isHorizontallyScrollable) { "Native wrapping properties lost" }
    check(view.movementMethod === movement && view.highlightColor == 17) { "Native movement/highlight lost" }
    check(!view.isClickable && view.isLongClickable && view.isFocusable && !view.isFocusableInTouchMode) { "Native click/focus properties lost" }
}

private fun coexistence() {
    for (titleFirst in listOf(false, true)) for (removeTitleFirst in listOf(false, true)) {
        val view = row()
        val title = token()
        val tail = token()
        try {
            val ordered = if (titleFirst) listOf(title, tail) else listOf(tail, title)
            ordered.forEach { check(ChatNameSurface.attach(view, it)) }
            if (titleFirst) { title(view, title); tail(view, tail) }
            else { tail(view, tail); title(view, title) }
            check(view.text.toString() == "Owner Native $suffix") { "Owner order changed composition: ${view.text}" }
            val writes = view.writes
            title(view, title)
            tail(view, tail)
            check(view.writes == writes) { "Unchanged production contributions rewrite native text" }
            if (removeTitleFirst) {
                ChatNameSurface.remove(view, title)
                check(view.text.toString() == "Native $suffix") { "Removing title removed tail" }
                check(view.movementMethod === movement) { "Removed title kept its click movement" }
                ChatNameSurface.remove(view, tail)
            } else {
                ChatNameSurface.remove(view, tail)
                check(view.text.toString() == "Owner Native") { "Removing tail removed title" }
                check((view.text as Spanned).getSpans(0, view.text.length, ClickableSpan::class.java).size == 1)
                ChatNameSurface.remove(view, title)
            }
            native(view)
        } finally {
            ChatNameSurface.remove(view, title)
            ChatNameSurface.remove(view, tail)
        }
    }
}

private fun titleWrapperCoexistence() {
    val edits = mutableListOf<String>()
    val titles = MemberTitleRows { _, binding -> edits += binding.member }
    val view = row()
    val tail = token()
    try {
        check(ChatNameSurface.attach(view, tail))
        tail(view, tail)
        val binding = checkNotNull(titles.bind(view, "1@chatroom", "wxid_a", Any(), Any()))
        titles.render(view, binding, badge, "Fallback", true)
        val oldClick = (view.text as Spanned).getSpans(0, view.text.length, ClickableSpan::class.java).single()
        oldClick.onClick(view)
        check(edits == listOf("wxid_a"))
        titles.close()
        check(view.text.toString() == "Native $suffix") { "Title wrapper close destroyed live tail" }
        oldClick.onClick(view)
        check(edits == listOf("wxid_a")) { "Retired wrapper click reached dispatcher" }
        val rebound = checkNotNull(titles.bind(view, "1@chatroom", "wxid_a", Any(), Any()))
        titles.render(view, rebound, badge, "Fallback", true)
        ChatNameSurface.remove(view, tail)
        check(view.text.toString() == "Owner Native")
        titles.close()
        native(view)
    } finally {
        titles.close()
        ChatNameSurface.remove(view, tail)
    }
}

private fun admissionAndStaleTokens() {
    val view = row()
    val first = token()
    val second = token()
    val third = token()
    try {
        check(ChatNameSurface.attach(view, first) && ChatNameSurface.attach(view, first))
        check(!ChatNameSurface.attach(view, token(first.owner))) { "One owner acquired two slots" }
        check(!ChatNameSurface.attach(view, token(room = "2@chatroom"))) { "Mixed-room surface accepted" }
        check(!ChatNameSurface.attach(view, token(member = "wxid_b"))) { "Mixed-member surface accepted" }
        check(ChatNameSurface.attach(view, second))
        check(!ChatNameSurface.attach(view, third)) { "A third owner was accepted" }
        title(view, first)
        tail(view, second)
        val before = view.text
        tail(view, third)
        ChatNameSurface.remove(view, third)
        check(view.text === before) { "Rejected token changed active owners" }
        ChatNameSurface.remove(view, first)
        ChatNameSurface.remove(view, second)
        native(view)
        val next = token(room = "2@chatroom", member = "wxid_b")
        check(ChatNameSurface.attach(view, next))
        try {
            val writes = view.writes
            tail(view, second)
            ChatNameSurface.remove(view, first)
            check(view.writes == writes && view.text.toString() == "Native") { "Stale token wrote into a rebound row" }
            ChatNameSurface.renderTail(view, next, "(**新)", "Fallback", true)
            check(view.text.toString() == "Native (**新)")
        } finally { ChatNameSurface.remove(view, next) }
    } finally {
        ChatNameSurface.remove(view, first)
        ChatNameSurface.remove(view, second)
    }
}

private fun nativeVisibility() {
    val view = row("", View.GONE)
    val title = token()
    val tail = token()
    try {
        check(ChatNameSurface.attach(view, title) && ChatNameSurface.attach(view, tail))
        check(ChatNameSurface.needsName(view, title) && ChatNameSurface.needsName(view, tail))
        title(view, title)
        tail(view, tail)
        check(view.text.toString() == "Owner Fallback $suffix" && view.visibility == View.VISIBLE)
        title(view, title, false)
        tail(view, tail, false)
        check(view.text.isEmpty() && view.visibility == View.GONE) { "Native nickname OFF did not gate both contributions" }
        ChatNameSurface.remove(view, title, false)
        check(view.visibility == View.GONE)
        tail(view, tail, true)
        check(view.text.toString() == "Fallback $suffix" && view.visibility == View.VISIBLE)
        ChatNameSurface.remove(view, tail)
        native(view, "", View.GONE)
    } finally {
        ChatNameSurface.remove(view, title, false)
        ChatNameSurface.remove(view, tail, false)
    }
    val anonymous = row("微信用户(123)")
    val identity = token()
    try {
        check(ChatNameSurface.attach(anonymous, identity))
        tail(anonymous, identity)
        check(anonymous.text.toString() == "微信用户(123)") { "Anonymous placeholder gained identity suffix" }
    } finally { ChatNameSurface.remove(anonymous, identity) }
}

private fun nativeReplacementAndProperties() {
    val view = row()
    val owner = token()
    try {
        check(ChatNameSurface.attach(view, owner))
        tail(view, owner)
        view.text = "Changed"
        tail(view, owner)
        check(view.text.toString() == "Changed $suffix") { "Native replacement was not adopted or decorations stacked" }
        view.maxLines = 2
        val laterMovement = object : MovementMethod { }
        view.movementMethod = laterMovement
        view.highlightColor = 79
        view.text = "External final"
        ChatNameSurface.remove(view, owner)
        check(view.text.toString() == "External final" && view.maxLines == 2) { "Cleanup clobbered external native text/properties" }
        check(view.movementMethod === laterMovement && view.highlightColor == 79)
    } finally { ChatNameSurface.remove(view, owner) }
}

private class TailStyle

private fun styledSuffix() {
    val view = row()
    val title = token()
    val tail = token()
    val style = TailStyle()
    val decorated = SpannableStringBuilder("(**东)").apply { setSpan(style, 1, 4, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    try {
        check(ChatNameSurface.attach(view, title) && ChatNameSurface.attach(view, tail))
        ChatNameSurface.renderTail(view, tail, decorated, "Fallback", true)
        title(view, title)
        fun assertStyle() {
            val text = view.text as Spanned
            check(text.getSpans(0, text.length, TailStyle::class.java).single() === style) { "Title recomposition dropped/replaced tail styling" }
            check(text.subSequence(text.getSpanStart(style), text.getSpanEnd(style)).toString() == "**东")
        }
        assertStyle()
        ChatNameSurface.remove(view, title)
        check(view.text.toString() == "Native (**东)")
        assertStyle()
    } finally {
        ChatNameSurface.remove(view, title)
        ChatNameSurface.remove(view, tail)
    }
}

private fun injected(field: String, action: () -> Unit) {
    try { action(); error("Fixture did not throw for $field") }
    catch (failure: IllegalStateException) { check(failure.message == field) { "Unexpected exception: $failure" } }
}

private fun failedWritesAndRemoval() {
    for (field in listOf("ellipsize", "text")) for (after in listOf(false, true)) {
        val view = row()
        val tail = token()
        try {
            check(ChatNameSurface.attach(view, tail))
            view.failWrite = field
            view.failAfterWrite = after
            injected(field) { tail(view, tail) }
            ChatNameSurface.remove(view, tail)
            native(view)
        } finally { ChatNameSurface.remove(view, tail) }
    }
    for (after in listOf(false, true)) {
        val view = row()
        val title = token()
        val tail = token()
        try {
            check(ChatNameSurface.attach(view, title) && ChatNameSurface.attach(view, tail))
            title(view, title)
            tail(view, tail)
            view.failWrite = "text"
            view.failAfterWrite = after
            injected("text") { ChatNameSurface.remove(view, title) }
            check(!ChatNameSurface.attach(view, token())) { "Failed cleanup admitted a fresh owner" }
            ChatNameSurface.remove(view, title)
            check(view.text.toString() == "Native $suffix") { "Cleanup retry lost the surviving contribution" }
            ChatNameSurface.remove(view, tail)
            native(view)
        } finally {
            ChatNameSurface.remove(view, title)
            ChatNameSurface.remove(view, tail)
        }
    }
    val view = row()
    val tail = token()
    try {
        check(ChatNameSurface.attach(view, tail))
        tail(view, tail)
        view.failWrite = "maxLines"
        view.failAfterWrite = false
        injected("maxLines") { ChatNameSurface.remove(view, tail) }
        check(!ChatNameSurface.attach(view, token(room = "2@chatroom")))
        ChatNameSurface.remove(view, tail)
        native(view)
        val next = token(room = "2@chatroom")
        check(ChatNameSurface.attach(view, next)) { "Cleanup debt remained after successful retry" }
        ChatNameSurface.remove(view, next)
    } finally { ChatNameSurface.remove(view, tail) }
}

private fun boundedRows() {
    val ownerA = Any()
    val ownerB = Any()
    val rows = (0 until 256).map { row() to token(if (it < 128) ownerA else ownerB) }
    val extra = row() to token()
    try {
        rows.forEach { (view, token) -> check(ChatNameSurface.attach(view, token)) }
        check(!ChatNameSurface.attach(extra.first, extra.second)) { "257th shared row was admitted" }
        ChatNameSurface.remove(rows.first().first, rows.first().second)
        check(ChatNameSurface.attach(extra.first, extra.second)) { "Released row capacity was not returned" }
        tail(rows.last().first, rows.last().second)
        check(rows.last().first.text.toString() == "Native $suffix") { "Capacity rejection displaced another owner" }
    } finally {
        rows.forEach { (view, token) -> ChatNameSurface.remove(view, token) }
        ChatNameSurface.remove(extra.first, extra.second)
    }
}

private fun wrapperCapacity() {
    val titles = MemberTitleRows { _, _ -> }
    val views = (0..128).map { row() }
    try {
        views.take(128).forEach { check(titles.bind(it, "1@chatroom", "wxid_a", Any(), Any()) != null) }
        check(titles.bind(views.last(), "1@chatroom", "wxid_a", Any(), Any()) == null) { "129th title wrapper row was admitted" }
        titles.remove(views.first())
        check(titles.bind(views.last(), "1@chatroom", "wxid_a", Any(), Any()) != null)
    } finally { titles.close() }
}

private fun orphanTail(): WeakReference<TextView> {
    val view = row()
    val tail = token()
    check(ChatNameSurface.attach(view, tail))
    tail(view, tail)
    return WeakReference(view)
}

private fun tailDoesNotRetainView() {
    val weak = orphanTail()
    repeat(20) {
        if (weak.get() == null) return
        System.gc()
        Thread.sleep(20L)
    }
    check(weak.get() == null) { "Shared tail ledger retained its weak TextView key" }
}
