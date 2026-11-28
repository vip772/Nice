package com.nice.mm.runtime.host.chatrecord

import android.content.ContentValues
import android.database.Cursor
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.MethodDescriptor
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.WeChatMessage
import com.nice.mm.runtime.platform.MessageStorage

/** Account-generation-bound worker access. No database object, cursor or message is globally cached. */
internal class ChatRecordStore(private val feature: FeatureContext, loader: ClassLoader) {
    private val directory = feature.capability(HostDomains.DIRECTORY).get()
    val account: String = directory.account().also { if (it.isBlank()) throw HostNotReadyException() }
    private val database = directory.databaseIdentity()
    private val query = HostReflection.findMethod(database.javaClass, "B", String::class.java, Array<String>::class.java)
    private val messages = MessageStorage(loader)
    private val partition = MethodDescriptor.resolve("Lcom/tencent/mm/storage/f9;->Za(Ljava/lang/String;)Ljava/lang/String;", loader)
    private val lookup = MethodDescriptor.resolve("Lcom/tencent/mm/storage/f9;->O3(Ljava/lang/String;J)Lcom/tencent/mm/storage/e9;", loader)
    private val save = MethodDescriptor.resolve("Lcom/tencent/mm/storage/f9;->Ic(JLcom/tencent/mm/storage/e9;)I", loader)
    private val contentField = HostReflection.findField(lookup.returnType, "field_content")
    private val idField = HostReflection.findField(lookup.returnType, "field_msgId")
    private val talkerField = HostReflection.findField(lookup.returnType, "field_talker")
    private var tableSnapshot: List<String>? = null

