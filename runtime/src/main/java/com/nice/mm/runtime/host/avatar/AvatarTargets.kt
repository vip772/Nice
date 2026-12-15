package com.nice.mm.runtime.host.avatar

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.view.ContextMenu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.DexLocator
import com.nice.mm.core.host.CapabilityLease
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Select one verified ABI; missing declarations never trigger a probe of the other build. */
internal class AvatarTargets(private val feature: FeatureContext, private val loader: ClassLoader, profile: HostProfile) {
    private val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> throw UnsupportedOperationException("Avatar profile unsupported")
    }
    private val workerName = if (modern) "at1.e" else "ds1.e"
    private val markerName = if (modern) "kotlin.jvm.internal.j" else "kotlin.jvm.internal.i"
    private val shortcutName = if (modern) "xv1.c" else "su1.c"
    private var dex: CapabilityLease<DexLocator>? = null
    private fun type(name: String): Class<*> = Class.forName(name, false, loader)
    private fun method(owner: String, name: String, result: Class<*>, static: Boolean,
                       vararg parameters: Class<*>): Method = type(owner).getDeclaredMethod(name, *parameters).apply {
        check(returnType == result && Modifier.isStatic(modifiers) == static && !Modifier.isAbstract(modifiers))
        isAccessible = true
    }
    private fun locate(id: String, owner: String, methodName: String, anchors: List<String>, result: String,
                       parameters: List<String>): Method {
        val lease = dex ?: feature.capability(HostDomains.DEX).also { dex = it }
        return lease.get().locate(DexQuery("${feature.id()}.$id", 2, anchors, owner, result, parameters, Modifier.STATIC), null)
            .apply {
                // A different candidate would silently become an unaudited exclusive hook.
                check(declaringClass == type(owner) && name == methodName)
                isAccessible = true
            }
    }
    fun legacy(): Method = runCatching {
        method("com.tencent.mm.pluginsdk.ui.u", "b", Void.TYPE, true,
            ImageView::class.java, String::class.java, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
    }.getOrElse {
        locate("legacy", "com.tencent.mm.pluginsdk.ui.u", "b", listOf("MicroMsg.AvatarDrawable"), "void",
            listOf("android.widget.ImageView", "java.lang.String", "float", "boolean"))
    }
    private fun worker(): Class<*> = type(workerName).apply { check(android.graphics.drawable.Drawable::class.java.isAssignableFrom(this)) }
    fun workerConstructor(): Constructor<*> = worker().getDeclaredConstructor(
        type("com.tencent.mm.sdk.coroutines.LifecycleScope"), String::class.java,
        Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, String::class.java,
        Integer.TYPE, type(markerName)).apply { isAccessible = true }
    fun workerModify(): Method? = try {
        method(workerName, "c", Void.TYPE, true, worker(), type("com.tencent.mm.sdk.coroutines.LifecycleScope"),
            String::class.java, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!,
            String::class.java, Integer.TYPE, Any::class.java)
    } catch (absent: NoSuchMethodException) {
        // Preserve the old optional entry. Modern reuse must revoke the preceding identity.
        if (modern) throw absent else null
    }
    fun draw(): Method = method(workerName, "draw", Void.TYPE, false, Canvas::class.java)
    fun shortcut(): Method = runCatching {
        method(shortcutName, "f", Intent::class.java, true, Context::class.java, String::class.java,
            Boolean::class.javaPrimitiveType!!, String::class.java)
    }.getOrElse {
        locate("desktop", shortcutName, "f", listOf("MicroMsg.ShortcutManager", "getScaledBitmap fail, bmp is null",
            "com.tencent.qlauncher.extra.EXTRA_PUSH_ITEM_UNIQUE_ID"), "android.content.Intent",
            listOf("android.content.Context", "java.lang.String", "boolean", "java.lang.String"))
    }
    fun menuCreate(): Method = method(if (modern) "com.tencent.mm.ui.conversation.x3" else "com.tencent.mm.ui.conversation.s3",
        "onCreateContextMenu", Void.TYPE, false, ContextMenu::class.java, View::class.java, ContextMenu.ContextMenuInfo::class.java)
    fun menuClick(): Method = method(if (modern) "com.tencent.mm.ui.conversation.v3" else "com.tencent.mm.ui.conversation.q3",
        "onMMMenuItemSelected", Void.TYPE, false, MenuItem::class.java, Integer.TYPE)
    fun notificationItem(): Method = method("com.tencent.mm.booter.notification.NotificationItem", "a", Void.TYPE, false, Context::class.java)
    fun notificationBuilder(): Method = method("com.tencent.mm.booter.notification.e0", "b", Notification::class.java,
        false, type(if (modern) "wm.a" else "tm.a"))
}
