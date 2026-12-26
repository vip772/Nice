package com.nice.mm.runtime.host.quickread

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.util.concurrent.RejectedExecutionException
import kotlin.math.abs

/** Port of the native bottom-tab drag path. All view state belongs to the main thread. */
internal class QuickReadDrag(
    private val feature: FeatureContext,
    private val callbacks: QuickReadCallbacks,
    private val requestRead: ((Boolean) -> Unit) -> Boolean,
) : DeferredCleanup {
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private var pending: PendingDragSession? = null
    private var session: DragSession? = null
    private var returning: DragSession? = null
    private var awaiting: DragSession? = null
    private val cleanup = Runnable {
        try {
            clearGesture()
            cleaned = true
        } catch (failure: RuntimeException) {
            feature.report(failure)
        }
    }

    fun install(loader: ClassLoader) {
        val launcher = Class.forName(LAUNCHER_UI, false, loader).asSubclass(Activity::class.java)
        val target =
            launcher.getMethod("dispatchTouchEvent", MotionEvent::class.java).apply {
                isAccessible = true
            }
        check(target.returnType == Boolean::class.javaPrimitiveType)
        feature.modify(target) { call ->
            val activity = call.receiver()
            val event = call.argument(0) as? MotionEvent
            if (
                activity?.javaClass === launcher &&
                    event != null &&
                    handleTouch(activity as Activity, event)
            ) {
                true
            } else call.proceed()
        }
    }

    override fun close() {
        closed = true
        if (cleaned) return
        if (Looper.myLooper() == Looper.getMainLooper()) cleanup.run()
        else if (!callbacks.cleanup(cleanup))
            throw RejectedExecutionException("Unread drag cleanup unavailable")
    }

    override fun cleanupComplete() = cleaned

    private fun handleTouch(activity: Activity, event: MotionEvent): Boolean {
        if (closed || !feature.isActive) return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startPendingSession(activity, event)
            MotionEvent.ACTION_MOVE -> moveSession(event)
            MotionEvent.ACTION_UP -> finishSession(event)
            MotionEvent.ACTION_CANCEL -> cancelSession()
            else -> session != null
        }
    }

    private fun startPendingSession(activity: Activity, event: MotionEvent): Boolean {
        clearGesture()
        val root = activity.window?.decorView as? ViewGroup ?: return false
        val target = findUnreadTargetAt(root, event.rawX, event.rawY) ?: return false
        pending = PendingDragSession(root, target, event.rawX, event.rawY)
        return false
    }

    private fun moveSession(event: MotionEvent): Boolean {
        val current = session
        if (current == null) {
            val pendingSession = pending ?: return false
            if (!pendingSession.shouldStart(event.rawX, event.rawY)) return false
            pending = null
            val started =
                DragSession(
                    pendingSession.root,
                    pendingSession.target,
                    pendingSession.downRawX,
                    pendingSession.downRawY,
                )
            session = started
            pendingSession.target.source?.parent?.requestDisallowInterceptTouchEvent(true)
            pendingSession.target.source?.bringToFront()
            started.moveTo(event.rawX, event.rawY)
            return true
        }
        current.moveTo(event.rawX, event.rawY)
        return true
    }

    private fun finishSession(event: MotionEvent): Boolean {
        val current = session
        if (current == null) {
            pending = null
            return false
        }
        current.moveTo(event.rawX, event.rawY)
        session = null
        if (current.shouldMarkRead()) {
            awaiting = current
            val gesture = java.lang.ref.WeakReference(current)
            val accepted = requestRead { success ->
                val finished = gesture.get()
                if (finished != null && awaiting === finished) {
                    awaiting = null
                    if (success) finished.restoreImmediately() else bounce(finished)
                }
            }
            if (accepted) return true
            awaiting = null
        }
        bounce(current)
        return true
    }

    private fun cancelSession(): Boolean {
        pending = null
        val current = session ?: return false
        session = null
        bounce(current)
        return true
    }

    private fun bounce(current: DragSession) {
        returning?.restoreImmediately()
        returning = current
        current.reset { if (returning === current) returning = null }
    }

    fun clearGesture() {
        pending = null
        session?.let {
            it.restoreImmediately()
            session = null
        }
        awaiting?.let {
            it.restoreImmediately()
            awaiting = null
        }
        returning?.let {
            it.restoreImmediately()
            returning = null
        }
    }

    private fun findUnreadTargetAt(root: ViewGroup, rawX: Float, rawY: Float): DragTarget? {
        val bottomNav = findBottomBarAt(root, eventX = rawX, eventY = rawY) ?: return null
        val homeRegion = findBottomTabRegion(bottomNav, HOME_TAB_LABEL) ?: return null
        if (!homeRegion.contains(rawX, rawY)) return null
        var best: BadgeHit? = null
        val location = IntArray(2)
        traverse(bottomNav) { badge ->
            if (!badge.isShown || badge.visibility != View.VISIBLE) return@traverse
            val width = viewWidth(badge)
            val height = viewHeight(badge)
            if (!isUnreadBadgeCandidate(badge, width, height)) return@traverse
            badge.getLocationOnScreen(location)
            val extra = dp(badge, 28f)
            val inside = rawX >= location[0] - extra && rawX <= location[0] + width + extra &&
                rawY >= location[1] - extra && rawY <= location[1] + height + extra
            if (!inside) return@traverse
            val dx = rawX - (location[0] + width / 2f)
            val dy = rawY - (location[1] + height / 2f)
            val distance = dx * dx + dy * dy
            val area = (width * height).takeIf { it > 0 } ?: Int.MAX_VALUE
            val previous = best
            if (previous == null || java.lang.Float.compare(distance, previous.distance) < 0 ||
                (java.lang.Float.compare(distance, previous.distance) == 0 && area < previous.area)) {
                best = BadgeHit(badge, distance, area)
            }
        }
        best?.let { return dragTargetFromView(it.view) }
        return syntheticDotTarget(root, homeRegion, rawX, rawY)
    }

    // Visible decoration is not necessarily a touch target. Continue behind passive layers,
    // but propagate a real foreground blocker so hidden home tabs cannot start a drag.
    private fun findBottomBarAt(view: View, eventX: Float, eventY: Float): ViewGroup? {
        data class Hit(val bar: ViewGroup? = null, val blocked: Boolean = false)
        val visible = android.graphics.Rect()
        var remaining = 256
        fun search(node: View, depth: Int = 0): Hit {
            if (--remaining < 0 || depth >= 32) return Hit(blocked = true)
            if (!node.isShown || node.visibility != View.VISIBLE || node.alpha <= 0f) return Hit()
            if (
                !node.getGlobalVisibleRect(visible) ||
                    eventX < visible.left ||
                    eventX >= visible.right ||
                    eventY < visible.top ||
                    eventY >= visible.bottom
            )
                return Hit()
            if (node.javaClass.name == "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
                return Hit(blocked = true)
            val group = node as? ViewGroup
            if (group != null) {
                if (node.javaClass.name == "com.tencent.mm.ui.LauncherUIBottomTabView")
                    return Hit(bar = group)
                val count = group.childCount
                if (count > 256) return Hit(blocked = true)
                // Reverse child order already resolves ties. Sort only on a Z inversion.
                val order = if (inDrawingOrder(group, count)) null else
                    (0 until count).sortedWith(
                        compareByDescending<Int> { group.getChildAt(it).z }.thenByDescending { it }
                    )
                for (offset in 0 until count) {
                    val index = order?.get(offset) ?: (count - 1 - offset)
                    val hit = search(group.getChildAt(index), depth + 1)
                    if (hit.bar != null || hit.blocked) return hit
                }
            }
            return Hit(blocked = node.isClickable || node.isLongClickable)
        }
        return search(view).bar
    }

    private fun inDrawingOrder(group: ViewGroup, count: Int): Boolean {
        if (count < 2) return true
        var previous = group.getChildAt(0).z
        for (i in 1 until count) {
            val z = group.getChildAt(i).z
            if (java.lang.Float.compare(previous, z) > 0) return false
            previous = z
        }
        return true
    }

    private fun isUnreadBadgeCandidate(view: View, width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        val textView = view as? TextView
        val text = textView?.text?.toString()?.trim().orEmpty()
        val hasUnreadText = textView != null && UNREAD_TEXT.matches(text)
        if (!hasUnreadText && (text.isNotEmpty() || view.background == null)) return false
        val metrics = view.resources.displayMetrics
        fun pixels(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, metrics).toInt()
        if (hasUnreadText) {
            val min = pixels(6f)
            return width in min..pixels(72f) && height in min..pixels(36f) && isLightText(textView.currentTextColor)
        }
        val min = pixels(4f)
        val max = pixels(24f)
        return width in min..max && height in min..max && width <= height * 2 && height <= width * 2
    }

    private fun syntheticDotTarget(
        root: ViewGroup,
        homeRegion: ScreenRect,
        rawX: Float,
        rawY: Float,
    ): DragTarget? {
        if (!homeRegion.contains(rawX, rawY)) return null
        val size = dp(root, 10f).coerceAtLeast(1)
        return DragTarget(
            contextView = root,
            source = null,
            screenLeft = (rawX - size / 2f).toInt(),
            screenTop = (rawY - size / 2f).toInt(),
            width = size,
            height = size,
            text = null,
            textColor = Color.WHITE,
            textSizePx = 0f,
            typeface = null,
            gravity = 0,
            includeFontPadding = false,
            paddingLeft = 0,
            paddingTop = 0,
            paddingRight = 0,
            paddingBottom = 0,
            background = syntheticDotDrawable(),
        )
    }

    private fun findBottomTabRegion(bottomNav: ViewGroup, label: String): ScreenRect? {
        val location = IntArray(2)
        bottomNav.getLocationOnScreen(location)
        val navLeft = location[0]
        val navTop = location[1]
        val navWidth = viewWidth(bottomNav)
        val navHeight = viewHeight(bottomNav)
        if (navWidth <= 0 || navHeight <= 0) return null
        val labelView = findTextView(bottomNav, label) ?: return null
        labelView.getLocationOnScreen(location)
        val centerX = location[0] + viewWidth(labelView) / 2f
        val tabWidth =
            (navWidth / BOTTOM_TAB_LABELS.size.toFloat()).coerceAtLeast(
                dp(bottomNav, 48f).toFloat()
            )
        return ScreenRect(
                left = centerX - tabWidth / 2f,
                top = navTop.toFloat(),
                right = centerX + tabWidth / 2f,
                bottom = navTop + navHeight * 0.72f,
            )
            .intersect(
                ScreenRect(
                    left = navLeft.toFloat(),
                    top = navTop.toFloat(),
                    right = navLeft + navWidth.toFloat(),
                    bottom = navTop + navHeight.toFloat(),
                )
            )
    }

    private fun findTextView(view: View, text: String): TextView? {
        if (view is TextView && view.text?.toString()?.trim() == text) return view
        val group = view as? ViewGroup ?: return null
        for (index in 0 until group.childCount) {
            findTextView(group.getChildAt(index), text)?.let {
                return it
            }
        }
        return null
    }

    private fun dragTargetFromView(view: View): DragTarget {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val textView = view as? TextView
        return DragTarget(
            contextView = view,
            source = view,
            screenLeft = location[0],
            screenTop = location[1],
            width = viewWidth(view).coerceAtLeast(1),
            height = viewHeight(view).coerceAtLeast(1),
            text = textView?.text,
            textColor = textView?.currentTextColor ?: Color.WHITE,
            textSizePx = textView?.textSize ?: 0f,
            typeface = textView?.typeface,
            gravity = textView?.gravity ?: 0,
            includeFontPadding = textView?.includeFontPadding ?: false,
            paddingLeft = view.paddingLeft,
            paddingTop = view.paddingTop,
            paddingRight = view.paddingRight,
            paddingBottom = view.paddingBottom,
            background = view.background?.constantState?.newDrawable()?.mutate(),
        )
    }

    private fun syntheticDotDrawable(): Drawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(250, 81, 81))
        }
    }

    private fun traverse(view: View, block: (View) -> Unit) {
        if (!view.isShown || view.visibility != View.VISIBLE || view.alpha <= 0f) return
        block(view)
        val group = view as? ViewGroup ?: return
        for (index in 0 until group.childCount) {
            traverse(group.getChildAt(index), block)
        }
    }

    private fun isLightText(color: Int): Boolean {
        return Color.red(color) >= 180 && Color.green(color) >= 180 && Color.blue(color) >= 180
    }

    companion object {
        const val LAUNCHER_UI = "com.tencent.mm.ui.LauncherUI"
        private const val HOME_TAB_LABEL = "微信"
        private val UNREAD_TEXT = Regex("""\d+\+?|…|\.{2,3}""")
        private val BOTTOM_TAB_LABELS = setOf("微信", "通讯录", "发现", "我")

        private fun viewWidth(view: View): Int {
            return view.width.takeIf { it > 0 } ?: view.measuredWidth
        }

        private fun viewHeight(view: View): Int {
            return view.height.takeIf { it > 0 } ?: view.measuredHeight
        }

        private fun dp(view: View, value: Float): Int {
            return TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    value,
                    view.resources.displayMetrics,
                )
                .toInt()
        }
    }

    private data class BadgeHit(
        val view: View,
        val distance: Float,
        val area: Int,
    )

    private data class ScreenRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        fun width(): Float = (right - left).coerceAtLeast(0f)

        fun contains(x: Float, y: Float): Boolean {
            return x >= left && x <= right && y >= top && y <= bottom
        }

        fun intersect(other: ScreenRect): ScreenRect {
            return ScreenRect(
                left = maxOf(left, other.left),
                top = maxOf(top, other.top),
                right = minOf(right, other.right),
                bottom = minOf(bottom, other.bottom),
            )
        }
    }
}

