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
internal class SnsForwardMenus(
    private val host: ForwardHost,
    private val resolver: SnsForwardContentResolver,
    private val runtime: MessageForwardHooker
) : DeferredCleanup {
    private val context = host.context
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
    private class FoldListener(val owner: WeakReference<SnsForwardMenus>, @Volatile var model: Any?,
        val previous: View.OnLongClickListener?, val wasLongClickable: Boolean) : View.OnLongClickListener {
        override fun onLongClick(view: View): Boolean {
            val menus = owner.get()
            val value = model
            if (menus == null || menus.closed || !menus.context.isActive() || value == null)
                return previous?.onLongClick(view) ?: false
            menus.resolveFold(view, value)
            return true
        }
    }
    private val foldProtocol = host.targets.exact("Ljk4/p;->k1()Lpc5/lj6;")
    private val foldIds = host.targets.type("pc5.lj6").getDeclaredField("d").apply { isAccessible = true }
    private val snsStorage = host.targets.exact("Lcom/tencent/mm/plugin/sns/model/p4;->Jj()Lcom/tencent/mm/plugin/sns/storage/f2;")
    private val snsById = host.targets.exact("Lcom/tencent/mm/plugin/sns/storage/f2;->L1(J)Lcom/tencent/mm/plugin/sns/storage/SnsInfo;")

    private val cleanupHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val cleanupPermit = CLEANUPS.reserve(context.id(), 1)
    private var cleanupQueued = false
    @Volatile private var released = false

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
                    if (menu != null && menu.findItem(ITEM_ID) == null) {
                        val snapshot = if (creation.timeline != null)
                            resolver.snapshotFromBoundTimeline(creation.timeline)
                        else resolver.resolve(null, arrayOf(view))
                        if (snapshot != null) runtime.addIconMenuItem(menu, view, 0, ITEM_ID, "N转发")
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
            if (!closed && host.sameAccount() && item?.itemId == ITEM_ID) {
                val snapshot = bindings.remove(item)
                bindings.clear()
                val activity = host.activity()
                if (snapshot != null && activity != null) runtime.showSnsActions(activity, snapshot)
                null
            } else call.proceed()
        } }
        context.after(locator.fold()) { call ->
            val owner = call.receiver() ?: return@after
            val view = KavaReflector.readField(owner, "d") as? TextView ?: return@after
            val model = KavaReflector.readField(owner, "g") ?: return@after
            bindFold(view, model)
        }
    }
    private fun readListener(view: View): View.OnLongClickListener? = listenerInfo.get(view)?.let { listener.get(it) as? View.OnLongClickListener }
    private fun bindFold(view: TextView, model: Any) {
        if (closed || !context.isActive()) return
        host.observeSource(view)
        synchronized(foldBindings) {
            if (closed || !context.isActive()) return
            foldBindings[view]?.get()?.let { old ->
                old.model = null
                if (readListener(view) === old) {
                    view.setOnLongClickListener(old.previous)
                    view.isLongClickable = old.wasLongClickable
                }
                foldBindings.remove(view)
            }
            if (foldBindings.size >= 64) return
            val binding = FoldListener(WeakReference(this), model, readListener(view), view.isLongClickable)
            // Record before calling platform code so a failed setter remains retryable.
            foldBindings[view] = WeakReference(binding)
            view.setOnLongClickListener(binding)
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
                        { runtime.showSnsActions(current, snapshots[it]) }, {})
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
        synchronized(foldBindings) { foldBindings.values.forEach { it.get()?.model = null } }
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
                if (view != null && value != null && readListener(view) === value) {
                    view.setOnLongClickListener(value.previous)
                    view.isLongClickable = value.wasLongClickable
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
        private val CLEANUPS = ResourceBudget(2, 2, 1)
    }
}
