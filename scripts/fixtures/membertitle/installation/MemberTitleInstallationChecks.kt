package com.nice.mm.runtime.host.membertitle

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.FeatureDefinitions
import com.nice.mm.core.feature.FeatureEnvironment
import com.nice.mm.core.feature.FeatureInterceptor
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.FeatureRegistry
import com.nice.mm.core.feature.FeatureResources
import com.nice.mm.core.feature.MemberTitleSettings as Settings
import com.nice.mm.core.host.CapabilityKey
import com.nice.mm.core.host.CapabilityLease
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.lifecycle.BudgetCache
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.TaskOwner
import com.nice.mm.runtime.config.MemberTitleConfigProtocol
import com.nice.mm.runtime.features.membertitle.MemberTitleFeature
import com.nice.mm.runtime.host.versions.HostCapabilityManifest
import com.nice.mm.runtime.host.Database
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.QueryBlock
import com.tencent.mm.storage.e9
import com.tencent.mm.ui.chatting.component.q2
import com.tencent.mm.ui.chatting.viewitems.b0
import com.tencent.mm.ui.chatting.viewitems.h0
import gk5.d
import java.lang.reflect.Executable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Consumer

private const val ROOM_A = "123@chatroom"
private const val ROOM_B = "456@im.chatroom"
private const val ALICE = "wxid_alice"
private const val BOB = "wxid_bob"
private const val OWNER = "\u7fa4\u4e3b"
private const val MEMBER = "\u7fa4\u5458"
private const val ADMIN = "\u7ba1\u7406\u5458"
private val definition = FeatureDefinitions.all().single { it.id() == Settings.ID }
private val modern = java.lang.Boolean.getBoolean("nice.title.modern")
private val candidate = java.lang.Boolean.getBoolean("nice.title.candidate")
private val profile = if (modern) HostProfile.V8080_3220 else HostProfile.V8078_3180
private val manifest = HostCapabilityManifest.environment(profile)
private val environment = if (candidate) FeatureEnvironment(profile, manifest.capabilities() + HostCapability.MEMBER_TITLE) else manifest

fun main() {
    check(Looper.myLooper() === Looper.getMainLooper())
    check(!candidate || modern && !manifest.supports(HostCapability.MEMBER_TITLE))
    check(!modern || !environment.supports(HostCapability.LEGACY_CONTRACTS))
    Harness().use { it.admissionAndRollback() }
    Harness().use { it.lifecycleAndReuse() }
    Harness().use { it.prefetchedViewCompletes() }
    Harness().use { it.pendingAndInvalidation() }
    Harness().use { it.rollbackAndAccountSwitch() }
    println("PASS member-title $profile candidate=$candidate: 11 targets and failure points, missing contract, native once/exception, 20 reopens, role/visibility, work handoff, config save, rollback and account replacement")
}

private class Harness : AutoCloseable {
    val app = Application()
    val activity = Activity()
    val adapter = Adapter()
    val schema = ConfigSchema(Settings.ALL_SETTINGS)
    var values: Map<String, Any> = schema.defaults()
    val registry = FeatureRegistry(schema, adapter, "com.tencent.mm", adapter.errors::add)
    val binder = b0::class.java.getDeclaredMethod("p", h0::class.java, d::class.java, e9::class.java, String::class.java)
    val refresh = q2::class.java.getDeclaredMethod("w0")
    val first = d(ROOM_A, q2())
    val second = d(ROOM_B, q2())
    val db get() = adapter.directory.database
    val configs = AtomicInteger()

    init {
        registry.register(definition) { MemberTitleFeature.install(it, app) }
        app.contentResolver.callHandler = { method, extras ->
            HostEnvironment.requireWorker()
            check(method == MemberTitleConfigProtocol.METHOD)
            val next = MemberTitleConfigProtocol.apply(values, MemberTitleConfigProtocol.decode(extras))
            if (next != null) { values = next; configs.incrementAndGet(); MemberTitleServices.configure(values) }
            Bundle().apply { putBoolean("ok", next != null) }
        }
    }

