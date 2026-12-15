package com.nice.mm.runtime.host.realtail

import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.security.MessageDigest
import java.util.Base64
import java.util.LinkedHashMap

/** Exact Pat template boundary. Only scalar event identities survive the synchronous call. */
internal class GroupRealNameTailPat(loader: ClassLoader, profile: HostProfile) : AutoCloseable {
    private val modern = profile == HostProfile.V8080_3220
    private val type = Class.forName(if (modern) "gd5.qd5" else "pc5.cc5", false, loader)
    val entryPoint = Class.forName(if (modern) "mw3.r" else "nv3.r", false, loader)
        .getDeclaredMethod(if (modern) "Jj" else "gj", type, String::class.java).also {
            require(!Modifier.isStatic(it.modifiers) && it.returnType == Class.forName(if (modern) "nw3.p" else "ov3.p", false, loader))
            it.isAccessible = true
        }
    private val from = field("d", String::class.java)
    private val patted = field("e", String::class.java)
    private val template = field("f", String::class.java)
    private val created = field("g", java.lang.Long.TYPE)
    private val serverId = field("i", java.lang.Long.TYPE)
    private val recent = LinkedHashMap<String, Long>()
    private var bytes = 0L
    private var closed = false

    @Synchronized
    fun sender(value: Any?, now: Long = System.currentTimeMillis()): String? {
        if (closed || !type.isInstance(value)) return null
        val member = from.get(value) as? String ?: return null
        val target = patted.get(value) as? String ?: return null
        val text = (template.get(value) as? String).orEmpty()
        if (member.isEmpty() || target.isEmpty()) return null
        // Reject oversized source keys before allocating their canonical digest or retaining state.
        val inputWeight = 320L + 2L * (member.length.toLong() + target.length + text.length + 48)
        if (inputWeight > MAX_BYTES) return null
        val time = created.getLong(value)
        if (time > 0) {
            val millis = if (time > 100_000_000_000L) time else time * 1000L
            if (kotlin.math.abs(now - millis) > WINDOW_MS) return null
        }
        // Keep the source event identity without retaining its template text beyond this callback.
        val key = "$member:$target:${serverId.getLong(value)}:$time:${templateToken(text)}"
        val entryWeight = weight(key)
        if (entryWeight > MAX_BYTES) return null
        val previous = recent.put(key, now)
        if (previous != null) {
            if (now - previous < WINDOW_MS) return null
        } else bytes += weight(key)
        val iterator = recent.entries.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (now - item.value > WINDOW_MS) {
                bytes -= weight(item.key)
                iterator.remove()
            }
        }
        while (recent.size > MAX_EVENTS || bytes > MAX_BYTES) {
            val oldest = recent.entries.iterator()
            bytes -= weight(oldest.next().key)
            oldest.remove()
        }
        return member
    }

    @Synchronized
    override fun close() {
        closed = true
        recent.clear()
        bytes = 0L
    }

    private fun field(name: String, expected: Class<*>): Field = HostReflection.findField(type, name).also {
        require(it.type == expected && !Modifier.isStatic(it.modifiers))
        it.isAccessible = true
    }

    private fun templateToken(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        value.forEach { character ->
            digest.update((character.code ushr 8).toByte())
            digest.update(character.code.toByte())
        }
        return Base64.getEncoder().encodeToString(digest.digest())
    }

    private fun weight(key: String) = 320L + 2L * key.length

    private companion object {
        const val WINDOW_MS = 300_000L
        const val MAX_EVENTS = 128
        const val MAX_BYTES = 128L * 1024
    }
}
