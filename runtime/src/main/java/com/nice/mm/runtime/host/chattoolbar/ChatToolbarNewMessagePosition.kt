package com.nice.mm.runtime.host.chattoolbar

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import java.io.Closeable
import kotlin.math.roundToInt

/**
 * Footer-owned input-row positioning for the source-verified WeChat 8.0.78/3180 layout.
 * The owning feature must gate installation to versionCode 3180; this adapter intentionally
 * has no dependency on the source project's version utility.
 */
internal class ChatToolbarNewMessagePosition(
    private val footer: ViewGroup,
    private val toolbar: View,
    private val isActive: () -> Boolean = { true },
    private val onError: (Throwable) -> Unit,
) : Closeable {
    private class Chip(val id: Int) {
        var view: View? = null
        var baseline = 0f
        var applied = 0f
        var ownsTranslation = false
    }

    private var observer: ViewTreeObserver? = null
    private var observing = false
    private var content: ViewGroup? = null
    private var input: View? = null
    private var chips = emptyArray<Chip>()
    private var childCount = -1
    private var failed = false
    private val footerPosition = IntArray(2)
    private val anchorPosition = IntArray(2)
    private val contentPosition = IntArray(2)
    private val chipPosition = IntArray(2)

    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        if (!observing || !isActive()) return@OnPreDrawListener true
        try {
            update()
        } catch (error: Throwable) {
            report(error)
            try {
                close()
            } catch (cleanup: Throwable) {
                if (cleanup !== error) error.addSuppressed(cleanup)
                report(error)
            }
        }
        true
    }

    /** Idempotently attach; incomplete prior cleanup must succeed before a new observer is added. */
    fun attach() {
        if (!isActive()) return
        if (observing && observer?.isAlive == true) return
        if (observer != null || chips.isNotEmpty() || content != null || input != null) {
            try {
                close()
            } catch (error: Throwable) {
                report(error)
                return
            }
        }
        failed = false
        try {
            attachVerified()
        } catch (error: Throwable) {
            report(error)
            try {
                close()
            } catch (cleanup: Throwable) {
                if (cleanup !== error) error.addSuppressed(cleanup)
                report(error)
            }
        }
    }

    private fun attachVerified() {
        val host = footer.context
        val info = host.packageManager.getPackageInfo(host.packageName, 0)
        @Suppress("DEPRECATION")
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        if (info.versionName != "8.0.78" || versionCode != 3180L) return

        var root: View = footer
        var depth = 0
        while (root.javaClass.name != CHAT_LAYOUT) {
            if (++depth > MAX_ANCESTOR_DEPTH) return
            root = root.parent as? View ?: return
        }
        fun named(name: String): Int = root.resources.getIdentifier(name, "id", host.packageName)

        val contentId = named(CONTENT_ID)
        val inputId = named(INPUT_ID)
        val historyId = named(HISTORY_ID)
        val quoteId = named(QUOTE_ID)
        if (contentId == 0 || inputId == 0 || historyId == 0 || quoteId == 0) return
        val parent = root.findViewById<View>(contentId) as? ViewGroup ?: return
        if (parent.javaClass.name != CHAT_CONTENT || parent.parent !== footer.parent) return
        val inputRow = footer.findViewById<View>(inputId) ?: return

        content = parent
        input = inputRow
        chips = arrayOf(Chip(historyId), Chip(quoteId))
        childCount = -1
        val currentObserver = footer.viewTreeObserver
        // Publish ownership before registration: a native adapter may partially register and throw.
        observer = currentObserver
        observing = true
        currentObserver.addOnPreDrawListener(preDraw)
    }

    private fun update() {
        val parent = content ?: return
        if (parent.parent !== footer.parent || !footer.isShown || footer.height <= 0) {
            chips.forEach(::restore)
            return
        }

        // Native children are stable; re-resolve only after replacement or a count change.
        if (parent.childCount != childCount || chips.any { it.view != null && it.view?.parent !== parent }) {
            chips.forEach { state ->
                val found = parent.findViewById<View>(state.id)?.takeIf { it.parent === parent }
                if (found !== state.view) {
                    restore(state)
                    state.view = found
                }
            }
            childCount = parent.childCount
        }

        // Most chat frames display neither native notice. Resolve the two candidates once
        // and don't interrogate toolbar/keyboard geometry unless one can actually be moved.
        var eligible = 0
        for (index in chips.indices) {
            val state = chips[index]
            val target = state.view
            val params = target?.layoutParams as? FrameLayout.LayoutParams
            if (target != null && params != null && target.height > 0 && target.width > 0 &&
                params.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM && target.isShown) {
                eligible = eligible or (1 shl index)
            } else restore(state)
        }
        if (eligible == 0) return
        val anchor = if (toolbar.isShown && toolbar.height > 0) toolbar else input
        if (anchor == null || !anchor.isShown || anchor.height <= 0) {
            chips.forEach(::restore)
            return
        }

        footer.getLocationOnScreen(footerPosition)
        anchor.getLocationOnScreen(anchorPosition)
        parent.getLocationOnScreen(contentPosition)
        val gap = (8 * footer.resources.displayMetrics.density).roundToInt()
        // Keep the whole hint outside the later footer hit rectangle and inside its original parent.
        val safeBottom = minOf(anchorPosition[1], footerPosition[1], contentPosition[1] + parent.height) - gap
        for (index in chips.indices) {
            if (eligible and (1 shl index) == 0) continue
            val state = chips[index]
            val target = state.view ?: continue
            if (safeBottom - target.height < contentPosition[1]) {
                restore(state)
                continue
            }

            if (!state.ownsTranslation || target.translationY != state.applied) {
                state.baseline = target.translationY
            }
            target.getLocationOnScreen(chipPosition)
            val nativeBottom = chipPosition[1] + target.height -
                (target.translationY - state.baseline).roundToInt()
            val next = state.baseline - (nativeBottom - safeBottom).coerceAtLeast(0)
            if (target.translationY != next) target.translationY = next
            state.applied = next
            state.ownsTranslation = true
        }
    }

    /** Preserve ownership if restoring a View fails; a later close() must retry it. */
    private fun restore(state: Chip) {
        if (!state.ownsTranslation) return
        val target = state.view
        if (target == null) {
            state.ownsTranslation = false
            return
        }
        val current = target.translationY
        if (current == state.applied && current != state.baseline) {
            // Clear ownership only after the native property write succeeds.
            target.translationY = state.baseline
        }
        state.ownsTranslation = false
    }

    /**
     * Release every independent resource even if another release fails. Failed observer removal
     * and failed translation restoration retain their references for an explicit later retry.
     */
    override fun close() {
        observing = false
        var failure: Throwable? = null
        val currentObserver = observer
        if (currentObserver != null) {
            try {
                if (currentObserver.isAlive) currentObserver.removeOnPreDrawListener(preDraw)
                observer = null
            } catch (error: Throwable) {
                failure = appendFailure(failure, error)
            }
        }

        chips.forEach { state ->
            try {
                restore(state)
            } catch (error: Throwable) {
                failure = appendFailure(failure, error)
            }
        }

        val restorePending = chips.any { it.ownsTranslation }
        if (observer == null && !restorePending) {
            chips = emptyArray()
            content = null
            input = null
            childCount = -1
            failed = false
        } else if (failure == null) {
            failure = IllegalStateException("Chat toolbar positioning cleanup remains pending")
        }
        failure?.let { throw IllegalStateException("Chat toolbar positioning cleanup incomplete", it) }
    }

    private fun appendFailure(previous: Throwable?, next: Throwable): Throwable {
        if (previous == null) return next
        if (previous !== next) previous.addSuppressed(next)
        return previous
    }

    private fun report(error: Throwable) {
        if (failed) return
        failed = true
        try {
            onError(error)
        } catch (_: Throwable) {
            // Logging/reporting failure must not replace the original positioning failure.
        }
    }

    private companion object {
        const val CHAT_LAYOUT = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout"
        const val CHAT_CONTENT = "com.tencent.mm.pluginsdk.ui.chat.ChattingContent"
        const val CONTENT_ID = "bki"
        const val INPUT_ID = "ssr"
        const val HISTORY_ID = "bm4"
        const val QUOTE_ID = "bm2"
        const val MAX_ANCESTOR_DEPTH = 24
    }
}
