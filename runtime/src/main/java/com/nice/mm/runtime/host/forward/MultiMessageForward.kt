package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.widget.Toast
import com.nice.mm.runtime.host.forward.MultiSelectMessageResolver.ForwardSource
import java.lang.ref.WeakReference
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One confirmed selection, with one message prepared/admitted at a time. */
internal class MultiMessageForward(private val host: ForwardHost, private val main: ForwardHandler) : AutoCloseable {
    private val context = host.context
    private val active = AtomicReference<Send?>()

    fun start(activity: Activity, sources: List<ForwardSource>, targets: List<String>, channel: Int, title: String) {
        if (!context.isActive() || sources.isEmpty() || targets.isEmpty()) return
        if (active.get() != null) {
            Toast.makeText(activity, "已有多选转发正在进行", Toast.LENGTH_SHORT).show()
            return
        }
        if (sources.any { MultiForwardTypes.mayNeedRecord(it.type) }) {
            host.ui.showChoices(activity, "确认转发方式",
                "不能原样发送的红包、转账、通话、系统及其他消息，只能分享类型和时间。不会复制交易、通话或撤回内容。",
                listOf("仅发送原消息" to "跳过只能分享记录的消息", "发送并分享记录" to "将这些条目作为标注的普通文本消息送出"),
                onSelected = { index -> startConfirmed(activity, sources, targets, channel, title, index == 1) },
                onDismiss = {})
        } else startConfirmed(activity, sources, targets, channel, title, false)
    }

    private fun startConfirmed(activity: Activity, sources: List<ForwardSource>, targets: List<String>,
        channel: Int, title: String, includeRecords: Boolean) {
        if (!context.isActive()) return
        val send = Send(activity, sources, targets, channel, title, includeRecords)
        if (!active.compareAndSet(null, send)) {
            Toast.makeText(activity, "已有多选转发正在进行", Toast.LENGTH_SHORT).show()
            return
        }
        try { send.start(activity) }
        catch (failure: RuntimeException) { send.cancel(); throw failure }
    }

    override fun close() { active.get()?.cancel() }

    private class Step {
        val handle = AtomicReference<SelectedMessageSendHandle?>()
    }

