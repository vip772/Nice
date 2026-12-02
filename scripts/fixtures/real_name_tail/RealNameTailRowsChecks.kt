package com.nice.mm.runtime.host.realtail

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Spanned
import android.text.TextUtils
import android.text.method.MovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureDefinitions
import com.nice.mm.core.feature.FeatureRegistry
import com.nice.mm.core.feature.FeatureResources
import com.nice.mm.core.feature.GroupRealNameTailSettings as S
import com.nice.mm.core.lifecycle.BudgetCache
import com.nice.mm.core.lifecycle.TaskOwner
import com.nice.mm.core.membertitle.MemberTitleModel.Badge
import com.nice.mm.core.membertitle.MemberTitleModel.ColorSpec
import com.nice.mm.runtime.host.HostDirectory.RealTailContact
import com.nice.mm.runtime.host.membertitle.MemberTitleRows
import java.lang.ref.WeakReference
import java.lang.reflect.Executable
import java.util.concurrent.RejectedExecutionException
import java.util.function.Consumer

private val movement = object : MovementMethod { }
private val badge = Badge("Owner", ColorSpec(-1, -1), ColorSpec(0, 0))
private val chat = Any()
private val component = Any()

fun main() {
    lifecycleAndPrefix()
    configuredProfileAndSpans()
    oversizedDecorationGuard()
    actualWrapperCoexistence()
    recycleAndNativeGate()
    cleanupFailures()
    boundedAndWeakRows()
    runTailSpanChecks()
    println("PASS real RealNameTailRows: genuine FeatureContext/config, 20 cycles, source prefix, gender/region spans, both title orders/removals, stale rebind, native gate, failure retry, 128 rows and weak view/chat/component")
}

/** Real schema, feature definition, registry and generation-bound context. Rows acquire no host resources. */
private fun withRows(settings: Map<String, Any> = emptyMap(), operation: (RealNameTailRows) -> Unit) {
    val errors = mutableListOf<Throwable>()
    val resources = object : FeatureResources {
        override fun tasks(feature: String, errors: Consumer<Throwable>): TaskOwner = error("Rows unexpectedly acquired tasks")
        override fun <K, V> cache(feature: String): BudgetCache<K, V> = error("Rows unexpectedly acquired cache")
        override fun own(feature: String, handle: AutoCloseable): AutoCloseable = error("Rows unexpectedly acquired a host owner")
        override fun observe(method: Executable, feature: String, callback: Consumer<Executable>): AutoCloseable = error("Rows unexpectedly acquired hooks")
    }
    val registry = FeatureRegistry(ConfigSchema(S.ALL_SETTINGS), resources, "com.tencent.mm", Consumer { errors += it })
    var context: FeatureContext? = null
    registry.register(FeatureDefinitions.all().single { it.id() == S.ID }) { context = it }
    registry.apply(mapOf(S.ENABLED.id() to true) + settings, 3180L)
    check(errors.isEmpty() && registry.states()[S.ID] == "ENABLED") { "Real feature activation failed: $errors" }
    val rows = RealNameTailRows(checkNotNull(context))
    try { operation(rows) }
    finally { rows.close { true }; registry.close() }
}

private fun row(name: String = "Native", visible: Int = View.VISIBLE) = TextView().apply {
    text = name
    visibility = visible
    movementMethod = movement
    isClickable = false
    isLongClickable = true
    isFocusable = true
    isFocusableInTouchMode = false
}
private fun bind(rows: RealNameTailRows, view: TextView, member: String = "wxid_a") =
    checkNotNull(rows.bind(view, "1@chatroom", member, chat, component))
private fun restored(view: TextView, name: String = "Native", visible: Int = View.VISIBLE) {
    check(view.text.toString() == name && view.visibility == visible) { "Lost native text/visibility: ${view.text}/${view.visibility}" }
    check(view.maxLines == 1 && view.ellipsize == TextUtils.TruncateAt.END && view.isHorizontallyScrollable)
    check(view.movementMethod === movement && view.highlightColor == 17)
    check(!view.isClickable && view.isLongClickable && view.isFocusable && !view.isFocusableInTouchMode)
}
private fun spans(view: TextView): List<RealNameTailSpan> =
    (view.text as Spanned).getSpans(0, view.text.length, RealNameTailSpan::class.java).toList()

