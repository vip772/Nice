package com.nice.mm.runtime.host.roundavatar

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.RoundAvatarSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.avatar.AvatarTargets
import java.lang.reflect.Executable

/** Source triggers, argument positions and default-radius mask; Nice owns all hooks and state. */
object RoundAvatarRuntime {
    @JvmStatic
    fun install(feature: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        val profile = feature.requireHostCapability(HostCapability.ROUND_AVATAR)
        val targets = AvatarTargets(feature, application.classLoader, profile)
        val images = RoundAvatarBitmaps(feature)
        feature.own(images)
        feature.cache<String, RoundAvatarBitmaps>(images).put("round-avatar", images, S.STATE_BYTES)
        val factor = S.factor(feature.setting(S.RADIUS_PERCENT))
        fun radius(target: Executable, index: Int, maskIndex: Int) {
            feature.modify(target) { call ->
                if (feature.isActive()) {
                    call.argument(index, factor)
                    if (maskIndex >= 0) {
                        val mask = (call.argument(maskIndex) as? Number)?.toInt()
                        if (mask != null) call.argument(maskIndex, mask and (1 shl 2).inv())
                    }
                }
                call.proceed()
            }
        }
        radius(targets.legacy(), 2, -1)
        val constructor = targets.workerConstructor()
        radius(constructor, 2, constructor.parameterTypes.indexOfLast { it == Integer.TYPE })
        targets.workerModify()?.let { radius(it, 3, it.parameterTypes.indexOfLast { type -> type == Integer.TYPE }) }
        feature.modify(Notification.Builder::class.java.getDeclaredMethod("setLargeIcon", Bitmap::class.java)) { call ->
            if (feature.isActive()) (call.argument(0) as? Bitmap)?.let { call.argument(0, images.round(it, factor)) }
            call.proceed()
        }
        // Resolve once, not reflection lookup on every notification. Non-bitmap Icons still pass through.
        val getBitmap = runCatching { Icon::class.java.getDeclaredMethod("getBitmap").apply { isAccessible = true } }.getOrNull()
        feature.modify(Notification.Builder::class.java.getDeclaredMethod("setLargeIcon", Icon::class.java)) { call ->
            if (feature.isActive() && getBitmap != null) {
                val icon = call.argument(0) as? Icon
                val source = runCatching { if (icon == null) null else getBitmap.invoke(icon) as? Bitmap }.getOrNull()
                if (source != null) {
                    val rounded = images.round(source, factor)
                    if (rounded !== source) call.argument(0, Icon.createWithBitmap(rounded))
                }
            }
            call.proceed()
        }
        // Custom avatars populate both representations. Keep only proven aliases in sync;
        // a distinct native/Icon producer is never replaced based on an unrelated bitmap.
        val iconField = runCatching { Notification::class.java.getDeclaredField("mLargeIcon").apply { isAccessible = true } }.getOrNull()
        val posts = listOf(
            NotificationManager::class.java.getDeclaredMethod("notify", Integer.TYPE, Notification::class.java),
            NotificationManager::class.java.getDeclaredMethod("notify", String::class.java, Integer.TYPE, Notification::class.java))
        for (post in posts) feature.modify(post) { call ->
            if (feature.isActive()) {
                @Suppress("DEPRECATION")
                val notification = call.argument(call.argumentCount() - 1) as? Notification
                @Suppress("DEPRECATION")
                val source = notification?.largeIcon
                @Suppress("DEPRECATION")
                if (source != null) {
                    val rounded = images.round(source, factor)
                    notification.largeIcon = rounded
                    if (rounded !== source && iconField != null && getBitmap != null) runCatching {
                        val previous = iconField.get(notification) as? Icon
                        if (previous != null && getBitmap.invoke(previous) === source) {
                            val replacement = Icon.createWithBitmap(rounded)
                            iconField.set(notification, replacement)
                            val extras = notification.extras
                            if (extras?.get(Notification.EXTRA_LARGE_ICON) === previous ||
                                extras?.get(Notification.EXTRA_LARGE_ICON) === source)
                                extras.putParcelable(Notification.EXTRA_LARGE_ICON, replacement)
                        }
                    }.onFailure(feature::report)
                }
            }
            call.proceed()
        }
        // Expose shared shape precedence only after every required physical installation succeeded.
        feature.own(com.nice.mm.runtime.host.avatar.AvatarShapeState.open(feature, factor))
    }
}
