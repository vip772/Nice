package com.nice.mm.runtime.host.voice

import com.nice.mm.core.feature.VoicePanelSettings as S
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.attribute.BasicFileAttributes

/** Worker only. Group 0 is the existing export directory, the rest are its immediate children. */
internal class VoiceLibrary(private val media: File, private val current: () -> Boolean) {
    data class Group(val folder: String, val key: Any?) {
        val title get() = when (folder) {
            "" -> "默认"
            "默认", "歌单" -> "$folder/"
            else -> folder
        }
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

    fun groups(): List<Group> {
        val root = root()
        val result = arrayListOf(Group("", attributes(root).fileKey()))
        Files.newDirectoryStream(root.toPath()).use { paths ->
            for (path in paths) {
                check(current() && !Thread.currentThread().isInterrupted)
                val name = path.fileName.toString()
                if (!valid(name) || !Files.isDirectory(path, NOFOLLOW_LINKS)) continue
                if (result.size == S.MAX_GROUPS) throw Problem("语音分组超过上限（含默认组 ${S.MAX_GROUPS} 个）")
                result.add(Group(name, attributes(path.toFile()).fileKey()))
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
        if (folder == "歌单" || folder == "默认") throw Problem("该名称已由固定分组使用")
        if (!valid(folder)) throw Problem("分组名为空、过长或包含非法字符")
        val root = root()
        if (groups().size >= S.MAX_GROUPS) throw Problem("分组已达到上限")
        val target = root.toPath().resolve(folder)
        if (Files.exists(target, NOFOLLOW_LINKS)) throw Problem("同名分组已存在")
        check(current() && !Thread.currentThread().isInterrupted)
        try { Files.createDirectory(target) }
        catch (_: java.nio.file.FileAlreadyExistsException) { throw Problem("同名分组已存在") }
        return Group(folder, attributes(target.toFile()).fileKey())
    }

    fun renameGroup(group: Group, name: String): Group {
        if (group.folder.isEmpty()) throw Problem("默认分组不可重命名")
        val folder = name.trim()
        if (folder == "歌单" || folder == "默认") throw Problem("该名称已由固定分组使用")
        if (!valid(folder)) throw Problem("分组名为空、过长或包含非法字符")
        val source = directory(group)
        if (folder == group.folder) return group
        val target = source.toPath().resolveSibling(folder)
        if (Files.exists(target, NOFOLLOW_LINKS)) throw Problem("同名分组已存在")
        check(current() && !Thread.currentThread().isInterrupted)
        try { Files.move(source.toPath(), target) }
        catch (_: java.nio.file.FileAlreadyExistsException) { throw Problem("同名分组已存在") }
        return Group(folder, attributes(target.toFile()).fileKey())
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
        val EXTENSIONS = setOf("silk", "slk", "amr", "voice", "mp3", "m4a", "aac", "mp4", "ogg", "opus", "wav", "flac")
    }
}
