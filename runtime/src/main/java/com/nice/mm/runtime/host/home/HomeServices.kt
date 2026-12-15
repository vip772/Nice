package com.nice.mm.runtime.host.home

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.BudgetCache
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.HomeExtensionSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/** Single, bounded homepage owner. No resource or configuration belongs to another feature. */
class HomeServices private constructor(internal val feature: FeatureContext, internal val application: Application) : DeferredCleanup {
    internal val preferences = HomePreferences(this, S.ALL_SETTINGS.associate { it.id().substring(S.ID.length + 1) to feature.setting(it) })
    internal val main = HomeHandler(feature)
    internal val worker = HomeExecutor(this)
    internal val searches = HomeSearchExecutor(this)
    internal val attachments = HomeAttachmentCache(java.io.File(application.cacheDir, "nice-home-media"), ::scheduleMediaTrim)
    private val mediaTrimScheduled = AtomicBoolean()
    internal fun scheduleMediaTrim() {
        if (!isActive() || !mediaTrimScheduled.compareAndSet(false, true)) return
        try { worker.execute {
            try { attachments.trim() } catch (failure: Exception) { feature.report(failure) }
            finally { mediaTrimScheduled.set(false) }
        } } catch (failure: RejectedExecutionException) { mediaTrimScheduled.set(false); feature.report(failure) }
    }
    internal val directory = feature.capability(HostDomains.DIRECTORY).get()
    internal val contacts = HomeContacts(this)
    @Volatile internal var mediaFiles: Map<String, java.io.File> = emptyMap()
    internal val weatherCache: android.content.SharedPreferences = HomeWeatherCache(this)
    internal val weather by lazy { HomeWeather(this) }
    private val musicResource = lazy { HomeMusic(this) }
    internal val music by musicResource
    internal val covers = HomeBitmapCache(feature, "cover", 4 * 1024 * 1024)
    private val connections = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<HttpURLConnection, Boolean>())
    private var runtime: HomeExtensionRuntime? = null
    @Volatile private var colorSnapshot = com.nice.mm.runtime.host.monet.MonetUiTheme.snapshot()
    private val repaint = Runnable { if (isActive()) runtime?.refreshTheme() }
    private fun applyTheme() {
        val next = com.nice.mm.runtime.host.monet.MonetUiTheme.snapshot()
        if (next === colorSnapshot) return
        main.removeCallbacks(repaint)
        if (main.post(repaint)) colorSnapshot = next
    }

    private val closed = AtomicBoolean()
    private val cleaned = AtomicBoolean()
    @Volatile private var activity = WeakReference<Activity>(null)
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(value: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(value: Activity) = Unit
        override fun onActivityResumed(value: Activity) {
            resumed(value)
        }
        override fun onActivityPaused(value: Activity) = Unit
        override fun onActivityStopped(value: Activity) = Unit
        override fun onActivitySaveInstanceState(value: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(value: Activity) {
            if (activity.get() === value) activity.clear()
            runtime?.activityDestroyed(value)
        }
    }
    internal fun isActive() = !closed.get() && feature.isActive
    internal fun hostContext(): Context = application
    internal fun hostClassLoader(): ClassLoader = application.classLoader
    internal fun currentActivity() = activity.get()?.takeUnless { it.isFinishing || it.isDestroyed }
    internal fun rememberActivity(value: Activity) {
        if (value.application === application && isActive()) activity = WeakReference(value)
    }
    internal fun resumed(value: Activity) {
        if (value.application === application && isActive()) {
            activity = WeakReference(value)
            runtime?.resumed(value)
        }
    }
    internal fun track(connection: HttpURLConnection): HttpURLConnection {
        if (!isActive()) { connection.disconnect(); throw RejectedExecutionException("Home closed") }
        synchronized(connections) {
            if (connections.size >= 12) { connection.disconnect(); throw RejectedExecutionException("Home network capacity") }
            connections.add(connection)
        }
        if (!isActive()) { connection.disconnect(); connections.remove(connection); throw RejectedExecutionException("Home closed") }
        return connection
    }
    internal fun untrack(connection: HttpURLConnection) { connections.remove(connection) }
    // Main-thread location leases survive a platform unregister failure for cleanup retry.
    private val locationRequests = java.util.IdentityHashMap<android.location.LocationListener, android.location.LocationManager>()
    internal fun trackLocation(manager: android.location.LocationManager, listener: android.location.LocationListener) {
        check(isActive() && locationRequests.size < 4) { "Home location capacity" }
        locationRequests[listener] = manager
    }
    internal fun releaseLocation(listener: android.location.LocationListener) {
        val manager = locationRequests[listener] ?: return
        try { manager.removeUpdates(listener); locationRequests.remove(listener) }
        catch (failure: Exception) { feature.report(failure); feature.abortInstallation() }
    }
    private val configurationLock = Any()
    private var pendingConfiguration: Pair<Long, Map<String, Any>>? = null
    private var configurationScheduled = false
    private val configurationRevision = java.util.concurrent.atomic.AtomicLong()
    private fun applyConfiguration(selected: Map<String, Any>) {
        val ticket = configurationRevision.incrementAndGet()
        val mediaChanged = HomeImages.slots.any { preferences.getString(it, "") != selected[it] }
        // Simple settings reach main immediately; attachment I/O never blocks the control worker.
        if (!mediaChanged && HomeImages.slots.all { selected[it] == "" || mediaFiles.containsKey(selected[it]) }) {
            synchronized(configurationLock) { pendingConfiguration = null }
            main.post { if (ticket == configurationRevision.get()) applyPreferences(selected) }
            return
        }
        synchronized(configurationLock) {
            pendingConfiguration = ticket to selected
            if (configurationScheduled) return
            configurationScheduled = true
        }
        try { worker.execute {
            while (true) {
                val next = synchronized(configurationLock) {
                    if (!isActive() || pendingConfiguration == null) {
                        configurationScheduled = false
                        return@execute
                    }
                    pendingConfiguration!!.also { pendingConfiguration = null }
                }
                val (revision, values) = next
                try {
                    val prepared = HomeImages.prepare(this, values)
                    main.post {
                        if (revision == configurationRevision.get()) {
                            val changed = mediaFiles != prepared
                            attachments.publish(prepared.values)
                            mediaFiles = prepared
                            applyPreferences(values)
                            if (changed) runtime?.mediaReady()
                            scheduleMediaTrim()
                        }
                    }
                } catch (failure: Exception) { feature.report(failure) }
            }
        } } catch (failure: RejectedExecutionException) {
            synchronized(configurationLock) { configurationScheduled = false; pendingConfiguration = null }
            feature.report(failure)
        }
    }
    private val persistence = HomePersistence(this)
    internal fun persist(changes: Map<String, Any>) = persistence.persist(changes)
    internal fun writeChanges(changes: Map<String, Any>) {
        if (!isActive()) return
        val request = Bundle()
        changes.forEach { (key, value) -> when (value) {
            is Boolean -> request.putBoolean(key, value)
            is Int -> request.putInt(key, value)
            is String -> request.putString(key, value)
        } }
        val reply = application.contentResolver.call(ConfigStore.URI, "home-update", null, request)
        if (reply?.getBoolean("ok") != true) throw IllegalStateException("Home persistence refused")
    }
    private fun applyPreferences(selected: Map<String, Any>) {
        if (!isActive()) return
        if (preferences.getBoolean("music", false) && selected["music"] == false && musicResource.isInitialized()) music.close()
        preferences.replace(selected)
    }
    private val dialogs = ArrayList<WeakReference<android.app.Dialog>>()
    internal fun registerDialog(dialog: android.app.Dialog) {
        dialogs.removeAll { it.get() == null || it.get()?.isShowing != true }
        if (!isActive() || dialogs.size >= 8) { dialog.dismiss(); error("Home dialog capacity") }
        dialogs.add(WeakReference(dialog))
    }
    internal fun closeDialogs() {
        var failure: Throwable? = null
        dialogs.toList().forEach { reference ->
            try { reference.get()?.dismiss(); dialogs.remove(reference) } catch (error: Throwable) { failure = error }
        }
        failure?.let { throw it }
    }
    private fun start() {
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        feature.after(Activity::class.java.getDeclaredMethod("onResume")) { call ->
            (call.receiver() as? Activity)?.takeIf { it.application === application }?.let { resumed ->
                lifecycle.onActivityResumed(resumed)
            }
        }
        val next = HomeExtensionRuntime(this)
        runtime = next
        next.install()
        // Hooks can install after LauncherUI has already resumed, attached its list and set
        // its adapter (notably with many enabled features / a cold APK code cache). Lifecycle
        // callbacks are not replayed by Application. Adopt the existing native launcher once;
        // future creation/resume/list events keep their normal ownership path. No polling.
        val launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, hostClassLoader())
        val currentLauncher = launcher.getDeclaredMethod("getInstance").apply { isAccessible = true }
        check(currentLauncher.returnType == launcher && java.lang.reflect.Modifier.isStatic(currentLauncher.modifiers))
        main.post {
            if (isActive()) {
                val current = currentActivity()?.takeIf { launcher.isInstance(it) }
                    ?: (currentLauncher.invoke(null) as? Activity)
                current?.takeUnless { it.isFinishing || it.isDestroyed }
                    ?.takeIf { it.application === application }
                    ?.let(::resumed)
            }
        }
    }
    override fun close() {
        if (closed.compareAndSet(false, true)) {
            connections.toList().forEach { connection ->
                runCatching { connection.disconnect(); connections.remove(connection) }.onFailure(feature::report)
            }
            synchronized(configurationLock) { pendingConfiguration = null }
            configurationRevision.incrementAndGet()
        }
        connections.toList().forEach { connection ->
            runCatching { connection.disconnect(); connections.remove(connection) }.onFailure(feature::report)
        }
        if (cleaned.get()) return
        if (Looper.myLooper() == Looper.getMainLooper()) cleanOnMain()
        else synchronized(cleaned) {
            if (!cleanupQueued) {
                cleanupQueued = true
                CLEANUP.post { cleanupQueued = false; cleanOnMain() }
            }
        }
    }
    @Volatile private var cleanupQueued = false
    private fun cleanOnMain() {
        var failed = false
        fun release(action: () -> Unit) { try { action() } catch (error: Throwable) { failed = true; feature.report(error) } }
        release { runtime?.destroy() }
        release { if (musicResource.isInitialized()) music.close() }
        release { main.close() }
        release { preferences.close() }
        release { covers.close() }
        release { closeDialogs() }
        locationRequests.entries.toList().forEach { (listener, manager) ->
            release { manager.removeUpdates(listener); locationRequests.remove(listener) }
        }
        release { attachments.close() }
        mediaFiles = emptyMap()
        activity.clear()
        if (!failed) {
            runtime = null
            if (active === this) active = null
            cleaned.set(true)
        }
    }
    override fun cleanupComplete() = cleaned.get() && attachments.cleanupComplete() && connections.isEmpty() && worker.cleanupComplete() && searches.cleanupComplete()
    companion object {
        @Volatile private var active: HomeServices? = null
        private val CLEANUP = Handler(Looper.getMainLooper())
        internal val currentWork = ThreadLocal<HomeServices>()
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            context.requireHostCapability(HostCapability.HOME_EXTENSION)
            context.requireHostCapability(HostCapability.DIRECTORY)
            check(active == null) { "Previous homepage resources still owned" }
            val services = HomeServices(context, application)
            context.own(services)
            active = services
            services.start()
            services.applyConfiguration(services.preferences.all.filterValues { it != null }.mapValues { it.value!! })
        }
        internal fun of(@Suppress("UNUSED_PARAMETER") context: Context): HomeServices = currentWork.get() ?: requireNotNull(active)
        internal fun require() = currentWork.get() ?: requireNotNull(active)
        @JvmStatic fun refreshTheme() { active?.takeIf { it.isActive() }?.applyTheme() }
        @JvmStatic fun configure(values: Map<String, Any>) {
            active?.takeIf { it.isActive() }?.let { owner ->
                owner.applyTheme()
                owner.applyConfiguration(S.ALL_SETTINGS.associate { it.id().substring(S.ID.length + 1) to values.getValue(it.id()) })
            }
        }
    }
}