    fun apply(enabled: Boolean, env: FeatureEnvironment = environment) {
        values = values + (Settings.ENABLED.id() to enabled)
        Looper.worker { registry.apply(values, env) }
    }

    fun admissionAndRollback() {
        for (capability in listOf(HostCapability.MEMBER_TITLE, HostCapability.DIRECTORY)) {
            start()
            val revoked = FeatureEnvironment(profile, environment.capabilities() - capability)
            apply(true, revoked)
            Handler.drain()
            // The controller retains the generation until the queued UI cleanup has completed.
            apply(true, revoked)
            check(registry.states()[Settings.ID] == "UNSUPPORTED") { "${registry.featureStatuses()} / ${adapter.errors}" }
            check(registry.featureStatuses().getValue(Settings.ID).missingRequired() == setOf(capability))
            check(adapter.modifiers.isEmpty() && adapter.observers.isEmpty() && adapter.leases.get() == 0)
            stop()
        }
        for (slot in 1..11) {
            adapter.failAt = slot
            apply(true)
            check(registry.states()[Settings.ID] == "FAILED")
            check(adapter.errors.last().message == "target $slot")
            check(adapter.modifiers.isEmpty() && adapter.observers.isEmpty() && app.callbacks.isEmpty())
            Handler.drain()
            adapter.failAt = 0
            stop()
        }
        start()
        stop()
    }

    fun start() {
        apply(true)
        check(registry.states()[Settings.ID] == "ENABLED") { "installation state ${registry.states()} / ${adapter.errors}" }
        check(adapter.modifiers.keys == setOf(binder, refresh))
        check(adapter.observers.size == 9 && app.callbacks.size == 1 && adapter.leases.get() == 1)
        val descriptors = adapter.observers.keys.map {
            val method = it as java.lang.reflect.Method
            Triple(method.declaringClass.name, method.name, method.returnType)
        }.toSet()
        val backends = setOf("android.database.sqlite.SQLiteDatabase", "com.tencent.wcdb.database.SQLiteDatabase", "com.tencent.wcdb.compat.SQLiteDatabase")
        check(descriptors == backends.flatMap { type -> listOf(Triple(type, "delete", Int::class.javaPrimitiveType),
            Triple(type, "updateWithOnConflict", Int::class.javaPrimitiveType), Triple(type, "insertWithOnConflict", Long::class.javaPrimitiveType)) }.toSet())
    }

    fun stop() {
        apply(false)
        Handler.drain()
        apply(false)
        check(registry.states()[Settings.ID] == "DISABLED")
        check(adapter.modifiers.isEmpty() && adapter.observers.isEmpty() && adapter.leases.get() == 0 && app.callbacks.isEmpty())
        check(adapter.cacheBytes.used() == 0L && adapter.cacheEntries.used() == 0L)
        check(Handler.capture().isEmpty())
    }

    fun view() = TextView().apply { context = activity }

    fun bind(view: TextView, chat: d = first, member: String = ALICE, display: String = "Nick", outgoing: Boolean = false,
             hostFailure: RuntimeException? = null) {
        var calls = 0
        val invocation = Call(b0(), arrayOf(h0(view), chat, e9(if (outgoing) 1 else 0), member)) {
            calls++
            if (hostFailure != null) throw hostFailure
            view.text = display
            view.visibility = if (display.isNotEmpty() && chat.component.e) View.VISIBLE else View.GONE
            Unit
        }
        try {
            check(adapter.modifiers.getValue(binder).invoke(invocation) === Unit)
            check(hostFailure == null)
        } catch (actual: RuntimeException) { check(actual === hostFailure) { "native exception identity changed: $actual" } }
        check(calls == 1)
    }

