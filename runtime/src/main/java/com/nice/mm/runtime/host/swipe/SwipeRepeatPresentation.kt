package com.nice.mm.runtime.host.swipe

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme

/** Nice theme presentation with the source fingerprint geometry and guarded confirmation. */
internal object SwipeRepeatPresentation {
    private fun themeColor(context: Context, dark: Boolean, role: String): Int {
        val original = originalColor(context, dark, role)
        val mappedRole = when (role) {
            "onPrimary" -> Role.ON_PRIMARY
            "container" -> Role.PRIMARY_CONTAINER
            "secondary" -> Role.SECONDARY
            else -> Role.PRIMARY
        }
        return MonetUiTheme.color(context, mappedRole, original)
    }

    private fun originalColor(context: Context, dark: Boolean, role: String): Int {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val (palette, lightTone, darkTone) = when (role) {
                "onPrimary" -> Triple("accent1", 0, 800)
                "container" -> Triple("accent1", 100, 700)
                "secondary" -> Triple("accent2", 700, 200)
                else -> Triple("accent1", 600, 200)
            }
            val id = context.resources.getIdentifier("system_${palette}_${if (dark) darkTone else lightTone}", "color", "android")
            if (id != 0) return context.resources.getColor(id, context.theme)
        }
        return when (role) {
            "onPrimary" -> if (dark) 0xFF4A2800.toInt() else Color.WHITE
            "container" -> if (dark) 0xFF693C00.toInt() else 0xFFFFDDB6.toInt()
            "secondary" -> if (dark) 0xFFE1C1A3.toInt() else 0xFF725A42.toInt()
            else -> if (dark) 0xFFFFB866.toInt() else 0xFF8B5000.toInt()
        }
    }
    private fun night(context: Context) = context.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
    fun fingerprint(context: Activity, confirm: () -> Unit): AlertDialog {
        val root = FingerprintOverlay(context)
        val button = FingerprintView(context)
        val size = (64 * context.resources.displayMetrics.density + 0.5f).toInt()
        root.addView(button, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        val dialog = AlertDialog.Builder(context).create()
        dialog.setOnShowListener {
            dialog.setContentView(root, android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT))
            styleFingerprint(dialog)
        }
        root.setOnClickListener { dialog.cancel() }
        button.setOnClickListener {
            if (dialog.isShowing) {
                dialog.dismiss()
                confirm()
            }
        }
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        return dialog
    }

    fun styleFingerprint(dialog: AlertDialog) {
        val window = dialog.window ?: return
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.decorView.setPadding(0, 0, 0, 0)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
    }

    /** Positions above the native input row, independently of any optional toolbar feature. */
    private class FingerprintOverlay(private val activity: Activity) : FrameLayout(activity) {
        private fun footer(view: View): View? {
            if (view.visibility != View.VISIBLE || !view.isShown) return null
            if (view.javaClass.name == "com.tencent.mm.pluginsdk.ui.chat.ChatFooter") return view
            if (view is ViewGroup) for (index in 0 until view.childCount) {
                footer(view.getChildAt(index))?.let { return it }
            }
            return null
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            val decor = activity.window.decorView
            val anchor = footer(decor)
            val origin = IntArray(2)
            getLocationOnScreen(origin)
            val location = IntArray(2)
            anchor?.getLocationOnScreen(location)
            val anchorTop = if (anchor != null) location[1] - origin[1] else height
            val gap = (100 * resources.displayMetrics.density + 0.5f).toInt()
            val button = getChildAt(0)
            val y = (anchorTop - gap - button.measuredHeight).coerceAtLeast(paddingTop)
            val x = (width - button.measuredWidth) / 2
            button.layout(x, y, x + button.measuredWidth, y + button.measuredHeight)
        }
    }

    /** Local vector strokes, with no bitmap cache, animation, sensor or authentication. */
    private class FingerprintView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            val dark = night(context)
            val original = originalColor(context, dark, "onPrimary")
            val preferred = themeColor(context, dark, "onPrimary")
            val primary = themeColor(context, dark, "primary")
            val secondary = themeColor(context, dark, "secondary")
            val primaryText = MonetUiTheme.readable(preferred, original, primary, originalColor(context, dark, "primary"))
            color = MonetUiTheme.readable(primaryText, original, secondary, originalColor(context, dark, "secondary"))
            style = Paint.Style.STROKE
            strokeWidth = 1.25f
            strokeCap = Paint.Cap.ROUND
        }
        private val ridges = List(6) { index ->
            val inset = index * 3f
            Path().apply {
                moveTo(10f + inset, 38f)
                cubicTo(4f + inset, 2f + inset, 59f - inset, 2f + inset, 54f - inset, 34f)
                cubicTo(54f - inset, 43f, 48f - inset, 51f, 45f - inset, 53f)
            }
        }
        private val center = Path().apply {
            moveTo(31f, 30f)
            cubicTo(35f, 40f, 29f, 50f, 25f, 54f)
            moveTo(23f, 37f)
            cubicTo(24f, 44f, 20f, 49f, 17f, 51f)
            moveTo(16f, 40f)
            cubicTo(16f, 44f, 13f, 47f, 12f, 48f)
        }
        init {
            contentDescription = "确认复读"
            elevation = 3f * resources.displayMetrics.density
            isClickable = true
            isFocusable = true
            val fill = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(themeColor(context, night(context), "primary"),
                    themeColor(context, night(context), "secondary"))).apply {
                shape = GradientDrawable.OVAL
                setStroke((3 * resources.displayMetrics.density + 0.5f).toInt(), themeColor(context, night(context), "container"))
            }
            val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), fill, mask)
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val checkpoint = canvas.save()
            canvas.scale(width / 64f, height / 64f)
            ridges.forEach { canvas.drawPath(it, paint) }
            canvas.drawPath(center, paint)
            canvas.restoreToCount(checkpoint)
        }
    }
}
