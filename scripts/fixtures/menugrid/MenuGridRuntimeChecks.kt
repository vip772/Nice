package com.nice.mm.runtime.host.menugrid

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.*
import com.nice.mm.core.feature.MessageMenuGridSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.lifecycle.*
import com.nice.mm.runtime.features.menugrid.MessageMenuGridFeature
import com.nice.mm.runtime.host.versions.HostCapabilityManifest
import java.lang.reflect.Executable
import java.util.function.Consumer

/** Actual runtime/targets/geometry and actual core lifecycle; Android/3180/native installation are doubles. */
private var assertions = 0
private val profile = HostProfile.V8078_3180
private val environment = if (java.lang.Boolean.getBoolean("nice.grid.candidate")) {
    FeatureEnvironment(profile, setOf(HostCapability.MESSAGE_MENU_GRID))
} else HostCapabilityManifest.environment(profile)
private fun verify(value: Boolean, label: String) { assertions++; if (!value) throw AssertionError(label) }
private fun <T> mainThread(action: () -> T): T {
    Looper.setMain(true)
    return try { action() } finally { Looper.setMain(false) }
}
private class NativeFailure(label: String) : RuntimeException(label)

private class Resources(private val definition: FeatureDefinition) : FeatureResources {
    val handles = ResourceBudget(mapOf(S.ID to definition.budget().handles().toLong()))
    val owned = ResourceBudget(mapOf(S.ID to definition.budget().ownedHandles().toLong()))
    val bytes = ResourceBudget(mapOf(S.ID to definition.budget().cacheBytes()))
    val entries = ResourceBudget(mapOf(S.ID to definition.budget().cacheEntries().toLong()))
    val hooks = linkedMapOf<Executable, FeatureInterceptor>()
    val retired = linkedMapOf<Executable, FeatureInterceptor>()
    val nativeCalls = hashMapOf<Executable, Int>()
    val errors = mutableListOf<Throwable>()
    var peakEntries = 0L
    override fun tasks(feature: String, errors: Consumer<Throwable>): TaskOwner =
        throw AssertionError("No worker task is used by this runtime")
    override fun <K, V> cache(feature: String): BudgetCache<K, V> =
        BudgetCache(bytes, entries, feature, definition.budget().cacheEntries())
    override fun observe(method: Executable, feature: String, callback: Consumer<Executable>): AutoCloseable =
        throw AssertionError("These hooks modify temporary native state")
    override fun own(feature: String, handle: AutoCloseable): AutoCloseable {
        val ownerPermit = owned.reserve(feature, 1)
        val handlePermit = handles.reserve(feature, 1)
        return object : DeferredCleanup {
            private var complete = false
            override fun cleanupComplete() = complete
            override fun close() {
                if (complete) return
                handle.close()
                if (handle is DeferredCleanup && !handle.cleanupComplete()) return
                handlePermit.close(); ownerPermit.close(); complete = true
            }
        }
    }
    override fun modify(method: Executable, feature: String, callback: FeatureInterceptor): AutoCloseable {
        val permit = handles.reserve(feature, 1)
        verify(hooks.putIfAbsent(method, callback) == null, "One fixture subscription per declared target")
        return AutoCloseable { hooks.remove(method); retired[method] = callback; permit.close() }
    }
    fun invoke(method: Executable, receiver: Any, arguments: Array<Any?>, body: (Array<Any?>) -> Any?): Any? {
        val invocation = object : FeatureInvocation {
            private var proceeded = false
            override fun receiver(): Any = receiver
            override fun argument(index: Int): Any? = arguments[index]
            override fun argumentCount() = arguments.size
            override fun argument(index: Int, value: Any?) { arguments[index] = value }
            override fun proceed(): Any? {
                verify(!proceeded, "Actual runtime calls native ${method.name} at most once")
                proceeded = true
                nativeCalls[method] = (nativeCalls[method] ?: 0) + 1
                peakEntries = maxOf(peakEntries, entries.used())
                return body(arguments)
            }
            override fun proceedWith(target: Any?, values: Array<Any?>): Any? {
                verify(target === receiver && values.size == arguments.size, "Native receiver/signature preserved")
                values.copyInto(arguments)
                return proceed()
            }
        }
        val hook = hooks[method]
        return if (hook != null) hook.invoke(invocation) else invocation.proceed()
    }
    fun zero() {
        verify(handles.used() == 0L && owned.used() == 0L && bytes.used() == 0L && entries.used() == 0L && hooks.isEmpty(),
            "All actual runtime owner/subscription/frame reservations released")
        verify(Handler.pending() == 0, "No cleanup callback left queued")
    }
}
private class Harness {
    val application = Application()
    private val definition = FeatureDefinitions.all().single { it.id() == S.ID }
    val resources = Resources(definition)
    val registry = FeatureRegistry(ConfigSchema.standard(), resources, "com.tencent.mm", resources.errors::add)
    lateinit var context: FeatureContext
    var installations = 0
    val configuration = HashMap<String, Any>(ConfigSchema.standard().defaults()).apply { put(S.ENABLED.id(), true) }
    val show: Executable
    val create: Executable
    val setContent: Executable
    val showAt: Executable
    val owner: MessageMenuGridRuntime
    init {
        Looper.setMain(false)
        registry.register(definition) { context ->
            this.context = context; installations++
            MessageMenuGridFeature.install(context, application)
        }
        registry.apply(configuration, FeatureEnvironment(profile, emptySet()))
        registry.apply(configuration, HostCapabilityManifest.environment(HostProfile.UNKNOWN))
        verify(installations == 0 && resources.hooks.isEmpty(), "Missing capability and unknown profile never reach native menu")
        registry.apply(configuration, environment)
        verify(registry.states()[S.ID] == "ENABLED", "Install actual runtime: ${resources.errors}")
        verify(resources.hooks.size == 4 && resources.handles.used() == 5L && resources.owned.used() == 1L,
            "Four real subscriptions plus one runtime handle; cache gate is only a session object")
        show = resources.hooks.keys.single { it.name == "p" }
        create = resources.hooks.keys.single { it.name == "a" }
        setContent = resources.hooks.keys.single { it.name == "setContentView" }
        showAt = resources.hooks.keys.single { it.name == "showAtLocation" }
        val active = MessageMenuGridRuntime::class.java.getDeclaredField("active").apply { isAccessible = true }
        owner = active.get(null) as MessageMenuGridRuntime
    }
    fun frame(): Any? {
        val field = MessageMenuGridRuntime::class.java.getDeclaredField("frames").apply { isAccessible = true }
        return (field.get(owner) as ThreadLocal<*>).get()
    }
    fun close() { Looper.setMain(false); registry.close(); resources.zero() }
}
private class Item : MenuItem { override fun isVisible() = true }
private class Menu(private val harness: Harness, count: Int) {
    val owner = eu5.s0()
    val anchor = View(harness.application)
    val root = LinearLayout(harness.application).apply { orientation = LinearLayout.VERTICAL; setPadding(6, 6, 6, 6) }
    val parent = LinearLayout(harness.application).apply { orientation = LinearLayout.VERTICAL; setPadding(6, 4, 6, 4) }
    // Deliberately differ from resource-array order: actual parent position determines native visual order.
    val rows = listOf(0x7f0a48d1, 0x7f0a48cf, 0x7f0a48d2).map { id ->
        LinearLayout(harness.application).apply { this.id = id; orientation = LinearLayout.HORIZONTAL; setPadding(4, 2, 4, 2) }
    }
    val separators = List(2) { View(harness.application) }
    val clicks = IntArray(count)
    val views = List(count) { index ->
        LinearLayout(harness.application).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(80, 72)
            val content = LinearLayout(harness.application).apply {
                orientation = LinearLayout.VERTICAL
                addView(View(harness.application), LinearLayout.LayoutParams(64, 64))
            }
            addView(content, LinearLayout.LayoutParams(80, 72))
            setOnClickListener { clicks[index]++ }
        }
    }
    val itemParams = views.map { it.layoutParams }
    val childParams = views.flatMap { listOf(it.getChildAt(0), (it.getChildAt(0) as LinearLayout).getChildAt(0)) }
        .associateWith { it.layoutParams }
    val nativeChildren: List<List<View>>
    var bindingCalls = 0
    private val initialBinding = eu5.Binding { _, _, _ -> bindingCalls++ }
    private val createdBinding = eu5.Binding { _, _, _ -> bindingCalls++ }
    var expectedBinding = initialBinding
    init {
        owner.t = initialBinding; owner.f = anchor
        root.addView(parent, LinearLayout.LayoutParams(-2, -2))
        rows.forEachIndexed { index, row ->
            parent.addView(row, LinearLayout.LayoutParams(248, 76))
            if (index < 2) parent.addView(separators[index], LinearLayout.LayoutParams(-1, 2))
        }
        val chunk = (count + 2) / 3
        views.forEachIndexed { index, view ->
            owner.x.items.add(Item())
            rows[(index / chunk.coerceAtLeast(1)).coerceAtMost(2)].addView(view)
        }
        nativeChildren = rows.map { row -> (0 until row.childCount).map { row.getChildAt(it) } }
    }
    fun createAndBind(failureAt: Executable? = null, failure: Throwable? = null) {
        harness.resources.invoke(harness.create, com.tencent.mm.ui.chatting.viewitems.o0(), arrayOf(owner.x, anchor, null)) {
            if (failureAt == harness.create) throw failure!!
            owner.t = createdBinding; expectedBinding = createdBinding; null
        }
        views.forEachIndexed { index, view -> owner.t.bind(view, index, owner.x.getItem(index)) }
    }
    fun render(failureAt: Executable? = null, failure: Throwable? = null, includeShowAt: Boolean = true) {
        createAndBind(failureAt, failure)
        harness.resources.invoke(harness.setContent, owner.m, arrayOf(root)) { arguments ->
            if (failureAt == harness.setContent) throw failure!!
            owner.m.setContentView(arguments[0] as View); null
        }
        if (includeShowAt) harness.resources.invoke(harness.showAt, owner.m,
            arrayOf(anchor, Gravity.LEFT or Gravity.TOP, 1000, 1000)) { arguments ->
            if (failureAt == harness.showAt) throw failure!!
            owner.m.showAtLocation(arguments[0] as View, arguments[1] as Int, arguments[2] as Int, arguments[3] as Int); null
        }
    }
    fun call(result: Boolean = true, body: () -> Unit = { render() }): Any? =
        harness.resources.invoke(harness.show, owner, arrayOf(1000, 1000)) { body(); result }
    fun assertOriginal() {
        verify(root.childCount == 1 && root.getChildAt(0) === parent && parent.parent === root, "Original native content hierarchy restored")
        rows.forEachIndexed { index, row ->
            verify((0 until row.childCount).map { row.getChildAt(it) } == nativeChildren[index], "Original native child identities/order restored")
            verify(row.visibility == View.VISIBLE && row.layoutParams.width == 248 && row.layoutParams.height == 76,
                "Original row visibility and dimensions restored")
        }
        views.forEachIndexed { index, view -> verify(view.layoutParams === itemParams[index], "Exact original item LayoutParams restored") }
        childParams.forEach { (view, params) -> verify(view.layoutParams === params, "Exact original inner/icon LayoutParams restored") }
        verify(separators.all { it.visibility == View.VISIBLE }, "Native separators restored")
        verify(owner.F && owner.m.width == 180 && owner.m.height == 200, "Original flag and PopupWindow dimensions restored")
        verify(owner.t === expectedBinding, "Temporary proxies removed without erasing native binding replacement")
    }
    fun assertGrid(columns: Int) {
        verify(root.getChildAt(0) is ScrollView && parent.parent === root.getChildAt(0), "Actual production runtime inserted its ScrollView")
        val visualRows = (0 until parent.childCount).map { parent.getChildAt(it) }.filterIsInstance<LinearLayout>()
            .filter { it.visibility == View.VISIBLE }
        verify(visualRows.size == (views.size + columns - 1) / columns, "Every item remains available beyond visible-row cap")
        verify(visualRows.all { it.childCount in 1..columns }, "Requested column limit used by actual native-view reparenting")
        verify(visualRows.flatMap { row -> (0 until row.childCount).map { row.getChildAt(it) } } == views,
            "All native View identities remain in model order")
        verify(!owner.F && owner.m.width == -2 && owner.m.height == -2, "Temporary source height behavior used during native show")
    }
}

