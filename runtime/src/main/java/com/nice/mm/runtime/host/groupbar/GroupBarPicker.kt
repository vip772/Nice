package com.nice.mm.runtime.host.groupbar

import android.database.Cursor
import android.os.Bundle
import android.os.ResultReceiver
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.runtime.host.HostDirectory
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Read-only settings candidate owner; independent from the feature's enabled state and other
 * pickers.
 */
class GroupBarPicker(private val loader: ClassLoader, private val profile: HostProfile) : AutoCloseable {
    constructor(loader: ClassLoader) : this(loader, HostProfile.V8078_3180)

    init {
        require(profile == HostProfile.V8078_3180 || profile == HostProfile.V8080_3220)
    }

    private val tasks = SharedTasks(1, 1, 1)
    private val worker = tasks.open("settings.pinned_groups", 2) {}
    private val closed = AtomicBoolean()
    private var directory: HostDirectory? = null

    private data class Snapshot(
        val token: String,
        val session: String,
        val account: String,
        val database: java.lang.ref.WeakReference<Any>,
        val rows: List<Bundle>,
        val created: Long,
    )

    @Volatile private var snapshot: Snapshot? = null
    private val activeSession = java.util.concurrent.atomic.AtomicReference("")

    @Suppress("DEPRECATION")
    fun request(data: Bundle) {
        val reply = data.getParcelable<ResultReceiver>("reply") ?: return
        if (closed.get()) return
        val session = data.getString("session", "")
        if (session.isBlank() || session.length > 80) {
            reply.send(1, null)
            return
        }
        if (data.getBoolean("close")) {
            if (activeSession.compareAndSet(session, "")) snapshot = null
            return
        }
        if (data.getString("token", "").isBlank()) {
            activeSession.set(session)
            snapshot = null
        }
        try {
            worker.submit {
                try {
                    if (closed.get() || activeSession.get() != session) return@submit
                    val host = directory ?: HostDirectory(loader, profile).also { directory = it }
                    val account = host.account()
                    val db = host.databaseIdentity()
                    check(account.isNotBlank())
                    val requested = data.getString("token", "")
                    val saved =
                        if (requested.isBlank()) {
                            val selected = data.getStringArrayList("selected").orEmpty()
                            require(
                                selected.size <= 20000 &&
                                    selected.sumOf { it.length } <= 256 * 1024 &&
                                    selected.all { it.length <= 512 }
                            )
                            Snapshot(
                                    UUID.randomUUID().toString(),
                                    session,
                                    account,
                                    java.lang.ref.WeakReference(db),
                                    candidates(db, selected, session),
                                    android.os.SystemClock.elapsedRealtime(),
                                )
                                .also {
                                    check(!closed.get() && activeSession.get() == session)
                                    snapshot = it
                                }
                        } else
                            requireNotNull(snapshot).also {
                                check(it.token == requested && it.session == session)
                            }
                    check(saved.account == account && saved.database.get() === db)
                    if (data.getBoolean("verify")) {
                        check(
                            activeSession.get() == session &&
                                account == host.account() &&
                                db === host.databaseIdentity()
                        )
                        reply.send(
                            0,
                            Bundle().apply {
                                putString("account", account)
                                putString("token", saved.token)
                            },
                        )
                        return@submit
                    }
                    val offset = data.getInt("offset")
                    require(offset in 0..saved.rows.size)
                    val page = arrayListOf<Bundle>()
                    var bytes = 4096
                    var end = offset
                    while (end < saved.rows.size && page.size < 128) {
                        val row = saved.rows[end]
                        val weight =
                            row.keySet().sumOf {
                                (row.getString(it, "").length + it.length) * 2 + 64
                            }
                        if (bytes + weight > 128 * 1024) break
                        page += row
                        bytes += weight
                        end++
                    }
                    check(end > offset || offset == saved.rows.size)
                    check(
                        !closed.get() && account == host.account() && db === host.databaseIdentity()
                    )
                    check(activeSession.get() == session)
                    if (end == saved.rows.size) snapshot = saved.copy(rows = emptyList())
                    reply.send(
                        0,
                        Bundle().apply {
                            putString("token", saved.token)
                            putString("account", account)
                            putInt("total", saved.rows.size)
                            putInt("next", end)
                            putParcelableArrayList("rows", page)
                        },
                    )
                } catch (_: Exception) {
                    if (activeSession.get() == session) snapshot = null
                    if (!closed.get() && activeSession.get() == session) reply.send(1, null)
                }
            }
        } catch (_: RuntimeException) {
            reply.send(1, null)
        }
    }

