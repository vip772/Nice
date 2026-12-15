package com.nice.mm.runtime.host.forward

import com.nice.mm.core.host.HostNotReadyException
import android.media.MediaMetadataRetriever
import android.os.Looper
import java.io.File
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.UUID

internal class OfficialMassSendSender(
    private val host: ForwardHost,
    private val logger: (String, Throwable?) -> Unit
) {
    private val context = host.context
    @Volatile private var closed = false
    private val sendBudget = SelectedSendBudget()
    private val resources = ForwardScope(context)
    private val main = ForwardHandler(context)
    private val batches = ConcurrentLinkedDeque<SendBatch>()
    private val admissions = java.util.concurrent.ConcurrentHashMap<String, SendBatch>()
    private val retainedBatches = java.util.concurrent.ConcurrentHashMap<String, SendBatch>()
    @Volatile private var runtime: MassSendRuntime? = null
    @Volatile private var activeBatch: SendBatch? = null
    @Volatile private var activeScene: Any? = null
    @Volatile private var activeInfo: Any? = null
    private var timeoutRunnable: Runnable? = null
    @Volatile private var callbackHookInstalled = false

    @Synchronized
    fun install(storage: Any?): Boolean {
        if (closed) return false
        val resolved = locateRuntime(storage)
        runtime = resolved
        if (callbackHookInstalled) return true
        context.after(resolved.sceneEndMethod) { call -> if (!closed) handleSceneEnd(call.receiver(), call.arguments()) }
        callbackHookInstalled = true
        return true
    }

    fun enqueue(
        snapshots: List<SelectedMessageSnapshot>,
        targetIds: List<String>,
        targetIntervalSeconds: Int = 0,
        itemIntervalSeconds: Int = 0,
        onComplete: ((success: Int, total: Int, canceled: Boolean) -> Unit)? = null
    ): SelectedMessageSendHandle? {
        com.nice.mm.runtime.host.HostEnvironment.requireWorker()
        if (closed || !callbackHookInstalled) return null
        val lease = sendBudget.acquire(snapshots, targetIds.size) ?: return null
        var accepted = false
        val prepared = ArrayList<PreparedSnapshot>()
        var fileLease: AutoCloseable? = null
        try {
            val resolved = runtime ?: return null
            val targets = targetIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            if (snapshots.isEmpty() || targets.isEmpty()) return null
            if (snapshots.any { !isSupported(it, resolved) }) return null
            snapshots.forEach { snapshot ->
                val type = snapshot.type and 0xffff
                val emoji = if (type == 47) prepareEmojiPayload(snapshot) else null
                val voice = if (type == 34) prepareVoicePayload(snapshot) else null
                if (type == 47 && emoji == null) return null
                if (type == 34 && voice == null) return null
                prepared.add(PreparedSnapshot(snapshot, emoji, voice))
            }
            val jobs = targets.chunked(contactLimit(resolved)).flatMapIndexed { targetBatchIndex, contactBatch ->
                prepared.map { item ->
                    SendJob(
                        item.snapshot,
                        contactBatch,
                        item.emojiPayload,
                        item.voicePayload,
                        targetBatchIndex
                    )
                }
            }
            if (jobs.isEmpty()) return null
            val globalTargetIntervalSeconds =
                0 * 60L
            val globalItemIntervalSeconds =
                0.toLong()
            fileLease = host.disk.retain(snapshots.flatMap { listOf(it.retransmit?.fileName.orEmpty(), it.voicePath, it.imagePath) })
            val batchId = UUID.randomUUID().toString()
            val batch = SendBatch(
                id = batchId,
                jobs = jobs,
                fileLease = fileLease,
                total = snapshots.size * targets.size,
                onComplete = { success, total, canceled ->
                    if (lease.release()) {
                        val finished = synchronized(this) { retainedBatches.remove(batchId) }
                        finished?.let { try { releaseFiles(it) } catch (failure: Throwable) { context.report(failure) } }
                        try { onComplete?.invoke(success, total, canceled) }
                        catch (error: Throwable) {
                            try { logger("群发助手完成回调失败", error) } catch (_: Throwable) { }
                        }
                    }
                },
                targetBatchDelayMillis = maxOf(
                    targetIntervalSeconds.coerceIn(0, 3600).toLong(),
                    globalTargetIntervalSeconds
                ) * 1000L,
                itemDelayMillis = maxOf(
                    itemIntervalSeconds.coerceIn(0, 3600).toLong(),
                    globalItemIntervalSeconds
                ) * 1000L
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
            if (!accepted) {
                lease.release()
                fileLease?.close()
                prepared.mapNotNull { it.voicePayload }.distinct().forEach { it.close() }
            }
        }
    }

    fun isAvailable(): Boolean = !closed && runtime != null && callbackHookInstalled

    fun enqueueCustom(
        items: List<ScheduledTaskContentItem>,
        targetIds: List<String>,
        targetIntervalSeconds: Int = 0,
        itemIntervalSeconds: Int = 0,
        onComplete: ((success: Int, total: Int, canceled: Boolean) -> Unit)? = null
    ): SelectedMessageSendHandle? {
        val snapshots = customSnapshots(items) ?: return null
        return enqueue(
            snapshots,
            targetIds,
            targetIntervalSeconds,
            itemIntervalSeconds,
            onComplete
        )
    }

    fun unsupportedCustomLabels(items: List<ScheduledTaskContentItem>): List<String> {
        val resolved = runtime ?: return items.map { MassSendContentPolicy.customTypeLabel(it.type) }.distinct()
        return items.mapNotNull { item ->
            val snapshot = customSnapshot(item, 0)
            if (snapshot == null || !isSupported(snapshot, resolved)) {
                MassSendContentPolicy.customTypeLabel(item.type)
            } else null
        }.distinct()
    }

    fun customPreparationError(items: List<ScheduledTaskContentItem>): String? {
        val snapshots = customSnapshots(items) ?: return "原生群发内容无效"
        return preparationError(snapshots)
    }

    fun unsupportedLabels(snapshots: List<SelectedMessageSnapshot>): List<String> {
        val resolved = runtime ?: return snapshots.map { it.label() }.distinct()
        return snapshots.filterNot { isSupported(it, resolved) }.map { it.label() }.distinct()
    }

    fun preparationError(snapshots: List<SelectedMessageSnapshot>): String? {
        if (snapshots.any { (it.type and 0xffff) == 47 && prepareEmojiPayload(it) == null }) {
            return "无法读取原生群发表情"
        }
        return null
    }

    private fun customSnapshots(items: List<ScheduledTaskContentItem>): List<SelectedMessageSnapshot>? {
        val result = ArrayList<SelectedMessageSnapshot>(items.size)
        items.forEachIndexed { index, item ->
            result += customSnapshot(item, index) ?: return null
        }
        return result.takeIf { it.isNotEmpty() }
    }

    private fun customSnapshot(item: ScheduledTaskContentItem, index: Int): SelectedMessageSnapshot? {
        val nativeType = when (item.type) {
            ScheduledTaskSettings.TYPE_TEXT -> 1
            ScheduledTaskSettings.TYPE_IMAGE -> 3
            ScheduledTaskSettings.TYPE_VIDEO -> 43
            ScheduledTaskSettings.TYPE_EMOJI -> 47
            ScheduledTaskSettings.TYPE_VOICE -> 34
            ScheduledTaskSettings.TYPE_XML -> 49
            else -> return null
        }
        val value = item.value.trim()
        if (value.isBlank()) return null
        val now = System.currentTimeMillis()
        val retransmitMedia = nativeType == 3 || nativeType == 43 || nativeType == 47
        val payload = if (retransmitMedia) {
            val file = File(value)
            WeChatRetransmitPayload(
                msgId = now + index,
                sourceTalker = "",
                content = "",
                retrType = nativeType,
                msgFromScene = 2,
                fileName = value,
                length = file.length().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            )
        } else {
            null
        }
        return SelectedMessageSnapshot(
            msgId = now + index,
            type = nativeType,
            sourceTalker = "",
            content = if (nativeType == 1 || nativeType == 49) value else "",
            imagePath = if (nativeType == 43) value else "",
            createTime = now,
            retransmit = payload,
            voicePath = if (nativeType == 34) value else "",
            voiceDurationMillis = 0
        )
    }

    private fun startNextBatch() {
        val batch = synchronized(this) {
            if (closed || activeBatch != null) return
            batches.pollFirst()?.also { activeBatch = it }
        } ?: return
        sendCurrent(batch)
    }
    private fun sendCurrent(batch: SendBatch) {
        if (closed || activeBatch !== batch) return
        if (batch.stopRequested) { finishStopped(batch); return }
        if (batch.index >= batch.jobs.size) {
            val success = batch.success
            val total = batch.total
            val callback = batch.completion
            activeBatch = null
            activeScene = null
            activeInfo = null
            callback.finish(success, total, false)
            startNextBatch()
            return
        }
        val resolved = runtime
        if (resolved == null) {
            completeCurrent(batch, false)
            return
        }
        if (batch.preparing) return
        val job = batch.jobs[batch.index]
        batch.preparing = true
        try { context.submit {
            synchronized(this) {
                if (closed || activeBatch !== batch || !batch.completion.enter()) return@submit
                batch.working = true
            }
            var submitted = false
            try {
                if (closed || batch.stopRequested) return@submit
                if (!host.sameAccount()) { batch.stopRequested = true; return@submit }
                val info = createInfo(resolved, job.snapshot, job.targets.joinToString(";"), job.targets.size,
                    job.emojiPayload, job.voicePayload) ?: return@submit
                val mode = if ((job.snapshot.type and 0xffff) == 3) IMAGE_ORIGINAL_MODE else 0
                val scene = KavaReflector.newInstance(resolved.sceneConstructor, info, false, mode) ?: return@submit
                synchronized(this) {
                    if (closed || batch.stopRequested || activeBatch !== batch) return@submit
                    activeScene = scene
                    activeInfo = info
                }
                // Once entered, an exception cannot prove that the native queue rejected the scene.
                submitted = submitScene(resolved, scene, job.voicePayload)
            } catch (failure: Throwable) { context.report(failure) }
            finally {
                synchronized(this) { batch.working = false }
                // No payload access after leave: stop may now release this batch.
                batch.completion.leave()
                synchronized(this) {
                    if (!closed && context.isActive() && !main.post {
                        batch.preparing = false
                        if (closed || activeBatch !== batch) return@post
                        val callback = batch.pendingResult
                        batch.pendingResult = null
                        if (callback != null) completeCurrent(batch, callback)
                        else if (!submitted) {
                            if (batch.stopRequested) finishStopped(batch) else completeCurrent(batch, false)
                        } else {
                            timeoutRunnable = Runnable {
                                if (!closed && activeBatch === batch) completeCurrent(batch, false)
                            }.also { if (!main.postDelayed(it, timeoutFor(job.snapshot))) abandon(batch) }
                        }
                    }) { batch.preparing = false; abandon(batch) }
                }
            }
        } } catch (failure: java.util.concurrent.RejectedExecutionException) {
            batch.preparing = false
            context.report(failure)
            finishStopped(batch)
        }
    }
    private fun handleSceneEnd(scene: Any?, args: Array<Any?>?) {
        if (closed || scene == null) return
        val errType = (args?.getOrNull(1) as? Number)?.toInt() ?: -1
        val errCode = (args?.getOrNull(2) as? Number)?.toInt() ?: -1
        synchronized(this) {
            if (closed) return
            main.post {
                if (closed || scene !== activeScene) return@post
                val batch = activeBatch ?: return@post
                if (errType == 0 && errCode == 0) {
                    val status = activeInfo?.let { info ->
                        KavaReflector.readField(runtime?.statusField, info) as? Number
                    }?.toInt()
                    if (status != MASS_SEND_STATUS_DONE) return@post
                }
                val success = errType == 0 && errCode == 0
                if (batch.preparing) batch.pendingResult = success
                else completeCurrent(batch, success)
            }
        }
    }
    private fun completeCurrent(batch: SendBatch, success: Boolean) {
        if (closed || activeBatch !== batch) return
        timeoutRunnable?.let(main::removeCallbacks)
        timeoutRunnable = null
        activeScene = null
        activeInfo = null
        val job = batch.jobs.getOrNull(batch.index)
        if (success && job != null) batch.success += job.targets.size
        batch.index++
        if (batch.stopRequested) { finishStopped(batch); return }
        val next = batch.jobs.getOrNull(batch.index)
        if (job == null || next == null) {
            if (!main.post { sendCurrent(batch) }) abandon(batch)
            return
        }
        val configuredDelay = if (next.targetBatchIndex != job.targetBatchIndex) {
            batch.targetBatchDelayMillis
        } else {
            batch.itemDelayMillis
        }
        if (!main.postDelayed({ sendCurrent(batch) }, maxOf(NEXT_SEND_DELAY_MS, configuredDelay))) abandon(batch)
    }

    private fun stopPending(batchId: String) {
        if (closed) return
        val requested = synchronized(this) { retainedBatches[batchId]?.also { it.stopRequested = true } } ?: return
        if (!main.post {
            if (closed) return@post
            val active = activeBatch
            if (active?.id == batchId) {
                active.stopRequested = true
                if (activeScene == null && !active.preparing) finishStopped(active)
            } else {
                val iterator = batches.iterator()
                while (iterator.hasNext()) {
                    val pending = iterator.next()
                    if (pending.id != batchId) continue
                    iterator.remove()
                    pending.completion.finish(0, pending.total, true)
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
        activeScene = null
        activeInfo = null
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
        try { batch.completion.finish(batch.success, batch.total, true) }
        catch (error: Throwable) { try { logger("原生群发关闭回调失败", error) } catch (_: Throwable) { } }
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
        try { resources.close() } catch (error: Throwable) {
            try { logger("原生群发Hook释放失败", error) } catch (_: Throwable) { }
        }
        callbackHookInstalled = false
        runtime = null
        main.removeCallbacksAndMessages(null)
        timeoutRunnable = null
        activeBatch = null
        activeScene = null
        activeInfo = null
        stopped.forEach(::notifyStopped)
    }
    private fun isSupported(snapshot: SelectedMessageSnapshot, runtime: MassSendRuntime): Boolean {
        if (!MassSendContentPolicy.supportsOfficial(snapshot)) return false
        return when (snapshot.type and 0xffff) {
            1 -> snapshot.content.isNotBlank()
            3 -> File(snapshot.retransmit?.fileName.orEmpty()).isFile &&
                runtime.imageBuilder != null && runtime.storage != null
            34 -> File(snapshot.voicePath).isFile &&
                host.media()?.voices()?.canPrepareMassSend() == true
            43, 62 -> nativeVideoToken(snapshot).isNotBlank() && videoLocalPath(snapshot).isNotBlank()
            47 -> runtime.emojiRuntime != null && emojiSource(snapshot).isNotBlank()
            49 -> snapshot.content.isNotBlank()
            else -> false
        }
    }

    private fun createInfo(
        runtime: MassSendRuntime,
        snapshot: SelectedMessageSnapshot,
        contacts: String,
        count: Int,
        emojiPayload: ForwardEmojiPayload?,
        voicePayload: ForwardVoicePayload?
    ): Any? {
        val type = snapshot.type and 0xffff
        if (type == 3) {
            val storage = runtime.storage ?: return null
            val path = snapshot.retransmit?.fileName.orEmpty()
            return KavaReflector.invoke(
                runtime.imageBuilder,
                storage,
                path,
                contacts,
                count,
                IMAGE_ORIGINAL_MODE
            )
        }
        val info = KavaReflector.newInstance(runtime.infoConstructor) ?: return null
        val emojiBytes = if (type == 47) {
            val emojiRuntime = runtime.emojiRuntime ?: return null
            val payload = emojiPayload ?: return null
            buildEmojiBytes(emojiRuntime, payload) ?: return null
        } else {
            null
        }
        val content = when (type) {
            34 -> voicePayload?.fileName.orEmpty()
            43, 62 -> nativeVideoToken(snapshot)
            47 -> emojiPayload?.md5.orEmpty()
            else -> snapshot.retransmit?.content.orEmpty().ifBlank { snapshot.content }
        }
        write(info, "h", content)
        write(info, runtime.contactField, contacts)
        write(info, "n", count)
        write(info, "o", if (type == 62) 43 else type)
        write(info, "p", when (type) {
            34 -> voicePayload?.durationMillis ?: 0
            43, 62 -> videoDurationSeconds(snapshot)
            else -> 0
        })
        if (type == 43 || type == 62) write(info, "u", MASS_SEND_VIDEO_RESERVED)
        if (emojiBytes != null) {
            write(info, "r", emojiBytes.size)
            write(info, "y", emojiBytes)
        }
        return info
    }

    private fun prepareEmojiPayload(snapshot: SelectedMessageSnapshot): ForwardEmojiPayload? {
        val source = emojiSource(snapshot)
        if (source.isBlank()) return null
        return host.media()?.emojis()?.prepareMassSendPayload(source)
    }

    private fun prepareVoicePayload(snapshot: SelectedMessageSnapshot): ForwardVoicePayload? {
        if (!File(snapshot.voicePath).isFile) return null
        val voices = host.media()?.voices() ?: return null
        voices.existingMassSendPayload(
            snapshot.voiceFileName,
            snapshot.voiceDurationMillis
        )?.let { return it }
        return voices.prepareMassSendPayload(
            snapshot.voicePath,
            snapshot.voiceDurationMillis
        )
    }

    private fun emojiSource(snapshot: SelectedMessageSnapshot): String {
        val fileName = snapshot.retransmit?.fileName.orEmpty().trim()
        if (File(fileName).isFile || fileName.matches(Regex("[0-9a-fA-F]{32}"))) return fileName
        val content = snapshot.retransmit?.content.orEmpty().ifBlank { snapshot.content }
        return WeChatMessage.xmlAttr(content, "md5")
            .ifBlank { WeChatMessage.xmlTag(content, "md5") }
    }

    private fun nativeVideoToken(snapshot: SelectedMessageSnapshot): String {
        if (snapshot.sourceTalker.isBlank()) return ""
        return snapshot.imagePath.trim()
    }

    private fun videoLocalPath(snapshot: SelectedMessageSnapshot): String {
        val candidates = listOf(snapshot.retransmit?.fileName.orEmpty(), snapshot.imagePath)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        candidates.firstOrNull { File(it).isFile }?.let { return File(it).absolutePath }
        val videos = host.media()?.videos()
        return candidates.firstNotNullOfOrNull { token ->
            videos?.resolvePathToken(token)?.takeIf { it.isNotBlank() }
        } ?: candidates.firstOrNull().orEmpty()
    }

    private fun videoDurationSeconds(snapshot: SelectedMessageSnapshot): Int {
        snapshot.videoDurationSeconds.takeIf { it > 0 }?.let { return it }
        val raw = snapshot.retransmit?.content.orEmpty().ifBlank { snapshot.content }
        WeChatMessage.xmlAttr(raw, "playlength").toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        WeChatMessage.xmlTag(raw, "playlength").toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        val path = videoLocalPath(snapshot)
        if (path.isBlank()) return 0
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            val millis = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            ((millis + 999L) / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        } catch (_: Throwable) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun timeoutFor(snapshot: SelectedMessageSnapshot): Long {
        return when (snapshot.type and 0xffff) {
            3 -> 120_000L
            34 -> 90_000L
            43, 62 -> 300_000L
            else -> 30_000L
        }
    }

    private fun submitScene(runtime: MassSendRuntime, scene: Any, voice: ForwardVoicePayload?): Boolean {
        if (!host.sameAccount()) return false
        val native = runtime.nativeSubmitRuntime ?: return false
        val dispatcher = KavaReflector.invokeOrThrow(native.dispatcherGetter, null) ?: return false
        return try {
            val accepted = KavaReflector.invokeOrThrow(native.submitMethod, dispatcher, scene) == true
            if (accepted) voice?.commit()
            accepted
        } catch (failure: Throwable) {
            // The native method may have accepted before throwing. Never remove its input record.
            voice?.commit()
            throw failure
        }
    }
    private fun contactLimit(runtime: MassSendRuntime): Int {
        val service = runtime.limitServiceGetter?.let { KavaReflector.invoke(it, null) }
        val configured = if (service != null && runtime.limitMethod != null) {
            (KavaReflector.invoke(runtime.limitMethod, service) as? Number)?.toInt()
        } else null
        return configured?.takeIf { it > 0 } ?: DEFAULT_CONTACT_LIMIT
    }

    private fun locateRuntime(storage: Any?): MassSendRuntime {
        val modern = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
        val pkg = if (modern) "qn3" else "dm3"
        val scene = host.targets.type("$pkg.g0")
        val info = host.targets.type("$pkg.y")
        val end = host.targets.exact("L$pkg/g0;->onGYNetEnd(IIILjava/lang/String;Lcom/tencent/mm/network/y0;[B)V")
        val protocol = host.targets.type(if (modern) "gd5.el0" else "pc5.kk0")
        fun field(name: String) = protocol.getField(name)
        val emoji = MassSendEmojiRuntime(protocol.getDeclaredConstructor(),
            KavaReflector.findMethodRecursive(protocol, "toByteArray")!!,
            field("d"),field("e"),field("f"),field("g"),host.targets.type(if (modern) "gd5.p26" else "pc5.p16").getDeclaredConstructor(),
            field("h"),field("m"),field("q"))
        return MassSendRuntime(scene.getDeclaredConstructor(info, java.lang.Boolean.TYPE, Integer.TYPE),
            info.getDeclaredConstructor(), end, info.getField("e"), storage,
            host.targets.exact("L$pkg/z;->${if (modern) "q1" else "Z0"}(Ljava/lang/String;Ljava/lang/String;II)L$pkg/y;"),
            "m", null, null, emoji, NativeSubmitRuntime(
                host.targets.exact(if (modern) "Lw41/i9;->e()Lcom/tencent/mm/modelbase/s1;" else "Lb41/h9;->e()Lcom/tencent/mm/modelbase/r1;"),
                host.targets.exact(if (modern) "Lcom/tencent/mm/modelbase/s1;->g(Lcom/tencent/mm/modelbase/n1;)Z"
                    else "Lcom/tencent/mm/modelbase/r1;->g(Lcom/tencent/mm/modelbase/m1;)Z")))
    }

    private fun buildEmojiBytes(
        runtime: MassSendEmojiRuntime,
        payload: ForwardEmojiPayload
    ): ByteArray? {
        val value = KavaReflector.newInstance(runtime.payloadConstructor) ?: return null
        val emptyBuffer = KavaReflector.newInstance(runtime.bufferConstructor) ?: return null
        KavaReflector.writeField(runtime.md5Field, value, payload.md5)
        KavaReflector.writeField(runtime.startField, value, 0)
        KavaReflector.writeField(runtime.sizeField, value, payload.size)
        KavaReflector.writeField(runtime.bufferField, value, emptyBuffer)
        KavaReflector.writeField(runtime.typeField, value, payload.type)
        KavaReflector.writeField(runtime.contentField, value, payload.content)
        KavaReflector.writeField(runtime.reservedField, value, 0)
        return KavaReflector.invoke(runtime.toByteArrayMethod, value) as? ByteArray
    }

    private fun write(target: Any, name: String, value: Any?) {
        KavaReflector.findFieldRecursive(target.javaClass, name)?.let { field ->
            KavaReflector.writeField(field, target, value)
        }
    }

    private data class MassSendRuntime(
        val sceneConstructor: Constructor<*>,
        val infoConstructor: Constructor<*>,
        val sceneEndMethod: Method,
        val statusField: Field,
        val storage: Any?,
        val imageBuilder: Method?,
        val contactField: String,
        val limitServiceGetter: Method?,
        val limitMethod: Method?,
        val emojiRuntime: MassSendEmojiRuntime? = null,
        val nativeSubmitRuntime: NativeSubmitRuntime? = null
    )

    private data class NativeSubmitRuntime(
        val dispatcherGetter: Method,
        val submitMethod: Method
    )

    private data class MassSendEmojiRuntime(
        val payloadConstructor: Constructor<*>,
        val toByteArrayMethod: Method,
        val md5Field: Field,
        val startField: Field,
        val sizeField: Field,
        val bufferField: Field,
        val bufferConstructor: Constructor<*>,
        val typeField: Field,
        val contentField: Field,
        val reservedField: Field
    ) {
        fun encode(): String = listOf(
            payloadConstructor.declaringClass.name,
            md5Field.name,
            startField.name,
            sizeField.name,
            bufferField.name,
            typeField.name,
            contentField.name,
            reservedField.name
        ).joinToString("\n")
    }

    private data class PreparedSnapshot(
        val snapshot: SelectedMessageSnapshot,
        val emojiPayload: ForwardEmojiPayload?,
        val voicePayload: ForwardVoicePayload?
    )

    private data class SendJob(
        val snapshot: SelectedMessageSnapshot,
        val targets: List<String>,
        val emojiPayload: ForwardEmojiPayload?,
        val voicePayload: ForwardVoicePayload?,
        val targetBatchIndex: Int
    )

    private fun releaseFiles(batch: SendBatch) {
        val lease = synchronized(batch) { batch.fileLease.also { batch.fileLease = null } }
        lease?.close()
        batch.jobs.mapNotNull { it.voicePayload }.distinct().forEach { it.close() }
    }
    private data class SendBatch(
        val id: String,
        val jobs: List<SendJob>,
        val total: Int,
        val onComplete: ((Int, Int, Boolean) -> Unit)?,
        val targetBatchDelayMillis: Long,
        val itemDelayMillis: Long,
        @Volatile var stopRequested: Boolean = false,
        @Volatile var preparing: Boolean = false,
        @Volatile var working: Boolean = false,
        var pendingResult: Boolean? = null,
        var fileLease: AutoCloseable? = null,
        var index: Int = 0,
        var success: Int = 0
    ) {
        val completion = ForwardBatchCompletion { success, total, canceled -> onComplete?.invoke(success, total, canceled) }
    }

    companion object {
        fun loadStorage(targets: ForwardTargets, profile: com.nice.mm.core.host.HostProfile): Any? {
            val modern = profile == com.nice.mm.core.host.HostProfile.V8080_3220
            val getter = targets.exact(if (modern) "Lqn3/k0;->Fj()Lqn3/z;" else "Ldm3/k0;->cj()Ldm3/z;")
            check(Modifier.isStatic(getter.modifiers))
            return try {
                KavaReflector.invokeOrThrow(getter, null)
            } catch (failure: RuntimeException) {
                // Both storage getters check account readiness before returning their service.
                if (failure.javaClass !== targets.type(if (modern) "w41.c" else "b41.c")) throw failure
                throw HostNotReadyException().apply { initCause(failure) }
            }
        }

        private const val PREFS_NAME = "nice_forward_selected_message_method_cache"
        private const val CACHE_ANCHOR = "official_mass_send_anchor_v1"
        private const val CACHE_EMOJI_CALLBACK = "official_mass_send_emoji_callback_v1"
        private const val CACHE_EMOJI_SPEC = "official_mass_send_emoji_spec_v1"
        private const val CACHE_NATIVE_DISPATCHER_GETTER = "official_mass_send_dispatcher_getter_v1"
        private const val CACHE_NATIVE_SUBMIT = "official_mass_send_submit_v1"
        private const val DEFAULT_CONTACT_LIMIT = 500
        private const val NEXT_SEND_DELAY_MS = 500L
        private const val IMAGE_ORIGINAL_MODE = 1
        private const val MASS_SEND_STATUS_DONE = 199
        private const val MASS_SEND_VIDEO_RESERVED = 2
    }
}
