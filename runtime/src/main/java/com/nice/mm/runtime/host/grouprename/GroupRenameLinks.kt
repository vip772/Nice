package com.nice.mm.runtime.host.grouprename

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.grouprename.GroupRenameConfig
import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Modifier

/** Verified 3180 LuckyMoney span dispatch. Only Nice's profile URI is consumed. */
internal object GroupRenameLinks {
    const val PREFIX = "weixin://weixinhongbao/nice/group_rename_profile/"
    fun uri(member: String, room: String): String = PREFIX + Uri.encode(member) + "?room=" + Uri.encode(room)
    fun install(feature: FeatureContext, loader: ClassLoader) {
        val modern = feature.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220
        val span = Class.forName(if (modern) "gc5.n3" else "pb5.n3", false, loader)
        val callback = Class.forName("com.tencent.mm.pluginsdk.ui.span.z", false, loader)
        val target = Class.forName("com.tencent.mm.app.plugin.URISpanHandlerSet\$LuckyMoneyUriSpanHandler", false, loader)
            .getDeclaredMethod("d", View::class.java, span, callback)
        val uri = span.getDeclaredMethod("e").also { check(it.returnType == String::class.java); it.isAccessible = true }
        check(target.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(target.modifiers))
        feature.modify(target) { call ->
            val value = call.argument(1)?.let { HostReflection.invoke(uri, it) as? String }.orEmpty()
            if (!value.startsWith(PREFIX) || !feature.isActive) call.proceed()
            else {
                val parsed = Uri.parse(value)
                val member = parsed.lastPathSegment.orEmpty().trim()
                val room = parsed.getQueryParameter("room").orEmpty()
                require(member.isNotBlank() && member.length <= 512)
                val context = (call.argument(0) as? View)?.context
                if (context != null && feature.isActive) {
                    val intent = Intent().apply {
                        component = ComponentName(context.packageName, "com.tencent.mm.plugin.profile.ui.ContactInfoUI")
                        putExtra("Contact_User", member)
                        if (GroupRenameConfig.isGroup(room)) {
                            putExtra("Contact_ChatRoomId", room); putExtra("room_name", room); putExtra("Contact_Scene", 14)
                        } else putExtra("Contact_Scene", 3)
                        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try { context.startActivity(intent) } catch (failure: Exception) { feature.report(failure) }
                }
                true
            }
        }
    }
}
