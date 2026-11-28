package com.nice.mm.host.homebar

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.PathInterpolator
import com.nice.mm.runtime.host.homebar.HomeBarUi

/** Drives the owned Android view directly; hiding must not wait for a Compose frame. */
internal class HomeBarVisibility(private val view: View) : AutoCloseable {
    private var hidden = false
    private var progress = 0f
    private var animator: ValueAnimator? = null

    fun update(config: HomeBarUi.Configuration, state: HomeBarUi.State, animate: Boolean) {
        val panelOpen = config.floating() && state.recentHidden()
        val next = panelOpen || (config.floating() && config.autoHide() && state.scrollHidden())
        if (next == hidden && !panelOpen) return
        hidden = next
        // An open panel must never keep the bar on top while a fade waits for its next frame.
        if (panelOpen || !animate || !view.isAttachedToWindow || !view.isLaidOut) {
            settle()
            return
        }
        val target = target()
        animator?.cancel()
        if (progress == target) return
        val motion = animator ?: ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300L
            interpolator = PathInterpolator(0.23f, 1f, 0.32f, 1f)
            addUpdateListener { render(it.animatedValue as Float) }
        }.also { animator = it }
        // Rebase distance after layout changes while the bar was invisible.
        render(progress)
        motion.setFloatValues(progress, target)
        motion.start()
    }

    private fun target() = if (hidden) 1f else 0f

    fun settle() {
        animator?.cancel()
        if (progress != target()) render(target())
    }

    private fun render(value: Float) {
        progress = value
        view.translationY = value * view.height
        view.alpha = 1f - value
        view.scaleX = 1f - 0.15f * value
        view.scaleY = view.scaleX
        // INVISIBLE preserves the measured slot without leaving a transparent touch target.
        view.visibility = if (value == 1f) View.INVISIBLE else View.VISIBLE
    }

    override fun close() {
        animator?.cancel()
        animator?.removeAllUpdateListeners()
        animator = null
    }
}
