package com.nice.mm.runtime.host.voice

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.os.Looper
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.VoiceToTextSettings as S
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import java.util.WeakHashMap


/** pl/dev incoming voice -> native TransformComponent, with Nice ownership and explicit scope. */
class VoiceToTextRuntime private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private class Bridge(private val loader: ClassLoader) {
        private fun type(name: String) = Class.forName(name, false, loader)
        private fun method(owner: String, name: String, vararg args: Class<*>) =
            HostReflection.findMethod(type(owner), name, *args)
        val native = type("com.tencent.mm.storage.e9")
        val holder = type("com.tencent.mm.ui.chatting.viewitems.h0")
        val chat = type("gk5.d")
        val wrapper = type("am5.d")
        val binding = method("com.tencent.mm.ui.chatting.viewitems.bq", "n", holder, chat, wrapper, String::class.java)
        val wrapperData = HostReflection.findField(wrapper, "d")
        val wrappedMessage = HostReflection.findField(type("hn5.a"), "b")
        val root = HostReflection.findField(holder, "convertView")
        val msgId = method("im.c8", "getMsgId")
        val send = method("im.c8", "z0")
        val converted = method("com.tencent.mm.storage.e9", "Z1")
        val downloaded = method("com.tencent.mm.ui.chatting.viewitems.nq", "o", native)
        val talker = HostReflection.findField(native, "field_talker")
        val manager = HostReflection.findField(chat, "c")
        val getComponent = method("com.tencent.mm.ui.chatting.manager.c", "a", Class::class.java)
        val api = type("ak5.l2")
        val queued = method("com.tencent.mm.ui.chatting.component.vo", "y0", Long::class.javaPrimitiveType!!)
        val convert = method("com.tencent.mm.ui.chatting.component.vo", "b", native,
            Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
        val self = method("b41.y1", "u")
        init {
            check(binding.returnType == Void.TYPE && !Modifier.isStatic(binding.modifiers))
            check(msgId.returnType == Long::class.javaPrimitiveType && send.returnType == Int::class.javaPrimitiveType)
            check(converted.returnType == Boolean::class.javaPrimitiveType && queued.returnType == Boolean::class.javaPrimitiveType)
            check(Modifier.isStatic(downloaded.modifiers) && downloaded.returnType == Boolean::class.javaPrimitiveType)
            check(convert.returnType == Void.TYPE && !Modifier.isStatic(convert.modifiers))
            check(Modifier.isStatic(self.modifiers) && self.returnType == String::class.java)
        }
    }
    private data class Candidate(val root: WeakReference<View>, val chat: Any, val message: Any, val id: Long)
    private val bridge = Bridge(application.classLoader)
    private val account = (HostReflection.invoke(bridge.self, null) as? String)
        ?.takeIf(String::isNotBlank) ?: throw HostNotReadyException()
    private val chats = feature.setting(S.CHATS).split('|').filter(String::isNotEmpty).toHashSet()
    private val gate = VoiceToTextGate()
    private val queue = ArrayDeque<Candidate>()
    // Only roots in the 16-entry pending queue need rebind tracking; unrelated rows never accumulate.
    private val boundIds = WeakHashMap<View, Long>()
    private val main = VoiceMainQueue(feature, ::active)
    private var draining = false
    private var reported = false
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private fun active() = !closed && feature.isActive
    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (HostReflection.invoke(bridge.self, null) == account) return true
        feature.requestReinstallation()
        return false
    }
    private fun start() {
        feature.cache<String, Any>(this).put("state", this, S.STATE_BYTES)
        feature.modify(bridge.binding) { call ->
            val result = call.proceed()
            if (active() && Looper.myLooper() == Looper.getMainLooper()) {
                try { bound(call) } catch (error: Exception) { report(error) }
            }
            result
        }
    }
    private fun bound(call: FeatureInvocation) {
        val root = bridge.root.get(call.argument(0)) as? View ?: return
        val data = bridge.wrapperData.get(call.argument(2)) ?: return
        val message = bridge.wrappedMessage.get(data) ?: return
        val id = (HostReflection.invoke(bridge.msgId, message) as? Number)?.toLong() ?: return
        if (boundIds.containsKey(root)) boundIds[root] = id
        val chat = call.argument(1) ?: return
        val talker = bridge.talker.get(message) as? String ?: return
        if (talker !in chats || (HostReflection.invoke(bridge.send, message) as? Number)?.toInt() != 0 ||
            HostReflection.invoke(bridge.converted, message) == true || !sameAccount() || !gate.offer(id)) return
        boundIds[root] = id
        queue.addLast(Candidate(WeakReference(root), chat, message, id))
        if (!draining) {
            draining = true
            if (!main.post("drain", 350, ::drain)) clearPending()
        }
    }
    @Suppress("DEPRECATION")
    private fun drain() {
        val item = queue.pollFirst()
        if (!active() || item == null) { clearPending(); return }
        try {
            val root = item.root.get()
            if (root == null || boundIds[root] != item.id || !root.isAttachedToWindow ||
                !root.isShown || !root.hasWindowFocus()) { gate.release(item.id); return }
            val online = (application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
                ?.activeNetworkInfo?.isConnected == true
            if (!online || !sameAccount()) { gate.release(item.id); return }
            if (HostReflection.invoke(bridge.converted, item.message) == true) return
            if (HostReflection.invoke(bridge.downloaded, null, item.message) != true) { gate.release(item.id); return }
            val manager = bridge.manager.get(item.chat) ?: run { gate.release(item.id); return }
            val component = HostReflection.invoke(bridge.getComponent, manager, bridge.api)
                ?: run { gate.release(item.id); return }
            if (HostReflection.invoke(bridge.queued, component, item.id) == true) return
            // Same native request arguments as pl and the host long-press conversion action.
            if (active()) HostReflection.invoke(bridge.convert, component, item.message, true, 0, 0, 0)
        } catch (error: Exception) { report(error) }
        finally {
            item.root.get()?.let { if (boundIds[it] == item.id) boundIds.remove(it) }
            gate.finish(item.id)
            if (active() && queue.isNotEmpty()) {
                if (!main.post("drain", 500, ::drain)) clearPending()
            } else draining = false
        }
    }
    private fun clearPending() {
        queue.clear(); boundIds.clear(); gate.clearPending(); draining = false
    }
    private fun report(error: Throwable) {
        if (!reported) { reported = true; feature.report(error) }
    }
    override fun close() {
        closed = true
        main.stop()
        if (!cleaned) main.cleanup {
            clearPending()
            gate.clear()
            chats.clear()
            cleaned = true
        }
    }
    override fun cleanupComplete() = cleaned && main.idle()
    companion object {
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            val runtime = VoiceToTextRuntime(feature, application)
            feature.own(runtime)
            runtime.start()
        }
    }
}
