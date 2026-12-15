package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.ResourceBudget
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

/** Own item IDs only. Fold listeners restore the previous listener only while still ours. */
internal class SnsForwardMenus @JvmOverloads constructor(
    private val host: ForwardHost,
    private val resolver: SnsForwardContentResolver,
    private val runtime: MessageForwardHooker?,
    private val itemId: Int = ITEM_ID,
    private val title: String = "N转发",
    private val action: ((Activity, SnsForwardSnapshot) -> Unit)? = null
) : DeferredCleanup {
    private val context = host.context
    private val current = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    private val bindings = Collections.synchronizedMap(WeakHashMap<MenuItem, SnsForwardSnapshot>())
    private val foldBindings = Collections.synchronizedMap(WeakHashMap<View, WeakReference<FoldListener>>())
    private val listenerInfo = HostReflection.findField(View::class.java, "mListenerInfo")
    private val listener = HostReflection.findField(host.targets.type("android.view.View\$ListenerInfo"), "mOnLongClickListener")
    @Volatile private var closed = false
    private val locator = SnsContextMenuLocator(host)
    private class MenuCreation(val view: View, val parent: MenuCreation?) {
        val depth: Int = (parent?.depth ?: 0) + 1
        var timeline: Any? = null
    }
    // Native content/photo/link creators all bind through listener.c.e during h1's call.
    // Retain no View or native timeline beyond that call, including nested link menus.
    private val creating = ThreadLocal<MenuCreation>()
    private class FoldListener(val previous: View.OnLongClickListener?, val wasLongClickable: Boolean) : View.OnLongClickListener {
        val owners = linkedMapOf<SnsForwardMenus, Any>()
        override fun onLongClick(view: View): Boolean {
            val active = synchronized(FOLDS) { owners.entries.filter { !it.key.closed && it.key.context.isActive() }.map { it.key to it.value } }
            if (active.isEmpty()) return previous?.onLongClick(view) ?: false
            val first = active.first().first
            val activity = first.host.activity() ?: return false
            if (active.size == 1) first.resolveFold(view, active[0].second)
            else first.host.ui.showChoices(activity, "朋友圈", "", active.map { it.first.title to "" },
                { active[it].let { (owner, model) -> owner.resolveFold(view, model) } }, {})
            return true
        }
    }
    private val foldProtocol = host.targets.exact(if (current) "Lcl4/p;->j1()Lgd5/ek6;" else "Ljk4/p;->k1()Lpc5/lj6;")
    private val foldIds = host.targets.type(if (current) "gd5.ek6" else "pc5.lj6").getDeclaredField("d").apply { isAccessible = true }
    private val snsStorage = host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->${if (current) "mk" else "Jj"}()Lcom/tencent/mm/plugin/sns/storage/f2;")
    private val snsById = host.targets.exact("Lcom/tencent/mm/plugin/sns/storage/f2;->${if (current) "V1" else "L1"}(J)Lcom/tencent/mm/plugin/sns/storage/SnsInfo;")

    private val cleanupHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val cleanupPermit = CLEANUPS.reserve(context.id(), 1)
    private var cleanupQueued = false
    @Volatile private var released = false

    private fun addOwnedMenuItem(menu: android.view.ContextMenu, view: View): MenuItem {
        val iconName = when (itemId) {
            0x4e464c4b -> "icons_filled_like"
            0x4e46434d -> "icons_filled_comment"
            else -> "icons_filled_share"
        }
        var icon = 0
        for (name in arrayOf(iconName, "icons_filled_share")) {
            for (type in arrayOf("raw", "drawable")) {
                icon = view.resources.getIdentifier(name, type, view.context.packageName)
                if (icon != 0) break
            }
            if (icon != 0) break
        }
        if (icon != 0) {
            val method = menu.javaClass.declaredMethods.firstOrNull { m ->
                m.name == "c" && m.parameterTypes.contentEquals(arrayOf(
                    Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType, CharSequence::class.java, Int::class.javaPrimitiveType))
            }
            if (method != null) {
                method.isAccessible = true
                runCatching { HostReflection.invoke(method, menu, 0, itemId, 0, title, icon) }
                menu.findItem(itemId)?.let { return it }
            }
        }
        return menu.add(0, itemId, 0, title).also {
            if (icon != 0) it.setIcon(icon)
            else it.setIcon(android.R.drawable.ic_menu_share)
        }
    }
    fun install() {
        context.after(locator.bind()) { call ->
            if (closed || !context.isActive()) return@after
            val view = call.argument(0) as? View ?: return@after
            var creation = creating.get()
            while (creation != null) {
                if (creation.view === view) creation.timeline = call.argument(2)
                creation = creation.parent
            }
        }
        context.modify(locator.create()) { call ->
            val view = call.argument(1) as? View
            val parent = creating.get()
            if (closed || view == null || parent != null && parent.depth >= 4)
                return@modify call.proceed()
            val creation = MenuCreation(view, parent)
            if (parent == null) bindings.clear()
            creating.set(creation)
            var completed = false
            try {
                val result = call.proceed()
                completed = true
                if (!closed && context.isActive() && host.sameAccount()) {
                    host.observeSource(view)
                    val menu = call.argument(0) as? android.view.ContextMenu
                    // An inner native link creator may already have added and bound this item.
                    if (menu != null && menu.findItem(itemId) == null) {
                        val snapshot = if (creation.timeline != null)
                            resolver.snapshotFromBoundTimeline(creation.timeline)
                        else resolver.resolve(null, arrayOf(view))
                        if (snapshot != null) (runtime?.addIconMenuItem(menu, view, 0, itemId, title) ?: addOwnedMenuItem(menu, view))
                            ?.let { bindings[it] = snapshot }
                    }
                }
                result
            } finally {
                creation.timeline = null
                if (parent == null) {
                    creating.remove()
                    if (!completed) bindings.clear()
                } else creating.set(parent)
            }
        }
        locator.clicks().forEach { method -> context.modify(method) { call ->
            val item = call.argument(0) as? MenuItem
            if (!closed && host.sameAccount() && item?.itemId == itemId) {
                val snapshot = bindings.remove(item)
                bindings.clear()
                val activity = host.activity()
                if (snapshot != null && activity != null) { showAction(activity, snapshot); null }
                else call.proceed()
            } else call.proceed()
        } }
        context.after(locator.fold()) { call ->
            val owner = call.receiver() ?: return@after
            val view = KavaReflector.readField(owner, "d") as? TextView ?: return@after
            val model = KavaReflector.readField(owner, "g") ?: return@after
            bindFold(view, model)
        }
    }
    private fun showAction(activity: Activity, snapshot: SnsForwardSnapshot) {
        action?.invoke(activity, snapshot) ?: runtime?.showSnsActions(activity, snapshot)
    }
    private fun readListener(view: View): View.OnLongClickListener? = listenerInfo.get(view)?.let { listener.get(it) as? View.OnLongClickListener }
    private fun bindFold(view: TextView, model: Any) {
        if (closed || !context.isActive()) return
        host.observeSource(view)
        synchronized(FOLDS) {
            if (closed || !context.isActive()) return
            var binding = FOLDS[view]?.get()
            if (binding == null || readListener(view) !== binding) {
                if (FOLDS.size >= 64) return
                binding = FoldListener(readListener(view), view.isLongClickable)
                FOLDS[view] = WeakReference(binding)
                view.setOnLongClickListener(binding)
            }
            binding.owners[this] = model
            foldBindings[view] = WeakReference(binding)
        }
    }
    private fun resolveFold(anchor: View, model: Any) {
        val activity = host.activity() ?: return
        val weakActivity = WeakReference(activity)
        try {
            context.submit {
                val snapshots = foldedSnapshots(model)
                host.main.post {
                    val current = weakActivity.get()?.takeUnless { it.isDestroyed || it.isFinishing } ?: return@post
                    if (closed || !context.isActive()) return@post
                    if (snapshots.isEmpty()) Toast.makeText(current, "没有可转发的折叠内容", Toast.LENGTH_SHORT).show()
                    else host.ui.showChoices(current, "选择朋友圈", "${snapshots.size} 条折叠内容",
                        snapshots.map { it.text.take(128).ifBlank { SnsContentTypes.classify(it.type).label } to "" },
                        { showAction(current, snapshots[it]) }, {})
                }
            }
        } catch (failure: java.util.concurrent.RejectedExecutionException) { context.report(failure) }
    }
    private fun foldedSnapshots(model: Any): List<SnsForwardSnapshot> {
        if (!host.sameAccount()) return emptyList()
        if (!foldProtocol.declaringClass.isInstance(model)) return emptyList()
        val protocol = HostReflection.invoke(foldProtocol, model) ?: return emptyList()
        val raw = foldIds.get(protocol) as? List<*> ?: return emptyList()
        if (raw.size !in 1..64 || raw.any { it !is Long }) return emptyList()
        val ids = raw.filterIsInstance<Long>().filter { it != 0L }.distinct()
        val storage = HostReflection.invoke(snsStorage, null) ?: return emptyList()
        return ids.mapNotNull { id ->
            if (!host.sameAccount()) null else resolver.snapshotFromSnsInfo(HostReflection.invoke(snsById, storage, id))
        }
    }

    override fun close() {
        synchronized(this) {
            closed = true
            if (released || cleanupQueued) return
            cleanupQueued = true
        }
        bindings.clear()
        // Drain captured native models immediately, while retaining weak bindings for restoration/retry.
        synchronized(FOLDS) { foldBindings.values.forEach { it.get()?.owners?.remove(this) } }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) restoreOnMain()
        else {
            val accepted = runCatching { cleanupHandler.post { restoreOnMain() } }.getOrElse {
                context.report(it); false
            }
            if (!accepted) {
                synchronized(this) { cleanupQueued = false }
                context.report(java.util.concurrent.RejectedExecutionException("Forward fold cleanup rejected"))
            }
        }
    }
    private fun restoreOnMain() {
        val pending = synchronized(foldBindings) { foldBindings.entries.map { WeakReference(it.key) to it.value } }
        for ((reference, binding) in pending) {
            val view = reference.get()
            val value = binding.get()
            try {
                if (view != null && value != null && synchronized(FOLDS) { value.owners.isEmpty() } && readListener(view) === value) {
                    view.setOnLongClickListener(value.previous)
                    view.isLongClickable = value.wasLongClickable
                    synchronized(FOLDS) { FOLDS.remove(view) }
                }
                if (view != null) synchronized(foldBindings) { foldBindings.remove(view, binding) }
            } catch (failure: Throwable) { context.report(failure) }
        }
        val complete = synchronized(foldBindings) { foldBindings.isEmpty() }
        if (complete) {
            try { cleanupPermit.close(); released = true }
            catch (failure: Throwable) { context.report(failure) }
        }
        synchronized(this) { cleanupQueued = false }
    }
    override fun cleanupComplete() = released
    companion object {
        const val ITEM_ID = 0x4e46534e
        private val CLEANUPS = ResourceBudget(8, 2, 4)
        private val FOLDS = WeakHashMap<View, WeakReference<FoldListener>>()
    }
}