    fun requireCurrent() {
        HostEnvironment.requireWorker()
        check(feature.isActive && !Thread.currentThread().isInterrupted)
        if (directory.databaseIdentity() !== database || directory.account() != account) {
            feature.requestReinstallation()
            throw HostNotReadyException()
        }
    }
    fun <T> read(sql: String, args: Array<String> = emptyArray(), consume: (Cursor) -> T): T {
        requireCurrent()
        val cursor = HostReflection.invoke(query, database, sql, args) as? Cursor ?: throw HostNotReadyException()
        return cursor.use { consume(it).also { requireCurrent() } }
    }
    fun tables(refresh: Boolean = false): List<String> {
        if (!refresh) tableSnapshot?.let { return it }
        val names = read("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'") { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0).orEmpty()
                    val lower = name.lowercase(java.util.Locale.US)
                    if (lower == "message" || lower.startsWith("message_") || lower.endsWith("_message")) {
                        check(size < 1024) { "Message table capacity" }
                        require(TABLE.matches(name))
                        add(name)
                    }
                }
            }
        }
        val compatible = names.filter { name ->
            read("PRAGMA table_info(\"$name\")") { cursor ->
                val columns = HashSet<String>()
                while (cursor.moveToNext()) { check(columns.size < 256); columns.add(cursor.getString(1)) }
                columns.containsAll(COLUMNS.split(','))
            }
        }
        if (compatible.isEmpty()) throw HostNotReadyException()
        tableSnapshot = compatible
        return compatible
    }
    fun message(id: Long): WeChatMessage? {
        if (id <= 0L) return null
        for (table in tables()) {
            val found = read("SELECT $COLUMNS FROM \"$table\" WHERE msgId=? LIMIT 1", arrayOf(id.toString())) {
                if (it.moveToFirst()) decode(it) else null
            }
            if (found != null) return found
        }
        // Native may create a new conversation partition after installation.
        return find("msgId=?", arrayOf(id.toString()), true)
    }
    fun byServerId(talker: String, id: Long): WeChatMessage? = find("msgSvrId=? AND talker=?", arrayOf(id.toString(), talker))
    fun byServerId(id: Long): WeChatMessage? = find("msgSvrId=?", arrayOf(id.toString()))
    private fun find(where: String, args: Array<String>, refresh: Boolean = false): WeChatMessage? {
        for (table in tables(refresh)) {
            val found = read("SELECT $COLUMNS FROM \"$table\" WHERE $where LIMIT 1", args) {
                if (it.moveToFirst()) decode(it) else null
            }
            if (found != null) return found
        }
        return null
    }
    fun latest(talker: String): WeChatMessage? {
        val table = messageTableForTalker(talker)
        return read("SELECT $COLUMNS FROM \"$table\" WHERE talker=? ORDER BY createTime DESC,msgId DESC LIMIT 1", arrayOf(talker)) {
            if (it.moveToFirst()) decode(it) else null
        }
    }
    fun messageTableForTalker(talker: String): String {
        requireCurrent()
        val table = HostReflection.invoke(partition, messages.get(), talker) as? String ?: throw HostNotReadyException()
        require(TABLE.matches(table))
        return table
    }
    fun outgoing(start: Long, end: Long, consume: (WeChatMessage) -> Unit) {
        for (table in tables(true)) read("SELECT $COLUMNS FROM \"$table\" WHERE isSend=1 AND ((createTime>=? AND createTime<?) OR (createTime>=? AND createTime<?))", arrayOf(start.toString(), end.toString(), ((start + 999) / 1000).toString(), ((end + 999) / 1000).toString())) { cursor ->
            while (cursor.moveToNext()) { requireCurrent(); consume(decode(cursor)) }
        }
    }
    fun update(table: String, values: ContentValues, where: String, args: Array<String>): Int {
        requireCurrent(); require(TABLE.matches(table))
        val writer = directory.writeDatabaseIdentity()
        val update = HostReflection.findMethod(writer.javaClass, "updateWithOnConflict", String::class.java,
            ContentValues::class.java, String::class.java, Array<String>::class.java, Int::class.javaPrimitiveType!!)
        return (HostReflection.invoke(update, writer, table, values, where, args, 0) as Number).toInt()
    }
    fun report(failure: Throwable) = feature.report(failure)
    fun updateNativeMessageContent(expected: WeChatMessage, content: String, source: Any?): Boolean {
        requireCurrent()
        val id = expected.msgId
        val row = message(id) ?: return false
        if (row.talker != expected.talker || row.type != expected.type || row.content != expected.content) return false
        val native = source?.takeIf { lookup.returnType.isInstance(it) &&
            (idField.get(it) as? Number)?.toLong() == id && talkerField.get(it) == row.talker && contentField.get(it) == row.content }
            ?: row.msgSvrId.takeIf { it > 0 }?.let { HostReflection.invoke(lookup, messages.get(), row.talker, it) }
            ?: return false
        if ((idField.get(native) as? Number)?.toLong() != id || talkerField.get(native) != row.talker ||
            contentField.get(native) != row.content) return false
        val previous = contentField.get(native)
        contentField.set(native, content)
        try {
            requireCurrent()
            if ((HostReflection.invoke(save, messages.get(), id, native) as? Number)?.toInt()?.let { it > 0 } == true) return true
        } catch (failure: Exception) {
            feature.report(failure)
        }
        contentField.set(native, previous)
        return false
    }
    private fun decode(cursor: Cursor): WeChatMessage {
        val content = cursor.getString(6).orEmpty()
        val talker = cursor.getString(5).orEmpty()
        check(content.length <= MAX_CONTENT && talker.length <= 512) { "Message text capacity" }
        return WeChatMessage(cursor.getLong(0), cursor.getLong(1), cursor.getInt(2), 0, cursor.getInt(3),
            cursor.getLong(4), talker, content, "", "", "", 0, "", account)
    }
    companion object {
        const val MAX_CONTENT = 512 * 1024
        private const val COLUMNS = "msgId,msgSvrId,type,isSend,createTime,talker,content"
        private val TABLE = Regex("[A-Za-z0-9_]{1,128}")
    }
}
