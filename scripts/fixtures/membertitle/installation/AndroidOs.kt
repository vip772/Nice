package android.os

import java.util.concurrent.ConcurrentLinkedQueue

class Looper private constructor() {
    companion object {
        private val mainThread = Thread.currentThread()
        private val main = Looper()
        private val control = ThreadLocal<Boolean>()
        @JvmStatic fun getMainLooper() = main
        @JvmStatic fun myLooper(): Looper? = if (Thread.currentThread() === mainThread && control.get() != true) main else null
        fun <T> worker(action: () -> T): T {
            control.set(true)
            try { return action() } finally { control.remove() }
        }
    }
}

class Handler(looper: Looper) {
    fun post(action: Runnable) = postDelayed(action, 0)
    fun postDelayed(action: Runnable, millis: Long): Boolean = queue.add(action)
    fun removeCallbacks(action: Runnable) { queue.remove(action) }
    companion object {
        private val queue = ConcurrentLinkedQueue<Runnable>()
        fun capture(): List<Runnable> = queue.toList()
        fun drain() {
            check(Looper.myLooper() === Looper.getMainLooper())
            repeat(1000) { (queue.poll() ?: return).run() }
            error("unbounded main callbacks")
        }
    }
}

object SystemClock { @JvmStatic fun elapsedRealtime() = System.nanoTime() / 1_000_000L }
