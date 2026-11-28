package com.nice.mm.runtime.features.floating.memberstatistics

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.nice.mm.runtime.core.FeatureContext
import com.nice.mm.runtime.host.WeChatApis
import com.nice.mm.runtime.host.floating.FloatingHeaderInstaller
import java.lang.ref.WeakReference

/**
 * Ported statistics runtime with Nice lifecycle management.
 */
internal class MemberStatisticsRuntime(
    private val context: FeatureContext,
    private val changed: () -> Unit
) : AutoCloseable {

    private val main = Handler(Looper.getMainLooper())
    private var header = WeakReference<ViewGroup>(null)
    private var room = ""
    private var closed = false
    private var text: String? = null
    
    private val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) { if (header.get() === view) reset() }
    }

    fun bind(view: ViewGroup, enabled: Boolean): String? {
        if (closed || !enabled) return null
        
        val current = WeChatApis.chatPage()?.currentTalker().orEmpty()
        if (!current.endsWith("@chatroom") && !current.endsWith("@im.chatroom")) {
            reset()
            return null
        }

        if (room == current && header.get() === view) return text
        
        reset()
        room = current
        header = WeakReference(view)
        view.addOnAttachStateChangeListener(detach)
        text = "统计中..."
        
        // Use FeatureContext to manage the task, replacing raw ThreadPoolExecutor
        context.runAsyncTask {
            val result = try { WeChatApis.contacts()?.getGroupMemberStatistics(current) }
            catch (e: Throwable) { null }
            
            main.post {
                if (!closed && room == current) {
                    text = result?.let { "男 ${it.male} · 女 ${it.female} · 未知 ${it.unknown} · 好友 ${it.friends}" }
                        ?: "统计不可用"
                    changed()
                }
            }
        }
        return text
    }

    private fun reset() {
        header.get()?.removeOnAttachStateChangeListener(detach)
        header.clear()
        room = ""
        text = null
    }

    override fun close() {
        if (!closed) {
            closed = true
            reset()
            main.removeCallbacksAndMessages(null)
        }
    }
}
