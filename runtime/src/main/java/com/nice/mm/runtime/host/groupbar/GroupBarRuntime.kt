package com.nice.mm.runtime.host.groupbar

import android.app.Activity
import android.content.SharedPreferences
import android.database.DataSetObserver
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import com.nice.mm.runtime.host.monet.MonetUiTheme
import android.view.ViewGroup
import android.widget.*
import com.nice.mm.runtime.host.home.HomeScrollTitleSuppression
import java.lang.reflect.Field
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/** Both native homepage list implementations use a profile-specific MVVM data source. */
internal class GroupBarRuntime(private val context: GroupBarServices) {
    private val modern = context.modern
    private val prefs = GroupBarStore.prefs(context.hostContext())
    private val main = context.main
    private val worker = context.worker
    private val hooks = ArrayList<AutoCloseable>()
    private val sessions = WeakHashMap<View, Session>()
    private lateinit var scrollTitleContract: HomeScrollTitleSuppression.Contract
    private lateinit var backdropContract: GroupBarBackdrop.Companion.Contract
    private class ListFields(
        val taskBar: Field, val scroll: Field, val controller: Field, val open: Field,
        val reset: Method?,
    )
    private lateinit var listFields: ListFields
    private lateinit var recyclerFields: ListFields
    private lateinit var controllerOffset: Field
    private lateinit var getLauncher: Method
    private var homepageSourceTypes = emptyList<Class<*>>()

    private fun isHomepageSource(value: Any): Boolean = homepageSourceTypes.any {
        it.isInstance(value)
    }

