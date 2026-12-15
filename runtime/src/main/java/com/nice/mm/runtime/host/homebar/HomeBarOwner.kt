package com.nice.mm.runtime.host.homebar

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.FrameLayout
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.FloatingHomeBarSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.NativeFrostHandoff
import com.nice.mm.runtime.host.floating.FloatingMutationLedger
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.reflect.Method
import java.util.IdentityHashMap
import java.lang.ref.WeakReference

/** One generation owns hooks, native children, renderer, graphics permits and main-thread cleanup. */
class HomeBarOwner private constructor(
    private val context: FeatureContext,
    private val application: Application,
) : DeferredCleanup, Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    private val cleanupToken = HostRecoverySignals.uiCleanupToken()
    private val ledger = FloatingMutationLedger(context, 32) { queueCleanup() }
    private val windows = IdentityHashMap<Any, WindowSession>()
    // NativeFrostHandoff bounds feature generations, not windows. A native View can move
    // between our two admitted windows while the retiring session still retains its claim.
    private val frostOwner = Any()
    private val renderResources = context.capability(HostDomains.HOME_BAR_RENDER).get()
    private val iconLoader = HomeBarIconLoader(context, application, renderResources,
        { owner, _, icons ->
            val session = owner as? WindowSession
            val renderer = session?.takeIf { it.active() }?.ui
            if (renderer == null) HomeBarUi.releaseIcons(icons) else renderer.updateIcons(icons)
        }, this::queueCleanup)
    private lateinit var targets: HomeBarTargets
    @Volatile private var appearance = configuration { key -> context.setting(key) }

    @Volatile private var closed = false
    @Volatile private var complete = false
    @Volatile private var registered = false
    @Volatile private var bootstrapPending = false
    @Volatile private var refreshPending = false
    @Volatile private var cleanupPending = false
    private var cleanupRunning = false
    @Volatile private var retirementPending = false
    private var reported = false

    private fun active() = !closed && context.isActive
    private fun onMain() = Looper.myLooper() == Looper.getMainLooper()
    private fun requireMain() = check(onMain()) { "Home bar UI requires main thread" }
    private fun failed(failure: Throwable) {
        if (!active()) return
        if (!reported) { reported = true; context.report(failure) }
        context.requestReinstallation()
    }
    private inline fun safely(action: () -> Unit) {
        try { action() } catch (failure: Throwable) { failed(failure) }
    }
    private fun after(method: Method, callback: (FeatureInvocation) -> Unit) {
        context.after(method) { call ->
            if (active() && onMain()) safely { callback(call) }
        }
    }
    private fun adapterSession(adapter: Any?) = adapter?.let { windows[targets.adapterMainTab.get(it)] }
        ?.takeIf { it.active() }
    private fun bottomSession(bottom: Any?) = windows.values.firstOrNull {
        it.active() && (it.bottom === bottom || bottom is View && it.owns(bottom))
    }

    private fun start() {
        HostEnvironment.requireWorker()
        targets = HomeBarTargets(context, application.classLoader)
        after(targets.create) { call ->
            // The native constructor deliberately leaves mViewPager null. Attach only after
            // the host has successfully created its original four-page hierarchy.
            call.receiver()?.let(::attachWindow)
        }
        after(targets.pageScrolled) { call ->
            adapterSession(call.receiver())?.let { session ->
                session.selected = call.argument(0) as Int
                session.offset = call.argument(1) as Float
                if (session.selected != 0) {
                    session.recentHidden = false
                    session.resetScroll()
                }
                session.publish()
            }
        }
        after(targets.pageSelected) { call ->
            adapterSession(call.receiver())?.let { session ->
                session.target = call.argument(0) as Int
                session.publish()
            }
        }
        after(targets.change) { call ->
            windows[call.receiver()]?.takeIf { it.active() }?.let { session ->
                session.pager?.let { pager ->
                    session.target = targets.pagerCurrent.invoke(pager) as Int
                    session.publish()
                }
            }
        }
        for ((method, kind) in listOf(targets.unread to 0, targets.contactUnread to 1,
                                      targets.finderUnread to 2, targets.finderDot to 3)) {
            context.modify(method) { call ->
                val session = bottomSession(call.receiver())
                if (session == null || !session.active() || !onMain()) return@modify call.proceed()
                when (kind) {
                    0 -> session.unread = call.argument(0) as Int
                    1 -> session.contactUnread = call.argument(0) as Int
                    2 -> session.finderUnread = call.argument(0) as Int
                    3 -> session.finderDot = call.argument(0) as Boolean
                }
                if (session.ui == null) return@modify call.proceed()
                session.unreadChanged[kind] = true
                session.publish()
                null
            }
        }
        // The native header animation is optional even when the panel opens. Read the actual
        // open flag instead. n() also has direct callers outside m(), so keep both subscriptions.
        // These callbacks only read the native open flag after a successful transition.
        // Share the observation channel with immersive, not an exclusive modification slot.
        for (method in listOf(targets.recentChanged, targets.recentClose)) {
            context.after(method) { call ->
                if (active() && onMain()) safely { publishRecent(call.receiver()) }
            }
        }
        after(targets.listScroll) { call ->
            if (appearance.floating() && appearance.autoHide()) {
                val list = call.receiver() as? AbsListView
                val first = list?.getChildAt(0)
                if (first != null) homeSession(list)?.listScrolled(list, call.argument(1) as Int, first.top)
            }
        }
        after(targets.listState) { call ->
            if (appearance.floating() && appearance.autoHide()) {
                val list = call.receiver() as? AbsListView
                if (list != null) homeSession(list)?.scrollState(list, call.argument(1) as Int)
            }
        }
        after(targets.recyclerScroll) { call ->
            if (appearance.floating() && appearance.autoHide()) {
                val list = call.argument(0) as? View
                val dy = call.argument(2) as Int
                if (list != null && dy != 0) {
                    val state = targets.recyclerCurrentState.invoke(list) as Int
                    homeSession(list)?.recyclerScrolled(list, dy, state)
                }
            }
        }
        after(targets.recyclerState) { call ->
            if (appearance.floating() && appearance.autoHide()) {
                val list = call.argument(0) as? View
                if (list != null) homeSession(list)?.scrollState(list, call.argument(1) as Int)
            }
        }
        NativeFrostHandoff.install(context, targets.frostEnabledGetter, targets.frostEnabledSetter)
        context.modify(targets.frost) { call ->
            if (active() && onMain()) (call.receiver() as? View)?.let { view ->
                windows.values.firstOrNull { it.active() && it.ownsFrost(view) }?.claimFrost(view)
            }
            NativeFrostHandoff.interceptRequest(call)
        }
        registered = true
        application.registerActivityLifecycleCallbacks(this)
        bootstrapPending = true
        check(main.post(bootstrap)) { "Home bar bootstrap queue rejected" }
    }

    private val bootstrap = Runnable {
        bootstrapPending = false
        if (active()) safely {
            HostRecoverySignals.resumedActivity()?.let { recover(it) }
        }
    }
    private fun recover(activity: Activity) {
        requireMain()
        if (!active() || activity.isDestroyed || activity.isFinishing) return
        val mainTab = targets.mainTab(activity) ?: return
        val existing = windows[mainTab]
        if (existing != null) { attachWindow(mainTab); return }
        // The hierarchy may be created before its first window attachment. The renderer has
        // an explicit session parent Recomposer and supports mounting at this point; waiting
        // for a later resume needlessly leaves native navigation on the initial frame.
        targets.pager(mainTab) ?: return
        attachWindow(mainTab)
    }
    private fun attachWindow(mainTab: Any) {
        val session = prepare(mainTab) ?: return
        try { session.attach() } catch (failure: Throwable) {
            val hasSurvivor = windows.values.any { it !== session && it.active() }
            try {
                if (session.close()) windows.remove(mainTab)
            } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            retirementPending = windows.values.any { it.needsCleanup() }
            if (hasSurvivor || failure is java.util.concurrent.RejectedExecutionException) {
                // A refused renderer accepted no graphics resource. Keep the native bar and
                // hooks usable; a later STARTED/RESUMED event can retry without a new generation.
                context.report(failure)
                retryRetiredWindows()
            } else failed(failure)
        }
    }
    private fun prepare(mainTab: Any): WindowSession? {
        requireMain()
        windows[mainTab]?.let { return it }
        if (windows.size >= MAX_WINDOWS) return null
        return WindowSession(mainTab).also { windows[mainTab] = it }
    }
    private fun homeSession(view: View?): WindowSession? {
        if (view == null) return null
        // Hierarchy identity is authoritative: a native inflater need not expose an Activity context.
        var ancestor = view.parent as? View
        var depth = 0
        while (ancestor != null && depth++ < 48) {
            val session = windows.values.firstOrNull { it.pager === ancestor }
            if (session != null) return session.takeIf { it.active() && it.selected == it.pages.indexOf(0) }
            ancestor = ancestor.parent as? View
        }
        val activity = activityOf(view) ?: return null
        return windows.values.firstOrNull {
            it.active() && it.activity === activity && it.selected == it.pages.indexOf(0)
        }
    }
    private fun publishRecent(controller: Any?) {
        if (controller == null) return
        val context = targets.recentControllerContext.get(controller) as? Context ?: return
        val activity = activityOf(context) ?: return
        val session = windows.values.firstOrNull { it.active() && it.activity === activity } ?: return
        val open = targets.recentOpenState.getBoolean(controller)
        if (session.recentHidden == open) return
        session.recentHidden = open
        session.publish()
    }

    private inner class WindowSession(val mainTab: Any) : HomeBarUi.Callbacks {
        val pages = NATIVE_PAGES
        var activity: Activity? = targets.mainTabActivity.get(mainTab) as? Activity
        var pager: ViewGroup? = null
        var bottom: ViewGroup? = null
        var adapter: Any? = null
        var ui: HomeBarUi? = null
        private val children = ArrayList<Pair<View, ViewGroup.LayoutParams>>(8)
        private val frost = ArrayList<View>(2)
        private val mutationTargets = java.util.WeakHashMap<View, Boolean>()
        private var listener: View.OnClickListener? = null
        private var probe: View? = null
        private var attached = false
        private var positioning = false
        @Volatile private var retiring = false
        private var recreateAfterCleanup = false
        var hostStarted = true
        private var lastTap = 0L
        private var lastState: HomeBarUi.State? = null
        private var lastAppearance = appearance
        val unreadChanged = BooleanArray(4)
        var selected = 0
        var target = 0
        var offset = 0f
        var unread = 0
        var contactUnread = 0
        var finderUnread = 0
        var finderDot = false
        var recentHidden = false
        var scrollHidden = false
        private var scrollPosition = -1
        private var scrollTop = 0
        private var draggingList: WeakReference<View>? = null
        override fun active() = this@HomeBarOwner.active() && !retiring
        fun needsCleanup() = retiring
        fun resizeRecoveryActivity(): Activity? = activity?.takeIf {
            recreateAfterCleanup && hostStarted && !it.isDestroyed && !it.isFinishing
        }
        override fun cleanupReady() {
            try { queueCleanup() } catch (failure: Throwable) { context.report(failure) }
        }
        fun owns(view: View): Boolean = activity === activityOf(view)

        fun attach() {
            requireMain()
            if (!active()) return
            if (attached) { positionBar(); return }
            activity = targets.mainTabActivity.get(mainTab) as Activity
            pager = targets.pager(mainTab) ?: return
            adapter = targets.mainTabAdapter.get(mainTab) ?: return
            val content = pager?.parent as? ViewGroup ?: return
            val nativeBottom = (0 until content.childCount).map { content.getChildAt(it) }
                .singleOrNull { targets.bottomType.isInstance(it) } as? ViewGroup ?: return
            bottom = nativeBottom
            unread = targets.initialUnread.invoke(nativeBottom) as Int
            contactUnread = targets.initialContactUnread.invoke(nativeBottom) as Int
            finderUnread = targets.initialFinderUnread.invoke(nativeBottom) as Int
            finderDot = targets.initialFinderDot.invoke(nativeBottom) as Boolean
            check(nativeBottom.childCount <= MAX_NATIVE_CHILDREN) { "Home bar native children exceed budget" }
            for (index in 0 until nativeBottom.childCount) {
                val child = nativeBottom.getChildAt(index)
                children += child to child.layoutParams
            }
            listener = targets.bottomClick.get(nativeBottom) as? View.OnClickListener
            probe = View(activity).apply { tag = 0 }
            val current = targets.pagerCurrent.invoke(pager) as Int
            selected = current; target = current
            if (pages.isNotEmpty()) {
                val icons = nativeIcons(nativeBottom)
                val tabs = pages.map { HomeBarUi.Tab(it, S.tabLabel(it), icons[it]) }
                ui = try {
                    HomeBarUi.create(checkNotNull(activity), checkNotNull(pager), tabs, appearance, state(), this)
                } catch (failure: HomeBarUi.CreationFailure) {
                    ui = failure.pendingRenderer()
                    throw failure
                }
                ui!!.lifecycle(if (activity?.hasWindowFocus() == true) HomeBarUi.RESUMED else HomeBarUi.STARTED)
                iconLoader.request(this, appearance.iconReferences())
            }
            // Retain every detached native child before mutation, including a setter throwing after write.
            attached = true
            // Mount and establish the real composition before suppressing native navigation.
            // addView may assign a parent and then throw from Compose's attach callback.
            positionBar()
            if (!active()) return
            suppressExistingFrost()
            for ((child, _) in children) if (child.parent === nativeBottom) nativeBottom.removeView(child)
        }
        private fun nativeIcons(root: ViewGroup): Map<Int, View> {
            val result = HashMap<Int, View>(4)
            val stack = java.util.ArrayDeque<View>()
            stack.add(root)
            var visited = 0
            while (stack.isNotEmpty()) {
                check(++visited <= 128) { "Home bar icon discovery exceeds native tree budget" }
                val view = stack.removeLast()
                if (view.javaClass.name == "com.tencent.mm.ui.TabIconView") {
                    var parent = view.parent as? View
                    var depth = 0
                    while (parent != null && parent.tag !is Int && depth++ < 8) parent = parent.parent as? View
                    (parent?.tag as? Int)?.let { index -> if (index in NATIVE_PAGES) result[index] = view }
                }
                if (view is ViewGroup) for (index in 0 until view.childCount) stack.add(view.getChildAt(index))
            }
            return result
        }
        fun positionBar() {
            if (!active() || !attached || positioning) return
            positioning = true
            try {
                val nativeBottom = bottom ?: return
                val bar = ui?.view() ?: return
                val content = pager?.parent as? ViewGroup ?: return
                val floating = appearance.floating()
                val parent = if (floating) content else nativeBottom
                val needsMount = bar.parent !== parent
                if (needsMount) {
                    (bar.parent as? ViewGroup)?.removeView(bar)
                    mutate(content) { content.clipChildren = false; content.clipToPadding = false }
                    (bar as? ViewGroup)?.let { it.clipChildren = false; it.clipToPadding = false }
                    bar.z = if (floating) checkNotNull(pager).z + 1f else 0f
                    val params = if (floating) FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM) else ViewGroup.LayoutParams(-1, -2)
                    parent.addView(bar, if (floating) content.indexOfChild(pager) else -1, params)
                    // Mount only after a real parent transition. Mounting can synchronously dispatch
                    // attachment/layout callbacks; the guard prevents those callbacks re-entering this
                    // method and recursively recreating the same Compose composition.
                    ui?.mounted()
                }
                if (!active()) return
                val visibility = if (floating) View.GONE else View.VISIBLE
                if (nativeBottom.visibility != visibility) mutate(nativeBottom) { nativeBottom.visibility = visibility }
            } finally {
                positioning = false
            }
        }
        private fun mutate(view: View, action: () -> Unit) {
            if (!mutationTargets.containsKey(view)) {
                check(mutationTargets.size < 32) { "Home bar window restoration capacity exceeded" }
                mutationTargets[view] = true
            }
            ledger.mutate(view, action)
        }
        private fun state() = HomeBarUi.State(selected, target, offset, unread, contactUnread,
            finderUnread, finderDot, recentHidden, scrollHidden)
        fun publish() {
            if (!active() || !onMain()) return
            val next = state()
            if (next != lastState) { ui?.update(next); lastState = next }
        }
        fun applyConfiguration() {
            if (!active()) return
            if (appearance.floating() != lastAppearance.floating() || appearance.autoHide() != lastAppearance.autoHide()) {
                resetScroll()
            }
            val iconsChanged = lastAppearance.iconReferences() != appearance.iconReferences()
            lastAppearance = appearance
            ui?.configure(appearance)
            if (iconsChanged) iconLoader.request(this, appearance.iconReferences())
            positionBar()
            publish()
        }
        override fun select(pagerIndex: Int) {
            if (!active() || !onMain() || pagerIndex !in pages.indices) return
            targets.tabClick.invoke(adapter, pages[pagerIndex])
        }
        override fun tapSelected(pagerIndex: Int) {
            if (!active() || !onMain() || pagerIndex !in pages.indices) return
            val home = pages[pagerIndex] == 0
            val click = listener
            if (home && click != null && SystemClock.uptimeMillis() - lastTap <= 300L) {
                click.onClick(probe); click.onClick(probe)
                lastTap = SystemClock.uptimeMillis()
            } else {
                select(pagerIndex)
                lastTap = if (home) SystemClock.uptimeMillis() else 0L
            }
        }
        override fun longPress(pagerIndex: Int): Boolean {
            if (!active() || !onMain() || pages.getOrNull(pagerIndex) != 2) return false
            val host = activity ?: return false
            host.startActivity(Intent().setClassName("com.tencent.mm", "com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI"))
            return true
        }
        override fun reserve(bytes: Long): AutoCloseable = renderResources.reserve(bytes)
        override fun failure(failure: Throwable) {
            if (!active()) return
            // Renderer failures retire only this window. A larger source needs fresh viewport
            // admission after disposal; real allocation/rendering failures await host lifecycle.
            recreateAfterCleanup = failure is HomeBarUi.SourceViewportChanged
            retiring = true
            retirementPending = true
            try {
                if (!recreateAfterCleanup) context.report(failure)
            } finally { queueCleanup() }
        }
        /** Only consumed motion from the current touch drag changes the bar, not layout replay/bounce. */
        fun scrollState(list: View, state: Int) {
            if (state != 1) {
                if (draggingList?.get() === list) draggingList = null
                return
            }
            if (draggingList?.get() === list) return
            draggingList = WeakReference(list)
            if (list is AbsListView) {
                val first = list.getChildAt(0)
                scrollPosition = if (first == null) -1 else list.firstVisiblePosition
                scrollTop = first?.top ?: 0
            }
        }
        fun listScrolled(list: AbsListView, position: Int, top: Int) {
            if (draggingList?.get() !== list) return
            if (scrollPosition >= 0 && (position != scrollPosition || top != scrollTop)) {
                publishScrollVisibility(if (position == scrollPosition) top < scrollTop else position > scrollPosition)
            }
            scrollPosition = position; scrollTop = top
        }
        fun recyclerScrolled(list: View, dy: Int, state: Int) {
            if (state != RECYCLER_DRAGGING) {
                if (draggingList?.get() === list) draggingList = null
                return
            }
            // Native scroll state is authoritative in the consumed-dy callback. Keep the weak
            // identity only for bounded gesture cleanup; never require its separate callback first.
            if (draggingList?.get() !== list) draggingList = WeakReference(list)
            publishScrollVisibility(dy > 0)
        }
        fun resetScroll() {
            scrollHidden = false; draggingList = null; scrollPosition = -1
        }
        private fun publishScrollVisibility(hidden: Boolean) {
            if (scrollHidden == hidden) return
            scrollHidden = hidden
            publish()
        }
        // 3180 LauncherUIBottomTabView.onLayout updates only direct FrostedContentView
        // children of its pager. An Activity can also host cached chats/other frost roots.
        fun ownsFrost(view: View): Boolean = pager != null && view.parent === pager
        private fun releaseFrost(view: View) {
            if (windows.values.none { other -> other !== this && other.frost.any { it === view } }) {
                NativeFrostHandoff.release(view, frostOwner)
            }
            frost.removeAll { it === view }
        }
        fun claimFrost(view: View) {
            if (!ownsFrost(view)) return
            // Native page roots can be replaced without destroying the Activity. Return only
            // departed claims before admitting replacements; a failed release stays charged.
            for (index in frost.lastIndex downTo 0) {
                val previous = frost[index]
                if (!ownsFrost(previous)) releaseFrost(previous)
            }
            if (frost.none { it === view }) {
                check(frost.size < 4) { "Home bar frost restoration capacity exceeded" }
                frost += view
            }
            NativeFrostHandoff.claim(view, frostOwner, targets.frostEnabledGetter, targets.frostEnabledSetter)
        }
        private fun suppressExistingFrost() {
            val source = pager ?: return
            // No decor/tree scan: these are the native bottom bar's exact targets.
            for (index in 0 until source.childCount) {
                val view = source.getChildAt(index)
                if (targets.frost.declaringClass.isInstance(view)) claimFrost(view)
            }
        }
        fun close(): Boolean {
            requireMain()
            retiring = true
            iconLoader.remove(this)
            var first: Throwable? = null
            var pending = false
            fun retire(action: () -> Unit) {
                try { action() } catch (failure: Throwable) {
                    pending = true
                    if (first == null) first = failure else first!!.addSuppressed(failure)
                }
            }
            retire {
                ui?.let { renderer ->
                    renderer.close()
                    if (renderer.cleanupComplete()) {
                        (renderer.view().parent as? ViewGroup)?.removeView(renderer.view())
                        ui = null
                    } else pending = true
                }
            }
            val nativeBottom = bottom
            if (nativeBottom != null) for ((index, entry) in children.withIndex()) retire {
                val (child, params) = entry
                if (child.parent == null) nativeBottom.addView(child, minOf(index, nativeBottom.childCount), params)
                else check(child.parent === nativeBottom) { "Home bar native child now belongs to another parent" }
            }
            if (nativeBottom != null) {
                val methods = arrayOf(targets.unread, targets.contactUnread, targets.finderUnread, targets.finderDot)
                val values: Array<Any> = arrayOf(unread, contactUnread, finderUnread, finderDot)
                for (index in unreadChanged.indices) if (unreadChanged[index]) retire {
                    methods[index].invoke(nativeBottom, values[index])
                    unreadChanged[index] = false
                }
            }
            val frostIterator = frost.iterator()
            while (frostIterator.hasNext()) {
                val request = frostIterator.next()
                retire {
                    // Each window keeps its own bounded restoration debt. Release the shared
                    // feature claim only after the last window relinquishes this exact View.
                    // A failed last release leaves the local entry available for cleanup retry.
                    if (windows.values.none { other ->
                            other !== this && other.frost.any { it === request }
                        }) NativeFrostHandoff.release(request, frostOwner)
                    frostIterator.remove()
                }
            }
            // A retired Activity must release its own view claims while another window remains
            // active. Whole-generation close uses ledger.close after invalidation instead.
            if (this@HomeBarOwner.active()) {
                val mutations = mutationTargets.keys.iterator()
                while (mutations.hasNext()) {
                    val view = mutations.next()
                    retire { ledger.release(view); mutations.remove() }
                }
            }
            first?.let { throw it }
            if (pending) return false
            mutationTargets.clear()
            children.clear(); listener = null; probe = null
            adapter = null; bottom = null; pager = null; activity = null
            return true
        }

    }
    private fun applyConfiguration(values: Map<String, Any>) {
        if (!active()) return
        val next = configuration { key -> values[key.id()] ?: key.defaultValue() }
        // Palette changes are delivered by the same configuration event even when no
        // home-bar appearance option changed. The renderer compares its theme snapshot.
        appearance = next
        synchronized(this) {
            if (refreshPending || !active()) return
            refreshPending = true
            check(main.post(refresh)) { "Home bar update queue rejected" }
        }
    }
    private val refresh = Runnable {
        synchronized(this) { refreshPending = false }
        if (active()) safely { windows.values.forEach { it.applyConfiguration() } }
    }
    override fun close() {
        closed = true
        var failure: Throwable? = null
        fun attempt(action: () -> Unit) {
            try { action() } catch (problem: Throwable) {
                if (failure == null) failure = problem else failure?.addSuppressed(problem)
            }
        }
        attempt { main.removeCallbacks(bootstrap); bootstrapPending = false }
        attempt { main.removeCallbacks(refresh); refreshPending = false }
        if (registered) attempt {
            application.unregisterActivityLifecycleCallbacks(this)
            registered = false
        }
        attempt { iconLoader.close() }
        if (!complete) attempt {
            if (onMain()) cleanOnMain() else queueCleanup()
        }
        failure?.let { throw it }
    }
    /** Completion signals merge into the existing bounded main cleanup slot; never poll. */
    private fun queueCleanup() {
        // A synchronous owner-close pass is already reconciling this ledger/renderer signal.
        // Queue only signals that arrive after the pass or from a non-main completion thread.
        if (onMain() && cleanupRunning) return
        synchronized(this) {
            if (complete || cleanupPending || (!closed && !retirementPending)) return
            cleanupPending = true
            if (!main.post(cleanup)) {
                cleanupPending = false
                error("Home bar cleanup queue rejected")
            }
        }
    }
    private fun retryRetiredWindows() {
        if (!retirementPending) return
        try { queueCleanup() } catch (failure: Throwable) { context.report(failure) }
    }
    private val cleanup = Runnable {
        synchronized(this) { cleanupPending = false }
        try { cleanOnMain() } catch (failure: Throwable) { context.report(failure) }
    }
    private fun cleanOnMain() {
        requireMain()
        if (cleanupRunning) return
        var first: Throwable? = null
        val recoveries = ArrayList<Activity>(MAX_WINDOWS)
        cleanupRunning = true
        try {
            val iterator = windows.entries.iterator()
            while (iterator.hasNext()) {
                val session = iterator.next().value
                if (!closed && !session.needsCleanup()) continue
                // close() clears activity on success. Retain a recovery target only for this
                // pass; incomplete/failed disposal keeps the marker and its charged session.
                val recovery = if (active()) session.resizeRecoveryActivity() else null
                try {
                    if (session.close()) {
                        iterator.remove()
                        if (recovery != null) recoveries += recovery
                    }
                } catch (failure: Throwable) {
                    if (first == null) first = failure else first.addSuppressed(failure)
                }
            }
            retirementPending = windows.values.any { it.needsCleanup() }
            if (closed) ledger.close()
            if (closed && windows.isEmpty() && ledger.cleanupComplete() && iconLoader.cleanupComplete()
                && renderResources.outstanding() == 0 && !registered && !bootstrapPending && !refreshPending && !cleanupPending) {
                complete = true
                if (activeOwner === this) activeOwner = null
                HostRecoverySignals.uiCleanupCompleted(cleanupToken)
            }
        } finally {
            cleanupRunning = false
        }
        // Re-admission may fail its real quota and retire again; do not turn that into a
        // resize loop. A peer's cleanup error must not skip a successfully released window.
        for (activity in recoveries) if (active()) {
            try { recover(activity) }
            catch (failure: Throwable) { if (first == null) first = failure else first.addSuppressed(failure) }
        }
        first?.let { throw it }
    }
    override fun cleanupComplete() = complete && iconLoader.cleanupComplete() && !registered && !bootstrapPending && !refreshPending && !cleanupPending
    override fun onActivityCreated(activity: Activity, state: Bundle?) { }
    override fun onActivityStarted(activity: Activity) {
        if (!active()) return
        retryRetiredWindows()
        safely {
            recover(activity)
            windows.values.filter { it.activity === activity }.forEach {
                it.hostStarted = true
                it.ui?.lifecycle(HomeBarUi.STARTED)
            }
        }
    }
    override fun onActivityResumed(activity: Activity) {
        if (!active()) return
        retryRetiredWindows()
        safely {
            recover(activity)
            windows.values.filter { it.activity === activity }.forEach {
                it.hostStarted = true
                it.ui?.lifecycle(HomeBarUi.RESUMED)
            }
        }
    }
    override fun onActivityPaused(activity: Activity) {
        if (active()) safely {
            windows.values.filter { it.activity === activity }.forEach {
                it.hostStarted = true
                it.ui?.lifecycle(HomeBarUi.STARTED)
            }
        }
    }
    override fun onActivityStopped(activity: Activity) {
        if (active()) safely {
            windows.values.filter { it.activity === activity }.forEach {
                it.hostStarted = false
                it.ui?.lifecycle(HomeBarUi.CREATED)
            }
        }
    }
    override fun onActivityDestroyed(activity: Activity) {
        if (!onMain()) return
        var failure: Throwable? = null
        val iterator = windows.entries.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next().value
            if (session.activity === activity) try {
                session.hostStarted = false
                retirementPending = true
                if (session.close()) iterator.remove()
            }
            catch (problem: Throwable) {
                if (failure == null) failure = problem else failure.addSuppressed(problem)
            }
        }
        retirementPending = windows.values.any { it.needsCleanup() }
        if (failure != null) {
            context.report(failure)
            retryRetiredWindows()
        }
    }
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { }

    companion object {
        private const val MAX_WINDOWS = 2
        private const val MAX_NATIVE_CHILDREN = 16
        private const val RECYCLER_DRAGGING = 1
        private val NATIVE_PAGES = listOf(0, 1, 2, 3)
        @Volatile private var activeOwner: HomeBarOwner? = null
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            context.requireHostCapability(HostCapability.HOME_BAR_RENDER)
            context.requireHostCapability(HostCapability.DEX)
            check(activeOwner == null) { "Previous home bar generation cleanup pending" }
            val owner = HomeBarOwner(context, application)
            context.own(owner)
            activeOwner = owner
            owner.start()
        }
        @JvmStatic fun configure(values: Map<String, Any>) {
            val owner = activeOwner ?: return
            try { owner.applyConfiguration(values) } catch (failure: Throwable) { owner.failed(failure) }
        }
        private fun activityOf(source: Context): Activity? {
            var current = source
            repeat(16) {
                if (current is Activity) return current
                val next = (current as? android.content.ContextWrapper)?.baseContext ?: return null
                if (next === current) return null
                current = next
            }
            return null
        }
        private fun activityOf(view: View): Activity? = activityOf(view.context)
        private fun configuration(value: (com.nice.mm.core.config.SettingKey<*>) -> Any): HomeBarUi.Configuration {
            val customIcons = value(S.CUSTOM_ICONS) as Boolean
            return HomeBarUi.Configuration(value(S.FLOATING) as Boolean, value(S.AUTO_HIDE) as Boolean,
                value(S.BACKDROP) as Boolean, value(S.FINDER_BADGE) as Boolean,
                value(S.HIDE_LABELS) as Boolean, value(S.NATIVE_ICONS) as Boolean,
                value(S.BLUR_RADIUS) as Int, value(S.SCALE_PERCENT) as Int,
                if (customIcons) S.SLOTS.map { value(it.label()) as String } else emptyList(),
                if (customIcons) S.SLOTS.map { value(it.icon()) as String } else emptyList())
        }
    }
}
