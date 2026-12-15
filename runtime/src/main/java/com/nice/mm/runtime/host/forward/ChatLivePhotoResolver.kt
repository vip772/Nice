package com.nice.mm.runtime.host.forward

import com.nice.mm.core.feature.FeatureContext
import android.media.MediaMetadataRetriever
import android.system.ErrnoException
import android.system.OsConstants
import com.nice.mm.core.host.HostReflection
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal data class ChatLivePhotoMedia(
    val videoPath: String,
    val durationMillis: Int,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0L
)

private data class ChatLivePhotoVideoMetadata(
    val durationMillis: Int,
    val width: Int,
    val height: Int,
    val sizeBytes: Long
)

internal class ChatLivePhotoResolver(
    private val host: ForwardHost,
    private val logger: (String, Throwable?) -> Unit
) {
    private val methods by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        host.livePhotoLocator.locate(host.context, logger)
    }

    fun warmup() {
        methods
    }

    fun resolve(snapshot: SelectedMessageSnapshot): ChatLivePhotoMedia? {
        if ((snapshot.type and 0xffff) != 3) return null
        val located = methods ?: return null
        if (located.recordQuery.parameterTypes.getOrNull(0) != String::class.java) {
            logger(
                "聊天实况图片查询方法参数不兼容: msgId=${snapshot.msgId} " +
                    "method=${located.recordQuery.toGenericString()}",
                null
            )
            return null
        }
        val messageClass = located.mediaFactory.parameterTypes[0]
        val nativeMessage = snapshot.nativeMessage
            ?.takeIf(messageClass::isInstance)
            ?: runCatching { host.database()?.nativeMessageById(snapshot.msgId) }
                .getOrNull()
                ?.takeIf(messageClass::isInstance)
            ?: return null
        val msgId = nativeMessageId(nativeMessage).takeIf { it > 0L } ?: snapshot.msgId
        val talker = nativeMessageTalker(nativeMessage).ifBlank { snapshot.sourceTalker }

        return runCatching {
            val storage = KavaReflector.invokeOrThrow(located.storageGetter, null)
                ?: return@runCatching null
            val record = KavaReflector.invokeOrThrow(
                located.recordQuery,
                storage,
                talker,
                msgId
            ) ?: return@runCatching null
            if (!located.mediaFactory.parameterTypes[1].isInstance(record)) return@runCatching null
            val factoryTarget = if (Modifier.isStatic(located.mediaFactory.modifiers)) {
                null
            } else {
                KavaReflector.staticInstance(located.mediaFactory.declaringClass)
                    ?: return@runCatching null
            }
            val mediaInfo = KavaReflector.invokeOrThrow(
                located.mediaFactory,
                factoryTarget,
                nativeMessage,
                record
            ) ?: return@runCatching null
            resolveVideo(mediaInfo, msgId)
        }.onFailure {
            logger("解析聊天实况图片失败: msgId=${snapshot.msgId}", it)
        }.getOrNull()
    }

    private fun nativeMessageId(message: Any): Long {
        for (name in arrayOf("getMsgId", "getMsgID", "getId")) {
            (KavaReflector.invokeMethod(message, name) as? Number)
                ?.toLong()
                ?.takeIf { it > 0L }
                ?.let { return it }
        }
        for (name in arrayOf("field_msgId", "msgId", "msgID", "id")) {
            (KavaReflector.readField(message, name) as? Number)
                ?.toLong()
                ?.takeIf { it > 0L }
                ?.let { return it }
        }
        return 0L
    }

    private fun nativeMessageTalker(message: Any): String {
        for (name in arrayOf("getTalker", "talker")) {
            (KavaReflector.invokeMethod(message, name) as? String)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        for (name in arrayOf("field_talker", "talker")) {
            (KavaReflector.readField(message, name) as? String)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return ""
    }

    private fun resolveVideo(mediaInfo: Any, msgId: Long): ChatLivePhotoMedia? {
        val candidates = LinkedHashSet<String>()
        var current: Class<*>? = mediaInfo.javaClass
        while (current != null && current != Any::class.java) {
            KavaReflector.declaredMethods(current).asSequence()
                .filter { method ->
                    !Modifier.isStatic(method.modifiers) &&
                        method.parameterTypes.isEmpty() &&
                        method.returnType == String::class.java
                }
                .mapNotNull { method -> KavaReflector.invoke(method, mediaInfo) as? String }
                .map { it.trim() }
                .filter { it.isNotBlank() && it != msgId.toString() }
                .forEach(candidates::add)
            current = current.superclass
        }
        for (candidate in candidates) {
            val path = materializeVideo(candidate) ?: continue
            val metadata = videoMetadata(path) ?: continue
            return ChatLivePhotoMedia(
                path,
                metadata.durationMillis,
                metadata.width,
                metadata.height,
                metadata.sizeBytes
            )
        }
        return null
    }

    private fun materializeVideo(path: String): String? {
        val direct = File(path)
        if (direct.isFile && direct.length() > 0L) return direct.absolutePath
        return host.disk.materialize(path, "live", 100L * 1024 * 1024) {
            try {
                HostReflection.invoke(vfsRead, null, path) as? InputStream
            } catch (failure: FileNotFoundException) {
                // An absent optional VFS candidate should not stop the remaining video candidates.
                val errno = (failure.cause as? ErrnoException)?.errno
                if (errno == OsConstants.ENOENT || errno == OsConstants.ENOTDIR) null else throw failure
            }
        }.takeIf { it.isNotBlank() }
    }
    private val vfsRead = host.targets.type("com.tencent.mm.vfs.z6").getDeclaredMethod("E", String::class.java).apply { isAccessible = true }

    private fun videoMetadata(path: String): ChatLivePhotoVideoMetadata? {
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) return null
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(path)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
                ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            if (duration <= 0L && width <= 0 && height <= 0) return@runCatching null
            ChatLivePhotoVideoMetadata(
                durationMillis = duration.coerceAtLeast(1L)
                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                width = width,
                height = height,
                sizeBytes = file.length()
            )
        }.getOrNull().also {
            runCatching { retriever.release() }
        }
    }
}

internal data class ChatLivePhotoMethods(
    val storageGetter: Method,
    val recordQuery: Method,
    val mediaFactory: Method
)

internal class ChatLivePhotoLocator(private val host: ForwardHost) {
    fun locate(context: FeatureContext, logger: (String, Throwable?) -> Unit): ChatLivePhotoMethods =
        if (host.profile == com.nice.mm.core.host.HostProfile.V8080_3220) ChatLivePhotoMethods(
            host.targets.exact("Lg61/a1;->Hj()Lg61/k0;"),
            host.targets.exact("Lg61/k0;->D3(Ljava/lang/String;J)Lg61/a0;"),
            host.targets.exact("Ler5/y0;->a(Lcom/tencent/mm/storage/f9;Lg61/a0;)Lun3/k;"))
        else ChatLivePhotoMethods(
        host.targets.exact("Ll51/b1;->ej()Ll51/l0;"),
        host.targets.exact("Ll51/l0;->x3(Ljava/lang/String;J)Ll51/b0;"),
        host.targets.exact("Lmq5/y0;->a(Lcom/tencent/mm/storage/e9;Ll51/b0;)Lhm3/k;"))
}
