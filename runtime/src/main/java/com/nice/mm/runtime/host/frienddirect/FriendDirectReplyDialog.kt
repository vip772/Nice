package com.nice.mm.runtime.host.frienddirect

import com.nice.mm.runtime.host.ui.NiceDialogStyle
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.widget.FrameLayout
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisReportDialog as Theme
import com.nice.mm.runtime.host.monet.MonetUiTheme

/** Main-thread, dialog-local draft. The runtime owns attachment selection, sending and session lifetime. */
internal class FriendDirectReplyDialog(
    private val activity: Activity,
    recipientName: String,
    private val submitted: (String) -> Unit,
    private val openEmoji: () -> Unit,
    private val openAlbum: () -> Unit,
    private val dismissed: () -> Unit,
    private val clearAttachment: () -> Unit = {},
) : AutoCloseable {
    private val dialog = Dialog(activity)
    private val editor = EditText(activity)
    private val rootVerticalPadding = dp(32)
    private val footerHeight = dp(58)
    private val emojiPanelSlot = AdaptiveEmojiPanelSlot(activity, dp(260), rootVerticalPadding, footerHeight) {
        maxUsableScreenHeight()
    }
    private val attachmentRow = LinearLayout(activity)
    private val attachmentName = Theme.text(activity, "", 13f, Theme.foreground(activity), false)
    private val status = Theme.text(activity, "", 13f, Theme.mutedColor(activity), false)
    private val emojiButton = action("表情")
    private val albumButton = action("相册")
    private val removeButton = action("移除")
    private val sendButton = action("发送", primary = true)
    private val cancelButton = action("取消")
    private val scroll = AdaptiveReplyScrollView(activity, rootVerticalPadding, footerHeight) {
        maxUsableScreenHeight()
    }
    private var emojiContent: View? = null
    private var attachmentLabel: String? = null
    private var busyState = false
    private var pickingState = false
    private var closed = false
    private var notified = false

    init {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            NiceDialogStyle.panel(this, Theme.pageColor(activity))
        }
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.apply {
            isFillViewport = false
            addView(column, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        column.addView(Theme.text(activity, "快捷回复", 22f, Theme.foreground(activity), false),
            LinearLayout.LayoutParams(-1, dp(40)))
        column.addView(Theme.text(activity, "发送给：$recipientName", 15f, Theme.foreground(activity), false).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, spacing(-1, -2, bottom = 12))

        editor.apply {
            hint = "输入文字，也可使用键盘表情"
            textSize = 16f
            setTextColor(Theme.foreground(activity))
            setHintTextColor(Theme.mutedColor(activity))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_NONE
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            filters = arrayOf(InputFilter.LengthFilter(MAX_TEXT_CHARS))
            isSaveEnabled = false
            background = Theme.stroke(Theme.cardColor(activity), outline(), dp(14), dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(value: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(value: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(value: Editable?) { refreshControls() }
            })
        }
        column.addView(editor, spacing(-1, -2, bottom = 10))

        val tools = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(emojiButton, albumButton).forEachIndexed { index, button ->
            tools.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                if (index > 0) marginStart = dp(8)
            })
        }
        column.addView(tools, spacing(-1, -2, bottom = 8))
        emojiButton.setOnClickListener {
            if (canEdit()) {
                hideKeyboard()
                openEmoji()
            }
        }
        albumButton.setOnClickListener { if (canEdit()) openAlbum() }

        emojiPanelSlot.visibility = View.GONE
        column.addView(emojiPanelSlot, spacing(-1, -2, bottom = 8))


        attachmentRow.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = Theme.rounded(Theme.panelColor(activity), dp(14))
            setPadding(dp(12), dp(4), dp(4), dp(4))
        }
        attachmentName.apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        attachmentRow.addView(attachmentName, LinearLayout.LayoutParams(0, -2, 1f))
        attachmentRow.addView(removeButton, LinearLayout.LayoutParams(dp(64), dp(48)))
        removeButton.setOnClickListener { if (canEdit()) clearAttachment() }
        column.addView(attachmentRow, spacing(-1, -2, bottom = 8))
        status.apply {
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        column.addView(status, spacing(-1, -2, bottom = 8))

        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(cancelButton, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(sendButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(12) })
        root.addView(actions, spacing(-1, -2, top = 10))
        cancelButton.setOnClickListener { if (!closed) close() }
        sendButton.setOnClickListener {
            if (!canEdit()) return@setOnClickListener
            val text = editor.text?.toString().orEmpty()
            if (text.isBlank() && attachmentLabel == null) return@setOnClickListener
            busy(true)
            submitted(text)
        }

        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener { finishDismiss() }
        val screen = activity.resources.displayMetrics
        Theme.prepareWindow(activity, dialog, 1f,
            minOf(.92f, dp(560).toFloat() / screen.widthPixels))
        dialog.window?.let { window ->
            val layout = window.attributes
            layout.height = WindowManager.LayoutParams.WRAP_CONTENT
            layout.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            window.attributes = layout
        }
        refreshControls()
    }

    /** Reuses the same draft and attachment label after the runtime's picker returns. */
    fun show() {
        if (!closed && !activity.isFinishing && !activity.isDestroyed && !dialog.isShowing) dialog.show()
    }

    /** Installs the adapter's native emoji view below the tools; null removes it and reclaims its height. */
    fun emojiPanel(view: View?) {
        if (closed) return
        if (view != null && emojiContent === view) return
        val newParent = view?.parent
        if (newParent != null && newParent !is ViewGroup) return
        emojiContent?.let { old -> (old.parent as? ViewGroup)?.removeView(old) }
        emojiPanelSlot.removeAllViews()
        emojiContent = null
        if (view != null) {
            (view.parent as? ViewGroup)?.removeView(view)
            emojiPanelSlot.addView(view, FrameLayout.LayoutParams(-1, -1))
            emojiContent = view
            emojiPanelSlot.visibility = View.VISIBLE
        } else {
            emojiPanelSlot.visibility = View.GONE
        }
        emojiButton.isSelected = view != null
        emojiPanelSlot.requestLayout()
        scroll.requestLayout()
    }

    /** Inserts the given Unicode text at the current selection, or at the end if selection is unavailable. */
    fun insertTextAtSelection(text: String): Boolean {
        if (!canEdit() || text.isEmpty()) return false
        val draft = editor.text ?: return false
        val range = selectionRange(draft, allowCaretFallback = true) ?: return false
        val (first, last) = range
        if (draft.length - (last - first) + text.length > MAX_TEXT_CHARS) {
            failure("回复内容不能超过${MAX_TEXT_CHARS}个UTF-16字符")
            return false
        }
        draft.replace(first, last, text)
        editor.setSelection(first + text.length)
        return true
    }

    /** Deletes the selected range, or the complete Unicode code point before a collapsed caret. */
    fun deleteSelection(): Boolean {
        if (!canEdit()) return false
        val draft = editor.text ?: return false
        val range = selectionRange(draft, allowCaretFallback = false) ?: return false
        val (first, last) = range
        if (first != last) {
            draft.delete(first, last)
            editor.setSelection(first)
            return true
        }
        if (first <= 0) return false
        var deleteStart = first - 1
        var deleteEnd = first
        if (first < draft.length && Character.isHighSurrogate(draft[first - 1]) &&
            Character.isLowSurrogate(draft[first])) {
            deleteEnd++
        } else if (first >= 2 && Character.isHighSurrogate(draft[first - 2]) &&
            Character.isLowSurrogate(draft[first - 1])) {
            deleteStart--
        }
        draft.delete(deleteStart, deleteEnd)
        editor.setSelection(deleteStart)
        return true
    }

    fun busy(value: Boolean) {
        if (closed) return
        busyState = value
        if (value) {
            status.text = ""
            status.visibility = View.GONE
            emojiPanel(null)
        }
        refreshControls()
    }

    /** Only a short display label crosses into UI; the runtime retains the actual attachment. */
    fun attachment(label: String?) {
        if (closed) return
        attachmentLabel = label?.takeIf { it.isNotBlank() }?.take(80)
        attachmentName.text = attachmentLabel.orEmpty()
        attachmentRow.visibility = if (attachmentLabel == null) View.GONE else View.VISIBLE
        refreshControls()
    }

    /** Caller supplies a user-facing message, never an arbitrary exception or media path. */
    fun failure(message: String?) {
        if (closed) return
        val text = message.orEmpty().take(160)
        status.text = text
        status.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        if (text.isNotEmpty()) { busyState = false; pickingState = false }
        refreshControls()
    }

    fun picking(value: Boolean) {
        if (closed) return
        pickingState = value
        if (value) {
            hideKeyboard()
            emojiPanel(null)
        }
        refreshControls()
    }

    private fun selectionRange(text: Editable, allowCaretFallback: Boolean): Pair<Int, Int>? {
        val start = editor.selectionStart
        val end = editor.selectionEnd
        if (start < 0 || end < 0) return if (allowCaretFallback) text.length to text.length else null
        var first = minOf(start, end).coerceIn(0, text.length)
        var last = maxOf(start, end).coerceIn(0, text.length)
        if (first > 0 && first < text.length && Character.isHighSurrogate(text[first - 1]) &&
            Character.isLowSurrogate(text[first])) first--
        if (last > 0 && last < text.length && Character.isHighSurrogate(text[last - 1]) &&
            Character.isLowSurrogate(text[last])) last++
        return first to last
    }

    private fun refreshControls() {
        val enabled = canEdit()
        editor.isEnabled = enabled
        listOf(emojiButton, albumButton, removeButton).forEach {
            it.isEnabled = enabled
            it.alpha = if (enabled) 1f else .5f
        }
        sendButton.text = when { busyState -> "发送中…"; pickingState -> "选择中…"; else -> "发送" }
        sendButton.isEnabled = enabled && (attachmentLabel != null || !editor.text.isNullOrBlank())
        sendButton.alpha = if (sendButton.isEnabled) 1f else .5f
    }

    private fun action(label: String, primary: Boolean = false): TextView =
        Theme.pill(activity, label, if (primary) Theme.accent(activity) else Theme.cardColor(activity)).apply {
            if (!primary) setTextColor(Theme.accent(activity))
            val fill = if (primary) Theme.rounded(Theme.accent(activity), dp(48))
                else Theme.stroke(Theme.cardColor(activity), outline(), dp(48), dp(1))
            background = RippleDrawable(ColorStateList.valueOf(
                (Theme.foreground(activity) and 0x00ffffff) or 0x1a000000), fill,
                Theme.rounded(Color.WHITE, dp(48)))
            elevation = dp(2).toFloat()
        }

    private fun spacing(width: Int, height: Int, top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(width, height).apply { topMargin = dp(top); bottomMargin = dp(bottom) }

    private fun outline() = MonetUiTheme.color(activity, Role.OUTLINE, Theme.mutedColor(activity))
    private fun dp(value: Int) = Theme.dp(activity, value)
    private fun maxUsableScreenHeight(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = activity.windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(0)
        }
        val visible = Rect()
        activity.window.decorView.getWindowVisibleDisplayFrame(visible)
        return visible.height().takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
    }
    private fun inputMethod() = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    private fun hideKeyboard() { inputMethod()?.hideSoftInputFromWindow(editor.windowToken, 0) }
    private fun canEdit() = !closed && !busyState && !pickingState && !activity.isFinishing && !activity.isDestroyed

    private fun clearEmojiPanel() {
        emojiContent?.let { content -> (content.parent as? ViewGroup)?.removeView(content) }
        emojiContent = null
        emojiPanelSlot.removeAllViews()
        emojiPanelSlot.visibility = View.GONE
        emojiButton.isSelected = false
    }

    private fun finishDismiss() {
        closed = true
        clearEmojiPanel()
        editor.text?.clear()
        attachmentLabel = null
        attachmentName.text = ""
        if (!notified) { notified = true; dismissed() }
    }

    override fun close() {
        if (closed && !dialog.isShowing) return
        dialog.dismiss()
        if (!dialog.isShowing) finishDismiss()
    }

    fun cleanupComplete() = closed && !dialog.isShowing

    companion object {
        const val MAX_TEXT_CHARS = 4096
    }
}

