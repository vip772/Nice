package com.nice.mm.runtime.host.menugrid

/** Runs the production geometry object. No Android types or copied implementation. */
private var checks = 0
private fun verify(value: Boolean, label: String) {
    checks++
    if (!value) throw AssertionError(label)
}
private fun reject(label: String, action: () -> Unit) {
    try { action() } catch (_: IllegalArgumentException) { checks++; return }
    throw AssertionError(label)
}

fun main() {
    val namedWidths = listOf(
        intArrayOf(360, 24, 8, 5, 80, 67, 343),
        intArrayOf(360, 24, 8, 6, 80, 56, 344),
        intArrayOf(360, 24, 8, 7, 80, 48, 344),
        intArrayOf(360, 24, 8, 8, 80, 42, 344),
        intArrayOf(100, 24, 8, 8, 80, 9, 80),
        intArrayOf(360, 24, 8, 8, 0, 1, 16),
        intArrayOf(32, 24, 8, 8, 80, 1, 16),
        intArrayOf(800, 24, 8, 5, 80, 80, 408),
    )
    namedWidths.forEach { v ->
        val actual = MessageMenuGridGeometry.width(v[0], v[1], v[2], v[3], v[4])
        verify(actual.item == v[5] && actual.row == v[6], "Known source width case ${v.toList()}")
    }
    // Each new menu supplies the then-current window; no stale global size may enter the function.
    val wide = MessageMenuGridGeometry.width(600, 24, 8, 5, 96)
    val narrow = MessageMenuGridGeometry.width(240, 24, 8, 5, 96)
    verify(wide.item == 96 && narrow.item == 43, "Window changes are applied to the next menu")
    for (columns in 5..8) for (available in listOf(50, 96, 180, 320, 600))
        for (padding in listOf(0, 24)) for (native in listOf(0, 1, 20, 72, 128)) {
            val rowPadding = if (padding == 0) 0 else 8
            val actual = MessageMenuGridGeometry.width(available, padding, rowPadding, columns, native)
            verify(actual.item >= 1 && actual.item <= native.coerceAtLeast(1), "Native width cap")
            verify(actual.row == actual.item * columns + rowPadding, "Exactly the requested number of cells")
            verify(actual.row <= available, "Menu row stays inside the available window")
            if (actual.item < native.coerceAtLeast(1))
                verify((actual.item + 1) * columns > available - padding, "Largest whole-pixel cell that fits")
        }
    reject("Four columns are not a source option") { MessageMenuGridGeometry.width(360, 24, 8, 4, 80) }
    reject("Nine columns are not a source option") { MessageMenuGridGeometry.width(360, 24, 8, 9, 80) }
    reject("Row padding cannot exceed all padding") { MessageMenuGridGeometry.width(360, 4, 8, 5, 80) }
    reject("Negative row padding") { MessageMenuGridGeometry.width(360, 0, -1, 5, 80) }
    reject("One pixel short of the last native column") { MessageMenuGridGeometry.width(31, 24, 8, 8, 80) }

    verify(MessageMenuGridGeometry.viewport(500, 80, 3, 12, 4, 1000) == 256, "Three-row viewport with chrome")
    verify(MessageMenuGridGeometry.viewport(200, 80, 3, 12, 4, 1000) == 200, "Short content is not expanded")
    verify(MessageMenuGridGeometry.viewport(500, 80, 3, 12, 4, 100) == 100, "Window height limits the viewport")
    for (rows in 3..5) for (content in listOf(1, 80, 400, 1000)) for (row in listOf(1, 80, 128))
        for (padding in listOf(0, 18)) for (separators in listOf(0, 8)) for (available in listOf(1, 100, 600)) {
            val actual = MessageMenuGridGeometry.viewport(content, row, rows, padding, separators, available)
            verify(actual > 0 && actual <= content && actual <= available, "Viewport content and window caps")
            verify(actual <= row * rows + padding + separators, "Visible row cap including original separators")
            verify(actual == content || actual == available || actual == row * rows + padding + separators,
                "A native source bound determines the visible viewport")
        }
    reject("Zero content") { MessageMenuGridGeometry.viewport(0, 80, 3, 0, 0, 600) }
    reject("Unmeasured row") { MessageMenuGridGeometry.viewport(400, 0, 3, 0, 0, 600) }
    reject("Two rows are not a source option") { MessageMenuGridGeometry.viewport(400, 80, 2, 0, 0, 600) }
    reject("Six rows are not a source option") { MessageMenuGridGeometry.viewport(400, 80, 6, 0, 0, 600) }
    reject("Zero window") { MessageMenuGridGeometry.viewport(400, 80, 3, 0, 0, 0) }
    println("PASS production MessageMenuGridGeometry: $checks assertions; 5..8 columns, 3..5 rows, window bounds, native caps and source rejections; no Android pixels")
}
