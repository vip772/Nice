package com.nice.mm.host.homebar

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.View
import com.nice.mm.runtime.host.homebar.HomeBarUi
import kotlin.math.ceil

/** Reservations cover library-owned graphics layers too, and survive failed composition disposal. */
class RenderResources(private val callbacks: HomeBarUi.Callbacks) : AutoCloseable {
    private data class Allocation(val lease: AutoCloseable, var bitmap: Bitmap? = null)
    private val allocations = mutableListOf<Allocation>()
    private val observers = mutableListOf<AutoCloseable>()
    private var closing = false
    private var graphicsBytes = 0L
    private var sourcePixels = 0L
    private var capacityFailureReported = false

    fun active(): Boolean = !closing && callbacks.active()

    fun beginClose() { closing = true }

    fun observe(observer: AutoCloseable) {
        check(active()) { "Home bar renderer is no longer active" }
        check(observers.size < 4) { "Home bar observer cleanup pending" }
        observers += observer
    }

    fun releaseObserver(observer: AutoCloseable) {
        observer.close()
        observers.remove(observer)
    }

    fun report(failure: Throwable) {
        if (active()) callbacks.failure(failure)
    }

    fun closeObservers() {
        var failure: Throwable? = null
        for (observer in observers.toList()) {
            try { releaseObserver(observer) } catch (problem: Throwable) {
                if (failure == null) failure = problem else failure.addSuppressed(problem)
            }
        }
        failure?.let { throw it }
    }

