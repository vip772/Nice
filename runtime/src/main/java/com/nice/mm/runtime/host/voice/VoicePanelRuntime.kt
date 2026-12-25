package com.nice.mm.runtime.host.voice

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.Looper
import android.os.ResultReceiver
import android.view.View
import android.widget.Toast
import com.nice.mm.core.feature.FakeVoiceDurationSettings as Duration
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.VoiceHiFi
import com.nice.mm.core.feature.VoicePanelSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.config.VoicePanelProtocol as P
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

internal class VoicePanelRuntime private constructor(
    private val feature: FeatureContext,
    private val app: Application,
) : DeferredCleanup, Application.ActivityLifecycleCallbacks {
    private class Window(activity: Activity, footer: View?, val talker: String, val record: Any?, val id: Long) {
        val activity = WeakReference(activity)
        val footer = WeakReference(footer)
        val picking get() = record != null
        var client: ResultReceiver? = null
        var page: VoicePanelPage? = null
        var revision = 0
        var controls = false
        var pending = false
        @Volatile var cancelled = false
    }

    private data class Tuning(val local: VoiceHiFi?, val music: VoiceHiFi?)
    @Volatile private var tuning = Tuning(null, null)
    private val profile = voiceProfile(feature)
    private val account = VoiceAccount.capture(app.classLoader, profile)
    private val source = VoicePreviewSource(app.classLoader, profile)
    private val hooks = VoicePanelHooks(feature, app.classLoader, profile, source, this)
    private val main = VoiceMainQueue(feature, ::active, ::retryCleanup)
    private val player = VoicePanelPlayer(feature)
    private val busy = AtomicBoolean()
    private val retry = AtomicBoolean()
    private val hostSession = Binder()
    @Volatile private var token: WeakReference<HostRecoverySignals>? = null
    @Volatile private var closed = false
    @Volatile private var restored = false
    @Volatile private var window: Window? = null
    // A single worker owns the window until actual exit. Block reads after cancel without
    // reflecting the account getter for every directory entry or decoder block.
    private val work = VoicePanelWork(feature, app, source, { active() && window?.cancelled == false }, ::sameAccount)

    private fun start() {
        val cache = feature.cache<String, Any>(this)
        feature.own(this)
        cache.put("state", this, S.STATE_BYTES)
        feature.listen {
            app.registerActivityLifecycleCallbacks(this)
            AutoCloseable { app.unregisterActivityLifecycleCallbacks(this) }
        }
        hooks.install()
        check(main.post("recover") { HostRecoverySignals.resumedActivity()?.let(hooks::recover) })
        token = HostRecoverySignals.uiCleanupToken()
    }

    fun active() = !closed && feature.isActive
    private fun sameAccount(): Boolean {
        if (!active()) return false
        if (account.isCurrent()) return true
        feature.requestReinstallation()
        return false
    }

    fun open(activity: Activity, footer: View, name: String) = launch(activity, Window(activity, footer, name, null, 0))
    fun collect(activity: Activity, voice: Any, id: Long) {
        if (source.voice(voice) && source.messageId(voice) == id) launch(activity, Window(activity, null, "", voice, id))
    }
    fun changed(view: View, talker: String?) {
        val w = window ?: return
        if (w.footer.get() === view && w.talker != talker) dismiss(w)
    }

    private fun launch(activity: Activity, w: Window): Boolean {
        if (activity.isFinishing || activity.isDestroyed || !sameAccount()) return false
        if (busy.get() || window != null) { notifyUser("语音面板正在处理，请稍后再试"); return true }
        window = w
        try {
            check(main.post("ready", 15_000) { if (w.client == null) dismiss(w) })
            val extras = Bundle().apply { putBinder("com.nice.mm.HOST_SESSION", hostSession) }
            activity.startActivity(MonetUiTheme.attach(Intent()
                .setClassName("com.nice.mm", "com.nice.mm.VoicePanelActivity")
                .putExtras(extras)
                .putExtra(P.RECEIVER, ReceiverTransport.remote(Reply(this, w)))
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)))
            return true
        } catch (e: Exception) {
            dismiss(w)
            feature.report(e)
            notifyUser("无法打开语音面板")
            return false
        }
    }

    /** No Handler retaining a closed runtime. Only one in-flight action per displayed revision. */
    private class Reply(runtime: VoicePanelRuntime, w: Window) : ResultReceiver(null) {
        private val owner = WeakReference(runtime)
        private val target = WeakReference(w)
        override fun onReceiveResult(code: Int, data: Bundle?) {
            val runtime = owner.get()
            val w = target.get()
            if (runtime == null || w == null || runtime.window !== w || !runtime.active()) {
                if (code == P.READY) client(data)?.send(P.CLOSE, null)
                return
            }
            if (code == P.CANCEL) w.cancelled = true
            runtime.main.post("input") {
                try { runtime.receive(w, code, data) }
                catch (e: Exception) { runtime.feature.report(e); runtime.dismiss(w) }
            }
        }
    }

    private fun live(w: Window): Boolean {
        if (w.cancelled || window !== w || !sameAccount()) return false
        val activity = w.activity.get() ?: return false
        if (activity.isFinishing || activity.isDestroyed) return false
        if (w.picking) return true
        val footer = w.footer.get() ?: return false
        return footer.isAttachedToWindow && footer.isShown && hooks.talker(footer) == w.talker
    }

    private fun receive(w: Window, action: Int, data: Bundle?) {
        if (action == P.CANCEL) { dismiss(w); return }
        if (action == P.READY) {
            val reply = client(data) ?: return dismiss(w)
            if (w.client != null || window !== w) { reply.send(P.CLOSE, null); return }
            w.client = reply
            w.controls = data?.getBoolean(P.CONTROLS) == true
            main.cancel("ready")
            if (!live(w)) return dismiss(w)
            return perform(w, "语音目录读取失败") {
                val initial = work.open()
                if (w.picking) Result(initial) else Result(work.selectPlaylist(initial))
            }
        }
        if (!live(w)) return dismiss(w)
        val page = w.page ?: return
        if (w.pending || data == null || data.getInt(P.REVISION, -1) != w.revision) return
        val index = data.getInt(P.INDEX, -1)
        if (!page.accepts(w.picking, action, index)) return dismiss(w)
        val valid = {
            if (Looper.myLooper() == Looper.getMainLooper()) live(w)
            else !w.cancelled && window === w && sameAccount()
        }
        // The new client includes the committed value so an immediate send cannot race host refresh.
        val encoded = data.getString(P.TONE)
        val tone = when {
            action != P.SEND && action != P.SEND_SONG && action != P.COMPARE -> null
            encoded == null && action != P.COMPARE -> if (page.playlist) tuning.music else tuning.local
            encoded == "off" && action != P.COMPARE -> null
            else -> VoiceHiFi.parse(encoded) ?: return dismiss(w)
        }
        when (action) {
            P.SELECT_PLAYLIST -> perform(w, "无法打开歌单") { Result(work.selectPlaylist(page)) }
            P.SELECT_GROUP -> perform(w, "无法打开分组") { Result(work.select(page, index)) }
            P.SEARCH -> {
                val query = data.getString(P.QUERY)?.takeIf { it.length <= 255 } ?: return dismiss(w)
                perform(w, "歌曲搜索失败，请检查网络") { Result(work.search(page, query)) }
            }
            P.RENAME -> {
                val name = data.getString(P.NAME)?.takeIf { it.length <= 255 } ?: return dismiss(w)
                perform(w, "无法重命名，请检查文件名和目录权限") { Result(work.rename(page, index, name)) }
            }
            P.DELETE -> perform(w, "无法删除语音，请检查文件和目录权限") {
                Result(work.delete(page, index), "已删除")
            }
            P.ADD_GROUP -> {
                val name = data.getString(P.NAME)?.takeIf { it.length <= 255 } ?: return dismiss(w)
                perform(w, "无法添加分组，请检查分组名和目录权限") { Result(work.addGroup(name)) }
            }
            P.RENAME_GROUP -> {
                val name = data.getString(P.NAME)?.takeIf { it.length <= 255 } ?: return dismiss(w)
                perform(w, "无法重命名分组，请检查分组名和目录权限") { Result(work.renameGroup(page, name)) }
            }
            P.DELETE_GROUP -> perform(w, "无法删除分组，请检查目录和权限") {
                Result(work.deleteGroup(page), "已删除分组")
            }
            P.TOGGLE_AUDIO -> {
                if (!w.controls) return dismiss(w)
                w.revision++
                playback(w, !player.toggle(index))
            }
            P.STOP_COMPARE -> {
                if (!w.controls || !player.stop()) return dismiss(w)
                w.revision++
                playback(w, false)
            }
            P.PREVIEW_AUDIO, P.COMPARE -> {
                if (action == P.COMPARE && !w.controls) return dismiss(w)
                perform(w, "试听失败，请检查音频、临时空间或网络") {
                    val url = if (action == P.COMPARE) {
                        work.compare(page, index, player, checkNotNull(tone))
                        null
                    } else work.preview(page, index, player)
                    Result(page, preview = {
                        player.play(index, url, { live(w) }) { failed -> playback(w, failed) }
                    })
                }
            }
            P.COLLECT -> save(w, page.groups[index], 0)
            P.SEND -> perform(w, if (tone == null) "语音发送失败，请检查文件格式或聊天状态"
                else "HiFi 发送失败，请检查音频格式、临时空间或聊天状态") {
                val rates = work.send(page, index, w.talker, tone, valid)
                if (rates != null) Result(null, "已交给微信发送\n$rates") else Result(page, "微信未接受发送请求")
            }
            P.SEND_SONG -> perform(w, "歌曲发送失败，请检查网络或聊天状态") {
                val rates = work.sendSong(page, index, w.talker, tone, valid)
                if (rates != null) Result(null, "已转换为语音并交给微信发送\n$rates") else Result(page, "微信未接受歌曲语音发送")
            }
        }
    }

    private fun save(w: Window, group: VoiceLibrary.Group, attempt: Int) {
        perform(w, "语音收藏失败，请检查语音和存储空间") {
            if (work.collect(checkNotNull(w.record), w.id, group)) Result(null, "已收藏到${group.title}")
            else if (attempt < 2) Result(null, retry = { save(w, group, attempt + 1) })
            else Result(null, "未取得完整语音，请先在微信播放下载后重试")
        }
    }

    private class Result(
        val page: VoicePanelPage?,
        val note: String = "",
        val retry: (() -> Unit)? = null,
        val preview: (() -> Unit)? = null,
    )

    private fun perform(w: Window, failure: String, action: () -> Result) {
        if (!player.stop()) return dismiss(w, "试听资源释放失败，请重试")
        if (!busy.compareAndSet(false, true)) return dismiss(w)
        w.pending = true
        val previous = w.page
        var result = Result(previous, failure)
        try {
            feature.submit({
                try {
                    if (!w.cancelled && window === w && sameAccount()) {
                        work.releaseOperation()
                        result = action()
                    }
                } catch (problem: VoiceLibrary.Problem) {
                    result = Result(previous, problem.note)
                } catch (e: Exception) {
                    if (active() && window === w && !w.cancelled) feature.report(e)
                } catch (e: LinkageError) {
                    feature.report(e)
                } finally {
                    try { work.releaseOperation() } catch (e: Exception) { feature.reportCleanup(e) }
                }
            }, {
                // Only after actual task exit can the next action borrow this feature's one worker.
                busy.set(false)
                if (active() && window === w) main.post("result") {
                    try { publish(w, result) }
                    catch (e: Exception) { feature.report(e); dismiss(w) }
                }
                retryCleanup()
            })
        } catch (e: RuntimeException) {
            busy.set(false)
            feature.report(e)
            dismiss(w, "语音处理暂不可用")
        }
    }

    private fun publish(w: Window, result: Result) {
        if (!live(w)) return dismiss(w)
        result.retry?.let { retry ->
            if (!main.post("file", 750) { if (live(w)) retry() else dismiss(w) }) dismiss(w, "语音未就绪")
            return
        }
        val page = result.page ?: return dismiss(w, result.note)
        w.page = page
        w.revision++
        w.pending = false
        // The page is unchanged during preview. A state reply acknowledges this revision.
        if (w.controls && result.preview != null) return result.preview.invoke()
        w.client?.send(P.CONTENT, Bundle().apply {
            putInt(P.REVISION, w.revision)
            putBoolean(P.PICK, w.picking)
            putBoolean(P.HIFI, w.controls && !w.picking)
            val playlist = !w.picking && page.playlist
            putBoolean(P.PLAYLIST, playlist)
            putInt(P.GROUP, if (w.picking) page.group else if (playlist) 0 else page.group + 1)
            val labels = if (w.picking) page.groups.map { it.title }
            else listOf("歌单") + page.groups.map { it.title }
            putStringArrayList(P.GROUPS, ArrayList(labels))
            putBoolean(P.RENAMEABLE, !w.picking && !playlist)
            putBoolean(P.DELETABLE, !w.picking && !playlist && !page.groups[page.group].isDefault)
            putStringArrayList(P.ROWS, page.rows.mapTo(ArrayList()) { it.name })
            putStringArrayList(P.SONGS, page.songs.mapTo(ArrayList()) { it.title })
            putStringArrayList(P.ARTISTS, page.songs.mapTo(ArrayList()) { it.singer })
            putString(P.QUERY, page.query)
            putString(P.NOTE, result.note)
        })
        result.preview?.invoke()
    }

    private fun playback(w: Window, failed: Boolean) {
        if (window !== w || w.cancelled || !active()) return
        if (failed) notifyUser("试听失败，请检查音频或网络")
        if (!w.controls) return
        try {
            w.client?.send(P.PLAYBACK, Bundle().apply {
                putInt(P.REVISION, w.revision)
                putInt(P.INDEX, player.index)
                putInt(P.STATE, player.state)
                if (player.state != P.IDLE) putString(P.RATES, player.rates)
            })
        } catch (e: RuntimeException) {
            feature.report(e)
            dismiss(w)
        }
    }

    private fun notifyUser(text: String) {
        try { Toast.makeText(app, text, Toast.LENGTH_SHORT).show() }
        catch (e: RuntimeException) { feature.report(e) }
    }

    private fun dismiss(w: Window, note: String = "") {
        if (window !== w) return
        w.cancelled = true
        window = null
        player.stop()
        try { work.stopWindow() } catch (e: RuntimeException) { feature.reportCleanup(e) }
        main.cancel("ready")
        main.cancel("file")
        val client = w.client
        w.client = null
        w.page = null
        try { client?.send(P.CLOSE, null) } catch (e: RuntimeException) { feature.reportCleanup(e) }
        if (note.isNotEmpty() && active()) notifyUser(note)
    }

    override fun onActivityResumed(activity: Activity) {
        if (!active()) return
        // A translucent Nice window pauses its source. A return to WeChat also releases
        // the session if the remote process died without sending CANCEL.
        window?.let { dismiss(it) }
        hooks.recover(activity)
    }
    override fun onActivityStopped(activity: Activity) {
        window?.let { if (it.activity.get() === activity) dismiss(it) }
    }
    override fun onActivityDestroyed(activity: Activity) = onActivityStopped(activity)
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

    override fun close() {
        closed = true
        try { main.stop() } finally {
            try {
                if (!busy.get() && Looper.myLooper() != Looper.getMainLooper()) work.close()
            } finally {
                if (!restored || !player.clean()) main.cleanup {
                    try { window?.let { dismiss(it) } ?: player.stop() }
                    finally { if (!restored) restored = hooks.release() }
                }
                retryCleanup()
            }
        }
    }

    private fun retryCleanup() {
        val captured = token ?: return
        if (closed && restored && !busy.get() && main.idle() && retry.compareAndSet(false, true))
            HostRecoverySignals.uiCleanupCompleted(captured)
    }
    override fun cleanupComplete() = restored && main.idle() && !busy.get() && player.clean() && work.clean()

    companion object {
        @Volatile private var current = WeakReference<VoicePanelRuntime>(null)

        fun install(context: FeatureContext, application: Application) {
            val runtime = VoicePanelRuntime(context, application)
            runtime.start()
            current = WeakReference(runtime)
        }

        // Atomically publish both recipes. Capture the selected one before enqueueing a send.
        @JvmStatic fun configure(values: Map<String, Any>) {
            val panel = current.get()?.takeIf { it.active() } ?: return
            panel.tuning = if (values[S.HIFI.id()] == true) Tuning(
                VoiceHiFi.parse(values[S.LOCAL_TONE.id()] as? String ?: "0"),
                VoiceHiFi.parse(values[S.MUSIC_TONE.id()] as? String ?: "2"),
            ) else Tuning(null, null)
            panel.work.displayMillis = if (values[Duration.ENABLED.id()] == true)
                Duration.durationMillis(values[Duration.SECONDS.id()] as? Int ?: Duration.DEFAULT_SECONDS).toInt()
            else 0
        }

        @Suppress("DEPRECATION")
        private fun client(data: Bundle?): ResultReceiver? = data?.getParcelable(P.RECEIVER)
    }
}
