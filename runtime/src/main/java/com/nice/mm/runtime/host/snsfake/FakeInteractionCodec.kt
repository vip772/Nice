package com.nice.mm.runtime.host.snsfake

import com.nice.mm.core.feature.SnsWire
import java.io.ByteArrayOutputStream

internal data class FakeLike(val wxId: String, val displayName: String)
internal data class FakeComment(
    val id: String,
    val authorWxId: String,
    val authorDisplayName: String,
    val content: String,
    val createTimeMillis: Long
)
internal data class FakeEntry(
    val likes: List<FakeLike> = emptyList(),
    val comments: List<FakeComment> = emptyList(),
    val pendingLikes: List<FakeLike> = emptyList(),
    val pendingComments: List<FakeComment> = emptyList()
) {
    val isEmpty: Boolean get() = likes.isEmpty() && comments.isEmpty() &&
        pendingLikes.isEmpty() && pendingComments.isEmpty()
}

/** Shared 3180/3220 wire contract. Unknown fields and real nodes are copied byte-for-byte.
 * No host objects, contacts or caches are accessed by merge.
 * Oversize/malformed input is explicitly rejected, never silently truncated/acknowledged.
 */
internal class FakeInteractionCodec(private val clock: () -> Long = System::currentTimeMillis) {
    private data class Part(
        val field: Int, val wire: Int, val start: Int, val payload: Int,
        val end: Int, val number: Long
    )
    private data class Identity(val user: String, val type: Int, val id: Int)

    fun commentNodeId(id: String): Int = stableNodeId("comment:$id")

    fun matchesFakeCommentNode(bytes: ByteArray, entry: FakeEntry): Boolean {
        val node = identity(bytes)
        return node.type == 2 && (entry.comments.asSequence() + entry.pendingComments.asSequence())
            .any { node.id == commentNodeId(it.id) && node.user == it.authorWxId }
    }

    fun matchesFakeCommentId(reply: Long, entry: FakeEntry): Boolean {
        // Native long callers can carry either sign-extended int32 or uint32.
        if (reply != reply.toInt().toLong() && reply != (reply.toInt().toLong() and 0xffffffffL)) return false
        return (entry.comments.asSequence() + entry.pendingComments.asSequence())
            .any { commentNodeId(it.id) == reply.toInt() }
    }

