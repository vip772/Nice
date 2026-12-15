package com.nice.mm.runtime.host.frienddirect

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.platform.MessageStorage
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.function.BooleanSupplier

/**
 * Independent SmileyPanel for the selected host. No ChatFooter, listener borrowing, Hook or replay.
 * The runtime aggregates this owner into its existing main-thread cleanup and single worker slot.
 * One panel (including failed cleanup) and one selected native object may be retained at a time.
 */
internal class FriendDirectNativeEmoji(
    private val feature: FeatureContext,
    profile: HostProfile,
    private val loader: ClassLoader,
    private val store: FriendDirectStore,
) : DeferredCleanup {
    interface Callbacks {
        fun text(value: String)
        fun delete()
        fun selected(value: Selection)
        fun closed()
    }

    /** Opaque, fixed-recipient selection; CDN/key/strategy metadata stays in the native object. */
    class Selection internal constructor(
        internal val adapter: FriendDirectNativeEmoji,
        internal val recipient: String,
        internal val md5: String,
        internal var nativeInfo: Any?,
        val label: String,
    ) {
        internal var busy = false
        internal var attempted = false
        internal var partition: String? = null
        internal var baseline = 0L
    }

    private val panelType: Class<*>
    private val infoType: Class<*>
    private val emojiType: Class<*>
    private val selectType: Class<*>
    private val textType: Class<*>
    private val constructor: java.lang.reflect.Constructor<*>
    private val copyInfo: java.lang.reflect.Constructor<*>
    private val callback: Method
    private val textCallback: Method
    private val talker: Method
    private val showSmiley: Method
    private val showCustom: Method
    private val showStore: Method
    private val showSearch: Method
    private val showSend: Method
    private val showClose: Method
    private val expandable: Method
    private val resume: Method
    private val destroy: Method
    private val md5: Method
    private val name: Method
    private val service: Method
    private val manager: Method
    private val nativeSend: Method
    private val featureType: Class<*>
    private val messages: MessageStorage
    private val table: Method
    private val panelManager: java.lang.reflect.Field
    private val searchDialog: java.lang.reflect.Field
    private val destroyedFlag: java.lang.reflect.Field
    @Volatile private var closed = false
    @Volatile private var panel: Panel? = null // written on main; cleanup status also read by the controller
    private var selection: Selection? = null // protected by this; worker only borrows a local reference

    init {
        HostEnvironment.requireWorker()
        val modern = when (profile) {
            HostProfile.V8078_3180 -> false
            HostProfile.V8080_3220 -> true
            else -> error("Unsupported emoji panel profile")
        }
        panelType = Class.forName("com.tencent.mm.view.SmileyPanelImpl", false, loader)
        val footer = Class.forName("com.tencent.mm.pluginsdk.ui.ChatFooterPanel", false, loader)
        check(View::class.java.isAssignableFrom(panelType) && footer.isAssignableFrom(panelType))
        infoType = Class.forName("com.tencent.mm.api.IEmojiInfo", false, loader)
        emojiType = Class.forName("com.tencent.mm.storage.emotion.EmojiInfo", false, loader)
        selectType = Class.forName(if (modern) "com.tencent.mm.pluginsdk.ui.chat.xf" else "com.tencent.mm.pluginsdk.ui.chat.hg", false, loader)
        val baseSelect = Class.forName(if (modern) "com.tencent.mm.pluginsdk.ui.chat.y6" else "com.tencent.mm.pluginsdk.ui.chat.g7", false, loader)
        textType = Class.forName("com.tencent.mm.pluginsdk.ui.k0", false, loader)
        check(infoType.isInterface && selectType.isInterface && textType.isInterface && baseSelect.isAssignableFrom(selectType))
        instance(selectType, "a", Void.TYPE, Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)
        instance(selectType, "b", Void.TYPE, infoType)
        instance(selectType, "c", Void.TYPE)
        instance(textType, "a", Void.TYPE, String::class.java)
        instance(textType, "b", Void.TYPE)
        instance(textType, "c", Void.TYPE, Boolean::class.javaPrimitiveType!!)
        instance(textType, "d", Void.TYPE)
        constructor = panelType.getDeclaredConstructor(Context::class.java, Boolean::class.javaPrimitiveType!!).apply { isAccessible = true }
        copyInfo = emojiType.getDeclaredConstructor(infoType).apply { isAccessible = true }
        callback = instance(panelType, "setCallback", Void.TYPE, baseSelect)
        textCallback = instance(panelType, "setOnTextOperationListener", Void.TYPE, textType)
        talker = instance(panelType, "setTalkerName", Void.TYPE, String::class.java)
        showSmiley = booleanSetter("setShowSmiley")
        showCustom = instance(panelType, "p", Void.TYPE, Boolean::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
        showStore = booleanSetter("setShowStore")
        showSearch = booleanSetter("setShowSearch")
        showSend = booleanSetter("setShowSend")
        showClose = booleanSetter("setShowClose")
        expandable = booleanSetter("setSmileyPanelExpandable")
        resume = instance(panelType, "i", Void.TYPE)
        destroy = instance(panelType, "a", Void.TYPE)
        md5 = instance(infoType, "getMd5", String::class.java)
        name = instance(infoType, "getName", String::class.java)
        panelManager = panelType.getDeclaredField("f").apply { isAccessible = true }
        searchDialog = panelManager.type.getDeclaredField(if (modern) "G" else "F").apply { isAccessible = true }
        check(Dialog::class.java.isAssignableFrom(searchDialog.type))
        destroyedFlag = panelType.getDeclaredField("h").apply { isAccessible = true }
        check(destroyedFlag.type == Boolean::class.javaPrimitiveType && !Modifier.isStatic(destroyedFlag.modifiers))
        featureType = Class.forName("com.tencent.mm.feature.emoji.b0", false, loader)
        service = HostReflection.findMethod(Class.forName(if (modern) "fi5.n0" else "ph5.n0", false, loader), "c", Class::class.java)
        check(Modifier.isStatic(service.modifiers))
        manager = instance(featureType, if (modern) "Ij" else "fj", Class.forName(if (modern) "i82.h" else "b72.h", false, loader))
        nativeSend = instance(manager.returnType, if (modern) "Z" else "Y", Void.TYPE, String::class.java, emojiType,
            Class.forName(if (modern) "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.e9", false, loader),
            Class.forName(if (modern) "ga5.d" else "p95.d", false, loader), Int::class.javaPrimitiveType!!)
        messages = MessageStorage(loader, profile)
        table = instance(Class.forName(if (modern) "com.tencent.mm.storage.g9" else "com.tencent.mm.storage.f9", false, loader),
            if (modern) "mb" else "Za", String::class.java, String::class.java)
    }

    /** Must be called on main. An unsuccessfully configured instance stays owned for cleanup retry. */
    fun open(activity: Activity, targetId: String, current: BooleanSupplier, callbacks: Callbacks): Panel {
        requireMain()
        check(!closed && feature.isActive && validTarget(targetId) && current.asBoolean && !activity.isFinishing && !activity.isDestroyed)
        panel?.let { previous ->
            previous.close()
            check(previous.cleanupComplete()) { "Friend direct native emoji panel cleanup pending" }
        }
        val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        // Native constructor registers itself on FragmentActivity at lines 321–333. A plain
        // ContextWrapper keeps the Activity's resources/window services, while this owner alone
        // manages lifecycle. No Activity observer can retain a partially constructed panel.
        val view = constructor.newInstance(ContextWrapper(activity), dark) as View
        val created = Panel(view, targetId, current, callbacks)
        panel = created // before setters, attaching, or any native registration can fail
        try {
            created.initialize()
            return created
        } catch (failure: Throwable) {
            try { created.close() } catch (cleanup: Throwable) { feature.reportCleanup(cleanup) }
            throw failure
        }
    }

    inner class Panel internal constructor(
        val view: View,
        private val recipient: String,
        private val current: BooleanSupplier,
        private var callbacks: Callbacks?,
    ) : DeferredCleanup {
        private var invalid = false
        private var destroyed = false
        private var visible = false
        private var failedDestroy = false
        private var selectProxy: Any? = null
        private var textProxy: Any? = null

        private fun current() = !invalid && !closed && feature.isActive && current.asBoolean
        private inline fun event(action: (Callbacks) -> Unit) {
            if (Looper.myLooper() != Looper.getMainLooper() || !visible || !current()) return
            try { callbacks?.let(action) } catch (failure: Throwable) { feature.report(failure) }
        }

        internal fun initialize() {
            selectProxy = proxy(selectType) { method, args ->
                when (method.name) {
                    "b" -> event { target ->
                        val info = args?.getOrNull(0) ?: return@event
                        check(infoType.isInstance(info)) { "Friend direct native emoji selection type" }
                        val value = HostReflection.invoke(md5, info) as? String ?: return@event
                        check(MD5.matches(value)) { "Friend direct native emoji identity" }
                        val title = (HostReflection.invoke(name, info) as? String).orEmpty().trim().take(64)
                        val next = Selection(this@FriendDirectNativeEmoji, recipient, value, info,
                            if (title.isEmpty() || title.equals(value, true)) "微信表情" else "表情 · $title")
                        synchronized(this@FriendDirectNativeEmoji) {
                            selection?.nativeInfo = null
                            selection = next
                        }
                        target.selected(next)
                    }
                    "c" -> event { it.closed() }
                    // a(Z,I) reports native search-dialog visibility; it does not send anything.
                }
            }
            textProxy = proxy(textType) { method, args ->
                when (method.name) {
                    "a" -> event { target ->
                        val value = args?.getOrNull(0) as? String ?: return@event
                        if (value.isNotEmpty() && value.length <= MAX_TEXT_CHARS) target.text(value)
                    }
                    "b" -> event { it.delete() }
                    // c(Z) is a native send-enable notification. d() is deliberately not forwarded:
                    // ChatFooter's implementation clicks its group send button. Nice owns Send.
                }
            }
            HostReflection.invoke(callback, view, selectProxy)
            HostReflection.invoke(textCallback, view, textProxy)
            HostReflection.invoke(talker, view, recipient)
            HostReflection.invoke(showSmiley, view, true)
            HostReflection.invoke(showCustom, view, true, true)
            HostReflection.invoke(showStore, view, true)
            HostReflection.invoke(showSearch, view, true)
            HostReflection.invoke(showSend, view, false)
            HostReflection.invoke(showClose, view, true)
            HostReflection.invoke(expandable, view, false)
            view.visibility = View.GONE
        }

        fun setVisible(value: Boolean) {
            requireMain()
            if (invalid || visible == value || value && !current()) return
            if (!value) visible = false // reject callbacks synchronously emitted by native hiding
            if (value) HostReflection.invoke(resume, view)
            view.visibility = if (value) View.VISIBLE else View.GONE
            if (value) visible = true
        }

        override fun close() {
            requireMain()
            invalid = true // invalidate first, including search/popup callbacks during dismissal
            callbacks = null
            var failure: Throwable? = null
            fun clean(action: () -> Unit) {
                try { action() } catch (next: Throwable) { if (failure == null) failure = next }
            }
            clean { HostReflection.invoke(callback, view, null as Any?) }
            clean { HostReflection.invoke(textCallback, view, null as Any?) }
            clean { (searchDialog.get(panelManager.get(view)) as? Dialog)?.dismiss() }
            clean { (view.parent as? ViewGroup)?.removeView(view) }
            if (!destroyed) clean {
                // Native a() sets h before doing cleanup. Only our instance may reset this marker
                // after a throwing destroy so native listener cleanup actually runs on retry.
                if (failedDestroy) destroyedFlag.setBoolean(view, false)
                try {
                    HostReflection.invoke(destroy, view)
                    destroyed = true
                    failedDestroy = false
                } catch (next: Throwable) {
                    failedDestroy = true
                    throw next
                }
            }
            if (failure == null && destroyed && view.parent == null) {
                selectProxy = null
                textProxy = null
                if (panel === this) panel = null
            }
            failure?.let { throw it }
        }

        override fun cleanupComplete(): Boolean = invalid && destroyed && panel !== this && view.parent == null
    }

    /** Explicit worker send. True proves a new local type-47 row, never server delivery. */
    fun send(targetId: String, value: Selection, current: BooleanSupplier): Boolean {
        HostEnvironment.requireWorker()
        if (!validTarget(targetId) || value.adapter !== this || value.recipient != targetId || !current(current)) return false
        val input = synchronized(this) {
            if (selection !== value || value.busy || value.nativeInfo == null) return false
            value.busy = true
            value.nativeInfo!!
        }
        try {
            store.requireCurrent()
            // A previous native attempt is never replayed, even after an exception or unreadable
            // verification. A later explicit Send may only recheck its retained checkpoint.
            if (value.attempted) return submitted(targetId, value) && current(current)
            val nativeInfo = if (emojiType.isInstance(input)) input else copyInfo.newInstance(input)
            if (HostReflection.invoke(md5, nativeInfo) != value.md5) return false
            val featureObject = HostReflection.invoke(service, null, featureType) ?: return false
            val nativeManager = HostReflection.invoke(manager, featureObject) ?: return false
            val partition = HostReflection.invoke(table, messages.get(), targetId) as? String ?: return false
            check(TABLE.matches(partition)) { "Friend direct native emoji partition" }
            value.partition = partition
            value.baseline = latestId(partition)
            store.requireCurrent()
            if (!current(current)) return false
            value.attempted = true
            var nativeFailure: Throwable? = null
            try { HostReflection.invoke(nativeSend, nativeManager, targetId, nativeInfo, null, null, 0) }
            catch (failure: Throwable) { nativeFailure = failure }
            val accepted = submitted(targetId, value)
            nativeFailure?.let(feature::report)
            return accepted && current(current)
        } finally { synchronized(this) { value.busy = false } }
    }

    /** Main may discard while a worker is exiting; its already-borrowed object stays alive locally. */
    fun discard(value: Selection) = synchronized(this) {
        if (value.adapter === this) {
            value.nativeInfo = null
            if (selection === value) selection = null
        }
    }

    private fun latestId(partition: String): Long {
        val database = store.reads()
        database.requireCurrent()
        return try {
            database.query("SELECT COALESCE(MAX(msgId),0) FROM \"$partition\"", emptyArray()).use { row ->
                check(row != null && row.moveToFirst()) { "Friend direct native emoji checkpoint" }
                row.getLong(0).also { check(it >= 0) }
            }
        } finally { database.requireCurrent() }
    }

    private fun submitted(targetId: String, value: Selection): Boolean {
        val partition = value.partition ?: return false
        store.requireCurrent()
        if (HostReflection.invoke(table, messages.get(), targetId) != partition) return false
        val database = store.reads()
        database.requireCurrent()
        return try {
            val sql = "SELECT msgId,substr(content,1,1025),substr(imgPath,1,129) FROM \"$partition\" " +
                "WHERE msgId>? AND talker=? AND (type&65535)=47 AND isSend=1 ORDER BY msgId LIMIT 9"
            database.query(sql, arrayOf(value.baseline.toString(), targetId)).use { row ->
                if (row == null) return false
                var count = 0
                var matched = 0
                while (row.moveToNext()) {
                    if (++count > 8) return false
                    val content = row.getString(1).orEmpty()
                    val path = row.getString(2).orEmpty()
                    // b0.sj -> x4.e writes self:time:flag:md5:...; pj writes imgPath only
                    // with the native F0 switch off. Validate the exact fourth content field too.
                    val bodyMd5 = if (content.length <= 1024) content.split(':', limit = 6).getOrNull(3) else null
                    if (row.getLong(0) > value.baseline && (value.md5 == path || value.md5 == bodyMd5)) matched++
                }
                matched == 1
            }
        } finally { database.requireCurrent() }
    }

    override fun close() {
        requireMain()
        closed = true
        synchronized(this) { selection?.nativeInfo = null; selection = null }
        panel?.close()
    }

    override fun cleanupComplete() = closed && panel == null

    private fun validTarget(value: String) = value.isNotBlank() && value.length <= 512 && value != store.account() &&
        !value.endsWith("chatroom") && !value.startsWith("gh_")
    private fun current(value: BooleanSupplier) = !closed && feature.isActive && !Thread.currentThread().isInterrupted && value.asBoolean
    private fun booleanSetter(name: String) = instance(panelType, name, Void.TYPE, Boolean::class.javaPrimitiveType!!)
    private fun requireMain() = check(Looper.myLooper() == Looper.getMainLooper()) { "Friend direct native emoji requires main thread" }
    private fun instance(type: Class<*>, name: String, result: Class<*>, vararg parameters: Class<*>): Method =
        HostReflection.findMethod(type, name, *parameters).also {
            check(!Modifier.isStatic(it.modifiers) && it.returnType == result) { "Friend direct native emoji method signature" }
        }
    private fun proxy(type: Class<*>, event: (Method, Array<out Any?>?) -> Unit): Any =
        Proxy.newProxyInstance(loader, arrayOf(type)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.getOrNull(0)
                "toString" -> "FriendDirectNativeEmojiCallback"
                else -> { event(method, args); null }
            }
        }

    companion object {
        private const val MAX_TEXT_CHARS = 4096
        private val TABLE = Regex("[A-Za-z0-9_]{1,128}")
        private val MD5 = Regex("[a-fA-F0-9]{32}")
    }
}