    private inner class Send(
        activity: Activity, sources: List<ForwardSource>, private val targets: List<String>,
        private val channel: Int, private val title: String, private val includeRecords: Boolean
    ) {
        private val activity = WeakReference(activity)
        private val sources = AtomicReference<List<ForwardSource>?>(sources)
        private val total = sources.size
        private val stopped = AtomicBoolean()
        private val waiting = AtomicReference<Step?>()
        @Volatile private var progress: ForwardUi.DialogHandle? = null
        // Index and results are advanced by the main callback, before admitting the next worker.
        private var index = 0
        private var delivered = 0
        private var records = 0
        private val failures = ArrayList<String>()
        private val next = Runnable { admit() }

        fun start(page: Activity) {
            progress = host.ui.showLoading(page, ::cancel, title, "正在按顺序转发 $total 条消息…")
            next.run()
        }

        private fun live() = !stopped.get() && context.isActive()

        private fun admit() {
            if (!live()) return
            val step = Step()
            waiting.set(step)
            try { context.submit { if (live()) prepare(step) } }
            catch (failure: RejectedExecutionException) {
                context.report(failure)
                finish("转发队列忙，剩余 ${total - index} 条未处理")
            }
        }

        private fun prepare(step: Step) {
            val captured = sources.get() ?: return
            val ordered = if (index == 0) captured.sortedWith(compareBy<ForwardSource> { it.time }.thenBy { it.id })
                .also { if (!sources.compareAndSet(captured, it)) return } else captured
            val source = ordered[index]
            var label = MultiForwardTypes.label(source.type)
            try {
                if (!host.sameAccount()) { result(step, label, stop = "账号已切换，剩余消息未发送"); return }
                if (!host.multiResolver.isCurrent(source)) { result(step, label, "选中消息已失效"); return }
                val message = host.messageById(source.id, source.talker)
                if (message == null || message.type != source.type) {
                    result(step, label, "选中消息已失效或原消息不可读取"); return
                }
                if (!live()) return
                val kind = MultiForwardTypes.classify(message)
                label = kind.label
                if (kind.record && !includeRecords) {
                    result(step, label, "此消息不支持原样转发，未选择分享记录"); return
                }
                host.disk.withTransientPreparation {
                    val snapshot = if (kind.record) MultiForwardTypes.recordSnapshot(message, label)
                    else SelectedMessageSnapshot.fromCurrentSelection(host, checkNotNull(source.message), message, kind.appType)
                    if (!live()) return@withTransientPreparation
                    if (snapshot == null) {
                        val error = if (message.isVoice()) "原语音不可读取或超出单条音频大小限制，请先在原会话播放确认"
                            else "原消息内容或媒体文件不可读取"
                        result(step, label, error)
                        return@withTransientPreparation
                    }
                    if (!host.multiResolver.isCurrent(source)) {
                        result(step, label, "选中消息已失效"); return@withTransientPreparation
                    }
                    val batch = listOf(snapshot)
                    val error = host.coordinator.snapshotValidationError(channel, batch)
                    if (error != null) { result(step, label, error); return@withTransientPreparation }
                    if (!live() || !host.sameAccount()) {
                        result(step, label, stop = "账号已切换，剩余消息未发送"); return@withTransientPreparation
                    }
                    val handle = host.coordinator.enqueueScheduledSnapshots(channel, batch, targets,
                        originalApp = kind.appType != null) { success, expected, canceled ->
                        val failure = if (expected > 0 && success == expected) null else "发送未全部确认（$success/$expected 个收件人）"
                        result(step, label, failure, paced = true, record = kind.record,
                            stop = if (canceled) "发送已停止，剩余消息未发送" else null)
                    }
                    if (handle == null) result(step, label, "发送通道未接收此条")
                    else {
                        step.handle.set(handle)
                        if (!live() || waiting.get() !== step) step.handle.getAndSet(null)?.stopPending()
                    }
                }
            } catch (failure: Exception) {
                context.report(failure)
                result(step, label, "准备或发送此消息失败")
            }
        }

        private fun result(step: Step, label: String, error: String? = null, paced: Boolean = false,
            record: Boolean = false, stop: String? = null) {
            if (!live()) return
            if (!main.post {
                if (!live() || !waiting.compareAndSet(step, null)) return@post
                if (stop != null && !paced) { finish("第 ${index + 1} 条（$label）：$stop"); return@post }
                index++
                if (error != null) failures += "第 $index 条（$label）：$error"
                else {
                    delivered++
                    if (record) records++
                }
                if (stop != null || index == total) finish(stop)
                else if (!main.postDelayed(next, if (paced) ForwardSendPolicy.MIN_SEND_INTERVAL_MS else 0L))
                    finish("转发排程已停止，剩余 ${total - index} 条未处理")
            }) cancel()
        }

        private fun release(): Boolean {
            if (!stopped.compareAndSet(false, true)) return false
            sources.set(null)
            main.removeCallbacks(next)
            waiting.getAndSet(null)?.handle?.getAndSet(null)?.stopPending()
            active.compareAndSet(this, null)
            return true
        }

        fun cancel() { if (release()) progress?.close() }

        private fun finish(note: String?) {
            if (!release()) return
            val page = activity.get()?.takeUnless { it.isFinishing || it.isDestroyed }
            val dialog = progress ?: return
            if (page == null || !context.isActive()) { dialog.close(); return }
            val summary = "已完成 $delivered/$total 条" +
                (if (records == 0) "" else "（原消息 ${delivered - records} 条，记录 $records 条）") +
                (if (note == null) "" else "\n$note")
            if (failures.isEmpty() && note == null && records == 0) {
                dialog.close()
                Toast.makeText(page, "$title：$summary", Toast.LENGTH_SHORT).show()
            } else dialog.transition { showResult(page, summary, failures, 0) }
        }
    }

    private fun showResult(activity: Activity, summary: String, errors: List<String>, page: Int) {
        val offset = page * 6
        val end = minOf(offset + 6, errors.size)
        val detail = errors.subList(offset, end).joinToString("\n", prefix = if (errors.isEmpty()) "" else "\n")
        val choices = buildList {
            if (page > 0) add("上一页" to page - 1)
            if (end < errors.size) add("下一页" to page + 1)
            add("关闭" to -1)
        }
        host.ui.showChoices(activity, "N转发结果", summary + detail, choices.map { it.first to "" },
            onSelected = { index -> choices[index].second.takeIf { it >= 0 }?.let { showResult(activity, summary, errors, it) } },
            onDismiss = {})
    }
}