    fun nativeFlag(context: d, visible: Boolean) {
        var calls = 0
        adapter.modifiers.getValue(refresh).invoke(Call(context.component, emptyArray()) { calls++; context.component.e = visible; Unit })
        check(calls == 1)
    }

    fun notifyWrite(table: String, value: Int) {
        val method = adapter.observers.keys.first { it.name == "updateWithOnConflict" }
        val invocation = Call(null, arrayOf(table, android.content.ContentValues(), "chatroomname=?", arrayOf(ROOM_A), 0)) { error("observer called host") }
        invocation.value = value
        adapter.observers.getValue(method).accept(invocation)
    }

    fun lifecycleAndReuse() {
        apply(true, HostCapabilityManifest.environment(HostProfile.UNKNOWN))
        check(registry.states()[Settings.ID] == "UNSUPPORTED" && adapter.modifiers.isEmpty())
        db.owners[ROOM_A] = ALICE
        val view = view()
        repeat(20) {
            start()
            bind(view)
            settle { view.text.toString() == "$OWNER Nick" }
            bind(view, hostFailure = IllegalStateException("native"))
            check(view.text.toString() == "Nick")
            bind(view)
            settle { view.text.toString() == "$OWNER Nick" }
            stop()
            check(view.text.toString() == "Nick" && view.visibility == View.VISIBLE)
        }
        start()
        bind(view)
        settle { view.text.toString() == "$OWNER Nick" }
        nativeFlag(first, false)
        check(view.visibility == View.GONE && view.text.toString() == "Nick")
        settle()
        nativeFlag(first, true)
        settle { view.visibility == View.VISIBLE && view.text.toString() == "$OWNER Nick" }
        val liveBinder = adapter.modifiers.getValue(binder)
        val liveRefresh = adapter.modifiers.getValue(refresh)
        val liveLifecycle = app.callbacks.single()
        val liveInstalls = adapter.installs
        values = values + (Settings.OWNER_TITLE.id() to "Leader")
        apply(true)
        Looper.worker { MemberTitleServices.configure(values) }
        settle { view.text.toString() == "Leader Nick" }
        check(registry.states()[Settings.ID] == "ENABLED" && adapter.installs == liveInstalls
                && adapter.modifiers.getValue(binder) === liveBinder && adapter.modifiers.getValue(refresh) === liveRefresh
                && app.callbacks.single() === liveLifecycle) { "appearance change restarted the feature" }
        values = values + (Settings.OWNER_TITLE.id() to Settings.OWNER_TITLE.defaultValue())
        apply(true)
        Looper.worker { MemberTitleServices.configure(values) }
        settle { view.text.toString() == "$OWNER Nick" }
        bind(view, member = adapter.directory.user)
        check(view.text.toString() == "Nick")
        bind(view, outgoing = true)
        check(view.text.toString() == "Nick")
        bind(view, d("wxid_private", q2()))
        check(view.text.toString() == "Nick")
        bind(view, second, BOB, display = "")
        settle { view.text.toString() == "$MEMBER Fixture Name" }
        check(view.visibility == View.VISIBLE)
        val decorated = view.text as Spanned
        val clicks = decorated.getSpans(0, decorated.length, ClickableSpan::class.java)
        clicks.single().onClick(view)
        val editor = checkNotNull(MemberTitleEditor.latest)
        // A new native row epoch retires the click target, not an open editor's member identity.
        bind(view, second, BOB, display = "")
        settle { view.text.toString() == "$MEMBER Fixture Name" }
        check(MemberTitleEditor.latest === editor)
        var saved = false
        editor.persist("Custom") { ok, _ -> saved = ok }
        settle { saved && view.text.toString() == "Custom Fixture Name" }
        check(configs.get() == 1)
        bind(view, first)
        settle { view.text.toString() == "$OWNER Nick" }
        clicks.single().onClick(view)
        check(MemberTitleEditor.latest === editor)
        app.callbacks.single().onActivityDestroyed(activity)
        check(MemberTitleEditor.latest == null && view.text.toString() == "Nick")
        bind(view, first)
        settle { view.text.toString() == "$OWNER Nick" }
        nativeFlag(first, false)
        check(view.visibility == View.GONE)
        stop()
        check(view.visibility == View.GONE && view.text.toString() == "Nick") { "unload overrode native nickname toggle" }
        check(adapter.errors.isEmpty()) { "unexpected lifecycle errors ${adapter.errors}" }
    }

