package android.text

open class TextPaint : android.graphics.Paint() { var isUnderlineText = false }
object TextUtils { enum class TruncateAt { END } }

interface Spanned : CharSequence {
    fun <T> getSpans(start: Int, end: Int, type: Class<T>): Array<T>
    fun getSpanStart(span: Any): Int
    fun getSpanEnd(span: Any): Int
    companion object { const val SPAN_EXCLUSIVE_EXCLUSIVE = 33 }
}

class SpannableStringBuilder(text: CharSequence = "") : Spanned {
    private val value = StringBuilder(text.toString())
    private val spans = mutableListOf<Span>()
    private data class Span(val value: Any, val start: Int, val end: Int)

    init { copySpans(text, 0) }
    override val length get() = value.length
    override fun get(index: Int) = value[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = value.substring(startIndex, endIndex)
    override fun toString() = value.toString()
    fun append(text: CharSequence): SpannableStringBuilder {
        copySpans(text, length)
        value.append(text)
        return this
    }
    fun append(text: Char): SpannableStringBuilder { value.append(text); return this }
    fun delete(start: Int, end: Int) { value.delete(start, end) }
    fun replace(start: Int, end: Int, text: CharSequence) { value.replace(start, end, text.toString()) }
    fun setSpan(span: Any, start: Int, end: Int, flags: Int) { spans += Span(span, start, end) }
    fun removeSpan(span: Any) { spans.removeIf { it.value === span } }
    override fun getSpanStart(span: Any) = spans.firstOrNull { it.value === span }?.start ?: -1
    override fun getSpanEnd(span: Any) = spans.firstOrNull { it.value === span }?.end ?: -1
    override fun <T> getSpans(start: Int, end: Int, type: Class<T>): Array<T> {
        val matching = spans.filter { it.start < end && it.end > start && type.isInstance(it.value) }
        @Suppress("UNCHECKED_CAST")
        val result = java.lang.reflect.Array.newInstance(type, matching.size) as Array<T>
        matching.forEachIndexed { index, span -> result[index] = type.cast(span.value) }
        return result
    }
    private fun copySpans(text: CharSequence, offset: Int) {
        if (text is Spanned) text.getSpans(0, text.length, Any::class.java).forEach {
            spans += Span(it, text.getSpanStart(it) + offset, text.getSpanEnd(it) + offset)
        }
    }
}
