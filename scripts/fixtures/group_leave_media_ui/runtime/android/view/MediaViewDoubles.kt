package android.view

import android.content.Context

open class View(val context: Context) {
    fun interface OnClickListener { fun onClick(view: View) }
    fun setOnClickListener(listener: OnClickListener?) { }
}
open class ViewGroup(context: Context) : View(context) {
    open class LayoutParams(val width: Int, val height: Int) {
        companion object { const val MATCH_PARENT = -1 }
    }
    fun addView(view: View, params: LayoutParams) { }
}
interface SurfaceHolder {
    interface Callback {
        fun surfaceCreated(holder: SurfaceHolder)
        fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int)
        fun surfaceDestroyed(holder: SurfaceHolder)
    }
    fun addCallback(callback: Callback)
    fun removeCallback(callback: Callback)
}
class SurfaceView(context: Context) : View(context) {
    val holder: SurfaceHolder = object : SurfaceHolder {
        override fun addCallback(callback: SurfaceHolder.Callback) { }
        override fun removeCallback(callback: SurfaceHolder.Callback) { }
    }
    companion object { var last: SurfaceView? = null }
    init { last = this }
}
