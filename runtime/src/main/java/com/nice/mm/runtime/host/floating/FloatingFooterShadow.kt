package com.nice.mm.runtime.host.floating

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.lang.ref.WeakReference
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One externally owned shadow per Footer card (at most 3 * 32 owners).
 *
 * Retain this DeferredCleanup BEFORE update, even if overlay.add throws. update/hide/close
 * run on the main thread from the owner's existing layout/pre-draw events. No listeners,
 * tasks, bitmaps, layers or Hooks are created here; draw only reads cached primitives.
 *
 * overlayHost is the already known ChattingScrollLayout, never a searched ancestor.
 * Resolve at most 48 descendant identities, including the card and excluding that host.
 * Intermediate scroll, fractional translation, rectangular clips and alpha are supported.
 * The host's own scroll/transform/alpha already apply to its overlay, so are not doubled.
 * Non-translation descendant transforms, legacy animations and intermediate outline clips
 * hide this optional decoration until an ordinary update sees a supported chain again.
 *
 * visibleHeightPx is the actual TOP-ANCHORED outline height in card-local pixels. The
 * below-panel owner must pass its clipped input-row height, not the full Footer height.
 * Eight cached soft-edge layers exclude the actual rounded card fill. Neither native
 * layout/background/alpha/touch nor elevation is changed.
 */
