package com.nice.mm.runtime.host.voice

import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoicePreviewSettings as S
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings as T
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.ForwardPickerProtocol as P
import com.nice.mm.runtime.config.VoicePlaybackInfo
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.ForwardUi
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import me.yun.silk.SilkCodec


/** Each entry owns an independent, read-only voice player session and worker slot. */
class VoicePreviewRuntime private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private data class Binding(val message: Any, val activity: WeakReference<Activity>, val id: Long)
    private data class Result(val status: String, val info: VoicePlaybackInfo)
    private class Operation(val message: Any, val activity: WeakReference<Activity>, val id: Long) {
        val active = AtomicBoolean(true)
        val audio = AtomicReference<ParcelFileDescriptor?>()
        val publishing = AtomicBoolean()
        val disposing = AtomicBoolean()
        var task: Future<*>? = null // main-thread window cancellation
    }
    private val loader = application.classLoader
    private val source = VoicePreviewSource(loader)
    private val self = HostReflection.findMethod(Class.forName("b41.y1", false, loader), "u")
    private val account = (HostReflection.invoke(self, null) as? String)
        ?.takeIf(String::isNotBlank) ?: throw HostNotReadyException()
    private val ui = ForwardUi(feature, application)
    private val main = VoiceMainQueue(feature, ::active)
    private val busy = AtomicBoolean()
    private var menuItem = WeakReference<MenuItem>(null)
    private var menuGroup = 0
    private var binding: Binding? = null
    private val operation = AtomicReference<Operation?>()
    private val audio = VoicePlaybackAudio(File(application.cacheDir, "nice_voice_preview/${feature.id()}")) {
        codec(feature.moduleApkPath())
    }
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false
    private var dialog: ForwardUi.DialogHandle? = null
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) {
            if (!active()) return
            if (binding?.activity?.get() === activity) { binding = null; menuItem.clear() }
            operation.get()?.takeIf { it.activity.get() === activity }?.let { dismiss(it, true) }
        }
    }
    private fun active() = !closed && feature.isActive
    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (HostReflection.invoke(self, null) == account) return true
        feature.requestReinstallation()
        return false
    }
    private fun start() {
        val takeover = feature.id() == T.ID
        feature.cache<String, Any>(this).put("state", this, if (takeover) T.STATE_BYTES else S.STATE_BYTES)
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        if (takeover) { installTap(); return }
        val create = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader).getDeclaredMethod(
            "a", Class.forName("kj5.i4", false, loader), View::class.java, ContextMenu.ContextMenuInfo::class.java)
        val click = Class.forName("com.tencent.mm.ui.chatting.viewitems.r0", false, loader).getDeclaredMethod(
            "onMMMenuItemSelected", MenuItem::class.java, Int::class.javaPrimitiveType!!)
        check(listOf(create, click).all { it.returnType == Void.TYPE && !Modifier.isStatic(it.modifiers) })
        feature.modify(create) { call ->
            val result = call.proceed()
            if (active() && Looper.myLooper() == Looper.getMainLooper()) {
                try { add(call.argument(0) as? Menu, call.argument(1) as? View) }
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
    private fun installTap() {
        val chat = Class.forName("gk5.d", false, loader)
        val message = Class.forName("com.tencent.mm.storage.e9", false, loader)
        val tag = Class.forName("com.tencent.mm.ui.chatting.viewitems.ps", false, loader)
        val targets = listOf("bq", "iq").map { name ->
            Class.forName("com.tencent.mm.ui.chatting.viewitems.$name", false, loader)
                .getDeclaredMethod("T", View::class.java, chat, message).also {
                    check(it.returnType == Boolean::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers))
                }
        }
        for (target in targets) feature.modify(target) { call ->
            val handled = if (!active() || Looper.myLooper() != Looper.getMainLooper()) false else try {
                val view = call.argument(0) as? View
                val native = call.argument(2)
                val activity = view?.takeIf { tag.isInstance(it.tag) }?.let(::activity)
                activity != null && native != null && source.voice(native) &&
                    open(Binding(native, WeakReference(activity), source.messageId(native)))
            } catch (error: Exception) {
                feature.report(error)
                false
            }
            // Both verified native T wrappers return true. Don't run the native play path
            // after this tap has already launched a Nice window. Failed admission passes through.
            if (handled) true else call.proceed()
        }
    }

    private fun add(menu: Menu?, row: View?) {
        binding = null; menuItem.clear()
        if (menu == null || row == null || menu.size() > 64 || !sameAccount()) return
        val message = source.resolveTag(row.tag) ?: return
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
                method.name == "c" && method.parameterTypes.contentEquals(arrayOf(
                    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    String::class.java, Int::class.javaPrimitiveType))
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
                if (action == P.VOICE_PREVIEW) prepare(next)
            }, onDismiss = { dismiss(next, false) })
        } catch (error: RuntimeException) {
            dismiss(next, false)
            throw error
        }
        return true
    }
    private fun dismiss(next: Operation, closeWindow: Boolean) {
        next.active.set(false)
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
        if (!valid(next) || next.publishing.get() || !busy.compareAndSet(false, true)) return
        if (!releaseAudio(next)) {
            busy.set(false)
            dialog?.voiceState(false, "语音预览清理失败，请重试")
            return
        }
        var result: Result? = null
        try {
            dialog?.voiceState(true, "正在准备语音预览…")
            next.task = feature.submit({ result = prepareAudio(next) }, {
                try {
                    val ready = result
                    if (ready != null) publish(next, ready.status, ready.info) else releaseAudio(next)
                } finally {
                    busy.set(false)
                    forgetRetired(next)
                }
            })
        } catch (error: Exception) {
            busy.set(false)
            feature.report(error)
            dialog?.voiceState(false, "语音准备任务未能启动，请重试")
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
            val input = source.playback(next.message, account)
            info = input.info
            val file = input.file ?: return Result(input.status, info)
            next.audio.set(audio.prepare(file, ::current) { facts ->
                info = info.copy(format = facts.format, actualMs = facts.duration, sampleRate = facts.sampleRate)
            })
            return Result("", info)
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
    private fun publish(next: Operation, status: String, info: VoicePlaybackInfo) {
        next.publishing.set(true)
        val posted = try {
            valid(next) && main.post("audio") {
                try {
                    next.task = null
                    releaseAudio(next) { fd ->
                        if (valid(next)) dialog?.voiceState(false, status, fd, info.actualMs, info)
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
        operation.get()?.active?.set(false)
        try { main.stop() }
        finally {
            try {
                // Account invalidation may close on the UI thread; the control worker retries disk cleanup.
                if (!busy.get() && !audio.clean() && Looper.myLooper() != Looper.getMainLooper()) audio.cleanup()
            } finally {
                if (!uiCleaned || operation.get()?.audio?.get() != null) main.cleanup {
                    try { ui.close() }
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
    override fun cleanupComplete() = uiCleaned && main.idle() && !busy.get() && audio.clean() &&
        operation.get()?.let { !it.disposing.get() && it.audio.get() == null } != false
    companion object {
        const val MENU_ID = 0x4E435650
        const val MENU_TITLE = "预览语音"
        @Volatile private var loaded = false
        private fun codec(moduleApk: String): SilkCodec {
            if (!loaded) synchronized(VoicePreviewRuntime::class.java) {
                if (!loaded) {
                    val abi = if (android.os.Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
                    System.load("$moduleApk!/lib/$abi/libsilk_codec.so")
                    loaded = true
                }
            }
            return SilkCodec()
        }
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            val runtime = VoicePreviewRuntime(feature, application)
            feature.own(runtime)
            runtime.start()
        }
    }
}
