package com.nice.mm.runtime.host.conversationanalysis

import com.nice.mm.runtime.host.ui.NiceDialogStyle
import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Dialog-local selection; filtering never changes selection and dismissal permanently closes the callback gate. */
internal class AnalysisRecipientPicker(
    private val activity: Activity,
    private val recipients: List<Pair<String, String>>,
    private val usable: () -> Boolean,
    private val dismissed: (Dialog) -> Unit,
    private val send: (List<String>) -> Unit,
) {
    private val selected = linkedSetOf<String>()
    private var closed = false
    private var submitted = false

    fun show(): Dialog {
        require(recipients.size <= MAX_ROWS && recipients.distinctBy { it.first }.size == recipients.size)
        val style = ConversationAnalysisReportDialog
        val dialog = Dialog(activity)
        dialog.setOnDismissListener {
            closed = true
            selected.clear()
            dismissed(dialog)
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            NiceDialogStyle.panel(this, style.pageColor(activity))
        }
        root.addView(style.text(activity, "选择好友或群聊（最多 9 个）", 18f, style.foreground(activity), true),
            LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        root.addView(style.text(activity, "当前群优先，最多列出 200 个群聊与 200 位微信好友。", 12f, style.mutedColor(activity), false),
            LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        val search = EditText(activity).apply {
            hint = "搜索好友或群聊"
            setSingleLine(true)
            setTextColor(style.foreground(activity))
            setHintTextColor(style.mutedColor(activity))
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val list = ScrollView(activity).apply { addView(rows) }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        val entries = recipients.map { (id, label) ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                // Keep the checkbox at the physical right edge even in an RTL locale.
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(dp(12), dp(6), dp(4), dp(6))
                background = style.stroke(style.cardColor(activity), style.accent(activity), dp(14), dp(1))
                contentDescription = label
            }
            val name = style.text(activity, label, 15f, style.foreground(activity), false).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            row.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(8)
            })
            val checkbox = CheckBox(activity).apply {
                text = ""
                contentDescription = "选择 $label"
                isChecked = false
                // Keep the 48dp layout and row touch target; only reduce the checkbox drawing.
                scaleX = CHECKBOX_VISUAL_SCALE
                scaleY = CHECKBOX_VISUAL_SCALE
                buttonTintList = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(style.accent(activity), style.mutedColor(activity)),
                )
            }
            row.addView(checkbox, LinearLayout.LayoutParams(dp(48), dp(48)))
            checkbox.setOnCheckedChangeListener { _, checked ->
                if (!canUse()) {
                    if (checked) checkbox.isChecked = false
                    return@setOnCheckedChangeListener
                }
                if (checked) {
                    if (selected.size >= MAX_SELECTED) {
                        checkbox.isChecked = false
                        Toast.makeText(activity, "最多选择 9 个收件人。", Toast.LENGTH_SHORT).show()
                    } else selected.add(id)
                } else selected.remove(id)
            }
            row.setOnClickListener { if (canUse()) checkbox.isChecked = !checkbox.isChecked }
            rows.addView(row, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
            Triple(id, label, row)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!canUse()) return
                val filter = s?.toString().orEmpty().trim()
                entries.forEach { (id, label, row) ->
                    row.visibility = if (label.contains(filter, true) || id.contains(filter, true)) View.VISIBLE else View.GONE
                }
            }
        })
        val buttons = LinearLayout(activity).apply { gravity = Gravity.CENTER }
        buttons.addView(style.pill(activity, "取消", style.mutedColor(activity)).apply {
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(8) })
        buttons.addView(style.pill(activity, "发送", style.accent(activity)).apply {
            setOnClickListener {
                if (!canUse()) return@setOnClickListener
                if (selected.isEmpty()) {
                    Toast.makeText(activity, "请选择好友或群聊。", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                submitted = true
                isEnabled = false
                val targets = selected.toList()
                dialog.dismiss()
                send(targets)
            }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(buttons, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        dialog.setContentView(root)
        style.prepareWindow(activity, dialog, .84f, .92f)
        dialog.show()
        return dialog
    }

    private fun canUse() = !closed && !submitted && !activity.isFinishing && !activity.isDestroyed && usable()
    private fun dp(value: Int) = ConversationAnalysisReportDialog.dp(activity, value)

    companion object {
        private const val CHECKBOX_VISUAL_SCALE = 0.6f
        const val MAX_ROWS = 400
        const val MAX_SELECTED = 9
    }
}
