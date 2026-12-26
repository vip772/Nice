package com.nice.mm.runtime.host.roundavatar

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.RoundAvatarSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException

/** Source shader/radius/cache semantics, with a generation-owned bounded weak allocation ledger. */
internal class RoundAvatarBitmaps(private val feature: FeatureContext) : DeferredCleanup {
    private data class Entry(val factor: Float, val bitmap: WeakReference<Bitmap>)
    private val cache = WeakHashMap<Bitmap, Entry>()
    private val originals = WeakHashMap<Bitmap, WeakReference<Bitmap>>()
    private val published = ArrayList<WeakReference<Bitmap>>(MAX_ENTRIES)
    private var closed = false
    private var reported = false

    @Synchronized
    fun round(source: Bitmap, radiusFactor: Float): Bitmap {
        if (closed || !feature.isActive() || source.isRecycled || source.width <= 0 || source.height <= 0) return source
        val original = originals[source]?.get()?.takeUnless { it.isRecycled } ?: source
        val factor = S.normalize(radiusFactor)
        cache[original]?.takeIf { it.factor == factor }?.bitmap?.get()?.takeUnless { it.isRecycled }?.let { return it }
        var live = 0L
        published.removeAll { reference ->
            val bitmap = reference.get()
            if (bitmap == null || bitmap.isRecycled) true else {
                live += bitmap.allocationByteCount.toLong()
                false
            }
        }
        originals.keys.removeAll { it.isRecycled }
        val bytes = original.width.toLong() * original.height * 4
        if (bytes > MAX_BYTES || live + bytes > MAX_BYTES || published.size >= MAX_ENTRIES) {
            reportOnce(RejectedExecutionException("Round avatar bitmap capacity"))
            return source
        }
        var output: Bitmap? = null
        return try {
            val result = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
            output = result
            check(live + result.allocationByteCount.toLong() <= MAX_BYTES) { "Round avatar allocation capacity" }
            result.density = original.density
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(original, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            val radius = minOf(original.width, original.height) * factor
            Canvas(result).drawRoundRect(0f, 0f, original.width.toFloat(), original.height.toFloat(), radius, radius, paint)
            if (!feature.isActive()) { result.recycle(); return source }
            // Evict only the lookup optimization, never a live publication's accounting.
            if (!cache.containsKey(original) && cache.size >= MAX_ENTRIES) cache.clear()
            cache[original] = Entry(factor, WeakReference(result))
            originals[result] = WeakReference(original)
            published.add(WeakReference(result))
            output = null
            result
        } catch (failure: Throwable) {
            output?.let { if (!it.isRecycled) it.recycle() }
            reportOnce(failure)
            source
        }
    }
    private fun reportOnce(failure: Throwable) {
        if (!reported) { reported = true; feature.report(failure) }
    }
    @Synchronized
    override fun close() { closed = true; cache.clear(); originals.clear() }
    @Synchronized
    override fun cleanupComplete(): Boolean {
        published.removeAll { it.get()?.isRecycled != false }
        return closed && published.isEmpty()
    }
    companion object {
        private const val MAX_ENTRIES = 256
        private const val MAX_BYTES = 32L * 1024 * 1024
    }
}