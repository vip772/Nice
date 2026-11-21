package android.graphics

open class Shader { enum class TileMode { CLAMP } }

class LinearGradient(val x: Float, val y: Float, val endX: Float, val endY: Float,
                     val startColor: Int, val endColor: Int, val tileMode: TileMode) : Shader()

class RectF {
    var left = 0f
    var right = 0f
    fun set(left: Float, top: Float, right: Float, bottom: Float) {
        this.left = left
        this.right = right
    }
}

open class Paint {
    class FontMetricsInt(var top: Int = -10, var ascent: Int = -8, var descent: Int = 2, var bottom: Int = 3)

    var color = 0
    var shader: Shader? = null
    var isFakeBoldText = false
    var textSize = 20f
    val fontMetricsInt: FontMetricsInt get() = FontMetricsInt()
    fun measureText(text: CharSequence, start: Int, end: Int): Float = (end - start) * 8f
}

class Canvas {
    data class Draw(val color: Int, val shader: Shader?, val bold: Boolean)
    val rounds = mutableListOf<Draw>()
    val texts = mutableListOf<Draw>()
    var failText = false

    fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
        rounds += Draw(paint.color, paint.shader, paint.isFakeBoldText)
    }

    fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: Paint) {
        if (failText) throw IllegalStateException("drawText")
        texts += Draw(paint.color, paint.shader, paint.isFakeBoldText)
    }
}
