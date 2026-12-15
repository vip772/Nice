// Appended to the unchanged production member-pager helper block by the independent runner.
private var memberAssertions = 0
private fun memberExpect(value: Boolean, message: String) { check(value) { message }; memberAssertions++ }

private suspend fun rawMemberRequest(host: com.nice.mm.runtime.host.HostGroupMembersPage, data: Bundle): Pair<Int, Bundle?> =
    withTimeout(10000) {
        suspendCancellableCoroutine { continuation ->
            data.putParcelable("reply", object : ResultReceiver(null) {
                override fun onReceiveResult(code: Int, response: Bundle?) {
                    if (continuation.isActive) continuation.resume(code to response)
                }
            })
            host.request(data)
        }
    }

private suspend fun closeAndConfirm(model: SettingsModel, session: NotificationMemberSession) {
    closeNotificationMembers(model, session)
    val barrier = Bundle().apply {
        putInt("version", MemberProtocol.VERSION)
        putString("session", UUID.randomUUID().toString())
        putBoolean("close", true)
    }
    memberExpect(rawMemberRequest(model.members, barrier).first == 0, "close acknowledgement does not need a worker slot");
    val field = model.members.javaClass.getDeclaredField("sessions").apply { isAccessible = true }
    @Suppress("UNCHECKED_CAST")
    val sessions = field.get(model.members) as Map<String, *>
    memberExpect(session.id !in sessions, "cancelled member session must release")
}