private fun successAndFailure() {
    val success = Harness(); val menu = Menu(success, 18)
    mainThread {
        verify(menu.call { menu.render(); menu.assertGrid(5) } == true, "Native successful result unchanged")
        verify(menu.owner.F && menu.owner.t === menu.expectedBinding, "Successful finally restores temporary flag/binding")
        verify(success.resources.bytes.used() == 0L && success.frame() == null, "Successful view ownership returns to native window, frame cleared")
        menu.views.forEach { verify(it.performClick(), "Original click remains installed") }
        verify(menu.clicks.all { it == 1 } && menu.bindingCalls == 18, "Native binding and click each execute once")
        verify(menu.owner.m.lastX < 1000 && menu.owner.m.lastY < 1000, "Actual showAt interceptor clamps absolute coordinates")
        verify(success.resources.nativeCalls.values.all { it == 1 }, "Every successful native stage runs once")
    }
    success.close()

    val declined = Harness(); val original = Menu(declined, 18)
    mainThread { verify(original.call(false) { original.render(); original.assertGrid(5) } == false, "Native false unchanged"); original.assertOriginal() }
    verify(declined.resources.bytes.used() == 0L && declined.resources.errors.isEmpty(), "Declined show completely repaired")
    declined.close()

    // Each failure is thrown by the native stage, after the relevant real interceptor entered.
    for (stage in listOf("create", "set", "showAt", "outer")) {
        val h = Harness(); val m = Menu(h, 18); val expected = NativeFailure("native $stage")
        val target = when (stage) { "create" -> h.create; "set" -> h.setContent; "showAt" -> h.showAt; else -> null }
        mainThread {
            try { m.call { m.render(target, expected); if (stage == "outer") throw expected }; throw AssertionError("Native failure swallowed") }
            catch (actual: NativeFailure) { verify(actual === expected, "Exact native $stage failure propagated") }
            m.assertOriginal()
            verify(h.resources.nativeCalls.values.all { it == 1 } && h.frame() == null, "Failed native stage does not replay and frame exits")
        }
        verify(h.resources.bytes.used() == 0L && h.resources.errors.isEmpty(), "Native failures are not misreported as module errors")
        h.close()
    }
    val partial = Harness(); val p = Menu(partial, 18)
    p.parent.failNextAdd = true
    mainThread { p.call(false) { p.render(includeShowAt = false) }; p.assertOriginal() }
    verify(partial.resources.errors.size == 1 && partial.resources.bytes.used() == 0L, "Partial real reparent failure rolls back and reports once")
    partial.close()
}
private fun inFlightAndRestorationDebt() {
    val h = Harness(); val m = Menu(h, 18)
    mainThread {
        m.call {
            m.render(); m.assertGrid(5)
            verify(h.resources.bytes.used() == 65536L && h.resources.entries.used() == 1L, "In-flight frame owns its actual reservation")
            h.registry.close()
            verify(!h.context.isActive() && !h.owner.cleanupComplete(), "Close invalidates immediately while native show is running")
            verify(h.resources.handles.used() == 1L && h.resources.owned.used() == 1L && h.resources.bytes.used() == 65536L,
                "In-flight close retains owner and frame; only four subscriptions have released")
        }
        verify(h.owner.cleanupComplete() && h.resources.bytes.used() == 0L && h.frame() == null, "Native finally really exits and clears its retained frame")
    }
    h.close()

    val debt = Harness(); val broken = Menu(debt, 18)
    mainThread {
        broken.call(false) { broken.render(); broken.views[0].failOnParams = broken.itemParams[0] }
        verify(debt.resources.bytes.used() == 65536L && debt.resources.entries.used() == 1L,
            "An actual failing LayoutParams restoration keeps cache charge")
        verify(debt.resources.errors.size == 1 && broken.owner.t !== broken.expectedBinding, "Failed repair retains its real proxy/undo debt")
    }
    val errorsBeforeWorkerClose = debt.resources.errors.size
    Looper.setMain(false); debt.registry.close()
    verify(Handler.pending() == 1 && debt.resources.handles.used() == 1L && debt.resources.owned.used() == 1L,
        "Worker close queues one main restoration and retains owner")
    verify(debt.resources.errors.size == errorsBeforeWorkerClose + 1,
        "A real cleanup failure is propagated by worker close exactly once")
    mainThread { Handler.drain() }
    verify(debt.resources.bytes.used() == 65536L && !debt.owner.cleanupComplete(), "Failed main-thread cleanup cannot release restoration debt")
    verify(debt.resources.errors.size == errorsBeforeWorkerClose + 1,
        "A post-close failed callback does not report again through the inactive session")
    val installs = debt.installations
    val errorsBeforeRetry = debt.resources.errors.size
    var propagated = false
    Looper.setMain(false)
    try { debt.owner.close() } catch (_: Throwable) { propagated = true }
    verify(propagated, "A retained cleanup failure propagates from the next worker close")
    verify(debt.resources.errors.size == errorsBeforeRetry,
        "Direct post-close cleanup retry does not report through the inactive session")
    mainThread { Handler.drain() }
    verify(debt.resources.bytes.used() == 65536L && !debt.owner.cleanupComplete(),
        "A second failed main-thread retry retains restoration debt")
    verify(debt.resources.errors.size == errorsBeforeRetry,
        "Repeated failed cleanup callback remains report-suppressed after close")
    debt.registry.apply(debt.configuration, environment)
    verify(debt.installations == installs && debt.registry.states()[S.ID] == "FAILED", "A pending restoration cannot be bypassed by a new generation")
    // apply may have scheduled the same keyed retry; consume it after the native fault is removed.
    broken.views[0].failOnParams = null
    mainThread { Handler.drain() }
    Looper.setMain(false); debt.registry.close()
    mainThread { broken.assertOriginal() }
    debt.resources.zero()
}
private fun frameAndItemBounds() {
    val h = Harness()
    fun nest(depth: Int) {
        val m = Menu(h, 1)
        m.call(false) {
            verify(h.resources.entries.used() == minOf(depth, 4).toLong(), "At most four native frames admitted")
            val frame = h.frame()
            verify((frame == null) == (depth == 5), "Fifth native-only scope cannot capture into its outer frame")
            m.createAndBind()
            if (depth < 5) { nest(depth + 1); verify(h.frame() === frame, "Nested finally restores the original ThreadLocal frame") }
        }
    }
    mainThread { nest(1); verify(h.frame() == null, "Last nested frame removed") }
    verify(h.resources.peakEntries == 4L && h.resources.bytes.used() == 0L && h.resources.errors.isEmpty(), "Four-slot peak and native-only fifth leave no frame charge")
    h.close()
    for (count in listOf(128, 129)) {
        val cap = Harness(); val m = Menu(cap, count)
        mainThread {
            verify(m.call { m.render(); if (count == 128) m.assertGrid(5) } == true, "Native result unchanged at menu capacity")
            if (count == 129) m.assertOriginal()
            verify(m.bindingCalls == count, "Every original binding still delegates at capacity")
        }
        verify(cap.resources.bytes.used() == 0L && cap.resources.entries.used() == 0L, "Capacity path releases synchronous reservation")
        verify((cap.resources.errors.isEmpty()) == (count == 128), "128 items work; 129 falls back without truncation")
        cap.close()
    }
}
private fun nextMenuConfigurationAndCycles() {
    val h = Harness(); val old = Menu(h, 18)
    mainThread { old.call { old.render(); old.assertGrid(5) } }
    h.configuration[S.COLUMNS.id()] = 8; h.configuration[S.MAX_ROWS.id()] = 5
    h.registry.apply(h.configuration, environment); MessageMenuGridRuntime.configure(h.configuration)
    verify(h.installations == 1, "Options retain the actual runtime generation")
    val next = Menu(h, 18); next.anchor.window.set(0, 0, 240, 320)
    mainThread { next.call { next.render(); next.assertGrid(8) } }
    verify((old.root.getChildAt(0) as ScrollView).getChildAt(0) === old.parent, "Changing options does not destroy an already native-owned menu")
    h.close()
    for (round in 0 until 20) {
        val cycle = Harness(); val menu = Menu(cycle, 6)
        mainThread { menu.call(); verify(menu.owner.t === menu.expectedBinding && cycle.resources.bytes.used() == 0L, "Repeated native show releases frame $round") }
        cycle.close()
    }
}
fun main() {
    println("Grid $profile: " + if (java.lang.Boolean.getBoolean("nice.grid.candidate")) "candidate" else "published manifest")
    successAndFailure(); inFlightAndRestorationDebt(); frameAndItemBounds(); nextMenuConfigurationAndCycles()
    println("PASS actual MessageMenuGridRuntime: $assertions assertions; four production interceptors, native-once/error, successful layout/click identity, false/exception rollback, partial failure, in-flight close, real restoration debt/retry, four-frame and 128-item boundaries, hot next-menu options and 20 generations; explicit Android/3180 doubles, no ART/pixel acceptance")
}
