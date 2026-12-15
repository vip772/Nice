package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.runtime.host.HostEnvironment
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Looper
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import android.view.View
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InputStream
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal data class SnsForwardSnapshot(
    val id: String,
    val text: String,
    val type: Int,
    val media: List<SnsForwardMedia>
) {
    val isImage: Boolean get() = SnsContentTypes.isImageMedia(type)
    val isVideo: Boolean get() = SnsContentTypes.isVideoMedia(type)
}

internal data class SnsForwardMedia(
    val id: String,
    val type: Int,
    val url: String,
    val thumbUrl: String,
    val nativeObject: Any,
    val livePhotoVideo: SnsForwardMedia? = null
)

internal data class PreparedSnsImage(
    val imagePath: String,
    val liveVideoPath: String = "",
    val liveVideoDurationMillis: Int = 0,
    val liveVideoWidth: Int = 0,
    val liveVideoHeight: Int = 0,
    val liveVideoSizeBytes: Long = 0L,
    val liveVideoCoverTimeMillis: Long = 0L
) {
    val isLivePhoto: Boolean
        get() = liveVideoPath.isNotBlank() && liveVideoDurationMillis > 0
}

internal data class PreparedSnsForward(
    val text: String,
    val imageItems: List<PreparedSnsImage> = emptyList(),
    val video: String = "",
    val videoThumb: String = ""
) {
    val images: List<String>
        get() = imageItems.map { it.imagePath }

    fun contentItems(): List<ScheduledTaskContentItem> = buildList {
        text.takeIf { it.isNotBlank() }?.let {
            add(ScheduledTaskContentItem(ScheduledTaskSettings.TYPE_TEXT, it))
        }
        images.forEach {
            add(ScheduledTaskContentItem(ScheduledTaskSettings.TYPE_IMAGE, it))
        }
        video.takeIf { it.isNotBlank() }?.let {
            add(ScheduledTaskContentItem(ScheduledTaskSettings.TYPE_VIDEO, it))
        }
    }
}

