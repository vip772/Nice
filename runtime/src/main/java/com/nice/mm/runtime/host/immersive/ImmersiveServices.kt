package com.nice.mm.runtime.host.immersive

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.ImmersiveSettings as S
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.runtime.config.PaymentMediaStore
import com.nice.mm.runtime.host.HostDomains
import java.lang.ref.WeakReference

/** Source renderer, independent portable settings and bounded background decoding. */
class ImmersiveServices
private constructor(internal val feature: FeatureContext, internal val application: Application) :
    DeferredCleanup {
    internal val preferences =
        ImmersivePreferences(
            S.ALL_SETTINGS.associate { it.id().substring(S.ID.length + 1) to feature.setting(it) }
        )
    internal val worker = ImmersiveExecutor(this)
    internal val main = Handler(Looper.getMainLooper())
    internal val hooks = ImmersiveHooks(feature)
    internal val contract = ImmersiveContract(feature.hostProfile())
    internal val bitmaps: com.nice.mm.core.lifecycle.BudgetCache<String, Bitmap> = feature.cache()
    private val dex = feature.capability(HostDomains.DEX).get()
    @Volatile internal var chatBackgroundMethod: java.lang.reflect.Method? = null
    private var activity = WeakReference<Activity>(null)
    private var runtime: BackgroundBeautyRuntime? = null
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    @Volatile private var cleanupFailure: Throwable? = null
    @Volatile private var cleanupPending = false
    private val cleanupTask = Runnable {
        synchronized(this) { cleanupPending = false }
        try {
            cleanup()
        } catch (failure: Throwable) {
            // Keep the owner and its reservation live. The next explicit close reports this
            // original failure to ResourceScope and retries; never throw on Android's main loop.
            cleanupFailure = failure
        }
    }

    internal fun hostContext(): Context = application

    internal fun hostClassLoader() = application.classLoader

    internal fun currentActivity() = activity.get()

    internal fun isActive() = !closed && feature.isActive

    /** Main-thread fast path: reference lookup only, never opens media or decodes. */
    internal fun cachedBitmap(slot: BackgroundBeautySettings.Slot): Bitmap? {
        if (!isActive()) return null
        val reference = preferences.getString(slot.key, "").orEmpty()
        if (reference.isBlank()) return null
        return bitmaps.get(reference)?.takeUnless { it.isRecycled }
    }

    private fun start() {
        val next = BackgroundBeautyRuntime(this)
        runtime = next
        val lifecycle =
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(a: Activity, s: android.os.Bundle?) = Unit

                override fun onActivityStarted(a: Activity) = Unit

                override fun onActivityResumed(a: Activity) {
                    if (isActive()) {
                        activity = WeakReference(a)
                        next.resumed(a)
                    }
                }

                override fun onActivityPaused(a: Activity) = Unit

                override fun onActivityStopped(a: Activity) = Unit

                override fun onActivitySaveInstanceState(a: Activity, s: android.os.Bundle) = Unit

                override fun onActivityDestroyed(a: Activity) {
                    next.activityDestroyed(a)
                    if (activity.get() === a) activity.clear()
                }
            }
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        val enter =
            dex.locate(
                DexQuery(
                    "side.chat.enter",
                    1,
                    listOf("onEnterBegin", "Chat_User"),
                    "",
                    "void",
                    emptyList(),
                    0,
                ),
                "Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->${contract.enter}()V",
            )
        val exit =
            dex.locate(
                DexQuery(
                    "side.chat.exit",
                    1,
                    listOf("onExitBegin"),
                    enter.declaringClass.name,
                    "void",
                    emptyList(),
                    0,
                ),
                "Lcom/tencent/mm/ui/chatting/ChattingUIFragment;->${contract.exit}()V",
            )
        feature.after(enter) { next.onChatPageChanged(true) }
        feature.after(exit) { next.onChatPageChanged(false) }
        // Supported 3180 signatures resolve without scanning; keep DEX work serialized
        // with other installers on the configuration worker.
        chatBackgroundMethod =
            dex.locate(
                DexQuery(
                    "immersive.chat.background",
                    1,
                    listOf("MicroMsg.ChattingUI.ChattingBackgroundComponent", "initBackground:"),
                    "com.tencent.mm.ui.chatting.component.${contract.backgroundComponent}",
                    "void",
                    emptyList(),
                    0,
                ),
                "Lcom/tencent/mm/ui/chatting/component/${contract.backgroundComponent};->y0()V",
            )
        next.install()
        // The feature may be enabled while LauncherUI is already resumed.
        val launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, application.classLoader)
        val accessor = launcher.getDeclaredMethod("getInstance").apply { isAccessible = true }
        val bootstrap =
            object : Runnable {
                private var attempts = 0

                override fun run() {
                    if (!isActive()) return
                    attempts++
                    val current =
                        runCatching { accessor.invoke(null) as? Activity }.getOrNull()
                            ?: activity.get()
                    if (current != null && !current.isFinishing && !current.isDestroyed) {
                        activity = WeakReference(current)
                        next.resumed(current)
                    } else if (attempts < 40) main.postDelayed(this, 250)
                }
            }
        main.post(bootstrap)
    }

    override fun close() {
        closed = true
        runtime?.invalidate()
        main.removeCallbacksAndMessages(null)
        worker.close()
        if (cleaned) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup()
        } else {
            synchronized(this) {
                if (!cleanupPending) {
                    cleanupPending = true
                    if (!CLEANUP.post(cleanupTask)) {
                        cleanupPending = false
                        error("Immersive cleanup queue rejected")
                    }
                }
            }
            cleanupFailure?.let { throw it }
        }
    }

    private fun cleanup() {
        if (cleaned) return
        runtime?.destroy()
        runtime = null
        bitmaps.close()
        main.removeCallbacksAndMessages(null)
        activity.clear()
        if (active === this) active = null
        cleanupFailure = null
        cleaned = true
    }

    override fun cleanupComplete() = cleaned && !cleanupPending && worker.cleanupComplete()

    companion object {
        @Volatile private var active: ImmersiveServices? = null
        internal val currentWork = ThreadLocal<ImmersiveServices>()
        private val CLEANUP = Handler(Looper.getMainLooper())

        @JvmStatic
        fun install(context: FeatureContext, application: Application) {
            context.requireHostCapability(com.nice.mm.core.host.HostCapability.FOUR_PAGE_IMMERSIVE)
            context.requireHostCapability(com.nice.mm.core.host.HostCapability.DEX)
            check(active == null)
            val owner = ImmersiveServices(context, application)
            context.own(owner)
            active = owner
            try {
                owner.start()
            } catch (failure: Throwable) {
                owner.close()
                throw failure
            }
        }

        @JvmStatic
        fun configure(values: Map<String, Any>) {
            val owner = active?.takeIf { it.isActive() } ?: return
            val selected =
                S.ALL_SETTINGS.associate {
                    it.id().substring(S.ID.length + 1) to values.getValue(it.id())
                }
            if (owner.preferences.replace(selected)) {
                // Control worker: install any newly-needed targets before UI refresh.
                try {
                    owner.runtime?.configurationChanged()
                    if (owner.isActive()) owner.preferences.notifyRevisionChanged()
                } catch (failure: Throwable) {
                    // A failed late install belongs only to this feature, not the whole registry.
                    owner.feature.report(failure)
                    owner.feature.abortInstallation()
                }
            }
        }

        internal fun require() = currentWork.get() ?: requireNotNull(active)
    }
}