private class AdaptiveReplyScrollView(
    context: Context,
    private val rootPaddingVertical: Int,
    private val footerHeight: Int,
    private val maxScreenHeight: () -> Int,
) : ScrollView(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = View.MeasureSpec.getMode(heightMeasureSpec)
        val parentHeight = if (mode == View.MeasureSpec.UNSPECIFIED) Int.MAX_VALUE
            else View.MeasureSpec.getSize(heightMeasureSpec)
        val parentLimit = (parentHeight - footerHeight).coerceAtLeast(0)
        val screenLimit = (maxScreenHeight() - rootPaddingVertical - footerHeight).coerceAtLeast(0)
        val heightLimit = minOf(parentLimit, screenLimit)
        super.onMeasure(widthMeasureSpec,
            View.MeasureSpec.makeMeasureSpec(heightLimit, View.MeasureSpec.AT_MOST))
    }
}

private class AdaptiveEmojiPanelSlot(
    context: Context,
    private val targetHeight: Int,
    private val rootPaddingVertical: Int,
    private val footerHeight: Int,
    private val maxScreenHeight: () -> Int,
) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = View.MeasureSpec.getMode(heightMeasureSpec)
        val parentLimit = if (mode == View.MeasureSpec.UNSPECIFIED) Int.MAX_VALUE
            else View.MeasureSpec.getSize(heightMeasureSpec)
        val windowLimit = (maxScreenHeight() - rootPaddingVertical - footerHeight).coerceAtLeast(0)
        val height = minOf(targetHeight, parentLimit, windowLimit)
        super.onMeasure(widthMeasureSpec,
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
    }
}
