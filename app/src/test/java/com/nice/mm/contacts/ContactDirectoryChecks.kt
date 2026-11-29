package com.nice.mm.contacts

import com.nice.mm.runtime.config.ContactDirectoryProtocol as Limits
import java.io.File
import java.nio.file.Files
import java.util.ArrayDeque
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

private class ManualWorker : AbstractExecutorService() {
    val tasks = ArrayDeque<Runnable>()
    var stopped = false
    var reject = false
    override fun execute(command: Runnable) {
        if (stopped || reject || tasks.size >= 2) throw RejectedExecutionException()
        tasks.add(command)
    }
    fun drain() { while (tasks.isNotEmpty()) tasks.remove().run() }
    override fun shutdown() { stopped = true }
    override fun shutdownNow(): MutableList<Runnable> { stopped = true; return tasks.toMutableList().also { tasks.clear() } }
    override fun isShutdown() = stopped
    override fun isTerminated() = stopped && tasks.isEmpty()
    override fun awaitTermination(timeout: Long, unit: TimeUnit) = isTerminated
}

private class ManualDispatch : ContactDirectoryDispatch {
    val tasks = ArrayDeque<() -> Unit>()
    var timeout: (() -> Unit)? = null
    override fun post(action: () -> Unit) { tasks.add(action) }
    override fun armTimeout(action: () -> Unit) { timeout = action }
    override fun cancelTimeout() { timeout = null }
    fun drain() { while (tasks.isNotEmpty()) tasks.remove().invoke() }
    fun expire() { timeout?.invoke() }
}

private class Host : ContactDirectoryTransport {
    val identities = ArrayDeque<(DirectoryIdentity) -> Unit>()
    data class Request(val account: String, val after: String, val callback: (DirectoryPage) -> Unit)
    val requests = ArrayDeque<Request>()
    var identityCount = 0
    override fun identity(callback: (DirectoryIdentity) -> Unit) { identityCount++; identities.add(callback) }
    override fun page(account: String, after: String, callback: (DirectoryPage) -> Unit) {
        requests.add(Request(account, after, callback))
    }
    fun identify(account: String = "alice", code: Int = Limits.OK) { identities.remove()(DirectoryIdentity(code, account)) }
    fun page(rows: List<PaymentContact>, more: Boolean = false, code: Int = Limits.OK, account: String? = null) {
        val request = requests.remove()
        request.callback(DirectoryPage(code, account ?: request.account, rows, more,
            rows.lastOrNull()?.id ?: request.after))
    }
}

private class Rig(val cache: ContactSnapshotCache) {
    val worker = ManualWorker()
    val main = ManualDispatch()
    val host = Host()
    var now = 1_800_000_000_000L
    val states = ArrayList<ContactDirectoryState>()
    val directory = ContactDirectory(cache, worker, main, { states.add(it) }, { now })
    fun pump() {
        repeat(20) {
            main.drain()
            worker.drain()
            if (main.tasks.isEmpty() && worker.tasks.isEmpty()) return
        }
        error("unexpected scheduling loop")
    }
    fun attach(account: String = "alice") { directory.attach(host); host.identify(account); pump() }
    fun load(force: Boolean = false, account: String = "alice") {
        directory.load(force)
        if (host.identities.isNotEmpty()) host.identify(account)
        pump()
    }
}

private fun contact(id: String) = PaymentContact(id, "名称:$id", "https://example.invalid/$id")
private fun snapshot(account: String, rows: List<PaymentContact>) = ContactSnapshot(account, 1_800_000_000_000L, rows)

