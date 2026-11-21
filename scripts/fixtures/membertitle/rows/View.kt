package android.view

open class View {
    var visibility = VISIBLE
    var isClickable = false
    var isLongClickable = false
    var isFocusable = false
    var isFocusableInTouchMode = false

    companion object { const val VISIBLE = 0; const val INVISIBLE = 4; const val GONE = 8 }
}
