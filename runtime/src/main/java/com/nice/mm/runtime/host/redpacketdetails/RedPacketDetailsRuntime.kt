package com.nice.mm.runtime.host.redpacketdetails

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.feature.RedPacketDetailsSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException
import org.json.JSONObject

/** Source display logic with Nice-owned hooks, weak rows, bounded posts and conditional restoration. */
class RedPacketDetailsRuntime private constructor(private val context: FeatureContext, private val timeId: Int) : DeferredCleanup {
    private class Frame(var timestamp: Long = 0, var nativeText: String? = null)
    private class Row(val key: String, holder: Any, root: View, val timestamp: Long, val text: String) {
        val holder = WeakReference(holder)
        val root = WeakReference(root)
        var view = WeakReference<TextView>(null)
        var nativeText: String? = null
    }
    private val metadata = RedPacketDetailsMetadata()
    private val rows = WeakHashMap<View, Row>() // Main-thread only; values never retain their keys.
    private val frames = ThreadLocal<Frame>()
    private val queue = RedPacketDetailsQueue(context, ::isActive)
    private var sequence = 0L
    private var entered = 0
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private fun isActive() = !closed && context.isActive()
    @Synchronized private fun enter(): Boolean { if (!isActive()) return false; entered++; return true }
    private fun exit() {
        val finish = synchronized(this) { entered--; closed && entered == 0 }
        if (finish) queue.cleanup(::cleanOnMain)
    }
    private fun start(loader: ClassLoader) {
        val current = context.hostProfile() == HostProfile.V8080_3220
        metadata.warm(loader, current)
        val targets = RedPacketDetailsTargets(context, loader)
        val reviewed = if (current) targets.reviewed8080() else null
        // Optional source paths remain independent; actual installation/admission errors must roll back.
        val formatter = reviewed?.get(0) ?: optionalTarget { targets.formatter() }
        val binder = reviewed?.get(1) ?: optionalTarget { targets.binder() }
        val scenes = reviewed?.drop(2) ?: listOfNotNull(optionalTarget { targets.scene(true) }, optionalTarget { targets.scene(false) }).distinct()
        check(formatter != null || binder != null || scenes.isNotEmpty()) { "Red packet details targets unavailable" }
        formatter?.let { method ->
            context.modify(method) { call ->
                val result = call.proceed() // Native exceptions propagate unchanged.
                if (!enter()) return@modify result
                try {
                    val timestamp = (call.argument(1) as? Number)?.toLong()
                    if (timestamp == null || timestamp !in RedPacketDetailsLogic.millisRange) result
                    else {
                        val text = RedPacketDetailsLogic.format(timestamp)
                        frames.get()?.apply { this.timestamp = timestamp; nativeText = result as? String }
                        text
                    }
                } catch (failure: Exception) { context.report(failure); result } finally { exit() }
            }
        }
        binder?.let { method ->
            context.modify(method) { call ->
                if (Looper.myLooper() != Looper.getMainLooper() || !enter()) return@modify call.proceed()
                val previous = frames.get()
                val frame = Frame()
                frames.set(frame)
                try {
                    val holder = call.argument(0)
                    if (holder != null) runCatching { metadata.root(holder)?.let { rows[it]?.let { row -> queue.cancel(row.key) } } }
                        .onFailure(context::report)
                    val result = call.proceed()
                    if (isActive()) runCatching { bind(holder, call.argument(1), frame) }.onFailure(context::report)
                    result
                } finally { if (previous == null) frames.remove() else frames.set(previous); exit() }
            }
        }
        for (scene in scenes) context.modify(scene) { call ->
            if (enter()) try {
                (call.argument(2) as? JSONObject)?.let(RedPacketDetailsLogic::process)
            } catch (failure: Exception) { context.report(failure) } finally { exit() }
            call.proceed()
        }
    }
    private fun optionalTarget(resolve: () -> java.lang.reflect.Method?): java.lang.reflect.Method? = try {
        resolve()
    } catch (failure: RejectedExecutionException) {
        throw failure // Resource admission is never hidden as an absent optional source path.
    } catch (failure: InterruptedException) {
        Thread.currentThread().interrupt()
        throw failure
    } catch (failure: Exception) {
        context.report(failure)
        null // The source permits remaining targets after a failed optional DEX lookup.
    }
    private fun bind(holder: Any?, record: Any?, frame: Frame) {
        if (holder == null || !isActive()) return
        val root = metadata.root(holder) ?: metadata.view(holder, timeId) ?: return
        val previous = rows.remove(root)
        previous?.let { queue.cancel(it.key) }
        val timestamp = metadata.timestamp(record) ?: return
        if (rows.size >= MAX_ROWS) throw RejectedExecutionException("Red packet row capacity")
        val text = RedPacketDetailsLogic.format(timestamp)
        val row = Row((++sequence).toString(), holder, root, timestamp, text)
        // Capture before the holder setter can overwrite the TextView. The formatter frame contains
        // the native result even when its successful-return hook already added seconds during binding.
        val before = findTimeView(holder, root, timestamp)
        before?.let { view ->
            val current = view.text?.toString().orEmpty()
            if (current.length > MAX_NATIVE_TEXT) throw RejectedExecutionException("Red packet native text capacity")
            row.nativeText = when {
                frame.timestamp == timestamp && current == text -> frame.nativeText ?: current
                previous?.view?.get() === view && previous.text == current -> previous.nativeText ?: current
                else -> current
            }
            row.view = WeakReference(view)
        }
        rows[root] = row
        var applied = metadata.set(holder, timeId, text)
        val view = findTimeView(holder, root, timestamp)
        if (view != null) {
            capture(row, view, frame)
            write(view, text)
            if (!queue.post(row.key, view) {
                if (current(row)) row.view.get()?.let { write(it, row.text) }
            }) context.report(RejectedExecutionException("Red packet second write rejected"))
            applied = true
        }
        if (!applied && !queue.post(row.key, root) {
            if (current(row)) row.holder.get()?.let { live ->
                val liveRoot = row.root.get() ?: return@let
                // Preserve the original one-shot root-post fallback, never poll/retry the row.
                val target = findTimeView(live, liveRoot, row.timestamp)
                target?.let { capture(row, it, frame) }
                metadata.set(live, timeId, row.text)
                findTimeView(live, liveRoot, row.timestamp)?.let { capture(row, it, frame); write(it, row.text) }
            }
        }) context.report(RejectedExecutionException("Red packet fallback write rejected"))
    }
    private fun current(row: Row): Boolean = isActive() && row.root.get()?.let { rows[it] === row } == true
    private fun capture(row: Row, view: TextView, frame: Frame) {
        if (row.view.get() === view && row.nativeText != null) return
        val native = if (frame.timestamp == row.timestamp && view.text?.toString() == row.text) frame.nativeText else view.text?.toString()
        if (native != null && native.length > MAX_NATIVE_TEXT) throw RejectedExecutionException("Red packet native text capacity")
        row.view = WeakReference(view)
        row.nativeText = native.orEmpty()
    }
    private fun write(view: TextView, text: String) { if (isActive() && view.text?.toString() != text) view.text = text }
    private fun findTimeView(holder: Any, root: View, timestamp: Long): TextView? {
        metadata.view(holder, timeId)?.let { return it }
        if (root !is ViewGroup) return null
        if (timeId != 0) (root.findViewById<View>(timeId) as? TextView)?.let { return it }
        val candidates = RedPacketDetailsLogic.candidates(timestamp).map(RedPacketDetailsLogic::normalize).toSet()
        val short = candidates.first()
        var visited = 0
        fun find(view: View, depth: Int): TextView? {
            if (++visited > 256 || depth > 32) throw RejectedExecutionException("Red packet row view capacity")
            if (view is TextView && view.visibility == View.VISIBLE) {
                val text = RedPacketDetailsLogic.normalize(view.text)
                if (text in candidates || text.endsWith(short) && text.length <= 20 && !text.contains("元") && !text.contains('/')) return view
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) find(view.getChildAt(index), depth + 1)?.let { return it }
            return null
        }
        find(root, 0)?.let { return it }
        var child: View = root
        for (index in intArrayOf(0, 1, 1, 1, 1)) {
            val parent = child as? ViewGroup ?: return null
            if (index >= parent.childCount) return null
            child = parent.getChildAt(index)
        }
        return child as? TextView
    }
    override fun close() {
        closed = true
        queue.stop()
        if (!cleaned) queue.cleanup(::cleanOnMain)
    }
    private fun cleanOnMain() {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (synchronized(this) { entered != 0 }) return
        var failure: Throwable? = null
        val iterator = rows.entries.iterator()
        while (iterator.hasNext()) {
            val row = iterator.next().value
            try {
                row.view.get()?.let { view ->
                    if (view.text?.toString() == row.text) row.nativeText?.let { view.text = it }
                }
                iterator.remove()
            } catch (error: Exception) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
        metadata.clear()
        cleaned = true
    }
    override fun cleanupComplete() = cleaned && synchronized(this) { entered == 0 } && queue.idle()
    companion object {
        private const val MAX_ROWS = 128
        private const val MAX_NATIVE_TEXT = 1024
        @JvmStatic fun install(context: FeatureContext, application: Application, loader: ClassLoader) {
            // Exact 3220 t3.h writes o5.f(j5.g * 1000) to this native time view.
            val id = if (context.hostProfile() == HostProfile.V8080_3220) 0x7f0a45ee
                else application.resources.getIdentifier("j6q", "id", application.packageName)
            val owner = RedPacketDetailsRuntime(context, id)
            context.own(owner)
            context.cache<String, Any>(owner).put("red-packet-details-state", owner, S.STATE_BYTES)
            owner.start(loader)
        }
    }
}
