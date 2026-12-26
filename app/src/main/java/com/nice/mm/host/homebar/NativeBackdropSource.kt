package com.nice.mm.host.homebar

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference

/** Samples native backgrounds on the pager's ancestor path, never an ancestor's View tree. */
internal class NativeBackdropSource {
    private class Surface {
        var view = WeakReference<View>(null)
        var background = WeakReference<Drawable>(null)
        var x = 0
        var y = 0
        var width = 0
        var height = 0
        var clipChildren = false
        var clipLeft = 0
        var clipTop = 0
        var clipRight = 0
        var clipBottom = 0
    }
    private val surfaces = Array(32) { Surface() }
    private var count = 0
    private val origin = IntArray(2)
    private val location = IntArray(2)
    private val bounds = Rect()

    /** Identity/geometry changes also matter when only a decor wallpaper, not the pager, is dirty. */
    fun refresh(source: View): Boolean {
        source.getLocationInWindow(origin)
        var changed = false
        var size = 0
        var ancestor = source.parent as? View
        while (ancestor != null) {
            check(size < surfaces.size) { "Home bar backdrop ancestor capacity exceeded" }
            val surface = surfaces[size++]
            ancestor.getLocationInWindow(location)
            val x = location[0] - origin[0]
            val y = location[1] - origin[1]
            val background = ancestor.background
            val group = ancestor as? ViewGroup
            val clipChildren = group?.clipChildren == true
            val padded = group?.clipToPadding == true
            val clipLeft = x + if (padded) group.paddingLeft else 0
            val clipTop = y + if (padded) group.paddingTop else 0
            val width = ancestor.width
            val height = ancestor.height
            val clipRight = x + width - if (padded) group.paddingRight else 0
            val clipBottom = y + height - if (padded) group.paddingBottom else 0
            if (surface.view.get() !== ancestor || surface.background.get() !== background ||
                surface.x != x || surface.y != y || surface.width != width || surface.height != height ||
                surface.clipChildren != clipChildren || surface.clipLeft != clipLeft || surface.clipTop != clipTop ||
                surface.clipRight != clipRight || surface.clipBottom != clipBottom) {
                if (surface.view.get() !== ancestor) surface.view = WeakReference(ancestor)
                if (surface.background.get() !== background) surface.background = WeakReference(background)
                surface.x = x
                surface.y = y
                surface.width = width
                surface.height = height
                surface.clipChildren = clipChildren
                surface.clipLeft = clipLeft
                surface.clipTop = clipTop
                surface.clipRight = clipRight
                surface.clipBottom = clipBottom
                changed = true
            }
            ancestor = ancestor.parent as? View
        }
        if (size != count) {
            for (index in size until count) {
                surfaces[index].view.clear()
                surfaces[index].background.clear()
            }
            count = size
            changed = true
        }
        return changed
    }

    fun draw(canvas: Canvas, source: View) {
        val checkpoint = canvas.save()
        try {
            // Keep the layer in pager-local viewport coordinates; Compose uses that same origin.
            canvas.clipRect(0, 0, source.width, source.height)
            for (index in count - 1 downTo 0) {
                val surface = surfaces[index]
                val ancestor = surface.view.get() ?: continue
                val x = surface.x
                val y = surface.y
                ancestor.background?.let { background ->
                    val saved = canvas.save()
                    background.copyBounds(bounds)
                    val resize = bounds.left != 0 || bounds.top != 0 ||
                        bounds.right != ancestor.width || bounds.bottom != ancestor.height
                    try {
                        canvas.translate(x.toFloat(), y.toFloat())
                        // Some immersive Drawables use drawColor(), which ignores their bounds.
                        canvas.clipRect(0, 0, ancestor.width, ancestor.height)
                        if (resize) background.setBounds(0, 0, ancestor.width, ancestor.height)
                        background.draw(canvas)
                    } finally {
                        try { if (resize) background.bounds = bounds } finally { canvas.restoreToCount(saved) }
                    }
                }
                if (surface.clipChildren) canvas.clipRect(
                    surface.clipLeft, surface.clipTop, surface.clipRight, surface.clipBottom,
                )
            }
            // View.draw does not apply the parent's scroll compensation for WxViewPager.
            canvas.translate(-source.scrollX.toFloat(), -source.scrollY.toFloat())
            source.draw(canvas)
        } finally {
            canvas.restoreToCount(checkpoint)
        }
    }
}