private fun checkCache(root: File) {
    val store = ContactSnapshotStore(root)
    val alice = snapshot("alice", listOf(contact("好友"), contact("群@chatroom")))
    check(store.write(alice) { true })
    check(ContactSnapshotStore(root).read("alice") == alice)
    check(store.read("bob") == null)
    check(store.write(snapshot("../../bob", listOf(contact("bob")))) { true })
    check(root.listFiles()!!.all { it.name.matches(Regex("[0-9a-f]{64}\\.bin")) })
    check(store.read("../../bob")?.account == "../../bob")
    val original = store.read("alice")!!
    var checks = 0
    check(!store.write(snapshot("alice", (1..100).map { contact("new$it") })) { ++checks < 5 })
    check(store.read("alice") == original && root.listFiles()!!.none { it.name.endsWith(".pending") })
    check(!store.write(snapshot("alice", listOf(contact("same"), contact("same")))) { true })
    check(!store.write(snapshot("alice", listOf(PaymentContact("x".repeat(513), "bad")))) { true })
    check(!store.write(snapshot("alice", (1..600).map { PaymentContact("$it", "", "x".repeat(4096)) })) { true })
    check(store.read("alice") == original)
    // Locate the file by its account hash, independent of serialization layout.
    val hash = java.security.MessageDigest.getInstance("SHA-256").digest("alice".toByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    val actual = File(root, "$hash.bin")
    val bytes = actual.readBytes()
    bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 1).toByte()
    actual.writeBytes(bytes)
    check(store.read("alice") == null)
    check(store.write(alice) { true })
    actual.writeBytes(actual.readBytes().copyOf(15))
    check(store.read("alice") == null)
    check(store.write(alice) { true })
    actual.appendBytes(byteArrayOf(1))
    check(store.read("alice") == null)
    repeat(5) { check(store.write(snapshot("account$it", listOf(contact("x")))) { true }) }
    check(root.listFiles()!!.count { it.extension == "bin" } == 3)
    check(store.read("account4") != null)
    // Large but valid account stays inside the total display-data budget and survives restart.
    val large = snapshot("large", (1..20_000).map { PaymentContact("id$it", "name$it") })
    check(store.write(large) { true } && ContactSnapshotStore(root).read("large") == large)
    println("PASS cache: restart/account isolation, path hashing, cancelled/invalid write retains complete snapshot, checksum/truncation/trailing data, 3-account eviction, 20000 records")
}

private fun checkDirectory(root: File) {
    val cache = ContactSnapshotStore(root)
    val old = listOf(contact("old"))
    check(cache.write(snapshot("alice", old)) { true })
    val rig = Rig(cache)
    rig.attach()
    check(rig.directory.state.contacts == old && rig.host.requests.isEmpty())
    rig.directory.load()
    check(!rig.directory.state.verified && rig.directory.state.loading && rig.directory.state.contacts == old)
    rig.host.identify()
    rig.pump()
    check(rig.directory.state.contacts == old && rig.directory.state.loading)
    check(rig.host.requests.size == 1)
    rig.host.page(listOf(contact("fresh1")), more = true)
    rig.pump()
    check(rig.directory.state.contacts == old)
    rig.host.page(emptyList(), code = Limits.FAILED)
    rig.pump()
    check(rig.directory.state.contacts == old && rig.directory.state.error.isNotBlank())
    check(cache.read("alice")!!.contacts == old)
    rig.load(true)
    rig.host.page(listOf(contact("fresh1")), more = true)
    rig.pump()
    rig.host.page(listOf(contact("fresh2")))
    rig.pump()
    val fresh = listOf(contact("fresh1"), contact("fresh2"))
    check(rig.directory.state.contacts == fresh && !rig.directory.state.loading)
    check(ContactSnapshotStore(root).read("alice")!!.contacts == fresh)
    rig.directory.cancel()
    rig.load()
    check(rig.directory.state.contacts == fresh && rig.host.requests.isEmpty())
    // App process recreation loads disk before a picker request, without re-fetching pages.
    rig.directory.close()
    val restarted = Rig(ContactSnapshotStore(root))
    restarted.attach()
    check(restarted.directory.state.contacts == fresh && restarted.host.requests.isEmpty())
    restarted.load()
    check(restarted.host.requests.size == 1)
    val late = restarted.host.requests.remove().callback
    restarted.directory.detach()
    late(DirectoryPage(Limits.OK, "alice", listOf(contact("late")), false, "late"))
    restarted.pump()
    check(restarted.directory.state.contacts.isEmpty() && cache.read("alice")!!.contacts == fresh)
    // Unknown-account failure retains last display but forbids saving. Confirmed switch clears it.
    restarted.attach()
    restarted.directory.load()
    restarted.host.identify(code = Limits.FAILED)
    restarted.pump()
    check(restarted.directory.state.contacts == fresh && !restarted.directory.state.verified)
    restarted.load(true, "bob")
    check(restarted.directory.state.contacts.isEmpty() && restarted.directory.state.account == "bob")
    restarted.host.page(emptyList(), code = Limits.ACCOUNT_CHANGED)
    restarted.pump()
    check(restarted.directory.state.account.isEmpty() && !restarted.directory.state.verified)
    restarted.directory.close()
    // First-ever sync publishes the first page; partial, duplicate and failed pages never persist.
    val first = Rig(cache)
    first.attach("new-account")
    first.load(account = "new-account")
    val firstRows = (1..128).map { contact("a$it") }
    first.host.page(firstRows, more = true)
    first.pump()
    check(first.directory.state.contacts == firstRows && first.directory.state.loading)
    check(cache.read("new-account") == null)
    first.host.page(listOf(firstRows.first()))
    first.pump()
    check(first.directory.state.error.isNotBlank() && cache.read("new-account") == null)
    first.load(true, "new-account")
    val timeoutLate = first.host.requests.remove().callback
    first.main.expire()
    timeoutLate(DirectoryPage(Limits.OK, "new-account", listOf(contact("too-late")), false, "too-late"))
    first.pump()
    check(!first.directory.state.loading && cache.read("new-account") == null)
    // Legitimately empty completed list is a valid cache; errors remain distinguishable.
    first.load(true, "new-account")
    first.host.page(emptyList())
    first.pump()
    check(first.directory.state.contacts.isEmpty() && first.directory.state.error.isEmpty())
    check(cache.read("new-account")!!.contacts.isEmpty())
    first.directory.close()
    println("PASS directory: early disk warmup, immediate old rows, background all-or-nothing refresh, real restart cache, identity failure/switch, stale/timeout callbacks, first-page visibility, duplicate/error rejection, complete empty list")
}

