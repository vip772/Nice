package com.nice.mm.runtime.host.quickread

import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.MethodDescriptor
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.platform.MessageStorage
import java.util.function.BooleanSupplier

/** Reads and writes only the fields touched by pl's markAllRead operation. */
internal class QuickReadOperation(
    private val feature: FeatureContext,
    private val directory: HostDirectory,
    loader: ClassLoader,
) {
    private val profile = feature.hostProfile()
    private val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported unread profile")
    }
    private val contract = Class.forName(if (modern) "gp3.c4" else "tn3.c4", false, loader)
    private val service = MethodDescriptor.resolve(
        if (modern) "Lzp0/j1;->v(Ljava/lang/Class;)Leq0/a;" else "Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;", loader)
    private val conversationStore =
        MethodDescriptor.resolve(
            if (modern) "Lcom/tencent/mm/plugin/messenger/foundation/h2;->Hj()Lcom/tencent/mm/storage/m4;"
            else "Lcom/tencent/mm/plugin/messenger/foundation/h2;->ej()Lcom/tencent/mm/storage/l4;",
            loader,
        )
    private val markRead =
        MethodDescriptor.resolve(if (modern) "Lcom/tencent/mm/storage/m4;->b0(Ljava/lang/String;)Z"
            else "Lcom/tencent/mm/storage/l4;->b0(Ljava/lang/String;)Z", loader)
    private val messages = MessageStorage(loader, profile)
    private val partition =
        MethodDescriptor.resolve(
            if (modern) "Lcom/tencent/mm/storage/g9;->mb(Ljava/lang/String;)Ljava/lang/String;"
            else "Lcom/tencent/mm/storage/f9;->Za(Ljava/lang/String;)Ljava/lang/String;",
            loader,
        )
    private val lookup =
        MethodDescriptor.resolve(
            if (modern) "Lcom/tencent/mm/storage/g9;->U3(Ljava/lang/String;J)Lcom/tencent/mm/storage/f9;"
            else "Lcom/tencent/mm/storage/f9;->O3(Ljava/lang/String;J)Lcom/tencent/mm/storage/e9;",
            loader,
        )
    private val saveMessage =
        MethodDescriptor.resolve(
            if (modern) "Lcom/tencent/mm/storage/g9;->Qd(JLcom/tencent/mm/storage/f9;)I"
            else "Lcom/tencent/mm/storage/f9;->Ic(JLcom/tencent/mm/storage/e9;)I",
            loader,
        )
    private val messageId = HostReflection.findField(lookup.returnType, "field_msgId")
    private val messageContent = HostReflection.findField(lookup.returnType, "field_content")
    // On 3220 convertTo() writes the voice marker only when the base content setter dirtied it.
    private val setContent = if (modern) MethodDescriptor.resolve(
        "Lcom/tencent/mm/storage/f9;->a1(Ljava/lang/String;)V", loader,
    ) else null
    private val contentDirty = if (modern) HostReflection.findField(messageContent.declaringClass, "o") else null

    init {
        check(java.lang.reflect.Modifier.isStatic(service.modifiers))
        check(contract.isAssignableFrom(conversationStore.declaringClass))
        for (method in listOf(conversationStore, markRead, partition, lookup, saveMessage)) {
            check(!java.lang.reflect.Modifier.isStatic(method.modifiers))
        }
        check(messageId.type == java.lang.Long.TYPE && messageContent.type == String::class.java)
        if (modern) {
            check(!java.lang.reflect.Modifier.isStatic(setContent!!.modifiers))
            check(contentDirty!!.type == java.lang.Boolean.TYPE && !java.lang.reflect.Modifier.isStatic(contentDirty.modifiers))
        }
    }

    private data class Target(
        val user: String,
        val unread: Boolean,
        val redPacket: Boolean,
        val collection: Boolean,
        val voice: String?,
    )

    private data class Voice(
        val id: Long,
        val serverId: Long,
        val original: String,
        val played: String,
    )

    /** Same source operation for a notification action; it does not depend on the drag feature switch. */
    fun markConversationRead(user: String): Boolean =
        markConversationRead(user, BooleanSupplier { true })

    fun markConversationRead(user: String, actionCurrent: BooleanSupplier): Boolean {
        HostEnvironment.requireWorker()
        require(user.isNotBlank() && user.length <= 512)
        check(actionCurrent.asBoolean) { "Notification action expired" }
        val batch = Batch(directory.databaseIdentity(), actionCurrent)
        val target = batch.target(user)
        val receiver = HostReflection.invoke(service, null, contract) ?: throw HostNotReadyException()
        val storage = HostReflection.invoke(conversationStore, receiver) ?: throw HostNotReadyException()
        val alerts = target == null || !(target.redPacket || target.collection) || batch.clearAlerts(target)
        val voice = target?.voice == null || batch.markVoice(target)
        batch.requireCurrent()
        val marked = HostReflection.invoke(markRead, storage, user) == true
        // A native read already in flight may finish after its token is superseded.
        if (!actionCurrent.asBoolean) return false
        batch.requireCurrent(checkAction = false)
        return alerts && voice && marked
    }

    fun markAllRead(context: Context): QuickReadResult {
        HostEnvironment.requireWorker()
        val batch = Batch(directory.databaseIdentity())
        val targets = batch.targets()
        if (targets.isEmpty()) return QuickReadResult(true, "没有未读会话")
        val receiver =
            HostReflection.invoke(service, null, contract) ?: throw HostNotReadyException()
        val storage =
            HostReflection.invoke(conversationStore, receiver) ?: throw HostNotReadyException()
        var changed = 0
        var failed = 0
        for (target in targets) {
            batch.requireCurrent()
            val hasAlert = target.redPacket || target.collection
            val alertsCleared =
                !hasAlert || runCatching { batch.clearAlerts(target) }.getOrDefault(false)
            val voiceMarked =
                target.voice != null && runCatching { batch.markVoice(target) }.getOrDefault(false)
            batch.requireCurrent()
            val nativeMarked = runCatching {
                HostReflection.invoke(markRead, storage, target.user) == true
            }
                .getOrDefault(false)
            if (
                (target.unread && nativeMarked) ||
                    (hasAlert && alertsCleared && nativeMarked) ||
                    voiceMarked
            )
                changed++
            if (
                (target.unread && !nativeMarked) ||
                    (hasAlert && (!alertsCleared || !nativeMarked)) ||
                    (target.voice != null && !voiceMarked)
            )
                failed++
        }
        if (changed == 0) return QuickReadResult(false, "全部已读失败")
        batch.requireCurrent()
        runCatching {
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                    ?.cancelAll()
            }
            .onFailure(feature::report)
        return QuickReadResult(
            true,
            if (failed == 0) "已读 $changed 个会话" else "已读 $changed 个会话，$failed 个提醒处理失败",
        )
    }

    private inner class Batch(
        private val database: Any,
        private val actionCurrent: BooleanSupplier = BooleanSupplier { true },
    ) {
        private val query =
            HostReflection.findMethod(
                database.javaClass,
                "B",
                String::class.java,
                Array<String>::class.java,
            )
        private val writer by lazy { directory.writeDatabaseIdentity() }
        private val update by lazy {
            HostReflection.findMethod(
                writer.javaClass,
                "updateWithOnConflict",
                String::class.java,
                ContentValues::class.java,
                String::class.java,
                Array<String>::class.java,
                Integer.TYPE,
            )
        }

        fun requireCurrent(checkAction: Boolean = true) {
            check(feature.isActive && !Thread.currentThread().isInterrupted)
            if (checkAction) check(actionCurrent.asBoolean) { "Notification action expired" }
            check(directory.databaseIdentity() === database) { "Unread account changed" }
        }

        private fun <T> read(sql: String, args: Array<String>, consume: (Cursor) -> T): T {
            requireCurrent()
            val cursor =
                HostReflection.invoke(query, database, sql, args) as? Cursor
                    ?: throw HostNotReadyException()
            return cursor.use(consume)
        }

        private fun write(
            table: String,
            values: ContentValues,
            where: String,
            args: Array<String>,
        ): Boolean {
            // Resolving the write identity/method may cross a host initialization boundary.
            // Recheck the action after both lazy values are ready, immediately before mutation.
            requireCurrent()
            val databaseWriter = writer
            val nativeUpdate = update
            requireCurrent()
            return (HostReflection.invoke(nativeUpdate, databaseWriter, table, values, where, args, 0) as Number)
                .toInt() > 0
        }

        fun target(user: String): Target? = read(
            "SELECT username,unReadCount,unReadMuteCount,atCount,hbMarkRed,attrflag,msgType,isSend," +
                "CASE WHEN (CAST(IFNULL(msgType,'0') AS INTEGER)&65535)=34 AND IFNULL(isSend,0)=0 THEN substr(content,1,4097) END " +
                "FROM rconversation WHERE username=? LIMIT 1", arrayOf(user)
        ) { cursor ->
            if (!cursor.moveToFirst()) null else {
                val flags = cursor.getInt(5)
                Target(user, cursor.getInt(1) > 0 || cursor.getInt(2) > 0 || cursor.getInt(3) > 0 || flags and AT_ALERT != 0,
                    cursor.getInt(4) > 0, flags and COLLECTION_ALERT != 0,
                    if (isVoice(cursor.getInt(6)) && cursor.getInt(7) == 0)
                        cursor.getString(8).orEmpty().takeIf { playedVoiceContent(it) != null } else null)
            }
        }

        fun targets(): List<Target> =
            read(UNREAD_SQL, emptyArray()) { cursor ->
                val result = LinkedHashMap<String, Target>()
                var rows = 0
                while (cursor.moveToNext()) {
                    check(feature.isActive && ++rows <= MAX_TARGETS) {
                        "Unread conversation capacity"
                    }
                    val user = cursor.getString(0).orEmpty().trim()
                    if (user.isEmpty()) continue
                    check(user.length <= 512) { "Unread identity capacity" }
                    val flags = cursor.getInt(5)
                    val unread =
                        cursor.getInt(1) > 0 ||
                            cursor.getInt(2) > 0 ||
                            cursor.getInt(3) > 0 ||
                            flags and AT_ALERT != 0
                    val packet = cursor.getInt(4) > 0
                    val collection = flags and COLLECTION_ALERT != 0
                    val voice =
                        if (isVoice(cursor.getInt(6)) && cursor.getInt(7) == 0) {
                            cursor.getString(8).orEmpty().takeIf { playedVoiceContent(it) != null }
                        } else null
                    if (unread || packet || collection || voice != null) {
                        result.putIfAbsent(user, Target(user, unread, packet, collection, voice))
                    }
                }
                result.values.toList()
            }

        fun clearAlerts(target: Target): Boolean {
            val values = ContentValues()
            if (target.redPacket) values.put("hbMarkRed", 0)
            if (target.collection) {
                val flags =
                    read(
                        "SELECT attrflag FROM rconversation WHERE username=? LIMIT 1",
                        arrayOf(target.user),
                    ) {
                        if (it.moveToFirst() && !it.isNull(0)) it.getInt(0) else null
                    } ?: return false
                values.put("attrflag", flags and COLLECTION_ALERT.inv())
            }
            return write("rconversation", values, "username=?", arrayOf(target.user))
        }

        fun markVoice(target: Target): Boolean {
            val original = target.voice ?: return false
            val storage = messages.get()
            val table = HostReflection.invoke(partition, storage, target.user) as? String
            if (!table.isNullOrBlank()) require(TABLE_NAME.matches(table))
            val voice = recent(table, target.user, original) ?: return false
            val values = ContentValues().apply { put("content", voice.played) }
            val tables = listOfNotNull(table?.takeIf(String::isNotBlank), "message").distinct()
            val args = arrayOf(voice.id.toString(), voice.original)
            val updated =
                runCatching { saveNativeVoice(storage, target.user, voice) }.getOrDefault(false) ||
                    tables.any { name ->
                        runCatching { write(name, values, "msgId=? AND content=?", args) }
                            .getOrDefault(false)
                    } ||
                    tables.any { name ->
                        runCatching {
                                read(
                                    "SELECT content FROM $name WHERE msgId=? LIMIT 1",
                                    arrayOf(voice.id.toString()),
                                ) {
                                    it.moveToFirst() && it.getString(0) == voice.played
                                }
                            }
                            .getOrDefault(false)
                    }
            if (!updated) return false
            if (
                write(
                    "rconversation",
                    values,
                    "username=? AND content=?",
                    arrayOf(target.user, voice.original),
                )
            )
                return true
            return read(
                "SELECT content FROM rconversation WHERE username=? LIMIT 1",
                arrayOf(target.user),
            ) {
                val content = if (it.moveToFirst()) it.getString(0).orEmpty() else ""
                content == voice.played || (content.isNotEmpty() && content != voice.original)
            }
        }

        private fun recent(table: String?, user: String, original: String): Voice? {
            fun scan(name: String, conversationPredicate: Boolean): Pair<Boolean, Voice?> =
                read(
                    "SELECT msgId,msgSvrId,type,isSend,substr(content,1,4097) FROM $name" +
                        (if (conversationPredicate) " WHERE talker=?" else "") +
                        " ORDER BY createTime DESC,msgId DESC LIMIT 8",
                    if (conversationPredicate) arrayOf(user) else emptyArray(),
                ) { cursor ->
                    var any = false
                    var first: Voice? = null
                    var exact: Voice? = null
                    while (cursor.moveToNext()) {
                        val content = cursor.getString(4).orEmpty()
                        val played =
                            if (isVoice(cursor.getInt(2)) && cursor.getInt(3) == 0)
                                playedVoiceContent(content)
                            else null
                        val item = played?.let {
                            Voice(cursor.getLong(0), cursor.getLong(1), content, it)
                        }
                        if (!any) first = item
                        any = true
                        if (item != null && content == original) {
                            exact = item
                            break
                        }
                    }
                    any to (exact ?: first)
                }
            if (!table.isNullOrBlank()) {
                val result = runCatching { scan(table, table == "message") }.getOrNull()
                if (result?.first == true) return result.second
            }
            return scan("message", true).second
        }

        private fun saveNativeVoice(storage: Any, user: String, voice: Voice): Boolean {
            if (voice.serverId <= 0 || voice.id <= 0) return false
            requireCurrent()
            val message =
                HostReflection.invoke(lookup, storage, user, voice.serverId) ?: return false
            if (
                messageId.getLong(message) != voice.id ||
                    messageContent.get(message) != voice.original
            )
                return false
            val wasDirty = contentDirty?.getBoolean(message)
            requireCurrent()
            var written = false
            try {
                if (setContent != null) {
                    HostReflection.invoke(setContent, message, voice.played)
                    if (messageContent.get(message) != voice.played) return false
                    requireCurrent()
                } else messageContent.set(message, voice.played)
                written =
                    (HostReflection.invoke(saveMessage, storage, voice.id, message) as Number)
                        .toInt() > 0
                return written
            } finally {
                if (!written) {
                    messageContent.set(message, voice.original)
                    if (wasDirty != null) contentDirty.setBoolean(message, wasDirty)
                }
            }
        }
    }

    companion object {
        private const val MAX_TARGETS = 4096
        private const val AT_ALERT = 0x00100000
        private const val COLLECTION_ALERT = 0x01000000
        private val TABLE_NAME = Regex("[A-Za-z_][A-Za-z_0-9]{0,127}")
        private const val UNREAD_SQL =
            "SELECT username,unReadCount,unReadMuteCount,atCount,hbMarkRed,attrflag,msgType,isSend," +
                "CASE WHEN (CAST(IFNULL(msgType,'0') AS INTEGER)&65535)=34 AND IFNULL(isSend,0)=0 THEN substr(content,1,4097) END FROM rconversation WHERE " +
                "IFNULL(unReadCount,0)>0 OR IFNULL(unReadMuteCount,0)>0 OR IFNULL(atCount,0)>0 OR IFNULL(hbMarkRed,0)>0 OR " +
                "(IFNULL(attrflag,0)&17825792)!=0 OR ((CAST(IFNULL(msgType,'0') AS INTEGER)&65535)=34 AND IFNULL(isSend,0)=0) LIMIT 4097"

        private fun isVoice(type: Int): Boolean = type > 0 && type and 65535 == 34

        internal fun playedVoiceContent(content: String): String? {
            if (content.isEmpty() || content.length > 4096) return null
            val ending =
                when {
                    content.endsWith("\r\n") -> "\r\n"
                    content.endsWith("\n") -> "\n"
                    else -> ""
                }
            val body = content.dropLast(ending.length)
            val markerEnd = if (body.endsWith(":")) body.length - 1 else body.length
            val markerStart = body.lastIndexOf(':', markerEnd - 1) + 1
            if (markerStart <= 0 || body.substring(markerStart, markerEnd) != "0") return null
            val durationEnd = markerStart - 1
            val durationStart = body.lastIndexOf(':', durationEnd - 1) + 1
            if (
                durationStart >= durationEnd ||
                    body.substring(durationStart, durationEnd).toLongOrNull() == null
            )
                return null
            return body.substring(0, markerStart) + "1" + body.substring(markerEnd) + ending
        }
    }
}