    private fun candidates(db: Any, selected: List<String>, session: String): List<Bundle> {
        val query =
            HostReflection.findMethod(
                db.javaClass,
                "B",
                String::class.java,
                Array<String>::class.java,
            )
        fun rows(sql: String, args: Array<String> = emptyArray(), action: (Cursor) -> Unit) {
            (HostReflection.invoke(query, db, sql, args) as? Cursor)?.use { cursor ->
                while (cursor.moveToNext()) {
                    check(!closed.get() && activeSession.get() == session)
                    action(cursor)
                }
            } ?: error("Pinned picker query unavailable")
        }
        val labels = hashMapOf<String, String>()
        runCatching {
            rows(
                "SELECT labelID,substr(labelName,1,129) FROM ContactLabel WHERE isTemporary=0 LIMIT 513"
            ) { cursor ->
                require(labels.size < 512)
                labels[cursor.getString(0).orEmpty()] = cursor.getString(1).orEmpty().take(128)
            }
        }
        val result = linkedMapOf<String, Bundle>()
        var chars = 0
        val friend =
            "((r.verifyFlag=0 AND r.username NOT LIKE '%@chatroom' AND r.username NOT LIKE '%@im.chatroom' AND r.username NOT LIKE 'gh!_%' ESCAPE '!' " +
                "AND r.username NOT IN ('filehelper','fmessage','tmessage','qqmail','weixin','floatbottle','medianote','medianote@chatroom','newsapp','masssend','feedsapp','blogapp') " +
                "AND ((r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2)) AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0)) " +
                "OR r.username LIKE '%@openim' OR LOWER(COALESCE(r.username,'')) LIKE '%clawbot%' OR LOWER(COALESCE(r.alias,'')) LIKE '%clawbot%' " +
                "OR LOWER(COALESCE(r.conRemark,'')) LIKE '%clawbot%' OR LOWER(COALESCE(r.nickname,'')) LIKE '%clawbot%')"
        val fields =
            "COALESCE(r.username,c.username),substr(CASE WHEN r.conRemark<>'' THEN r.conRemark ELSE r.nickname END,1,257),substr(r.nickname,1,257),substr(r.alias,1,257)," +
                "substr(r.contactLabelIds,1,4097),CASE WHEN $friend THEN 1 ELSE 0 END,CASE WHEN r.username LIKE 'gh!_%' ESCAPE '!' OR r.verifyFlag!=0 THEN 1 ELSE 0 END," +
                "substr((SELECT CASE WHEN i.reserved1<>'' THEN i.reserved1 ELSE i.reserved2 END FROM img_flag i WHERE i.username=r.username LIMIT 1),1,4097)"
        fun add(cursor: Cursor) {
            val id = cursor.getString(0).orEmpty()
            if (
                id.isBlank() ||
                    id.startsWith("wxid_hchat_group_") ||
                    id.startsWith("hchat_conv_group:") ||
                    id in EXCLUDED
            )
                return
            require(id.length <= 512 && result.size < 20000)
            val name = cursor.getString(1).orEmpty().ifBlank { id }.take(256)
            val tags =
                cursor
                    .getString(4)
                    .orEmpty()
                    .split(',')
                    .mapNotNull { labels[it.trim()] }
                    .distinct()
                    .take(32)
                    .joinToString("\u001f")
            val aliases =
                listOf(cursor.getString(2).orEmpty(), cursor.getString(3).orEmpty(), id)
                    .joinToString("\u001f")
            val avatar = cursor.getString(7).orEmpty().take(4096)
            chars += id.length + name.length + tags.length + aliases.length + avatar.length
            require(chars <= 2 * 1024 * 1024)
            result[id] =
                Bundle().apply {
                    putString("id", id)
                    putString("name", name)
                    putString("avatar", avatar)
                    putString("labels", tags)
                    putString("aliases", aliases)
                    putString("friend", if (cursor.getInt(5) != 0) "1" else "0")
                    putString("official", if (cursor.getInt(6) != 0) "1" else "0")
                }
        }
        rows(
            "SELECT $fields FROM (SELECT username FROM rconversation WHERE username!='' ORDER BY conversationTime DESC LIMIT 10000) c " +
                "LEFT JOIN rcontact r ON r.username=c.username WHERE r.username IS NOT NULL OR c.username='filehelper'",
            action = ::add,
        )
        for (batch in selected.filterNot { it in result }.chunked(128)) {
            rows(
                "SELECT ${fields.replace("COALESCE(r.username,c.username)", "r.username")} FROM rcontact r WHERE username IN (${batch.joinToString(",") { "?" }})",
                batch.toTypedArray(),
                ::add,
            )
        }
        return result.values.toList()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        snapshot = null
        directory?.close()
        directory = null
        worker.close()
        tasks.close()
    }

    companion object {
        private val EXCLUDED =
            setOf(
                "message_fold",
                "conversationboxservice",
                "officialaccounts",
                "appbrand_notify_message",
                "notifymessage",
                "qmessage",
                "floatbottle",
            )
    }
}