internal class SnsForwardContentResolver(
    private val host: ForwardHost,
    private val logger: (String, Throwable?) -> Unit
) : DeferredCleanup {
    private val context = host.context
    private val current = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    private val localMediaMethods = host.snsLocal.locate(context, logger)
    private val nativeMediaMethods = host.snsNative.locate(context, logger)
    private val downloads = ForwardDownloads(host)
    private val openVfs = host.targets.exact("Lcom/tencent/mm/vfs/z6;->E(Ljava/lang/String;)Ljava/io/InputStream;")
    private val lifecycleLock = Any()
    @Volatile private var closed = false
    private val pendingMain = linkedSetOf<MainCall>()
    private val batches = ConcurrentHashMap.newKeySet<Preparation>()
    private inner class MainCall(var action: (() -> Boolean)?) : Runnable {
        val done = CountDownLatch(1)
        val result = AtomicBoolean(false)
        override fun run() {
            val admitted = synchronized(lifecycleLock) {
                pendingMain.remove(this)
                val work = if (closed) null else action
                action = null
                work
            }
            try { if (admitted != null) result.set(admitted()) } finally { done.countDown() }
        }
        fun discard() {
            synchronized(lifecycleLock) {
                if (!pendingMain.remove(this)) return
                action = null
                mainHandler.removeCallbacks(this)
                done.countDown()
            }
        }
    }
    override fun close() {
        synchronized(lifecycleLock) {
            if (closed) return
            closed = true
            pendingMain.toList().forEach { it.discard() }
        }
        batches.toList().forEach { cancel(it.canceled) }
        downloads.close()
        workers.close()
    }
    private val mainHandler = ForwardHandler(context)

    /** Called only with the native handoff captured during this menu creation. No database lookup. */
    fun snapshotFromBoundTimeline(timeline: Any?): SnsForwardSnapshot? {
        if (closed || !context.isActive() || !host.sameAccount() ||
            timeline?.javaClass?.name != TIMELINE_OBJECT_CLASS) return null
        return snapshotFromTimeline(timeline)
    }

    fun resolve(owner: Any?, args: Array<Any?>?): SnsForwardSnapshot? {
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val view = args?.firstNotNullOfOrNull { it as? View }
        val timeline = findTimeline(view, visited, 0)
            ?: findTimeline(owner, visited, 0)
            ?: findTimeline(args, visited, 0)
            ?: return null
        return snapshotFromTimeline(timeline)
    }

    fun resolveNativeSnsInfo(owner: Any?, args: Array<Any?>?): Any? {
        val visited = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        val view = args?.firstNotNullOfOrNull { it as? View }
        return findObjectByClass(view, SNS_INFO_CLASS, visited, 0)
            ?: findObjectByClass(owner, SNS_INFO_CLASS, visited, 0)
            ?: findObjectByClass(args, SNS_INFO_CLASS, visited, 0)
    }

    fun snapshotFromSnsInfo(nativeInfo: Any?): SnsForwardSnapshot? {
        if (nativeInfo == null) return null
        return runCatching {
            val timeline = KavaReflector.invokeMethod(nativeInfo, "getTimeLine") ?: return@runCatching null
            snapshotFromTimeline(timeline)
        }.onFailure {
            logger("解析朋友圈原生内容失败", it)
        }.getOrNull()
    }

    /** Two nonblocking worker lanes, stable source order, one cross-generation preparation. */
    fun prepareAsync(snapshot: SnsForwardSnapshot, canceled: AtomicBoolean,
        complete: (Result<PreparedSnsForward>) -> Unit) {
        val permit = try { PREPARATIONS.reserve(context.id(), 1) }
        catch (failure: Throwable) { complete(Result.failure(failure)); return }
        val batch = Preparation(snapshot, canceled, permit, complete)
        batches.add(batch)
        batch.start()
    }

    private inner class Preparation(val snapshot: SnsForwardSnapshot, val canceled: AtomicBoolean,
        val permit: AutoCloseable, val complete: (Result<PreparedSnsForward>) -> Unit) {
        private val count = if (snapshot.isImage && snapshot.media.size > 1) 2 else 1
        private val remaining = AtomicInteger(count)
        private val index = AtomicInteger()
        private val failure = AtomicReference<Throwable?>()
        private val images = arrayOfNulls<PreparedSnsImage>(snapshot.media.size.coerceAtMost(MAX_IMAGES))
        private var value: PreparedSnsForward? = null
        private val lanes = List(count) { Lane() }
        inner class Lane : Runnable {
            val state = AtomicInteger() // queued, running, actually exited
            @Volatile var future: Future<*>? = null
            override fun run() {
                if (!state.compareAndSet(0, 1)) return
                try {
                    checkActive(canceled)
                    if (snapshot.isImage) {
                        while (failure.get() == null) {
                            val next = index.getAndIncrement()
                            if (next >= images.size) break
                            images[next] = prepareImage(snapshot, snapshot.media[next], next, canceled)
                        }
                    } else value = prepare(snapshot, canceled)
                } catch (error: Throwable) { failure.compareAndSet(null, error) }
                finally { state.set(2); finished() }
            }
            fun cancelQueued() {
                future?.cancel(true)
                if (state.compareAndSet(0, 2)) finished()
            }
        }
        fun start() {
            for (lane in lanes) {
                try {
                    if (closed || canceled.get()) throw InterruptedException()
                    lane.future = workers.submit(lane)
                    if (closed || canceled.get()) lane.cancelQueued()
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                    lane.cancelQueued()
                }
            }
        }
        fun cancel() { lanes.forEach { it.cancelQueued() } }
        private fun finished() {
            if (remaining.decrementAndGet() != 0) return
            val error = failure.get() ?: if (closed || canceled.get() || !context.isActive()) InterruptedException() else null
            val result = if (error != null) Result.failure(error) else runCatching {
                if (snapshot.isImage) {
                    check(images.isNotEmpty())
                    PreparedSnsForward(snapshot.text, images.map { checkNotNull(it) })
                }
                else checkNotNull(value)
            }
            if (result.isFailure) {
                images.filterNotNull().flatMap { listOf(it.imagePath, it.liveVideoPath) }.forEach(host.disk::discard)
                value?.paths()?.forEach(host.disk::discard)
            }
            batches.remove(this)
            permit.close()
            complete(result)
        }
    }
    fun cancel(canceled: AtomicBoolean) {
        canceled.set(true)
        downloads.cancel(canceled)
        batches.filter { it.canceled === canceled }.forEach { it.cancel() }
    }
    override fun cleanupComplete() = closed && batches.isEmpty() && workers.size() == 0 && downloads.cleanupComplete()
    private fun checkActive(canceled: AtomicBoolean) {
        if (closed || canceled.get() || !host.sameAccount() || Thread.currentThread().isInterrupted) throw InterruptedException()
    }

    fun prepare(snapshot: SnsForwardSnapshot, canceled: AtomicBoolean): PreparedSnsForward {
        HostEnvironment.requireWorker()
        checkActive(canceled)
        val owned = ArrayList<String>()
        try {
            return when {
                snapshot.isImage -> {
                    val items = snapshot.media.take(MAX_IMAGES).mapIndexed { index, media ->
                        prepareImage(snapshot, media, index, canceled).also {
                            owned.add(it.imagePath); owned.add(it.liveVideoPath)
                        }
                    }
                    check(items.isNotEmpty()) { "未找到朋友圈图片" }
                    PreparedSnsForward(snapshot.text, items)
                }
                snapshot.isVideo -> {
                    val media = snapshot.media.firstOrNull() ?: error("未找到朋友圈视频")
                    val video = resolveVideoFile(snsLocalId(snapshot.id), media,
                        "${snapshot.id}_${media.id}_video", canceled) ?: error("朋友圈视频下载失败")
                    owned.add(video)
                    val thumb = resolveLocalVideoThumb(media, canceled)
                        ?: generateVideoThumb(video, "${snapshot.id}_${media.id}", canceled)
                        ?: error("朋友圈视频封面生成失败")
                    owned.add(thumb)
                    checkActive(canceled)
                    PreparedSnsForward(snapshot.text, video = video, videoThumb = thumb)
                }
                else -> PreparedSnsForward(snapshot.text)
            }
        } catch (failure: Throwable) { owned.forEach(host.disk::discard); throw failure }
    }

    private fun prepareImage(snapshot: SnsForwardSnapshot, media: SnsForwardMedia, index: Int,
        canceled: AtomicBoolean): PreparedSnsImage {
        checkActive(canceled)
        var path = resolveLocalImage(media, index, canceled)
        // Direct image URL comes from the exact 3180 full-media field. No 60s native pre-wait.
        if (path == null) path = downloadMedia(listOf(media.url), "${snapshot.id}_${media.id}_$index",
            "jpg", MAX_IMAGE_BYTES, canceled)?.let { candidate ->
                if (isUsableImage(candidate)) candidate else { host.disk.discard(candidate); null }
            }
        if (path == null && triggerImageDownload(media)) {
            path = waitForLocalImage(media, index, canceled, SystemClock.elapsedRealtime() + NATIVE_IMAGE_TIMEOUT_MS)
        }
        val image = path ?: error("第${index + 1}张图片下载失败")
        val liveMedia = media.livePhotoVideo ?: return PreparedSnsImage(image)
        val live = try {
            resolveVideoFile(snsLocalId(snapshot.id), liveMedia,
                "${snapshot.id}_${media.id}_${liveMedia.id}_live", canceled)
        } catch (failure: Throwable) { host.disk.discard(image); throw failure }
            ?: return PreparedSnsImage(image)
        val duration = videoDurationMillis(live).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return if (duration > 0) PreparedSnsImage(image, live, duration) else {
            host.disk.discard(live); PreparedSnsImage(image)
        }
    }

    private val snsStorage = host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->${if (current) "mk" else "Jj"}()Lcom/tencent/mm/plugin/sns/storage/f2;")
    private val snsById = host.targets.exact("Lcom/tencent/mm/plugin/sns/storage/f2;->${if (current) "V1" else "L1"}(J)Lcom/tencent/mm/plugin/sns/storage/SnsInfo;")
    private val snsGetLocalId = host.targets.exact("Lcom/tencent/mm/plugin/sns/storage/SnsInfo;->getLocalid()Ljava/lang/String;")
    // Resolve all throwing host declarations and owned handlers before opening the worker owner.
    private val workers = PREPARE_WORKERS.open("sns-prepare-${java.util.UUID.randomUUID()}", 2, context::report)
    private fun snsLocalId(id: String): String {
        val number = id.toULongOrNull()?.toLong() ?: return ""
        if (!host.sameAccount()) return ""
        val storage = KavaReflector.invoke(snsStorage, null) ?: return ""
        val info = KavaReflector.invoke(snsById, storage, number) ?: return ""
        return (KavaReflector.invoke(snsGetLocalId, info) as? String).orEmpty()
    }

    private fun snapshotFromTimeline(timeline: Any): SnsForwardSnapshot? {
        val content = (KavaReflector.readField(timeline, "ContentDesc") as? String).orEmpty()
        val contentObj = KavaReflector.readField(timeline, "ContentObj")
        val type = contentObj?.let(::protobufType) ?: 0
        val media = contentObj?.let(::firstMediaCollection).orEmpty().mapNotNull {
            mediaFromNative(it, includeLivePhoto = type == SnsContentTypes.LIVE_PHOTO)
        }
        val id = (KavaReflector.readField(timeline, "Id") as? String)
            ?.takeIf { it.isNotBlank() }
            ?: "sns_${Integer.toHexString(System.identityHashCode(timeline))}"
        val fallbackText = if (content.isBlank() && !typeUsesMedia(type)) {
            contentObj?.let(::contentObjectText).orEmpty()
        } else {
            content
        }
        val text = if (!typeUsesMedia(type)) {
            val link = media.asSequence().map { it.url }.firstOrNull { it.isNotBlank() }.orEmpty()
            listOf(fallbackText, link).filter { it.isNotBlank() }.distinct().joinToString("\n")
        } else {
            fallbackText
        }
        if (text.isBlank() && media.isEmpty()) return null
        return SnsForwardSnapshot(id, text, type, media)
    }

    private fun contentObjectText(contentObj: Any): String {
        return directStringValues(contentObj)
            .filterNot(::isHttpUrl)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
    }

    private fun firstMediaCollection(contentObj: Any): List<Any> {
        return instanceFields(contentObj).asSequence()
            .filter { Collection::class.java.isAssignableFrom(it.type) }
            .mapNotNull { field ->
                val values = (KavaReflector.readField(field, contentObj) as? Collection<*>)
                    ?.filterNotNull()
                    .orEmpty()
                values.takeIf { list -> list.isNotEmpty() && list.all(::looksLikeMediaObject) }
            }
            .firstOrNull()
            .orEmpty()
    }

    private fun looksLikeMediaObject(value: Any): Boolean {
        val fields = instanceFields(value)
        return fields.any { it.type == String::class.java } &&
            fields.any { it.type == Integer.TYPE || it.type == Integer::class.java }
    }

    private fun mediaFromNative(media: Any, includeLivePhoto: Boolean): SnsForwardMedia? {
        val strings = directStringValues(media)
        val id = (KavaReflector.readField(media, "d") as? String)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: strings.firstOrNull { it.isNotBlank() && !isHttpUrl(it) }
            ?: Integer.toHexString(System.identityHashCode(media))
        val type = protobufType(media)
        // 3180 jp4: g=full media URL, i=thumbnail URL. n is int; q is not a thumbnail fallback.
        val url = httpField(media, "g")
        val thumbUrl = httpField(media, "i")
        val livePhotoVideo = if (includeLivePhoto) {
            livePhotoVideoObject(media)?.let { mediaFromNative(it, includeLivePhoto = false) }
        } else {
            null
        }
        return SnsForwardMedia(id, type, url, thumbUrl, media, livePhotoVideo)
    }

    private fun livePhotoVideoObject(media: Any): Any? {
        return instanceFields(media).asSequence()
            .filter { field -> field.type == media.javaClass }
            .mapNotNull { field -> KavaReflector.readField(field, media) }
            .firstOrNull { value -> value !== media && looksLikeMediaObject(value) }
    }

    private fun resolveLocalImage(
        media: SnsForwardMedia,
        index: Int,
        canceled: AtomicBoolean
    ): String? {
        val methods = localMediaMethods
        val rootMethod = methods.snsRoot ?: return null
        val directoryMethod = methods.mediaDirectory ?: return null
        val bigNameMethod = methods.bigImageName ?: return null
        if (!accepts(bigNameMethod, media.nativeObject)) return null
        return runCatching {
            val root = KavaReflector.invoke(rootMethod, null) as? String ?: return@runCatching null
            val directory = KavaReflector.invoke(directoryMethod, null, root, media.id) as? String
                ?: return@runCatching null
            val fileName = KavaReflector.invoke(bigNameMethod, null, media.nativeObject) as? String
                ?: return@runCatching null
            val sourcePath = directory + fileName
            val localPath = materializeLocalMedia(
                path = sourcePath,
                cacheKey = "${media.id}_$index",
                extension = "jpg",
                maxBytes = MAX_IMAGE_BYTES,
                canceled = canceled
            )
            if (localPath != null && isUsableImage(localPath)) {
                localPath
            } else {
                if (localPath != null && localPath != sourcePath) host.disk.discard(localPath)
                null
            }
        }.onFailure {
            if (it !is InterruptedException) logger("读取朋友圈本地原图失败: ${media.id}", it)
        }.getOrNull()
    }

    private fun resolveLocalVideo(
        snsId: String,
        media: SnsForwardMedia,
        canceled: AtomicBoolean
    ): String? {
        return runCatching {
            val native = nativeMediaMethods
            val paths = ArrayList<String>(3)
            for (method in listOf(native.videoFinishedPath, native.videoFullPath)) {
                if (method == null || !accepts(method, 1, media.nativeObject)) continue
                (KavaReflector.invokeOrThrow(method, null, snsId, media.nativeObject) as? String)
                    ?.takeIf { it.isNotBlank() }
                    ?.let(paths::add)
            }
            run {
                val method = localMediaMethods.videoPath
                if (method != null && accepts(method, media.nativeObject)) {
                    (KavaReflector.invokeOrThrow(method, null, media.nativeObject) as? String)
                        ?.takeIf { it.isNotBlank() }
                        ?.let(paths::add)
                }
            }
            for (path in paths.distinct()) {
                // A missing full-path candidate must not skip j7.p's independent cache path.
                val localPath = try {
                    materializeLocalMedia(path, "${media.id}_video", "mp4", MAX_VIDEO_BYTES, canceled)
                } catch (failure: Exception) {
                    checkActive(canceled)
                    null
                } ?: continue
                if (isUsableVideo(localPath)) return@runCatching localPath
                if (localPath != path) host.disk.discard(localPath)
            }
            null
        }.onFailure {
            if (it !is InterruptedException) logger("读取朋友圈本地视频失败: ${media.id}", it)
        }.getOrNull()
    }

    private fun resolveVideoFile(
        snsId: String,
        media: SnsForwardMedia,
        cacheKey: String,
        canceled: AtomicBoolean
    ): String? {
        var video = resolveLocalVideo(snsId, media, canceled)
        if (video != null) return video
        // Correct CDN source first; native enqueue remains a fallback for protected media.
        video = downloadMedia(
            urls = listOf(media.url),
            cacheKey = cacheKey,
            extension = "mp4",
            maxBytes = MAX_VIDEO_BYTES,
            canceled = canceled
        )?.let { path ->
            path.takeIf(::isUsableVideo) ?: run {
                host.disk.discard(path)
                null
            }
        }
        if (video != null) return video
        return if (snsId.isNotBlank() && triggerVideoDownload(snsId, media))
            waitForLocalVideo(snsId, media, canceled) else null
    }

    private fun resolveLocalVideoThumb(
        media: SnsForwardMedia,
        canceled: AtomicBoolean
    ): String? {
        val method = nativeMediaMethods.videoThumbPath ?: return null
        if (!accepts(method, media.nativeObject)) return null
        return runCatching {
            val sourcePath = KavaReflector.invokeOrThrow(method, null, media.nativeObject) as? String
                ?: return@runCatching null
            val localPath = materializeLocalMedia(
                path = sourcePath,
                cacheKey = "${media.id}_video_thumb",
                extension = "jpg",
                maxBytes = MAX_IMAGE_BYTES,
                canceled = canceled
            )
            if (localPath != null && isUsableImage(localPath)) {
                localPath
            } else {
                if (localPath != null && localPath != sourcePath) host.disk.discard(localPath)
                null
            }
        }.onFailure {
            if (it !is InterruptedException) logger("读取朋友圈视频封面失败: ${media.id}", it)
        }.getOrNull()
    }

    private fun triggerImageDownload(media: SnsForwardMedia): Boolean {
        val methods = nativeMediaMethods
        val getter = methods.imageManager ?: return false
        val download = methods.imageDownload ?: return false
        if (!download.parameterTypes[0].isInstance(media.nativeObject)) return false
        val scene = findTimelineScene(download.parameterTypes[3]) ?: return false
        return invokeOnMain {
            runCatching {
                val manager = KavaReflector.invokeOrThrow(getter, null) ?: return@runCatching false
                if (!download.declaringClass.isInstance(manager)) return@runCatching false
                KavaReflector.invokeOrThrow(
                    download,
                    manager,
                    media.nativeObject,
                    ORIGINAL_IMAGE_DOWNLOAD_TYPE,
                    null,
                    scene
                ) as? Boolean == true
            }.onFailure {
                logger("调用微信朋友圈原图下载失败: ${media.id}", it)
            }.getOrDefault(false)
        }
    }

    private fun triggerVideoDownload(snsId: String, media: SnsForwardMedia): Boolean {
        val methods = nativeMediaMethods
        val getter = methods.videoService ?: return false
        val download = methods.videoDownload ?: return false
        if (!download.parameterTypes[0].isInstance(media.nativeObject)) return false
        return invokeOnMain {
            runCatching {
                val service = KavaReflector.invokeOrThrow(getter, null) ?: return@runCatching false
                if (!download.declaringClass.isInstance(service)) return@runCatching false
                KavaReflector.invokeOrThrow(
                    download,
                    service,
                    media.nativeObject,
                    SNS_VIDEO_DOWNLOAD_TYPE,
                    snsId,
                    false,
                    true,
                    SNS_VIDEO_SOURCE,
                    media.id
                ) as? Boolean == true
            }.onFailure {
                logger("调用微信朋友圈视频下载失败: ${media.id}", it)
            }.getOrDefault(false)
        }
    }

    private fun waitForLocalImage(
        media: SnsForwardMedia,
        index: Int,
        canceled: AtomicBoolean,
        deadline: Long
    ): String? {
        while (SystemClock.elapsedRealtime() < deadline) {
            checkActive(canceled)
            resolveLocalImage(media, index, canceled)?.let { return it }
            Thread.sleep(NATIVE_POLL_INTERVAL_MS)
        }
        return resolveLocalImage(media, index, canceled)
    }

    private fun waitForLocalVideo(
        snsId: String,
        media: SnsForwardMedia,
        canceled: AtomicBoolean
    ): String? {
        val deadline = SystemClock.elapsedRealtime() + NATIVE_VIDEO_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            checkActive(canceled)
            resolveLocalVideo(snsId, media, canceled)?.let { return it }
            Thread.sleep(NATIVE_POLL_INTERVAL_MS)
        }
        return resolveLocalVideo(snsId, media, canceled)
    }

    private fun findTimelineScene(sceneClass: Class<*>): Any? {
        val fields = KavaReflector.declaredFields(sceneClass)
        val nameField = fields.firstOrNull { field ->
            !Modifier.isStatic(field.modifiers) && field.type == String::class.java
        } ?: return null
        return fields.asSequence()
            .filter { field ->
                Modifier.isStatic(field.modifiers) && sceneClass.isAssignableFrom(field.type)
            }
            .mapNotNull { field -> KavaReflector.readField(field, null as Any?) }
            .firstOrNull { scene -> KavaReflector.readField(nameField, scene) == "timeline" }
    }

    private fun invokeOnMain(action: () -> Boolean): Boolean {
        val call = MainCall(action)
        synchronized(lifecycleLock) {
            if (closed || pendingMain.size >= 16) return false
            pendingMain.add(call)
            if (Looper.myLooper() != Looper.getMainLooper() && !mainHandler.post(call)) {
                call.discard()
                return false
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) call.run()
        return try {
            val done = call.done.await(NATIVE_INVOKE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!done) call.discard()
            done && call.result.get()
        } catch (error: InterruptedException) {
            call.discard()
            Thread.currentThread().interrupt()
            false
        }
    }
    private fun accepts(method: java.lang.reflect.Method, value: Any): Boolean {
        return method.parameterTypes.singleOrNull()?.isInstance(value) == true
    }

    private fun accepts(method: java.lang.reflect.Method, index: Int, value: Any): Boolean {
        return method.parameterTypes.getOrNull(index)?.isInstance(value) == true
    }

    private fun materializeLocalMedia(
        path: String,
        cacheKey: String,
        extension: String,
        maxBytes: Long,
        canceled: AtomicBoolean
    ): String? {
        checkActive(canceled)
        if (path.isBlank()) return null
        val file = File(path)
        if (file.isFile && file.canRead() && file.length() in 1..maxBytes) return file.absolutePath
        return host.disk.produce("sns_local", "$cacheKey:$path", maxBytes, ".$extension", { closed || canceled.get() }) { target ->
            val input = try {
                KavaReflector.invokeOrThrow(openVfs, null, path) as? InputStream
            } catch (failure: FileNotFoundException) {
                val errno = (failure.cause as? ErrnoException)?.errno
                if (errno == OsConstants.ENOENT || errno == OsConstants.ENOTDIR) return@produce false
                throw failure
            } ?: return@produce false
            input.use { source -> FileOutputStream(target).use { output -> copyLimited(source, output, maxBytes, canceled) } }
            true
        }
    }

    private fun copyLimited(
        input: InputStream,
        output: FileOutputStream,
        maxBytes: Long,
        canceled: AtomicBoolean
    ) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            checkActive(canceled)
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) throw IllegalStateException("媒体文件过大")
            output.write(buffer, 0, read)
        }
    }

    private fun isUsableImage(path: String): Boolean {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        return options.outWidth > 0 && options.outHeight > 0
    }

    private fun generateVideoThumb(
        videoPath: String,
        cacheKey: String,
        canceled: AtomicBoolean
    ): String? {
        if (canceled.get()) throw InterruptedException("已取消")
        return host.disk.produce("sns_thumb", cacheKey, 2L * 1024 * 1024, ".jpg", { closed || canceled.get() }) { target ->
            val retriever = MediaMetadataRetriever()
            var bitmap: Bitmap? = null
            try {
                retriever.setDataSource(videoPath)
                bitmap = retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 512)
                val frame = bitmap ?: return@produce false
                target.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            } finally { bitmap?.recycle(); retriever.release() }
        }
    }

    private fun isUsableVideo(path: String): Boolean {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(path)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            duration > 0L && width > 0 && height > 0
        }.getOrDefault(false).also {
            runCatching { retriever.release() }
        }
    }

    private fun videoDurationMillis(path: String): Long {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
        }.getOrDefault(0L).also {
            runCatching { retriever.release() }
        }
    }

    private fun protobufType(source: Any): Int {
        return (KavaReflector.readField(source, "e") as? Number)?.toInt() ?: 0
    }

    private fun httpField(source: Any, name: String): String {
        val value = (KavaReflector.readField(source, name) as? String).orEmpty()
        return decodeUrl(value).takeIf(::isHttpUrl).orEmpty()
    }

    private fun directStringValues(source: Any): List<String> {
        return instanceFields(source).mapNotNull { field ->
            if (field.type != String::class.java) null
            else (KavaReflector.readField(field, source) as? String)?.trim()
        }
    }

    private fun instanceFields(source: Any): List<java.lang.reflect.Field> {
        val result = ArrayList<java.lang.reflect.Field>()
        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            KavaReflector.declaredFields(current)
                .filterNot { Modifier.isStatic(it.modifiers) || it.isSynthetic }
                .forEach(result::add)
            current = current.superclass
        }
        return result
    }

    private fun findTimeline(
        source: Any?,
        visited: MutableSet<Any>,
        depth: Int
    ): Any? {
        if (source == null || depth > MAX_RESOLVE_DEPTH || visited.size >= 64 || !visited.add(source)) return null
        if (source.javaClass.name == TIMELINE_OBJECT_CLASS) return source
        when (source) {
            is Array<*> -> {
                source.take(64).forEach { findTimeline(it, visited, depth + 1)?.let { value -> return value } }
                return null
            }
            is Collection<*> -> {
                source.take(64).forEach { findTimeline(it, visited, depth + 1)?.let { value -> return value } }
                return null
            }
            is View -> return findTimeline(source.tag, visited, depth + 1)
        }

        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            KavaReflector.declaredMethods(current).firstOrNull { method ->
                !Modifier.isStatic(method.modifiers) &&
                    method.parameterTypes.isEmpty() &&
                    method.returnType.name == TIMELINE_OBJECT_CLASS
            }?.let { method ->
                KavaReflector.invoke(method, source)?.let { return it }
            }
            current = current.superclass
        }

        val className = source.javaClass.name
        if (className.startsWith("java.") || className.startsWith("android.")) return null
        current = source.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current).take(32)) {
                if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
                val value = KavaReflector.readField(field, source) ?: continue
                findTimeline(value, visited, depth + 1)?.let { return it }
            }
            current = current.superclass
        }
        return null
    }

    private fun findObjectByClass(
        source: Any?,
        className: String,
        visited: MutableSet<Any>,
        depth: Int
    ): Any? {
        if (source == null || depth > MAX_RESOLVE_DEPTH || visited.size >= 64 || !visited.add(source)) return null
        if (source.javaClass.name == className) return source
        when (source) {
            is Array<*> -> {
                source.take(64).forEach {
                    findObjectByClass(it, className, visited, depth + 1)?.let { value -> return value }
                }
                return null
            }
            is Collection<*> -> {
                source.take(64).forEach {
                    findObjectByClass(it, className, visited, depth + 1)?.let { value -> return value }
                }
                return null
            }
            is View -> return findObjectByClass(source.tag, className, visited, depth + 1)
        }
        val sourceName = source.javaClass.name
        if (sourceName.startsWith("java.") || sourceName.startsWith("android.")) return null
        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current).take(32)) {
                if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
                val value = KavaReflector.readField(field, source) ?: continue
                findObjectByClass(value, className, visited, depth + 1)?.let { return it }
            }
            current = current.superclass
        }
        return null
    }

    private fun downloadMedia(
        urls: List<String>,
        cacheKey: String,
        extension: String,
        maxBytes: Long,
        canceled: AtomicBoolean
    ): String? {
        for (rawUrl in urls.distinct().take(4)) {
            checkActive(canceled)
            val url = decodeUrl(rawUrl)
            if (!isHttpUrl(url)) continue
            val path = host.disk.produce("sns_remote", "$cacheKey:$url", maxBytes, ".$extension", { closed || canceled.get() }) { file ->
                downloads.copy(url, file, maxBytes, canceled)
            }
            if (path != null) return path
        }
        return null
    }

    private fun decodeUrl(value: String): String {
        return value.trim()
            .replace("&amp;", "&")
            .replace("&#38;", "&")
    }

    private fun isHttpUrl(value: String): Boolean {
        return value.startsWith("https://", ignoreCase = true) ||
            value.startsWith("http://", ignoreCase = true)
    }

    private fun typeUsesMedia(type: Int): Boolean {
        return SnsContentTypes.usesMedia(type)
    }

    companion object {
        private const val SNS_INFO_CLASS = "com.tencent.mm.plugin.sns.storage.SnsInfo"
        private const val TIMELINE_OBJECT_CLASS = "com.tencent.mm.protocal.protobuf.TimeLineObject"
        private val PREPARATIONS = ResourceBudget(1, 1, 1)
        private val PREPARE_WORKERS = SharedTasks(2, 2, 4)
        private const val MAX_RESOLVE_DEPTH = 5
        private const val MAX_IMAGES = 9
        private const val MAX_IMAGE_BYTES = 32L * 1024L * 1024L
        private const val MAX_VIDEO_BYTES = 100L * 1024L * 1024L
        private const val ORIGINAL_IMAGE_DOWNLOAD_TYPE = 2
        private const val SNS_VIDEO_DOWNLOAD_TYPE = 1
        private const val SNS_VIDEO_SOURCE = 31
        private const val NATIVE_IMAGE_TIMEOUT_MS = 15_000L
        private const val NATIVE_VIDEO_TIMEOUT_MS = 30_000L
        private const val NATIVE_POLL_INTERVAL_MS = 500L
        private const val NATIVE_INVOKE_TIMEOUT_MS = 5_000L
    }
}
