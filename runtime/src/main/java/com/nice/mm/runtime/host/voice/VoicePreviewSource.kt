package com.nice.mm.runtime.host.voice

import android.content.ContentValues
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.KavaReflector
import com.nice.mm.runtime.host.forward.VoiceMessageDurationResolver
import com.nice.mm.runtime.host.forward.WeChatMessage
import com.nice.mm.runtime.host.forward.WeChatMessageTypes
import java.io.File

/** Read-only voice branch of pl's SelectedMessageSnapshot; no forwarding/send dependencies. */
internal class VoicePreviewSource(private val loader: ClassLoader) {
    data class Source(val file: File, val duration: Int)
    private fun type(name: String) = Class.forName(name, false, loader)
    private val native = type("com.tencent.mm.storage.e9")
    private val service = HostReflection.findMethod(type("ph5.n0"), "c", Class::class.java)
    private val contract = type("qv.h1")
    private val resourceKey = type("ou5.x").getField("j").get(null)
    private val path = HostReflection.findMethod(type("pv.p0"), "ej",
        type("ou5.x"), String::class.java, Boolean::class.javaPrimitiveType!!)
    private val messagePath = HostReflection.findMethod(type("wb0.b"), "Dj", native,
        String::class.java, Boolean::class.javaPrimitiveType!!)
    private val messagePathContract = type("rn3.u0")
    private val query = HostReflection.findMethod(type("v61.d1"), "k", String::class.java)
    private val values = HostReflection.findMethod(type("v61.c1"), "b")
    private val id = HostReflection.findField(native, "field_msgId")
    private val kind = HostReflection.findField(native, "field_type")
    private val content = HostReflection.findField(native, "field_content")
    private val imagePath = HostReflection.findField(native, "field_imgPath")
    private val talker = HostReflection.findField(native, "field_talker")
    private val durations = VoiceMessageDurationResolver(::storedDuration)
    fun messageId(message: Any) = (id.get(message) as? Number)?.toLong() ?: 0L
    fun voice(message: Any) = native.isInstance(message) &&
        WeChatMessageTypes.isVoice((kind.get(message) as? Number)?.toInt() ?: 0) && messageId(message) > 0
    fun resolve(message: Any): Source? {
        HostEnvironment.requireWorker()
        // Only one preview is prepared at a time; keep duration metadata scoped to that operation.
        durations.clear()
        if (!voice(message)) return null
        val raw = content.get(message) as? String ?: ""
        check(raw.length <= 512 * 1024) { "Voice content capacity" }
        val owner = talker.get(message) as? String ?: ""
        val body = if (owner.endsWith("@chatroom") && raw.indexOf(":\n") in 1..256) raw.substringAfter(":\n") else raw
        val fileName = (imagePath.get(message) as? String).orEmpty().ifBlank {
            val parts = body.trimEnd('\n', '\r').split(':', limit = 5)
            if (parts.size >= 3 && '<' !in body) (if (parts.size == 4) parts[1] else parts[0]).trim()
            else WeChatMessage.xmlAttr(body, "filename")
                .ifBlank { WeChatMessage.xmlAttr(body, "voiceurl") }
                .ifBlank { WeChatMessage.xmlTag(body, "filename") }
        }
        if (fileName.isBlank() || fileName.length > 4096) return null
        val direct = runCatching {
            val api = HostReflection.invoke(service, null, messagePathContract)
            if (messagePath.declaringClass.isInstance(api))
                HostReflection.invoke(messagePath, api, message, fileName, false) as? String else null
        }.getOrNull().orEmpty()
        val full = if (direct.length in 1..4096 && File(direct).isFile) direct else {
            val api = HostReflection.invoke(service, null, contract) ?: return null
            if (!path.declaringClass.isInstance(api)) return null
            (HostReflection.invoke(path, api, resourceKey, fileName, false) as? String).orEmpty()
        }
        if (full.length !in 1..4096) return null
        val file = File(full)
        if (!file.isFile || file.length() !in 1..VoicePreviewSettings.MAX_AUDIO_BYTES) return null
        return Source(file, durations.resolve(message, fileName, messageId(message), listOf(raw, body), 1000))
    }
    private fun storedDuration(name: String): Int {
        val info = HostReflection.invoke(query, null, name) ?: return 0
        val fields = HostReflection.invoke(values, info) as? ContentValues ?: return 0
        return fields.getAsLong("VoiceLength")?.coerceIn(0L, Int.MAX_VALUE.toLong())?.toInt() ?: 0
    }
    fun resolveTag(tag: Any?): Any? {
        if (tag == null) return null
        if (native.isInstance(tag)) return tag.takeIf(::voice)
        var current: Class<*>? = tag.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                if (KavaReflector.isStatic(field) || !native.isAssignableFrom(field.type)) continue
                field.get(tag)?.takeIf(::voice)?.let { return it }
            }
            current = current.superclass
        }
        current = tag.javaClass
        while (current != null && current != Any::class.java) {
            for (method in KavaReflector.declaredMethods(current)) {
                if (KavaReflector.isStatic(method) || method.parameterCount != 0 || !native.isAssignableFrom(method.returnType)) continue
                KavaReflector.invoke(method, tag)?.takeIf(::voice)?.let { return it }
            }
            current = current.superclass
        }
        return null
    }
    fun clear() = durations.clear()
}
