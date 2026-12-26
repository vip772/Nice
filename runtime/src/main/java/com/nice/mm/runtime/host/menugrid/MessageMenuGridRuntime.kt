package com.nice.mm.runtime.host.menugrid

import android.app.Application
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.MessageMenuGridSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.lifecycle.BudgetCache
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.RejectedExecutionException

/** Source native-menu reflow; Nice owns its generation, four subscriptions and synchronous frames. */
class MessageMenuGridRuntime private constructor(
    private val context: FeatureContext,
    private val targets: MessageMenuGridTargets,
) : DeferredCleanup {
    private data class Options(val columns: Int, val rows: Int)
    private class Frame(val owner: Any, val previous: Frame?, val options: Options) {
        val views = IdentityHashMap<MenuItem, View>()
        val originals = IdentityHashMap<Any, Any?>()
        var overflow = false
        @Volatile var finished = false
        var changed = false
        var rollback = false
        var originalFlag = false
        var flagPending = false
        var originalHeight = 0
        var originalWidth = 0
        var undo: (() -> Unit)? = null
    }

    private val rowIds = if (targets.modern) intArrayOf(0x7f0a4811, 0x7f0a4814, 0x7f0a4813)
        else intArrayOf(0x7f0a48cf, 0x7f0a48d2, 0x7f0a48d1)
    private val frames = ThreadLocal<Frame>()
    private val ownedFrames = Collections.newSetFromMap(IdentityHashMap<Frame, Boolean>())
    private lateinit var reservations: BudgetCache<Frame, Frame>
    private val main = Handler(Looper.getMainLooper())
    private val cleanup = KeyedCallbacks(object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = main.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = main.removeCallbacks(callback)
    }, CLEANUP_BUDGET, S.ID, 1, { true }, context::report)
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    @Volatile private var cleanupFailure: Throwable? = null
    @Volatile private var options = Options(context.setting(S.COLUMNS), context.setting(S.MAX_ROWS))

    private fun recordCleanupFailure(failure: Throwable) {
        val first = synchronized(this) {
            if (cleanupFailure == null) {
                cleanupFailure = failure
                true
            } else false
        }
        // During controller shutdown this may be inactive; the retained field remains the retry signal.
        if (first) context.report(failure)
    }

    private fun isActive() = !closed && context.isActive()

    private fun start() {
        // This callback changes the temporary binding, so it uses reviewed modification sharing.
        context.modify(targets.create) { call ->
            val result = call.proceed()
            val frame = frames.get()
            if (isActive() && frame != null && call.argument(0) === targets.model.get(frame.owner)) {
                attempt { wrapBinding(frame) }
            }
            result
        }
        context.modify(targets.setContent) { call ->
            val frame = target(call.receiver())
            val content = call.argument(0) as? View
            if (frame != null && content != null) attempt { reflow(frame, content) }
            call.proceed()
        }
        context.modify(targets.showAt) { call ->
            val frame = target(call.receiver())
            if (frame != null) attempt {
                val window = call.receiver() as PopupWindow
                if (!frame.changed) window.contentView?.let { wrapped ->
                    val row = wrapped.findViewById<View>(rowIds[0])
                    val menuRoot = (row?.parent as? View)?.parent as? View
                    if (menuRoot != null) reflow(frame, menuRoot)
                }
                if (frame.changed) fitPosition(window, call)
            }
            call.proceed()
        }
        context.modify(targets.show, ::show)
    }

    private fun show(call: FeatureInvocation): Any? {
        if (!isActive() || Looper.myLooper() != Looper.getMainLooper()) return call.proceed()
        val previous = frames.get()
        val frame = Frame(call.receiver(), previous, options)
        val admitted = synchronized(ownedFrames) {
            if (closed || ownedFrames.size >= MAX_FRAMES) false else {
                try {
                    // The final model is built inside p(); reserve its bounded peak before any write.
                    reservations.put(frame, frame, FRAME_BYTES)
                    ownedFrames.add(frame)
                } catch (_: RejectedExecutionException) { false }
            }
        }
        if (!admitted) {
            // A nested native-only call must not accidentally capture into its outer frame.
            frames.remove()
            return try { call.proceed() } finally { if (previous != null) frames.set(previous) }
        }
        frames.set(frame)
        attempt { wrapBinding(frame) }
        try {
            val result = call.proceed()
            frame.rollback = frame.rollback || result != true
            return result
        } catch (failure: Throwable) {
            frame.rollback = true
            throw failure
        } finally {
            frame.finished = true
            // Successful content belongs to the native PopupWindow, as in the source. Keep no
            // View/undo ledger after success; disabling affects the next menu, not its native click.
            if (!frame.rollback) { frame.undo = null; frame.views.clear() }
            try { repair(frame) } catch (failure: Throwable) { recordCleanupFailure(failure) }
            finally {
                if (previous == null) frames.remove() else frames.set(previous)
                finishCleanupIfIdle()
            }
        }
    }

    private fun wrapBinding(frame: Frame) {
        val original = targets.binding.get(frame.owner)
        if (original != null && frame.originals.containsKey(original)) return
        check(frame.originals.size < MAX_BINDINGS) { "Menu binding capacity exceeded" }
        val proxy = Proxy.newProxyInstance(targets.binding.type.classLoader, arrayOf(targets.binding.type)) { receiver, method, args ->
            when {
                method.name == "equals" && method.parameterCount == 1 -> receiver === args?.getOrNull(0)
                method.name == "hashCode" && method.parameterCount == 0 -> System.identityHashCode(receiver)
                method.name == "toString" && method.parameterCount == 0 -> "NiceMenuGridBinding"
                else -> {
                    val result = if (original != null) try {
                        method.invoke(original, *(args ?: emptyArray()))
                    } catch (failure: InvocationTargetException) { throw failure.targetException } else null
                    if (isActive() && method.name == targets.bind.name &&
                        method.parameterTypes.contentEquals(targets.bind.parameterTypes) && frames.get() === frame) {
                        val view = args?.getOrNull(0) as? View
                        val item = args?.getOrNull(2) as? MenuItem
                        if (view != null && item != null) {
                            if (frame.views.containsKey(item) || frame.views.size < MAX_MENU_ITEMS) frame.views[item] = view
                            else frame.overflow = true
                        }
                    }
                    result
                }
            }
        }
        // Record ownership before publishing so every published wrapper is recoverable.
        frame.originals[proxy] = original
        targets.binding.set(frame.owner, proxy)
    }

    private fun target(receiver: Any?): Frame? {
        if (!isActive() || Looper.myLooper() != Looper.getMainLooper()) return null
        val frame = frames.get() ?: return null
        return try { frame.takeIf { receiver === targets.popup.get(frame.owner) } }
        catch (failure: Throwable) { context.report(failure); null }
    }

    private fun reflow(frame: Frame, content: View) {
        if (frame.changed || !isActive()) return
        check(!frame.overflow) { "Menu capture capacity exceeded" }
        val menu = targets.model.get(frame.owner) as? Menu ?: error("Menu model unavailable")
        val menuSize = menu.size()
        check(menuSize <= MAX_MENU_ITEMS) { "Menu item capacity exceeded" }
        val allViews = (0 until menuSize).mapNotNull { index ->
            val item = menu.getItem(index)
            if (!item.isVisible) return@mapNotNull null
            frame.views[item] ?: error("Native menu capture incomplete")
        }
        if (allViews.isEmpty()) return
        val captured = allViews.toSet()
        check(captured.size == allViews.size) { "Duplicate native menu Views" }
        val nativeRows = rowIds.map { content.findViewById<View>(it) as? LinearLayout ?: error("Native menu row unavailable") }
        val parent = nativeRows.first().parent as? LinearLayout ?: error("Unsupported native menu row parent")
        check(parent.orientation == LinearLayout.VERTICAL && nativeRows.all { it.parent === parent && it.orientation == LinearLayout.HORIZONTAL })
        val rows = nativeRows.sortedBy { parent.indexOfChild(it) }
        val indices = rows.map { parent.indexOfChild(it) }
        check(indices.all { it >= 0 } && indices.distinct().size == rows.size)
        check(allViews.all { it.parent == null || it.parent in rows }) { "Unexpected native menu item parent" }
        val columns = frame.options.columns
        val maxRows = frame.options.rows
        val count = (allViews.size + columns - 1) / columns
        val anchor = targets.anchor.get(frame.owner) as? View ?: error("Menu anchor unavailable")
        val outer = parent.parent as? LinearLayout ?: error("Unsupported native popup root")
        check(outer === content) { "Unexpected native popup hierarchy" }
        val parentIndex = outer.indexOfChild(parent)
        val parentParams = parent.layoutParams
        val separators = (0 until parent.childCount).map { parent.getChildAt(it) }.filter { it !in rows }
        val separatorVisibility = separators.associateWith { it.visibility }
        val window = targets.popup.get(frame.owner) as? PopupWindow ?: error("Native popup unavailable")
        val childSnapshots = rows.map { row -> (0 until row.childCount).map { row.getChildAt(it) } }
        check(childSnapshots.all { children -> children.all { it in captured } }) { "Uncaptured native menu child" }
        val rowParams = rows.map { LinearLayout.LayoutParams(it.layoutParams) }
        val rowVisibility = rows.map { it.visibility }
        val itemParams = allViews.associateWith { it.layoutParams }
        val resizedChildren = IdentityHashMap<View, ViewGroup.LayoutParams>()
        var viewport: ScrollView? = null
        val extra = mutableListOf<LinearLayout>()
        frame.originalFlag = targets.heightFlag.getBoolean(frame.owner)
        frame.originalHeight = window.height
        frame.originalWidth = window.width
        val restore = {
            viewport?.let { scroll ->
                scroll.removeView(parent)
                outer.removeView(scroll)
                if (parent.parent == null) outer.addView(parent, parentIndex, parentParams)
            }
            resizedChildren.forEach { (view, params) -> view.layoutParams = params }
            separatorVisibility.forEach { (view, visibility) -> view.visibility = visibility }
            extra.forEach { it.removeAllViews(); parent.removeView(it) }
            rows.forEach { it.removeAllViews() }
            allViews.forEach { view ->
                (view.parent as? ViewGroup)?.removeView(view)
                itemParams[view]?.let { view.layoutParams = it }
            }
            rows.forEachIndexed { index, row ->
                row.layoutParams = rowParams[index]
                row.visibility = rowVisibility[index]
                childSnapshots[index].forEach { row.addView(it) }
            }
            window.height = frame.originalHeight
            window.width = frame.originalWidth
            targets.heightFlag.setBoolean(frame.owner, frame.originalFlag)
            frame.flagPending = false
            frame.changed = false
        }
        frame.undo = restore
        try {
            val metrics = anchor.resources.displayMetrics
            val visibleFrame = Rect().also { anchor.getWindowVisibleDisplayFrame(it) }
            if (visibleFrame.isEmpty) visibleFrame.set(0, 0, metrics.widthPixels, metrics.heightPixels)
            val gap = (12 * metrics.density).toInt()
            val available = (visibleFrame.width() - 2 * gap).coerceAtLeast(columns)
            val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            content.measure(unspecified, unspecified)
            allViews.forEach { it.measure(unspecified, unspecified) }
            val horizontalPadding = parent.paddingLeft + parent.paddingRight +
                rows.first().paddingLeft + rows.first().paddingRight + content.paddingLeft + content.paddingRight
            val nativeItemWidth = allViews.maxOf { it.measuredWidth }.coerceAtLeast(1)
            val geometry = MessageMenuGridGeometry.width(available, horizontalPadding,
                rows.first().paddingLeft + rows.first().paddingRight, columns, nativeItemWidth)
            val itemWidth = geometry.item
            val rowWidth = geometry.row
            allViews.forEach { view ->
                if (view is LinearLayout) for (index in 0 until view.childCount) {
                    val child = view.getChildAt(index)
                    val lp = child.layoutParams
                    if (lp.width > itemWidth) {
                        check(resizedChildren.size < MAX_RESIZED_CHILDREN) { "Menu resize capacity exceeded" }
                        resizedChildren[child] = lp
                        child.layoutParams = LinearLayout.LayoutParams(lp).apply { width = ViewGroup.LayoutParams.MATCH_PARENT }
                    }
                    if (child is LinearLayout) for (innerIndex in 0 until child.childCount) {
                        val inner = child.getChildAt(innerIndex)
                        val innerParams = inner.layoutParams
                        val innerWidth = (itemWidth - child.paddingLeft - child.paddingRight).coerceAtLeast(1)
                        if (innerParams.width > innerWidth) {
                            check(resizedChildren.size < MAX_RESIZED_CHILDREN) { "Menu resize capacity exceeded" }
                            resizedChildren[inner] = innerParams
                            inner.layoutParams = LinearLayout.LayoutParams(innerParams).apply {
                                width = innerWidth
                                if (innerParams.height == innerParams.width) height = innerWidth
                            }
                        }
                    }
                }
                view.measure(View.MeasureSpec.makeMeasureSpec(itemWidth, View.MeasureSpec.EXACTLY), unspecified)
            }
            val rowHeight = allViews.maxOf { it.measuredHeight } + rows.first().paddingTop + rows.first().paddingBottom
            check(rowHeight > 0) { "Unmeasured native menu items" }
            rows.forEach { it.removeAllViews() }
            while (rows.size + extra.size < count) {
                val row = LinearLayout(content.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = rows.first().gravity
                    setPadding(rows.first().paddingLeft, rows.first().paddingTop,
                        rows.first().paddingRight, rows.first().paddingBottom)
                }
                // Own the newly created row before publishing it into the native hierarchy.
                extra.add(row)
                parent.addView(row, indices.last() + extra.size, LinearLayout.LayoutParams(rowWidth, rowHeight))
            }
            (rows + extra).forEachIndexed { index, row ->
                row.visibility = if (index < count) View.VISIBLE else View.GONE
                row.layoutParams = LinearLayout.LayoutParams(rowWidth, rowHeight)
                val start = index * columns
                for (position in start until minOf(start + columns, allViews.size)) {
                    row.addView(allViews[position], LinearLayout.LayoutParams(itemWidth, rowHeight - row.paddingTop - row.paddingBottom))
                }
            }
            separators.forEach { separator ->
                val index = parent.indexOfChild(separator)
                val precedingRows = rows.count { parent.indexOfChild(it) < index }
                separator.visibility = if (precedingRows in 1 until count) View.VISIBLE else View.GONE
            }
            parent.measure(View.MeasureSpec.makeMeasureSpec(rowWidth + parent.paddingLeft + parent.paddingRight,
                View.MeasureSpec.EXACTLY), unspecified)
            val chromeHeight = content.paddingTop + content.paddingBottom +
                (0 until outer.childCount).sumOf {
                    val child = outer.getChildAt(it)
                    if (child !== parent && child.visibility != View.GONE) child.measuredHeight else 0
                }
            val maxHeight = (visibleFrame.height() - 2 * gap - chromeHeight).coerceAtLeast(1)
            val viewportHeight = MessageMenuGridGeometry.viewport(parent.measuredHeight, rowHeight, maxRows,
                parent.paddingTop + parent.paddingBottom,
                separators.sumOf { if (it.visibility == View.VISIBLE) it.measuredHeight else 0 }, maxHeight)
            val scroll = ScrollView(content.context).apply {
                isFillViewport = false
                isHorizontalScrollBarEnabled = false
                isVerticalScrollBarEnabled = true
            }
            viewport = scroll
            outer.removeView(parent)
            scroll.addView(parent, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
            outer.addView(scroll, parentIndex,
                LinearLayout.LayoutParams(rowWidth + parent.paddingLeft + parent.paddingRight, viewportHeight))
            frame.flagPending = true
            targets.heightFlag.setBoolean(frame.owner, false)
            window.height = ViewGroup.LayoutParams.WRAP_CONTENT
            window.width = ViewGroup.LayoutParams.WRAP_CONTENT
            frame.changed = true
            content.requestLayout()
        } catch (failure: Throwable) {
            // Retain a failed rollback for owned, main-thread cleanup; never lose it on close.
            frame.rollback = true
            try { restore(); frame.undo = null; frame.rollback = false }
            catch (rollback: Throwable) { failure.addSuppressed(rollback) }
            throw failure
        }
    }

    private fun fitPosition(window: PopupWindow, call: FeatureInvocation) {
        val anchor = call.argument(0) as? View ?: return
        val content = window.contentView ?: return
        val rect = Rect().also { anchor.getWindowVisibleDisplayFrame(it) }
        if (rect.isEmpty) return
        val gravity = call.argument(1) as? Int ?: return
        if ((gravity and Gravity.HORIZONTAL_GRAVITY_MASK) !in listOf(0, Gravity.LEFT) ||
            (gravity and Gravity.VERTICAL_GRAVITY_MASK) !in listOf(0, Gravity.TOP)) return
        content.measure(View.MeasureSpec.makeMeasureSpec(rect.width(), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(rect.height(), View.MeasureSpec.AT_MOST))
        call.argument(2, (call.argument(2) as Int).coerceIn(rect.left, maxOf(rect.left, rect.right - content.measuredWidth)))
        call.argument(3, (call.argument(3) as Int).coerceIn(rect.top, maxOf(rect.top, rect.bottom - content.measuredHeight)))
    }

    /** Called only on main, after the native show scope has really exited. */
    private fun repair(frame: Frame) {
        if (!frame.finished) return
        if (frame.rollback) {
            frame.undo?.invoke()
            frame.undo = null
            frame.rollback = false
        }
        if (frame.flagPending) {
            targets.heightFlag.setBoolean(frame.owner, frame.originalFlag)
            frame.flagPending = false
        }
        if (frame.originals.isNotEmpty()) {
            val installed = targets.binding.get(frame.owner)
            var current = installed
            var remaining = frame.originals.size
            while (current != null && frame.originals.containsKey(current) && remaining-- > 0) current = frame.originals[current]
            if (installed != null && frame.originals.containsKey(installed)) targets.binding.set(frame.owner, current)
        }
        frame.originals.clear()
        frame.views.clear()
        frame.undo = null
        reservations.remove(frame)
        synchronized(ownedFrames) { ownedFrames.remove(frame) }
    }

    private inline fun attempt(block: () -> Unit) {
        try { block() } catch (failure: Throwable) { context.report(failure) }
    }

    override fun close() {
        closed = true
        if (cleaned) return
        val pending = synchronized(ownedFrames) { ownedFrames.any { it.finished } }
        if (Looper.myLooper() == Looper.getMainLooper()) cleanOnMain()
        else if (pending && !cleanup.post("restore", 0, ::cleanOnMain))
            throw RejectedExecutionException("Menu grid cleanup rejected")
        finishCleanupIfIdle()
        // A failed restore remains charged and is retried by the next lifecycle close.
        cleanupFailure?.let { throw it }
    }

    private fun cleanOnMain() {
        val pending = synchronized(ownedFrames) { ownedFrames.filter { it.finished } }
        var failed = false
        pending.forEach { frame ->
            try { repair(frame) } catch (error: Throwable) {
                failed = true
                recordCleanupFailure(error)
            }
        }
        if (!failed && synchronized(ownedFrames) { ownedFrames.isEmpty() }) {
            cleanupFailure = null
        }
        finishCleanupIfIdle()
    }

    private fun finishCleanupIfIdle() {
        if (!closed || synchronized(ownedFrames) { ownedFrames.isNotEmpty() }) return
        cleanup.close()
        cleaned = true
        if (active === this) active = null
    }

    override fun cleanupComplete() = cleaned && cleanup.outstandingCount() == 0

    companion object {
        private const val MAX_FRAMES = 4
        private const val MAX_MENU_ITEMS = 128
        private const val MAX_BINDINGS = 8
        private const val MAX_RESIZED_CHILDREN = MAX_MENU_ITEMS * 2
        private const val FRAME_BYTES = 64L * 1024
        private val CLEANUP_BUDGET = ResourceBudget(1, 1, 1)
        @Volatile private var active: MessageMenuGridRuntime? = null

        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            check(active == null) { "Previous menu grid resources still owned" }
            val profile = context.requireHostCapability(HostCapability.MESSAGE_MENU_GRID)
            val owner = MessageMenuGridRuntime(context, MessageMenuGridTargets(application.classLoader, profile))
            owner.reservations = context.cache(owner)
            context.own(owner)
            active = owner
            owner.start()
        }

        /** The source reads these preferences at the next native menu, never redraws an open one. */
        @JvmStatic fun configure(values: Map<String, *>) {
            val owner = active ?: return
            if (!owner.isActive()) return
            owner.options = Options(
                ((values[S.COLUMNS.id()] as? Int) ?: 5).coerceIn(5, 8),
                ((values[S.MAX_ROWS.id()] as? Int) ?: 3).coerceIn(3, 5),
            )
        }
    }
}
