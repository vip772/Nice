package com.nice.mm.contacts

import android.os.Bundle
import android.os.ResultReceiver
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.config.ContactDirectoryProtocol as Limits
import com.nice.mm.runtime.host.HostContactPage
import gp0.j1
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private val loader = ContactDirectoryTransportChecks::class.java.classLoader

private fun <T> await(start: ((T) -> Unit) -> Unit): T {
    val result = CompletableFuture<T>()
    start { result.complete(it) }
    return result.get(5, TimeUnit.SECONDS)
}

private fun transport(host: HostContactPage) = ReceiverContactDirectoryTransport(object : ResultReceiver(null) {
    override fun onReceiveResult(code: Int, data: Bundle?) {
        check(code == Limits.REQUEST)
        host.request(data)
    }
})

private fun request(reply: ResultReceiver, version: Int = Limits.VERSION, identity: Boolean = false) = Bundle().apply {
    putInt("version", version)
    putString("account", "alice")
    putBoolean("identityOnly", identity)
    putParcelable("reply", reply)
}

private fun checkPaging() {
    val db = j1.DB()
    j1.storage.f = db
    val host = HostContactPage(loader, HostProfile.V8078_3180)
    try {
        val client = transport(host)
        check(await<DirectoryIdentity>(client::identity) == DirectoryIdentity(Limits.OK, "alice"))
        val complete = CompletableFuture<List<PaymentContact>>()
        val rows = ArrayList<PaymentContact>()
        fun next(after: String) {
            client.page("alice", after) { page ->
                try {
                    check(page.code == Limits.OK && page.account == "alice")
                    check(page.contacts.size <= Limits.MAX_PAGE_ITEMS)
                    check(4096 + page.contacts.sumOf { Limits.parcelRowBytes(it.id, it.name, it.avatar) } <= Limits.MAX_PAGE_BYTES)
                    check(page.next == (page.contacts.lastOrNull()?.id ?: after))
                    rows.addAll(page.contacts)
                    if (page.more) next(page.next) else complete.complete(rows.toList())
                } catch (failure: Throwable) {
                    complete.completeExceptionally(failure)
                }
            }
        }
        next("")
        val result = complete.get(8, TimeUnit.SECONDS)
        check(result.size == 300 && result.map { it.id }.distinct().size == 300 && db.queries == 3)
        check(db.opened == db.closed)
        db.avatarChars = 4096
        db.nameChars = 257
        val large = await<DirectoryPage> { client.page("alice", "", it) }
        check(large.code == Limits.OK && large.more && large.contacts.size in 1 until 128)
        check(large.contacts.all { it.name.length == 256 && it.avatar.length == 4096 })
        check(4096 + large.contacts.sumOf { Limits.parcelRowBytes(it.id, it.name, it.avatar) } <= Limits.MAX_PAGE_BYTES)
        db.count = 0
        val empty = await<DirectoryPage> { client.page("alice", "", it) }
        check(empty.code == Limits.OK && empty.contacts.isEmpty() && !empty.more)
        val mismatch = await<DirectoryPage> { client.page("bob", "", it) }
        check(mismatch.code == Limits.ACCOUNT_CHANGED)
        db.failPage = true
        check(await<DirectoryPage> { client.page("alice", "", it) }.code == Limits.FAILED)
        db.failPage = false
        db.nullPage = true
        check(await<DirectoryPage> { client.page("alice", "", it) }.code == Limits.FAILED)
        check(db.opened == db.closed)
    } finally { host.close(); host.close() }
    println("PASS transport: production UI codec + host page/directory, immediate reentrant next-page handoff, 300 rows/3 pages, byte/name budgets, empty/error distinction, account mismatch, null cursor, cursor closure")
}