internal class ImmersiveExecutor(private val owner: ImmersiveServices) : DeferredCleanup {
    private val tasks = WORKERS.open(owner.feature.id(), 8, owner.feature::report)

    init {
        owner.feature.own(this)
    }

    private val queued = java.util.IdentityHashMap<Runnable, java.util.concurrent.Future<*>>()

    fun execute(action: Runnable) {
        if (!owner.isActive()) {
            (action as? java.util.concurrent.Future<*>)?.cancel(false)
            return
        }
        try {
            synchronized(queued) {
                val submitted = tasks.submit {
                    ImmersiveServices.currentWork.set(owner)
                    try {
                        if (owner.isActive()) action.run()
                    } finally {
                        ImmersiveServices.currentWork.remove()
                        synchronized(queued) { queued.remove(action) }
                    }
                }
                queued[action] = submitted
            }
        } catch (failure: java.util.concurrent.RejectedExecutionException) {
            (action as? java.util.concurrent.Future<*>)?.cancel(false)
            if (owner.isActive()) owner.feature.report(failure)
        }
    }

    fun remove(action: Runnable) {
        (action as? java.util.concurrent.Future<*>)?.cancel(false)
        synchronized(queued) { queued.remove(action) }?.cancel(false)
    }

    override fun close() {
        tasks.close()
        synchronized(queued) { queued.clear() }
    }

    override fun cleanupComplete() = tasks.size() == 0

    companion object {
        private val WORKERS = SharedTasks(1, 8, 1)
    }
}

internal class ImmersivePreferences(initial: Map<String, Any>) : SharedPreferences {
    private data class Snapshot(val values: Map<String, Any>, val revision: Int)

    @Volatile private var snapshot = Snapshot(initial.toMap(), 0)
    private val values
        get() = snapshot.values

