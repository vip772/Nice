package com.nice.mm.runtime.host.avatar

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Bundle
import com.nice.mm.core.feature.CustomFriendAvatarSettings as S
import com.nice.mm.core.feature.FeatureContext
import java.lang.reflect.Modifier

/** Avatar-only identity adaptation; native posting, ordering, cancellation and exceptions stay synchronous. */
internal class AvatarNotifications(
    private val feature: FeatureContext,
    private val application: Application,
    private val entries: Map<String, String>,
    private val images: AvatarImageOwner
) : AutoCloseable {
    private val identities = AvatarWeakMap<Notification, String>(256)
    private val lock = Any()
    @Volatile private var closed = false
    private val largeIcon = Notification::class.java.getDeclaredField("mLargeIcon").apply { isAccessible = true }

    fun install(targets: AvatarTargets) {
        val loader = application.classLoader
        val item = Class.forName("com.tencent.mm.booter.notification.NotificationItem", false, loader)
        val talker = item.getDeclaredField("h").apply { check(type == String::class.java); isAccessible = true }
        val notice = item.getDeclaredField("f").apply { check(type == Notification::class.java); isAccessible = true }
        feature.modify(targets.notificationItem()) { call ->
            if (active()) runCatching {
                mark(notice.get(call.receiver()) as? Notification, talker.get(call.receiver()) as? String)
            }.onFailure(feature::report)
            call.proceed()
        }
        val payload = Class.forName("tm.a", false, loader)
        val payloadTalker = payload.getDeclaredField("o").apply { check(type == String::class.java); isAccessible = true }
        val builder = Class.forName("com.tencent.mm.booter.notification.e0", false, loader)
            .getDeclaredMethod("b", payload).apply {
                check(returnType == Notification::class.java && !Modifier.isStatic(modifiers)); isAccessible = true
            }
        feature.modify(builder) { call ->
            val result = call.proceed()
            if (active()) runCatching {
                mark(result as? Notification, payloadTalker.get(call.argument(0)) as? String)
            }.onFailure(feature::report)
            result
        }
        val notifyMethods = NotificationManager::class.java.declaredMethods.filter {
            it.name == "notify" && it.returnType == Void.TYPE &&
                (it.parameterTypes.contentEquals(arrayOf(Integer.TYPE, Notification::class.java)) ||
                    it.parameterTypes.contentEquals(arrayOf(String::class.java, Integer.TYPE, Notification::class.java)))
        }
        check(notifyMethods.size == 2) { "Avatar notification signatures unavailable" }
        for (method in notifyMethods) feature.modify(method) { call ->
            val index = call.argumentCount() - 1
            val original = call.argument(index) as? Notification
            val id = original?.let {
                synchronized(lock) { identities[it] }
                    ?: it.extras?.takeIf { extras -> extras.getBoolean("nice.custom_notification", false) }
                        ?.getString("nice.custom_notification.talker")
            }
            val reference = if (active() && id != null) entries[id] else null
            if (original != null && reference != null) {
                // A miss only coalesces background warming. Never retain/replay native notify:
                // that would reorder same-ID updates, resurrect a cancelled notice and hide errors.
                val bitmap = images.bitmap(reference, .1f)
                if (bitmap != null && active()) {
                    val replacement = try { original.clone().also { replaceLargeIcon(it, bitmap) } }
                        catch (error: Exception) { feature.report(error); original }
                    call.argument(index, replacement)
                }
            }
            call.proceed()
        }
    }
    private fun active() = !closed && feature.isActive() && feature.setting(S.NOTIFICATIONS)
    private fun mark(notification: Notification?, id: String?) {
        if (!active() || notification == null) return
        synchronized(lock) {
            // A reused native Notification must not retain a preceding contact's identity.
            identities.remove(notification)
            if (!closed && id != null && entries.containsKey(id)) identities[notification] = id
        }
    }
    @Suppress("DEPRECATION")
    private fun replaceLargeIcon(notification: Notification, bitmap: Bitmap) {
        notification.largeIcon = bitmap
        val icon = Icon.createWithBitmap(bitmap)
        largeIcon.set(notification, icon)
        if (notification.extras == null) notification.extras = Bundle()
        notification.extras.putParcelable(Notification.EXTRA_LARGE_ICON, icon)
    }
    override fun close() { synchronized(lock) { closed = true; identities.clear() } }
}
