package com.nice.mm.runtime.host.frienddirect

import android.app.Activity
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.os.ResultReceiver
import com.nice.mm.runtime.config.FriendDirectMediaProtocol as P
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference

/** One cancellable system-picker request. A late descriptor always has a closing owner. */
internal class FriendDirectMediaPicker(private val handler: Handler) : AutoCloseable {
    private class Request(val sequence: Long, val kind: Int,
        val received: (ParcelFileDescriptor?, String, Boolean) -> Unit) {
        var remote: ResultReceiver? = null
    }
    private class Reply(owner: FriendDirectMediaPicker, private val sequence: Long, handler: Handler) : ResultReceiver(handler) {
        private val owner = WeakReference(owner)
        override fun onReceiveResult(code: Int, data: Bundle?) {
            val current = owner.get()
            if (current == null) descriptor(data)?.close() else current.receive(sequence, code, data)
        }
    }
    private var sequence = 0L
    private var current: Request? = null

    fun open(host: Activity, kind: Int, received: (ParcelFileDescriptor?, String, Boolean) -> Unit) {
        check(current == null) { "Friend media picker already open" }
        require(kind == P.IMAGE || kind == P.VIDEO)
        val request = Request(++sequence, kind, received)
        current = request
        try {
            val intent = Intent().setClassName("com.nice.mm", "com.nice.mm.FriendDirectMediaActivity")
                .putExtras(Bundle().apply { putBinder("com.nice.mm.HOST_SESSION", Binder()) })
                .putExtra(P.EXTRA_KIND, kind)
                .putExtra(P.EXTRA_REPLY, ReceiverTransport.remote(Reply(this, request.sequence, handler)))
            host.startActivity(MonetUiTheme.attach(intent))
        } catch (failure: Throwable) {
            if (current === request) current = null
            throw failure
        }
    }

    private fun receive(expected: Long, code: Int, data: Bundle?) {
        val request = current
        val file = descriptor(data)
        if (code == P.READY) {
            file?.close()
            val remote = data?.getParcelable("remote") as? ResultReceiver
            if (request == null || request.sequence != expected) remote?.send(P.DISMISS, null)
            else request.remote = remote
            return
        }
        if (request == null || request.sequence != expected) { file?.close(); return }
        if (code != P.SELECTED && code != P.CANCELLED && code != P.FAILED) { file?.close(); return }
        current = null
        request.remote = null
        if (code == P.SELECTED && data?.getInt("kind") == request.kind && file != null) {
            // Ownership transfers exactly once to received, which either schedules copying or closes it.
            request.received(file, data.getString("mime").orEmpty().take(128), false)
        } else {
            file?.close()
            request.received(null, "", code != P.CANCELLED)
        }
    }

    override fun close() {
        val previous = current ?: return
        current = null
        previous.remote?.send(P.DISMISS, null)
        previous.remote = null
    }

    companion object {
        private fun descriptor(data: Bundle?) = data?.getParcelable("fd") as? ParcelFileDescriptor
    }
}