    fun merge(
        source: ByteArray,
        entry: FakeEntry,
        knownEntry: FakeEntry = entry,
        includeLikes: Boolean,
        includeComments: Boolean
    ): ByteArray {
        require(source.isNotEmpty() && source.size <= MAX_BYTES) { "SNS interaction payload budget" }
        require(entry.likes.size.toLong() + entry.comments.size + entry.pendingLikes.size +
            entry.pendingComments.size + knownEntry.likes.size + knownEntry.comments.size +
            knownEntry.pendingLikes.size + knownEntry.pendingComments.size <= MAX_ENTRY_ITEMS) {
            "SNS interaction entry budget"
        }
        val parts = parse(source)
        val knownLikes = HashSet<Pair<Int, String>>()
        val knownComments = HashSet<Pair<Int, String>>()
        fun includeKnown(record: FakeEntry) {
            record.likes.mapTo(knownLikes) { stableNodeId("like:${it.wxId}") to it.wxId }
            record.pendingLikes.mapTo(knownLikes) { stableNodeId("like:${it.wxId}") to it.wxId }
            record.comments.mapTo(knownComments) { commentNodeId(it.id) to it.authorWxId }
            record.pendingComments.mapTo(knownComments) { commentNodeId(it.id) to it.authorWxId }
        }
        includeKnown(knownEntry)
        if (entry !== knownEntry) includeKnown(entry)
        val realLikes = ArrayList<ByteArray>()
        val realComments = ArrayList<ByteArray>()
        val realUsers = HashSet<String>()
        val previousLikes = HashMap<Pair<Int, String>, ByteArray>()
        var removedLikes = 0
        var removedComments = 0
        for (part in parts) {
            if (part.field != 9 && part.field != 12) continue
            require(part.wire == 2) { "SNS interaction list wire" }
            val bytes = source.copyOfRange(part.payload, part.end)
            val node = identity(bytes)
            val key = node.id to node.user
            val expected = if (part.field == 9) 1 else 2
            val known = if (expected == 1) knownLikes else knownComments
            val ownsType = if (expected == 1) includeLikes || knownLikes.isNotEmpty() else includeComments || knownComments.isNotEmpty()
            val fake = ownsType && node.type == expected &&
                ((node.id and 0xc0000000.toInt()) == Int.MIN_VALUE || key in known)
            if (fake) {
                if (expected == 1) { removedLikes++; previousLikes[key] = bytes }
                else removedComments++
            } else if (expected == 1) {
                if (realUsers.add(node.user)) realLikes.add(bytes)
            } else realComments.add(bytes)
        }
        val realLikeSize = realLikes.size
        val realCommentSize = realComments.size
        if (includeLikes) for (like in entry.likes) {
            if (!realUsers.add(like.wxId)) continue
            val id = stableNodeId("like:${like.wxId}")
            // Preserve a previous fake like's time for byte-idempotent reapply.
            val previous = previousLikes[id to like.wxId]
            val time = previous?.let { SnsWire.parse(it)?.number(6) }?.toInt()
                ?: (clock() / 1000L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
            realLikes.add(node(like.wxId, like.displayName, "", 1, time, id))
        }
        if (includeComments) for (comment in entry.comments.distinctBy { it.id }) {
            realComments.add(node(comment.authorWxId, comment.authorDisplayName, comment.content, 2,
                (comment.createTimeMillis / 1000L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt(),
                commentNodeId(comment.id)))
        }
        val addedLikes = realLikes.size - realLikeSize
        val addedComments = realComments.size - realCommentSize
        if (removedLikes == 0 && removedComments == 0 && addedLikes == 0 && addedComments == 0) return source
        val replacements = HashMap<Int, ByteArray>()
        for (field in intArrayOf(7, 8, 10, 11)) {
            val existing = parts.filter { it.field == field }
            require(existing.size <= 1 && existing.all { it.wire == 0 }) { "SNS interaction count wire" }
            val old = existing.firstOrNull()?.number?.toInt() ?: 0
            val like = field == 7 || field == 8
            val count = maxOf(old.toLong() - (if (like) removedLikes else removedComments),
                (if (like) realLikeSize else realCommentSize).toLong()) +
                (if (like) addedLikes else addedComments)
            require(count in 0..Int.MAX_VALUE.toLong()) { "SNS interaction count overflow" }
            replacements[field] = ByteArrayOutputStream().also { integer(it, field, count) }.toByteArray()
        }
        replacements[9] = listBytes(9, realLikes)
        replacements[12] = listBytes(12, realComments)
        val written = HashSet<Int>()
        val out = ByteArrayOutputStream()
        for (part in parts) {
            val replacement = replacements[part.field]
            if (replacement == null) out.write(source, part.start, part.end - part.start)
            else if (written.add(part.field)) out.write(replacement)
        }
        for (field in 7..12) if (written.add(field)) out.write(replacements.getValue(field))
        require(out.size() <= MAX_BYTES) { "SNS interaction output budget" }
        val result = out.toByteArray()
        return if (result.contentEquals(source)) source else result
    }

    private fun identity(bytes: ByteArray): Identity {
        val wire = requireNotNull(SnsWire.parse(bytes)) { "SNS interaction node wire" }
        val user = wire.text(1).orEmpty()
        // Missing optional ID/type on a genuine node must not cause its removal.
        return Identity(user, wire.number(4)?.toInt() ?: 0, wire.number(7)?.toInt() ?: 0)
    }

    private fun node(user: String, name: String, text: String, type: Int, time: Int, id: Int): ByteArray {
        require(user.isNotBlank() && user.length <= 512 && name.length <= 1024 && text.length <= 1000) {
            "SNS interaction text budget"
        }
        return ByteArrayOutputStream().also {
            bytes(it, 1, user.toByteArray(Charsets.UTF_8))
            bytes(it, 2, name.trim().ifEmpty { user }.toByteArray(Charsets.UTF_8))
            integer(it, 3, 0); integer(it, 4, type.toLong())
            if (text.isNotEmpty()) bytes(it, 5, text.toByteArray(Charsets.UTF_8))
            integer(it, 6, time.toLong()); integer(it, 7, id.toLong())
        }.toByteArray()
    }

    private fun listBytes(field: Int, nodes: List<ByteArray>): ByteArray =
        ByteArrayOutputStream().also { out -> nodes.forEach { bytes(out, field, it) } }.toByteArray()

    private fun parse(bytes: ByteArray): List<Part> {
        val result = ArrayList<Part>()
        var pos = 0
        fun varint(): Long {
            var value = 0L
            for (shift in 0..63 step 7) {
                require(pos < bytes.size) { "Truncated SNS varint" }
                val next = bytes[pos++].toInt() and 255
                require(shift != 63 || next and 254 == 0) { "Overflow SNS varint" }
                value = value or ((next and 127).toLong() shl shift)
                if (next and 128 == 0) return value
            }
            throw IllegalArgumentException("Invalid SNS varint")
        }
        while (pos < bytes.size) {
            require(result.size < MAX_FIELDS) { "SNS field budget" }
            val start = pos
            val tag = varint()
            require(tag > 0 && tag ushr 3 in 1..0x1fffffffL) { "Invalid SNS tag" }
            val type = (tag and 7).toInt()
            var payload = pos
            var number = 0L
            when (type) {
                0 -> number = varint()
                1 -> pos += 8
                2 -> {
                    val size = varint()
                    require(size >= 0 && size <= bytes.size - pos) { "Invalid SNS length" }
                    payload = pos; pos += size.toInt()
                }
                5 -> pos += 4
                else -> throw IllegalArgumentException("Unsupported SNS wire")
            }
            require(pos <= bytes.size) { "Truncated SNS field" }
            result.add(Part((tag ushr 3).toInt(), type, start, payload, pos, number))
        }
        return result
    }

    private fun bytes(out: ByteArrayOutputStream, field: Int, value: ByteArray) {
        varint(out, (field.toLong() shl 3) or 2); varint(out, value.size.toLong()); out.write(value)
    }
    private fun integer(out: ByteArrayOutputStream, field: Int, value: Long) {
        varint(out, field.toLong() shl 3); varint(out, value)
    }
    private fun varint(out: ByteArrayOutputStream, value: Long) {
        var rest = value
        while (rest and -128L != 0L) { out.write(((rest and 127) or 128).toInt()); rest = rest ushr 7 }
        out.write(rest.toInt())
    }

    companion object {
        const val MAX_BYTES = SnsWire.MAX_BYTES
        const val MAX_FIELDS = 4096
        const val MAX_ENTRY_ITEMS = 8192
        fun stableNodeId(value: String): Int = Int.MIN_VALUE or (value.hashCode() and 0x3fffffff)
    }
}
