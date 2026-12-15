package com.nice.mm.contacts

import android.os.Bundle
import android.os.ResultReceiver
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.config.ContactDirectoryProtocol as P
import com.nice.mm.runtime.host.HostContactPage
import java.io.DataOutputStream
import java.io.File
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

private var assertions = 0
private fun expect(value: Boolean, message: String) { check(value) { message }; assertions++ }

private class Dispatch : ContactDirectoryDispatch {
    val actions = LinkedBlockingQueue<() -> Unit>()
    var timeout: (() -> Unit)? = null
    override fun post(action: () -> Unit) { actions.add(action) }
    override fun armTimeout(action: () -> Unit) { timeout = action }
    override fun cancelTimeout() { timeout = null }
    fun until(message: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Timed out: $message" }
            actions.poll(50, TimeUnit.MILLISECONDS)?.invoke()
        }
    }
    fun drain() { while (true) (actions.poll() ?: return).invoke() }
}

private fun transport(host: HostContactPage, mutate: ((Bundle) -> Unit)? = null): ReceiverContactDirectoryTransport {
    val bridge = object : ResultReceiver(null) {
        override fun onReceiveResult(code: Int, data: Bundle?) {
            expect(code == P.REQUEST && data != null, "notification request route")
            val request = requireNotNull(data)
            expect(request.getString("scope") == P.NOTIFICATION_SCOPE && request.getInt("version") == P.NOTIFICATION_VERSION, "notification scope / protocol version")
            if (mutate != null && !request.getBoolean("identityOnly")) {
                val original = request.getParcelable<ResultReceiver>("reply")
                request.putParcelable("reply", object : ResultReceiver(null) {
                    override fun onReceiveResult(replyCode: Int, response: Bundle?) {
                        if (response != null) mutate(response)
                        original.send(replyCode, response)
                    }
                })
            }
            host.request(request)
        }
    }
    return ReceiverContactDirectoryTransport(bridge, P.NOTIFICATION_SCOPE)
}

private fun page(transport: ContactDirectoryTransport, account: String = "alice", after: String = ""): DirectoryPage {
    val ready = CountDownLatch(1)
    var page: DirectoryPage? = null
    transport.page(account, after) { page = it; ready.countDown() }
    check(ready.await(10, TimeUnit.SECONDS)) { "Page reply timed out" }
    return requireNotNull(page)
}

