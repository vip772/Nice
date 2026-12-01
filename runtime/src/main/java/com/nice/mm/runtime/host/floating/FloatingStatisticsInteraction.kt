package com.nice.mm.runtime.host.floating

import android.os.Looper
import android.view.View
import android.widget.TextView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Only module-created statistics labels are published. Native listeners are never replaced. */
internal object FloatingStatisticsInteraction {
    class Source(label: TextView, layout: View, host: View, val room: String, val serial: Long) {
        val label = WeakReference(label)
        val layout = WeakReference(layout)
        val host = WeakReference(host)
        fun visible() = label.get()?.let { it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 } == true &&
            host.get()?.let { it.isAttachedToWindow && it.isShown } == true &&
            layout.get()?.let { it.isAttachedToWindow && it.isShown } == true
    }
    interface Observer { fun changed() }
    private val sources = WeakHashMap<TextView, Source>()
    private var observer = WeakReference<Observer>(null)
    private var serial = 0L

    fun publish(label: TextView, layout: View, host: View, room: String) {
        main()
        val previous = sources[label]
        if (previous == null || previous.layout.get() !== layout || previous.host.get() !== host || previous.room != room) {
            check(sources.size < com.nice.mm.core.feature.FloatingGroupStatisticsSettings.MAX_SURFACES || previous != null)
            sources[label] = Source(label, layout, host, room, ++serial)
        }
        observer.get()?.changed()
    }
    fun withdraw(label: TextView) {
        main()
        if (sources.remove(label) != null) observer.get()?.changed()
    }
    fun current(root: View?): Source? {
        main()
        if (root == null) return null
        return sources.values.filter { it.visible() && it.layout.get()?.rootView === root }.maxByOrNull { it.serial }
    }
    fun register(value: Observer): AutoCloseable {
        main()
        check(observer.get() == null) { "Statistics interaction owner already active" }
        observer = WeakReference(value)
        value.changed()
        return AutoCloseable {
            main()
            if (observer.get() === value) observer.clear()
        }
    }
    private fun main() = check(Looper.myLooper() == Looper.getMainLooper()) { "Statistics interaction requires main thread" }
}
