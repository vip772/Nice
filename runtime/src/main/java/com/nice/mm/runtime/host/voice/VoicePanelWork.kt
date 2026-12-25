package com.nice.mm.runtime.host.voice

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoiceHiFi
import com.nice.mm.core.feature.VoicePanelSettings as S
import com.nice.mm.core.feature.VoicePreviewSettings.MAX_AUDIO_BYTES
import com.nice.mm.runtime.config.VoicePanelProtocol as P
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.ForwardHost
import com.nice.mm.runtime.host.forward.VoiceTransferFiles
import com.nice.mm.runtime.host.home.QQMusicSong
import java.io.File

/** Immutable window snapshot. The Nice process receives names and indices only. */
internal data class VoicePanelPage(
    val groups: List<VoiceLibrary.Group>,
    val group: Int,
    val rows: List<VoiceLibrary.Row>,
    val playlist: Boolean = false,
    val query: String = "",
    val songs: List<QQMusicSong> = emptyList(),
) {
    fun accepts(picking: Boolean, action: Int, index: Int): Boolean = when {
        picking -> action == P.COLLECT && index in groups.indices
        action == P.SELECT_PLAYLIST -> index == 0
        action == P.SELECT_GROUP -> index in groups.indices
        action == P.ADD_GROUP -> index == -1
        action == P.RENAME_GROUP -> index == -1 && !playlist
        action == P.DELETE_GROUP -> index == -1 && !playlist && !groups[group].isDefault
        action == P.SEARCH -> playlist && index == -1
        action == P.STOP_COMPARE -> index == -1
        action == P.PREVIEW_AUDIO || action == P.TOGGLE_AUDIO || action == P.COMPARE ->
            if (playlist) index in songs.indices else index in rows.indices
        action == P.DELETE || action == P.RENAME || action == P.SEND -> !playlist && index in rows.indices
        action == P.SEND_SONG -> playlist && index in songs.indices
        else -> false
    }
}

