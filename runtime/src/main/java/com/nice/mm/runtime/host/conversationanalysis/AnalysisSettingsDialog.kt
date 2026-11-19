package com.nice.mm.runtime.host.conversationanalysis

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.ConversationAnalysisSettings as S
import com.nice.mm.runtime.config.AnalysisConfigProtocol
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisReportDialog as Style
import java.util.concurrent.RejectedExecutionException

/** In-host child dialog; drafts stay local until Save, and secrets never enter portable backups. */
internal class AnalysisSettingsDialog(
    private val activity: Activity,
    private val host: AnalysisHostApi,
) {
    private val main = Handler(Looper.getMainLooper())
    private val tasks = AnalysisExecutor(host.feature, 1)
    private val requests = AnalysisSettingsRequests(host)
    private val dialog = Dialog(activity)
    private val original = ConversationAnalysisRuntimeConfig.snapshot()
    private val draft = Bundle(original)
    private var profile = draft.getInt(S.ACTIVE_PROFILE.id(), 1).coerceIn(1, 2)
    private var window = draft.getString(S.CONTEXT_WINDOW.id(), "128k").orEmpty()
    private var closed = false
    private var busy = false
    private var saving = false
    private lateinit var cancelButton: TextView
    private lateinit var cancelRequestButton: TextView
    private var popup: PopupWindow? = null
    private val controls = ArrayList<View>()
    private val inputs = ArrayList<EditText>()
    private val status = Style.text(activity, "", 13f, Style.mutedColor(activity), false)
    private val profileChoice = Style.text(activity, "", 15f, Style.foreground(activity), true)
    private val capacityChoice = Style.text(activity, "", 15f, Style.foreground(activity), true)
    private val sample = EditText(activity)

    fun show(dismissed: (Dialog) -> Unit): Dialog {
        val root =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(16), dp(18), dp(16))
                background = Style.rounded(Style.pageColor(activity), dp(24))
            }
        root.addView(
            Style.text(activity, "AI 总结设置", 21f, Style.foreground(activity), true),
            layout(42),
        )
        val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply { addView(body) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        choice(body, profileChoice) {
            if (flush())
                dropdown(
                    profileChoice,
                    (1..2).map { "方案 $it · ${draft.getString(S.profile(it)[0].id()).orEmpty()}" },
                    profile - 1,
                ) { index ->
                    profile = index + 1
                    draft.putInt(S.ACTIVE_PROFILE.id(), profile)
                    populate()
                }
        }
        listOf("方案名称", "API 地址", "API 路径", "API 密钥", "模型名称").forEachIndexed { index, title ->
            body.addView(
                Style.text(activity, title, 13f, Style.mutedColor(activity), true),
                layout(28),
            )
            val input =
                EditText(activity).apply {
                    setTextColor(Style.foreground(activity))
                    setHintTextColor(Style.mutedColor(activity))
                    setSingleLine(true)
                    textSize = 15f
                    inputType =
                        if (index == 3)
                            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        else InputType.TYPE_CLASS_TEXT
                    if (index == 3)
                        transformationMethod = PasswordTransformationMethod.getInstance()
                    filters =
                        arrayOf(InputFilter.LengthFilter(listOf(80, 2048, 512, 4096, 512)[index]))
                    background =
                        Style.stroke(
                            Style.cardColor(activity),
                            Style.panelColor(activity),
                            dp(12),
                            dp(1),
                        )
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
            inputs.add(input)
            controls.add(input)
            body.addView(input, layout(48, 8))
        }
        body.addView(
            Style.text(activity, "API 密钥仅保存在本机配置中，不纳入备份。", 12f, Style.mutedColor(activity), false),
            layout(0, 8),
        )
        val network = LinearLayout(activity)
        val test = button("测试连接") { probe(false) }
        val models = button("获取模型") { probe(true) }
        network.addView(test, LinearLayout.LayoutParams(0, dp(42), 1f))
        network.addView(
            models,
            LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(8) },
        )
        body.addView(network, layout(42, 8))
        body.addView(status, layout(0, 8))
        val cancelRequest =
            Style.text(activity, "取消请求", 14f, Style.accent(activity), true).apply {
                gravity = Gravity.CENTER
                minimumHeight = dp(42)
                setOnClickListener {
                    if (!saving) {
                        requests.cancel()
                        setBusy(false)
                        status.text = "请求已取消"
                    }
                }
            }
        cancelRequestButton = cancelRequest
        body.addView(cancelRequest, layout(42, 8))
        choice(body, capacityChoice) {
            dropdown(capacityChoice, WINDOWS, WINDOWS.indexOf(window)) { index ->
                window = WINDOWS[index]
                draft.putString(S.CONTEXT_WINDOW.id(), window)
                updateChoices()
            }
        }
        body.addView(
            Style.text(activity, "消息采样上限（1～1500 条）", 13f, Style.mutedColor(activity), true),
            layout(28),
        )
        sample.apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            filters = arrayOf(InputFilter.LengthFilter(6))
            setTextColor(Style.foreground(activity))
            setText(draft.getInt(S.SAMPLE_LIMIT.id(), 1500).toString())
        }
        controls.add(sample)
        body.addView(sample, layout(48, 12))
        val actions = LinearLayout(activity)
        val cancel =
            Style.pill(activity, "取消", Style.mutedColor(activity)).apply {
                setOnClickListener { if (!saving) dialog.dismiss() }
            }
        cancelButton = cancel
        val save = button("保存") { save() }
        actions.addView(cancel, LinearLayout.LayoutParams(0, dp(44), 1f))
        actions.addView(save, LinearLayout.LayoutParams(0, dp(44), 1f).apply { leftMargin = dp(8) })
        root.addView(actions, layout(44))
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            closed = true
            popup?.dismiss()
            popup = null
            requests.close()
            tasks.close()
            main.removeCallbacksAndMessages(null)
            inputs.forEach { it.setText("") }
            draft.clear()
            original.clear()
            dismissed(dialog)
        }
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            dialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * .94f).toInt(),
                (activity.resources.displayMetrics.heightPixels * .86f).toInt(),
            )
            dialog.window?.setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
        populate()
        setBusy(false)
        try {
            dialog.show()
        } catch (failure: RuntimeException) {
            dialog.dismiss()
            requests.close()
            tasks.close()
            throw failure
        }
        return dialog
    }

    private fun populate() {
        val keys = S.profile(profile)
        inputs.forEachIndexed { index, input ->
            input.setText(draft.getString(keys[index].id(), keys[index].defaultValue()))
        }
        updateChoices()
    }

    private fun updateChoices() {
        profileChoice.text =
            "配置方案：方案 $profile · ${draft.getString(S.profile(profile)[0].id()).orEmpty()}　▾"
        capacityChoice.text = "模型上下文容量：$window　▾"
    }

    private fun flush(): Boolean {
        for ((index, key) in S.profile(profile).withIndex()) {
            val value =
                inputs[index].text.toString().trim().let {
                    if (it.isBlank() && index in listOf(0, 2)) key.defaultValue() else it
                }
            if (!key.accepts(value) || value.any { it.isISOControl() }) {
                status.text = "请检查${listOf("方案名称", "API 地址", "API 路径", "API 密钥", "模型名称")[index]}"
                return false
            }
            draft.putString(key.id(), value)
        }
        draft.putInt(S.ACTIVE_PROFILE.id(), profile)
        draft.putString(S.CONTEXT_WINDOW.id(), window)
        return true
    }

    private fun probe(models: Boolean) {
        if (busy || !flush()) return
        val keys = S.profile(profile)
        setBusy(true)
        status.text = if (models) "正在获取模型…" else "正在测试连接…"
        val config =
            AnalysisSettingsRequests.Config(
                draft.getString(keys[1].id()).orEmpty(),
                draft.getString(keys[2].id()).orEmpty(),
                draft.getString(keys[3].id()).orEmpty(),
            )
        requests.request(config, models) { result ->
            if (!closed && dialog.isShowing) {
                setBusy(false)
                status.text = result.message
                if (result.models.isNotEmpty())
                    dropdown(
                        inputs[4],
                        result.models,
                        result.models.indexOf(inputs[4].text.toString()),
                    ) { index ->
                        inputs[4].setText(result.models[index])
                    }
            }
        }
    }

    private fun save() {
        if (busy || !flush()) return
        val limit = sample.text.toString().toIntOrNull()
        if (limit == null || !S.SAMPLE_LIMIT.accepts(limit)) {
            status.text = "采样上限请输入 1～1500 的整数"
            return
        }
        draft.putInt(S.SAMPLE_LIMIT.id(), limit)
        val before = Bundle()
        val changes = Bundle()
        for (key in AnalysisConfigProtocol.KEYS) {
            @Suppress("DEPRECATION") val old = original.get(key.id())
            @Suppress("DEPRECATION") val next = draft.get(key.id())
            if (old != next) {
                put(before, key, old)
                put(changes, key, next)
            }
        }
        if (changes.isEmpty) {
            dialog.dismiss()
            return
        }
        val request =
            Bundle().apply {
                putBundle("expected", before)
                putBundle("changes", changes)
            }
        saving = true
        dialog.setCancelable(false)
        setBusy(true)
        status.text = "正在保存…"
        try {
            tasks.execute {
                val reply = runCatching {
                    host.requireWorker()
                    host.application.contentResolver.call(
                        ConfigStore.URI,
                        AnalysisConfigProtocol.METHOD,
                        null,
                        request,
                    )
                }
                    .getOrNull()
                val ok = reply?.getBoolean("ok") == true
                if (ok && host.isActive())
                    reply?.getBundle("settings")?.let(ConversationAnalysisRuntimeConfig::configure)
                main.post {
                    if (!closed && host.isActive() && dialog.isShowing) {
                        saving = false
                        dialog.setCancelable(true)
                        setBusy(false)
                        if (ok) dialog.dismiss()
                        else
                            status.text =
                                if (reply?.getBoolean("conflict") == true) "配置已在其他页面修改，请关闭并重新打开后保存。"
                                else "保存失败，请稍后重试。"
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            saving = false
            dialog.setCancelable(true)
            setBusy(false)
            status.text = "任务繁忙，请稍后重试。"
        }
    }

    private fun choice(parent: LinearLayout, row: TextView, action: () -> Unit) {
        row.apply {
            background =
                Style.stroke(Style.cardColor(activity), Style.panelColor(activity), dp(12), dp(1))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { if (!busy && !closed) action() }
        }
        controls.add(row)
        parent.addView(row, layout(52, 10))
    }

    private fun dropdown(anchor: View, labels: List<String>, selected: Int, chosen: (Int) -> Unit) {
        if (closed || busy) return
        popup?.dismiss()
        val rows =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(4), dp(4), dp(4))
            }
        val content =
            ScrollView(activity).apply {
                addView(rows)
                background = Style.rounded(Style.cardColor(activity), dp(14))
            }
        val menu =
            PopupWindow(
                content,
                (activity.resources.displayMetrics.widthPixels * .78f).toInt(),
                minOf(
                    labels.size * dp(48) + dp(8),
                    activity.resources.displayMetrics.heightPixels / 2,
                ),
                true,
            )
        menu.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        menu.isOutsideTouchable = true
        menu.elevation = dp(6).toFloat()
        labels.forEachIndexed { index, label ->
            val item =
                Style.text(
                        activity,
                        (if (index == selected) "✓  " else "    ") + label,
                        14f,
                        Style.foreground(activity),
                        index == selected,
                    )
                    .apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), 0, dp(12), 0)
                        setOnClickListener {
                            if (!closed && !busy) {
                                chosen(index)
                                menu.dismiss()
                            }
                        }
                    }
            rows.addView(item, LinearLayout.LayoutParams(-1, dp(48)))
        }
        popup = menu
        menu.showAsDropDown(anchor)
    }

    private fun setBusy(value: Boolean) {
        busy = value
        controls.forEach {
            it.isEnabled = !value
            it.alpha = if (value) .55f else 1f
        }
        if (::cancelButton.isInitialized) cancelButton.isEnabled = !saving
        if (::cancelRequestButton.isInitialized)
            cancelRequestButton.visibility = if (value && !saving) View.VISIBLE else View.GONE
    }

    private fun button(label: String, action: () -> Unit) =
        Style.pill(activity, label, Style.accent(activity)).apply {
            controls.add(this)
            setOnClickListener { if (!busy && !closed) action() }
        }

    private fun put(bundle: Bundle, key: SettingKey<*>, value: Any?) {
        when (value) {
            is String -> bundle.putString(key.id(), value)
            is Int -> bundle.putInt(key.id(), value)
        }
    }

    private fun dp(value: Int) = Style.dp(activity, value)

    private fun layout(height: Int, bottom: Int = 0) =
        LinearLayout.LayoutParams(-1, if (height == 0) -2 else dp(height)).apply {
            bottomMargin = dp(bottom)
        }

    private companion object {
        val WINDOWS = listOf("128k", "256k", "512k", "1m", "2m")
    }
}
