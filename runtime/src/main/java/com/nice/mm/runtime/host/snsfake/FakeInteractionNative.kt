package com.nice.mm.runtime.host.snsfake

import android.content.ContentValues
import android.database.Cursor
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.sns.SnsImproveUpdates
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One generation's native access. Construct on the owner's worker; call read/apply/refresh there.
 * The shared modifier proceeds once, then each owner merges its own record partition.
 * During storage CAS both owners must see the same raw bytes.
 *
 * Budget: one owned close handle, optional three comment-guard modify handles, no tasks/cache/UI
 * references, at most three attrBuf CAS attempts per apply. Work scheduling and persistence are
 * caller-owned. Every read returns a detached host row; do not retain it outside synchronous work.
 */
internal class FakeInteractionNative(
    private val context: FeatureContext,
    loader: ClassLoader,
    private val codec: FakeInteractionCodec = FakeInteractionCodec()
) : AutoCloseable {
    private val current = when (context.hostProfile()) {
        com.nice.mm.core.host.HostProfile.V8078_3180 -> false
        com.nice.mm.core.host.HostProfile.V8080_3220 -> true
        else -> error("SNS interaction profile unsupported")
    }
    private val info = Class.forName(INFO, false, loader)
    private val store = Class.forName(STORE, false, loader)
    private val storage = exact(Class.forName("com.tencent.mm.plugin.sns.model.p4", false, loader),
        if (current) "mk" else "Jj", store, true)
    private val get = exact(store, if (current) "V1" else "L1", info, false, Long::class.javaPrimitiveType!!)
    private val database = typedField(store, "d", Class.forName(if (current) "com.tencent.mm.plugin.sns.storage.r2" else "com.tencent.mm.plugin.sns.storage.p2", false, loader))
    private val update = exact(database.type, if (current) "p" else "q", Int::class.javaPrimitiveType!!, false,
        String::class.java, ContentValues::class.java, String::class.java, Array<String>::class.java)
    private val notifyChanged = exact(store, "doNotify", Void.TYPE, false)
    private val attrs = typedField(info, "field_attrBuf", ByteArray::class.java)
    private val idField = typedField(info, "field_snsId", Long::class.javaPrimitiveType!!)
    private val setAttrs = exact(info, "setAttrBuf", Void.TYPE, false, ByteArray::class.java)
    private val account = exact(Class.forName(if (current) "w41.z1" else "b41.y1", false, loader), "u", String::class.java, true)
    private val initialAccount = (invoke(account, null) as? String)?.takeIf { it.isNotBlank() }
        ?: throw HostNotReadyException()
    private val identity = WeakReference(invoke(storage, null) ?: throw HostNotReadyException())
    private val databaseIdentity = WeakReference(database.get(identity.get()) ?: throw HostNotReadyException())
    private val improve = SnsImproveUpdates(context, loader)
    private val closed = AtomicBoolean()
    private val node = Class.forName(if (current) "gd5.mg6" else "pc5.uf6", false, loader)
    private val nodeBytes = exact(node, "toByteArray", ByteArray::class.java, false)
    private val service = Class.forName("com.tencent.mm.plugin.sns.model.h6", false, loader)
    private val action = Class.forName(if (current) "ek4.a" else "lj4.a", false, loader)

    /** Exact successful-post modifier targets, not read-only after observers. */
    val recordReadMethods: List<Method> = listOf(
        exact(info, "convertFrom", Void.TYPE, false, Cursor::class.java),
        exact(info, "convertFrom", ContentValues::class.java, false, ContentValues::class.java)
    )

    private val improveRecord = Class.forName(if (current) "lm.t6" else "im.t6", false, loader)
    private val improveId = exact(improveRecord, if (current) "x0" else "s0", Long::class.javaPrimitiveType!!, false)
    val improveReadMethod = exact(improveRecord, "p0", ByteArray::class.java, false)
    fun improveRowId(row: Any?): Long = if (active() && row != null && improveRecord.isInstance(row))
        (invoke(improveId, row) as Number).toLong() else 0L
    fun mergeDisplay(bytes: ByteArray, entry: FakeEntry, likes: Boolean, comments: Boolean): ByteArray =
        if (active() && suppress.get() != true) codec.merge(bytes, entry, entry, likes, comments) else bytes

    /** Success observer only: enqueue the scalar ID; do not modify/retain its row. */
    val storedMethod: Method = exact(store, if (current) "l5" else "x4", Boolean::class.javaPrimitiveType!!, false,
        Long::class.javaPrimitiveType!!, info)

    /** Flag wrappers delegate the selected core guard; the scalar-ID path remains separate. */
    val replyGuardMethods: List<Method> = listOf(
        exact(service, if (current) "o" else "m", node, true, info, Int::class.javaPrimitiveType!!, String::class.java,
            Long::class.javaPrimitiveType!!, String::class.java, Boolean::class.javaPrimitiveType!!,
            Int::class.javaPrimitiveType!!),
        exact(service, if (current) "n" else "o", node, true, info, Int::class.javaPrimitiveType!!, action, node,
            Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!),
        exact(service, "r", node, true, info, Int::class.javaPrimitiveType!!, action, node,
            Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
    )

    init { context.own(this) }

    private fun active(): Boolean = !closed.get() && context.isActive

    /** null means a successful query found no row; failures throw, never masquerade as absence. */
    fun read(id: String): Any? = read(parseId(id))
    fun read(id: Long): Any? {
        require(id != 0L) { "SNS zero ID" }
        val current = currentStore() ?: throw HostNotReadyException()
        val result = withoutAutoMerge { invoke(get, current, id) }
        if (currentStore() !== current) throw HostNotReadyException()
        if (result != null) check(info.isInstance(result) && idField.getLong(result) == id) { "SNS row identity" }
        return result
    }

    /** No disk or account lookup: suitable for a synchronous shared modifier callback. */
    fun rowId(row: Any?): String? {
        if (!active() || row == null || !info.isInstance(row)) return null
        val id = idField.getLong(row)
        return if (id == 0L) null else java.lang.Long.toUnsignedString(id)
    }

    /**
     * Only call after successful convertFrom inside the dedicated shared modify chain.
     * Flags select this record owner's contribution. Returns false for a stale generation.
     * Exceptions must be isolated by the adapter without swallowing the host's own exception.
     */
    fun applyToRow(
        row: Any?, entry: FakeEntry, knownEntry: FakeEntry = entry,
        likesEnabled: Boolean, commentsEnabled: Boolean
    ): Boolean {
        if (!active() || suppress.get() == true || row == null || !info.isInstance(row)) return false
        val before = attrs.get(row) as? ByteArray ?: return false
        val after = codec.merge(before, entry, knownEntry, likesEnabled, commentsEnabled)
        if (!active()) return false
        if (!before.contentEquals(after)) invoke(setAttrs, row, after)
        return true
    }

    /**
     * Pending acknowledgement belongs to the caller and must reference exactly this entry snapshot.
     * false means missing row, inactive owner, exhausted CAS contention, or a reported failure.
     * No Y4/convertTo/full-row update is used; content/rowid/sourceType remain untouched.
     */
    fun apply(id: String, entry: FakeEntry, knownEntry: FakeEntry = entry,
        likesEnabled: Boolean, commentsEnabled: Boolean): Boolean =
        apply(parseId(id), entry, knownEntry, likesEnabled, commentsEnabled)

    fun apply(id: Long, entry: FakeEntry, knownEntry: FakeEntry = entry,
        likesEnabled: Boolean, commentsEnabled: Boolean): Boolean {
        if (id == 0L || !active()) return false
        return try {
            repeat(MAX_CAS_ATTEMPTS) {
                val current = currentStore() ?: return false
                val row = read(id) ?: return false
                val before = attrs.get(row) as? ByteArray ?: return false
                val after = codec.merge(before, entry, knownEntry, likesEnabled, commentsEnabled)
                if (currentStore() !== current) return false
                if (before.contentEquals(after)) return true
                val values = ContentValues().apply { put("attrBuf", after) }
                val changed = (withoutAutoMerge {
                    invoke(update, database.get(current), "SnsInfo", values,
                        "snsId=? AND hex(attrBuf)=?", arrayOf(id.toString(), hex(before)))
                } as Number).toInt()
                if (currentStore() !== current) return false
                check(changed in 0..1) { "SNS CAS row count" }
                if (changed == 1) {
                    // Re-read without display hooks: never acknowledge an unverified overwrite.
                    val verified = read(id) ?: return false
                    if (!(attrs.get(verified) as? ByteArray).contentEquals(after)) return@repeat
                    try { refresh(id) } catch (failure: Exception) { context.report(failure) }
                    return true
                }
            }
            false
        } catch (failure: Exception) {
            if (active()) context.report(failure)
            false
        }
    }

    /** Worker-only native signals: old storage listeners and the real Improve MVVM UPDATE bus. */
    fun refresh(id: String) = refresh(parseId(id))
    fun refresh(id: Long) {
        if (id == 0L) return
        val current = currentStore() ?: return
        var first: Exception? = null
        try { invoke(notifyChanged, current) } catch (failure: Exception) { first = failure }
        // Each notification is attempted even when the other fails.
        try {
            if (currentStore() === current) improve.publish(id, database.get(current))
        } catch (failure: Exception) {
            if (first == null) first = failure else first.addSuppressed(failure)
        }
        first?.let { throw it }
    }

    /** Pure matching against the caller's account-scoped memory snapshot. No broad negative-ID block. */
    fun isFakeReply(row: Any?, reply: Any?, knownEntry: FakeEntry): Boolean {
        if (rowId(row) == null || !active()) return false
        return when (reply) {
            is Number -> codec.matchesFakeCommentId(reply.toLong(), knownEntry)
            null -> false
            else -> node.isInstance(reply) && codec.matchesFakeCommentNode(
                invoke(nodeBytes, reply) as ByteArray, knownEntry)
        }
    }

    /**
     * Shared menu/runtime adapter uses this synchronous decision in its single managed guard;
     * it must not install another modify on replyGuardMethods. Only host memory lookup is allowed.
     * The adapter owns UI scheduling and must proceed unchanged for a real/unknown reply.
     */
    fun shouldBlockReply(row: Any?, reply: Any?, knownEntry: FakeEntry): Boolean = try {
        sameAccount() && isFakeReply(row, reply, knownEntry)
    } catch (failure: Exception) {
        context.report(failure)
        false
    }

    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (initialAccount == invoke(account, null)) return active()
        context.requestReinstallation()
        return false
    }

    private fun currentStore(): Any? {
        if (!sameAccount()) return null
        val current = identity.get()
        if (current == null || current !== invoke(storage, null) ||
            databaseIdentity.get() == null || database.get(current) !== databaseIdentity.get()) {
            context.requestReinstallation()
            return null
        }
        return if (active()) current else null
    }

    private inline fun <T> withoutAutoMerge(block: () -> T): T {
        val previous = suppress.get()
        suppress.set(true)
        return try { block() } finally {
            if (previous == null) suppress.remove() else suppress.set(previous)
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        identity.clear(); databaseIdentity.clear()
        // Running scopes release their own ThreadLocal in finally; there are no queued callbacks here.
    }

    companion object {
        // f2 reads re-enter both conversion subscribers. A per-owner flag lets the other
        // subscriber alter the comparison bytes and makes a valid CAS fail on every retry.
        private val suppress = ThreadLocal<Boolean>()
        private const val INFO = "com.tencent.mm.plugin.sns.storage.SnsInfo"
        private const val STORE = "com.tencent.mm.plugin.sns.storage.f2"
        const val MAX_CAS_ATTEMPTS = 3
        private fun parseId(id: String): Long = java.lang.Long.parseUnsignedLong(id)
        private fun invoke(method: Method, receiver: Any?, vararg args: Any?): Any? =
            HostReflection.invoke(method, receiver, *args)
        private fun exact(owner: Class<*>, name: String, result: Class<*>, static: Boolean,
            vararg args: Class<*>): Method = HostReflection.findMethod(owner, name, *args).also {
            check(it.returnType == result && Modifier.isStatic(it.modifiers) == static &&
                !Modifier.isAbstract(it.modifiers)) { "SNS native method contract: $name" }
        }
        private fun typedField(owner: Class<*>, name: String, type: Class<*>): Field =
            HostReflection.findField(owner, name).also { check(it.type == type) { "SNS native field contract: $name" } }
        private fun hex(bytes: ByteArray): String {
            val digits = "0123456789ABCDEF"
            return CharArray(bytes.size * 2).also { out ->
                bytes.forEachIndexed { index, value ->
                    val number = value.toInt() and 255
                    out[index * 2] = digits[number ushr 4]; out[index * 2 + 1] = digits[number and 15]
                }
            }.concatToString()
        }
    }
}