    private val pending = java.util.Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private var groups = context.groups
    @Volatile private var enabled = prefs.getBoolean(GroupBarStore.ENABLE, false)
    @Volatile private var ready = false
    private var selected = "all"
    private var friends = emptySet<String>()
    private var officials = emptySet<String>()
    @Volatile private var filter = GroupBarFilter(null)
    @Volatile private var destroyed = false
    private var loadingContacts = false
    private var contactsLoaded = false
    private var installed = false
    private var dataDirty = false
    private val reloadQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    // A query sees one immutable selection, even if the user switches during background loading.
    private val queryScope = ThreadLocal<GroupBarFilter>()
    private val sqlCache = GroupBarSqlCache(context.feature)
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        main.post {
            if (!destroyed && key != GroupBarStore.NEXT) {
                if (key == null || key == GroupBarStore.ENABLE || key == GroupBarStore.GROUPS)
                    dataDirty = true
                main.removeCallbacks(refresh)
                main.post(refresh)
            }
        }
    }
    private val refresh = Runnable {
        if (!destroyed) {
            val changed = dataDirty
            dataDirty = false
            val wasEnabled = enabled
            enabled = prefs.getBoolean(GroupBarStore.ENABLE, false)
            val previousMembership = groups.associate { it.id to (it.enabled to it.members) }
            groups = context.groups
            val membershipChanged =
                previousMembership != groups.associate { it.id to (it.enabled to it.members) }
            if (!enabled) {
                ready = false
            }
            if (changed) updateFilter()
            if (enabled && !wasEnabled) prepareHandoff()
            if (enabled) loadContacts()
            sessions.values.toList().forEach { it.render() }
            if (
                changed &&
                    (membershipChanged || enabled != wasEnabled) &&
                    (enabled || wasEnabled) &&
                    !(enabled && !wasEnabled)
            )
                reload()
        }
    }

    private fun updateFilter() {
        if (groups.none { it.enabled && it.id == selected })
            selected = groups.firstOrNull { it.enabled }?.id ?: "all"
        filter =
            GroupBarFilter(
                if (enabled && ready) groups.firstOrNull { it.enabled && it.id == selected }
                else null,
                friends,
                officials,
            )
        sqlCache.clear()
    }

    private fun prepareHandoff() {
        // Nice has no legacy virtual-conversation owner to restore. Keep the same
        // readiness boundary before enabling the scoped native homepage filter.
        ready = context.isActive()
        updateFilter()
        if (ready) reload()
    }

    private fun select(id: String) {
        selected = id
        updateFilter()
        sessions.values.toList().forEach { it.switchGroup() }
    }

    private fun reload() {
        sessions.values.toList().forEach { it.reload() }
    }

    fun install(): Boolean {
        try {
            val loader = context.hostClassLoader()
            fun type(name: String) = Class.forName(name, false, loader)
            fun field(owner: Class<*>, name: String, expected: Class<*>) =
                owner.getDeclaredField(name).apply {
                    check(type == expected && !Modifier.isStatic(modifiers))
                    isAccessible = true
                }
            fun Method.instance(returns: Class<*>) = apply {
                check(returnType == returns && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
                isAccessible = true
            }
            val list = type("com.tencent.mm.ui.conversation.ConversationListView")
            val recycler = type("com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView")
            val taskBar = type("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer")
            val launcher = type("com.tencent.mm.ui.LauncherUI")
            getLauncher = launcher.getDeclaredMethod("getInstance").apply {
                check(Modifier.isStatic(modifiers) && returnType == launcher)
                isAccessible = true
            }
            scrollTitleContract = HomeScrollTitleSuppression.Contract(loader, modern)
            backdropContract = GroupBarBackdrop.Companion.Contract(taskBar, modern)
            val controller = type("com.tencent.mm.plugin.taskbar.ui.r")
            controllerOffset = field(type("com.tencent.mm.plugin.taskbar.ui.b0"), "n", Integer.TYPE)
            check(controller.isAssignableFrom(controllerOffset.declaringClass))
            listFields = ListFields(
                scrollTitleContract.listTaskBarField(list, "i"), field(list, "s", Integer.TYPE),
                field(list, "m", controller), field(list, "x", java.lang.Boolean.TYPE),
                if (modern) type("cp5.a1").getDeclaredMethod("U2").instance(Void.TYPE) else null,
            )
            recyclerFields = ListFields(
                scrollTitleContract.listTaskBarField(recycler, if (modern) "Z2" else "Y2"),
                field(recycler, if (modern) "w2" else "v2", Integer.TYPE),
                field(recycler, if (modern) "a3" else "Z2", controller),
                field(recycler, if (modern) "e3" else "d3", java.lang.Boolean.TYPE),
                if (modern) type("ip5.v").getDeclaredMethod("U2").instance(Void.TYPE) else null,
            )
            hooks += context.hooks.hook(backdropContract.drawColor, object : GroupBarHook() {
                override fun beforeHookedMethod(param: GroupBarCall) {
                    GroupBarBackdrop.intercept(param)
                }
            })
            val source = type(if (modern) "cp5.e" else "jo5.e")
            val row = type(if (modern) "cp5.a0" else "jo5.z")
            val storage = type(if (modern) "com.tencent.mm.storage.l4" else "com.tencent.mm.storage.k4")
            val conversation = field(row, "d", storage)
            fun column(name: String, expected: Class<*>) =
                requireNotNull(GroupBarReflection.findFieldRecursive(storage, name)).apply {
                    check(type == expected && !Modifier.isStatic(modifiers))
                    isAccessible = true
                }
            val user = column("field_username", String::class.java)
            val unread = column("field_unReadCount", Integer.TYPE)
            val parent = column("field_parentRef", String::class.java)
            val load = source.getDeclaredMethod("g", type(if (modern) "cp5.n0" else "jo5.m0"))
                .instance(type(if (modern) "cp5.o0" else "jo5.n0"))
            val membership = source.getDeclaredMethod("l", row).instance(java.lang.Boolean.TYPE)
            // Type identity also covers sources created before installation; constructor
            // hooks provided no additional membership information in the original code.
            homepageSourceTypes = (if (modern) listOf("cp5.z", "ip5.l") else listOf("jo5.y", "po5.l"))
                .map(::type).onEach { check(source.isAssignableFrom(it)) }
            context.feature.modify(load) { call ->
                val previous = queryScope.get()
                if (
                    !destroyed &&
                        enabled &&
                        ready &&
                        call.receiver()?.let(::isHomepageSource) == true
                )
                    queryScope.set(filter)
                else queryScope.remove()
                try {
                    call.proceed()
                } finally {
                    if (previous == null) queryScope.remove() else queryScope.set(previous)
                }
            }
            // RecyclerView incremental add/update uses this same native parent-membership gate.
            hooks +=
                context.hooks.hook(
                    membership,
                    object : GroupBarHook() {
                        override fun afterHookedMethod(param: GroupBarCall) {
                            if (
                                destroyed ||
                                    !enabled ||
                                    !ready ||
                                    !isHomepageSource(param.thisObject)
                            )
                                return
                            val item = param.args.firstOrNull() ?: return
                            runCatching {
                                val native = conversation.get(item) ?: return
                                param.result =
                                    filter.acceptsNativeParent(
                                        param.result == true,
                                        parent.get(native) as? String,
                                        user.get(native) as? String ?: "",
                                    ) &&
                                        filter.accepts(
                                            user.get(native) as? String ?: "",
                                            unread.getInt(native),
                                        )
                            }
                                .onFailure {
                                    GroupBarLog.e("[Nice:PinnedGroups] 增量筛选失败，保留原生结果", it)
                                }
                        }
                    },
                )
            GroupBarDatabase(context)
                .install(
                    { sql ->
                        val snapshot = queryScope.get()
                        if (destroyed || snapshot == null) sql else sqlCache.rewrite(snapshot, sql)
                    },
                    ::conversationChanged,
                )
            fun hookAttach(owner: Class<*>, name: String, vararg args: Class<*>) {
                val method = requireNotNull(GroupBarReflection.findMethodRecursive(owner, name, *args))
                    .instance(Void.TYPE)
                hooks +=
                    context.hooks.hook(
                        method,
                        object : GroupBarHook(observation = true) {
                            override fun afterHookedMethod(param: GroupBarCall) {
                                val view = param.thisObject as? View ?: return
                                if (
                                    view.javaClass.name !in
                                        setOf(
                                            "com.tencent.mm.ui.conversation.ConversationListView",
                                            "com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView",
                                        )
                                )
                                    return
                                if (pending.size < 2 && pending.add(view)) {
                                    val posted = main.post {
                                        pending.remove(view)
                                        if (!destroyed) attach(view)
                                    }
                                    if (!posted) pending.remove(view)
                                }
                            }
                        },
                    )
            }
            hookAttach(list, "setAdapter", ListAdapter::class.java)
            hookAttach(list, "onAttachedToWindow")
            fun nativeListHook(
                owner: Class<*>,
                name: String,
                vararg args: Class<*>,
                before: (Session) -> Unit = {},
                after: (Session) -> Unit = {},
            ) {
                val method =
                    GroupBarReflection.findMethodRecursive(owner, name, *args)?.instance(Void.TYPE)
                        ?: error("Missing native list method: $name")
                hooks +=
                    context.hooks.hook(
                        method,
                        object : GroupBarHook() {
                            override fun beforeHookedMethod(param: GroupBarCall) {
                                sessions[param.thisObject as? View]?.let { session ->
                                    runCatching { before(session) }
                                        .onFailure {
                                            GroupBarLog.e("[Nice:PinnedGroups] 原生前置协调失败: $name", it)
                                        }
                                }
                            }

                            override fun afterHookedMethod(param: GroupBarCall) {
                                sessions[param.thisObject as? View]?.let { session ->
                                    runCatching { after(session) }
                                        .onFailure {
                                            GroupBarLog.e("[Nice:PinnedGroups] 原生后置协调失败: $name", it)
                                        }
                                }
                            }
                        },
                    )
            }
            // Both offset updates resize the TaskBar before their own selection. Its animation
            // consumers must see the same reserved offset, not the temporary native base.
            val taskBarResize = taskBar.getDeclaredMethod(if (modern) "s" else "q", Integer.TYPE)
                .instance(Void.TYPE)
            hooks +=
                context.hooks.hook(
                    taskBarResize,
                    object : GroupBarHook() {
                        override fun beforeHookedMethod(param: GroupBarCall) {
                            sessions.values.forEach { it.beforeTaskBarResize(param.thisObject) }
                        }
                    },
                )
            // Both native lists fill the viewport using only native chrome heights.
            fun hookFooterSpace(owner: Class<*>, name: String) {
                val method =
                    GroupBarReflection.findMethodRecursive(
                        owner,
                        name,
                        Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!,
                        Boolean::class.javaPrimitiveType!!,
                    ) ?: error("Missing native footer calculator: $name(IIZ)")
                check(method.returnType == Float::class.javaPrimitiveType) {
                    "Native footer return type"
                }
                hooks +=
                    context.hooks.hook(
                        method,
                        object : GroupBarHook() {
                            override fun afterHookedMethod(param: GroupBarCall) {
                                val session = sessions[param.thisObject as? View] ?: return
                                val space = param.result as? Float ?: return
                                param.result = session.availableFooterSpace(space)
                            }
                        },
                    )
            }
            hookFooterSpace(list, "g")
            nativeListHook(
                list,
                "C",
                before = { it.beforeNativeOffset() },
                after = { it.afterNativeOffset() },
            )
            nativeListHook(
                list,
                "setSelection",
                Int::class.javaPrimitiveType!!,
                before = { it.beforeNativeSelection() },
            )
            val open = if (modern) "m" else "o"
            val close = if (modern) "p" else "q"
            nativeListHook(list, open, after = { it.headerState(true) })
            nativeListHook(
                list,
                close,
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!,
                after = { it.headerState(false) },
            )
            // Constant-time state reads only; no view search, layout mutation, SQL or reload on
            // scroll.

            nativeListHook(
                list,
                "onScroll",
                android.widget.AbsListView::class.java,
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!,
                after = { it.syncHeaderVisibility() },
            )
            hookFooterSpace(recycler, "j1")
            hookAttach(recycler, "setAdapter", type("androidx.recyclerview.widget.f2"))
            hookAttach(recycler, "onAttachedToWindow")
            nativeListHook(
                recycler,
                if (modern) "x1" else "y1",
                before = { it.beforeNativeOffset() },
                after = { it.afterNativeOffset() },
            )
            nativeListHook(
                recycler,
                "setSelectionWithOffset",
                Int::class.javaPrimitiveType!!,
                before = { it.beforeNativeSelection() },
            )
            nativeListHook(recycler, open, after = { it.headerState(true) })
            nativeListHook(
                recycler,
                close,
                Int::class.javaPrimitiveType!!,
                Int::class.javaPrimitiveType!!,
                after = { it.headerState(false) },
            )
            // resetActionBarView; the new u1() sets up the action bar instead.
            nativeListHook(recycler, if (modern) "t1" else "u1", after = { it.syncHeaderVisibility() })
            for (owner in listOf(list, recycler)) {
                val dispatch =
                    GroupBarReflection.findMethodRecursive(
                        owner,
                        "dispatchTouchEvent",
                        android.view.MotionEvent::class.java,
                    ) ?: error("Missing homepage dispatchTouchEvent")
                hooks +=
                    context.hooks.hook(
                        dispatch,
                        object : GroupBarHook() {
                            override fun beforeHookedMethod(param: GroupBarCall) {
                                val event =
                                    param.args.firstOrNull() as? android.view.MotionEvent ?: return
                                if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN)
                                    sessions[param.thisObject as? View]?.userTouchStarted()
                            }

                            override fun afterHookedMethod(param: GroupBarCall) {
                                val event =
                                    param.args.firstOrNull() as? android.view.MotionEvent ?: return
                                if (
                                    event.actionMasked == android.view.MotionEvent.ACTION_UP ||
                                        event.actionMasked == android.view.MotionEvent.ACTION_CANCEL
                                )
                                    sessions[param.thisObject as? View]?.userTouchEnded()
                            }
                        },
                    )
            }
            GroupBarReflection.findMethodRecursive(Activity::class.java, "onResume")?.let { method
                ->
                hooks +=
                    context.hooks.hook(
                        method,
                        object : GroupBarHook(observation = true) {
                            override fun afterHookedMethod(param: GroupBarCall) {
                                val activity = param.thisObject as? Activity ?: return
                                if (activity.javaClass.name == "com.tencent.mm.ui.LauncherUI")
                                    main.post { watchHomepage(activity) }
                            }
                        },
                    )
            }
            GroupBarReflection.findMethodRecursive(launcher, "onResume")?.let { method ->
                hooks +=
                    context.hooks.hook(
                        method,
                        object : GroupBarHook(observation = true) {
                            override fun afterHookedMethod(param: GroupBarCall) {
                                if (!destroyed)
                                    main.post {
                                        if (!destroyed) {
                                            watchHomepage(param.thisObject as? Activity)
                                            if (enabled) loadContacts()
                                        }
                                    }
                            }
                        },
                    )
            }
            // Native MainUI changes title/multiwindow insets even when list bounds do not change.
            val mainUi = type("com.tencent.mm.ui.conversation.MainUI")
            GroupBarReflection.findMethodRecursive(mainUi, "onResume")?.let { method ->
                hooks +=
                    context.hooks.hook(
                        method,
                        object : GroupBarHook(observation = true) {
                            override fun afterHookedMethod(param: GroupBarCall) {
                                if (!destroyed) {
                                    bootAttempts = 0
                                    main.removeCallbacks(bootstrapHomepage)
                                    main.post(bootstrapHomepage)
                                }
                            }
                        },
                    )
            }
            GroupBarReflection.findMethodRecursive(
                    mainUi,
                    "F0",
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                )
                ?.let { method ->
                    hooks +=
                        context.hooks.hook(
                            method,
                            object : GroupBarHook(observation = true) {
                                override fun afterHookedMethod(param: GroupBarCall) {
                                    if (!destroyed)
                                        main.post {
                                            if (!destroyed)
                                                sessions.values.toList().forEach {
                                                    it.nativeInsetChanged()
                                                }
                                        }
                                }
                            },
                        )
                }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            installed = true
            check(main.post {
                if (!destroyed) {
                    updateFilter()
                    if (enabled) {
                        prepareHandoff()
                        loadContacts()
                    }
                    // Installation may follow an already attached homepage list.
                    bootAttempts = 0
                    bootstrapHomepage.run()
                }
            }) { "Pinned group bootstrap refused" }
            return true
        } catch (error: Throwable) {
            invalidate()
            context.feature.report(error)
            return false
        }
    }

    private val reloadChanged = Runnable {
        reloadQueued.set(false)
        if (!destroyed && enabled && ready) reload()
    }
    private var bootAttempts = 0
    private val bootstrapHomepage =
        object : Runnable {
            override fun run() {
                if (destroyed) return
                val activity =
                    context.currentActivity()?.takeIf {
                        it.javaClass.name == "com.tencent.mm.ui.LauncherUI" &&
                            !it.isDestroyed &&
                            !it.isFinishing
                    }
                        ?: runCatching { getLauncher.invoke(null) as? Activity }.getOrNull()
                watchHomepage(activity)
                if (sessions.isEmpty() && ++bootAttempts < 40) main.postDelayed(this, 250)
            }
        }

    private fun watchHomepage(activity: Activity?) {
        if (
            destroyed ||
                activity == null ||
                activity.application !== context.application ||
                activity.isFinishing ||
                activity.isDestroyed ||
                activity.javaClass.name != "com.tencent.mm.ui.LauncherUI"
        )
            return
        if (sessions.keys.any { it.rootView === activity.window?.decorView }) return
        discoverHomepage(activity)
    }

    private fun discoverHomepage(activity: Activity?) {
        if (
            destroyed ||
                activity == null ||
                activity.javaClass.name != "com.tencent.mm.ui.LauncherUI"
        )
            return
        val root = activity.window?.decorView ?: return
        fun visit(view: View) {
            if (
                view.javaClass.name in
                    setOf(
                        "com.tencent.mm.ui.conversation.ConversationListView",
                        "com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView",
                    )
            ) {
                attach(view)
                return
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(root)
    }

    private fun attach(view: View) {
        if (!view.isAttachedToWindow || destroyed) return
        runCatching {
            val parent = view.parent as? RelativeLayout ?: return
            var adapter: Any =
                if (view is ListView) view.adapter ?: return
                else
                    GroupBarReflection.findMethodRecursive(view.javaClass, "getAdapter")
                        ?.invoke(view) ?: return
            while (adapter is HeaderViewListAdapter) adapter = adapter.wrappedAdapter ?: return
            val reset = if (modern) {
                val target = if (view is ListView) listFields.reset else recyclerFields.reset
                target?.takeIf { it.declaringClass == adapter.javaClass }
            } else GroupBarReflection.findMethodRecursive(adapter.javaClass, "S2")
            if (reset == null || reset.returnType != Void.TYPE || Modifier.isStatic(reset.modifiers)) return
            reset.isAccessible = true
            if (!sessions.containsKey(view)) {
                val root = view.rootView
                val titleExists =
                    listOf("ez", "hb", "ih").any { name ->
                        val id = view.resources.getIdentifier(name, "id", view.context.packageName)
                        id != 0 && root.findViewById<View>(id) != null
                    }
                if (!titleExists) return
            }
            sessions[view]?.let {
                if (it.adapter === adapter) {
                    it.refreshPosition()
                    return
                } else it.dispose()
            }
            check(sessions.size < 2 || sessions.containsKey(view)) { "Homepage session capacity" }
            val session = Session(view, parent, adapter, reset)
            sessions[view] = session
            session.mount()
            session.render()
            if (enabled && ready) session.reload()
        }
            .onFailure {
                context.feature.report(it)
                context.feature.abortInstallation()
            }
    }

    private fun loadContacts() {
        if (loadingContacts || contactsLoaded || destroyed) return
        loadingContacts = true
        try {
            worker.execute {
                if (destroyed) return@execute
                val result = runCatching {
                    context.contacts.load()
                }
                main.post {
                    loadingContacts = false
                    if (!destroyed)
                        result.onSuccess { (a, b) ->
                            val changed = friends != a || officials != b
                            friends = a
                            officials = b
                            contactsLoaded = true
                            if (changed) {
                                updateFilter()
                                if (enabled && selected in setOf("friends", "official")) reload()
                            }
                        }
                }
            }
        } catch (error: java.util.concurrent.RejectedExecutionException) {
            loadingContacts = false
            if (!destroyed) GroupBarLog.e("[Nice:PinnedGroups] 联系人加载队列已关闭", error)
        }
    }

    private inner class Session(
        view: View,
        parent: RelativeLayout,
        val adapter: Any,
        private val reset: Method,
    ) {
        private val viewRef = WeakReference(view)
        private val parentRef = WeakReference(parent)
        private var nativeScrollOffset: Int? = null
        private var appliedScrollInset = 0
        private val isNativeList = view is ListView
        private val fields = if (isNativeList) listFields else recyclerFields
        private val scrollField = fields.scroll
        private val controllerField = fields.controller
        private val openField = fields.open
        private val reserveHeight = (44 * view.resources.displayMetrics.density + .5f).toInt()
        private var hasVisibleGroups = false
        private var scrollTitleLease: HomeScrollTitleSuppression.Lease? = null
        private var scrollTitleFailed = false
        private val taskBarField = fields.taskBar
        private var backdrop: GroupBarBackdrop? = null
        private var backdropAttempted = false
        private var nativeOffsetUpdating = false
        private var offsetAppliedDuringUpdate = false
        private var initialAlignmentPending = true
        private var sortingTab = false
        private var headerOpen = false
        // MainUI places its list below the title using a dynamic top margin.
        private var nativeTopMargin = (view.layoutParams as RelativeLayout.LayoutParams).topMargin
        private var floatingInset = 0
        private var titleAnchor: View? = null
        private var stableTitleTop: Int? = null
        private var stableWindowTop: Int? = null
        private val barPosition = IntArray(2)
        private var positionDirty = true
        private var titleChain = emptyList<View>()
        private val preDrawListener =
            android.view.ViewTreeObserver.OnPreDrawListener {
                if (!disposed) {
                    syncHeaderVisibility()
                    ensureBarOnTop()
                    syncFixedPosition()
                }
                true
            }
        private val titlePosition = IntArray(2)
        private val parentPosition = IntArray(2)
        private val positionListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!disposed) {
                // Retry a missing native layer only on a real layout, never every pre-draw.
                if (backdrop == null) backdropAttempted = false
                // A late native header insertion requests layout before becoming visible.
                bindScrollTitle()
                positionDirty = true
                if (bar.visibility == View.VISIBLE) safePosition()
            }
        }
        private val bar =
            object : HorizontalScrollView(view.context), GroupBarSurface.Root {
                    private var down: android.view.MotionEvent? = null
                    private var vertical = false
                    private val slop =
                        android.view.ViewConfiguration.get(view.context).scaledTouchSlop
                    private val fromLocation = IntArray(2)
                    private val toLocation = IntArray(2)

                    private fun forward(event: android.view.MotionEvent): Boolean {
                        val list = viewRef.get() ?: return false
                        getLocationOnScreen(fromLocation)
                        list.getLocationOnScreen(toLocation)
                        val copy = android.view.MotionEvent.obtain(event)
                        return try {
                            copy.offsetLocation(
                                (fromLocation[0] - toLocation[0]).toFloat(),
                                (fromLocation[1] - toLocation[1]).toFloat(),
                            )
                            list.dispatchTouchEvent(copy)
                        } finally {
                            copy.recycle()
                        }
                    }

                    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
                        when (event.actionMasked) {
                            android.view.MotionEvent.ACTION_DOWN -> {
                                down?.recycle()
                                down = android.view.MotionEvent.obtain(event)
                                vertical = false
                            }
                            android.view.MotionEvent.ACTION_MOVE -> {
                                val start = down
                                if (
                                    !sortingTab &&
                                        !vertical &&
                                        start != null &&
                                        kotlin.math.abs(event.y - start.y) > slop &&
                                        kotlin.math.abs(event.y - start.y) >
                                            kotlin.math.abs(event.x - start.x)
                                ) {
                                    val cancel = android.view.MotionEvent.obtain(event)
                                    cancel.action = android.view.MotionEvent.ACTION_CANCEL
                                    try {
                                        super.dispatchTouchEvent(cancel)
                                    } finally {
                                        cancel.recycle()
                                    }
                                    vertical = true
                                    parent.requestDisallowInterceptTouchEvent(true)
                                    forward(start)
                                }
                            }
                        }
                        val handled =
                            if (vertical) {
                                forward(event)
                                true
                            } else super.dispatchTouchEvent(event)
                        if (
                            event.actionMasked == android.view.MotionEvent.ACTION_UP ||
                                event.actionMasked == android.view.MotionEvent.ACTION_CANCEL
                        ) {
                            down?.recycle()
                            down = null
                            vertical = false
                            parent.requestDisallowInterceptTouchEvent(false)
                        }
                        return handled
                    }

                    override fun onDetachedFromWindow() {
                        down?.recycle()
                        down = null
                        vertical = false
                        super.onDetachedFromWindow()
                    }
                }
                .apply {
                    id = View.generateViewId()
                    isHorizontalScrollBarEnabled = false
                    isFillViewport = true
                    visibility = View.INVISIBLE
                }
        private val strip = LinearLayout(view.context).apply { gravity = Gravity.CENTER_VERTICAL }
        private val layoutListener =
            View.OnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) resize(r - l)
            }
        private var disposed = false
        private var pendingSwitchReset = false
        private var userInteracting = false
        private var reloadDeferred = false
        private val drainReload = Runnable {
            if (!disposed && !userInteracting && !nativeHeaderOpen() && reloadDeferred) {
                reloadDeferred = false
                reload()
            }
        }
        private val resetAfterData = Runnable {
            if (
                !disposed &&
                    enabled &&
                    pendingSwitchReset &&
                    !userInteracting &&
                    !nativeHeaderOpen()
            ) {
                pendingSwitchReset = false
                viewRef.get()?.let { list ->
                    // Recompute the footer from NEW adapter data before the first layout.
                    // Native h() may select internally; our final selection stays last.
                    if (isNativeList)
                        runCatching {
                            GroupBarReflection.findMethodRecursive(list.javaClass, "h")
                                ?.invoke(list)
                        }
                            .onFailure { GroupBarLog.e("[Nice:PinnedGroups] 切组页脚协调失败", it) }
                    selectNativeTop(list)
                }
            }
        }
        private val switchObserver =
            object : DataSetObserver() {
                override fun onChanged() {
                    if (pendingSwitchReset && !userInteracting) {
                        main.removeCallbacks(resetAfterData)
                        // DataSetObservable notifies before ListView's next layout. Commit
                        // selection synchronously so a short result never draws its task header.
                        resetAfterData.run()
                    }
                }
            }
        private val detachListener =
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}

                override fun onViewDetachedFromWindow(v: View) {
                    // Removing a sibling while ViewGroup dispatches detach corrupts its child loop.
                    main.post {
                        if (!v.isAttachedToWindow) {
                            dispose()
                            if (sessions[v] === this@Session) sessions.remove(v)
                        }
                    }
                }
            }

        fun mount() {
            val view = requireNotNull(viewRef.get())
            val parent = requireNotNull(parentRef.get())
            (adapter as? ListAdapter)?.registerDataSetObserver(switchObserver)
            bar.addView(strip, ViewGroup.LayoutParams(-2, -1))
            parent.addView(bar, RelativeLayout.LayoutParams(-1, dp(44)))
            bar.addOnLayoutChangeListener(layoutListener)
            view.addOnAttachStateChangeListener(detachListener)
            view.addOnLayoutChangeListener(positionListener)
            // HomeSidePanel verifies hb in Toolbar and ez/ih as the 8.0.78 title hosts.
            val decor = view.rootView
            for (name in listOf("ez", "hb", "ih")) {
                val id = view.resources.getIdentifier(name, "id", view.context.packageName)
                val candidate = if (id != 0) decor.findViewById<View>(id) else null
                if (candidate != null && candidate !== parent && candidate !== view) {
                    titleAnchor = candidate
                    val chain = ArrayList<View>()
                    var node: View? = candidate
                    while (node != null) {
                        chain += node
                        node = node.parent as? View
                    }
                    titleChain = chain
                    candidate.addOnLayoutChangeListener(positionListener)
                    break
                }
            }
            parent.addOnLayoutChangeListener(positionListener)
            parent.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        }

        private fun bindBackdrop() {
            if (backdrop != null || backdropAttempted || !enabled || !hasVisibleGroups || destroyed) return
            val list = viewRef.get() ?: return
            backdropAttempted = true
            try {
                val taskBar = taskBarField.get(list) ?: return
                backdrop = backdropContract.forTaskBar(taskBar)
            } catch (failure: Exception) {
                context.feature.report(failure)
                releaseBackdrop()
            }
        }

        private fun releaseBackdrop() {
            backdropAttempted = false
            val owner = backdrop ?: return
            owner.close()
            backdrop = null
        }

        private fun syncBackdropVisible(visible: Boolean) {
            if (visible) bindBackdrop()
            backdrop?.setVisible(visible)
        }

        private fun bindScrollTitle() {
            if (scrollTitleFailed || destroyed || !enabled || !hasVisibleGroups ||
                scrollTitleLease != null
            ) return
            val list = viewRef.get() ?: return
            try {
                val taskBar = taskBarField.get(list) ?: return
                val row = scrollTitleContract.row(taskBar)
                if (row == null) {
                    // These fields are assigned after construction and only once per list.
                    scrollTitleFailed = true
                    return
                }
                val lease = scrollTitleContract.acquire(
                    row, HomeScrollTitleSuppression.Owner.PINNED_GROUPS,
                )
                scrollTitleLease = lease
                lease.ensure()
            } catch (failure: Exception) {
                scrollTitleFailed = true
                context.feature.report(failure)
                releaseScrollTitleSafely()
            }
        }

        private fun releaseScrollTitle() {
            scrollTitleLease?.close()
            scrollTitleLease = null
        }

        private fun releaseScrollTitleSafely() {
            try {
                releaseScrollTitle()
            } catch (failure: Exception) {
                context.feature.report(failure)
            }
        }

        fun refreshPosition() {
            if (!disposed) {
                bindScrollTitle()
                safePosition()
                syncHeaderVisibility()
            }
        }

        fun nativeInsetChanged() {
            positionDirty = true
            val list = viewRef.get() ?: return
            val lp = list.layoutParams as RelativeLayout.LayoutParams
            nativeTopMargin = lp.topMargin
            if (bar.visibility == View.VISIBLE) positionBar()
        }

        fun userTouchStarted() {
            // Every touch event cancels stale programmatic positioning. We do not consume it,
            // install an OnTouchListener, or change native taskbar/bounce state.
            userInteracting = true
            pendingSwitchReset = false
            main.removeCallbacks(resetAfterData)
        }

        fun userTouchEnded() {
            userInteracting = false
            // Post after native dispatch so onOpenHeader state has been committed first.
            main.removeCallbacks(drainReload)
            main.post(drainReload)
        }

        fun switchGroup() {
            pendingSwitchReset = true
            userInteracting = false
            // Commit positioning once, with the NEW data; never force-close a header.
            // The old result must not be repositioned before the new result exists.
            reload()
        }

        private fun nativeHeaderOpen(): Boolean {
            val list = viewRef.get() ?: return headerOpen
            return headerOpen || openField.getBoolean(list)
        }

        private fun selectNativeTop(list: View) {
            if (list is ListView) {
                val first =
                    GroupBarReflection.findMethodRecursive(list.javaClass, "getFirstHeaderVisible")
                        ?.invoke(list) as? Int ?: return
                list.setSelectionFromTop(first, scrollField.getInt(list) - list.paddingTop)
            } else
                GroupBarReflection.findMethodRecursive(
                        list.javaClass,
                        "setSelectionWithOffset",
                        Int::class.javaPrimitiveType!!,
                    )
                    ?.invoke(list, 0)
        }

        fun reload() {
            if (disposed || !enabled || !ready) return
            if (userInteracting || nativeHeaderOpen()) {
                reloadDeferred = true
                return
            }
            reloadDeferred = false
            if (!disposed && viewRef.get()?.isAttachedToWindow == true)
                runCatching { reset.invoke(adapter) }
                    .onFailure { GroupBarLog.e("[Nice:PinnedGroups] 原生重载失败", it) }
        }

        private fun opacity(): Int =
            (100 - prefs.getInt(GroupBarStore.ALPHA, 0).coerceIn(0, 100)) * 255 / 100

        private var paintedTheme: MonetUiTheme.Colors? = null
        fun refreshTheme() {
            val list = viewRef.get() ?: return
            if (disposed || bar.parent == null) return
            val theme = MonetUiTheme.current(list.context)
            val alpha = opacity()
            val fill = GroupBarPalette.surface(list, alpha)
            val shape = bar.background as? GradientDrawable
            if (shape != null && shape.color?.defaultColor != fill) shape.setColor(fill)
            val activeColor = GroupBarPalette.primary(list, alpha)
            val normalColor = GroupBarPalette.onSurface(list, alpha)
            for (index in 0 until strip.childCount) {
                val label = strip.getChildAt(index) as? TextView ?: continue
                val wanted = if (label.tag == selected) activeColor else normalColor
                if (label.currentTextColor != wanted) label.setTextColor(wanted)
            }
            paintedTheme = theme
        }

        fun render() {
            val list = viewRef.get() ?: return
            hasVisibleGroups = groups.any { it.enabled }
            val visible = enabled && hasVisibleGroups
            if (visible) {
                bindScrollTitle()
                if (backdrop == null) backdropAttempted = false
                bindBackdrop()
            } else {
                releaseBackdrop()
                releaseScrollTitleSafely()
                scrollTitleFailed = false
                bar.visibility = View.GONE
            }
            strip.removeAllViews()
            val floating = prefs.getInt(GroupBarStore.STYLE, 0) == 1
            val alpha = opacity()
            bar.background =
                GradientDrawable().apply {
                    setColor(GroupBarPalette.surface(list, alpha))
                    cornerRadius = if (floating) dp(22).toFloat() else 0f
                }
            val params = bar.layoutParams as RelativeLayout.LayoutParams
            floatingInset = if (floating) dp(2) else 0
            params.setMargins(
                if (floating) dp(8) else 0,
                nativeTopMargin + floatingInset,
                if (floating) dp(8) else 0,
                0,
            )
            params.addRule(RelativeLayout.ALIGN_PARENT_TOP)
            bar.layoutParams = params
            if (visible) {
                positionBar()
                ensureBarOnTop()
            }
            val visibleGroups = groups.filter { it.enabled }
            visibleGroups.forEach { group ->
                val text =
                    TextView(list.context).apply {
                        this.text = group.name
                        tag = group.id
                        textSize = 14f
                        gravity = Gravity.CENTER
                        isSingleLine = true
                        setTextColor(
                            if (group.id == selected) GroupBarPalette.primary(list, alpha)
                            else GroupBarPalette.onSurface(list, alpha)
                        )
                        setOnClickListener {
                            if (selected != group.id) {
                                select(group.id)
                                for (i in 0 until strip.childCount) (strip.getChildAt(i)
                                        as TextView)
                                    .setTextColor(
                                        if (visibleGroups.getOrNull(i)?.id == selected)
                                            GroupBarPalette.primary(list, alpha)
                                        else GroupBarPalette.onSurface(list, alpha)
                                    )
                            }
                        }
                        var longPressed = false
                        var dragged = false
                        var downRawX = 0f
                        var targetIndex = -1
                        setOnLongClickListener {
                            longPressed = true
                            sortingTab = true
                            bar.requestDisallowInterceptTouchEvent(true)
                            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                            true
                        }
                        setOnTouchListener { _, event ->
                            when (event.actionMasked) {
                                android.view.MotionEvent.ACTION_DOWN -> {
                                    downRawX = event.rawX
                                    longPressed = false
                                    dragged = false
                                    targetIndex = visibleGroups.indexOfFirst { it.id == group.id }
                                    false
                                }
                                android.view.MotionEvent.ACTION_MOVE -> {
                                    if (!longPressed) false
                                    else {
                                        val delta = event.rawX - downRawX
                                        if (
                                            kotlin.math.abs(delta) >
                                                android.view.ViewConfiguration.get(context)
                                                    .scaledTouchSlop
                                        )
                                            dragged = true
                                        if (dragged) {
                                            translationX = delta
                                            this.alpha = 0.7f
                                            val cell = width.coerceAtLeast(1)
                                            targetIndex =
                                                ((left + cell / 2f + delta) / cell)
                                                    .toInt()
                                                    .coerceIn(0, visibleGroups.lastIndex)
                                        }
                                        true
                                    }
                                }
                                android.view.MotionEvent.ACTION_UP -> {
                                    if (!longPressed) false
                                    else {
                                        translationX = 0f
                                        this.alpha = 1f
                                        parent?.requestDisallowInterceptTouchEvent(false)
                                        if (dragged) {
                                            val targetId = visibleGroups.getOrNull(targetIndex)?.id
                                            val ordered = groups.toMutableList()
                                            val from = ordered.indexOfFirst { it.id == group.id }
                                            val to = ordered.indexOfFirst { it.id == targetId }
                                            if (from >= 0 && to >= 0 && from != to) {
                                                ordered.add(to, ordered.removeAt(from))
                                                groups = ordered
                                                this@GroupBarRuntime.context.saveOrder(ordered)
                                                sessions.values.toList().forEach { it.render() }
                                            }
                                        }
                                        longPressed = false
                                        sortingTab = false
                                        true
                                    }
                                }
                                android.view.MotionEvent.ACTION_CANCEL -> {
                                    translationX = 0f
                                    this.alpha = 1f
                                    longPressed = false
                                    sortingTab = false
                                    parent?.requestDisallowInterceptTouchEvent(false)
                                    false
                                }
                                else -> longPressed
                            }
                        }
                    }
                strip.addView(text, LinearLayout.LayoutParams(1, -1))
            }
            val previousInset = appliedScrollInset
            applyNativeOffset(visible)
            val insetDelta = appliedScrollInset - previousInset
            if (insetDelta != 0 && !userInteracting && !nativeHeaderOpen()) {
                if (list is ListView && list.childCount > 0 && !list.isLayoutRequested) {
                    val first = list.firstVisiblePosition
                    val firstTop = list.getChildAt(0).top
                    // ListView's native method uses this top verbatim (no second s addition).
                    list.setSelectionFromTop(first, firstTop - list.paddingTop + insetDelta)
                    initialAlignmentPending = false
                } else initialAlignmentPending = true
            }
            syncHeaderVisibility()
            resize(bar.width)
        }

        private fun titleOpaque(): Boolean =
            titleChain.isNotEmpty() &&
                titleChain.all {
                    it.visibility == View.VISIBLE && it.alpha >= 0.99f && it.scaleY >= 0.99f
                }

        private fun titleTranslation(view: View): Int {
            var current: View? = view
            var translation = 0f
            while (current != null) {
                translation += current.translationY
                current = current.parent as? View
            }
            return translation.toInt()
        }

        private fun ensureBarOnTop() {
            val parent = parentRef.get() ?: return
            if (bar.parent === parent && parent.indexOfChild(bar) != parent.childCount - 1)
                bar.bringToFront()
            if (bar.visibility == View.VISIBLE) {
                bar.translationZ = maxOf(bar.translationZ, 1f)
                bar.elevation = maxOf(bar.elevation, dp(1).toFloat())
            }
        }

        // No layout, reflection, allocations or list selection on the scrolling path.
        private fun syncFixedPosition() {
            if (bar.visibility != View.VISIBLE) return
            val target = stableWindowTop ?: return
            bar.getLocationInWindow(barPosition)
            val delta = target + floatingInset - barPosition[1]
            if (delta != 0) bar.translationY += delta.toFloat()
        }

        fun availableFooterSpace(nativeSpace: Float): Float = nativeSpace - appliedScrollInset

        private fun safePosition() {
            runCatching { positionBar() }
                .onFailure { GroupBarLog.e("[Nice:PinnedGroups] 横栏定位失败", it) }
        }

        private fun positionBar() {
            val list = viewRef.get() ?: return
            val lp = list.layoutParams as RelativeLayout.LayoutParams
            // A later native title/inset update is transferred to the bar once.
            nativeTopMargin = lp.topMargin
            val bp = bar.layoutParams as RelativeLayout.LayoutParams
            val parent = parentRef.get() ?: return
            val anchor = titleAnchor
            // A hidden title is a TaskBar transition, never a new zero-height anchor.
            // Retain the last measured closed-home coordinate until native geometry is valid.
            val titleBottom =
                if (anchor != null && anchor.isShown && anchor.height > 0 && !nativeHeaderOpen()) {
                    anchor.getLocationInWindow(titlePosition)
                    parent.getLocationInWindow(parentPosition)
                    val measured =
                        (titlePosition[1] + anchor.height -
                                titleTranslation(anchor) -
                                parentPosition[1] + titleTranslation(parent) - parent.paddingTop)
                            .coerceAtLeast(0)
                    if (measured > 0) {
                        stableTitleTop = measured
                        stableWindowTop =
                            titlePosition[1] + anchor.height - titleTranslation(anchor)
                    }
                    stableTitleTop ?: return
                } else stableTitleTop ?: return
            val top = titleBottom + floatingInset
            if (bp.topMargin != top) {
                bp.topMargin = top
                bar.layoutParams = bp
            }
            positionDirty = false
        }

        private fun applyNativeOffset(active: Boolean) {
            val list = viewRef.get() ?: return
            if (nativeOffsetUpdating) return
            val current = scrollField.getInt(list)
            val base = nativeScrollOffset ?: current.also { nativeScrollOffset = it }
            val reserve = if (active) reserveHeight + floatingInset else 0
            // Keep the native viewport and clipping unchanged. The same offset is
            // consumed by selection, title translation and TaskBar animations.
            if (current != base + reserve) scrollField.setInt(list, base + reserve)
            // C() copies s into TaskBarAnimController.n. Both consumers must agree.
            val controller = controllerField.get(list)
            if (controller != null) controllerOffset.setInt(controller, base + reserve)
            appliedScrollInset = reserve
        }

        fun beforeNativeOffset() {
            // C and y1/x1 first snapshot the PREVIOUS final offset, then overwrite it
            // with a fresh base. Retain that final value for its equality comparison.
            nativeOffsetUpdating = true
            offsetAppliedDuringUpdate = false
        }

        fun beforeTaskBarResize(taskBar: Any) {
            if (!nativeOffsetUpdating) return
            val list = viewRef.get() ?: return
            // This field holds the actual native TaskBar; ignore unrelated containers.
            if (taskBarField.get(list) === taskBar) {
                beforeNativeSelection()
            }
        }

        fun beforeNativeSelection() {
            if (!nativeOffsetUpdating || offsetAppliedDuringUpdate) return
            val list = viewRef.get() ?: return
            nativeScrollOffset = scrollField.getInt(list)
            nativeOffsetUpdating = false
            applyNativeOffset(enabled && hasVisibleGroups)
            nativeOffsetUpdating = true
            offsetAppliedDuringUpdate = true
        }

        fun afterNativeOffset() {
            val list = viewRef.get() ?: return
            nativeOffsetUpdating = false
            if (!offsetAppliedDuringUpdate) nativeScrollOffset = scrollField.getInt(list)
            applyNativeOffset(enabled && hasVisibleGroups)
            offsetAppliedDuringUpdate = false
            // Native C/y1 already owns orientation/inset positioning. Never force a second
            // selection here: it can run during a pull gesture or TaskBar transition.
        }

        fun headerState(open: Boolean) {
            headerOpen = open
            if (open) {
                pendingSwitchReset = false
                main.removeCallbacks(resetAfterData)
            }
            syncHeaderVisibility()
            ensureBarOnTop()
            if (!open) {
                safePosition()
                main.removeCallbacks(drainReload)
                main.post(drainReload)
            }
        }

        fun syncHeaderVisibility() {
            // Positive title translation also occurs during a harmless bounce. Only the
            // verified native open state owns visibility; never infer open from distance.
            val open = nativeHeaderOpen()
            val titleReady =
                titleAnchor?.let { it.isShown && it.height > 0 } == true && titleOpaque()
            val visible = enabled && hasVisibleGroups && !open && titleReady
            if (visible && initialAlignmentPending && !userInteracting) {
                viewRef.get()?.let { list ->
                    // The title can become visible before cold-start adapter rows exist.
                    if (list is ViewGroup && list.childCount > 0 && !list.isLayoutRequested) {
                        selectNativeTop(list)
                        initialAlignmentPending = false
                    }
                }
            }
            if (visible && (positionDirty || bar.visibility != View.VISIBLE)) safePosition()
            val listReady = viewRef.get()?.let { !it.isLayoutRequested } == true
            val visibility =
                if (visible && stableTitleTop != null && !initialAlignmentPending && listReady)
                    View.VISIBLE
                else View.INVISIBLE
            if (visibility == View.VISIBLE) {
                // The native title can become drawable before the posted palette callback.
                val list = viewRef.get()
                if (list != null && paintedTheme !== MonetUiTheme.current(list.context)) refreshTheme()
                syncBackdropVisible(true)
                if (bar.visibility != View.VISIBLE) bar.visibility = View.VISIBLE
            } else {
                if (bar.visibility != visibility) bar.visibility = visibility
                syncBackdropVisible(false)
            }
        }

        private fun restoreAvoidance() {
            applyNativeOffset(false)
            nativeScrollOffset = null
            appliedScrollInset = 0
        }

        private fun resize(width: Int) {
            if (width <= 0 || strip.childCount == 0) return
            val cell = width / minOf(6, strip.childCount)
            for (i in 0 until strip.childCount) {
                val child = strip.getChildAt(i)
                if (child.layoutParams.width != cell)
                    child.layoutParams = LinearLayout.LayoutParams(cell, -1)
            }
        }

        private var nativeRestored = false

        fun isDisposed() = disposed && nativeRestored

        fun restoreNativeList() {
            if (nativeRestored) return
            viewRef.get()?.takeIf { it.isAttachedToWindow }?.let { reset.invoke(adapter) }
            nativeRestored = true
        }

        fun dispose() {
            if (disposed) return
            releaseBackdrop()
            releaseScrollTitle()
            pendingSwitchReset = false
            main.removeCallbacks(resetAfterData)
            main.removeCallbacks(drainReload)
            reloadDeferred = false
            (adapter as? ListAdapter)?.unregisterDataSetObserver(switchObserver)
            viewRef.get()?.let { view ->
                view.removeOnAttachStateChangeListener(detachListener)
                view.removeOnLayoutChangeListener(positionListener)
                restoreAvoidance()
            }
            titleAnchor?.removeOnLayoutChangeListener(positionListener)
            titleAnchor = null
            titleChain = emptyList()
            parentRef.get()?.let { host ->
                host.removeOnLayoutChangeListener(positionListener)
                if (host.viewTreeObserver.isAlive)
                    host.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
            }
            bar.removeOnLayoutChangeListener(layoutListener)
            val parent = parentRef.get()
            if (parent != null && bar.parent === parent) parent.removeView(bar)
            disposed = true
        }

        private fun dp(value: Int) = (value * bar.resources.displayMetrics.density + .5f).toInt()
    }

    @Synchronized
    fun invalidate() {
        destroyed = true
        enabled = false
        ready = false
        filter = GroupBarFilter(null)
    }

    @Synchronized
    fun destroy() {
        invalidate()
        var failure: Throwable? = null
        fun release(block: () -> Unit) {
            try {
                block()
            } catch (error: Throwable) {
                failure = error
                context.feature.report(error)
            }
        }
        release { if (installed) prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        hooks.toList().asReversed().forEach { hook ->
            release {
                hook.close()
                hooks.remove(hook)
            }
        }
        release { main.removeCallbacksAndMessages(null) }
        sessions.values.toList().forEach { session ->
            release { session.restoreNativeList() }
            release { session.dispose() }
        }
        sessions.entries.removeAll { it.value.isDisposed() }
        pending.clear()
        sqlCache.clear()
        failure?.let { throw it }
    }

    fun refreshTheme() {
        if (!destroyed) sessions.values.forEach { it.refreshTheme() }
    }

    fun resumed(activity: Activity) {
        if (destroyed) return
        watchHomepage(activity)
        refreshTheme()
        loadContacts()
    }

    private fun conversationChanged() {
        if (
            !destroyed &&
                enabled &&
                ready &&
                filter.group?.id != null &&
                filter.group?.id != "all" &&
                reloadQueued.compareAndSet(false, true)
        ) {
            if (!main.postDelayed(reloadChanged, 120)) reloadQueued.set(false)
        }
    }
}
