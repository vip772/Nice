package com.nice.mm.runtime.host.homebar

import android.app.Activity
import android.app.Application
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
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.NativeFrostHandoff
import com.nice.mm.runtime.host.floating.FloatingMutationLedger
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.reflect.Method
import java.util.IdentityHashMap
import kotlin.math.abs

/** One generation owns hooks, native children, renderer, graphics permits and main-thread cleanup. */
class HomeBarOwner private constructor(
    private val context: FeatureContext,
    private val application: Application,
) : DeferredCleanup, Application.ActivityLifecycleCallbacks {
    private val main = Handler(Looper.getMainLooper())
    private val cleanupToken = HostRecoverySignals.uiCleanupToken()
    private val ledger = FloatingMutationLedger(context, 32)
    private val windows = IdentityHashMap<Any, WindowSession>()
    private val remap = ThreadLocal<Boolean>()
    private val animate = ThreadLocal<Boolean>()
    private val logicalCount = ThreadLocal<Boolean>()
    private val requestedPages = S.visibleTabIndices(context.setting(S.TAB_ORDER), context.setting(S.ENABLED_TABS))
    private val renderResources = context.capability(HostDomains.HOME_BAR_RENDER).get()
    private lateinit var targets: HomeBarTargets
    @Volatile private var appearance = configuration { key -> context.setting(key) }
    @Volatile private var animatePages = context.setting(S.ANIMATE_PAGE_CHANGE)
    @Volatile private var closed = false
    @Volatile private var complete = false
    @Volatile private var registered = false
    @Volatile private var bootstrapPending = false
    @Volatile private var refreshPending = false
    @Volatile private var cleanupPending = false
    private var reported = false
    private var recentHidden = false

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
        context.modify(method) { call ->
            val result = call.proceed()
            if (active() && onMain()) safely { callback(call) }
            result
        }
    }
    private fun adapterSession(adapter: Any?) = adapter?.let { windows[targets.adapterMainTab.get(it)] }
    private fun pagerSession(pager: Any?) = windows.values.firstOrNull {
        it.pager === pager || targets.mainTabPager.get(it.mainTab) === pager
    }
    private fun bottomSession(bottom: Any?) = windows.values.firstOrNull {
        it.bottom === bottom || bottom is View && it.owns(bottom)
    }

    private fun start() {
        HostEnvironment.requireWorker()
        targets = HomeBarTargets(context, application.classLoader)
        context.modify(targets.create) { call ->
            val mainTab = call.receiver() ?: return@modify call.proceed()
            // A fresh MainTabUI has no positional FragmentStatePagerAdapter cache yet.
            val session = if (active() && onMain()) prepare(mainTab, requestedPages) else null
            val result = call.proceed()
            if (active() && session != null) safely { session.attach() }
            result
        }
        context.modify(targets.adapterCount) { call ->
            val native = call.proceed()
            val session = adapterSession(call.receiver())
            if (session == null || !session.mapsPages()) native
            else if (logicalCount.get() == true) 4 else session.pages.size
        }
        context.modify(targets.adapterItem) { call ->
            val session = adapterSession(call.receiver())
            if (session != null && session.mapsPages()) {
                val index = call.argument(0) as Int
                check(index in session.pages.indices) { "Home bar pager index outside frozen page set" }
                call.argument(0, session.pages[index])
            }
            call.proceed()
        }
        context.modify(targets.pageScrolled) { call ->
            val session = adapterSession(call.receiver())
            val index = call.argument(0) as Int
            if (session != null && session.mapsPages() && index in session.pages.indices)
                call.argument(0, session.pages[index])
            try {
                val result = call.proceed()
                if (active() && onMain() && session != null) {
                    session.selected = index
                    session.offset = call.argument(1) as Float
                    if (index != session.pages.indexOf(0)) {
                        recentHidden = false
                        session.scrollHidden = false
                        session.scrollUpdated = false
                    }
                    session.publish()
                }
                result
            } finally { call.argument(0, index) }
        }
        context.modify(targets.pageSelected) { call ->
            val session = adapterSession(call.receiver())
            val index = call.argument(0) as Int
            if (session != null && session.mapsPages() && index in session.pages.indices)
                call.argument(0, session.pages[index])
            try {
                val result = call.proceed()
                if (active() && onMain() && session != null) {
                    session.target = index
                    session.publish()
                }
                result
            } finally { call.argument(0, index) }
        }
        context.modify(targets.tabClick) { call ->
            val session = adapterSession(call.receiver())
            if (session == null || !session.mapsPages()) return@modify call.proceed()
            if (call.argument(0) !in session.pages) return@modify null
            val previousRemap = remap.get(); val previousAnimate = animate.get()
            remap.set(true); animate.set(true)
            try { call.proceed() } finally {
                restore(remap, previousRemap); restore(animate, previousAnimate)
            }
        }
        context.modify(targets.change) { call ->
            val session = windows[call.receiver()]
            if (session == null || !session.mapsPages()) return@modify call.proceed()
            var logical = call.argument(0) as Int
            if (logical !in session.pages) { logical = session.pages.first(); call.argument(0, logical) }
            val previousRemap = remap.get(); val previousLogical = logicalCount.get()
            remap.set(true); logicalCount.set(true)
            try {
                val result = call.proceed()
                val pager = session.pager
                val index = session.pages.indexOf(logical)
                if (active() && pager != null && index >= 0 && targets.pagerCurrent.invoke(pager) != index)
                    targets.pagerSet.invoke(pager, index, false)
                result
            } finally { restore(remap, previousRemap); restore(logicalCount, previousLogical) }
        }
        for (method in listOf(targets.pagerSet, targets.pagerSetNotify)) context.modify(method) { call ->
            val session = pagerSession(call.receiver())
            if (session != null && session.mapsPages() && remap.get() == true) {
                val index = session.pages.indexOf(call.argument(0) as Int)
                if (index >= 0) call.argument(0, index)
                logicalCount.set(false)
                if (animatePages && animate.get() == true) call.argument(1, true)
            }
            call.proceed()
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
        after(targets.recentHide) { recentHidden = true; windows.values.forEach { it.publish() } }
        after(targets.recentClose) { recentHidden = false; windows.values.forEach { it.publish() } }
        after(targets.listScroll) { call ->
            if (appearance.floating() && appearance.autoHide()) {
                val list = call.receiver() as? AbsListView
                val first = list?.getChildAt(0)
                if (first != null) homeSession()?.scroll(call.argument(1) as Int, first.top)
            }
        }
        after(targets.listState) { call -> homeSession()?.scrollState(call.argument(1) as Int) }
        after(targets.recyclerScroll) { call ->
            if (appearance.floating() && appearance.autoHide()) {
                val list = call.argument(0) as? ViewGroup
                if (list != null) {
                    val index = targets.recyclerFirst.invoke(list) as Int
                    val first = list.getChildAt(0)
                    if (index >= 0 && first != null) homeSession()?.scroll(index, first.top)
                }
            }
        }
        after(targets.recyclerState) { call -> homeSession()?.scrollState(call.argument(1) as Int) }
        NativeFrostHandoff.install(context, targets.frostEnabledGetter, targets.frostEnabledSetter)
        context.modify(targets.frost) { call ->
            if (active() && onMain()) (call.receiver() as? View)?.let { view ->
                windows.values.firstOrNull { it.active() && it.owns(view) }?.claimFrost(view)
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
        if (existing != null) { existing.attach(); return }
        // Cached positional adapters cannot be hot-reinterpreted. The source applies structural
        // settings at launch; an already-created host retains its native page set until recreation.
        val pager = targets.pager(mainTab)
        if (!pager.isAttachedToWindow) return
        prepare(mainTab, NATIVE_PAGES).attach()
    }
    private fun prepare(mainTab: Any, pages: List<Int>): WindowSession {
        requireMain()
        windows[mainTab]?.let { return it }
        check(windows.size < MAX_WINDOWS) { "Home bar window capacity exceeded" }
        return WindowSession(mainTab, pages.toList()).also { windows[mainTab] = it }
    }
    private fun homeSession() = windows.values.firstOrNull {
        it.selected == it.pages.indexOf(0) && it.activity?.hasWindowFocus() == true
    }

    private inner class WindowSession(val mainTab: Any, val pages: List<Int>) : HomeBarUi.Callbacks {
        var activity: Activity? = targets.mainTabActivity.get(mainTab) as? Activity
        var pager: ViewGroup? = null
        var bottom: ViewGroup? = null
        var adapter: Any? = null
        var ui: HomeBarUi? = null
        private val children = ArrayList<Pair<View, ViewGroup.LayoutParams>>(8)
        private val frost = ArrayList<View>(2)
        private val frostOwner = Any()
        private var listener: View.OnClickListener? = null
        private var probe: View? = null
        private var attached = false
        private var retiring = false
        private var lastTap = 0L
        private var lastState: HomeBarUi.State? = null
        private var lastAppearance = appearance
        private var pagerRestore: HomeBarPagerRestore? = null
        val unreadChanged = BooleanArray(4)
        var selected = 0
        var target = 0
        var offset = 0f
        var unread = 0
        var contactUnread = 0
        var finderUnread = 0
        var finderDot = false
        var scrollHidden = false
        var scrollUpdated = false
        private var scrollPosition = -1
        private var scrollTop = 0
        private var scrollingManually = false
        private var dragSawDownward = false
        fun mapsPages() = active() && !retiring && pages.isNotEmpty()
        override fun active() = this@HomeBarOwner.active() && !retiring
        fun owns(view: View): Boolean = activity === activityOf(view)

        fun attach() {
            requireMain()
            if (!active()) return
            if (attached) { positionBar(); return }
            activity = targets.mainTabActivity.get(mainTab) as Activity
            pager = targets.pager(mainTab)
            adapter = targets.mainTabAdapter.get(mainTab)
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
            }
            // Retain every detached native child before mutation, including a setter throwing after write.
            attached = true
            suppressExistingFrost(checkNotNull(activity).window.decorView)
            for ((child, _) in children) if (child.parent === nativeBottom) nativeBottom.removeView(child)
            positionBar()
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
            if (!active() || !attached) return
            val nativeBottom = bottom ?: return
            val bar = ui?.view()
            val content = pager?.parent as? ViewGroup ?: return
            val floating = appearance.floating() || pages.isEmpty()
            ledger.mutate(nativeBottom) { nativeBottom.visibility = if (floating) View.GONE else View.VISIBLE }
            if (bar == null) return
            val parent = if (floating) content else nativeBottom
            if (bar.parent === parent) return
            (bar.parent as? ViewGroup)?.removeView(bar)
            ledger.mutate(content) { content.clipChildren = false; content.clipToPadding = false }
            (bar as? ViewGroup)?.let { it.clipChildren = false; it.clipToPadding = false }
            bar.z = if (floating) checkNotNull(pager).z + 1f else 0f
            val params = if (floating) FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM) else ViewGroup.LayoutParams(-1, -2)
            parent.addView(bar, if (floating) content.indexOfChild(pager) else -1, params)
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
                scrollHidden = false; scrollUpdated = false; scrollingManually = false; dragSawDownward = false
            }
            lastAppearance = appearance
            ui?.configure(appearance)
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
        override fun failure(failure: Throwable) = failed(failure)
        fun scrollState(state: Int) {
            scrollingManually = state == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL
            if (scrollingManually) dragSawDownward = false
        }
        fun scroll(position: Int, top: Int) {
            val down = if (scrollPosition == position) top < scrollTop else position > scrollPosition
            val changed = if (scrollPosition == position) abs(scrollTop - top) > 1 else true
            if (scrollingManually && down) dragSawDownward = true
            val bounce = down && !scrollingManually && !dragSawDownward && position == scrollPosition
            if (changed && scrollUpdated && (down || scrollingManually) && !bounce) {
                scrollHidden = down
                publish()
            }
            scrollPosition = position; scrollTop = top; scrollUpdated = true
        }
        fun claimFrost(view: View) {
            if (frost.none { it === view }) {
                check(frost.size < 4) { "Home bar frost restoration capacity exceeded" }
                frost += view
            }
            NativeFrostHandoff.claim(view, frostOwner, targets.frostEnabledGetter, targets.frostEnabledSetter)
        }
        private fun suppressExistingFrost(root: View) {
            val pending = java.util.ArrayDeque<View>()
            pending.add(root)
            var visited = 0
            while (pending.isNotEmpty()) {
                check(++visited <= 4096) { "Home bar frost discovery exceeds native tree budget" }
                val view = pending.removeLast()
                if (targets.frost.declaringClass.isInstance(view)) claimFrost(view)
                if (view is ViewGroup) for (index in 0 until view.childCount) pending.add(view.getChildAt(index))
            }
        }
        fun close(): Boolean {
            requireMain()
            retiring = true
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
            // Every independent native resource is restored even if another cleanup failed.
            retire { if (!restorePager()) pending = true }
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
                    NativeFrostHandoff.release(request, frostOwner)
                    frostIterator.remove()
                }
            }
            first?.let { throw it }
            if (pending) return false
            children.clear(); listener = null; probe = null
            adapter = null; bottom = null; pager = null; activity = null
            return true
        }
        private fun restorePager(): Boolean {
            if (pages == NATIVE_PAGES || pages.isEmpty()) return true
            val host = activity ?: targets.mainTabActivity.get(mainTab) as? Activity ?: return true
            val nativePager = pager ?: targets.mainTabPager.get(mainTab) ?: return true
            val nativeAdapter = adapter ?: targets.mainTabAdapter.get(mainTab) ?: return true
            val currentIndex = targets.pagerCurrent.invoke(nativePager) as Int
            val logicalItem = pages.getOrNull(currentIndex)
                ?: pages.getOrElse(target) { pages.first() }
            val restore = pagerRestore ?: HomeBarPagerRestore(targets, host, nativePager, mainTab,
                nativeAdapter, logicalItem, true).also { pagerRestore = it }
            return restore.restore()
        }
    }
    private fun applyConfiguration(values: Map<String, Any>) {
        if (!active()) return
        animatePages = values[S.ANIMATE_PAGE_CHANGE.id()] as? Boolean ?: S.ANIMATE_PAGE_CHANGE.defaultValue()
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
        if (!complete) attempt {
            if (onMain()) cleanOnMain() else synchronized(this) {
                if (!cleanupPending) {
                    cleanupPending = true
                    if (!main.post(cleanup)) {
                        cleanupPending = false
                        error("Home bar cleanup queue rejected")
                    }
                }
            }
        }
        failure?.let { throw it }
    }
    private val cleanup = Runnable {
        synchronized(this) { cleanupPending = false }
        try { cleanOnMain() } catch (failure: Throwable) { context.report(failure) }
    }
    private fun cleanOnMain() {
        requireMain()
        var first: Throwable? = null
        val iterator = windows.entries.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next().value
            try { if (session.close()) iterator.remove() }
            catch (failure: Throwable) { if (first == null) first = failure else first.addSuppressed(failure) }
        }
        ledger.close()
        if (windows.isEmpty() && ledger.cleanupComplete() && renderResources.outstanding() == 0) {
            complete = true
            if (activeOwner === this) activeOwner = null
            HostRecoverySignals.uiCleanupCompleted(cleanupToken)
        }
        first?.let { throw it }
    }
    override fun cleanupComplete() = complete && !registered && !bootstrapPending && !refreshPending && !cleanupPending
    override fun onActivityCreated(activity: Activity, state: Bundle?) { }
    override fun onActivityStarted(activity: Activity) {
        if (active()) safely { windows.values.filter { it.activity === activity }.forEach { it.ui?.lifecycle(HomeBarUi.STARTED) } }
    }
    override fun onActivityResumed(activity: Activity) {
        if (active()) safely {
            recover(activity)
            windows.values.filter { it.activity === activity }.forEach { it.ui?.lifecycle(HomeBarUi.RESUMED) }
        }
    }
    override fun onActivityPaused(activity: Activity) {
        if (active()) safely { windows.values.filter { it.activity === activity }.forEach { it.ui?.lifecycle(HomeBarUi.STARTED) } }
    }
    override fun onActivityStopped(activity: Activity) {
        if (active()) safely { windows.values.filter { it.activity === activity }.forEach { it.ui?.lifecycle(HomeBarUi.CREATED) } }
    }
    override fun onActivityDestroyed(activity: Activity) {
        if (!onMain()) return
        var failure: Throwable? = null
        val iterator = windows.entries.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next().value
            if (session.activity === activity) try { if (session.close()) iterator.remove() }
            catch (problem: Throwable) {
                if (failure == null) failure = problem else failure.addSuppressed(problem)
            }
        }
        // Reinstallation may synchronously close every session. Do not invalidate the
        // collection while a lifecycle callback still holds its native-window iterator.
        failure?.let(::failed)
    }
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { }

    companion object {
        private const val MAX_WINDOWS = 2
        private const val MAX_NATIVE_CHILDREN = 16
        private val NATIVE_PAGES = listOf(0, 1, 2, 3)
        @Volatile private var activeOwner: HomeBarOwner? = null
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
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
        private fun restore(local: ThreadLocal<Boolean>, previous: Boolean?) {
            if (previous == null) local.remove() else local.set(previous)
        }
        private fun activityOf(view: View): Activity? {
            var current = view.context
            repeat(16) {
                if (current is Activity) return current as Activity
                val next = (current as? android.content.ContextWrapper)?.baseContext ?: return null
                if (next === current) return null
                current = next
            }
            return null
        }
        private fun configuration(value: (com.nice.mm.core.config.SettingKey<*>) -> Any): HomeBarUi.Configuration =
            HomeBarUi.Configuration(value(S.FLOATING) as Boolean, value(S.AUTO_HIDE) as Boolean,
                value(S.BACKDROP) as Boolean, value(S.FINDER_BADGE) as Boolean,
                value(S.HIDE_LABELS) as Boolean, value(S.NATIVE_ICONS) as Boolean,
                value(S.BLUR_RADIUS) as Int, value(S.GRAVITY_HIGHLIGHT) as Boolean, value(S.SCALE_PERCENT) as Int)
    }
}
