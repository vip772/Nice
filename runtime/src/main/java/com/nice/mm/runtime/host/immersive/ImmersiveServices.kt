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
    internal val bitmaps: com.nice.mm.core.lifecycle.BudgetCache<String, Bitmap> = feature.cache()
    private val dex = feature.capability(HostDomains.DEX).get()
    internal val chatBackgroundMethod =
        dex.locate(
            DexQuery(
                "immersive.chat.background",
                1,
                listOf("MicroMsg.ChattingUI.ChattingBackgroundComponent", "initBackground:"),
                "",
                "void",
                emptyList(),
                0,
            ),
            null,
        )
    private var activity = WeakReference<Activity>(null)
    private var runtime: BackgroundBeautyRuntime? = null
    @Volatile private var closed = false
    @Volatile private var cleaned = false

    internal fun hostContext(): Context = application

    internal fun hostClassLoader() = application.classLoader

    internal fun currentActivity() = activity.get()

    internal fun isActive() = !closed && feature.isActive

    private fun start() {
        val lifecycle =
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(a: Activity, s: android.os.Bundle?) = Unit

                override fun onActivityStarted(a: Activity) = Unit

                override fun onActivityResumed(a: Activity) {
                    if (isActive()) activity = WeakReference(a)
                }

                override fun onActivityPaused(a: Activity) = Unit

                override fun onActivityStopped(a: Activity) = Unit

                override fun onActivitySaveInstanceState(a: Activity, s: android.os.Bundle) = Unit

                override fun onActivityDestroyed(a: Activity) {
                    if (activity.get() === a) activity.clear()
                }
            }
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        val next = BackgroundBeautyRuntime(this)
        runtime = next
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
                null,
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
                null,
            )
        feature.after(enter) { next.onChatPageChanged(true) }
        feature.after(exit) { next.onChatPageChanged(false) }
        next.install()
        // The feature may be enabled while LauncherUI is already resumed.
        val launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, application.classLoader)
        val accessor = launcher.getDeclaredMethod("getInstance").apply { isAccessible = true }
        val bootstrap =
            object : Runnable {
                private var attempts = 0

                override fun run() {
                    if (!isActive() || activity.get() != null) return
                    attempts++
                    val current = runCatching { accessor.invoke(null) as? Activity }.getOrNull()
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
        if (Looper.myLooper() == Looper.getMainLooper()) cleanup() else CLEANUP.post { cleanup() }
    }

    private fun cleanup() {
        if (cleaned) return
        runtime?.destroy()
        runtime = null
        bitmaps.close()
        main.removeCallbacksAndMessages(null)
        activity.clear()
        if (active === this) active = null
        cleaned = true
    }

    override fun cleanupComplete() = cleaned && worker.cleanupComplete()

    companion object {
        @Volatile private var active: ImmersiveServices? = null
        internal val currentWork = ThreadLocal<ImmersiveServices>()
        private val CLEANUP = Handler(Looper.getMainLooper())

        @JvmStatic
        fun install(context: FeatureContext, application: Application) {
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

        internal fun require() = currentWork.get() ?: requireNotNull(active)
    }
}

internal class ImmersiveExecutor(private val owner: ImmersiveServices) : DeferredCleanup {
    private val tasks = WORKERS.open(owner.feature.id(), 8, owner.feature::report)

    init {
        owner.feature.own(this)
    }

    fun execute(action: Runnable) {
        if (!owner.isActive()) {
            (action as? java.util.concurrent.Future<*>)?.cancel(false)
            return
        }
        try {
            tasks.submit {
                ImmersiveServices.currentWork.set(owner)
                try {
                    if (owner.isActive()) action.run()
                } finally {
                    ImmersiveServices.currentWork.remove()
                }
            }
        } catch (failure: java.util.concurrent.RejectedExecutionException) {
            (action as? java.util.concurrent.Future<*>)?.cancel(false)
            if (owner.isActive()) owner.feature.report(failure)
        }
    }

    fun remove(action: Runnable) {
        (action as? java.util.concurrent.Future<*>)?.cancel(false)
    }

    override fun close() = tasks.close()

    override fun cleanupComplete() = tasks.size() == 0

    companion object {
        private val WORKERS = SharedTasks(1, 8, 1)
    }
}

internal class ImmersivePreferences(private val values: Map<String, Any>) : SharedPreferences {
    override fun getAll(): Map<String, *> = values

    override fun getString(key: String?, fallback: String?) = values[key] as? String ?: fallback

    override fun getBoolean(key: String?, fallback: Boolean) = values[key] as? Boolean ?: fallback

    override fun getInt(key: String?, fallback: Int) =
        if (key == BackgroundBeautySettings.KEY_REVISION) values.hashCode()
        else (values[key] as? Number)?.toInt() ?: fallback

    override fun getFloat(key: String?, fallback: Float) =
        values[key]?.toString()?.toFloatOrNull() ?: fallback

    override fun getLong(key: String?, fallback: Long) = fallback

    override fun contains(key: String?) = values.containsKey(key)

    override fun getStringSet(key: String?, fallback: MutableSet<String>?) = fallback

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) = Unit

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
        owner.bitmaps.get(ref)?.let {
            return it
        }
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
            ?.also { bitmap -> owner.bitmaps.put(ref, bitmap, bitmap.byteCount.toLong()) }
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
    fun contains(view: android.view.View) =
        com.nice.mm.runtime.host.home.HomeExtensionSurface.contains(view) ||
            com.nice.mm.runtime.host.sidepanel.PanelSurface.contains(view)
}
