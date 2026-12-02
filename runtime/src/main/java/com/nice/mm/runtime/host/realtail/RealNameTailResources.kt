package com.nice.mm.runtime.host.realtail

import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.GroupRealNameTailSettings as S
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.TaskOwner
import java.util.LinkedHashMap
import java.util.concurrent.RejectedExecutionException

/** One serial managed lane for normal work and final persistence/cancellation. No per-request thread.
 * The lane stays charged until its actual exit, including after this generation becomes inactive.
 */
internal class RealNameTailResources(private val feature: FeatureContext) {
    private data class Work(val cleanup: Boolean, val action: () -> Unit)
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val main = KeyedCallbacks(dispatcher, MAIN, S.ID, 132, ::isActive, ::report)
    private val cleanupMain = KeyedCallbacks(dispatcher, CLEANUP_MAIN, S.ID, 4, { true }, feature::reportCleanup)
    private val worker: TaskOwner = WORKERS.open(S.ID, 1, ::report)
    private val work = LinkedHashMap<String, Work>()
    private var submitted = false
    @Volatile private var closed = false

    fun isActive() = !closed && feature.isActive
    private fun report(failure: Throwable) {
        if (closed) feature.reportCleanup(failure) else feature.report(failure)
    }
    fun post(key: String, delay: Long = 0L, action: () -> Unit): Boolean = isActive() && main.post(key, delay, action)
    fun cancel(key: String) = main.cancel(key)
    fun execute(key: String, action: () -> Unit): Boolean = enqueue(key, false, action)
    fun cleanupWorker(key: String, action: () -> Unit): Boolean = enqueue(key, true, action)
    private fun enqueue(key: String, cleanup: Boolean, action: () -> Unit): Boolean {
        synchronized(work) {
            if (!cleanup && !isActive()) return false
            if (!work.containsKey(key) && work.size >= 32) throw RejectedExecutionException("Real-name work capacity")
            work[key] = Work(cleanup, action)
        }
        schedule()
        return true
    }
    private fun schedule() {
        synchronized(work) { if (submitted || work.isEmpty()) return; submitted = true }
        try {
            worker.submit({
                while (true) {
                    val next = synchronized(work) {
                        val item = work.entries.firstOrNull() ?: return@submit
                        work.remove(item.key)
                        item.value
                    }
                    if (next.cleanup || isActive()) try { next.action() } catch (failure: Throwable) {
                        if (next.cleanup) feature.reportCleanup(failure) else feature.report(failure)
                    }
                }
            }, {
                // TaskOwner calls this only after removing the exited task from its accounting.
                synchronized(work) { submitted = false }
                schedule()
            })
        } catch (failure: Throwable) {
            synchronized(work) { submitted = false }
            throw failure
        }
    }
    fun cleanupUi(key: String, action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else if (!cleanupMain.post(key, 0, action)) throw RejectedExecutionException("Real-name UI cleanup unavailable")
    }
    fun closeNormal() {
        closed = true
        main.close()
        synchronized(work) { work.entries.removeIf { !it.value.cleanup } }
    }
    fun complete(): Boolean {
        if (!closed || synchronized(work) { submitted || work.isNotEmpty() } || worker.size() != 0
            || main.outstandingCount() != 0 || cleanupMain.outstandingCount() != 0) return false
        worker.close()
        cleanupMain.close()
        return true
    }
    private companion object {
        val WORKERS = SharedTasks(1, mapOf(S.ID to 1L))
        val MAIN = ResourceBudget(132, 132, 1)
        val CLEANUP_MAIN = ResourceBudget(4, 4, 1)
    }
}