private fun checkLifecycle(root: File) {
    val cache = ContactSnapshotStore(root)
    repeat(20) {
        val rig = Rig(cache)
        rig.attach()
        rig.load(true)
        repeat(30) { rig.directory.load() }
        check(rig.host.requests.size == 1)
        val late = rig.host.requests.remove().callback
        rig.directory.cancel()
        late(DirectoryPage(Limits.OK, "alice", listOf(contact("cancelled")), false, "cancelled"))
        rig.pump()
        check(!rig.directory.state.loading)
        rig.directory.close()
        rig.directory.close()
        check(rig.worker.isShutdown && rig.main.timeout == null)
    }
    val rejected = Rig(cache)
    rejected.worker.reject = true
    rejected.directory.attach(rejected.host)
    rejected.host.identify()
    rejected.pump()
    check(!rejected.directory.state.loading && rejected.directory.state.error.isNotEmpty())
    rejected.directory.close()
    // Disk failure must not discard a successfully completed live directory.
    val failedCache = object : ContactSnapshotCache {
        override fun read(account: String): ContactSnapshot? = null
        override fun write(snapshot: ContactSnapshot, active: () -> Boolean) = false
    }
    val disk = Rig(failedCache)
    disk.attach()
    disk.load()
    disk.host.page(listOf(contact("live")))
    disk.pump()
    check(disk.directory.state.contacts.single().id == "live" && disk.directory.state.status.isNotEmpty())
    disk.directory.close()
    val throwingCache = object : ContactSnapshotCache {
        override fun read(account: String): ContactSnapshot? = throw java.io.IOException("unavailable")
        override fun write(snapshot: ContactSnapshot, active: () -> Boolean): Boolean = throw java.io.IOException("unavailable")
    }
    val unavailable = Rig(throwingCache)
    unavailable.attach()
    unavailable.load()
    unavailable.host.page(listOf(contact("live")))
    unavailable.pump()
    check(unavailable.directory.state.contacts.single().id == "live" && unavailable.directory.state.error.isEmpty())
    unavailable.directory.close()
    // Warmup may outlive a picker that closes before identity/cache delivery. It must not leave loading stuck.
    val warming = Rig(cache)
    warming.directory.attach(warming.host)
    warming.directory.load()
    warming.directory.cancel()
    warming.host.identify()
    warming.pump()
    check(!warming.directory.state.loading && warming.host.requests.isEmpty())
    warming.directory.close()
    println("PASS lifecycle: 20 attach/load/cancel/close cycles, coalesced requests, late isolation, bounded worker rejection, disk false/exception keeps live rows, picker exit during warmup")
}

