package com.nice.mm.runtime.host.sidepanel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.HomeSidePanelSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.config.PaymentMediaStore
import com.nice.mm.runtime.host.HostDomains
import java.io.File
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicBoolean

/** Independent side-screen generation. No dependency on the homepage enable switch or owner. */
class PanelServices
private constructor(internal val feature: FeatureContext, internal val application: Application) :
    DeferredCleanup {
    internal val modern = when (feature.requireHostCapability(HostCapability.HOME_SIDE_PANEL)) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported side panel profile")
    }
    internal val main = PanelHandler(feature)
    internal val worker = PanelExecutor(this)
    internal val preferences =
        PanelPreferences(
            this,
            S.ALL_SETTINGS.associate { it.id().substring(S.ID.length + 1) to feature.setting(it) },
        )
    internal val directory = feature.capability(HostDomains.DIRECTORY).get()
    internal val attachments =
        PanelAttachmentCache(File(application.cacheDir, "nice-side-media")) {
            worker.execute { attachmentsTrim() }
        }

    private fun attachmentsTrim() {
        attachments.trim()
    }

    internal var mediaFiles: Map<String, File> = emptyMap()
    internal val weatherCache = PanelWeatherCache(this)
    internal val weather by lazy { PanelWeather(this) }
    private val persistence = PanelPersistence(this)
    private val closed = AtomicBoolean()
    private val cleaned = AtomicBoolean()
    private var runtime: HomeSidePanelRuntime? = null
    @Volatile private var colorSnapshot = com.nice.mm.runtime.host.monet.MonetUiTheme.snapshot()
    private val repaint = Runnable { if (isActive()) runtime?.refreshTheme() }
    private fun applyTheme() {
        val next = com.nice.mm.runtime.host.monet.MonetUiTheme.snapshot()
        if (next === colorSnapshot) return
        main.removeCallbacks(repaint)
        if (main.post(repaint)) colorSnapshot = next
    }

    private var activity = WeakReference<Activity>(null)
    private val connections =
        java.util.Collections.newSetFromMap(
            java.util.concurrent.ConcurrentHashMap<HttpURLConnection, Boolean>()
        )
    private val locationRequests =
        java.util.IdentityHashMap<
            android.location.LocationListener,
            android.location.LocationManager,
        >()
    private val dialogs = ArrayList<WeakReference<android.app.Dialog>>()
    private val profileLoading = AtomicBoolean()
    private var profileLoaded = false
    private var profileRetryAt = 0L
    private val profileCache: com.nice.mm.core.lifecycle.BudgetCache<String, Bitmap> =
        feature.cache()
    @Volatile internal var profileName = "我"
    @Volatile internal var profileBitmap: Bitmap? = null
    private val configurationRevision = java.util.concurrent.atomic.AtomicLong()

    internal fun isActive() = !closed.get() && feature.isActive

    internal fun hostContext(): Context = application

    internal fun hostClassLoader(): ClassLoader = application.classLoader

    internal fun rememberLauncher(value: Activity) {
        if (
            isActive() &&
                value.application === application &&
                value.javaClass.name == "com.tencent.mm.ui.LauncherUI"
        )
            activity = WeakReference(value)
    }

    internal fun currentActivity() = activity.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    internal fun track(connection: HttpURLConnection): HttpURLConnection {
        synchronized(connections) {
            if (!isActive() || connections.size >= 8) {
                connection.disconnect()
                error("Side network capacity")
            }
            connections.add(connection)
        }
        if (!isActive()) {
            connection.disconnect()
            connections.remove(connection)
            error("Side closed")
        }
        return connection
    }

    internal fun untrack(connection: HttpURLConnection) {
        connections.remove(connection)
    }

    internal fun trackLocation(
        manager: android.location.LocationManager,
        listener: android.location.LocationListener,
    ) {
        check(isActive() && locationRequests.size < 2)
        locationRequests[listener] = manager
    }

    internal fun releaseLocation(listener: android.location.LocationListener) {
        val manager = locationRequests[listener] ?: return
        manager.removeUpdates(listener)
        locationRequests.remove(listener)
    }

    internal fun registerDialog(dialog: android.app.Dialog) {
        dialogs.removeAll { it.get()?.isShowing != true }
        check(dialogs.size < 4)
        dialogs.add(WeakReference(dialog))
    }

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
        check(
            application.contentResolver
                .call(ConfigStore.URI, "side-update", null, request)
                ?.getBoolean("ok") == true
        )
    }

    private val configurationLock = Any()
    private var pendingConfiguration: Pair<Long, Map<String, Any>>? = null
    private var configurationScheduled = false

    private fun configureValues(values: Map<String, Any>) {
        val ticket = configurationRevision.incrementAndGet()
        synchronized(configurationLock) {
            pendingConfiguration = ticket to values
            if (configurationScheduled) return
            configurationScheduled = true
        }
        try {
            worker.execute {
                while (true) {
                    val next =
                        synchronized(configurationLock) {
                            if (!isActive() || pendingConfiguration == null) {
                                configurationScheduled = false
                                return@execute
                            }
                            pendingConfiguration!!.also { pendingConfiguration = null }
                        }
                    val (revision, selected) = next
                    try {
                        val references =
                            selected
                                .filter { (key, value) ->
                                    (key == "background" ||
                                        key == "photo" ||
                                        key.matches(Regex("photo_[a-f0-9]{8}"))) &&
                                        value is String &&
                                        value.startsWith("nice-media:")
                                }
                                .mapValues { it.value as String }
                        val prepared =
                            attachments.prepare(
                                references.values,
                                { reference ->
                                    application.contentResolver.openInputStream(
                                        PaymentMediaStore.uriForReference(reference)
                                    )
                                },
                                ::isActive,
                            )
                        main.post {
                            if (revision == configurationRevision.get()) {
                                attachments.publish(prepared.values)
                                mediaFiles = references.mapValues { prepared.getValue(it.value) }
                                preferences.replace(selected)
                                runtime?.refreshCards()
                                worker.execute { attachments.trim() }
                            }
                        }
                    } catch (failure: Exception) {
                        feature.report(failure)
                    }
                }
            }
        } catch (failure: java.util.concurrent.RejectedExecutionException) {
            synchronized(configurationLock) {
                configurationScheduled = false
                pendingConfiguration = null
            }
            feature.report(failure)
        }
    }

    internal fun loadProfile(callback: (Bitmap?) -> Unit) {
        if (profileLoaded) {
            callback(profileBitmap)
            return
        }
        if (
            android.os.SystemClock.uptimeMillis() < profileRetryAt ||
                !profileLoading.compareAndSet(false, true)
        )
            return
        profileRetryAt = android.os.SystemClock.uptimeMillis() + 5000L
        worker.execute {
            try {
                val id = directory.account()
                check(id.isNotBlank())
                val name = directory.displayName(id).ifBlank { "我" }
                val bitmap = PanelDownloads.bitmap(this, directory.avatarUrl(id))
                if (bitmap != null) profileCache.put("self", bitmap, bitmap.byteCount.toLong())
                main.post {
                    profileName = name
                    profileBitmap = bitmap
                    profileLoaded = bitmap != null
                    callback(bitmap)
                }
            } finally {
                profileLoading.set(false)
            }
        }
    }

    private val markRead by lazy { PanelMarkRead(this) }
    private val clearingUnread = AtomicBoolean()

    internal fun requestClearUnread(): Boolean {
        if (!isActive()) return false
        if (!clearingUnread.compareAndSet(false, true)) return true
        val accepted = worker.tryExecute {
            try {
                clearUnread()
            } catch (failure: Throwable) {
                feature.report(failure)
            } finally {
                clearingUnread.set(false)
            }
        }
        if (!accepted) clearingUnread.set(false)
        return accepted
    }

    internal fun clearUnread() {
        // Same native unread, alert and voice-content sequence as the source shortcut.
        markRead.clear()
    }

    private fun start() {
        val next = HomeSidePanelRuntime(this)
        runtime = next
        next.install()
        val lifecycle =
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(a: Activity, s: Bundle?) = Unit

                override fun onActivityStarted(a: Activity) = Unit

                override fun onActivityResumed(a: Activity) {
                    if (isActive()) {
                        if (a.javaClass.name == "com.tencent.mm.ui.LauncherUI")
                            activity = WeakReference(a)
                        next.attach(a)
                    }
                }

                override fun onActivityPaused(a: Activity) = Unit

                override fun onActivityStopped(a: Activity) = Unit

                override fun onActivitySaveInstanceState(a: Activity, s: Bundle) = Unit

                override fun onActivityDestroyed(a: Activity) {
                    next.activityDestroyed(a)
                    if (activity.get() === a) activity.clear()
                }
            }
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        val dex = feature.capability(HostDomains.DEX).get()
        val chat = "com.tencent.mm.ui.chatting.ChattingUIFragment"
        val enter =
            dex.locate(
                com.nice.mm.core.host.DexQuery(
                    "side.chat.enter",
                    1,
                    listOf("onEnterBegin", "Chat_User"),
                    chat,
                    "void",
                    emptyList(),
                    0,
                ),
                if (modern) "Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->Z0()V"
                else "Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->a1()V",
            )
        val exit =
            dex.locate(
                com.nice.mm.core.host.DexQuery(
                    "side.chat.exit",
                    1,
                    listOf("onExitBegin"),
                    enter.declaringClass.name,
                    "void",
                    emptyList(),
                    0,
                ),
                if (modern) "Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->b1()V"
                else "Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->c1()V",
            )
        check(enter != exit)
        for ((method, entered) in listOf(enter to true, exit to false)) {
            check(!java.lang.reflect.Modifier.isStatic(method.modifiers))
            feature.after(method) {
                if (isActive()) currentActivity()?.let { next.onChatChanged(it, entered) }
            }
        }
        configureValues(preferences.all.mapValues { it.value!! })
    }

    override fun close() {
        closed.set(true)
        runtime?.invalidate()
        main.close()
        configurationRevision.incrementAndGet()
        persistence.close()
        worker.close()
        connections.toList().forEach {
            runCatching {
                    it.disconnect()
                    connections.remove(it)
                }
                .onFailure(feature::report)
        }
        if (cleaned.get()) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            CLEANUP.post { cleanupMain() }
            return
        }
        cleanupMain()
    }

    private fun cleanupMain() {
        if (cleaned.get()) return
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
        release { main.close() }
        release { preferences.close() }
        release { profileCache.close() }
        dialogs.toList().forEach { reference ->
            release {
                reference.get()?.dismiss()
                dialogs.remove(reference)
            }
        }
        locationRequests.entries.toList().forEach { (listener, manager) ->
            release {
                manager.removeUpdates(listener)
                locationRequests.remove(listener)
            }
        }
        release { attachments.close() }
        profileBitmap = null
        mediaFiles = emptyMap()
        activity.clear()
        if (!failed) {
            runtime = null
            if (active === this) active = null
            cleaned.set(true)
        }
    }

    override fun cleanupComplete() =
        cleaned.get() &&
            worker.cleanupComplete() &&
            attachments.cleanupComplete() &&
            connections.isEmpty()

    companion object {
        @Volatile private var active: PanelServices? = null
        internal val currentWork = ThreadLocal<PanelServices>()
        private val CLEANUP = Handler(Looper.getMainLooper())

        @JvmStatic
        fun install(context: FeatureContext, application: Application) {
            context.requireHostCapability(HostCapability.DIRECTORY)
            context.requireHostCapability(HostCapability.DEX)
            check(active == null)
            val owner = PanelServices(context, application)
            context.own(owner)
            active = owner
            try {
                owner.start()
            } catch (failure: Throwable) {
                owner.close()
                throw failure
            }
        }

        internal fun of(@Suppress("UNUSED_PARAMETER") context: Context) =
            currentWork.get() ?: requireNotNull(active)

        internal fun require() = currentWork.get() ?: requireNotNull(active)

        @JvmStatic fun refreshTheme() { active?.takeIf { it.isActive() }?.applyTheme() }

        @JvmStatic
        fun configure(values: Map<String, Any>) {
            active
                ?.takeIf { it.isActive() }
                ?.let { owner ->
                    val next =
                        S.ALL_SETTINGS.associate {
                            it.id().substring(S.ID.length + 1) to values.getValue(it.id())
                        }
                    owner.applyTheme()
                    if (next != owner.preferences.all) owner.configureValues(next)
                }
        }
    }
}

