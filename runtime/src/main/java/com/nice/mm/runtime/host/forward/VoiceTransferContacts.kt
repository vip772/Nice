package com.nice.mm.runtime.host.forward

import com.nice.mm.runtime.config.ContactDirectoryProtocol as C
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.groupbar.GroupBarServices
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Source picker metadata stays on the explicit operation worker and never enters persistent state. */
internal object VoiceTransferContacts {
    class Snapshot(val contacts: List<ForwardContact>, val metadata: List<String>) {
        // Build the bounded page columns on the explicit picker worker, not the host UI thread.
        val labels = contacts.map { it.name to it.id }
        val groups = contacts.map { it.group }
        val avatars = contacts.map { it.avatar }
    }

    fun load(host: ForwardHost, directory: ForwardContacts): Snapshot {
        HostEnvironment.requireWorker()
        val rows = directory.load(false, true)
        // Reuse directory identities so query metadata does not retain another full ID set.
        val identities = rows.associate { it.id to it.id }
        val recent = LinkedHashMap<String, Int>()
        host.query("SELECT username FROM rconversation WHERE username<>'' ORDER BY conversationTime DESC LIMIT 10000", emptyArray())?.use {
            while (it.moveToNext()) {
                check(host.sameAccount() && !Thread.currentThread().isInterrupted)
                val id = identities[it.getString(0)] ?: continue
                recent.putIfAbsent(id, recent.size)
            }
        }
        val aliases = HashMap<String, List<String>>()
        var aliasChars = 0
        val backupAvatars = HashMap<String, String>()
        var backupChars = 0
        for (offset in rows.indices step 128) {
            val ids = rows.subList(offset, minOf(offset + 128, rows.size)).map { it.id }
            val query = "SELECT username,substr(conRemark,1,256),substr(nickname,1,256),substr(alias,1,256) FROM rcontact WHERE username IN (${ids.joinToString(",") { "?" }})"
            host.query(query, ids.toTypedArray())?.use {
                while (it.moveToNext()) {
                    check(host.sameAccount() && !Thread.currentThread().isInterrupted)
                    val id = identities[it.getString(0)] ?: error("Unknown voice picker contact")
                    check(id in ids)
                    val names = (1..3).map { index -> it.getString(index).orEmpty() }.filter(String::isNotBlank).distinct()
                    check(names.all { name -> name.length <= C.MAX_ALIAS_CHARS })
                    aliasChars += names.sumOf(String::length)
                    check(aliasChars <= C.MAX_TOTAL_CHARS) { "Voice picker alias capacity" }
                    aliases[id] = names
                }
            }
            // Keep the source's second avatar URL; optional image storage must not block selection.
            try {
                host.query("SELECT username,substr(reserved2,1,4096) FROM img_flag WHERE username IN (${ids.joinToString(",") { "?" }}) LIMIT 128",
                    ids.toTypedArray())?.use {
                    while (it.moveToNext()) {
                        check(host.sameAccount() && !Thread.currentThread().isInterrupted)
                        val id = identities[it.getString(0)] ?: continue
                        val stored = it.getString(1).orEmpty()
                        val url = if (stored.startsWith("http://")) "https://" + stored.removePrefix("http://") else stored
                        if (id in ids && url.startsWith("https://") && url.length <= C.MAX_AVATAR_CHARS &&
                            backupChars + url.length <= MAX_BACKUP_AVATAR_CHARS) {
                            backupAvatars[id] = url
                            backupChars += url.length
                        }
                    }
                }
            } catch (error: Exception) {
                check(host.sameAccount() && !Thread.currentThread().isInterrupted)
                host.context.report(error)
            }
        }
        // Optional Nice groups contribute only a read-only snapshot; no group Hook is installed here.
        val groups = GroupBarServices.current()?.takeIf { it.isActive() }?.groups.orEmpty()
            .filter { it.enabled && !it.fixed }
        val sorted = rows.sortedWith(compareBy<ForwardContact> { recent[it.id] ?: Int.MAX_VALUE }
            .thenBy { it.group }.thenBy { it.name.lowercase(Locale.US) })
        var metadataChars = 0
        val metadata = sorted.map { row ->
            JSONObject().put("aliases", JSONArray(aliases[row.id].orEmpty()))
                .put("labels", JSONArray(row.labels))
                .put("backupAvatar", backupAvatars[row.id].orEmpty())
                .put("groups", JSONArray(groups.filter { row.id in it.members }.map { it.name }))
                .toString().also {
                    check(it.length <= MAX_ROW_CHARS)
                    metadataChars += it.length
                    check(metadataChars <= C.MAX_TOTAL_CHARS) { "Voice picker metadata capacity" }
                }
        }
        return Snapshot(sorted, metadata)
    }
    const val MAX_ROW_CHARS = 40 * 1024
    private const val MAX_BACKUP_AVATAR_CHARS = 512 * 1024
}
