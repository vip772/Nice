package com.nice.mm.runtime.host.conversationanalysis

import android.app.Activity
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.nice.mm.runtime.host.conversationanalysis.ConversationAnalysisReportDialog as Style
import java.lang.ref.WeakReference
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal class AnalysisRankingSection(
    private val activity: Activity,
    private val host: AnalysisHostApi,
    private val live: () -> Boolean,
) : AutoCloseable {
    val view = LinearLayout(activity)
    private val rows = LinearLayout(activity)
    private val header = LinearLayout(activity)
    private val main = Handler(Looper.getMainLooper())
    private val tasks = AnalysisExecutor(host.feature, 1)
    @Volatile private var closed = false
    @Volatile private var generation = 0L

    private data class Portraits(
        val ticket: Long,
        val images: List<Pair<String, WeakReference<ImageView>>>,
    )

    private val waiting = AtomicReference<Portraits?>()
    private val loading = AtomicBoolean()
    private var details = ConversationAnalysisDetails(emptyList())

    init {
        view.orientation = LinearLayout.VERTICAL
        view.setPadding(dp(10), dp(6), dp(10), dp(8))
        view.background = Style.rounded(Style.cardColor(activity), dp(16))
        header.gravity = Gravity.CENTER_VERTICAL
        header.contentDescription = "活跃发言排行"
        header.addView(
            Style.text(activity, "活跃发言排行", 16f, Style.foreground(activity), true),
            LinearLayout.LayoutParams(-1, dp(36)),
        )
        rows.orientation = LinearLayout.VERTICAL
        view.addView(header)
        view.addView(rows)
        showLoading()
    }

    fun showLoading() {
        generation++
        waiting.set(null)
        rows.removeAllViews()
        rows.addView(Style.text(activity, "正在读取发言排行…", 12f, Style.mutedColor(activity), false))
    }

    fun update(value: ConversationAnalysisDetails) {
        generation++
        details = value
        render()
    }

    private fun render() {
        rows.removeAllViews()
        val ticket = ++generation
        if (details.error != null) {
            rows.addView(
                Style.text(activity, details.error!!, 14f, Style.mutedColor(activity), false)
            )
            return
        }
        val ranked = details.ranking.take(10)
        if (ranked.isEmpty()) {
            rows.addView(Style.text(activity, "所选时段暂无数据", 14f, Style.mutedColor(activity), false))
            return
        }
        val maximum = ranked.maxOf { it.count }.coerceAtLeast(1)
        val images = ArrayList<Pair<String, WeakReference<ImageView>>>()
        ranked.forEachIndexed { index, member ->
            val card =
                LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(9), dp(7), dp(9), dp(8))
                    background =
                        Style.stroke(
                            Style.pageColor(activity),
                            Style.panelColor(activity),
                            dp(12),
                            dp(1),
                        )
                }
            val line = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(
                Style.text(
                    activity,
                    "${index + 1}",
                    12f,
                    if (index < 3) Style.accent(activity) else Style.mutedColor(activity),
                    true,
                ),
                LinearLayout.LayoutParams(dp(20), -2),
            )
            val avatar =
                ImageView(activity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = Style.rounded(Style.panelColor(activity), dp(15))
                    clipToOutline = true
                    contentDescription = "${member.name}的头像"
                    setImageResource(android.R.drawable.sym_def_app_icon)
                }
            images.add(member.sender to WeakReference(avatar))
            line.addView(
                avatar,
                LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(8) },
            )
            line.addView(
                Style.text(activity, member.name, 13f, Style.foreground(activity), true).apply {
                    maxLines = 1
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    ellipsize = android.text.TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, -2, 1f),
            )
            line.addView(
                Style.text(activity, "${member.count} 条", 12f, Style.accent(activity), true).apply {
                    maxLines = 1
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    setPadding(dp(8), 0, 0, 0)
                },
                LinearLayout.LayoutParams(-2, -2),
            )
            card.addView(line)
            val track = Style.rounded(Style.panelColor(activity), dp(2))
            val fill =
                ClipDrawable(
                    Style.rounded(Style.accent(activity), dp(2)),
                    Gravity.START,
                    ClipDrawable.HORIZONTAL,
                )
            val drawable =
                LayerDrawable(arrayOf(track, fill)).apply {
                    setId(0, android.R.id.background)
                    setId(1, android.R.id.progress)
                }
            val progress =
                ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 1000
                    progressDrawable = drawable
                    progress = ((member.count.toLong() * 1000L) / maximum).toInt().coerceIn(0, 1000)
                    contentDescription =
                        "${member.name}，${member.count}条，榜首的${(member.count.toLong() * 100 / maximum)}%"
                }
            card.addView(
                progress,
                LinearLayout.LayoutParams(-1, dp(4)).apply {
                    topMargin = dp(4)
                    leftMargin = dp(20)
                },
            )
            rows.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        }
        waiting.set(Portraits(ticket, images))
        loadPortraits()
    }

    private fun loadPortraits() {
        if (closed || !loading.compareAndSet(false, true)) return
        try {
            tasks.execute {
                try {
                    while (!closed) {
                        val request = waiting.getAndSet(null) ?: break
                        for ((id, target) in request.images) {
                            if (!current(request.ticket)) break
                            val image =
                                runCatching { host.avatars.load(id) { current(request.ticket) } }
                                    .getOrNull() ?: continue
                            main.post {
                                if (current(request.ticket)) target.get()?.setImageBitmap(image)
                            }
                        }
                    }
                } finally {
                    loading.set(false)
                    if (waiting.get() != null && !closed) main.post { loadPortraits() }
                }
            }
        } catch (_: RejectedExecutionException) {
            loading.set(false)
            // Statistics remain visible with placeholders; another explicit update may retry.
        }
    }

    private fun current(ticket: Long) = !closed && host.isActive() && live() && generation == ticket

    private fun dp(value: Int) = Style.dp(activity, value)

    override fun close() {
        closed = true
        generation++
        waiting.set(null)
        tasks.close()
        main.removeCallbacksAndMessages(null)
        rows.removeAllViews()
    }
}
