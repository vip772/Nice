package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.os.Bundle
import com.nice.mm.runtime.host.HostEnvironment
import java.io.File

internal class MessageForwardSystemShare(
    private val host: ForwardHost
) {
    fun share(activity: Activity, snapshot: SelectedMessageSnapshot): String? {
        val type = snapshot.type and 0xffff
        if (type == 1) {
            val text = snapshot.retransmit?.content.orEmpty().ifBlank { snapshot.content }
            return shareText(activity, text, "消息内容为空")
        }

        val file = shareFile(snapshot) ?: return "该消息暂不支持系统分享"
        if (!file.isFile) return "分享文件不存在"
        return shareFile(activity, file, shareMimeType(type, file))
    }

    fun shareFavorite(activity: Activity, type: Int, text: String, path: String?): String? {
        if (type == 1) return shareText(activity, text, "收藏内容为空")
        if (type != 2 && type != 4) return "该收藏类型暂不支持系统分享"
        val file = path?.takeIf { it.isNotBlank() }?.let(::File)
            ?: return "收藏文件不存在"
        if (!file.isFile) return "收藏文件不存在"
        val mimeType = if (type == 2) "image/*" else "video/*"
        return shareFile(activity, file, mimeType)
    }

    fun shareSns(activity: Activity, prepared: PreparedSnsForward): String? {
        if (prepared.video.isNotBlank()) {
            val file = File(prepared.video)
            if (!file.isFile) return "朋友圈视频文件不存在"
            return shareFiles(activity, listOf(file), "video/*", prepared.text)
        }
        if (prepared.images.isNotEmpty()) {
            val files = prepared.images.map(::File)
            if (files.any { !it.isFile }) return "部分朋友圈图片文件不存在"
            return shareFiles(activity, files, "image/*", prepared.text)
        }
        return shareText(activity, prepared.text, "朋友圈内容为空")
    }

    private fun shareText(activity: Activity, text: String, emptyMessage: String): String? {
        if (text.isBlank()) return emptyMessage
        return launch(
            activity,
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
        )
    }

    private fun shareFile(activity: Activity, file: File, mimeType: String): String? {
        return shareFiles(activity, listOf(file), mimeType, "")
    }

    private fun shareFiles(
        activity: Activity,
        files: List<File>,
        mimeType: String,
        text: String
    ): String? {
        HostEnvironment.requireWorker()
        if (files.isEmpty() || files.size > 9) return "分享文件数量无效"
        val uris = ArrayList<Uri>()
        try {
            host.disk.retain(files.map { it.path }).use {
                files.forEach { file ->
                    if (!host.sameAccount()) error("Forward account changed")
                    uris.add(copyForShare(file))
                }
            }
        } catch (failure: Throwable) {
            uris.forEach(::abort)
            host.context.report(failure)
            return "分享文件准备失败或空间不足"
        }
        val multiple = uris.size > 1
        val intent = Intent(if (multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
            type = mimeType
            if (multiple) {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            } else {
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
            if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
            clipData = ClipData.newUri(activity.contentResolver, files.first().name, uris.first()).apply {
                for (index in 1 until uris.size) addItem(ClipData.Item(uris[index]))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launch(activity, intent, uris)
    }

    private fun launch(activity: Activity, intent: Intent, files: List<Uri> = emptyList()): String? {
        val accepted = host.main.post {
            if (activity.isFinishing || activity.isDestroyed) {
                cleanup(files)
                return@post
            }
            try {
                val chooser = Intent.createChooser(intent, "分享消息").apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = intent.clipData
                }
                activity.startActivity(chooser)
            } catch (failure: RuntimeException) {
                host.context.report(failure)
                cleanup(files)
                android.widget.Toast.makeText(activity, "没有可用的分享应用", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        if (!accepted) { files.forEach(::abort); return "分享页面不可用" }
        return null
    }

    private fun cleanup(files: List<Uri>) {
        if (files.isEmpty()) return
        try { host.context.submit { files.forEach(::abort) } }
        catch (failure: java.util.concurrent.RejectedExecutionException) { host.context.report(failure) }
    }

    private fun copyForShare(file: File): Uri {
        val size = file.length()
        check(size in 1..ForwardShareFiles.MAX_FILE && file.canRead())
        val resolver = host.application.contentResolver
        val staged = resolver.call(ForwardShareProvider.ROOT, "stage", null, Bundle().apply {
            putLong("bytes", size); putString("extension", file.extension)
        })
        check(staged?.getBoolean("ok") == true)
        val token = checkNotNull(staged.getString("token"))
        val uri = Uri.parse(checkNotNull(staged.getString("uri")))
        var committed = false
        try {
            file.inputStream().use { input ->
                checkNotNull(resolver.openOutputStream(uri, "w")).use { output ->
                    val buffer = ByteArray(8192)
                    var copied = 0L
                    while (true) {
                        check(host.sameAccount() && !Thread.currentThread().isInterrupted)
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        check(copied <= size)
                        output.write(buffer, 0, count)
                    }
                    check(copied == size)
                }
            }
            check(resolver.call(ForwardShareProvider.ROOT, "commit", token, null)?.getBoolean("ok") == true)
            committed = true
            // The provider now owns the bounded, expiring copy independently of the feature/process.
            return uri
        } finally { if (!committed) abort(uri) }
    }

    private fun abort(uri: Uri) {
        try { host.application.contentResolver.call(ForwardShareProvider.ROOT, "abort", uri.lastPathSegment, null) }
        catch (failure: RuntimeException) { host.context.report(failure) }
    }

    private fun shareFile(snapshot: SelectedMessageSnapshot): File? {
        val type = snapshot.type and 0xffff
        val path = when (type) {
            3 -> host.mediaFiles.image(snapshot)
            43, 62 -> host.mediaFiles.video(snapshot)
            34 -> snapshot.voicePath
            47 -> snapshot.retransmit?.fileName.orEmpty()
            else -> ""
        }
        return path.takeIf { it.isNotBlank() }?.let(::File)
    }

    private fun shareMimeType(type: Int, file: File): String {
        return when (type) {
            3, 47 -> "image/*"
            34 -> "audio/*"
            43, 62 -> "video/*"
            else -> {
                val extension = file.extension.lowercase()
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
                    ?: "application/octet-stream"
            }
        }
    }

}
