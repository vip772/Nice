package com.nice.mm.runtime.host.frienddirect

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.webkit.MimeTypeMap
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicLong

/**
 * One mixed image/video request through WeChat's own gallery.
 *
 * Construct on the managed worker (all WeChat reflection is resolved here), and call open/cancel/close
 * on main. The result listener only captures MMActivity's callback; completion is deferred through
 * the caller's managed main queue so it never unregisters itself while WeChat iterates its listeners.
 */
internal class FriendDirectNativeAlbum(
    loader: ClassLoader,
    profile: HostProfile,
    private val deferMain: (Runnable) -> Boolean,
) : AutoCloseable {
    internal data class Selection(
        val kind: FriendDirectReplySender.Kind,
        val path: String,
        val mime: String,
    )

    private data class Pending(val resultCode: Int, val data: Intent?)

    private class Request(
        val token: Long,
        val requestCode: Int,
        host: Activity,
        val received: (Selection?, Boolean) -> Unit,
    ) {
        val host = WeakReference(host)
        var listener: Any? = null
        var pending: Pending? = null
        var queued = false
    }

    private val mmFragmentActivity: Class<*> = Class.forName(MM_FRAGMENT_ACTIVITY, false, loader)
    private val resultListener: Class<*> = Class.forName(when (profile) {
        HostProfile.V8078_3180 -> "com.tencent.mm.ui.yc"
        HostProfile.V8080_3220 -> "com.tencent.mm.ui.cd"
        else -> error("Unsupported album profile")
    }, false, loader)
    private val register: Method = mmFragmentActivity.getMethod(REGISTER, resultListener)
    private val unregister: Method = mmFragmentActivity.getMethod(UNREGISTER, resultListener)
    private val mainLooper = Looper.getMainLooper()

    @Volatile private var current: Request? = null
    @Volatile private var closed = false

    init {
        HostEnvironment.requireWorker()
        require(resultListener.isInterface) { "WeChat result callback is not an interface" }
        check(resultListener.getMethod(RESULT_CALLBACK, Integer.TYPE, Integer.TYPE, Intent::class.java).returnType == Void.TYPE)
        check(register.returnType == Void.TYPE && unregister.returnType == Void.TYPE)
    }

    /** Starts the native mixed-media gallery and returns exactly one selected local path. */
    @Suppress("DEPRECATION")
    fun open(host: Activity, received: (Selection?, Boolean) -> Unit) {
        requireMain()
        check(!closed) { "Native album owner closed" }
        check(current == null) { "Native album request already active" }
        require(host.packageName == HOST_PACKAGE && mmFragmentActivity.isInstance(host)) {
            "Unsupported WeChat activity for native album"
        }
        require(!host.isFinishing && !host.isDestroyed) { "WeChat host is not available" }

        val requestToken = REQUEST_IDS.incrementAndGet()
        val requestCode = REQUEST_CODE_BASE + (requestToken % REQUEST_CODE_COUNT).toInt()
        val request = Request(requestToken, requestCode, host, received)
        request.listener = makeListener(request)
        current = request
        try {
            register.invoke(host, request.listener)
            val intent = Intent().setClassName(host.packageName, GALLERY_ENTRY).apply {
                putExtra(EXTRA_REQUEST_TOKEN, request.token)
                putExtra(EXTRA_QUERY_SOURCE, QUERY_SOURCE_RETURN_LOCAL_PATH)
                putExtra(EXTRA_QUERY_MEDIA_TYPE, QUERY_TYPE_IMAGE_AND_VIDEO)
                putExtra(EXTRA_CONFIRM_MODE, CONFIRM_ON_TAP)
                putExtra(EXTRA_MAX_SELECT_COUNT, 1)
                putExtra(EXTRA_ALLOW_MIXED_MEDIA, true)
            }
            host.startActivityForResult(intent, request.requestCode)
        } catch (failure: Throwable) {
            try {
                detach(request)
            } catch (cleanup: Throwable) {
                failure.addSuppressed(unwrap(cleanup))
            }
            throw unwrap(failure)
        }
    }

    /** True only for the exact active gallery request, not another native gallery opened elsewhere. */
    fun ownsActivity(activity: Activity): Boolean {
        val request = current ?: return false
        if (closed || activity.packageName != HOST_PACKAGE || activity === request.host.get()) return false
        if (activity.javaClass.name !in OWNED_GALLERY_ACTIVITIES) return false
        return runCatching {
            activity.intent?.getLongExtra(EXTRA_REQUEST_TOKEN, NO_TOKEN) == request.token
        }.getOrDefault(false)
    }

    /** Retry queueing a captured result if the managed main queue was full at callback time. */
    fun retryPending(): Boolean {
        requireMain()
        val request = current ?: return true
        val pending = request.pending ?: return true
        if (request.queued) return true
        return enqueue(request, pending)
    }

    /** Cancel only this request; the owner remains reusable. */
    fun cancel() {
        requireMain()
        val request = current ?: return
        detach(request)
    }

    /** Final owner close. A failed native unregister keeps the request charged for cleanup retry. */
    override fun close() {
        requireMain()
        closed = true
        cancel()
    }

    fun cleanupComplete(): Boolean = closed && current == null

    private fun makeListener(request: Request): Any = Proxy.newProxyInstance(
        resultListener.classLoader,
        arrayOf(resultListener),
        InvocationHandler { proxy, method, args ->
            when (method.name) {
                RESULT_CALLBACK -> {
                    if (args != null && args.size == 3 && (args[0] as? Int) == request.requestCode &&
                        !closed && current === request && request.pending == null) {
                        val pending = Pending(args[1] as? Int ?: Activity.RESULT_CANCELED, args[2] as? Intent)
                        request.pending = pending
                        request.queued = false
                        enqueue(request, pending)
                    }
                    null
                }
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "FriendDirectNativeAlbumResultListener(${request.token})"
                else -> null
            }
        },
    )

    private fun enqueue(request: Request, pending: Pending): Boolean {
        val accepted = try {
            deferMain(Runnable { complete(request, pending) })
        } catch (_: Throwable) {
            false
        }
        request.queued = accepted
        return accepted
    }

    @Suppress("DEPRECATION")
    private fun complete(request: Request, pending: Pending) {
        requireMain()
        if (current !== request || request.pending !== pending) return
        if (closed) {
            // A queued result is cleanup-only after feature close: never deliver it to Runtime.
            // Keep the request live when unregister fails so the managed cleanup retry can clear it.
            try {
                detach(request)
            } catch (failure: Throwable) {
                request.queued = false
                throw unwrap(failure)
            }
            return
        }
        try {
            unregister.invoke(request.host.get() ?: return clearWithoutHost(request), request.listener)
        } catch (failure: Throwable) {
            request.queued = false
            throw unwrap(failure)
        }
        request.listener = null
        request.pending = null
        current = null
        val result = if (pending.resultCode != Activity.RESULT_OK) null else
            try { decode(pending.data) } catch (_: Throwable) { null }
        request.received(result, pending.resultCode == Activity.RESULT_OK && result == null)
    }

    private fun clearWithoutHost(request: Request) {
        if (current === request) {
            request.listener = null
            request.pending = null
            current = null
        }
    }

    private fun detach(request: Request) {
        if (current !== request) return
        val host = request.host.get()
        val listener = request.listener
        if (host != null && listener != null) {
            try {
                unregister.invoke(host, listener)
            } catch (failure: Throwable) {
                throw unwrap(failure)
            }
        }
        request.listener = null
        request.pending = null
        request.queued = false
        current = null
    }

    @Suppress("DEPRECATION")
    private fun decode(data: Intent?): Selection? {
        if (data == null) return null
        val videos = data.getStringArrayListExtra(EXTRA_VIDEO_PATHS)
        val images = data.getStringArrayListExtra(EXTRA_IMAGE_PATHS)
        val videoMarker = data.getBooleanExtra(EXTRA_IS_VIDEO, false)
        if (videoMarker || !videos.isNullOrEmpty()) {
            if (!images.isNullOrEmpty() || videos?.size != 1) return null
            val path = videos[0]
            val explicitPath = data.getStringExtra(EXTRA_VIDEO_PATH)
            if (!explicitPath.isNullOrBlank() && explicitPath != path) return null
            return selection(FriendDirectReplySender.Kind.VIDEO, path)
        }
        if (!images.isNullOrEmpty() && images.size == 1)
            return selection(FriendDirectReplySender.Kind.IMAGE, images[0])
        return null
    }

    private fun selection(kind: FriendDirectReplySender.Kind, rawPath: String): Selection? {
        val path = rawPath
        // Preserve the native path exactly; validate shape only, leaving all filesystem access to the worker.
        if (path.isBlank() || path.length > MAX_PATH_CHARS || !path.startsWith('/') ||
            path.contains('\u0000') || path.startsWith("content:", ignoreCase = true) ||
            path.startsWith("file:", ignoreCase = true)) return null
        val extension = path.substringAfterLast('/').substringAfterLast('.', "")
            .takeIf { it.length in 1..MAX_EXTENSION_CHARS && it.all(Char::isLetterOrDigit) }
            ?.lowercase()
        val prefix = if (kind == FriendDirectReplySender.Kind.IMAGE) "image/" else "video/"
        val mime = extension?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
            ?.takeIf { it.startsWith(prefix, ignoreCase = true) }
            ?: if (kind == FriendDirectReplySender.Kind.IMAGE) GENERIC_IMAGE_MIME else GENERIC_VIDEO_MIME
        return Selection(kind, path, mime)
    }

    private fun requireMain() {
        check(Looper.myLooper() === mainLooper) { "Native album operation must run on main" }
    }

    private fun unwrap(failure: Throwable): Throwable =
        (failure as? InvocationTargetException)?.targetException ?: failure

    private companion object {
        const val HOST_PACKAGE = "com.tencent.mm"
        const val GALLERY_ENTRY = "com.tencent.mm.plugin.gallery.ui.GalleryEntryUI"
        const val MM_FRAGMENT_ACTIVITY = "com.tencent.mm.ui.MMFragmentActivity"
        const val REGISTER = "registerMMOnFragmentActivityResult"
        const val UNREGISTER = "unregisterMMOnFragmentActivityResult"
        const val RESULT_CALLBACK = "mmOnActivityResult"
        const val REQUEST_CODE_BASE = 0x6000
        const val REQUEST_CODE_COUNT = 0x1FFF
        const val QUERY_SOURCE_RETURN_LOCAL_PATH = 7
        const val QUERY_TYPE_IMAGE_AND_VIDEO = 3
        const val CONFIRM_ON_TAP = "tap"
        const val EXTRA_REQUEST_TOKEN = "com.nice.mm.frienddirect.album_request_id"
        const val EXTRA_QUERY_SOURCE = "query_source_type"
        const val EXTRA_QUERY_MEDIA_TYPE = "query_media_type"
        const val EXTRA_CONFIRM_MODE = "selection_confirm_mode"
        const val EXTRA_MAX_SELECT_COUNT = "max_select_count"
        const val EXTRA_ALLOW_MIXED_MEDIA = "key_can_select_video_and_pic"
        const val EXTRA_VIDEO_PATHS = "key_select_video_list"
        const val EXTRA_VIDEO_PATH = "video_full_path"
        const val EXTRA_IMAGE_PATHS = "CropImage_OutputPath_List"
        const val EXTRA_IS_VIDEO = "is_video"
        const val GENERIC_IMAGE_MIME = "image/*"
        const val GENERIC_VIDEO_MIME = "video/*"
        const val MAX_PATH_CHARS = 4096
        const val MAX_EXTENSION_CHARS = 16
        const val NO_TOKEN = Long.MIN_VALUE
        val OWNED_GALLERY_ACTIVITIES = setOf(
            "com.tencent.mm.plugin.gallery.ui.GalleryEntryUI",
            "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI",
        )
        val REQUEST_IDS = AtomicLong()
    }
}
