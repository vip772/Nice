package com.nice.mm.host.homebar

/** The production policy, not a pixel or Compose mount test. */
fun main() {
    var cases = 0
    for (dark in listOf(false, true)) for (native in listOf(false, true)) {
        val background = if (dark) 0xFF191919.toInt() else 0xFFF7F7F7.toInt()
        val nativeInactive = if (dark) 0xFF999999.toInt() else 0xFF181818.toInt()
        for (surfaceSetting in listOf(false, true)) for (accents in listOf(false, true)) {
            for (text in listOf(false, true)) {
                val surfaces = surfaceSetting && text // MonetUiTheme.Colors' effective gate.
                val palette = homeBarColors(native, surfaces, accents, text, background,
                    0xFF07C160.toInt(), nativeInactive, 0xFF006A60.toInt(),
                    0xFFE0F5EF.toInt(), 0xFF40514C.toInt())
                check(palette.container == if (surfaces) 0xFFE0F5EF.toInt() else background)
                check(palette.active == if (native && !accents) 0xFF07C160.toInt() else 0xFF006A60.toInt())
                check(palette.inactive == if (text) 0xFF40514C.toInt() else nativeInactive)
                check(palette.tintNativeActive == accents && palette.tintNativeInactive == text)
                cases++
            }
        }
    }
    println("PASS production homeBarColors: $cases dark/native/category combinations, disabled-category identity and native bitmap tint gates")
    println("Scope: shared color decision used by docked and floating paths; real Compose pixels remain device acceptance")
}