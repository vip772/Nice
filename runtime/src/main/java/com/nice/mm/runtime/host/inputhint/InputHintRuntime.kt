package com.nice.mm.runtime.host.inputhint

import android.app.Application
import android.content.ContentValues
import android.os.Looper
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.InputHintSettings as S
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.chatrecord.ChatMainQueue
import com.nice.mm.runtime.host.chatrecord.ChatRecordStore
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Exact ChatFooter-owned hint state. No global TextView hooks or tree scans. */
class InputHintRuntime private constructor(private val feature: FeatureContext) : DeferredCleanup {
    private data class Binding(var original: CharSequence?, var applied: CharSequence? = null, var revision: Long = -1)
    private val inputs = WeakHashMap<Any, Binding>()
    private val footers = WeakHashMap<View, View.OnLayoutChangeListener>()
    private val methods = HashMap<Class<*>, Pair<Method, Method>>()
    private var inputField: Field? = null
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private val main = ChatMainQueue(feature, ::active)
    private var statistics: OutgoingStatistics? = null
    private var writing = false
    private var revision = 0L
    private var rendered: CharSequence? = null
    private var expires = Long.MAX_VALUE
    private var snapshotDay = ""
    private var snapshot = InputHintStats()
    private data class Appearance(val template: String, val colors: Map<String, Pair<String, String>>)
    @Volatile private var appearance = appearance { feature.setting(it) }
    @Volatile private var requestedAppearance = appearance
    private val statsEnabled = feature.setting(S.STATISTICS)
    private fun configure(next: Appearance) {
        if (!active() || next == requestedAppearance) return
        requestedAppearance = next
        if (!main.post("appearance") {
            val latest = requestedAppearance
            if (latest != appearance) { appearance = latest; invalidate() }
        }) requestedAppearance = appearance // A refused update remains retryable by the next config event.
    }
    private fun active() = !closed && feature.isActive
    private fun start(application: Application, store: ChatRecordStore?) {
        feature.cache<String, Any>(this).put("state", this, S.STATE_BYTES)
        val loader = application.classLoader
        val footer = Class.forName(FOOTER, false, loader)
        if (feature.hostProfile() == HostProfile.V8080_3220) {
            inputField = footer.getDeclaredField("m").apply {
                check(!Modifier.isStatic(modifiers) && type.name == "nu5.i")
                isAccessible = true
            }
        }
        val attached = footer.getDeclaredMethod("onAttachedToWindow").apply { isAccessible = true }
        val hint = footer.getDeclaredMethod("setHint", CharSequence::class.java).apply { isAccessible = true }
        check(attached.returnType == Void.TYPE && hint.returnType == Void.TYPE)
        feature.after(attached) { bind(it.receiver()) }
        feature.after(hint) { call ->
            if (!writing) {
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    call.receiver()?.let { footer -> findInput(footer)?.let { input ->
                        inputs[input]?.let { binding -> binding.original = read(input); binding.applied = null }
                    } }
                }
                bind(call.receiver())
            }
        }
        val recovery = com.nice.mm.runtime.host.floating.FloatingFooterRecovery(feature, application,
            footer, Class.forName("androidx.recyclerview.widget.RecyclerView", false, loader), { bind(it) })
        feature.own(recovery)
        recovery.start()
        if (store != null) {
            statistics = OutgoingStatistics(feature, store) { day, stats ->
                main.post("statistics") {
                    if (snapshotDay != day || snapshot != stats) {
                        snapshotDay = day; snapshot = stats; invalidate()
                    }
                }
            }
            for (owner in listOf("com.tencent.wcdb.database.SQLiteDatabase", "com.tencent.wcdb.compat.SQLiteDatabase", "android.database.sqlite.SQLiteDatabase")) {
                val type = Class.forName(owner, false, loader)
                for ((name, args) in listOf(
                    "insertWithOnConflict" to arrayOf(String::class.java, String::class.java, ContentValues::class.java, Int::class.javaPrimitiveType!!),
                    "updateWithOnConflict" to arrayOf(String::class.java, ContentValues::class.java, String::class.java, Array<String>::class.java, Int::class.javaPrimitiveType!!),
                    "delete" to arrayOf(String::class.java, String::class.java, Array<String>::class.java),
                )) feature.after(type.getDeclaredMethod(name, *args)) { call ->
                    try { statistics?.changed(call) } catch (failure: Exception) { feature.report(failure) }
                }
            }
            statistics?.request()
        }
    }
    private fun bind(value: Any?, retry: Boolean = true) {
        if (!active() || writing || value !is View || value.javaClass.name != FOOTER) return
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val ref = WeakReference(value)
            main.post("footer") { ref.get()?.let { bind(it) } }
            return
        }
        try {
            if (!footers.containsKey(value)) {
                if (footers.size >= MAX_FOOTERS) return
                val listener = View.OnLayoutChangeListener { changed, _, _, _, _, _, _, _, _ -> bind(changed, false) }
                footers[value] = listener
                value.addOnLayoutChangeListener(listener)
            }
            findInput(value)?.let(::bindInput)
            if (retry) {
                val ref = WeakReference(value)
                main.post("footer-" + System.identityHashCode(value)) {
                    ref.get()?.takeIf { it.isAttachedToWindow }?.let { bind(it, false) }
                }
            }
        } catch (failure: Exception) { feature.report(failure) }
    }
    private fun findInput(footer: Any): Any? {
        inputField?.let { return it.get(footer) }
        var type: Class<*>? = footer.javaClass
        var best: Field? = null; var bestScore = 0
        while (type != null && type != Any::class.java) {
            for (field in type.declaredFields) {
                if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive) continue
                field.isAccessible = true
                val candidate = field.get(footer) ?: continue
                val clazz = candidate.javaClass
                fun has(name: String) = runCatching { HostReflection.findMethod(clazz, name) }.isSuccess
                val score = (if (has("getText")) 3 else 0) + (if (has("clearComposingText")) 2 else 0) +
                    (if (has("getSimilarPasteSeqStr")) 2 else 0) + (if (has("getPasterContent")) 1 else 0) + (if (candidate is View) 1 else 0)
                if (score > bestScore) { best = field; bestScore = score }
            }
            type = type.superclass
        }
        if (bestScore >= 3) inputField = best
        return inputField?.get(footer)
    }
    private fun bindInput(input: Any) {
        if (System.currentTimeMillis() >= expires) { rendered = null; expires = Long.MAX_VALUE; revision++; statistics?.request() }
        if (input !is TextView && !methods.containsKey(input.javaClass)) {
            if (methods.size >= 16) return
            methods[input.javaClass] = HostReflection.findMethod(input.javaClass, "getHint") to
                HostReflection.findMethod(input.javaClass, "setHint", CharSequence::class.java)
        }
        val current = read(input)
        if ((current?.length ?: 0) > S.MAX_TEMPLATE) return
        val binding = inputs[input] ?: run {
            if (inputs.size >= MAX_INPUTS) return
            Binding(current).also { inputs[input] = it }
        }
        if (binding.revision == revision && binding.applied != null && sameStyled(current, binding.applied)) return
        apply(input, binding)
    }
    private fun invalidate() {
        if (!active()) return
        rendered = null; revision++
        inputs.toList().forEach { (input, binding) ->
            if ((input as? View)?.isAttachedToWindow != false) runCatching { apply(input, binding) }.onFailure(feature::report)
        }
    }
    private fun apply(input: Any, binding: Binding) {
        if (!active()) return
        val hint = rendered ?: run {
            val today = InputHintModel.dayKey(System.currentTimeMillis())
            val stats = if (statsEnabled && snapshotDay == today) snapshot else InputHintStats()
            if (statsEnabled && snapshotDay != today) statistics?.request()
            expires = if (statsEnabled) java.util.Calendar.getInstance().apply {
                add(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis else Long.MAX_VALUE
            InputHintModel.renderTemplateSpanned(appearance.template, stats, appearance.colors).also { rendered = it }
        }
        val current = read(input)
        if (binding.applied == null || !sameStyled(current, binding.applied)) binding.original = current
        binding.applied = hint; binding.revision = revision
        if (!sameStyled(current, hint)) write(input, hint)
    }
    private fun read(input: Any): CharSequence? = if (input is TextView) input.hint else
        methods[input.javaClass]?.first?.let { HostReflection.invoke(it, input) as? CharSequence }
    private fun write(input: Any, hint: CharSequence?) {
        writing = true
        try {
            if (input is TextView) input.hint = hint
            else methods[input.javaClass]?.second?.let { HostReflection.invoke(it, input, hint) }
        } finally { writing = false }
    }
    override fun close() {
        closed = true
        if (current.get() === this) current.clear()
        main.stop(); statistics?.close()
        if (!cleaned) main.cleanup {
            var failure: Throwable? = null
            footers.toList().forEach { (view, listener) ->
                try { view.removeOnLayoutChangeListener(listener); footers.remove(view) }
                catch (error: Throwable) { failure = failure ?: error }
            }
            inputs.toList().forEach { (input, binding) ->
                try {
                    if (binding.applied != null && sameStyled(read(input), binding.applied)) write(input, binding.original)
                    inputs.remove(input)
                } catch (error: Throwable) { failure = failure ?: error }
            }
            if (failure != null) throw IllegalStateException("Input hint cleanup incomplete", failure)
            methods.clear(); inputField = null; rendered = null; cleaned = true
        }
    }
    override fun cleanupComplete() = cleaned && main.idle() && statistics?.idle() != false
    companion object {
        private const val FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
        private const val MAX_FOOTERS = 16
        private const val MAX_INPUTS = 64
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            // Resolve cold database dependencies before owning any UI state that needs deferred
            // main-thread cleanup. A readiness miss can then roll back completely into WAITING.
            val store = if (feature.setting(S.STATISTICS)) ChatRecordStore(feature, application.classLoader) else null
            val runtime = InputHintRuntime(feature)
            feature.own(runtime)
            runtime.start(application, store)
            current = WeakReference(runtime)
        }
        @Volatile private var current = WeakReference<InputHintRuntime>(null)
        @JvmStatic fun configure(values: Map<String, Any>) {
            current.get()?.takeIf { it.active() }?.configure(appearance { key -> values[key.id()] ?: key.defaultValue() })
        }
        private fun appearance(value: (com.nice.mm.core.config.SettingKey<*>) -> Any): Appearance = Appearance(
            value(S.TEMPLATE) as String,
            S.VARIABLES.mapIndexed { i, name ->
                ("\${" + name + "}") to (value(S.COLORS[i * 2]) as String to value(S.COLORS[i * 2 + 1]) as String)
            }.toMap())
        internal fun sameStyled(a: CharSequence?, b: CharSequence?): Boolean {
            if (a === b) return true
            if (!TextUtils.equals(a, b)) return false
            val sa = a as? Spanned; val sb = b as? Spanned
            val left = sa?.getSpans(0, sa.length, Any::class.java).orEmpty()
            val right = sb?.getSpans(0, sb.length, Any::class.java).orEmpty()
            if (left.size != right.size) return false
            val used = BooleanArray(right.size)
            return left.all { span ->
                val match = right.indices.firstOrNull { i ->
                    val other = right[i]
                    !used[i] && span.javaClass == other.javaClass && (span === other || span == other ||
                        span is ForegroundColorSpan && other is ForegroundColorSpan && span.foregroundColor == other.foregroundColor) &&
                        sa!!.getSpanStart(span) == sb!!.getSpanStart(other) && sa.getSpanEnd(span) == sb.getSpanEnd(other) && sa.getSpanFlags(span) == sb.getSpanFlags(other)
                } ?: return@all false
                used[match] = true; true
            }
        }
    }
}
