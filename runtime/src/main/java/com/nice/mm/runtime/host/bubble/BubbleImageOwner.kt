package com.nice.mm.runtime.host.bubble

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.MessageBubbleSettings as S
import com.nice.mm.core.feature.MessageBubbleSettings.Slot
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference
import java.util.EnumMap
import java.util.LinkedHashMap
import java.util.concurrent.RejectedExecutionException

/**
 * One generation, one pre-reserved image envelope. It does not own views or install hooks.
 * Bitmaps returned by the renderer can also be retained by the host's background/display caches.
 * Published images are NEVER explicitly recycled: close drops our strong references, retains
 * weak retirement obligations, and releases the envelope only after Java Bitmap reachability
 * ends. Native render-cache lifetime is an Android boundary, not measured by this accounting.
 * Cleanup is retried by normal control events; there is no timer, GC request or reaper thread.
 */
internal class BubbleImageOwner(
    private val active: () -> Boolean,
    private val loader: (String, () -> Boolean) -> MessageBubbleImage.Asset?
) : DeferredCleanup {
    private val lock = Any()
    private val assets = EnumMap<Slot, MessageBubbleImage.Asset>(Slot::class.java)
    private val unique = LinkedHashMap<String, MessageBubbleImage.Asset>()
    private val published = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Bitmap, Boolean>())
    private val retired = ArrayList<WeakReference<Bitmap>>(14)
    private val drawables = ArrayList<WeakReference<Drawable>>(MAX_DRAWABLES)
    @Volatile private var closed = false
    private var preparing = false
    private var prepared = false
    private var preparations = 0

    /** Worker-only, at most one load attempt/generation, no filesystem work under the owner lock. */
    fun prepare(references: Map<Slot, String>) {
        HostEnvironment.requireWorker()
        require(references.size <= Slot.values().size)
        for ((slot, reference) in references) require(slot.setting().accepts(reference))
        synchronized(lock) {
            check(!closed && active() && !preparing && !prepared && preparations == 0) { "Bubble image preparation unavailable" }
            preparations++
            preparing = true
        }
        var failure: Throwable? = null
        try {
            for ((slot, reference) in references) {
                if (reference.isEmpty()) continue
                checkActive()
                val cached = synchronized(lock) { unique[reference] }
                val image = cached ?: loader(reference, ::accepting)
                check(image != null) { "Bubble attachment decode failed" }
                // decode() already enforces source dimensions/pixels before returning. The owner
                // separately bounds physical Java bitmap allocation, including decoder row stride.
                if (image.bitmap.allocationByteCount > IMAGE_BYTES) {
                    if (!image.bitmap.isRecycled) image.bitmap.recycle()
                    throw RejectedExecutionException("Bubble decoded allocation capacity")
                }
                synchronized(lock) {
                    if (cached == null) {
                        check(unique.size < 14) { "Bubble image slot capacity" }
                        unique[reference] = image
                    }
                    if (!closed && active()) assets[slot] = image
                }
                checkActive()
            }
            synchronized(lock) { check(!closed && active()); prepared = true }
        } catch (error: Throwable) {
            failure = error
            throw error
        } finally {
            synchronized(lock) {
                preparing = false
                if (failure != null) closed = true
                if (closed) retireLocked()
            }
        }
    }

    private fun checkActive() { if (!accepting()) throw RejectedExecutionException("Bubble image generation closed") }
    private fun accepting() = !closed && active()

    data class Choice(val drawable: Drawable, val slot: Slot, val textColor: Int)
    /** Main bind is an O(1) slot lookup plus at most two source fallback candidates. No decode/I/O. */
    fun choose(kind: S.Kind, outgoing: Boolean, dark: Boolean, separateDark: Boolean): Choice? = synchronized(lock) {
        if (!accepting() || !prepared) return null
        for (slot in S.candidates(kind, outgoing, dark, separateDark)) {
            val image = assets[slot] ?: continue
            // The ledger holds only weak references. Compact on admission pressure, not on every bind.
            if (drawables.size >= MAX_DRAWABLES) {
                drawables.removeAll { it.get() == null }
                if (drawables.size >= MAX_DRAWABLES)
                    throw RejectedExecutionException("Bubble drawable alias capacity")
            }
            val drawable = image.newDrawable()
            drawables.add(WeakReference(drawable))
            published.add(image.bitmap)
            return Choice(drawable, slot, image.textColor)
        }
        null
    }

    private fun retireLocked() {
        // Called only when no decoder is in flight. Repeated close cannot append duplicate debt.
        if (preparing) return
        for (image in unique.values) {
            if (image.bitmap !in published) {
                if (!image.bitmap.isRecycled) image.bitmap.recycle()
            } else if (retired.none { it.get() === image.bitmap }) {
                check(retired.size < 15) { "Bubble retirement capacity" }
                retired.add(WeakReference(image.bitmap))
            }
        }
        published.clear()
        assets.clear()
        unique.clear()
        drawables.clear()
        retired.removeAll { it.get() == null }
    }
    override fun close() = synchronized(lock) {
        closed = true
        retireLocked()
    }
    override fun cleanupComplete(): Boolean = synchronized(lock) {
        retired.removeAll { it.get() == null }
        closed && !preparing && assets.isEmpty() && unique.isEmpty() && retired.isEmpty()
    }
    internal fun imageCount(): Int = synchronized(lock) { unique.size }
    internal fun retirementCount(): Int = synchronized(lock) { retired.count { it.get() != null } }
    companion object {
        private const val MAX_DRAWABLES = 512
        const val IMAGE_BYTES = 8 * 1024 * 1024
        const val ENVELOPE_BYTES = 120L * 1024 * 1024

        /** Ownership and weighted admission precede opening even the first attachment. */
        fun open(context: FeatureContext, application: Application): BubbleImageOwner {
            HostEnvironment.requireWorker()
            val source = BubbleImageSource(application)
            context.own(source)
            val owner = BubbleImageOwner(context::isActive, source::load)
            context.own(owner)
            context.cache<String, BubbleImageOwner>(owner).put("bubble-image-envelope", owner, ENVELOPE_BYTES)
            owner.prepare(Slot.values().associateWith { context.setting(it.setting()) })
            return owner
        }
    }
}
