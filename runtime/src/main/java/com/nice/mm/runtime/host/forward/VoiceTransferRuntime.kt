package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.MultiVoiceForwardSettings
import com.nice.mm.core.feature.MultiVoiceMergeSettings
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.voice.VoiceAccount
import com.nice.mm.runtime.host.voice.VoiceMainQueue
import com.nice.mm.runtime.host.voice.VoicePreviewSource
import com.nice.mm.runtime.host.voice.voiceProfile
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

/** Independent generations share only native contracts and existing Nice UI/media adapters. */
class VoiceTransferRuntime private constructor(
    private val context: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private enum class Mode { FORWARD, MERGE }
    private val mode = when (context.id()) {
        MultiVoiceForwardSettings.ID -> Mode.FORWARD
        MultiVoiceMergeSettings.ID -> Mode.MERGE
        else -> error("Unknown voice feature")
    }
    private class Operation(val activity: WeakReference<Activity>, val exit: MultiSelectMessageUi.ExitTarget) {
        val active = AtomicBoolean(true)
        var sources: List<VoicePreviewSource.Source> = emptyList()
    }
    private val loader = application.classLoader
    private val profile = voiceProfile(context)
    private val account = VoiceAccount.capture(loader, profile)
    private val source = VoicePreviewSource(loader, profile)
    private val main = VoiceMainQueue(context, ::active)
    private val ui = ForwardUi(context, application)
    private val files = VoiceTransferFiles(context, application) { operation?.let(::valid) == true }
    private var host: ForwardHost? = null
    private var contacts: ForwardContacts? = null
    private var selectedParent = WeakReference<Any>(null)
    private var selectedClick = WeakReference<Any>(null)
    private var selectedCount = 0
    private var dialog: ForwardUi.DialogHandle? = null
    @Volatile private var operation: Operation? = null
    private val executing = AtomicBoolean()
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false

    private fun active() = !closed && context.isActive
    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (account.isCurrent()) return true
        context.requestReinstallation()
        return false
    }
    private fun valid(next: Operation) = operation === next && next.active.get() && sameAccount()
    private fun live(next: Operation) = next.activity.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    private fun start() {
        val bytes = when (mode) {
            Mode.FORWARD -> MultiVoiceForwardSettings.STATE_BYTES
            Mode.MERGE -> MultiVoiceMergeSettings.STATE_BYTES
        }
        context.cache<String, Any>(this).put("state", this, bytes)
        installMulti()
    }

    private fun installMulti() {
        val current = ForwardHost(context, application, initializeDisk = true, cleanupOwner = this)
        host = current
        context.own(current)
        // Resolve sender metadata on the installation worker, not on the menu/click thread.
        current.voices
        contacts = ForwardContacts(current)
        val modern = profile == HostProfile.V8080_3220
        val create = current.multi.menuCreateMethod(context, ::report)
        val click = current.multi.menuClickMethod(context, ::report)
        val exit = current.multi.multiSelectExitMethod(context, click, ::report)
        val parentType = current.targets.type(if (modern) "com.tencent.mm.ui.chatting.component.t5"
            else "com.tencent.mm.ui.chatting.component.l5")
        val parent = HostReflection.findField(create.declaringClass, "d").apply { check(type == parentType) }
        val constructor = click.declaringClass.getDeclaredConstructor(parentType, List::class.java,
            current.targets.type(if (modern) "sk5.j" else "ck5.j"), View::class.java)
        current.multiResolver // Resolve the selected list and exit owner before exposing the menu.
        context.modify(constructor) { call ->
            val result = call.proceed()
            if (active()) {
                val messages = call.argument(1) as? List<*>
                selectedCount = if (messages != null && messages.size in 1..VoiceTransferFiles.MAX_MESSAGES &&
                    messages.all { it != null && source.voice(it) }) messages.size else 0
                selectedParent = WeakReference(call.argument(0))
                selectedClick = WeakReference(call.receiver())
                current.observeSource(call.argument(3))
            }
            result
        }
        context.modify(create) { call ->
            val result = call.proceed()
            if (active() && selectedClick.get() != null && selectedParent.get() === parent.get(call.receiver()) &&
                selectedCount >= (if (mode == Mode.MERGE) 2 else 1) && sameAccount()) {
                (call.argument(0) as? Menu)?.let { menu -> addMenu(menu, menuId(), menuTitle()) }
            }
            result
        }
        context.modify(click) { call ->
            if (active() && (call.argument(0) as? MenuItem)?.itemId == menuId()) {
                if (selectedClick.get() === call.receiver()) multiClick(call, exit, current)
                null
            } else call.proceed()
        }
    }

    private fun multiClick(call: FeatureInvocation, exit: Method, current: ForwardHost) {
        val page = current.activity() ?: return
        val messages = current.multiResolver.resolve(call.receiver())
        if (messages.isEmpty() || messages.any { !source.voice(it) } || mode == Mode.MERGE && messages.size < 2) {
            toast(page, "未找到选中的语音消息"); return
        }
        val target = current.multiUi.resolveExitTarget(call.receiver(), exit, ::report)
        if (target == null) { toast(page, "无法退出多选状态，请稍后重试"); return }
        begin(page, messages, target)
    }

    private fun begin(page: Activity, messages: List<Any>, exit: MultiSelectMessageUi.ExitTarget) {
        if (!sameAccount() || page.isFinishing || page.isDestroyed) return
        operation?.let { previous ->
            if (!previous.active.get() && !executing.get()) finish(previous)
            toast(page, "语音操作进行中，请稍后重试")
            return
        }
        val next = Operation(WeakReference(page), exit)
        operation = next
        loading(next, "正在准备语音…")
        work(next, {
            val sources = messages.map { checkNotNull(source.resolve(it)) { "Voice source unavailable" } }
            next.sources = sources
            when (mode) {
                Mode.FORWARD -> {
                    val rows = VoiceTransferContacts.load(checkNotNull(host), checkNotNull(contacts))
                    val reply: () -> Unit = { pick(next, rows, false) }
                    reply
                }
                Mode.MERGE -> { { chooseMerge(next) } }
            }
        })
    }

    private fun chooseMerge(next: Operation) {
        val page = live(next) ?: return cancel(next)
        replaceDialog { ui.showCapsuleChoices(page, listOf("转发", "保存"), { choice ->
            if (!valid(next)) return@showCapsuleChoices
            if (choice == 1) merge(next, true, emptyList())
            else {
                loading(next, "正在加载联系人…")
                work(next, {
                    val rows = VoiceTransferContacts.load(checkNotNull(host), checkNotNull(contacts))
                    val reply: () -> Unit = { pick(next, rows, true) }
                    reply
                })
            }
        }, { cancel(next) }) }
    }

    private fun pick(next: Operation, rows: VoiceTransferContacts.Snapshot, merge: Boolean) {
        val page = live(next) ?: return cancel(next)
        if (rows.contacts.isEmpty()) { toast(page, "没有可用联系人"); cancel(next); return }
        replaceDialog { ui.showVoiceContacts(page, rows, { targets ->
            if (!valid(next) || targets.isEmpty()) return@showVoiceContacts
            if (merge) merge(next, false, targets) else send(next, targets)
        }, { cancel(next) }) }
    }

    private fun merge(next: Operation, saveOutput: Boolean, targets: List<ForwardContact>) {
        loading(next, "正在合并 ${next.sources.size} 条语音…")
        work(next, {
            val merged = files.merge(next.sources, saveOutput)
            if (saveOutput) {
                val target = files.exportMerged(merged.file)
                val reply: () -> Unit = { savedMerge(next, target) }
                reply
            } else {
                SendBatch(next, listOf(VoicePreviewSource.Source(merged.file, merged.duration)), targets, true).sendOne()
            }
        })
    }

    private fun send(next: Operation, targets: List<ForwardContact>) {
        loading(next, "正在转发语音…")
        val batch = SendBatch(next, next.sources, targets, false)
        if (work(next, batch::sendOne)) next.exit.exit(::report)
    }

    // A batch is its own continuation. Only one send runs at a time. The existing
    // owned callback holds the interval after the worker releases its task slot.
    private inner class SendBatch(
        val next: Operation,
        val sources: List<VoicePreviewSource.Source>,
        val targets: List<ForwardContact>,
        val merged: Boolean
    ) : () -> Unit {
        private val total = sources.size * targets.size
        private var sent = 0
        private var index = 0

        override fun invoke() {
            work(next, this::sendOne)
        }

        fun sendOne(): () -> Unit {
            if (index >= total || !valid(next) || Thread.currentThread().isInterrupted)
                return { completed(next, sent, total, merged) }
            val target = targets[index / sources.size]
            val voice = sources[index % sources.size]
            val sender = checkNotNull(host).voices
            try {
                if (sender.send(target.id, voice.file.path, voice.duration, VoiceTransferFiles.MAX_OUTPUT_BYTES,
                    java.util.function.BooleanSupplier { valid(next) })) sent++
            } catch (error: Exception) {
                if (valid(next)) context.report(error)
            }
            index++
            if (index < total && valid(next)) return this
            return { completed(next, sent, total, merged) }
        }
    }

    private fun savedMerge(next: Operation, target: java.io.File) {
        files.acknowledge(target)
        toast(live(next), "合并语音已保存: ${target.path}")
        next.exit.exit(::report)
        finish(next)
    }
    private fun completed(next: Operation, success: Int, total: Int, merged: Boolean) {
        toast(live(next), "语音转发完成: $success/$total")
        if (merged) next.exit.exit(::report)
        finish(next)
    }
    private fun loading(next: Operation, text: String) {
        val page = live(next) ?: return cancel(next)
        replaceDialog { ui.showLoading(page, { cancel(next) }, menuTitle(), text) }
    }
    private fun replaceDialog(open: () -> ForwardUi.DialogHandle) {
        val previous = dialog
        if (previous == null) dialog = open() else previous.transition { dialog = open() }
    }

    /** Completion is published only after the real task has left its owner accounting. */
    private fun work(next: Operation, action: () -> (() -> Unit)): Boolean {
        if (!valid(next) || !executing.compareAndSet(false, true)) return false
        var reply: (() -> Unit)? = null
        try {
            context.submit({
                try {
                    if (valid(next)) reply = action()
                } catch (error: Exception) {
                    if (valid(next)) { context.report(error); reply = { toast(live(next), "语音操作失败，请重试"); finish(next) } }
                } catch (error: LinkageError) {
                    context.report(error); reply = { toast(live(next), "语音编解码不可用"); finish(next) }
                } finally {
                    if (!valid(next)) cleanupFiles()
                }
            }, {
                executing.set(false)
                if (closed) {
                    if (Looper.myLooper() != Looper.getMainLooper()) cleanupFiles()
                } else {
                    val continuation = reply is SendBatch
                    val delay = if (continuation) ForwardSendPolicy.MIN_SEND_INTERVAL_MS else 0L
                    if (!main.post("result", delay) {
                        if (operation !== next) return@post
                        if (valid(next) && (continuation || live(next) != null)) {
                            reply?.invoke() ?: finish(next)
                        } else cancel(next)
                    }) cancel(next)
                }
            })
            return true
        } catch (error: Exception) {
            executing.set(false)
            context.report(error)
            toast(live(next), "语音操作忙，请稍后重试")
            cancel(next)
            return false
        }
    }

    private fun finish(next: Operation) {
        if (operation !== next) return
        next.active.set(false)
        main.cancel("result")
        dialog?.close(); dialog = null
        if (!executing.compareAndSet(false, true)) return
        try {
            context.submit({ cleanupFiles() }, {
                executing.set(false)
                next.sources = emptyList()
                if (files.clean() && operation === next) operation = null
                if (!files.clean()) context.requestReinstallation()
            })
        } catch (error: Exception) {
            executing.set(false); context.reportCleanup(error); context.requestReinstallation()
        }
    }
    private fun cancel(next: Operation) {
        next.active.set(false)
        if (!executing.get()) finish(next)
    }
    private fun cleanupFiles() {
        try { files.close(); source.clear() } catch (error: Exception) { context.reportCleanup(error) }
    }
    private fun report(@Suppress("UNUSED_PARAMETER") message: String, error: Throwable?) { error?.let(context::report) }
    private fun toast(page: Activity?, text: String) {
        if (active() && page != null && !page.isFinishing && !page.isDestroyed)
            Toast.makeText(page, text, Toast.LENGTH_SHORT).show()
    }

    override fun close() {
        closed = true
        operation?.active?.set(false)
        main.stop()
        try {
            contacts?.close()
            if (!executing.get()) cleanupFiles()
        } finally {
            if (!uiCleaned) main.cleanup {
                ui.close(); dialog = null
                selectedClick.clear(); selectedParent.clear(); selectedCount = 0
                uiCleaned = true
            }
        }
    }
    override fun cleanupComplete() = uiCleaned && main.idle() && !executing.get() && files.clean()

    private fun menuId() = when (mode) { Mode.FORWARD -> FORWARD_MENU_ID; Mode.MERGE -> MERGE_MENU_ID }
    private fun menuTitle() = when (mode) { Mode.FORWARD -> "N逐条转发语音"; Mode.MERGE -> "N合并语音" }
    private fun addMenu(menu: Menu, id: Int, title: String) {
        if (menu.findItem(id) != null) return
        val page = host?.activity()
        var icon = 0
        if (page != null) for (type in arrayOf("raw", "drawable")) {
            icon = page.resources.getIdentifier("icons_filled_share", type, page.packageName)
            if (icon != 0) break
        }
        val native = if (icon != 0) menu.javaClass.methods.firstOrNull { method ->
            method.name == "c" && method.returnType == MenuItem::class.java && method.parameterTypes.contentEquals(arrayOf(
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                CharSequence::class.java, Int::class.javaPrimitiveType))
        } else null
        if (native != null) {
            HostReflection.invoke(native, menu, 0, id, 0, title, icon)
            if (menu.findItem(id) != null) return
        }
        menu.add(0, id, 0, title).also { if (icon != 0) it.setIcon(icon) }
    }
    companion object {
        const val FORWARD_MENU_ID = 0x4E43564D
        const val MERGE_MENU_ID = 0x4E43564E
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            val runtime = VoiceTransferRuntime(context, application)
            context.own(runtime)
            runtime.start()
        }
    }
}
