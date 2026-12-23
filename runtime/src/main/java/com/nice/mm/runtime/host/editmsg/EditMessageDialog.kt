package com.nice.mm.runtime.host.editmsg

import com.nice.mm.runtime.host.ui.NiceDialogStyle
import android.app.Activity
import android.app.Dialog
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.chatrecord.ChatRecordStore
import com.nice.mm.runtime.host.monet.MonetUiTheme

/** Dialog-local Nice surface; runtime deliberately has no dependency on settings Compose UI. */
internal class EditMessageDialog(
    val activity: Activity,
    private val message: EditableChatMessage,
    private val active: () -> Boolean,
    private val save: (String, String, Boolean, (EditMessageUpdate?) -> Unit) -> Unit,
    private val dismissed: () -> Unit,
) : AutoCloseable {
    private var dialog: Dialog? = null
    private var saving = false
    private var closed = false
    fun show() {
        if (!active() || activity.isDestroyed || activity.isFinishing) return
        val foreground = color(Role.ON_SURFACE, 0xFF2D1600.toInt(), 0xFFE7E0D8.toInt())
        val muted = color(Role.ON_SURFACE_VARIANT, 0xFF725A42.toInt(), 0xFFB8AA9A.toInt())
        val accent = color(Role.PRIMARY, 0xFF8B5000.toInt(), 0xFFFFB866.toInt())
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        fun label(text: String, size: Float = 14f) = TextView(activity).apply {
            this.text = text; textSize = size; setTextColor(foreground); setPadding(0, dp(8), 0, dp(8))
        }
        content.addView(label(if (message.isTransfer) "修改转账金额" else "修改聊天记录", 20f))
        content.addView(label(message.displayText.ifBlank { "当前内容为空" }, 13f).apply { maxLines = 4; setTextColor(muted) })
        if (message.isTransfer) content.addView(label("仅修改本地显示，不改变真实转账金额或收款状态。", 12f))
        fun input(title: String, value: String, decimal: Boolean): EditText {
            content.addView(label(title))
            return EditText(activity).apply {
                setText(value); setTextColor(foreground); setHintTextColor(muted)
                inputType = if (decimal) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                setSingleLine(decimal); maxLines = if (decimal) 1 else 8
                filters = arrayOf(InputFilter.LengthFilter(ChatRecordStore.MAX_CONTENT))
                background = rounded(color(Role.SURFACE_VARIANT, 0xFFFFF7ED.toInt(), 0xFF34363A.toInt()), 12)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                content.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }
        val reply = input(if (message.isTransfer) "金额" else if (message.isQuote) "回复内容" else "消息内容", message.replyText, message.isTransfer)
        val quoted = if (message.isQuote) input("引用内容", message.quotedText, false) else null
        val status = label("", 12f); content.addView(status)
        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        content.addView(actions)
        val buttons = ArrayList<TextView>()
        fun action(title: String, perform: () -> Unit) {
            val button = label(title).apply {
                setTextColor(accent); gravity = Gravity.CENTER; setPadding(dp(12), dp(12), dp(12), dp(12))
                NiceDialogStyle.pill(this, color(Role.SURFACE_VARIANT, 0xFFFFF7ED.toInt(), 0xFF34363A.toInt()))
                minimumHeight = dp(48)
                setOnClickListener { if (!closed && !saving && active()) perform() }
            }
            buttons.add(button); actions.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
        }
        fun submit(restore: Boolean) {
            if (!restore && message.isTransfer && reply.text.toString().isBlank()) {
                status.text = "请输入金额"
                return
            }
            saving = true; reply.isEnabled = false; quoted?.isEnabled = false; buttons.forEach { it.isEnabled = false }
            save(reply.text.toString(), quoted?.text?.toString().orEmpty(), restore) { result ->
                if (!closed && active() && !activity.isDestroyed && !activity.isFinishing) {
                    if (result?.success == true) {
                        android.widget.Toast.makeText(activity, if (result.requiresReload)
                            (if (restore) "已恢复，但即时刷新通知失败" else "已保存，但即时刷新通知失败")
                            else if (restore) "已恢复" else "已修改", android.widget.Toast.LENGTH_SHORT).show()
                        close()
                    } else {
                        status.text = if (result?.conflict == true) "消息已变化，请关闭后重新打开修改"
                            else if (restore) "恢复失败，原文备份仍保留" else "修改失败，请检查输入或存储状态"
                        saving = false; reply.isEnabled = true; quoted?.isEnabled = true; buttons.forEach { it.isEnabled = true }
                    }
                }
            }
        }
        if (message.hasBackup) action("恢复") { submit(true) }
        action("取消", ::close)
        action("保存") { submit(false) }
        val scroll = ScrollView(activity).apply {
            NiceDialogStyle.panel(this, color(Role.SURFACE, 0xFFFFFBFE.toInt(), 0xFF202124.toInt()))
            addView(content, ViewGroup.LayoutParams(-1, -2))
        }
        val next = Dialog(activity)
        dialog = next
        next.setContentView(scroll)
        next.setOnDismissListener { dialog = null; closed = true; dismissed() }
        next.show()
        next.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); setGravity(Gravity.CENTER)
            val width = (activity.resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(dp(240))
            setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }
    private fun color(role: Role, light: Int, dark: Int): Int {
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val fallback = if (night) dark else light
        return MonetUiTheme.current(activity)?.color(role, fallback) ?: fallback
    }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density + .5f).toInt()
    override fun close() {
        dialog?.dismiss()
        if (dialog?.isShowing != true) { dialog = null; closed = true }
    }
}