fun runMemberChecks(loader: ClassLoader, profile: com.nice.mm.core.host.HostProfile) = runBlocking {
    val host = com.nice.mm.runtime.host.HostGroupMembersPage(loader, profile)
    val model = SettingsModel(host)
    val originalMembers = (0 until 300).joinToString(";") { "member%04d".format(it) } + ";"
    try {
        val session = NotificationMemberSession("room@chatroom")
        val all = mutableListOf<String>()
        var next = 0
        do {
            val page = notificationMemberPage(model, session, next, "")
            memberExpect(page.offset == next && page.rows.size <= 128, "strict sequential page bounds")
            memberExpect(page.next > next && page.total == 300, "progress / ordered snapshot total")
            memberExpect(page.rows.all { it.name == "群昵称-${it.id}" && it.searchAliases.any { alias -> alias.startsWith("MemberAlias") } }, "native label and searchable aliases")
            all += page.rows.map { it.id }
            next = page.next
        } while (next < 300)
        memberExpect(all.size == 300 && all.distinct().size == 300 && all.first() == "member0000" && all.last() == "member0299", "no missing or duplicate member")
        val verified = notificationMemberRequest(model, session, 0, verify = true)
        memberExpect(!verified.getBoolean("failed") && verified.getString("account") == "alice", "same-account member draft verification")
        closeAndConfirm(model, session)

        val search = NotificationMemberSession("room@chatroom")
        val last = notificationMemberPage(model, search, 0, "memberalias299")
        memberExpect(last.rows.map { it.id } == listOf("member0299") && last.offset == 256 && last.next == 300, "case-insensitive alias search streams beyond first two pages")
        closeAndConfirm(model, search)
        val searchName = NotificationMemberSession("room@chatroom")
        memberExpect(notificationMemberPage(model, searchName, 0, "群昵称-member0256").rows.single().id == "member0256", "search native room display name")
        closeAndConfirm(model, searchName)
        for (space in listOf("\u00A0", "\u2007", "\u202F")) {
            gp0.j1.DB.execute("UPDATE rcontact SET conRemark=?, nickname=? WHERE username='member0000'",
                space, space.repeat(com.nice.mm.runtime.config.ContactDirectoryProtocol.MAX_ALIAS_CHARS) + "later-name")
            val unicode = NotificationMemberSession("room@chatroom")
            try {
                val row = notificationMemberPage(model, unicode, 0, "memberalias0").rows.single { it.id == "member0000" }
                memberExpect(row.name == "群昵称-member0000" && row.searchAliases == listOf("MemberAlias0"),
                    "shared alias normalization preserves member ID, native display name and useful search metadata")
                memberExpect(!notificationMemberRequest(model, unicode, 0, verify = true).getBoolean("failed"),
                    "Unicode-blank source metadata does not prevent saving a verified member choice")
            } finally {
                closeAndConfirm(model, unicode)
                gp0.j1.DB.execute("UPDATE rcontact SET conRemark='', nickname='成员本名0' WHERE username='member0000'")
            }
        }
        val rewind = NotificationMemberSession("room@chatroom")
        val back = notificationMemberPage(model, rewind, 128, "")
        memberExpect(back.offset == 128 && back.next == 256 && back.rows.first().id == "member0128",
            "previous-page fresh session replays and skips earlier pages without losing its target")
        closeAndConfirm(model, rewind)
        val noMatch = NotificationMemberSession("room@chatroom")
        memberExpect(notificationMemberPage(model, noMatch, 0, "not-present").let { it.rows.isEmpty() && it.next == it.total }, "empty search completes without fabricating rows")
        closeAndConfirm(model, noMatch)

        val large = NotificationMemberSession("large@chatroom")
        var count = 0
        do {
            val page = notificationMemberPage(model, large, count, "")
            count = page.next
        } while (count < 1000)
        memberExpect(count == 1000, "complete 1000-member source capability")
        closeAndConfirm(model, large)
        gp0.j1.DB.execute("UPDATE rcontact SET conRemark=?, nickname=?, alias=? WHERE username LIKE 'member%'",
            "R".repeat(256), "N".repeat(256), "A".repeat(256))
        try {
            val byteLimited = NotificationMemberSession("room@chatroom")
            val firstPage = notificationMemberPage(model, byteLimited, 0, "")
            memberExpect(firstPage.rows.size in 1 until MemberProtocol.MAX_PAGE_ITEMS, "long aliases reduce page size at the byte limit")
            var end = firstPage.next
            val ids = firstPage.rows.map { it.id }.toMutableList()
            while (end < 300) {
                val page = notificationMemberPage(model, byteLimited, end, "")
                ids += page.rows.map { it.id }; end = page.next
            }
            memberExpect(ids.size == 300 && ids.distinct().size == 300, "byte-limited pages preserve complete ordered membership")
            closeAndConfirm(model, byteLimited)
        } finally {
            gp0.j1.DB.execute("UPDATE rcontact SET conRemark='', nickname='成员本名'||CAST(substr(username,7) AS INTEGER), alias='MemberAlias'||CAST(substr(username,7) AS INTEGER) WHERE username LIKE 'member%'")
        }
        val empty = NotificationMemberSession("empty@chatroom")
        memberExpect(notificationMemberPage(model, empty, 0, "").let { it.rows.isEmpty() && it.total == 0 && it.next == 0 }, "empty group remains selectable")
        closeAndConfirm(model, empty)

        val changed = NotificationMemberSession("room@chatroom")
        notificationMemberPage(model, changed, 0, "")
        gp0.j1.DB.execute("UPDATE chatroom SET memberlist=? WHERE chatroomname=?", originalMembers.replace("member0001", "member0999"), "room@chatroom")
        memberExpect(runCatching { notificationMemberPage(model, changed, 128, "") }.isFailure, "membership change fails rather than silently skipping")
        gp0.j1.DB.execute("UPDATE chatroom SET memberlist=? WHERE chatroomname=?", originalMembers, "room@chatroom")
        closeAndConfirm(model, changed)

        val switched = NotificationMemberSession("room@chatroom")
        notificationMemberPage(model, switched, 0, "")
        gp0.j1.storage.f.accountOverride = "bob"
        memberExpect(runCatching { notificationMemberPage(model, switched, 128, "") }.isFailure, "old-account next page rejected")
        memberExpect(notificationMemberRequest(model, switched, 0, verify = true).getBoolean("failed"), "old-account draft cannot verify")
        gp0.j1.storage.f.accountOverride = null
        closeAndConfirm(model, switched)

        val replaced = NotificationMemberSession("room@chatroom")
        notificationMemberPage(model, replaced, 0, "")
        val oldDatabase = gp0.j1.storage.f
        gp0.j1.storage.f = gp0.j1.DB()
        memberExpect(runCatching { notificationMemberPage(model, replaced, 128, "") }.isFailure, "same account new database identity isolated")
        gp0.j1.storage.f = oldDatabase
        closeAndConfirm(model, replaced)

        val expired = NotificationMemberSession("room@chatroom")
        notificationMemberPage(model, expired, 0, "")
        android.os.SystemClock.delta += MemberProtocol.SESSION_TTL_MILLIS + 1
        memberExpect(notificationMemberRequest(model, expired, 0, verify = true).getBoolean("failed"), "expired session cannot save")
        android.os.SystemClock.delta = 0
        closeAndConfirm(model, expired)

        val malformed = NotificationMemberSession("room@chatroom")
        notificationMemberPage(model, malformed, 0, "")
        model.send = { request ->
            val reply = request.getParcelable<ResultReceiver>("reply")
            reply.send(0, Bundle().apply {
                putInt("version", MemberProtocol.VERSION); putString("session", malformed.id)
                putString("group", malformed.group); putString("token", malformed.token)
                putString("account", malformed.account); putInt("offset", 128); putInt("next", 129); putInt("total", 300)
                putBoolean("more", true)
                putParcelableArrayList("rows", arrayListOf(Bundle().apply {
                    putString("id", "member0128"); putString("name", "name")
                    putStringArrayList(MemberProtocol.SEARCH_ALIASES, arrayListOf("duplicate", "duplicate"))
                }))
            }); true
        }
        memberExpect(runCatching { notificationMemberPage(model, malformed, 128, "") }.isFailure, "malformed alias metadata rejected")
        model.send = null
        closeAndConfirm(model, malformed)

        // Cancel before the transport replies; late data never advances the old session.
        var delayed: ResultReceiver? = null
        model.send = { delayed = it.getParcelable("reply"); true }
        val cancelled = NotificationMemberSession("room@chatroom")
        val loading = launch { notificationMemberPage(model, cancelled, 0, "") }
        yield()
        loading.cancelAndJoin()
        cancelled.closed = true
        delayed?.send(0, Bundle().apply {
            putInt("version", MemberProtocol.VERSION); putString("session", cancelled.id); putString("group", cancelled.group)
        })
        memberExpect(cancelled.token.isEmpty() && cancelled.account.isEmpty() && cancelled.nextOffset == 0, "cancelled late reply cannot mutate session")
        model.send = null

        // Real host rejects replay/non-sequential cursors while allowing the legitimate next page.
        val ordered = NotificationMemberSession("room@chatroom")
        notificationMemberPage(model, ordered, 0, "")
        val replay = notificationMemberRequest(model, ordered, 0)
        memberExpect(replay.getBoolean("failed"), "replayed first offset rejected")
        memberExpect(notificationMemberPage(model, ordered, 128, "").next == 256, "invalid cursor does not erase a legitimate session")
        closeAndConfirm(model, ordered)

        val duplicate = NotificationMemberSession("room@chatroom")
        model.send = { request ->
            val reply = request.getParcelable<ResultReceiver>("reply")
            val data = Bundle().apply {
                putInt("version", MemberProtocol.VERSION); putString("session", duplicate.id); putString("group", duplicate.group)
            }
            val ready = java.util.concurrent.CountDownLatch(2)
            val start = java.util.concurrent.CountDownLatch(1)
            val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
            try {
                val replies = (0 until 2).map {
                    pool.submit {
                        ready.countDown(); check(start.await(5, java.util.concurrent.TimeUnit.SECONDS))
                        reply.send(0, data)
                    }
                }
                check(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)); start.countDown()
                replies.forEach { it.get(5, java.util.concurrent.TimeUnit.SECONDS) }
            } finally { pool.shutdownNow() }
            false // A transport failure reported after its callback still must not resume twice.
        }
        memberExpect(!notificationMemberRequest(model, duplicate, 0).getBoolean("failed"), "duplicate racing replies and send-false completion are accepted once")
        var timedOutReply: ResultReceiver? = null
        model.send = { timedOutReply = it.getParcelable("reply"); true }
        val timedOut = NotificationMemberSession("room@chatroom")
        memberExpect(notificationMemberRequest(model, timedOut, 0).getBoolean("failed"), "internal timeout becomes an explicit failure instead of silent lifecycle cancellation")
        timedOutReply?.send(0, Bundle().apply {
            putInt("version", MemberProtocol.VERSION); putString("session", timedOut.id); putString("group", timedOut.group)
        })
        memberExpect(timedOut.token.isEmpty() && timedOut.nextOffset == 0, "late timeout reply cannot advance a member session")
        model.send = null

        val ownerField = host.javaClass.getDeclaredField("owner").apply { isAccessible = true }
        val actualOwner = ownerField.get(host) as com.nice.mm.core.lifecycle.TaskOwner
        withTimeout(10000) { while (actualOwner.size() != 0) delay(10) }
        val db = gp0.j1.storage.f
        val initial = NotificationMemberSession("room@chatroom")
        val queued = NotificationMemberSession("room@chatroom")
        val cancelledReplies = java.util.concurrent.atomic.AtomicInteger()
        fun startHeld(session: NotificationMemberSession) = host.request(Bundle().apply {
            putInt("version", MemberProtocol.VERSION); putString("session", session.id); putString("group", session.group)
            putParcelable("reply", object : ResultReceiver(null) {
                override fun onReceiveResult(code: Int, data: Bundle?) { cancelledReplies.incrementAndGet() }
            })
        })
        db.entered = java.util.concurrent.CountDownLatch(1); db.release = java.util.concurrent.CountDownLatch(1); db.blockMembers = true
        try {
            startHeld(initial)
            memberExpect(db.entered!!.await(5, java.util.concurrent.TimeUnit.SECONDS), "initial member query entered deterministic gate")
            startHeld(queued)
            memberExpect(actualOwner.size() == 2, "one running plus one queued request fills the unchanged task capacity")
            closeAndConfirm(model, initial)
            closeAndConfirm(model, queued)
            memberExpect(actualOwner.size() == 2, "close cannot release tasks before their worker actually exits")
            val over = NotificationMemberSession("room@chatroom")
            memberExpect(notificationMemberRequest(model, over, 0).getBoolean("failed"), "cancelled but still running tasks cannot bypass admission capacity")
        } finally {
            db.release!!.countDown(); db.blockMembers = false
        }
        withTimeout(10000) { while (actualOwner.size() != 0) delay(10) }
        db.entered = null; db.release = null
        val sessionField = host.javaClass.getDeclaredField("sessions").apply { isAccessible = true }
        memberExpect((sessionField.get(host) as Map<*, *>).isEmpty() && cancelledReplies.get() == 0,
            "close-before-first-reply and queued close cannot create or publish late sessions")
        val recovered = NotificationMemberSession("room@chatroom")
        memberExpect(notificationMemberPage(model, recovered, 0, "").rows.isNotEmpty(), "fresh session recovers immediately after cancelled work exits")
        closeAndConfirm(model, recovered)

        val capacity = (0 until MemberProtocol.MAX_SESSIONS).map { NotificationMemberSession("room@chatroom") }
        for (live in capacity) notificationMemberPage(model, live, 0, "")
        val excess = NotificationMemberSession("room@chatroom")
        memberExpect(runCatching { notificationMemberPage(model, excess, 0, "") }.isFailure, "excess member session refused without dropping active sessions")
        for (live in capacity) {
            memberExpect(!notificationMemberRequest(model, live, 0, verify = true).getBoolean("failed"), "session capacity refusal preserves existing sessions")
            closeAndConfirm(model, live)
        }
        closeAndConfirm(model, excess)

        repeat(20) {
            val cycle = NotificationMemberSession("room@chatroom")
            notificationMemberPage(model, cycle, 0, "MemberAlias299")
            closeAndConfirm(model, cycle)
        }
        val field = host.javaClass.getDeclaredField("sessions").apply { isAccessible = true }
        memberExpect((field.get(host) as Map<*, *>).isEmpty(), "twenty search / cancel cycles leave no sessions")
    } finally {
        model.send = null
        gp0.j1.storage.f.accountOverride = null
        android.os.SystemClock.delta = 0
        host.close()
    }
    println("members: $memberAssertions assertions; complete paging, alias/name search, cancellation, membership/account/database/expiry isolation and 20 cycles passed")
}
