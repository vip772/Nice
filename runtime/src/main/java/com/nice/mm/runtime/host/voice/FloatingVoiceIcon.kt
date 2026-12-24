package com.nice.mm.runtime.host.voice

import android.graphics.Canvas
import android.graphics.Paint

/** Same 52-unit face in the style card and the standalone icon. Caller reuses a fill paint. */
fun Canvas.drawVoiceIconFace(paint: Paint, accent: Int) {
    // A dropped contact shadow and a cool, recessed outer lip. All edges stay inside the view.
    paint.color = 0x30111427
    drawCircle(26.3f, 27.1f, 24.6f, paint)
    paint.color = 0xff69677d.toInt()
    drawCircle(26f, 26f, 24f, paint)
    // Offset the pearl highlight towards the light; the lower-right edge stays in shade.
    paint.color = 0xfffaf9ff.toInt()
    drawCircle(25.55f, 25.4f, 23.25f, paint)
    paint.color = 0xffc7c6d7.toInt()
    drawCircle(26f, 26f, 22.35f, paint)
    paint.color = accent
    drawCircle(26f, 26f, 21.45f, paint)
}