private fun lifecycleAndPrefix() {
    repeat(20) { cycle ->
        Build.VERSION.SDK_INT = if (cycle % 2 == 0) 27 else 36
        withRows { rows ->
            val view = row("  Native\n  Name  ")
            val binding = bind(rows, view)
            check(!rows.needsName(view, binding) && !rows.needsProfile(null))
            check(rows.render(view, binding, "**东", null, true))
            check(view.text.toString() == "Native Name (**东)")
            check(view.isHorizontallyScrollable == (Build.VERSION.SDK_INT < 29))
            check(spans(view).size == 3)
            val styled = binding.styled
            val writes = view.writes
            check(rows.render(view, binding, "**东", null, true))
            check(binding.styled === styled && view.writes == writes) { "Unchanged tail rewrote native text or rebuilt styled spans" }
            check(!rows.render(view, binding, "12345", null, true))
            restored(view, "  Native\n  Name  ")
            rows.close { true }
            rows.close { true }
            check(rows.snapshot().isEmpty())
        }
    }
    Build.VERSION.SDK_INT = 36
    withRows(mapOf(S.GLOBAL_PREFIX_ENABLED.id() to true, S.GLOBAL_PREFIX.id() to "姓氏")) { rows ->
        val view = row()
        val binding = bind(rows, view)
        rows.render(view, binding, "**东", null, true)
        check(view.text.toString() == "Native (姓氏东)") { "Source prefix + final UTF-16 unit behavior changed" }
    }
    withRows(mapOf(S.GLOBAL_PREFIX_ENABLED.id() to true)) { rows ->
        val view = row()
        rows.render(view, bind(rows, view), "**东", null, true)
        check(view.text.toString() == "Native (**东)") { "Enabled empty prefix removed the source masked name" }
    }
}

private fun configuredProfileAndSpans() {
    val settings = mapOf(
        S.SHOW_GENDER.id() to true, S.SHOW_REGION.id() to true,
        S.GENDER_MALE_TEXT.id() to "男生", S.GENDER_FEMALE_TEXT.id() to "女生", S.GENDER_UNKNOWN_TEXT.id() to "未知",
        S.TAIL_COLOR.id() to "#80112233,#00445566", S.BRACKET_COLOR.id() to "#40112233",
        S.GENDER_COLOR.id() to "#FF102030", S.REGION_COLOR.id() to "#FF405060",
        S.TAIL_WEIGHT.id() to 700, S.BRACKET_WEIGHT.id() to 500, S.GENDER_WEIGHT.id() to 600, S.REGION_WEIGHT.id() to 300)
    withRows(settings) { rows ->
        val view = row()
        val binding = bind(rows, view)
        check(rows.showGender && rows.showRegion && rows.needsProfile(null))
        val profile = RealTailContact("Fallback", 1, " 中国\n\t上海 ")
        check(!rows.needsProfile(profile))
        rows.render(view, binding, "**东", profile, true)
        check(view.text.toString() == "Native (**东 男生 中国 上海)")
        val parts = spans(view)
        val text = view.text as Spanned
        val expected = listOf("(", "**东", "男生", "中国 上海", ")")
        val weights = listOf(500, 700, 600, 300, 500)
        val colors = listOf(0x40112233, null, 0xFF102030.toInt(), 0xFF405060.toInt(), 0x40112233)
        check(parts.size == expected.size)
        parts.forEachIndexed { i, span ->
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            check(text.subSequence(start, end).toString() == expected[i]) { "Wrong tail span range" }
            val canvas = Canvas()
            val paint = Paint().apply { typeface = Typeface(400, true); color = 99 }
            span.draw(canvas, text, start, end, 3f, 0, 14, 21, paint)
            val draw = canvas.texts.single()
            check(draw.typeface?.weight == weights[i] && draw.typeface.isItalic && !draw.bold)
            if (colors[i] != null) check(draw.color == colors[i] && draw.shader == null)
            else check((draw.shader as LinearGradient).startColor == 0x80112233.toInt() && (draw.shader as LinearGradient).endColor == 0x00445566)
        }
        rows.render(view, binding, "**东", RealTailContact("Fallback", 2, ""), true)
        check(view.text.toString() == "Native (**东 女生)")
        rows.render(view, binding, "**东", RealTailContact("Fallback", 0, ""), true)
        check(view.text.toString() == "Native (**东 未知)")
    }
    withRows(mapOf(S.SHOW_GENDER.id() to true)) { rows ->
        check(rows.needsProfile(null) && rows.needsProfile(RealTailContact("", 0, "")))
        check(!rows.needsProfile(RealTailContact("", 1, "")))
    }
    withRows(mapOf(S.SHOW_REGION.id() to true)) { rows ->
        check(rows.needsProfile(null) && !rows.needsProfile(RealTailContact("", 0, "北京")))
    }
}

