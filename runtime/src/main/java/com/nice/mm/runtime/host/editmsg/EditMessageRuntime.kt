package com.nice.mm.runtime.host.editmsg

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.view.ContextMenu
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import com.nice.mm.core.feature.EditMessageSettings
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.chatrecord.ChatMainQueue
import com.nice.mm.runtime.host.chatrecord.ChatRecordStore
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/** Profile-specific menu integration. Database work never runs in the native menu callback. */
class EditMessageRuntime private constructor(
    private val feature: FeatureContext,
    application: Application,
) : DeferredCleanup {
    private data class Binding(val id: Long, val talker: String, val activity: WeakReference<Activity>)
    private val loader = application.classLoader
    private val modern = when (feature.hostProfile()) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> throw UnsupportedOperationException("Edit message profile unsupported")
    }
    private val store = ChatRecordStore(feature, loader)
    private val repository = EditMessageRepository(store, MessageOriginals(application, store), EditMessageWriter(store, loader))
    private val nativeType = Class.forName(if (modern) "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.e9", false, loader)
    // Native menu creation reads the row tag's c() message getter.
    private val tagType = Class.forName(if (modern) "com.tencent.mm.ui.chatting.viewitems.ws" else "com.tencent.mm.ui.chatting.viewitems.ps", false, loader)
    private val tagMessage = tagType.getDeclaredMethod("c").apply {
        check(returnType == nativeType && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    private val idField = HostReflection.findField(nativeType, "field_msgId")
    private val talkerField = HostReflection.findField(nativeType, "field_talker")
    private val contentField = HostReflection.findField(nativeType, "field_content")
    private val typeField = HostReflection.findField(nativeType, "field_type")
    private val tagFields = HashMap<Class<*>, Field?>()
    private var item = WeakReference<MenuItem>(null)
    private var binding: Binding? = null
    private var dialog: EditMessageDialog? = null
    private val busy = AtomicBoolean()
    private val main = ChatMainQueue(feature, ::active)
    @Volatile private var executing = false
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private fun active() = !closed && feature.isActive

    private fun start() {
        feature.cache<String, Any>(this).put("state", this, EditMessageSettings.STATE_BYTES)
        val create = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader).getDeclaredMethod(
            "a", Class.forName(if (modern) "ak5.h4" else "kj5.i4", false, loader), View::class.java, ContextMenu.ContextMenuInfo::class.java)
        val click = Class.forName("com.tencent.mm.ui.chatting.viewitems.r0", false, loader).getDeclaredMethod(
            "onMMMenuItemSelected", MenuItem::class.java, Int::class.javaPrimitiveType!!)
        check(listOf(create, click).all { it.returnType == Void.TYPE && !Modifier.isStatic(it.modifiers) })
        feature.modify(create) { call ->
            val result = call.proceed()
            if (active()) try { add(call.argument(0) as? Menu, call.argument(1) as? View) }
            catch (failure: Exception) { feature.report(failure) }
            result
        }
        feature.modify(click) { call ->
            val selected = call.argument(0) as? MenuItem
            val selectedBinding = if (active() && selected === item.get()) binding else null
            // Unlike a forwarding action, editing must not skip native selection-state cleanup.
            val result = call.proceed()
            if (selectedBinding != null && active()) {
                binding = null; item.clear()
                open(selectedBinding)
            }
            result
        }
    }

    private fun add(menu: Menu?, row: View?) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        binding = null; item.clear()
        if (menu == null || row == null || menu.size() > 64) return
        val tag = row.tag ?: return
        val native = if (nativeType.isInstance(tag)) tag else if (tagType.isInstance(tag)) {
            HostReflection.invoke(tagMessage, tag)
        } else {
            if (!tagFields.containsKey(tag.javaClass)) {
                if (tagFields.size >= 16) return
                var type: Class<*>? = tag.javaClass
                var field: Field? = null
                while (type != null && type != Any::class.java && field == null) {
                    field = type.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && nativeType.isAssignableFrom(it.type) }
                    type = type.superclass
                }
                field?.isAccessible = true
                tagFields[tag.javaClass] = field
            }
            tagFields[tag.javaClass]?.get(tag)
        } ?: return
        val id = (idField.get(native) as? Number)?.toLong() ?: return
        val talker = talkerField.get(native) as? String ?: return
        val type = (typeField.get(native) as? Number)?.toInt() ?: return
        if (id <= 0 || talker.length > 512) return
        val body = contentField.get(native) as? String ?: return
        if (body.length > ChatRecordStore.MAX_CONTENT) return
        val message = com.nice.mm.runtime.host.forward.WeChatMessage(id, 0, type, 0, 0, 0,
            talker, body, "", "", "", 0)
        if (!message.isText() && (!message.isApp() || (!message.isQuote() && !message.isTransfer()))) return
        val activity = activity(row.context) ?: return
        val group = if (menu.size() > 0) menu.getItem(0).groupId else 0
        if (menu.findItem(MENU_ID) != null) return // never claim another owner's same numeric ID
        val next = addMenuItem(menu, row, group)
        binding = Binding(id, talker, WeakReference(activity))
        item = WeakReference(next)
        moveAfterForward(menu, next)
    }

    private fun addMenuItem(menu: Menu, row: View, group: Int): MenuItem {
        val resources = row.resources
        val icon = sequenceOf("raw", "drawable").map {
            resources.getIdentifier("icons_filled_edit_photo_pencil", it, row.context.packageName)
        }.firstOrNull { it != 0 } ?: 0
        if (icon != 0) {
            val nativeAdd = menu.javaClass.declaredMethods.firstOrNull {
                it.name == "c" && it.parameterTypes.contentEquals(arrayOf(
                    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    CharSequence::class.java, Int::class.javaPrimitiveType))
            }
            if (nativeAdd != null) {
                try {
                    nativeAdd.isAccessible = true
                    nativeAdd.invoke(menu, group, MENU_ID, 0, "修改", icon)
                    menu.findItem(MENU_ID)?.let { return it }
                } catch (failure: Exception) { feature.report(failure) }
            }
        }
        return menu.add(group, MENU_ID, 0, "修改").also { if (icon != 0) it.setIcon(icon) }
    }
    private fun open(target: Binding) {
        if (!active() || !busy.compareAndSet(false, true)) return
        try {
            feature.submit {
                executing = true
                try {
                    val message = repository.editableMessage(target.id, target.talker)
                    main.post("open") {
                        val activity = target.activity.get()?.takeUnless { it.isDestroyed || it.isFinishing } ?: return@post
                        if (message == null) {
                            Toast.makeText(activity, "消息不可修改", Toast.LENGTH_SHORT).show()
                        } else {
                            dialog?.close()
                            val next = EditMessageDialog(activity, message, ::active,
                                { reply, quoted, restore, done -> save(target, message, reply, quoted, restore, done) },
                                { dialog = null })
                            dialog = next
                            next.show()
                        }
                    }
                } catch (failure: Exception) {
                    feature.report(failure)
                } finally { executing = false; busy.set(false) }
            }
        } catch (failure: RuntimeException) { busy.set(false); feature.report(failure) }
    }

    private fun save(
        target: Binding,
        message: EditableChatMessage,
        reply: String,
        quoted: String,
        restore: Boolean,
        done: (EditMessageUpdate?) -> Unit
    ) {
        if (!active() || !busy.compareAndSet(false, true)) { done(null); return }
        try {
            feature.submit {
                executing = true
                var result: EditMessageUpdate? = null
                try {
                    store.requireCurrent()
                    result = if (restore)
                        repository.restoreWithResult(target.id, message.snapshot)
                    else repository.saveWithResult(target.id, reply, quoted, message.snapshot)
                } catch (failure: Exception) { feature.report(failure) }
                finally { executing = false; busy.set(false) }
                val update = result
                main.post("saved") { done(update) }
            }
        } catch (failure: RuntimeException) { busy.set(false); feature.report(failure); done(null) }
    }

    override fun close() {
        closed = true
        main.stop()
        if (!cleaned) main.cleanup {
            dialog?.close(); dialog = null
            binding = null; item.clear(); tagFields.clear()
            cleaned = true
        }
    }
    override fun cleanupComplete() = cleaned && !executing && main.idle()

    private fun activity(context: Context): Activity? {
        var current = context
        repeat(16) {
            if (current is Activity) return current as Activity
            current = (current as? ContextWrapper)?.baseContext?.takeIf { it !== current } ?: return null
        }
        return null
    }

    /** Source ordering rule, using the host menu's existing list and preserving MenuItem identities. */
    private fun moveAfterForward(menu: Menu, edit: MenuItem) {
        var type: Class<*>? = menu.javaClass
        while (type != null && type != Any::class.java) {
            for (field in type.declaredFields) {
                if (Modifier.isStatic(field.modifiers) || !List::class.java.isAssignableFrom(field.type)) continue
                field.isAccessible = true
                @Suppress("UNCHECKED_CAST")
                val items = field.get(menu) as? MutableList<Any?> ?: continue
                if (items.size > 64 || items.none { it === edit }) continue
                items.remove(edit)
                val forward = items.indexOfFirst { (it as? MenuItem)?.itemId == 0x48434657 }
                val repeat = items.indexOfFirst { (it as? MenuItem)?.itemId == 0x48435250 }
                items.add(if (forward >= 0) forward + 1 else if (repeat >= 0) repeat + 1 else 0, edit)
                return
            }
            type = type.superclass
        }
    }

    companion object {
        private const val MENU_ID = 0x4E434544
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            val runtime = EditMessageRuntime(feature, application)
            feature.own(runtime)
            runtime.start()
        }
    }
}
