package com.nice.mm.runtime.host.forward
import android.app.Activity
import android.app.Application
import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.platform.MessageStorage
import java.lang.ref.WeakReference
internal class ForwardHost @JvmOverloads constructor(val context: FeatureContext, val application: Application, initializeDisk: Boolean = true,
    cleanupOwner: com.nice.mm.core.lifecycle.DeferredCleanup? = null,
    borrowedDirectory: HostDirectory? = null) : AutoCloseable {
    val profile = context.hostProfile().also { check(it.recognized()) { "Forward host profile unsupported" } }
    val loader: ClassLoader = application.classLoader
    val targets = ForwardTargets(context, loader)
    private val playbackOnly = borrowedDirectory != null
    private val ownedDirectory = if (playbackOnly) null else (if (cleanupOwner == null) context.capability(HostDomains.DIRECTORY)
        else context.capability(HostDomains.DIRECTORY, cleanupOwner)).get()
    // The player accesses this only on its single picker worker; there is no reference after the query.
    private var pickerDirectory = borrowedDirectory
    internal val directory: HostDirectory get() = checkNotNull(ownedDirectory ?: pickerDirectory)
    private val account = directory.account()
    private val serviceGetter by lazy {
        targets.type(if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "fi5.n0" else "ph5.n0")
            .getDeclaredMethod("c", Class::class.java).apply {
                check(java.lang.reflect.Modifier.isStatic(modifiers)); isAccessible = true
            }
    }
    fun service(contract: Class<*>): Any? {
        HostEnvironment.requireWorker()
        return HostReflection.invoke(serviceGetter, null, contract)
    }
    private val storage by lazy { MessageStorage(loader, profile) }
    private val storedMessage by lazy { targets.method(
        if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "com.tencent.mm.storage.g9" else "com.tencent.mm.storage.f9",
        if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "U3" else "O3",
        targets.type(if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.e9"),
        String::class.java, java.lang.Long.TYPE) }
    private val partition by lazy { targets.method(
        if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "com.tencent.mm.storage.g9" else "com.tencent.mm.storage.f9",
        if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "mb" else "Za", String::class.java, String::class.java) }
    private val databaseQuery = HostReflection.findMethod(directory.databaseIdentity().javaClass, "B",
        String::class.java, Array<String>::class.java)
    private val self = targets.type(if (profile == com.nice.mm.core.host.HostProfile.V8080_3220) "w41.z1" else "b41.y1")
        .getDeclaredMethod("u").apply {
            check(returnType == String::class.java && java.lang.reflect.Modifier.isStatic(modifiers))
            isAccessible = true
        }
    private val retransmitPage = targets.type("com.tencent.mm.ui.transmit.MsgRetransmitUI")
    private var activityRef = WeakReference<Activity>(null)
    @Volatile private var talker = ""
    @Volatile private var closed = false
    val main by lazy { ForwardHandler(context) }
    val disk by lazy { ForwardDisk(context, application, trackActivityTransfers = !playbackOnly) }
    init { if (!playbackOnly) main; if (initializeDisk) disk }
    val payloads = WeChatRetransmitPayloadFactory(this)
    val voices by lazy { ForwardVoices(this) }
    val images by lazy { ForwardImages(this) }
    val videos by lazy { ForwardVideos(this) }
    private val durationResolver = lazy { VoiceMessageDurationResolver(this) }
    val durations by durationResolver
    val ui = ForwardUi(context, application)
    val single = SingleMessageMenuLocator(this)
    val multi = MultiSelectMessageMenuLocator(this)
    val multiResolver by lazy { MultiSelectMessageResolver(this) }
    val multiUi = MultiSelectMessageUi(this)
    val favoriteMenus = FavoriteMenuLocator(this)
    val favoriteResolver by lazy { FavoriteMenuItemResolver(this) }
    val snsLocal = SnsForwardLocalMediaLocator(this)
    val snsNative = SnsForwardNativeMediaLocator(this)
    val livePhotoLocator = ChatLivePhotoLocator(this)
    val mediaFiles = SelectedMessageMediaFiles(this)
    val messageSender by lazy { ForwardMessageSender(this) }
    val mediaSender by lazy { ForwardMedia(this) }
    val favoriteVoiceSends by lazy { FavoriteVoiceSend(this) }
    val favoriteVoiceDialog by lazy { FavoriteVoiceDialog(this) }
    private val coordinatorState = lazy { SelectedMessagesRuntimeCoordinator(this) { _, error -> error?.let(context::report) } }
    val coordinator by coordinatorState
    val network by lazy { com.nice.mm.runtime.host.payment.PaymentNetwork(context, profile.versionCode(), loader) }
    fun message() = this
    fun sender() = messageSender
    fun messages() = messageSender
    fun media() = mediaSender
    fun network() = this
    fun sendRequest(request: Any) = sameAccount() && network.send(request)
    fun contact() = this
    fun contacts() = this
    fun getDisplayName(id: String) = directory.displayName(id)
    fun messageStore() = this
    fun getMessageById(id: Long) = messageById(id, currentTalker())
    fun database() = this
    fun nativeMessageById(id: Long) = nativeMessageById(id, currentTalker())
    fun query(sql: String, args: Array<String>): android.database.Cursor? {
        HostEnvironment.requireWorker()
        check(sameAccount())
        return HostReflection.invoke(databaseQuery, directory.databaseIdentity(), sql, args) as? android.database.Cursor
    }
    var snsEditor: SnsForwardEditor? = null
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) {
            if (closed || !context.isActive()) return
            runCatching { snsEditor?.resumed(activity) }.onFailure(context::report)
            activityRef = WeakReference(activity)
            activity.intent?.getStringExtra("Chat_User")?.trim()?.takeIf { it.isNotEmpty() }?.let { talker = it }
        }
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) {
            runCatching { snsEditor?.destroyed(activity) }.onFailure(context::report)
            if (activityRef.get() === activity) { activityRef.clear(); talker = "" }
            // 3180 inherits onDestroy from MMBaseActivity. The existing owned listener
            // observes page termination without hooking every activity in that hierarchy.
            if (!closed && context.isActive() && coordinatorState.isInitialized() && retransmitPage.isInstance(activity)) {
                coordinator.retransmitFinished(activity)
            }
        }
    }
    init {
        check(account.isNotBlank()) { "Forward account unavailable" }
        // The player owns the borrowed directory and already monitors its source Activity.
        if (!playbackOnly) context.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
    }
    fun <T> withBorrowedDirectory(directory: HostDirectory, load: () -> T): T {
        HostEnvironment.requireWorker()
        check(playbackOnly && !closed)
        pickerDirectory = directory
        try { return load() } finally { pickerDirectory = null }
    }
    fun observeSource(source: Any?) {
        val view = source as? View ?: return
        observeRow(view, "")
    }

    fun observeRow(row: View, boundTalker: String) {
        var source = row.context
        while (source is ContextWrapper && source !is Activity) {
            val next = source.baseContext
            if (source === next) return
            source = next
        }
        (source as? Activity)?.let {
            activityRef = WeakReference(it)
            if (talker.isBlank() && boundTalker.isNotBlank()) talker = boundTalker
        }
    }
    fun activity(): Activity? = activityRef.get()?.takeUnless { closed || it.isFinishing || it.isDestroyed }
    fun currentTalker(): String = if (closed || !context.isActive()) "" else talker
    fun originalAccount(): Boolean = HostReflection.invoke(self, null) == account
    fun sameAccount(): Boolean {
        if (closed || !context.isActive()) return false
        if (originalAccount()) return true
        context.requestReinstallation()
        return false
    }
    fun nativeMessageById(id: Long, chat: String): Any? {
        val message = messageById(id, chat) ?: return null
        return nativeMessageFor(message)
    }
    fun nativeMessageFor(message: WeChatMessage): Any? {
        if (message.msgSvrId <= 0 || !sameAccount()) return null
        val result = HostReflection.invoke(storedMessage, storage.get(), message.talker, message.msgSvrId) ?: return null
        return result.takeIf { (KavaReflector.readField(it, "field_msgId") as? Number)?.toLong() == message.msgId &&
            (KavaReflector.readField(it, "field_talker") as? String) == message.talker }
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
                    check(value.length <= 512 * 1024) { "Forward message text capacity" }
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
                com.nice.mm.runtime.host.swipe.WeChatStoredMsgSource.resolve(text("msgSource"), buffer), account)
        }
    }

    fun message(source: Any): WeChatMessage {
        fun text(name: String) = (KavaReflector.readField(source, name) as? String).orEmpty()
        fun number(name: String) = (KavaReflector.readField(source, name) as? Number)?.toLong() ?: 0L
        return WeChatMessage(number("field_msgId"), number("field_msgSvrId"), number("field_type").toInt(),
            number("field_status").toInt(), number("field_isSend").toInt(), number("field_createTime"),
            text("field_talker"), text("field_content"), text("field_imgPath"), "", "", 0, text("field_msgSource"), account)
    }
    override fun close() {
        closed = true
        snsEditor = null
        talker = ""
        activityRef.clear()
        if (durationResolver.isInitialized()) durations.clear()
    }
}
