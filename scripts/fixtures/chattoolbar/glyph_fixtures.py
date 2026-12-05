"""Count drawing primitives while executing the complete production Drawable, not extracted methods."""
SOURCES = {
    'Graphics.kt': '''package android.graphics
class ColorFilter
object PixelFormat {const val TRANSLUCENT = -3}
class Rect {
 var isEmpty=false
 fun width()=66
 fun height()=66
 fun exactCenterX()=33f
 fun exactCenterY()=33f
}
class Paint(flags:Int) {
 companion object {const val ANTI_ALIAS_FLAG=1}
 enum class Style {STROKE}
 enum class Cap {ROUND}
 enum class Join {ROUND}
 var color=0;var style=Style.STROKE;var strokeWidth=0f;var strokeCap=Cap.ROUND;var strokeJoin=Join.ROUND
 var alpha=255;var colorFilter:ColorFilter?=null
}
class Path {
 companion object {var totalOperations=0}
 var operations=0
 enum class Direction {CW}
 private fun op(){operations++;totalOperations++}
 fun moveTo(x:Float,y:Float)=op()
 fun lineTo(x:Float,y:Float)=op()
 fun cubicTo(a:Float,b:Float,c:Float,d:Float,e:Float,f:Float)=op()
 fun quadTo(a:Float,b:Float,c:Float,d:Float)=op()
 fun close()=op()
 fun addRoundRect(a:Float,b:Float,c:Float,d:Float,e:Float,f:Float,g:Direction)=op()
 fun addCircle(a:Float,b:Float,c:Float,d:Direction)=op()
 fun addOval(a:Float,b:Float,c:Float,d:Float,e:Direction)=op()
}
class Canvas {
 var draws=0;var saves=0;var restores=0
 fun save():Int{ saves++; return saves }
 fun translate(x:Float,y:Float){}
 fun scale(x:Float,y:Float){}
 fun drawPath(path:Path,paint:Paint){check(path.operations>0);draws++}
 fun restoreToCount(n:Int){restores++}
}
''',
    'Drawable.kt': '''package android.graphics.drawable
import android.graphics.*
abstract class Drawable {
 val bounds=Rect()
 var invalidations=0
 abstract fun draw(canvas:Canvas)
 abstract fun setAlpha(alpha:Int)
 abstract fun setColorFilter(colorFilter:ColorFilter?)
 abstract fun getOpacity():Int
 open fun getIntrinsicWidth()=0
 open fun getIntrinsicHeight()=0
 fun invalidateSelf(){invalidations++}
}
''',
}
