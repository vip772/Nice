package com.nice.mm.runtime.host.home

import android.database.Cursor
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostEnvironment

/** Same source SQL and native friendship predicate, on the shared worker only. */
internal class HomeContacts(private val owner: HomeServices) {
    private val database = java.lang.ref.WeakReference(owner.directory.databaseIdentity())
    private val query = HostReflection.findMethod(requireNotNull(database.get()).javaClass, "B", String::class.java, Array<String>::class.java)
    private fun rows(sql: String, args: Array<String>, limit: Int = 200): List<List<String>> {
        HostEnvironment.requireWorker()
        check(owner.isActive())
        val current = owner.directory.databaseIdentity()
        if (current !== database.get()) { owner.feature.requestReinstallation(); error("Homepage account changed") }
        val result = ArrayList<List<String>>()
        (HostReflection.invoke(query, current, sql, args) as? Cursor)?.use { cursor ->
            while (cursor.moveToNext() && result.size < limit) {
                check(owner.isActive())
                result += (0 until cursor.columnCount).map { if (cursor.isNull(it)) "" else cursor.getString(it).take(4096) }
            }
        }
        return result
    }
    fun getRecentConversationUsernames(limit: Int) = rows(
        "SELECT username FROM rconversation WHERE username!='' ORDER BY conversationTime DESC LIMIT ?",
        arrayOf(limit.coerceIn(1, 200).toString())).map { it[0] }
    fun isGroup(id: String) = id.endsWith("@chatroom") || id.endsWith("@im.chatroom")
    fun isFriend(id: String) = rows(
        "SELECT r.username FROM rcontact r WHERE r.username=? AND r.verifyFlag=0 AND (r.type & 1)!=0 " +
            "AND (r.type & 8)=0 AND (r.type & 32)=0 AND r.username NOT LIKE '%chatroom' " +
            "AND (r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2)) LIMIT 1",
        arrayOf(id), 1).isNotEmpty()
    data class Contact(val wxId: String, val nickname: String, val remarkName: String, val type: Int,
                       val avatarUrl: String, val avatarBackupUrl: String) {
        fun displayName() = remarkName.ifBlank { nickname }.ifBlank { wxId }
    }
    fun getContactsByIds(ids: List<String>): List<Contact> {
        if (ids.isEmpty()) return emptyList()
        require(ids.size <= 8)
        val marks = ids.joinToString(",") { "?" }
        val contacts = rows("SELECT username,nickname,conRemark,type FROM rcontact WHERE username IN ($marks)", ids.toTypedArray(), 8)
        val avatars = rows("SELECT username,reserved2,reserved1 FROM img_flag WHERE username IN ($marks)", ids.toTypedArray(), 8).associateBy { it[0] }
        val byId = contacts.associateBy { it[0] }
        return ids.map { id ->
            val row = byId[id]; val avatar = avatars[id]
            Contact(id, row?.get(1).orEmpty(), row?.get(2).orEmpty(), row?.get(3)?.toIntOrNull() ?: 0,
                avatar?.get(1).orEmpty(), avatar?.get(2).orEmpty())
        }
    }
    fun getDisplayName(id: String) = owner.directory.displayName(id)
    fun getAvatarUrl(id: String, big: Boolean): String {
        val row = rows("SELECT reserved2,reserved1 FROM img_flag WHERE username=? LIMIT 1", arrayOf(id), 1).firstOrNull() ?: return ""
        return if (big) row[1].ifBlank { row[0] } else row[0].ifBlank { row[1] }
    }
}