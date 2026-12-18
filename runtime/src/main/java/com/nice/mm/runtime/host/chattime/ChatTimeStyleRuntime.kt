package com.nice.mm.runtime.host.chattime
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.ChatTimeStyleSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.message.KavaReflector
import com.nice.mm.runtime.host.message.MessageTargets
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.host.chat.ChatBindingContract
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.concurrent.RejectedExecutionException
/** Source time semantics; Nice owns installation, configuration, bounded state and main cleanup. */
class ChatTimeStyleRuntime private constructor(private val context: FeatureContext) : DeferredCleanup {
    private class BoundTime(var createTime: Long, val nativeText: String, val nativeVisibility: Int) {
        var styledText: String? = nativeText
        var styledVisibility: Int = nativeVisibility
    }
    private class ResolutionMetadata {
        var nestedFields: List<Field>? = null
        val methods = HashMap<String, Method?>()
        val fields = HashMap<String, Field?>()
    }
    private val resolutionMetadata = object : LinkedHashMap<Class<*>, ResolutionMetadata>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Class<*>, ResolutionMetadata>?) = size > 128
    }
    private val bindings = Collections.synchronizedMap(WeakHashMap<TextView, BoundTime>())
    private val rootFieldCache = BoundedLruMap<Class<*>, Field>(FIELD_CACHE_LIMIT)
    private val timeFieldCache = BoundedLruMap<Class<*>, Field>(FIELD_CACHE_LIMIT)
    private val unsupportedTimeHolders = BoundedLruSet<Class<*>>(FIELD_CACHE_LIMIT)
    private val handler = Handler(Looper.getMainLooper())
    private val dispatcher = object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }
    private val updates = KeyedCallbacks(dispatcher, UPDATE_BUDGET, S.ID, 1, ::isActive, context::report)
    private val cleanup = KeyedCallbacks(dispatcher, CLEANUP_BUDGET, S.ID, 1, { true }, context::report)
    private data class Style(val mode: String, val pattern: String)
    @Volatile private var style = Style(context.setting(S.MODE), context.setting(S.FORMAT))
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    @Volatile private var refreshNeeded = false
    private var bindingContract: ChatBindingContract? = null
    private val timeFormatter = ChatTimeFormatter()
    private fun isActive() = !closed && context.isActive()
    private fun start(application: Application) {
        if (context.hostProfile() == HostProfile.V8080_3220) {
            bindingContract = ChatBindingContract(application.classLoader)
        }
        val method = MessageTargets(context, application.classLoader).item()
        context.after(method) { call ->
            if (isActive()) runCatching {
                bindTime(call)
            }.onFailure(context::report)
        }
    }
    private fun bindTime(call: FeatureInvocation) {
        // Native binding is a UI operation; never queue host message objects from worker callbacks.
        if (!isActive() || Looper.myLooper() != Looper.getMainLooper()) return
        val selected = style
        if (selected.mode == S.MODE_ORIGINAL) return
        // Inspect the synchronous call in native argument order. A normal bind needs only the first holder.
        for (index in 0 until call.argumentCount()) {
            val holder = call.argument(index) ?: continue
            val found = findRootView(holder) ?: continue
            bindHolder(call, selected, holder, found)
            return
        }
    }
    private fun bindHolder(call: FeatureInvocation, selected: Style, holder: Any, found: View) {
        val contract = bindingContract
        val root = if (contract != null) contract.itemView.get(holder) as? View ?: return else found
        val taggedHolder = root.tag ?: holder
        val timeView = if (contract != null) {
            if (!contract.nativeHolder.isInstance(taggedHolder)) return
            contract.time.get(taggedHolder) as? TextView ?: return
        } else findTimeView(taggedHolder) ?: findTimeView(holder) ?: return
        val source = if (call.argumentCount() > 1) call.argument(1) else null
        val createTime = if (contract != null) {
            val message = contract.message(source) ?: return
            if (contract.messageId.getLong(message) <= 0L) return
            contract.createTime.getLong(message)
        } else resolveMessageCreateTime(source) ?: run {
            // Preserve the legacy collection depth, order, nulls and shared visited set on fallback.
            val rest = ArrayList<Any?>(call.argumentCount())
            for (index in 0 until call.argumentCount()) if (index != 1) rest.add(call.argument(index))
            resolveMessageCreateTime(rest) ?: 0L
        }
        val currentText = timeView.text?.toString().orEmpty()
        // Capacity rejection leaves native rows untouched, so every changed live view remains recoverable.
        if (currentText.length > MAX_NATIVE_TEXT) return
        val existing = synchronized(bindings) { bindings[timeView] }
        val bound = if (existing != null && existing.styledText == currentText) {
            existing.createTime = createTime
            existing
        } else BoundTime(createTime, currentText, timeView.visibility)
        synchronized(bindings) {
            if (existing == null && bindings.size >= MAX_BINDINGS) return
            bindings[timeView] = bound
        }
        applyStyle(timeView, bound, selected)
    }
    private fun applyStyle(view: TextView, bound: BoundTime, selected: Style) {
        val visibility = if (selected.mode == S.MODE_HIDDEN) View.GONE else bound.nativeVisibility
        if (view.visibility != visibility) view.visibility = visibility
        if (selected.mode != S.MODE_HIDDEN) {
            val text = if (selected.mode == S.MODE_CUSTOM && visibility == View.VISIBLE && bound.createTime > 0L) {
                val pattern = selected.pattern.ifBlank { S.DEFAULT_TIME_FORMAT }
                timeFormatter.format(bound.createTime, pattern, S.DEFAULT_TIME_FORMAT)
            } else bound.nativeText
            val current = view.text
            if (current !is String || current != text) view.text = text
        }
        bound.styledText = view.text?.toString().orEmpty()
        bound.styledVisibility = view.visibility
    }
    private fun stillOwned(view: TextView, bound: BoundTime) =
        view.text?.toString().orEmpty() == bound.styledText && view.visibility == bound.styledVisibility
    private fun applyConfiguration(values: Map<String, Any>) {
        if (!isActive()) return
        val next = Style(S.normalizeMode(values[S.MODE.id()] as? String),
            values[S.FORMAT.id()] as? String ?: S.DEFAULT_TIME_FORMAT)
        if (next == style && !refreshNeeded) return
        style = next
        refreshNeeded = true
        if (!updates.post("refresh", 0) {
            if (isActive()) snapshot().forEach { (view, bound) ->
                if (stillOwned(view, bound)) runCatching { applyStyle(view, bound, style) }.onFailure(context::report)
            }
            refreshNeeded = false
        }) throw RejectedExecutionException("Time style update rejected")
    }
    private fun snapshot() = synchronized(bindings) { bindings.entries.map { it.key to it.value } }
    override fun close() {
        closed = true
        updates.close()
        if (cleaned) return
        if (Looper.myLooper() == Looper.getMainLooper()) cleanOnMain()
        else if (!cleanup.post("restore", 0, ::cleanOnMain))
            throw RejectedExecutionException("Time style cleanup rejected")
    }
    private fun cleanOnMain() {
        var failure: Throwable? = null
        snapshot().forEach { (view, bound) ->
            try {
                if (stillOwned(view, bound)) {
                    view.text = bound.nativeText
                    bound.styledText = bound.nativeText
                    view.visibility = bound.nativeVisibility
                    bound.styledVisibility = bound.nativeVisibility
                }
                synchronized(bindings) { bindings.remove(view) }
            } catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
        rootFieldCache.clear(); timeFieldCache.clear(); unsupportedTimeHolders.clear()
        synchronized(resolutionMetadata) { resolutionMetadata.clear() }
        if (active === this) active = null
        cleaned = true
    }
    override fun cleanupComplete() = cleaned && updates.outstandingCount() == 0 && cleanup.outstandingCount() == 0
    companion object {
        private const val FIELD_CACHE_LIMIT = 128
        private const val MAX_BINDINGS = 128
        private const val MAX_NATIVE_TEXT = 1024
        private val UPDATE_BUDGET = ResourceBudget(2, 2, 1)
        private val CLEANUP_BUDGET = ResourceBudget(2, 2, 1)
        @Volatile private var active: ChatTimeStyleRuntime? = null
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            context.requireHostCapability(com.nice.mm.core.host.HostCapability.CHAT_TIME_STYLE)
            check(active == null) { "Previous time style resources still owned" }
            val owner = ChatTimeStyleRuntime(context)
            context.cache<String, Any>().put("time-state", owner, 1024L * 1024)
            context.own(owner)
            active = owner
            owner.start(application)
        }
        @JvmStatic fun configure(values: Map<String, Any>) {
            val owner = active ?: return
            runCatching { owner.applyConfiguration(values) }.onFailure(owner.context::report)
        }
    }
    private fun findRootView(holder: Any): View? {
        (KavaReflector.readField(holder, "itemView") as? View)?.let { return it }
        return KavaReflector.readField(findRootField(holder.javaClass), holder) as? View
    }

    private fun findRootField(clazz: Class<*>): Field? {
        rootFieldCache.get(clazz)?.let { return it }
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val field = KavaReflector.declaredFields(current).firstOrNull {
                it.name == "itemView" || it.type == View::class.java
            }
            if (field != null) {
                rootFieldCache.put(clazz, field)
                return field
            }
            current = current.superclass
        }
        return null
    }

    private fun findTimeView(holder: Any): TextView? {
        timeFieldCache.get(holder.javaClass)?.let {
            return KavaReflector.readField(it, holder) as? TextView
        }
        if (unsupportedTimeHolders.contains(holder.javaClass)) return null
        var current: Class<*>? = holder.javaClass
        while (current != null && current != Any::class.java) {
            val field = KavaReflector.declaredFields(current).firstOrNull {
                it.name == "timeTV" && TextView::class.java.isAssignableFrom(it.type)
            }
            if (field != null) {
                timeFieldCache.put(holder.javaClass, field)
                return KavaReflector.readField(field, holder) as? TextView
            }
            current = current.superclass
        }
        unsupportedTimeHolders.add(holder.javaClass)
        return null
    }

    private fun resolveMessageCreateTime(source: Any?): Long? {
        return resolveMessageCreateTime(
            source,
            Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()),
            0
        )
    }

    private fun resolveMessageCreateTime(source: Any?, visited: MutableSet<Any>, depth: Int): Long? {
        if (source == null || depth > 4 || !visited.add(source)) return null
        nativeMessageCreateTime(source)?.let { return it }
        if (source is Array<*>) {
            source.forEach { resolveMessageCreateTime(it, visited, depth + 1)?.let { result -> return result } }
            return null
        }
        if (source is Collection<*>) {
            source.forEach { resolveMessageCreateTime(it, visited, depth + 1)?.let { result -> return result } }
            return null
        }
        val className = source.javaClass.name
        if (className.startsWith("java.") || className.startsWith("android.") || source is View) return null
        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            for (field in resolutionNestedFields(current)) {
                val value = KavaReflector.readField(field, source) ?: continue
                resolveMessageCreateTime(value, visited, depth + 1)?.let { return it }
            }
            current = current.superclass
        }
        return null
    }

    // Reuse only within this resolution; do not cache mutable message objects.
    private fun nativeMessageCreateTime(value: Any): Long? {
        if (!value.javaClass.name.startsWith("com.tencent.mm.storage.")) return null
        val createTime = messageCreateTime(value)
        return createTime.takeIf { it > 0L && messageId(value) > 0L }
    }

    private fun messageCreateTime(message: Any): Long {
        var owner: Class<*>? = message.javaClass
        while (owner != null && owner != Any::class.java) {
            val method = resolutionMethod(owner, "getCreateTime")
            if (method != null) {
                parseLong(KavaReflector.invoke(method, message))?.let { if (it > 0L) return it }
            }
            owner = owner.superclass
        }
        for (name in arrayOf("field_createTime", "createTime")) {
            parseLong(readResolutionField(message, name))?.let { if (it > 0L) return it }
        }
        return 0L
    }

    private fun messageId(message: Any): Long {
        var owner: Class<*>? = message.javaClass
        while (owner != null && owner != Any::class.java) {
            for (name in arrayOf("getMsgId", "getMsgID")) {
                val method = resolutionMethod(owner, name)
                if (method != null) {
                    parseLong(KavaReflector.invoke(method, message))?.let { if (it > 0L) return it }
                }
            }
            owner = owner.superclass
        }
        for (name in arrayOf("field_msgId", "msgId", "msgID")) {
            parseLong(readResolutionField(message, name))?.let { if (it > 0L) return it }
        }
        return 0L
    }

    private fun metadata(clazz: Class<*>): ResolutionMetadata =
        resolutionMetadata.getOrPut(clazz) { ResolutionMetadata() }

    private fun resolutionNestedFields(clazz: Class<*>): List<Field> = synchronized(resolutionMetadata) {
        val entry = metadata(clazz)
        entry.nestedFields ?: KavaReflector.declaredFields(clazz).filter { field ->
            !java.lang.reflect.Modifier.isStatic(field.modifiers) && !field.type.isPrimitive && !field.type.isArray &&
                field.type != String::class.java && !Number::class.java.isAssignableFrom(field.type)
        }.also { entry.nestedFields = it }
    }

    private fun resolutionMethod(clazz: Class<*>, name: String): Method? = synchronized(resolutionMetadata) {
        val entry = metadata(clazz)
        if (!entry.methods.containsKey(name)) entry.methods[name] = KavaReflector.findMethod(clazz, name)
        entry.methods[name]
    }

    private fun resolutionField(clazz: Class<*>, name: String): Field? = synchronized(resolutionMetadata) {
        val entry = metadata(clazz)
        if (!entry.fields.containsKey(name)) entry.fields[name] = KavaReflector.findDeclaredField(clazz, name)
        entry.fields[name]
    }

    private fun readResolutionField(receiver: Any, name: String): Any? {
        var current: Class<*>? = receiver.javaClass
        while (current != null && current != Any::class.java) {
            val field = resolutionField(current, name)
            if (field != null) return KavaReflector.readField(field, receiver)
            current = current.superclass
        }
        return null
    }

    private fun parseLong(value: Any?): Long? = when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull()
        else -> null
    }

}
/** 反射缓存有界：容量满即淘汰最久未用的类，关闭时整体清空。 */
internal class BoundedLruMap<K, V>(private val limit: Int) {
    private val entries = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > limit
    }

    @Synchronized fun get(key: K): V? = entries[key]

    @Synchronized fun put(key: K, value: V) {
        entries[key] = value
    }

    @Synchronized fun clear() {
        entries.clear()
    }
}

/** 不支持持有类的记录同样有界，避免随会话增长。 */
internal class BoundedLruSet<E>(private val limit: Int) {
    private val entries = object : LinkedHashMap<E, Boolean>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<E, Boolean>?): Boolean = size > limit
    }

    @Synchronized fun contains(value: E): Boolean = entries.containsKey(value)

    @Synchronized fun add(value: E) {
        entries[value] = true
    }

    @Synchronized fun clear() {
        entries.clear()
    }
}
