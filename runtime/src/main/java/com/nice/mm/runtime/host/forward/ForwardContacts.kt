package com.nice.mm.runtime.host.forward

import android.os.SystemClock
import com.nice.mm.runtime.host.HostEnvironment

internal data class ForwardContact(val id: String, val name: String, val group: Boolean, val official: Boolean = false,
    val labels: List<String> = emptyList())

/** Read on explicit picker open, bounded rows/text, short-lived cache; never from row/menu hooks. */
internal class ForwardContacts(private val host: ForwardHost) : AutoCloseable {
    private var values: List<ForwardContact>? = null
    private var expires = 0L
    @Synchronized fun cached(friendsOnly: Boolean): List<ForwardContact>? = values
        ?.takeIf { host.context.isActive() && SystemClock.elapsedRealtime() < expires }
        ?.filter { !friendsOnly || !it.group && !it.official }
    fun load(friendsOnly: Boolean): List<ForwardContact> {
        HostEnvironment.requireWorker()
        check(host.sameAccount())
        val labels = HashMap<String,String>()
        host.query("SELECT labelID,substr(labelName,1,129) FROM ContactLabel LIMIT 513", emptyArray())?.use { cursor ->
            while (cursor.moveToNext()) {
                check(labels.size < 512) { "Forward label capacity" }
                val name = cursor.getString(1).orEmpty()
                check(name.length <= 128) { "Forward label text capacity" }
                labels[cursor.getString(0)] = name
            }
        }
        val list = ArrayList<ForwardContact>()
        var chars = 0
        val sql = "SELECT substr(username,1,513),substr(CASE WHEN conRemark<>'' THEN conRemark ELSE nickname END,1,257),substr(contactLabelIds,1,4097) FROM rcontact WHERE ((type & 1)<>0 OR username IN (SELECT chatroomname FROM chatroom)) AND username NOT IN ('weixin','newsapp','fmessage','medianote','floatbottle') ORDER BY username LIMIT 4097"
        host.query(sql, emptyArray())?.use { cursor ->
            while(cursor.moveToNext()) {
                check(host.context.isActive() && list.size < 4096) { "Forward contact capacity" }
                val id = cursor.getString(0).orEmpty()
                val name = cursor.getString(1).orEmpty().ifBlank { id }
                val ids = cursor.getString(2).orEmpty()
                check(id.length <= 512 && name.length <= 256 && ids.length <= 4096)
                if(id.isBlank()) continue
                val tags = ids.split(',').mapNotNull(labels::get).distinct().take(32)
                chars += id.length + name.length + tags.sumOf { it.length }
                check(chars <= 1024*1024) { "Forward contact text capacity" }
                list.add(ForwardContact(id,name,id.endsWith("@chatroom") || id.endsWith("@im.chatroom"),id.startsWith("gh_"),tags))
            }
        }
        check(host.sameAccount())
        synchronized(this) {
            check(host.context.isActive() && host.sameAccount())
            values=list; expires=SystemClock.elapsedRealtime()+60_000
        }
        return list.filter { !friendsOnly || !it.group && !it.official }
    }
    @Synchronized override fun close() { values=null; expires=0 }
}