internal class PanelExecutor(private val owner: PanelServices) : DeferredCleanup {
    private val tasks = WORKERS.open(owner.feature.id(), 16, owner.feature::report)

    init {
        owner.feature.own(this)
    }

    fun execute(action: () -> Unit) {
        tryExecute(action)
    }

    fun tryExecute(action: () -> Unit): Boolean {
        if (!owner.isActive()) return false
        return try {
            tasks.submit {
                PanelServices.currentWork.set(owner)
                try {
                    if (owner.isActive()) action()
                } finally {
                    PanelServices.currentWork.remove()
                }
            }
            true
        } catch (failure: java.util.concurrent.RejectedExecutionException) {
            if (owner.isActive()) owner.feature.report(failure)
            false
        }
    }

    override fun close() = tasks.close()

    override fun cleanupComplete() = tasks.size() == 0

    companion object {
        private val WORKERS = SharedTasks(2, 16, 1)
    }
}

internal object PanelLog {
    fun e(@Suppress("UNUSED_PARAMETER") stage: String, failure: Throwable? = null) {
        failure?.let { runCatching { PanelServices.require().feature.report(it) } }
    }
}

internal object PanelPalette {
    const val DEFAULT = "#63DCC8,#78A9FF,#D5A6FF"

    fun parts(text: String): List<String> =
        text.split(',').takeIf {
            it.size == 3 &&
                it.all { value ->
                    runCatching { android.graphics.Color.parseColor(value) }.isSuccess
                }
        } ?: DEFAULT.split(',')
}
