package com.nice.mm.host.homebar

import android.content.Context
import android.graphics.Canvas
import android.view.View

/** Executes production dispatchDraw; Android Canvas/View bodies are doubles, not ART or pixels. */
fun main() {
    repeat(20) {
        var active = true
        var draws = 0
        var reports = 0
        val fault = IllegalStateException("draw boundary fixture")
        val guard = HomeBarDrawGuard({ active }) { check(it === fault); reports++ }
        val host = HomeBarHostView(Context(), guard)
        val canvas = Canvas()
        var failing = false
        host.attachView(object : View() {
            override fun draw(canvas: Canvas) {
                draws++
                canvas.save()
                // Native snapshot recursion must not reenter this overlay's children.
                host.draw(canvas)
                if (failing) { canvas.save(); throw fault }
            }
        })
        host.draw(canvas)
        check(draws == 1 && reports == 0 && canvas.saveCount == 1)
        active = false
        host.draw(canvas)
        check(draws == 1 && canvas.saveCount == 1)
        active = true
        failing = true
        host.draw(canvas)
        repeat(100) { host.draw(canvas) }
        check(draws == 2 && reports == 1 && canvas.saveCount == 1)
        // Drawing catches do not synchronously dispose/remove a live traversal.
        check(host.childCount == 1)
        var peerDraws = 0
        val peer = HomeBarHostView(Context(), HomeBarDrawGuard({ true }) { error("Peer failed") })
        peer.attachView(object : View() { override fun draw(canvas: Canvas) { peerDraws++ } })
        peer.draw(canvas)
        check(peerDraws == 1 && canvas.saveCount == 1)
    }
    val canvas = Canvas()
    val fatal = LinkageError("Error propagation fixture")
    val fatalHost = HomeBarHostView(Context(), HomeBarDrawGuard({ true }) { error("Error swallowed") })
    fatalHost.attachView(object : View() {
        override fun draw(canvas: Canvas) { canvas.save(); throw fatal }
    })
    try { fatalHost.draw(canvas); error("Expected original Error") }
    catch (observed: LinkageError) { check(observed === fatal && canvas.saveCount == 1) }
    val fault = IllegalStateException("source")
    val reportFault = IllegalArgumentException("report")
    val reportingHost = HomeBarHostView(Context(), HomeBarDrawGuard({ true }) { throw reportFault })
    reportingHost.attachView(object : View() {
        override fun draw(canvas: Canvas) { canvas.save(); throw fault }
    })
    reportingHost.draw(canvas)
    check(canvas.saveCount == 1 && fault.suppressed.single() === reportFault)
    println("PASS production native dispatchDraw: 20 sessions, Canvas restoration, recursive/inactive suppression, one-shot failure, live peer isolation, deferred removal, report failure and Error propagation; Android bodies are doubles")
}