private fun legacySnapshot(directory: File) {
    val hash = MessageDigest.getInstance("SHA-256").digest("legacy".toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
    val digest = MessageDigest.getInstance("SHA-256")
    DigestOutputStream(File(directory, "$hash.bin").outputStream(), digest).use { stream ->
        val output = DataOutputStream(stream)
        output.writeInt(0x4E434431); output.writeInt(P.LEGACY_NOTIFICATION_VERSION)
        output.writeUTF("legacy"); output.writeLong(1000); output.writeInt(1)
        output.writeUTF("legacy-friend"); output.writeUTF("旧备注"); output.writeUTF("")
        output.writeBoolean(false); output.writeInt(1); output.writeUTF("LegacyAlias"); output.flush()
        val checksum = digest.digest(); stream.on(false); output.write(checksum)
    }
}

private fun cacheChecks(directory: File, contacts: List<PaymentContact>) {
    val notification = ContactSnapshotStore(notification = true) { File(directory, "notification") }
    val payment = ContactSnapshotStore(File(directory, "payment"))
    val sample = contacts.filter { it.id in setOf("friend", "gh_public", "no_chatroom_row@chatroom") }
    val snapshot = ContactSnapshot("alice", 1000, sample)
    expect(notification.write(snapshot) { true }, "notification complete snapshot persisted")
    expect(notification.read("alice") == snapshot, "aliases, labels, official marker survive disk restart")
    expect(notification.read("bob") == null, "disk account isolation")
    expect(!payment.write(snapshot) { true }, "payment v1 refuses notification metadata rather than losing it")
    expect(payment.write(ContactSnapshot("alice", 1000, listOf(PaymentContact("friend", "old payment")))) { true }, "payment v1 cache unchanged")
    expect(payment.read("alice")?.contacts?.single()?.labels?.isEmpty() == true, "payment v1 default metadata remains empty")
    expect(!notification.write(snapshot.copy(contacts = sample + sample.first())) { true }, "duplicate snapshot rejected")
    expect(!notification.write(snapshot.copy(contacts = listOf(PaymentContact("bad", "bad", labels = listOf("same", "same"))))) { true }, "duplicate labels rejected")
    expect(!notification.write(snapshot.copy(contacts = listOf(PaymentContact("bad", "bad", searchAliases = listOf("\uD800"))))) { true }, "broken Unicode alias rejected")
    expect(!notification.write(snapshot.copy(contacts = listOf(PaymentContact("bad", "bad", labels = List(P.MAX_LABELS + 1) { "label$it" })))) { true }, "over-capacity labels rejected")
    expect(!notification.write(snapshot.copy(savedAtMillis = 2000)) { false }, "cancelled write rejected")
    expect(notification.read("alice") == snapshot, "invalid / cancelled write preserves previous complete snapshot")
    legacySnapshot(File(directory, "notification"))
    val legacy = notification.read("legacy")
    expect(legacy?.contacts?.single()?.let { it.labels.isEmpty() && it.matchesSearch("legacyalias") && it.name == "旧备注" } == true, "v2 notification cache read without labels, aliases preserved")
    expect(legacy != null && notification.write(legacy) { true } && notification.read("legacy") == legacy, "legacy cache upgrades atomically to current version")
    val current = File(directory, "notification").listFiles()!!.first { it.length() > 0 && it.name.endsWith(".bin") }
    val bytes = current.readBytes(); bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte(); current.writeBytes(bytes)
    val cacheMiss = notification.read("alice") == null || notification.read("legacy") == null
    expect(cacheMiss, "corrupt digest rejected")
}

private fun aliasWhitespaceChecks() {
    var blanks = 0
    for (character in Char.MIN_VALUE..Char.MAX_VALUE) {
        val text = character.toString()
        if (!text.isBlank()) continue
        blanks++
        expect(P.searchAliases(text).isEmpty(), "producer omits every alias the Kotlin receiver considers blank")
        expect(P.searchAliases(text.repeat(P.MAX_ALIAS_CHARS) + "later-name").isEmpty(),
            "bounded alias blankness uses the same receiving-side Unicode rules")
        expect(P.searchAliases("visible$text").single() == "visible$text",
            "meaningful search aliases retain their original spacing")
    }
    println("aliases: $blanks Unicode whitespace code points checked against Kotlin blankness before and after bounding")
}

private fun codecChecks(host: HostContactPage) {
    val mutations = listOf<(Bundle) -> Unit>(
        { it.putInt("version", P.VERSION) },
        { it.putStringArrayList(P.SEARCH_ALIASES, arrayListOf("missing padded slots")) },
        { it.putStringArrayList(P.OFFICIALS, arrayListOf("invalid")) },
        { it.putStringArrayList(P.LABEL_COUNTS, arrayListOf("999999")) },
        { it.putStringArrayList(P.LABELS, arrayListOf("\uD800")) },
        { response -> response.putStringArrayList(P.LABEL_COUNTS, ArrayList(response.getStringArrayList("ids")!!.map { "01" })) },
        { response -> response.putStringArrayList(P.LABELS, ArrayList(response.getStringArrayList(P.LABELS)!! + "unclaimed")) },
    )
    for ((index, mutation) in mutations.withIndex()) expect(page(transport(host, mutation)).let {
        it.code == P.FAILED && it.failureStage == P.STAGE_RESPONSE
    }, "malformed notification metadata $index rejected with a fixed validation stage")
    expect(P.searchAliases("\u0000invalid", "\uD800", "usable") == listOf("usable"),
        "malformed optional search aliases are discarded without changing valid aliases")
    val db = gp0.j1.storage.f
    db.accountOverride = "bob"
    expect(page(transport(host)).code == P.ACCOUNT_CHANGED, "host rejects stale expected account")
    db.accountOverride = null
    db.switchDuringPage = true
    expect(page(transport(host)).code == P.ACCOUNT_CHANGED, "account switching during host query rejects whole reply")
    db.switchDuringPage = false; db.accountOverride = null
    db.switchDatabaseDuringPage = true
    expect(page(transport(host)).code == P.ACCOUNT_CHANGED, "database switching during query rejects whole reply")
    gp0.j1.storage.f = db; db.switchDatabaseDuringPage = false
    db.missingLabels = true
    expect(page(transport(host)).let { it.code == P.OK && it.contacts.all { row -> row.labels.isEmpty() } },
        "missing optional source label table preserves ordinary contacts")
    db.missingLabels = false
    gp0.j1.DB.execute("UPDATE rcontact SET nickname=? WHERE username='friend'", " ".repeat(P.MAX_ALIAS_CHARS) + "later-name")
    try {
        val reply = page(transport(host), after = "frienc")
        expect(reply.code == P.OK && reply.contacts.any { it.id == "friend" },
            "optional alias becoming blank after bounding must not reject an otherwise valid contact page")
    } finally { gp0.j1.DB.execute("UPDATE rcontact SET nickname='原昵称' WHERE username='friend'") }
    for (space in listOf("\u00A0", "\u2007", "\u202F")) {
        for (nickname in listOf(space, space.repeat(P.MAX_ALIAS_CHARS) + "later-name")) {
            gp0.j1.DB.execute("UPDATE rcontact SET nickname=? WHERE username='friend'", nickname)
            try {
                val reply = page(transport(host), after = "frienc")
                expect(reply.code == P.OK,
                    "host Unicode-blank optional alias must not reject its page: code=${reply.code}, stage=${reply.failureStage}")
                val friend = reply.contacts.single { it.id == "friend" }
                expect(friend.name == "已备注" && friend.searchAliases == listOf("已备注", "CustomWxId"),
                    "Unicode-blank nickname is omitted without changing visible name, raw ID or other search aliases")
            } finally { gp0.j1.DB.execute("UPDATE rcontact SET nickname='原昵称' WHERE username='friend'") }
        }
    }
    for (space in listOf("\u00A0", "\u2007", "\u202F")) {
        val malformed = page(transport(host) { response ->
            response.putStringArrayList(P.SEARCH_ALIASES, ArrayList(response.getStringArrayList("ids")!!.flatMap {
                listOf(space, "", "")
            }))
        })
        expect(malformed.code == P.FAILED && malformed.failureStage == P.STAGE_RESPONSE,
            "raw Unicode-blank aliases remain rejected; only producer metadata is normalized")
    }
    aliasWhitespaceChecks()
    val avatarCases = listOf(
        "a".repeat(P.MAX_AVATAR_CHARS) to "a".repeat(P.MAX_AVATAR_CHARS),
        "a".repeat(P.MAX_AVATAR_CHARS + 1) to "a".repeat(P.MAX_AVATAR_CHARS),
        "a".repeat(P.MAX_AVATAR_CHARS - 1) + "😀" to "a".repeat(P.MAX_AVATAR_CHARS - 1),
        "a".repeat(P.MAX_AVATAR_CHARS - 2) + "😀" to ("a".repeat(P.MAX_AVATAR_CHARS - 2) + "😀"),
        "😀".repeat(P.MAX_AVATAR_CHARS / 2 + 1) to "😀".repeat(P.MAX_AVATAR_CHARS / 2),
    )
    for ((avatar, bounded) in avatarCases) {
        gp0.j1.DB.execute("UPDATE img_flag SET reserved2=? WHERE username='friend'", avatar)
        try {
            val reply = page(transport(host), after = "frienc")
            expect(reply.code == P.OK,
                "SQLite code-point avatar boundary must fit receiver UTF16 units: code=${reply.code}, stage=${reply.failureStage}")
            val friend = reply.contacts.single { it.id == "friend" }
            expect(friend.avatar == bounded && friend.name == "已备注",
                "optional avatar keeps exactly bounded text without splitting a surrogate pair or losing the contact")
        } finally { gp0.j1.DB.execute("UPDATE img_flag SET reserved2=? WHERE username='friend'", "https://example.invalid/friend") }
    }
    println("avatars: ${avatarCases.size} actual SQLite code-point/UTF16 boundary cases passed")
    val unicodeName = "a".repeat(255) + "😀"
    gp0.j1.DB.execute("INSERT INTO rcontact VALUES(?,?,?,?,?,?,?,?)", "unicode-contact", "", unicodeName, "", "0", "1", "enc", "")
    try {
        val unicode = page(transport(host), after = "unicode").contacts.single { it.id == "unicode-contact" }
        expect(unicode.name == "a".repeat(255), "actual host visible name never splits an emoji at its UTF16 boundary")
        expect(com.nice.mm.core.feature.CustomNotificationSettings.newRule(unicode.id, unicode.name, false, false).label() == unicode.name,
            "bounded visible host name remains a valid notification Rule label")
        expect(unicode.searchAliases.all { P.validSearchAlias(it) }, "alias and display truncation both keep valid Unicode")
    } finally { gp0.j1.DB.execute("DELETE FROM rcontact WHERE username=?", "unicode-contact") }
}

private fun labelPackingChecks(host: HostContactPage) {
    val heavyIds = setOf("alice", "claw_alias", "claw_id", "enterprise@im.chatroom")
    val labelIds = (0 until 130).map { "pressure$it" }
    try {
        for ((index, id) in labelIds.withIndex()) {
            gp0.j1.DB.execute("INSERT INTO ContactLabel VALUES(?,?,0)", id,
                "L${index.toString().padStart(3, '0')}" + "x".repeat(P.MAX_LABEL_NAME_CHARS - 4))
        }
        for (id in heavyIds) gp0.j1.DB.execute("UPDATE rcontact SET contactLabelIds=? WHERE username=?", labelIds.joinToString(","), id)
        val rows = mutableListOf<PaymentContact>()
        var after = ""
        var pages = 0
        do {
            val reply = page(transport(host), after = after)
            expect(reply.code == P.OK && reply.contacts.isNotEmpty() && reply.next > after,
                "label byte repacking keeps parallel arrays aligned and advances the retained keyset cursor")
            expect(4096 + reply.contacts.sumOf { P.notificationRowBytes(it.id, it.name, it.avatar, it.searchAliases, it.labels) } <= P.MAX_PAGE_BYTES,
                "every label-packed reply respects the unchanged wire byte cap")
            if (pages++ == 0) expect(reply.more && reply.contacts.size == 3,
                "130 long labels per early contact force the actual second-pass prefix repacking")
            rows += reply.contacts
            after = reply.next
        } while (reply.more)
        expect(rows.size == 309 && rows.map { it.id }.distinct().size == 309,
            "label-limited pages preserve all source contacts without duplicates or omissions")
        expect(rows.filter { it.id in heavyIds }.all { it.labels.size == 130 },
            "all labels survive prefix repacking across page boundaries")
        println("labels: $pages packed pages, 309 contacts, 130 long labels per heavy row; no skipped IDs or weakened byte limits")
    } finally {
        for (id in heavyIds) gp0.j1.DB.execute("UPDATE rcontact SET contactLabelIds=? WHERE username=?", if (id == "alice") "2" else "", id)
        gp0.j1.DB.execute("DELETE FROM ContactLabel WHERE labelID LIKE 'pressure%'")
    }
}

private fun controllerChecks(host: HostContactPage, cacheRoot: File): List<PaymentContact> {
    val db = gp0.j1.storage.f
    val worker = Executors.newSingleThreadExecutor()
    val dispatch = Dispatch()
    val store = ContactSnapshotStore(notification = true) { cacheRoot }
    val directory = ContactDirectory(store, worker, dispatch, {})
    directory.attach(transport(host)); directory.load()
    dispatch.until("complete initial directory") { directory.state.verified && !directory.state.loading && directory.state.contacts.isNotEmpty() }
    val complete = directory.state.contacts
    expect(complete.size == 309, "production host -> protocol -> controller loads complete source contact set")
    expect(db.pageCursors.size >= 3 && db.pageCursors.first().isEmpty() && db.pageCursors.distinct().size >= 3, "real host keyset pages")
    val friend = complete.single { it.id == "friend" }
    expect(friend.name == "已备注" && friend.searchAliases == listOf("已备注", "原昵称", "CustomWxId"), "visible name and all three source search aliases remain distinct")
    expect(friend.labels == listOf("工作标签", "Family", "3"), "source label IDs resolve, deduplicate and blank name falls back to ID")
    expect(friend.matchesSearch("customwxid") && friend.matchesSearch("原昵称") && friend.matchesSearch("工作标签"), "search aliases and labels survive full query chain")
    expect(notificationContactRows(complete, 4, "", "工作标签").all { "工作标签" in it.labels && !it.group && !it.official }, "UI production label filter")
    expect(notificationContactRows(complete, 4, "customwxid", "工作标签").map { it.id } == listOf("friend"), "UI combined label / alias filter")
    expect(notificationContactRows(complete, 2, "", "").map { it.id }.toSet() == setOf("enterprise@im.chatroom", "no_chatroom_row@chatroom"), "UI group classification preserved")
    expect(notificationContactRows(complete, 3, "", "").map { it.id }.toSet() == setOf("gh_public", "verified"), "official marker reaches UI classification")

    db.failPage = true; directory.load(true)
    dispatch.until("failed refresh") { !directory.state.loading && directory.state.error.isNotEmpty() }
    expect(directory.state.contacts === complete && directory.state.verified, "same-account refresh failure retains complete visible rows")
    expect(directory.state.error.contains("会话查询"), "host query failure reaches the page as a fixed stage without contact or exception text")
    var selectionVerified: Boolean? = null
    directory.verifySelection { selectionVerified = it }
    dispatch.until("fresh identity before saving retained rows") { selectionVerified != null }
    expect(selectionVerified == true, "same-account retained rows pass fresh host validation despite refresh error")
    expect(store.read("alice")?.contacts == complete, "refresh failure preserves complete disk snapshot")
    db.failPage = false

    db.entered = CountDownLatch(1); db.release = CountDownLatch(1)
    directory.load(true)
    dispatch.until("start cancellable page") { db.entered!!.count == 0L }
    directory.cancel()
    expect(directory.state.contacts === complete && !directory.state.loading, "picker cancel preserves previous complete rows")
    db.release!!.countDown()
    worker.submit {}.get(10, TimeUnit.SECONDS)
    val pending = CountDownLatch(1)
    // The host task may still be returning; a separate identity acts as an ordered queue barrier.
    transport(host).identity { pending.countDown() }; check(pending.await(10, TimeUnit.SECONDS))
    dispatch.drain()
    expect(directory.state.contacts === complete && !directory.state.loading, "cancelled late host reply cannot replace current snapshot")
    db.entered = null; db.release = null

    directory.load(true)
    dispatch.until("refreshed after cancellation") { !directory.state.loading && directory.state.error.isEmpty() }
    expect(directory.state.contacts.size == 309, "cancel -> reopen recovers")
    db.accountOverride = "bob"; directory.load(true)
    dispatch.until("new-account directory") { directory.state.account == "bob" && !directory.state.loading }
    expect(directory.state.account == "bob" && directory.state.verified, "new account verified separately")
    // Metadata is synthetic-identical for both accounts; the history transition still clears old rows before repopulating.
    directory.detach()
    expect(directory.state.contacts.isEmpty() && directory.state.account.isEmpty(), "disconnect clears old visible identity and rows")
    db.accountOverride = null
    directory.close()
    expect(worker.awaitTermination(10, TimeUnit.SECONDS), "controller worker shuts down")
    return complete
}

private fun timeoutAndLateIdentity(cacheRoot: File) {
    val dispatch = Dispatch()
    val worker = Executors.newSingleThreadExecutor()
    val callbacks = mutableListOf<(DirectoryIdentity) -> Unit>()
    val fake = object : ContactDirectoryTransport {
        override fun identity(callback: (DirectoryIdentity) -> Unit) { callbacks += callback }
        override fun page(account: String, after: String, callback: (DirectoryPage) -> Unit) { error("not reached") }
    }
    val controller = ContactDirectory(ContactSnapshotStore(cacheRoot), worker, dispatch, {})
    controller.attach(fake); controller.load()
    val stale = callbacks.single()
    dispatch.timeout!!.invoke()
    expect(!controller.state.verified && controller.state.error.isNotEmpty(), "identity timeout blocks saves")
    controller.detach(); controller.attach(fake)
    stale(DirectoryIdentity(P.OK, "alice")); dispatch.drain()
    expect(controller.state.account.isEmpty() && !controller.state.verified, "late identity from detached host rejected")
    controller.close(); expect(worker.awaitTermination(10, TimeUnit.SECONDS), "timeout controller cleanup")
}

fun main(args: Array<String>) {
    val profile = HostProfile.valueOf(args.single())
    val forbidden = when (profile) {
        HostProfile.V8078_3180 -> setOf("zp0.j1", "w41.v1")
        HostProfile.V8080_3220 -> setOf("gp0.j1", "b41.u1")
        else -> error("Unknown test profile")
    }
    val loader = object : ClassLoader(PaymentContact::class.java.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name in forbidden) throw ClassNotFoundException(name)
            return super.loadClass(name, resolve)
        }
    }
    val host = HostContactPage(loader, profile)
    val root = kotlin.io.path.createTempDirectory("nice-notification-contacts-cache-").toFile()
    try {
        val contacts = controllerChecks(host, File(root, "controller"))
        cacheChecks(root, contacts)
        codecChecks(host)
        labelPackingChecks(host)
        timeoutAndLateIdentity(File(root, "timeout"))
        expect(gp0.j1.storage.f.opened.get() == gp0.j1.storage.f.closed.get(), "all real host SQL cursors closed")
        com.nice.mm.ui.runNotificationRuleChecks()
        com.nice.mm.ui.runMemberChecks(loader, profile)
        expect(gp0.j1.storage.f.opened.get() == gp0.j1.storage.f.closed.get(), "member page queries closed all cursors")
        println("contacts: $assertions assertions; actual SQLite host -> codec -> controller -> cache -> UI filter, corruption, failure retention and account / cancellation isolation passed")
    } finally {
        host.close()
        root.deleteRecursively()
    }
}