private fun oversizedDecorationGuard() {
    withRows(mapOf(S.SHOW_REGION.id() to true)) { rows ->
        val view = row()
        val binding = bind(rows, view)
        val oversizedRegion = "R".repeat(1022)
        try {
            rows.render(view, binding, "**东", RealTailContact("Fallback", 1, oversizedRegion), true)
            error("Oversized complete decoration accepted")
        } catch (failure: RejectedExecutionException) {
            check(binding.styledKey == null && binding.styled == null) { "Oversized decoration pinned styled state" }
        }
        check(rows.render(view, binding, "", RealTailContact("Fallback", 1, oversizedRegion), true).not())
        check(binding.styledKey.isNullOrEmpty() && binding.styled == null) { "Empty tail retained region styling" }
        check(rows.render(view, binding, "**东", RealTailContact("Fallback", 1, "上海"), true))
        check(view.text.toString() == "Native (**东 上海)" && binding.styled != null) { "Normal region/name did not recover after empty tail" }
    }
}


    private fun actualWrapperCoexistence() {
    for (titleFirst in listOf(false, true)) for (removeTitleFirst in listOf(false, true)) {
        withRows { tails ->
            val edits = mutableListOf<String>()
            val titles = MemberTitleRows { _, binding -> edits += binding.member }
            val view = row()
            fun titleBind() = checkNotNull(titles.bind(view, "1@chatroom", "wxid_a", chat, component))
            val tailBinding: RealNameTailRows.Binding
            val titleBinding: MemberTitleRows.Binding
            if (titleFirst) {
                titleBinding = titleBind(); titles.render(view, titleBinding, badge, "", true)
                tailBinding = bind(tails, view); tails.render(view, tailBinding, "**东", null, true)
            } else {
                tailBinding = bind(tails, view); tails.render(view, tailBinding, "**东", null, true)
                titleBinding = titleBind(); titles.render(view, titleBinding, badge, "", true)
            }
            try {
                check(view.text.toString() == "Owner Native (**东)")
                val retainedSpans = spans(view)
                val oldClick = (view.text as Spanned).getSpans(0, view.text.length, ClickableSpan::class.java).single()
                oldClick.onClick(view)
                check(edits == listOf("wxid_a"))
                if (removeTitleFirst) {
                    titles.close()
                    check(view.text.toString() == "Native (**东)" && spans(view) == retainedSpans)
                    oldClick.onClick(view)
                    check(edits.size == 1)
                    tails.close { true }
                } else {
                    tails.close { true }
                    check(view.text.toString() == "Owner Native" && spans(view).isEmpty())
                    oldClick.onClick(view)
                    check(edits.size == 2) { "Closing tails disabled the live title click" }
                    titles.close()
                }
                restored(view)
            } finally { titles.close() }
        }
    }
}

