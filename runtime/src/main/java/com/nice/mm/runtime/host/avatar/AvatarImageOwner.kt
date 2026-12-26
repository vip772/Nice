package com.nice.mm.runtime.host.avatar

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.CustomFriendAvatarSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.config.PaymentMediaStore
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference
import java.util.LinkedHashMap
import java.util.concurrent.RejectedExecutionException

/**
 * Generation-owned source/rounded caches. UI and draw hooks only perform in-memory lookups.
 * Source keeps the original 64-entry / 8 MiB LRU. Published output is never recycled: eviction
 * retains weak, weighted debt until its Java Bitmap is no longer reachable by the host.
 * Native rendering-cache lifetime remains an Android acceptance boundary.
 */
internal class AvatarImageOwner(
    private val feature: FeatureContext,
    private val application: Application,
    private val changed: () -> Unit
) : DeferredCleanup {
    internal data class Key(val reference: String, val factor: Float, val width: Int = 0, val height: Int = 0)
    private class Image(val bitmap: Bitmap) { var published = false }
    private val lock = Any()
    private val originals = LinkedHashMap<String, Image>(16, .75f, true)
    private val rendered = LinkedHashMap<Key, Image>(16, .75f, true)
    private val shortcuts = LinkedHashMap<Key, Image>()
    private val outstanding = ArrayList<WeakReference<Bitmap>>(256)
    private val requests = LinkedHashSet<Key>()
    private val failed = LinkedHashSet<Key>()
    @Volatile private var closed = false
    private var draining = false
    private var workerEntered = false
    private var drainTicket: java.util.concurrent.Future<*>? = null
    private var working = false
    private var reported = false

    /** Source radius/default/clamp; an active shape lease supplies the source round-avatar precedence. */
    fun bitmap(reference: String?, factor: Float, width: Int = 0, height: Int = 0): Bitmap? {
        if (reference.isNullOrEmpty() || closed || !feature.isActive()) return null
        val nativeRadius = factor.takeIf { it > 0f }?.coerceAtMost(.5f) ?: .1f
        val radius = if (width == 0) AvatarShapeState.factor(nativeRadius) else nativeRadius
        if (width !in 0..1024 || height !in 0..1024 || (width == 0) != (height == 0)) return null
        val key = Key(reference, radius, width, height)
        var schedule = false
        synchronized(lock) {
            if (closed || !feature.isActive()) return null
            (if (width == 0) rendered[key] else shortcuts[key])?.takeUnless { it.bitmap.isRecycled }
                ?.let { it.published = true; return it.bitmap }
            if (key !in failed && key !in requests) {
                if (requests.size >= MAX_PENDING) return null
                requests.add(key)
            }
            if (requests.isNotEmpty() && !draining) { draining = true; schedule = true }
        }
        if (schedule) launchDrain()
        return null
    }

    /** Native shortcut uses exactly int(48*density) pixels; prepare it before installing hooks. */
    fun prepare(references: Collection<String>) {
        HostEnvironment.requireWorker()
        require(references.size <= S.MAX_AVATARS)
        val desktopSize = (48f * application.resources.displayMetrics.density).toInt()
        if (feature.setting(S.DESKTOP_SHORTCUT)) require(desktopSize in 1..1024)
        for (reference in references.distinct()) {
            check(active()) { "Avatar generation closed" }
            if (feature.setting(S.DESKTOP_SHORTCUT)) load(Key(reference, .1f, desktopSize, desktopSize))
            load(Key(reference, AvatarShapeState.factor(.1f)))
        }
    }

    private fun launchDrain() {
        try {
            val ticket = feature.submit(::drain)
            synchronized(lock) { drainTicket = ticket }
        } catch (error: RejectedExecutionException) {
            synchronized(lock) { draining = false }
            reportOnce(error)
        }
    }
    private fun active() = !closed && feature.isActive() && !Thread.currentThread().isInterrupted
    private fun drain() {
        HostEnvironment.requireWorker()
        synchronized(lock) { workerEntered = true }
        try {
            while (active()) {
                val key = synchronized(lock) {
                    requests.firstOrNull()?.also { requests.remove(it) }
                } ?: break
                try { load(key) }
                // Do not invalidate the same visible views on a rejected load: their cache miss
                // would immediately resubmit it even when the retained image budget is still full.
                catch (error: RejectedExecutionException) { reportOnce(error); continue }
                catch (error: Exception) {
                    synchronized(lock) { if (failed.size < MAX_PENDING) failed.add(key) }
                    reportOnce(error)
                    continue
                }
                if (active()) changed()
            }
        } finally {
            val again = synchronized(lock) {
                draining = false
                workerEntered = false
                if (closed) releaseLocked()
                (active() && requests.isNotEmpty()).also { if (it) draining = true }
            }
            if (again) launchDrain()
        }
    }

    private fun load(key: Key) {
        HostEnvironment.requireWorker()
        synchronized(lock) {
            if (!active() || (if (key.width == 0) rendered else shortcuts).containsKey(key)) return
            check(!working) { "Concurrent avatar decoder" }
            // All published aliases remain charged. Only never-published LRU entries may be recycled.
            trimLocked()
            val addition = (if (originals.containsKey(key.reference)) 0 else SINGLE_BYTES).toLong() +
                (if (key.width == 0) SINGLE_BYTES.toLong() else key.width.toLong() * key.height * 4)
            fun <K> releaseOldest(cache: LinkedHashMap<K, Image>, retain: (K) -> Boolean): Boolean {
                val iterator = cache.entries.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    if (retain(entry.key)) continue
                    iterator.remove()
                    if (!entry.value.published && !entry.value.bitmap.isRecycled) entry.value.bitmap.recycle()
                    return true
                }
                return false
            }
            var live = liveBytesLocked()
            while (live + addition > MAX_LIVE_BYTES) {
                if (!releaseOldest(rendered) { false } && !releaseOldest(originals) { it == key.reference }) break
                trimLocked()
                live = liveBytesLocked()
            }
            if (outstanding.size >= 252 || live + addition > MAX_LIVE_BYTES ||
                (key.width != 0 && shortcuts.size >= S.MAX_AVATARS))
                throw RejectedExecutionException("Avatar retained bitmap capacity")
            working = true
        }
        var decoded: Bitmap? = null
        var output: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val source = synchronized(lock) { originals[key.reference]?.bitmap } ?: run {
                val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                val uri = PaymentMediaStore.uriForReference(key.reference)
                decoded = application.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                } ?: error("Avatar attachment decode unavailable")
                val next = requireNotNull(decoded)
                check(next.width in 1..1024 && next.height == next.width && next.allocationByteCount <= SINGLE_BYTES) {
                    "Avatar decoded dimensions capacity"
                }
                next
            }
            check(active()) { "Avatar generation closed" }
            if (key.width != 0) {
                scaled = if (source.width == key.width && source.height == key.height) null
                    else Bitmap.createScaledBitmap(source, key.width, key.height, true)
                // Desktop source uses an unrounded centre-cropped image, matching the original intent path.
                // createBitmap(source) may return source itself: keep desktop publication independent
                // from the unpublished source LRU's recycle and accounting lifetime.
                output = scaled ?: checkNotNull(source.copy(Bitmap.Config.ARGB_8888, false))
            } else {
                output = round(source, key.factor)
            }
            check(requireNotNull(output).allocationByteCount <= SINGLE_BYTES) { "Avatar output allocation capacity" }
            synchronized(lock) {
                check(active()) { "Avatar generation closed" }
                decoded?.let { bitmap ->
                    originals[key.reference] = Image(bitmap)
                    outstanding.add(WeakReference(bitmap))
                    decoded = null
                }
                val result = requireNotNull(output)
                (if (key.width == 0) rendered else shortcuts)[key] = Image(result)
                outstanding.add(WeakReference(result))
                output = null
                if (scaled === result) scaled = null
                trimLocked()
            }
        } finally {
            // Never-published local intermediates are ours and safe to recycle, including cancellation.
            output?.let { if (!it.isRecycled) it.recycle() }
            if (scaled !== output) scaled?.let { if (!it.isRecycled) it.recycle() }
            decoded?.let { if (!it.isRecycled) it.recycle() }
            synchronized(lock) { working = false; if (closed) releaseLocked() }
        }
    }

    private fun round(source: Bitmap, factor: Float): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            val radius = minOf(source.width, source.height) * factor
            Canvas(output).drawRoundRect(0f, 0f, source.width.toFloat(), source.height.toFloat(), radius, radius, paint)
            return output
        } catch (error: Throwable) { output.recycle(); throw error }
    }

    private fun trimLocked() {
        fun <K> trim(cache: LinkedHashMap<K, Image>) {
            var total = cache.values.sumOf { it.bitmap.allocationByteCount.toLong() }
            val iterator = cache.entries.iterator()
            while (iterator.hasNext() && (cache.size > 64 || total > CACHE_BYTES)) {
                val entry = iterator.next().value
                total -= entry.bitmap.allocationByteCount
                iterator.remove()
                if (!entry.published && !entry.bitmap.isRecycled) entry.bitmap.recycle()
            }
        }
        trim(originals); trim(rendered)
        outstanding.removeAll { it.get()?.isRecycled != false }
    }
    private fun liveBytesLocked(): Long = outstanding.sumOf { reference ->
        reference.get()?.takeUnless { it.isRecycled }?.allocationByteCount?.toLong() ?: 0L
    }
    private fun releaseLocked() {
        requests.clear(); failed.clear()
        if (!workerEntered && drainTicket?.isDone == true) draining = false
        if (working) return
        fun release(images: Collection<Image>) {
            for (image in images) {
                if (!image.published && !image.bitmap.isRecycled) image.bitmap.recycle()
            }
        }
        release(originals.values)
        release(rendered.values)
        release(shortcuts.values)
        originals.clear(); rendered.clear(); shortcuts.clear()
        outstanding.removeAll { it.get()?.isRecycled != false }
    }
    private fun reportOnce(error: Throwable) {
        val report = synchronized(lock) { if (reported) false else { reported = true; true } }
        if (report) feature.report(error)
    }
    override fun close() = synchronized(lock) { closed = true; releaseLocked() }
    override fun cleanupComplete(): Boolean = synchronized(lock) {
        if (!workerEntered && drainTicket?.isDone == true) draining = false
        outstanding.removeAll { it.get()?.isRecycled != false }
        closed && !working && !draining && outstanding.isEmpty()
    }
    companion object {
        private const val MAX_PENDING = 128
        private const val SINGLE_BYTES = 4 * 1024 * 1024
        private const val CACHE_BYTES = 8L * 1024 * 1024
        private const val MAX_SCRATCH = 12L * 1024 * 1024
        private const val MAX_LIVE_BYTES = 32L * 1024 * 1024
        const val ENVELOPE_BYTES = 44L * 1024 * 1024
    }
}
