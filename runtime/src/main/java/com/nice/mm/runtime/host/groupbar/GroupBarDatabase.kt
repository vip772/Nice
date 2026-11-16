package com.nice.mm.runtime.host.groupbar

import android.content.ContentValues
import android.database.Cursor
import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Modifier

/** Query transformation is inert outside the native homepage loader's synchronous scope. */
internal class GroupBarDatabase(private val owner: GroupBarServices) {
    fun install(transform: (String) -> String, changed: () -> Unit) {
        var queries = 0
        var writes = 0
        for (name in BACKENDS) {
            val type =
                runCatching { Class.forName(name, false, owner.hostClassLoader()) }.getOrNull()
                    ?: continue
            for (method in type.declaredMethods) {
                if (Modifier.isStatic(method.modifiers) || Modifier.isAbstract(method.modifiers))
                    continue
                val params = method.parameterTypes
                if (
                    method.name in setOf("rawQuery", "rawQueryWithFactory") &&
                        Cursor::class.java.isAssignableFrom(method.returnType)
                ) {
                    val sql = params.indexOfFirst { it == String::class.java }
                    if (sql < 0) continue
                    check(++queries <= 24) { "Homepage native query target capacity" }
                    method.isAccessible = true
                    owner.feature.modify(method) { call ->
                        val original = call.argument(sql) as? String
                        if (original != null) {
                            val rewritten = transform(original)
                            if (rewritten != original) call.argument(sql, rewritten)
                        }
                        call.proceed()
                    }
                }
                val expected =
                    when (method.name) {
                        "insertWithOnConflict" ->
                            arrayOf(
                                String::class.java,
                                String::class.java,
                                ContentValues::class.java,
                                Int::class.javaPrimitiveType!!,
                            )
                        "updateWithOnConflict" ->
                            arrayOf(
                                String::class.java,
                                ContentValues::class.java,
                                String::class.java,
                                Array<String>::class.java,
                                Int::class.javaPrimitiveType!!,
                            )
                        "delete" ->
                            arrayOf(
                                String::class.java,
                                String::class.java,
                                Array<String>::class.java,
                            )
                        else -> continue
                    }
                val result =
                    if (method.name == "insertWithOnConflict") Long::class.javaPrimitiveType
                    else Int::class.javaPrimitiveType
                if (!params.contentEquals(expected) || method.returnType != result) continue
                check(++writes <= 9) { "Homepage database change target capacity" }
                owner.feature.after(method) { call ->
                    if (
                        (call.argument(0) as? String)?.equals("rconversation", true) == true &&
                            owner.contacts.observes(call.receiver()) &&
                            (call.result() as? Number)?.toLong()?.let {
                                it >= if (method.name == "insertWithOnConflict") 0 else 1
                            } == true
                    )
                        changed()
                }
            }
        }
        check(queries > 0 && writes > 0) { "Homepage database entry unavailable" }
    }

    companion object {
        val BACKENDS =
            listOf(
                "com.tencent.wcdb.database.SQLiteDatabase",
                "com.tencent.wcdb.compat.SQLiteDatabase",
                "android.database.sqlite.SQLiteDatabase",
            )
    }
}

/**
 * Exact source friendship and official-account predicates; no names or message content retained.
 */
internal class GroupBarContacts(private val owner: GroupBarServices) {
    private val directory = owner.directory
    private val wrapper = java.lang.ref.WeakReference(directory.databaseIdentity())
    private val writes = java.lang.ref.WeakReference(directory.writeDatabaseIdentity())
    private val account = directory.account()
    private val core =
        java.lang.ref.WeakReference(
            writes.get()?.let { db ->
                if (db.javaClass.name == "com.tencent.wcdb.compat.SQLiteDatabase")
                    HostReflection.findField(db.javaClass, "mDB").get(db)
                else db
            }
        )
    private val query =
        HostReflection.findMethod(
            requireNotNull(wrapper.get()).javaClass,
            "B",
            String::class.java,
            Array<String>::class.java,
        )
    private val snapshots = owner.feature.cache<String, Pair<Set<String>, Set<String>>>()

    init {
        if (account.isBlank() || writes.get() == null || core.get() == null)
            throw com.nice.mm.core.host.HostNotReadyException()
        if (!sameAccount()) throw IllegalStateException("Pinned group account changed during installation")
    }

    fun observes(value: Any?) =
        owner.isActive() && value != null && (value === writes.get() || value === core.get())

    fun sameAccount(): Boolean =
        wrapper.get() === directory.databaseIdentity() &&
            writes.get() === directory.writeDatabaseIdentity() &&
            account == directory.account()

    fun load(): Pair<Set<String>, Set<String>> {
        check(owner.isActive())
        if (!sameAccount()) {
            owner.feature.requestReinstallation()
            error("Pinned group account changed")
        }
        snapshots.get("contacts")?.let {
            return it
        }
        fun ids(condition: String): Set<String> {
            val values = linkedSetOf<String>()
            var chars = 0
            val db = requireNotNull(wrapper.get())
            (HostReflection.invoke(
                    query,
                    db,
                    "SELECT username FROM rcontact r WHERE $condition",
                    emptyArray<String>(),
                ) as? Cursor)
                ?.use { cursor ->
                    while (cursor.moveToNext()) {
                        check(owner.isActive())
                        val id = cursor.getString(0) ?: continue
                        require(
                            id.length <= 512 &&
                                values.size < 20000 &&
                                chars + id.length <= 512 * 1024
                        ) {
                            "Pinned contact capacity"
                        }
                        values.add(id)
                        chars += id.length
                    }
                } ?: error("Pinned contacts unavailable")
            return values
        }
        val friends =
            ids(
                "((r.verifyFlag=0 AND r.username NOT LIKE '%@chatroom' AND r.username NOT LIKE '%@im.chatroom' " +
                    "AND r.username NOT LIKE 'gh!_%' ESCAPE '!' AND r.username NOT IN " +
                    "('filehelper','fmessage','tmessage','qqmail','weixin','floatbottle','medianote','medianote@chatroom','newsapp','masssend','feedsapp','blogapp') " +
                    "AND ((r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2)) AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0)) " +
                    "OR r.username LIKE '%@openim' OR LOWER(COALESCE(r.username,'')) LIKE '%clawbot%' OR LOWER(COALESCE(r.alias,'')) LIKE '%clawbot%' " +
                    "OR LOWER(COALESCE(r.conRemark,'')) LIKE '%clawbot%' OR LOWER(COALESCE(r.nickname,'')) LIKE '%clawbot%')"
            )
        val officials =
            ids(
                "r.username LIKE 'gh!_%' ESCAPE '!' OR (r.verifyFlag IS NOT NULL AND r.verifyFlag!=0)"
            )
        val result = friends to officials
        snapshots.put(
            "contacts",
            result,
            (friends + officials).sumOf { it.length.toLong() * 2 + 96 },
        )
        return result
    }
}
