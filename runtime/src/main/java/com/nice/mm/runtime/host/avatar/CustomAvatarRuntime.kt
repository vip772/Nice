package com.nice.mm.runtime.host.avatar

import android.app.Application
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.os.Looper
import android.widget.ImageView
import com.nice.mm.core.feature.CustomFriendAvatarSettings as S
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.Collections

/** Source avatar triggers and selection logic; all retained work belongs to this generation. */
internal class CustomAvatarRuntime private constructor(
    private val feature: FeatureContext,
    private val menu: AvatarMenu?,
    private val resources: AvatarResources,
    private val images: AvatarImageOwner
) : DeferredCleanup {
    private data class Binding(val id: String, val surface: AvatarSurface, val radius: Float)
    private class ViewState(
        val binding: Binding,
        val original: WeakReference<Drawable>,
        val nativeRadius: Float,
        val force: Boolean,
        var installed: WeakReference<Drawable> = WeakReference(null)
    )
    private val entries: Map<String, String> = S.entries(feature.setting(S.ENTRIES))
    private val classifier = AvatarSurfaceClassifier()
    private val drawables = Collections.synchronizedMap(AvatarWeakMap<Drawable, Binding>(1024))
    // Main-only: restoration obligations are never LRU-evicted.
    private val views = AvatarWeakMap<ImageView, ViewState>(1024)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var legacy: Method? = null
    private var restoring = false // Main-thread-only suppression for native weak-baseline reloads.
    private var notifications: AvatarNotifications? = null
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private fun active() = !closed && feature.isActive()

    private fun start(targets: AvatarTargets) {
        HostEnvironment.requireWorker()
        val load = targets.legacy()
        legacy = load
        val constructor = targets.workerConstructor()
        val modify = targets.workerModify()
        val draw = targets.draw()
        images.prepare(entries.values)
        feature.modify(load) { call ->
            if (restoring && Looper.myLooper() == Looper.getMainLooper()) return@modify call.proceed()
            val view = call.argument(0) as? ImageView
            val onMain = Looper.myLooper() == Looper.getMainLooper()
            if (active() && onMain && view != null && views.containsKey(view)) safe { restore(view) }
            val result = call.proceed()
            if (active() && onMain && view != null) safe {
                val id = call.argument(1) as? String
                if (id != null && entries.containsKey(id)) {
                    val surface = classifier.forView(view)
                    if (surface.enabled(feature)) {
                        if (views.containsKey(view)) restore(view)
                        val binding = Binding(id, surface, avatarRadius(call.argument(2)))
                        views[view] = ViewState(binding, WeakReference(view.drawable),
                            (call.argument(2) as Number).toFloat(), call.argument(3) as? Boolean ?: false)
                        apply(view, requireNotNull(views[view]))
                    }
                }
            }
            result
        }
        feature.modify(constructor) { call ->
            val result = call.proceed()
            if (active()) safe {
                val target = call.receiver() as? Drawable
                val id = call.argument(1) as? String
                if (target != null) rebindDrawable(target, id,
                    { classifier.forObject(call.argument(0)) }, { avatarRadius(call.argument(2), call.argument(5)) })
            }
            result
        }
        if (modify != null) feature.modify(modify) { call ->
            val target = call.argument(0) as? Drawable
            // The host validates the scope and username before committing the new binding.
            // On failure neither the old nor the requested identity is safe to draw.
            val result = try { call.proceed() } catch (failure: Throwable) {
                if (target != null) drawables.remove(target)
                throw failure
            }
            if (active() && target != null) safe {
                rebindDrawable(target, call.argument(2) as? String,
                    { classifier.forObject(call.argument(1)) }, { avatarRadius(call.argument(3), call.argument(6)) })
            }
            result
        }
        feature.modify(draw) { call ->
            val target = call.receiver() as? Drawable
            val binding = if (active() && target != null) synchronized(drawables) { drawables[target] } else null
            val image = if (binding != null && binding.surface.enabled(feature))
                images.bitmap(entries[binding.id], binding.radius) else null
            val canvas = call.argument(0) as? Canvas
            if (target == null || canvas == null || image == null || !active()) call.proceed() else {
                // Only this source Drawable's draw is replaced; never hook Canvas or ImageView setters.
                try { synchronized(paint) { canvas.drawBitmap(image, null, target.bounds, paint) }; null }
                catch (failure: Exception) { feature.report(failure); call.proceed() }
            }
        }
        if (feature.setting(S.DESKTOP_SHORTCUT)) feature.modify(targets.shortcut()) { call ->
            val result = call.proceed()
            if (active() && call.argument(2) == true && result is Intent) safe {
                val id = (call.argument(1) as? String)?.trim()
                @Suppress("DEPRECATION")
                val original = result.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON) as? android.graphics.Bitmap
                if (id != null && original != null) {
                    images.bitmap(entries[id], .1f, original.width, original.height)?.let {
                        result.putExtra(Intent.EXTRA_SHORTCUT_ICON, it)
                    }
                }
            }
            result
        }
        if (feature.setting(S.NOTIFICATIONS)) {
            notifications = AvatarNotifications(feature, entries, images).also { it.install(targets) }
        }
        menu?.install(targets)
    }
    private inline fun rebindDrawable(target: Drawable, id: String?, classify: () -> AvatarSurface, radius: () -> Float) {
        var next: Binding? = null
        try {
            if (id != null && entries.containsKey(id)) {
                val surface = classify()
                if (surface.enabled(feature)) next = Binding(id, surface, radius())
            }
        } finally {
            // A miss or failed rebind must revoke the previous username on this worker.
            synchronized(drawables) {
                if (active() && next != null) drawables[target] = next else drawables.remove(target)
            }
        }
    }
    private fun apply(view: ImageView, state: ViewState) {
        if (!active() || views[view] !== state) return
        val installed = state.installed.get()
        if (installed != null && view.drawable !== installed) {
            // Native late writes own their current value. Do not overwrite on an unrelated decode.
            views.remove(view)
            return
        }
        val bitmap = images.bitmap(entries[state.binding.id], state.binding.radius) ?: return
        if (installed == null) {
            // A native asynchronous load may have replaced the original while decode was in flight.
            if (state.original.get() !== view.drawable) { views.remove(view); return }
            try { view.setImageBitmap(bitmap) }
            finally {
                // A platform setter can throw after changing the drawable: preserve that debt.
                val current = view.drawable
                if ((current as? android.graphics.drawable.BitmapDrawable)?.bitmap === bitmap)
                    state.installed = WeakReference(current)
            }
        }
    }
    private fun restore(view: ImageView) {
        val state = views[view] ?: return
        val installed = state.installed.get()
        if (installed != null && view.drawable === installed) {
            val original = state.original.get()
            if (original != null) view.setImageDrawable(original)
            else {
                restoring = true
                try { requireNotNull(legacy).invoke(null, view, state.binding.id, state.nativeRadius, state.force) }
                finally { restoring = false }
            }
        }
        views.remove(view) // Only after a successful restoration, or a proven native replacement.
    }
    private fun safe(action: () -> Unit) {
        try { action() }
        catch (failure: Exception) { feature.report(failure) }
    }
    private fun refresh() {
        if (!active()) return
        resources.update {
            if (active()) {
                for ((view, state) in views.entries.toList()) safe { apply(view, state) }
                val snapshot = synchronized(drawables) { drawables.keys.toList() }
                for (drawable in snapshot) if (active()) drawable.invalidateSelf()
            }
        }
    }
    override fun close() {
        closed = true
        if (cleaned) return // A completed restore must not enqueue a new cleanup debt on every retry.
        resources.close()
        notifications?.close()
        resources.restore {
            var failure: Exception? = null
            try { menu?.close() } catch (error: Exception) { failure = error }
            for (view in views.keys.toList()) try { restore(view) }
            catch (error: Exception) { if (failure == null) failure = error }
            synchronized(drawables) {
                val iterator = drawables.keys.iterator()
                while (iterator.hasNext()) {
                    val drawable = iterator.next()
                    try { drawable.invalidateSelf(); iterator.remove() }
                    catch (error: Exception) { if (failure == null) failure = error }
                }
            }
            if (failure != null) throw requireNotNull(failure)
            classifier.clear()
            notifications = null
            cleaned = true
        }
    }
    override fun cleanupComplete(): Boolean = cleaned && resources.cleanupComplete() && menu?.cleanupComplete() != false
    companion object {
        fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            val profile = feature.requireHostCapability(HostCapability.CUSTOM_FRIEND_AVATAR)
            val targets = AvatarTargets(feature, application.classLoader, profile)
            val resources = AvatarResources(feature)
            feature.own(resources)
            // Preserve the registry's account-not-ready state before image preparation or UI cleanup debt.
            val menu = if (feature.setting(S.CONVERSATION_MENU))
                AvatarMenu(feature, application, resources).also { it.prepare() } else null
            var current: WeakReference<CustomAvatarRuntime> = WeakReference(null)
            val images = AvatarImageOwner(feature, application) { current.get()?.refresh() }
            feature.own(images)
            feature.cache<String, AvatarImageOwner>(images).put("avatar-images", images, AvatarImageOwner.ENVELOPE_BYTES)
            val runtime = CustomAvatarRuntime(feature, menu, resources, images)
            current = WeakReference(runtime)
            feature.own(runtime)
            feature.cache<String, CustomAvatarRuntime>(runtime).put("avatar-state", runtime, 8L * 1024 * 1024)
            runtime.start(targets)
        }
    }
}
