package com.nice.mm.runtime.host.floating

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FloatingGroupStatisticsSettings as S
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.groupstatistics.GroupStatisticsQuery
import com.nice.mm.runtime.host.groupstatistics.GroupStatisticsStore
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.Future

/** Source trigger/counting rules, with one Nice task and a bounded, generation-owned UI adapter. */
internal class FloatingGroupStatisticsRuntime(
    private val feature: FeatureContext,
    private val application: Application,
    private val targets: GroupStatisticsTargets,
    private val store: GroupStatisticsStore,
) : DeferredCleanup, FloatingGroupStatisticsBridge.StatsPeer {
    private class Binding(layout: View) {
        val layout = WeakReference(layout)
        lateinit var attached: View.OnAttachStateChangeListener
        lateinit var changed: View.OnLayoutChangeListener
        var header = WeakReference<ViewGroup>(null)
        var title = WeakReference<TextView>(null)
        var content = WeakReference<View>(null)
        var footer = WeakReference<View>(null)
    }
    private inner class Read(val ticket: Long, val room: String) : Runnable {
        @Volatile var started = false
        @Volatile var exited = false
        @Volatile var future: Future<*>? = null
        @Volatile var result: GroupStatisticsQuery.Counts? = null
        override fun run() {
            started = true
            try {
                if (current(ticket)) result = store.read(room) { current(ticket) }
            } finally {
                exited = true // Future.cancel(true) alone never releases the serial scratch claim.
                if (active()) queue.post("result", 0) { completeRead() }
                else HostRecoverySignals.uiCleanupCompleted(cleanupToken)
            }
        }
        fun finished() = exited || (!started && future?.isDone == true)
    }
    private val cleanupToken = HostRecoverySignals.uiCleanupToken()
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val queue = KeyedCallbacks(dispatcher, MAIN_BUDGET, S.ID, 3, ::active, feature::report)
    private val cleanupQueue = KeyedCallbacks(dispatcher, MAIN_BUDGET, S.ID, 1, { true }, feature::report)
    private val surfaces = FloatingGroupStatisticsSurface(targets.male, targets.female)
    private val bindings = ArrayList<Binding>(S.MAX_SURFACES)
    private var geometry: AutoCloseable? = null
    private var recovery: FloatingFooterRecovery? = null
    private var currentLayout = WeakReference<View>(null)
    private var currentHeader = WeakReference<ViewGroup>(null)
    @Volatile private var ticket = 0L
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false
    @Volatile private var read: Read? = null
    private var room = ""
    private var boundRoom = ""
    private var text: String? = null
    private var pendingRead = false
    private var reported = false
    private val location = IntArray(2)

    private fun active() = !closed && feature.isActive
    private fun current(expected: Long) = active() && ticket == expected
    private fun onMain() = Looper.myLooper() == Looper.getMainLooper()
    private inline fun safely(action: () -> Unit) {
        try { action() } catch (failure: Throwable) {
            if (!reported && active()) { reported = true; feature.report(failure) }
        }
    }

    fun install() {
        HostEnvironment.requireWorker()
        // Both reservations survive cancellation, failed UI cleanup and an old native query tail.
        feature.cache<String, Any>(this).also {
            it.put("query", this, S.QUERY_BYTES)
            it.put("ui", this, S.UI_BYTES)
        }
        geometry = FloatingGroupStatisticsBridge.registerStats(this)
        feature.after(targets.enter) { call ->
            if (onMain() && active()) safely {
                selectRoom((HostReflection.invoke(targets.extra, call.receiver(), "Chat_User") as? String).orEmpty().trim())
                wake()
            }
        }
        feature.after(targets.exit) {
            if (onMain() && active()) safely { selectRoom(""); resetSelection() }
        }
        // The precise two shared targets preserve the source native-layout timing.
        for (target in listOf(targets.layout, targets.footerAttached)) feature.modify(target) { call ->
            val result = call.proceed()
            if (onMain() && active()) safely {
                val view = call.receiver() as? View
                val layout = view?.let(::ancestorLayout)
                if (layout != null) { track(layout); reconcile(layout) }
            }
            result
        }
        val next = FloatingFooterRecovery(feature, application, targets.footer, targets.recycler) { footer ->
            ancestorLayout(footer)?.let { layout ->
                bootstrapRoom()
                track(layout)
                reconcile(layout)
            }
        }
        recovery = next // Retain before registration; a partial failure is still owned here.
        next.start()
        check(queue.post("wake", 0) { bootstrapRoom(); recoverVisible() }) { "Group statistics bootstrap rejected" }
    }

    private fun bootstrapRoom() {
        if (!active() || !onMain()) return
        val activity = HostRecoverySignals.resumedActivity() ?: return
        val fragment = targets.currentFragment(activity)
        val value = if (fragment != null) HostReflection.invoke(targets.extra, fragment, "Chat_User") as? String
            else if (activity.javaClass.name.startsWith("com.tencent.mm.ui.chatting.")) activity.intent?.getStringExtra("Chat_User") else null
        if (value != null) selectRoom(value.trim())
    }

    private fun selectRoom(next: String) {
        if (room == next) return
        resetSelection()
        room = next
    }

    private fun resetSelection() {
        ticket++
        pendingRead = false
        boundRoom = ""
        text = null
        currentHeader.clear()
        currentLayout.clear()
        // Do not cancel a queued replacement on every room switch: it must reach its exit
        // barrier. The identity/ticket checks abandon stale work before the next SQL cursor.
        bindings.toList().forEach { binding -> binding.layout.get()?.let(::withdraw) }
    }

    private fun ancestorLayout(view: View): View? {
        var next: View? = view
        repeat(48) {
            val candidate = next ?: return null
            if (targets.chattingLayout.isInstance(candidate)) return candidate
            next = candidate.parent as? View
        }
        return null
    }

    private fun visible(layout: View): Boolean {
        if (!active() || !layout.isAttachedToWindow || !layout.isShown || layout.width <= 0 || layout.height <= 0) return false
        layout.getLocationOnScreen(location)
        return location[0] <= layout.resources.displayMetrics.widthPixels && location[0] + layout.width >= 0
    }

    private fun track(layout: View) {
        if (!active() || !onMain() || bindings.any { it.layout.get() === layout }) return
        bindings.removeAll { it.layout.get() == null }
        check(bindings.size < S.MAX_SURFACES) { "Group statistics layout capacity exceeded" }
        val binding = Binding(layout)
        binding.attached = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) { if (active()) safely { reconcile(view) } }
            override fun onViewDetachedFromWindow(view: View) {
                safely {
                    withdraw(view)
                    if (currentLayout.get() === view) resetSelection()
                }
            }
        }
        binding.changed = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            if (active()) safely { reconcile(view) }
        }
        bindings.add(binding)
        layout.addOnAttachStateChangeListener(binding.attached)
        layout.addOnLayoutChangeListener(binding.changed)
    }

    private fun reconcile(layout: View) {
        if (!onMain() || !active()) return
        if (!visible(layout)) { withdraw(layout); return }
        if (FloatingGroupStatisticsBridge.request(layout)) return
        val binding = bindings.firstOrNull { it.layout.get() === layout } ?: return
        val header = binding.header.get()?.takeIf { it.isAttachedToWindow && it.rootView === layout.rootView }
            ?: layout.allViews.firstOrNull { it.javaClass.name == HEADER } as? ViewGroup
            ?: return
        binding.header = WeakReference(header)
        apply(layout, header, null, false)
    }

    override fun apply(layout: View, header: ViewGroup, title: TextView?, floating: Boolean, visibleBottomPx: Int?) {
        if (!onMain() || !active()) return
        if (!visible(layout) || !store.currentIdentity() || (!room.endsWith("@chatroom") && !room.endsWith("@im.chatroom"))) {
            withdraw(layout)
            return
        }
        track(layout)
        val binding = bindings.first { it.layout.get() === layout }
        // Cache native identities, then validate only their bounded parent chain on stable layouts.
        // Replacements re-enter exact ID discovery; message rows are never scanned per frame.
        val anchor = title ?: binding.title.get()?.takeIf { belongsTo(it, header) }
            ?: header.findViewById<TextView>(targets.titleId)
        val content = binding.content.get()?.takeIf { belongsTo(it, layout) }
            ?: layout.findViewById<View>(targets.contentId)
        val footer = binding.footer.get()?.takeIf { belongsTo(it, layout) }
            ?: layout.findViewById<View>(targets.footerId)
        if (anchor == null || content?.javaClass?.name != CONTENT || footer?.javaClass?.name != FOOTER) {
            withdraw(layout)
            return
        }
        binding.title = WeakReference(anchor)
        binding.content = WeakReference(content)
        binding.footer = WeakReference(footer)
        binding.header.get()?.takeIf { it !== header }?.let(surfaces::restore)
        binding.header = WeakReference(header)
        if (boundRoom != room || currentHeader.get() !== header) {
            resetSelection()
            boundRoom = room
            currentLayout = WeakReference(layout)
            currentHeader = WeakReference(header)
            text = LOADING
            pendingRead = true
        }
        surfaces.apply(header, anchor, text, floating, visibleBottomPx)
        surfaces.label(header)?.let { label -> surfaces.displayHost(header)?.let { host ->
            FloatingStatisticsInteraction.publish(label, layout, host, boundRoom)
        } }
        completeRead()
    }

    private fun belongsTo(view: View, ancestor: View): Boolean {
        var candidate: View? = view
        repeat(48) {
            if (candidate === ancestor) return true
            candidate = candidate?.parent as? View ?: return false
        }
        return false
    }

    /** Main-thread-only serial launch. At most one pending room replaces the running read. */
    private fun completeRead() {
        if (!active() || !onMain()) return
        val previous = read
        if (previous != null) {
            if (!previous.finished()) return
            read = null
            if (previous.ticket == ticket && previous.room == boundRoom && store.currentIdentity() &&
                currentHeader.get()?.isAttachedToWindow == true) {
                text = previous.result?.let { "男 ${it.male()} · 女 ${it.female()} · 未知 ${it.unknown()} · 好友 ${it.friends()}" }
                    ?: UNAVAILABLE
                currentLayout.get()?.let { wake(it) }
            }
        }
        if (!pendingRead || currentHeader.get()?.isAttachedToWindow != true) return
        val next = Read(ticket, boundRoom)
        read = next
        pendingRead = false
        try { next.future = feature.submit(next) }
        catch (failure: Throwable) {
            next.exited = true
            read = null
            text = UNAVAILABLE
            currentLayout.get()?.let { wake(it) }
            if (active()) feature.report(failure)
        }
    }

    override fun withdraw(layout: View) {
        check(onMain()) { "Group statistics geometry requires main thread" }
        bindings.firstOrNull { it.layout.get() === layout }?.header?.get()?.let(surfaces::restore)
    }
    override fun requestedHeight(header: View) = if (onMain()) surfaces.requestedHeight(header) else 0
    override fun wake(layout: View?) {
        if (!active()) return
        val weak = WeakReference(layout)
        val all = layout == null
        check(queue.post("wake", 0) {
            if (all) { bootstrapRoom(); recoverVisible() }
            else weak.get()?.let { track(it); reconcile(it) }
        }) { "Group statistics wake rejected" }
    }
    private fun recoverVisible() {
        bindings.toList().forEach { binding -> binding.layout.get()?.let(::reconcile) }
        // Recovery owns the bounded discovery/bootstrap of an already visible native composer.
    }

    override fun close() {
        closed = true
        ticket++
        pendingRead = false
        queue.close()
        read?.future?.cancel(true)
        var failure: Throwable? = null
        try { recovery?.close() } catch (next: Throwable) { failure = next }
        if (!uiCleaned) {
            if (onMain()) cleanupUi()
            else check(cleanupQueue.post("cleanup", 0) { safelyCleanupUi() }) { "Group statistics cleanup rejected" }
        }
        failure?.let { throw it }
    }
    private fun safelyCleanupUi() {
        try { cleanupUi() } catch (_: Throwable) { /* Keep all failed records for the next control retry. */ }
    }
    private fun cleanupUi() {
        if (uiCleaned) return
        var failure: Throwable? = null
        fun release(action: () -> Unit) { try { action() } catch (next: Throwable) { if (failure == null) failure = next } }
        release { surfaces.clear() }
        bindings.toList().forEach { binding -> release {
            binding.layout.get()?.let { layout ->
                layout.removeOnAttachStateChangeListener(binding.attached)
                layout.removeOnLayoutChangeListener(binding.changed)
                if (surfaces.empty()) FloatingGroupStatisticsBridge.request(layout)
            }
            if (surfaces.empty()) bindings.remove(binding)
        } }
        if (failure == null && surfaces.empty()) {
            geometry?.close()
            geometry = null
            currentLayout.clear()
            currentHeader.clear()
            text = null
            room = ""
            boundRoom = ""
            uiCleaned = true
            HostRecoverySignals.uiCleanupCompleted(cleanupToken)
        }
        failure?.let { throw it }
    }
    override fun cleanupComplete(): Boolean {
        val idle = read?.finished() != false
        if (closed && uiCleaned && idle && recovery?.cleanupComplete() != false && cleanupQueue.outstandingCount() == 0) {
            read = null
            store.close()
            return true
        }
        return false
    }
    companion object {
        private const val HEADER = "androidx.appcompat.widget.ActionBarContainer"
        private const val CONTENT = "com.tencent.mm.pluginsdk.ui.chat.ChattingContent"
        private const val FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
        private const val LOADING = "男 — · 女 — · 未知 — · 好友 —"
        private const val UNAVAILABLE = "群员统计暂不可用"
        private val MAIN_BUDGET = ResourceBudget(mapOf(S.ID to 4L))
    }
}

