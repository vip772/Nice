// SPDX-License-Identifier: GPL-3.0-only
package com.nice.mm.host.homebar

import android.graphics.Bitmap

/** Atomic ownership of an entire native icon group, including temporary color swatches. */
internal class NativeIconBitmaps(private val resources: RenderResources) : AutoCloseable {
    private val pending = ArrayList<Bitmap>(9) // Four outlined/filled pairs plus one inline swatch.

    fun bitmap(width: Int, height: Int): Bitmap = resources.bitmap(width, height).also { pending += it }

    fun recycle(bitmap: Bitmap) {
        resources.recycle(bitmap)
        pending.remove(bitmap)
    }

    fun checkpoint(): Int = pending.size

    fun rollback(checkpoint: Int) {
        require(checkpoint in 0..pending.size)
        var failure: Throwable? = null
        for (index in pending.lastIndex downTo checkpoint) {
            val bitmap = pending[index]
            try { recycle(bitmap) }
            catch (problem: Throwable) { if (failure == null) failure = problem else failure.addSuppressed(problem) }
        }
        failure?.let { throw it }
    }

    /** Only the fully constructed group may transfer to the composition's disposal effect. */
    fun commit() { pending.clear() }

    override fun close() {
        var failure: Throwable? = null
        for (bitmap in pending.toList()) {
            try { recycle(bitmap) } catch (problem: Throwable) {
                if (failure == null) failure = problem else failure.addSuppressed(problem)
            }
        }
        // Failed entries stay charged and retained by RenderResources for its cleanup retry.
        failure?.let { throw it }
    }
}