    /** Pre-R has no WindowMetrics. Prefer a measured decor; never charge the whole display
     * to an unmeasured multi-window Activity. */
    @Suppress("DEPRECATION")
    private fun windowBounds(activity: Activity, metrics: DisplayMetrics): Rect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return activity.windowManager.currentWindowMetrics.bounds
        val decor = activity.window.decorView
        if (decor.width > 0 && decor.height > 0) return Rect(0, 0, decor.width, decor.height)
        val legacy = if (activity.isInMultiWindowMode) metrics else DisplayMetrics().also {
            activity.windowManager.defaultDisplay.getRealMetrics(it)
        }
        return Rect(0, 0, legacy.widthPixels, legacy.heightPixels)
    }

    fun ensureGraphics(source: View, activity: Activity, count: Int) {
        check(active()) { "Home bar renderer is no longer active" }
        if (graphicsBytes != 0L) {
            checkSource(source.width, source.height)
            return
        }
        val metrics = source.resources.displayMetrics
        val density = metrics.density * 1.5f // The source's full supported scale range, once/session.
        // App display metrics may exclude system bars. Hiding native tabs requests a new
        // layout; the first edge-to-edge pager can fill the window even if it is still 0x0 now.
        val window = windowBounds(activity, metrics)
        val sourceCapacity = maxOf(source.width.toLong() * source.height, window.width().toLong() * window.height())
        val width = ceil((count * 76f + 8f) * density).toLong()
        val height = ceil(64f * density).toLong()
        val blurNode = blurNodeBytes(width, height, density)
        val pillWidth = ceil(76f * density).toLong()
        val pillHeight = ceil(56f * density).toLong()
        val pillPadding = ceil(14f * density).toLong()
        val pill = plane(pillWidth + 2 * pillPadding, pillHeight + 2 * pillPadding)
        val tabs = plane(width, pillHeight)
        val shadowPadding = ceil(10f * density).toLong()
        val shadow = plane(width + 2 * shadowPadding, height + 2 * shadowPadding) +
            plane(pillWidth, pillHeight)
        val tintedAlpha = plane(width, pillHeight)
        // Each drawBackdrop clips via its own layout layer. Base and tinted layers each have a
        // translation transform; the selected pill has its animated refraction transform.
        val layouts = 2 * plane(width, height) + plane(pillWidth, pillHeight)
        val transforms = 2 * plane(width, height) + plane(pillWidth, pillHeight)
        val overlayHeight = height + ceil(12f * metrics.density).toLong() +
            maxOf(source.rootWindowInsets?.systemWindowInsetBottom ?: 0, ceil(48f * metrics.density).toInt())
        // A surviving Activity may rotate; reserve the overlay's wider orientation too.
        val viewportEdge = maxOf(source.width, source.height, window.width(), window.height()).toLong()
        val overlay = plane(maxOf(width, viewportEdge), overlayHeight)
        val bytes = sourceCapacity * 4L + 2 * blurNode + pill + tabs + shadow + tintedAlpha + layouts + transforms + overlay
        val lease = callbacks.reserve(bytes)
        allocations += Allocation(lease)
        sourcePixels = sourceCapacity
        graphicsBytes = bytes
    }

    /** Capacity is checked before a source layer can be resized or recorded. */
    fun checkSource(width: Int, height: Int): Boolean {
        if (!active()) return false
        if (width.toLong() * height <= sourcePixels) return true
        if (!capacityFailureReported) {
            capacityFailureReported = true
            callbacks.failure(java.util.concurrent.RejectedExecutionException("Home bar source exceeds admitted viewport"))
        }
        return false
    }

    private fun plane(width: Long, height: Long, scale: Int = 1): Long =
        ((width + scale - 1) / scale) * ((height + scale - 1) / scale) * 4L

    private fun blurNodeBytes(width: Long, height: Long, density: Float): Long {
        val maximum = LongArray(6) // primary/secondary main, cascade0 and cascade1.
        var crossfade = 0L
        val boundaries = floatArrayOf(3.5496478f, 9.5f, 20f, 44.10215f)
        for (scalePercent in 50..150 step 5) {
          val factor = scalePercent / 150f
          val scaledWidth = ceil(width * factor).toLong()
          val scaledHeight = ceil(height * factor).toLong()
          val scaledDensity = density * factor
          for (radius in 0..40) {
            val sigma = radius * scaledDensity * 0.45f
            val band = boundaries.indexOfFirst { sigma > it * 0.88f && sigma < it * 1.12f }
            val exponent = when {
                sigma >= 44.10215f -> 4
                sigma >= 20f -> 3
                sigma >= 9.5f -> 2
                sigma >= 3.5496478f -> 1
                else -> 0
            }
            val levels = if (band >= 0) intArrayOf(band, band + 1) else intArrayOf(exponent)
            levels.forEachIndexed { owner, exp ->
                val sf = 1 shl exp
                val padding = if (radius == 0) 0L else maxOf(ceil(24f * scaledDensity).toLong(), 13L * sf)
                val paddedWidth = scaledWidth + 2 * padding
                val paddedHeight = scaledHeight + 2 * padding
                maximum[owner] = maxOf(maximum[owner], plane(paddedWidth, paddedHeight, sf))
                if (sf > 2) maximum[2 + owner] = maxOf(maximum[2 + owner], plane(paddedWidth, paddedHeight, 2))
                if (sf == 16) maximum[4 + owner] = maxOf(maximum[4 + owner], plane(paddedWidth, paddedHeight, 8))
            }
            if (levels.size == 2) crossfade = maxOf(crossfade, plane(scaledWidth, scaledHeight))
          }
        }
        // No noise(), progressiveBlur(), or progressiveGradient is used by the source. Their
        // noise/sharp/stack layers therefore never allocate and are deliberately not charged.
        return maximum.sum() + crossfade
    }


    fun bitmap(width: Int, height: Int): Bitmap {
        check(active()) { "Home bar renderer is no longer active" }
        require(width > 0 && height > 0)
        val lease = callbacks.reserve(width.toLong() * height * 4L)
        val allocation = Allocation(lease)
        allocations += allocation
        return try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { allocation.bitmap = it }
        } catch (failure: Throwable) {
            try {
                lease.close()
                allocations.remove(allocation)
            } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    fun recycle(bitmap: Bitmap) {
        val allocation = allocations.firstOrNull { it.bitmap === bitmap } ?: return
        bitmap.recycle()
        allocation.bitmap = null
        allocation.lease.close()
        allocations.remove(allocation)
    }

    override fun close() {
        beginClose()
        closeObservers()
        var failure: Throwable? = null
        val iterator = allocations.iterator()
        while (iterator.hasNext()) {
            val allocation = iterator.next()
            try {
                allocation.bitmap?.recycle()
                allocation.bitmap = null
                allocation.lease.close()
                iterator.remove()
            } catch (problem: Throwable) {
                if (failure == null) failure = problem else failure.addSuppressed(problem)
            }
        }
        if (failure != null) throw failure
        graphicsBytes = 0
    }
}
