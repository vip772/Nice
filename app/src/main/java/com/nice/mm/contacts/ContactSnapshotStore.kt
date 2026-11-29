package com.nice.mm.contacts

import com.nice.mm.runtime.config.ContactDirectoryProtocol as Limits
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

internal interface ContactSnapshotCache {
    fun read(account: String): ContactSnapshot?
    fun write(snapshot: ContactSnapshot, active: () -> Boolean): Boolean
}

/** Worker-only cache in noBackupFilesDir. Complete snapshots only, never part of config backup. */
internal class ContactSnapshotStore(
    private val notification: Boolean = false,
    directoryProvider: () -> File,
) : ContactSnapshotCache {
    constructor(directory: File) : this(directoryProvider = { directory })
    private val directory by lazy(directoryProvider)
    private val version get() = if (notification) Limits.NOTIFICATION_VERSION else Limits.VERSION
    override fun read(account: String): ContactSnapshot? {
        if (!Limits.validAccount(account)) return null
        val file = path(account)
        if (!file.isFile || file.length() !in 1..MAX_FILE_BYTES) return null
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            DigestInputStream(BufferedInputStream(file.inputStream()), digest).use { stream ->
                val input = DataInputStream(stream)
                require(input.readInt() == MAGIC)
                val storedVersion = input.readInt()
                require(storedVersion == version || notification && storedVersion == Limits.LEGACY_NOTIFICATION_VERSION)
                require(input.readUTF() == account)
                val savedAt = input.readLong()
                require(savedAt > 0)
                val count = input.readInt()
                require(count in 0..Limits.MAX_CONTACTS)
                val rows = ArrayList<PaymentContact>(count)
                val ids = HashSet<String>(count)
                var chars = account.length
                repeat(count) {
                    if (Thread.currentThread().isInterrupted) throw IOException("Cancelled")
                    val id = input.readUTF()
                    val name = input.readUTF()
                    val avatar = input.readUTF()
                    val official = if (notification) input.readUnsignedByte().also { require(it == 0 || it == 1) } == 1 else false
                    val aliases = if (notification) {
                        val aliasCount = input.readInt()
                        require(aliasCount in 0..Limits.MAX_SEARCH_ALIASES)
                        List(aliasCount) { input.readUTF() }
                    } else emptyList()
                    val labels = if (notification && storedVersion == Limits.NOTIFICATION_VERSION) {
                        val labelCount = input.readInt()
                        require(labelCount in 0..Limits.MAX_LABELS)
                        List(labelCount) { input.readUTF() }
                    } else emptyList()
                    val row = PaymentContact(id, name, avatar, aliases, official, labels)
                    require(validRow(row) && ids.add(row.id))
                    chars += row.textChars()
                    require(chars <= Limits.MAX_TOTAL_CHARS)
                    rows.add(row)
                }
                val expected = digest.digest()
                stream.on(false)
                val stored = ByteArray(expected.size)
                input.readFully(stored)
                require(MessageDigest.isEqual(expected, stored) && input.read() == -1)
                ContactSnapshot(account, savedAt, rows)
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override fun write(snapshot: ContactSnapshot, active: () -> Boolean): Boolean {
        if (!active() || !validSnapshot(snapshot) ||
            (!notification && snapshot.contacts.any { it.official || it.searchAliases.isNotEmpty() || it.labels.isNotEmpty() })) return false
        val target = path(snapshot.account)
        val pending = File(directory, target.name + ".pending")
        return try {
            if (!directory.isDirectory && !directory.mkdirs()) return false
            directory.listFiles()?.filter { it.name.endsWith(".pending") }?.forEach { it.delete() }
            val digest = MessageDigest.getInstance("SHA-256")
            DigestOutputStream(BufferedOutputStream(pending.outputStream()), digest).use { stream ->
                val output = DataOutputStream(stream)
                output.writeInt(MAGIC)
                output.writeInt(version)
                output.writeUTF(snapshot.account)
                output.writeLong(snapshot.savedAtMillis)
                output.writeInt(snapshot.contacts.size)
                snapshot.contacts.forEach { row ->
                    if (!active() || Thread.currentThread().isInterrupted) throw IOException("Cancelled")
                    output.writeUTF(row.id)
                    output.writeUTF(row.name)
                    output.writeUTF(row.avatar)
                    if (notification) {
                        output.writeBoolean(row.official)
                        output.writeInt(row.searchAliases.size)
                        row.searchAliases.forEach(output::writeUTF)
                        output.writeInt(row.labels.size)
                        row.labels.forEach(output::writeUTF)
                    }
                }
                output.flush()
                val hash = digest.digest()
                stream.on(false)
                output.write(hash)
            }
            if (!active() || pending.length() > MAX_FILE_BYTES) return false
            // A failed move leaves the last complete snapshot intact; there is no delete/rename gap.
            Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
            target.setLastModified(snapshot.savedAtMillis)
            directory.listFiles()?.filter { it.name.matches(FILE_NAME) && it != target }
                ?.sortedByDescending { it.lastModified() }?.drop(MAX_ACCOUNTS - 1)?.forEach { it.delete() }
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } finally {
            pending.delete()
        }
    }

    private fun path(account: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(account.toByteArray(Charsets.UTF_8))
        val name = hash.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(directory, "$name.bin")
    }

    companion object {
        private const val MAGIC = 0x4E434431
        private const val MAX_FILE_BYTES = 8L * 1024 * 1024
        private const val MAX_ACCOUNTS = 3
        private val FILE_NAME = Regex("[0-9a-f]{64}\\.bin")

        fun validRow(row: PaymentContact): Boolean = row.id.isNotBlank() &&
            row.id.length <= Limits.MAX_ID_CHARS && row.name.length <= Limits.MAX_NAME_CHARS &&
            row.avatar.length <= Limits.MAX_AVATAR_CHARS && row.searchAliases.size <= Limits.MAX_SEARCH_ALIASES &&
            row.searchAliases.all { it.isNotBlank() && Limits.validSearchAlias(it) } &&
            row.searchAliases.distinct().size == row.searchAliases.size && row.labels.size <= Limits.MAX_LABELS &&
            row.labels.all(Limits::validLabel) && row.labels.distinct().size == row.labels.size

        private fun validSnapshot(snapshot: ContactSnapshot): Boolean {
            if (!Limits.validAccount(snapshot.account) || snapshot.savedAtMillis <= 0 ||
                snapshot.contacts.size > Limits.MAX_CONTACTS) return false
            val ids = HashSet<String>()
            var chars = snapshot.account.length
            for (row in snapshot.contacts) {
                if (!validRow(row) || !ids.add(row.id)) return false
                chars += row.textChars()
                if (chars > Limits.MAX_TOTAL_CHARS) return false
            }
            return true
        }
    }
}
