package com.nice.mm.runtime.host.grouprename

import android.content.ContentValues
import android.database.Cursor
import com.nice.mm.core.grouprename.GroupRenameConfig
import com.nice.mm.core.grouprename.GroupRenameSnapshot
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.realtail.GroupRealNameTailContactProfile
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference

/** Account-scoped reads. Native values are copied as bounded scalars before leaving a success observer. */
internal class GroupRenameDirectory(private val directory: HostDirectory,
    private val profile: HostProfile = HostProfile.V8078_3180) {
    data class Change(val room: String, val membersChanged: Boolean, val dataChanged: Boolean,
        val members: String?, val names: String?, val data: Any?)
    data class Contact(val name: String, val alias: String, val gender: Int, val region: String)
    val account = directory.account().also { check(it.isNotBlank()) }
    private val identity = WeakReference(directory.databaseIdentity())
    private val writables = writeIdentities().map(::WeakReference)
    fun ownsWrite(receiver: Any?) = receiver != null && writables.any { it.get() === receiver }
    private val query = HostReflection.findMethod(requireNotNull(identity.get()).javaClass,
        "B", String::class.java, Array<String>::class.java).also { check(it.returnType == Cursor::class.java) }
    private fun writeIdentities(): List<Any> {
        val primary = directory.writeDatabaseIdentity()
        val wrapper = directory.databaseIdentity()
        val overlayWrapper = when (profile) {
            HostProfile.V8078_3180 -> "kh5.b0"
            HostProfile.V8080_3220 -> "ai5.d0"
            else -> error("Rename directory profile unsupported")
        }
        if (wrapper.javaClass.name != overlayWrapper) return listOf(primary)
        val holder = HostReflection.findField(wrapper.javaClass, "b").get(wrapper) ?: return listOf(primary)
        val overlay = HostReflection.findField(holder.javaClass, "b").get(holder)
        return if (overlay != null && overlay !== primary) listOf(primary, overlay) else listOf(primary)
    }
    fun sameAccount(): Boolean {
        if (identity.get() !== directory.databaseIdentity() || account != directory.account()) return false
        val current = writeIdentities()
        return current.size == writables.size && current.indices.all { current[it] === writables[it].get() }
    }
    private fun read(sql: String, id: String): Cursor? {
        HostEnvironment.requireWorker()
        check(sameAccount()) { "Rename account replaced" }
        return HostReflection.invoke(query, directory.databaseIdentity(), sql, arrayOf(id)) as Cursor?
    }
    fun snapshot(room: String, change: Change? = null): GroupRenameSnapshot? {
        require(GroupRenameConfig.isGroup(room))
        val sql = "SELECT substr(memberlist,1,262145),substr(displayname,1,262145)," +
            "CASE WHEN typeof(roomdata)='text' THEN substr(roomdata,1,524300) ELSE substr(roomdata,1,262145) END " +
            "FROM chatroom WHERE chatroomname=? LIMIT 1"
        return read(sql, room).use { row ->
            if (row == null || !row.moveToFirst()) return@use null
            val members = change?.members ?: if (row.isNull(0)) "" else row.getString(0).orEmpty()
            val names = change?.names ?: if (row.isNull(1)) "" else row.getString(1).orEmpty()
            val data = if (change?.dataChanged == true) decodeData(change.data) else when {
                row.isNull(2) -> null
                row.getType(2) == Cursor.FIELD_TYPE_BLOB -> row.getBlob(2)
                row.getType(2) == Cursor.FIELD_TYPE_STRING -> decodeHex(row.getString(2).orEmpty())
                else -> throw IllegalArgumentException("Rename roomdata type")
            }
            GroupRenameSnapshot.parse(members, names, data)
        }
    }
    fun contact(member: String): Contact {
        val sql = "SELECT substr(nickname,1,4097),substr(conRemark,1,4097),substr(alias,1,513),substr(lvbuff,1,262145) " +
            "FROM rcontact WHERE username=? LIMIT 1"
        return read(sql, member).use { row ->
            if (row == null || !row.moveToFirst()) return@use Contact(member, "", 0, "")
            fun text(index: Int, max: Int): String = (if (row.isNull(index)) "" else row.getString(index).orEmpty()).also {
                require(it.length <= max)
            }
            val name = text(0, 4096).ifBlank { text(1, 4096) }.ifBlank { member }
            val profile = GroupRealNameTailContactProfile.parse(if (row.isNull(3)) null else row.getBlob(3))
            Contact(name, text(2, 512), profile.gender(), profile.region().trim().replace(WHITESPACE, " "))
        }
    }
    companion object {
        private val WHITESPACE = Regex("\\s+")
        // Count before copying native arrays; hex decoding stays on the serial worker.
        fun captureWeight(room: String, values: ContentValues): Long {
            var weight = 512L + room.length * 2L
            for (key in listOf("memberlist", "displayname")) {
                val value = values.get(key) ?: continue
                require(value is String && value.length <= GroupRenameSnapshot.MAX_INPUT)
                weight += value.length * 2L
            }
            weight += when (val raw = values.get("roomdata")) {
                null -> 0L
                is ByteArray -> { require(raw.size <= GroupRenameSnapshot.MAX_INPUT); raw.size.toLong() }
                is String -> { require(raw.length <= GroupRenameSnapshot.MAX_INPUT * 2 + 11); raw.length * 2L }
                else -> throw IllegalArgumentException("Rename captured roomdata type")
            }
            return weight
        }
        fun capture(room: String, values: ContentValues): Change {
            val membersChanged = values.containsKey("memberlist")
            val dataChanged = values.containsKey("roomdata")
            fun text(key: String): String? = if (values.containsKey(key)) values.getAsString(key).orEmpty().also {
                require(it.length <= GroupRenameSnapshot.MAX_INPUT)
            } else null
            val members = text("memberlist")
            val names = text("displayname")
            val raw = values.get("roomdata")
            val data = when (raw) {
                null -> null
                is ByteArray -> raw.also { require(it.size <= GroupRenameSnapshot.MAX_INPUT) }.copyOf()
                is String -> raw
                else -> throw IllegalArgumentException("Rename captured roomdata type")
            }
            return Change(room, membersChanged, dataChanged, members, names, data)
        }
        private fun decodeData(value: Any?): ByteArray? = when (value) {
            null -> null
            is ByteArray -> value
            is String -> decodeHex(value)
            else -> throw IllegalArgumentException("Rename roomdata type")
        }
        private fun decodeHex(value: String): ByteArray {
            require(value.length <= GroupRenameSnapshot.MAX_INPUT * 2 + 11)
            val text = value.trim().removePrefix("hex->").filterNot(Char::isWhitespace)
            require(text.length % 2 == 0 && text.length <= GroupRenameSnapshot.MAX_INPUT * 2)
            return ByteArray(text.length / 2) { index ->
                val high = Character.digit(text[index * 2], 16)
                val low = Character.digit(text[index * 2 + 1], 16)
                require(high >= 0 && low >= 0)
                ((high shl 4) or low).toByte()
            }
        }
    }
}
