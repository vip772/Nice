package com.nice.mm

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.ResultReceiver
import android.view.View
import com.nice.mm.core.lifecycle.SharedTasks
import com.nice.mm.core.lifecycle.TaskOwner
import com.nice.mm.runtime.config.FriendDirectMediaProtocol as P
import com.nice.mm.runtime.config.ReceiverTransport
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** One-shot image/video chooser for FriendDirect; the selected media is never sent here. */
class FriendDirectMediaActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val session = HostSession(this) { hostGone() }
    private val descriptorLock = Any()
    private var pendingDescriptor: ParcelFileDescriptor? = null
    private var destroyed = false
    @Volatile private var finalResult = false
    @Volatile private var hostUnavailable = false
    private var reply: ResultReceiver? = null
    private var closeReceiver: ResultReceiver? = null
    private var owner: TaskOwner? = null
    private var kind = 0

    @Suppress("DEPRECATION")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        setContentView(View(this).apply { setBackgroundColor(Color.TRANSPARENT) })
        if (!session.attach(intent)) return

        kind = intent.getIntExtra(P.EXTRA_KIND, 0)
        reply = intent.getParcelableExtra(P.EXTRA_REPLY)
        if (kind !in P.IMAGE..P.VIDEO || reply == null) {
            finishResult(P.FAILED)
            return
        }
        try {
            owner = TASKS.open("friend-direct-media-${OWNER_IDS.incrementAndGet()}", 1) { failure ->
                main.post { if (!finalResult) finishResult(P.FAILED) }
            }
        } catch (_: Throwable) {
            finishResult(P.FAILED)
            return
        }

        val page = WeakReference(this)
        val localDismiss = object : ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                if (code == P.DISMISS) page.get()?.dismissFromHost()
            }
        }
        closeReceiver = ReceiverTransport.remote(localDismiss)
        try {
            reply?.send(P.READY, Bundle().apply { putParcelable("remote", closeReceiver) })
            launchPicker()
        } catch (_: Throwable) {
            finishResult(P.FAILED)
        }
    }

    private fun launchPicker() {
        val type = if (kind == P.IMAGE) "image/*" else "video/*"
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            setType(type)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(picker, REQUEST_PICK)
        } catch (_: Throwable) {
            finishResult(P.FAILED)
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK || finalResult || isFinishing || isDestroyed) return
        if (!session.check()) return
        if (resultCode != RESULT_OK) {
            finishResult(P.CANCELLED)
            return
        }
        val multiple = data?.clipData?.itemCount ?: 0
        val uri = data?.data ?: data?.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.uri
        if (multiple > 1 || uri == null) {
            finishResult(P.FAILED)
            return
        }
        readDescriptor(uri)
    }

    private fun readDescriptor(uri: Uri) {
        val taskOwner = owner
        if (taskOwner == null || finalResult || !session.check()) {
            finishResult(P.FAILED)
            return
        }
        val failure = AtomicReference<Throwable?>(null)
        val mime = AtomicReference<String>("")
        try {
            taskOwner.submit({
                var opened: ParcelFileDescriptor? = null
                try {
                    opened = contentResolver.openFileDescriptor(uri, "r")
                        ?: throw IOException("Media descriptor unavailable")
                    val value = contentResolver.getType(uri)?.trim().orEmpty()
                    val expected = if (kind == P.IMAGE) "image/" else "video/"
                    if (value.isBlank() || value.length > MAX_MIME || !value.startsWith(expected)) {
                        throw IOException("Media MIME type unavailable")
                    }
                    if (!publishDescriptor(opened)) {
                        runCatching { opened?.close() }
                        opened = null
                        return@submit
                    }
                    opened = null
                    mime.set(value)
                } catch (error: Throwable) {
                    failure.set(error)
                    runCatching { opened?.close() }
                }
            }) {
                main.post { deliverDescriptor(failure.get(), mime.get()) }
            }
        } catch (error: Throwable) {
            finishResult(P.FAILED)
        }
    }

    private fun publishDescriptor(descriptor: ParcelFileDescriptor): Boolean = synchronized(descriptorLock) {
        if (destroyed || finalResult || hostUnavailable) false
        else {
            pendingDescriptor?.let { runCatching { it.close() } }
            pendingDescriptor = descriptor
            true
        }
    }

    private fun takeDescriptor(): ParcelFileDescriptor? = synchronized(descriptorLock) {
        val value = pendingDescriptor
        pendingDescriptor = null
        value
    }

    private fun closePendingDescriptor() {
        val value = synchronized(descriptorLock) {
            destroyed = true
            val current = pendingDescriptor
            pendingDescriptor = null
            current
        }
        runCatching { value?.close() }
    }

    private fun deliverDescriptor(error: Throwable?, mime: String) {
        val descriptor = takeDescriptor()
        if (finalResult || hostUnavailable || isFinishing || isDestroyed || !session.check()) {
            runCatching { descriptor?.close() }
            return
        }
        if (error != null || descriptor == null || mime.isBlank()) {
            runCatching { descriptor?.close() }
            finishResult(P.FAILED)
            return
        }
        finalResult = true
        try {
            reply?.send(P.SELECTED, Bundle().apply {
                putParcelable("fd", descriptor)
                putInt("kind", kind)
                putString("mime", mime.take(MAX_MIME))
            })
        } catch (_: Throwable) {
            // The receiver may have gone stale; the descriptor is still closed below.
        } finally {
            runCatching { descriptor.close() }
            finish()
        }
    }

    private fun finishResult(code: Int) {
        if (finalResult || hostUnavailable) return
        finalResult = true
        if (code != P.DISMISS) {
            try { reply?.send(code, null) } catch (_: Throwable) { }
        }
        finish()
    }

    private fun dismissFromHost() {
        if (finalResult) return
        finalResult = true
        finish()
    }

    private fun hostGone() {
        hostUnavailable = true
        finalResult = true
        finish()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        closePendingDescriptor()
        owner?.close()
        owner = null
        if (!finalResult && !hostUnavailable) {
            val hostAlive = runCatching { session.check() }.getOrDefault(false)
            if (hostAlive && !finalResult) {
                finalResult = true
                try { reply?.send(P.CANCELLED, null) } catch (_: Throwable) { }
            }
        }
        reply = null
        closeReceiver = null
        session.close()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_PICK = 7001
        private const val MAX_MIME = 128
        private val TASKS = SharedTasks(1, 1, 1)
        private val OWNER_IDS = AtomicLong()
    }
}