/** One worker owns local media, QQ requests, preview playback and the native sender. */
internal class VoicePanelWork(
    private val feature: FeatureContext,
    private val app: Application,
    private val source: VoicePreviewSource,
    private val current: () -> Boolean,
    private val sameAccount: () -> Boolean,
) : AutoCloseable {
    private val library by lazy {
        @Suppress("DEPRECATION")
        val media = app.externalMediaDirs?.firstOrNull { it != null }
            ?: File("/storage/emulated/0/Android/media/${app.packageName}")
        VoiceLibrary(media, current)
    }
    private val files = VoiceTransferFiles(feature, app, current)
    private val music = VoicePanelMusic(current)
    @Volatile private var sender: ForwardHost? = null
    @Volatile var displayMillis = 0

    fun open(): VoicePanelPage {
        HostEnvironment.requireWorker()
        val groups = library.groups()
        return VoicePanelPage(groups, 0, emptyList())
    }

    fun selectPlaylist(page: VoicePanelPage) = page.copy(
        group = 0,
        rows = emptyList(),
        playlist = true,
        query = "",
        songs = emptyList(),
    )

    fun select(page: VoicePanelPage, index: Int): VoicePanelPage {
        val group = page.groups[index]
        return page.copy(group = index, rows = library.rows(group), playlist = false, query = "", songs = emptyList())
    }

    fun search(page: VoicePanelPage, query: String): VoicePanelPage {
        check(page.playlist && current() && sameAccount())
        val keyword = query.trim()
        if (keyword.isBlank() || keyword.length > 255) throw VoiceLibrary.Problem("请输入有效的歌曲名或歌手")
        return page.copy(query = keyword, songs = music.search(keyword))
    }

    fun rename(page: VoicePanelPage, index: Int, name: String): VoicePanelPage {
        check(current() && sameAccount())
        val row = library.rename(page.groups[page.group], page.rows[index], name)
        return page.copy(rows = page.rows.toMutableList().also { it[index] = row })
    }

    fun delete(page: VoicePanelPage, index: Int): VoicePanelPage {
        check(current() && sameAccount())
        val group = page.groups[page.group]
        library.delete(group, page.rows[index])
        return page.copy(rows = page.rows.toMutableList().also { it.removeAt(index) })
    }

    fun addGroup(name: String): VoicePanelPage {
        check(current() && sameAccount())
        val created = library.addGroup(name)
        val groups = library.groups()
        val index = groups.indexOf(created)
        check(index >= 0)
        return VoicePanelPage(groups, index, library.rows(created))
    }

    fun renameGroup(page: VoicePanelPage, name: String): VoicePanelPage {
        check(current() && sameAccount() && !page.playlist)
        val renamed = library.renameGroup(page.groups[page.group], name)
        val groups = library.groups()
        val index = groups.indexOf(renamed)
        check(index >= 0)
        return VoicePanelPage(groups, index, library.rows(renamed))
    }

    fun deleteGroup(page: VoicePanelPage): VoicePanelPage {
        check(current() && sameAccount() && !page.playlist)
        library.deleteGroup(page.groups[page.group], page.rows, page.groups.first())
        val groups = library.groups()
        return VoicePanelPage(groups, 0, library.rows(groups.first()))
    }
    fun preview(page: VoicePanelPage, index: Int, player: VoicePanelPlayer): String? {
        check(current() && sameAccount())
        if (page.playlist) return music.resolve(page.songs[index])
        val file = library.selected(page.groups[page.group], page.rows[index])
        if (file.length() !in 1..MAX_AUDIO_BYTES)
            throw VoiceLibrary.Problem("语音文件为空或超过 10 MiB")
        player.stage(files.preparePanelPreview(file), current)
        return null
    }

    fun compare(page: VoicePanelPage, index: Int, player: VoicePanelPlayer, tone: VoiceHiFi) {
        check(current() && sameAccount())
        val local = if (page.playlist) null else library.selected(page.groups[page.group], page.rows[index])
        val audio = files.comparePanel(local, tone) { music.download(page.songs[index], it, high = true) }
        player.stage(audio, current)
    }
    /** A missing chat file may still be materializing in WeChat. Never use a favorite ID here. */
    fun collect(record: Any, id: Long, group: VoiceLibrary.Group): Boolean {
        val original = source.panelFile(record, id) ?: return false
        val size = original.length()
        val modified = original.lastModified()
        if (library.rows(group).size >= S.MAX_ROWS) throw VoiceLibrary.Problem("分组已满，请选择其他分组")
        val directory = library.directory(group)
        val clip = files.preparePanel(original)
        files.collectPanel(clip, directory) {
            current() && sameAccount() && source.voice(record) && source.messageId(record) == id && original.length() == size &&
                original.lastModified() == modified && library.directory(group) == directory
        }
        return true
    }

    fun send(page: VoicePanelPage, index: Int, talker: String, tone: VoiceHiFi?, valid: () -> Boolean): String? {
        val group = page.groups[page.group]
        val row = page.rows[index]
        val original = library.selected(group, row)
        if (row.size !in 1..MAX_AUDIO_BYTES)
            throw VoiceLibrary.Problem("语音文件为空或超过 10 MiB")
        val clip = files.preparePanel(original, tone)
        return submit(clip, talker, valid)
    }

    /** Download the QQ track, then reuse ForwardVoices so the chat receives a WeChat voice message. */
    fun sendSong(page: VoicePanelPage, index: Int, talker: String, tone: VoiceHiFi?, valid: () -> Boolean): String? {
        check(page.playlist && current() && sameAccount())
        val clip = try {
            files.preparePanelSong(tone) { target ->
                music.download(page.songs[index], target, high = tone != null)
                check(valid())
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            throw VoiceLibrary.Problem("歌曲临时空间不足")
        } catch (_: IllegalStateException) {
            throw VoiceLibrary.Problem("歌曲转换失败，请检查格式、时长或临时空间")
        }
        return submit(clip, talker, valid)
    }

    private fun submit(clip: VoiceTransferFiles.Merged, talker: String, valid: () -> Boolean): String? {
        if (!valid()) return null
        val voices = sender(valid).voices
        val accepted = voices.sendPlayback(talker, clip.file, true, clip.duration, { valid() },
            displayMillis = displayMillis.takeIf { it > 0 } ?: clip.duration)
        return clip.rates.takeIf { accepted }
    }

    private fun sender(valid: () -> Boolean): ForwardHost {
        val existing = sender
        if (existing != null) return existing
        return feature.withCapability(HostDomains.DIRECTORY) { directory ->
            val next = ForwardHost(feature, app, initializeDisk = false, borrowedDirectory = directory)
            try {
                next.withBorrowedDirectory(directory) {
                    check(next.sameAccount() && valid())
                    next.voices
                }
                next.also { sender = it }
            } catch (failure: Throwable) {
                next.close()
                throw failure
            }
        }
    }

    fun releaseOperation() {
        try {
            if (!files.clean()) files.close()
        } finally {
            music.cancel()
        }
    }

    fun stopWindow() = music.cancel()

    fun clean() = files.clean() && sender == null && music.clean()

    override fun close() {
        try { releaseOperation() } finally {
            sender?.close()
            sender = null
        }
    }
}