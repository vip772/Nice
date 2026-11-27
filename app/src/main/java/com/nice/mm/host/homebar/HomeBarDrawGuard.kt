package com.nice.mm.host.homebar

/** One renderer/observer owns this gate. No scheduled work or global exception handler. */
internal class HomeBarDrawGuard(
    private val active: () -> Boolean,
    private val report: (RuntimeException) -> Unit,
) {
    private var failed = false
    private var drawing = false

    inline fun draw(block: () -> Unit) {
        // Native source snapshots must never recursively draw the same overlay.
        if (failed || drawing) return
        drawing = true
        try {
            if (active()) block()
        } catch (failure: RuntimeException) {
            failed = true
            try { report(failure) } catch (reportFailure: RuntimeException) {
                if (reportFailure !== failure) failure.addSuppressed(reportFailure)
            }
        } finally {
            drawing = false
        }
    }
}
