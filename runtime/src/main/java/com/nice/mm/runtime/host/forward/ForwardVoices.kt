package com.nice.mm.runtime.host.forward

import android.content.ContentValues
import android.media.MediaMetadataRetriever
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentNetwork
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.ExecutionException
import me.yun.silk.AacCodec
import me.yun.silk.SilkCodec

/** File work stays on the owned worker; only the native timer constructor needs the UI Looper. */
internal class ForwardVoices(private val host: ForwardHost) {
    private val context = host.context
    private val logic = host.targets.type("v61.d1")
    private val start = logic.getDeclaredMethod("h", String::class.java, String::class.java).apply { isAccessible = true }
    private val finish = logic.getDeclaredMethod("u", String::class.java, Integer.TYPE, Integer.TYPE,
        host.targets.type("com.tencent.mm.storage.e9"), String::class.java).apply { isAccessible = true }
    private val remove = logic.getDeclaredMethod("b", String::class.java).apply { isAccessible = true }
    private val query = logic.getDeclaredMethod("k", String::class.java).apply { isAccessible = true }
    private val values = host.targets.type("v61.c1").getDeclaredMethod("b").apply { isAccessible = true }
    private val service = host.targets.type("ph5.n0").getDeclaredMethod("c", Class::class.java).apply { isAccessible = true }
    private val contract = host.targets.type("qv.h1")
    private val resourceKey = host.targets.type("ou5.x").getField("j").get(null)
    private val fullPath = host.targets.method("pv.p0", "ej", String::class.java,
        host.targets.type("ou5.x"), String::class.java, java.lang.Boolean.TYPE)
    private val messagePath = host.targets.exact("Lwb0/b;->Dj(Lcom/tencent/mm/storage/e9;Ljava/lang/String;Z)Ljava/lang/String;")
    private val messagePathContract = host.targets.type("rn3.u0")
    private val upload = host.targets.type("v61.o")
    private val normalUpload = upload.getDeclaredConstructor(String::class.java, Integer.TYPE).apply { isAccessible = true }
    private val cdnUpload = upload.getDeclaredConstructor(String::class.java, java.lang.Boolean.TYPE).apply { isAccessible = true }
    private val network = PaymentNetwork(context, context.requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS).versionCode(), host.loader)

    fun canSendSilently(): Boolean = context.isActive()

    fun resolvePath(fileName: String): String {
        HostEnvironment.requireWorker()
        if (!host.sameAccount() || fileName.isBlank()) return ""
        return path(fileName, false)
    }

    fun resolvePath(nativeMessage: Any, fileName: String): String {
        HostEnvironment.requireWorker()
        if (!host.sameAccount() || fileName.isBlank()) return ""
        val resolved = originalPath(nativeMessage, fileName)
        return if (resolved.length in 1..4096 && File(resolved).isFile) resolved else resolvePath(fileName)
    }

    private val selectedFiles by lazy { ForwardPathFiles(host, "voice-source", MAX_BYTES) }

    /** Multi-select owns this temporary source only until the existing sender acquires its file lease. */
    fun resolveSelectedPath(nativeMessage: Any, fileName: String): String {
        HostEnvironment.requireWorker()
        if (!host.sameAccount() || fileName.length !in 1..255 || fileName.isBlank() ||
            fileName == "." || fileName == ".." || fileName.any { it == '/' || it == '\\' || it == ':' || it.isISOControl() }) return ""
        val extension = when {
            fileName.endsWith(".spx", true) || fileName.endsWith(".speex", true) || fileName.startsWith("spx_") -> ".spx"
            fileName.endsWith(".silk", true) || fileName.endsWith(".slk", true) || fileName.startsWith("silk_") -> ".silk"
            else -> ".voice"
        }
        fun readable(path: String): String = selectedFiles.materialize(path, extension).takeIf {
            it.isNotBlank() && File(it).length() in 1..MAX_BYTES
        }.orEmpty()
        return readable(originalPath(nativeMessage, fileName)).ifBlank { readable(resolvePath(fileName)) }
    }

    private fun originalPath(nativeMessage: Any, fileName: String): String = runCatching {
        val target = HostReflection.invoke(service, null, messagePathContract)
        if (!messagePath.declaringClass.isInstance(target) ||
            !messagePath.parameterTypes[0].isInstance(nativeMessage)) return@runCatching ""
        HostReflection.invoke(messagePath, target, nativeMessage, fileName, false) as? String ?: ""
    }.getOrDefault("")

    fun storedDurationMillis(fileName: String): Int {
        HostEnvironment.requireWorker()
        if (fileName.isBlank() || !host.sameAccount()) return 0
        return runCatching {
            val info = HostReflection.invoke(query, null, fileName) ?: return 0
            val fields = HostReflection.invoke(values, info) as? ContentValues ?: return 0
            fields.getAsLong("VoiceLength")?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: 0
        }.getOrDefault(0)
    }

    private fun path(name: String, create: Boolean): String {
        val target = HostReflection.invoke(service, null, contract) ?: return ""
        if (!fullPath.declaringClass.isInstance(target)) return ""
        return HostReflection.invoke(fullPath, target, resourceKey, name, create) as? String ?: ""
    }

    @JvmOverloads fun send(talker: String, sourcePath: String, durationMillis: Int, maximumBytes: Long = MAX_BYTES,
        currentOperation: java.util.function.BooleanSupplier = java.util.function.BooleanSupplier { true }): Boolean {
        HostEnvironment.requireWorker()
        if ((!valid(talker) || !currentOperation.asBoolean) || sourcePath.length > 4096) return false
        val raw = File(sourcePath)
        if (!raw.isFile || !raw.canRead() || raw.length() !in 1..maximumBytes) return false
        CONVERSIONS.reserve(context.id(), 1).use {
            val prepared = prepare(raw) ?: return false
            prepared.use {
                if ((!valid(talker) || !currentOperation.asBoolean)) return false
                val source = prepared.file
                val prefix = when {
                    prepared.type == 1 || source.name.endsWith(".silk", true) || source.name.endsWith(".slk", true) -> "silk_"
                    source.name.endsWith(".spx", true) || source.name.endsWith(".speex", true) -> "spx_"
                    else -> "amr_"
                }
                return submitVoice(talker, source, prefix, durationMillis, currentOperation)
            }
        }
    }

    /** The player supplies the original SILK/AMR or one bounded normalization for the entire selection. */
    fun sendPlayback(talker: String, source: File, silk: Boolean, durationMillis: Int,
        currentOperation: java.util.function.BooleanSupplier): Boolean {
        HostEnvironment.requireWorker()
        if (!valid(talker) || !currentOperation.asBoolean || source.path.length > 4096 ||
            !source.isFile || !source.canRead() || source.length() !in 1..MAX_BYTES) return false
        return submitVoice(talker, source, if (silk) "silk_" else "amr_", durationMillis, currentOperation)
    }

    private fun submitVoice(talker: String, source: File, prefix: String, durationMillis: Int,
        currentOperation: java.util.function.BooleanSupplier): Boolean {
        var name = ""
        val rollback = host.disk.rollback {
            if (name.isNotBlank()) {
                check(host.originalAccount()) { "Forward voice rollback account changed" }
                check(HostReflection.invoke(remove, null, name) == true) { "Forward voice rollback rejected" }
            }
        }
        var handedOff = false
        try {
            name = HostReflection.invoke(start, null, talker, prefix) as? String ?: return false
            if (name.isBlank()) return false
            if ((!valid(talker) || !currentOperation.asBoolean)) return false
            val destination = path(name, true).takeIf { it.isNotBlank() } ?: return false
            Files.copy(source.toPath(), File(destination).toPath(), StandardCopyOption.REPLACE_EXISTING)
            if ((!valid(talker) || !currentOperation.asBoolean)) return false
            val actual = durationMillis.coerceAtLeast(1)
            if (HostReflection.invoke(finish, null, name, actual.coerceAtMost(60_000), 0, null, null) != true) return false
            val request = uploadRequest(talker, name, actual > 60_000 || source.length() >= 460_000L, currentOperation)
                ?: return false
            handedOff = valid(talker) && network.send(request, currentOperation)
            return handedOff
        } finally {
            if (handedOff) rollback.commit() else rollback.close()
        }
    }

    /** Cancellation cannot send late: this callback only constructs a request and owns no files. */
    private fun uploadRequest(talker: String, name: String, cdn: Boolean, current: java.util.function.BooleanSupplier): Any? {
        val task = FutureTask<Any?> {
            if (!valid(talker) || !current.asBoolean) null
            else if (cdn) cdnUpload.newInstance(name, true) else normalUpload.newInstance(name, 0)
        }
        val callback = Runnable { task.run() }
        if (!host.main.post(callback)) { task.cancel(false); return null }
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
            host.main.removeCallbacks(callback)
        }
    }

    private fun valid(talker: String): Boolean = context.isActive() && !Thread.currentThread().isInterrupted &&
        talker.isNotBlank() && host.sameAccount()

    fun canPrepareMassSend() = context.isActive()
    fun existingMassSendPayload(name: String, duration: Int): ForwardVoicePayload? {
        HostEnvironment.requireWorker()
        if (name.isBlank() || !host.sameAccount() || !File(path(name, false)).isFile) return null
        return ForwardVoicePayload(name, duration.coerceIn(1, 60_000))
    }
    fun prepareMassSendPayload(source: String, duration: Int): ForwardVoicePayload? {
        HostEnvironment.requireWorker()
        if (!host.sameAccount() || !File(source).isFile) return null
        CONVERSIONS.reserve(context.id(), 1).use {
            val prepared = prepare(File(source)) ?: return null
            prepared.use {
                var name = ""
                val rollback = host.disk.rollback {
                    if (name.isNotBlank()) {
                        check(host.originalAccount())
                        check(HostReflection.invoke(remove, null, name) == true)
                    }
                }
                var kept = false
                try {
                    name = HostReflection.invoke(start, null, "masssendapp", "silk_") as? String ?: return null
                    val destination = path(name, true).takeIf { it.isNotBlank() } ?: return null
                    Files.copy(prepared.file.toPath(), File(destination).toPath(), StandardCopyOption.REPLACE_EXISTING)
                    val millis = duration.takeIf { it > 0 } ?: detectedDuration(source)
                    val display = millis.coerceIn(1, 60_000)
                    if (!host.sameAccount() || HostReflection.invoke(finish, null, name, display, 0, null, null) != true) return null
                    kept = true
                    return ForwardVoicePayload(name, display, rollback)
                } finally { if (!kept) rollback.close() }
            }
        }
    }
    private fun detectedDuration(path: String): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceIn(1, 60_000)?.toInt() ?: 1
        } finally { retriever.release() }
    }
    fun send(talker: String, source: String): Boolean = send(talker, source, detectedDuration(source))
    private class Prepared(val file: File, val type: Int, private val temporary: ForwardDisk.Temporary?) : AutoCloseable {
        override fun close() {
            temporary?.close()
        }
    }

    private fun prepare(raw: File): Prepared? {
        val codec = runCatching { SilkCodec.open() }.getOrNull()
        val type = runCatching { codec?.getFileType(raw.absolutePath) ?: 0 }.getOrDefault(0)
        if (type == 1 || type == 0 && !decodable(raw)) return Prepared(raw, type, null)
        codec ?: return null
        val temporary = host.disk.temporary("voice", MAX_BYTES)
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

    /** A read-only descriptor crosses Binder; host-private paths never escape. */
    fun preview(source: ForwardFavorites.VoiceSource): android.os.ParcelFileDescriptor? {
        HostEnvironment.requireWorker()
        if (!context.isActive() || !host.sameAccount() || Thread.currentThread().isInterrupted) return null
        val raw = File(source.path)
        if (!raw.isFile || !raw.canRead() || raw.length() !in 1..MAX_BYTES) return null
        CONVERSIONS.reserve(context.id(), 1).use {
            val codec = runCatching { SilkCodec.open() }.getOrNull()
            val type = runCatching { codec?.getFileType(raw.absolutePath) ?: 0 }.getOrDefault(0)
            if (type != 1 && decodable(raw)) {
                if (!context.isActive() || Thread.currentThread().isInterrupted) return null
                return android.os.ParcelFileDescriptor.open(raw, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            }
            codec ?: return null
            val temporary = host.disk.temporary("voice-preview", MAX_BYTES, extension = ".mp3")
            temporary.use {
                if (codec.silkToMp3(raw.absolutePath, temporary.file.absolutePath, 24_000) != 0 ||
                    temporary.file.length() !in 1..MAX_BYTES || !context.isActive() ||
                    !host.sameAccount() || Thread.currentThread().isInterrupted) return null
                // Open descriptors survive unlink; MediaPlayer duplicates its input descriptor.
                return android.os.ParcelFileDescriptor.open(temporary.file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            }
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
        const val MAX_BYTES = 10L * 1024 * 1024
        val CONVERSIONS = ResourceBudget(mapOf("message_forward" to 1L, "multi_voice_forward" to 1L, "multi_voice_merge" to 1L))
    }
}
