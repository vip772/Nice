package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.app.Application
import android.content.Intent
import com.nice.mm.runtime.host.monet.MonetUiTheme
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.config.ContactDirectoryProtocol
import com.nice.mm.runtime.config.ForwardPickerProtocol as P
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.config.VoicePlaybackInfo
import java.lang.ref.WeakReference

/** One operation window. All child pages replace its content after the client hides the previous card. */
internal class ForwardUi(private val context: FeatureContext,
    @Suppress("UNUSED_PARAMETER") application: Application) : AutoCloseable {
    private val session = Binder()
    @Volatile private var current: Connection? = null
    @Volatile private var closed = false
    private var replacing: Connection? = null

    internal class Page(
        val title: String, val summary: String, val kind: Int,
        val labels: List<Pair<String, String>>, val groups: List<Boolean>, val avatars: List<String>,
        val confirm: String, val select: (List<Int>) -> Unit, val dismiss: () -> Unit,
        val voiceAction: ((Int) -> Unit)? = null,
        val extra: Bundle = Bundle(), val edit: ((Bundle) -> Unit)? = null,
        val contactMetadata: List<String> = emptyList(),
        val floatPlayback: ((Bundle) -> Unit)? = null
    ) {
        @Volatile var connection: Connection? = null
    }

    internal class Connection(var page: Page) {
        var revision = 0
        var remote: ResultReceiver? = null
        @Volatile var released = false
    }

    inner class DialogHandle internal constructor(private val page: Page) : AutoCloseable {
        override fun close() { page.connection?.takeIf { it.page === page }?.let { release(it, false) } }
        fun voiceState(busy: Boolean, status: String, audio: android.os.ParcelFileDescriptor? = null,
            duration: Int = 0, info: VoicePlaybackInfo? = null, savedPath: String = "") {
            val connection = page.connection ?: return
            if (closed || !context.isActive() || connection.released || current !== connection ||
                connection.page !== page || page.kind != P.KIND_VOICE) return
            connection.remote?.send(P.VOICE_STATE, Bundle().apply {
                putInt("revision", connection.revision); putBoolean("busy", busy)
                putString("status", status.take(256)); putInt("duration", duration.coerceAtLeast(0))
                if (audio != null) putParcelable("audio", audio)
                if (info != null && page.extra.getBoolean("previewOnly")) putBundle("voiceInfo", info.write())
                if (savedPath.isNotEmpty() && page.extra.getBoolean("playbackActions"))
                    putString("savedVoicePath", savedPath.take(4096))
            })
        }
        fun transition(action: () -> Unit) {
            val connection = page.connection
            if (closed || !context.isActive() || connection == null || current !== connection || connection.released) return
            if (replacing === connection) action() else transition(connection, page, action)
        }
    }

    fun showChoices(activity: Activity, title: String, summary: String, choices: List<Pair<String, String>>,
        onSelected: (Int) -> Unit, onDismiss: () -> Unit): DialogHandle =
        open(activity, Page(title, summary, 0, choices, emptyList(), emptyList(), "", { onSelected(it.single()) }, onDismiss))

    fun showCapsuleChoices(activity: Activity, choices: List<String>, onSelected: (Int) -> Unit,
        onDismiss: () -> Unit): DialogHandle {
        require(choices.size in 1..6)
        return open(activity, Page("", "", 0, choices.map { it to "" }, emptyList(), emptyList(),
            "", { onSelected(it.single()) }, onDismiss, extra = Bundle().apply { putBoolean("capsuleOnly", true) }))
    }

    fun showMultiChoices(activity: Activity, title: String, summary: String, choices: List<Pair<String, String>>,
        onConfirm: (List<Int>) -> Unit, onDismiss: () -> Unit): DialogHandle =
        open(activity, Page(title, summary, 1, choices, emptyList(), emptyList(), "确定", onConfirm, onDismiss))

    fun showContacts(activity: Activity, contacts: List<ForwardContact>, onConfirm: (List<ForwardContact>) -> Unit,
        onDismiss: () -> Unit, title: String, confirmText: String, showGroupFilter: Boolean): DialogHandle =
        open(activity, Page(title, "", if (showGroupFilter) 2 else 1, contacts.map { it.name to it.id },
            contacts.map { it.group }, contacts.map { it.avatar }, confirmText,
            { indices -> onConfirm(indices.map(contacts::get)) }, onDismiss))

    fun showVoiceContacts(activity: Activity, snapshot: VoiceTransferContacts.Snapshot,
        onConfirm: (List<ForwardContact>) -> Unit, onDismiss: () -> Unit, title: String = "选择转发对象"): DialogHandle {
        val contacts = snapshot.contacts
        return open(activity, Page(title, "", 2, snapshot.labels, snapshot.groups, snapshot.avatars, "发送",
            { indices -> onConfirm(indices.map(contacts::get)) }, onDismiss,
            contactMetadata = snapshot.metadata))
    }
    fun showLoading(activity: Activity, onDismiss: () -> Unit, title: String, message: String): DialogHandle =
        open(activity, Page(title, message, 3, emptyList(), emptyList(), emptyList(), "", {}, onDismiss))

    fun showFavoriteVoice(activity: Activity, onAction: (Int) -> Unit, onDismiss: () -> Unit): DialogHandle =
        open(activity, Page("发送收藏语音", "发送到当前聊天？", P.KIND_VOICE, emptyList(),
            emptyList(), emptyList(), "发送", {}, onDismiss, onAction))

    fun showVoicePreview(activity: Activity, onAction: (Int) -> Unit, onFloat: (Bundle) -> Unit,
                         onDismiss: () -> Unit): DialogHandle =
        open(activity, Page("", "", P.KIND_VOICE, emptyList(), emptyList(), emptyList(),
            "关闭", {}, onDismiss, onAction, extra = Bundle().apply {
                putBoolean("previewOnly", true)
                putBoolean("playbackActions", true)
                putBoolean(P.FLOAT_CONTROL, true)
            }, floatPlayback = onFloat))
    fun showEdit(activity: Activity, title: String, kind: Int, extra: Bundle,
        onEdit: (Bundle) -> Unit): DialogHandle {
        require(kind in 5..7)
        return open(activity, Page(title, "", kind, emptyList(), emptyList(), emptyList(),
            "确定", {}, {}, extra = Bundle(extra), edit = onEdit))
    }
    fun showSelectedContacts(activity: Activity, contacts: List<ForwardContact>, initial: Set<String>,
        title: String, confirmText: String = "确定", onConfirm: (List<ForwardContact>) -> Unit): DialogHandle =
        open(activity, Page(title, "", 1, contacts.map { it.name to it.id }, contacts.map { false },
            contacts.map { it.avatar }, confirmText, { onConfirm(it.map(contacts::get)) }, {}, extra = Bundle().apply {
                putBoolean("allowEmpty", true); putInt("maxSelection", contacts.size.coerceAtLeast(1))
                putIntArray("initialSelected", contacts.indices.filter { contacts[it].id in initial }.toIntArray())
            }))

    private fun open(activity: Activity, page: Page): DialogHandle {
        check(!closed && context.isActive() && page.labels.size <= ContactDirectoryProtocol.MAX_CONTACTS)
        val previous = current
        if (previous != null && replacing === previous && !previous.released) {
            previous.page.connection = null
            previous.page = page
            page.connection = previous
            previous.revision++
            try { previous.remote?.let { replace(previous, it) } }
            catch (failure: RuntimeException) { release(previous, true); context.report(failure); throw failure }
            return DialogHandle(page)
        }
        previous?.let { release(it, true) }
        val connection = Connection(page)
        page.connection = connection
        current = connection
        val weak = WeakReference(this)
        val receiver = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val ui = weak.get()
                if (ui == null || ui.closed || !ui.context.isActive() || ui.current !== connection || connection.released) {
                    if (code == P.PAGE) data?.getParcelable<ResultReceiver>("dismiss")?.send(P.DISMISS, null)
                    return
                }
                if (code == P.PAGE) data?.getParcelable<ResultReceiver>("dismiss")?.let { connection.remote = it }
                // Dismiss belongs to this window, including a close while REPLACE is in flight.
                // A retired window has a different connection and was rejected above.
                if (code == P.DISMISS) { ui.release(connection, true); return }
                if ((data?.getInt("revision", 0) ?: 0) != connection.revision) {
                    if (code == P.PAGE) connection.remote?.let { ui.replace(connection, it) }
                    return
                }
                when (code) {
                    P.PAGE -> data?.getParcelable<ResultReceiver>("reply")?.let { ui.page(connection, data, it) }
                    P.FLOAT_PLAYBACK -> {
                        val page = connection.page
                        if (data != null && data.getInt("revision", -1) == connection.revision &&
                            page.kind == P.KIND_VOICE && page.extra.getBoolean("previewOnly")) {
                            page.floatPlayback?.invoke(data)
                        }
                    }
                    P.VOICE_PREVIEW, P.VOICE_SEND, P.SAVE_PLAYBACK, P.FORWARD_PLAYBACK -> {
                        val page = connection.page
                        if (data == null || data.getInt("revision", -1) != connection.revision || page.kind != P.KIND_VOICE) return
                        val preview = page.extra.getBoolean("previewOnly")
                        val allowed = when (code) {
                            P.VOICE_SEND -> !preview
                            P.SAVE_PLAYBACK, P.FORWARD_PLAYBACK -> preview && page.extra.getBoolean("playbackActions")
                            else -> true
                        }
                        if (allowed) page.voiceAction?.invoke(code)
                    }
                    7 -> {
                        val active = connection.page
                        val value = data ?: return
                        val valid = when (active.kind) {
                            5 -> value.getString("text")?.let { text ->
                                text.length <= active.extra.getInt("maxLength", 1000) &&
                                    (active.extra.getBoolean("allowEmpty") || text.isNotBlank())
                            } == true
                            6 -> value.containsKey("number") && value.getInt("number") in
                                active.extra.getInt("minValue", 1)..active.extra.getInt("maxValue", Int.MAX_VALUE)
                            7 -> value.getLong("timeMillis") in 1000L..2147483647000L
                            else -> false
                        }
                        if (valid) ui.transition(connection, active) { active.edit?.invoke(value) }
                    }
                    P.SELECT -> {
                        val chosen = data?.getIntegerArrayList("selected").orEmpty().distinct()
                        val active = connection.page
                        if (active.kind >= 3 || chosen.isEmpty() && !active.extra.getBoolean("allowEmpty") ||
                            chosen.size > active.extra.getInt("maxSelection", P.MAX_SELECTION) ||
                            chosen.any { it !in active.labels.indices } || active.kind == 0 && chosen.size != 1) return
                        ui.transition(connection, active) { active.select(chosen) }
                    }
                }
            }
        }
        try {
            val launch = Intent().setClassName("com.nice.mm", "com.nice.mm.ForwardActivity")
                .putExtras(Bundle().apply { putBinder("com.nice.mm.HOST_SESSION", session) })
                .putExtra("forward", ReceiverTransport.remote(receiver))
            if (page.extra.getBoolean("previewOnly")) {
                launch.putExtra(P.EXTRA_PLAYBACK_WINDOW, true)
                launch.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            activity.startActivity(MonetUiTheme.attach(launch))
        } catch (error: RuntimeException) {
            release(connection, true)
            context.report(error)
            throw error
        }
        return DialogHandle(page)
    }

    /** A synchronous child open takes this connection; terminal actions retire it exactly once. */
    private fun transition(connection: Connection, page: Page, action: () -> Unit) {
        check(Looper.myLooper() == Looper.getMainLooper())
        check(replacing == null)
        replacing = connection
        try {
            action()
        } finally {
            replacing = null
            if (connection.page === page) release(connection, false)
        }
    }

    private fun replace(connection: Connection, remote: ResultReceiver) {
        remote.send(P.REPLACE, Bundle().apply { putInt("revision", connection.revision) })
    }

    private fun page(connection: Connection, request: Bundle, reply: ResultReceiver) {
        val page = connection.page
        val offset = request.getInt("offset", -1)
        if (offset !in 0..page.labels.size) return
        var end = offset
        var bytes = P.PAGE_OVERHEAD_BYTES
        while (end < page.labels.size && end - offset < P.MAX_PAGE_ITEMS) {
            val label = page.labels[end]
            val rowBytes = P.rowBytes(label.first.take(256), label.second.take(512),
                page.avatars.getOrNull(end).orEmpty().take(ContactDirectoryProtocol.MAX_AVATAR_CHARS)) +
                page.contactMetadata.getOrNull(end).orEmpty().length * 2 + 16
            if (bytes + rowBytes > P.MAX_PAGE_BYTES) break
            bytes += rowBytes
            end++
        }
        reply.send(P.PAGE, Bundle().apply {
            putInt("revision", connection.revision)
            putString("title", page.title); putString("summary", page.summary); putInt("kind", page.kind)
            if (offset == 0) putAll(page.extra)
            putBoolean("contacts", page.avatars.isNotEmpty())
            putString("confirm", page.confirm); putInt("offset", offset); putInt("total", page.labels.size)
            putStringArrayList("titles", ArrayList(page.labels.subList(offset, end).map { it.first.take(256) }))
            putStringArrayList("subtitles", ArrayList(page.labels.subList(offset, end).map { it.second.take(512) }))
            putStringArrayList("avatars", ArrayList((offset until end).map {
                page.avatars.getOrNull(it).orEmpty().take(ContactDirectoryProtocol.MAX_AVATAR_CHARS)
            }))
            if (page.contactMetadata.isNotEmpty()) putStringArrayList("contactMetadata",
                ArrayList(page.contactMetadata.subList(offset, end)))
            putBooleanArray("groups", BooleanArray(end - offset) { page.groups.getOrNull(offset + it) == true })
        })
    }

    private fun release(connection: Connection, notify: Boolean) {
        if (connection.released) return
        connection.released = true
        val page = connection.page
        page.connection = null
        connection.page = Page("", "", 3, emptyList(), emptyList(), emptyList(), "", {}, {})
        if (current === connection) current = null
        val remote = connection.remote
        connection.remote = null
        try { remote?.send(P.DISMISS, null) } finally { if (notify) page.dismiss() }
    }

    override fun close() {
        closed = true
        current?.let { release(it, true) }
    }
}
