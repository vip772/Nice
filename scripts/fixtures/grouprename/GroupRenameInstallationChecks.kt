package com.nice.mm.runtime.host.grouprename

import android.app.Application
import android.content.ContentValues
import android.os.Handler
import com.nice.mm.core.feature.*
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.host.CapabilityKey
import com.nice.mm.core.host.CapabilityLease
import com.nice.mm.core.lifecycle.*
import com.nice.mm.runtime.host.HostDirectory
import java.lang.reflect.Executable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

/** Real FeatureRegistry -> real installer -> captured successful DB callback -> real lane/monitor. */
private class Installation : FeatureResources, AutoCloseable {
    private val definition = FeatureDefinitions.all().first { it.id() == S.ID }
    private val schema = FeatureDefinitions.schema(listOf(definition))
    val values = schema.defaults().toMutableMap()
    val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
    val directory = HostDirectory()
    val handles = ResourceBudget(mapOf(S.ID to 9L))
    private val owners = ResourceBudget(mapOf(S.ID to 2L))
    val bytes = ResourceBudget(mapOf(S.ID to S.STATE_BYTES.toLong()))
    val callbacks = LinkedHashMap<Executable, Consumer<FeatureInvocation>>()
    private var service: AutoCloseable? = null
    @Volatile var recoveries = 0
    var leases = 0
    var installs = 0
    val registry = FeatureRegistry(schema, this, "com.tencent.mm", errors::add)
    init {
        directory.wrapper.b.a = com.tencent.wcdb.database.SQLiteDatabase()
        directory.wrapper.columns = arrayOf("a", "", blob('A'))
        registry.register(definition) { context ->
            installs++
            GroupRenameMonitorServices.install(context, Application())
        }
        values[S.LISTEN_GROUPS.id()] = "r@chatroom"
    }
    override fun tasks(id: String, errors: Consumer<Throwable>): TaskOwner = error("private lane required")
    override fun <K,V> cache(id: String) = BudgetCache<K,V>(bytes, id, 1)
    override fun own(id: String, handle: AutoCloseable): AutoCloseable {
        val permit = owners.reserve(id, 1)
        val generic = handles.reserve(id, 1)
        if (service == null) service = handle
        return object : DeferredCleanup {
            private var complete = false
            override fun close() {
                if (complete) return
                handle.close()
                if (handle is DeferredCleanup && !handle.cleanupComplete()) return
                permit.close(); generic.close(); complete = true
            }
            override fun cleanupComplete() = complete
        }
    }
    override fun <T:AutoCloseable> capability(key: CapabilityKey<T>, id: String): CapabilityLease<T> {
        leases++
        return object : CapabilityLease<T> {
            private var closed = false
            override fun get(): T { check(!closed); return key.type().cast(directory) }
            override fun close() { if (!closed) { leases--; closed = true } }
        }
    }
    override fun observe(method: Executable, id: String, action: Consumer<Executable>): AutoCloseable = error("no observe")
    override fun after(method: Executable, id: String, action: Consumer<FeatureInvocation>): AutoCloseable {
        val permit = handles.reserve(id, 1)
        check(callbacks.put(method, action) == null)
        return AutoCloseable { callbacks.remove(method); permit.close() }
    }
    override fun requestReinstallation(id: String) { recoveries++ }
    fun apply(notice: Boolean, send: Boolean) {
        values[S.NOTICE_ENABLE.id()] = notice; values[S.SEND_ENABLE.id()] = send
        registry.apply(values, 3180L)
    }
    fun barrier() {
        val field = GroupRenameMonitorServices::class.java.getDeclaredField("lane").apply { isAccessible = true }
        val lane = field.get(requireNotNull(service)) as GroupRenameResources
        val done = CountDownLatch(1)
        check(lane.execute { done.countDown() })
        check(done.await(5, TimeUnit.SECONDS))
    }
    fun write(name: Char, result: Int = 1, receiver: Any = directory.wrapper.b.a) {
        val method = callbacks.keys.first { it.name == "updateWithOnConflict" && it.declaringClass == receiver.javaClass }
        val args = arrayOf<Any?>("chatroom", ContentValues().apply { put("roomdata", blob(name)) }, "chatroomname=?", arrayOf("r@chatroom"), 0)
        callbacks.getValue(method).accept(object : FeatureInvocation {
            override fun receiver() = receiver
            override fun argument(index: Int) = args[index]
            override fun argumentCount() = args.size
            override fun result(): Any = result
            override fun argument(index: Int, value: Any?) = error("read-only")
            override fun proceed(): Any = error("read-only")
            override fun proceedWith(receiver: Any?, args: Array<out Any?>?): Any = error("read-only")
        })
    }
    override fun close() {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        do { registry.close(); if (handles.used() == 0L && bytes.used() == 0L && leases == 0) break
            check(System.nanoTime() < deadline) { "installer cleanup debt did not settle" }; Thread.yield()
        } while (true)
        check(callbacks.isEmpty() && owners.used() == 0L)
    }
}
private fun blob(name: Char) = byteArrayOf(10,6,10,1,97,18,1,name.code.toByte())
internal fun installationChecks() {
    for (notice in listOf(false,true)) for (send in listOf(false,true)) {
        Installation().use { host ->
            InstallBoundary.events.clear()
            host.apply(notice, send)
            if (!notice && !send) check(host.installs == 0 && host.callbacks.isEmpty())
            else {
                host.barrier()
                check(host.callbacks.size == 6 && host.leases == 1 && host.bytes.used() == S.STATE_BYTES.toLong())
                host.write('B', 0); host.barrier(); check(InstallBoundary.events.isEmpty())
                host.write('B'); host.barrier(); Handler.fire(); host.barrier()
                check(InstallBoundary.events.toList() == (if (notice) listOf("notice") else emptyList()) + (if (send) listOf("text") else emptyList()))
                host.apply(false, false); host.close()
                check(InstallBoundary.events.size == (if (notice) 1 else 0) + (if (send) 1 else 0))
            }
        }
    }
    for (order in listOf("text_first", "card_first")) Installation().use { host ->
        InstallBoundary.events.clear()
        host.values[S.PROMPT_TYPE.id()] = "both"; host.values[S.BOTH_ORDER.id()] = order
        host.apply(false, true); host.barrier(); host.write('B'); host.barrier()
        Handler.fire(); host.barrier()
        check(InstallBoundary.events.single() == if (order == "text_first") "text" else "card")
        Handler.fire(); host.barrier()
        check(InstallBoundary.events.toList() == if (order == "text_first") listOf("text","card") else listOf("card","text"))
    }
    Installation().use { host ->
        host.apply(true, false); host.barrier()
        host.directory.currentAccount = "account-2"
        host.write('B')
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (host.recoveries != 1) { check(System.nanoTime() < deadline); Thread.yield() }
    }
    Installation().use { host ->
        InstallBoundary.failSender = true
        try { host.apply(false, true); check(host.errors.isNotEmpty()) }
        finally { InstallBoundary.failSender = false }
    }
    repeat(20) { Installation().use { host -> host.apply(true, true); host.barrier(); host.apply(false, false) } }
    println("PASS real installer four switches, successful-write gate, ordered two-stage dispatch, account recovery, rollback and 20 reopen rounds; native sends are explicit doubles")
}
