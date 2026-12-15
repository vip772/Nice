package com.nice.mm.runtime.host.message

import android.app.Application
import android.content.Context
import android.content.Intent
import com.nice.mm.runtime.host.monet.MonetUiTheme
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.host.payment.PaymentTextSender
import com.nice.mm.runtime.host.payment.PaymentXmlSender
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/** One view-only snapshot and one outstanding UI session; content never enters persisted settings. */
internal class MessageContentBridge(
    private val context: FeatureContext,
    private val application: Application,
    private val resources: MessageResources,
) : AutoCloseable {
    private val hostSession = Binder()
    private val profile = context.hostProfile().also { require(it.recognized()) }
    private val textSender = PaymentTextSender(context, profile.versionCode(), application.classLoader)
    private val xmlSender = PaymentXmlSender(context, profile.versionCode(), application.classLoader)
    private val selfMethod = Class.forName(
        if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "w41.z1" else "b41.y1",
        false, application.classLoader,
    ).getDeclaredMethod("u").apply {
        require(java.lang.reflect.Modifier.isStatic(modifiers) && returnType == String::class.java)
        isAccessible = true
    }
    private val account = (HostReflection.invoke(selfMethod, null) as? String).orEmpty()
    private var dismiss: ResultReceiver? = null
    @Volatile private var token: Any? = null
    private val pendingSend = AtomicBoolean()
    private val content = context.cache<String, Bundle>()
    private var snapshot: Bundle? = null
    private fun releaseSnapshot() { snapshot = null; content.remove("snapshot") }
    @Volatile private var closed = false

    fun selfId(): String = account

    private fun sameAccount(): Boolean {
        val current = HostReflection.invoke(selfMethod, null) as? String
        if (account.isBlank() || current != account) {
            context.requestReinstallation()
            return false
        }
        return true
    }

    fun show(source: Context, talker: String, title: String, raw: String, initial: String, mentions: List<String>) {
        if (closed || !context.isActive()) return
        if (raw.length > 512 * 1024 || initial.length > 1024 * 1024 || mentions.size > 256 || mentions.any { it.length > 512 }) {
            android.widget.Toast.makeText(source, "消息内容超出详情容量", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        releaseSnapshot()
        runCatching { dismiss?.send(0, null) }
        dismiss = null
        val generation = Any()
        token = generation
        snapshot = Bundle().apply {
            putString("title", title.take(256).ifBlank { "消息详情" })
            putString("raw", raw)
            putString("initial", initial)
            putStringArrayList("mentions", ArrayList(mentions))
        }
        val expireKey = "message-content-expire"
        val weight = 4096L + 2L * (raw.length + initial.length) + mentions.sumOf { 2L * it.length + 64L }
        try { content.put("snapshot", snapshot!!, weight) } catch (failure: Exception) {
            token = null; releaseSnapshot(); resources.cancel(expireKey); context.report(failure)
            android.widget.Toast.makeText(source, "消息详情容量暂不可用", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val owner = WeakReference(this)
        if (!resources.postDelayed(expireKey, 10_000) {
            if (token === generation && snapshot != null) { token = null; releaseSnapshot() }
        }) { token = null; releaseSnapshot(); return }
        val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val bridge = owner.get() ?: return
                if (bridge.closed || !bridge.context.isActive() || bridge.token !== generation) {
                    data?.getParcelable<ResultReceiver>("reply")?.send(-1, null)
                    return
                }
                when (code) {
                    0 -> {
                        bridge.token = null; bridge.releaseSnapshot(); bridge.dismiss = null
                        bridge.resources.cancel("message-content-expire")
                    }
                    1 -> {
                        val reply = data?.getParcelable<ResultReceiver>("reply") ?: return
                        data.getParcelable<ResultReceiver>("dismiss")?.let { bridge.dismiss = it }
                        val value = bridge.snapshot ?: return
                        // Chunks keep each Binder transaction well under its native limit.
                        val text = value.getString("initial").orEmpty()
                        val original = value.getString("raw").orEmpty()
                        val count = maxOf((text.length + 32767) / 32768, (original.length + 32767) / 32768, 1)
                        val index = data.getInt("index", 0)
                        if (index !in 0 until count) { reply.send(-1, null); return }
                        // Pull one chunk at a time. A burst of large oneway transactions can exhaust
                        // the receiving process Binder buffer even when each parcel is small.
                        reply.send(1, Bundle().apply {
                            putInt("index", index); putInt("count", count)
                            putString("initial", text.substring((index * 32768).coerceAtMost(text.length), ((index + 1) * 32768).coerceAtMost(text.length)))
                            putString("raw", original.substring((index * 32768).coerceAtMost(original.length), ((index + 1) * 32768).coerceAtMost(original.length)))
                            if (index == 0) { putString("title", value.getString("title")); putStringArrayList("mentions", value.getStringArrayList("mentions")) }
                        })
                        if (index == count - 1) {
                            bridge.releaseSnapshot()
                            bridge.resources.cancel("message-content-expire")
                        }
                    }
                    2 -> {
                        val reply = data?.getParcelable<ResultReceiver>("reply") ?: return
                        val payload = data.getString("text").orEmpty().trim()
                        if (payload.isBlank() || payload.length > 32768 || talker.isBlank()) {
                            reply.send(0, null); return
                        }
                        if (!bridge.pendingSend.compareAndSet(false, true)) { reply.send(0, null); return }
                        try {
                            bridge.resources.execute {
                                val sent = runCatching {
                                    if (bridge.closed || bridge.token !== generation || !bridge.context.isActive() || !bridge.sameAccount()) false
                                    else if (payload.contains("<appmsg", true) && payload.contains("</appmsg>", true)) bridge.xmlSender.sendXml(talker, payload)
                                    else if (payload.startsWith("<") && payload.endsWith(">")) false
                                    else bridge.textSender.sendText(talker, payload)
                                }.getOrElse { bridge.context.report(it); false }
                                bridge.pendingSend.set(false)
                                if (bridge.token === generation && !bridge.closed && bridge.context.isActive()) {
                                    // ResultReceiver is oneway: no main-thread rendezvous is required.
                                    reply.send(if (sent) 1 else 0, null)
                                }
                            }
                        } catch (failure: RuntimeException) {
                            bridge.pendingSend.set(false)
                            bridge.context.report(failure)
                            reply.send(0, null)
                        }
                    }
                }
            }
        }
        try {
            source.startActivity(MonetUiTheme.attach(Intent().setClassName("com.nice.mm", "com.nice.mm.MessageDetailsActivity")
                .putExtras(Bundle().apply { putBinder("com.nice.mm.HOST_SESSION", hostSession) })
                .putExtra("details", ReceiverTransport.remote(receiver))
                .addFlags(if (source is android.app.Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK)))
        } catch (failure: RuntimeException) {
            token = null; releaseSnapshot(); resources.cancel(expireKey); context.report(failure)
        }
    }

    override fun close() {
        closed = true; token = null; releaseSnapshot()
        resources.cancel("message-content-expire")
        try { dismiss?.send(0, null) } finally { dismiss = null }
    }
}
