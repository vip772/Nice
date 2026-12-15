package com.nice.mm.runtime.host.sidepanel

import android.content.ContentValues
import android.database.Cursor
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.MethodDescriptor
import java.lang.reflect.Modifier

/** Source shortcut's native unread operation, using the registered conversation service. */
internal class PanelMarkRead(private val owner: PanelServices) {
    private val loader = owner.application.classLoader
    private val profile = owner.feature.hostProfile()
    private val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported side panel profile")
    }
    private val contract = Class.forName(if (modern) "gp3.c4" else "tn3.c4", false, loader)
    private val service =
        MethodDescriptor.resolve(
            if (modern) "Lzp0/j1;->v(Ljava/lang/Class;)Leq0/a;"
            else "Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;", loader,
        )
    private val conversationStore =
        MethodDescriptor.resolve(
            if (modern) "Lcom/tencent/mm/plugin/messenger/foundation/h2;->Hj()Lcom/tencent/mm/storage/m4;"
            else "Lcom/tencent/mm/plugin/messenger/foundation/h2;->ej()Lcom/tencent/mm/storage/l4;", loader,
        )
    private val method =
        MethodDescriptor.resolve(
            if (modern) "Lcom/tencent/mm/storage/m4;->b0(Ljava/lang/String;)Z"
            else "Lcom/tencent/mm/storage/l4;->b0(Ljava/lang/String;)Z", loader,
        )
    private val messages = com.nice.mm.runtime.platform.MessageStorage(loader, profile)
    private val partition =
        MethodDescriptor.resolve(
            if (modern) "Lcom/tencent/mm/storage/g9;->mb(Ljava/lang/String;)Ljava/lang/String;"
            else "Lcom/tencent/mm/storage/f9;->Za(Ljava/lang/String;)Ljava/lang/String;", loader,
        )
    // This build no longer declares a one-long message getter. O3 uses a sequence, not an ID.
    private val lookup = if (modern) MethodDescriptor.resolve(
        "Lcom/tencent/mm/storage/g9;->U3(Ljava/lang/String;J)Lcom/tencent/mm/storage/f9;", loader,
    ) else null
    private val save = if (modern) MethodDescriptor.resolve(
        "Lcom/tencent/mm/storage/g9;->Qd(JLcom/tencent/mm/storage/f9;)I", loader,
    ) else null
    private val messageId = lookup?.let { HostReflection.findField(it.returnType, "field_msgId") }
    private val messageContent = lookup?.let { HostReflection.findField(it.returnType, "field_content") }
    private val setContent = if (modern) MethodDescriptor.resolve(
        "Lcom/tencent/mm/storage/f9;->a1(Ljava/lang/String;)V", loader,
    ) else null
    private val contentDirty = messageContent?.let { HostReflection.findField(it.declaringClass, "o") }

    init {
        check(Modifier.isStatic(service.modifiers))
        check(listOfNotNull(conversationStore, method, partition, lookup, save, setContent).none { Modifier.isStatic(it.modifiers) })
        if (modern) {
            check(messageId?.type == java.lang.Long.TYPE && messageContent?.type == String::class.java)
            check(contentDirty?.type == java.lang.Boolean.TYPE && !Modifier.isStatic(contentDirty.modifiers))
        }
    }

    private fun requireCurrent(database: Any) {
        check(owner.isActive() && database === owner.directory.databaseIdentity()) { "Side panel account changed" }
    }

    private fun rows(database: Any, sql: String, args: Array<String> = emptyArray()): List<Map<String, String>> {
        requireCurrent(database)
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
        database: Any,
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
        requireCurrent(database)
        return (HostReflection.invoke(setter, db, table, values, where, args, 0) as Number).toInt()
    }

    private fun nativeStorage(): Any {
        check(owner.isActive())
        // The conversation store belongs to the registered messenger service, not the
        // account-storage field graph. Resolve the current service on every operation.
        val receiver =
            HostReflection.invoke(service, null, contract) ?: throw HostNotReadyException()
        return HostReflection.invoke(conversationStore, receiver) ?: throw HostNotReadyException()
    }

    private fun messageTable(talker: String): String {
        val table =
            HostReflection.invoke(partition, messages.get(), talker) as? String
                ?: error("Message partition unavailable")
        require(table.matches(Regex("[A-Za-z_][A-Za-z_0-9]{0,127}")))
        return table
    }

    private fun updateNativeVoice(database: Any, talker: String, voice: Map<String, String>, content: String): Boolean {
        val id = voice.getValue("msgId").toLong()
        val storage = messages.get()
        if (modern) {
            val serverId = voice["msgSvrId"]?.toLongOrNull()?.takeIf { it > 0 } ?: return false
            val message = HostReflection.invoke(lookup!!, storage, talker, serverId) ?: return false
            val field = messageContent!!
            val original = field.get(message)
            if (id <= 0 || messageId!!.getLong(message) != id || original != voice["content"]) return false
            // lm.d8.convertTo() only serializes content after the native setter marks it dirty.
            val dirty = contentDirty!!
            val wasDirty = dirty.getBoolean(message)
            requireCurrent(database)
            return try {
                HostReflection.invoke(setContent!!, message, content)
                if (!dirty.getBoolean(message) || field.get(message) != content) return false
                requireCurrent(database)
                (HostReflection.invoke(save!!, storage, id, message) as Number).toInt() > 0
            } finally {
                field.set(message, original)
                dirty.setBoolean(message, wasDirty)
            }
        }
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
        requireCurrent(database)
        field.set(message, content)
        return try {
            ((HostReflection.invoke(setter, storage, id, message) as? Number)?.toInt() ?: 0) > 0
        } finally {
            field.set(message, original)
        }
    }

    fun clear() {
        check(owner.isActive())
        val database = owner.directory.databaseIdentity()
        val storage = nativeStorage()
        val targets =
            rows(
                database,
                "SELECT username,unReadCount,unReadMuteCount,atCount,hbMarkRed,attrflag,msgType,isSend,content FROM rconversation WHERE " +
                    "IFNULL(unReadCount,0)>0 OR IFNULL(unReadMuteCount,0)>0 OR IFNULL(atCount,0)>0 OR IFNULL(hbMarkRed,0)>0 OR " +
                    "(IFNULL(attrflag,0)&17825792)!=0 OR ((CAST(IFNULL(msgType,'0') AS INTEGER)&65535)=34 AND IFNULL(isSend,0)=0)"
            )
        var failures = 0
        for (target in targets.distinctBy { it["username"] }) {
            requireCurrent(database)
            val id = target["username"].orEmpty()
            if (id.isBlank()) continue
            val flags = target["attrflag"]?.toIntOrNull() ?: 0
            val values = ContentValues()
            if ((target["hbMarkRed"]?.toIntOrNull() ?: 0) > 0) values.put("hbMarkRed", 0)
            if (flags and 0x01000000 != 0) values.put("attrflag", flags and 0x01000000.inv())
            if (
                values.size() > 0 && update(database, "rconversation", values, "username=?", arrayOf(id)) <= 0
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
                    val columns = if (modern) "msgId,msgSvrId,content" else "msgId,content"
                    val recent =
                        rows(
                            database,
                            "SELECT $columns FROM \"$table\" WHERE talker=? AND (type&65535)=34 AND isSend=0 ORDER BY createTime DESC LIMIT 8",
                            arrayOf(id),
                        )
                    val voice =
                        recent.firstOrNull { it["content"] == content }
                            ?: recent.firstOrNull()?.takeIf {
                                playedVoiceContent(it["content"].orEmpty()) != null
                            }
                    if (voice != null) {
                        val marked = if (modern) requireNotNull(playedVoiceContent(voice.getValue("content"))) else played
                        val patch = ContentValues().apply { put("content", marked) }
                        if (
                            runCatching {
                                    updateNativeVoice(database, id, voice, marked)
                                }
                                .getOrDefault(false) ||
                                update(
                                    database,
                                    table,
                                    patch,
                                    "msgId=? AND content=?",
                                    arrayOf(voice.getValue("msgId"), voice.getValue("content")),
                                ) > 0
                        )
                            update(
                                database,
                                "rconversation",
                                if (marked == played) patch else ContentValues().apply { put("content", played) },
                                "username=? AND content=?",
                                arrayOf(id, content),
                            )
                        else failures++
                    } else failures++
                }
            }
            requireCurrent(database)
            if (HostReflection.invoke(method, storage, id) != true) failures++
        }
        if (failures > 0) error("Unread operations incomplete")
        requireCurrent(database)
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
