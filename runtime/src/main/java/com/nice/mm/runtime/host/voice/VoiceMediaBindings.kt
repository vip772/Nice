package com.nice.mm.runtime.host.voice

import android.content.ContentValues
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.MessageForwardSettings
import com.nice.mm.core.feature.MultiVoiceForwardSettings
import com.nice.mm.core.feature.MultiVoiceMergeSettings
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Modifier

/** Every media consumer must hold its own feature contract. */
internal fun voiceProfile(context: FeatureContext): HostProfile = context.requireHostCapability(when (context.id()) {
    com.nice.mm.core.feature.VoicePanelSettings.ID -> HostCapability.VOICE_PANEL
    VoicePreviewSettings.ID -> HostCapability.VOICE_PREVIEW
    VoicePlaybackTakeoverSettings.ID -> HostCapability.VOICE_PLAYBACK_TAKEOVER
    MultiVoiceForwardSettings.ID -> HostCapability.MULTI_VOICE_FORWARD
    MultiVoiceMergeSettings.ID -> HostCapability.MULTI_VOICE_MERGE
    MessageForwardSettings.ID -> HostCapability.MESSAGE_FORWARD
    else -> error("Unknown voice media consumer")
})

/** Per-generation metadata only. Resolve services anew on the caller's worker, never retain receivers. */
internal class VoiceMediaBindings(private val loader: ClassLoader, profile: HostProfile) {
    val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported voice media profile")
    }
    private fun type(name: String) = Class.forName(name, false, loader)
    val message = type(if (modern) "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.e9")
    val logic = type(if (modern) "q71.e1" else "v61.d1")
    private val info = type(if (modern) "q71.d1" else "v61.c1")
    private val query = logic.getDeclaredMethod("k", String::class.java).apply {
        check(Modifier.isStatic(modifiers) && returnType == info)
        isAccessible = true
    }
    private val values = info.getDeclaredMethod("b").apply {
        check(!Modifier.isStatic(modifiers) && returnType == ContentValues::class.java)
        isAccessible = true
    }
    private val service = type(if (modern) "fi5.n0" else "ph5.n0").getDeclaredMethod("c", Class::class.java).apply {
        check(Modifier.isStatic(modifiers))
        isAccessible = true
    }
    private val contract = type(if (modern) "vv.h1" else "qv.h1")
    private val resource = type(if (modern) "jv5.x" else "ou5.x")
    private val resourceKey = resource.getField("j").get(null).also { check(resource.isInstance(it)) }
    private val path = type(if (modern) "uv.p0" else "pv.p0").getDeclaredMethod(if (modern) "Hj" else "ej",
        resource, String::class.java, java.lang.Boolean.TYPE).apply {
        check(!Modifier.isStatic(modifiers) && returnType == String::class.java)
        isAccessible = true
    }
    private val messageContract = type(if (modern) "ep3.u0" else "rn3.u0")
    // Three 3220 methods have this shape. Only gk uses the voice resource (jv5.e0.u).
    private val messagePath = type(if (modern) "mc0.b" else "wb0.b").getDeclaredMethod(if (modern) "gk" else "Dj",
        message, String::class.java, java.lang.Boolean.TYPE).apply {
        check(!Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers) && returnType == String::class.java)
        isAccessible = true
    }

    fun originalPath(native: Any, name: String): String = runCatching {
        val api = HostReflection.invoke(service, null, messageContract)
        if (!messagePath.declaringClass.isInstance(api) || !message.isInstance(native)) return@runCatching ""
        HostReflection.invoke(messagePath, api, native, name, false) as? String ?: ""
    }.getOrDefault("")

    fun fullPath(name: String, create: Boolean): String {
        val api = HostReflection.invoke(service, null, contract)
        if (!path.declaringClass.isInstance(api)) return ""
        return HostReflection.invoke(path, api, resourceKey, name, create) as? String ?: ""
    }

    fun storedDuration(name: String): Int {
        val row = HostReflection.invoke(query, null, name) ?: return 0
        val fields = HostReflection.invoke(values, row) as? ContentValues ?: return 0
        return fields.getAsLong("VoiceLength")?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: 0
    }
}
