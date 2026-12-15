package com.nice.mm.runtime.host.chattoolbar

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.os.Binder
import android.os.Bundle
import android.os.ResultReceiver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Adapter
import android.widget.AdapterView
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import android.widget.Toast
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.ChatToolbarSettings as S
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.runtime.host.payment.PaymentTextSender
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.function.BooleanSupplier

/** Source native AppGrid actions, with a Nice-owned generation and bounded restoration debt. */
class ChatToolbarRuntime private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup, Application.ActivityLifecycleCallbacks {
    private data class Options(
        val enabled: Boolean,
        val mode: String,
        val items: List<S.Item>,
        val replies: List<String>,
        val encodedReplies: String,
    )
    private val profile = feature.requireHostCapability(HostCapability.CHAT_TOOLBAR)
    private val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported toolbar profile")
    }
    private val composerHostId = if (modern) 0x7f0a0f9b else 0x7f0a0f94 // t8 / bl8
    @Volatile private var options = readOptions { feature.setting(it) }
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    @Volatile private var registered = false
    @Volatile private var resumed = WeakReference<Activity>(null)
    private val revision = AtomicLong()
    private val chatRevision = AtomicLong()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = mainHandler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = mainHandler.removeCallbacks(callback)
    }
    private val updates = KeyedCallbacks(dispatcher, MAIN_BUDGET, S.ID, MAX_CALLBACKS,
        { active() }, feature::report)
    private val cleanup = KeyedCallbacks(dispatcher, CLEANUP_BUDGET, S.ID, 1, { true }, feature::reportCleanup)
    // Accessed only on main; every entry, including failed retirement, consumes one of MAX_BINDINGS.
    private val bindings = ArrayList<ToolbarBinding>(MAX_BINDINGS)
    private val panelStates = ArrayList<PanelState>(MAX_BINDINGS)
    private val drawableFields = HashMap<Class<*>, List<Field>>()
    private val reported = HashSet<String>()
    private var nextIdentity = 0L
    private val hostSession = Binder()
    private var replyRequest: ReplyRequest? = null
    private val work = AtomicReference<Work?>()
    private lateinit var footerType: Class<*>
    private lateinit var appPanelType: Class<*>
    private lateinit var recyclerType: Class<*>
    private lateinit var fragmentType: Class<*>
    private lateinit var launcherType: Class<*>
    private lateinit var chattingActivityType: Class<*>
    private lateinit var fragmentContent: Method
    private lateinit var chatExtra: Method
    private lateinit var launcherFragment: Method
    private lateinit var activityFragment: Method
    private lateinit var textSender: PaymentTextSender
    @Volatile private var directory: HostDirectory? = null
    @Volatile private var initAppGridMethod: Method? = null
    private var measureConstructor: Constructor<*>? = null
    private var measuringPanel: View? = null // Main only, during synchronous measure.
    private var dex: com.nice.mm.core.host.DexLocator? = null
    private var gridHookInstalled = false

    private fun active() = !closed && feature.isActive
    private fun onMain() = Looper.myLooper() == Looper.getMainLooper()
    private fun toolbarEnabled() = active() && options.enabled

    private fun start() {
        HostEnvironment.requireWorker()
        feature.requireHostCapability(HostCapability.DEX)
        feature.requireHostCapability(HostCapability.DIRECTORY)
        feature.cache<String, Any>(this).put("chat-toolbar-state", this, STATE_BYTES)
        val loader = application.classLoader
        footerType = Class.forName(CHAT_FOOTER_CLASS, false, loader)
        appPanelType = Class.forName(APP_PANEL_CLASS, false, loader)
        recyclerType = Class.forName("androidx.recyclerview.widget.RecyclerView", false, loader)
        fragmentType = Class.forName("com.tencent.mm.ui.chatting.ChattingUIFragment", false, loader)
        launcherType = Class.forName("com.tencent.mm.ui.LauncherUI", false, loader)
        chattingActivityType = Class.forName("com.tencent.mm.ui.chatting.ChattingUI", false, loader)
        check(ViewGroup::class.java.isAssignableFrom(footerType) && View::class.java.isAssignableFrom(appPanelType))
        fragmentContent = nativeMethod(fragmentType, "getContentView", View::class.java)
        chatExtra = nativeMethod(fragmentType, "getStringExtra", String::class.java, String::class.java)
        launcherFragment = nativeMethod(launcherType, "getCurrentFragmet", Class.forName("com.tencent.mm.ui.MMFragment", false, loader))
        activityFragment = nativeMethod(chattingActivityType, if (modern) "M7" else "o7", fragmentType)
        fun signal(name: String) = nativeMethod(fragmentType, name, Void.TYPE).apply {
            check(declaringClass == fragmentType)
        }
        val enter = signal(if (modern) "Z0" else "a1")
        val resume = signal(if (modern) "K0" else "L0")
        val exit = signal(if (modern) "b1" else "c1")
        val attached = nativeMethod(footerType, "onAttachedToWindow", Void.TYPE)
        check(attached.declaringClass == footerType && activityFragment.declaringClass == chattingActivityType)
        textSender = PaymentTextSender(feature, profile.versionCode(), loader)
        for (parameters in listOf(
            arrayOf(Context::class.java, AttributeSet::class.java),
            arrayOf(Context::class.java, AttributeSet::class.java, Integer.TYPE),
        )) {
            val constructor = footerType.getDeclaredConstructor(*parameters).apply { isAccessible = true }
            // The reviewed constructor adapter keeps footer/tool owners independent and native construction once.
            feature.modify(constructor) { call ->
                val result = call.proceed()
                if (active() && onMain()) (call.receiver() as? ViewGroup)?.let { footer ->
                    safely("footer") { attachFooter(footer) }
                }
                result
            }
        }
        // Read-only native session signals do not retain the host receiver outside their callback.
        feature.after(enter) { onChatTransition() }
        // onEnterBegin can precede visible cached content. Only doResume adopts that content.
        feature.after(resume) { call ->
            if (active() && onMain()) safely("enter") {
                (HostReflection.invoke(fragmentContent, call.receiver()) as? View)?.let(::recoverFooters)
            }
        }
        feature.after(attached) { call ->
            if (active() && onMain()) (call.receiver() as? ViewGroup)?.let { safely("footer-attach") { attachFooter(it) } }
        }
        feature.after(exit) { onChatTransition() }
        if (options.enabled) installDexHooks()
        // Publish ownership before external registration, including register-then-throw failures.
        registered = true
        application.registerActivityLifecycleCallbacks(this)
        check(post("bootstrap") {
            HostRecoverySignals.resumedActivity()?.let { onActivityResumed(it) }
        }) { "Chat toolbar bootstrap refused" }
    }

    /** Called by HostRuntime's existing configuration worker; no private preference listener or scheduler. */
    private fun configure(next: Options) {
        HostEnvironment.requireWorker()
        if (!active() || options == next) return
        try {
            if (next.enabled) installDexHooks()
            options = next
            revision.incrementAndGet()
            work.get()?.future?.cancel(true)
            check(post("configure") {
                dismissReplies()
                if (!next.enabled) {
                    panelStates.forEach { state ->
                        cancelPanel(state)
                        state.tools = emptyList()
                        state.version++
                    }
                }
                for (binding in bindings.toList()) {
                    if (!binding.retiring) {
                        refreshPanel(binding)
                        rebuild(binding)
                    }
                }
                if (next.enabled) initializeKnownPanels()
            }) { "Chat toolbar configuration queue refused" }
        } catch (failure: Throwable) {
            feature.abortInstallation()
            throw failure
        }
    }

    /** The source keeps an already-installed grid hook on user disable; callbacks become passthrough. */
    private fun installDexHooks() {
        HostEnvironment.requireWorker()
        if (gridHookInstalled) return
        val locator = dex ?: feature.capability(HostDomains.DEX).get().also { dex = it }
        fun locate(id: String, anchors: List<String>, predicate: (Method) -> Boolean): Method {
            val query = DexQuery.exactMethods("chat_toolbar.$id", 1, anchors, "void")
            val candidates = locator.locateAll(query).filter(predicate)
            return candidates.singleOrNull()?.apply { isAccessible = true }
                ?: throw IllegalStateException("Chat toolbar native target absent or ambiguous")
        }
        val init = locate("init_grid", listOf("MicroMsg.AppPanel", "initAppGrid()"), ::isInitAppGridMethod)
        val measure = locate("measure", listOf("MicroMsg.AppPanel",
            "onMeasure width: %d, heigth:%d, isMeasured:%b, gridWidth:%d, gridHeight:%d"), ::isPanelMeasureMethod)
        val constructor = if (modern) measure.declaringClass.getDeclaredConstructor(appPanelType)
        else if (Modifier.isStatic(measure.modifiers) || measure.declaringClass.isAssignableFrom(appPanelType)) null
        else try { measure.declaringClass.getDeclaredConstructor(appPanelType) }
        catch (_: NoSuchMethodException) { measure.declaringClass.getDeclaredConstructor() }
        constructor?.isAccessible = true
        measureConstructor = constructor
        // Preparation happens before the one native call; snapshot only follows its successful return.
        feature.modify(init) { call ->
            if (!toolbarEnabled() || !onMain()) return@modify call.proceed()
            val panel = panelFromHook(call) ?: return@modify call.proceed()
            // On 3220 g.a writes the dimensions and calls r(panel) itself. Coalesce only
            // that same-panel synchronous re-entry into the pending outer initialization.
            if (modern && measuringPanel === panel) return@modify null
            safely("measure") {
                val previous = measuringPanel
                measuringPanel = panel
                try { preparePanelMeasure(panel, measure) }
                finally { measuringPanel = previous }
            }
            val result = call.proceed()
            if (toolbarEnabled()) safely("snapshot") { scheduleSnapshot(panel) }
            result
        }
        initAppGridMethod = init
        gridHookInstalled = true
    }

    private fun attachFooter(footer: ViewGroup) {
        if (!active() || !onMain()) return
        val existing = bindings.firstOrNull { it.footer.get() === footer }
        if (existing != null) {
            if (!existing.retiring) {
                val host = findToolbarHost(footer) ?: return
                if (existing.root.parent !== host) {
                    val foreign = host.findViewWithTag<View>(TOOLBAR_TAG)
                    check(foreign == null || foreign === existing.root) { "Chat toolbar host already owned" }
                    (existing.root.parent as? ViewGroup)?.removeView(existing.root)
                    host.addView(existing.root, 0, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT))
                }
                if (existing.root.isAttachedToWindow) existing.detached = false
                refreshPanel(existing)
                rebuild(existing)
                existing.panel.get()?.let(::scheduleGridWatchdog)
            }
            return
        }
        check(bindings.size < MAX_BINDINGS) { "Chat toolbar footer capacity exceeded" }
        val activity = footer.context.findActivity() ?: return
        if (activity.isDestroyed || activity.isFinishing) return
        val host = findToolbarHost(footer) ?: return
        if (host.findViewWithTag<View>(TOOLBAR_TAG) != null) return
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 8), dp(activity, 4), dp(activity, 8), dp(activity, 4))
        }
        val root = HorizontalScrollView(activity).apply {
            visibility = View.GONE
            tag = TOOLBAR_TAG
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
            addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        lateinit var binding: ToolbarBinding
        val chip = ChatToolbarNewMessagePosition(footer, root, isActive = { active() && !binding.retiring },
            modern = modern) { report("chip", it) }
        binding = ToolbarBinding(++nextIdentity, WeakReference(activity), WeakReference(footer), root, row, chip)
        binding.listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                if (active() && !binding.retiring) safely("attach") {
                    binding.detached = false
                    refreshPanel(binding)
                    binding.chipPosition.attach()
                    rebuild(binding)
                    binding.panel.get()?.let(::scheduleGridWatchdog)
                }
            }
            override fun onViewDetachedFromWindow(view: View) {
                // Keep this native-parented root/listener for same-Activity cached chat reattachment.
                // Full retirement belongs to Activity destruction or generation shutdown.
                safely("detach") { suspendBinding(binding) }
            }
        }
        bindings += binding // Own partial add/listener changes before invoking Android.
        try {
            root.addOnAttachStateChangeListener(binding.listener)
            host.addView(root, 0, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            refreshPanel(binding)
            rebuild(binding)
            if (footer.isAttachedToWindow) chip.attach()
            binding.panel.get()?.let(::scheduleGridWatchdog)
        } catch (failure: Throwable) {
            try { retire(binding) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    private fun suspendBinding(binding: ToolbarBinding) {
        binding.detached = true
        var failure: Throwable? = null
        fun release(action: () -> Unit) {
            try { action() } catch (error: Throwable) {
                if (failure == null) failure = error else if (failure !== error) failure.addSuppressed(error)
            }
        }
        release { binding.chipPosition.close() }
        binding.panel.get()?.let { panel -> release {
            if (bindings.none { it !== binding && !it.detached && !it.retiring && it.panel.get() === panel }) removePanel(panel)
        } }
        release {
            for (index in 0 until binding.row.childCount) binding.row.getChildAt(index).setOnClickListener(null)
            binding.row.removeAllViews()
            binding.renderedItems = null
            binding.renderedVersion = -1
        }
        failure?.let { throw IllegalStateException("Chat toolbar detach cleanup incomplete", it) }
    }

    private fun refreshPanel(binding: ToolbarBinding) {
        if (binding.retiring || binding.detached) return
        val footer = binding.footer.get() ?: return
        val panel = findView(footer) { it.javaClass.name == APP_PANEL_CLASS }
        val previous = binding.panel.get()
        if (previous !== panel) {
            binding.panel = WeakReference(panel)
            binding.renderedVersion = -1
            previous?.let { old ->
                if (bindings.none { it !== binding && it.panel.get() === old }) removePanel(old)
            }
        }
        if (panel != null) panelState(panel)
    }

    private fun findToolbarHost(footer: ViewGroup): LinearLayout? {
        // Floating footer reparents ChatFooterBottom to index 0 of t8's root.
        // Locate bl8 by identity so either attach order uses the SAME input card,
        // never the preceding blr strip that now occupies the old index.
        val shell = footer.getChildAt(0) as? ViewGroup
        if (shell != null) for (index in 0 until shell.childCount) {
            val child = shell.getChildAt(index)
            if (child is LinearLayout && child.id == composerHostId) return child
        }
        if (modern) return null // Do not adopt a different strip during native reparenting.
        (childAtPath(footer, 0, 1) as? LinearLayout)?.let { return it }
        val scores = LinkedHashMap<LinearLayout, Int>()
        walk(footer, skip = { it.javaClass.name == APP_PANEL_CLASS }) { view ->
            val score = when {
                view is android.widget.EditText || view.javaClass.name.contains("EditText", true) -> 5
                view is android.widget.Button -> 2
                else -> 0
            }
            if (score > 0) {
                var parent = view.parent as? View
                var depth = 0
                while (parent != null && parent !== footer && depth++ < MAX_DEPTH) {
                    if (parent is LinearLayout) {
                        check(scores.size < MAX_NODES || scores.containsKey(parent))
                        scores[parent] = (scores[parent] ?: 0) + score
                    }
                    parent = parent.parent as? View
                }
            }
        }
        return scores.maxByOrNull { it.value }?.key
    }

    private fun initializeKnownPanels() {
        if (!toolbarEnabled()) return
        val seen = HashSet<View>()
        for (binding in bindings.toList()) {
            if (binding.retiring || binding.detached) continue
            refreshPanel(binding)
            binding.panel.get()?.takeIf(seen::add)?.let { panel ->
                // Resume (including from the system camera) is not a native grid rebuild signal.
                // AppPanel.initAppGrid rebinds even an existing adapter; reuse its current pages.
                if (findView(panel) { it is GridView && it.onItemClickListener != null && (it.adapter?.count ?: 0) > 0 } == null) {
                    invokeInitAppGrid(panel)
                }
                scheduleSnapshot(panel)
            }
        }
    }
    private fun scheduleGridWatchdog(panel: View) {
        if (!toolbarEnabled()) return
        val state = panelState(panel)
        val weak = WeakReference(panel)
        post("watchdog-${state.identity}", GRID_INIT_WATCHDOG_DELAY_MS) {
            val current = weak.get() ?: return@post
            if (!toolbarEnabled() || state.tools.isNotEmpty() || !ownsPanel(current)) return@post
            val gridContainer = childAtPath(current, 0, 0, 0) as? ViewGroup
            if (gridContainer != null && gridContainer.childCount > 0) scheduleSnapshot(current)
            else { invokeInitAppGrid(current); scheduleSnapshot(current, 250L) }
        }
    }
    private fun invokeInitAppGrid(panel: View) {
        if (!toolbarEnabled()) return
        val method = initAppGridMethod ?: return
        safely("init") {
            if (Modifier.isStatic(method.modifiers)) HostReflection.invoke(method, null, panel)
            else HostReflection.invoke(method, panel)
        }
    }
    private fun scheduleSnapshot(panel: View, delayMillis: Long = 0L) {
        if (!toolbarEnabled()) return
        if (!ownsPanel(panel)) {
            // AppPanel can be created lazily after Footer construction. Adopt only an exact native ancestor.
            var ancestor = panel.parent as? View
            var depth = 0
            while (ancestor != null && depth++ < MAX_DEPTH) {
                val binding = bindings.firstOrNull { !it.retiring && it.footer.get() === ancestor }
                if (binding != null) {
                    refreshPanel(binding)
                    break
                }
                ancestor = ancestor.parent as? View
            }
        }
        if (!ownsPanel(panel)) return
        val state = panelState(panel)
        val weak = WeakReference(panel)
        val elapsed = SystemClock.uptimeMillis() - state.lastSnapshotAt
        val debounce = if (state.lastSnapshotAt > 0) (SNAPSHOT_DEBOUNCE_MS - elapsed).coerceAtLeast(0) else 0L
        post("snapshot-${state.identity}", maxOf(delayMillis, debounce)) {
            weak.get()?.takeIf { toolbarEnabled() && ownsPanel(it) }?.let(::snapshotToolsNow)
        }
    }
    private fun snapshotToolsNow(panel: View) {
        if (!toolbarEnabled()) return
        val grids = ArrayList<GridView>()
        walk(panel) { if (it is GridView) { check(grids.size < MAX_GRIDS); grids += it } }
        if (grids.isEmpty()) return
        val result = LinkedHashMap<String, NativeTool>()
        var count = 0
        for (grid in grids) {
            val adapter = grid.adapter ?: continue
            val click = grid.onItemClickListener ?: continue
            val longClick = grid.onItemLongClickListener
            check(adapter.count >= 0 && count + adapter.count <= MAX_GRID_ITEMS) { "Chat toolbar native grid capacity exceeded" }
            count += adapter.count
            for (position in 0 until adapter.count) {
                // One optional/native row failure must not discard the other source tools.
                val tool = runCatching {
                    val itemView = grid.getChildAt(position - grid.firstVisiblePosition)
                        ?: adapter.getView(position, null, grid) ?: return@runCatching null
                    val spec = resolveTool(itemView) ?: return@runCatching null
                    NativeTool(spec.id(), WeakReference(grid), WeakReference(adapter), position,
                        adapter.getItemId(position), click, longClick)
                }.onFailure { report("snapshot-item", it) }.getOrNull() ?: continue
                result.putIfAbsent(tool.id, tool)
            }
        }
        if (result.isEmpty()) return
        val state = panelState(panel)
        val next = result.values.toList()
        if (!sameTools(state.tools, next)) { state.tools = next; state.version++ }
        state.lastSnapshotAt = SystemClock.uptimeMillis()
        for (binding in bindings.toList()) if (!binding.retiring && binding.panel.get() === panel) rebuild(binding)
    }
    private fun sameTools(first: List<NativeTool>, second: List<NativeTool>) = first.size == second.size && first.indices.all { index ->
        val a = first[index]; val b = second[index]
        a.id == b.id && a.grid.get() === b.grid.get() && a.adapter.get() === b.adapter.get() && a.position == b.position &&
            a.itemId == b.itemId && a.clickListener === b.clickListener && a.longClickListener === b.longClickListener
    }
    private fun resolveTool(itemView: View): S.Tool? {
        val image = findView(itemView) { it is ImageView && it.drawable != null } as? ImageView
        resourceNameOf(image?.drawable, itemView)?.let(S::toolForResourceName)?.let { return it }
        val label = findView(itemView) { it is TextView && !it.text.isNullOrBlank() } as? TextView
        return S.toolForHostTitle(label?.text?.toString())
    }
    private fun resourceNameOf(drawable: Drawable?, itemView: View): String? {
        if (drawable == null) return null
        val fields = drawableFields[drawable.javaClass] ?: run {
            check(drawableFields.size < MAX_DRAWABLE_TYPES) { "Chat toolbar drawable type capacity exceeded" }
            val found = ArrayList<Field>()
            var type: Class<*>? = drawable.javaClass
            var depth = 0
            while (type != null && type != Any::class.java) {
                check(depth++ < MAX_DEPTH)
                for (field in type.declaredFields) if (field.type == Integer.TYPE && !Modifier.isStatic(field.modifiers)) {
                    check(found.size < MAX_DRAWABLE_FIELDS)
                    field.isAccessible = true
                    found += field
                }
                type = type.superclass
            }
            found.toList().also { drawableFields[drawable.javaClass] = it }
        }
        for (field in fields) {
            val value = try { field.getInt(drawable) } catch (_: ReflectiveOperationException) { continue }
            val name = try { itemView.resources.getResourceEntryName(value) } catch (_: android.content.res.Resources.NotFoundException) { null }
            if (S.toolForResourceName(name) != null) return name
        }
        return null
    }

    private fun rebuild(binding: ToolbarBinding) {
        if (!active() || binding.retiring || binding.detached) return
        val activity = binding.activity.get() ?: return
        if (!options.enabled) {
            if (binding.row.childCount != 0) binding.row.removeAllViews()
            binding.root.minimumHeight = 0
            binding.root.visibility = View.GONE
            binding.renderedItems = null
            if (binding.footer.get()?.isAttachedToWindow == true) binding.chipPosition.attach()
            return
        }
        val state = binding.panel.get()?.let(::panelState)
        val nativeTools = state?.tools.orEmpty()
        val foreground = foreground(activity)
        val background = background(activity)
        if (binding.renderedItems == options.items && binding.renderedMode == options.mode &&
            binding.renderedVersion == (state?.version ?: 0L) && binding.foreground == foreground && binding.background == background) return
        val nativeById = nativeTools.associateBy { it.id }
        val album = nativeById["album"]
        binding.row.removeAllViews()
        for (config in options.items) {
            if (!config.enabled()) continue
            val spec = S.tool(config.id()) ?: continue
            val action: (() -> Unit)? = when (config.id()) {
                S.QUICK_REPLY_ID -> ({ showQuickReplies(binding) })
                S.SYSTEM_CAMERA_ID -> album?.takeIf { it.longClickListener != null }?.let { tool -> ({ invokeNative(binding, tool, true) }) }
                else -> nativeById[config.id()]?.let { tool -> ({ invokeNative(binding, tool, false) }) }
            }
            if (action != null) binding.row.addView(createToolButton(activity, spec.id(), spec.title(), foreground, background, action))
        }
        // Reserve the source's real row minimum before the first native chat measurement.
        val visible = binding.row.childCount > 0 || nativeTools.isEmpty() && options.items.any { it.enabled() }
        val minimum = if (visible) dp(activity, 48) else 0
        if (binding.root.minimumHeight != minimum) binding.root.minimumHeight = minimum
        val visibility = if (visible) View.VISIBLE else View.GONE
        if (binding.root.visibility != visibility) binding.root.visibility = visibility
        binding.renderedItems = options.items
        binding.renderedMode = options.mode
        binding.renderedVersion = state?.version ?: 0
        binding.foreground = foreground
        binding.background = background
        if (binding.footer.get()?.isAttachedToWindow == true) binding.chipPosition.attach() else binding.chipPosition.close()
    }
    private fun createToolButton(context: Context, id: String, title: String, foreground: Int, background: Int, action: () -> Unit): View {
        val mode = options.mode
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(context, 40)
            isClickable = true
            isFocusable = true
            setPadding(dp(context, 12), dp(context, 7), dp(context, 12), dp(context, 7))
            this.background = RippleDrawable(android.content.res.ColorStateList.valueOf(if (dark(context)) 0x33FFFFFF else 0x22000000),
                ColorDrawable(background), null)
            setOnClickListener { if (toolbarEnabled()) safely("action", action) }
        }
        if (mode != S.DISPLAY_TEXT) content.addView(ImageView(context).apply {
            setImageDrawable(ChatToolbarGlyph(id, foreground))
            scaleType = ImageView.ScaleType.FIT_CENTER
            imageTintList = null
            contentDescription = title
        }, LinearLayout.LayoutParams(dp(context, 22), dp(context, 22)))
        if (mode != S.DISPLAY_ICON) content.addView(TextView(context).apply {
            text = title
            textSize = 13f
            setTextColor(foreground)
            gravity = Gravity.CENTER
            if (mode == S.DISPLAY_BOTH) setPadding(dp(context, 6), 0, 0, 0)
        })
        content.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(context, 8) }
        return content
    }
    private fun invokeNative(binding: ToolbarBinding, tool: NativeTool, longClick: Boolean) {
        if (!validBinding(binding)) return
        val grid = tool.grid.get() ?: return
        val adapter = grid.adapter ?: return
        if (tool.position !in 0 until adapter.count) return
        val item = grid.getChildAt(tool.position - grid.firstVisiblePosition)
            ?: runCatching { adapter.getView(tool.position, null, grid) }.getOrNull() ?: return
        // Source dispatch uses its captured listener with the current native Adapter/View/item ID.
        // Adapter/listener replacement alone must not consume a user click or schedule a replay.
        if (longClick) tool.longClickListener?.onItemLongClick(grid, item, tool.position, adapter.getItemId(tool.position))
        else tool.clickListener.onItemClick(grid, item, tool.position, adapter.getItemId(tool.position))
    }

    private fun showQuickReplies(binding: ToolbarBinding) {
        if (!validBinding(binding) || replyRequest != null) return
        val activity = binding.activity.get() ?: return
        val snapshot = options
        val replies = snapshot.replies
        if (replies.isEmpty()) { notice("请先在 Nice 聊天工具栏设置中添加快捷回复"); return }
        val target = currentTalker(activity)
        if (target.isBlank()) { notice("快捷回复发送失败"); return }
        val ticket = revision.get()
        val session = chatRevision.get()
        val weak = WeakReference(activity)
        submitWork("reply-account") {
            val directory = directory ?: feature.capability(HostDomains.DIRECTORY, this).get().also { directory = it }
            val database = directory.databaseIdentity()
            val account = directory.account()
            val identity = WeakReference(database)
            check(directory.databaseIdentity() === database) { "Chat toolbar account changed" }
            post("reply-picker") {
                val owner = weak.get() ?: return@post
                if (!validBinding(binding) || revision.get() != ticket || chatRevision.get() != session || currentTalker(owner) != target || replyRequest != null) return@post
                val request = ReplyRequest(weak, binding.footer, target, ticket, session, account, identity, replies)
                replyRequest = request
                val extras = Bundle().apply { putBinder("com.nice.mm.HOST_SESSION", hostSession) }
                try {
                    owner.startActivity(MonetUiTheme.attach(Intent()
                        .setClassName("com.nice.mm", "com.nice.mm.ChatToolbarChoiceActivity")
                        .putExtras(extras)
                        .putExtra("chat_toolbar_replies", snapshot.encodedReplies.toByteArray(Charsets.UTF_8))
                        .putExtra("chat_toolbar_choice", ReceiverTransport.remote(ReplyReceiver(this, request)))
                        .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)))
                } catch (failure: Throwable) {
                    dismissReplies()
                    throw failure
                }
            }
        }
    }
    private class ReplyRequest(
        val activity: WeakReference<Activity>,
        val footer: WeakReference<ViewGroup>,
        val target: String,
        val ticket: Long,
        val session: Long,
        val account: String,
        val database: WeakReference<Any>,
        var replies: List<String>?,
    ) {
        var dismiss: ResultReceiver? = null
        var result: Int? = null
        var cancelled = false
        fun clear() { replies = null; dismiss = null; result = null; cancelled = true }
    }
    /** A remote window holds neither an old runtime nor its reply snapshot alive. */
    private class ReplyReceiver(owner: ChatToolbarRuntime, request: ReplyRequest) : ResultReceiver(owner.mainHandler) {
        private val owner = WeakReference(owner)
        private val request = WeakReference(request)
        override fun onReceiveResult(code: Int, data: Bundle?) {
            val runtime = owner.get()
            val pending = request.get()
            if (code == -2) {
                @Suppress("DEPRECATION")
                val dismiss = data?.getParcelable<ResultReceiver>("dismiss")
                if (runtime == null || pending == null || !runtime.attachReply(pending, dismiss)) dismiss?.send(0, null)
            } else if (runtime != null && pending != null) runtime.safely("reply-select") { runtime.receiveReply(pending, code) }
        }
    }
    private fun attachReply(request: ReplyRequest, dismiss: ResultReceiver?): Boolean {
        if (!toolbarEnabled() || replyRequest !== request || request.cancelled || revision.get() != request.ticket) return false
        request.dismiss = dismiss
        return true
    }
    private fun receiveReply(request: ReplyRequest, index: Int) {
        if (replyRequest !== request || request.cancelled || request.result != null) return
        if (index == -1) { request.clear(); replyRequest = null; return }
        if (index !in request.replies.orEmpty().indices) return
        request.result = index
        // finish() can deliver the index before WeChat has resumed. Resume is the only retry signal.
        completeReply(request)
    }
    private fun completeReply(request: ReplyRequest) {
        if (replyRequest !== request || request.cancelled) return
        val activity = request.activity.get()
        if (!toolbarEnabled() || revision.get() != request.ticket || chatRevision.get() != request.session ||
            activity == null || activity.isDestroyed || activity.isFinishing) { dismissReplies(); return }
        if (resumed.get() !== activity || request.result == null || work.get() != null) return
        val index = request.result ?: return
        val text = request.replies?.getOrNull(index)
        if (text == null || request.footer.get()?.isAttachedToWindow != true || currentTalker(activity) != request.target) {
            dismissReplies()
            return
        }
        replyRequest = null
        request.clear()
        sendReply(request.activity, request.footer, request.target, text, request.ticket, request.session, request.account, request.database)
    }
    private fun sendReply(activity: WeakReference<Activity>, footer: WeakReference<ViewGroup>, target: String, text: String,
                          ticket: Long, session: Long, account: String, database: WeakReference<Any>) {
        submitWork("reply-send", ReplyOrigin(activity, footer, target, ticket, session)) {
            val service = directory ?: return@submitWork
            val current = BooleanSupplier {
                toolbarEnabled() && revision.get() == ticket && chatRevision.get() == session &&
                    activity.get() != null && resumed.get() === activity.get() && database.get() != null &&
                    service.databaseIdentity() === database.get() && service.account() == account
            }
            val accepted = current.asBoolean && textSender.sendText(target, text, current)
            if (!accepted && active()) notice("快捷回复发送失败")
            // Host dispatch may already have committed when it throws; this operation is never automatically replayed.
        }
    }
    /** No reply content or strong native UI reference survives in the lifecycle ticket. */
    private class ReplyOrigin(
        val activity: WeakReference<Activity>,
        val footer: WeakReference<ViewGroup>,
        val target: String,
        val ticket: Long,
        val session: Long,
    )
    private class Work(val replyOrigin: ReplyOrigin? = null) {
        @Volatile var future: Future<*>? = null
    }
    private fun submitWork(phase: String, replyOrigin: ReplyOrigin? = null, action: () -> Unit) {
        if (!toolbarEnabled()) return
        val next = Work(replyOrigin)
        if (!work.compareAndSet(null, next)) { notice("快捷回复正在处理"); return }
        try {
            next.future = feature.submit({
                if (toolbarEnabled()) try { action() } catch (failure: Throwable) {
                    report(phase, failure)
                    if (active()) notice("快捷回复发送失败")
                }
            }, {
                if (work.compareAndSet(next, null)) post("reply-ready") { replyRequest?.let(::completeReply) }
            })
            if (!active()) next.future?.cancel(true)
        } catch (failure: Throwable) {
            work.compareAndSet(next, null)
            report(phase, failure)
            if (active()) notice("快捷回复发送失败")
        }
    }
    private fun dismissReplies() {
        val request = replyRequest ?: return
        request.cancelled = true
        request.replies = null
        request.result = null
        // Retain a failed dismiss for the same explicit cleanup retry as owned native Views.
        request.dismiss?.send(0, null)
        request.clear()
        if (replyRequest === request) replyRequest = null
    }
    private fun validBinding(binding: ToolbarBinding): Boolean {
        val activity = binding.activity.get() ?: return false
        return toolbarEnabled() && !binding.retiring && binding.footer.get()?.isAttachedToWindow == true &&
            resumed.get() === activity && !activity.isFinishing && !activity.isDestroyed
    }
    private fun currentTalker(activity: Activity, allowPaused: Boolean = false): String {
        if (!active() || !onMain() || !allowPaused && resumed.get() !== activity) return ""
        val fragment = when {
            launcherType.isInstance(activity) -> HostReflection.invoke(launcherFragment, activity)
            chattingActivityType.isInstance(activity) -> HostReflection.invoke(activityFragment, activity)
            else -> null
        }
        val value = if (fragment != null && fragmentType.isInstance(fragment))
            HostReflection.invoke(chatExtra, fragment, "Chat_User") as? String
        else if (chattingActivityType.isInstance(activity)) activity.intent?.getStringExtra("Chat_User") else null
        return value?.trim()?.takeIf { it.length in 1..512 }.orEmpty()
    }

    private fun onChatTransition() {
        val request = replyRequest
        val sending = work.get()?.replyOrigin
        val activity = request?.activity?.get() ?: sending?.activity?.get()
        val footer = request?.footer?.get() ?: sending?.footer?.get()
        val target = request?.target ?: sending?.target
        val ticket = request?.ticket ?: sending?.ticket
        val session = request?.session ?: sending?.session
        // A matching fragment signal may arrive after the picker result queued its send.
        // Keep the content-free origin until actual worker exit, while real chat changes invalidate it.
        if (onMain() && toolbarEnabled() && (request == null || !request.cancelled) && activity != null &&
            ticket == revision.get() && session == chatRevision.get() && !activity.isFinishing &&
            !activity.isDestroyed && footer?.isAttachedToWindow == true &&
            currentTalker(activity, allowPaused = true) == target) return
        chatRevision.incrementAndGet()
        if (onMain()) safely("choice") { dismissReplies() }
    }

    private fun preparePanelMeasure(panel: View, method: Method) {
        val metrics = panel.resources.displayMetrics
        val fallback = if (metrics.widthPixels < metrics.heightPixels) 215 else 158
        val containerHeight = childAtPath(panel, 0, 0)?.layoutParams?.height?.takeIf { it > 0 } ?: dp(panel.context, fallback)
        val height = (containerHeight - dp(panel.context, 22)).coerceAtLeast(1)
        if (Modifier.isStatic(method.modifiers)) HostReflection.invoke(method, null, panel, metrics.widthPixels, height)
        else {
            val receiver = if (method.declaringClass.isInstance(panel)) panel else measureConstructor?.let { constructor ->
                if (constructor.parameterCount == 1) constructor.newInstance(panel) else constructor.newInstance()
            } ?: return
            HostReflection.invoke(method, receiver, metrics.widthPixels, height)
        }
    }
    private fun isInitAppGridMethod(method: Method): Boolean = method.declaringClass == appPanelType &&
        method.returnType == Void.TYPE && !Modifier.isAbstract(method.modifiers) &&
        (!modern || method.name == "r" && Modifier.isStatic(method.modifiers)) &&
        if (Modifier.isStatic(method.modifiers)) method.parameterTypes.contentEquals(arrayOf(appPanelType)) else method.parameterCount == 0
    private fun isPanelMeasureMethod(method: Method): Boolean = method.declaringClass.name.startsWith("$CHAT_PACKAGE.") &&
        method.returnType == Void.TYPE && !Modifier.isAbstract(method.modifiers) &&
        (!modern || method.declaringClass.name == "$CHAT_PACKAGE.g" && method.name == "a" && !Modifier.isStatic(method.modifiers)) &&
        if (Modifier.isStatic(method.modifiers)) method.parameterTypes.contentEquals(arrayOf(appPanelType, Integer.TYPE, Integer.TYPE))
        else method.parameterTypes.contentEquals(arrayOf(Integer.TYPE, Integer.TYPE))
    private fun panelFromHook(call: FeatureInvocation): View? {
        (call.receiver() as? View)?.takeIf { it.javaClass.name == APP_PANEL_CLASS }?.let { return it }
        for (index in 0 until call.argumentCount()) (call.argument(index) as? View)
            ?.takeIf { it.javaClass.name == APP_PANEL_CLASS }?.let { return it }
        return null
    }
    private fun panelState(panel: View): PanelState {
        panelStates.firstOrNull { it.panel.get() === panel }?.let { return it }
        check(panelStates.size < MAX_BINDINGS) { "Chat toolbar panel capacity exceeded" }
        return PanelState(++nextIdentity, WeakReference(panel)).also { panelStates += it }
    }
    private fun ownsPanel(panel: View) = bindings.any { !it.retiring && !it.detached && it.panel.get() === panel }
    private fun cancelPanel(state: PanelState) {
        updates.cancel("snapshot-${state.identity}")
        updates.cancel("watchdog-${state.identity}")
    }
    private fun removePanel(panel: View) {
        val state = panelStates.firstOrNull { it.panel.get() === panel } ?: return
        cancelPanel(state)
        state.tools = emptyList()
        panelStates.remove(state)
    }

    /** A real native enter/resume is sufficient even if construction preceded owner installation. */
    private fun recoverFooters(root: View) {
        if (!active() || !onMain() || !root.isAttachedToWindow || !root.isShown) return
        val found = ArrayList<ViewGroup>()
        walk(root, skip = { !it.isAttachedToWindow || !it.isShown || recyclerType.isInstance(it) ||
            it is AdapterView<*> || footerType.isInstance(it) }) { view ->
            if (footerType.isInstance(view) && view is ViewGroup && view.isAttachedToWindow && view.isShown) {
                check(found.size < MAX_BINDINGS)
                found += view
            }
        }
        found.forEach(::attachFooter)
        if (options.enabled) initializeKnownPanels()
    }

    override fun onActivityResumed(activity: Activity) {
        if (!active() || !onMain()) return
        resumed = WeakReference(activity)
        val request = replyRequest
        if (request == null || request.activity.get() !== activity || request.cancelled) {
            chatRevision.incrementAndGet()
            safely("choice") { dismissReplies() }
        } else safely("reply-return") { completeReply(request) }
        if (!launcherType.isInstance(activity) && !chattingActivityType.isInstance(activity)) return
        safely("resume") {
            bindings.filter { it.retiring }.toList().forEach(::retire)
            val decor = activity.window?.decorView ?: return@safely
            recoverFooters(decor)
        }
    }
    override fun onActivityPaused(activity: Activity) {
        if (resumed.get() !== activity) return
        resumed.clear()
        // The Nice capsule deliberately pauses the host. Its result is held until this host resumes.
        val request = replyRequest
        if (request == null || request.activity.get() !== activity || request.cancelled) {
            chatRevision.incrementAndGet()
            if (onMain()) safely("choice") { dismissReplies() }
        }
    }
    override fun onActivityDestroyed(activity: Activity) {
        onActivityPaused(activity)
        if (!onMain()) return
        if (replyRequest?.activity?.get() === activity) {
            chatRevision.incrementAndGet()
            safely("choice") { dismissReplies() }
        }
        for (binding in bindings.filter { it.activity.get() === activity }.toList()) safely("destroy") { retire(binding) }
    }
    override fun onActivityCreated(activity: Activity, state: Bundle?) { }
    override fun onActivityStarted(activity: Activity) { }
    override fun onActivityStopped(activity: Activity) { }
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) { }

    private fun retire(binding: ToolbarBinding) {
        binding.retiring = true
        var failure: Throwable? = null
        fun release(action: () -> Unit) {
            try { action() } catch (error: Throwable) {
                if (failure == null) failure = error else if (failure !== error) failure.addSuppressed(error)
            }
        }
        release { binding.chipPosition.close() }
        binding.listener?.let { listener -> release {
            binding.root.removeOnAttachStateChangeListener(listener)
            binding.listener = null
        } }
        release {
            for (index in 0 until binding.row.childCount) binding.row.getChildAt(index).setOnClickListener(null)
            binding.row.removeAllViews()
        }
        release { (binding.root.parent as? ViewGroup)?.removeView(binding.root) }
        if (failure == null) {
            val panel = binding.panel.get()
            bindings.remove(binding)
            if (panel != null && bindings.none { it.panel.get() === panel }) removePanel(panel)
            binding.panel.clear()
            binding.renderedItems = null
        } else throw IllegalStateException("Chat toolbar footer cleanup incomplete", failure)
    }
    override fun close() {
        closed = true
        if (current.get() === this) current.clear()
        revision.incrementAndGet()
        chatRevision.incrementAndGet()
        updates.close()
        work.get()?.future?.cancel(true)
        var failure: Throwable? = null
        if (registered) try { application.unregisterActivityLifecycleCallbacks(this); registered = false }
        catch (error: Throwable) { failure = error }
        try {
            if (!cleaned) {
                if (onMain()) cleanOnMain()
                else if (cleanup.outstandingCount() == 0) {
                    check(cleanup.post("cleanup", 0) { cleanOnMain() }) { "Chat toolbar cleanup queue refused" }
                }
            }
        } catch (error: Throwable) {
            if (failure == null) failure = error else if (failure !== error) failure.addSuppressed(error)
        }
        failure?.let { throw IllegalStateException("Chat toolbar cleanup incomplete", it) }
    }
    fun destroy() = close()
    private fun cleanOnMain() {
        var failure: Throwable? = null
        try { dismissReplies() } catch (error: Throwable) { failure = error }
        for (binding in bindings.toList()) try { retire(binding) } catch (error: Throwable) {
            if (failure == null) failure = error else if (failure !== error) failure.addSuppressed(error)
        }
        panelStates.forEach { it.tools = emptyList() }
        panelStates.clear()
        drawableFields.clear()
        resumed.clear()
        cleaned = bindings.isEmpty() && replyRequest == null
        failure?.let { throw IllegalStateException("Chat toolbar UI restoration incomplete", it) }
    }
    override fun cleanupComplete() = closed && !registered && cleaned && updates.outstandingCount() == 0 &&
        cleanup.outstandingCount() == 0 && work.get() == null

    private fun post(key: String, delayMillis: Long = 0L, action: () -> Unit) =
        updates.post(key, delayMillis) { if (active()) safely("callback", action) }
    private fun notice(text: String) {
        post("notice") { Toast.makeText(application, text, Toast.LENGTH_SHORT).show() }
    }
    private fun safely(phase: String, action: () -> Unit) {
        try { action() } catch (failure: Throwable) { report(phase, failure) }
    }
    private fun report(phase: String, failure: Throwable) {
        val first = synchronized(reported) { reported.add(phase) }
        if (first) feature.reportCleanup(IllegalStateException("Chat toolbar $phase failed", failure))
    }
    private fun childAtPath(root: View, vararg indexes: Int): View? {
        var current = root
        for (index in indexes) {
            val group = current as? ViewGroup ?: return null
            if (index !in 0 until group.childCount) return null
            current = group.getChildAt(index) ?: return null
        }
        return current
    }
    private fun findView(root: View, predicate: (View) -> Boolean): View? {
        var found: View? = null
        walk(root, skip = { found != null }) { if (found == null && predicate(it)) found = it }
        return found
    }
    private fun walk(root: View, skip: (View) -> Boolean = { false }, action: (View) -> Unit) {
        val pending = ArrayDeque<View>()
        pending.add(root)
        var visited = 0
        while (pending.isNotEmpty()) {
            val view = pending.removeLast()
            check(++visited <= MAX_NODES) { "Chat toolbar discovery capacity exceeded" }
            action(view)
            if (!skip(view) && view is ViewGroup) {
                check(pending.size + view.childCount <= MAX_NODES) { "Chat toolbar discovery stack capacity exceeded" }
                for (index in view.childCount - 1 downTo 0) pending.add(view.getChildAt(index))
            }
        }
    }
    private fun Context.findActivity(): Activity? {
        var value: Context = this
        repeat(MAX_DEPTH) {
            if (value is Activity) return value
            val next = (value as? ContextWrapper)?.baseContext ?: return null
            if (next === value) return null
            value = next
        }
        return null
    }
    private fun dark(context: Context) = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private fun foreground(context: Context) = MonetUiTheme.color(context, Role.ON_SURFACE, if (dark(context)) Color.WHITE else Color.rgb(35, 35, 35))
    private fun background(context: Context) = if (MonetUiTheme.current(context) != null)
        (MonetUiTheme.color(context, Role.SURFACE_VARIANT, Color.TRANSPARENT) and 0x00ffffff) or 0x33000000
        else if (dark(context)) 0x22FFFFFF else 0x11000000
    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()
    private fun nativeMethod(type: Class<*>, name: String, returns: Class<*>, vararg parameters: Class<*>): Method =
        HostReflection.findMethod(type, name, *parameters).apply {
            check(returnType == returns && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
            isAccessible = true
        }

    private class ToolbarBinding(
        val identity: Long,
        val activity: WeakReference<Activity>,
        val footer: WeakReference<ViewGroup>,
        val root: HorizontalScrollView,
        val row: LinearLayout,
        val chipPosition: ChatToolbarNewMessagePosition,
    ) {
        var panel = WeakReference<View>(null)
        var listener: View.OnAttachStateChangeListener? = null
        var retiring = false
        var detached = false
        var renderedItems: List<S.Item>? = null
        var renderedMode = ""
        var renderedVersion = -1L
        var foreground = 0
        var background = 0
    }
    private class PanelState(val identity: Long, val panel: WeakReference<View>) {
        var tools: List<NativeTool> = emptyList()
        var lastSnapshotAt = 0L
        var version = 0L
    }
    private class NativeTool(
        val id: String,
        val grid: WeakReference<GridView>,
        val adapter: WeakReference<out Adapter>,
        val position: Int,
        val itemId: Long,
        val clickListener: AdapterView.OnItemClickListener,
        val longClickListener: AdapterView.OnItemLongClickListener?,
    )
    companion object {
        const val TOOLBAR_TAG = "Nice:ChatToolbar"
        const val MAX_BINDINGS = 32
        const val MAX_GRIDS = 32
        const val MAX_GRID_ITEMS = 256
        const val MAX_NODES = 1024
        const val MAX_DEPTH = 32
        const val MAX_DRAWABLE_TYPES = 32
        const val MAX_DRAWABLE_FIELDS = 64
        const val MAX_CALLBACKS = MAX_BINDINGS * 3 + 8
        // Admission weight: config/parsed replies + bounded native/action/UI ledgers + retained cleanup debt.
        const val STATE_BYTES = 8L * 1024 * 1024
        private const val CHAT_FOOTER_CLASS = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
        private const val APP_PANEL_CLASS = "com.tencent.mm.pluginsdk.ui.chat.AppPanel"
        private const val CHAT_PACKAGE = "com.tencent.mm.pluginsdk.ui.chat"
        private const val GRID_INIT_WATCHDOG_DELAY_MS = 1500L
        private const val SNAPSHOT_DEBOUNCE_MS = 2000L
        private val MAIN_BUDGET = ResourceBudget(mapOf(S.ID to MAX_CALLBACKS.toLong()))
        private val CLEANUP_BUDGET = ResourceBudget(mapOf(S.ID to 1L))
        @Volatile private var current = WeakReference<ChatToolbarRuntime>(null)
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            check(current.get() == null) { "Previous chat toolbar generation still active" }
            val runtime = ChatToolbarRuntime(feature, application)
            feature.own(runtime)
            runtime.start()
            current = WeakReference(runtime)
        }
        @JvmStatic fun configure(configuration: Map<String, Any>) {
            current.get()?.takeIf { it.active() }?.configure(readOptions { key -> configuration[key.id()] ?: key.defaultValue() })
        }
        private fun readOptions(value: (SettingKey<*>) -> Any): Options = Options(
            value(S.ENABLED) as Boolean, value(S.DISPLAY_MODE) as String,
            S.loadItems(value(S.ITEMS) as String), S.loadQuickReplies(value(S.QUICK_REPLIES) as String),
            value(S.QUICK_REPLIES) as String,
        )
    }
}
