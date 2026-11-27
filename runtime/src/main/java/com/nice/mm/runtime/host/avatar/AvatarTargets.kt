package com.nice.mm.runtime.host.avatar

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
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Verified WeChat 8.0.78 / 3180 declarations. Queries are worker-only, cached and unambiguous. */
internal class AvatarTargets(private val feature: FeatureContext, private val loader: ClassLoader) {
    private var dex: CapabilityLease<DexLocator>? = null
    private fun type(name: String): Class<*> = Class.forName(name, false, loader)
    private fun method(owner: String, name: String, result: Class<*>, static: Boolean,
                       vararg parameters: Class<*>): Method = type(owner).getDeclaredMethod(name, *parameters).apply {
        check(returnType == result && Modifier.isStatic(modifiers) == static && !Modifier.isAbstract(modifiers))
        isAccessible = true
    }
    private fun locate(id: String, anchors: List<String>, result: String, parameters: List<String>): Method {
        val lease = dex ?: feature.capability(HostDomains.DEX).also { dex = it }
        return lease.get().locate(DexQuery("custom_friend_avatar.$id", 1, anchors, "", result, parameters, Modifier.STATIC), null)
            .apply { isAccessible = true }
    }
    fun legacy(): Method = runCatching {
        method("com.tencent.mm.pluginsdk.ui.u", "b", Void.TYPE, true,
            ImageView::class.java, String::class.java, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
    }.getOrElse {
        locate("legacy", listOf("MicroMsg.AvatarDrawable"), "void",
            listOf("android.widget.ImageView", "java.lang.String", "float", "boolean"))
    }
    fun worker(): Class<*> = type("ds1.e").apply { check(android.graphics.drawable.Drawable::class.java.isAssignableFrom(this)) }
    fun workerConstructor(): Constructor<*> = worker().getDeclaredConstructor(
        type("com.tencent.mm.sdk.coroutines.LifecycleScope"), String::class.java,
        Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, String::class.java,
        Integer.TYPE, type("kotlin.jvm.internal.i")).apply { isAccessible = true }
    fun workerModify(): Method? = runCatching {
        method("ds1.e", "c", Void.TYPE, true, worker(), type("com.tencent.mm.sdk.coroutines.LifecycleScope"),
            String::class.java, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!,
            String::class.java, Integer.TYPE, Any::class.java)
    }.getOrNull()
    fun draw(): Method = method("ds1.e", "draw", Void.TYPE, false, Canvas::class.java)
    fun shortcut(): Method = runCatching {
        method("su1.c", "f", Intent::class.java, true, Context::class.java, String::class.java,
            Boolean::class.javaPrimitiveType!!, String::class.java)
    }.getOrElse {
        locate("desktop", listOf("MicroMsg.ShortcutManager", "getScaledBitmap fail, bmp is null",
            "com.tencent.qlauncher.extra.EXTRA_PUSH_ITEM_UNIQUE_ID"), "android.content.Intent",
            listOf("android.content.Context", "java.lang.String", "boolean", "java.lang.String"))
    }
    fun menuCreate(): Method = method("com.tencent.mm.ui.conversation.s3", "onCreateContextMenu", Void.TYPE, false,
        ContextMenu::class.java, View::class.java, ContextMenu.ContextMenuInfo::class.java)
    fun menuClick(): Method = method("com.tencent.mm.ui.conversation.q3", "onMMMenuItemSelected", Void.TYPE, false,
        MenuItem::class.java, Integer.TYPE)
    fun notificationItem(): Method = method("com.tencent.mm.booter.notification.NotificationItem", "a", Void.TYPE, false, Context::class.java)
}