    fun pendingAndInvalidation() {
        start()
        db.owners[ROOM_A] = ALICE
        // A valid nested protobuf administrator record, represented as TEXT by the fixture cursor.
        db.blob = "hex-> 0a 0d 0a 08 77 78 69 64 5f 62 6f 62 18 80 10"
        val a = view(); val b = view()
        val blocked = QueryBlock(ROOM_A)
        db.blocking = blocked
        bind(a)
        check(blocked.entered.await(3, TimeUnit.SECONDS))
        bind(b, second, BOB, "Bob")
        blocked.release.countDown()
        // No main delivery is permitted to repair a dropped pending-room handoff.
        await { db.readRooms.contains(ROOM_B) }
        settle { a.text.toString() == "$OWNER Nick" && b.text.toString() == "$ADMIN Bob" }
        val before = db.readRooms.size
        notifyWrite("message", 1)
        notifyWrite("chatroom", 0)
        settle()
        check(db.readRooms.size == before)
        db.owners[ROOM_A] = BOB
        repeat(20) { notifyWrite("chatroom", 1) }
        settle { a.text.toString() == "$MEMBER Nick" }
        check(db.readRooms.size - before in 2..4) { "event burst caused repeated SQL: ${db.readRooms.size - before}" }
        db.owners[ROOM_A] = ALICE
        notifyWrite("chatroom", 1)
        await { Handler.capture().isNotEmpty() }
        val queued = Handler.capture()
        val captured = adapter.modifiers.getValue(binder)
        stop()
        queued.forEach { it.run() }
        var native = 0
        captured.invoke(Call(null, arrayOf(h0(a), first, e9(), ALICE)) { native++ })
        check(native == 1 && a.text.toString() == "Nick")
        check(adapter.errors.isEmpty()) { "unexpected data errors ${adapter.errors}" }
    }

    fun rollbackAndAccountSwitch() {
        adapter.refuseAfter = 5
        apply(true)
        check(registry.states()[Settings.ID] == "FAILED")
        check(adapter.modifiers.isEmpty() && adapter.observers.isEmpty() && app.callbacks.isEmpty())
        Handler.drain()
        adapter.refuseAfter = 0
        start()
        db.owners[ROOM_A] = ALICE
        val view = view()
        bind(view)
        settle { view.text.toString() == "$OWNER Nick" }
        adapter.directory.user = "wxid_other_self"
        adapter.directory.database = Database().apply { owners[ROOM_A] = BOB }
        nativeFlag(first, true)
        await { adapter.recoveries.get() == 1 }
        await { adapter.task?.size() == 0 }
        Handler.drain()
        check(view.text.toString() == "Nick")
        start()
        bind(view)
        settle()
        check(view.text.toString() == "$MEMBER Nick") {
            "account replacement rendering: ${view.text}, reads=${db.readRooms}, errors=${adapter.errors}, state=${registry.states()}"
        }
        stop()
        check(adapter.errors.size == 1 && adapter.errors.single().message == "fixture registration failure")
    }

    fun prefetchedViewCompletes() {
        start()
        db.owners[ROOM_A] = ALICE
        val cached = view().apply { isAttachedToWindow = false }
        bind(cached)
        settle()
        check(!cached.isAttachedToWindow)
        cached.isAttachedToWindow = true
        check(cached.text.toString() == "$OWNER Nick") { "prefetched nickname lost its title before attachment" }
        check(db.readRooms.count { it == ROOM_A } == 1)
        check(adapter.errors.isEmpty())
    }

