package com.nice.mm.runtime.host.textcolor

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.os.Looper
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.feature.MessageTextColorSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.chat.ChatBindingContract
import com.nice.mm.runtime.host.message.KavaReflector
import com.nice.mm.runtime.host.message.MessageTargets
import com.nice.mm.runtime.host.message.MessageConcurrentMap
import com.nice.mm.runtime.host.message.messageConcurrentSet
import com.nice.mm.runtime.host.swipe.WeChatMessage
import com.nice.mm.runtime.host.monet.MonetServices
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

/** Native message renderer with Nice-owned hooks, bounded state and compare-and-restore cleanup. */
class MessageTextColorRuntime private constructor(
    private val context: FeatureContext,
    private val application: Application,
    private val resources: TextColorResources
) : DeferredCleanup {
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private fun active() = !closed && context.isActive()
    private val bindingContract = if (context.hostProfile() == HostProfile.V8080_3220)
        ChatBindingContract(application.classLoader) else null
    private val appliedViews = Collections.synchronizedMap(TextColorWeakMap<View, AppliedTextState>(256))
    private val itemMethodCache = MessageConcurrentMap<Class<*>, Method>()
    private val itemListFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderRootFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val appliedBindingStates =
        Collections.synchronizedMap(TextColorWeakMap<View, AppliedBindingState>(128))
    private val nativeMessageCache =
        Collections.synchronizedMap(TextColorWeakMap<Any, WeakReference<Any>>(128))
    private val neatViewClassCache = MessageConcurrentMap<Class<*>, Boolean>()
    private val neatMethodCache = MessageConcurrentMap<String, Method>()
    private val neatMethodMissCache = messageConcurrentSet<String>()
    private val neatFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val neatFieldMissCache = messageConcurrentSet<Class<*>>()
    // Positive and absent zero-argument getters/fields resolve once per native class/generation.
    private val nativeAccess = HashMap<Class<*>, NativeAccess>()
    private class NativeAccess(type: Class<*>) {
        private val methods = HashMap<String, Method?>()
        private val fields = HashMap<String, Field?>()
        init {
            for (name in NATIVE_GETTERS) methods[name] = KavaReflector.findMethod(type, name)
            for (name in NATIVE_FIELDS) fields[name] = KavaReflector.findFieldRecursive(type, name)
        }
        fun getter(source: Any, name: String) = KavaReflector.invoke(methods[name], source)
        fun field(source: Any, name: String) = KavaReflector.readField(fields[name], source)
    }
    private fun access(source: Any): NativeAccess = nativeAccess[source.javaClass] ?: run {
        if (nativeAccess.size >= 64) throw java.util.concurrent.RejectedExecutionException("Text colour native metadata capacity")
        NativeAccess(source.javaClass).also { nativeAccess[source.javaClass] = it }
    }
    private val messageBodyViewId by lazy {
        application.resources.getIdentifier(MESSAGE_BODY_VIEW_RESOURCE, "id", HOST_PACKAGE)
    }
    private val voipTextViewId by lazy {
        application.resources.getIdentifier(VOIP_TEXT_VIEW_RESOURCE, "id", HOST_PACKAGE)
    }
    private val chatRecordTextViewIds by lazy {
        CHAT_RECORD_TEXT_VIEW_RESOURCES.mapNotNull { name ->
            application.resources.getIdentifier(name, "id", HOST_PACKAGE)
                .takeIf { it != 0 }
        }
    }
    private fun start() {
        // Resolve resource names on the installation worker, never on the first scroll bind.
        messageBodyViewId; voipTextViewId; chatRecordTextViewIds
        hostDarkModeMethod
        val targets = MessageTargets(context, application.classLoader)
        val chatAdapter = targets.adapter()
        for (method in targets.binds()) {
            context.after(method) { call ->
                // F0 is inherited by non-chat lists as well. Only the 3180 chat adapter owns this renderer.
                if (active() && Looper.myLooper() == Looper.getMainLooper() && chatAdapter.isInstance(call.receiver())) {
                    runCatching { applyTextColor(call) }.onFailure(context::report)
                }
            }
        }
    }

    private fun applyTextColor(call: FeatureInvocation) {
        if (!active() || call.argumentCount() < 2) return
        val holder = call.argument(0) ?: return
        val position = call.argument(1) as? Int ?: return
        val root = findRootView(holder) ?: return
        if (!isEnabled()) {
            clearBinding(root)
            return
        }

        val adapter = call.receiver() ?: run {
            clearBinding(root)
            return
        }
        val item = adapterItem(adapter, position) ?: run {
            clearBinding(root)
            return
        }
        val nativeMessage = resolveNativeMessage(item) ?: run {
            clearBinding(root)
            return
        }
        val isSend = parseInt(readMessageValue(nativeMessage, "getIsSend", "field_isSend", "isSend")) ?: 0
        val spec = colorSpec(outgoing = isSend == 1, darkMode = isDarkMode(root.context)) ?: run {
            clearBinding(root)
            return
        }
        val msgId = messageId(nativeMessage)
        val message = messageFromNative(nativeMessage, root, msgId, isSend) ?: run {
            clearBinding(root)
            return
        }
        val overrideMessageSpans = message.isQuote() || message.isNote() ||
            (message.isText() && message.bodyContent().let { it.contains('#') || it.contains('＃') })
        val messageKey = if (msgId > 0L) {
            msgId
        } else {
            (position.toLong() shl 32) xor System.identityHashCode(nativeMessage).toLong()
        }
        val previous = synchronized(appliedBindingStates) { appliedBindingStates[root] }
        if (previous?.messageKey == messageKey &&
            previous.spec == spec &&
            previous.overrideSpanColors == overrideMessageSpans &&
            isBindingApplied(previous)
        ) {
            return
        }
        clearBinding(root)
        val targets = resolveMessageTextTargets(root, message)
        if (targets.isEmpty()) return
        synchronized(appliedBindingStates) {
            if (!appliedBindingStates.containsKey(root) && appliedBindingStates.size >= 128) return
        }
        synchronized(appliedViews) { if (appliedViews.size + targets.size > 256) return }
        // Bound retained state-list arrays before taking ownership; reject before any colour write.
        if (targets.any { !resources.accepts(it.textView.textColors) ||
                !resources.accepts(it.textView.linkTextColors) }) return
        synchronized(appliedBindingStates) {
            appliedBindingStates[root] = AppliedBindingState(
                messageKey = messageKey,
                spec = spec,
                overrideSpanColors = overrideMessageSpans,
                targetViews = targets.map { WeakReference(it.view) }
            )
        }
        targets.forEach { target ->
            applyColorSpec(target, spec, overrideMessageSpans || hasClickableSpan(target))
        }
    }

    private fun isBindingApplied(state: AppliedBindingState): Boolean {
        return state.targetViews.isNotEmpty() && state.targetViews.all { reference ->
            reference.get()?.let { view ->
                val applied = synchronized(appliedViews) { appliedViews[view] }
                val text = applied?.textView?.get()
                // The native bind can rewrite the text in place while retaining Nice's tags.
                applied != null && applied.complete && view.getTag(TAG_APPLIED) == true &&
                    text != null && targetTextView(view) === text &&
                    text.currentTextColor == applied.appliedColor && text.paint.linkColor == applied.appliedColor &&
                    (applied.appliedShader == null || text.paint.shader === applied.appliedShader)
            } == true
        }
    }

    private fun resolveMessageTextTargets(root: View, message: WeChatMessage): List<TextTarget> {
        val scan = TargetScan()
        if (message.isVoip()) return voipTextTargets(root)
        if (isChatRecord(message)) return chatRecordTextTargets(root)
        val target = boundMessageBodyTarget(root, message)
            ?: originalMessageTextTarget(root, message, scan)
            ?: findMessageTextTarget(root, messageTextCandidates(message), scan)
            ?: visibleMessageTextTarget(root, message, scan)
        return target?.let(::listOf).orEmpty()
    }

    private fun isChatRecord(message: WeChatMessage): Boolean {
        return message.isApp() && message.appMsgType() == CHAT_RECORD_APP_MSG_TYPE
    }

    private fun chatRecordTextTargets(root: View): List<TextTarget> {
        return chatRecordTextViewIds.mapNotNull { id ->
            val view = root.findViewById<View>(id) ?: return@mapNotNull null
            if (view.visibility != View.VISIBLE) return@mapNotNull null
            val textView = targetTextView(view) ?: return@mapNotNull null
            TextTarget(view, textView)
        }.distinctBy { it.view }
    }

    private fun voipTextTargets(root: View): List<TextTarget> {
        val id = voipTextViewId.takeIf { it != 0 } ?: return emptyList()
        val view = root.findViewById<View>(id) ?: return emptyList()
        if (view.visibility != View.VISIBLE) return emptyList()
        val textView = targetTextView(view) ?: return emptyList()
        if (renderedText(view, textView).isBlank()) return emptyList()
        return listOf(TextTarget(view, textView))
    }

    private fun hasClickableSpan(target: TextTarget): Boolean {
        val text = renderedText(target.view, target.textView) as? Spanned ?: return false
        if (text.isEmpty()) return false
        return text.getSpans(0, text.length, ClickableSpan::class.java).isNotEmpty()
    }

    private fun renderedText(view: View, textView: TextView): CharSequence {
        if (isMessageNeatTextView(view)) {
            invokeNeatMethod(view, "a")
                ?.let { it as? CharSequence }
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
            readNeatTextField(view)
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }
        return textView.text
    }

    private fun originalMessageTextTarget(root: View, message: WeChatMessage, scan: TargetScan): TextTarget? {
        if (!message.isText()) return null
        val body = message.bodyContent().takeIf { it.isNotBlank() } ?: return null
        return findOriginalMessageTextTarget(root, body, scan)
    }

    private fun clearBinding(root: View) {
        val state = synchronized(appliedBindingStates) { appliedBindingStates[root] } ?: return
        var failure: Throwable? = null
        state.targetViews.forEach { reference ->
            try { reference.get()?.let(::clearAppliedTextView) }
            catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
        synchronized(appliedBindingStates) { appliedBindingStates.remove(root) }
    }

    private fun clearAppliedTextView(view: View) {
        val state = synchronized(appliedViews) { appliedViews[view] } ?: return
        val textView = state.textView.get()
        // A recycled Neat wrapper may now wrap a different native text node.
        // Restore the exact captured node, never write through to its replacement.
        val restoreView = if (textView != null && view !== textView && targetTextView(view) !== textView)
            textView else view
        if (textView != null) {
            if (!state.shaderRestored) {
                if (state.appliedShader != null && textView.paint.shader === state.appliedShader)
                    textView.paint.shader = state.originalShader
                state.shaderRestored = true
            }
            if (!state.colorRestored) {
                if (textView.currentTextColor == state.appliedColor)
                    setTargetTextColors(restoreView, textView, state.originalTextColors)
                state.colorRestored = true
            }
            if (!state.linkRestored) {
                if (textView.paint.linkColor == state.appliedColor)
                    setTargetLinkTextColors(restoreView, textView, state.originalLinkTextColors, state.originalLinkColor)
                state.linkRestored = true
            }
        }
        state.callbackKey?.let { resources.cancel(it) }
        view.setTag(TAG_APPLIED, null)
        view.setTag(TAG_ORIGINAL, null)
        view.setTag(TAG_VALUE, null)
        MonetUiTheme.protectForeground(view, state.originalViewProtection)
        if (textView != null && textView !== view)
            MonetUiTheme.protectForeground(textView, state.originalTextProtection)
        view.invalidate()
        MonetServices.refreshForeground(view)
        if (textView != null && textView !== view) MonetServices.refreshForeground(textView)
        synchronized(appliedViews) { appliedViews.remove(view) }
    }

    private fun applyColorSpec(target: TextTarget, spec: ColorSpec, overrideSpanColors: Boolean) {
        val view = target.view
        val textView = target.textView
        // Hand back only Monet's temporary text/link baseline before capturing source state.
        try {
            com.nice.mm.runtime.host.bubble.BubbleTextHandoff.yield(view)
            if (textView !== view) com.nice.mm.runtime.host.bubble.BubbleTextHandoff.yield(textView)
            MonetServices.releaseForeground(view)
            if (textView !== view) MonetServices.releaseForeground(textView)
        } catch (failure: Throwable) {
            MonetServices.refreshForeground(view)
            if (textView !== view) MonetServices.refreshForeground(textView)
            throw failure
        }
        val colors = textView.textColors
        val linkColors = textView.linkTextColors
        if (!resources.accepts(colors) || !resources.accepts(linkColors)) {
            MonetServices.refreshForeground(view)
            if (textView !== view) MonetServices.refreshForeground(textView)
            return
        }
        val viewProtected = MonetUiTheme.isForegroundProtected(view)
        val state = AppliedTextState(
            textView = WeakReference(textView),
            originalTextColors = colors,
            originalLinkTextColors = linkColors,
            originalLinkColor = textView.paint.linkColor,
            originalShader = textView.paint.shader,
            appliedColor = spec.startColor,
            originalViewProtection = viewProtected,
            originalTextProtection = if (view === textView) viewProtected else MonetUiTheme.isForegroundProtected(textView)
        )
        synchronized(appliedViews) { appliedViews[view] = state }
        MonetUiTheme.protectForeground(view, true)
        if (textView !== view) MonetUiTheme.protectForeground(textView, true)
        view.setTag(TAG_APPLIED, true)
        view.setTag(TAG_ORIGINAL, state)
        view.setTag(TAG_VALUE, spec.startColor)
        setTargetTextColor(view, textView, spec.startColor)
        setTargetLinkTextColor(view, textView, spec.startColor)
        if (spec.isGradient || overrideSpanColors) {
            updateTextShader(view, textView, spec, state)
        }
        state.complete = true
    }

    private fun updateTextShader(
        view: View,
        textView: TextView,
        spec: ColorSpec,
        state: AppliedTextState
    ) {
        val width = textView.paint.measureText(textView.text?.toString().orEmpty())
            .coerceAtLeast(view.width.toFloat())
        if (width <= 0f) {
            if (!state.shaderUpdatePosted && state.shaderRetryCount < MAX_SHADER_RETRIES) {
                state.shaderUpdatePosted = true
                val weakView = WeakReference(view)
                val weakText = WeakReference(textView)
                val key = state.callbackKey ?: "shader-${nextCallback++}".also { state.callbackKey = it }
                if (!resources.post(key) {
                    state.shaderUpdatePosted = false
                    val currentView = weakView.get()
                    val currentText = weakText.get()
                    if (active() && currentView != null && currentText != null &&
                        currentView.getTag(TAG_ORIGINAL) === state) {
                        state.shaderRetryCount++
                        updateTextShader(currentView, currentText, spec, state)
                    }
                }) state.shaderUpdatePosted = false
            }
            return
        }
        val shader = LinearGradient(
            0f,
            0f,
            width,
            0f,
            spec.startColor,
            spec.endColor,
            Shader.TileMode.CLAMP
        )
        state.appliedShader = shader
        textView.paint.shader = shader
        textView.invalidate()
        if (view !== textView) view.invalidate()
    }

    private val lightLeft = parseColorSpec(context.setting(S.LEFT_LIGHT))
    private val lightRight = parseColorSpec(context.setting(S.RIGHT_LIGHT))
    private val darkLeft = parseColorSpec(context.setting(S.LEFT_DARK))
    private val darkRight = parseColorSpec(context.setting(S.RIGHT_DARK))
    private fun colorSpec(outgoing: Boolean, darkMode: Boolean): ColorSpec? = when {
        outgoing && darkMode -> darkRight
        outgoing -> lightRight
        darkMode -> darkLeft
        else -> lightLeft
    }
    private fun parseColorSpec(value: String): ColorSpec? {
        val cleaned = S.cleanColorSpec(value)
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(',').take(2)
        val start = parseColor(parts.firstOrNull().orEmpty()) ?: return null
        val end = parseColor(parts.getOrNull(1).orEmpty()) ?: start
        return ColorSpec(start, end)
    }

    private fun parseColor(value: String): Int? {
        val cleaned = S.cleanColor(value)
        if (cleaned.isEmpty()) return null
        return runCatching { Color.parseColor(cleaned) }.getOrNull()
    }

    private fun findOriginalMessageTextTarget(root: View, body: String, scan: TargetScan): TextTarget? {
        val targets = originalMessageTextTargets(body)
        if (targets.isEmpty()) return null
        val matches = ArrayList<TextTarget>()
        collectOriginalMessageTextTargets(root, targets, exact = true, matches, scan)
        if (matches.isEmpty()) {
            collectOriginalMessageTextTargets(root, targets, exact = false, matches, scan)
        }
        return matches.sortedWith(
            compareBy<TextTarget> { legacyNormalizeText(neatText(it.view, it.textView)).length }
                .thenByDescending { it.textView.textSize }
        ).firstOrNull()
    }

    private fun boundMessageBodyTarget(root: View, message: WeChatMessage): TextTarget? {
        if (!message.isText() && !message.isQuote() && !message.isNote() && !message.isVoice()) {
            return null
        }
        val id = messageBodyViewId.takeIf { it != 0 } ?: return null
        val view = root.findViewById<View>(id) ?: return null
        val textView = targetTextView(view) ?: return null
        return TextTarget(view, textView)
    }

    private fun originalMessageTextTargets(body: String): List<String> {
        val normalized = legacyNormalizeText(body)
        if (normalized.isEmpty()) return emptyList()
        val targets = LinkedHashSet<String>()
        targets += normalized
        val groupPrefixEnd = normalized.indexOf(":\n")
        if (groupPrefixEnd > 0 && groupPrefixEnd + 2 < normalized.length) {
            targets += legacyNormalizeText(normalized.substring(groupPrefixEnd + 2))
        }
        return targets.filter { it.isNotBlank() }
    }

    private fun collectOriginalMessageTextTargets(
        view: View,
        targets: List<String>,
        exact: Boolean,
        out: MutableList<TextTarget>,
        scan: TargetScan,
        depth: Int = 0
    ) {
        scan.visit(depth)
        val textView = targetTextView(view)
        if (textView != null) {
            val text = legacyNormalizeText(neatText(view, textView))
            if (text.isNotEmpty() && targets.any { target ->
                    if (exact) text == target else legacyTextContainsMessage(text, target)
                }
            ) {
                out += TextTarget(view, textView)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectOriginalMessageTextTargets(view.getChildAt(i), targets, exact, out, scan, depth + 1)
            }
        }
    }

    private fun findMessageTextTarget(root: View, candidates: List<TextCandidate>, scan: TargetScan): TextTarget? {
        if (candidates.isEmpty()) return null
        val matches = ArrayList<TextMatch>()
        collectMessageTextTargets(root, candidates, exact = true, matches, scan)
        if (matches.isEmpty()) {
            collectMessageTextTargets(root, candidates, exact = false, matches, scan)
        }
        return matches.sortedWith(
            compareBy<TextMatch> { it.candidate.priority }
                .thenBy { if (it.exact) 0 else 1 }
                .thenBy { normalizeText(neatText(it.target.view, it.target.textView)).length }
                .thenByDescending { it.target.textView.textSize }
        ).firstOrNull()?.target
    }

    private fun visibleMessageTextTarget(root: View, message: WeChatMessage, scan: TargetScan): TextTarget? {
        if (!message.isText()) return null
        val matches = ArrayList<TextTarget>()
        collectVisibleMessageTextTargets(root, matches, scan)
        return matches.sortedWith(
            compareByDescending<TextTarget> { visibleTargetScore(root, it) }
                .thenBy { normalizeText(neatText(it.view, it.textView)).length }
        ).firstOrNull()
    }

    private fun targetTextView(view: View): TextView? {
        if (isMessageNeatTextView(view)) {
            return invokeNeatMethod(view, "getWrappedTextView") as? TextView
                ?: view as? TextView
        }
        return view as? TextView
    }

    private fun isMessageNeatTextView(view: View): Boolean {
        val clazz = view.javaClass
        neatViewClassCache[clazz]?.let { return it }
        var current: Class<*>? = clazz
        var result = false
        while (current != null && current != Any::class.java) {
            val name = current.name
            if (name == "com.tencent.mm.ui.widget.MMNeat7extView" ||
                name == "com.tencent.neattextview.textview.view.NeatTextView" ||
                name.contains("NeatTextView")
            ) {
                result = true
                break
            }
            current = current.superclass
        }
        neatViewClassCache.putIfAbsentIfAvailable(clazz, result)
        return result
    }

    private fun collectMessageTextTargets(
        view: View,
        candidates: List<TextCandidate>,
        exact: Boolean,
        out: MutableList<TextMatch>,
        scan: TargetScan,
        depth: Int = 0
    ) {
        scan.visit(depth)
        val textView = targetTextView(view)
        if (textView != null) {
            val text = normalizeText(neatText(view, textView))
            if (text.isNotEmpty()) {
                val candidate = candidates.firstOrNull { candidate ->
                    if (exact) {
                        textMatchesMessage(text, candidate.text)
                    } else {
                        textContainsMessage(text, candidate.text)
                    }
                }
                if (candidate != null) {
                    out += TextMatch(TextTarget(view, textView), candidate, exact)
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectMessageTextTargets(view.getChildAt(i), candidates, exact, out, scan, depth + 1)
            }
        }
    }

    private class TargetScan {
        private var visits = 0
        fun visit(depth: Int) {
            if (depth > 32 || ++visits > 512)
                throw java.util.concurrent.RejectedExecutionException("Text colour row scan capacity")
        }
    }
    private fun collectVisibleMessageTextTargets(view: View, out: MutableList<TextTarget>, scan: TargetScan, depth: Int = 0) {
        scan.visit(depth)
        val textView = if (isMessageNeatTextView(view)) targetTextView(view) else null
        if (textView != null) {
            val text = normalizeText(neatText(view, textView))
            if (isVisibleMessageBodyText(text, textView)) {
                out += TextTarget(view, textView)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectVisibleMessageTextTargets(view.getChildAt(i), out, scan, depth + 1)
            }
        }
    }

    private fun isVisibleMessageBodyText(text: String, textView: TextView): Boolean {
        if (text.isBlank()) return false
        if (text.length > 1200) return false
        if (text.matches(CHAT_PATTERN_0)) return false
        if (text == "已读" || text == "未读") return false
        val width = textView.width.takeIf { it > 0 } ?: textView.measuredWidth
        val height = textView.height.takeIf { it > 0 } ?: textView.measuredHeight
        if (width <= 0 || height <= 0) return false
        if (height < dp(textView, 12f)) return false
        return true
    }

    private fun visibleTargetScore(root: View, target: TextTarget): Int {
        val view = target.view
        val textView = target.textView
        val width = view.width.takeIf { it > 0 } ?: textView.width.takeIf { it > 0 } ?: textView.measuredWidth
        val height = view.height.takeIf { it > 0 } ?: textView.height.takeIf { it > 0 } ?: textView.measuredHeight
        var score = width.coerceAtLeast(0) * height.coerceAtLeast(0)
        if (view.background != null || textView.background != null) score += 100_000
        if (textView.textSize >= dp(textView, 13f)) score += 20_000
        val location = IntArray(2)
        val rootLocation = IntArray(2)
        view.getLocationOnScreen(location)
        root.getLocationOnScreen(rootLocation)
        if (location[1] >= rootLocation[1]) score += 5_000
        return score
    }

    private fun neatText(view: View, textView: TextView): String {
        if (isMessageNeatTextView(view)) {
            invokeNeatMethod(view, "a")
                ?.let { it as? CharSequence }
                ?.toString()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
            readNeatTextField(view)
                ?.toString()
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        view.contentDescription
            ?.toString()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return textView.text?.toString().orEmpty()
    }

    private fun invokeNeatMethod(view: View, name: String, vararg args: Any?): Any? {
        val key = "${view.javaClass.name}#$name"
        val method = neatMethodCache[key] ?: run {
            if (neatMethodMissCache.contains(key)) return null
            KavaReflector.findCompatibleMethod(view.javaClass, name, *args)?.also {
                neatMethodCache.putIfAbsentIfAvailable(key, it)
            } ?: run {
                neatMethodMissCache.add(key)
                return null
            }
        }
        return if (name == "setTextColor" || name == "setLinkTextColor")
            KavaReflector.invokeOrThrow(method, view, *args)
        else KavaReflector.invoke(method, view, *args)
    }

    private fun readNeatTextField(view: View): CharSequence? {
        val clazz = view.javaClass
        val field = neatFieldCache[clazz] ?: run {
            if (neatFieldMissCache.contains(clazz)) return null
            KavaReflector.findFieldRecursive(clazz, "x")?.also {
                neatFieldCache.putIfAbsentIfAvailable(clazz, it)
            } ?: run {
                neatFieldMissCache.add(clazz)
                return null
            }
        }
        return KavaReflector.readField(field, view) as? CharSequence
    }

    private fun messageTextCandidates(message: WeChatMessage): List<TextCandidate> {
        if (!message.isText() && !message.isQuote() && !message.isNote()) return emptyList()
        val rawTexts = ArrayList<Pair<Int, String>>()
        if (message.isText()) {
            addRawText(rawTexts, priority = 0, value = message.bodyContent())
        }
        if (message.isQuote()) {
            val raw = message.bodyContent()
            val quote = message.getQuoteMsg()
            addRawText(rawTexts, priority = 0, value = quote?.title)
            addRawText(rawTexts, priority = 0, value = WeChatMessage.xmlTag(raw, "title"))
        }
        if (message.isNote()) {
            addRawText(
                rawTexts,
                priority = 0,
                value = WeChatMessage.xmlTag(message.bodyContent(), "title")
            )
        }
        val targets = LinkedHashMap<String, Int>()
        for ((priority, rawText) in rawTexts) {
            for (target in messageTextTargets(rawText)) {
                val oldPriority = targets[target]
                if (oldPriority == null || priority < oldPriority) {
                    targets[target] = priority
                }
            }
        }
        return targets.entries
            .sortedWith(compareBy<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length })
            .map { TextCandidate(it.key, it.value) }
    }

    private fun addRawText(out: MutableList<Pair<Int, String>>, priority: Int, value: String?) {
        value?.takeIf { it.isNotBlank() }?.let { out += priority to it }
    }

    private fun messageTextTargets(body: String?): List<String> {
        if (body.isNullOrBlank()) return emptyList()
        val targets = LinkedHashSet<String>()
        addMessageTextTarget(targets, decodeMessageText(body))
        return targets.filter { it.isNotBlank() }
    }

    private fun addMessageTextTarget(targets: MutableSet<String>, value: String) {
        val normalized = normalizeText(value)
        if (normalized.isEmpty()) return
        addNormalizedTarget(targets, normalized)
        val visible = stripMarkupText(normalized)
        if (visible != normalized) {
            addNormalizedTarget(targets, visible)
        }
    }

    private fun addNormalizedTarget(targets: MutableSet<String>, value: String) {
        val normalized = normalizeText(value)
        if (normalized.isEmpty()) return
        targets += normalized
        val groupPrefixEnd = normalized.indexOf(":\n")
        if (groupPrefixEnd > 0 && groupPrefixEnd + 2 < normalized.length) {
            targets += normalizeText(normalized.substring(groupPrefixEnd + 2))
        }
    }

    private fun stripMarkupText(value: String): String {
        return normalizeText(
            value
                .replace(CHAT_PATTERN_1, "")
                .replace(CHAT_PATTERN_2, "")
        )
    }

    private fun legacyTextContainsMessage(text: String, target: String): Boolean {
        if (target.length < 2) return false
        if (text.length > target.length * 3 + 12) return false
        return text.contains(target)
    }

    private fun textContainsMessage(text: String, target: String): Boolean {
        if (target.length < 2) return false
        if (text.length > target.length * 3 + 12) return false
        if (text.contains(target)) return true
        return hashTopicComparable(text, target) { left, right ->
            right.length >= 2 && left.length <= right.length * 3 + 12 && left.contains(right)
        }
    }

    private fun textMatchesMessage(text: String, target: String): Boolean {
        if (text == target) return true
        return hashTopicComparable(text, target) { left, right -> left == right }
    }

    private fun hashTopicComparable(text: String, target: String, match: (String, String) -> Boolean): Boolean {
        if (!target.contains('#')) return false
        val plainTarget = target.replace("#", "")
        if (plainTarget.length < 2) return false
        val plainText = text.replace("#", "")
        return match(plainText, plainTarget)
    }

    private fun normalizeText(value: String): String {
        return buildString(value.length) {
            for (char in value) {
                when (char) {
                    '\u200B', '\u200C', '\u200D', '\u200E', '\u200F', '\u2060', '\uFEFF', '\uFFFC' -> Unit
                    '\u00A0', '\u2007', '\u202F' -> append(' ')
                    '＃' -> append('#')
                    else -> append(char)
                }
            }
        }
            .replace(CHAT_PATTERN_3, " ")
            .replace(CHAT_PATTERN_4, "\n")
            .trim()
    }

    private fun dp(view: View, value: Float): Int {
        return android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_DIP,
            value,
            view.resources.displayMetrics
        ).toInt()
    }

    private fun legacyNormalizeText(value: String): String {
        return value
            .replace('\u200B'.toString(), "")
            .replace('\uFEFF'.toString(), "")
            .replace('\u00A0', ' ')
            .trim()
    }

    private fun decodeMessageText(value: String): String {
        var result = value
        repeat(2) {
            result = result
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&")
            result = CHAT_PATTERN_5.replace(result) { match ->
                val raw = match.groupValues[1]
                val codePoint = runCatching {
                    if (raw.startsWith("x", ignoreCase = true)) raw.substring(1).toInt(16) else raw.toInt()
                }.getOrNull()
                codePoint?.let { String(Character.toChars(it)) } ?: match.value
            }
        }
        return result
    }

    private fun setTargetTextColor(view: View, textView: TextView, color: Int) {
        if (isMessageNeatTextView(view)) {
            invokeNeatMethod(view, "setTextColor", color)
        }
        textView.setTextColor(color)
    }

    private fun setTargetTextColors(view: View, textView: TextView, colors: ColorStateList) {
        if (isMessageNeatTextView(view)) {
            invokeNeatMethod(view, "setTextColor", colors.defaultColor)
        }
        textView.setTextColor(colors)
    }

    private fun setTargetLinkTextColor(view: View, textView: TextView, color: Int) {
        textView.setLinkTextColor(color)
        if (isMessageNeatTextView(view)) {
            invokeNeatMethod(view, "setLinkTextColor", color)
        }
    }

    private fun setTargetLinkTextColors(
        view: View,
        textView: TextView,
        colors: ColorStateList,
        currentColor: Int
    ) {
        // Restore wrapper first: a failure must not advance the wrapped node's comparison baseline.
        if (isMessageNeatTextView(view)) {
            invokeNeatMethod(view, "setLinkTextColor", currentColor)
        }
        textView.setLinkTextColor(colors)
    }

    private fun isEnabled() = active()
    // WeChat's helper includes its in-app dark-mode preference when not following system mode.
    // Resolve the method once; only the small static mode query runs on each full-bind.
    private val hostDarkModeMethod: Method? by lazy {
        val modern = context.hostProfile() == HostProfile.V8080_3220
        KavaReflector.loadClass(if (modern) "com.tencent.mm.ui.ok" else "com.tencent.mm.ui.gk", application.classLoader)
            ?.let { KavaReflector.findMethodRecursive(it, "D") }
            ?.takeIf {
                Modifier.isStatic(it.modifiers) && it.returnType == java.lang.Boolean.TYPE
            }
    }
    private fun isDarkMode(context: Context): Boolean {
        val hostMode = KavaReflector.invoke(hostDarkModeMethod, null) as? Boolean
        return hostMode ?: ((context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES)
    }
    private fun findRootView(holder: Any): View? {
        bindingContract?.let { return if (it.itemView.declaringClass.isInstance(holder)) it.itemView.get(holder) as? View else null }
        return KavaReflector.readField(findRootField(holder.javaClass), holder) as? View
    }

    private fun findRootField(clazz: Class<*>): Field? {
        holderRootFieldCache[clazz]?.let { return it }
        KavaReflector.findFieldRecursive(clazz, "itemView")?.let {
            holderRootFieldCache[clazz] = it
            return it
        }
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val field = KavaReflector.declaredFields(current).firstOrNull {
                it.name == "itemView" || it.type == View::class.java
            }
            if (field != null) {
                holderRootFieldCache[clazz] = field
                return field
            }
            current = current.superclass
        }
        return null
    }

    private fun adapterItem(adapter: Any, position: Int): Any? {
        if (position < 0) return null
        bindingContract?.let {
            return runCatching { it.adapterItem.invoke(adapter, position) }
                .onFailure(context::report).getOrNull()
        }
        itemMethodCache[adapter.javaClass]?.let {
            return KavaReflector.invoke(it, adapter, position) ?: adapterListItem(adapter, position)
        }
        var current: Class<*>? = adapter.javaClass
        while (current != null && current != Any::class.java) {
            val method = KavaReflector.declaredMethods(current).firstOrNull {
                it.parameterTypes.size == 1 &&
                    (it.parameterTypes[0] == Integer.TYPE || it.parameterTypes[0] == Int::class.java) &&
                    (it.name == "J0" || it.name == "getItem" || it.name == "get")
            }
            if (method != null) {
                itemMethodCache[adapter.javaClass] = method
                KavaReflector.invoke(method, adapter, position)?.let { return it }
            }
            current = current.superclass
        }
        return adapterListItem(adapter, position)
    }

    private fun adapterListItem(adapter: Any, position: Int): Any? {
        itemListFieldCache[adapter.javaClass]?.let { field ->
            listItem(KavaReflector.readField(field, adapter), position)?.let { return it }
        }
        var current: Class<*>? = adapter.javaClass
        while (current != null && current != Any::class.java) {
            val field = KavaReflector.declaredFields(current).firstOrNull {
                it.name == "K" || it.name == "items" || it.name == "data" || it.name == "list"
            }
            if (field != null) {
                itemListFieldCache[adapter.javaClass] = field
                return listItem(KavaReflector.readField(field, adapter), position)
            }
            current = current.superclass
        }
        return findNestedListItem(adapter, position, Collections.newSetFromMap(WeakHashMap<Any, Boolean>()), 0)
    }

    private fun listItem(list: Any?, position: Int): Any? {
        if (list == null || position < 0) return null
        if (list is List<*> && position < list.size) return list[position]
        return KavaReflector.invoke(KavaReflector.findMethod(list.javaClass, "get", Integer.TYPE), list, position)
            ?: KavaReflector.invoke(KavaReflector.findMethod(list.javaClass, "get", Int::class.java), list, position)
    }

    private fun findNestedListItem(source: Any?, position: Int, visited: MutableSet<Any>, depth: Int): Any? {
        if (source == null || position < 0 || depth > 3 || !visited.add(source)) return null
        if (visited.size > 128) throw java.util.concurrent.RejectedExecutionException("Text colour object scan capacity")
        listItem(source, position)?.takeIf { resolveNativeMessage(it) != null }?.let { return it }
        val className = source.javaClass.name
        if (className.startsWith("java.") || className.startsWith("android.")) return null
        if (source is View || source is ViewGroup) return null
        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                val type = field.type
                if (type.isPrimitive || type.isArray) continue
                if (type == String::class.java || Number::class.java.isAssignableFrom(type)) continue
                val value = KavaReflector.readField(field, source) ?: continue
                findNestedListItem(value, position, visited, depth + 1)?.let { return it }
            }
            current = current.superclass
        }
        return null
    }

    private fun resolveNativeMessage(source: Any): Any? {
        bindingContract?.let { return it.message(source) }
        synchronized(nativeMessageCache) {
            nativeMessageCache[source]?.get()?.let { return it }
        }
        val resolved = resolveNativeMessage(
            source,
            Collections.newSetFromMap(WeakHashMap<Any, Boolean>()),
            0
        )
        if (resolved != null) {
            synchronized(nativeMessageCache) {
                if (nativeMessageCache.containsKey(source) || nativeMessageCache.size < 128) {
                    nativeMessageCache[source] = WeakReference(resolved)
                }
            }
        }
        return resolved
    }

    private fun resolveNativeMessage(source: Any?, visited: MutableSet<Any>, depth: Int): Any? {
        if (source == null || depth > 4 || !visited.add(source)) return null
        if (visited.size > 128) throw java.util.concurrent.RejectedExecutionException("Text colour object scan capacity")
        val className = source.javaClass.name
        if (isLikelyNativeMessage(source) && messageId(source) > 0L) return source
        if (className.startsWith("java.") || className.startsWith("android.")) return null
        if (source is View || source is ViewGroup) return null
        if (source is Collection<*>) {
            var count = 0
            for (item in source) {
                if (++count > 128) throw java.util.concurrent.RejectedExecutionException("Text colour collection capacity")
                resolveNativeMessage(item, visited, depth + 1)?.let { return it }
            }
            return null
        }
        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                val type = field.type
                if (type.isPrimitive || type.isArray) continue
                if (type == String::class.java || Number::class.java.isAssignableFrom(type)) continue
                val value = KavaReflector.readField(field, source) ?: continue
                resolveNativeMessage(value, visited, depth + 1)?.let { return it }
            }
            current = current.superclass
        }
        return null
    }

    private fun isLikelyNativeMessage(value: Any): Boolean {
        val className = value.javaClass.name
        return className.startsWith("com.tencent.mm.storage.") ||
            KavaReflector.declaredMethods(value.javaClass).any { method ->
                method.parameterTypes.isEmpty() &&
                    (method.name == "getMsgId" || method.name == "getMsgID") &&
                    (method.returnType == java.lang.Long.TYPE || method.returnType == java.lang.Long::class.java)
            }
    }

    private fun messageFromNative(source: Any, root: View, msgId: Long, isSend: Int): WeChatMessage? {
        val content = nativeMessageContent(source)
        val type = parseInt(readMessageValue(source, "getType", "field_type", "type"))
            ?.takeIf { it > 0 }
            ?: WeChatMessage.inferType(content)
        if (type <= 0) return null
        val sourceTalker = readMessageValue(source, "getTalker", "field_talker", "talker") as? String ?: nativeTalkerFallback(root)
        return WeChatMessage(
            msgId,
            0L,
            type,
            0,
            isSend,
            0L,
            sourceTalker,
            content,
            "",
            "",
            "",
            0,
            "",
            ""
        )
    }

    /** Native message talker stays authoritative; context fallback needs no other feature or hooks. */
    private fun nativeTalkerFallback(root: View): String {
        var current: Context = root.context
        repeat(8) {
            if (current is Activity) return runCatching {
                (current as Activity).intent?.getStringExtra("Chat_User")?.trim().orEmpty()
            }.getOrDefault("")
            val next = (current as? ContextWrapper)?.baseContext ?: return ""
            if (next === current) return ""
            current = next
        }
        return ""
    }

    private fun nativeMessageContent(source: Any): String {
        (access(source).field(source, "field_content") as? String)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        (access(source).field(source, "content") as? String)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return (access(source).getter(source, "getContent") as? String).orEmpty()
    }

    private fun readMessageValue(source: Any, getter: String, fieldName: String, fallbackField: String): Any? {
        val metadata = access(source)
        metadata.getter(source, getter)?.let { return it }
        metadata.field(source, fieldName)?.let { return it }
        return metadata.field(source, fallbackField)
    }

    private fun messageId(msg: Any): Long {
        for (name in arrayOf("getMsgId", "getMsgID", "getId")) {
            val value = access(msg).getter(msg, name)
            parseLong(value)?.let { if (it > 0L) return it }
        }
        for (name in arrayOf("field_msgId", "msgId", "msgID", "id")) {
            val value = access(msg).field(msg, name)
            parseLong(value)?.let { if (it > 0L) return it }
        }
        return 0L
    }

    private fun parseLong(value: Any?): Long? {
        return when (value) {
            is Number -> value.toLong()
            is String -> value.trim().toLongOrNull()
            else -> null
        }
    }

    private fun parseInt(value: Any?): Int? {
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }
    }

    private data class ColorSpec(val startColor: Int, val endColor: Int) {
        val isGradient: Boolean = startColor != endColor
    }

    private data class AppliedTextState(
        val textView: WeakReference<TextView>,
        var complete: Boolean = false,
        val originalTextColors: ColorStateList,
        val originalLinkTextColors: ColorStateList,
        val originalLinkColor: Int,
        val originalShader: Shader?,
        val appliedColor: Int,
        var appliedShader: Shader? = null,
        var shaderUpdatePosted: Boolean = false,
        var shaderRetryCount: Int = 0,
        val originalViewProtection: Boolean,
        val originalTextProtection: Boolean,
        var callbackKey: String? = null,
        var shaderRestored: Boolean = false,
        var colorRestored: Boolean = false,
        var linkRestored: Boolean = false
    )

    private data class AppliedBindingState(
        val messageKey: Long,
        val spec: ColorSpec,
        val overrideSpanColors: Boolean,
        val targetViews: List<WeakReference<View>>
    )

    private data class TextCandidate(val text: String, val priority: Int)

    private data class TextTarget(val view: View, val textView: TextView)

    private data class TextMatch(val target: TextTarget, val candidate: TextCandidate, val exact: Boolean)

    private var nextCallback = 0L
    override fun close() {
        closed = true
        resources.stopUpdates()
        if (!cleaned) resources.cleanup(::cleanOnMain)
    }
    private fun cleanOnMain() {
        var failure: Throwable? = null
        val views = synchronized(appliedViews) { appliedViews.keys.toList() }
        views.forEach { view ->
            try { clearAppliedTextView(view) }
            catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
        appliedBindingStates.clear(); nativeMessageCache.clear(); nativeAccess.clear()
        itemMethodCache.clear(); itemListFieldCache.clear(); holderRootFieldCache.clear()
        neatViewClassCache.clear(); neatMethodCache.clear(); neatMethodMissCache.clear()
        neatFieldCache.clear(); neatFieldMissCache.clear()
        com.nice.mm.runtime.host.bubble.BubbleTextHandoff.messageStop(this)
        cleaned = true
    }
    override fun cleanupComplete() = cleaned && resources.drained()

    companion object {
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            context.requireHostCapability(HostCapability.MESSAGE_TEXT_COLOR)
            val resources = TextColorResources(context)
            context.own(resources)
            val owner = MessageTextColorRuntime(context, application, resources)
            context.own(owner)
            context.cache<String, Any>(owner).put("text-color-state", owner, S.STATE_BYTES.toLong())
            com.nice.mm.runtime.host.bubble.BubbleTextHandoff.messageStart(owner)
            owner.start()
        }
        private val NATIVE_GETTERS = listOf("getMsgId", "getMsgID", "getId", "getType", "getTalker", "getIsSend", "getContent")
        private val NATIVE_FIELDS = listOf("field_msgId", "msgId", "msgID", "id", "field_type", "type",
            "field_talker", "talker", "field_isSend", "isSend", "field_content", "content")
        const val TAG_APPLIED = 0x7e4e1601
        const val TAG_ORIGINAL = 0x7e4e1602
        const val TAG_VALUE = 0x7e4e1603
        const val HOST_PACKAGE = "com.tencent.mm"
        const val MESSAGE_BODY_VIEW_RESOURCE = "bkl"
        const val VOIP_TEXT_VIEW_RESOURCE = "bs3"
        const val CHAT_RECORD_APP_MSG_TYPE = 19
        const val MAX_SHADER_RETRIES = 2
        val CHAT_RECORD_TEXT_VIEW_RESOURCES = listOf("bjx", "bj2")
    }
}

private val CHAT_PATTERN_0 = Regex("""\d{1,2}:\d{2}""")
private val CHAT_PATTERN_1 = Regex("<[^>]+>")
private val CHAT_PATTERN_2 = Regex("\\{\\{[^}]+}}")
private val CHAT_PATTERN_3 = Regex("[ \\t\\x0B\\f\\r]+")
private val CHAT_PATTERN_4 = Regex(" *\\n *")
private val CHAT_PATTERN_5 = Regex("&#(x[0-9a-fA-F]+|[0-9]+);")
