package com.nice.mm.runtime.host.voice

import com.nice.mm.core.feature.VoicePanelSettings as S
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.READ
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes

/** Worker only. Group 0 is the existing export directory, the rest are its immediate children. */
internal class VoiceLibrary(private val media: File, private val current: () -> Boolean) {
    data class Group(val folder: String, val key: Any?, val title: String = folder) {
        val isDefault get() = folder.isEmpty()
    }
    data class Row(val name: String, val size: Long, val modified: Long, val key: Any?)
    class Problem(val note: String) : Exception(note)

    private fun root(): File {
        if (!media.isDirectory && !media.mkdirs() && !media.isDirectory) throw Problem("语音目录不可用")
        var base = media
        for (part in listOf("Nice", "Voice")) {
            base = File(base, part)
            if (!base.exists()) base.mkdir()
            if (!Files.isDirectory(base.toPath(), NOFOLLOW_LINKS)) throw Problem("语音目录不可用")
        }
        return base
    }

    private fun attributes(file: File) = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
    private fun valid(name: String) = name.isNotBlank() && !name.startsWith('.') &&
        name.none { it == '/' || it == '\\' || it.isISOControl() } && name.toByteArray().size <= 255

    // The label belongs to this media directory. Its root always keeps the same identity.
    private fun defaultTitle(root: File): String? {
        val file = File(root, DEFAULT_LABEL)
        val attrs = try { attributes(file) } catch (_: NoSuchFileException) { return DEFAULT_TITLE }
        if (!attrs.isRegularFile || attrs.size() !in 1L..255L) return null
        val bytes = ByteBuffer.allocate(attrs.size().toInt())
        Files.newByteChannel(file.toPath(), READ, NOFOLLOW_LINKS).use { channel ->
            while (bytes.hasRemaining()) if (channel.read(bytes) <= 0) return null
        }
        val value = bytes.array().toString(Charsets.UTF_8)
        return value.takeIf { it != "歌单" && valid(it) && it == it.trim() && it.toByteArray().contentEquals(bytes.array()) }
    }

