package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.os.Looper
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import com.nice.mm.core.feature.ChatVoiceSaveSettings
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.MultiVoiceForwardSettings
import com.nice.mm.core.feature.MultiVoiceMergeSettings
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.voice.VoiceMainQueue
import com.nice.mm.runtime.host.voice.VoicePreviewSource
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Independent generations share only native contracts and existing Nice UI/media adapters. */
class VoiceTransferRuntime private constructor(
    private val context: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private enum class Mode { SAVE, FORWARD, MERGE }
    private val mode = when (context.id()) {
        ChatVoiceSaveSettings.ID -> Mode.SAVE
        MultiVoiceForwardSettings.ID -> Mode.FORWARD
        MultiVoiceMergeSettings.ID -> Mode.MERGE
        else -> error("Unknown voice feature")
    }
    private class Operation(val activity: WeakReference<Activity>, val exit: MultiSelectMessageUi.ExitTarget?) {
        val active = AtomicBoolean(true)
        val stop = CountDownLatch(1)
        var sources: List<VoicePreviewSource.Source> = emptyList()
    }
    private val loader = application.classLoader
    private val source = VoicePreviewSource(loader)
    private val self = HostReflection.findMethod(Class.forName("b41.y1", false, loader), "u")
    private val account = (HostReflection.invoke(self, null) as? String)?.takeIf(String::isNotBlank)
        ?: throw HostNotReadyException()
    private val main = VoiceMainQueue(context, ::active)
    private val ui = ForwardUi(context, application)
    private val files = VoiceTransferFiles(context, application) { operation?.let(::valid) == true }
    private var host: ForwardHost? = null
    private var contacts: ForwardContacts? = null
    private var selectedParent = WeakReference<Any>(null)
    private var selectedClick = WeakReference<Any>(null)
    private var selectedCount = 0
    private var menuItem = WeakReference<MenuItem>(null)
    private var message = WeakReference<Any>(null)
    private var activity = WeakReference<Activity>(null)
    private var dialog: ForwardUi.DialogHandle? = null
    @Volatile private var operation: Operation? = null
    private val executing = AtomicBoolean()
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false

    private fun active() = !closed && context.isActive
    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (HostReflection.invoke(self, null) == account) return true
        context.requestReinstallation()
        return false
    }
    private fun valid(next: Operation) = operation === next && next.active.get() && sameAccount()
    private fun live(next: Operation) = next.activity.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    private fun start() {
        val bytes = when (mode) {
            Mode.SAVE -> ChatVoiceSaveSettings.STATE_BYTES
            Mode.FORWARD -> MultiVoiceForwardSettings.STATE_BYTES
            Mode.MERGE -> MultiVoiceMergeSettings.STATE_BYTES
        }
        context.cache<String, Any>(this).put("state", this, bytes)
        if (mode == Mode.SAVE) installSave() else installMulti()
    }

    private fun installSave() {
        val create = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader).getDeclaredMethod(
            "a", Class.forName("kj5.i4", false, loader), View::class.java, ContextMenu.ContextMenuInfo::class.java)
        val click = Class.forName("com.tencent.mm.ui.chatting.viewitems.r0", false, loader).getDeclaredMethod(
            "onMMMenuItemSelected", MenuItem::class.java, Int::class.javaPrimitiveType!!)
        context.modify(create) { call ->
            val result = call.proceed()
            if (active() && Looper.myLooper() == Looper.getMainLooper()) {
                menuItem.clear(); message.clear(); activity.clear()
                val menu = call.argument(0) as? Menu
                val row = call.argument(1) as? View
                val native = row?.let { source.resolveTag(it.tag) }
                val page = row?.let(::rowActivity)
                if (menu != null && native != null && page != null && sameAccount()) {
                    val group = if (menu.size() > 0) menu.getItem(0).groupId else 0
                    val item = addMenu(menu, SAVE_MENU_ID, "保存", group, row, "icons_filled_download")
                    menuItem = WeakReference(item); message = WeakReference(native); activity = WeakReference(page)
                }
            }
            result
        }
        context.modify(click) { call ->
            val item = call.argument(0) as? MenuItem
            if (active() && item?.itemId == SAVE_MENU_ID) {
                if (item === menuItem.get()) {
                    val native = message.get(); val page = activity.get()
                    message.clear(); menuItem.clear(); activity.clear()
                    if (native != null && page != null && source.voice(native)) begin(page, listOf(native), null)
                }
                null
            } else call.proceed()
        }
    }

    private fun installMulti() {
        val current = ForwardHost(context, application, initializeDisk = true, cleanupOwner = this)
        host = current
        context.own(current)
        // Resolve sender metadata on the installation worker, not on the menu/click thread.
        current.voices
        contacts = ForwardContacts(current)
        val clickType = current.targets.type("com.tencent.mm.ui.chatting.component.n5")
        val parentType = current.targets.type("com.tencent.mm.ui.chatting.component.l5")
        val createType = current.targets.type("com.tencent.mm.ui.chatting.component.m5")
        val parent = HostReflection.findField(createType, "d").apply { check(type == parentType) }
        val constructor = clickType.getDeclaredConstructor(parentType, List::class.java,
            current.targets.type("ck5.j"), View::class.java)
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
        val create = current.multi.menuCreateMethod(context, ::report)
        val click = current.multi.menuClickMethod(context, ::report)
        val exit = current.multi.multiSelectExitMethod(context, click, ::report)
        context.modify(create) { call ->
            val result = call.proceed()
            if (active() && selectedClick.get() != null && selectedParent.get() === parent.get(call.receiver()) &&
                selectedCount >= if (mode == Mode.MERGE) 2 else 1) {
                (call.argument(0) as? Menu)?.let { menu -> addMenu(menu, menuId(), menuTitle()) }
            }
            result
        }
        context.modify(click) { call ->
            if (active() && (call.argument(0) as? MenuItem)?.itemId == menuId()) {
                multiClick(call, exit, current)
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

    private fun begin(page: Activity, messages: List<Any>, exit: MultiSelectMessageUi.ExitTarget?) {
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
                Mode.SAVE -> {
                    val output = files.save(sources.single())
                    val target = files.export(output, false)
                    val reply: () -> Unit = { saved(next, target, false) }
                    reply
                }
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
                val target = files.export(merged.file, true)
                val reply: () -> Unit = { saved(next, target, true) }
                reply
            } else {
                val sent = sendSources(next, listOf(VoicePreviewSource.Source(merged.file, merged.duration)), targets)
                val reply: () -> Unit = { completed(next, sent, targets.size, true) }
                reply
            }
        })
    }

    private fun send(next: Operation, targets: List<ForwardContact>) {
        loading(next, "正在转发语音…")
        if (work(next, {
            val sent = sendSources(next, next.sources, targets)
            val reply: () -> Unit = { completed(next, sent, next.sources.size * targets.size, false) }
            reply
        })) next.exit?.exit(::report)
    }

    private fun sendSources(next: Operation, sources: List<VoicePreviewSource.Source>, targets: List<ForwardContact>): Int {
        val sender = checkNotNull(host).voices
        var success = 0
        var count = 0
        val total = sources.size * targets.size
        for (target in targets) for (voice in sources) {
            if (!valid(next) || Thread.currentThread().isInterrupted) return success
            try {
                if (sender.send(target.id, voice.file.path, voice.duration, VoiceTransferFiles.MAX_OUTPUT_BYTES,
                    java.util.function.BooleanSupplier { valid(next) })) success++
            } catch (error: Exception) {
                if (!valid(next)) return success
                context.report(error)
            }
            count++
            if (count < total && next.stop.await(ForwardSendPolicy.MIN_SEND_INTERVAL_MS, TimeUnit.MILLISECONDS)) return success
        }
        return success
    }

    private fun saved(next: Operation, target: java.io.File, merged: Boolean) {
        files.acknowledge(target)
        toast(live(next), if (merged) "合并语音已保存: ${target.path}" else "语音已保存: ${target.path}")
        if (merged) next.exit?.exit(::report)
        finish(next)
    }
    private fun completed(next: Operation, success: Int, total: Int, merged: Boolean) {
        toast(live(next), "语音转发完成: $success/$total")
        if (merged) next.exit?.exit(::report)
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
                } else if (!main.post("result") {
                    if (valid(next) && live(next) != null) reply?.invoke() ?: finish(next) else cancel(next)
                }) cancel(next)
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
        next.active.set(false); next.stop.countDown()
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
        next.active.set(false); next.stop.countDown()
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
        operation?.let { it.active.set(false); it.stop.countDown() }
        main.stop()
        try {
            contacts?.close()
            if (!executing.get()) cleanupFiles()
        } finally {
            if (!uiCleaned) main.cleanup {
                ui.close(); dialog = null
                menuItem.clear(); message.clear(); activity.clear()
                selectedClick.clear(); selectedParent.clear(); selectedCount = 0
                uiCleaned = true
            }
        }
    }
    override fun cleanupComplete() = uiCleaned && main.idle() && !executing.get() && files.clean()

    private fun menuId() = when (mode) { Mode.SAVE -> SAVE_MENU_ID; Mode.FORWARD -> FORWARD_MENU_ID; Mode.MERGE -> MERGE_MENU_ID }
    private fun menuTitle() = when (mode) { Mode.SAVE -> "保存语音"; Mode.FORWARD -> "N逐条转发语音"; Mode.MERGE -> "N合并语音" }
    private fun addMenu(menu: Menu, id: Int, title: String, group: Int = 0, row: View? = null,
        iconName: String = "icons_filled_share"): MenuItem {
        menu.findItem(id)?.let { return it }
        val page = row?.context ?: host?.activity()
        var icon = 0
        if (page != null) for (type in arrayOf("raw", "drawable")) {
            icon = page.resources.getIdentifier(iconName, type, page.packageName)
            if (icon != 0) break
        }
        val native = if (icon != 0) menu.javaClass.methods.firstOrNull { method ->
            method.name == "c" && method.parameterTypes.contentEquals(arrayOf(
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                String::class.java, Int::class.javaPrimitiveType))
        } else null
        if (native != null) {
            HostReflection.invoke(native, menu, group, id, 0, title, icon)
            menu.findItem(id)?.let { return it }
        }
        return menu.add(group, id, 0, title).also { if (icon != 0) it.setIcon(icon) }
    }
    private fun rowActivity(row: View): Activity? {
        var current = row.context
        while (current is ContextWrapper && current !is Activity) {
            val next = current.baseContext
            if (next === current) return null
            current = next
        }
        return (current as? Activity)?.takeUnless { it.isFinishing || it.isDestroyed }
    }
    companion object {
        const val SAVE_MENU_ID = 0x4E435653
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
