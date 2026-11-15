package com.nice.mm.runtime.host.sidepanel

import android.content.ContentValues
import android.database.Cursor
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import java.util.IdentityHashMap

/** Source shortcut's native unread operation, with bounded storage discovery on its worker. */
internal class PanelMarkRead(private val owner: PanelServices) {
    private val method =
        owner.feature
            .capability(HostDomains.DEX)
            .get()
            .locate(
                DexQuery(
                    "side.native.mark_read",
                    1,
                    listOf("updateUnreadByTalker %s", "unReadMuteCount", "atCount"),
                    "",
                    "boolean",
                    listOf("java.lang.String"),
                    0,
                ),
                null,
            )
    private val messages =
        com.nice.mm.runtime.platform.MessageStorage(owner.application.classLoader)
    private val partition =
        HostReflection.findMethod(
            Class.forName("com.tencent.mm.storage.f9", false, owner.application.classLoader),
            "Za",
            String::class.java,
        )
    private val root =
        HostReflection.findMethod(
            Class.forName("gp0.j1", false, owner.application.classLoader),
            "x",
        )
    private var storage: java.lang.ref.WeakReference<Any>? = null

    private fun rows(sql: String, args: Array<String> = emptyArray()): List<Map<String, String>> {
        val database = owner.directory.databaseIdentity()
        val query =
            HostReflection.findMethod(
                database.javaClass,
                "B",
                String::class.java,
                Array<String>::class.java,
            )
        val result = ArrayList<Map<String, String>>()
        (HostReflection.invoke(query, database, sql, args) as? Cursor)?.use { cursor ->
            while (cursor.moveToNext()) {
                check(owner.isActive() && result.size < 4096)
                result +=
                    cursor.columnNames.associateWith { name ->
                        cursor.getString(cursor.getColumnIndexOrThrow(name)).orEmpty()
                    }
            }
        }
        return result
    }

    private fun update(
        table: String,
        values: ContentValues,
        where: String,
        args: Array<String>,
    ): Int {
        require(table.matches(Regex("[A-Za-z_][A-Za-z_0-9]{0,127}")))
        val db = owner.directory.writeDatabaseIdentity()
        val setter =
            HostReflection.findMethod(
                db.javaClass,
                "updateWithOnConflict",
                String::class.java,
                ContentValues::class.java,
                String::class.java,
                Array<String>::class.java,
                Int::class.javaPrimitiveType!!,
            )
        return (HostReflection.invoke(setter, db, table, values, where, args, 0) as Number).toInt()
    }

    private fun nativeStorage(): Any {
        storage?.get()?.takeIf(method.declaringClass::isInstance)?.let {
            return it
        }
        val queue = ArrayDeque<Any>()
        queue.add(requireNotNull(HostReflection.invoke(root, null)))
        val visited = java.util.Collections.newSetFromMap(IdentityHashMap<Any, Boolean>())
        while (queue.isNotEmpty() && visited.size < 2048) {
            val current = queue.removeFirst()
            if (!visited.add(current)) continue
            if (method.declaringClass.isInstance(current)) {
                storage = java.lang.ref.WeakReference(current)
                return current
            }
            var type: Class<*>? = current.javaClass
            while (type != null && type != Any::class.java) {
                type.declaredFields.forEach { field ->
                    if (
                        !Modifier.isStatic(field.modifiers) &&
                            !field.type.isPrimitive &&
                            field.type != String::class.java &&
                            queue.size < 2048
                    ) {
                        runCatching {
                                field.isAccessible = true
                                field.get(current)
                            }
                            .getOrNull()
                            ?.takeUnless(visited::contains)
                            ?.let(queue::addLast)
                    }
                }
                type = type.superclass
            }
        }
        error("Native unread storage unavailable")
    }

    private fun messageTable(talker: String): String {
        val table =
            HostReflection.invoke(partition, messages.get(), talker) as? String
                ?: error("Message partition unavailable")
        require(table.matches(Regex("[A-Za-z_][A-Za-z_0-9]{0,127}")))
        return table
    }

    private fun updateNativeVoice(id: Long, content: String): Boolean {
        val storage = messages.get()
        var type: Class<*>? = storage.javaClass
        val methods = ArrayList<java.lang.reflect.Method>()
        while (type != null && type != Any::class.java) {
            methods += type.declaredMethods
            type = type.superclass
        }
        val getter =
            methods.firstOrNull {
                !Modifier.isStatic(it.modifiers) &&
                    it.parameterTypes.contentEquals(arrayOf(java.lang.Long.TYPE)) &&
                    it.returnType.name == "com.tencent.mm.storage.e9"
            } ?: return false
        getter.isAccessible = true
        val message = HostReflection.invoke(getter, storage, id) ?: return false
        val setter =
            methods.firstOrNull {
                !Modifier.isStatic(it.modifiers) &&
                    it.returnType == Integer.TYPE &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == java.lang.Long.TYPE &&
                    it.parameterTypes[1].isInstance(message)
            } ?: return false
        setter.isAccessible = true
        val field = HostReflection.findField(message.javaClass, "field_content")
        val original = field.get(message)
        field.set(message, content)
        return try {
            ((HostReflection.invoke(setter, storage, id, message) as? Number)?.toInt() ?: 0) > 0
        } finally {
            field.set(message, original)
        }
    }

