@file:Suppress("DEPRECATION")

package com.nice.mm.runtime.host.floating

import android.animation.StateListAnimator
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.nice.mm.runtime.host.WindowStatusBarHandoff
import com.nice.mm.runtime.host.WindowLayoutHandoff
import com.nice.mm.runtime.host.monet.MonetSurfaceHandoff
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Per-generation, bounded restoration of actual property changes. Padding edges and
 * layout parameters are independent properties: retiring a header cannot overwrite
 * a footer's bottom padding. The shared entries contain no strong target reference.
 * Stable frames perform no snapshot work unless the caller actually changes a view.
 */
internal class FloatingMutationLedger @JvmOverloads constructor(
    private val context: FeatureContext,
    private val maxViews: Int = 512,
    onCleanupComplete: (() -> Unit)? = null,
) : DeferredCleanup {
    private var completion = onCleanupComplete
    private val token = Any()
    private val captures = WeakHashMap<Any, Capture>()
    private val backgrounds = WeakHashMap<View, Boolean>()
    private val bars = WeakHashMap<Activity, Boolean>()
    private val navigationBackgrounds = WeakHashMap<Activity, Boolean>()
    private val layoutFlags = WeakHashMap<View, Boolean>()
    private val statusWindows = WeakHashMap<Window, Boolean>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closing = false
    @Volatile private var complete = false
    private var scheduled = false
    private var closeFailure: Throwable? = null
    // Resolve once on the installer worker. AOSP Window exposes this hidden virtual
    // getter; invoking it preserves an already edge-to-edge window on restoration.
    private val decorFits = if (Build.VERSION.SDK_INT >= 30) {
        Window::class.java.getDeclaredMethod("decorFitsSystemWindows").apply { isAccessible = true }
    } else null

    private class Capture(target: Any) {
        val target = WeakReference(target)
        val before = Snapshot()
        val after = Snapshot()
        val changed = BooleanArray(COUNT)
        var depth = 0
    }
    private class Snapshot {
        val numbers = LongArray(COUNT) { ABSENT }
        val references = arrayOfNulls<Any>(REF_COUNT)
        fun value(index: Int): Any? = if (index < REF_COUNT) references[index] else numbers[index]
    }
    private class Layer(val owner: Any, var value: Any?)
    private class Property(var base: Any?) {
        val layers = ArrayList<Layer>(2)
    }
    private class SharedState {
        val fields = arrayOfNulls<Property>(COUNT)
    }

    fun mutate(view: View, action: () -> Unit) = change(view, action)
    fun background(view: View, action: () -> Unit) {
        requireMain()
        check(!closing && context.isActive) { "Floating generation closed" }
        if (!backgrounds.containsKey(view)) {
            check(backgrounds.size < maxViews) { "Floating background capacity exceeded" }
            backgrounds[view] = true
            MonetSurfaceHandoff.claimBackground(view, token)
        }
        val before = MonetSurfaceHandoff.logicalBackground(view)
        change(view, action)
        // An equal write is still a claim when another floating owner already supplied it.
        val after = MonetSurfaceHandoff.logicalBackground(view)
        if (before === after) claim(view, 0, before, after)
    }

    /** Update the saved logical fill without writing through an active immersive marker. */
    fun setBackground(view: View, value: Drawable?) = background(view) {
        if (MonetSurfaceHandoff.logicalBackground(view) !== value) write(view, 0, value)
    }
    /** A proved in-place native write supersedes our background layer even if identity is unchanged. */
    fun rebaseNativeBackground(view: View, applied: Drawable) {
        requireMain()
        val capture = captures[view] ?: return
        val state = state(view, false) ?: return
        val property = state.fields[0] ?: return
        val top = property.layers.lastOrNull() ?: return
        if (top.owner !== token || top.value !== applied || MonetSurfaceHandoff.logicalBackground(view) !== applied) return
        // The latest native value wins over every older floating background layer.
        // A subsequent claim captures this exact object as its new restoration baseline.
        state.fields[0] = null
        capture.changed[0] = false
    }

    fun window(window: Window, action: () -> Unit) {
        requireMain()
        check(!closing && context.isActive) { "Floating generation closed" }
        holdBars(window)
        change(window, action)
    }

    fun transparentStatusBar(window: Window) {
        requireMain()
        check(!closing && context.isActive) { "Floating generation closed" }
        holdBars(window)
        if (!statusWindows.containsKey(window)) {
            check(statusWindows.size < MAX_WINDOWS) { "Floating status window capacity exceeded" }
            statusWindows[window] = true
        }
        WindowStatusBarHandoff.claim(window, token)
    }

    /** Hand only the native navigation fill back before a footer captures its color field. */
    fun navigationBackground(owner: Activity) {
        requireMain()
        check(!closing && context.isActive) { "Floating generation closed" }
        // A failed callback can partially restore colors. Retain cleanup debt, but forbid
        // another capture in this generation; close/reinstall is the safe retry boundary.
        check(navigationBackgrounds[owner] != false) { "Floating navigation handoff previously failed" }
        if (!navigationBackgrounds.containsKey(owner)) {
            check(navigationBackgrounds.size < MAX_WINDOWS) { "Floating navigation capacity exceeded" }
            navigationBackgrounds[owner] = false
            MonetSurfaceHandoff.claimNavigationBackground(owner, token)
            navigationBackgrounds[owner] = true
        }
    }

    private fun holdBars(window: Window) {
        activity(window.context)?.let { owner ->
            if (!bars.containsKey(owner)) {
                check(bars.size < MAX_WINDOWS) { "Floating window capacity exceeded" }
                bars[owner] = true
                MonetSurfaceHandoff.claimBars(owner, token)
            }
        }
    }

    private fun activity(source: Context): Activity? {
        var current = source
        repeat(16) {
            if (current is Activity) return current
            val next = (current as? ContextWrapper)?.baseContext ?: return null
            if (next === current) return null
            current = next
        }
        return null
    }

    /** Both floating features must hold this claim even when the value is already false. */
    fun edgeToEdge(window: Window) {
        requireMain()
        check(!closing && context.isActive) { "Floating generation closed" }
        if (Build.VERSION.SDK_INT >= 30) {
            val getter = checkNotNull(decorFits)
            val current = getter.invoke(window) as Boolean
            claim(window, DECOR_FITS, if (current) 1L else 0L, 0L)
            if (current) window.setDecorFitsSystemWindows(false)
        }
        val decor = window.decorView
        if (!layoutFlags.containsKey(decor)) {
            check(layoutFlags.size < MAX_WINDOWS) { "Floating layout window capacity exceeded" }
            // Retain the target before the setter: a failed/partial claim is still cleanup debt.
            layoutFlags[decor] = true
        }
        WindowLayoutHandoff.claim(decor, token, LAYOUT_FLAGS)
    }

    private fun change(target: Any, action: () -> Unit) {
        requireMain()
        check(!closing && context.isActive) { "Floating generation closed" }
        val capture = capture(target)
        if (capture.depth++ != 0) {
            try { action() } finally { capture.depth-- }
            return
        }
        read(target, capture.before)
        try { action() } finally {
            read(target, capture.after)
            for (index in 0 until COUNT) {
                if (!same(capture.before, capture.after, index)) {
                    claim(target, index, capture.before.value(index), capture.after.value(index))
                }
            }
            java.util.Arrays.fill(capture.before.references, null)
            java.util.Arrays.fill(capture.after.references, null)
            capture.depth--
        }
    }

    private fun capture(target: Any): Capture {
        captures[target]?.let { return it }
        check(captures.size < maxViews) { "Floating restoration capacity exceeded" }
        return Capture(target).also { captures[target] = it }
    }

    private fun claim(target: Any, index: Int, before: Any?, after: Any?) {
        val capture = capture(target)
        val state = state(target, true)!!
        var property = state.fields[index]
        if (property == null) {
            property = Property(before)
            state.fields[index] = property
        } else {
            val last = if (property.layers.isEmpty()) property.base else property.layers.last().value
            if (!equal(index, last, before)) {
                // A native or unrelated owner wrote later. Never resurrect older writes.
                property.base = before
                property.layers.clear()
            }
        }
        val existing = property.layers.indexOfFirst { it.owner === token }
        if (existing >= 0) property.layers.removeAt(existing)
        property.layers.add(Layer(token, after))
        capture.changed[index] = true
    }

    /** Retire one replaced native card while keeping any failed restore owned for retry. */
    fun release(view: View) {
        requireMain()
        check(!closing && context.isActive) { "Floating generation closed" }
        captures[view]?.let { capture ->
            restore(view, capture)
            captures.remove(view)
        }
        if (backgrounds.containsKey(view)) {
            MonetSurfaceHandoff.releaseBackground(view, token)
            backgrounds.remove(view)
        }
    }

    override fun cleanupComplete(): Boolean = complete

    override fun close() {
        closing = true
        if (complete) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanBatch()
        } else synchronized(this) {
            if (!scheduled) {
                check(main.post(cleanup)) { "Floating cleanup queue rejected" }
                scheduled = true
            }
        }
    }

    private val cleanup = Runnable {
        synchronized(this) { scheduled = false }
        try { cleanBatch() } catch (failure: Throwable) {
            // A cleanup failure must retain its reservation, never crash the host looper.
            closeFailure = failure
        }
    }

    private fun cleanBatch() {
        requireMain()
        closeFailure = null
        var remaining = CLEAN_BATCH
        val entries = captures.entries.take(remaining)
        for ((target, capture) in entries) {
            try {
                restore(target, capture)
                captures.remove(target)
            } catch (failure: Throwable) {
                if (closeFailure == null) closeFailure = failure else closeFailure!!.addSuppressed(failure)
            }
            remaining--
        }
        if (captures.isEmpty() && remaining > 0) {
            val statusIterator = statusWindows.keys.iterator()
            while (statusIterator.hasNext() && remaining > 0) {
                val window = statusIterator.next()
                try {
                    WindowStatusBarHandoff.release(window, token)
                    statusIterator.remove()
                } catch (failure: Throwable) {
                    if (closeFailure == null) closeFailure = failure else closeFailure!!.addSuppressed(failure)
                }
                remaining--
            }
            val layoutIterator = layoutFlags.keys.iterator()
            while (layoutIterator.hasNext() && remaining > 0) {
                val decor = layoutIterator.next()
                try {
                    WindowLayoutHandoff.release(decor, token)
                    layoutIterator.remove()
                } catch (failure: Throwable) {
                    if (closeFailure == null) closeFailure = failure else closeFailure!!.addSuppressed(failure)
                }
                remaining--
            }
            val backgroundIterator = backgrounds.keys.iterator()
            while (backgroundIterator.hasNext() && remaining > 0) {
                val view = backgroundIterator.next()
                try {
                    MonetSurfaceHandoff.releaseBackground(view, token)
                    backgroundIterator.remove()
                } catch (failure: Throwable) {
                    if (closeFailure == null) closeFailure = failure else closeFailure!!.addSuppressed(failure)
                }
                remaining--
            }
            if (remaining > 0 && statusWindows.isEmpty() && layoutFlags.isEmpty()) {
                val navigationIterator = navigationBackgrounds.keys.iterator()
                while (navigationIterator.hasNext() && remaining > 0) {
                    val owner = navigationIterator.next()
                    try {
                        MonetSurfaceHandoff.releaseNavigationBackground(owner, token)
                        navigationIterator.remove()
                    } catch (failure: Throwable) {
                        if (closeFailure == null) closeFailure = failure else closeFailure!!.addSuppressed(failure)
                    }
                    remaining--
                }
                val barIterator = bars.keys.iterator()
                while (barIterator.hasNext() && remaining > 0) {
                    val owner = barIterator.next()
                    try {
                        MonetSurfaceHandoff.releaseBars(owner, token)
                        barIterator.remove()
                    } catch (failure: Throwable) {
                        if (closeFailure == null) closeFailure = failure else closeFailure!!.addSuppressed(failure)
                    }
                    remaining--
                }
            }
        }
        complete = captures.isEmpty() && statusWindows.isEmpty() && layoutFlags.isEmpty() && backgrounds.isEmpty() && bars.isEmpty() && navigationBackgrounds.isEmpty()
        // Successful work continues in later UI turns. A failed item remains charged for an
        // explicit retry, while later items from this bounded sweep were still attempted.
        if (closeFailure == null && !complete) synchronized(this) {
            if (!scheduled) {
                check(main.post(cleanup)) { "Floating cleanup queue rejected" }
                scheduled = true
            }
        }
        closeFailure?.let { throw IllegalStateException("Floating restoration failed", it) }
        if (complete) {
            // The last bounded UI batch is the release event, including batches posted
            // after the owning Footer's close returned. Clear first for reentrant close.
            val callback = completion
            completion = null
            callback?.invoke()
        }
    }

    private fun restore(target: Any, capture: Capture) {
        val state = state(target, false) ?: return
        read(target, capture.before)
        for (index in 0 until COUNT) {
            if (!capture.changed[index]) continue
            val property = state.fields[index] ?: continue
            val layerIndex = property.layers.indexOfFirst { it.owner === token }
            if (layerIndex < 0) continue
            val wasTop = layerIndex == property.layers.lastIndex
            val removed = property.layers[layerIndex]
            val next = if (layerIndex > 0) property.layers[layerIndex - 1].value else property.base
            if (wasTop && equal(index, capture.before.value(index), removed.value)) {
                try {
                    write(target, index, next)
                } catch (failure: Throwable) {
                    // A setter can write before throwing. Retain this cleanup owner,
                    // attributing its partial result to us so retry preserves lower layers.
                    try {
                        read(target, capture.after)
                        removed.value = capture.after.value(index)
                    } catch (readFailure: Throwable) {
                        failure.addSuppressed(readFailure)
                    } finally {
                        java.util.Arrays.fill(capture.after.references, null)
                    }
                    throw failure
                }
            } else if (wasTop) {
                val immersiveOwnsBackground = target is View && index == 0 &&
                    MonetSurfaceHandoff.rebaseBackgroundRestore(
                        target, removed.value as? Drawable, next as? Drawable,
                    )
                if (immersiveOwnsBackground) {
                    // Immersive still displays its own marker; only rebase the saved original.
                    // Do not write through it or discard other live floating layers.
                } else {
                    // Native or unrelated later writes win; invalidate older layers.
                    property.base = capture.before.value(index)
                    property.layers.clear()
                    state.fields[index] = null
                    continue
                }
            }
            property.layers.removeAt(layerIndex)
            if (property.layers.isEmpty()) state.fields[index] = null
        }
        java.util.Arrays.fill(capture.before.references, null)
        if (state.fields.all { it == null }) {
            if (target is View) target.setTag(STATE_TAG, null) else windows.remove(target)
        }
    }

    private fun read(target: Any, out: Snapshot) {
        java.util.Arrays.fill(out.numbers, ABSENT)
        java.util.Arrays.fill(out.references, null)
        if (target is Window) {
            out.numbers[W_STATUS] = target.statusBarColor.toLong()
            out.numbers[W_NAV] = target.navigationBarColor.toLong()
            if (Build.VERSION.SDK_INT >= 28) out.numbers[W_DIVIDER] = target.navigationBarDividerColor.toLong()
            if (Build.VERSION.SDK_INT >= 29) {
                out.numbers[W_STATUS_CONTRAST] = if (target.isStatusBarContrastEnforced) 1 else 0
                out.numbers[W_NAV_CONTRAST] = if (target.isNavigationBarContrastEnforced) 1 else 0
            }
            if (Build.VERSION.SDK_INT >= 30) out.numbers[DECOR_FITS] = if (decorFits!!.invoke(target) as Boolean) 1 else 0
            return
        }
        val view = target as View
        out.references[0] = MonetSurfaceHandoff.logicalBackground(view)
        out.references[1] = view.foreground
        out.references[2] = view.outlineProvider
        out.references[3] = view.stateListAnimator
        val n = out.numbers
        n[4] = if (view.clipToOutline) 1 else 0
        n[5] = view.elevation.toRawBits().toLong()
        n[6] = view.translationX.toRawBits().toLong()
        n[7] = view.translationY.toRawBits().toLong()
        n[8] = view.translationZ.toRawBits().toLong()
        n[9] = view.alpha.toRawBits().toLong()
        n[10] = view.visibility.toLong()
        n[11] = view.paddingLeft.toLong(); n[12] = view.paddingTop.toLong()
        n[13] = view.paddingRight.toLong(); n[14] = view.paddingBottom.toLong()
        n[15] = if (view.fitsSystemWindows) 1 else 0
        if (view is ViewGroup) {
            n[16] = if (view.clipChildren) 1 else 0
            n[17] = if (view.clipToPadding) 1 else 0
        }
        val lp = view.layoutParams
        if (lp != null) {
            n[18] = lp.width.toLong(); n[19] = lp.height.toLong()
            if (lp is ViewGroup.MarginLayoutParams) {
                n[20] = lp.leftMargin.toLong(); n[21] = lp.topMargin.toLong()
                n[22] = lp.rightMargin.toLong(); n[23] = lp.bottomMargin.toLong()
            }
            when (lp) {
                is FrameLayout.LayoutParams -> n[24] = lp.gravity.toLong()
                is LinearLayout.LayoutParams -> { n[24] = lp.gravity.toLong(); n[25] = lp.weight.toRawBits().toLong() }
                is RelativeLayout.LayoutParams -> {
                    val rules = lp.rules
                    for (i in rules.indices) if (RULE_START + i < COUNT) n[RULE_START + i] = rules[i].toLong()
                }
            }
        }
    }

    private fun write(target: Any, index: Int, value: Any?) {
        if (value == ABSENT) return
        if (target is Window) {
            val number = value as Long
            when (index) {
                W_STATUS -> target.statusBarColor = number.toInt()
                W_NAV -> target.navigationBarColor = number.toInt()
                W_DIVIDER -> if (Build.VERSION.SDK_INT >= 28) target.navigationBarDividerColor = number.toInt()
                W_STATUS_CONTRAST -> if (Build.VERSION.SDK_INT >= 29) target.isStatusBarContrastEnforced = number != 0L
                W_NAV_CONTRAST -> if (Build.VERSION.SDK_INT >= 29) target.isNavigationBarContrastEnforced = number != 0L
                DECOR_FITS -> if (Build.VERSION.SDK_INT >= 30) target.setDecorFitsSystemWindows(number != 0L)
            }
            return
        }
        val view = target as View
        if (index < REF_COUNT) {
            when (index) {
                0 -> {
                    val next = value as Drawable?
                    if (!MonetSurfaceHandoff.rebaseBackgroundRestore(view, MonetSurfaceHandoff.logicalBackground(view), next)) {
                        // Android backgrounds may supply padding. Restore each edge through its
                        // own claim instead of overwriting a later host or another owner's edge.
                        val left = view.paddingLeft; val top = view.paddingTop
                        val right = view.paddingRight; val bottom = view.paddingBottom
                        try { view.background = next } finally {
                            if (view.paddingLeft != left || view.paddingTop != top ||
                                view.paddingRight != right || view.paddingBottom != bottom) {
                                view.setPadding(left, top, right, bottom)
                            }
                        }
                    }
                }
                1 -> view.foreground = value as Drawable?
                2 -> view.outlineProvider = value as ViewOutlineProvider?
                3 -> view.stateListAnimator = value as StateListAnimator?
            }
            return
        }
        val number = (value as Long).toInt()
        when (index) {
            4 -> view.clipToOutline = number != 0
            5 -> view.elevation = Float.fromBits(number)
            6 -> view.translationX = Float.fromBits(number)
            7 -> view.translationY = Float.fromBits(number)
            8 -> view.translationZ = Float.fromBits(number)
            9 -> view.alpha = Float.fromBits(number)
            10 -> view.visibility = number
            11 -> view.setPadding(number, view.paddingTop, view.paddingRight, view.paddingBottom)
            12 -> view.setPadding(view.paddingLeft, number, view.paddingRight, view.paddingBottom)
            13 -> view.setPadding(view.paddingLeft, view.paddingTop, number, view.paddingBottom)
            14 -> view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, number)
            15 -> view.fitsSystemWindows = number != 0
            16 -> (view as ViewGroup).clipChildren = number != 0
            17 -> (view as ViewGroup).clipToPadding = number != 0
            else -> {
                val lp = view.layoutParams ?: return
                when (index) {
                    18 -> lp.width = number
                    19 -> lp.height = number
                    20 -> (lp as? ViewGroup.MarginLayoutParams)?.leftMargin = number
                    21 -> (lp as? ViewGroup.MarginLayoutParams)?.topMargin = number
                    22 -> (lp as? ViewGroup.MarginLayoutParams)?.rightMargin = number
                    23 -> (lp as? ViewGroup.MarginLayoutParams)?.bottomMargin = number
                    24 -> when (lp) { is FrameLayout.LayoutParams -> lp.gravity = number; is LinearLayout.LayoutParams -> lp.gravity = number }
                    25 -> (lp as? LinearLayout.LayoutParams)?.weight = Float.fromBits(number)
                    in RULE_START until COUNT -> (lp as? RelativeLayout.LayoutParams)?.addRule(index - RULE_START, number)
                }
                view.layoutParams = lp
            }
        }
    }

    private fun same(a: Snapshot, b: Snapshot, index: Int): Boolean =
        if (index < REF_COUNT) a.references[index] === b.references[index] else a.numbers[index] == b.numbers[index]

    companion object {
        private const val REF_COUNT = 4
        private const val RULE_START = 26
        private const val W_STATUS = 4
        private const val W_NAV = 5
        private const val W_DIVIDER = 6
        private const val W_STATUS_CONTRAST = 7
        private const val W_NAV_CONTRAST = 8
        private const val DECOR_FITS = 9
        private const val COUNT = 52
        private const val CLEAN_BATCH = 24
        private const val MAX_WINDOWS = 32
        private const val ABSENT = Long.MIN_VALUE
        private const val LAYOUT_FLAGS = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        private const val STATE_TAG = 0x7e0f4e45
        // View state is stored on the view itself: Drawable callbacks and user outline
        // providers can point back at their view without creating a global weak-key cycle.
        private val windows = WeakHashMap<Any, SharedState>()
        private fun state(target: Any, create: Boolean): SharedState? {
            if (target is View) {
                val current = target.getTag(STATE_TAG) as? SharedState
                if (current != null || !create) return current
                return SharedState().also { target.setTag(STATE_TAG, it) }
            }
            return if (create) windows.getOrPut(target) { SharedState() } else windows[target]
        }
        private fun requireMain() = check(Looper.myLooper() == Looper.getMainLooper()) { "Floating UI mutation requires main thread" }
        private fun equal(index: Int, a: Any?, b: Any?): Boolean = if (index < REF_COUNT) a === b else a == b
    }
}