private fun checkSelectionVerification(root: File) {
    val cache = ContactSnapshotStore(root)
    val rig = Rig(cache)
    rig.attach()
    rig.load()
    val rows = listOf(contact("first"))
    var replies = 0
    var accepted = false
    rig.directory.verifySelection { accepted = it; replies++ }
    check(replies == 1 && !accepted && rig.host.identities.isEmpty())
    rig.host.page(rows, more = true)
    rig.pump()
    rig.host.page(emptyList(), code = Limits.FAILED)
    rig.pump()
    check(rig.directory.state.contacts == rows && rig.directory.state.verified && !rig.directory.state.loading)
    rig.directory.verifySelection { accepted = it; replies++ }
    check(replies == 1)
    val response = rig.host.identities.remove()
    response(DirectoryIdentity(Limits.OK, "alice"))
    response(DirectoryIdentity(Limits.OK, "alice"))
    rig.pump()
    check(replies == 2 && accepted && rig.directory.state.error.isNotBlank())
    check(cache.read("alice") == null) // A selected partial page is never persisted as a complete directory.

    // Timeout/page exit cancels authority even when a response has already been queued.
    val cancel = rig.directory.verifySelection { replies++ }
    rig.host.identify(); cancel(); rig.directory.cancel(); rig.pump()
    check(replies == 2)
    val cancelLate = rig.directory.verifySelection { replies++ }
    cancelLate(); rig.host.identify("bob"); rig.pump()
    check(replies == 2 && rig.directory.state.account == "alice")

    // A new refresh retires a save verification; it cannot save rows from an older list.
    rig.directory.verifySelection { accepted = it; replies++ }
    val stale = rig.host.identities.remove()
    rig.load(true)
    stale(DirectoryIdentity(Limits.OK, "alice")); rig.pump()
    check(replies == 3 && !accepted && rig.directory.state.loading)
    rig.host.page(rows); rig.pump()
    check(cache.read("alice")?.contacts == rows)

    // Unknown identity keeps display data but forbids saving; a confirmed switch clears it.
    rig.directory.verifySelection { accepted = it; replies++ }
    rig.host.identify(code = Limits.FAILED); rig.pump()
    check(!accepted && !rig.directory.state.verified && rig.directory.state.contacts == rows)
    rig.directory.verifySelection { accepted = it; replies++ }
    check(!accepted && rig.host.identities.isEmpty())
    rig.load(true)
    rig.host.page(rows); rig.pump()
    rig.directory.verifySelection { accepted = it; replies++ }
    rig.host.identify("bob"); rig.pump()
    check(!accepted && rig.directory.state.account.isEmpty() && rig.directory.state.contacts.isEmpty())
    rig.directory.close()
    rig.directory.verifySelection { accepted = it; replies++ }
    check(!accepted && rig.host.identities.isEmpty())

    val disconnected = Rig(cache)
    disconnected.attach()
    disconnected.directory.verifySelection { accepted = it }
    val detachedReply = disconnected.host.identities.remove()
    disconnected.directory.detach()
    detachedReply(DirectoryIdentity(Limits.OK, "alice")); disconnected.pump()
    check(!accepted && disconnected.directory.state.contacts.isEmpty())
    disconnected.directory.close()
    println("PASS selection verification: partial rows after failure, fresh account check, duplicate/timeout/exit/refresh/detach isolation, unknown vs changed account, no partial disk snapshot")
}

fun main() {
    val root = Files.createTempDirectory("nice-contact-behavior-").toFile()
    try {
        checkCache(File(root, "cache"))
        checkDirectory(File(root, "directory"))
        checkLifecycle(File(root, "lifecycle"))
        checkSelectionVerification(File(root, "selection"))
    } finally {
        root.deleteRecursively()
    }
    println("JVM production controller/cache checks; Android/Binder/host query boundaries are explicit doubles, no device timing or APK acceptance")
}