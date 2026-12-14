package com.nice.mm.runtime.host.frienddirect

import android.app.Application
import android.os.ParcelFileDescriptor
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentImageSender
import com.nice.mm.runtime.host.payment.PaymentTextSender
import com.nice.mm.runtime.host.payment.PaymentVideoSender
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.IdentityHashMap
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.BooleanSupplier
import java.util.function.Consumer

/** Fixed-recipient reply sender and persistent, bounded image/video input inbox. */
class FriendDirectReplySender(
    private val feature: FeatureContext,
    application: Application,
    loader: ClassLoader,
    private val selfId: String,
) : com.nice.mm.core.lifecycle.DeferredCleanup {
    enum class Kind { IMAGE, VIDEO }

    class Attachment internal constructor(
        val kind: Kind,
        val displayName: String,
        val path: String,
    ) {
        val label: String get() = displayName
    }

    private class State(val file: File, val bytes: Long, val usage: Usage) {
        var busy = false
        var handedOff = false
    }

    private class CleanupFile(val file: File, val bytes: Long, val usage: Usage)

    private class Usage {
        var initialized = false
        var files = 0
        var bytes = 0L
        var reservedFiles = 0
        var reservedBytes = 0L
    }

    private class Reservation(val usage: Usage) {
        var bytes = 0L
        var completed = false
    }

    private val app = application.applicationContext ?: application
    private val profile = feature.requireHostCapability(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS)
    private val textSender = PaymentTextSender(feature, profile.versionCode(), loader)
    private val imageSender = PaymentImageSender(feature, app, profile.versionCode(), loader)
    private val videoSender = PaymentVideoSender(feature, app, profile.versionCode(), loader)
    private val directory = File(app.filesDir, DIRECTORY_NAME)
    private val attachments = IdentityHashMap<Attachment, State>()
    private val cleanupFiles = LinkedHashMap<String, CleanupFile>()
    private var activeCopies = 0
    @Volatile private var closed = false

    init {
        require(selfId.isNotBlank() && selfId.length <= MAX_ID_CHARS) { "Friend direct account identity" }
        feature.own(this)
    }

    /** Consumes and closes the descriptor on every path, including guard and MIME rejection. */
    fun prepare(
        kind: Kind,
        pfd: ParcelFileDescriptor,
        displayName: String,
        mimeType: String,
        current: BooleanSupplier,
    ): Attachment {
        var reservation: Reservation? = null
        var temporary: File? = null
        var published: File? = null
        var copyRegistered = false
        try {
            HostEnvironment.requireWorker()
            requireNotNull(current) { "Friend direct media guard" }
            if (!allowedMime(kind, mimeType)) throw IOException("Selected media type mismatch")
            if (!isCurrent(current)) throw IOException("Friend direct operation expired")
            synchronized(this) {
                if (closed || !feature.isActive) throw IOException("Friend direct sender closed")
                activeCopies++
                copyRegistered = true
            }
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Friend direct inbox unavailable")
            val reserved = reserveFile(directory)
            reservation = reserved
            val temp = File.createTempFile("incoming-", ".tmp", directory)
            temporary = temp
            val maxFileBytes = when (kind) {
                Kind.IMAGE -> MAX_IMAGE_BYTES
                Kind.VIDEO -> MAX_VIDEO_BYTES
            }
            var copied = 0L
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                FileOutputStream(temp).use { output ->
                    val block = ByteArray(COPY_BLOCK_BYTES)
                    while (true) {
                        if (!isCurrent(current) || Thread.currentThread().isInterrupted)
                            throw IOException("Friend direct media copy cancelled")
                        val count = input.read(block)
                        if (count < 0) break
                        if (count == 0) continue
                        copied += count
                        if (copied > maxFileBytes) throw IOException("Friend direct media size limit")
                        reserveBytes(reserved, count.toLong())
                        output.write(block, 0, count)
                    }
                    if (copied == 0L) throw IOException("Empty media input")
                    output.fd.sync()
                }
            }
            if (!isCurrent(current)) throw IOException("Friend direct operation expired")
            val extension = extensionFor(kind, mimeType)
            val target = File(directory, "fd-${UUID.randomUUID()}$extension")
            synchronized(this) {
                if (closed || !feature.isActive || !isCurrent(current))
                    throw IOException("Friend direct sender closed")
                synchronized(INBOX_LOCK) {
                    if (!temp.renameTo(target)) throw IOException("Friend direct media publish failed")
                    published = target
                    publishReservation(reserved)
                    val label = displayName.trim().take(MAX_LABEL_CHARS).ifEmpty {
                        if (kind == Kind.IMAGE) DEFAULT_IMAGE_LABEL else DEFAULT_VIDEO_LABEL
                    }
                    val attachment = Attachment(kind, label, target.absolutePath)
                    attachments[attachment] = State(target, copied, reserved.usage)
                    return attachment
                }
            }
        } finally {
            // AutoCloseInputStream closes on normal reads; explicit close also covers all pre-open failures.
            runCatching { pfd.close() }
            val temp = temporary
            if (temp != null && temp.exists() && !temp.delete()) {
                reservation?.let { retainCleanupFile(temp, it) }
                feature.reportCleanup(IOException("Friend direct temporary media cleanup failed"))
            }
            val target = published
            if (target != null) {
                val retained = synchronized(this) { attachments.values.any { it.file === target } }
                if (!retained) {
                    val committedBytes = reservation?.bytes ?: target.length()
                    if (!target.exists() || target.delete()) {
                        reservation?.takeIf { it.completed }?.let { releaseCommittedFile(it.usage, committedBytes) }
                    } else {
                        reservation?.let { retainCleanupFile(target, it) }
                        feature.reportCleanup(IOException("Friend direct unpublished media cleanup failed"))
                    }
                }
            }
            reservation?.let(::finishReservation)
            if (copyRegistered) synchronized(this) { activeCopies-- }
            cleanupClosedAttachments()
        }
    }

    fun sendText(targetId: String, text: String, current: BooleanSupplier): Boolean {
        HostEnvironment.requireWorker()
        if (!validTarget(targetId) || current == null || !isCurrent(current)) return false
        if (text.length > MAX_TEXT_CHARS) throw IllegalArgumentException("Friend direct text capacity")
        if (text.isBlank()) return false
        return textSender.sendText(targetId, text, current)
    }

    fun sendImage(targetId: String, attachment: Attachment, current: BooleanSupplier): Boolean {
        HostEnvironment.requireWorker()
        if (!validTarget(targetId) || current == null || !isCurrent(current)) return false
        val state = beginUse(attachment, Kind.IMAGE) ?: return false
        var accepted = false
        var uncertain = false
        try {
            accepted = imageSender.send(targetId, state.file.absolutePath, current)
            return accepted
        } catch (failure: Throwable) {
            // A throwing native entry may have accepted work before propagating the exception.
            uncertain = true
            throw failure
        } finally {
            finishUse(attachment, state, accepted || uncertain)
        }
    }

    /** True means video preparation and its managed native completion were queued, not delivered. */
    fun sendVideo(
        targetId: String,
        attachment: Attachment,
        current: BooleanSupplier,
        completion: Consumer<Boolean>,
    ): Boolean {
        HostEnvironment.requireWorker()
        requireNotNull(completion) { "Friend direct video completion" }
        val delivered = AtomicBoolean()
        val once = Consumer<Boolean> { result ->
            if (delivered.compareAndSet(false, true)) {
                try { completion.accept(result) } catch (failure: Throwable) { feature.reportCleanup(failure) }
            }
        }
        if (!validTarget(targetId) || current == null || !isCurrent(current)) {
            once.accept(false)
            return false
        }
        val state = beginUse(attachment, Kind.VIDEO)
        if (state == null) {
            once.accept(false)
            return false
        }
        var queued = false
        var uncertain = false
        try {
            queued = videoSender.send(targetId, state.file.absolutePath, current, once)
            return queued
        } catch (failure: Throwable) {
            uncertain = true
            once.accept(false)
            throw failure
        } finally {
            finishUse(attachment, state, queued || uncertain)
            if (!queued) once.accept(false)
        }
    }

    /** Only unpublished inputs may be removed; native-handoff files are immutable and persistent. */
    fun discard(attachment: Attachment) {
        HostEnvironment.requireWorker()
        val state = synchronized(this) { attachments[attachment] } ?: return
        synchronized(this) {
            if (state.busy) return
            if (state.handedOff) {
                attachments.remove(attachment)
                return
            }
        }
        deleteUnhanded(attachment, state)
    }

    private fun beginUse(attachment: Attachment, kind: Kind): State? = synchronized(this) {
        if (closed || !feature.isActive || attachment.kind != kind) return@synchronized null
        val state = attachments[attachment] ?: return@synchronized null
        if (state.busy) return@synchronized null
        state.busy = true
        state
    }

    private fun finishUse(attachment: Attachment, state: State, handedOff: Boolean) {
        synchronized(this) {
            if (handedOff) state.handedOff = true
            state.busy = false
        }
        if (closed && !state.handedOff) deleteUnhanded(attachment, state)
    }

    private fun deleteUnhanded(attachment: Attachment, state: State) {
        var failure: IOException? = null
        synchronized(this) {
            if (state.busy || state.handedOff || attachments[attachment] !== state) return
            synchronized(INBOX_LOCK) {
                if (!state.file.exists() || state.file.delete()) {
                    attachments.remove(attachment)
                    releaseCommittedFileLocked(state.usage, state.bytes)
                } else failure = IOException("Friend direct media cleanup failed")
            }
        }
        failure?.let(feature::reportCleanup)
    }

    private fun cleanupClosedAttachments() {
        val pending = synchronized(this) {
            if (!closed) return
            attachments.entries.filter { !it.value.busy }.map { it.key to it.value }
        }
        pending.forEach { (attachment, state) ->
            if (state.handedOff) synchronized(this) { attachments.remove(attachment, state) }
            else deleteUnhanded(attachment, state)
        }
        val failedFiles = synchronized(this) { cleanupFiles.values.toList() }
        failedFiles.forEach(::deleteCleanupFile)
    }

    private fun deleteCleanupFile(pending: CleanupFile) {
        var failure: IOException? = null
        synchronized(this) {
            if (cleanupFiles[pending.file.absolutePath] !== pending) return
            synchronized(INBOX_LOCK) {
                if (!pending.file.exists() || pending.file.delete()) {
                    cleanupFiles.remove(pending.file.absolutePath)
                    releaseCommittedFileLocked(pending.usage, pending.bytes)
                } else failure = IOException("Friend direct media cleanup retry failed")
            }
        }
        failure?.let(feature::reportCleanup)
    }

    /** Transfer a failed delete into a charged cleanup record until a later close retry succeeds. */
    private fun retainCleanupFile(file: File, reservation: Reservation) {
        val bytes = file.length()
        synchronized(this) {
            synchronized(INBOX_LOCK) {
                val usage = reservation.usage
                if (!reservation.completed) {
                    usage.reservedFiles = (usage.reservedFiles - 1).coerceAtLeast(0)
                    usage.reservedBytes = (usage.reservedBytes - reservation.bytes).coerceAtLeast(0L)
                    usage.files++
                    usage.bytes += bytes
                    reservation.completed = true
                } else if (bytes != reservation.bytes) {
                    usage.bytes = (usage.bytes + bytes - reservation.bytes).coerceAtLeast(0L)
                }
                cleanupFiles[file.absolutePath] = CleanupFile(file, bytes, usage)
            }
        }
    }

    private fun releaseCommittedFile(usage: Usage, bytes: Long) = synchronized(INBOX_LOCK) {
        releaseCommittedFileLocked(usage, bytes)
    }

    private fun releaseCommittedFileLocked(usage: Usage, bytes: Long) {
        usage.files = (usage.files - 1).coerceAtLeast(0)
        usage.bytes = (usage.bytes - bytes).coerceAtLeast(0L)
    }

    override fun close() {
        synchronized(this) { closed = true }
        videoSender.close()
        cleanupClosedAttachments()
    }

    override fun cleanupComplete(): Boolean = synchronized(this) {
        closed && activeCopies == 0 && cleanupFiles.isEmpty() && attachments.values.none { it.busy || !it.handedOff } &&
            videoSender.cleanupComplete()
    }

    private fun validTarget(id: String?): Boolean = !closed && feature.isActive && id != null && id.isNotBlank() &&
        id.length <= MAX_ID_CHARS && id != selfId && !id.endsWith("chatroom") && id.none { Character.isISOControl(it) }

    private fun isCurrent(current: BooleanSupplier): Boolean =
        !closed && feature.isActive && current.asBoolean

    private fun allowedMime(kind: Kind, value: String?): Boolean {
        if (value == null || value.isBlank() || value.length > MAX_MIME_CHARS) return false
        val mime = value.trim().substringBefore(';').lowercase(Locale.ROOT)
        return when (kind) {
            Kind.IMAGE -> mime.startsWith("image/")
            Kind.VIDEO -> mime.startsWith("video/")
        }
    }

    private fun extensionFor(kind: Kind, value: String): String {
        val mime = value.trim().substringBefore(';').lowercase(Locale.ROOT)
        return when (kind) {
            Kind.IMAGE -> when (mime) {
                "image/jpeg", "image/jpg" -> ".jpg"
                "image/png" -> ".png"
                "image/webp" -> ".webp"
                "image/gif" -> ".gif"
                "image/heic" -> ".heic"
                "image/heif" -> ".heif"
                "image/avif" -> ".avif"
                "image/bmp" -> ".bmp"
                "image/tiff" -> ".tif"
                else -> ".image"
            }
            Kind.VIDEO -> when (mime) {
                "video/mp4", "video/mpeg4" -> ".mp4"
                "video/quicktime" -> ".mov"
                "video/3gpp" -> ".3gp"
                "video/3gpp2" -> ".3g2"
                "video/x-m4v" -> ".m4v"
                "video/webm" -> ".webm"
                "video/x-matroska" -> ".mkv"
                "video/x-msvideo" -> ".avi"
                "video/mpeg" -> ".mpg"
                else -> ".video"
            }
        }
    }

    private fun reserveFile(folder: File): Reservation = synchronized(INBOX_LOCK) {
        val usage = INBOX_USAGES.getOrPut(folder.absolutePath) { Usage() }
        if (!usage.initialized) {
            val files = folder.listFiles().orEmpty().filter { it.isFile }
            usage.files = files.size
            usage.bytes = files.sumOf { it.length() }
            usage.initialized = true
        }
        if (usage.files + usage.reservedFiles >= MAX_FILES)
            throw IOException("Friend direct inbox file capacity")
        if (usage.bytes + usage.reservedBytes >= MAX_TOTAL_BYTES)
            throw IOException("Friend direct inbox byte capacity")
        usage.reservedFiles++
        Reservation(usage)
    }

    private fun reserveBytes(reservation: Reservation, count: Long) = synchronized(INBOX_LOCK) {
        val usage = reservation.usage
        if (reservation.completed || usage.bytes + usage.reservedBytes + count > MAX_TOTAL_BYTES)
            throw IOException("Friend direct inbox byte capacity")
        usage.reservedBytes += count
        reservation.bytes += count
    }

    private fun publishReservation(reservation: Reservation) {
        val usage = reservation.usage
        check(!reservation.completed && usage.reservedFiles > 0 && usage.reservedBytes >= reservation.bytes)
        usage.files++
        usage.bytes += reservation.bytes
        usage.reservedFiles--
        usage.reservedBytes -= reservation.bytes
        reservation.completed = true
    }

    private fun finishReservation(reservation: Reservation) = synchronized(INBOX_LOCK) {
        if (reservation.completed) return@synchronized
        val usage = reservation.usage
        usage.reservedFiles = (usage.reservedFiles - 1).coerceAtLeast(0)
        usage.reservedBytes = (usage.reservedBytes - reservation.bytes).coerceAtLeast(0L)
        reservation.completed = true
    }

    private fun isPublishedFile(file: File): Boolean = file.name.startsWith("fd-") &&
        (file.name.endsWith(".jpg") || file.name.endsWith(".mp4"))

    companion object {
        const val MAX_TEXT_CHARS = 4096
        private const val MAX_ID_CHARS = 512
        private const val MAX_LABEL_CHARS = 80
        private const val MAX_MIME_CHARS = 128
        private const val COPY_BLOCK_BYTES = 8192
        private const val MAX_IMAGE_BYTES = 32L * 1024 * 1024
        private const val MAX_VIDEO_BYTES = 100L * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 256L * 1024 * 1024
        private const val MAX_FILES = 64
        private const val DIRECTORY_NAME = "nice-friend-direct-inputs"
        private const val DEFAULT_IMAGE_LABEL = "已选图片"
        private const val DEFAULT_VIDEO_LABEL = "已选视频"
        private val INBOX_LOCK = Any()
        private val INBOX_USAGES = HashMap<String, Usage>()
    }
}
