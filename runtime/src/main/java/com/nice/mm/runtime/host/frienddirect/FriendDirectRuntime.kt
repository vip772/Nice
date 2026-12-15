package com.nice.mm.runtime.host.frienddirect

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FloatingGroupStatisticsSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.floating.FloatingStatisticsInteraction
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Future
import java.util.function.BooleanSupplier
import java.util.function.Consumer

/** Independent owner for click interception, one serial worker, recycled list and account-bound navigation. */
internal class FriendDirectRuntime(
    private val feature: FeatureContext,
    private val application: Application,
    private val store: FriendDirectStore,
) : DeferredCleanup, FloatingStatisticsInteraction.Observer, Application.ActivityLifecycleCallbacks {
    private enum class Kind { FIRST, PAGE, AVATAR, PREPARE, SEND, DISCARD }
    private class Loaded(val total: Int, val entries: List<FriendDirectQuery.Entry>)
    private class Incoming(val kind: FriendDirectReplySender.Kind, val path: String, val mime: String)
    private class Reply(val ticket: Long, val recipient: String) {
        @Volatile var ended = false
        @Volatile var operation = 0L
        @Volatile var sentText: String? = null
        var ui: FriendDirectReplyDialog? = null
        var attachment: FriendDirectReplySender.Attachment? = null
        var emoji: FriendDirectNativeEmoji.Selection? = null
        var emojiPanel: FriendDirectNativeEmoji.Panel? = null
        var emojiVisible = false
        var incoming: Incoming? = null
        var pendingText: String? = null
        var sending = false
        var pickerAway = false
        var pickerReturning = false
        var pickerWaiting = false
    }
    private class Work(val ticket: Long, val room: String, val kind: Kind, val page: Int = 0, val id: String = "",
        val reply: Reply? = null, val operation: Long = 0, val incoming: Incoming? = null,
        val attachment: FriendDirectReplySender.Attachment? = null,
        val emoji: FriendDirectNativeEmoji.Selection? = null, val text: String = "") {
        @Volatile var exited = false
        @Volatile var future: Future<*>? = null
        @Volatile var result: Any? = null
        @Volatile var failure: Throwable? = null
        @Volatile var videoPending = false
        @Volatile var videoDone = false
        @Volatile var videoSucceeded = false
        fun finished() = exited && (!videoPending || videoDone)
    }
    private val token = HostRecoverySignals.uiCleanupToken()
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val queue = KeyedCallbacks(dispatcher, MAIN_BUDGET, ID, 2, ::active, feature::report)
    private val cleanupQueue = KeyedCallbacks(dispatcher, MAIN_BUDGET, ID, 1, { true }, feature::report)
    private var bridge: AutoCloseable? = null
    private var callbacks = false
    private var source: FloatingStatisticsInteraction.Source? = null
    private var activity = WeakReference<Activity>(null)
    private var hit: View? = null
    private var hitRoot = WeakReference<FrameLayout>(null)
    private var dialog: FriendDirectDialog? = null
    @Volatile private var reply: Reply? = null
    private lateinit var sender: FriendDirectReplySender
    private lateinit var emoji: FriendDirectNativeEmoji
    private lateinit var album: FriendDirectNativeAlbum
    private val discarded = LinkedHashSet<FriendDirectReplySender.Attachment>()
    private val pendingPages = LinkedHashSet<Int>()
    private val pendingAvatars = LinkedHashSet<String>()
    private var first = false
    @Volatile private var ticket = 0L
    @Volatile private var selectedRoom = ""
    @Volatile private var closed = false
    @Volatile private var uiCleaned = false
    @Volatile private var cleanupFailure: Throwable? = null
    @Volatile private var work: Work? = null
    private var reported = false
    private val labelPosition = IntArray(2)
    private val rootPosition = IntArray(2)

    private fun active() = !closed && feature.isActive
    private fun current(expected: Long) = active() && ticket == expected
    private fun main() = Looper.myLooper() == Looper.getMainLooper()
    private fun report(failure: Throwable) { if (!reported) { reported = true; feature.report(failure) } }
    private inline fun safely(action: () -> Unit) { try { action() } catch (failure: Throwable) { report(failure) } }

    fun install() {
        HostEnvironment.requireWorker()
        // SQL scratch and bounded avatar transfer/decode are mutually exclusive in the sole worker slot.
        feature.cache<String, Any>(this).also {
            it.put("work", this, S.FRIEND_DIRECT_WORK_BYTES)
            it.put("ui", this, S.FRIEND_DIRECT_UI_BYTES)
        }
        sender = FriendDirectReplySender(feature, application, application.classLoader, store.account())
        emoji = FriendDirectNativeEmoji(feature, feature.hostProfile(), application.classLoader, store)
        album = FriendDirectNativeAlbum(application.classLoader, feature.hostProfile()) { callback ->
            queue.post("album", 0) { safely { callback.run() } }
        }
        callbacks = true
        application.registerActivityLifecycleCallbacks(this)
        check(queue.post("result", 0) {
            if (active()) safely { bridge = FloatingStatisticsInteraction.register(this) }
        }) { "Friend direct bootstrap rejected" }
    }

    override fun changed() {
        if (!main() || !active()) return
        // Never allow a friend-list failure to escape into statistics or alter its display lifecycle.
        safely { updateCarrier() }
    }
    private fun updateCarrier() {
        if (::album.isInitialized) album.retryPending()
        val resumed = HostRecoverySignals.resumedActivity()
        val replying = reply
        val previousHost = activity.get()
        val selecting = replying != null && (replying.pickerAway || replying.pickerReturning)
        if (selecting && previousHost != null &&
            (resumed == null || resumed === previousHost || album.ownsActivity(resumed)) &&
            !previousHost.isFinishing && !previousHost.isDestroyed && store.currentIdentity()) {
            // The nonce-bound native gallery may resume in this process. Keep its original host,
            // roster and draft; only the statistics hit carrier leaves the paused chat window.
            if (resumed !== previousHost) { removeHit(); return }
        }
        val next = FloatingStatisticsInteraction.current(resumed?.window?.decorView)
        val label = next?.label?.get()
        val layout = next?.layout?.get()
        val displayHost = next?.host?.get()
        val root = layout?.rootView as? FrameLayout
        if (next == null || label == null || layout == null || displayHost == null || root == null || resumed == null ||
            resumed.isFinishing || resumed.isDestroyed || resumed.window?.decorView !== root ||
            layout.rootView !== root || !store.currentIdentity()) {
            if (selecting && resumed === previousHost && previousHost != null &&
                !previousHost.isFinishing && !previousHost.isDestroyed && store.currentIdentity()) {
                removeHit()
                return // The statistics publisher may restore its carrier after this resume callback.
            }
            retireSession()
            removeHit()
            source = null
            activity.clear()
            return
        }
        if (source?.room != next.room || activity.get() !== resumed ||
            source?.label?.get() !== label && !selecting) {
            retireSession()
            removeHit()
        }
        source = next
        activity = WeakReference(resumed)
        if (replying?.pickerReturning == true && reply === replying && selectedRoom == next.room) {
            replying?.pickerAway = false
            replying?.pickerReturning = false
            replying?.ui?.show()
            complete()
            pump()
        }
        // Overlay labels have no ordinary parent chain. Their explicitly published drawing host
        // supplies the origin; normal labels use the same parent-relative calculation.
        displayHost.getLocationInWindow(labelPosition)
        root.getLocationInWindow(rootPosition)
        val left = labelPosition[0] - rootPosition[0] + label.left
        val top = labelPosition[1] - rootPosition[1] + label.top
        if (left < 0 || top < 0 || left + label.width > root.width || top + label.height > root.height) {
            removeHit()
            return
        }
        var target = hit
        if (target == null || hitRoot.get() !== root) {
            removeHit()
            target = FriendDirectHitTarget(resumed).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isClickable = true
                isFocusable = true
                contentDescription = "好友直达"
                setOnClickListener { if (active()) safely { open() } }
            }
            // A real decor child receives only the label rectangle; ViewOverlay cannot receive input.
            // Record before insertion so a partially failed native add remains owned for cleanup retry.
            hit = target
            hitRoot = WeakReference(root)
            root.addView(target, FrameLayout.LayoutParams(label.width, label.height))
        }
        val params = target.layoutParams as FrameLayout.LayoutParams
        if (params.width != label.width || params.height != label.height || params.leftMargin != left || params.topMargin != top) {
            params.width = label.width
            params.height = label.height
            params.leftMargin = left
            params.topMargin = top
            target.layoutParams = params
        }
        // Only our own child changes Z; no native listener, touch delegate or title layout is touched.
        if (root.getChildAt(root.childCount - 1) !== target) target.bringToFront()
    }
    private fun removeHit() {
        val target = hit ?: return
        val root = hitRoot.get()
        if (root != null && target.parent === root) root.removeView(target)
        target.setOnClickListener(null)
        target.isClickable = false
        target.isFocusable = false
        hit = null
        hitRoot.clear()
    }

    private fun open() {
        val carrier = source ?: return
        val host = activity.get() ?: return
        if (dialog != null || selectedRoom.isNotEmpty() || !carrier.visible() || host.isFinishing || host.isDestroyed ||
            HostRecoverySignals.resumedActivity() !== host || !store.currentIdentity()) return
        ticket++
        selectedRoom = carrier.room
        first = true
        pendingPages.clear()
        pendingAvatars.clear()
        pump()
    }
    private fun usable(expected: Long): Boolean {
        val carrier = source ?: return false
        val host = activity.get() ?: return false
        return current(expected) && selectedRoom == carrier.room && carrier.visible() &&
            !host.isFinishing && !host.isDestroyed && HostRecoverySignals.resumedActivity() === host && store.currentIdentity()
    }
    private fun page(index: Int) {
        if (active() && dialog != null && index >= 0 && index * PAGE_SIZE < MAX_MEMBERS && pendingPages.size < 3) {
            pendingPages.add(index)
            pump()
        }
    }
    private fun discardInvisibleAvatars() {
        val pending = pendingAvatars.iterator()
        while (pending.hasNext()) {
            val id = pending.next()
            if (dialog?.wantsAvatar(id) != true) {
                pending.remove()
                dialog?.avatarCancelled(id)
            }
        }
    }
    private fun avatar(id: String) {
        discardInvisibleAvatars()
        if (active() && dialog != null && pendingAvatars.size < 8 && id.length <= 512) {
            pendingAvatars.add(id)
            pump()
        }
    }
    private fun replyCurrent(value: Reply, operation: Long = value.operation, foreground: Boolean = true): Boolean {
        val host = activity.get() ?: return false
        return reply === value && !value.ended && value.operation == operation && current(value.ticket) &&
            selectedRoom == source?.room && !host.isFinishing && !host.isDestroyed && store.currentIdentity() &&
            (!foreground || !value.pickerAway && !value.pickerReturning &&
                HostRecoverySignals.resumedActivity() === host && source?.visible() == true)
    }
    private fun quickReply(entry: FriendDirectQuery.Entry) {
        if (!usable(ticket) || reply != null || discarded.isNotEmpty() || entry.id().isBlank() ||
            entry.id().length > 512 || entry.id() == store.account() || entry.id().endsWith("chatroom")) return
        val host = activity.get() ?: return
        val value = Reply(ticket, entry.id())
        reply = value
        value.ui = FriendDirectReplyDialog(host, entry.name(), { text -> safely { submitReply(value, text) } },
            { safely { chooseEmoji(value) } }, { safely { chooseAlbum(value) } },
            { safely { endReply(value); pump() } }, { safely { clearAttachment(value) } })
        value.ui?.show()
    }
    private fun chooseEmoji(value: Reply) {
        if (!replyCurrent(value) || value.sending || value.pickerWaiting || value.incoming != null) return
        if (value.emojiVisible) { hideEmoji(value); return }
        val host = activity.get() ?: return
        // Invalidate any returning gallery result before unregister can fail, so its callback cannot
        // replace the tool/draft the user just chose while the old native listener is still owned.
        value.operation++
        try {
            // Returning to chat may precede deferred gallery delivery. A new tool choice
            // retires that request before any late result can replace this selection.
            album.cancel()
            val panel = value.emojiPanel ?: emoji.open(host, value.recipient,
                BooleanSupplier { replyCurrent(value) && !value.sending && !value.pickerWaiting },
                object : FriendDirectNativeEmoji.Callbacks {
                    override fun text(valueText: String) { safely {
                        if (value.emojiVisible && replyCurrent(value) && !value.sending && !value.pickerWaiting)
                            value.ui?.insertTextAtSelection(valueText)
                    } }
                    override fun delete() { safely {
                        if (value.emojiVisible && replyCurrent(value) && !value.sending && !value.pickerWaiting) value.ui?.deleteSelection()
                    } }
                    override fun selected(selection: FriendDirectNativeEmoji.Selection) { safely {
                        if (!value.emojiVisible || !replyCurrent(value) || value.sending || value.pickerWaiting || value.incoming != null) {
                            emoji.discard(selection)
                            return@safely
                        }
                        value.operation++
                        value.attachment?.let { discarded.add(it) }
                        value.attachment = null
                        value.emoji?.let(emoji::discard)
                        value.emoji = selection
                        value.ui?.attachment(selection.label)
                        value.ui?.failure(null)
                        pump()
                    } }
                    override fun closed() { safely {
                        if (reply === value && !value.ended && value.emojiVisible) hideEmoji(value)
                    } }
                }).also { value.emojiPanel = it }
            value.ui?.failure(null)
            value.ui?.emojiPanel(panel.view)
            panel.setVisible(true)
            value.emojiVisible = true
        } catch (failure: Throwable) {
            value.ui?.failure("暂时无法打开微信表情，请稍后重试")
            report(failure)
        }
    }
    private fun hideEmoji(value: Reply) {
        value.emojiVisible = false
        value.emojiPanel?.setVisible(false)
        value.ui?.emojiPanel(null)
    }
    private fun submitReply(value: Reply, text: String) {
        if (!replyCurrent(value) || value.sending || value.pickerWaiting) {
            value.ui?.failure("当前会话已失效，请重新打开回复")
            return
        }
        if (text.length > FriendDirectReplySender.MAX_TEXT_CHARS ||
            text.isBlank() && value.attachment == null && value.emoji == null) {
            value.ui?.failure("请输入文字或选择表情、相册")
            return
        }
        hideEmoji(value)
        value.operation++
        album.cancel()
        value.pendingText = text
        value.sending = true
        value.ui?.busy(true)
        pump()
    }
    private fun chooseAlbum(value: Reply) {
        if (!replyCurrent(value) || value.sending || value.pickerWaiting || value.incoming != null) return
        val host = activity.get() ?: return
        hideEmoji(value)
        val operation = ++value.operation
        value.pickerWaiting = true
        value.pickerAway = true
        value.ui?.failure(null)
        value.ui?.picking(true)
        try {
            album.cancel()
            album.open(host) { selected, failed ->
                if (!replyCurrent(value, operation, false)) return@open
                value.pickerWaiting = false
                if (selected == null) {
                    value.ui?.picking(false)
                    if (failed) value.ui?.failure("暂时无法读取所选媒体，请重新选择")
                } else {
                    value.ui?.picking(true)
                    value.incoming = Incoming(selected.kind, selected.path, selected.mime)
                    // Native selection only supplies a path. The existing worker opens and copies it;
                    // submitting remains a separate, explicit action in this fixed-recipient reply.
                    if (usable(value.ticket)) pump()
                }
            }
        } catch (failure: Throwable) {
            value.pickerWaiting = false
            value.pickerAway = false
            value.pickerReturning = false
            value.ui?.picking(false)
            value.ui?.failure("暂时无法打开微信相册，请稍后重试")
            report(failure)
        }
    }
    private fun clearAttachment(value: Reply) {
        if (!replyCurrent(value) || value.sending || value.pickerWaiting || value.incoming != null) return
        value.operation++
        album.cancel()
        value.attachment?.let { discarded.add(it) }
        value.attachment = null
        value.emoji?.let(emoji::discard)
        value.emoji = null
        value.ui?.attachment(null)
        value.ui?.failure(null)
        pump()
    }
    private fun endReply(value: Reply) {
        if (!value.ended) {
            value.ended = true
            value.operation++
            value.pendingText = null
        }
        var failure: Throwable? = null
        fun release(action: () -> Unit) { try { action() } catch (next: Throwable) { if (failure == null) failure = next } }
        value.incoming = null
        value.attachment?.let { discarded.add(it) }
        value.attachment = null
        release { value.emoji?.let(emoji::discard); value.emoji = null }
        release { album.cancel() }
        release { hideEmoji(value) }
        release {
            value.emojiPanel?.let { panel ->
                panel.close()
                if (panel.cleanupComplete()) value.emojiPanel = null
            }
        }
        release { value.ui?.close() }
        if (value.emojiPanel == null && value.ui?.cleanupComplete() != false) {
            value.ui = null
            if (reply === value) reply = null
        }
        failure?.let { throw it }
    }
    private fun pump() {
        if (!main() || !active() || work != null) return
        val replying = reply
        val next = when {
            discarded.isNotEmpty() -> Work(ticket, selectedRoom, Kind.DISCARD, attachment = discarded.first()).also { discarded.remove(it.attachment) }
            replying != null && replyCurrent(replying) && replying.incoming != null ->
                Work(ticket, selectedRoom, Kind.PREPARE, reply = replying, operation = replying.operation,
                    incoming = replying.incoming).also { replying.incoming = null }
            replying != null && replyCurrent(replying) && replying.pendingText != null ->
                Work(ticket, selectedRoom, Kind.SEND, reply = replying, operation = replying.operation,
                    attachment = replying.attachment, emoji = replying.emoji,
                    text = replying.pendingText.orEmpty()).also { replying.pendingText = null }
            selectedRoom.isEmpty() || !usable(ticket) || replying?.let { it.pickerAway || it.pickerReturning } == true -> return
            first -> Work(ticket, selectedRoom, Kind.FIRST).also { first = false }
            pendingPages.isNotEmpty() -> Work(ticket, selectedRoom, Kind.PAGE, pendingPages.first()).also { pendingPages.remove(it.page) }
            else -> {
                discardInvisibleAvatars()
                if (pendingAvatars.isEmpty()) return
                Work(ticket, selectedRoom, Kind.AVATAR, id = pendingAvatars.first()).also { pendingAvatars.remove(it.id) }
            }
        }
        work = next
        try {
            next.future = feature.submit({
                try {
                    if (next.kind == Kind.DISCARD) {
                        sender.discard(checkNotNull(next.attachment))
                    } else if (current(next.ticket)) {
                        next.result = when (next.kind) {
                            Kind.FIRST -> {
                                val total = FriendDirectQuery.count(store.reads(), next.room, store.account()) { current(next.ticket) }
                                if (total < 0) null else FriendDirectQuery.page(store.reads(), next.room, store.account(), 0) {
                                    current(next.ticket)
                                }?.let { rows -> Loaded(total, rows.entries()) }
                            }
                            Kind.PAGE -> FriendDirectQuery.page(store.reads(), next.room, store.account(), next.page * PAGE_SIZE) {
                                current(next.ticket)
                            }?.entries()
                            Kind.AVATAR -> FriendDirectAvatar.load(store, next.id) { current(next.ticket) }
                            Kind.PREPARE -> {
                                val state = checkNotNull(next.reply)
                                val input = checkNotNull(next.incoming)
                                val guard = BooleanSupplier { replyCurrent(state, next.operation) }
                                check(guard.asBoolean) { "Friend direct media operation expired" }
                                // Gallery source 7 returns an absolute local path. No file is opened
                                // on main, and prepare consumes/closes this descriptor on every path.
                                val descriptor = ParcelFileDescriptor.open(File(input.path), ParcelFileDescriptor.MODE_READ_ONLY)
                                sender.prepare(input.kind, descriptor,
                                    if (input.kind == FriendDirectReplySender.Kind.IMAGE) "已选图片" else "已选视频", input.mime, guard)
                            }
                            Kind.SEND -> send(next)
                            Kind.DISCARD -> null
                        }
                    }
                } catch (failure: Throwable) { next.failure = failure }
            }, {
                next.exited = true
                if (active()) {
                    if (!queue.post("result", 0) { safely { complete() } })
                        feature.report(IllegalStateException("Friend direct result rejected"))
                } else HostRecoverySignals.uiCleanupCompleted(token)
            })
        } catch (failure: Throwable) {
            next.exited = true
            next.failure = failure
            complete()
        }
    }
    private fun send(next: Work): Boolean {
        val state = checkNotNull(next.reply)
        val guard = BooleanSupplier { replyCurrent(state, next.operation) }
        if (!guard.asBoolean) return false
        if (next.text.isNotBlank() && next.text != state.sentText) {
            if (!sender.sendText(state.recipient, next.text, guard)) return false
            state.sentText = next.text
        }
        next.emoji?.let { return emoji.send(state.recipient, it, guard) }
        val attachment = next.attachment ?: return true
        if (!guard.asBoolean) return false
        return if (attachment.kind == FriendDirectReplySender.Kind.IMAGE) {
            sender.sendImage(state.recipient, attachment, guard)
        } else {
            next.videoPending = true
            try {
                val accepted = sender.sendVideo(state.recipient, attachment, guard, Consumer { success ->
                    next.videoSucceeded = success
                    next.videoDone = true
                    if (active()) {
                        if (!queue.post("result", 0) { safely { complete() } })
                            feature.report(IllegalStateException("Friend video completion rejected"))
                    } else HostRecoverySignals.uiCleanupCompleted(token)
                })
                if (!accepted) next.videoDone = true
                accepted
            } catch (failure: Throwable) {
                next.videoDone = true
                throw failure
            }
        }
    }
    @Suppress("UNCHECKED_CAST")
    private fun complete() {
        if (!main()) return
        val finished = work ?: return
        if (!finished.finished()) return
        if (current(finished.ticket) && reply?.let { it.pickerAway || it.pickerReturning } == true &&
            finished.kind != Kind.DISCARD) return
        work = null
        val result = finished.result
        finished.result = null
        if (finished.kind == Kind.DISCARD) {
            finished.failure?.let(::report)
            if (active()) pump()
            return
        }
        if (!usable(finished.ticket) || finished.reply?.let { !replyCurrent(it, finished.operation) } == true) {
            (result as? Bitmap)?.recycle()
            (result as? FriendDirectReplySender.Attachment)?.let { discarded.add(it) }
            if (active()) pump()
            return
        }
        when (finished.kind) {
            Kind.FIRST -> {
                val loaded = result as? Loaded
                if (loaded == null || finished.failure != null) {
                    finished.failure?.let(::report)
                    activity.get()?.let { Toast.makeText(it, "群内好友暂不可用，请稍后重试", Toast.LENGTH_SHORT).show() }
                    retireSession()
                } else {
                    val expected = finished.ticket
                    val host = activity.get() ?: return
                    val next = FriendDirectDialog(host, loaded.total, loaded.entries, { usable(expected) },
                        { if (ticket == expected) safely { retireSession() } }, ::page, ::avatar, ::navigate,
                        { entry -> safely { quickReply(entry) } })
                    dialog = next
                    next.show()
                }
            }
            Kind.PAGE -> {
                val rows = result as? List<FriendDirectQuery.Entry>
                if (rows != null && finished.failure == null) dialog?.page(finished.page, rows)
                else { dialog?.pageFailed(finished.page); finished.failure?.let(::report) }
            }
            Kind.AVATAR -> dialog?.avatar(finished.id, result as? Bitmap)
            Kind.PREPARE -> {
                val state = checkNotNull(finished.reply)
                state.ui?.picking(false)
                val attachment = result as? FriendDirectReplySender.Attachment
                if (attachment != null && finished.failure == null) {
                    state.attachment?.let { discarded.add(it) }
                    state.emoji?.let(emoji::discard)
                    state.emoji = null
                    state.attachment = attachment
                    state.ui?.attachment(attachment.displayName)
                    state.ui?.failure(null)
                } else {
                    state.ui?.failure("媒体读取失败或暂存空间不足，请重新选择")
                    finished.failure?.let(::report)
                }
            }
            Kind.SEND -> {
                val state = checkNotNull(finished.reply)
                val success = finished.failure == null && result == true &&
                    (!finished.videoPending || finished.videoSucceeded)
                state.sending = false
                if (success) endReply(state)
                else {
                    state.ui?.busy(false)
                    state.ui?.failure(when {
                        finished.emoji?.attempted == true ->
                            "表情提交未确认，草稿和选择已保留。重试只核验提交；再次发送请重选表情"
                        state.sentText == finished.text && finished.text.isNotBlank() &&
                            (state.attachment != null || state.emoji != null) -> "文字已提交，附件未发送。重试将只发送附件"
                        else -> "发送失败，草稿和附件已保留，请重试"
                    })
                    finished.failure?.let(::report)
                }
            }
            Kind.DISCARD -> Unit
        }
        pump()
    }
    private fun navigate(id: String) {
        val expected = ticket
        if (!usable(expected) || id.isBlank() || id.length > 512 || id == store.account() || id.endsWith("chatroom")) return
        val host = activity.get() ?: return
        // Use the same native ChattingUI entry/extras as Nice's already-reviewed notification navigation.
        val intent = Intent().setComponent(ComponentName(host.packageName, "com.tencent.mm.ui.chatting.ChattingUI"))
            .putExtra("Chat_User", id).putExtra("finish_direct", true)
        retireSession()
        if (active() && store.currentIdentity() && !host.isFinishing && !host.isDestroyed) host.startActivity(intent)
    }
    private fun retireSession() {
        if (selectedRoom.isEmpty() && dialog == null && reply == null && !first) return
        ticket++
        selectedRoom = ""
        first = false
        pendingPages.clear()
        pendingAvatars.clear()
        work?.future?.cancel(true)
        reply?.let(::endReply)
        dialog?.let { old ->
            old.close()
            if (old.cleanupComplete()) dialog = null
        }
    }

    override fun close() {
        // FeatureContext.report ignores inactive generations. Surface a previous UI failure through
        // the control worker's existing close/error path while retaining the owned UI for retry.
        val previousFailure = cleanupFailure
        cleanupFailure = null
        if (!uiCleaned) {
            closed = true
            ticket++
            first = false
            queue.close()
            work?.future?.cancel(true)
            if (main()) cleanupUi()
            else check(cleanupQueue.post("cleanup", 0) {
                try { cleanupUi() } catch (failure: Throwable) { cleanupFailure = failure }
            }) { "Friend direct cleanup rejected" }
        }
        previousFailure?.let { throw it }
    }
    private fun cleanupUi() {
        if (uiCleaned) return
        var failure: Throwable? = null
        fun release(action: () -> Unit) { try { action() } catch (next: Throwable) { if (failure == null) failure = next } }
        release { retireSession() }
        release { if (::emoji.isInitialized) emoji.close() }
        release { if (::album.isInitialized) album.close() }
        release { removeHit() }
        release { bridge?.close(); bridge = null }
        release { if (callbacks) { application.unregisterActivityLifecycleCallbacks(this); callbacks = false } }
        if (failure == null && dialog == null && reply == null && hit == null && bridge == null && !callbacks &&
            (!::emoji.isInitialized || emoji.cleanupComplete()) &&
            (!::album.isInitialized || album.cleanupComplete())) {
            discarded.clear() // The sender retains every unpublished file until its worker cleanup succeeds.
            source = null
            activity.clear()
            uiCleaned = true
            HostRecoverySignals.uiCleanupCompleted(token)
        }
        failure?.let { throw it }
    }
    override fun cleanupComplete(): Boolean {
        val current = work
        if (closed && uiCleaned && current?.finished() != false && cleanupQueue.outstandingCount() == 0) {
            (current?.result as? Bitmap)?.takeIf { !it.isRecycled }?.recycle()
            if (current != null) {
                current.result = null
            }
            work = null
            store.close()
            return true
        }
        return false
    }
    override fun onActivityPaused(value: Activity) {
        if (activity.get() === value) safely {
            if (reply?.pickerAway != true) retireSession()
            removeHit()
        }
    }
    override fun onActivityResumed(value: Activity) {
        if (!active()) return
        if (activity.get() === value) safely {
            reply?.takeIf { it.pickerAway }?.let { state ->
                state.pickerAway = false
                state.pickerReturning = true
                // Native result dispatch is deferred outside WeChat's listener iteration. Keep
                // this request alive when host resume arrives first; a later user action cancels it.
                // Cancellation must still restore the draft even if the gallery returns no result.
                if (state.pickerWaiting) {
                    state.pickerWaiting = false
                    state.ui?.picking(false)
                }
            }
        }
        changed()
    }
    override fun onActivityDestroyed(value: Activity) {
        if (activity.get() === value) safely { retireSession(); removeHit(); source = null; activity.clear() }
    }
    override fun onActivityCreated(value: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(value: Activity) = Unit
    override fun onActivityStopped(value: Activity) = Unit
    override fun onActivitySaveInstanceState(value: Activity, state: Bundle) = Unit
    companion object {
        private const val ID = "friend_direct"
        private const val PAGE_SIZE = 32
        private const val MAX_MEMBERS = 32768
        private val MAIN_BUDGET = ResourceBudget(mapOf(ID to 3L))
    }
}

object FriendDirectInstaller {
    @JvmStatic fun install(feature: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        val store = FriendDirectStore(feature, application.classLoader)
        val owner = FriendDirectRuntime(feature, application, store)
        feature.own(owner)
        try { owner.install() } catch (failure: Throwable) { owner.close(); throw failure }
    }
}