    private fun renameDefault(group: Group, root: File, name: String): Group {
        if (defaultTitle(root) != group.title) throw Problem("默认分组名称已变化或损坏，请检查语音目录")
        if (group.title == name) return group
        if (name != DEFAULT_TITLE && Files.isDirectory(root.toPath().resolve(name), NOFOLLOW_LINKS))
            throw Problem("同名分组已存在")
        val temp = Files.createTempFile(root.toPath(), ".nice-label-", ".part")
        try {
            Files.write(temp, name.toByteArray())
            check(current() && !Thread.currentThread().isInterrupted)
            Files.move(temp, root.toPath().resolve(DEFAULT_LABEL), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
        return group.copy(title = name)
    }

    fun groups(): List<Group> {
        val root = root()
        val title = defaultTitle(root) ?: DEFAULT_TITLE
        val result = arrayListOf(Group("", attributes(root).fileKey(), title))
        Files.newDirectoryStream(root.toPath()).use { paths ->
            for (path in paths) {
                check(current() && !Thread.currentThread().isInterrupted)
                val name = path.fileName.toString()
                if (!valid(name) || !Files.isDirectory(path, NOFOLLOW_LINKS)) continue
                if (result.size == S.MAX_GROUPS) throw Problem("语音分组超过上限（含默认组 ${S.MAX_GROUPS} 个）")
                val label = if (name == "歌单" || name == DEFAULT_TITLE || name == title) "$name/" else name
                result.add(Group(name, attributes(path.toFile()).fileKey(), label))
            }
        }
        return result.sortedBy { it.folder }
    }

    fun directory(group: Group): File {
        val root = root()
        require(group.folder.isEmpty() || valid(group.folder))
        val dir = if (group.folder.isEmpty()) root else File(root, group.folder)
        val attrs = attributes(dir)
        if (!attrs.isDirectory || attrs.fileKey() != group.key) throw Problem("分组已变化，请重新打开面板")
        return dir
    }

    fun addGroup(name: String): Group {
        val folder = name.trim()
        if (!valid(folder)) throw Problem("分组名为空、过长或包含非法字符")
        val root = root()
        val existing = groups()
        checkCustomName(folder, existing.first().title)
        if (existing.size >= S.MAX_GROUPS) throw Problem("分组已达到上限")
        val target = root.toPath().resolve(folder)
        if (Files.exists(target, NOFOLLOW_LINKS)) throw Problem("同名分组已存在")
        check(current() && !Thread.currentThread().isInterrupted)
        try { Files.createDirectory(target) }
        catch (_: java.nio.file.FileAlreadyExistsException) { throw Problem("同名分组已存在") }
        return Group(folder, attributes(target.toFile()).fileKey())
    }

    private fun checkCustomName(name: String, default: String) {
        if (name == "歌单" || name == DEFAULT_TITLE || name == default) throw Problem("该名称已由固定分组使用")
    }
    fun renameGroup(group: Group, name: String): Group {
        val folder = name.trim()
        if (!valid(folder)) throw Problem("分组名为空、过长或包含非法字符")
        val source = directory(group)
        if (folder == "歌单") throw Problem("该名称已由固定分组使用")
        if (group.isDefault) return renameDefault(group, source, folder)
        if (folder == group.folder) return group
        checkCustomName(folder, defaultTitle(source.parentFile!!) ?: DEFAULT_TITLE)
        val target = source.toPath().resolveSibling(folder)
        if (Files.exists(target, NOFOLLOW_LINKS)) throw Problem("同名分组已存在")
        check(current() && !Thread.currentThread().isInterrupted)
        try { Files.move(source.toPath(), target) }
        catch (_: java.nio.file.FileAlreadyExistsException) { throw Problem("同名分组已存在") }
        return Group(folder, attributes(target.toFile()).fileKey())
    }


    /** Move only the confirmed rows. Never recursively remove a directory or replace a file. */
    fun deleteGroup(group: Group, expected: List<Row>, destination: Group) {
        if (group.isDefault || !destination.isDefault) throw Problem("默认分组不可删除")
        val source = directory(group).toPath()
        val target = directory(destination).toPath()
        val remaining = expected.associateByTo(HashMap()) { it.name }
        Files.newDirectoryStream(source).use { paths ->
            for (path in paths) {
                check(current() && !Thread.currentThread().isInterrupted)
                val row = remaining.remove(path.fileName.toString())
                    ?: throw Problem("分组内容已变化或含其他文件，请检查目录后重试")
                if (snapshot(path.toFile()) != row) throw Problem("语音已变化，请重新打开面板")
                if (Files.exists(target.resolve(row.name), NOFOLLOW_LINKS))
                    throw Problem("默认分组中已有同名文件，请先重命名语音")
            }
        }
        if (remaining.isNotEmpty()) throw Problem("分组内容已变化，请重新打开面板")
        if (expected.isNotEmpty() && rows(destination).size + expected.size > S.MAX_ROWS)
            throw Problem("移入后默认分组将超过 ${S.MAX_ROWS} 条，请先整理语音")

        var moved = 0
        try {
            for (row in expected) {
                val file = selected(group, row)
                check(current() && !Thread.currentThread().isInterrupted)
                Files.move(file.toPath(), target.resolve(row.name))
                moved++
            }
            check(current() && !Thread.currentThread().isInterrupted)
            Files.delete(directory(group).toPath()) // Only succeeds if the original directory is empty.
        } catch (failure: Exception) {
            var restored = true
            for (i in moved - 1 downTo 0) {
                val row = expected[i]
                try {
                    val file = selected(destination, row)
                    Files.move(file.toPath(), directory(group).toPath().resolve(row.name))
                } catch (_: Exception) {
                    restored = false
                }
            }
            if (!restored) throw Problem("分组未删除，部分语音已移入默认分组，请重新打开面板核对")
            throw failure
        }
    }

    private fun snapshot(file: File): Row? {
        val attrs = attributes(file)
        if (!attrs.isRegularFile) return null
        return Row(file.name, attrs.size(), attrs.lastModifiedTime().toMillis(), attrs.fileKey())
    }

    fun rows(group: Group): List<Row> {
        val result = ArrayList<Row>()
        Files.newDirectoryStream(directory(group).toPath()).use { paths ->
            for (path in paths) {
                check(current() && !Thread.currentThread().isInterrupted)
                val file = path.toFile()
                if (!valid(file.name) || file.extension.lowercase() !in EXTENSIONS) continue
                val row = try { snapshot(file) } catch (_: java.nio.file.NoSuchFileException) { null } ?: continue
                if (result.size == S.MAX_ROWS) throw Problem("分组超过 ${S.MAX_ROWS} 条，请分到其他目录")
                result.add(row)
            }
        }
        return result.sortedWith(compareByDescending<Row> { it.modified }.thenBy { it.name })
    }

    fun selected(group: Group, row: Row): File {
        require(valid(row.name))
        val file = File(directory(group), row.name)
        if (snapshot(file) != row) throw Problem("语音文件已变化，请重新打开面板")
        return file
    }

    fun rename(group: Group, row: Row, base: String): Row {
        val file = selected(group, row)
        val stem = base.trim()
        val name = "$stem.${file.extension}"
        if (!valid(stem) || !valid(name)) throw Problem("文件名为空、过长或包含非法字符")
        if (name == row.name) return row
        val target = file.toPath().resolveSibling(name)
        if (Files.exists(target, NOFOLLOW_LINKS)) throw Problem("同名语音已存在")
        check(current() && !Thread.currentThread().isInterrupted)
        Files.move(file.toPath(), target) // no REPLACE_EXISTING; never remove the old file on failure
        return row.copy(name = name)
    }

    fun delete(group: Group, row: Row) {
        val file = selected(group, row)
        check(current() && !Thread.currentThread().isInterrupted)
        try { Files.delete(file.toPath()) }
        catch (_: java.nio.file.NoSuchFileException) { throw Problem("语音文件已不存在") }
    }

    private companion object {
        const val DEFAULT_TITLE = "默认"
        const val DEFAULT_LABEL = ".nice-default-name"
        val EXTENSIONS = setOf("silk", "slk", "amr", "voice", "mp3", "m4a", "aac", "mp4", "ogg", "opus", "wav", "flac")
    }
}
