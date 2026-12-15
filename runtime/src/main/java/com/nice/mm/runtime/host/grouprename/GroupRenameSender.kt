package com.nice.mm.runtime.host.grouprename

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.payment.PaymentTextSender
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.lang.reflect.Modifier
import java.util.function.BooleanSupplier

/** Source text/@ and WXWebpageObject paths. Only the download and native handoff boundaries change. */
internal class GroupRenameSender(
    private val feature: FeatureContext,
    loader: ClassLoader,
    private val current: () -> Boolean,
    private val mentionName: (String, String) -> String,
) : AutoCloseable {
    private val profile = feature.requireHostCapability(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR)
    private val text = PaymentTextSender(feature, profile.versionCode(), loader)
    private val messageType = Class.forName("com.tencent.mm.opensdk.modelmsg.WXMediaMessage", false, loader)
    private val webType = Class.forName("com.tencent.mm.opensdk.modelmsg.WXWebpageObject", false, loader)
    private val messageConstructor = messageType.getDeclaredConstructor()
    private val webConstructor = webType.getDeclaredConstructor()
    private val send = Class.forName("com.tencent.mm.pluginsdk.model.app.k0", false, loader).getDeclaredMethod(
        if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "F" else "D",
        messageType, String::class.java, String::class.java, String::class.java, Integer.TYPE, String::class.java,
    ).also { check(Modifier.isStatic(it.modifiers) && it.returnType == Integer.TYPE); it.isAccessible = true }
    private val mediaObject = messageType.getField("mediaObject")
    private val titleField = messageType.getField("title")
    private val descriptionField = messageType.getField("description")
    private val thumbField = messageType.getField("thumbData")
    private val urlField = webType.getField("webpageUrl")
    private val lock = Any()
    @Volatile private var closed = false
    private var connection: HttpURLConnection? = null
    private fun active() = !closed && feature.isActive && current()

    fun sendText(room: String, value: String) {
        HostEnvironment.requireWorker()
        if (value.isBlank() || !active()) return
        val parsed = GroupRenameText.parseAt(value) { id -> mentionName(room, id) }
        val content = parsed?.content ?: value
        val ids = parsed?.members.orEmpty()
        val sent = try { text.sendTextWithAtList(room, content, ids, BooleanSupplier(::active)) }
        catch (failure: Exception) { feature.report(failure); false }
        if (!sent && parsed?.content?.isNotBlank() == true && active()) {
            text.sendText(room, parsed.content, BooleanSupplier(::active))
        }
    }
    fun sendCard(room: String, title: String, description: String, avatarUrl: String) {
        HostEnvironment.requireWorker()
        if ((title.isBlank() && description.isBlank()) || !active()) return
        val thumbnail = download(avatarUrl)
        if (!active()) return
        val sent = try {
            val web = webConstructor.newInstance()
            urlField.set(web, avatarUrl)
            val message = messageConstructor.newInstance()
            mediaObject.set(message, web)
            titleField.set(message, title)
            descriptionField.set(message, description)
            thumbField.set(message, thumbnail)
            if (!active()) return
            val result = HostReflection.invoke(send, null, message, "wx4310bbd51be7d979", "WeChat", room, 2,
                "Nice_media_" + System.currentTimeMillis())
            result !is Number || result.toInt() >= 0
        } catch (failure: Exception) {
            feature.report(failure)
            false
        }
        if (!sent && active()) {
            text.sendText(room, listOf(title, description).filter(String::isNotBlank).joinToString("\n"), BooleanSupplier(::active))
        }
    }

    private fun download(url: String): ByteArray? {
        if (url.isBlank() || !active()) return null
        return try {
            val next = URL(url).openConnection() as HttpURLConnection
            next.connectTimeout = 1200; next.readTimeout = 1200; next.requestMethod = "GET"
            synchronized(lock) { if (closed) return null; connection = next }
            try {
                if (next.contentLengthLong > MAX_THUMBNAIL) return null
                next.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (active()) {
                        val count = input.read(buffer)
                        if (count < 0) return@use output.toByteArray()
                        if (output.size() + count > MAX_THUMBNAIL) return@use null
                        output.write(buffer, 0, count)
                    }
                    null
                }
            } finally {
                try { next.disconnect() } finally { synchronized(lock) { if (connection === next) connection = null } }
            }
        } catch (failure: Exception) {
            // Source intentionally treats a missing avatar as a thumbnail-free card, not a failed notice.
            null
        }
    }
    override fun close() {
        closed = true
        synchronized(lock) { connection }.let { it?.disconnect() }
    }
    companion object { const val MAX_THUMBNAIL = 256 * 1024 }
}
