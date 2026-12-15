package com.nice.mm.runtime.host.snsfake

import android.content.ContentValues
import android.database.Cursor
import android.os.Handler
import android.os.Looper
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.math.BigInteger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.LinkedList
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock

/**
 * Profile-selected local-only forward writer. Construct/install on the owned worker.
 * Registry reads must be memory-only; writes must throw on persistence failure and be bound to
 * this account generation. The installer owns this component and keeps protection alive while
 * registered rows exist, even when its menu is disabled. Never use these IDs for network checks.
 *
 * create/delete are synchronous worker operations; create throws on failure, delete returns false.
 * refresh accepts the actual MvvmList on the main thread and remembers it weakly for later writes.
 * No unverified legacy adapter reload or network refresh is used.
 */
class FakeForwardNative(
    private val context: FeatureContext,
    loader: ClassLoader,
    private val account: () -> String,
    private val registered: () -> Set<Long>,
    private val register: (Long) -> Unit,
    private val unregister: (Long) -> Unit
) : AutoCloseable {
    private val native = Native(loader, context.hostProfile())
    private val updates = com.nice.mm.runtime.host.sns.SnsImproveUpdates(context, loader)
    private val initialAccount = account().takeIf { it.isNotBlank() } ?: throw HostNotReadyException()
    private val closed = AtomicBoolean()
    private val installing = AtomicBoolean()
    private val installed = AtomicBoolean()
    private val operation = ReentrantLock()
    private val handles = CopyOnWriteArrayList<AutoCloseable>()
    private val localLookup = ThreadLocal<String>()
    private val deleting = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    private val main = Handler(Looper.getMainLooper())
    private val refreshQueued = AtomicBoolean()
    @Volatile private var timeline = WeakReference<Any>(null)
    private val refreshTask = Runnable {
        refreshQueued.set(false)
        if (active()) timeline.get()?.let { target ->
            try { invoke(native.refresh, null, target, null, 1, null) }
            catch (failure: Exception) { context.report(failure) }
        }
    }

    init {
        requireWorker()
        requireActive()
        context.own(this)
    }

    fun create(sourceId: Long, text: String, timeMillis: Long): Long = workerOperation {
        check(installed.get()) { "Local forward protection is not installed" }
        require(sourceId != 0L && text.length <= 10_000)
        require(timeMillis in 1000L..Int.MAX_VALUE.toLong() * 1000L)
        val storage = storage()
        val source = lookup(storage, sourceId) ?: error("Source SNS row missing")
        val seconds = (timeMillis / 1000L).toInt()
        val placement = nextId(storage, seconds)
        val id = placement.id
        val idText = java.lang.Long.toUnsignedString(id)
        val values = ContentValues(invoke(native.convertTo, source) as ContentValues)
        values.remove("rowid")
        val copy = native.infoConstructor.newInstance()
        invoke(native.convertFrom, copy, values)
        val sourceTimeline = checkNotNull(invoke(native.getTimeline, source))
        val clonedTimeline = native.timelineConstructor.newInstance()
        invoke(native.timelineParse, clonedTimeline, invoke(native.timelineBytes, sourceTimeline) as ByteArray)
        native.timelineId.set(clonedTimeline, idText)
        native.timelineUser.set(clonedTimeline, initialAccount)
        native.timelineTime.setInt(clonedTimeline, seconds)
        // Empty editable text must not erase a card URL when both editable captions are empty.
        val oldText = (native.timelineText.get(sourceTimeline) as? String).orEmpty()
        val plainCaption = native.typeFlag.getInt(source) in intArrayOf(1, 2, 5, 15, 54)
        val editableOld = oldText.takeUnless {
            !plainCaption && (it.trim().startsWith("http://") || it.trim().startsWith("https://"))
        }.orEmpty()
        if (text.isNotEmpty() || editableOld.isNotEmpty()) native.timelineText.set(clonedTimeline, text)
        invoke(native.setTimeline, copy, clonedTimeline)
        invoke(native.setId, copy, id)
        check(native.sequence.get(copy)?.toString()?.toBigIntegerOrNull() == unsigned(id)) {
            "Native setSnsId sequence mismatch"
        }
        check(placement.contains(id)) { "SNS ID outside timeline interval" }
        invoke(native.setUser, copy, initialAccount)
        native.time.setInt(copy, seconds)
        native.sourceType.setInt(copy, SOURCE_TYPE)
        check(native.sourceType.getInt(copy) == SOURCE_TYPE)
        val head = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(seconds.toLong() * 1000L)).toInt()
        invoke(native.setHead, copy, head)
        native.clearFlags.forEach { invoke(it, copy, 0) }
        invoke(native.unPrivate, copy)
        rewriteObject(copy, id, seconds)
        requireStorage(storage)
        check(lookup(storage, id) == null && id !in registered()) { "SNS ID became occupied" }
        var inserted = false
        try {
            register(id)
            requireStorage(storage)
            check(id in registered()) { "Local ID registration failed" }
            // WCDB rowid is truncated to int: negative values other than -1 are successes.
            check((invoke(native.insert, storage, copy) as Int) != -1) { "Native SNS insert failed" }
            inserted = true
        } catch (failure: Exception) {
            // Callbacks are bound to initialAccount, so cancellation must still roll back that account.
            // Once inserted, retain protection even if later verification fails.
            if (!inserted) try { unregister(id) } catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
            throw failure
        }
        requireStorage(storage)
        val stored = lookup(storage, id) ?: error("Inserted SNS row cannot be verified")
        check(native.sequence.get(stored)?.toString()?.toBigIntegerOrNull() == unsigned(id))
        updates.publish(id, native.database.get(storage))
        requestRefresh()
        id
    }

    fun delete(id: Long): Boolean {
        requireWorker()
        return try {
            workerOperation {
                if (id == 0L || id !in registered()) return@workerOperation false
                val storage = storage()
                // An exception is not a successful empty lookup: retain registration for retry.
                val existing = lookup(storage, id)
                requireStorage(storage)
                if (existing != null && invoke(native.delete, storage, id) != true)
                    return@workerOperation false
                requireStorage(storage)
                if (lookup(storage, id) != null) return@workerOperation false
                requireStorage(storage)
                unregister(id)
                check(id !in registered()) { "Local ID removal failed" }
                requestRefresh()
                true
            }
        } catch (failure: Exception) {
            context.report(failure)
            false
        }
    }

    /** Four owned modifications. Reuse the legacy dialog's lookup without issuing an extra query. */
    fun installProtections() {
        requireWorker()
        requireActive()
        if (installed.get()) return
        check(installing.compareAndSet(false, true)) { "Protection installation already running" }
        try {
            own(context.exclusiveModification(native.removeSource) { call ->
                val receiver = call.receiver()
                if (receiver == null || !active() || native.id.getLong(receiver) !in registered()) {
                    call.proceed()
                } else {
                    val mask = (call.argument(0) as Int) and SOURCE_TYPE.inv()
                    if (mask == 0) null else {
                        call.argument(0, mask)
                        call.proceed()
                    }
                }
            })
            own(context.exclusiveModification(native.byLocalId) { call ->
                val key = localLookup.get()
                val row = call.proceed()
                if (key == null || key != call.argument(0) || row == null) return@exclusiveModification row
                val id = native.id.getLong(row)
                if (!protects(id)) return@exclusiveModification row
                // w.a returns immediately on a missing row. Keep the original ID registered
                // until the worker verifies that the local removal completed.
                submitDelete(id)
                null
            })
            own(context.exclusiveModification(native.oldDelete) { call ->
                val owner = call.receiver()
                val view = owner?.let { native.oldView.get(it) as? View }
                val key = view?.tag as? String ?: return@exclusiveModification call.proceed()
                if (!key.startsWith("sns_table_") || !active() || registered().isEmpty())
                    return@exclusiveModification call.proceed()
                val previous = localLookup.get()
                localLookup.set(key)
                try { call.proceed() } finally {
                    if (previous == null) localLookup.remove() else localLookup.set(previous)
                }
            })
            own(context.exclusiveModification(native.newDelete) { call ->
                val model = call.receiver()?.let { native.newModel.get(it) }
                val id = model?.let { invoke(native.modelId, it) as Long }
                if (id == null || !protects(id)) call.proceed() else {
                    submitDelete(id)
                    null
                }
            })
            requireActive()
            installed.set(true)
        } catch (failure: Exception) {
            try { close() } catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
            throw failure
        } finally { installing.set(false) }
    }

    /** Actual verified Improve list only. Call on main when the owning page supplies its list. */
    fun refresh(mvvmList: Any): Boolean {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Refresh requires main thread" }
        if (!active() || !native.mvvmClass.isInstance(mvvmList)) return false
        timeline = WeakReference(mvvmList)
        return try {
            invoke(native.refresh, null, mvvmList, null, 1, null)
            true
        } catch (failure: Exception) { context.report(failure); false }
    }

    /** Resolve only this page's registered components; retain its list weakly. */
    fun refreshPage(activity: android.app.Activity) {
        check(Looper.myLooper() == Looper.getMainLooper())
        if (!active() || activity.isFinishing || activity.isDestroyed ||
            activity.javaClass.name != "com.tencent.mm.plugin.sns.ui.improve.ImproveSnsTimelineUI") return
        val components = invoke(native.uiComponents, activity) as? Collection<*> ?: return
        check(components.size <= 64) { "SNS component capacity" }
        val data = components.firstOrNull { native.dataComponent.isInstance(it) } ?: return
        val list = invoke(native.liveList, data) ?: return
        refresh(list)
    }

    private fun submitDelete(id: Long) {
        if (!deleting.add(id)) return
        try {
            context.submit {
                try { if (active()) delete(id) }
                finally { deleting.remove(id) }
            }
        } catch (failure: Exception) {
            deleting.remove(id)
            context.report(failure)
        }
    }

    private fun requestRefresh() {
        if (active() && timeline.get() != null && refreshQueued.compareAndSet(false, true)) {
            if (!main.post(refreshTask)) refreshQueued.set(false)
            if (closed.get()) { main.removeCallbacks(refreshTask); refreshQueued.set(false) }
        }
    }

    private fun protects(id: Long): Boolean = active() && id in registered()
    private fun active(): Boolean = !closed.get() && context.isActive && account() == initialAccount
    private fun requireActive() { check(active()) { "SNS account or feature generation changed" } }
    private fun requireWorker() {
        check(Looper.myLooper() != Looper.getMainLooper()) { "SNS database access requires worker" }
    }
    private fun storage(): Any {
        requireActive()
        return checkNotNull(invoke(native.storage, null)) { "SNS storage not ready" }
    }
    private fun requireStorage(expected: Any) {
        requireActive()
        check(storage() === expected) { "SNS storage generation changed" }
    }
    private fun lookup(storage: Any, id: Long): Any? {
        requireStorage(storage)
        return invoke(native.lookup, storage, id)
    }
    private inline fun <T> workerOperation(block: () -> T): T {
        requireWorker()
        requireActive()
        check(operation.tryLock()) { "Another local SNS write is active; retry" }
        return try { requireActive(); block() } finally { operation.unlock() }
    }

    private fun rewriteObject(copy: Any, id: Long, seconds: Int) {
        val bytes = native.attributes.get(copy) as ByteArray
        check(bytes.isNotEmpty()) { "Source SNS object is empty" }
        val obj = native.objectConstructor.newInstance()
        invoke(native.objectParse, obj, bytes)
        native.objectId.setLong(obj, id)
        native.objectUser.set(obj, initialAccount)
        // This interface has no nickname directory; do not retain the original author's name.
        native.objectNickname.set(obj, "")
        native.objectTime.setInt(obj, seconds)
        native.objectCounts.forEach { it.setInt(obj, 0) }
        native.objectLists.forEach { it.set(obj, LinkedList<Any>()) }
        invoke(native.setAttributes, copy, invoke(native.objectBytes, obj) as ByteArray)
    }

    private fun nextId(storage: Any, seconds: Int): Placement {
        val known = registered()
        var older: Long? = null
        var newer: Long? = null
        var real = 0
        val cursor = invoke(native.query, storage, "", 0, 2000) as? Cursor
            ?: error("Timeline boundary query failed")
        cursor.use {
            val idColumn = it.getColumnIndexOrThrow("snsId")
            val timeColumn = it.getColumnIndexOrThrow("createTime")
            var scanned = 0
            while (scanned < 2000 && it.moveToNext()) {
                scanned++
                val id = it.getLong(idColumn)
                if (id == 0L || id in known || (id ushr 48) == 0x4843L) continue
                real++
                if (it.getLong(timeColumn) <= seconds.toLong()) {
                    if (older == null || java.lang.Long.compareUnsigned(id, older) > 0) older = id
                } else if (newer == null || java.lang.Long.compareUnsigned(id, newer) < 0) newer = id
            }
        }
        check(real != 0) { "No real timeline boundaries" }
        check(older == null || newer == null || java.lang.Long.compareUnsigned(older, newer) < 0) {
            "Timeline time and ID order conflict"
        }
        repeat(64) {
            val id = rangeId(older, newer, ThreadLocalRandom.current().nextLong(1L, 65536L))
                ?: return@repeat
            if (id !in known && lookup(storage, id) == null) return Placement(id, older, newer)
        }
        error("No unoccupied timeline ID in 64 attempts")
    }

    private fun own(handle: AutoCloseable) {
        handles.add(handle)
        if (closed.get()) { handle.close(); handles.remove(handle); error("Component closed during installation") }
    }

    override fun close() {
        closed.set(true)
        installed.set(false)
        main.removeCallbacks(refreshTask)
        refreshQueued.set(false)
        timeline.clear()
        deleting.clear()
        var failure: Exception? = null
        for (handle in handles.reversed()) {
            try { handle.close(); handles.remove(handle) }
            catch (error: Exception) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        failure?.let { throw it } // Failed handles remain owned for a subsequent close retry.
    }

    private data class Placement(val id: Long, val older: Long?, val newer: Long?) {
        fun contains(value: Long): Boolean =
            (older == null || java.lang.Long.compareUnsigned(value, older) > 0) &&
                (newer == null || java.lang.Long.compareUnsigned(value, newer) < 0)
    }

    companion object {
        private const val SOURCE_TYPE = 6
        private fun unsigned(value: Long) = BigInteger(java.lang.Long.toUnsignedString(value))
        internal fun rangeId(older: Long?, newer: Long?, offset: Long): Long? {
            if (offset <= 0L) return null
            val lower = older?.let(::unsigned) ?: BigInteger.ZERO
            val upper = newer?.let(::unsigned) ?: BigInteger.ONE.shiftLeft(64)
            val available = upper.subtract(lower).subtract(BigInteger.ONE)
            if (available.signum() <= 0) return null
            val step = BigInteger.valueOf(offset).subtract(BigInteger.ONE).mod(available)
            val candidate = if (older == null && newer != null) upper.subtract(BigInteger.ONE).subtract(step)
                else lower.add(BigInteger.ONE).add(step)
            return java.lang.Long.parseUnsignedLong(candidate.toString())
        }
        private fun invoke(method: Method, receiver: Any?, vararg args: Any?): Any? =
            HostReflection.invoke(method, receiver, *args)
    }

    /** Resolve inherited members once; callback paths perform no class/member discovery. */
    private class Native(private val loader: ClassLoader, profile: com.nice.mm.core.host.HostProfile) {
        private val current = when (profile) {
            com.nice.mm.core.host.HostProfile.V8078_3180 -> false
            com.nice.mm.core.host.HostProfile.V8080_3220 -> true
            else -> error("Local SNS forward profile unsupported")
        }
        private fun type(name: String): Class<*> = Class.forName(name, false, loader)
        private fun method(owner: Class<*>, name: String, result: Class<*>, vararg args: Class<*>,
                           static: Boolean = false): Method =
            HostReflection.findMethod(owner, name, *args).also {
                check(it.returnType == result && Modifier.isStatic(it.modifiers) == static &&
                    !Modifier.isAbstract(it.modifiers)) { "Unsupported SNS method: $name" }
            }
        private fun field(owner: Class<*>, name: String, expected: Class<*>): Field =
            HostReflection.findField(owner, name).also {
                check(it.type == expected && !Modifier.isStatic(it.modifiers)) { "Unsupported SNS field: $name" }
            }
        private val int = Integer.TYPE
        private val long = java.lang.Long.TYPE
        private val bool = java.lang.Boolean.TYPE
        private val void = Void.TYPE
        private val string = String::class.java
        private val bytes = ByteArray::class.java
        private val info = type("com.tencent.mm.plugin.sns.storage.SnsInfo")
        private val store = type("com.tencent.mm.plugin.sns.storage.f2")
        private val line = type("com.tencent.mm.protocal.protobuf.TimeLineObject")
        private val obj = type("com.tencent.mm.protocal.protobuf.SnsObject")
        val infoConstructor = info.getDeclaredConstructor().apply { isAccessible = true }
        val timelineConstructor = line.getDeclaredConstructor().apply { isAccessible = true }
        val objectConstructor = obj.getDeclaredConstructor().apply { isAccessible = true }
        val storage = method(type("com.tencent.mm.plugin.sns.model.p4"), if (current) "mk" else "Jj", store, static = true)
        val database = field(store, "d", type(if (current) "com.tencent.mm.plugin.sns.storage.r2" else "com.tencent.mm.plugin.sns.storage.p2"))
        val lookup = method(store, if (current) "V1" else "L1", info, long)
        val byLocalId = method(store, if (current) "I2" else "u2", info, string)
        val query = method(store, if (current) "n2" else "Q1", Cursor::class.java, string, int, int)
        val insert = method(store, if (current) "y5" else "M4", int, info)
        val delete = method(store, "delete", bool, long)
        val convertTo = method(info, "convertTo", ContentValues::class.java)
        val convertFrom = method(info, "convertFrom", ContentValues::class.java, ContentValues::class.java)
        val getTimeline = method(info, "getTimeLine", line)
        val setTimeline = method(info, "setTimeLine", void, line)
        val setId = method(info, "setSnsId", void, long)
        val setUser = method(info, "setUserName", void, string)
        val setHead = method(info, "setHead", void, int)
        val clearFlags = arrayOf("setLocalFlag", "setLikeFlag", "setPravited").map { method(info, it, void, int) }
        val unPrivate = method(info, "unLocalPrivate", void)
        val setAttributes = method(info, "setAttrBuf", void, bytes)
        val removeSource = method(info, "removeSourceFlag", void, int)
        val id = field(info, "field_snsId", long)
        val sequence = field(info, "field_stringSeq", string)
        val time = field(info, "field_createTime", int)
        val sourceType = field(info, "field_sourceType", int)
        val typeFlag = field(info, "field_type", int)
        val attributes = field(info, "field_attrBuf", bytes)
        val timelineId = field(line, "Id", string)
        val timelineUser = field(line, "UserName", string)
        val timelineTime = field(line, "CreateTime", int)
        val timelineText = field(line, "ContentDesc", string)
        val timelineBytes = method(line, "toByteArray", bytes)
        // Protobuf parseFrom has covariant return types across generated classes; invocation mutates receiver.
        val timelineParse = parser(line)
        val objectParse = parser(obj)
        val objectBytes = method(obj, "toByteArray", bytes)
        val objectId = field(obj, "Id", long)
        val objectUser = field(obj, "Username", string)
        val objectNickname = field(obj, "Nickname", string)
        val objectTime = field(obj, "CreateTime", int)
        val objectCounts = arrayOf("LikeFlag", "LikeCount", "LikeUserListCount", "CommentCount",
            "CommentUserListCount", "WithUserCount", "WithUserListCount", "GroupCount",
            "BlackListCount", "GroupUserCount", "DeleteFlag").map { field(obj, it, int) }
        val objectLists = arrayOf("LikeUserList", "CommentUserList", "WithUserList", "GroupList",
            "BlackList", "GroupUser").map { field(obj, it, LinkedList::class.java) }
        private val old = type("com.tencent.mm.plugin.sns.ui.listener.w")
        private val new = type(if (current) "zk4.a0" else "gk4.a0")
        val oldDelete = method(old, "a", void, bool, string)
        val oldView = field(old, "a", View::class.java)
        val newDelete = method(new, "a", void, bool, string)
        val newModel = field(new, "a", type(if (current) "cl4.p" else "jk4.p"))
        val modelId = method(type(if (current) "lm.t6" else "im.t6"), if (current) "x0" else "s0", long)
        val dataComponent = type("com.tencent.mm.plugin.sns.ui.improve.component.data.ImproveDataUIC")
        val uiComponents = method(type("com.tencent.mm.ui.component.UIComponentActivity"),
            "getUiComponents", type("java.util.HashSet"))
        val liveList = method(dataComponent, if (current) "N7" else "J7", type("com.tencent.mm.plugin.mvvmlist.MvvmList"))
        val mvvmClass = type("com.tencent.mm.plugin.mvvmlist.MvvmList")
        val refresh = method(mvvmClass, "w", void, mvvmClass, type(if (current) "yt3.q1" else "zs3.r1"), int,
            Any::class.java, static = true)
        private fun parser(owner: Class<*>): Method =
            HostReflection.findMethod(owner, "parseFrom", bytes).also {
                check(!Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
                    !it.returnType.isPrimitive && it.returnType.isAssignableFrom(owner)) {
                    "Unsupported SNS protobuf parser"
                }
            }
    }
}
