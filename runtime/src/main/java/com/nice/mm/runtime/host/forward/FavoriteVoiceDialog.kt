package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.os.ParcelFileDescriptor
import com.nice.mm.runtime.config.ForwardPickerProtocol as P
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean

/** One explicit selector dialog; downloads, codecs and descriptors belong to this feature generation. */
internal class FavoriteVoiceDialog(private val host: ForwardHost) : AutoCloseable {
    private val context = host.context
    @Volatile private var closed = false
    @Volatile private var current: Session? = null
    init { context.own(this) }

    fun show(activity: Activity, id: Long, target: String) {
        if (closed || !context.isActive() || activity.isFinishing || activity.isDestroyed) return
        current?.let { if (!it.canceled && it.activity.get() === activity) return; it.close() }
        val session = Session(activity, id, target)
        current = session
        try { session.dialog = host.ui.showFavoriteVoice(activity, session::action, session::close) }
        catch (failure: Throwable) { session.close(); throw failure }
    }

    private inner class Session(activity: Activity, val id: Long, val target: String) : AutoCloseable {
        val activity = WeakReference(activity)
        @Volatile var canceled = false
        @Volatile var busy = false
        private val descriptors = ConcurrentHashMap.newKeySet<AtomicReference<ParcelFileDescriptor?>>()
        var dialog: ForwardUi.DialogHandle? = null
        private val operation = AtomicReference<SelectedMessageSendHandle?>()
        fun active() = !closed && !canceled && context.isActive() && current === this &&
            activity.get()?.let { !it.isFinishing && !it.isDestroyed } == true

        fun action(code: Int) {
            if (!active() || busy || code != P.VOICE_PREVIEW && code != P.VOICE_SEND) return
            busy = true
            state(true, if (code == P.VOICE_PREVIEW) "正在准备试听…" else "正在准备发送…")
            val downloading = { post { state(true, "正在下载收藏语音…") }; Unit }
            val finished = AtomicBoolean(false)
            val complete: (Boolean) -> Unit = { success ->
                finished.set(true)
                post {
                    busy = false
                    operation.set(null)
                    if (code == P.VOICE_SEND && success) {
                        val page = activity.get()
                        close()
                        if (page != null && context.isActive() && !page.isFinishing && !page.isDestroyed) page.finish()
                    } else state(false, if (success) "" else if (code == P.VOICE_PREVIEW)
                        "语音试听准备失败，请重试" else "语音发送失败，请重试")
                }
            }
            val handle = if (code == P.VOICE_SEND) host.favoriteVoiceSends.enqueueWithStatus(id, target, downloading, complete)
                else host.favoriteVoiceSends.prepare(id, downloading, { source ->
                    val descriptor = host.voices.preview(source)
                    descriptor != null && deliver(descriptor, source.durationMillis)
                }, complete)
            operation.set(handle)
            if (finished.get()) operation.compareAndSet(handle, null)
            if (!active()) operation.getAndSet(null)?.cancel()
            else if (handle == null) { busy = false; state(false, "转发忙，请稍后重试") }
        }

        private fun deliver(descriptor: ParcelFileDescriptor, duration: Int): Boolean {
            val slot = AtomicReference<ParcelFileDescriptor?>(descriptor)
            descriptors.add(slot)
            if (!active()) { release(slot); return false }
            val accepted = host.main.post {
                val owned = slot.getAndSet(null)
                descriptors.remove(slot)
                owned?.use { if (active()) try { dialog?.voiceState(true, "", it, duration) }
                    catch (failure: RuntimeException) { context.report(failure); close() } }
            }
            if (!accepted) release(slot)
            return accepted
        }
        private fun state(busy: Boolean, message: String) {
            if (active()) try { dialog?.voiceState(busy, message) }
            catch (failure: RuntimeException) { context.report(failure); close() }
        }
        private fun post(action: () -> Unit) {
            if (active() && !host.main.post { if (active()) action() }) close()
        }
        override fun close() {
            if (canceled) return
            canceled = true
            operation.getAndSet(null)?.cancel()
            try { dialog?.close() } catch (failure: Throwable) { context.report(failure) }
            dialog = null
            if (current === this) current = null
            descriptors.toList().forEach(::release)
        }
        private fun release(slot: AtomicReference<ParcelFileDescriptor?>) {
            descriptors.remove(slot)
            try { slot.getAndSet(null)?.close() } catch (failure: Throwable) { context.report(failure) }
        }
    }
    override fun close() {
        closed = true
        current?.close()
    }
}
