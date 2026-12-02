package com.nice.mm.runtime.host.membertitle

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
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
import java.lang.ref.WeakReference

private val ownerBadge = Badge("Owner", ColorSpec(0x80112233.toInt(), 0x00223344), ColorSpec(0x40112233, 0x8011BB22.toInt()))
private val nativeMovement = object : MovementMethod { }
private val chat = Any()
private val component = Any()

fun main() {
    lifecycle()
    nativeVisibilityGate()
    recycleAndVisibility()
    setterFailures()
    weakLedger()
    paintIntegrity()
    println("PASS production member-title rows and badge: 20 cycles, native gate GONE retention, native visibility, retry, stale click, weak view and Paint restoration")
}

private fun row(name: String, visible: Int = View.VISIBLE) = TextView().apply {
    text = name
    visibility = visible
    movementMethod = nativeMovement
    isClickable = false
    isLongClickable = true
    isFocusable = true
    isFocusableInTouchMode = false
}

private fun restored(view: TextView, name: String, visible: Int = View.VISIBLE) {
    check(view.text.toString() == name && view.visibility == visible) { "native text or visibility not restored" }
    check(view.maxLines == 1 && view.ellipsize == TextUtils.TruncateAt.END && view.isHorizontallyScrollable) {
        "native line/ellipsize/scroll attributes not restored"
    }
    check(view.movementMethod === nativeMovement && view.highlightColor == 17) { "native movement or highlight not restored" }
    check(!view.isClickable && view.isLongClickable && view.isFocusable && !view.isFocusableInTouchMode) {
        "native click/focus attributes not restored"
    }
}

private fun lifecycle() {
    repeat(20) { cycle ->
        Build.VERSION.SDK_INT = if (cycle % 2 == 0) 27 else 36
        val edits = mutableListOf<String>()
        val rows = MemberTitleRows { _, binding -> edits += binding.member }
        val view = row("  Native\n  Name  ")
        val binding = checkNotNull(rows.bind(view, "1@chatroom", "wxid_a", chat, component))
        rows.render(view, binding, ownerBadge, "unused", true)
        check(view.text.toString() == "Owner Native Name")
        check(view.isHorizontallyScrollable == (Build.VERSION.SDK_INT < 29)) { "API 27 scrolling changed" }
        val first = view.writes
        val equivalentBadge = Badge(ownerBadge.title(), ownerBadge.background(), ownerBadge.foreground())
        rows.render(view, binding, equivalentBadge, "unused", true)
        check(view.writes == first) { "identical badge rewrites text" }
        val oldClick = clickSpan(view)
        oldClick.onClick(view)
        check(edits == listOf("wxid_a"))
        rows.close()
        rows.close()
        oldClick.onClick(view)
        check(edits == listOf("wxid_a") && rows.snapshot().isEmpty())
        restored(view, "  Native\n  Name  ")
    }
    Build.VERSION.SDK_INT = 36
}

private fun nativeVisibilityGate() {
    for (close in listOf(false, true)) {
        var nativeAllowed = true
        val rows = MemberTitleRows(nativeAllowed = { nativeAllowed }) { _, _ -> error("unexpected click") }
        val view = row("Native")
        val binding = checkNotNull(rows.bind(view, "1@chatroom", "wxid_a", chat, component))
        rows.render(view, binding, ownerBadge, "", true)
        check(view.visibility == View.VISIBLE &&
            (view.text as Spanned).getSpans(0, view.text.length, MemberTitleBadgeSpan::class.java).size == 1) {
            "title decoration did not become visible"
        }
        nativeAllowed = false
        view.visibility = View.GONE
        if (close) rows.close() else rows.remove(view, binding)
        check(view.visibility == View.GONE && view.text.toString() == "Native") {
            "native gate removal changed the host GONE state"
        }
        check((view.text as? Spanned)?.getSpans(0, view.text.length, MemberTitleBadgeSpan::class.java).isNullOrEmpty()) {
            "title span was not released"
        }
        check(rows.snapshot().isEmpty() && rows.binding(view) == null) { "title binding/token was not released" }
        check(rows.bind(view, "1@chatroom", "wxid_a", chat, component) != null) {
            "released title token blocked rebinding"
        }
        rows.close()
        check(view.visibility == View.GONE) { "close restored host visibility despite native gate" }
    }
}

