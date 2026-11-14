package com.nice.mm.runtime.host.forward

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.config.ContactDirectoryProtocol
import com.nice.mm.runtime.config.ReceiverTransport
import java.lang.ref.WeakReference

/** One ephemeral Nice-themed operation page. Contact payload is pulled in small Binder pages. */
internal class ForwardUi(private val context: FeatureContext, private val application: Application) : AutoCloseable {
    private val session = Binder()
    private var current: Page? = null
    private var closed = false
    internal class Page(val title: String, val summary: String, val kind: Int,
        val labels: List<Pair<String,String>>, val groups: List<Boolean>, val confirm: String,
        val select: (List<Int>) -> Unit, val dismiss: () -> Unit) {
        var remote: ResultReceiver? = null
        var released = false
    }
    inner class DialogHandle internal constructor(private val page: Page) : AutoCloseable {
        override fun close() { release(page, false) }
    }
    fun showChoices(activity: Activity, title: String, summary: String, choices: List<Pair<String,String>>,
        onSelected: (Int) -> Unit, onDismiss: () -> Unit): DialogHandle =
        open(activity,Page(title,summary,0,choices,emptyList(),"",{ onSelected(it.single()) },onDismiss))
    fun showMultiChoices(activity: Activity, title: String, summary: String, choices: List<Pair<String,String>>,
        onConfirm: (List<Int>) -> Unit, onDismiss: () -> Unit): DialogHandle =
        open(activity,Page(title,summary,1,choices,emptyList(),"确定",onConfirm,onDismiss))
    fun showContacts(activity: Activity, contacts: List<ForwardContact>, onConfirm: (List<ForwardContact>) -> Unit,
        onDismiss: () -> Unit, title: String, confirmText: String, showGroupFilter: Boolean): DialogHandle =
        open(activity,Page(title,"",if(showGroupFilter) 2 else 1,contacts.map { it.name to it.id },
            contacts.map { it.group },confirmText,{ indices -> onConfirm(indices.map(contacts::get)) },onDismiss))
    fun showLoading(activity: Activity, onDismiss: () -> Unit, title: String, message: String): DialogHandle =
        open(activity,Page(title,message,3,emptyList(),emptyList(),"",{},onDismiss))
    private fun open(activity: Activity, page: Page): DialogHandle {
        check(!closed && context.isActive() && page.labels.size <= ContactDirectoryProtocol.MAX_CONTACTS)
        current?.let { release(it,true) }
        current=page
        val weak=WeakReference(this)
        val receiver=object: ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                val ui=weak.get() ?: return
                if(ui.closed || !ui.context.isActive() || ui.current !== page || page.released) return
                when(code) {
                    0 -> ui.release(page,true)
                    1 -> {
                        val reply=data?.getParcelable<ResultReceiver>("reply") ?: return
                        data.getParcelable<ResultReceiver>("dismiss")?.let { page.remote=it }
                        val offset=data.getInt("offset").coerceAtLeast(0)
                        if(offset>page.labels.size || offset%64!=0) return
                        val end=(offset+64).coerceAtMost(page.labels.size)
                        reply.send(1,Bundle().apply {
                            putString("title",page.title);putString("summary",page.summary);putInt("kind",page.kind)
                            putString("confirm",page.confirm);putInt("offset",offset);putInt("total",page.labels.size)
                            putStringArrayList("titles",ArrayList(page.labels.subList(offset,end).map{it.first.take(256)}))
                            putStringArrayList("subtitles",ArrayList(page.labels.subList(offset,end).map{it.second.take(512)}))
                            putBooleanArray("groups",BooleanArray(end-offset){page.groups.getOrNull(offset+it)==true})
                        })
                    }
                    2 -> {
                        val chosen=data?.getIntegerArrayList("selected").orEmpty().distinct()
                        if(page.kind==3 || chosen.isEmpty() || chosen.size>256 || chosen.any{it !in page.labels.indices} || page.kind==0 && chosen.size!=1) return
                        ui.release(page,false)
                        page.select(chosen)
                    }
                }
            }
        }
        try {
            activity.startActivity(Intent().setClassName("com.nice.mm","com.nice.mm.ForwardActivity")
                .putExtras(Bundle().apply {putBinder("com.nice.mm.HOST_SESSION",session)})
                .putExtra("forward",ReceiverTransport.remote(receiver)))
        } catch(error: RuntimeException) { release(page,true);context.report(error);throw error }
        return DialogHandle(page)
    }
    private fun release(page: Page, notify: Boolean) {
        if(page.released) return
        page.released=true
        if(current===page) current=null
        try { page.remote?.send(0,null) } finally { page.remote=null; if(notify) page.dismiss() }
    }
    override fun close() { closed=true;current?.let{release(it,true)} }
}