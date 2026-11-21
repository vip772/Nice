package com.nice.mm.runtime.host

import android.database.Cursor
import android.os.Looper
import com.nice.mm.core.host.CapabilityKey
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object HostEnvironment {
    @JvmStatic fun requireWorker() { check(Looper.myLooper() !== Looper.getMainLooper()) { "main-thread host directory access" } }
}
object HostDomains { @JvmField val DIRECTORY = CapabilityKey("fixture_directory", HostDirectory::class.java) }
class QueryBlock(val room: String) {
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
}
class HostDirectory : AutoCloseable {
    @Volatile var user = "wxid_self"
    @Volatile var database = Database()
    fun account(): String { HostEnvironment.requireWorker(); return user }
    fun databaseIdentity(): Any { HostEnvironment.requireWorker(); return database }
    fun memberDisplayName(room: String, member: String): String { HostEnvironment.requireWorker(); return "Fixture  Name" }
    override fun close() = Unit
}
class Database {
    val owners = ConcurrentHashMap<String, String>()
    val readRooms = CopyOnWriteArrayList<String>()
    @Volatile var blocking: QueryBlock? = null
    @Volatile var blob: Any = byteArrayOf()
    fun B(sql: String, args: Array<String>): Cursor {
        HostEnvironment.requireWorker()
        check(sql.contains("FROM chatroom WHERE chatroomname=?"))
        val room = args.single()
        readRooms += room
        blocking?.takeIf { it.room == room }?.let {
            it.entered.countDown()
            check(it.release.await(3, TimeUnit.SECONDS)) { "SQL fixture blocked too long" }
        }
        val data = blob
        return object : Cursor {
            override fun moveToFirst() = true
            override fun isNull(column: Int) = column == 0 && !owners.containsKey(room)
            override fun getString(column: Int) = if (column == 0) owners[room] else data as String
            override fun getBlob(column: Int) = data as ByteArray
            override fun getLong(column: Int) = if (data is String) data.length.toLong() else (data as ByteArray).size.toLong()
            override fun getType(column: Int) = if (data is String) Cursor.FIELD_TYPE_STRING else Cursor.FIELD_TYPE_BLOB
            override fun close() = Unit
        }
    }
}