private class PendingDragSession(
    val root: ViewGroup,
    val target: DragTarget,
    val downRawX: Float,
    val downRawY: Float,
) {
    fun shouldStart(rawX: Float, rawY: Float): Boolean {
        val dx = rawX - downRawX
        val dy = rawY - downRawY
        return dy <= -dp(target.contextView, 18f) && abs(dy) > abs(dx) * 0.8f
    }

    private fun dp(view: View, value: Float): Int {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                view.resources.displayMetrics,
            )
            .toInt()
    }
}

private class DragSession(
    val root: ViewGroup,
    val target: DragTarget,
    private val downRawX: Float,
    private val downRawY: Float,
) {
    private val dragView = createDragView(root, target)
    private val originalAlpha = target.source?.alpha
    private val originalTranslationX = dragView.translationX
    private val originalTranslationY = dragView.translationY
    private var hapticSent = false
    private var cleaned = false

    init {
        root.overlay.add(dragView)
        target.source?.alpha = 0f
    }

    fun moveTo(rawX: Float, rawY: Float) {
        val dx = rawX - downRawX
        val dy = rawY - downRawY
        dragView.translationX = originalTranslationX + dx
        dragView.translationY = originalTranslationY + dy
        if (shouldMarkRead() && !hapticSent) {
            target.contextView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            hapticSent = true
        }
    }

    fun shouldMarkRead(): Boolean {
        val dy = dragView.translationY - originalTranslationY
        val dx = dragView.translationX - originalTranslationX
        return dy <= -dp(target.contextView, 42f) && abs(dy) > abs(dx) * 0.45f
    }

    fun reset(finished: () -> Unit) {
        dragView
            .animate()
            .translationX(originalTranslationX)
            .translationY(originalTranslationY)
            .setDuration(120L)
            .withEndAction { runCatching { cleanup() }.onSuccess { finished() } }
            .start()
        target.source?.parent?.requestDisallowInterceptTouchEvent(false)
    }

    fun restoreImmediately() {
        dragView.animate().cancel()
        cleanup()
        target.source?.parent?.requestDisallowInterceptTouchEvent(false)
    }

    companion object {
        private fun createDragView(root: ViewGroup, target: DragTarget): View {
            val rootLocation = IntArray(2)
            root.getLocationOnScreen(rootLocation)
            val width = target.width
            val height = target.height
            val left = target.screenLeft - rootLocation[0]
            val top = target.screenTop - rootLocation[1]
            val ghost =
                if (target.text != null) {
                    TextView(target.contextView.context).apply {
                        text = target.text
                        setTextColor(target.textColor)
                        textSize = target.textSizePx / resources.displayMetrics.scaledDensity
                        typeface = target.typeface
                        gravity = target.gravity
                        includeFontPadding = target.includeFontPadding
                        setPadding(
                            target.paddingLeft,
                            target.paddingTop,
                            target.paddingRight,
                            target.paddingBottom,
                        )
                        background = target.background
                    }
                } else {
                    View(target.contextView.context).apply {
                        background = target.background
                    }
                }
            ghost.alpha = target.source?.alpha ?: 1f
            ghost.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            ghost.layout(left, top, left + width, top + height)
            ghost.translationX = target.source?.translationX ?: 0f
            ghost.translationY = target.source?.translationY ?: 0f
            ghost.elevation = (target.source?.elevation ?: 0f) + dp(target.contextView, 8f)
            return ghost
        }

        private fun dp(view: View, value: Float): Int {
            return TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    value,
                    view.resources.displayMetrics,
                )
                .toInt()
        }
    }

    private fun cleanup() {
        if (cleaned) return
        try {
            root.overlay.remove(dragView)
        } finally {
            if (originalAlpha != null) target.source?.alpha = originalAlpha
        }
        cleaned = true
    }
}

private data class DragTarget(
    val contextView: View,
    val source: View?,
    val screenLeft: Int,
    val screenTop: Int,
    val width: Int,
    val height: Int,
    val text: CharSequence?,
    val textColor: Int,
    val textSizePx: Float,
    val typeface: Typeface?,
    val gravity: Int,
    val includeFontPadding: Boolean,
    val paddingLeft: Int,
    val paddingTop: Int,
    val paddingRight: Int,
    val paddingBottom: Int,
    val background: Drawable?,
)
