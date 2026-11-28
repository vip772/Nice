package com.nice.mm.fixture

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.GraphicsLayerScope
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.FeatureCatalog
import com.nice.mm.core.feature.MemberTitleSettings as S
import com.nice.mm.core.membertitle.MemberTitleModel
import java.lang.reflect.InvocationTargetException

private class ContentSize(width: Int, height: Int) : Placeable() {
    init { measuredSize = IntSize(width, height) }
    override fun get(alignmentLine: AlignmentLine): Int = AlignmentLine.Unspecified
    override fun placeAt(position: IntOffset, zIndex: Float, layerBlock: (GraphicsLayerScope.() -> Unit)?) = Unit
}

private val viewportScope = object : MeasureScope {
    override val density = 1f
    override val fontScale = 1f
    override val layoutDirection = LayoutDirection.Ltr
}

private val scrollNodeType = Class.forName("androidx.compose.foundation.ScrollNode")
private val scrollConstructor = scrollNodeType.getConstructor(ScrollState::class.java, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
private val scrollMeasure = scrollNodeType.methods.single { it.name.startsWith("measure-") && it.parameterCount == 3 }

private fun actualScroll(state: ScrollState, constraints: Constraints, measureContent: (Constraints) -> Placeable) {
    val node = scrollConstructor.newInstance(state, false, true)
    val measurable = object : Measurable {
        override val parentData: Any? = null
        override fun measure(constraints: Constraints): Placeable = measureContent(constraints)
        override fun minIntrinsicWidth(height: Int) = error("unexpected intrinsic measurement")
        override fun maxIntrinsicWidth(height: Int) = error("unexpected intrinsic measurement")
        override fun minIntrinsicHeight(width: Int) = error("unexpected intrinsic measurement")
        override fun maxIntrinsicHeight(width: Int) = error("unexpected intrinsic measurement")
    }
    // A Kotlin inline Constraints value is one packed Long in this JVM signature.
    val packed = Constraints::class.java.getDeclaredMethod("unbox-impl").invoke(constraints)
    try {
        scrollMeasure.invoke(node, viewportScope, measurable, packed)
    } catch (failure: InvocationTargetException) {
        throw failure.targetException
    }
}

private fun measureRoute(entry: String, innerScroll: Boolean) {
    val viewport = 480
    val contentHeight = 1_120 // Synthetic content length for all eight editor cards.
    val outerState = ScrollState(0)
    var measured = 0
    actualScroll(outerState, Constraints(maxWidth = 360, maxHeight = viewport)) { constraints ->
        check(constraints.maxHeight == Constraints.Infinity) { "$entry: Foundation must pass an unbounded height to Page content" }
        check(constraints.maxWidth == 360)
        if (innerScroll) {
            // fillMaxWidth and padding leave maxHeight unbounded. The pre-fix inner node
            // performs its own real Foundation constraint check before the child runs.
            actualScroll(ScrollState(0), constraints) { error("unbounded inner scroll measured its child") }
            error("Foundation accepted the nested unbounded vertical scroll")
        }
        measured++
        ContentSize(360, contentHeight)
    }
    check(measured == 1 && outerState.maxValue == contentHeight - viewport && outerState.viewportSize == viewport)
}

private fun measureDialog() {
    val dialog = ScrollState(0)
    // AlertDialog has an independent, bounded viewport in the source route contract.
    actualScroll(dialog, Constraints(maxWidth = 280, maxHeight = 300)) { constraints ->
        check(constraints.maxHeight == Constraints.Infinity)
        ContentSize(280, 500)
    }
    check(dialog.maxValue == 200 && dialog.viewportSize == 300)
}

private class SettingsModel {
    val schema = ConfigSchema.standard()
    val settings = schema.defaults().toMutableMap()
    val singleWrites = mutableListOf<Pair<SettingKey<*>, Any>>()
    val batches = mutableListOf<Map<SettingKey<*>, Any>>()
    var busy = false
    fun <T : Any> value(key: SettingKey<T>): T = key.type().cast(settings[key.id()]) ?: key.defaultValue()
    fun <T : Any> update(key: SettingKey<T>, value: T) {
        check(key.accepts(value))
        singleWrites += key to value
        settings[key.id()] = value
    }
    fun updateAll(values: Map<SettingKey<*>, Any>) {
        check(values.all { (key, value) -> key.accepts(value) })
        batches += values
        values.forEach { (key, value) -> settings[key.id()] = value }
    }
}

private data class DraftPage(
    val editOwner: (String) -> Unit,
    val editAdmin: (String) -> Unit,
    val editMember: (String) -> Unit,
    val canSave: () -> Boolean,
    val save: () -> Unit,
    val toggle: (Boolean) -> Unit,
    val showMember: (Boolean) -> Unit,
    val confirmColor: (List<String>) -> Unit,
    val cancelColor: () -> Unit,
)

/* SOURCE_DIRTY_FUNCTION */

private fun enterPage(model: SettingsModel): DraftPage {
    // The driver copies the function's actual remember keys into fresh local draft
    // initialization for a newly entered page and copies the callbacks verbatim.
    /* SOURCE_DRAFTS */
    var open = false
    val collapseDuplicate = true
    val onSave: (String) -> Unit = { /* SOURCE_COLOR_EDIT */ }
    return DraftPage(
        editOwner = { /* SOURCE_OWNER_EDIT */ },
        editAdmin = { /* SOURCE_ADMIN_EDIT */ },
        editMember = { /* SOURCE_MEMBER_EDIT */ },
        canSave = { /* SOURCE_DIRTY */ },
        save = { /* SOURCE_SAVE */ },
        toggle = { /* SOURCE_ENABLED */ },
        showMember = { /* SOURCE_SHOW_MEMBER */ },
        confirmColor = { stops ->
            val selected = 0
            val hex = stops[selected]
            open = true
            /* SOURCE_DIALOG_CONFIRM */
            check(!open)
        },
        cancelColor = {
            open = true
            /* SOURCE_DIALOG_CANCEL */
            check(!open)
        },
    )
}

private fun settingsProtocol() {
    val model = SettingsModel()
    check(FeatureCatalog.search("群员头衔").single { it.route() == S.ROUTE }.title() == S.TITLE)
    check(FeatureCatalog.enabled(model.schema, model.settings).none { it.route() == S.ROUTE })
    val page = enterPage(model)
    check(!page.canSave())
    page.toggle(true)
    page.showMember(false)
    check(model.singleWrites == listOf(S.ENABLED to true, S.SHOW_MEMBER to false))
    check(FeatureCatalog.enabled(model.schema, model.settings).count { it.route() == S.ROUTE } == 1)
    check(!model.value(S.SHOW_MEMBER) && !page.canSave())

    page.cancelColor()
    check(!page.canSave() && model.batches.isEmpty())
    page.editOwner("  新群主  ")
    page.editAdmin("   ")
    page.editMember("新成员")
    page.confirmColor(listOf("#80112233", "#80112233"))
    check(page.canSave() && model.batches.isEmpty())
    check(model.value(S.OWNER_TITLE) == S.OWNER_TITLE.defaultValue())
    check(model.value(S.CUSTOM_TEXT_COLOR) == S.CUSTOM_TEXT_COLOR.defaultValue())
    check(!enterPage(model).canSave()) // Simulate leaving the composition and entering again without saving.
    model.busy = true
    check(!page.canSave())
    model.busy = false
    page.save()
    val saved = model.batches.single()
    check(saved.keys == S.ALL_SETTINGS.filterNot { it in setOf(S.ENABLED, S.SHOW_MEMBER, S.CUSTOM_ENTRIES) }.toSet())
    check(model.value(S.OWNER_TITLE) == "新群主" && model.value(S.ADMIN_TITLE) == S.ADMIN_TITLE.defaultValue())
    check(model.value(S.MEMBER_TITLE) == "新成员" && model.value(S.CUSTOM_TEXT_COLOR) == "#80112233")
    val reopened = enterPage(model)
    check(!reopened.canSave())
    reopened.confirmColor(listOf("#80112233", "#22112233"))
    check(reopened.canSave())
    reopened.save()
    check(model.value(S.CUSTOM_TEXT_COLOR) == "#80112233,#22112233")
    reopened.toggle(false)
    check(FeatureCatalog.enabled(model.schema, model.settings).none { it.route() == S.ROUTE })
    check(/* SOURCE_EDITOR_COUNT */ == 8)
}

fun main(args: Array<String>) {
    val innerScroll = args.first().toBooleanStrict()
    val failures = mutableListOf<IllegalStateException>()
    for (entry in args.drop(1)) {
        try {
            measureRoute(entry, innerScroll)
            println("PASS $entry route uses one real Foundation scroll with a reachable long-page tail")
        } catch (failure: IllegalStateException) {
            // Only the real AndroidX error is a valid old-source reproduction.
            if (!failure.message.orEmpty().contains("infinity maximum height constraints", ignoreCase = true)
                || failure.stackTrace.none { it.className == "androidx.compose.foundation.CheckScrollableContainerConstraintsKt" }) throw failure
            println("REPRODUCED $entry route: ${failure.javaClass.simpleName}: ${failure.message}")
            failures += failure
        }
    }
    if (failures.isNotEmpty()) {
        check(failures.size == args.size - 1)
        throw failures.first()
    }
    measureDialog()
    settingsProtocol()
    println("PASS separate color-dialog viewport and production save/cancel/re-entry/toggle callbacks")
}