/** Separate I/O scheduling prevents music/weather downloads from occupying other features' workers. */
internal class HomeExecutor(private val owner: HomeServices) : DeferredCleanup {
    private val tasks = WORKERS.open(owner.feature.id(), 24, owner.feature::report)
    init { owner.feature.own(this) }
    fun execute(action: () -> Unit) {
        tasks.submit {
            HomeServices.currentWork.set(owner)
            try { if (owner.isActive()) action() } finally { HomeServices.currentWork.remove() }
        }
    }
    override fun close() = tasks.close()
    override fun cleanupComplete() = tasks.size() == 0
    companion object { private val WORKERS = SharedTasks(3, 24, 1) }
}

/** Each LRU entry is also charged to the feature's declared aggregate byte and entry budget. */
internal class HomeBitmapCache(context: FeatureContext, private val prefix: String, private val maximum: Int) : AutoCloseable {
    private val entries: BudgetCache<String, android.graphics.Bitmap> = context.cache()
    private val weights = LinkedHashMap<String, Int>(16, .75f, true)
    private var weight = 0
    private var closed = false
    @Synchronized fun get(key: String): android.graphics.Bitmap? {
        weights[key]
        return entries.get(prefix + key)
    }
    @Synchronized fun put(key: String, value: android.graphics.Bitmap) {
        if (closed || value.byteCount > maximum || entries.get(prefix + key) != null) return
        while (weights.isNotEmpty() && (weight + value.byteCount > maximum || weights.size >= 32)) {
            val oldest = weights.entries.first()
            entries.remove(prefix + oldest.key); weight -= oldest.value; weights.remove(oldest.key)
        }
        entries.put(prefix + key, value, value.byteCount.toLong())
        weights[key] = value.byteCount; weight += value.byteCount
    }
    @Synchronized fun evictAll() { entries.removeIf { _, _ -> true }; weights.clear(); weight = 0 }
    @Synchronized override fun close() { closed = true; entries.close(); weights.clear(); weight = 0 }
}

