package com.nice.mm.runtime.host.nicknamewidth

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.GroupNicknameWidthSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException

/** One enable generation for the exact native group nickname binder. */
internal class GroupNicknameWidthRuntime private constructor(
    private val feature: FeatureContext,
) : DeferredCleanup {
    private val lock = Any()
    private val widths = WeakHashMap<TextView, Int>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closed = false
    private var cleaned = false
    private var cleanupQueued = false
    private var cleanupRunning = false
    private var capacityReported = false
    private var hookFailures = 0

    /** A queued or entered callback remains owned until it exits, including after close retries. */
    private val cleanup = Runnable {
        val claimed = synchronized(lock) {
            if (!cleanupQueued || cleanupRunning || cleaned) false
            else {
                cleanupQueued = false
                cleanupRunning = true
                true
            }
        }
        if (claimed) cleanOnMain()
    }

    private fun active() = !closed && feature.isActive

    private fun start(application: Application) {
        HostEnvironment.requireWorker()
        val resolved = GroupNicknameWidthContract(application.classLoader, feature.hostProfile())
        feature.modify(resolved.binder) { call ->
            val result = call.proceed()
            if (active() && Looper.myLooper() == Looper.getMainLooper()) {
                try {
                    val view = resolved.view(call.argument(0))
                    if (view != null) {
                        val room = resolved.room(call.argument(1))
                        if (room != null) bind(view, isGroupRoom(room))
                    }
                } catch (failure: Throwable) {
                    onHookFailure(failure)
                }
            }
            result
        }
    }

    /** Main-thread native bind; only maxWidth is changed. */
    private fun bind(view: TextView, group: Boolean) {
        var reportCapacity = false
        synchronized(lock) {
            if (!active()) return
            val original = widths[view]
            if (!group) {
                if (original != null) {
                    if (view.maxWidth == Int.MAX_VALUE) view.maxWidth = original
                    widths.remove(view)
                }
                return
            }
            // Preserve the source's no-repeat write and external-width ownership semantics.
            if (original != null) return
            val current = view.maxWidth
            if (current < 0 || current == Int.MAX_VALUE) return
            if (widths.size >= MAX_TRACKED_VIEWS) {
                reportCapacity = !capacityReported
                capacityReported = true
                return@synchronized
            }
            widths[view] = current
            try {
                view.maxWidth = Int.MAX_VALUE
            } catch (failure: Throwable) {
                // A setter can mutate before throwing. Keep its original until restoration succeeds.
                try {
                    if (view.maxWidth != Int.MAX_VALUE) widths.remove(view)
                } catch (_: Throwable) {
                    // An unreadable view remains charged and recoverable on cleanup retry.
                }
                throw failure
            }
        }
        if (reportCapacity) feature.report(RejectedExecutionException("Group nickname width view-state capacity"))
    }

    /** The source stops this enabled interval after fifty binding failures, with bounded reports. */
    private fun onHookFailure(failure: Throwable) {
        hookFailures++
        if (hookFailures <= MAX_LOGGED_FAILURES || hookFailures % LOG_INTERVAL == 0)
            feature.report(failure)
        if (hookFailures >= MAX_TOLERATED_FAILURES) {
            feature.report(IllegalStateException("Group nickname width binding failure limit"))
            feature.abortInstallation()
        }
    }

    override fun close() {
        val inline = synchronized(lock) {
            // Shares the bind lock: an entered old bind cannot write after cleanup starts.
            closed = true
            if (cleaned || cleanupQueued || cleanupRunning) return
            if (widths.isEmpty()) {
                finishCleanup()
                return
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                cleanupRunning = true
                true
            } else {
                cleanupQueued = true
                false
            }
        }
        if (inline) cleanOnMain()
        else {
            try {
                if (!main.post(cleanup))
                    throw RejectedExecutionException("Group nickname width cleanup dispatch rejected")
            } catch (failure: Throwable) {
                synchronized(lock) { cleanupQueued = false }
                throw failure
            }
        }
    }

    /** Called only after claiming cleanupRunning; failures keep individual records and their quota. */
    private fun cleanOnMain() {
        try {
            check(Looper.myLooper() == Looper.getMainLooper()) {
                "Group nickname width cleanup requires main thread"
            }
            val pending = synchronized(lock) { widths.entries.map { it.key to it.value } }
            pending.forEach { (view, original) ->
                try {
                    if (view.maxWidth == Int.MAX_VALUE) view.maxWidth = original
                    synchronized(lock) { widths.remove(view) }
                } catch (failure: Throwable) {
                    feature.reportCleanup(failure)
                }
            }
        } catch (failure: Throwable) {
            feature.reportCleanup(failure)
        } finally {
            synchronized(lock) {
                cleanupRunning = false
                if (widths.isEmpty() && !cleanupQueued) finishCleanup()
            }
        }
    }

    /** Caller holds lock and has no queued/entered main work. */
    private fun finishCleanup() {
        cleaned = true
        if (activeOwner === this) activeOwner = null
    }

    override fun cleanupComplete() = synchronized(lock) { cleaned && !cleanupQueued && !cleanupRunning }

    private fun isGroupRoom(room: String) =
        room.endsWith("@chatroom") || room.endsWith("@im.chatroom")

    companion object {
        private const val LEDGER = "group-nickname-width-state"
        private const val MAX_TRACKED_VIEWS = 512
        private const val MAX_LOGGED_FAILURES = 5
        private const val LOG_INTERVAL = 10
        private const val MAX_TOLERATED_FAILURES = 50
        @Volatile private var activeOwner: GroupNicknameWidthRuntime? = null

        @JvmStatic
        fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            feature.requireHostCapability(HostCapability.GROUP_NICKNAME_WIDTH)
            check(activeOwner == null) { "Previous group nickname width cleanup remains owned" }
            val owner = GroupNicknameWidthRuntime(feature)
            activeOwner = owner
            try {
                feature.cache<String, Any>(owner).put(LEDGER, owner, S.STATE_BYTES)
                feature.own(owner)
                owner.start(application)
            } catch (failure: Throwable) {
                try {
                    owner.close()
                } catch (cleanupFailure: Throwable) {
                    failure.addSuppressed(cleanupFailure)
                }
                throw failure
            }
        }
    }
}