/** Resolve every reflective handle, resource ID and native icon on the installation worker. */
internal class GroupStatisticsTargets(private val application: Application, profile: com.nice.mm.core.host.HostProfile) {
    private val contract = FloatingHostContract.forProfile(profile)
    private val loader = application.classLoader
    private fun type(name: String) = Class.forName(name, false, loader)
    private fun method(owner: Class<*>, name: String, result: Class<*>, vararg args: Class<*>): Method =
        HostReflection.findMethod(owner, name, *args).apply {
            check(returnType == result && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
        }
    val chattingLayout = type("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
    val footer = type("com.tencent.mm.pluginsdk.ui.chat.ChatFooter")
    val recycler = type("androidx.recyclerview.widget.RecyclerView")
    private val fragment = type("com.tencent.mm.ui.chatting.ChattingUIFragment")
    val enter = method(fragment, contract.fragmentEnter, Void.TYPE)
    val exit = method(fragment, "c1", Void.TYPE)
    val extra = method(fragment, "getStringExtra", String::class.java, String::class.java)
    val layout = method(chattingLayout, "onLayout", Void.TYPE, Boolean::class.javaPrimitiveType!!,
        Integer.TYPE, Integer.TYPE, Integer.TYPE, Integer.TYPE).apply {
        check(declaringClass.name == "com.tencent.mm.ui.KeyboardLinearLayout")
    }
    val footerAttached = method(footer, "onAttachedToWindow", Void.TYPE)
    // Complete 3180 APK declarations: Launcher returns the base MMFragment; ChattingUI returns the chat fragment.
    private val launcherFragment = method(type("com.tencent.mm.ui.LauncherUI"), "getCurrentFragmet",
        type("com.tencent.mm.ui.MMFragment"))
    private val activityFragment = method(type("com.tencent.mm.ui.chatting.ChattingUI"), contract.activityFragment, fragment)
    fun currentFragment(activity: Activity): Any? {
        val getter = when {
            launcherFragment.declaringClass.isInstance(activity) -> launcherFragment
            activityFragment.declaringClass.isInstance(activity) -> activityFragment
            else -> return null
        }
        return HostReflection.invoke(getter, activity)?.takeIf(fragment::isInstance)
    }
    private fun id(name: String) = application.resources.getIdentifier(name, "id", "com.tencent.mm").also {
        check(it != 0) { "Group statistics native layout resource missing" }
    }
    val titleId = id("obn")
    val contentId = id("bki")
    val footerId = id("k52")
    private fun icon(name: String): Drawable.ConstantState? = try {
        val owner = type(contract.iconOwner)
        val load = HostReflection.findMethod(owner, "i", Context::class.java, Integer.TYPE)
        check(Modifier.isStatic(load.modifiers) && Drawable::class.java.isAssignableFrom(load.returnType))
        val raw = application.resources.getIdentifier(name, "raw", "com.tencent.mm")
        if (raw == 0) null else (HostReflection.invoke(load, null, application, raw) as? Drawable)?.constantState
    } catch (_: Exception) { null } // Same source plain-text fallback, with no exception message logging.
    val male = icon("ic_sex_male")
    val female = icon("ic_sex_female")
}

object FloatingGroupStatisticsInstaller {
    @JvmStatic fun install(feature: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        feature.requireHostCapability(com.nice.mm.core.host.HostCapability.FLOATING_GROUP_STATISTICS)
        val targets = GroupStatisticsTargets(application, feature.hostProfile())
        val store = GroupStatisticsStore(feature, application.classLoader)
        val owner = FloatingGroupStatisticsRuntime(feature, application, targets, store)
        feature.own(owner)
        try { owner.install() } catch (failure: Throwable) { owner.close(); throw failure }
    }
}
