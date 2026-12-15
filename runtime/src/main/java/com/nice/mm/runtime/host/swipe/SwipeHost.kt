package com.nice.mm.runtime.host.swipe

import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.voice.VoiceAccount
import com.nice.mm.runtime.platform.MessageStorage
import java.lang.ref.WeakReference

/** Source API equivalents with feature-local state and generation/account checks. */
internal class SwipeHost(val context: FeatureContext, val application: Application) : AutoCloseable {
    val loader: ClassLoader = application.classLoader
    val targets = SwipeTargets(context, loader)
    private val directory: HostDirectory = context.capability(HostDomains.DIRECTORY).get()
    private val account = directory.account()
    private val self = VoiceAccount.capture(loader, targets.profile)
    init {
        // Resolve readiness before SwipeFiles registers a listener with deferred teardown.
        if (account != self.id) throw HostNotReadyException()
    }
    private val storage = MessageStorage(loader, targets.profile)
    private val store = if (targets.modern) "com.tencent.mm.storage.g9" else "com.tencent.mm.storage.f9"
    // O3 on 3220 accepts a sequence number. Only U3 uses msgSvrId.
    private val storedMessage = targets.method(store, if (targets.modern) "U3" else "O3",
        targets.message, String::class.java, java.lang.Long.TYPE)
    private val partition = targets.method(store, if (targets.modern) "mb" else "Za", String::class.java, String::class.java)
    private val databaseQuery = HostReflection.findMethod(directory.databaseIdentity().javaClass, "B",
        String::class.java, Array<String>::class.java)
    private var activityRef = WeakReference<Activity>(null)
    @Volatile private var talker = ""
    @Volatile private var closed = false
    val resources = SwipeResources(context)
    val files = SwipeFiles(context, application)
    val payloads = WeChatRetransmitPayloadFactory(this)
    val voices = SwipeVoice(this)
    val images = SwipeImages(this)
    val durations = VoiceMessageDurationResolver(this)
    private val quote = SwipeQuoteSender(this, directory)
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) {
            if (closed || !context.isActive()) return
            activityRef = WeakReference(activity)
            activity.intent?.getStringExtra("Chat_User")?.trim()?.takeIf { it.isNotEmpty() }?.let { talker = it }
        }
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) {
            if (activityRef.get() === activity) { activityRef.clear(); talker = "" }
        }
    }
    init {
        context.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        context.after(targets.chatEnter) { call ->
            val value = call.receiver()?.let { KavaReflector.invokeMethod(it, "getStringExtra", "Chat_User") as? String }
            if (!value.isNullOrBlank()) talker = value.trim()
        }
        context.after(targets.chatExit) { talker = "" }
    }
    fun observeRow(row: View, boundTalker: String) {
        var source = row.context
        while (source is ContextWrapper && source !is Activity) {
            val next = source.baseContext
            if (source === next) return
            source = next
        }
        (source as? Activity)?.let {
            if (activityRef.get() !== it) activityRef = WeakReference(it)
            if (talker.isBlank() && boundTalker.isNotBlank()) talker = boundTalker
        }
    }
    fun activity(): Activity? = activityRef.get()?.takeUnless { closed || it.isFinishing || it.isDestroyed }
    fun currentTalker(): String = if (closed || !context.isActive()) "" else talker
    fun originalAccount(): Boolean = self.isCurrent()
    fun sameAccount(): Boolean {
        if (closed || !context.isActive()) return false
        if (originalAccount()) return true
        context.requestReinstallation()
        return false
    }
    fun nativeMessageById(id: Long, chat: String): Any? {
        val message = messageById(id, chat) ?: return null
        if (message.msgSvrId <= 0) return null
        val result = HostReflection.invoke(storedMessage, storage.get(), chat, message.msgSvrId) ?: return null
        return result.takeIf { MessageIdAccessors().read(it) == id &&
            (KavaReflector.readField(it, "field_talker") as? String) == chat }
    }
    fun messageById(id: Long, chat: String): WeChatMessage? {
        HostEnvironment.requireWorker()
        if (!sameAccount() || id <= 0 || chat.isBlank()) return null
        val table = HostReflection.invoke(partition, storage.get(), chat) as? String ?: return null
        check(table.matches(Regex("[A-Za-z0-9_]{1,128}")))
        // Partitions need not expose msgSource as a column. Preserve the source lvbuffer fallback.
        val sql = "SELECT * FROM \"$table\" WHERE msgId=? AND talker=? LIMIT 1"
        val cursor = HostReflection.invoke(databaseQuery, directory.databaseIdentity(), sql, arrayOf(id.toString(), chat)) as? android.database.Cursor
        return cursor?.use {
            if (!it.moveToFirst()) return@use null
            fun index(name: String) = it.getColumnIndex(name)
            fun text(name: String): String = index(name).let { column ->
                (if (column < 0) "" else it.getString(column).orEmpty()).also { value ->
                    check(value.length <= 512 * 1024) { "Swipe message text capacity" }
                }
            }
            fun number(name: String): Long = index(name).let { column -> if (column < 0) 0L else it.getLong(column) }
            if (number("msgId") != id || text("talker") != chat || !sameAccount()) return@use null
            val content = text("content")
            check(content.length <= 512 * 1024)
            val buffer = index("lvbuffer").let { column -> if (column < 0) null else it.getBlob(column) }
            check(buffer == null || buffer.size <= 512 * 1024)
            WeChatMessage(number("msgId"), number("msgSvrId"), number("type").toInt(), number("status").toInt(),
                number("isSend").toInt(), number("createTime"), text("talker"), content, text("imgPath"),
                text("reserved"), text("transContent"), number("flag").toInt(),
                WeChatStoredMsgSource.resolve(text("msgSource"), buffer), account)
        }
    }

    fun message(source: Any): WeChatMessage {
        fun text(name: String) = (KavaReflector.readField(source, name) as? String).orEmpty()
        fun number(name: String) = (KavaReflector.readField(source, name) as? Number)?.toLong() ?: 0L
        return WeChatMessage(number("field_msgId"), number("field_msgSvrId"), number("field_type").toInt(),
            number("field_status").toInt(), number("field_isSend").toInt(), number("field_createTime"),
            text("field_talker"), text("field_content"), text("field_imgPath"), "", "", 0, text("field_msgSource"), account)
    }
    fun sendQuote(talker: String, id: Long, title: String): Boolean = quote.send(talker, id, title)
    override fun close() {
        closed = true
        talker = ""
        activityRef.clear()
        durations.clear()
    }
}

object SwipeQuoteInstaller {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        val host = SwipeHost(context, application)
        context.own(host)
        val runtime = SwipeQuoteRuntime(context, host, host.resources) { _, failure ->
            if (failure != null) context.report(failure)
        }
        context.own(runtime)
        check(runtime.install()) { "Swipe installation incomplete" }
    }
}
