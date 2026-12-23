package com.nice.mm.runtime.host.conversationanalysis

import com.nice.mm.runtime.host.ui.NiceDialogStyle
import android.app.Activity
import android.app.Dialog
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.io.File
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException

/** One bounded popup owner per screen. All reports/queries are dialog-scoped and cancellable. */
internal object ConversationAnalysisReportDialog {
    private class Session(val feature: FeatureContext, val tasks: AnalysisExecutor) {
        var ai: ConversationAnalysisAi? = null
        var ranking: AnalysisRankingSection? = null
        val childDialogs =
            java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Dialog, Boolean>())
        @Volatile var closed = false
        var reportRevision = 0L
        var recipientLoading = false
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
                NiceDialogStyle.panel(this, pageColor(activity))
            }
        val scroll = ScrollView(activity).apply { isFillViewport = true }
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(column)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(content)
        prepareWindow(activity, dialog, .88f)
        dialog.setOnDismissListener { closeSession(dialog, session) }

        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        val title = text(activity, "群聊分析", 25f, foreground(activity), true)
        header.addView(title, LinearLayout.LayoutParams(0, dp(activity, 44), 1f))
        val settings = pill(activity, "AI 设置", accent(activity))
        settings.setOnClickListener {
            if (session.closed || !feature.isActive || session.childDialogs.isNotEmpty())
                return@setOnClickListener
            val child =
                AnalysisSettingsDialog(activity, host).show { dismissed ->
                    session.childDialogs.remove(dismissed)
                }
            session.childDialogs.add(child)
        }
        header.addView(settings, LinearLayout.LayoutParams(dp(activity, 86), dp(activity, 48)))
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
        val ranking = AnalysisRankingSection(activity, host) { !session.closed && feature.isActive }
        session.ranking = ranking
        column.addView(ranking.view, params(activity, -1, 0, 0, 0, 0, 12))

        var rankingGeneration = 0L
        var invalidateReport: () -> Unit = {}
        refreshPeriod = {
            invalidateReport()
            val generation = ++rankingGeneration
            ranking.showLoading()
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
                            ranking.update(details)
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

        val insight =
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 14))
                background =
                    stroke(pageColor(activity), accent(activity), dp(activity, 20), dp(activity, 2))
            }
        column.addView(
            insight,
            column.indexOfChild(rankingTabs) + 1,
            params(activity, -1, 0, 0, 0, 0, 12),
        )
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
        actions.addView(generate, LinearLayout.LayoutParams(0, dp(activity, 48), 1f))
        actions.addView(Space(activity), LinearLayout.LayoutParams(dp(activity, 8), 1))
        actions.addView(screenshot, LinearLayout.LayoutParams(0, dp(activity, 48), 1f))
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
    }

    private fun showRecipientPicker(
        activity: Activity,
        session: Session,
        host: AnalysisHostApi,
        snapshot: ReportSnapshot,
    ) {
        if (session.closed || !session.feature.isActive || session.recipientLoading || session.childDialogs.isNotEmpty()) return
        val revision = session.reportRevision
        session.recipientLoading = true
        try {
            session.tasks.execute {
                val recipients = runCatching {
                    host.requireWorker()
                    val current = snapshot.talker to runCatching { host.groupTitle(snapshot.talker) }.getOrDefault(snapshot.talker)
                    val groups = (listOf(current) + runCatching { host.groups() }.getOrDefault(emptyList()))
                        .distinctBy { it.first }.take(200)
                    val friends = runCatching { host.friends() }.getOrDefault(emptyList())
                    host.requireWorker()
                    (groups + friends).distinctBy { it.first }.take(AnalysisRecipientPicker.MAX_ROWS)
                }.getOrDefault(emptyList())
                main.post {
                    session.recipientLoading = false
                    if (session.closed || !session.feature.isActive || activity.isFinishing || activity.isDestroyed ||
                        session.reportRevision != revision || session.childDialogs.isNotEmpty()) return@post
                    if (recipients.isEmpty()) {
                        Toast.makeText(activity, "没有可发送的好友或群聊。", Toast.LENGTH_SHORT).show()
                        return@post
                    }
                    try {
                        val picker = AnalysisRecipientPicker(
                            activity,
                            recipients,
                            { !session.closed && session.feature.isActive && session.reportRevision == revision },
                            { session.childDialogs.remove(it) },
                            { targets -> sendSnapshot(activity, session, host, snapshot, targets) },
                        ).show()
                        session.childDialogs.add(picker)
                    } catch (_: RuntimeException) {
                        Toast.makeText(activity, "无法打开收件人列表。", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            session.recipientLoading = false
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
        session.ranking?.close()
        session.ranking = null
        session.tasks.close()
        synchronized(lock) { active.remove(dialog) }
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

    /** Set final geometry before show: no inherited host slide and no on-show resize pass. */
    internal fun prepareWindow(
        activity: Activity,
        dialog: Dialog,
        heightFraction: Float,
        widthFraction: Float = .94f,
    ) {
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val layout = attributes
            layout.gravity = Gravity.CENTER
            layout.x = 0
            layout.y = 0
            layout.windowAnimations = 0
            layout.width = (activity.resources.displayMetrics.widthPixels * widthFraction).toInt()
            layout.height =
                (activity.resources.displayMetrics.heightPixels * heightFraction).toInt()
            layout.softInputMode =
                android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            attributes = layout
            val original = originalPageColor(activity)
            val status = MonetUiTheme.color(activity, Role.STATUS_BAR, original)
            val navigation = MonetUiTheme.color(activity, Role.NAVIGATION_BAR, original)
            statusBarColor = status
            navigationBarColor = navigation
            if (MonetUiTheme.current(activity)?.systemBars() == true) {
                val statusLight = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                val navigationLight = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                var flags = decorView.systemUiVisibility and (statusLight or navigationLight).inv()
                if (MonetUiTheme.readable(Color.BLACK, Color.BLACK, status, 0) == Color.BLACK) flags = flags or statusLight
                if (MonetUiTheme.readable(Color.BLACK, Color.BLACK, navigation, 0) == Color.BLACK) flags = flags or navigationLight
                decorView.systemUiVisibility = flags
            }
        }
    }

    internal fun pill(activity: Activity, label: String, color: Int) =
        TextView(activity).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 14f
            val originalFill = originalAccent(activity)
            val foreground = if (color == accent(activity))
                MonetUiTheme.readable(MonetUiTheme.color(activity, Role.ON_PRIMARY, Color.WHITE), Color.WHITE, color, originalFill)
            else Color.WHITE
            setTextColor(foreground)
            NiceDialogStyle.pill(this, color)
            setPadding(dp(activity, 8), 0, dp(activity, 8), 0)
        }

    internal fun text(activity: Activity, value: String, size: Float, color: Int, bold: Boolean) =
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

    internal fun dp(activity: Activity, value: Int) =
        (value * activity.resources.displayMetrics.density).toInt()

    private fun dark(activity: Activity) =
        activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    private fun originalPageColor(activity: Activity) =
        if (dark(activity)) Color.rgb(224, 242, 255) else Color.rgb(255, 235, 244)

    internal fun pageColor(activity: Activity) = MonetUiTheme.color(activity, Role.BACKGROUND, originalPageColor(activity))

    internal fun cardColor(activity: Activity) = MonetUiTheme.color(
        activity, Role.SURFACE, if (dark(activity)) Color.rgb(242, 250, 255) else Color.WHITE,
    )

    internal fun panelColor(activity: Activity) = MonetUiTheme.color(
        activity, Role.SURFACE_VARIANT,
        if (dark(activity)) Color.rgb(205, 231, 249) else Color.rgb(255, 214, 231),
    )

    internal fun foreground(activity: Activity) = labelColor(activity, Role.ON_SURFACE, Color.rgb(35, 45, 60))

    internal fun mutedColor(activity: Activity) = labelColor(activity, Role.ON_SURFACE_VARIANT, Color.rgb(105, 120, 140))

    private fun originalAccent(activity: Activity) =
        if (dark(activity)) Color.rgb(58, 130, 190) else Color.rgb(210, 65, 125)

    internal fun accent(activity: Activity) = labelColor(activity, Role.PRIMARY, originalAccent(activity))

    private fun labelColor(activity: Activity, role: Role, original: Int): Int {
        val colors = MonetUiTheme.current(activity) ?: return original
        return MonetUiTheme.readable(colors.color(role, original), original, pageColor(activity), originalPageColor(activity))
    }

    internal fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    internal fun stroke(color: Int, stroke: Int, radius: Int, width: Int) =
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