    private val listeners =
        java.util.concurrent.CopyOnWriteArraySet<
            SharedPreferences.OnSharedPreferenceChangeListener
        >()

    @Synchronized
    fun replace(next: Map<String, Any>): Boolean {
        val previous = snapshot
        if (previous.values == next) return false
        snapshot = Snapshot(next.toMap(), previous.revision + 1)
        return true
    }

    fun notifyRevisionChanged() {
        listeners.forEach {
            it.onSharedPreferenceChanged(this, BackgroundBeautySettings.KEY_REVISION)
        }
    }

    override fun getAll(): Map<String, *> = values

    override fun getString(key: String?, fallback: String?) = values[key] as? String ?: fallback

    override fun getBoolean(key: String?, fallback: Boolean) = values[key] as? Boolean ?: fallback

    override fun getInt(key: String?, fallback: Int) =
        if (key == BackgroundBeautySettings.KEY_REVISION) snapshot.revision
        else (values[key] as? Number)?.toInt() ?: fallback

    override fun getFloat(key: String?, fallback: Float) =
        values[key]?.toString()?.toFloatOrNull() ?: fallback

    override fun getLong(key: String?, fallback: Long) = fallback

    override fun contains(key: String?) = values.containsKey(key)

    override fun getStringSet(key: String?, fallback: MutableSet<String>?) = fallback

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        listeners.remove(listener)
    }

    override fun edit(): SharedPreferences.Editor =
        throw UnsupportedOperationException("Use Nice configuration")
}

internal object BackgroundBeautyStore {
    fun hasImage(
        @Suppress("UNUSED_PARAMETER") context: Context,
        slot: BackgroundBeautySettings.Slot,
    ) = !ImmersiveServices.require().preferences.getString(slot.key, "").isNullOrBlank()

    fun loadBitmap(
        @Suppress("UNUSED_PARAMETER") context: Context,
        slot: BackgroundBeautySettings.Slot,
    ): Bitmap? {
        val owner = ImmersiveServices.require()
        val ref = owner.preferences.getString(slot.key, "").orEmpty()
        if (ref.isBlank()) return null
        owner.bitmaps
            .get(ref)
            ?.takeUnless { it.isRecycled }
            ?.let {
                return it
            }
        val retained =
            BackgroundBeautySettings.Slot.values()
                .map { owner.preferences.getString(it.key, "").orEmpty() }
                .toSet()
        owner.bitmaps.removeIf { reference, bitmap -> reference !in retained || bitmap.isRecycled }
        val bytes =
            owner.application.contentResolver
                .openInputStream(PaymentMediaStore.uriForReference(ref))
                ?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        check(owner.isActive())
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(out.size() + count <= 32 * 1024 * 1024)
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                } ?: return null
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (
            bounds.outWidth / sample > 1440 ||
                bounds.outHeight / sample > 2400 ||
                bounds.outWidth.toLong() / sample * (bounds.outHeight / sample) > 2_000_000
        ) sample *= 2
        return android.graphics.BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
            )
            ?.also { bitmap ->
                if (
                    owner.isActive() &&
                        ref in
                            BackgroundBeautySettings.Slot.values().map {
                                owner.preferences.getString(it.key, "").orEmpty()
                            }
                )
                    owner.bitmaps.put(ref, bitmap, bitmap.byteCount.toLong())
            }
    }
}

internal object ImmersiveForeignSurfaces {
    fun contains(view: android.view.View) = ImmersiveProtectedSurfaces.contains(view)

    fun onNativeWrite(
        @Suppress("UNUSED_PARAMETER") view: android.view.View,
        @Suppress("UNUSED_PARAMETER") method: java.lang.reflect.Method,
        @Suppress("UNUSED_PARAMETER") drawable: android.graphics.drawable.Drawable?,
    ) = Unit
}

internal object ImmersiveLog {
    fun e(@Suppress("UNUSED_PARAMETER") stage: String, failure: Throwable? = null) {
        failure?.let { runCatching { ImmersiveServices.require().feature.report(it) } }
    }
}

internal object ImmersiveProtectedSurfaces {
    fun isRoot(view: android.view.View) =
        view is com.nice.mm.runtime.host.groupbar.GroupBarSurface.Root ||
            view is com.nice.mm.runtime.host.home.HomeExtensionSurface.Root ||
            view is com.nice.mm.runtime.host.sidepanel.PanelSurface.Root

    fun contains(view: android.view.View): Boolean {
        var node: android.view.View? = view
        while (node != null) {
            if (isRoot(node)) return true
            node = node.parent as? android.view.View
        }
        return false
    }
}
