package com.nice.mm.runtime.host.realtail

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import com.nice.mm.core.membertitle.MemberTitleModel.ColorSpec

/** Exercise the real ReplacementSpan across the SDK branch and injected Android draw failures. */
internal fun runTailSpanChecks() {
    for (sdk in listOf(27, 28, 36)) for (weight in listOf(100, 400, 500, 600, 900)) {
        Build.VERSION.SDK_INT = sdk
        val nativeFace = Typeface(500, true)
        val nativeShader = Shader()
        var measured: Typeface? = null
        var measuredBold: Boolean? = null
        var failMeasure = false
        val paint = object : Paint() {
            override fun measureText(text: CharSequence, start: Int, end: Int): Float {
                measured = typeface
                measuredBold = isFakeBoldText
                if (failMeasure) throw IllegalStateException("measureText")
                return super.measureText(text, start, end)
            }
        }.apply { color = 77; shader = nativeShader; typeface = nativeFace; isFakeBoldText = true }
        fun restored() {
            check(paint.color == 77 && paint.shader === nativeShader && paint.typeface === nativeFace && paint.isFakeBoldText) {
                "Tail span leaked host Paint state (SDK $sdk, weight $weight)"
            }
        }
        fun weighted(face: Typeface?, bold: Boolean) {
            check(face?.source === nativeFace)
            if (sdk >= 28) check(face?.weight == weight && face.isItalic && !bold)
            else check(face?.weight == (if (weight >= 600) 700 else 400) && bold == (weight >= 600))
        }
        val gradientSpec = ColorSpec(0x80112233.toInt(), 0x00445566)
        val gradient = RealNameTailSpan(gradientSpec, weight)
        check(gradient.getSize(paint, "xABz", 1, 3, Paint.FontMetricsInt()) == 16)
        weighted(measured, checkNotNull(measuredBold))
        restored()
        failMeasure = true
        injectedSpan("measureText") { gradient.getSize(paint, "AB", 0, 2, null) }
        restored()
        injectedSpan("measureText") { gradient.draw(Canvas(), "AB", 0, 2, 2f, 0, 14, 21, paint) }
        restored()
        failMeasure = false
        val canvas = Canvas()
        gradient.draw(canvas, "AB", 0, 2, 2f, 0, 14, 21, paint)
        val first = canvas.texts.single()
        val firstShader = first.shader as LinearGradient
        check(firstShader.x == 2f && firstShader.endX == 18f && firstShader.startColor == gradientSpec.startColor() && firstShader.endColor == gradientSpec.endColor())
        weighted(first.typeface, first.bold)
        restored()
        gradient.draw(canvas, "AB", 0, 2, 2f, 0, 14, 21, paint)
        check(canvas.texts.last().shader === firstShader) { "Stable span recreates its gradient" }
        gradient.draw(canvas, "AB", 0, 2, 3f, 0, 14, 21, paint)
        check(canvas.texts.last().shader !== firstShader) { "Moved span reuses stale gradient coordinates" }
        gradient.draw(canvas, "ABC", 0, 3, 2f, 0, 14, 21, paint)
        check((canvas.texts.last().shader as LinearGradient).endX == 26f) { "Changed measured width reuses stale gradient" }
        canvas.failText = true
        injectedSpan("drawText") { gradient.draw(canvas, "AB", 0, 2, 2f, 0, 14, 21, paint) }
        restored()
        val nativeColor = Canvas()
        RealNameTailSpan(null, weight).draw(nativeColor, "AB", 0, 2, 2f, 0, 14, 21, paint)
        check(nativeColor.texts.single().color == 77 && nativeColor.texts.single().shader === nativeShader) { "Unset suffix color stopped following native Paint" }
        restored()
        val solid = Canvas()
        RealNameTailSpan(ColorSpec(0x40112233, 0x40112233), weight).draw(solid, "AB", 0, 2, 2f, 0, 14, 21, paint)
        check(solid.texts.single().color == 0x40112233 && solid.texts.single().shader == null) { "Solid ARGB color kept a native shader or lost alpha" }
        restored()
    }
    Build.VERSION.SDK_INT = 36
    println("PASS real RealNameTailSpan: API 27/28/36, five weights, italic/native color, ARGB/gradient reuse and Paint restoration after measure/draw failures")
}

private fun injectedSpan(expected: String, operation: () -> Unit) {
    try { operation(); error("Expected Android failure: $expected") }
    catch (failure: IllegalStateException) { check(failure.message == expected) { "Unexpected failure: $failure" } }
}
