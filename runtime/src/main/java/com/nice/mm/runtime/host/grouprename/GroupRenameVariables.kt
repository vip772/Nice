package com.nice.mm.runtime.host.grouprename

import android.app.Application
import com.nice.mm.core.config.ConfigCodec
import com.nice.mm.core.feature.GroupRealNameTailSettings as Tail
import com.nice.mm.core.grouprename.GroupRenameMonitor
import com.nice.mm.core.realtail.GroupRealNameTailRules
import com.nice.mm.core.realtail.GroupRealNameTailStore
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.realtail.RealNameTailPersistence
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Same source values; optional real-name data is read-only and never enables another feature. */
internal class GroupRenameVariables(
    private val application: Application,
    private val rooms: GroupRenameDirectory,
    private val directory: HostDirectory,
) {
    fun values(room: String, rename: GroupRenameMonitor.Rename, sources: List<String>): Map<String, String> {
        val contact = rooms.contact(rename.memberId())
        val needTail = sources.any { "%realNameTail%" in it }
        val needGender = sources.any { "%gender%" in it }
        var tail = ""
        var gender = when (contact.gender) { 1 -> "男"; 2 -> "女"; else -> "" }
        if (needTail || needGender) {
            val reply = application.contentResolver.call(ConfigStore.URI, "snapshot", null, null)
            check(reply?.getBoolean("ok") == true) { "Rename dependent settings unavailable" }
            val configuration = ConfigCodec.decode(ConfigStore.SCHEMA, requireNotNull(reply?.getByteArray("config")), true)
            if (needGender) {
                val key = when (contact.gender) { 1 -> Tail.GENDER_MALE_TEXT; 2 -> Tail.GENDER_FEMALE_TEXT; else -> Tail.GENDER_UNKNOWN_TEXT }
                gender = configuration[key.id()] as? String ?: key.defaultValue()
            }
            if (needTail) {
                val store = GroupRealNameTailStore()
                try {
                    RealNameTailPersistence(application, rooms.account).restore(store)
                    val raw = store.cachedTail(rename.memberId())
                    tail = GroupRealNameTailRules.displayTail(raw,
                        configuration[Tail.GLOBAL_PREFIX_ENABLED.id()] == true,
                        configuration[Tail.GLOBAL_PREFIX.id()] as? String ?: "")
                } finally { store.clear() }
            }
        }
        return linkedMapOf(
            "%userName%" to contact.name,
            "%groupNickname%" to rename.newName().ifBlank { contact.name },
            "%oldGroupNickname%" to rename.oldName().ifBlank { contact.name },
            "%newGroupNickname%" to rename.newName().ifBlank { contact.name },
            "%userWxid%" to rename.memberId(), "%realNameTail%" to tail,
            "%gender%" to gender, "%region%" to contact.region,
            "%groupName%" to directory.groupTitle(room).ifBlank { room },
            "%time%" to SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()),
        )
    }
    fun mentionName(room: String, member: String): String {
        if (member == "notify@all") return "所有人"
        val native = rooms.snapshot(room)?.names()?.get(member).orEmpty()
        val contact = if (native.isBlank()) rooms.contact(member) else null
        return native.ifBlank { contact?.name.orEmpty() }.ifBlank { contact?.alias.orEmpty() }.ifBlank { member }
            .replace('\n', ' ').replace('\r', ' ').trim().ifBlank { member }
    }
}
