package com.nice.mm.runtime.host.frienddirect

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FloatingGroupStatisticsSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.floating.FloatingStatisticsInteraction
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.ref.WeakReference
import java.util.concurrent.Future

/** Independent owner for click interception, one serial worker, recycled list and account-bound navigation. */
internal class FriendDirectRuntime(
    private val feature: FeatureContext,
    private val application: Application,
    private val store: FriendDirectStore,
) : DeferredCleanup, FloatingStatisticsInteraction.Observer, Application.ActivityLifecycleCallbacks {
    private enum class Kind { FIRST, PAGE, AVATAR }
    private class Loaded(val total: Int, val entries: List<FriendDirectQuery.Entry>)
    private class Work(val ticket: Long, val room: String, val kind: Kind, val page: Int = 0, val id: String = "") {
        @Volatile var exited = false
        @Volatile var future: Future<*>? = null
        @Volatile var result: Any? = null
        @Volatile var failure: Throwable? = null
        fun finished() = exited
    }
    private val token = HostRecoverySignals.uiCleanupToken()
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val queue = KeyedCallbacks(dispatcher, MAIN_BUDGET, ID, 1, ::active, feature::report)
    private val cleanupQueue = KeyedCallbacks(dispatcher, MAIN_BUDGET, ID, 1, { true }, feature::report)
    private var bridge: AutoCloseable? = null
    private var callbacks = false
    private var source: FloatingStatisticsInteraction.Source? = null
    private var activity = WeakReference<Activity>(null)
    private var hit: View? = null
    private var hitRoot = WeakReference<FrameLayout>(null)
    private var dialog: FriendDirectDialog? = null
    private val pendingPages = LinkedHashSet<Int>()
    private val pendingAvatars = LinkedHashSet<String>()
    private var first = false
    @Volatile private var ticket = 0L
    @Volatile private var selectedRoom = ""
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false
    @Volatile private var cleanupFailure: Throwable? = null
    @Volatile private var work: Work? = null
    private var reported = false
    private val labelPosition = IntArray(2)
    private val rootPosition = IntArray(2)

    private fun active() = !closed && feature.isActive
    private fun current(expected: Long) = active() && ticket == expected
    private fun main() = Looper.myLooper() == Looper.getMainLooper()
    private fun report(failure: Throwable) { if (!reported) { reported = true; feature.report(failure) } }
    private inline fun safely(action: () -> Unit) { try { action() } catch (failure: Throwable) { report(failure) } }

    fun install() {
        HostEnvironment.requireWorker()
        // SQL scratch and bounded avatar transfer/decode are mutually exclusive in the sole worker slot.
        feature.cache<String, Any>(this).also {
            it.put("work", this, S.FRIEND_DIRECT_WORK_BYTES)
            it.put("ui", this, S.FRIEND_DIRECT_UI_BYTES)
        }
        callbacks = true
        application.registerActivityLifecycleCallbacks(this)
        check(queue.post("result", 0) {
            if (active()) safely { bridge = FloatingStatisticsInteraction.register(this) }
        }) { "Friend direct bootstrap rejected" }
    }

    override fun changed() {
        if (!main() || !active()) return
        // Never allow a friend-list failure to escape into statistics or alter its display lifecycle.
        safely { updateCarrier() }
    }
    private fun updateCarrier() {
        val resumed = HostRecoverySignals.resumedActivity()
        val next = FloatingStatisticsInteraction.current(resumed?.window?.decorView)
        val label = next?.label?.get()
        val layout = next?.layout?.get()
        val displayHost = next?.host?.get()
        val root = layout?.rootView as? FrameLayout
        if (next == null || label == null || layout == null || displayHost == null || root == null || resumed == null ||
            resumed.isFinishing || resumed.isDestroyed || resumed.window?.decorView !== root ||
            layout.rootView !== root || !store.currentIdentity()) {
            retireSession()
            removeHit()
            source = null
            activity.clear()
            return
        }
        if (source?.label?.get() !== label || source?.room != next.room || activity.get() !== resumed) {
            retireSession()
            removeHit()
        }
        source = next
        activity = WeakReference(resumed)
        // Overlay labels have no ordinary parent chain. Their explicitly published drawing host
        // supplies the origin; normal labels use the same parent-relative calculation.
        displayHost.getLocationInWindow(labelPosition)
        root.getLocationInWindow(rootPosition)
        val left = labelPosition[0] - rootPosition[0] + label.left
        val top = labelPosition[1] - rootPosition[1] + label.top
        if (left < 0 || top < 0 || left + label.width > root.width || top + label.height > root.height) {
            removeHit()
            return
        }
        var target = hit
        if (target == null || hitRoot.get() !== root) {
            removeHit()
            target = FriendDirectHitTarget(resumed).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = true
                isFocusable = true
                contentDescription = "好友直达"
                setOnClickListener { if (active()) safely { open() } }
            }
            // A real decor child receives only the label rectangle; ViewOverlay cannot receive input.
            // Record before insertion so a partially failed native add remains owned for cleanup retry.
            hit = target
            hitRoot = WeakReference(root)
            root.addView(target, FrameLayout.LayoutParams(label.width, label.height))
        }
        val params = target.layoutParams as FrameLayout.LayoutParams
        if (params.width != label.width || params.height != label.height || params.leftMargin != left || params.topMargin != top) {
            params.width = label.width
            params.height = label.height
            params.leftMargin = left
            params.topMargin = top
            target.layoutParams = params
        }
        // Only our own child changes Z; no native listener, touch delegate or title layout is touched.
        if (root.getChildAt(root.childCount - 1) !== target) target.bringToFront()
    }
    private fun removeHit() {
        val target = hit ?: return
        val root = hitRoot.get()
        if (root != null && target.parent === root) root.removeView(target)
        target.setOnClickListener(null)
        target.isClickable = false
        target.isFocusable = false
        hit = null
        hitRoot.clear()
    }

    private fun open() {
        val carrier = source ?: return
        val host = activity.get() ?: return
        if (dialog != null || selectedRoom.isNotEmpty() || !carrier.visible() || host.isFinishing || host.isDestroyed ||
            HostRecoverySignals.resumedActivity() !== host || !store.currentIdentity()) return
        ticket++
        selectedRoom = carrier.room
        first = true
        pendingPages.clear()
        pendingAvatars.clear()
        pump()
    }
    private fun usable(expected: Long): Boolean {
        val carrier = source ?: return false
        val host = activity.get() ?: return false
        return current(expected) && selectedRoom == carrier.room && carrier.visible() &&
            !host.isFinishing && !host.isDestroyed && HostRecoverySignals.resumedActivity() === host && store.currentIdentity()
    }
    private fun page(index: Int) {
        if (active() && dialog != null && index >= 0 && index * PAGE_SIZE < MAX_MEMBERS && pendingPages.size < 3) {
            pendingPages.add(index)
            pump()
        }
    }
    private fun discardInvisibleAvatars() {
        val pending = pendingAvatars.iterator()
        while (pending.hasNext()) {
            val id = pending.next()
            if (dialog?.wantsAvatar(id) != true) {
                pending.remove()
                dialog?.avatarCancelled(id)
            }
        }
    }
    private fun avatar(id: String) {
        discardInvisibleAvatars()
        if (active() && dialog != null && pendingAvatars.size < 8 && id.length <= 512) {
            pendingAvatars.add(id)
            pump()
        }
    }
    private fun pump() {
        if (!main() || !active() || work != null || selectedRoom.isEmpty()) return
        val next = when {
            first -> Work(ticket, selectedRoom, Kind.FIRST).also { first = false }
            pendingPages.isNotEmpty() -> Work(ticket, selectedRoom, Kind.PAGE, pendingPages.first()).also { pendingPages.remove(it.page) }
            else -> {
                discardInvisibleAvatars()
                if (pendingAvatars.isEmpty()) return
                Work(ticket, selectedRoom, Kind.AVATAR, id = pendingAvatars.first()).also { pendingAvatars.remove(it.id) }
            }
        }
        work = next
        try {
            next.future = feature.submit({
                try {
                    if (current(next.ticket)) {
                        next.result = when (next.kind) {
                            Kind.FIRST -> {
                                val total = FriendDirectQuery.count(store.reads(), next.room, store.account()) { current(next.ticket) }
                                if (total < 0) null else FriendDirectQuery.page(store.reads(), next.room, store.account(), 0) {
                                    current(next.ticket)
                                }?.let { rows -> Loaded(total, rows.entries()) }
                            }
                            Kind.PAGE -> FriendDirectQuery.page(store.reads(), next.room, store.account(), next.page * PAGE_SIZE) {
                                current(next.ticket)
                            }?.entries()
                            Kind.AVATAR -> FriendDirectAvatar.load(store, next.id) { current(next.ticket) }
                        }
                    }
                } catch (failure: Throwable) { next.failure = failure }
            }, {
                next.exited = true
                if (active()) {
                    if (!queue.post("result", 0) { safely { complete() } })
                        feature.report(IllegalStateException("Friend direct result rejected"))
                } else HostRecoverySignals.uiCleanupCompleted(token)
            })
        } catch (failure: Throwable) {
            next.exited = true
            next.failure = failure
            complete()
        }
    }
    @Suppress("UNCHECKED_CAST")
    private fun complete() {
        if (!main()) return
        val finished = work ?: return
        if (!finished.finished()) return
        work = null
        val result = finished.result
        finished.result = null
        if (!usable(finished.ticket)) {
            (result as? Bitmap)?.recycle()
            if (active()) pump()
            return
        }
        when (finished.kind) {
            Kind.FIRST -> {
                val loaded = result as? Loaded
                if (loaded == null || finished.failure != null) {
                    finished.failure?.let(::report)
                    activity.get()?.let { Toast.makeText(it, "群内好友暂不可用，请稍后重试", Toast.LENGTH_SHORT).show() }
                    retireSession()
                } else {
                    val expected = finished.ticket
                    val host = activity.get() ?: return
                    val next = FriendDirectDialog(host, loaded.total, loaded.entries, { usable(expected) },
                        { if (ticket == expected) safely { retireSession() } }, ::page, ::avatar, ::navigate)
                    dialog = next
                    next.show()
                }
            }
            Kind.PAGE -> {
                val rows = result as? List<FriendDirectQuery.Entry>
                if (rows != null && finished.failure == null) dialog?.page(finished.page, rows)
                else { dialog?.pageFailed(finished.page); finished.failure?.let(::report) }
            }
            Kind.AVATAR -> dialog?.avatar(finished.id, result as? Bitmap)
        }
        pump()
    }
    private fun navigate(id: String) {
        val expected = ticket
        if (!usable(expected) || id.isBlank() || id.length > 512 || id == store.account() || id.endsWith("chatroom")) return
        val host = activity.get() ?: return
        // Use the same native ChattingUI entry/extras as Nice's already-reviewed notification navigation.
        val intent = Intent().setComponent(ComponentName(host.packageName, "com.tencent.mm.ui.chatting.ChattingUI"))
            .putExtra("Chat_User", id).putExtra("finish_direct", true)
        retireSession()
        if (active() && store.currentIdentity() && !host.isFinishing && !host.isDestroyed) host.startActivity(intent)
    }
    private fun retireSession() {
        if (selectedRoom.isEmpty() && dialog == null && !first) return
        ticket++
        selectedRoom = ""
        first = false
        pendingPages.clear()
        pendingAvatars.clear()
        work?.future?.cancel(true)
        dialog?.let { old ->
            old.close()
            if (old.cleanupComplete()) dialog = null
        }
    }

    override fun close() {
        // FeatureContext.report ignores inactive generations. Surface a previous UI failure through
        // the control worker's existing close/error path while retaining the owned UI for retry.
        val previousFailure = cleanupFailure
        cleanupFailure = null
        if (!uiCleaned) {
            closed = true
            ticket++
            first = false
            queue.close()
            work?.future?.cancel(true)
            if (main()) cleanupUi()
            else check(cleanupQueue.post("cleanup", 0) {
                try { cleanupUi() } catch (failure: Throwable) { cleanupFailure = failure }
            }) { "Friend direct cleanup rejected" }
        }
        previousFailure?.let { throw it }
    }
    private fun cleanupUi() {
        if (uiCleaned) return
        var failure: Throwable? = null
        fun release(action: () -> Unit) { try { action() } catch (next: Throwable) { if (failure == null) failure = next } }
        release { retireSession() }
        release { removeHit() }
        release { bridge?.close(); bridge = null }
        release { if (callbacks) { application.unregisterActivityLifecycleCallbacks(this); callbacks = false } }
        if (failure == null && dialog == null && hit == null && bridge == null && !callbacks) {
            source = null
            activity.clear()
            uiCleaned = true
            HostRecoverySignals.uiCleanupCompleted(token)
        }
        failure?.let { throw it }
    }
    override fun cleanupComplete(): Boolean {
        val current = work
        if (closed && uiCleaned && current?.finished() != false && cleanupQueue.outstandingCount() == 0) {
            (current?.result as? Bitmap)?.takeIf { !it.isRecycled }?.recycle()
            if (current != null) current.result = null
            work = null
            store.close()
            return true
        }
        return false
    }
    override fun onActivityPaused(value: Activity) {
        if (activity.get() === value) safely { retireSession(); removeHit() }
    }
    override fun onActivityResumed(value: Activity) { if (active()) changed() }
    override fun onActivityDestroyed(value: Activity) {
        if (activity.get() === value) safely { retireSession(); removeHit(); source = null; activity.clear() }
    }
    override fun onActivityCreated(value: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(value: Activity) = Unit
    override fun onActivityStopped(value: Activity) = Unit
    override fun onActivitySaveInstanceState(value: Activity, state: Bundle) = Unit
    companion object {
        private const val ID = "friend_direct"
        private const val PAGE_SIZE = 32
        private const val MAX_MEMBERS = 32768
        private val MAIN_BUDGET = ResourceBudget(mapOf(ID to 2L))
    }
}

object FriendDirectInstaller {
    @JvmStatic fun install(feature: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        val store = FriendDirectStore(feature, application.classLoader)
        val owner = FriendDirectRuntime(feature, application, store)
        feature.own(owner)
        try { owner.install() } catch (failure: Throwable) { owner.close(); throw failure }
    }
}
