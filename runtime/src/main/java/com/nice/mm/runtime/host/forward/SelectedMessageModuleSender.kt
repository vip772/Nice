package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext

import android.app.Activity
import android.content.Intent
import android.os.Looper
import java.io.File
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.UUID

internal class SelectedMessageModuleSender(
    private val host: ForwardHost,
    private val logger: (String, Throwable?) -> Unit
) {
    private val context = host.context
    @Volatile private var closed = false
    private val sendBudget = SelectedSendBudget()
    private val main = ForwardHandler(context)
    private val batches = ConcurrentLinkedDeque<SendBatch>()
    private val admissions = java.util.concurrent.ConcurrentHashMap<String, SendBatch>()
    private val retainedBatches = java.util.concurrent.ConcurrentHashMap<String, SendBatch>()
    @Volatile private var activeBatch: SendBatch? = null
    private var activeToken = ""
    private var activeRetransmitTargets = emptyList<String>()
    private var timeoutRunnable: Runnable? = null

    fun enqueue(
        snapshots: List<SelectedMessageSnapshot>,
        targetIds: List<String>,
        targetIntervalSeconds: Int = 0,
        itemIntervalSeconds: Int = 0,
        originalApp: Boolean = false,
        onComplete: ((success: Int, total: Int, canceled: Boolean) -> Unit)? = null
    ): SelectedMessageSendHandle? {
        return enqueueInternal(snapshots, targetIds, targetIntervalSeconds, itemIntervalSeconds, onComplete, originalApp)
    }

    fun enqueueMassSend(
        snapshots: List<SelectedMessageSnapshot>,
        targetIds: List<String>,
        targetIntervalSeconds: Int = 0,
        itemIntervalSeconds: Int = 0,
        onComplete: ((success: Int, total: Int, canceled: Boolean) -> Unit)? = null
    ): SelectedMessageSendHandle? {
        return enqueueInternal(
            snapshots,
            targetIds,
            targetIntervalSeconds,
            itemIntervalSeconds,
            onComplete
        )
    }

    private fun enqueueInternal(
        snapshots: List<SelectedMessageSnapshot>,
        targetIds: List<String>,
        targetIntervalSeconds: Int,
        itemIntervalSeconds: Int,
        onComplete: ((success: Int, total: Int, canceled: Boolean) -> Unit)?,
        originalApp: Boolean = false
    ): SelectedMessageSendHandle? {
        com.nice.mm.runtime.host.HostEnvironment.requireWorker()
        if (closed || snapshots.isEmpty()) return null
        val lease = sendBudget.acquire(snapshots, targetIds.size) ?: return null
        var accepted = false
        try {
            val messages = snapshots.filter { it.retransmit != null || it.voicePath.isNotBlank() }
            val targets = targetIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            if (messages.size != snapshots.size || targets.isEmpty()) return null
            val globalIntervalSeconds = 0
            val targetDelayMillis = maxOf(
                ForwardSendPolicy.MIN_SEND_INTERVAL_MS,
                maxOf(targetIntervalSeconds, globalIntervalSeconds).coerceIn(0, 3600) * 1000L
            )
            val itemDelayMillis = maxOf(
                NEXT_MESSAGE_DELAY_MS,
                maxOf(itemIntervalSeconds, globalIntervalSeconds).coerceIn(0, 3600) * 1000L
            )
            val batchId = UUID.randomUUID().toString()
            val batch = SendBatch(
                batchId,
                messages,
                targets,
                { success, total, canceled ->
                    if (lease.release()) {
                        val finished = synchronized(this) { retainedBatches.remove(batchId) }
                        finished?.let { try { releaseFiles(it) } catch (failure: Throwable) { context.report(failure) } }
                        try { onComplete?.invoke(success, total, canceled) }
                        catch (error: Throwable) {
                            try { logger("群发助手完成回调失败", error) } catch (_: Throwable) { }
                        }
                    }
                },
                fileLease = host.disk.retain(messages.flatMap { listOf(it.retransmit?.fileName.orEmpty(), it.voicePath, it.imagePath) }),
                targetDelayMillis = targetDelayMillis,
                itemDelayMillis = itemDelayMillis,
                originalApp = originalApp
            )
            synchronized(this) {
                if (closed) { releaseFiles(batch); return null }
                retainedBatches[batch.id] = batch
                admissions[batch.id] = batch
                if (!main.post {
                    synchronized(this) {
                        if (admissions.remove(batch.id) == null) return@post
                        if (closed) { notifyStopped(batch); return@post }
                        batches.addLast(batch)
                    }
                    if (activeBatch == null) startNextBatch()
                }) {
                    admissions.remove(batch.id)
                    retainedBatches.remove(batch.id)
                    releaseFiles(batch)
                    return null
                }
            }
            accepted = true
            return SelectedMessageSendHandle { cancel(batchId) }.withStopPending { stopPending(batchId) }
        } finally {
            if (!accepted) lease.release()
        }
    }

    fun handleRetransmitDone(activity: Activity): Boolean {
        if (closed) return false
        val token = activity.intent?.getStringExtra(EXTRA_TOKEN).orEmpty()
        if (token.isBlank() || token != activeToken) return false
        val batch = activeBatch ?: return false
        timeoutRunnable?.let(main::removeCallbacks)
        timeoutRunnable = null
        val completedTargets = activeRetransmitTargets
        batch.success += completedTargets.size
        advanceTargets(batch, completedTargets.size, ForwardSendPolicy.RETRANSMIT_BATCH_INTERVAL_MS)
        val result = Intent().apply {
            putStringArrayListExtra("SendMsgUsernames", ArrayList(completedTargets))
            putExtra("sendResult", 0)
        }
        activity.setResult(Activity.RESULT_OK, result)
        activity.finish()
        return true
    }

    // Media branches can finish without the generic done callback.
    // Closing is not proof of success; release the wait without counting delivery.
    fun handleRetransmitFinished(activity: Activity) {
        val token = activity.intent?.getStringExtra(EXTRA_TOKEN).orEmpty()
        if (closed || token.isBlank() || token != activeToken) return
        val batch = activeBatch ?: return
        try { logger("微信重发页面已结束但未返回发送结果", null) } catch (_: Throwable) { }
        advanceTargets(batch, activeRetransmitTargets.size, ForwardSendPolicy.RETRANSMIT_BATCH_INTERVAL_MS)
    }
    private fun startNextBatch() {
        val batch = synchronized(this) {
            if (closed || activeBatch != null) return
            batches.pollFirst()?.also { activeBatch = it }
        } ?: return
        batch.total = batch.snapshots.size * batch.targets.size
        sendCurrent(batch)
    }
    private fun sendCurrent(batch: SendBatch) {
        if (closed || activeBatch !== batch) return
        if (batch.stopRequested) { finishStopped(batch); return }
        if (batch.index >= batch.snapshots.size) {
            val callback = batch.completion
            val success = batch.success
            val total = batch.total
            activeBatch = null
            activeToken = ""
            callback.finish(success, total, false)
            startNextBatch()
            return
        }
        if (batch.preparing) return
        val snapshot = batch.snapshots[batch.index]
        batch.preparing = true
        try { context.submit {
            synchronized(this) {
                if (closed || activeBatch !== batch || !batch.completion.enter()) return@submit
                batch.working = true
            }
            var plan: DirectSendPlan? = null
            var sent = false
            var failed = false
            try {
                if (closed || batch.stopRequested) return@submit
                plan = directPlan(batch, snapshot)
                if (!closed && !batch.stopRequested && host.sameAccount()) {
                    if (plan != null) sent = sendDirectTarget(batch, snapshot, plan)
                } else batch.stopRequested = true
            } catch (failure: Throwable) { failed = true; context.report(failure) }
            finally {
                synchronized(this) { batch.working = false }
                // No payload access after leave: stop may now release this batch.
                batch.completion.leave()
                synchronized(this) {
                    if (!closed && context.isActive() && !main.post {
                        batch.preparing = false
                        if (closed || activeBatch !== batch) return@post
                        if (batch.stopRequested) finishStopped(batch)
                        else if (failed || plan != null) {
                            if (sent) batch.success++
                            advanceTargets(batch, 1, ForwardSendPolicy.MIN_SEND_INTERVAL_MS)
                        } else launchRetransmit(batch, snapshot)
                    }) { batch.preparing = false; abandon(batch) }
                }
            }
        } } catch (failure: java.util.concurrent.RejectedExecutionException) {
            batch.preparing = false
            context.report(failure)
            finishStopped(batch)
        }
    }

    private fun launchRetransmit(batch: SendBatch, snapshot: SelectedMessageSnapshot) {
        if (closed || batch.stopRequested || activeBatch !== batch) return
        val payload = snapshot.retransmit
        if (payload == null) {
            completeCurrentMessage(batch)
            return
        }
        if (batch.targetIndex >= batch.targets.size) {
            completeCurrentMessage(batch)
            return
        }
        val retransmitTargets = batch.targets.subList(
            batch.targetIndex,
            (batch.targetIndex + ForwardSendPolicy.RETRANSMIT_TARGET_BATCH_SIZE)
                .coerceAtMost(batch.targets.size)
        ).toList()
        val token = UUID.randomUUID().toString()
        activeToken = token
        activeRetransmitTargets = retransmitTargets
        val activity = host.activity() as? Activity
        val launchContext = activity ?: host.application
        val intent = Intent().apply {
            setClassName(host.application.packageName, MSG_RETRANSMIT_UI)
            if (activity == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("Retr_MsgQuickShare", true)
            putExtra("Select_Conv_User", retransmitTargets.joinToString(","))
            putExtra("custom_send_text", "")
            putExtra("Retr_Msg_Type", payload.retrType)
            putExtra("Retr_Msg_Id", payload.msgId)
            putExtra("Retr_MsgTalker", payload.sourceTalker)
            putExtra("Retr_Msg_content", payload.content)
            putExtra("Retr_File_Name", if ((snapshot.type and 0xffff) in setOf(43, 62)) {
                snapshot.imagePath.ifBlank { payload.fileName }
            } else payload.fileName)
            putExtra("Edit_Mode_Sigle_Msg", true)
            putExtra("Retr_MsgFromScene", payload.msgFromScene)
            putExtra("Retr_show_success_tips", false)
            putExtra("Retr_go_to_chattingUI", false)
            putExtra("Retr_start_where_you_are", true)
            putExtra("scene_from", 17)
            putExtra(EXTRA_TOKEN, token)
            if (payload.length > 0) putExtra("Retr_length", payload.length)
        }
        val fileToken = host.disk.handoff(intent.getStringExtra("Retr_File_Name").orEmpty(), intent)
        runCatching { launchContext.startActivity(intent) }
            .onSuccess {
                synchronized(this) {
                    if (!closed && activeBatch === batch && activeToken == token) {
                        timeoutRunnable = Runnable { handleTimeout(token) }.also {
                            if (!main.postDelayed(it, SEND_TIMEOUT_MS)) abandon(batch)
                        }
                    }
                }
            }
            .onFailure {
                host.disk.cancel(fileToken)
                logger("群发助手启动微信重发失败", it)
                advanceTargets(
                    batch,
                    retransmitTargets.size,
                    ForwardSendPolicy.RETRANSMIT_BATCH_INTERVAL_MS
                )
            }
    }

    private fun handleTimeout(token: String) {
        if (closed) return
        if (token != activeToken) return
        logger("群发助手等待微信重发完成超时", null)
        (host.activity() as? Activity)
            ?.takeIf { it.intent?.getStringExtra(EXTRA_TOKEN) == token }
            ?.finish()
        val completedCount = activeRetransmitTargets.size
        activeBatch?.let {
            advanceTargets(it, completedCount, ForwardSendPolicy.RETRANSMIT_BATCH_INTERVAL_MS)
        }
    }

    private fun directPlan(batch: SendBatch, snapshot: SelectedMessageSnapshot): DirectSendPlan? {
        if (batch.preparedSnapshotIndex == batch.index) return batch.directPlan
        val type = snapshot.type and 0xffff
        if (batch.originalApp && type == WeChatMessageTypes.APP) return null
        val payload = snapshot.retransmit
        val messageApi = host.message().sender() ?: host.messages()
        val mediaApi = host.media()
        val videoPath = if (type == 43 || type == 62) resolveVideoPath(snapshot) else ""
        val source = when (type) {
            3 -> if (snapshot.msgId <= 0L) resolveImagePath(snapshot) else ""
            34 -> snapshot.voicePath
            43, 62 -> videoPath
            47 -> emojiSource(snapshot)
            else -> ""
        }
        val canHandle = when (type) {
            1, 42, 48 -> messageApi != null && !payload?.content.isNullOrBlank()
            49 -> !snapshot.isFile() && messageApi != null && !payload?.content.isNullOrBlank()
            3 -> mediaApi?.images()?.canSendSilently() == true && source.isNotBlank() && File(source).isFile
            34, 43, 47, 62 -> mediaApi != null && source.isNotBlank() &&
                (type == 47 || File(source).isFile)
            else -> false
        }
        batch.preparedSnapshotIndex = batch.index
        batch.directPlan = if (canHandle) DirectSendPlan(type, source) else null
        if (canHandle && source.isNotBlank()) batch.resolvedFiles.add(host.disk.retain(listOf(source)))
        return batch.directPlan
    }

    private fun sendDirectTarget(
        batch: SendBatch,
        snapshot: SelectedMessageSnapshot,
        plan: DirectSendPlan
    ): Boolean {
        if (batch.targetIndex >= batch.targets.size) return false
        val target = batch.targets[batch.targetIndex]
        val sent = runCatching {
            val messageApi = host.message().sender() ?: host.messages()
            val mediaApi = host.media()
            val content = snapshot.retransmit?.content.orEmpty()
            when (plan.type) {
                1 -> messageApi?.sendText(target, content) == true
                3 -> mediaApi?.images()?.send(target, plan.source) == true
                34 -> mediaApi?.voices()?.send(target, plan.source, snapshot.voiceDurationMillis,
                    currentOperation = { !closed && !batch.stopRequested }) == true
                42 -> messageApi?.sendRaw(target, content, 42) == true
                43, 62 -> mediaApi?.videos()?.send(target, plan.source) == true
                47 -> mediaApi?.sendEmoji(target, plan.source) == true
                48 -> messageApi?.sendRaw(target, content, 48) == true
                49 -> messageApi?.sendXml(target, content) == true
                else -> false
            }
        }.onFailure {
            logger("群发助手模块发送失败", it)
        }.getOrDefault(false)
        return sent
    }

    private fun resolveImagePath(snapshot: SelectedMessageSnapshot): String =
        host.mediaFiles.image(snapshot)
    private fun resolveVideoPath(snapshot: SelectedMessageSnapshot): String =
        host.mediaFiles.video(snapshot)
    private fun emojiSource(snapshot: SelectedMessageSnapshot): String {
        val payload = snapshot.retransmit
        val fileName = payload?.fileName.orEmpty().trim()
        if (File(fileName).isFile || fileName.matches(Regex("[0-9a-fA-F]{32}"))) return fileName
        val content = payload?.content.orEmpty().ifBlank { snapshot.content }
        return WeChatMessage.xmlAttr(content, "md5")
            .ifBlank { WeChatMessage.xmlTag(content, "md5") }
    }

    private fun completeCurrentMessage(batch: SendBatch) {
        if (closed || activeBatch !== batch) return
        if (batch.stopRequested) { finishStopped(batch); return }
        activeToken = ""
        activeRetransmitTargets = emptyList()
        timeoutRunnable?.let(main::removeCallbacks)
        timeoutRunnable = null
        batch.index++
        batch.targetIndex = 0
        batch.preparedSnapshotIndex = -1
        batch.directPlan = null
        if (batch.index >= batch.snapshots.size) {
            if (!main.post { sendCurrent(batch) }) abandon(batch)
        } else {
            if (!main.postDelayed({ sendCurrent(batch) }, batch.itemDelayMillis)) abandon(batch)
        }
    }

    private fun advanceTargets(batch: SendBatch, count: Int, delayMillis: Long) {
        if (closed || activeBatch !== batch) return
        if (batch.stopRequested) { finishStopped(batch); return }
        activeToken = ""
        activeRetransmitTargets = emptyList()
        timeoutRunnable?.let(main::removeCallbacks)
        timeoutRunnable = null
        batch.targetIndex = (batch.targetIndex + count).coerceAtMost(batch.targets.size)
        if (batch.targetIndex >= batch.targets.size) {
            completeCurrentMessage(batch)
        } else {
            if (!main.postDelayed({ sendCurrent(batch) }, maxOf(delayMillis, batch.targetDelayMillis))) abandon(batch)
        }
    }

    private fun stopPending(batchId: String) {
        if (closed) return
        val requested = synchronized(this) { retainedBatches[batchId]?.also { it.stopRequested = true } } ?: return
        if (!main.post {
            if (closed) return@post
            val active = activeBatch
            if (active?.id == batchId) {
                active.stopRequested = true
                if (activeToken.isEmpty() && !active.preparing) finishStopped(active)
            } else {
                val iterator = batches.iterator()
                while (iterator.hasNext()) {
                    val pending = iterator.next()
                    if (pending.id != batchId) continue
                    iterator.remove()
                    pending.completion.finish(0, pending.snapshots.size * pending.targets.size, true)
                    break
                }
            }
        }) {
            abandon(requested)
        }
    }
    private fun finishStopped(batch: SendBatch) {
        if (activeBatch !== batch || batch.preparing) return
        timeoutRunnable?.let(main::removeCallbacks)
        timeoutRunnable = null
        activeBatch = null
        activeToken = ""
        activeRetransmitTargets = emptyList()
        batch.completion.finish(batch.success, batch.total, true)
        startNextBatch()
    }
    private fun cancel(batchId: String) {
        stopPending(batchId)
    }
    private fun abandon(batch: SendBatch) {
        synchronized(this) {
            batch.stopRequested = true
            admissions.remove(batch.id)
            batches.remove(batch)
            if (activeBatch === batch) activeBatch = null
        }
        notifyStopped(batch)
    }
    private fun notifyStopped(batch: SendBatch) {
        try { batch.completion.finish(batch.success, batch.snapshots.size * batch.targets.size, true) }
        catch (error: Throwable) { try { logger("群发助手关闭回调失败", error) } catch (_: Throwable) { } }
    }
    fun shutdown() {
        val stopped = synchronized(this) {
            if (closed) return
            closed = true
            sendBudget.close()
            // Snapshot the owner table, not a Handler transition between two containers.
            retainedBatches.values.toList().also {
                admissions.clear()
                batches.clear()
            }
        }
        main.removeCallbacksAndMessages(null)
        timeoutRunnable = null
        activeBatch = null
        activeToken = ""
        activeRetransmitTargets = emptyList()
        stopped.forEach(::notifyStopped)
    }
    private fun releaseFiles(batch: SendBatch) {
        val lease = synchronized(batch) { batch.fileLease.also { batch.fileLease = null } }
        lease?.close()
        while (true) (batch.resolvedFiles.poll() ?: break).close()
    }
    private data class SendBatch(
        val id: String,
        val snapshots: List<SelectedMessageSnapshot>,
        val targets: List<String>,
        val onComplete: ((Int, Int, Boolean) -> Unit)?,
        @Volatile var stopRequested: Boolean = false,
        @Volatile var preparing: Boolean = false,
        @Volatile var working: Boolean = false,
        var fileLease: AutoCloseable? = null,
        val resolvedFiles: java.util.concurrent.ConcurrentLinkedQueue<AutoCloseable> = java.util.concurrent.ConcurrentLinkedQueue(),
        var index: Int = 0,
        var targetIndex: Int = 0,
        var success: Int = 0,
        var total: Int = 0,
        var preparedSnapshotIndex: Int = -1,
        var directPlan: DirectSendPlan? = null,
        val targetDelayMillis: Long,
        val itemDelayMillis: Long,
        val originalApp: Boolean
    ) {
        val completion = ForwardBatchCompletion { success, total, canceled -> onComplete?.invoke(success, total, canceled) }
    }

    private data class DirectSendPlan(
        val type: Int,
        val source: String
    )

    companion object {
        const val MSG_RETRANSMIT_UI = "com.tencent.mm.ui.transmit.MsgRetransmitUI"
        const val EXTRA_TOKEN = "hchat_selected_message_send_token"
        private const val SEND_TIMEOUT_MS = 120_000L
        private const val NEXT_MESSAGE_DELAY_MS = 350L
    }
}
