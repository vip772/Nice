package com.nice.mm.runtime.host.forward

import android.os.SystemClock
import com.nice.mm.runtime.config.ContactDirectoryProtocol
import com.nice.mm.runtime.host.HostEnvironment

internal data class ForwardContact(
    val id: String,
    val name: String,
    val group: Boolean,
    val official: Boolean = false,
    val labels: List<String> = emptyList(),
    val avatar: String = ""
)

/** Explicit picker reads only; bounded keyset pages and a short, account-owned snapshot. */
internal class ForwardContacts(private val host: ForwardHost) : AutoCloseable {
    private var values: List<ForwardContact>? = null
    private var expires = 0L
    private var labelsLoaded = false
    @Volatile private var closed = false

    @Synchronized
    fun cached(friendsOnly: Boolean, withLabels: Boolean = false): List<ForwardContact>? = values
        ?.takeIf { !closed && host.context.isActive() && SystemClock.elapsedRealtime() < expires && (!withLabels || labelsLoaded) }
        ?.filter { !friendsOnly || !it.group && !it.official }

    fun load(friendsOnly: Boolean, withLabels: Boolean = false): List<ForwardContact> {
        HostEnvironment.requireWorker()
        requireActive()
        // A normal friend/group picker must not depend on the optional label directory.
        val labels = if (withLabels) loadLabels() else emptyMap()
        val contacts = ArrayList<ForwardContact>()
        val labelColumn = if (withLabels) "substr(contactLabelIds,1,4097)" else "''"
        val sql = "SELECT username,substr(CASE WHEN conRemark<>'' THEN conRemark ELSE nickname END,1,257),$labelColumn " +
            "FROM rcontact WHERE username>? AND ((type & 1)<>0 OR username IN (SELECT chatroomname FROM chatroom)) " +
            "AND substr(username,1,3)<>'gh_' AND username NOT IN ('weixin','newsapp','fmessage','medianote','floatbottle') " +
            "ORDER BY username LIMIT 128"
        var after = ""
        var chars = 0
        do {
            requireActive()
            var pageSize = 0
            val cursor = checkNotNull(host.query(sql, arrayOf(after))) { "Forward contact cursor unavailable" }
            cursor.use {
                while (it.moveToNext()) {
                    check(!closed && host.context.isActive() && !Thread.currentThread().isInterrupted())
                    val id = it.getString(0).orEmpty()
                    val name = it.getString(1).orEmpty().ifBlank { id }
                    val labelIds = it.getString(2).orEmpty()
                    check(id.isNotBlank() && id.length <= ContactDirectoryProtocol.MAX_ID_CHARS && id > after) {
                        "Forward contact identity invalid"
                    }
                    check(name.length <= ContactDirectoryProtocol.MAX_NAME_CHARS && labelIds.length <= 4096) {
                        "Forward contact text capacity"
                    }
                    check(contacts.size < ContactDirectoryProtocol.MAX_CONTACTS) { "Forward contact capacity" }
                    val tags = if (withLabels) labelIds.split(',').mapNotNull { key -> labels[key.trim()] }.distinct().take(32)
                        else emptyList()
                    chars += id.length + name.length + tags.sumOf(String::length)
                    check(chars <= ContactDirectoryProtocol.MAX_TOTAL_CHARS) { "Forward contact text capacity" }
                    contacts.add(ForwardContact(id, name, id.endsWith("@chatroom") || id.endsWith("@im.chatroom"), labels = tags))
                    after = id
                    pageSize++
                }
            }
        } while (pageSize == PAGE_SIZE)
        loadAvatars(contacts)
        requireActive()
        synchronized(this) {
            check(!closed && host.context.isActive())
            values = contacts
            labelsLoaded = withLabels
            expires = SystemClock.elapsedRealtime() + CACHE_MILLIS
        }
        return contacts.filter { !friendsOnly || !it.group && !it.official }
    }

    /** Optional avatar storage cannot prevent the friend/group directory from opening. */
    private fun loadAvatars(contacts: MutableList<ForwardContact>) {
        var chars = 0
        for (offset in contacts.indices step PAGE_SIZE) {
            requireActive()
            if (chars >= MAX_AVATAR_TOTAL_CHARS) return
            val end = minOf(offset + PAGE_SIZE, contacts.size)
            val ids = (offset until end).map { contacts[it].id }
            val urls = try {
                val sql = "SELECT username,substr(CASE WHEN reserved1<>'' THEN reserved1 ELSE reserved2 END,1,4096) " +
                    "FROM img_flag WHERE username IN (${ids.joinToString(",") { "?" }}) LIMIT 128"
                host.query(sql, ids.toTypedArray())?.use { cursor ->
                    buildMap<String, String> {
                        while (cursor.moveToNext()) {
                            requireActive()
                            val id = cursor.getString(0).orEmpty()
                            val stored = cursor.getString(1).orEmpty()
                            val url = if (stored.startsWith("http://")) "https://" + stored.removePrefix("http://") else stored
                            if (id in ids && url.startsWith("https://") && url.length <= ContactDirectoryProtocol.MAX_AVATAR_CHARS) {
                                check(this.size < PAGE_SIZE) { "Forward avatar page capacity" }
                                put(id, url)
                            }
                        }
                    }
                } ?: return
            } catch (failure: Exception) {
                requireActive()
                host.context.report(failure)
                return
            }
            for (index in offset until end) {
                val url = urls[contacts[index].id].orEmpty()
                if (chars + url.length > MAX_AVATAR_TOTAL_CHARS) continue
                chars += url.length
                contacts[index] = contacts[index].copy(avatar = url)
            }
        }
    }

    private fun loadLabels(): Map<String, String> {
        val labels = HashMap<String, String>()
        val cursor = checkNotNull(host.query(
            "SELECT labelID,substr(labelName,1,129) FROM ContactLabel WHERE isTemporary=0 LIMIT 513", emptyArray()
        )) { "Forward label cursor unavailable" }
        cursor.use {
            while (it.moveToNext()) {
                check(!closed && host.context.isActive() && !Thread.currentThread().isInterrupted())
                check(labels.size < 512) { "Forward label capacity" }
                val id = it.getString(0).orEmpty()
                val name = it.getString(1).orEmpty()
                check(id.length <= 32 && name.length <= 128) { "Forward label text capacity" }
                if (id.isNotBlank() && name.isNotBlank()) labels[id] = name
            }
        }
        return labels
    }

    private fun requireActive() {
        check(!closed && host.context.isActive() && !Thread.currentThread().isInterrupted() && host.sameAccount()) {
            "Forward contact session ended"
        }
    }

    @Synchronized
    override fun close() {
        closed = true
        values = null
        labelsLoaded = false
        expires = 0L
    }

    private companion object {
        const val MAX_AVATAR_TOTAL_CHARS = 512 * 1024
        const val PAGE_SIZE = 128
        const val CACHE_MILLIS = 60_000L
    }
}
