package com.nice.mm.host.homebar

import android.content.Context
import android.graphics.Canvas
import android.widget.FrameLayout

/** Includes AndroidComposeView's dirty-layer updates, which run outside root Modifier drawing. */
internal class HomeBarHostView(context: Context, private val guard: HomeBarDrawGuard) : FrameLayout(context) {
    override fun dispatchDraw(canvas: Canvas) {
        val checkpoint = canvas.save()
        try {
            guard.draw { drawChildren(canvas) }
        } finally {
            canvas.restoreToCount(checkpoint)
        }
    }

    private fun drawChildren(canvas: Canvas) {
        super.dispatchDraw(canvas)
    }
}
