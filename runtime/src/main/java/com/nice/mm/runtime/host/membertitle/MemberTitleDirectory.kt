package com.nice.mm.runtime.host.membertitle

import android.database.Cursor
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.membertitle.MemberTitleModel
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference

/** Worker-only reads through the selected host's directory lease; no database object escapes. */
internal class MemberTitleDirectory(private val directory: HostDirectory) {
    val account: String = directory.account()
    private val identity = WeakReference(directory.databaseIdentity())
    private val query = HostReflection.findMethod(
        requireNotNull(identity.get()).javaClass, "B", String::class.java, Array<String>::class.java,
    ).also { check(it.returnType == Cursor::class.java) }

    fun sameAccount(): Boolean {
        HostEnvironment.requireWorker()
        return identity.get() === directory.databaseIdentity() && account == directory.account()
    }

    fun roles(room: String): MemberTitleRoles {
        HostEnvironment.requireWorker()
        require(MemberTitleModel.isRoomId(room))
        val db = directory.databaseIdentity()
        check(db === identity.get()) { "Member title account replaced" }
        val sql = "SELECT substr(roomowner,1,81),CASE WHEN typeof(roomdata)='text' THEN substr(roomdata,1,524300) ELSE substr(roomdata,1,262145) END,length(roomdata) FROM chatroom WHERE chatroomname=? LIMIT 1"
        val row = HostReflection.invoke(query, db, sql, arrayOf(room)) as Cursor?
        return row.use { cursor ->
            if (cursor == null || !cursor.moveToFirst()) MemberTitleRoles("", emptySet())
            else {
                val owner = MemberTitleModel.trimWhitespace(if (cursor.isNull(0)) "" else cursor.getString(0).orEmpty())
                require(owner.length <= MemberTitleModel.MAX_MEMBER_ID_LENGTH)
                val originalLength = if (cursor.isNull(2)) 0 else cursor.getLong(2)
                require(originalLength >= 0 && originalLength <= MemberTitleRoles.MAX_BYTES * 2L + 11)
                val bytes = when {
                    cursor.isNull(1) -> null
                    cursor.getType(1) == Cursor.FIELD_TYPE_BLOB -> cursor.getBlob(1)
                    cursor.getType(1) == Cursor.FIELD_TYPE_STRING -> decodeHex(cursor.getString(1).orEmpty())
                    else -> throw IllegalArgumentException("Invalid member title roomdata type")
                }
                MemberTitleRoles.parse(owner, bytes)
            }
        }
    }

    fun displayName(room: String, member: String): String =
        directory.memberDisplayName(room, member).trim().replace(WHITESPACE, " ")
            .takeIf { it.length <= 1024 && !it.startsWith("微信用户(") && !it.startsWith("微信用户（") }
            .orEmpty()

    private fun decodeHex(value: String): ByteArray {
        require(value.length <= MemberTitleRoles.MAX_BYTES * 2 + 11)
        val text = value.trim().removePrefix("hex->").filterNot { it.isWhitespace() }
        require(text.length % 2 == 0 && text.length <= MemberTitleRoles.MAX_BYTES * 2)
        return ByteArray(text.length / 2) { index ->
            val high = Character.digit(text[index * 2], 16)
            val low = Character.digit(text[index * 2 + 1], 16)
            require(high >= 0 && low >= 0)
            ((high shl 4) or low).toByte()
        }
    }

    companion object { private val WHITESPACE = Regex("\\s+") }
}
