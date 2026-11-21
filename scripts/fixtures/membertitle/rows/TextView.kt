package android.widget

import android.text.TextUtils
import android.text.method.MovementMethod
import android.view.View

class TextView : View() {
    var writes = 0
        private set
    var failWrite: String? = null
    var failAfterWrite = false
    var text: CharSequence = ""
        set(value) { write("text") { field = value; writes++ } }
    var maxLines = 1
        set(value) { write("maxLines") { field = value } }
    var ellipsize: TextUtils.TruncateAt? = TextUtils.TruncateAt.END
        set(value) { write("ellipsize") { field = value } }
    var movementMethod: MovementMethod? = null
        set(value) {
            write("movement") {
                field = value
                if (value != null) { isFocusable = true; isClickable = true; isLongClickable = true }
            }
        }
    var highlightColor = 17
    private var scrolling = true
    val isHorizontallyScrollable: Boolean get() = scrolling
    fun setHorizontallyScrolling(value: Boolean) { scrolling = value }
    fun setSingleLine(value: Boolean) { maxLines = if (value) 1 else Int.MAX_VALUE }
    fun requestLayout() = Unit

    private inline fun write(name: String, action: () -> Unit) {
        val failure = failWrite == name
        if (failure) failWrite = null
        if (failure && !failAfterWrite) throw IllegalStateException(name)
        action()
        if (failure) throw IllegalStateException(name)
    }
}
