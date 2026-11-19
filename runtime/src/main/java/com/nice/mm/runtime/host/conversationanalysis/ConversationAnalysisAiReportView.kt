package com.nice.mm.runtime.host.conversationanalysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Report presentation state. A snapshot contains no View, Context, Bitmap, or live host object, so
 * it can safely cross to the feature-owned worker for screenshot rendering.
 */
internal data class ReportSnapshot(
    val talker: String,
    val days: Int,
    val memberCount: Int,
    val speakerCount: Int,
    val sampleCount: Int,
    val text: String,
    val createdAtMillis: Long,
) {
    init {
        require(memberCount >= 0 && speakerCount >= 0 && sampleCount >= 0)
        require(text.length <= ConversationAnalysisStream.MAX_RESPONSE_CHARS)
    }
}

internal class ConversationAnalysisAiReportView(context: Context) : LinearLayout(context) {
    private val body = LinearLayout(context)
    private val reportText = TextView(context)
    private val signature = TextView(context)
    private val stateLock = Any()
    private var current = ""
    private var talker = ""
    private var days = 1
    private var members = 0
    private var speakers = 0
    private var samples = 0

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, 0, 0, 0)
        setBackgroundColor(Color.TRANSPARENT)
        body.orientation = VERTICAL
        body.setPadding(dp(12), dp(8), dp(12), dp(8))
        reportText.apply {
            textSize = 10.8f
            setTextColor(Color.rgb(36, 43, 55))
            setLineSpacing(0f, 1.28f)
            gravity = Gravity.LEFT or Gravity.TOP
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        body.addView(reportText, LayoutParams(-1, LayoutParams.WRAP_CONTENT))
        signature.apply {
            text = REPORT_SIGNATURE
            textSize = 10f
            gravity = Gravity.END
            setTextColor(Color.rgb(121, 132, 146))
            setPadding(dp(2), dp(8), dp(2), 0)
        }
        body.addView(signature, LayoutParams(-1, LayoutParams.WRAP_CONTENT))
        addView(body, LayoutParams(-1, LayoutParams.WRAP_CONTENT))
    }

    fun updateMeta(talker: String, days: Int, memberCount: Int, speakerCount: Int) {
        synchronized(stateLock) {
            this.talker = talker
            this.days = days
            this.members = memberCount.coerceAtLeast(0)
            this.speakers = speakerCount.coerceAtLeast(0)
        }
    }

    fun updateSampleCount(count: Int) {
        synchronized(stateLock) { samples = count.coerceAtLeast(0) }
    }

    fun getReportTalker(): String = synchronized(stateLock) { talker }

    fun getReportDays(): Int = synchronized(stateLock) { days }

    fun update(talker: String, days: Int, value: String) {
        val normalized = cleanMemberIdentifiers(ConversationAnalysisText.normalize(value))
        synchronized(stateLock) {
            this.talker = talker
            this.days = days
            if (current == normalized) return
            current = normalized
        }
        // update() is a UI callback; only the view itself is touched here.
        renderStructured(normalized)
        requestLayout()
    }

    /** Immutable state for a worker-side renderer. Never exposes live TextView state. */
    fun snapshot(): ReportSnapshot =
        synchronized(stateLock) {
            ReportSnapshot(
                talker,
                days,
                members,
                speakers,
                samples,
                current,
                System.currentTimeMillis(),
            )
        }

    /**
     * Compatibility helper: it only captures immutable state, then delegates to the static
     * renderer.
     */
    fun renderScreenshot(title: String, days: Int, directory: File): File =
        renderScreenshot(snapshot().copy(talker = title, days = days), directory)

    private fun renderStructured(source: String) {
        val styled = SpannableStringBuilder(source)
        var offset = 0
        source.split('\n').forEach { line ->
            val value = line.trim()
            val numberedTitle =
                value.length >= 2 && value[0] in CHINESE_NUMERALS && value[1] in "、，"
            val sectionTitle = numberedTitle || value in SECTION_TITLES
            when {
                value.startsWith("群聊总结：") ||
                    sectionTitle ||
                    value.startsWith("结论：") ||
                    value.startsWith("💥") -> {
                    if (line.isNotEmpty()) {
                        styled.setSpan(
                            StyleSpan(Typeface.BOLD),
                            offset,
                            offset + line.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                        styled.setSpan(
                            ForegroundColorSpan(UI_RED),
                            offset,
                            offset + line.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                }
                value.startsWith("内容概览：") -> {
                    val end = offset + line.indexOf('：').coerceAtLeast(0) + 1
                    styled.setSpan(
                        StyleSpan(Typeface.BOLD),
                        offset,
                        minOf(end, styled.length),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
            offset += line.length + 1
        }
        reportText.text = styled
    }

    private fun cleanMemberIdentifiers(text: String): String =
        text
            .replace(Regex("wxid_[A-Za-z0-9_-]+"), "群成员")
            .replace(Regex("[A-Za-z0-9._-]+@(chatroom|im\\.chatroom)"), "群聊")
            .replace(Regex("\\b(?:微信号|微信ID|群聊ID)[:：]\\s*[A-Za-z0-9._@-]+"), "群成员")

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val REPORT_SIGNATURE = "博君一笑🖍"
        private const val IMAGE_WIDTH = 900
        private const val MAX_IMAGE_HEIGHT = 7000
        private const val MIN_TEXT_SIZE = 20f
        private const val BODY_TOP = 316
        private const val FOOTER_HEIGHT = 104
        private const val CONTENT_PADDING = 52
        private val UI_RED = Color.rgb(198, 40, 40)
        private val CHINESE_NUMERALS = "一二三四五六七八九十"
        private val SECTION_TITLES = setOf("重点人物与群像", "整体氛围", "有趣的点")

        /** Render only from an immutable ReportSnapshot; safe for a FeatureContext worker. */
        @JvmStatic
        fun renderScreenshot(
            snapshot: ReportSnapshot,
            directory: File,
            title: String = snapshot.talker,
        ): File {
            require(directory.path.length <= 4096) { "截图目录无效" }
            val margin = 10
            val contentWidth = IMAGE_WIDTH - (margin + CONTENT_PADDING) * 2
            val textPaint =
                TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(36, 43, 55)
                    textSize = 31f
                }
            var layout = screenshotLayout(snapshot.text, textPaint, contentWidth)
            while (
                layout.height + BODY_TOP + FOOTER_HEIGHT > MAX_IMAGE_HEIGHT &&
                    textPaint.textSize > MIN_TEXT_SIZE
            ) {
                textPaint.textSize -= 1f
                layout = screenshotLayout(snapshot.text, textPaint, contentWidth)
            }
            val imageHeight = maxOf(720, layout.height + BODY_TOP + FOOTER_HEIGHT)
            check(imageHeight <= MAX_IMAGE_HEIGHT) { "总结内容过长，无法生成单张截图" }

            val bitmap = Bitmap.createBitmap(IMAGE_WIDTH, imageHeight, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                paint.shader =
                    LinearGradient(
                        0f,
                        0f,
                        IMAGE_WIDTH.toFloat(),
                        imageHeight.toFloat(),
                        intArrayOf(Color.rgb(255, 232, 242), Color.rgb(230, 244, 255)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                canvas.drawRect(0f, 0f, IMAGE_WIDTH.toFloat(), imageHeight.toFloat(), paint)
                paint.shader = null
                val card =
                    RectF(
                        margin.toFloat(),
                        276f,
                        (IMAGE_WIDTH - margin).toFloat(),
                        (imageHeight - 38).toFloat(),
                    )
                paint.color = Color.argb(22, 54, 83, 110)
                canvas.drawRoundRect(
                    RectF(card.left + 3, card.top + 8, card.right + 3, card.bottom + 10),
                    10f,
                    10f,
                    paint,
                )
                paint.color = Color.WHITE
                canvas.drawRoundRect(card, 10f, 10f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.color = Color.argb(110, 220, 45, 60)
                canvas.drawRoundRect(card, 10f, 10f, paint)
                paint.style = Paint.Style.FILL
                paint.textAlign = Paint.Align.CENTER
                paint.typeface = Typeface.DEFAULT_BOLD
                paint.color = Color.rgb(34, 74, 121)
                paint.textSize = 50f
                canvas.drawText("群聊分析报告", IMAGE_WIDTH / 2f, 76f, paint)
                paint.color = Color.rgb(65, 100, 139)
                paint.textSize = 25f
                canvas.drawText(
                    fitLine(
                        ConversationAnalysisPeriod.label(snapshot.days, "yyyy/MM/dd"),
                        paint,
                        IMAGE_WIDTH - 136f,
                    ),
                    IMAGE_WIDTH / 2f,
                    119f,
                    paint,
                )
                paint.color = Color.rgb(73, 91, 112)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 22f
                canvas.drawText(
                    fitLine("分析群聊：$title", paint, IMAGE_WIDTH - 136f),
                    IMAGE_WIDTH / 2f,
                    158f,
                    paint,
                )
                paint.color = Color.rgb(34, 74, 121)
                paint.typeface = Typeface.DEFAULT_BOLD
                val stats =
                    "群员总数 ${snapshot.memberCount} 人   ·   发言人数 ${snapshot.speakerCount} 人   ·   抽样消息 ${snapshot.sampleCount} 条"
                canvas.drawText(
                    fitLine(stats, paint, IMAGE_WIDTH - 136f),
                    IMAGE_WIDTH / 2f,
                    198f,
                    paint,
                )
                paint.color = Color.rgb(105, 116, 130)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 20f
                val generated =
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                        .format(Date(snapshot.createdAtMillis))
                canvas.drawText("生成时间：$generated", IMAGE_WIDTH / 2f, 236f, paint)
                canvas.save()
                canvas.translate((margin + CONTENT_PADDING).toFloat(), BODY_TOP.toFloat())
                layout.draw(canvas)
                canvas.restore()
                paint.color = Color.rgb(121, 132, 146)
                paint.textSize = 20f
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText(
                    REPORT_SIGNATURE,
                    (IMAGE_WIDTH - margin - CONTENT_PADDING).toFloat(),
                    (imageHeight - 68).toFloat(),
                    paint,
                )
                directory.mkdirs()
                val file = File.createTempFile("summary_", ".png", directory)
                try {
                    FileOutputStream(file).use { output ->
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                    }
                    check(file.length() in 1..32L * 1024 * 1024) { "截图文件生成失败" }
                    return file
                } catch (failure: Throwable) {
                    file.delete()
                    throw failure
                }
            } finally {
                bitmap.recycle()
            }
        }

        private fun screenshotLayout(source: String, paint: TextPaint, width: Int): StaticLayout {
            val styled = SpannableStringBuilder(source)
            val lines = source.split('\n')
            var offset = 0
            lines.forEach { line ->
                val value = line.trim()
                val start = offset + line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                val end = offset + line.length
                val numbered = value.length >= 2 && value[0] in CHINESE_NUMERALS && value[1] in "、，"
                if (
                    value.startsWith("群聊总结：") ||
                        numbered ||
                        value in SECTION_TITLES ||
                        value.startsWith("结论：") ||
                        value.startsWith("💥")
                ) {
                    if (start < end) {
                        styled.setSpan(
                            StyleSpan(Typeface.BOLD),
                            start,
                            end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                        styled.setSpan(
                            ForegroundColorSpan(UI_RED),
                            start,
                            end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                } else if (value.startsWith("内容概览：") && start < end) {
                    styled.setSpan(
                        StyleSpan(Typeface.BOLD),
                        start,
                        minOf(end, start + "内容概览：".length),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                offset += line.length + 1
            }
            return StaticLayout(
                styled,
                paint,
                width,
                Layout.Alignment.ALIGN_NORMAL,
                1.28f,
                0f,
                false,
            )
        }

        private fun fitLine(value: String, paint: Paint, maxWidth: Float): String {
            if (paint.measureText(value) <= maxWidth) return value
            var text = value
            while (text.isNotEmpty() && paint.measureText(text + "…") > maxWidth) text =
                text.dropLast(1)
            return text + "…"
        }
    }
}
