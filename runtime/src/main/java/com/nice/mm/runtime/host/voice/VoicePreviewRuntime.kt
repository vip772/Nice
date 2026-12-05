package com.nice.mm.runtime.host.voice

import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoicePreviewSettings as S
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.ForwardPickerProtocol as P
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.ForwardUi
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import me.yun.silk.SilkCodec


/** pl menu -> local MP3 preview, using Nice's themed window and bounded worker lifecycle. */
class VoicePreviewRuntime private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private data class Binding(val message: Any, val activity: WeakReference<Activity>, val id: Long)
    private class Operation(val message: Any, val activity: WeakReference<Activity>) {
        val active = AtomicBoolean(true)
        val audio = AtomicReference<ParcelFileDescriptor?>()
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
    @Volatile private var operation: Operation? = null
    @Volatile private var temporary: File? = null
    @Volatile private var executing = false
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false
    private var dialog: ForwardUi.DialogHandle? = null
    private fun active() = !closed && feature.isActive
    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (HostReflection.invoke(self, null) == account) return true
        feature.requestReinstallation()
        return false
    }
    private fun start() {
        feature.cache<String, Any>(this).put("state", this, S.STATE_BYTES)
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
    private fun open(selected: Binding) {
        if (!sameAccount() || busy.get()) return
        val activity = selected.activity.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        val message = selected.message.takeIf { source.messageId(it) == selected.id && source.voice(it) } ?: return
        operation?.active?.set(false)
        if (!releaseAudio(operation)) return
        dialog?.close()
        val next = Operation(message, WeakReference(activity))
        operation = next
        dialog = ui.showVoicePreview(activity, onAction = { action ->
            if (action == P.VOICE_PREVIEW) prepare(next)
        }, onDismiss = {
            next.active.set(false)
            releaseAudio(next)
        })
    }
    private fun valid(next: Operation) = active() && next.active.get() && operation === next && sameAccount()
    private fun prepare(next: Operation) {
        if (!valid(next) || !busy.compareAndSet(false, true)) return
        if (!releaseAudio(next)) {
            busy.set(false)
            dialog?.voiceState(false, "语音预览清理失败，请重试")
            return
        }
        dialog?.voiceState(true, "正在准备语音预览…")
        executing = true
        try {
            feature.submit({
                try {
                    HostEnvironment.requireWorker()
                    if (!valid(next) || Thread.currentThread().isInterrupted) return@submit
                    deleteTemporary()
                    val input = source.resolve(next.message)
                    if (input == null) { publish(next, "语音文件不存在或尚未下载", 0); return@submit }
                    val directory = File(application.cacheDir, "nice_voice_preview")
                    check(directory.isDirectory || directory.mkdirs()) { "Voice preview directory unavailable" }
                    val target = File.createTempFile("preview_", ".mp3", directory)
                    temporary = target
                    val success = if (input.file.extension.equals("mp3", true)) {
                        input.file.copyTo(target, overwrite = true)
                        true
                    } else {
                        val codec = codec(feature.moduleApkPath())
                        if (codec.getFileType(input.file.absolutePath) == 2) {
                            input.file.copyTo(target, overwrite = true)
                            true
                        } else codec.silkToMp3(input.file.absolutePath, target.absolutePath, 24_000) == 0
                    }
                    if (!success || target.length() !in 1..S.MAX_AUDIO_BYTES) {
                        publish(next, "语音预览准备失败", input.duration); return@submit
                    }
                    if (!valid(next) || Thread.currentThread().isInterrupted) return@submit
                    next.audio.set(ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY))
                    deleteTemporary()
                    publish(next, "", input.duration)
                } catch (error: Exception) {
                    feature.report(error)
                    publish(next, "语音预览准备失败", 0)
                } catch (error: LinkageError) {
                    feature.report(error)
                    publish(next, "语音预览准备失败", 0)
                } finally {
                    try { deleteTemporary() } catch (error: Exception) { feature.reportCleanup(error) }
                    if (!valid(next)) releaseAudio(next)
                }
            }, {
                executing = false
                busy.set(false)
                if (closed) { source.clear(); releaseAudio(operation) }
            })
        } catch (error: Exception) {
            executing = false; busy.set(false)
            feature.report(error)
            dialog?.voiceState(false, "语音预览准备失败")
        }
    }
    private fun publish(next: Operation, status: String, duration: Int) {
        if (!valid(next) || !main.post("audio") {
            val audio = next.audio.get()
            try { if (valid(next)) dialog?.voiceState(false, status, audio, duration) }
            finally { releaseAudio(next) }
        }) releaseAudio(next)
    }
    private fun releaseAudio(next: Operation?): Boolean {
        val audio = next?.audio?.get() ?: return true
        return try {
            audio.close()
            next.audio.compareAndSet(audio, null)
            true
        } catch (error: Exception) {
            // Keep the descriptor and its reservation reachable for the next cleanup attempt.
            feature.reportCleanup(error)
            false
        }
    }
    private fun deleteTemporary() {
        val file = temporary ?: return
        if (file.exists() && !file.delete()) throw IOException("Voice preview cleanup failed")
        temporary = null
    }
    override fun close() {
        closed = true
        operation?.active?.set(false)
        main.stop()
        releaseAudio(operation)
        try {
            if (!executing) {
                // Account invalidation may close on the UI thread; the control worker retries disk cleanup.
                if (temporary == null || Looper.myLooper() != Looper.getMainLooper()) deleteTemporary()
                source.clear()
            }
        } finally {
            if (!uiCleaned) main.cleanup {
                ui.close()
                dialog = null
                binding = null
                menuItem.clear()
                uiCleaned = true
            }
        }
    }
    override fun cleanupComplete() = uiCleaned && main.idle() && !executing && temporary == null && operation?.audio?.get() == null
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
