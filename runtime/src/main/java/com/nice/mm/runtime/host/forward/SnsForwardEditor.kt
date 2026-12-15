package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.ResourceBudget
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One native editor transaction; file/network/codec work starts after the native screen opens.
 * Dedicated callback ownership survives feature shutdown long enough to drain files and remove UI.
 */
internal class SnsForwardEditor(
    private val host: ForwardHost,
    private val resolver: SnsForwardContentResolver,
    private val putImages: (Intent, List<PreparedSnsImage>) -> Boolean
) : DeferredCleanup {
    private val context = host.context
    private val handler = Handler(Looper.getMainLooper())
    private val modern = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    private val reset = host.targets.exact("Lcom/tencent/mm/plugin/sns/ui/SnsUploadUI;->${if (modern) "e8" else "F7"}(Landroid/os/Bundle;)V")
    private val navigation = host.targets.exact("Lcom/tencent/mm/plugin/sns/ui/SnsUploadUI;->${if (modern) "k8" else "L7"}()V")
    private val commit = host.targets.exact("Lcom/tencent/mm/plugin/sns/ui/SnsUploadUI\$10;->onMenuItemClick(Landroid/view/MenuItem;)Z")
    private val commitPage = commit.declaringClass.getDeclaredField("e").apply {
        check(type.name == PAGE); isAccessible = true
    }
    private val enableMenu = host.targets.method("com.tencent.mm.ui.MMActivity", "enableOptionMenu", Void.TYPE, java.lang.Boolean.TYPE)
    @Volatile private var current: Session? = null
    @Volatile private var closed = false

    private inner class Session(val snapshot: SnsForwardSnapshot, val permit: AutoCloseable) {
        val token = UUID.randomUUID().toString()
        val canceled = AtomicBoolean()
        val released = AtomicBoolean()
        val result = AtomicReference<Result<PreparedSnsForward>?>()
        var page = WeakReference<Activity>(null)
        var overlay = WeakReference<FrameLayout>(null)
        @Volatile var preparing = false
        @Volatile var ready = false
        @Volatile var retired = false
        @Volatile var pendingUi = false
        val delivery = Runnable {
            pendingUi = false
            try { if (closed || canceled.get()) retire(this) else deliver(this) }
            catch (failure: Throwable) {
                context.report(failure)
                val target = page.get()
                retire(this)
                target?.finish()
            }
        }
        val cleanup = Runnable {
            pendingUi = false
            val target = page.get()
            try { retire(this) } catch (failure: Throwable) { context.report(failure) }
            if (!ready && target != null && !target.isFinishing && !target.isDestroyed)
                try { target.finish() } catch (failure: Throwable) { context.report(failure) }
        }
    }

    fun install() {
        context.modify(commit) { call ->
            val session = current
            val page = call.receiver()?.let { commitPage.get(it) } as? Activity
            if (session != null && page != null && matches(session, page) && !session.ready) {
                KavaReflector.invokeOrThrow(enableMenu, page, false)
                true
            } else call.proceed()
        }
        context.modify(navigation) { call ->
            val value = call.proceed()
            val session = current
            val page = call.receiver() as? Activity
            if (session != null && page != null && matches(session, page) && !session.ready)
                KavaReflector.invokeOrThrow(enableMenu, page, false)
            value
        }
    }

    fun open(activity: Activity, snapshot: SnsForwardSnapshot) {
        if (closed || !context.isActive() || activity.isFinishing || activity.isDestroyed) return
        if (current != null) { toast("请先关闭当前转发页面"); return }
        val permit = try { EDITORS.reserve(context.id(), 1) }
        catch (_: java.util.concurrent.RejectedExecutionException) { toast("上次媒体任务正在结束，请稍后重试"); return }
        val session = Session(snapshot, permit)
        current = session
        val intent = Intent().setClassName(activity.packageName, PAGE).apply {
            putExtra("Ksnsupload_type", 0)
            putExtra("Kdescription", snapshot.text)
            putExtra(EXTRA_TRANSACTION, session.token)
            putStringArrayListExtra("sns_kemdia_path_list", arrayListOf())
        }
        try { activity.startActivity(intent) }
        catch (failure: Throwable) { retire(session); context.report(failure); toast("朋友圈编辑界面不可用") }
    }

    /** onActivityResumed is after SnsUploadUI's full onCreate, including both media backends. */
    fun resumed(page: Activity) {
        val session = current ?: return
        if (closed || !matches(session, page)) return
        val previous = session.page.get()
        if (previous === page) return
        if (previous != null) { retire(session); return }
        session.page = WeakReference(page)
        try {
            KavaReflector.invokeOrThrow(enableMenu, page, false)
            val root = FrameLayout(page)
            val size = (48 * page.resources.displayMetrics.density).toInt().coerceAtLeast(1)
            root.addView(ProgressBar(page), FrameLayout.LayoutParams(size, size, Gravity.CENTER))
            page.addContentView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, size * 2, Gravity.BOTTOM))
            session.overlay = WeakReference(root)
            prepare(session)
        } catch (failure: Throwable) { context.report(failure); retire(session); page.finish() }
    }

    fun destroyed(page: Activity) {
        val session = current ?: return
        if (matches(session, page) && (session.page.get() == null || session.page.get() === page)) retire(session)
    }

    private fun matches(session: Session, page: Activity) = page.javaClass.name == PAGE &&
        page.intent?.getStringExtra(EXTRA_TRANSACTION) == session.token

    private fun prepare(session: Session) {
        if (session.preparing || session.ready || session.canceled.get() || closed) return
        session.preparing = true
        resolver.prepareAsync(session.snapshot, session.canceled) { outcome ->
            session.result.set(outcome)
            session.preparing = false
            if (closed || session.canceled.get()) {
                discardResult(session)
                release(session)
            } else synchronized(session) {
                if (closed || session.canceled.get()) { discardResult(session); release(session) }
                else {
                    session.pendingUi = true
                    if (!handler.post(session.delivery)) {
                        session.pendingUi = false
                        session.canceled.set(true)
                        discardResult(session)
                        // Remain owned until close retries UI retirement on main.
                    }
                }
            }
        }
    }

    private fun deliver(session: Session) {
        val outcome = session.result.getAndSet(null) ?: return
        val page = session.page.get()
        if (closed || current !== session || session.canceled.get() || page == null || page.isFinishing || page.isDestroyed) {
            outcome.getOrNull()?.let(::discard)
            retire(session)
            return
        }
        outcome.fold({ apply(session, page, it) }, { failure ->
            if (failure !is InterruptedException) context.report(failure)
            retry(session, page)
        })
    }

    private fun apply(session: Session, page: Activity, prepared: PreparedSnsForward) {
        val intent = checkNotNull(page.intent)
        var tokens = emptyList<String>()
        try {
            check(host.sameAccount() && current === session && !closed && !session.canceled.get())
            when {
                prepared.video.isNotBlank() -> {
                    intent.putExtra("Ksnsupload_type", 14)
                    intent.putExtra("KSightPath", prepared.video)
                    intent.putExtra("KSightThumbPath", prepared.videoThumb)
                }
                prepared.images.isNotEmpty() -> {
                    intent.putExtra("Ksnsupload_type", 0)
                    if (!putImages(intent, prepared.imageItems))
                        intent.putStringArrayListExtra("sns_kemdia_path_list", ArrayList(prepared.images))
                }
                else -> error("Forward media unavailable")
            }
            tokens = host.disk.handoff(prepared.paths(), intent)
            // F7 resets only the media widget; text/range/location/@ widgets remain on this page.
            KavaReflector.invokeOrThrow(reset, page, null)
            session.ready = true
            removeOverlay(session)
            KavaReflector.invokeOrThrow(navigation, page)
            release(session)
        } catch (failure: Throwable) {
            // A partially initialized native widget may still read these files. Its page owns
            // successful handoff tokens until onDestroy, including feature disable/failure.
            if (tokens.isEmpty()) discard(prepared)
            context.report(failure)
            if (tokens.isNotEmpty()) { retire(session); page.finish() }
            else retry(session, page)
        }
    }

    private fun retry(session: Session, page: Activity) {
        if (closed || session.canceled.get() || current !== session) { retire(session); return }
        KavaReflector.invokeOrThrow(enableMenu, page, false)
        val overlay = session.overlay.get() ?: return
        overlay.removeAllViews()
        overlay.addView(TextView(page).apply {
            text = "媒体加载失败，点此重试"
            gravity = Gravity.CENTER
            setOnClickListener {
                val root = session.overlay.get() ?: return@setOnClickListener
                root.removeAllViews()
                root.addView(ProgressBar(root.context))
                prepare(session)
            }
        }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun removeOverlay(session: Session) {
        val view = session.overlay.get() ?: return
        (view.parent as? ViewGroup)?.removeView(view)
        view.removeAllViews()
        session.overlay.clear()
    }
    private fun toast(text: String) {
        android.widget.Toast.makeText(host.application, text, android.widget.Toast.LENGTH_SHORT).show()
    }
    private fun discard(prepared: PreparedSnsForward) { prepared.paths().forEach(host.disk::discard) }
    private fun discardResult(session: Session) { session.result.getAndSet(null)?.getOrNull()?.let(::discard) }
    private fun release(session: Session) {
        if (!session.preparing && (session.ready || session.retired) && session.released.compareAndSet(false, true)) session.permit.close()
    }
    private fun retire(session: Session) {
        session.canceled.set(true)
        resolver.cancel(session.canceled)
        handler.removeCallbacks(session.delivery)
        handler.removeCallbacks(session.cleanup)
        session.pendingUi = false
        discardResult(session)
        removeOverlay(session)
        session.page.clear()
        session.retired = true
        if (current === session) current = null
        release(session)
    }
    override fun close() {
        closed = true
        val session = current ?: return
        session.canceled.set(true)
        resolver.cancel(session.canceled)
        discardResult(session)
        synchronized(session) {
            handler.removeCallbacks(session.delivery)
            handler.removeCallbacks(session.cleanup)
            session.pendingUi = true
            if (!handler.post(session.cleanup)) session.pendingUi = false
        }
    }
    override fun cleanupComplete() = closed && current == null
    private companion object {
        const val PAGE = "com.tencent.mm.plugin.sns.ui.SnsUploadUI"
        const val EXTRA_TRANSACTION = "com.nice.mm.forward.editor_transaction"
        val EDITORS = ResourceBudget(1, 1, 1)
    }
}

internal fun PreparedSnsForward.paths(): List<String> =
    (imageItems.flatMap { listOf(it.imagePath, it.liveVideoPath) } + listOf(video, videoThumb)).filter { it.isNotBlank() }.distinct()
