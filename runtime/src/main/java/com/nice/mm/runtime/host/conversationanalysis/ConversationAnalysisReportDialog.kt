package com.nice.mm.runtime.host.conversationanalysis

import android.app.Activity
import android.app.Dialog
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import com.nice.mm.core.feature.ConversationAnalysisSettings
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.entry.SettingsEntry
import java.io.File
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException

/** One bounded popup owner per screen. All reports/queries are dialog-scoped and cancellable. */
internal object ConversationAnalysisReportDialog {
    private class Session(val feature: FeatureContext, val tasks: AnalysisExecutor) {
        var ai: ConversationAnalysisAi? = null
        val childDialogs =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Dialog, Boolean>())
        @Volatile var closed = false
        var reportRevision = 0L
    }

    private val lock = Any()
    private val active = WeakHashMap<Dialog, Session>()
    private val main = Handler(Looper.getMainLooper())

    internal fun closeForFeature(feature: FeatureContext) {
        val dialogs =
            synchronized(lock) {
                active.entries.filter { it.value.feature === feature }.map { it.key }
            }
        dialogs.forEach { dialog -> main.post { if (dialog.isShowing) dialog.dismiss() } }
    }

    fun show(activity: Activity, talker: String, feature: FeatureContext, host: AnalysisHostApi) {
        if (activity.isFinishing || activity.isDestroyed || !feature.isActive) return
        val dialog = Dialog(activity)
        val session = Session(feature, AnalysisExecutor(feature, 3))
        synchronized(lock) {
            active.entries.removeAll { it.key.isShowing.not() }
            if (active.size >= MAX_DIALOGS) {
                session.tasks.close()
                Toast.makeText(activity, "已有群聊分析窗口打开，请先关闭后重试。", Toast.LENGTH_SHORT).show()
                return
            }
            active[dialog] = session
        }
        val content =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 20))
                background = rounded(pageColor(activity), dp(activity, 26))
            }
        val scroll = ScrollView(activity).apply { isFillViewport = true }
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(column)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(content)
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * .94f).toInt(),
                (activity.resources.displayMetrics.heightPixels * .88f).toInt(),
            )
            dialog.window?.setStatusBarColor(pageColor(activity))
            dialog.window?.setNavigationBarColor(pageColor(activity))
        }
        dialog.setOnDismissListener { closeSession(dialog, session) }

        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        val title = text(activity, "群聊分析", 25f, foreground(activity), true)
        header.addView(title, LinearLayout.LayoutParams(0, dp(activity, 44), 1f))
        val settings = pill(activity, "AI 设置", accent(activity))
        settings.setOnClickListener {
            if (!SettingsEntry.openRoute(ConversationAnalysisSettings.ROUTE + "/ai"))
                Toast.makeText(activity, "请从微信 Nice 设置入口重新打开群聊分析。", Toast.LENGTH_SHORT).show()
        }
        header.addView(settings, LinearLayout.LayoutParams(dp(activity, 86), dp(activity, 38)))
        column.addView(header)
        val rangeLabel =
            text(activity, ConversationAnalysisPeriod.label(1), 15f, accent(activity), true)
        column.addView(rangeLabel, params(activity, -1, 28, 0, 0, 0, 8))

        val metricBar =
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                background = rounded(cardColor(activity), dp(activity, 22))
                setPadding(dp(activity, 8), dp(activity, 10), dp(activity, 8), dp(activity, 10))
            }
        column.addView(metricBar, params(activity, -1, 0, 0, 0, 0, 12))
        listOf("发言人数", "消息数量", "历史消息").forEach { label ->
            val item =
                LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
            item.addView(
                text(activity, "…", 23f, foreground(activity), true).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(-1, dp(activity, 34)),
            )
            item.addView(
                text(activity, label, 12f, mutedColor(activity), false).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(-1, dp(activity, 22)),
            )
            metricBar.addView(item, LinearLayout.LayoutParams(0, dp(activity, 56), 1f))
        }

        val periodCodes = listOf(1, -1, 7, -7, 30, -30, 365)
        val periodLabels = listOf("今日", "昨日", "本周", "上周", "本月", "上月", "全部")
        var selectedDays = 1
        val rankingTabs =
            LinearLayout(activity).apply {
                gravity = Gravity.CENTER
                setPadding(dp(activity, 3), dp(activity, 3), dp(activity, 3), dp(activity, 3))
                background = rounded(panelColor(activity), dp(activity, 14))
            }
        column.addView(rankingTabs, params(activity, -1, 40, 0, 0, 0, 12))
        lateinit var refreshPeriod: () -> Unit
        val ranking =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 14), dp(activity, 10))
                background = rounded(cardColor(activity), dp(activity, 20))
            }
        column.addView(ranking, params(activity, -1, 0, 0, 0, 0, 12))
        ranking.addView(
            text(activity, "活跃发言排行", 18f, foreground(activity), true),
            params(activity, -1, 36, 0, 0, 0, 6),
        )

        var rankingGeneration = 0L
        var invalidateReport: () -> Unit = {}
        refreshPeriod = {
            invalidateReport()
            val generation = ++rankingGeneration
            val daySnapshot = selectedDays
            rangeLabel.text = ConversationAnalysisPeriod.label(daySnapshot)
            try {
                session.tasks.execute {
                    val repository = ConversationAnalysisRepository(host)
                    val summary = repository.loadSummary(talker, daySnapshot)
                    val details = repository.loadRanking(talker, daySnapshot)
                    main.post {
                        if (
                            !session.closed &&
                                feature.isActive &&
                                dialog.isShowing &&
                                generation == rankingGeneration
                        ) {
                            setMetric(
                                metricBar,
                                0,
                                if (summary.error == null) summary.periodSpeakers.toString()
                                else "—",
                            )
                            setMetric(
                                metricBar,
                                1,
                                if (summary.error == null) summary.periodTotal.toString() else "—",
                            )
                            setMetric(
                                metricBar,
                                2,
                                if (summary.error == null) summary.historyTotal.toString() else "—",
                            )
                            renderRanking(activity, ranking, details)
                        }
                    }
                }
            } catch (_: RejectedExecutionException) {
                if (dialog.isShowing)
                    Toast.makeText(activity, "分析任务繁忙，请稍后重试。", Toast.LENGTH_SHORT).show()
            }
        }
        periodCodes.forEachIndexed { index, code ->
            text(activity, periodLabels[index], 12f, mutedColor(activity), false).apply {
                gravity = Gravity.CENTER
                setOnClickListener {
                    if (selectedDays == code || session.closed) return@setOnClickListener
                    selectedDays = code
                    updatePeriodTabs(activity, rankingTabs, periodCodes.indexOf(code))
                    refreshPeriod()
                }
                rankingTabs.addView(this, LinearLayout.LayoutParams(0, dp(activity, 32), 1f))
            }
        }
        updatePeriodTabs(activity, rankingTabs, periodCodes.indexOf(selectedDays))

        // Preserve the original rolling 1..60-day activity detector; the unsafe/unimplemented
        // “remove inactive members” control is intentionally absent.
        val activityCard =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
                background = rounded(cardColor(activity), dp(activity, 20))
            }
        column.addView(activityCard, params(activity, -1, 0, 0, 0, 0, 12))
        activityCard.addView(
            text(activity, "群聊活跃检测", 18f, foreground(activity), true),
            params(activity, -1, 34, 0, 0, 0, 4),
        )
        var activityDays = 1
        val activityPeriod = text(activity, "最近 1 天", 13f, accent(activity), true)
        activityCard.addView(activityPeriod, params(activity, -1, 28, 0, 0, 0, 2))
        val activeMembers = text(activity, "活跃发言人数：…", 14f, foreground(activity), false)
        val totalMembers = text(activity, "当前群聊人数：…", 14f, foreground(activity), false)
        activityCard.addView(activeMembers)
        activityCard.addView(totalMembers)
        var activityGeneration = 0L
        fun refreshActivity() {
            val generation = ++activityGeneration
            val daysSnapshot = activityDays
            val range = ConversationAnalysisPeriod.recentDays(daysSnapshot)
            try {
                session.tasks.execute {
                    val counts = runCatching {
                        host.activityCounts(talker, range.first, range.last)
                    }.getOrNull()
                    main.post {
                        if (
                            !session.closed &&
                                feature.isActive &&
                                dialog.isShowing &&
                                generation == activityGeneration
                        ) {
                            activeMembers.text =
                                if (counts == null) "读取群聊活跃数据失败" else "活跃发言人数：${counts.first}"
                            totalMembers.text = "当前群聊人数：${counts?.second ?: "—"}"
                        }
                    }
                }
            } catch (_: RejectedExecutionException) {
                activeMembers.text = "分析任务繁忙，请稍后重试。"
            }
        }
        val activitySeek =
            SeekBar(activity).apply {
                max = 59
                progress = 0
                progressTintList = android.content.res.ColorStateList.valueOf(accent(activity))
                thumbTintList = android.content.res.ColorStateList.valueOf(accent(activity))
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            seek: SeekBar?,
                            value: Int,
                            fromUser: Boolean,
                        ) {
                            if (fromUser) {
                                activityDays = value + 1
                                activityPeriod.text = "最近 $activityDays 天"
                            }
                        }

                        override fun onStartTrackingTouch(seek: SeekBar?) = Unit

                        override fun onStopTrackingTouch(seek: SeekBar?) {
                            refreshActivity()
                        }
                    }
                )
            }
        activityCard.addView(activitySeek, params(activity, -1, 42, 0, 0, 0, 2))

        val insight =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 14))
                background =
                    stroke(pageColor(activity), accent(activity), dp(activity, 20), dp(activity, 2))
            }
        column.addView(insight, params(activity, -1, 0, 0, 0, 0, 0))
        insight.addView(
            text(activity, "AI 智能总结", 18f, foreground(activity), true),
            params(activity, -1, 38, 0, 0, 0, 4),
        )
        insight.addView(
            text(
                activity,
                "开始生成后，所选时段的文本样本会发送到你设置的 AI 接口。",
                13f,
                mutedColor(activity),
                false,
            ),
            params(activity, -1, 0, 0, 0, 0, 8),
        )
        val reportHost = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        insight.addView(reportHost, params(activity, -1, 0, 0, 0, 0, 8))
        val actions = LinearLayout(activity).apply { gravity = Gravity.CENTER }
        val generate = pill(activity, "开始生成", accent(activity))
        val screenshot = pill(activity, "生成截图", mutedColor(activity)).apply { isEnabled = false }
        actions.addView(generate, LinearLayout.LayoutParams(0, dp(activity, 42), 1f))
        actions.addView(Space(activity), LinearLayout.LayoutParams(dp(activity, 8), 1))
        actions.addView(screenshot, LinearLayout.LayoutParams(0, dp(activity, 42), 1f))
        insight.addView(actions)

        invalidateReport = {
            session.reportRevision++
            session.ai?.close()
            session.ai = null
            reportHost.removeAllViews()
            screenshot.isEnabled = false
            screenshot.background = rounded(mutedColor(activity), dp(activity, 16))
            session.childDialogs.toList().forEach { it.dismiss() }
        }
        generate.setOnClickListener {
            if (session.closed || !feature.isActive) return@setOnClickListener
            val daysSnapshot = selectedDays
            invalidateReport()
            val ai = ConversationAnalysisAi(host)
            session.ai = ai
            val report = ConversationAnalysisAiReportView(activity)
            report.update(talker, daysSnapshot, "正在生成…")
            reportHost.removeAllViews()
            reportHost.addView(
                report,
                LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            screenshot.isEnabled = false
            ai.generateStreaming(
                talker,
                daysSnapshot,
                { partial ->
                    if (!session.closed && dialog.isShowing && session.ai === ai)
                        report.update(talker, daysSnapshot, partial)
                },
                { result ->
                    if (!session.closed && dialog.isShowing && session.ai === ai) {
                        report.update(talker, daysSnapshot, result)
                        report.updateSampleCount(ai.lastSampleCount())
                        val ok = !result.startsWith("AI 总结失败") && !result.startsWith("所选时段暂无")
                        screenshot.isEnabled = ok
                        screenshot.background =
                            rounded(
                                if (ok) accent(activity) else mutedColor(activity),
                                dp(activity, 16),
                            )
                    }
                },
            )
        }
        screenshot.setOnClickListener {
            val report =
                reportHost.getChildAt(0) as? ConversationAnalysisAiReportView
                    ?: return@setOnClickListener
            val snapshot = report.snapshot()
            showRecipientPicker(activity, session, host, snapshot)
        }
        try {
            dialog.show()
        } catch (failure: RuntimeException) {
            closeSession(dialog, session)
            throw failure
        }
        refreshPeriod()
        refreshActivity()
    }

    private fun showRecipientPicker(
        activity: Activity,
        session: Session,
        host: AnalysisHostApi,
        snapshot: ReportSnapshot,
    ) {
        val revision = session.reportRevision
        try {
            session.tasks.execute {
                val groups =
                    (listOf(
                            snapshot.talker to
                                runCatching { host.groupTitle(snapshot.talker) }
                                    .getOrDefault(snapshot.talker)
                        ) + runCatching { host.groups() }.getOrDefault(emptyList()))
                        .distinctBy { it.first }
                        .take(200)
                main.post {
                    if (
                        session.closed ||
                            !session.feature.isActive ||
                            activity.isFinishing ||
                            activity.isDestroyed
                    )
                        return@post
                    if (groups.isEmpty()) {
                        Toast.makeText(activity, "没有可发送的群聊。", Toast.LENGTH_SHORT).show()
                        return@post
                    }
                    if (session.childDialogs.isNotEmpty() || session.reportRevision != revision)
                        return@post
                    val selected = linkedSetOf<String>()
                    val picker = Dialog(activity)
                    session.childDialogs.add(picker)
                    picker.setOnDismissListener { session.childDialogs.remove(picker) }
                    val root =
                        LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(
                                dp(activity, 16),
                                dp(activity, 12),
                                dp(activity, 16),
                                dp(activity, 12),
                            )
                            background = rounded(pageColor(activity), dp(activity, 20))
                        }
                    root.addView(
                        text(activity, "选择要发送截图的群聊（最多 9 个）", 18f, foreground(activity), true),
                        params(activity, -1, 46, 0, 0, 0, 8),
                    )
                    val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                    val list = ScrollView(activity).apply { addView(rows) }
                    root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
                    val search =
                        EditText(activity).apply {
                            hint = "搜索群聊"
                            setSingleLine(true)
                            setTextColor(foreground(activity))
                            setHintTextColor(mutedColor(activity))
                        }
                    root.addView(search, 1, params(activity, -1, 48, 0, 0, 0, 4))
                    val checkboxes = groups.map { (id, label) ->
                        val box =
                            CheckBox(activity).apply {
                                text = label
                                setTextColor(foreground(activity))
                                isChecked = id in selected
                                setOnCheckedChangeListener { _, checked ->
                                    if (checked) {
                                        if (selected.size >= 9) {
                                            isChecked = false
                                            Toast.makeText(
                                                    activity,
                                                    "最多选择 9 个群聊。",
                                                    Toast.LENGTH_SHORT,
                                                )
                                                .show()
                                        } else selected.add(id)
                                    } else selected.remove(id)
                                }
                            }
                        rows.addView(box, params(activity, -1, 42, 0, 0, 0, 2))
                        Triple(id, label, box)
                    }
                    search.addTextChangedListener(
                        object : TextWatcher {
                            override fun beforeTextChanged(
                                s: CharSequence?,
                                start: Int,
                                count: Int,
                                after: Int,
                            ) = Unit

                            override fun afterTextChanged(s: Editable?) = Unit

                            override fun onTextChanged(
                                s: CharSequence?,
                                start: Int,
                                before: Int,
                                count: Int,
                            ) {
                                val filter = s?.toString().orEmpty().trim()
                                for ((id, label, box) in checkboxes) box.visibility =
                                    if (label.contains(filter, true) || id.contains(filter, true))
                                        View.VISIBLE
                                    else View.GONE
                            }
                        }
                    )
                    val buttons = LinearLayout(activity).apply { gravity = Gravity.CENTER }
                    buttons.addView(
                        pill(activity, "取消", mutedColor(activity)).apply {
                            setOnClickListener { picker.dismiss() }
                        },
                        LinearLayout.LayoutParams(0, dp(activity, 42), 1f),
                    )
                    buttons.addView(
                        pill(activity, "发送", accent(activity)).apply {
                            setOnClickListener {
                                if (
                                    session.closed ||
                                        !session.feature.isActive ||
                                        session.reportRevision != revision
                                )
                                    return@setOnClickListener
                                if (selected.isEmpty()) {
                                    Toast.makeText(activity, "请选择群聊。", Toast.LENGTH_SHORT).show()
                                    return@setOnClickListener
                                }
                                picker.dismiss()
                                sendSnapshot(activity, session, host, snapshot, selected.toList())
                            }
                        },
                        LinearLayout.LayoutParams(0, dp(activity, 42), 1f),
                    )
                    root.addView(buttons, params(activity, -1, 48, 0, 8, 0, 0))
                    picker.setContentView(root)
                    picker.setOnShowListener {
                        picker.window?.setBackgroundDrawableResource(android.R.color.transparent)
                        picker.window?.setLayout(
                            (activity.resources.displayMetrics.widthPixels * .92f).toInt(),
                            (activity.resources.displayMetrics.heightPixels * .84f).toInt(),
                        )
                    }
                    try {
                        picker.show()
                    } catch (_: RuntimeException) {
                        session.childDialogs.remove(picker)
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            Toast.makeText(activity, "任务繁忙，请稍后重试。", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sendSnapshot(
        activity: Activity,
        session: Session,
        host: AnalysisHostApi,
        snapshot: ReportSnapshot,
        targets: List<String>,
    ) {
        val directory = File(host.application.cacheDir, "nice_conversation_analysis")
        try {
            session.tasks.execute {
                val ok = runCatching {
                    val range =
                        ConversationAnalysisPeriod.range(snapshot.days, snapshot.createdAtMillis)
                    val summary = host.summary(snapshot.talker, range.first, range.last)
                    val complete =
                        snapshot.copy(
                            memberCount = summary.groupMemberCount,
                            speakerCount = summary.periodSpeakers,
                        )
                    val title = host.groupTitle(snapshot.talker)
                    synchronized(imageLock) {
                        check(!session.closed && session.feature.isActive)
                        val retainedBytes = pruneImages(directory)
                        val file =
                            ConversationAnalysisAiReportView.renderScreenshot(
                                complete,
                                directory,
                                title,
                            )
                        if (
                            retainedBytes + file.length() > MAX_IMAGE_BYTES ||
                                session.closed ||
                                !session.feature.isActive
                        ) {
                            file.delete()
                            false
                        } else {
                            // WeChat enqueues the path. Retain the bounded file across dialog
                            // closure.
                            host.sendScreenshot(file, targets)
                        }
                    }
                }
                    .getOrDefault(false)
                main.post {
                    if (
                        !session.closed &&
                            session.feature.isActive &&
                            !activity.isFinishing &&
                            !activity.isDestroyed
                    ) {
                        Toast.makeText(
                                activity,
                                if (ok) "截图已提交发送" else "截图生成或发送失败",
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            Toast.makeText(activity, "发送任务繁忙。", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pruneImages(directory: File): Long {
        val files =
            directory.listFiles()?.filter { it.isFile && it.name.startsWith("summary_") }.orEmpty()
        val cutoff = System.currentTimeMillis() - IMAGE_RETENTION_MS
        val retained = files.filter { it.lastModified() > cutoff || !it.delete() }
        val bytes = retained.sumOf { it.length() }
        check(retained.size < MAX_SCREENSHOTS && bytes < MAX_IMAGE_BYTES)
        return bytes
    }

    private fun closeSession(dialog: Dialog, session: Session) {
        session.closed = true
        session.ai?.close()
        session.ai = null
        session.childDialogs.toList().forEach { it.dismiss() }
        session.childDialogs.clear()
        session.tasks.close()
        synchronized(lock) { active.remove(dialog) }
    }

    private fun renderRanking(
        activity: Activity,
        parent: LinearLayout,
        details: ConversationAnalysisDetails,
    ) {
        while (parent.childCount > 1) parent.removeViewAt(1)
        if (details.error != null) {
            parent.addView(text(activity, details.error, 14f, Color.RED, false))
            return
        }
        details.ranking.take(10).forEachIndexed { index, row ->
            parent.addView(
                text(
                    activity,
                    "${index + 1}. ${row.name}  ${row.count} 条",
                    14f,
                    foreground(activity),
                    false,
                ),
                params(activity, -1, 36, 0, 0, 0, 1),
            )
        }
        if (details.ranking.isEmpty())
            parent.addView(text(activity, "所选时段暂无数据", 14f, mutedColor(activity), false))
    }

    private fun updatePeriodTabs(activity: Activity, parent: LinearLayout, selected: Int) {
        for (index in 0 until parent.childCount) {
            val tab = parent.getChildAt(index) as TextView
            val active = index == selected
            tab.isSelected = active
            tab.setTextColor(if (active) accent(activity) else mutedColor(activity))
            tab.background = if (active) rounded(cardColor(activity), dp(activity, 10)) else null
        }
    }

    private fun setMetric(parent: LinearLayout, index: Int, value: String) {
        (parent.getChildAt(index) as? LinearLayout)?.let {
            (it.getChildAt(0) as? TextView)?.text = value
        }
    }

    private fun pill(activity: Activity, label: String, color: Int) =
        TextView(activity).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(Color.WHITE)
            background = rounded(color, dp(activity, 14))
            setPadding(dp(activity, 8), 0, dp(activity, 8), 0)
        }

    private fun text(activity: Activity, value: String, size: Float, color: Int, bold: Boolean) =
        TextView(activity).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun params(
        activity: Activity,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) =
        LinearLayout.LayoutParams(width, if (height == 0) -2 else dp(activity, height)).apply {
            setMargins(
                dp(activity, left),
                dp(activity, top),
                dp(activity, right),
                dp(activity, bottom),
            )
        }

    private fun dp(activity: Activity, value: Int) =
        (value * activity.resources.displayMetrics.density).toInt()

    private fun dark(activity: Activity) =
        activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    private fun pageColor(activity: Activity) =
        if (dark(activity)) Color.rgb(224, 242, 255) else Color.rgb(255, 235, 244)

    private fun cardColor(activity: Activity) =
        if (dark(activity)) Color.rgb(242, 250, 255) else Color.WHITE

    private fun panelColor(activity: Activity) =
        if (dark(activity)) Color.rgb(205, 231, 249) else Color.rgb(255, 214, 231)

    private fun foreground(activity: Activity) = Color.rgb(35, 45, 60)

    private fun mutedColor(activity: Activity) = Color.rgb(105, 120, 140)

    private fun accent(activity: Activity) =
        if (dark(activity)) Color.rgb(58, 130, 190) else Color.rgb(210, 65, 125)

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun stroke(color: Int, stroke: Int, radius: Int, width: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            setStroke(width, stroke)
        }

    private const val MAX_DIALOGS = 1
    private const val MAX_SCREENSHOTS = 8
    private const val MAX_IMAGE_BYTES = 32L * 1024 * 1024
    private const val IMAGE_RETENTION_MS = 24L * 60 * 60 * 1000
    private val imageLock = Any()
}
