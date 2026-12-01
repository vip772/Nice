package com.nice.mm.runtime.host.frienddirect

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/** Touch belongs only to the statistics rectangle; movement and additional pointers cancel the click. */
internal class FriendDirectHitTarget(context: Context) : View(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var pointer = -1
    private var downX = 0f
    private var downY = 0f
    private var cancelled = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || !isClickable) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.pointerCount != 1 || !inside(event.x, event.y)) return false
                pointer = event.getPointerId(0)
                downX = event.x
                downY = event.y
                cancelled = false
                isPressed = true
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (event.pointerCount != 1 || index < 0 || !withinTap(event.getX(index), event.getY(index))) cancel()
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP,
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_OUTSIDE -> cancel()
            MotionEvent.ACTION_UP -> {
                val click = !cancelled && event.pointerCount == 1 && event.getPointerId(0) == pointer &&
                    withinTap(event.x, event.y)
                cancel()
                if (click) performClick()
            }
        }
        return true
    }

    private fun inside(x: Float, y: Float) = x >= 0 && y >= 0 && x < width && y < height
    private fun withinTap(x: Float, y: Float): Boolean {
        val dx = x - downX
        val dy = y - downY
        return inside(x, y) && dx * dx + dy * dy <= slop * slop
    }
    private fun cancel() { cancelled = true; pointer = -1; isPressed = false }
}