private fun recycleAndVisibility() {
    val edits = mutableListOf<String>()
    val rows = MemberTitleRows { _, binding -> edits += binding.member }
    val view = row("First")
    val before = checkNotNull(rows.bind(view, "1@chatroom", "wxid_a", chat, component))
    rows.render(view, before, ownerBadge, "", true)
    val oldClick = clickSpan(view)
    view.text = "Second"
    view.maxLines = 2
    val after = checkNotNull(rows.bind(view, "2@chatroom", "wxid_b", chat, component))
    check(view.text.toString() == "Second" && view.maxLines == 2) { "old restoration clobbered native rebind" }
    rows.remove(view, before)
    rows.render(view, before, ownerBadge, "old worker", true)
    check(rows.isCurrent(view, after) && view.text.toString() == "Second")
    rows.render(view, after, ownerBadge, "", true)
    oldClick.onClick(view)
    clickSpan(view).onClick(view)
    check(edits == listOf("wxid_b")) { "stale click reached dispatcher" }
    rows.render(view, after, null, "", false)
    check(view.visibility == View.GONE && view.text.toString() == "Second")
    rows.render(view, after, null, "", true)
    check(view.visibility == View.VISIBLE && view.text.toString() == "Second") { "native reopening without a badge remains hidden" }
    rows.render(view, after, ownerBadge, "", true)
    check(view.text.toString() == "Owner Second")
    rows.render(view, after, null, "", true)
    check(view.text.toString() == "Second" && view.maxLines == 2)
    rows.close()

    val emptyRows = MemberTitleRows { _, _ -> error("unexpected click") }
    val empty = row("", View.GONE)
    val binding = checkNotNull(emptyRows.bind(empty, "1@chatroom", "wxid_a", chat, component))
    emptyRows.render(empty, binding, ownerBadge, "Fallback", true)
    check(empty.visibility == View.VISIBLE && empty.text.toString() == "Owner Fallback")
    emptyRows.render(empty, binding, null, "", true)
    restored(empty, "", View.GONE)
    emptyRows.render(empty, binding, ownerBadge, "Fallback", true)
    emptyRows.render(empty, binding, ownerBadge, "Fallback", false)
    emptyRows.close { false }
    restored(empty, "", View.GONE)
}

private fun setterFailures() {
    for (field in listOf("ellipsize", "text")) for (afterSetter in listOf(false, true)) {
        val rows = MemberTitleRows { _, _ -> error("unexpected click") }
        val view = row("Failure")
        val binding = checkNotNull(rows.bind(view, "1@chatroom", "wxid_a", chat, component))
        view.failWrite = field
        view.failAfterWrite = afterSetter
        injected(field) { rows.render(view, binding, ownerBadge, "", true) }
        rows.close()
        restored(view, "Failure")
    }
    val rows = MemberTitleRows { _, _ -> error("unexpected click") }
    val first = row("First")
    val second = row("Second")
    rows.render(first, checkNotNull(rows.bind(first, "1@chatroom", "wxid_a", chat, component)), ownerBadge, "", true)
    rows.render(second, checkNotNull(rows.bind(second, "1@chatroom", "wxid_b", chat, component)), ownerBadge, "", true)
    first.failWrite = "maxLines"
    injected("maxLines") { rows.close() }
    check(rows.binding(first) != null && rows.binding(second) == null) { "failed row was dropped or blocked sibling cleanup" }
    restored(second, "Second")
    rows.close()
    restored(first, "First")
}

private fun injected(field: String, operation: () -> Unit) {
    try { operation(); error("fixture did not inject failure in $field") }
    catch (failure: IllegalStateException) { check(failure.message == field) { "unexpected failure: $failure" } }
}

private fun weakLedger() {
    val rows = MemberTitleRows { _, _ -> error("unexpected click") }
    val orphan = attachOrphan(rows)
    repeat(20) {
        if (orphan.get() == null) return@repeat
        System.gc()
        Thread.sleep(20L)
    }
    check(orphan.get() == null && rows.snapshot().isEmpty()) { "row value holds the weak view key" }
}

private fun attachOrphan(rows: MemberTitleRows): WeakReference<TextView> {
    val view = row("Collectable")
    val binding = checkNotNull(rows.bind(view, "1@chatroom", "wxid_a", chat, component))
    rows.render(view, binding, ownerBadge, "", true)
    return WeakReference(view)
}

private fun clickSpan(view: TextView): ClickableSpan {
    val text = view.text as Spanned
    return text.getSpans(0, text.length, ClickableSpan::class.java).single()
}

private fun paintIntegrity() {
    val canvas = Canvas()
    val paint = Paint().apply { color = 77; shader = Shader(); isFakeBoldText = false }
    val shader = paint.shader
    val span = MemberTitleBadgeSpan(ownerBadge.background(), ownerBadge.foreground())
    val metrics = Paint.FontMetricsInt()
    check(span.getSize(paint, "AB", 0, 2, metrics) == 34 && metrics.ascent == -11 && metrics.bottom == 6)
    span.draw(canvas, "AB", 0, 2, 2f, 0, 14, 21, paint)
    val background = canvas.rounds.single().shader as LinearGradient
    val foreground = canvas.texts.single().shader as LinearGradient
    check(background.startColor == ownerBadge.background().startColor() && foreground.endColor == ownerBadge.foreground().endColor())
    check(background !== foreground && canvas.texts.single().bold)
    span.draw(canvas, "AB", 0, 2, 2f, 0, 14, 21, paint)
    check(canvas.rounds.last().shader === background && canvas.texts.last().shader === foreground)
    span.draw(canvas, "AB", 0, 2, 3f, 0, 14, 21, paint)
    check(canvas.rounds.last().shader !== background)
    canvas.failText = true
    injected("drawText") { span.draw(canvas, "AB", 0, 2, 2f, 0, 14, 21, paint) }
    check(paint.color == 77 && paint.shader === shader && !paint.isFakeBoldText) { "draw failure left the host Paint dirty" }
}
