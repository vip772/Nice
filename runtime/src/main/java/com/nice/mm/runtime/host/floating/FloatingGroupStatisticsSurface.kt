package com.nice.mm.runtime.host.floating

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.nice.mm.core.feature.FloatingGroupStatisticsSettings as S
import com.nice.mm.core.feature.MonetPalette
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt

/** Owns only the extra row and its height. Native title, return and menu remain native. */
internal class FloatingGroupStatisticsSurface(
    private val male: Drawable.ConstantState?,
    private val female: Drawable.ConstantState?,
) {
    private class State(header: ViewGroup, titleRoot: View, label: TextView, val floating: Boolean, overlayHost: ViewGroup?) {
        val header = WeakReference(header)
        val titleRoot = WeakReference(titleRoot)
        val label = WeakReference(label)
        val overlayHost = WeakReference(overlayHost)
        val headerParams = header.layoutParams
        val titleParams = titleRoot.layoutParams
        val originalHeight = headerParams.height
        val titleHeight = titleParams.height
        val baseHeight = header.height
        var appliedHeight = originalHeight
        var appliedTitleHeight = titleHeight
        var requestedHeight = baseHeight
        var width = -1
        var measuredHeight = 0
        var maleIcon: Drawable? = null
        var femaleIcon: Drawable? = null
    }
    private val states = WeakHashMap<ViewGroup, State>()
    /** Overlay parents retain labels independently of headers; keep bounded cleanup debt until remove succeeds. */
    private val floatingCleanup = ArrayList<State>(S.MAX_SURFACES)
    private val hostPosition = IntArray(2)
    private val headerPosition = IntArray(2)

    fun apply(header: ViewGroup, title: TextView?, text: String?, floating: Boolean, visibleBottomPx: Int?) {
        if (text == null || title == null || header.height <= 0) { restore(header); return }
        var titleRoot: View = title
        var rootDepth = 0
        while (titleRoot.parent !== header && rootDepth++ < 48) {
            titleRoot = titleRoot.parent as? View ?: run { restore(header); return }
        }
        if (titleRoot.parent !== header) { restore(header); return }
        val floatingParent = if (floating) header.parent as? ViewGroup ?: run { restore(header); return } else null
        val previous = states[header]
        if (previous != null && (previous.titleRoot.get() !== titleRoot || previous.floating != floating ||
                previous.overlayHost.get() !== floatingParent || previous.headerParams !== header.layoutParams ||
                previous.titleParams !== titleRoot.layoutParams)) restore(header)
        val state = states[header] ?: run {
            val retained = floatingCleanup.size + states.values.count { !it.floating }
            check(retained < S.MAX_SURFACES) { "Group statistics surface capacity exceeded" }
            val label = TextView(header.context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding(dp(header, 10), dp(header, 4), dp(header, 10), dp(header, 4))
                background = GradientDrawable().apply { cornerRadius = dp(header, 24).toFloat() }
                visibility = View.INVISIBLE
                isClickable = false
                isFocusable = false
                MonetUiTheme.protectForeground(this, true)
            }
            State(header, titleRoot, label, floating, floatingParent).also { state ->
                // Retain the exact host before add/overlay operations so partial failure is retryable.
                states[header] = state
                if (floating) {
                    floatingCleanup.add(state)
                    check(floatingParent != null) { "Floating statistics overlay host disappeared" }
                    floatingParent.overlay.add(label)
                } else {
                    state.appliedTitleHeight = state.baseHeight
                    val params = titleRoot.layoutParams
                    params.height = state.appliedTitleHeight
                    titleRoot.layoutParams = params
                    header.addView(label, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
                }
            }
        }
        val label = state.label.get() ?: run { restore(header); return }
        if (title.height <= 0) { label.visibility = View.INVISIBLE; return }
        var bottom = title.bottom
        var parent = title.parent as? View
        var depth = 0
        while (parent != null && parent !== header && depth++ < 48) {
            bottom += parent.top
            parent = parent.parent as? View
        }
        if (parent !== header) { restore(header); return }
        val changed = label.text.toString() != text
        if (changed) {
            label.text = statisticsText(header, state, text)
            label.contentDescription = text
        }
        val night = header.context.isDarkMode
        val colors = MonetUiTheme.current(header.context)
        val ink = colors?.color(MonetPalette.Role.ON_SURFACE, if (night) Color.WHITE else 0xff191d21.toInt())
            ?: if (night) Color.WHITE else 0xff191d21.toInt()
        val originalFill = if (night) 0xb3242424.toInt() else 0xb3f7f7f7.toInt()
        val fill = colors?.color(MonetPalette.Role.SURFACE, originalFill) ?: originalFill
        if (label.currentTextColor != ink) label.setTextColor(ink)
        val background = label.background as GradientDrawable
        if (background.color?.defaultColor != fill) background.setColor(fill)
        val width = (header.width - dp(header, 8)).coerceAtLeast(1)
        if (changed || state.width != width || label.isLayoutRequested) {
            label.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            state.width = width
            state.measuredHeight = label.measuredHeight
        }
        val anchorBottom = if (floating) visibleBottomPx ?: header.height else bottom
        val gap = dp(header, if (floating) 2 else 3)
        val top = anchorBottom + gap
        if (floating) {
            val host = state.overlayHost.get()?.takeIf { header.parent === it } ?: run { restore(header); return }
            host.getLocationInWindow(hostPosition)
            header.getLocationInWindow(headerPosition)
            val left = headerPosition[0] - hostPosition[0] + (header.width - label.measuredWidth) / 2
            val overlayTop = headerPosition[1] - hostPosition[1] + top
            label.layout(left, overlayTop, left + label.measuredWidth, overlayTop + state.measuredHeight)
            if (label.elevation != header.elevation) label.elevation = header.elevation
            if (label.translationZ != header.translationZ) label.translationZ = header.translationZ
        } else {
            val params = label.layoutParams as FrameLayout.LayoutParams
            if (params.topMargin != top) { params.topMargin = top; label.layoutParams = params }
        }
        state.requestedHeight = maxOf(if (floating) header.height else state.baseHeight, top + state.measuredHeight)
        if (!floating && header.layoutParams.height != state.requestedHeight) {
            state.appliedHeight = state.requestedHeight
            header.layoutParams.height = state.appliedHeight
            header.layoutParams = header.layoutParams
        }
        if (label.visibility != View.VISIBLE) label.visibility = View.VISIBLE
        if (!floating && header.getChildAt(header.childCount - 1) !== label) label.bringToFront()
    }

    fun label(header: ViewGroup): TextView? = states[header]?.label?.get()
    fun displayHost(header: ViewGroup): ViewGroup? = states[header]?.let {
        if (it.floating) it.overlayHost.get() else header
    }

    fun requestedHeight(header: View): Int = (header as? ViewGroup)?.let { states[it]?.requestedHeight } ?: 0

    /** Compare before restoring. An exception leaves this exact record available for retry. */
    fun restore(header: ViewGroup) {
        val state = states[header] ?: floatingCleanup.firstOrNull { it.header.get() === header } ?: return
        restoreState(state, header)
    }

    private fun restoreState(state: State, header: ViewGroup? = state.header.get()) {
        val label = state.label.get()
        if (label != null) {
            FloatingStatisticsInteraction.withdraw(label)
            if (state.floating) state.overlayHost.get()?.overlay?.remove(label)
            else if (header != null && label.parent === header) header.removeView(label)
            label.text = null
            label.contentDescription = null
            MonetUiTheme.protectForeground(label, false)
        }
        state.titleRoot.get()?.let { title ->
            val params = title.layoutParams
            if (params === state.titleParams && params.height == state.appliedTitleHeight) {
                params.height = state.titleHeight
                title.layoutParams = params
            }
        }
        header?.let { owner ->
            val params = owner.layoutParams
            if (params === state.headerParams && params.height == state.appliedHeight) {
                params.height = state.originalHeight
                owner.layoutParams = params
            }
        }
        state.maleIcon = null
        state.femaleIcon = null
        states.keys.toList().filter { states[it] === state }.forEach(states::remove)
        if (state.floating) floatingCleanup.remove(state)
    }

    fun clear() {
        var failure: Throwable? = null
        floatingCleanup.toList().forEach { state ->
            try { restoreState(state) } catch (next: Throwable) { if (failure == null) failure = next }
        }
        states.keys.toList().forEach { header ->
            if (states[header]?.floating != true) try { restore(header) }
            catch (next: Throwable) { if (failure == null) failure = next }
        }
        failure?.let { throw it }
    }
    fun empty() = states.isEmpty() && floatingCleanup.isEmpty()

    private fun statisticsText(header: ViewGroup, state: State, text: String): CharSequence {
        if (!text.startsWith("男 ")) return text
        if (state.maleIcon == null) state.maleIcon = male?.newDrawable(header.resources)?.mutate()
        if (state.femaleIcon == null) state.femaleIcon = female?.newDrawable(header.resources)?.mutate()
        val result = SpannableString(text)
        val size = dp(header, 14)
        fun insert(name: String, drawable: Drawable?) {
            val index = text.indexOf(name)
            if (index < 0 || drawable == null) return
            drawable.setBounds(0, 0, size, size)
            result.setSpan(ImageSpan(drawable, ImageSpan.ALIGN_CENTER), index + 1, index + 2,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        insert("男 ", state.maleIcon)
        insert("女 ", state.femaleIcon)
        return result
    }
    private fun dp(view: View, value: Int) = (value * view.resources.displayMetrics.density).roundToInt()
}
