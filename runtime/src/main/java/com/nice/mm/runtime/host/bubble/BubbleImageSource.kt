package com.nice.mm.runtime.host.bubble

import android.app.Application
import android.os.Looper
import com.nice.mm.core.feature.MessageBubbleSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.PaymentMediaStore
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.io.FileOutputStream
import java.io.InterruptedIOException
import java.security.MessageDigest

/** One worker-only scratch document, verified by immutable reference before decoding. */
internal class BubbleImageSource(private val application: Application) : DeferredCleanup {
    private val lock = Any()
    @Volatile private var closed = false
    private var busy = false
    private var temporary: File? = null

    fun load(reference: String, active: () -> Boolean): MessageBubbleImage.Asset? {
        HostEnvironment.requireWorker()
        require(reference.matches(REFERENCE)) { "Invalid bubble attachment reference" }
        synchronized(lock) {
            check(!closed && !busy && temporary == null) { "Bubble scratch unavailable" }
            busy = true
        }
        var failed: Throwable? = null
        var decoded: MessageBubbleImage.Asset? = null
        try {
            ensureActive(active)
            val file = File.createTempFile("nice-bubble-", ".image", application.cacheDir)
            synchronized(lock) { temporary = file }
            val digest = MessageDigest.getInstance("SHA-256")
            application.contentResolver.openInputStream(PaymentMediaStore.uriForReference(reference)).use { input ->
                check(input != null) { "Bubble attachment unavailable" }
                FileOutputStream(file).use { output ->
                    val block = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        ensureActive(active)
                        val count = input.read(block)
                        if (count < 0) break
                        total += count
                        check(total <= S.MAX_FILE_BYTES) { "Bubble attachment byte capacity" }
                        digest.update(block, 0, count)
                        output.write(block, 0, count)
                    }
                    check(total > 0) { "Empty bubble attachment" }
                }
            }
            val id = reference.substringAfter("nice-media:").substringBefore('.')
            check(hex(digest.digest()) == id) { "Bubble attachment digest mismatch" }
            ensureActive(active)
            // No resize and no caching here; the pre-admitted owner keeps the result.
            decoded = MessageBubbleImage.decode(file)
            ensureActive(active)
            return decoded
        } catch (error: Throwable) {
            decoded?.bitmap?.let { if (!it.isRecycled) it.recycle() }
            failed = error
            throw error
        } finally {
            try { deleteTemporary() }
            catch (cleanup: Throwable) {
                if (failed != null) failed.addSuppressed(cleanup) else {
                    decoded?.bitmap?.let { if (!it.isRecycled) it.recycle() }
                    throw cleanup
                }
            } finally { synchronized(lock) { busy = false } }
        }
    }
    private fun ensureActive(active: () -> Boolean) {
        if (closed || !active() || Thread.currentThread().isInterrupted)
            throw InterruptedIOException("Bubble attachment cancelled")
    }
    private fun deleteTemporary() {
        val file = synchronized(lock) { temporary } ?: return
        check(!file.exists() || file.delete()) { "Bubble scratch cleanup incomplete" }
        synchronized(lock) { if (temporary === file) temporary = null }
    }
    override fun close() {
        closed = true
        // A UI abort must not delete files or race a decoder. The next control close retries.
        if (Looper.myLooper() == Looper.getMainLooper() || synchronized(lock) { busy }) return
        deleteTemporary()
    }
    override fun cleanupComplete() = synchronized(lock) { closed && !busy && temporary == null }
    companion object {
        private val REFERENCE = Regex("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}")
        private fun hex(value: ByteArray): String {
            val digits = "0123456789abcdef"
            return buildString(value.size * 2) {
                for (byte in value) { append(digits[byte.toInt() ushr 4 and 15]); append(digits[byte.toInt() and 15]) }
            }
        }
    }
}