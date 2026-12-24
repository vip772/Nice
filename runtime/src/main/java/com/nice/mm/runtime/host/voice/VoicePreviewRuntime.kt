package com.nice.mm.runtime.host.voice

import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoicePreviewSettings as S
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings as T
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.ForwardPickerProtocol as P
import com.nice.mm.runtime.config.VoicePlaybackInfo
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.ForwardContact
import com.nice.mm.runtime.host.forward.ForwardContacts
import com.nice.mm.runtime.host.forward.ForwardHost
import com.nice.mm.runtime.host.forward.ForwardSendPolicy
import com.nice.mm.runtime.host.forward.VoiceTransferContacts
import com.nice.mm.runtime.host.forward.VoiceTransferFiles
import com.nice.mm.runtime.host.forward.ForwardUi
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import me.yun.silk.SilkCodec


/** Each entry owns one player, worker slot and optional explicit save/forward session. */
class VoicePreviewRuntime private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private data class Binding(val message: Any, val activity: WeakReference<Activity>, val id: Long)
    private data class Prepared(val file: File, val bytes: Long, val modified: Long, val info: VoicePlaybackInfo) {
        fun unchanged() = file.isFile && file.length() == bytes && file.lastModified() == modified
    }
    private data class Result(val status: String, val info: VoicePlaybackInfo, val original: Prepared? = null)
    private class Operation(val message: Any, val activity: WeakReference<Activity>, val id: Long) {
        val active = AtomicBoolean(true)
        val audio = AtomicReference<ParcelFileDescriptor?>()
        val publishing = AtomicBoolean()
        val disposing = AtomicBoolean()
        val stop = CountDownLatch(1)
        // These fields only change on the main thread. Action work captures the immutable source.
        var prepared: Prepared? = null
        var picking = false
        var task: Future<*>? = null
    }
    private val loader = application.classLoader
    private val profile = voiceProfile(feature)
    private val modern = profile == HostProfile.V8080_3220
    private val account = VoiceAccount.capture(loader, profile)
    private val source = VoicePreviewSource(loader, profile)
    private val tag = Class.forName(if (modern) "com.tencent.mm.ui.chatting.viewitems.ws"
        else "com.tencent.mm.ui.chatting.viewitems.ps", false, loader)
    private val ui = ForwardUi(feature, application)
    private val main = VoiceMainQueue(feature, ::active, ::retryClosedPlayback)
    private val busy = AtomicBoolean()
    @Volatile private var cleanupToken: WeakReference<HostRecoverySignals>? = null
    private val cleanupRetry = AtomicBoolean()
    private var menuItem = WeakReference<MenuItem>(null)
    private var menuGroup = 0
    private var binding: Binding? = null
    private val operation = AtomicReference<Operation?>()
    private val exports = VoiceTransferFiles(feature, application) { operation.get()?.let(::valid) == true }
    @Volatile private var forwarding: ForwardHost? = null
    private val audio = VoicePlaybackAudio(File(application.cacheDir, "nice_voice_preview/${feature.id()}"), SilkCodec::open)
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false
    private var dialog: ForwardUi.DialogHandle? = null
    // Panel handoffs belong to the menu owner. Direct players belong to the tap owner.
    private val direct = if (feature.id() == T.ID) TapVoiceLoader(feature, main, source, audio,
        ::directCurrent, ::playDirect, ::retryClosedPlayback) else null
    private var nativeRetry: View? = null
    private val placement = FloatingVoiceView.Placement()
    @Volatile private var floatingStyle: String? =
        if (direct != null && feature.setting(T.FLOATING)) feature.setting(T.STYLE) else null
    @Volatile private var floating: FloatingVoiceHost? = null
    @Volatile private var pendingFloat: Pair<WeakReference<Activity>, Messenger>? = null
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) { floating?.resume(activity) }
        override fun onActivityPaused(activity: Activity) {
            direct?.cancel(activity)
            floating?.pause(activity)
        }
        override fun onActivityStopped(activity: Activity) { floating?.stopped() }
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) {
            if (!active()) return
            direct?.cancel(activity)
            floating?.destroyed(activity)
            if (pendingFloat?.first?.get() === activity) discardOffer()
            if (binding?.activity?.get() === activity) { binding = null; menuItem.clear() }
            operation.get()?.takeIf { it.activity.get() === activity }?.let { dismiss(it, true) }
        }
    }
    private fun active() = !closed && feature.isActive
    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (account.isCurrent()) return true
        feature.requestReinstallation()
        return false
    }
    private fun start() {
        val takeover = feature.id() == T.ID
        // Close in dependency order and own the runtime even if cache admission is rejected.
        val cache = feature.cache<String, Any>(this)
        feature.own(this)
        cache.put("state", this, if (takeover) T.STATE_BYTES else S.STATE_BYTES)
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        val tagMessage = tag.getDeclaredMethod("c").apply {
            check(returnType == source.native && !Modifier.isStatic(modifiers))
            isAccessible = true
        }
        if (takeover) { installTap(tagMessage); return }
        val create = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader).getDeclaredMethod(
            "a", Class.forName(if (modern) "ak5.h4" else "kj5.i4", false, loader),
            View::class.java, ContextMenu.ContextMenuInfo::class.java)
        val click = Class.forName("com.tencent.mm.ui.chatting.viewitems.r0", false, loader).getDeclaredMethod(
            "onMMMenuItemSelected", MenuItem::class.java, Int::class.javaPrimitiveType!!)
        check(listOf(create, click).all { it.returnType == Void.TYPE && !Modifier.isStatic(it.modifiers) })
        feature.modify(create) { call ->
            val result = call.proceed()
            if (active() && Looper.myLooper() == Looper.getMainLooper()) {
                try { add(call.argument(0) as? Menu, call.argument(1) as? View, tagMessage) }
                catch (error: Exception) { feature.report(error) }
            }
            result
        }
        feature.modify(click) { call ->
            val item = call.argument(0) as? MenuItem
            val selected = if (active() && item?.itemId == MENU_ID &&
                (item === menuItem.get() || item.groupId == menuGroup)) binding else null
            // pl observes this action without consuming native selection cleanup.
            val result = call.proceed()
            if (selected != null && sameAccount()) {
                binding = null; menuItem.clear()
                main.post("open") { open(selected) }
            }
            result
        }
    }
    private fun installTap(tagMessage: java.lang.reflect.Method) {
        val chat = Class.forName(if (modern) "wk5.d" else "gk5.d", false, loader)
        val owners = if (modern) listOf("gq", "nq") else listOf("bq", "iq")
        val targets = owners.map { name ->
            Class.forName("com.tencent.mm.ui.chatting.viewitems.$name", false, loader)
                .getDeclaredMethod("T", View::class.java, chat, source.native).also {
                    check(it.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers))
                    it.isAccessible = true
                }
        }
        for (target in targets) feature.modify(target) { call ->
            val handled = if (!active() || previewOwner.get()?.active() != true ||
                Looper.myLooper() != Looper.getMainLooper()) false else try {
                val view = call.argument(0) as? View
                val native = call.argument(2)
                val activity = view?.takeIf { tag.isInstance(it.tag) }?.let(::activity)
                when {
                    activity == null || view === nativeRetry || native == null || !source.voice(native) -> false
                    floatingStyle == null -> open(Binding(native, WeakReference(activity), source.messageId(native)))
                    else -> {
                        val id = source.messageId(native)
                        val row = WeakReference(view)
                        val receiver = WeakReference(call.receiver())
                        val chatContext = WeakReference(call.argument(1))
                        // The invocation is synchronous. Only retry the original method for the same live row.
                        loadDirect(activity, native, id) retry@{
                            val original = receiver.get() ?: return@retry
                            val context = chatContext.get() ?: return@retry
                            val button = row.get()?.takeIf { it.isAttachedToWindow } ?: return@retry
                            try {
                                val value = button.tag?.takeIf(tag::isInstance) ?: return@retry
                                val bound = HostReflection.invoke(tagMessage, value) ?: return@retry
                                if (!source.voice(bound) || source.messageId(bound) != id || !directCurrent()) return@retry
                                nativeRetry = button
                                HostReflection.invoke(target, original, button, context, native)
                            } catch (failure: Exception) { feature.report(failure) }
                            finally { nativeRetry = null }
                        }
                    }
                }
            } catch (error: Exception) {
                feature.report(error)
                false
            }
            // Both native T wrappers return true. A rejected tap proceeds synchronously once.
            if (handled) true else call.proceed()
        }
    }

    private fun directCurrent() = floatingStyle != null && tapOwner.get() === this &&
        previewOwner.get()?.active() == true && sameAccount()

    private fun loadDirect(activity: Activity, message: Any, id: Long, fallback: () -> Unit): Boolean {
        val owner = previewOwner.get() ?: return false
        if (!directCurrent() || busy.get() || operation.get()?.publishing?.get() == true) return false
        operation.get()?.let {
            if (!releaseAudio(it)) return false
            dismiss(it, true)
        }
        owner.discardOffer()
        owner.floating?.close()
        floating?.close()
        if (owner.floating != null || floating != null) return false
        return direct?.load(activity, message, id, fallback) == true
    }

    private fun playDirect(activity: Activity, player: MediaPlayer, duration: Int): Boolean {
        val host = FloatingVoiceHost(null, main, previewOwner.get()?.placement ?: placement,
            ::directCurrent, feature::reportCleanup, { if (floating === it) floating = null }, player)
        floating = host
        return host.play(activity, floatingStyle ?: T.ICON, duration)
    }

    private fun stopDirect() {
        direct?.cancel()
        floating?.close()
    }

    private fun add(menu: Menu?, row: View?, tagMessage: java.lang.reflect.Method) {
        binding = null; menuItem.clear()
        if (menu == null || row == null || menu.size() > 64 || !sameAccount()) return
        val value = row.tag ?: return
        val message = when {
            tag.isInstance(value) -> HostReflection.invoke(tagMessage, value)?.takeIf(source::voice)
            !modern -> source.resolveTag(value) // Preserve older alternate row wrappers.
            else -> null
        } ?: return
        val activity = activity(row) ?: return
        val group = if (menu.size() > 0) menu.getItem(0).groupId else 0
        val item = menu.findItem(MENU_ID) ?: run {
            var icon = 0
            for (name in arrayOf("icons_filled_play", "icons_filled_volume_up")) {
                for (type in arrayOf("raw", "drawable")) {
                    icon = row.resources.getIdentifier(name, type, row.context.packageName)
                    if (icon != 0) break
                }
                if (icon != 0) break
            }
            val native = if (icon != 0) menu.javaClass.methods.firstOrNull { method ->
                method.name == "c" && method.returnType == MenuItem::class.java && method.parameterTypes.contentEquals(arrayOf(
                    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    CharSequence::class.java, Int::class.javaPrimitiveType))
            } else null
            if (native != null) {
                HostReflection.invoke(native, menu, group, MENU_ID, 0, MENU_TITLE, icon)
                menu.findItem(MENU_ID)
            } else menu.add(group, MENU_ID, 0, MENU_TITLE).also { if (icon != 0) it.setIcon(icon) }
        } ?: return
        menuItem = WeakReference(item); menuGroup = item.groupId
        binding = Binding(message, WeakReference(activity), source.messageId(message))
    }
    private fun activity(row: View): Activity? {
        var context = row.context
        while (context is ContextWrapper && context !is Activity) {
            val next = context.baseContext
            if (next === context) return null
            context = next
        }
        return (context as? Activity)?.takeUnless { it.isDestroyed || it.isFinishing }
    }
    private fun open(selected: Binding): Boolean {
        if (direct != null) {
            stopDirect()
            if (!direct.clean()) return false
        }
        if (!sameAccount() || busy.get() || operation.get()?.publishing?.get() == true) return false
        val activity = selected.activity.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return false
        val message = selected.message.takeIf { source.messageId(it) == selected.id && source.voice(it) } ?: return false
        val previous = operation.get()
        if (previous != null) {
            if (!releaseAudio(previous)) return false
            dismiss(previous, true)
        }
        val next = Operation(message, WeakReference(activity), selected.id)
        operation.set(next)
        try {
            dialog = ui.showVoicePreview(activity, onAction = { action ->
                when (action) {
                    P.VOICE_PREVIEW -> prepare(next)
                    P.SAVE_PLAYBACK -> save(next)
                    P.FORWARD_PLAYBACK -> pick(next)
                    else -> Unit
                }
            }, onFloat = { data ->
                if (valid(next) && next.prepared != null && !busy.get() && !next.picking) {
                    live(next)?.let { previewOwner.get()?.offer(it, data) }
                }
            }, onDismiss = { dismiss(next, false) })
            tapOwner.get()?.stopDirect()
            previewOwner.get()?.let { it.discardOffer(); it.floating?.close() }
        } catch (error: RuntimeException) {
            dismiss(next, false)
            throw error
        }
        return true
    }
    @Suppress("DEPRECATION")
    private fun offer(activity: Activity, data: Bundle) {
        val control = data.getParcelable<Messenger>(P.FLOAT_CONTROL) ?: return
        discardOffer()
        pendingFloat = WeakReference(activity) to control
        if (floatingStyle != null) acceptOffer()
        // A just-committed setting may reach the host after the user returns. The next config
        // notification can finish this handoff. Bound it by the sender's handshake deadline.
        else if (!main.post("float-expiry", P.FLOAT_TIMEOUT_MS, ::discardOffer)) discardOffer()
    }

    private fun discardOffer() {
        val control = pendingFloat?.second ?: return
        pendingFloat = null
        main.cancel("float-expiry")
        try { control.send(Message.obtain(null, P.FLOAT_CLOSE)) } catch (_: RemoteException) { }
    }

    private fun acceptOffer() {
        val (window, control) = pendingFloat ?: return
        val style = floatingStyle ?: return
        val activity = window.get()
        val tap = tapOwner
        if (activity == null || !sameAccount() || tap.get()?.active() != true) { discardOffer(); return }
        floating?.close()
        tap.get()?.stopDirect()
        if (floating != null || tap.get()?.floating != null) { discardOffer(); return }
        main.cancel("float-expiry")
        pendingFloat = null
        val host = FloatingVoiceHost(control, main, placement,
            { floatingStyle != null && sameAccount() && tap.get()?.active() == true }, feature::report,
            { ended -> if (floating === ended) floating = null })
        floating = host
        host.start(activity, style)
    }

    private fun setFloatingStyle(style: String?) {
        if (!active() || (floatingStyle == style && pendingFloat == null)) return
        floatingStyle = style
        if (floating == null && pendingFloat == null && (style != null || direct?.clean() != false)) return
        val posted = main.post("float-settings") {
            val latest = floatingStyle
            if (latest == null) direct?.cancel()
            floating?.restyle(latest)
            if (latest == null) discardOffer() else acceptOffer()
        }
        if (!posted && active()) feature.requestReinstallation()
    }

    private fun dismiss(next: Operation, closeWindow: Boolean) {
        next.active.set(false)
        next.stop.countDown()
        next.prepared = null
        if (operation.get() !== next) return
        val handle = dialog
        dialog = null
        next.task?.cancel(true)
        next.task = null
        try { if (closeWindow) handle?.close() }
        finally {
            if (!closed) {
                releaseAudio(next)
                forgetRetired(next)
            }
        }
    }
    private fun forgetRetired(next: Operation) {
        if (!next.active.get() && !busy.get() && !next.publishing.get() && !next.disposing.get() &&
            next.audio.get() == null)
            operation.compareAndSet(next, null)
    }
    private fun valid(next: Operation) = active() && next.active.get() && operation.get() === next && sameAccount()
    private fun prepare(next: Operation) {
        if (!valid(next) || next.picking || next.publishing.get() || !busy.compareAndSet(false, true)) return
        next.prepared = null
        if (!releaseAudio(next)) {
            busy.set(false)
            dialog?.voiceState(false, "语音预览清理失败，请关闭后重新打开")
            return
        }
        var result: Result? = null
        try {
            dialog?.voiceState(true, "正在准备语音预览…")
            next.task = feature.submit({ result = prepareAudio(next) }, {
                try {
                    val ready = result
                    if (ready != null) publish(next, ready) else {
                        try { releaseAudio(next) }
                        finally { busy.set(false); forgetRetired(next) }
                    }
                } finally { retryClosedPlayback() }
            })
        } catch (error: Exception) {
            busy.set(false)
            feature.report(error)
            dialog?.voiceState(false, "语音准备任务未能启动，请关闭后重新打开")
        }
    }
    private fun prepareAudio(next: Operation): Result? {
        var info = VoicePlaybackInfo()
        try {
            HostEnvironment.requireWorker()
            fun current() = valid(next) && !Thread.currentThread().isInterrupted
            if (!current()) return null
            if (source.messageId(next.message) != next.id) return Result("语音消息已变化，请关闭后重试", info)
            audio.cleanup()
            val input = source.playback(next.message, account.id)
            info = input.info
            val file = input.file ?: return Result(input.status, info)
            val modified = file.lastModified()
            next.audio.set(audio.prepare(file, ::current) { facts ->
                info = info.copy(format = facts.format, actualMs = facts.duration, sampleRate = facts.sampleRate)
            })
            return Result("", info, Prepared(file, input.info.bytes, modified, info))
        } catch (error: VoicePlaybackAudio.Unavailable) {
            return Result(error.note, info)
        } catch (error: LinkageError) {
            feature.report(error)
            return Result("语音解码组件不可用", info)
        } catch (error: IOException) {
            if (!valid(next)) return null
            feature.report(error)
            return Result("无法读取或准备本地语音文件", info)
        } catch (error: Exception) {
            if (!valid(next)) return null
            feature.report(error)
            return Result("无法读取语音消息或准备播放器", info)
        } finally {
            // Binder forwards the read-only descriptor; the temporary pathname is no longer needed.
            try { audio.cleanup() } catch (error: Exception) { feature.reportCleanup(error) }
        }
    }
    private fun publish(next: Operation, result: Result) {
        next.publishing.set(true)
        busy.set(false) // The task slot has exited before any app reply enables another action.
        val posted = try {
            valid(next) && main.post("audio") {
                try {
                    next.task = null
                    releaseAudio(next) { fd ->
                        if (valid(next)) {
                            if (fd != null) next.prepared = result.original
                            next.publishing.set(false)
                            dialog?.voiceState(false, result.status, fd, result.info.actualMs, result.info)
                        }
                    }
                } finally {
                    next.publishing.set(false)
                    forgetRetired(next)
                }
            }
        } catch (error: Exception) {
            feature.report(error)
            false
        }
        if (!posted) {
            releaseAudio(next)
            next.publishing.set(false)
            forgetRetired(next)
        }
    }
    private fun original(next: Operation, prepared: Prepared): File {
        check(valid(next) && source.messageId(next.message) == next.id)
        val current = source.playback(next.message, account.id)
        check(current.file == prepared.file && prepared.unchanged()) { "Prepared voice source changed" }
        return prepared.file
    }

    private fun save(next: Operation) {
        val prepared = next.prepared ?: return
        if (next.picking) return
        perform(next, "语音保存失败，请重新打开后再试") {
            val input = original(next, prepared)
            val mp3 = exports.savePlayback(input, prepared.info.format)
            check(audio.verifyMp3(mp3)) { "Voice export not MP3" }
            val target = exports.exportPlayback(mp3) { prepared.unchanged() }
            val reply: () -> Unit = { dialog?.voiceState(false, "", savedPath = target.path) }
            reply
        }
    }

    private fun pick(next: Operation) {
        val prepared = next.prepared ?: return
        if (next.picking) return
        perform(next, "无法加载转发对象，请稍后再试") {
            original(next, prepared)
            val rows = feature.withCapability(HostDomains.DIRECTORY) { directory ->
                val host = forwarding ?: ForwardHost(feature, application, initializeDisk = false,
                    borrowedDirectory = directory).also { forwarding = it }
                host.withBorrowedDirectory(directory) {
                    // Resolve and admit native submission before accepting a recipient selection.
                    host.voices
                    host.main
                    host.disk
                    ForwardContacts(host).use { VoiceTransferContacts.load(host, it) }
                }
            }
            val reply: () -> Unit = { showPicker(next, prepared, rows) }
            reply
        }
    }

    private fun showPicker(next: Operation, prepared: Prepared, rows: VoiceTransferContacts.Snapshot) {
        if (rows.contacts.isEmpty()) { dialog?.voiceState(false, "没有可用的转发对象"); return }
        val page = live(next) ?: return dismiss(next, true)
        val previous = dialog ?: return
        next.picking = true
        previous.transition {
            dialog = ui.showVoiceContacts(page, rows, { targets -> send(next, prepared, targets) },
                { dismiss(next, false) }, title = "N转发")
        }
    }

    private fun send(next: Operation, prepared: Prepared, targets: List<ForwardContact>) {
        if (!valid(next) || !next.picking || targets.isEmpty()) return
        val page = live(next) ?: return dismiss(next, true)
        val previous = dialog ?: return
        try { previous.transition { dialog = ui.showLoading(page, { dismiss(next, false) }, "N转发", "正在转发语音…") } }
        catch (error: RuntimeException) {
            feature.report(error)
            actionFailure(next, "无法打开转发页面")
            return
        }
        perform(next, "语音转发失败，请重试") {
            val input = original(next, prepared)
            val file = exports.forwardPlayback(input, prepared.info.format)
            val silk = file != input || prepared.info.format == "SILK"
            val host = checkNotNull(forwarding)
            val duration = prepared.info.actualMs.takeIf { it > 0 } ?: prepared.info.declaredMs
            var accepted = 0
            for ((index, target) in targets.withIndex()) {
                if (!valid(next) || Thread.currentThread().isInterrupted || !prepared.unchanged()) break
                try {
                    if (host.voices.sendPlayback(target.id, file, silk, duration,
                            java.util.function.BooleanSupplier { valid(next) })) accepted++
                } catch (error: Exception) {
                    if (!valid(next)) break
                    feature.report(error)
                }
                if (index < targets.lastIndex && next.stop.await(ForwardSendPolicy.MIN_SEND_INTERVAL_MS, TimeUnit.MILLISECONDS)) break
            }
            val reply: () -> Unit = {
                toast(next, if (accepted == 0) "语音转发失败" else "微信已接收 $accepted/${targets.size} 条转发请求")
                dismiss(next, true)
            }
            reply
        }
    }

    private fun live(next: Operation) = next.activity.get()?.takeUnless { it.isDestroyed || it.isFinishing }
    private fun toast(next: Operation, message: String) {
        live(next)?.let { Toast.makeText(it, message, Toast.LENGTH_SHORT).show() }
    }
    private fun actionFailure(next: Operation, message: String) {
        if (next.picking) { toast(next, message); dismiss(next, true) }
        else dialog?.voiceState(false, message)
    }

    /** Save, contact loading and sending serialize with preparation on the existing owner slot. */
    private fun perform(next: Operation, failure: String, work: () -> (() -> Unit)) {
        if (!valid(next) || next.publishing.get() || !busy.compareAndSet(false, true)) return
        var reply: (() -> Unit)? = null
        try {
            next.task = feature.submit({
                try {
                    if (valid(next)) {
                        if (!exports.clean()) exports.close()
                        reply = work()
                    }
                } catch (error: Exception) {
                    if (valid(next)) feature.report(error)
                } catch (error: LinkageError) {
                    if (valid(next)) feature.report(error)
                } finally {
                    if (!exports.clean()) try { exports.cleanupWork() }
                    catch (error: Exception) { feature.reportCleanup(error) }
                }
            }, {
                // The task has actually exited; complete disk cleanup may now return its reservation.
                try { exports.releaseCleanPermit() } catch (error: Exception) { feature.reportCleanup(error) }
                next.publishing.set(true)
                busy.set(false)
                var posted = false
                try {
                    if (valid(next)) posted = main.post("playback-action") {
                        try {
                            next.task = null
                            next.publishing.set(false)
                            if (valid(next)) reply?.invoke() ?: actionFailure(next, failure)
                        } catch (error: RuntimeException) {
                            feature.report(error)
                            if (valid(next)) actionFailure(next, failure)
                        } finally {
                            next.publishing.set(false)
                            forgetRetired(next)
                        }
                    }
                } finally {
                    if (!posted) {
                        next.publishing.set(false)
                        forgetRetired(next)
                    }
                    retryClosedPlayback()
                }
            })
        } catch (error: RuntimeException) {
            busy.set(false)
            feature.report(error)
            if (valid(next)) actionFailure(next, failure)
        }
    }

    private fun releaseAudio(next: Operation, deliver: ((ParcelFileDescriptor?) -> Unit)? = null): Boolean {
        // Keep the reservation visible while Binder uses the descriptor or a close is in progress.
        if (!next.disposing.compareAndSet(false, true)) return false
        val fd = next.audio.get()
        try { deliver?.invoke(fd) }
        finally {
            try {
                if (fd != null) {
                    fd.close()
                    next.audio.compareAndSet(fd, null)
                }
            } catch (error: Exception) { feature.reportCleanup(error) }
            finally { next.disposing.set(false) }
        }
        return next.audio.get() == null
    }
    override fun close() {
        closed = true
        if (tapOwner.get() === this) previewOwner.get()?.setFloatingStyle(null)
        operation.get()?.let { it.active.set(false); it.stop.countDown() }
        try { main.stop() }
        finally {
            try {
                // Account invalidation may close on the UI thread; the control worker retries disk cleanup.
                if (!busy.get() && direct?.running() != true && Looper.myLooper() != Looper.getMainLooper()) {
                    try { if (!audio.clean()) audio.cleanup() }
                    finally {
                        try { if (!exports.clean()) exports.close() }
                        finally { forwarding?.close(); forwarding = null }
                    }
                }
            } finally {
                if (!uiCleaned || floating != null || direct?.clean() == false || operation.get()?.audio?.get() != null) main.cleanup {
                    try {
                        try { discardOffer(); stopDirect() }
                        finally { ui.close() }
                    }
                    finally {
                        dialog = null
                        binding = null
                        menuItem.clear()
                        operation.get()?.let { next ->
                            releaseAudio(next)
                            next.publishing.set(false)
                            forgetRetired(next)
                        }
                        uiCleaned = true
                    }
                }
            }
        }
    }
    private fun retryClosedPlayback() {
        // Do not turn an installation refusal into a loop of retries.
        val token = cleanupToken ?: return
        // Either the worker or the main cleanup finishes last. Notify after slot accounting.
        if (closed && uiCleaned && !busy.get() && direct?.running() != true && main.idle() &&
            operation.get()?.let { !it.publishing.get() && !it.disposing.get() } != false &&
            cleanupRetry.compareAndSet(false, true)) HostRecoverySignals.uiCleanupCompleted(token)
    }
    override fun cleanupComplete() = uiCleaned && direct?.clean() != false && floating == null && pendingFloat == null && main.idle() && !busy.get() && audio.clean() && exports.clean() && forwarding == null &&
        operation.get()?.let { !it.disposing.get() && it.audio.get() == null } != false
    companion object {
        @Volatile private var previewOwner = WeakReference<VoicePreviewRuntime>(null)
        @Volatile private var tapOwner = WeakReference<VoicePreviewRuntime>(null)

        @JvmStatic fun configure(values: Map<String, Any>) {
            val owner = previewOwner.get()?.takeIf { it.active() } ?: return
            val style = if (T.floatingIn(values) && tapOwner.get()?.active() == true)
                values[T.STYLE.id()] as? String else null
            tapOwner.get()?.setFloatingStyle(style)
            owner.setFloatingStyle(style)
        }

        const val MENU_ID = 0x4E435650
        const val MENU_TITLE = "预览语音"
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            val runtime = VoicePreviewRuntime(feature, application)
            runtime.start()
            runtime.cleanupToken = HostRecoverySignals.uiCleanupToken()
            if (feature.id() == T.ID) tapOwner = WeakReference(runtime) else previewOwner = WeakReference(runtime)
        }
    }
}
