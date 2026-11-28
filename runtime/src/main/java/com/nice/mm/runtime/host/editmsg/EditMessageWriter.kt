package com.nice.mm.runtime.host.editmsg

import android.content.ContentValues
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.MethodDescriptor
import com.nice.mm.runtime.host.chatrecord.ChatRecordStore
import com.nice.mm.runtime.host.forward.WeChatMessage
import com.nice.mm.runtime.platform.MessageStorage

/** Content-only CAS followed by the same native notifications as 3180 f9.Qc/Ic.
 * Never mutates a message owned by a visible holder or writes an entire stale native row.
 */
internal class EditMessageWriter(private val store: ChatRecordStore, loader: ClassLoader) {
    data class Result(
        val success: Boolean,
        val notified: Boolean = false,
        val safeToRemoveBackup: Boolean = false
    )

    private val messages = MessageStorage(loader)
    private val messageType = Class.forName("com.tencent.mm.storage.e9", false, loader)
    private val createMessage = messageType.getDeclaredConstructor()
    private val decode = MethodDescriptor.resolve(
        "Lcom/tencent/mm/storage/e9;->convertFrom(Landroid/database/Cursor;)V", loader)
    private val setContent = MethodDescriptor.resolve(
        "Lcom/tencent/mm/storage/e9;->b1(Ljava/lang/String;)V", loader)
    private val notifyData = MethodDescriptor.resolve("Lqf5/s0;->doNotify()V", loader)
    private val notifyMessage = MethodDescriptor.resolve(
        "Lcom/tencent/mm/storage/f9;->Z0(Lvn3/l0;)V", loader)
    private val createEvent = Class.forName("vn3.l0", false, loader).getDeclaredConstructor(
        String::class.java, String::class.java, messageType, Int::class.javaPrimitiveType!!)
    private val id = HostReflection.findField(messageType, "field_msgId")
    private val talker = HostReflection.findField(messageType, "field_talker")
    private val content = HostReflection.findField(messageType, "field_content")

    fun write(expected: WeChatMessage, nextContent: String): Result {
        var casInvoked = false
        val prepared = try {
            store.requireCurrent()
            require(nextContent.length <= ChatRecordStore.MAX_CONTENT)
            val table = store.messageTableForTalker(expected.talker)
            // Capture the native receiver before checking the account, not after that check.
            val storage = messages.get()
            store.requireCurrent()
            val values = ContentValues().apply { put("content", nextContent) }
            val affected = store.update(table, values,
                "msgId=? AND talker=? AND type=? AND isSend=? AND msgSvrId=? AND createTime=? AND content=?",
                arrayOf(expected.msgId.toString(), expected.talker, expected.type.toString(),
                    expected.isSend.toString(), expected.msgSvrId.toString(), expected.createTime.toString(), expected.content)) {
                casInvoked = true
            }
            Triple(storage, table, affected)
        } catch (failure: Exception) {
            if (casInvoked) {
                store.report(failure)
                return Result(false)
            }
            if (failure !is HostNotReadyException) store.report(failure)
            return Result(false, safeToRemoveBackup = true)
        }
        val (storage, table, affected) = prepared
        if (affected != 1) return Result(false, safeToRemoveBackup = affected == 0)

        // Persistence and notification are distinct outcomes: never retry a successful write
        // or overwrite a later native update merely because delivering its notification failed.
        return try {
            val fresh = store.read("SELECT * FROM \"$table\" WHERE msgId=? AND talker=? LIMIT 1",
                arrayOf(expected.msgId.toString(), expected.talker)) { cursor ->
                if (!cursor.moveToFirst()) null else {
                    check(cursor.getString(cursor.getColumnIndexOrThrow("content")).orEmpty().length <= ChatRecordStore.MAX_CONTENT)
                    createMessage.newInstance().also { HostReflection.invoke(decode, it, cursor) }
                }
            } ?: return Result(true)
            check((id.get(fresh) as? Number)?.toLong() == expected.msgId && talker.get(fresh) == expected.talker)
            val latestContent = content.get(fresh) as? String ?: error("Missing local message content")
            check(latestContent.length <= ChatRecordStore.MAX_CONTENT)
            // b1 also sets im.c8.o (the content dirty bit); direct field assignment does not.
            HostReflection.invoke(setContent, fresh, latestContent)
            val event = createEvent.newInstance(expected.talker, "update", fresh, 0)
            store.requireCurrent()
            HostReflection.invoke(notifyData, storage)
            HostReflection.invoke(notifyMessage, storage, event)
            Result(true, true)
        } catch (failure: Exception) {
            store.report(failure)
            Result(true)
        }
    }
}
