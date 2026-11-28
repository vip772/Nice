package com.nice.mm.runtime.host.editmsg

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.chatrecord.ChatRecordStore

/** Durable originals, never overwritten or evicted; unavailable/full storage rejects the edit.
 * Host-private, account+message scoped, excluded from exported settings (contains chat bodies).
 * Connections/cursors exist only within a FeatureContext worker task and close on every path. */
internal class MessageOriginals(context: Context, private val store: ChatRecordStore) {
    private val file = context.getDatabasePath("nice_message_originals.db")
    private fun <T> access(action: (SQLiteDatabase) -> T): T {
        store.requireCurrent()
        check(file.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
        return SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.setMaximumSize(68L * 1024 * 1024)
            db.execSQL("CREATE TABLE IF NOT EXISTS originals(account TEXT NOT NULL,msgId INTEGER NOT NULL,content TEXT NOT NULL,bytes INTEGER NOT NULL,PRIMARY KEY(account,msgId))")
            store.requireCurrent()
            action(db)
        }
    }
    fun contains(id: Long) = read(id) != null
    fun read(id: Long): String? = access { db ->
        db.rawQuery("SELECT content FROM originals WHERE account=? AND msgId=?", arrayOf(store.account, id.toString())).use {
            if (it.moveToFirst()) it.getString(0).also { value -> check(value.length <= ChatRecordStore.MAX_CONTENT) } else null
        }
    }
    fun saveOriginal(id: Long, content: String): Boolean = access { db ->
        require(id > 0 && content.length <= ChatRecordStore.MAX_CONTENT)
        db.beginTransaction()
        try {
            val present = db.rawQuery("SELECT 1 FROM originals WHERE account=? AND msgId=?", arrayOf(store.account, id.toString())).use { it.moveToFirst() }
            if (!present) {
                db.rawQuery("SELECT count(*),coalesce(sum(bytes),0) FROM originals", null).use {
                    check(it.moveToFirst() && it.getLong(0) < 8192 && it.getLong(1) + content.length * 2L <= 64L * 1024 * 1024) { "Original message journal capacity" }
                }
                store.requireCurrent()
                db.insertOrThrow("originals", null, ContentValues().apply {
                    put("account", store.account); put("msgId", id); put("content", content); put("bytes", content.length * 2L)
                })
            }
            db.setTransactionSuccessful()
            !present
        } finally { db.endTransaction() }
    }
    fun <T> withEditLock(action: () -> T): T = synchronized(EDIT_LOCK) { action() }

    private fun <T> cleanupAccess(action: (SQLiteDatabase) -> T): T {
        HostEnvironment.requireWorker()
        check(!Thread.currentThread().isInterrupted)
        check(file.parentFile?.let { it.isDirectory || it.mkdirs() } == true)
        return SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.setMaximumSize(68L * 1024 * 1024)
            db.execSQL("CREATE TABLE IF NOT EXISTS originals(account TEXT NOT NULL,msgId INTEGER NOT NULL,content TEXT NOT NULL,bytes INTEGER NOT NULL,PRIMARY KEY(account,msgId))")
            check(!Thread.currentThread().isInterrupted)
            action(db)
        }
    }
    fun removeIfMatches(id: Long, content: String) = cleanupAccess {
        it.delete("originals", "account=? AND msgId=? AND content=?", arrayOf(store.account, id.toString(), content))
    }
    fun remove(id: Long) = access { it.delete("originals", "account=? AND msgId=?", arrayOf(store.account, id.toString())) }

    companion object {
        // Edits are user-initiated and disk-backed; serialize only this feature's small write/restore path.
        private val EDIT_LOCK = Any()
    }
}
