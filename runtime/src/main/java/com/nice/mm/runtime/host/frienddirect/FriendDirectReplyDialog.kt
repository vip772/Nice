package com.nice.mm.runtime.host.frienddirect

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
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
    private val pickImage: () -> Unit,
    private val pickVideo: () -> Unit,
    private val dismissed: () -> Unit,
    private val clearAttachment: () -> Unit = {},
) : AutoCloseable {
    private val dialog = Dialog(activity)
    private val editor = EditText(activity)
    private val emojiPanel = LinearLayout(activity)
    private val attachmentRow = LinearLayout(activity)
    private val attachmentName = Theme.text(activity, "", 13f, Theme.foreground(activity), false)
    private val status = Theme.text(activity, "", 13f, Theme.mutedColor(activity), false)
    private val emojiButton = action("表情")
    private val imageButton = action("图片")
    private val videoButton = action("视频")
    private val removeButton = action("移除")
    private val sendButton = action("发送", primary = true)
    private val cancelButton = action("取消")
    private val emojiButtons = ArrayList<TextView>(TEXT_EMOJI.size)
    private var attachmentLabel: String? = null
    private var busyState = false
    private var pickingState = false
    private var closed = false
    private var notified = false

    init {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
            background = Theme.rounded(Theme.pageColor(activity), dp(28))
        }
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            addView(column, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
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
        listOf(emojiButton, imageButton, videoButton).forEachIndexed { index, button ->
            tools.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                if (index > 0) marginStart = dp(8)
            })
        }
        column.addView(tools, spacing(-1, -2, bottom = 8))
        emojiButton.setOnClickListener {
            if (!canEdit()) return@setOnClickListener
            if (emojiPanel.visibility == View.VISIBLE) {
                emojiPanel.visibility = View.GONE
                editor.requestFocus()
                inputMethod()?.showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
            } else {
                hideKeyboard()
                emojiPanel.visibility = View.VISIBLE
            }
            emojiButton.isSelected = emojiPanel.visibility == View.VISIBLE
        }
        imageButton.setOnClickListener { if (canEdit()) pickImage() }
        videoButton.setOnClickListener { if (canEdit()) pickVideo() }

        emojiPanel.apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = Theme.rounded(Theme.panelColor(activity), dp(14))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        TEXT_EMOJI.toList().chunked(3).forEachIndexed { rowIndex, values ->
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            values.forEachIndexed { index, value ->
                val button = action(value).apply {
                    textSize = 13f
                    contentDescription = "插入$value"
                    setOnClickListener { if (canEdit()) insertEmoji(value) }
                }
                emojiButtons.add(button)
                row.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (index > 0) marginStart = dp(8)
                })
            }
            emojiPanel.addView(row, spacing(-1, -2, top = if (rowIndex == 0) 0 else 8))
        }
        column.addView(emojiPanel, spacing(-1, -2, bottom = 8))
        column.addView(Theme.text(activity, "常用文字表情；更多表情可用输入法输入", 12f,
            Theme.mutedColor(activity), false), spacing(-1, -2, bottom = 8))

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
        val height = minOf(dp(560), (screen.heightPixels * .80f).toInt())
        Theme.prepareWindow(activity, dialog, height.toFloat() / screen.heightPixels,
            minOf(.92f, dp(560).toFloat() / screen.widthPixels))
        refreshControls()
    }

    /** Reuses the same draft and attachment label after the runtime's picker returns. */
    fun show() {
        if (!closed && !activity.isFinishing && !activity.isDestroyed && !dialog.isShowing) dialog.show()
    }

    fun busy(value: Boolean) {
        if (closed) return
        busyState = value
        if (value) { status.text = ""; status.visibility = View.GONE }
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
            emojiPanel.visibility = View.GONE
            emojiButton.isSelected = false
        }
        refreshControls()
    }

    private fun insertEmoji(value: String) {
        val draft = editor.text ?: return
        val start = editor.selectionStart.coerceIn(0, draft.length)
        val end = editor.selectionEnd.coerceIn(0, draft.length)
        val first = minOf(start, end)
        val last = maxOf(start, end)
        if (draft.length - (last - first) + value.length > MAX_TEXT_CHARS) {
            failure("文字已达到长度上限")
            return
        }
        draft.replace(first, last, value)
        editor.setSelection(first + value.length)
    }

    private fun refreshControls() {
        val enabled = canEdit()
        editor.isEnabled = enabled
        listOf(emojiButton, imageButton, videoButton, removeButton).forEach {
            it.isEnabled = enabled
            it.alpha = if (enabled) 1f else .5f
        }
        emojiButtons.forEach { it.isEnabled = enabled; it.alpha = if (enabled) 1f else .5f }
        sendButton.text = when { busyState -> "发送中…"; pickingState -> "选择中…"; else -> "发送" }
        sendButton.isEnabled = enabled && (attachmentLabel != null || !editor.text.isNullOrBlank())
        sendButton.alpha = if (sendButton.isEnabled) 1f else .5f
    }

    private fun action(label: String, primary: Boolean = false): TextView =
        Theme.pill(activity, label, if (primary) Theme.accent(activity) else Theme.cardColor(activity)).apply {
            if (!primary) setTextColor(Theme.accent(activity))
            val fill = if (primary) Theme.rounded(Theme.accent(activity), dp(14))
                else Theme.stroke(Theme.cardColor(activity), outline(), dp(14), dp(1))
            background = RippleDrawable(ColorStateList.valueOf(
                (Theme.foreground(activity) and 0x00ffffff) or 0x1a000000), fill,
                Theme.rounded(Color.WHITE, dp(14)))
        }

    private fun spacing(width: Int, height: Int, top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(width, height).apply { topMargin = dp(top); bottomMargin = dp(bottom) }

    private fun outline() = MonetUiTheme.color(activity, Role.OUTLINE, Theme.mutedColor(activity))
    private fun dp(value: Int) = Theme.dp(activity, value)
    private fun inputMethod() = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    private fun hideKeyboard() { inputMethod()?.hideSoftInputFromWindow(editor.windowToken, 0) }
    private fun canEdit() = !closed && !busyState && !pickingState && !activity.isFinishing && !activity.isDestroyed

    private fun finishDismiss() {
        closed = true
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
        private val TEXT_EMOJI = arrayOf(
            "[微笑]", "[呲牙]", "[偷笑]", "[憨笑]", "[调皮]", "[流泪]",
            "[捂脸]", "[拥抱]", "[强]", "[握手]", "[抱拳]", "[爱心]",
        )
    }
}
