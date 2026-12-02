package com.nice.mm.ui

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** A controlled native-codec boundary, including one operation that ignores interruption. */
object CodecControl {
    @Volatile var width = 320
    @Volatile var height = 320
    @Volatile var fail = false
    @Volatile var gate: Gate? = null
    val decodes = AtomicInteger()
    class Gate(val ignoreInterrupt: Boolean) {
        val entered = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val release = CountDownLatch(1)
    }
    fun reset() { width = 320; height = 320; fail = false; gate = null }
    fun decode() {
        decodes.incrementAndGet()
        val current = gate
        if (current != null) {
            current.entered.countDown()
            while (true) {
                try {
                    check(current.release.await(10, TimeUnit.SECONDS)) { "codec release barrier timed out" }
                    break
                } catch (failure: InterruptedException) {
                    current.interrupted.countDown()
                    if (!current.ignoreInterrupt) throw failure
                }
            }
        }
        check(!fail) { "injected codec failure" }
    }
}
