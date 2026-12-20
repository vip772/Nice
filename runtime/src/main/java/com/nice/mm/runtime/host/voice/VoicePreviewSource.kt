package com.nice.mm.runtime.host.voice

import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.feature.VoicePreviewSettings
import com.nice.mm.runtime.config.VoicePlaybackInfo
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.KavaReflector
import com.nice.mm.runtime.host.forward.VoiceMessageDurationResolver
import com.nice.mm.runtime.host.forward.WeChatMessage
import com.nice.mm.runtime.host.forward.WeChatMessageTypes
import java.io.File

/** Read-only voice branch of pl's SelectedMessageSnapshot; no forwarding/send dependencies. */
internal class VoicePreviewSource(loader: ClassLoader, profile: HostProfile) {
    data class Source(val file: File, val duration: Int)
    data class Playback(val info: VoicePlaybackInfo, val file: File?, val status: String)
    private data class Message(val raw: String, val body: String, val room: String, val group: Boolean,
        val groupSender: String, val fileName: String)
    private val media = VoiceMediaBindings(loader, profile)
    val native = media.message
    private val id = HostReflection.findField(native, "field_msgId")
    private val kind = HostReflection.findField(native, "field_type")
    private val content = HostReflection.findField(native, "field_content")
    private val imagePath = HostReflection.findField(native, "field_imgPath")
    private val talker = HostReflection.findField(native, "field_talker")
    private val durations by lazy { VoiceMessageDurationResolver(media::storedDuration) }
    fun messageId(message: Any) = (id.get(message) as? Number)?.toLong() ?: 0L
    fun voice(message: Any) = native.isInstance(message) &&
        WeChatMessageTypes.isVoice((kind.get(message) as? Number)?.toInt() ?: 0) && messageId(message) > 0
    /** Native chat IDs are not WeChat Favorites IDs. Resolve only this exact chat record. */
    fun panelFile(record: Any, expectedId: Long): File? {
        HostEnvironment.requireWorker()
        if (!voice(record) || messageId(record) != expectedId) return null
        val file = locate(record, message(record).fileName) ?: return null
        return file.takeIf { it.length() in 1..VoicePreviewSettings.MAX_AUDIO_BYTES && messageId(record) == expectedId }
    }
    fun resolve(message: Any): Source? {
        HostEnvironment.requireWorker()
        // Only one preview is prepared at a time; keep duration metadata scoped to that operation.
        durations.clear()
        if (!voice(message)) return null
        val request = message(message)
        val file = locate(message, request.fileName) ?: return null
        if (file.length() !in 1..VoicePreviewSettings.MAX_AUDIO_BYTES) return null
        return Source(file, durations.resolve(message, request.fileName, messageId(message),
            listOf(request.raw, request.body), 1000))
    }

    fun playback(nativeMessage: Any, account: String): Playback {
        HostEnvironment.requireWorker()
        check(voice(nativeMessage))
        val request = message(nativeMessage, includeImRoom = true)
        val sender = when {
            sent.getInt(nativeMessage) == 1 -> account
            !request.group -> request.room
            request.groupSender.isNotEmpty() -> request.groupSender
            else -> WeChatMessage.xmlAttr(request.body, "fromusername")
        }.take(128)
        // VoiceInfo.VoiceLength and voicemsg.voicelength are milliseconds. Do not
        // use the forwarder's synthetic default or its seconds-guessing heuristic.
        val declared = WeChatMessage.xmlAttr(request.body, "voicelength").toLongOrNull()
            ?.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
            ?: if (request.fileName.length in 1..4096) optionalDuration(request.fileName) else 0
        val known = VoicePlaybackInfo(declaredMs = declared, sender = sender,
            sentAt = sentAt.getLong(nativeMessage).coerceAtLeast(0))
        val file = locate(nativeMessage, request.fileName)
            ?: return Playback(known, null, "语音文件不存在或尚未下载，可用微信原生播放下载后重试")
        val size = file.length()
        val info = known.copy(bytes = size)
        return when {
            size <= 0 -> Playback(info, null, "语音文件为空或尚未下载完成")
            size > VoicePreviewSettings.MAX_AUDIO_BYTES -> Playback(info, null, "原语音文件超出试听大小上限")
            else -> Playback(info, file, "")
        }
    }

    private val sent by lazy { HostReflection.findField(native, "field_isSend") }
    private val sentAt by lazy { HostReflection.findField(native, "field_createTime") }
    private fun message(message: Any, includeImRoom: Boolean = false): Message {
        val raw = content.get(message) as? String ?: ""
        check(raw.length <= 512 * 1024) { "Voice content capacity" }
        val room = talker.get(message) as? String ?: ""
        val group = room.endsWith("@chatroom") || includeImRoom && room.endsWith("@im.chatroom")
        val split = raw.indexOf(":\n").takeIf { group && it in 1..256 }
        val body = if (split != null) raw.substring(split + 2) else raw
        val fileName = (imagePath.get(message) as? String).orEmpty().ifBlank {
            val parts = body.trimEnd('\n', '\r').split(':', limit = 5)
            if (parts.size >= 3 && '<' !in body) (if (parts.size == 4) parts[1] else parts[0]).trim()
            else WeChatMessage.xmlAttr(body, "filename")
                .ifBlank { WeChatMessage.xmlAttr(body, "voiceurl") }
                .ifBlank { WeChatMessage.xmlTag(body, "filename") }
        }
        return Message(raw, body, room, group, split?.let { raw.substring(0, it) }.orEmpty(), fileName)
    }

    private fun locate(message: Any, fileName: String): File? {
        if (fileName.isBlank() || fileName.length > 4096) return null
        val direct = media.originalPath(message, fileName)
        val full = if (direct.length in 1..4096 && File(direct).isFile) direct else media.fullPath(fileName, false)
        return full.takeIf { it.length in 1..4096 }?.let(::File)?.takeIf { it.isFile }
    }
    // Audio remains playable if only the optional voice-info database read fails.
    private fun optionalDuration(name: String): Int = try { media.storedDuration(name) } catch (_: Exception) { 0 }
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
