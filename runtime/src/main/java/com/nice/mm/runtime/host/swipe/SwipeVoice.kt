package com.nice.mm.runtime.host.swipe

import android.media.MediaMetadataRetriever
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentNetwork
import com.nice.mm.runtime.host.voice.VoiceMediaBindings
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import me.yun.silk.AacCodec
import me.yun.silk.SilkCodec

/** Owned file work and networking stay on workers; the native upload timer needs the UI Looper. */
internal class SwipeVoice(private val host: SwipeHost) {
    private val context = host.context
    private val media = VoiceMediaBindings(host.loader, host.targets.profile)
    private val logic = media.logic
    private val start = logic.getDeclaredMethod("h", String::class.java, String::class.java).apply { isAccessible = true }
    private val finish = logic.getDeclaredMethod("u", String::class.java, Integer.TYPE, Integer.TYPE,
        media.message, String::class.java).apply { isAccessible = true }
    private val remove = logic.getDeclaredMethod("b", String::class.java).apply { isAccessible = true }
    private val upload = host.targets.type(if (media.modern) "q71.o" else "v61.o")
    private val normalUpload = upload.getDeclaredConstructor(String::class.java, Integer.TYPE).apply { isAccessible = true }
    private val cdnUpload = upload.getDeclaredConstructor(String::class.java, java.lang.Boolean.TYPE).apply { isAccessible = true }
    private val network = PaymentNetwork(context, host.targets.profile.versionCode(), host.loader)

    fun canSendSilently(): Boolean = context.isActive()

    fun resolvePath(fileName: String): String {
        HostEnvironment.requireWorker()
        if (!host.sameAccount() || fileName.isBlank()) return ""
        return path(fileName, false)
    }

    /** New storage paths depend on the original message business identity, not just its file name. */
    fun resolvePath(nativeMessage: Any?, fileName: String): String {
        HostEnvironment.requireWorker()
        if (!host.sameAccount() || fileName.isBlank()) return ""
        val resolved = nativeMessage?.let { media.originalPath(it, fileName) }.orEmpty()
        return if (resolved.length in 1..4096 && File(resolved).isFile && File(resolved).canRead()) resolved
            else resolvePath(fileName)
    }

    fun storedDurationMillis(fileName: String): Int {
        HostEnvironment.requireWorker()
        if (fileName.isBlank() || !host.sameAccount()) return 0
        return runCatching { media.storedDuration(fileName) }.getOrDefault(0)
    }

    private fun path(name: String, create: Boolean): String = media.fullPath(name, create)

    fun send(talker: String, sourcePath: String, durationMillis: Int): Boolean {
        HostEnvironment.requireWorker()
        if (!valid(talker) || sourcePath.length > 4096) return false
        val raw = File(sourcePath)
        if (!raw.isFile || !raw.canRead() || raw.length() !in 1..MAX_BYTES) return false
        CONVERSIONS.reserve(context.id(), 1).use {
            val prepared = prepare(raw) ?: return false
            prepared.use {
                if (!valid(talker)) return false
                val source = prepared.file
                val prefix = when {
                    prepared.type == 1 || source.name.endsWith(".silk", true) || source.name.endsWith(".slk", true) -> "silk_"
                    source.name.endsWith(".spx", true) || source.name.endsWith(".speex", true) -> "spx_"
                    else -> "amr_"
                }
                var name = ""
                val rollback = host.files.rollback {
                    if (name.isNotBlank()) {
                        check(host.originalAccount()) { "Swipe voice rollback account changed" }
                        check(HostReflection.invoke(remove, null, name) == true) { "Swipe voice rollback rejected" }
                    }
                }
                var handedOff = false
                try {
                    name = HostReflection.invoke(start, null, talker, prefix) as? String ?: return false
                    if (name.isBlank()) return false
                    if (!valid(talker)) return false
                    val destination = path(name, true).takeIf { it.isNotBlank() } ?: return false
                    Files.copy(source.toPath(), File(destination).toPath(), StandardCopyOption.REPLACE_EXISTING)
                    if (!valid(talker)) return false
                    val actual = durationMillis.coerceAtLeast(1)
                    if (HostReflection.invoke(finish, null, name, actual.coerceAtMost(60_000), 0, null, null) != true) return false
                    val request = uploadRequest(talker, name, actual > 60_000 || source.length() >= 460_000L)
                        ?: return false
                    handedOff = valid(talker) && network.send(request)
                    return handedOff
                } finally {
                    if (handedOff) rollback.commit() else rollback.close()
                }
            }
        }
    }

    /** Only the worker waits. A late/canceled constructor cannot send or access temporary files. */
    private fun uploadRequest(talker: String, name: String, cdn: Boolean): Any? {
        val task = FutureTask<Any?> {
            if (!valid(talker)) null
            else if (cdn) cdnUpload.newInstance(name, true) else normalUpload.newInstance(name, 0)
        }
        if (!host.resources.post(UPLOAD_CALLBACK, Runnable { task.run() })) {
            task.cancel(false)
            return null
        }
        return try {
            task.get(3, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } catch (_: TimeoutException) {
            null
        } catch (failure: ExecutionException) {
            throw failure.cause ?: failure
        } finally {
            task.cancel(false)
            host.resources.cancel(UPLOAD_CALLBACK)
        }
    }

    private fun valid(talker: String): Boolean = context.isActive() && !Thread.currentThread().isInterrupted &&
        talker.isNotBlank() && host.currentTalker() == talker && host.sameAccount()

    private class Prepared(val file: File, val type: Int, private val temporary: SwipeFiles.Temporary?) : AutoCloseable {
        override fun close() {
            temporary?.close()
        }
    }

    private fun prepare(raw: File): Prepared? {
        val codec = runCatching { SilkCodec.open() }.getOrNull()
        val type = runCatching { codec?.getFileType(raw.absolutePath) ?: 0 }.getOrDefault(0)
        if (type == 1 || type == 0 && !decodable(raw)) return Prepared(raw, type, null)
        codec ?: return null
        val temporary = host.files.temporary("voice", MAX_BYTES)
        val target = temporary.file
        var retained = false
        try {
            val result = when (type) {
                7, 8 -> AacCodec.mp4ToSilk(raw.absolutePath, target.absolutePath, codec, 24_000)
                else -> {
                    val first = AacCodec.autoToSilkCompat(raw.absolutePath, target.absolutePath, codec, 24_000)
                    if (first == 0) first else AacCodec.mp4ToSilk(raw.absolutePath, target.absolutePath, codec, 24_000)
                }
            }
            if (result != 0 || !context.isActive() || Thread.currentThread().isInterrupted ||
                target.length() !in 1..MAX_BYTES) return null
            retained = true
            return Prepared(target, 1, temporary)
        } finally {
            if (!retained) temporary.close()
        }
    }

    private fun decodable(file: File): Boolean = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) > 0
        } finally { retriever.release() }
    }.getOrDefault(false)

    private companion object {
        const val UPLOAD_CALLBACK = "swipe-voice-upload"
        const val MAX_BYTES = 10L * 1024 * 1024
        val CONVERSIONS = ResourceBudget(1, 1, 1)
    }
}
