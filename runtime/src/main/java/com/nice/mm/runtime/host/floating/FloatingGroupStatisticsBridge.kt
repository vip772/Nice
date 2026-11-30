package com.nice.mm.runtime.host.floating

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.lang.ref.WeakReference

/** Geometry handoff only. Feature generations retain their own resources and cleanup debt. */
internal object FloatingGroupStatisticsBridge {
    interface StatsPeer {
        fun apply(layout: View, header: ViewGroup, title: TextView?, floating: Boolean, visibleBottomPx: Int? = null)
        fun withdraw(layout: View)
        fun wake(layout: View? = null)
        fun requestedHeight(header: View): Int
    }

    interface HeaderPeer {
        fun request(layout: View)
        fun active(): Boolean
        /** Bottom of the visible title surface in header-local coordinates; null uses native geometry. */
        fun visibleBottomPx(layout: View, header: View): Int?
    }

    interface HeaderLease : AutoCloseable {
        fun retiring()
    }

    private class StatsRegistration(val token: Any, peer: StatsPeer) {
        val peer = WeakReference(peer)
    }
    private class HeaderRegistration(val token: Any, peer: HeaderPeer) {
        val peer = WeakReference(peer)
        var retiring = false
    }

    private val lock = Any()
    private var statistics: StatsRegistration? = null
    private var header: HeaderRegistration? = null

    fun registerStats(peer: StatsPeer): AutoCloseable {
        val token = Any()
        synchronized(lock) {
            check(statistics?.peer?.get() == null) { "Statistics geometry owner already registered" }
            statistics = StatsRegistration(token, peer)
        }
        return object : AutoCloseable {
            override fun close() {
                synchronized(lock) {
                    if (statistics?.token === token) statistics = null
                }
            }
        }
    }

    fun registerHeader(peer: HeaderPeer): HeaderLease {
        val token = Any()
        synchronized(lock) {
            check(header?.peer?.get() == null) { "Header geometry owner already registered" }
            header = HeaderRegistration(token, peer)
        }
        return object : HeaderLease {
            private var closed = false
            override fun retiring() {
                synchronized(lock) {
                    header?.takeIf { it.token === token }?.retiring = true
                }
            }
            @Synchronized override fun close() {
                if (closed) return
                synchronized(lock) {
                    if (header?.token === token) header = null
                }
                // A failed wake remains retryable by the closing Header owner.
                stats()?.wake()
                closed = true
            }
        }
    }

    /** Retiring headers still own geometry until every asynchronous restore has finished. */
    fun request(layout: View): Boolean {
        val registration = synchronized(lock) { header } ?: return false
        val peer = registration.peer.get() ?: return false
        val retiring = synchronized(lock) {
            if (header !== registration) return request(layout)
            registration.retiring
        }
        if (retiring) return true
        if (!peer.active()) return false
        peer.request(layout)
        return true
    }

    /** Never swallow withdrawal failures: the caller must retain its pending change/cleanup. */
    fun beforeHeaderChange(layout: View) {
        stats()?.withdraw(layout)
    }

    fun apply(layout: View, header: ViewGroup, title: TextView?) {
        val registration = synchronized(lock) { this.header }
        val visibleBottomPx = registration?.let { current ->
            val peer = current.peer.get()
            val eligible = synchronized(lock) { this.header === current && !current.retiring }
            if (eligible && peer?.active() == true) peer.visibleBottomPx(layout, header) else null
        }
        stats()?.apply(layout, header, title, true, visibleBottomPx)
    }

    fun effectiveHeight(header: View): Int = maxOf(header.height, stats()?.requestedHeight(header) ?: 0)

    fun wake(layout: View? = null) {
        stats()?.wake(layout)
    }

    private fun stats(): StatsPeer? = synchronized(lock) { statistics?.peer?.get() }
}
