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
    private class State(header: ViewGroup, titleRoot: View, label: TextView, val floating: Boolean) {
        val header = WeakReference(header)
        val titleRoot = WeakReference(titleRoot)
        val label = WeakReference(label)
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

    fun apply(header: ViewGroup, title: TextView?, text: String?, floating: Boolean) {
        if (text == null || title == null || header.height <= 0) { restore(header); return }
        var titleRoot: View = title
        repeat(48) {
            if (titleRoot.parent === header) return@repeat
            titleRoot = titleRoot.parent as? View ?: run { restore(header); return }
        }
        if (titleRoot.parent !== header) { restore(header); return }
        val previous = states[header]
        if (previous != null && (previous.titleRoot.get() !== titleRoot || previous.floating != floating ||
                previous.headerParams !== header.layoutParams || previous.titleParams !== titleRoot.layoutParams)) restore(header)
        val state = states[header] ?: run {
            check(states.size < S.MAX_SURFACES) { "Group statistics surface capacity exceeded" }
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
            State(header, titleRoot, label, floating).also {
                // Keep cleanup debt before the first setter/addView, including a partial failure.
                states[header] = it
                it.appliedTitleHeight = it.baseHeight
                val params = titleRoot.layoutParams
                params.height = it.appliedTitleHeight
                titleRoot.layoutParams = params
                header.addView(label, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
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
        val top = bottom + dp(header, 3)
        val params = label.layoutParams as FrameLayout.LayoutParams
        if (params.topMargin != top) { params.topMargin = top; label.layoutParams = params }
        state.requestedHeight = maxOf(state.baseHeight, top + state.measuredHeight)
        if (header.layoutParams.height != state.requestedHeight) {
            state.appliedHeight = state.requestedHeight
            header.layoutParams.height = state.appliedHeight
            header.layoutParams = header.layoutParams
        }
        if (label.visibility != View.VISIBLE) label.visibility = View.VISIBLE
        if (header.getChildAt(header.childCount - 1) !== label) label.bringToFront()
    }

    fun requestedHeight(header: View): Int = (header as? ViewGroup)?.let { states[it]?.requestedHeight } ?: 0

    /** Compare before restoring. An exception leaves this exact record available for retry. */
    fun restore(header: ViewGroup) {
        val state = states[header] ?: return
        val label = state.label.get()
        if (label != null) {
            if (label.parent === header) header.removeView(label)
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
        val params = header.layoutParams
        if (params === state.headerParams && params.height == state.appliedHeight) {
            params.height = state.originalHeight
            header.layoutParams = params
        }
        state.maleIcon = null
        state.femaleIcon = null
        states.remove(header)
    }

    fun clear() {
        var failure: Throwable? = null
        states.keys.toList().forEach { header ->
            try { restore(header) } catch (next: Throwable) { if (failure == null) failure = next }
        }
        failure?.let { throw it }
    }
    fun empty() = states.isEmpty()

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