    fun clear() {
        val storage = nativeStorage()
        val targets =
            rows(
                "SELECT username,unReadCount,unReadMuteCount,atCount,hbMarkRed,attrflag,msgType,isSend,content FROM rconversation WHERE " +
                    "IFNULL(unReadCount,0)>0 OR IFNULL(unReadMuteCount,0)>0 OR IFNULL(atCount,0)>0 OR IFNULL(hbMarkRed,0)>0 OR " +
                    "(IFNULL(attrflag,0)&17825792)!=0 OR ((CAST(IFNULL(msgType,'0') AS INTEGER)&65535)=34 AND IFNULL(isSend,0)=0)"
            )
        var failures = 0
        for (target in targets.distinctBy { it["username"] }) {
            check(owner.isActive())
            val id = target["username"].orEmpty()
            if (id.isBlank()) continue
            val flags = target["attrflag"]?.toIntOrNull() ?: 0
            val values = ContentValues()
            if ((target["hbMarkRed"]?.toIntOrNull() ?: 0) > 0) values.put("hbMarkRed", 0)
            if (flags and 0x01000000 != 0) values.put("attrflag", flags and 0x01000000.inv())
            if (
                values.size() > 0 && update("rconversation", values, "username=?", arrayOf(id)) <= 0
            )
                failures++
            val content = target["content"].orEmpty()
            if (
                (target["msgType"]?.toIntOrNull() ?: 0) and 65535 == 34 && target["isSend"] == "0"
            ) {
                val played = playedVoiceContent(content)
                if (played != null) {
                    // The source falls back to the message table with an original-content
                    // predicate.
                    val table = messageTable(id)
                    val recent =
                        rows(
                            "SELECT msgId,content FROM \"$table\" WHERE talker=? AND (type&65535)=34 AND isSend=0 ORDER BY createTime DESC LIMIT 8",
                            arrayOf(id),
                        )
                    val voice =
                        recent.firstOrNull { it["content"] == content }
                            ?: recent.firstOrNull()?.takeIf {
                                playedVoiceContent(it["content"].orEmpty()) != null
                            }
                    if (voice != null) {
                        val patch = ContentValues().apply { put("content", played) }
                        if (
                            runCatching {
                                    updateNativeVoice(voice.getValue("msgId").toLong(), played)
                                }
                                .getOrDefault(false) ||
                                update(
                                    table,
                                    patch,
                                    "msgId=? AND content=?",
                                    arrayOf(voice.getValue("msgId"), voice.getValue("content")),
                                ) > 0
                        )
                            update(
                                "rconversation",
                                patch,
                                "username=? AND content=?",
                                arrayOf(id, content),
                            )
                        else failures++
                    } else failures++
                }
            }
            if (HostReflection.invoke(method, storage, id) != true) failures++
        }
        if (failures > 0) error("Unread operations incomplete")
        (owner.application.getSystemService(android.content.Context.NOTIFICATION_SERVICE)
                as? android.app.NotificationManager)
            ?.cancelAll()
        owner.main.post {
            android.widget.Toast.makeText(
                    owner.application,
                    if (targets.isEmpty()) "没有未读会话" else "已清空未读",
                    android.widget.Toast.LENGTH_SHORT,
                )
                .show()
        }
    }

    companion object {
        internal fun playedVoiceContent(content: String): String? {
            if (content.isEmpty()) return null
            val ending =
                when {
                    content.endsWith("\r\n") -> "\r\n"
                    content.endsWith("\n") -> "\n"
                    else -> ""
                }
            val body = if (ending.isNotEmpty()) content.dropLast(ending.length) else content
            val end = if (body.endsWith(':')) body.length - 1 else body.length
            val start = body.lastIndexOf(':', end - 1) + 1
            if (start <= 0 || body.substring(start, end) != "0") return null
            val durationEnd = start - 1
            val durationStart = body.lastIndexOf(':', durationEnd - 1) + 1
            if (
                durationStart >= durationEnd ||
                    body.substring(durationStart, durationEnd).toLongOrNull() == null
            )
                return null
            return body.substring(0, start) + "1" + body.substring(end) + ending
        }
    }
}
