package com.nice.mm.runtime.host.forward

import android.content.Context
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentTextSender
import com.nice.mm.runtime.host.payment.PaymentXmlSender
import com.nice.mm.runtime.host.payment.PaymentFileSender
import com.nice.mm.runtime.host.payment.PaymentEmojiSender
import java.io.File

/** Stateless native send adapters use this feature's generation and account, never another feature's switch. */
internal class ForwardMessageSender(private val host: ForwardHost) {
    private val text = PaymentTextSender(host.context, host.profile.versionCode(), host.loader)
    private val xml = PaymentXmlSender(host.context, host.profile.versionCode(), host.loader)
    private val raw = host.targets.type(if (host.profile == com.nice.mm.core.host.HostProfile.V8080_3220) "q61.s0" else "v51.r0")
        .getDeclaredConstructor(String::class.java, String::class.java,
        Integer.TYPE, Integer.TYPE, java.lang.Long.TYPE, String::class.java).apply { isAccessible = true }
    fun sendText(talker: String, content: String): Boolean = host.sameAccount() && text.sendText(talker, content)
    fun sendXml(talker: String, content: String): Boolean = host.sameAccount() && xml.sendXml(talker, content)
    fun sendRaw(talker: String, content: String, type: Int): Boolean {
        HostEnvironment.requireWorker()
        if (type !in setOf(42, 48) || talker.isBlank() || talker.length > 512 || content.length !in 1..32768 || !host.sameAccount()) return false
        return host.sendRequest(raw.newInstance(talker, content, type, 0, 0L, ""))
    }
}

internal class ForwardMedia(private val host: ForwardHost) {
    private val files by lazy { PaymentFileSender(host.context, host.profile.versionCode(), host.loader) }
    private val emoji by lazy { ForwardEmojis(host) }
    private val favorite by lazy { ForwardFavorites(host) }
    fun images() = host.images
    fun videos() = host.videos
    fun voices() = host.voices
    fun emojis() = emoji
    fun favorites() = favorite
    fun sendFile(talker: String, path: String, name: String): Boolean = host.sameAccount() && files.send(talker, path)
    fun sendEmoji(talker: String, source: String): Boolean = host.sameAccount() && emoji.send(talker, source)
    fun sendVoice(talker: String, source: String): Boolean = host.sameAccount() && host.voices.send(talker, source)
}

