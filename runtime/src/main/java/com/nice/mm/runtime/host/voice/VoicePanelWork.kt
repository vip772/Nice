package com.nice.mm.runtime.host.voice

import android.app.Application
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoicePanelSettings as S
import com.nice.mm.runtime.config.VoicePanelProtocol as P
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.ForwardHost
import com.nice.mm.runtime.host.forward.VoiceTransferFiles
import java.io.File

/** Immutable snapshot: a caller may select an index, never supply a path or a recipient. */
internal data class VoicePanelPage(
    val groups: List<VoiceLibrary.Group>,
    val group: Int,
    val rows: List<VoiceLibrary.Row>,
) {
    fun accepts(picking: Boolean, action: Int, index: Int): Boolean = when (action) {
        P.COLLECT -> picking && index in groups.indices
        P.SELECT_GROUP -> !picking && index in groups.indices
        P.RENAME, P.SEND -> !picking && index in rows.indices
        else -> false
    }
}

/** Single worker. The player and bulk forwarder do not own this sender or its work directory. */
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
    @Volatile private var sender: ForwardHost? = null

    fun open(): VoicePanelPage {
        HostEnvironment.requireWorker()
        val groups = library.groups()
        return VoicePanelPage(groups, 0, emptyList())
    }

    fun select(page: VoicePanelPage, index: Int) = page.copy(group = index, rows = library.rows(page.groups[index]))

    fun rename(page: VoicePanelPage, index: Int, name: String): VoicePanelPage {
        check(current() && sameAccount())
        val row = library.rename(page.groups[page.group], page.rows[index], name)
        return page.copy(rows = page.rows.toMutableList().also { it[index] = row })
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

    fun send(page: VoicePanelPage, index: Int, talker: String, valid: () -> Boolean): Boolean {
        val group = page.groups[page.group]
        val row = page.rows[index]
        if (row.size !in 1..com.nice.mm.core.feature.VoicePreviewSettings.MAX_AUDIO_BYTES)
            throw VoiceLibrary.Problem("语音文件为空或超过 10 MiB")
        val clip = files.preparePanel(library.selected(group, row))
        library.selected(group, row)
        if (!valid()) return false
        val host = sender ?: feature.withCapability(HostDomains.DIRECTORY) { directory ->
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
        return host.voices.sendPlayback(talker, clip.file, true, clip.duration) { valid() }
    }

    fun releaseFiles() { if (!files.clean()) files.close() }
    fun clean() = files.clean() && sender == null
    override fun close() {
        try { releaseFiles() } finally { sender?.close(); sender = null }
    }
}
