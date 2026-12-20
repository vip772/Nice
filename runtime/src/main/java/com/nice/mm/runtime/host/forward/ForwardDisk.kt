package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.TaskOwner
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Bounded disk leases. A handed-off file stays alive until its native Activity is destroyed. */
internal class ForwardDisk @JvmOverloads constructor(private val context: FeatureContext, private val application: Application,
    private val trackActivityTransfers: Boolean = true) :
    DeferredCleanup, Application.ActivityLifecycleCallbacks {
    internal class Entry(val kind: String, val source: String, val maximum: Long, var permit: AutoCloseable,
        val preparation: Any?) {
        var file: File? = null
        var busy = true
        var discard = false
        val transfers = HashSet<String>()
    }
    internal val directory = File(application.cacheDir, "Nice_forward")
    private val entries = ArrayList<Entry>()
    private val preparation = ThreadLocal<Any>()
    private val rollbacks = ArrayList<Rollback>()
    private val identity = UUID.randomUUID().toString()
    private var closed = false
    private var registered = false
    private var cleaning = false
    private var changedDuringCleanup = false
    private var cleanupOwner: TaskOwner? = null
    private var listenerReleased = !trackActivityTransfers
    private val listenerPermit = if (trackActivityTransfers) LISTENERS.reserve(context.id(), 1) else null

    init {
        try {
            HostEnvironment.requireWorker()
            if (trackActivityTransfers) {
                if (!directory.isDirectory && !directory.mkdirs()) error("Forward cache unavailable")
                // No filesystem work while holding a shared lock; concurrent first install refuses.
                if (STARTUP.get() != 2) {
                    check(STARTUP.compareAndSet(0, 1)) { "Forward stale cache cleanup in progress" }
                    try {
                        java.nio.file.Files.newDirectoryStream(directory.toPath()).use { stream ->
                            var count = 0
                            for (path in stream) {
                                check(++count <= 64 && path.fileName.toString().startsWith("forward_")) { "Forward stale cache capacity" }
                                java.nio.file.Files.delete(path)
                            }
                        }
                        STARTUP.set(2)
                    } catch (failure: Throwable) { STARTUP.set(0); throw failure }
                }
            }
            cleanupOwner = CLEANUP.open(context.id(), 2, context::report)
            if (trackActivityTransfers) {
                application.registerActivityLifecycleCallbacks(this)
                registered = true
            }
        } catch (failure: Throwable) {
            try { if (registered) application.unregisterActivityLifecycleCallbacks(this) }
            catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            try { cleanupOwner?.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            try { listenerPermit?.close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
        context.own(this)
    }

    internal inner class Temporary internal constructor(private val entry: Entry) : AutoCloseable {
        val file: File get() = checkNotNull(entry.file)
        /** Publish a finished VFS copy; ordinary conversion temporaries are never published. */
        fun keep() {
            HostEnvironment.requireWorker()
            val length = file.length()
            check(length in 1..entry.maximum) { "Forward file size limit" }
            // Convert the peak write reservation to actual bytes without an unbilled gap.
            // Both ResourceBudget operations are reentrant under this same monitor; no I/O
            // runs here and the new weight cannot exceed the already reserved maximum.
            synchronized(DISK) {
                entry.permit.close()
                entry.permit = DISK.reserve(context.id(), length)
            }
            synchronized(this@ForwardDisk) { entry.busy = false; if (closed) entry.discard = true }
            scheduleCleanup()
        }
        override fun close() {
            synchronized(this@ForwardDisk) { entry.busy = false; entry.discard = true }
            scheduleCleanup()
        }
    }

    fun temporary(kind: String, maximum: Long, source: String = "", extension: String = ""): Temporary {
        HostEnvironment.requireWorker()
        check(trackActivityTransfers) { "Forward file owner unavailable" }
        val permit = DISK.reserve(context.id(), maximum)
        val entry = Entry(kind, source, maximum, permit, preparation.get())
        try {
            synchronized(this) {
                check(!closed && context.isActive() && entries.size < 32 && entries.count { it.kind == kind } < 18) {
                    "Forward file capacity"
                }
                entries.add(entry)
            }
        } catch (failure: Throwable) { permit.close(); throw failure }
        try {
            entry.file = File.createTempFile("forward_${kind}_", extension.ifBlank { when (kind) { "image" -> ".jpg"; "video" -> ".mp4"; else -> ".silk" } }, directory)
            return Temporary(entry)
        } catch (failure: Throwable) {
            synchronized(this) { entry.busy = false; entry.discard = true }
            scheduleCleanup()
            throw failure
        }
    }

    /** Reserve before creating a host record; failed removal remains owned and retryable. */
    internal inner class Rollback(private val action: () -> Unit) : AutoCloseable {
        var ready = false
        fun commit() { synchronized(this@ForwardDisk) { rollbacks.remove(this) }; scheduleCleanup() }
        fun run() = action()
        override fun close() { synchronized(this@ForwardDisk) { ready = true }; scheduleCleanup() }
    }
    fun rollback(action: () -> Unit): Rollback {
        HostEnvironment.requireWorker()
        return synchronized(this) {
            val limit = if (trackActivityTransfers) 16 else 1
            check(!closed && context.isActive() && rollbacks.size < limit) { "Forward rollback capacity" }
            Rollback(action).also { rollbacks.add(it) }
        }
    }

    /** Retire only scratch created by this worker step, once the sender has taken any file lease. */
    fun <T> withTransientPreparation(action: () -> T): T {
        HostEnvironment.requireWorker()
        check(preparation.get() == null)
        val scope = Any()
        preparation.set(scope)
        try { return action() }
        finally {
            preparation.remove()
            synchronized(this) { entries.filter { it.preparation === scope }.forEach { it.discard = true } }
            scheduleCleanup()
        }
    }

    fun materialize(path: String, kind: String, maximum: Long, extension: String = "", open: () -> InputStream?): String {
        HostEnvironment.requireWorker()
        if (!context.isActive() || path.isBlank() || path.length > 4096) return ""
        val direct = File(path)
        if (direct.isFile && direct.canRead()) return direct.absolutePath
        val scope = preparation.get()
        val cached = synchronized(this) { entries.firstOrNull {
            it.preparation === scope && it.source == path && !it.busy && !it.discard && it.transfers.isEmpty()
        }?.file }
        cached?.takeIf { it.isFile && it.length() > 0 }?.let { return it.absolutePath }
        val input = open() ?: return ""
        input.use {
            val temporary = temporary(kind, maximum, path, extension)
            var published = false
            try {
                temporary.file.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var length = 0L
                    while (true) {
                        if (!context.isActive() || Thread.currentThread().isInterrupted) return ""
                        val read = input.read(buffer)
                        if (read < 0) break
                        length += read
                        if (length > maximum) return ""
                        output.write(buffer, 0, read)
                    }
                    if (length == 0L) return ""
                }
                temporary.keep()
                published = true
                return temporary.file.absolutePath
            } finally { if (!published) temporary.close() }
        }
    }

    fun produce(kind: String, key: String, maximum: Long, extension: String,
        canceled: () -> Boolean = { false }, write: (File) -> Boolean): String? {
        HostEnvironment.requireWorker()
        val scope = preparation.get()
        val cached = synchronized(this) { entries.firstOrNull {
            it.preparation === scope && it.kind == kind && it.source == key && !it.busy && !it.discard
        }?.file }
        cached?.takeIf { it.isFile && it.length() in 1..maximum }?.let { return it.absolutePath }
        val temporary = temporary(kind, maximum, key, extension)
        var kept = false
        try {
            if (canceled() || !context.isActive() || !write(temporary.file) || temporary.file.length() !in 1..maximum || canceled() || !context.isActive()) return null
            temporary.keep(); kept = true
            return temporary.file.absolutePath
        } finally { if (!kept) temporary.close() }
    }
    fun thumbnail(video: String): String = produce("thumb", video, 2L*1024*1024, ".jpg") { target ->
        val retriever = android.media.MediaMetadataRetriever()
        var bitmap: android.graphics.Bitmap? = null
        try {
            retriever.setDataSource(video)
            bitmap = retriever.getScaledFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 512)
            val frame = bitmap ?: return@produce false
            target.outputStream().use { frame.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        } finally { bitmap?.recycle(); retriever.release() }
    }.orEmpty()
    fun retain(paths: Collection<String>): AutoCloseable {
        val token = "$identity:${UUID.randomUUID()}"
        synchronized(this) {
            check(!closed && context.isActive())
            val selected = entries.filter { !it.busy && (!it.discard || it.transfers.isNotEmpty()) && it.file?.path in paths }
            check(entries.sumOf { it.transfers.size } + selected.size <= 64)
            selected.forEach { it.transfers.add(token) }
        }
        return AutoCloseable { cancel(token) }
    }

    /** Called on main immediately before startActivity; no filesystem work here. */
    fun handoff(path: String, intent: android.content.Intent): String? = synchronized(this) {
        if (closed || !context.isActive()) return null
        val entry = entries.firstOrNull { !it.busy && (!it.discard || it.transfers.isNotEmpty()) && it.file?.path == path } ?: return null
        check(entries.sumOf { it.transfers.size } < 32) { "Forward transfer capacity" }
        val token = "$identity:${UUID.randomUUID()}"
        entry.transfers.add(token)
        val tokens = intent.getStringArrayListExtra(EXTRA_FILE_LEASE) ?: arrayListOf()
        tokens.add(token)
        intent.putStringArrayListExtra(EXTRA_FILE_LEASE, tokens)
        token
    }
    /** Atomically acquire all managed editor files; refusal must not leave a partial transfer. */
    fun handoff(paths: Collection<String>, intent: android.content.Intent): List<String> = synchronized(this) {
        check(!closed && context.isActive()) { "Forward file owner closed" }
        val selected = entries.filter { !it.busy && (!it.discard || it.transfers.isNotEmpty()) && it.file?.path in paths }
        check(entries.sumOf { it.transfers.size } + selected.size <= 32) { "Forward transfer capacity" }
        val tokens = selected.map { "$identity:${UUID.randomUUID()}" }
        val extras = intent.getStringArrayListExtra(EXTRA_FILE_LEASE) ?: arrayListOf()
        intent.putStringArrayListExtra(EXTRA_FILE_LEASE, ArrayList(extras + tokens))
        selected.zip(tokens).forEach { (entry, token) -> entry.transfers.add(token) }
        tokens
    }

    fun cancel(token: String?) {
        if (token == null) return
        synchronized(this) { entries.filter { it.transfers.remove(token) }.forEach { it.discard = true } }
        scheduleCleanup()
    }
    fun discard(path: String) {
        synchronized(this) { entries.filter { it.file?.path == path }.forEach { it.discard = true } }
        scheduleCleanup()
    }
    fun discardUnclaimed(except: String = "") {
        synchronized(this) { entries.filter { !it.busy && it.transfers.isEmpty() && it.file?.path != except }.forEach { it.discard = true } }
        scheduleCleanup()
    }
    override fun onActivityDestroyed(activity: Activity) { activity.intent?.getStringArrayListExtra(EXTRA_FILE_LEASE)?.forEach(::cancel) }
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

    private fun scheduleCleanup() {
        synchronized(this) {
            if (cleaning) { changedDuringCleanup = true; return }
            if (entries.none { !it.busy && it.transfers.isEmpty() && (closed || it.discard) } && rollbacks.none { it.ready } && !(closed && (registered || !listenerReleased))) return
            cleaning = true
        }
        try {
            checkNotNull(cleanupOwner).submit {
                try {
                    do {
                        synchronized(this) { changedDuringCleanup = false }
                        val pending = synchronized(this) {
                            entries.filter { !it.busy && it.transfers.isEmpty() && (closed || it.discard) }.onEach { it.busy = true }
                        }
                        for (entry in pending) {
                            var deleted = false
                            try {
                                val file = entry.file
                                if (file != null && file.exists() && !file.delete()) error("Forward file cleanup failed")
                                // Retain the entry if permit release fails; close() can retry it.
                                entry.permit.close()
                                deleted = true
                            } catch (failure: Throwable) { context.report(failure) }
                            finally { synchronized(this) { entry.busy = false; if (deleted) entries.remove(entry) } }
                        }
                        val failedOperations = synchronized(this) { rollbacks.filter { it.ready } }
                        for (operation in failedOperations) {
                            try { operation.run(); synchronized(this) { rollbacks.remove(operation) } }
                            catch (failure: Throwable) { context.report(failure) }
                        }
                        val unregister = synchronized(this) { closed && entries.isEmpty() && rollbacks.isEmpty() && registered }
                        if (unregister) {
                            try {
                                application.unregisterActivityLifecycleCallbacks(this)
                                synchronized(this) { registered = false }
                            } catch (failure: Throwable) { context.report(failure) }
                        }
                        val release = synchronized(this) { closed && entries.isEmpty() && rollbacks.isEmpty() && !registered && !listenerReleased }
                        if (release) {
                            try { listenerPermit?.close(); synchronized(this) { listenerReleased = true } }
                            catch (failure: Throwable) { context.report(failure) }
                        }
                        val again = synchronized(this) {
                            if (changedDuringCleanup) true else { cleaning = false; false }
                        }
                    } while (again)
                } catch (failure: Throwable) {
                    synchronized(this) { cleaning = false }
                    context.report(failure)
                }
            }
        } catch (failure: Throwable) {
            synchronized(this) { cleaning = false }
            context.report(failure)
        }
    }
    override fun close() { synchronized(this) { closed = true }; scheduleCleanup() }
    override fun cleanupComplete(): Boolean {
        val task = synchronized(this) {
            if (!closed || entries.isNotEmpty() || rollbacks.isNotEmpty() || registered ||
                !listenerReleased || cleaning) return false
            cleanupOwner
        }
        if (task != null && task.size() != 0) return false
        task?.close()
        return true
    }

    private companion object {
        const val EXTRA_FILE_LEASE = "com.nice.mm.forward_file_lease"
        val DISK = ResourceBudget(mapOf("message_forward" to 256L * 1024 * 1024,
            "multi_voice_forward" to 10L * 1024 * 1024, "multi_voice_merge" to 64L * 1024 * 1024))
        val LISTENERS = ResourceBudget(mapOf("message_forward" to 2L, "multi_voice_forward" to 2L, "multi_voice_merge" to 2L))
        val CLEANUP = SharedTasks(1, mapOf("message_forward" to 2L, "multi_voice_forward" to 2L, "multi_voice_merge" to 2L,
            "voice_panel" to 2L, "voice_preview" to 2L, "voice_playback_takeover" to 2L))
        val STARTUP = AtomicInteger()
    }
}
