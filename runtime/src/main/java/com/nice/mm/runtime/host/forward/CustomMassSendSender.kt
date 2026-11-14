package com.nice.mm.runtime.host.forward

import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException

/** Pacing uses owned delayed callbacks. No shared worker waits between sends. */
internal class CustomMassSendModuleSender(
    private val host: ForwardHost,
    private val logger: (String, Throwable?) -> Unit
) {
    private val context = host.context
    private val main = ForwardHandler(context)
    private val budget = SelectedSendBudget()
    private val operations = ConcurrentHashMap<String, Operation>()
    @Volatile private var closed = false

    fun enqueue(items: List<ScheduledTaskContentItem>, targetIds: List<String>,
        targetIntervalSeconds: Int, itemIntervalSeconds: Int,
        onComplete: ((Int, Int, Boolean) -> Unit)? = null): SelectedMessageSendHandle? {
        HostEnvironment.requireWorker()
        if (closed) return null
        val contents = items.mapNotNull { item -> item.value.trim().takeIf { it.isNotEmpty() &&
            item.type in ScheduledTaskSettings.TYPE_TEXT..ScheduledTaskSettings.TYPE_FAVORITE }?.let { item.copy(value = it) } }
        val targets = targetIds.map(String::trim).filter(String::isNotBlank).distinct()
        val permit = budget.acquire(contents.size, targets.size) ?: return null
        var files: AutoCloseable? = null
        var accepted = false
        try {
            files = host.disk.retain(contents.map { it.value })
            val operation = Operation(UUID.randomUUID().toString(), contents, targets, permit, files,
                maxOf(ForwardSendPolicy.MIN_SEND_INTERVAL_MS, targetIntervalSeconds.coerceIn(0, 3600) * 1000L),
                maxOf(ForwardSendPolicy.MIN_SEND_INTERVAL_MS, itemIntervalSeconds.coerceIn(0, 3600) * 1000L), onComplete)
            synchronized(this) {
                if (closed) return null
                operations[operation.id] = operation
                if (!schedule(operation, 0)) { operations.remove(operation.id); return null }
                accepted = true
            }
            return SelectedMessageSendHandle { cancel(operation) }.withStopPending { cancel(operation) }
        } finally { if (!accepted) { try { files?.close() } finally { permit.release() } } }
    }

    private fun schedule(operation: Operation, delay: Long): Boolean {
        val next = Runnable { step(operation) }
        operation.next = next
        return main.postDelayed(next, delay)
    }

    private fun step(operation: Operation) {
        val stop = synchronized(this) {
            operation.next = null
            if (operation.finished || closed) return
            if (operation.pending) return
            if (operation.canceled || operation.target >= operation.targets.size) true
            else { operation.pending = true; false }
        }
        if (stop) { finish(operation); return }
        val serial = synchronized(this) { ++operation.serial }
        try { context.submit {
            synchronized(this) {
                if (closed || operation.finished || operation.canceled || operation.serial != serial) {
                    operation.pending = false
                    // A queued task never reads files after cancel/close has released them.
                    return@submit
                }
                operation.working = true
            }
            var sent = false
            var asynchronous = false
            try {
                if (!operation.canceled && host.sameAccount()) {
                    val talker = operation.targets[operation.target]
                    val item = operation.items[operation.item]
                    val display = if (item.value.contains("%friendName%")) host.getDisplayName(talker).ifBlank { talker } else talker
                    if (item.type == ScheduledTaskSettings.TYPE_FAVORITE &&
                        host.mediaSender.favorites().get(item.value.toLongOrNull() ?: 0L)?.type == 3) {
                        val handle = host.favoriteVoiceSends.enqueue(item.value.toLong(), talker) { success ->
                            completeStep(operation, serial, success)
                        }
                        if (handle != null) {
                            asynchronous = true
                            val canceled = synchronized(this) {
                                if (operation.working && operation.serial == serial) operation.favoriteSend = handle
                                closed || operation.canceled || operation.finished || operation.serial != serial
                            }
                            if (canceled) handle.cancel()
                        }
                    } else sent = send(item, talker, display)
                } else operation.canceled = true
            } catch (failure: Throwable) {
                try { logger("自定义群发失败", failure) } catch (report: Throwable) { context.report(report) }
            }
            finally { if (!asynchronous) completeStep(operation, serial, sent) }
        } } catch (failure: RejectedExecutionException) {
            synchronized(this) { operation.pending = false; operation.canceled = true }
            context.report(failure)
            finish(operation)
        }
    }

    private fun completeStep(operation: Operation, serial: Long, sent: Boolean) {
        val stopped = synchronized(this) {
            if (!operation.working || operation.serial != serial) return
            operation.working = false
            operation.pending = false
            operation.favoriteSend = null
            if (sent) operation.success++
            operation.item++
            val end = !sent || operation.item >= operation.items.size
            if (end) { operation.item = 0; operation.target++ }
            if (closed || !context.isActive() || operation.canceled || operation.target >= operation.targets.size) true
            else if (!schedule(operation, if (end) operation.targetDelay else operation.itemDelay)) {
                operation.canceled = true; true
            } else false
        }
        if (stopped) finish(operation)
    }

    private fun send(item: ScheduledTaskContentItem, talker: String, display: String): Boolean = when (item.type) {
        ScheduledTaskSettings.TYPE_TEXT -> host.messageSender.sendText(talker, item.value.replace("%friendName%", display))
        ScheduledTaskSettings.TYPE_XML -> host.messageSender.sendXml(talker, item.value.replace("%friendName%", display))
        ScheduledTaskSettings.TYPE_FAVORITE -> host.mediaSender.favorites().send(talker, item.value)
        else -> if (!File(item.value).isFile) false else when (item.type) {
            ScheduledTaskSettings.TYPE_IMAGE -> host.images.sendOriginal(talker, item.value)
            ScheduledTaskSettings.TYPE_VIDEO -> host.videos.send(talker, item.value)
            ScheduledTaskSettings.TYPE_FILE -> host.mediaSender.sendFile(talker, item.value, File(item.value).name)
            ScheduledTaskSettings.TYPE_EMOJI -> host.mediaSender.sendEmoji(talker, item.value)
            ScheduledTaskSettings.TYPE_VOICE -> host.voices.send(talker, item.value)
            else -> false
        }
    }

    private fun cancel(operation: Operation) {
        synchronized(this) { operation.canceled = true }
        operation.favoriteSend?.cancel()
        finish(operation)
    }

    private fun finish(operation: Operation) {
        val next = synchronized(this) {
            if (operation.finished || operation.working) return
            operation.finished = true
            operations.remove(operation.id)
            operation.next.also { operation.next = null }
        }
        next?.let(main::removeCallbacks)
        try { operation.files.close() }
        catch (failure: Throwable) { context.report(failure) }
        finally { operation.permit.release() }
        try { operation.complete?.invoke(operation.success,
            operation.items.size * operation.targets.size, operation.canceled || closed || !context.isActive()) }
        catch (failure: Throwable) { context.report(failure) }
    }

    fun shutdown() {
        val pending = synchronized(this) {
            if (closed) return
            closed = true
            operations.values.toList().onEach { it.canceled = true }
        }
        budget.close()
        main.removeCallbacksAndMessages(null)
        pending.forEach { it.favoriteSend?.cancel(); finish(it) }
    }

    private class Operation(val id: String, val items: List<ScheduledTaskContentItem>, val targets: List<String>,
        val permit: SelectedSendBudget.Lease, val files: AutoCloseable, val targetDelay: Long, val itemDelay: Long,
        val complete: ((Int, Int, Boolean) -> Unit)?) {
        @Volatile var favoriteSend: SelectedMessageSendHandle? = null
        @Volatile var canceled = false
        var finished = false
        var serial = 0L
        var pending = false
        var working = false
        var next: Runnable? = null
        var target = 0
        var item = 0
        var success = 0
    }
}
