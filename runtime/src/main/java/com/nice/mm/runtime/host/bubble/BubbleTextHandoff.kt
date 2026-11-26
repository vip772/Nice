package com.nice.mm.runtime.host.bubble
import android.view.View
import com.nice.mm.runtime.host.textcolor.MessageTextColorRuntime
import java.lang.ref.WeakReference
/** Exact two-consumer handoff: no strong runtime/page registry, no timer, no broad owner whitelist. */
internal object BubbleTextHandoff {
    private const val TAG = 0x7e4e1801
    private var bubble = WeakReference<MessageBubbleRuntime>(null)
    private var message = WeakReference<Any>(null)
    @Synchronized fun attach(owner: MessageBubbleRuntime) {
        check(bubble.get() == null || bubble.get() === owner) { "Bubble generation still owned" }
        bubble = WeakReference(owner)
    }
    @Synchronized fun detach(owner: MessageBubbleRuntime) { if (bubble.get() === owner) bubble.clear() }
    @Synchronized fun messageEnabled() = message.get() != null
    fun messageStart(owner: Any) {
        val current = synchronized(this) {
            check(message.get() == null || message.get() === owner) { "Message color generation still owned" }
            message = WeakReference(owner)
            bubble.get()
        }
        current?.refreshContrasts()
    }
    fun messageStop(owner: Any) {
        val current = synchronized(this) {
            if (message.get() !== owner) return
            message.clear()
            bubble.get()
        }
        current?.refreshContrasts()
    }
    fun explicit(owner: View, text: View) = owner.getTag(MessageTextColorRuntime.TAG_APPLIED) == true ||
        text.getTag(MessageTextColorRuntime.TAG_APPLIED) == true
    fun bind(view: View, owner: MessageBubbleRuntime) {
        val previous = (view.getTag(TAG) as? WeakReference<*>)?.get()
        check(previous == null || previous === owner) { "Bubble foreground already owned" }
        view.setTag(TAG, WeakReference(owner))
    }
    fun unbind(view: View, owner: MessageBubbleRuntime) {
        if ((view.getTag(TAG) as? WeakReference<*>)?.get() === owner) view.setTag(TAG, null)
    }
    fun yield(view: View) { ((view.getTag(TAG) as? WeakReference<*>)?.get() as? MessageBubbleRuntime)?.yieldText(view) }
}