private fun recycleAndNativeGate() {
    withRows { rows ->
        val view = row("First")
        val before = bind(rows, view)
        rows.render(view, before, "**东", null, true)
        view.text = "Second"
        val after = bind(rows, view, "wxid_b")
        check(!rows.isCurrent(view, before) && rows.isCurrent(view, after))
        check(!rows.render(view, before, "stale", RealTailContact("Old", 1, "旧地区"), true))
        check(view.text.toString() == "Second")
        rows.render(view, after, "**西", null, true)
        check(view.text.toString() == "Second (**西)")
        check(rows.render(view, after, "**西", null, false))
        check(view.text.toString() == "Second" && view.visibility == View.GONE)
        rows.render(view, after, "**西", null, true)
        check(view.text.toString() == "Second (**西)" && view.visibility == View.VISIBLE)
        rows.close { false }
        restored(view, "Second", View.GONE)
    }
    withRows { rows ->
        val view = row("", View.GONE)
        val binding = bind(rows, view)
        check(rows.needsName(view, binding))
        rows.render(view, binding, "**东", RealTailContact(" Fallback\n\tName ", 0, ""), true)
        check(view.text.toString() == "Fallback Name (**东)" && view.visibility == View.VISIBLE)
        rows.close { true }
        restored(view, "", View.GONE)
    }
    for (name in listOf("微信用户(匿名)", "微信用户（匿名）")) withRows { rows ->
        val view = row(name)
        check(!rows.render(view, bind(rows, view), "**东", null, true))
        restored(view, name)
    }
    withRows { rows ->
        val view = row("", View.GONE)
        rows.render(view, bind(rows, view), "**东", RealTailContact("微信用户(匿名)", 0, ""), true)
        check(!view.text.toString().contains("微信用户")) { "Anonymous fallback escaped source suppression" }
    }
}

private fun cleanupFailures() {
    for (field in listOf("maxLines", "ellipsize", "text")) for (after in listOf(false, true)) withRows { rows ->
        val view = row()
        val binding = bind(rows, view)
        view.failWrite = field
        view.failAfterWrite = after
        injected(field) { rows.render(view, binding, "**东", null, true) }
        rows.close { true }
        restored(view)
    }
    for (after in listOf(false, true)) withRows { rows ->
        val first = row("First")
        val second = row("Second")
        rows.render(first, bind(rows, first), "**东", null, true)
        rows.render(second, bind(rows, second, "wxid_b"), "**西", null, true)
        first.failWrite = "maxLines"
        first.failAfterWrite = after
        injected("maxLines") { rows.close { true } }
        check(rows.snapshot().map { it.first } == listOf(first)) { "Failed restoration dropped its debt or blocked sibling cleanup" }
        restored(second, "Second")
        rows.close { true }
        restored(first, "First")
    }
}

private fun boundedAndWeakRows() {
    withRows { rows ->
        val held = (0 until 128).map { row("Native$it") }
        held.forEachIndexed { i, view -> rows.render(view, bind(rows, view, "wxid_$i"), "**东", null, true) }
        check(rows.snapshot().size == 128)
        check(rows.bind(row("Over limit"), "1@chatroom", "wxid_over", chat, component) == null)
        rows.remove(held[0])
        val admitted = row("Recovered slot")
        check(rows.bind(admitted, "1@chatroom", "wxid_recovered", chat, component) != null)
        rows.close { true }
        held.forEachIndexed { i, view -> restored(view, "Native$i") }
    }
    withRows { rows ->
        val (weakView, binding, weakChat, weakComponent) = orphan(rows)
        repeat(30) {
            if (weakView.get() != null || weakChat.get() != null || weakComponent.get() != null) {
                System.gc()
                Thread.sleep(15L)
            }
        }
        check(weakView.get() == null && rows.snapshot().isEmpty()) { "Tail row binding retains its weak TextView key" }
        check(weakChat.get() == null && weakComponent.get() == null && binding.chat.get() == null && binding.component.get() == null) { "Tail binding retains chat/component" }
    }
}
private data class Orphan(val view: WeakReference<TextView>, val binding: RealNameTailRows.Binding,
                          val chat: WeakReference<Any>, val component: WeakReference<Any>)
private fun orphan(rows: RealNameTailRows): Orphan {
    val view = row()
    val temporaryChat = Any()
    val temporaryComponent = Any()
    val binding = checkNotNull(rows.bind(view, "1@chatroom", "wxid_a", temporaryChat, temporaryComponent))
    rows.render(view, binding, "**东", null, true)
    return Orphan(WeakReference(view), binding, WeakReference(temporaryChat), WeakReference(temporaryComponent))
}
private fun injected(expected: String, operation: () -> Unit) {
    try { operation(); error("Expected Android failure: $expected") }
    catch (failure: IllegalStateException) { check(failure.message == expected) { "Unexpected failure: $failure" } }
}