internal class FloatingFooterShadow : Drawable(), DeferredCleanup {
    private var host = WeakReference<ViewGroup>(null)
    private var installed = false
    private var addComplete = false
    private var closed = false
    private var renderVisible = false
    private val cardRect = RectF()
    private val cardShape = Path()
    private val clipRect = RectF()
    private val clipScratch = Rect()
    private val layers = Array(LAYERS) { RectF() }
    private val radii = FloatArray(LAYERS)
    private val paints = Array(LAYERS) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
    }
    private var corner = Float.NaN
    private var elevation = Float.NaN
    private var descendantAlpha = 0
    private var drawableAlpha = 255
    private var filter: ColorFilter? = null
    // Scratch scalar outputs never retain a View/Activity or allocate per update.
    private var nextLeft = 0f
    private var nextTop = 0f
    private var nextAlpha = 0
    private var nextClipLeft = Float.NEGATIVE_INFINITY
    private var nextClipTop = Float.NEGATIVE_INFINITY
    private var nextClipRight = Float.POSITIVE_INFINITY
    private var nextClipBottom = Float.POSITIVE_INFINITY

    /** A fresh projection for one refresh of the input and panel cards. No View is retained. */
    class Parents {
        private val clip = Rect()
        var x = 0f
            private set
        var y = 0f
            private set
        var alpha = 1f
            private set

        fun sample(root: View, footer: View): Boolean {
            // Explicit clips and uncommon transforms keep the full per-card walk.
            if (!simple(root) || !simple(footer)) return false
            x = root.left + root.translationX - footer.scrollX + footer.left + footer.translationX
            y = root.top + root.translationY - footer.scrollY + footer.top + footer.translationY
            alpha = root.alpha.coerceIn(0f, 1f) * footer.alpha.coerceIn(0f, 1f)
            return x.isFinite() && y.isFinite() && alpha.isFinite()
        }

        private fun simple(view: View) = view.isAttachedToWindow && view.visibility == View.VISIBLE &&
            view.hasOnlyTranslation() && !view.clipToOutline && !view.getClipBounds(clip)
    }

    @JvmOverloads
    fun update(
        view: View, overlayHost: ViewGroup, cornerPx: Float, elevationPx: Float,
        visibleHeightPx: Int = view.height, outerCard: View? = null,
        sharedRoot: View? = null, parents: Parents? = null,
    ) {
        requireMain()
        check(!closed) { "Floating footer shadow closed" }
        require(cornerPx.isFinite() && cornerPx >= 0f && elevationPx.isFinite() && elevationPx >= 0f && visibleHeightPx >= 0) {
            "Floating footer shadow dimensions must be finite and nonnegative"
        }
        val height = min(visibleHeightPx, view.height).coerceAtLeast(0)
        val valid = try {
            locate(view, overlayHost, height, outerCard, sharedRoot, parents)
        } catch (failure: Throwable) {
            hide()
            throw failure
        }
        val left = if (valid) nextLeft else 0f
        val top = if (valid) nextTop else 0f
        val right = left + if (valid) view.width else 0
        val bottom = top + if (valid) height else 0
        val alpha = if (valid) nextAlpha else 0
        val radius = min(cornerPx, min(right - left, bottom - top).coerceAtLeast(0f) * .5f)
        val offset = elevationPx * .35f
        val clipLeft = max(left - elevationPx, nextClipLeft)
        val clipTop = max(top - elevationPx + offset, nextClipTop)
        val clipRight = min(right + elevationPx, nextClipRight)
        val clipBottom = min(bottom + elevationPx + offset, nextClipBottom)
        val visible = valid && right > left && bottom > top && alpha > 0 && elevationPx > 0f &&
            min(right, nextClipRight) > max(left, nextClipLeft) &&
            min(bottom, nextClipBottom) > max(top, nextClipTop)

        // add may mutate before throwing. Retire the exact old host before any retry,
        // including retry on the SAME host. remove failure keeps its ownership intact.
        if (installed && (host.get() !== overlayHost || !addComplete)) {
            hide()
            removeOwnedOverlay()
        }
        val geometryChanged = cardRect.left != left || cardRect.top != top ||
            cardRect.right != right || cardRect.bottom != bottom || corner != radius || elevation != elevationPx
        val clipChanged = clipRect.left != clipLeft || clipRect.top != clipTop ||
            clipRect.right != clipRight || clipRect.bottom != clipBottom
        val alphaChanged = descendantAlpha != alpha
        val visibilityChanged = renderVisible != visible
        if (geometryChanged) {
            // Invalidate the old bounds as well as the new; overlays forward damage to host.
            if (installed) invalidateSelf()
            cardRect.set(left, top, right, bottom)
            cardShape.rewind()
            cardShape.addRoundRect(cardRect, radius, radius, Path.Direction.CW)
            corner = radius
            elevation = elevationPx
            for (index in 0 until LAYERS) {
                val spread = elevationPx * (LAYERS - index).toFloat() / LAYERS
                layers[index].set(left - spread, top - spread + offset, right + spread, bottom + spread + offset)
                radii[index] = radius + spread
            }
            setBounds(floor(left - elevationPx).toInt(), floor(top - elevationPx + offset).toInt(),
                ceil(right + elevationPx).toInt(), ceil(bottom + elevationPx + offset).toInt())
        }
        if (clipChanged) clipRect.set(clipLeft, clipTop, clipRight, clipBottom)
        descendantAlpha = alpha
        if (alphaChanged) updatePaintAlpha()
        renderVisible = visible
        if (visible && !installed) {
            host = WeakReference(overlayHost)
            installed = true
            addComplete = false
            try {
                overlayHost.overlay.add(this)
                addComplete = true
            } catch (failure: Throwable) {
                hide()
                throw failure
            }
            invalidateSelf()
        } else if (geometryChanged || clipChanged || alphaChanged || visibilityChanged) invalidateSelf()
    }

    private fun intersectClip(left: Float, top: Float, right: Float, bottom: Float) {
        nextClipLeft = max(nextClipLeft, left)
        nextClipTop = max(nextClipTop, top)
        nextClipRight = min(nextClipRight, right)
        nextClipBottom = min(nextClipBottom, bottom)
    }

    private fun offsetClip(x: Float, y: Float) {
        nextClipLeft += x
        nextClipTop += y
        nextClipRight += x
        nextClipBottom += y
    }

    /** All positions are host CONTENT coordinates, as is the overlay's Canvas. */
    private fun locate(
        view: View, overlayHost: ViewGroup, height: Int, outerCard: View?, sharedRoot: View?, parents: Parents?,
    ): Boolean {
        // Internal linear/relative wrappers clip their native children, not the separately
        // owned outer shadow. Explicit clips and the ChattingScrollLayout still apply.
        val external = outerCard?.parent === overlayHost
        nextAlpha = 0
        nextClipLeft = Float.NEGATIVE_INFINITY
        nextClipTop = Float.NEGATIVE_INFINITY
        nextClipRight = Float.POSITIVE_INFINITY
        nextClipBottom = Float.POSITIVE_INFINITY
        if (view === overlayHost || !overlayHost.isAttachedToWindow || overlayHost.visibility != View.VISIBLE ||
            !overlayHost.alpha.isFinite() || overlayHost.alpha <= 0f) return false
        var current: View = view
        var left = 0f
        var top = 0f
        var alpha = 1f
        for (depth in 0 until MAX_ANCESTORS) {
            if (parents != null && current === sharedRoot && current !== view && external &&
                current.parent === outerCard && depth <= MAX_ANCESTORS - 2) {
                // The previous step already subtracted the root's scroll. Preserve all
                // clips and opacity from the individual panel branch below the root.
                left += parents.x
                top += parents.y
                alpha *= parents.alpha
                offsetClip(parents.x, parents.y)
                break
            }
            if (!current.isAttachedToWindow || current.visibility != View.VISIBLE || !current.hasOnlyTranslation()) return false
            val ownAlpha = current.alpha
            if (!ownAlpha.isFinite()) return false
            alpha *= ownAlpha.coerceIn(0f, 1f)
            if (current === view) {
                // The supplied height models our own outline. An unrelated native clip
                // that cuts that rectangle cannot safely be copied as a new shadow shape.
                if (current.getClipBounds(clipScratch) && (clipScratch.left > 0 || clipScratch.top > 0 ||
                        clipScratch.right < view.width || clipScratch.bottom < height)) return false
            } else {
                if (current.clipToOutline) return false
                if (current.getClipBounds(clipScratch)) intersectClip(clipScratch.left.toFloat(), clipScratch.top.toFloat(),
                    clipScratch.right.toFloat(), clipScratch.bottom.toFloat())
                if (!external && current is ViewGroup) clipChildren(current, 0f, 0f)
            }
            val x = current.left + current.translationX
            val y = current.top + current.translationY
            left += x
            top += y
            offsetClip(x, y)
            if (!left.isFinite() || !top.isFinite()) return false
            val parent = current.parent
            if (parent === overlayHost) {
                if (external && current !== outerCard) return false
                break
            }
            if (depth == MAX_ANCESTORS - 1) return false
            current = parent as? View ?: return false
            val scrollX = -current.scrollX.toFloat()
            val scrollY = -current.scrollY.toFloat()
            left += scrollX
            top += scrollY
            offsetClip(scrollX, scrollY)
        }
        if (!left.isFinite() || !top.isFinite()) return false
        // The host scroll is already applied to the overlay canvas.
        clipChildren(overlayHost, overlayHost.scrollX.toFloat(), overlayHost.scrollY.toFloat())
        nextLeft = left
        nextTop = top
        nextAlpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        return true
    }

    private fun clipChildren(parent: ViewGroup, x: Float, y: Float) {
        if (parent.clipChildren) intersectClip(x, y, x + parent.width, y + parent.height)
        if (parent.clipToPadding && (parent.paddingLeft != 0 || parent.paddingTop != 0 || parent.paddingRight != 0 || parent.paddingBottom != 0)) {
            intersectClip(x + parent.paddingLeft, y + parent.paddingTop, x + parent.width - parent.paddingRight, y + parent.height - parent.paddingBottom)
        }
    }

    override fun draw(canvas: Canvas) {
        if (!renderVisible || closed || drawableAlpha == 0) return
        // The canvas clip can be much smaller than the overlay. Only reject a clip
        // outside the entire shadow or wholly inside one of the two solid rectangles
        // inscribed in the rounded card. Corners and full display lists keep all layers.
        val clip = clipScratch
        if (!canvas.getClipBounds(clip) || clip.right <= clipRect.left || clip.left >= clipRect.right ||
            clip.bottom <= clipRect.top || clip.top >= clipRect.bottom) return
        if (clip.left >= cardRect.left && clip.right <= cardRect.right &&
            clip.top >= cardRect.top && clip.bottom <= cardRect.bottom &&
            ((clip.left >= cardRect.left + corner && clip.right <= cardRect.right - corner) ||
                (clip.top >= cardRect.top + corner && clip.bottom <= cardRect.bottom - corner))) return
        val saved = canvas.save()
        try {
            if (!canvas.clipRect(clipRect.left, clipRect.top, clipRect.right, clipRect.bottom)) return
            if (!canvas.clipOutPath(cardShape)) return
            for (index in 0 until LAYERS) canvas.drawRoundRect(layers[index], radii[index], radii[index], paints[index])
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    override fun setAlpha(alpha: Int) {
        requireMain()
        val next = alpha.coerceIn(0, 255)
        if (drawableAlpha == next) return
        drawableAlpha = next
        updatePaintAlpha()
        invalidateSelf()
    }

    override fun getAlpha(): Int = drawableAlpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        requireMain()
        if (filter === colorFilter) return
        filter = colorFilter
        for (paint in paints) paint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun getColorFilter(): ColorFilter? = filter

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private fun updatePaintAlpha() {
        val effective = descendantAlpha * drawableAlpha
        for (index in 0 until LAYERS) paints[index].alpha = ((index + 2) * effective + 32512) / 65025
    }

    /** Temporarily stop drawing, retaining overlay ownership and any removal debt. */
    fun hide() {
        requireMain()
        if (renderVisible) {
            renderVisible = false
            invalidateSelf()
        }
    }

    private fun removeOwnedOverlay() {
        if (!installed) return
        // A collected host has also relinquished its overlay; do not retain Activity/View.
        host.get()?.overlay?.remove(this)
        installed = false
        addComplete = false
        host.clear()
    }

    override fun close() {
        requireMain()
        closed = true
        try {
            hide()
        } finally {
            // Keep installed/host on any remove failure, including remove-then-throw.
            // Repeated close retries this old overlay before reporting completion.
            removeOwnedOverlay()
        }
    }

    override fun cleanupComplete(): Boolean = closed && !installed

    private companion object {
        const val LAYERS = 8
        const val MAX_ANCESTORS = 48
        fun requireMain() = check(Looper.myLooper() == Looper.getMainLooper()) { "Floating footer shadow requires main thread" }
    }
}

internal fun View.hasOnlyTranslation(): Boolean = animation == null && scaleX == 1f && scaleY == 1f &&
    rotation == 0f && rotationX == 0f && rotationY == 0f
