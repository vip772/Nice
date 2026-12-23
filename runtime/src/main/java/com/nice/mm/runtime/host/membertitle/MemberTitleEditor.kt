package com.nice.mm.runtime.host.membertitle

import com.nice.mm.runtime.host.ui.NiceDialogStyle
import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.core.membertitle.MemberTitleEntries
import com.nice.mm.core.membertitle.MemberTitleModel
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** Nice-themed, dialog-local editor for one validated group member override. */
internal class MemberTitleEditor(
    activity: Activity,
    before: MemberTitleEntries.Entry?,
    private val member: String,
    private val roleLabel: String,
    private val isActive: () -> Boolean,
    private val save: (title: String, color: String, textColor: String, done: (Boolean, String?) -> Unit) -> Unit,
) : AutoCloseable {
    private val activityRef = WeakReference(activity)
    val activity: Activity?
        get() = activityRef.get()
    private val main = Handler(Looper.getMainLooper())
    private val closeRequested = AtomicBoolean()
    @Volatile private var closed = false
    private var cleanupFailure: Throwable? = null
    private var rootDialog: Dialog? = null
    private var colorDialog: Dialog? = null
    private var titleDraft = before?.title().orEmpty()
    private var backgroundDraft = before?.color().orEmpty()
    private var foregroundDraft = before?.textColor().orEmpty()
    private var saving = false
    private var statusView: TextView? = null
    private var saveButton: TextView? = null
    private var resetButton: TextView? = null

    fun show() {
        checkMainThread()
        if (closed || rootDialog != null || !usableActivity()) return
        val activity = activityRef.get() ?: return
        val dialog = Dialog(activity)
        rootDialog = dialog
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnCancelListener {
            closed = true
            closeRequested.set(true)
            main.post { closeViews(propagate = false) }
        }
        dialog.setOnDismissListener {
            if (rootDialog === dialog && !dialog.isShowing) rootDialog = null
            closed = true
            closeRequested.set(true)
            colorDialog?.let { child ->
                try {
                    child.dismiss()
                    if (!child.isShowing && colorDialog === child) colorDialog = null
                } catch (failure: Throwable) {
                    cleanupFailure = cleanupFailure ?: failure
                }
            }
            clearReleasedReferences()
            if (colorDialog != null) main.post { closeViews(propagate = false) }
        }

        val dark = isNight(activity)
        val surface = color(activity, dark, "surface")
        val foreground = color(activity, dark, "onSurface")
        val muted = color(activity, dark, "muted")
        val accent = color(activity, dark, "primary")
        val root = FrameLayout(activity).apply {
            setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12))
        }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 12))
            NiceDialogStyle.panel(this, surface)
        }
        root.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER,
        ))
        val scroll = ScrollView(activity).apply { isFillViewport = false }
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        content.addView(label(activity, "设置群员头衔", 20f, foreground, true), bottom(8, activity))
        content.addView(label(activity, "$member · $roleLabel", 13f, muted, false), bottom(12, activity))

        content.addView(label(activity, "头衔名称", 14f, foreground, true), bottom(6, activity))
        val titleInput = EditText(activity).apply {
            setText(titleDraft)
            hint = "留空使用群主/管理员/群员默认名称"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setTextColor(foreground)
            setHintTextColor(muted)
            background = rounded(color(activity, dark, "input"), dp(activity, 12))
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            filters = arrayOf(android.text.InputFilter.LengthFilter(MemberTitleModel.MAX_TITLE_LENGTH))
        }
        titleInput.addTextChangedListener(watcher {
            if (canUseRoot()) titleDraft = MemberTitleModel.cleanTitle(it)
        })
        content.addView(titleInput, bottom(12, activity))
        content.addView(colorRow(activity, "头衔背景", backgroundDraft, muted, accent) {
            openColorEditor(true, backgroundDraft)
        }, bottom(8, activity))
        content.addView(colorRow(activity, "头衔文字", foregroundDraft, muted, accent) {
            openColorEditor(false, foregroundDraft)
        }, bottom(8, activity))
        val status = label(activity, "", 12f, muted, false)
        statusView = status
        content.addView(status, bottom(4, activity))

        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val cancel = actionButton(activity, "取消", muted).apply { setOnClickListener { requestClose() } }
        val reset = actionButton(activity, "重置", accent).apply {
            resetButton = this
            setOnClickListener { submit("", "", "", reset = true) }
        }
        val submit = actionButton(activity, "保存", accent).apply {
            saveButton = this
            setOnClickListener {
                val title = titleInput.text?.toString().orEmpty()
                submit(MemberTitleModel.cleanTitle(title), backgroundDraft, foregroundDraft, reset = false)
            }
        }
        listOf(cancel, reset, submit).forEachIndexed { index, button ->
            actions.addView(button, LinearLayout.LayoutParams(0, dp(activity, 48), 1f).apply {
                if (index > 0) marginStart = dp(activity, 8)
            })
        }
        card.addView(actions, LinearLayout.LayoutParams(-1, dp(activity, 48)).apply {
            topMargin = dp(activity, 8)
        })

        dialog.setContentView(root)
        prepareWindow(dialog, activity, maxWidthDp = 560, heightFraction = .78f)
        dialog.show()
        if (!isActive()) requestClose()
    }

    private fun openColorEditor(background: Boolean, current: String) {
        if (!canUseRoot() || colorDialog?.isShowing == true) return
        val activity = activityRef.get() ?: return
        val dark = isNight(activity)
        val defaultColor = when {
            !background -> Color.WHITE
            roleLabel.contains("群主") -> 0xFFF59E0B.toInt()
            roleLabel.contains("管理员") -> 0xFF22C55E.toInt()
            else -> 0xFF64748B.toInt()
        }
        val parsed = MemberTitleModel.parseColorSpec(current)
        val dialog = Dialog(activity)
        colorDialog = dialog
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener {
            if (!dialog.isShowing && colorDialog === dialog) colorDialog = null
            clearReleasedReferences()
        }

        var gradient = parsed?.isGradient() == true
        var selectedStop = 0
        var firstColor = parsed?.startColor() ?: defaultColor
        var secondColor = parsed?.endColor() ?: firstColor
        var syncing = false
        val surface = color(activity, dark, "surface")
        val foreground = color(activity, dark, "onSurface")
        val muted = color(activity, dark, "muted")
        val accent = color(activity, dark, "primary")
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 12))
        }
        root.addView(label(activity, if (background) "头衔背景颜色" else "头衔文字颜色", 18f, foreground, true), bottom(6, activity))
        val hint = label(activity, "可选择 ARGB 色彩；渐变为水平过渡。", 12f, muted, false)
        root.addView(hint, bottom(8, activity))
        val preview = View(activity).apply { setBackground(rounded(firstColor, dp(activity, 12))) }
        root.addView(preview, LinearLayout.LayoutParams(-1, dp(activity, 40)).apply { bottomMargin = dp(activity, 8) })

        val gradientSwitch = Switch(activity).apply {
            text = "使用渐变色"
            isChecked = gradient
            setTextColor(foreground)
            buttonTintList = ColorStateList.valueOf(accent)
        }
        root.addView(gradientSwitch, bottom(6, activity))
        val stops = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val startButton = actionButton(activity, "起始颜色", accent)
        val endButton = actionButton(activity, "结束颜色", accent)
        stops.addView(startButton, LinearLayout.LayoutParams(0, dp(activity, 48), 1f))
        stops.addView(endButton, LinearLayout.LayoutParams(0, dp(activity, 48), 1f).apply { marginStart = dp(activity, 8) })
        root.addView(stops, bottom(6, activity))

        val hex = EditText(activity).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            filters = arrayOf(android.text.InputFilter.LengthFilter(9))
            setHint("#AARRGGBB")
            setTextColor(foreground)
            setHintTextColor(muted)
            setBackground(rounded(color(activity, dark, "input"), dp(activity, 12)))
            setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8))
        }
        root.addView(label(activity, "当前色值", 13f, foreground, true), bottom(4, activity))
        root.addView(hex, bottom(8, activity))
        val bars = ArrayList<SeekBar>(4)
        val barLabels = arrayOf("透明度 A", "红色 R", "绿色 G", "蓝色 B")
        for (index in 0..3) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
            }
            row.addView(label(activity, barLabels[index], 12f, muted, false))
            val seek = SeekBar(activity).apply {
                max = 255
                progressTintList = ColorStateList.valueOf(accent)
                thumbTintList = ColorStateList.valueOf(accent)
            }
            bars += seek
            row.addView(seek, LinearLayout.LayoutParams(-1, dp(activity, 48)))
            root.addView(row, bottom(2, activity))
        }

        fun chosenColor(): Int = if (selectedStop == 0) firstColor else secondColor
        fun setChosenColor(value: Int) {
            if (selectedStop == 0) firstColor = value else secondColor = value
        }
        fun syncColorControls() {
            val chosen = chosenColor()
            syncing = true
            hex.setText(String.format(Locale.ROOT, "#%08X", chosen))
            bars.forEachIndexed { index, seek ->
                val component = when (index) {
                    0 -> Color.alpha(chosen)
                    1 -> Color.red(chosen)
                    2 -> Color.green(chosen)
                    else -> Color.blue(chosen)
                }
                seek.progress = component
            }
            syncing = false
            preview.background = if (gradient) {
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(firstColor, secondColor)).apply {
                    cornerRadius = dp(activity, 12).toFloat()
                }
            } else rounded(firstColor, dp(activity, 12))
            endButton.visibility = if (gradient) View.VISIBLE else View.INVISIBLE
            endButton.isEnabled = gradient
        }
        fun acceptHex(raw: String) {
            if (!syncing && canUseChild(dialog) && raw.matches(ARGB_REGEX)) {
                runCatching { Color.parseColor(raw) }.getOrNull()?.let(::setChosenColor)
                syncColorControls()
            }
        }
        fun selectStop(index: Int) {
            selectedStop = index
            startButton.alpha = if (index == 0) 1f else .65f
            endButton.alpha = if (index == 1) 1f else .65f
            syncColorControls()
        }
        startButton.setOnClickListener { if (canUseChild(dialog)) selectStop(0) }
        endButton.setOnClickListener { if (canUseChild(dialog) && gradient) selectStop(1) }
        gradientSwitch.setOnCheckedChangeListener { _, checked ->
            if (!canUseChild(dialog)) return@setOnCheckedChangeListener
            gradient = checked
            if (!gradient) secondColor = firstColor
            syncColorControls()
        }
        bars.forEachIndexed { index, seek ->
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (syncing || !canUseChild(dialog)) return
                    val old = chosenColor()
                    val next = when (index) {
                        0 -> Color.argb(progress, Color.red(old), Color.green(old), Color.blue(old))
                        1 -> Color.argb(Color.alpha(old), progress, Color.green(old), Color.blue(old))
                        2 -> Color.argb(Color.alpha(old), Color.red(old), progress, Color.blue(old))
                        else -> Color.argb(Color.alpha(old), Color.red(old), Color.green(old), progress)
                    }
                    setChosenColor(next)
                    syncColorControls()
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        hex.addTextChangedListener(watcher(::acceptHex))
        selectStop(0)

        val buttons = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val cancel = actionButton(activity, "取消", muted).apply { setOnClickListener { if (canUseChild(dialog)) dialog.dismiss() } }
        val saveColor = actionButton(activity, "确定", accent).apply {
            setOnClickListener {
                if (!canUseChild(dialog)) return@setOnClickListener
                val spec = if (gradient) MemberTitleModel.ColorSpec(firstColor, secondColor).toConfigString()
                    else MemberTitleModel.ColorSpec(firstColor, firstColor).toConfigString()
                if (background) backgroundDraft = spec else foregroundDraft = spec
                updateColorRow(background, spec)
                dialog.dismiss()
            }
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0, dp(activity, 48), 1f))
        buttons.addView(saveColor, LinearLayout.LayoutParams(0, dp(activity, 48), 1f).apply { marginStart = dp(activity, 8) })
        root.addView(buttons, LinearLayout.LayoutParams(-1, dp(activity, 48)).apply { topMargin = dp(activity, 8) })
        val colorScroll = ScrollView(activity).apply {
            NiceDialogStyle.panel(this, surface)
            isFillViewport = false
            addView(root, android.view.ViewGroup.LayoutParams(-1, -2))
        }
        dialog.setContentView(colorScroll)
        prepareWindow(dialog, activity, maxWidthDp = 520, heightFraction = .78f)
        dialog.show()
    }

    private var backgroundRowValue: TextView? = null
    private var foregroundRowValue: TextView? = null

    private fun colorRow(
        activity: Activity,
        title: String,
        value: String,
        muted: Int,
        accent: Int,
        open: (String) -> Unit,
    ): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(activity, 52)
            setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 8), dp(activity, 4))
            background = stroke(color(activity, isNight(activity), "card"), accent, dp(activity, 14), dp(activity, 1))
            isClickable = true
            isFocusable = true
        }
        val name = label(activity, title, 14f, color(activity, isNight(activity), "onSurface"), true)
        row.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
        val valueText = label(activity, displayColor(value), 12f, muted, false).apply { maxLines = 1 }
        row.addView(valueText, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(activity, 8) })
        if (title == "头衔背景") backgroundRowValue = valueText else foregroundRowValue = valueText
        row.setOnClickListener { if (canUseRoot()) open(value) }
        return row
    }

    private fun updateColorRow(background: Boolean, value: String) {
        val target = if (background) backgroundRowValue else foregroundRowValue
        target?.text = displayColor(value)
    }

    private fun submit(title: String, color: String, textColor: String, reset: Boolean) {
        if (!canUseRoot() || saving) return
        saving = true
        setButtonsEnabled(false)
        setStatus(if (reset) "正在重置…" else "正在保存…")
        val normalizedTitle = MemberTitleModel.cleanTitle(title)
        val normalizedColor = MemberTitleModel.cleanColorSpec(color)
        val normalizedTextColor = MemberTitleModel.cleanColorSpec(textColor)
        try {
            save(normalizedTitle, normalizedColor, normalizedTextColor) { success, error ->
                val complete = {
                    if (canUseRoot()) {
                        saving = false
                        setButtonsEnabled(true)
                        if (success) requestClose()
                        else setStatus(error?.take(240)?.ifBlank { null } ?: "保存失败，请重试。")
                    }
                }
                if (Looper.myLooper() == Looper.getMainLooper()) complete() else main.post(complete)
            }
        } catch (_: RuntimeException) {
            if (canUseRoot()) {
                saving = false
                setButtonsEnabled(true)
                setStatus("保存失败，请重试。")
            }
        }
    }

    private fun canUseRoot(): Boolean = !closed && !closeRequested.get() && isActive() && usableActivity() && rootDialog?.isShowing == true
    private fun canUseChild(dialog: Dialog): Boolean = canUseRoot() && colorDialog === dialog && dialog.isShowing
    private fun usableActivity(): Boolean = activityRef.get()?.let { !it.isFinishing && !it.isDestroyed } == true && isActive()

    private fun requestClose(propagate: Boolean = false) {
        closed = true
        closeRequested.set(true)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            closeViews(propagate)
        } else if (!main.post { closeViews(propagate = false) } && propagate) {
            throw IllegalStateException("Member title dialog cleanup dispatch rejected")
        }
    }

    override fun close() = requestClose(propagate = true)

    private fun closeViews(propagate: Boolean) {
        checkMainThread()
        var failure: Throwable? = null
        cleanupFailure = null
        val child = colorDialog
        if (child != null) {
            try {
                child.dismiss()
                if (!child.isShowing && colorDialog === child) colorDialog = null
                else if (failure == null) failure = IllegalStateException("Member title color dialog remains showing")
            } catch (error: Throwable) {
                if (!child.isShowing && colorDialog === child) colorDialog = null
                else if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        val root = rootDialog
        if (root != null) {
            try {
                root.dismiss()
                if (!root.isShowing && rootDialog === root) rootDialog = null
                else if (failure == null) failure = IllegalStateException("Member title dialog remains showing")
            } catch (error: Throwable) {
                if (!root.isShowing && rootDialog === root) rootDialog = null
                else if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        if (rootDialog == null && colorDialog == null) {
            cleanupFailure = null
            failure = null
        } else if (failure == null) failure = cleanupFailure
        if (failure != null) cleanupFailure = failure
        clearReleasedReferences()
        if (propagate && failure != null) throw IllegalStateException("Member title dialog cleanup failed", failure)
    }

    private fun clearReleasedReferences() {
        if (!closed || rootDialog != null || colorDialog != null) return
        backgroundRowValue = null
        foregroundRowValue = null
        statusView = null
        saveButton = null
        resetButton = null
        activityRef.clear()
    }

    private fun setStatus(value: String) { if (canUseRoot()) statusView?.text = value }
    private fun setButtonsEnabled(value: Boolean) {
        saveButton?.isEnabled = value && isActive()
        resetButton?.isEnabled = value && isActive()
    }

    private fun displayColor(value: String): String = value.ifBlank { "跟随角色默认" }

    private fun label(activity: Activity, value: String, sizeSp: Float, color: Int, bold: Boolean): TextView =
        TextView(activity).apply {
            text = value
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun actionButton(activity: Activity, text: String, tint: Int): TextView =
        TextView(activity).apply {
            this.text = text
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(tint)
            isClickable = true
            isFocusable = true
            background = ripple(activity, tint, dp(activity, 48))
            elevation = dp(activity, 2).toFloat()
        }

    private fun color(activity: Activity, dark: Boolean, role: String): Int {
        val original = originalColor(activity, dark, role)
        val colors = MonetUiTheme.current(activity) ?: return original
        val semantic = when (role) {
            "surface" -> Role.SURFACE
            "card", "input" -> Role.SURFACE_VARIANT
            "onSurface" -> Role.ON_SURFACE
            "muted" -> Role.ON_SURFACE_VARIANT
            "container" -> Role.PRIMARY_CONTAINER
            else -> Role.PRIMARY
        }
        val preferred = colors.color(semantic, original)
        if (role != "onSurface" && role != "muted" && role != "primary") return preferred
        val backing = originalColor(activity, dark, "surface")
        return MonetUiTheme.readable(preferred, original, colors.color(Role.SURFACE, backing), backing)
    }

    private fun originalColor(activity: Activity, dark: Boolean, role: String): Int {
        if (Build.VERSION.SDK_INT >= 31) {
            val resource = when (role) {
                "surface" -> "system_neutral1_${if (dark) 900 else 50}"
                "card" -> "system_neutral1_${if (dark) 800 else 100}"
                "onSurface" -> "system_neutral1_${if (dark) 100 else 900}"
                "muted" -> "system_neutral2_${if (dark) 200 else 700}"
                "input" -> "system_neutral1_${if (dark) 700 else 50}"
                "container" -> "system_accent1_${if (dark) 700 else 100}"
                else -> "system_accent1_${if (dark) 200 else 600}"
            }
            val id = activity.resources.getIdentifier(resource, "color", "android")
            if (id != 0) runCatching { activity.getColor(id) }.getOrNull()?.let { return it }
        }
        return when (role) {
            "surface" -> if (dark) 0xFF202124.toInt() else 0xFFFFFBFE.toInt()
            "card" -> if (dark) 0xFF2B2D30.toInt() else 0xFFFFF7ED.toInt()
            "onSurface" -> if (dark) 0xFFE7E0D8.toInt() else 0xFF2D1600.toInt()
            "muted" -> if (dark) 0xFFB8AA9A.toInt() else 0xFF725A42.toInt()
            "input" -> if (dark) 0xFF34363A.toInt() else 0xFFFFFDF9.toInt()
            "container" -> if (dark) 0xFF693C00.toInt() else 0xFFFFDDB6.toInt()
            else -> if (dark) 0xFFFFB866.toInt() else 0xFF8B5000.toInt()
        }
    }

    private fun ripple(activity: Activity, tint: Int, radius: Int) =
        android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf((tint and 0x00FFFFFF) or 0x22000000),
            rounded(Color.TRANSPARENT, radius),
            null,
        )

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun stroke(fill: Int, line: Int, radius: Int, width: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius.toFloat()
        setStroke(width, line)
    }

    private fun prepareWindow(dialog: Dialog, activity: Activity, maxWidthDp: Int, heightFraction: Float) {
        val metrics = activity.resources.displayMetrics
        val availableWidth = (metrics.widthPixels - dp(activity, 32)).coerceAtLeast(dp(activity, 1))
        val width = availableWidth.coerceAtMost(dp(activity, maxWidthDp))
        val availableHeight = (metrics.heightPixels - dp(activity, 48)).coerceAtLeast(dp(activity, 1))
        val desiredHeight = (availableHeight * heightFraction).roundToInt()
        val height = desiredHeight.coerceAtMost(availableHeight)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            decorView.setPadding(0, 0, 0, 0)
            setDimAmount(.28f)
            setGravity(Gravity.CENTER)
            attributes = attributes.apply { windowAnimations = 0 }
            setLayout(width, height)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
    }

    private fun bottom(marginDp: Int, activity: Activity) =
        LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(activity, marginDp) }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density + .5f).toInt()

    private fun watcher(onChanged: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = onChanged(s?.toString().orEmpty())
        override fun afterTextChanged(s: Editable?) = Unit
    }

    private fun isNight(activity: Activity): Boolean = activity.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Member title editor UI requires main thread" }
    }

    companion object {
        private val ARGB_REGEX = Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
    }
}
