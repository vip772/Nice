package com.nice.mm.runtime.host.avatar

import android.view.View
import com.nice.mm.core.feature.CustomFriendAvatarSettings as S
import com.nice.mm.core.feature.FeatureContext
import java.lang.reflect.Field
import java.util.concurrent.RejectedExecutionException

/** Source classification order and traversal depth are intentionally retained. */
internal enum class AvatarSurface { CHAT, CONVERSATION, CONTACTS, PROFILE, MOMENTS, OTHER }

internal class AvatarSurfaceClassifier {
    private val fields = LinkedHashMap<Class<*>, List<Field>>()
    @Synchronized private fun fields(type: Class<*>): List<Field> = fields[type] ?: run {
        if (fields.size >= 64) throw RejectedExecutionException("Avatar classifier metadata capacity")
        check(type.declaredFields.size <= 128) { "Avatar classifier fields capacity" }
        type.declaredFields.toList().onEach { it.isAccessible = true }
            .also { fields[type] = it }
    }
    fun forView(view: View): AvatarSurface {
        val names = ArrayList<String>(10)
        names += view.javaClass.name
        var parent = view.parent
        repeat(8) {
            if (parent != null) { names += parent!!.javaClass.name; parent = parent!!.parent }
        }
        names += view.context.javaClass.name
        return classify(names)
    }
    fun forObject(value: Any?): AvatarSurface {
        value ?: return AvatarSurface.OTHER
        val names = ArrayList<String>()
        names += value.javaClass.name
        var type: Class<*>? = value.javaClass
        repeat(3) {
            val current = type
            if (current != null && current != Any::class.java) {
                for (field in fields(current)) {
                    names += field.type.name
                    runCatching { field.get(value)?.javaClass?.name } .getOrNull()?.let(names::add)
                }
                type = current.superclass
            }
        }
        return classify(names)
    }
    fun clear() = synchronized(this) { fields.clear() }
    private fun classify(names: List<String>): AvatarSurface {
        val text = names.joinToString(" ").lowercase()
        return when {
            "chatting" in text -> AvatarSurface.CHAT
            "conversation" in text -> AvatarSurface.CONVERSATION
            "addressui" in text || "contact" in text -> AvatarSurface.CONTACTS
            "profile" in text -> AvatarSurface.PROFILE
            "sns" in text || "moments" in text -> AvatarSurface.MOMENTS
            else -> AvatarSurface.OTHER
        }
    }
}

internal fun AvatarSurface.enabled(feature: FeatureContext): Boolean = feature.setting(when (this) {
    AvatarSurface.CHAT -> S.CHAT
    AvatarSurface.CONVERSATION -> S.CONVERSATION
    AvatarSurface.CONTACTS -> S.CONTACTS
    AvatarSurface.PROFILE -> S.PROFILE
    AvatarSurface.MOMENTS -> S.MOMENTS
    AvatarSurface.OTHER -> S.OTHER_UI
})

internal fun avatarRadius(radius: Any?, mask: Any? = null): Float {
    if (((mask as? Number)?.toInt() ?: 0) and (1 shl 2) != 0) return .1f
    return (radius as? Number)?.toFloat()?.takeIf { it > 0f }?.coerceAtMost(.5f) ?: .1f
}