/** Two bounded sub-searches preserve the source's concurrent aggregation without blocking shared workers. */
internal class HomeSearchExecutor(private val owner: HomeServices) : DeferredCleanup {
    private val tasks = SEARCHES.open(owner.feature.id(), 4, owner.feature::report)
    init { owner.feature.own(this) }
    fun submit(action: () -> List<HomeMusicSong>): java.util.concurrent.Future<List<HomeMusicSong>> {
        val result = java.util.concurrent.FutureTask(java.util.concurrent.Callable {
            HomeServices.currentWork.set(owner)
            try { if (owner.isActive()) action() else emptyList() } finally { HomeServices.currentWork.remove() }
        })
        tasks.submit { result.run() }
        return result
    }
    override fun close() = tasks.close()
    override fun cleanupComplete() = tasks.size() == 0
    companion object { private val SEARCHES = SharedTasks(2, 4, 1) }
}

internal object HomeLog {
    fun e(@Suppress("UNUSED_PARAMETER") stage: String, failure: Throwable? = null) {
        failure?.let { runCatching { HomeServices.require().feature.report(it) } }
    }
}
internal object HomePalette {
    const val DEFAULT = "#63DCC8,#78A9FF,#D5A6FF"
    fun parts(text: String): List<String> {
        val parts = text.split(",")
        return if (parts.size == 3 && parts.all { runCatching { android.graphics.Color.parseColor(it) }.isSuccess }) parts else DEFAULT.split(",")
    }
}