    fun settle(predicate: () -> Boolean = { true }) = await {
        Handler.drain()
        predicate() && adapter.task?.size().let { it == null || it == 0 } && Handler.capture().isEmpty()
    }

    override fun close() {
        try { stop() } finally { registry.close(); adapter.tasks.close() }
    }
}

private class Adapter : FeatureResources {
    val modifiers = LinkedHashMap<Executable, FeatureInterceptor>()
    val observers = LinkedHashMap<Executable, Consumer<FeatureInvocation>>()
    val errors = CopyOnWriteArrayList<Throwable>()
    val directory = HostDirectory()
    val leases = AtomicInteger()
    val recoveries = AtomicInteger()
    val tasks = SharedTasks(2, mapOf(Settings.ID to definition.budget().taskSlots().toLong()))
    val cacheBytes = ResourceBudget(mapOf(Settings.ID to definition.budget().cacheBytes()))
    val cacheEntries = ResourceBudget(mapOf(Settings.ID to definition.budget().cacheEntries().toLong()))
    var task: TaskOwner? = null
    var installs = 0
        private set
    var refuseAfter = 0
    var failAt = 0
    private fun checkRegistration() {
        if (failAt == modifiers.size + observers.size + 1) error("target $failAt")
    }
    override fun requestReinstallation(feature: String) { recoveries.incrementAndGet() }
    override fun tasks(feature: String, failures: Consumer<Throwable>): TaskOwner =
        tasks.open(feature, definition.budget().taskSlots(), failures).also { task = it }
    override fun <K, V> cache(feature: String): BudgetCache<K, V> =
        BudgetCache(cacheBytes, cacheEntries, feature, definition.budget().cacheEntries())
    override fun own(feature: String, handle: AutoCloseable) = handle
    override fun observe(method: Executable, feature: String, callback: Consumer<Executable>): AutoCloseable = error("unreviewed observe")
    override fun modify(method: Executable, feature: String, callback: FeatureInterceptor): AutoCloseable {
        checkRegistration()
        check(feature == Settings.ID && modifiers.size < definition.budget().modifyingTargets())
        check(modifiers.put(method, callback) == null)
        installs++
        return AutoCloseable { check(modifiers.remove(method) === callback) }
    }
    override fun after(method: Executable, feature: String, callback: Consumer<FeatureInvocation>): AutoCloseable {
        checkRegistration()
        if (refuseAfter == observers.size + 1) error("fixture registration failure")
        check(feature == Settings.ID && observers.size < definition.budget().afterTargets())
        check(observers.put(method, callback) == null)
        return AutoCloseable { check(observers.remove(method) === callback) }
    }
    override fun <T : AutoCloseable> capability(key: CapabilityKey<T>, feature: String): CapabilityLease<T> {
        check(key == HostDomains.DIRECTORY && leases.incrementAndGet() == 1)
        return object : CapabilityLease<T> {
            override fun get(): T = key.type().cast(directory)
            override fun close() { check(leases.decrementAndGet() == 0) }
        }
    }
}

private class Call(private val owner: Any?, private val args: Array<Any?>, private val native: () -> Any?) : FeatureInvocation {
    var value: Any? = null
    override fun receiver() = owner
    override fun argument(index: Int): Any? = args[index]
    override fun argumentCount() = args.size
    override fun argument(index: Int, value: Any?) { args[index] = value }
    override fun result(): Any? = value
    override fun proceed(): Any? = native()
    override fun proceedWith(receiver: Any?, arguments: Array<Any?>): Any? = error("unreviewed proceedWith")
}

private fun await(predicate: () -> Boolean) {
    val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!predicate()) {
        check(System.nanoTime() < end) { "timed out waiting for fixture state" }
        Thread.sleep(2)
    }
}
