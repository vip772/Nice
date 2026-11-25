package com.nice.mm.runtime.host.floating

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.platform.HostRecoverySignals

/**
 * One owned recovery registration and one cancellable bootstrap per Footer generation.
 * Discovery runs only on real resume/bootstrap events, never on layout, draw or a timer.
 * The caller must retain cleanup ownership before [start], including partial registration.
 */
internal class FloatingFooterRecovery(
    private val context: FeatureContext,
    private val application: Application,
    private val footerType: Class<*>,
    private val recyclerType: Class<*>,
    onFooter: (View) -> Unit,
) : DeferredCleanup, Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    private val scratch = arrayOfNulls<View>(MAX_NODES)
    private val found = arrayOfNulls<View>(MAX_FOOTERS)
    @Volatile private var callback: ((View) -> Unit)? = onFooter
    private var started = false
    @Volatile private var closed = false
    @Volatile private var registered = false
    @Volatile private var bootstrapPending = false
    @Volatile private var scanning = false
    private var reported = false
    private val bootstrap = Runnable {
        bootstrapPending = false
        if (activeOnMain()) safely {
            // A cached Launcher singleton can remain attached after pause/stop. Only replay
            // the runtime's actual weak resumed identity; otherwise await a real resume.
            HostRecoverySignals.resumedActivity()?.let(::recover)
        }
    }

    @Synchronized fun start() {
        HostEnvironment.requireWorker()
        check(!started && !closed && context.isActive) { "Floating footer recovery already started or closed" }
        started = true
        try {
            // Set before registering: Android may register and then throw. Close must retry it.
            registered = true
            application.registerActivityLifecycleCallbacks(this)
            bootstrapPending = true
            check(main.post(bootstrap)) { "Floating footer bootstrap queue rejected" }
        } catch (failure: Throwable) {
            try { close() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    private fun activeOnMain(): Boolean = !closed && context.isActive && Looper.myLooper() == Looper.getMainLooper()

    private inline fun safely(action: () -> Unit) {
        try { action() } catch (failure: Throwable) {
            if (!reported && !closed && context.isActive) {
                reported = true
                context.report(failure)
            }
        }
    }

    /** Gather the complete bounded batch before changing any Footer; refusal paints no prefix. */
    private fun recover(activity: Activity) {
        if (!activeOnMain() || activity.isFinishing || activity.isDestroyed || scanning) return
        val decor = activity.window?.decorView ?: return
        if (!decor.isAttachedToWindow) return
        scanning = true
        var size = 1
        var count = 0
        var visited = 0
        scratch[0] = decor
        try {
            while (size > 0) {
                val view = scratch[--size]!!
                scratch[size] = null
                check(++visited <= MAX_NODES) { "Floating footer resume discovery node budget exceeded" }
                if (!view.isAttachedToWindow || view.visibility != View.VISIBLE || !view.isShown) continue
                if (footerType.isInstance(view)) {
                    check(count < MAX_FOOTERS) { "Floating footer resume target budget exceeded" }
                    found[count++] = view
                    continue
                }
                // Never walk message rows merely to recover the composer beside a list.
                // Android's ListView/AdapterView path is separate from RecyclerView in 3180.
                if (recyclerType.isInstance(view) || view is android.widget.AdapterView<*>) continue
                if (view is ViewGroup) {
                    check(size + view.childCount <= MAX_NODES) { "Floating footer resume discovery stack budget exceeded" }
                    for (index in view.childCount - 1 downTo 0) scratch[size++] = view.getChildAt(index)
                }
            }
            for (index in 0 until count) {
                if (!activeOnMain()) break
                val footer = found[index] ?: continue
                if (footer.isAttachedToWindow) safely { callback?.invoke(footer) }
            }
        } finally {
            java.util.Arrays.fill(scratch, null)
            java.util.Arrays.fill(found, null)
            scanning = false
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (activeOnMain()) safely { recover(activity) }
    }

    @Synchronized override fun close() {
        closed = true
        callback = null
        // Queue cancellation and unregister are independent failures; both are always tried.
        var failure: Throwable? = null
        try {
            main.removeCallbacks(bootstrap)
            bootstrapPending = false
        } catch (next: Throwable) { failure = next }
        if (registered) try {
            application.unregisterActivityLifecycleCallbacks(this)
            registered = false
        } catch (next: Throwable) {
            val previous = failure
            if (previous == null) failure = next else previous.addSuppressed(next)
        }
        // Only the main callback owns scratch references. A worker close may race a running
        // scan; it invalidates before callbacks, and that scan clears both arrays in finally.
        if (Looper.myLooper() == Looper.getMainLooper() && !scanning) {
            java.util.Arrays.fill(scratch, null)
            java.util.Arrays.fill(found, null)
        }
        failure?.let { throw it }
    }

    override fun cleanupComplete(): Boolean = closed && !registered && !bootstrapPending && !scanning
    override fun onActivityCreated(activity: Activity, state: Bundle?) { }
    override fun onActivityStarted(activity: Activity) { }
    override fun onActivityPaused(activity: Activity) { }
    override fun onActivityStopped(activity: Activity) { }
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { }
    override fun onActivityDestroyed(activity: Activity) { }

    private companion object {
        const val MAX_NODES = 1024
        const val MAX_FOOTERS = 32
    }
}
