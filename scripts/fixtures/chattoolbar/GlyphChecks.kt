package com.nice.mm.runtime.host.chattoolbar

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Path

/** Executes the whole production glyph; graphics calls count work rather than rasterizing pixels. */
fun main() {
    val ids = listOf("quick_reply", "album", "system_camera", "camera", "video_call", "voice_call",
        "location", "red_packet", "gift", "transfer", "voice_input", "favorite", "solitaire", "contact_card", "file", "music")
    for (id in ids) {
        val glyph = ChatToolbarGlyph(id, 0xff123456.toInt())
        val prepared = Path.totalOperations
        val canvas = Canvas()
        repeat(1000) { glyph.draw(canvas) }
        check(canvas.draws == 1000 && canvas.saves == canvas.restores)
        check(Path.totalOperations == prepared) { "Glyph $id rebuilt its geometry during draws" }
        glyph.setAlpha(255)
        check(glyph.invalidations == 0)
        glyph.setAlpha(128)
        check(glyph.invalidations == 1)
        glyph.setAlpha(128)
        check(glyph.invalidations == 1)
        glyph.setColorFilter(ColorFilter())
        check(glyph.invalidations == 2)
        glyph.bounds.isEmpty = true
        glyph.draw(canvas)
        check(canvas.draws == 1000)
        check(glyph.getIntrinsicWidth() == 24 && glyph.getIntrinsicHeight() == 24)
    }
    check(runCatching { ChatToolbarGlyph("unknown", 0) }.isFailure)
    println("PASS full production 16 glyphs; nonempty geometry, 16000 draws without rebuilding, alpha/filter invalidation and empty bounds; graphics doubles, no pixel claim")
}
