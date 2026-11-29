package com.nice.mm.contacts

import com.nice.mm.runtime.config.ContactDirectoryProtocol as Limits
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

internal data class DirectoryIdentity(val code: Int, val account: String = "")
internal data class DirectoryPage(
    val code: Int,
    val account: String = "",
    val contacts: List<PaymentContact> = emptyList(),
    val more: Boolean = false,
    val next: String = "",
    val failureStage: Int = 0
)

internal interface ContactDirectoryTransport {
    fun identity(callback: (DirectoryIdentity) -> Unit)
    fun page(account: String, after: String, callback: (DirectoryPage) -> Unit)
}

/** The controller owns main-thread state; disk, page validation and list copies run on one worker. */
internal interface ContactDirectoryDispatch {
    fun post(action: () -> Unit)
    fun armTimeout(action: () -> Unit)
    fun cancelTimeout()
}

internal class ContactDirectory(
    private val cache: ContactSnapshotCache,
    private val worker: ExecutorService,
    private val dispatch: ContactDirectoryDispatch,
    private val changed: (ContactDirectoryState) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis
) : AutoCloseable {
    var state = ContactDirectoryState()
        private set
    private var transport: ContactDirectoryTransport? = null
    private var generation = 0L
    private var closed = false
    private var checking = false
    private var requested = false
    private var forceRequested = false
    private var snapshot: ContactSnapshot? = null
    private var freshAt = 0L
    private var session: LoadSession? = null

    /** Early account validation and disk warmup start when settings connects, before the picker. */
    fun attach(source: ContactDirectoryTransport) {
        detach()
        transport = source
        prepare()
    }

    fun prepare() {
        if (closed || transport == null || checking || session != null) return
        checking = true
        val token = ++generation
        publish(state.copy(verified = false, error = ""))
        val received = AtomicBoolean()
        arm(token)
        try {
            transport?.identity { identity ->
                if (!received.compareAndSet(false, true)) return@identity
                dispatch.post {
                    if (!current(token) || !checking) return@post
                    dispatch.cancelTimeout()
                    if (identity.code != Limits.OK || !Limits.validAccount(identity.account)) {
                        checking = false
                        publish(state.copy(verified = false, loading = false,
                            error = "账户校验失败，请重试"))
                        return@post
                    }
                    val sameAccount = state.account == identity.account
                    if (!sameAccount) {
                        snapshot = null
                        freshAt = 0
                        publish(ContactDirectoryState(account = identity.account, loading = requested))
                    }
                    val existing = snapshot
                    if (existing != null && existing.account == identity.account) {
                        checking = false
                        publish(state.copy(verified = true, error = ""))
                        startIfRequested()
                    } else {
                        readCache(token, identity.account)
                    }
                }
            }
        } catch (_: RuntimeException) {
            failIdentity(token)
        }
    }

    private fun readCache(token: Long, account: String) {
        arm(token)
        execute(token) {
            val saved = try { cache.read(account) } catch (_: Exception) { null }
            dispatch.post {
                if (!current(token)) return@post
                dispatch.cancelTimeout()
                checking = false
                snapshot = saved
                publish(ContactDirectoryState(account = account, contacts = saved?.contacts.orEmpty(),
                    verified = true, status = if (saved != null) "已显示本地名单，后台更新最新数据" else ""))
                startIfRequested()
            }
        }
    }

    fun load(force: Boolean = false) {
        if (closed) return
        requested = true
        forceRequested = forceRequested || force
        if (transport == null) {
            publish(state.copy(loading = false, error = "微信连接不可用，请从微信重新进入"))
        } else if (checking || session != null) {
            if (checking) publish(state.copy(loading = true))
        } else {
            // Cached rows remain visible; each entry revalidates the live account before refreshing.
            publish(state.copy(loading = true))
            prepare()
        }
    }

    private fun startIfRequested() {
        if (!requested) return
        val now = clock()
        if (!forceRequested && freshAt > 0 && now - freshAt in 0 until FRESH_MILLIS) {
            publish(state.copy(loading = false, error = "", status = ""))
            return
        }
        forceRequested = false
        val load = LoadSession(++generation, state.account, snapshot != null)
        session = load
        publish(state.copy(loading = true, error = "",
            status = if (snapshot != null) "已显示上次完整名单，正在后台更新" else "正在同步好友与群聊"))
        requestPage(load, "")
    }

    private fun requestPage(load: LoadSession, after: String) {
        if (!current(load)) return
        arm(load.token)
        val received = AtomicBoolean()
        try {
            transport?.page(load.account, after) { reply ->
                if (!received.compareAndSet(false, true)) return@page
                execute(load.token) {
                    if (load.cancelled.get()) return@execute
                    if (reply.code == Limits.ACCOUNT_CHANGED ||
                        (reply.code == Limits.OK && reply.account != load.account)) {
                        dispatch.post { if (current(load)) invalidateAccount() }
                        return@execute
                    }
                    val valid = reply.code == Limits.OK && reply.contacts.size <= Limits.MAX_PAGE_ITEMS &&
                        (!reply.more || reply.contacts.isNotEmpty()) &&
                        reply.next == (reply.contacts.lastOrNull()?.id ?: after) &&
                        reply.contacts.all(ContactSnapshotStore::validRow) &&
                        reply.contacts.sumOf(PaymentContact::parcelBytes) <= Limits.MAX_PAGE_BYTES - 4096
                    if (!valid) {
                        val detail = when (reply.failureStage) {
                            Limits.STAGE_QUERY -> "（会话查询）"
                            Limits.STAGE_ACCOUNT -> "（账户校验）"
                            Limits.STAGE_BUSY -> "（宿主任务繁忙）"
                            Limits.STAGE_RESPONSE -> "（返回数据校验）"
                            else -> ""
                        }
                        dispatch.post { failLoad(load, "好友与群聊更新失败$detail，请重试") }
                        return@execute
                    }
                    for (row in reply.contacts) {
                        load.chars += row.textChars()
                        if (!load.ids.add(row.id) || load.rows.size >= Limits.MAX_CONTACTS ||
                            load.chars > Limits.MAX_TOTAL_CHARS) {
                            dispatch.post { failLoad(load, "名单重复或超过容量，未覆盖上次完整名单") }
                            return@execute
                        }
                        load.rows.add(row)
                    }
                    if (load.cancelled.get()) return@execute
                    val now = clock()
                    val complete = !reply.more
                    val shouldPublish = complete || (!load.hasSnapshot &&
                        (load.published == 0 || (load.rows.size - load.published >= 512 && now - load.publishedAt >= 250)))
                    val rows = if (shouldPublish) load.rows.toList() else null
                    if (rows != null) {
                        load.published = rows.size
                        load.publishedAt = now
                    }
                    val saved = if (complete) ContactSnapshot(load.account, now, rows.orEmpty()) else null
                    // Serialize the complete write before later cache reads. It may finish after page exit.
                    val persisted = saved?.let {
                        try { cache.write(it) { !load.cancelled.get() } } catch (_: Exception) { false }
                    } ?: false
                    dispatch.post {
                        if (!current(load)) return@post
                        dispatch.cancelTimeout()
                        if (complete) {
                            snapshot = saved
                            freshAt = now
                            session = null
                            publish(state.copy(contacts = rows.orEmpty(), loading = false, error = "",
                                status = if (persisted) "" else "名单已更新，本地缓存未保存；可点击刷新重试"))
                        } else {
                            if (rows != null) publish(state.copy(contacts = rows, status = "正在同步，已读取 ${rows.size} 项"))
                            requestPage(load, reply.next)
                        }
                    }
                }
            }
        } catch (_: RuntimeException) {
            failLoad(load, "微信连接不可用，请重新进入")
        }
    }

    /** Revalidate the host account before saving explicitly selected, individually validated rows.
     * A failed refresh may leave useful rows, but never grants authority for an unknown account.
     * The caller owns its timeout and calls the returned cancellation on page exit. */
    fun verifySelection(callback: (Boolean) -> Unit): () -> Unit {
        val received = AtomicBoolean()
        val source = transport
        val token = generation
        val account = state.account
        val rows = state.contacts
        if (closed || source == null || checking || session != null || !state.verified ||
            state.loading || rows.isEmpty() || !Limits.validAccount(account)) {
            callback(false)
            return {}
        }
        try {
            source.identity { identity ->
                dispatch.post {
                    if (!received.compareAndSet(false, true)) return@post
                    val current = current(token) && state.contacts === rows && !state.loading && state.verified
                    val valid = identity.code == Limits.OK && identity.account == account
                    if (current && !valid) {
                        if (identity.code == Limits.ACCOUNT_CHANGED ||
                            identity.code == Limits.OK && Limits.validAccount(identity.account) && identity.account != account) {
                            invalidateAccount()
                        } else failIdentity(token)
                    }
                    callback(current && valid)
                }
            }
        } catch (_: RuntimeException) {
            if (received.compareAndSet(false, true)) {
                failIdentity(token)
                callback(false)
            }
        }
        return { received.set(true) }
    }

    /** Leaving the picker cancels refresh but keeps the validated snapshot and an in-flight warmup. */
    fun cancel() {
        requested = false
        forceRequested = false
        val active = session
        if (active != null) {
            active.cancelled.set(true)
            session = null
            generation++
            dispatch.cancelTimeout()
        }
        publish(state.copy(contacts = snapshot?.contacts ?: state.contacts, loading = false, status = ""))
    }

    fun detach() {
        generation++
        dispatch.cancelTimeout()
        session?.cancelled?.set(true)
        session = null
        transport = null
        checking = false
        requested = false
        forceRequested = false
        snapshot = null
        freshAt = 0
        publish(ContactDirectoryState())
    }

    private fun invalidateAccount() {
        session?.cancelled?.set(true)
        session = null
        generation++
        dispatch.cancelTimeout()
        snapshot = null
        freshAt = 0
        publish(ContactDirectoryState(error = "微信账户已变化，请重新打开名单"))
        // No automatic retry loop. A new entry validates and reads only that account's snapshot.
    }

    private fun arm(token: Long) {
        dispatch.armTimeout {
            if (!current(token)) return@armTimeout
            session?.cancelled?.set(true)
            session = null
            checking = false
            generation++
            publish(state.copy(contacts = snapshot?.contacts ?: state.contacts, loading = false,
                status = "", error = "好友与群聊读取超时，请重试"))
        }
    }

    private fun failLoad(load: LoadSession, error: String) {
        if (!current(load)) return
        load.cancelled.set(true)
        session = null
        dispatch.cancelTimeout()
        publish(state.copy(contacts = snapshot?.contacts ?: state.contacts, loading = false, status = "", error = error))
    }

    private fun failIdentity(token: Long) {
        if (!current(token)) return
        checking = false
        dispatch.cancelTimeout()
        publish(state.copy(loading = false, verified = false, status = "", error = "账户校验失败，请重试"))
    }

    private fun execute(token: Long, action: () -> Unit) {
        try {
            worker.execute {
                try {
                    action()
                } catch (_: Exception) {
                    dispatch.post {
                        if (current(token)) {
                            val active = session
                            if (active != null) failLoad(active, "名单读取失败，请重试") else failIdentity(token)
                        }
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            dispatch.post {
                if (current(token)) {
                    val active = session
                    if (active != null) failLoad(active, "名单任务繁忙，请重试") else failIdentity(token)
                }
            }
        }
    }

    private fun current(token: Long) = !closed && token == generation
    private fun current(load: LoadSession) = current(load.token) && session === load && !load.cancelled.get()
    private fun publish(next: ContactDirectoryState) {
        // Do not compare full contact lists on the UI thread.
        if (state.contacts === next.contacts && state.account == next.account &&
            state.loading == next.loading && state.verified == next.verified &&
            state.error == next.error && state.status == next.status) return
        state = next
        changed(next)
    }

    override fun close() {
        if (closed) return
        detach()
        closed = true
        worker.shutdown()
    }

    private class LoadSession(val token: Long, val account: String, val hasSnapshot: Boolean) {
        val cancelled = AtomicBoolean()
        val rows = ArrayList<PaymentContact>()
        val ids = HashSet<String>()
        var chars = account.length
        var published = 0
        var publishedAt = 0L
    }

    companion object {
        private const val FRESH_MILLIS = 5 * 60_000L
    }
}