internal class ForwardFavorites(private val host: ForwardHost) {
    data class Item(val type: Int, val title: String)
    private val modern = host.profile == HostProfile.V8080_3220
    private val contract = host.targets.type(if (modern) "be2.r6" else "tc2.h6")
    private val storage = host.targets.exact(if (modern) "Lcom/tencent/mm/plugin/fav/n;->Vj()Lbe2/q5;"
        else "Lcom/tencent/mm/plugin/fav/o;->sj()Ltc2/h5;")
    private val item = host.targets.type(if (modern) "be2.u3" else "tc2.m3")
    // The native store can declare an abstract lookup. Invoke it on the actual service's store.
    private val get = storage.returnType.getDeclaredMethod(if (modern) "K" else "H", java.lang.Long.TYPE).apply {
        check(returnType == item && !java.lang.reflect.Modifier.isStatic(modifiers))
        isAccessible = true
    }
    private val send = host.targets.type(if (modern) "com.tencent.mm.plugin.fav.ui.i6" else "com.tencent.mm.plugin.fav.ui.x5")
        .getDeclaredMethod("j", Context::class.java, String::class.java, String::class.java, java.lang.Boolean.TYPE,
            item, Runnable::class.java).apply {
                check(returnType == Void.TYPE && java.lang.reflect.Modifier.isStatic(modifiers)); isAccessible = true
            }
    private val filePath = host.targets.exact(if (modern) "Lbe2/a3;->y(Lgd5/nr0;)Ljava/lang/String;"
        else "Ltc2/s2;->y(Lpc5/rq0;)Ljava/lang/String;")
    private val exists = host.targets.exact("Lcom/tencent/mm/vfs/z6;->j(Ljava/lang/String;)Z")
    private val download = host.targets.exact(if (modern) "Lbe2/a3;->F0(Lbe2/u3;Z)V" else "Ltc2/s2;->F0(Ltc2/m3;Z)V")
    private val duration = filePath.parameterTypes.single().getField("y").apply { check(type == Integer.TYPE) }
    private val vfs = host.targets.type("com.tencent.mm.vfs.z6").getDeclaredMethod("E", String::class.java).apply { isAccessible = true }
    private fun native(id: Long): Any? {
        HostEnvironment.requireWorker()
        if (id <= 0 || !host.sameAccount()) return null
        val current = host.service(contract) ?: return null
        val db = HostReflection.invoke(storage, current) ?: return null
        val value = HostReflection.invoke(get, db, id) ?: return null
        return value.takeIf { (KavaReflector.readField(it, "field_localId") as? Number)?.toLong() == id && host.sameAccount() }
    }
    fun get(id: Long): Item? = native(id)?.let {
        Item((KavaReflector.readField(it, "field_type") as Number).toInt(),
            (KavaReflector.readField(it, "field_favProto")?.let { proto -> KavaReflector.readField(proto, "o") } as? String).orEmpty().take(32768))
    }
    fun textContent(id: Long): String? {
        val value = native(id) ?: return null
        val xml = (KavaReflector.readField(value, "field_xml") as? String).orEmpty()
        check(xml.length <= 512 * 1024)
        return WeChatMessage.xmlTag(xml, "desc").ifBlank { WeChatMessage.xmlTag(xml, "title") }
    }
    private fun mediaPath(value: Any, maximum: Long = 100L * 1024 * 1024): String {
        val proto = KavaReflector.readField(value, "field_favProto") ?: return ""
        val data = KavaReflector.readField(proto, "f") as? List<*> ?: return ""
        if (data.isEmpty() || data.size > 256) return ""
        val entry = data.first() ?: return ""
        val path = HostReflection.invoke(filePath, null, entry) as? String ?: return ""
        if (path.isBlank() || path.length > 4096 ||
            (!File(path).isFile && HostReflection.invoke(exists, null, path) != true)) return ""
        return host.disk.materialize(path, "favorite", maximum) {
            HostReflection.invoke(vfs, null, path) as? java.io.InputStream
        }
    }
    data class VoiceSource(val path: String, val durationMillis: Int)
    fun voiceSource(id: Long, requestDownload: Boolean): VoiceSource? {
        val value = native(id) ?: return null
        if ((KavaReflector.readField(value, "field_type") as? Number)?.toInt() != 3) return null
        val proto = KavaReflector.readField(value, "field_favProto") ?: return null
        val data = KavaReflector.readField(proto, "f") as? List<*> ?: return null
        val entry = data.singleOrNull() ?: return null
        val path = mediaPath(value, 10L * 1024 * 1024)
        if (path.isBlank()) {
            if (requestDownload && host.sameAccount()) HostReflection.invoke(download, null, value, true)
            return null
        }
        // 3180 FavoriteVoiceDetailUI -> s2.Z divides rq0.y by 1000 for display.
        val millis = duration.getInt(entry).coerceAtLeast(1)
        return VoiceSource(path, millis)
    }
    fun previewPath(id: Long): String? = native(id)?.let(::mediaPath)?.takeIf { it.isNotBlank() }
    fun send(talker: String, content: String): Boolean {
        val id = content.toLongOrNull() ?: return false
        if (talker.isBlank() || talker.length > 512 || !host.sameAccount()) return false
        val value = native(id) ?: return false
        val type = (KavaReflector.readField(value, "field_type") as? Number)?.toInt() ?: return false
        if (type == 3) {
            val source = voiceSource(id, false) ?: return false
            return host.voices.send(talker, source.path, source.durationMillis)
        }
        HostReflection.invoke(send, null, host.application, talker, "", false, value, null)
        return true
    }
}

internal class ForwardEmojis(private val host: ForwardHost) {
    private val modern = host.profile == HostProfile.V8080_3220
    private val sender = PaymentEmojiSender(host.context, host.profile.versionCode(), host.loader)
    private val feature = host.targets.type("com.tencent.mm.feature.emoji.b0")
    private val manager = feature.getDeclaredMethod(if (modern) "Ij" else "fj").apply { isAccessible = true }
    private val lookup = host.targets.type(if (modern) "i82.h" else "b72.h").getDeclaredMethod("N", String::class.java).apply { isAccessible = true }
    fun send(talker: String, source: String) = host.sameAccount() && sender.send(talker, source)
    fun prepareMassSendPayload(source: String): ForwardEmojiPayload? {
        HostEnvironment.requireWorker()
        if (!host.sameAccount()) return null
        if (File(source).isFile) {
            // The native emoji manager must own the MD5 file before its mass-send protocol can read it.
            return null
        }
        if (!source.matches(MD5)) return null
        val current = HostReflection.invoke(manager, host.service(feature) ?: return null) ?: return null
        val info = HostReflection.invoke(lookup, current, source) ?: return null
        val size = (KavaReflector.readField(info, "field_size") as? Number)?.toInt() ?: return null
        if (size !in 1..10 * 1024 * 1024) return null
        return ForwardEmojiPayload(source, size,
            (KavaReflector.readField(info, "field_type") as? Number)?.toInt() ?: return null,
            (KavaReflector.readField(info, "field_content") as? String).orEmpty().take(32768))
    }
    companion object { private val MD5 = Regex("[a-fA-F0-9]{32}") }
}