private fun check8080Directory() {
    // Both reflection shapes are visible. A missing 8080 storage must not fall back to 8078.
    val legacy = j1.DB()
    j1.storage.f = legacy
    zp0.j1.storage = null
    val wrapper = ai5.b0()
    val db = wrapper.delegate.apply { account = "modern"; count = 1 }
    HostContactPage(loader, HostProfile.V8080_3220).use { host ->
        val client = transport(host)
        check(await<DirectoryIdentity>(client::identity).code == Limits.FAILED)
        zp0.j1.storage = zp0.b0().apply { f = wrapper }
        check(await<DirectoryIdentity>(client::identity) == DirectoryIdentity(Limits.OK, "modern"))
        val page = await<DirectoryPage> { client.page("modern", "", it) }
        check(page.code == Limits.OK && page.account == "modern" && !page.more && page.next == "id00000")
        check(page.contacts.single() == PaymentContact("id00000", "好友0", "https://example.invalid/0"))
        check(db.queries == 1 && db.opened == db.closed && legacy.opened == 0)
    }
    zp0.j1.storage = null
    println("PASS 8080 settings directory: unavailable storage fails without 8078 fallback; identity and ordinary page use 8080 only")
}

private fun checkRacesAndCapacity() {
    for (databaseChange in listOf(false, true)) {
        val db = j1.DB()
        j1.storage.f = db
        db.switchDuringPage = !databaseChange
        db.switchDatabaseDuringPage = databaseChange
        val host = HostContactPage(loader, HostProfile.V8078_3180)
        try {
            check(await<DirectoryPage> { transport(host).page("alice", "", it) }.code == Limits.ACCOUNT_CHANGED)
            check(db.opened == db.closed)
        } finally { host.close() }
    }
    val db = j1.DB()
    j1.storage.f = db
    db.entered = CountDownLatch(1)
    db.release = CountDownLatch(1)
    val host = HostContactPage(loader, HostProfile.V8078_3180)
    val client = transport(host)
    val first = CompletableFuture<DirectoryPage>()
    val queued = CompletableFuture<DirectoryPage>()
    try {
        client.page("alice", "") { first.complete(it) }
        check(db.entered.await(5, TimeUnit.SECONDS))
        client.page("alice", "") { queued.complete(it) }
        check(await<DirectoryPage> { client.page("alice", "", it) }.code == Limits.FAILED)
        db.release.countDown()
        check(first.get(5, TimeUnit.SECONDS).code == Limits.OK)
        check(queued.get(5, TimeUnit.SECONDS).code == Limits.OK)
        check(db.opened == db.closed)
    } finally { db.release.countDown(); host.close() }
    val malformed = HostContactPage(loader, HostProfile.V8078_3180)
    try {
        val code = await<Int> { callback ->
            malformed.request(request(object : ResultReceiver(null) {
                override fun onReceiveResult(result: Int, data: Bundle?) { callback(result) }
            }, version = 99))
        }
        check(code == Limits.FAILED)
    } finally { malformed.close() }
    println("PASS host boundaries: account/database identity change during query, one running + one queued, third request rejected without blocking, incompatible version rejected, idempotent close")
}

private fun checkDecode() {
    fun receive(bundle: Bundle) = await<DirectoryPage> { callback ->
        val client = ReceiverContactDirectoryTransport(object : ResultReceiver(null) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                data!!.getParcelable<ResultReceiver>("reply").send(Limits.OK, bundle)
            }
        })
        client.page("alice", "", callback)
    }
    fun bundle() = Bundle().apply {
        putInt("version", Limits.VERSION)
        putString("account", "alice")
        putStringArrayList("ids", arrayListOf("id"))
        putStringArrayList("names", arrayListOf("name"))
        putStringArrayList("avatars", arrayListOf(""))
        putString("next", "id")
    }
    check(receive(bundle()).contacts.single().id == "id")
    check(receive(bundle().apply { putInt("version", 99) }).code == Limits.FAILED)
    check(receive(bundle().apply { putStringArrayList("names", arrayListOf()) }).code == Limits.FAILED)
    check(receive(bundle().apply { putStringArrayList("ids", ArrayList((0..128).map { "$it" })) }).code == Limits.FAILED)
    println("PASS decode: production ResultReceiver rejects incompatible version, unequal arrays and over-limit page")
}

private object ContactDirectoryTransportChecks

fun main() {
    checkPaging()
    check8080Directory()
    checkRacesAndCapacity()
    checkDecode()
    println("JVM local Android receiver/database doubles; real Binder, Parcel serialization, host schema and device latency remain separate acceptance boundaries")
}
