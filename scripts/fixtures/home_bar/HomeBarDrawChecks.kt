package com.nice.mm.host.homebar

/** Gate/state regression only. Does not emulate or establish the cause of the device failure. */
fun main() {
    repeat(20) {
        var active = true
        var draws = 0
        var reports = 0
        val fault = IllegalStateException("LayoutNode should be attached to an owner")
        val guard = HomeBarDrawGuard({ active }) { check(it === fault); reports++ }
        guard.draw { draws++ }
        guard.draw { draws++; guard.draw { error("Recursive overlay draw") } }
        check(draws == 2 && reports == 0)
        active = false
        guard.draw { error("Retired renderer drew") }
        active = true
        guard.draw { throw fault }
        repeat(100) { guard.draw { error("Failed renderer retried per frame") } }
        check(draws == 2 && reports == 1)
        var otherDraws = 0
        HomeBarDrawGuard({ true }) { error("Peer affected") }.draw { otherDraws++ }
        check(otherDraws == 1)
    }
    val reportingFailure = IllegalArgumentException("report failed")
    val original = IllegalStateException("draw failed")
    HomeBarDrawGuard({ true }) { throw reportingFailure }.draw { throw original }
    check(original.suppressed.single() === reportingFailure)
    HomeBarDrawGuard({ true }) { throw original }.draw { throw original }
    var fatalPropagated = false
    val fatal = LinkageError("VM/linkage errors are not UI failures")
    try { HomeBarDrawGuard({ true }) { error("Wrongly caught Error") }.draw { throw fatal } }
    catch (observed: LinkageError) { check(observed === fatal); fatalPropagated = true }
    check(fatalPropagated)

    val source = ViewBackdropCaptureIdentity(Any())
    val window = ViewBackdropCaptureIdentity(Any())
    val key = ViewBackdropCaptureKey(source, window, 1, 100, 200, 0, 0, 1f, 1f, 0)
    val state = ViewBackdropCaptureState()
    check(state.decide(key) == ViewBackdropCaptureDecision.CAPTURE)
    check(state.decide(key) == ViewBackdropCaptureDecision.SKIP)
    state.captureSucceeded(key)
    repeat(100) { check(state.decide(key) == ViewBackdropCaptureDecision.REUSE) }
    check(state.canDrawFor(key))
    val moved = key.copy(scrollX = 100, generation = 2)
    check(state.decide(moved) == ViewBackdropCaptureDecision.CAPTURE)
    state.captureSucceeded(moved)
    val otherWindow = moved.copy(window = ViewBackdropCaptureIdentity(Any()))
    check(!state.canDrawFor(otherWindow))
    check(state.decide(otherWindow) == ViewBackdropCaptureDecision.CAPTURE)
    state.invalidate()
    check(!state.canDrawFor(moved))
    println("PASS production draw gate: 20 sessions, reentry, retirement, one-shot failure, peer isolation, report failure, Error propagation; capture key/window reuse")
}
