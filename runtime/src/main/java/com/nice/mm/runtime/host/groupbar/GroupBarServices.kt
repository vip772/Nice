package com.nice.mm.runtime.host.groupbar

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.PinnedGroupSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Independent generation owner. Views stay on main; config, contacts and installation stay on
 * workers.
 */
class GroupBarServices
private constructor(internal val feature: FeatureContext, internal val application: Application) :
    DeferredCleanup {
    internal val modern = when (feature.requireHostCapability(HostCapability.PINNED_GROUPS)) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported pinned group profile")
    }
    private val closed = AtomicBoolean()
    private val cleaned = AtomicBoolean()
    internal val main = GroupBarHandler(feature)
    internal val hooks = GroupBarHooks(feature)
    internal val directory = feature.capability(HostDomains.DIRECTORY).get()
    internal val contacts = GroupBarContacts(this)
    internal val worker = GroupBarExecutor(this)
    internal val preferences =
        GroupBarPreferences(
            this,
            S.ALL_SETTINGS.associate { it.id().substring(S.ID.length + 1) to feature.setting(it) },
        )
    private val persistence = GroupBarPersistence(this)
    @Volatile
    internal var groups = GroupBarStore.decode(feature.setting(S.GROUPS))
        private set

    private val orderRevision = java.util.concurrent.atomic.AtomicLong()

    internal fun saveOrder(ordered: List<BarGroup>) {
        if (!isActive()) return
        groups = ordered.toList()
        val token = orderRevision.incrementAndGet()
        try {
            worker.execute {
                try {
                    val encoded = GroupBarStore.encode(ordered)
                    GroupBarStore.validate(encoded)
                    if (isActive() && orderRevision.get() == token)
                        main.post {
                            if (isActive() && orderRevision.get() == token)
                                preferences.edit().putString("groups", encoded).apply()
                        }
                } catch (failure: Exception) {
                    feature.report(failure)
                }
            }
        } catch (failure: java.util.concurrent.RejectedExecutionException) {
            feature.report(failure)
        }
    }

    private var runtime: GroupBarRuntime? = null
    @Volatile private var activity = WeakReference<Activity>(null)
    @Volatile private var cleanupQueued = false
    private val revision = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var colorSnapshot = MonetUiTheme.snapshot()
    private val repaint = Runnable { if (isActive()) runtime?.refreshTheme() }

    private fun applyTheme() {
        val next = MonetUiTheme.snapshot()
        if (next === colorSnapshot) return
        main.removeCallbacks(repaint)
        if (main.post(repaint)) colorSnapshot = next
    }
    private val lifecycle =
        object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(value: Activity, state: Bundle?) = Unit

            override fun onActivityStarted(value: Activity) = Unit

            override fun onActivityResumed(value: Activity) {
                if (value.application === application && isActive()) {
                    activity = WeakReference(value)
                    runtime?.resumed(value)
                    verifyAccount()
                }
            }

            override fun onActivityPaused(value: Activity) = Unit

            override fun onActivityStopped(value: Activity) = Unit

            override fun onActivitySaveInstanceState(value: Activity, state: Bundle) = Unit

            override fun onActivityDestroyed(value: Activity) {
                if (activity.get() === value) activity.clear()
            }
        }
    private val verifyingAccount = AtomicBoolean()

    internal fun verifyAccount() {
        if (!isActive() || !verifyingAccount.compareAndSet(false, true)) return
        try {
            worker.execute {
                try {
                    if (!contacts.sameAccount()) feature.requestReinstallation()
                } catch (failure: Exception) {
                    feature.report(failure)
                    feature.requestReinstallation()
                } finally {
                    verifyingAccount.set(false)
                }
            }
        } catch (failure: java.util.concurrent.RejectedExecutionException) {
            verifyingAccount.set(false)
            feature.report(failure)
        }
    }

    internal fun isActive() = !closed.get() && feature.isActive

    internal fun hostContext(): Context = application

    internal fun hostClassLoader(): ClassLoader = application.classLoader

    internal fun currentActivity(): Activity? =
        activity.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    internal fun persist(changes: Map<String, Any>) = persistence.persist(changes)

    internal fun writeChanges(changes: Map<String, Any>) {
        if (!isActive()) return
        val request = Bundle()
        changes.forEach { (key, value) ->
            when (value) {
                is Boolean -> request.putBoolean(key, value)
                is Int -> request.putInt(key, value)
                is String -> request.putString(key, value)
            }
        }
        val result =
            application.contentResolver.call(ConfigStore.URI, "pinned-groups-update", null, request)
        check(result?.getBoolean("ok") == true) { "Pinned group persistence refused" }
    }

    private fun start() {
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        val next = GroupBarRuntime(this)
        runtime = next
        check(next.install()) { "Pinned group installation incomplete" }
    }

    private fun applyConfiguration(values: Map<String, Any>) {
        val selected =
            S.ALL_SETTINGS.associate {
                it.id().substring(S.ID.length + 1) to values.getValue(it.id())
            }
        if (preferences.all == selected) return
        val text = selected.getValue("groups") as String
        val nextGroups =
            if (preferences.getString("groups", "[]") == text) groups
            else {
                GroupBarStore.validate(text)
                GroupBarStore.decode(text)
            }
        val token = revision.incrementAndGet()
        main.post {
            if (isActive() && revision.get() == token) {
                groups = nextGroups
                preferences.replace(selected)
            }
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            revision.incrementAndGet()
            runtime?.invalidate()
        }
        if (cleaned.get()) return
        if (Looper.myLooper() == Looper.getMainLooper()) cleanOnMain()
        else
            synchronized(cleaned) {
                if (!cleanupQueued) {
                    cleanupQueued = true
                    try {
                        check(CLEANUP.post {
                            cleanupQueued = false
                            cleanOnMain()
                        }) { "Pinned group cleanup queue refused" }
                    } catch (failure: Throwable) {
                        cleanupQueued = false
                        throw failure
                    }
                }
            }
    }

    private fun cleanOnMain() {
        var failed = false
        fun release(action: () -> Unit) {
            try {
                action()
            } catch (failure: Throwable) {
                failed = true
                feature.report(failure)
            }
        }
        release { runtime?.destroy() }
        release { preferences.close() }
        release { main.close() }
        release { persistence.close() }
        activity.clear()
        if (!failed) {
            runtime = null
            if (active === this) active = null
            cleaned.set(true)
        }
    }

    override fun cleanupComplete() =
        cleaned.get() && main.cleanupComplete() && persistence.cleanupComplete()

    companion object {
        private val CLEANUP = Handler(Looper.getMainLooper())
        @Volatile private var active: GroupBarServices? = null

        @JvmStatic
        fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            feature.requireHostCapability(HostCapability.DIRECTORY)
            check(active == null) { "Previous pinned group resources still owned" }
            val owner = GroupBarServices(feature, application)
            feature.own(owner)
            active = owner
            owner.start()
        }

        @JvmStatic
        fun refreshTheme() { active?.takeIf { it.isActive() }?.applyTheme() }

        @JvmStatic
        fun configure(values: Map<String, Any>) {
            active?.takeIf { it.isActive() }?.let { current ->
                current.applyTheme()
                current.applyConfiguration(values)
            }
        }

        internal fun of(@Suppress("UNUSED_PARAMETER") context: Context) = requireNotNull(active)

        internal fun current() = active
    }
}

/**
 * Short contact/config work uses the declared shared task partition, never an unbounded private
 * pool.
 */
internal class GroupBarExecutor(private val owner: GroupBarServices) {
    fun execute(action: () -> Unit) {
        owner.feature.submit { if (owner.isActive()) action() }
    }
}
