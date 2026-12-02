package android.os

import java.io.FileDescriptor
import java.io.IOException
import java.util.ArrayDeque

open class BaseBundle {
    protected val values = HashMap<String, Any?>()
    fun putInt(key: String, value: Int) { values[key] = value }
    fun getInt(key: String): Int = values[key] as? Int ?: 0
    fun putString(key: String, value: String?) { values[key] = value }
    fun getString(key: String): String? = values[key] as? String
    fun keySet(): Set<String> = values.keys
}
class Bundle : BaseBundle() {
    var classLoader: ClassLoader? = null
    fun putParcelable(key: String, value: Parcelable?) { values[key] = value }
    @Suppress("UNCHECKED_CAST") fun <T : Parcelable> getParcelable(key: String): T? = values[key] as? T
}
class Looper private constructor() {
    companion object {
        private val main = Looper()
        @JvmStatic fun getMainLooper(): Looper = main
    }
}
class Handler(looper: Looper) {
    companion object {
        private val queue = ArrayDeque<Runnable>()
        @JvmStatic @Synchronized fun pending(): Int = queue.size
        @JvmStatic fun drain() {
            while (true) {
                val next = synchronized(Handler::class.java) { if (queue.isEmpty()) null else queue.removeFirst() } ?: return
                next.run()
            }
        }
    }
    fun post(work: Runnable): Boolean { synchronized(Handler::class.java) { queue.addLast(work) }; return true }
    fun removeCallbacks(work: Runnable) { synchronized(Handler::class.java) { queue.removeIf { it === work } } }
}
open class ResultReceiver(handler: Handler?) : Parcelable {
    protected open fun onReceiveResult(code: Int, data: Bundle?) { }
    fun send(code: Int, data: Bundle?) { onReceiveResult(code, data) }
    override fun describeContents(): Int = 0
    override fun writeToParcel(parcel: Parcel, flags: Int) { error("No Parcel in this fixture") }
}
class ParcelFileDescriptor : Parcelable, AutoCloseable {
    val fileDescriptor = FileDescriptor()
    @Volatile var closed = false
        private set
    @Volatile var closeFailures = 0
    @Volatile var closeCalls = 0
        private set
    @Synchronized override fun close() {
        closeCalls++
        if (closeFailures > 0) { closeFailures--; throw IOException("injected FD close failure") }
        closed = true
    }
    override fun describeContents(): Int = 0
    override fun writeToParcel(parcel: Parcel, flags: Int) { error("No Parcel in this fixture") }
}
