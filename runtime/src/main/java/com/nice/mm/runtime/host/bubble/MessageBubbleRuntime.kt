package com.nice.mm.runtime.host.bubble
import android.app.Application
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.feature.MessageBubbleSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.chat.ChatBindingContract
import com.nice.mm.runtime.host.message.KavaReflector
import com.nice.mm.runtime.host.message.MessageTargets
import com.nice.mm.runtime.host.message.MessageConcurrentMap
import com.nice.mm.runtime.host.message.messageConcurrentSet
import com.nice.mm.runtime.host.message.WeChatMessageTypes
import com.nice.mm.runtime.host.swipe.WeChatMessage
import com.nice.mm.runtime.host.monet.MonetServices
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.runtime.host.monet.MonetSurfaceHandoff
import com.nice.mm.runtime.host.textcolor.MessageTextColorRuntime
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
/** Source item binding/selectors, with Nice generation ownership and comparison restoration. */
internal class MessageBubbleRuntime private constructor(
    private val context: FeatureContext,
    private val application: Application,
    private val images: BubbleImageOwner,
    private val resources: BubbleResources
) : DeferredCleanup {
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private fun active() = !closed && context.isActive()
    private val bindingContract = if (context.hostProfile() == HostProfile.V8080_3220)
        ChatBindingContract(application.classLoader) else null
    private val states = BubbleWeakMap<View, OriginalState>(512)
    private val rows = BubbleWeakMap<View, List<WeakReference<View>>>(256)
    private val rootHolders = BubbleWeakMap<View, WeakReference<Any>>(256)
    private val messages = BubbleWeakMap<View, WeakReference<Any>>(256)
    private val holderRootFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderClickAreaFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderViewFieldsCache = MessageConcurrentMap<Class<*>, List<Field>>()
    private val holderMainContainerMethodCache = MessageConcurrentMap<Class<*>, Method>()
    private val holderWithoutMainContainerMethod = messageConcurrentSet<Class<*>>()
    private val messageNestedFieldCache = MessageConcurrentMap<Class<*>, List<Field>>()
    private val nativeMessageClassCache = MessageConcurrentMap<Class<*>, Boolean>()
    private val viewAccess = MessageConcurrentMap<Class<*>, ViewAccess>()
    private val rootMisses = messageConcurrentSet<Class<*>>()
    private val clickMisses = messageConcurrentSet<Class<*>>()
    private val nativeAccess = MessageConcurrentMap<Class<*>, NativeAccess>()
    private var fieldCount = 0
    private var nesting = 0
    // Lifetime is exactly one successful native binding, including nested hook re-entry.
    private class Scan(val root: View) {
        var views: List<View>? = null
        var searched = false
        var firstById: Map<Int, View>? = null
        var holder: Any? = null
        var holderViews: Map<Int, View>? = null
    }
    private var currentScan: Scan? = null
    private var textStateCount = 0
    private val separateDark = context.setting(S.SEPARATE_DARK_MODE)
    private val bubbleViewIds = BUBBLE_VIEW_RESOURCES.associateWith { name ->
        application.resources.getIdentifier(name, "id", HOST_PACKAGE)
    }.filterValues { it != 0 }
    private class NativeAccess(type: Class<*>) {
        val methods = listOf("getType", "getContent", "getIsSend").associateWith { KavaReflector.findMethod(type, it) }
        val fields = listOf("field_type", "type", "field_content", "content", "field_isSend", "isSend")
            .associateWith { KavaReflector.findFieldRecursive(type, it) }
    }
    private class ViewAccess(type: Class<*>) {
        val wrapped = KavaReflector.findMethod(type, "getWrappedTextView")
        val text = KavaReflector.findMethod(type, "a")
        val x = KavaReflector.findFieldRecursive(type, "x")
        val color = KavaReflector.findMethod(type, "setTextColor", Integer.TYPE)
        val neat = generateSequence(type as Class<*>?) { it.superclass }.any {
            it.name == "com.tencent.mm.ui.widget.MMNeat7extView" ||
                it.name == "com.tencent.neattextview.textview.view.NeatTextView" || it.name.contains("NeatTextView")
        }
    }
    private fun access(view: View) = viewAccess[view.javaClass] ?: ViewAccess(view.javaClass).also { viewAccess[view.javaClass] = it }
    private fun wrapped(view: View) = KavaReflector.invoke(access(view).wrapped, view) as? TextView
    private fun setNeat(view: View, color: Int) {
        val method = access(view).color ?: return
        KavaReflector.invokeOrThrow(method, view, color)
    }
    private fun accountFields(count: Int) {
        check(count <= 128 && fieldCount + count <= 2048) { "Bubble reflected field capacity" }
        fieldCount += count
    }
    private fun walk(root: View): List<View> {
        val scan = currentScan?.takeIf { it.root === root }
        scan?.views?.let { return it }
        val out = ArrayList<View>()
        collectViews(root, 0, 0, out)
        scan?.views = out
        return out
    }
    private fun collectViews(view: View, depth: Int, pending: Int, out: ArrayList<View>) {
        check(depth <= 32 && out.size < 2048) { "Bubble tree capacity" }
        out += view
        if (view !is ViewGroup) return
        val count = view.childCount
        check(out.size + pending + count <= 2048) { "Bubble tree capacity" }
        for (index in 0 until count) {
            collectViews(view.getChildAt(index), depth + 1, pending + count - index - 1, out)
        }
    }
    private fun findView(root: View, id: Int): View? {
        val scan = currentScan?.takeIf { it.root === root }
        scan?.firstById?.let { return it[id] }
        val views = walk(root)
        if (scan == null || !scan.searched) {
            scan?.searched = true
            return views.firstOrNull { it.id == id }
        }
        // Only multiple fallback lookups need an index. Duplicates use the first DFS hit.
        val first = HashMap<Int, View>()
        for (view in views) {
            val key = view.id
            if (key != View.NO_ID) first.putIfAbsent(key, view)
        }
        scan.firstById = first
        return first[id]
    }
    private fun safe(action: () -> Unit) {
        try { if (active()) action() }
        catch (error: Throwable) { context.report(error); context.abortInstallation() }
    }
    private fun start() {
        check(bubbleViewIds.isNotEmpty()) { "Bubble resources unavailable" }
        context.modify(MessageTargets(context, application.classLoader).item()) { call ->
            if (!active() || Looper.myLooper() != Looper.getMainLooper()) return@modify call.proceed()
            if (nesting >= 16) { context.report(IllegalStateException("Bubble bind nesting capacity")); context.abortInstallation(); return@modify call.proceed() }
            nesting++
            val previousScan = currentScan
            try {
                var state = BindState(null, null)
                safe {
                    state = captureBindState(call)
                    state.root?.let(::restoreBoundBubble)
                }
                val result = call.proceed() // exact native once; original exception, no success apply on failure.
                safe {
                    currentScan = state.root?.let(::Scan)
                    val holder = state.root?.tag?.takeIf(::isNativeMessageHolder) ?: state.nativeHolder
                    val message = resolveNativeMessageFromArgs(Array(call.argumentCount()) { call.argument(it) })
                    state.root?.let { root ->
                        rootHolders[root] = WeakReference(holder)
                        messages[root] = WeakReference(message)
                    }
                    applyBubble(message, state.copy(nativeHolder = holder))
                }
                result
            } finally { currentScan = previousScan; nesting-- }
        }
    }
    private fun captureBindState(call: FeatureInvocation): BindState {
        for (index in 0 until call.argumentCount()) {
            val value = call.argument(index) ?: continue
            val root = findRootView(value) ?: continue
            return BindState(root, root.tag?.takeIf(::isNativeMessageHolder))
        }
        return BindState(null, null)
    }
    private fun restoreBoundBubble(root: View) {
        var failure: Throwable? = null
        for (reference in rows[root].orEmpty()) try { reference.get()?.let(::restoreOriginal) }
        catch (error: Throwable) { if (failure == null) failure = error }
        failure?.let { throw it }
        rows.remove(root)
    }
    private fun applyBubble(message: Any?, state: BindState) {
        if (!active()) return
        val root = state.root ?: return
        val messageType = message?.let { parseInt(readMessageValue(it, "getType", "field_type", "type")) } ?: return
        val messageContent = message?.let { readMessageValue(it, "getContent", "field_content", "content")?.toString() }.orEmpty()
        check(messageContent.length <= 1048576) { "Bubble message capacity" }
        // Non-app messages enter the quote, solitaire or payment parsers only through an XML tag.
        val inspectPayload = WeChatMessageTypes.isApp(messageType) || '<' in messageContent
        val quote = inspectPayload && isQuoteMessage(messageType, messageContent)
        val solitaire = inspectPayload && isGroupSolitaireMessage(messageType, messageContent)
        val system = isSystemBubbleMessageType(messageType)
        val pat = messageType in PAT_MESSAGE_TYPES
        val kind = if (system || inspectPayload) resolveBubbleKind(messageType, messageContent) else S.Kind.GENERAL
        if (!isSupportedBubbleMessage(messageType, messageContent, quote, solitaire, system, kind)) return
        val targets = resolveBubbleTargets(root, state.nativeHolder, messageType, quote, solitaire, system, pat, messageContent)
        if (targets.isEmpty()) return
        val outgoing = if (kind == S.Kind.SYSTEM) false else
            parseInt(readMessageValue(message, "getIsSend", "field_isSend", "isSend"))?.let { it != 0 }
                ?: directionFromLayout(root, targets.first()) ?: return
        val autoContrast = kind != S.Kind.GENERAL || !BubbleTextHandoff.messageEnabled()
        val voiceText = if (WeChatMessageTypes.isVoice(messageType)) resolveVoiceTextTargets(root, state.nativeHolder) else emptyList()
        val dark = isDarkMode(root.context)
        check(rows.containsKey(root) || rows.size < 256) { "Bubble row capacity" }
        check(states.size + targets.size <= 512) { "Bubble restoration capacity" }
        val applied = ArrayList<WeakReference<View>>()
        rows[root] = applied // debt registered before the first setter; partial apply remains recoverable.
        targets.forEachIndexed { index, target ->
            val choice = images.choose(kind, outgoing, dark, separateDark) ?: return@forEachIndexed
            applied += WeakReference(target)
            applyDrawable(target, choice, autoContrast, if (index == 0) voiceText else emptyList())
        }
    }
    private fun resolveBubbleKind(messageType: Int?, messageContent: String): S.Kind {
        if (messageType != null && isSystemBubbleMessageType(messageType)) {
            return S.Kind.SYSTEM
        }
        if (messageType?.let(WeChatMessageTypes::isApp) != true &&
            !messageContent.contains("<appmsg", ignoreCase = true) &&
            !messageContent.contains("<wcpayinfo", ignoreCase = true)) return S.Kind.GENERAL
        val content = messageContent.lowercase()
        if (content.contains("receivehongbao") ||
            content.contains("wxhb_personalreceive") ||
            content.contains("hongbao") ||
            content.contains("/hongbao/") ||
            RED_PACKET_TYPE_PATTERN.containsMatchIn(content)
        ) {
            return S.Kind.RED_PACKET
        }
        if ((content.contains("<wcpayinfo") &&
                (content.contains("<transferid>") || content.contains("<transcationid>") ||
                    content.contains("<transactionid>") || content.contains("transfer_id=") ||
                    content.contains("trans_id=") || content.contains("transferoperation"))) ||
            TRANSFER_TYPE_PATTERN.containsMatchIn(content)
        ) {
            return S.Kind.TRANSFER
        }
        return S.Kind.GENERAL
    }
    private fun isSupportedBubbleMessage(
        messageType: Int,
        messageContent: String,
        isQuoteMessage: Boolean,
        isGroupSolitaireMessage: Boolean,
        isSystemMessage: Boolean,
        kind: S.Kind
    ): Boolean {
        if (WeChatMessageTypes.isText(messageType) ||
            WeChatMessageTypes.isVoice(messageType) ||
            isSystemMessage ||
            messageType in VOIP_MESSAGE_TYPES
        ) {
            return true
        }
        if (isGroupSolitaireMessage) return true
        if (isQuoteMessage && !isChatRecordMessage(messageType, messageContent)) return true
        return when (kind) {
            S.Kind.RED_PACKET,
            S.Kind.TRANSFER -> true
            else -> false
        }
    }
    private fun isSystemBubbleMessageType(messageType: Int): Boolean {
        return WeChatMessageTypes.isSystem(messageType) ||
            messageType in EXTRA_SYSTEM_BUBBLE_MESSAGE_TYPES
    }
    private fun isQuoteMessage(messageType: Int?, messageContent: String): Boolean {
        val isAppMessage = messageType?.let { WeChatMessageTypes.isApp(it) } == true ||
            messageContent.contains("<appmsg", ignoreCase = true)
        if (!isAppMessage) return false
        return QUOTE_TYPE_PATTERN.containsMatchIn(messageContent) ||
            messageContent.contains("<refermsg", ignoreCase = true)
    }
    private fun isChatRecordMessage(messageType: Int?, messageContent: String): Boolean {
        val isAppMessage = messageType?.let { WeChatMessageTypes.isApp(it) } == true ||
            messageContent.contains("<appmsg", ignoreCase = true)
        return isAppMessage && CHAT_RECORD_TYPE_PATTERN.containsMatchIn(messageContent)
    }
    private fun isGroupSolitaireMessage(messageType: Int?, messageContent: String): Boolean {
        val isAppMessage = messageType?.let { WeChatMessageTypes.isApp(it) } == true ||
            messageContent.contains("<appmsg", ignoreCase = true)
        return isAppMessage && (
            GROUP_SOLITAIRE_TYPE_PATTERN.containsMatchIn(messageContent) ||
                messageContent.contains("solitaire", ignoreCase = true)
        )
    }
    private fun resolveBubbleTargets(
        root: View,
        holder: Any?,
        messageType: Int?,
        isQuoteMessage: Boolean,
        isGroupSolitaireMessage: Boolean,
        isSystemMessage: Boolean,
        isPatMessage: Boolean,
        messageContent: String
    ): List<View> {
        if (isQuoteMessage) {
            return resolveQuoteBodyTarget(root, messageContent)?.let(::listOf).orEmpty()
        }
        if (isSystemMessage) {
            return resolveSystemBubbleTargets(root, holder, isPatMessage)
        }
        if (isGroupSolitaireMessage) {
            val textBubbleId = bubbleViewIds[TEXT_BUBBLE_VIEW_RESOURCE]
            if (textBubbleId != null) {
                (holderViewsById(holder)[textBubbleId] ?: findView(root, textBubbleId))
                    ?.takeIf { isBubbleCandidate(it, root) }
                    ?.let { return listOf(it) }
            }
        }
        val clickArea = findHolderView(holder, "clickArea", holderClickAreaFieldCache)
            ?.takeIf { isBubbleCandidate(it, root) }
        if (clickArea != null) return listOf(clickArea)

        val holderViews = holderViewsById(holder)
        val specialized = LinkedHashSet<View>()
        SPECIALIZED_BUBBLE_VIEW_RESOURCES.forEach { name ->
            val id = bubbleViewIds[name] ?: return@forEach
            if (name == TEXT_BUBBLE_VIEW_RESOURCE && messageType == VOICE_MESSAGE_TYPE) return@forEach
            (holderViews[id] ?: findView(root, id))
                ?.takeIf { isBubbleCandidate(it, root) }
                ?.let(specialized::add)
        }
        if (specialized.isNotEmpty()) return specialized.toList()

        holderMainContainerView(holder)
            ?.takeIf { isBubbleCandidate(it, root) }
            ?.let { return listOf(it) }

        val defaultId = bubbleViewIds[DEFAULT_BUBBLE_VIEW_RESOURCE] ?: return emptyList()
        return findView(root, defaultId)
            ?.takeIf { isBubbleCandidate(it, root) }
            ?.let(::listOf)
            .orEmpty()
    }
    private fun resolveSystemBubbleTargets(root: View, holder: Any?, isPatMessage: Boolean): List<View> {
        if (isPatMessage) {
            val patTargets = resolvePatBubbleTargets(root)
            if (patTargets.isNotEmpty()) return patTargets
        }
        val textBubbleId = bubbleViewIds[TEXT_BUBBLE_VIEW_RESOURCE]
        if (textBubbleId != null) {
            holderViewsById(holder)[textBubbleId]
                ?.takeIf { isViewWithinRoot(it, root) }
                ?.let { return listOf(it) }
            findView(root, textBubbleId)
                ?.takeIf { isViewWithinRoot(it, root) }
                ?.let { return listOf(it) }
        }
        return findFoldSystemBubbleTarget(root, root)?.let(::listOf).orEmpty()
    }
    private fun resolvePatBubbleTargets(root: View): List<View> {
        val container = bubbleViewIds[PAT_BUBBLE_CONTAINER_RESOURCE]
            ?.let { findView(root, it) }
            ?.takeIf { isViewWithinRoot(it, root) }
            ?: root
        val targets = ArrayList<View>()
        collectPatBubbleTargets(container, root, targets)
        return targets
    }
    private fun collectPatBubbleTargets(view: View, root: View, out: MutableList<View>) {
        for (node in walk(view)) if (node.javaClass.name == PAT_BUBBLE_TEXT_VIEW_CLASS &&
            node.background != null && isViewWithinRoot(node, root)) out += node
    }
    private fun findFoldSystemBubbleTarget(view: View, root: View): View? {
        for (node in walk(view)) if (node.javaClass.name == FOLD_SYSTEM_VIEW_CLASS) {
            if (node is TextView && isViewWithinRoot(node, root)) return node
            if (node is ViewGroup) for (index in 0 until node.childCount) {
                val child = node.getChildAt(index)
                if (child is TextView && isViewWithinRoot(child, root)) return child
            }
        }
        return null
    }
    private fun resolveQuoteBodyTarget(root: View, messageContent: String): View? {
        val textBubbleId = bubbleViewIds[TEXT_BUBBLE_VIEW_RESOURCE] ?: return null
        val candidates = ArrayList<View>()
        collectViewsById(root, textBubbleId, candidates)
        val valid = candidates.filter { isBubbleCandidate(it, root) }
        if (valid.isEmpty()) return null

        val title = normalizeVisibleText(WeChatMessage.xmlTag(messageContent, "title"))
        if (title.isNotEmpty()) {
            valid.firstOrNull { view ->
                val text = normalizeVisibleText(readVisibleText(view))
                text == title || textContainsMessage(text, title)
            }?.let { return it }
        }
        return valid.first()
    }
    private fun collectViewsById(view: View, targetId: Int, out: MutableList<View>) {
        for (node in walk(view)) if (node.id == targetId) out += node
    }
    private fun resolveVoiceTextTargets(root: View, holder: Any?): List<TextTarget> {
        val textViewId = bubbleViewIds[TEXT_BUBBLE_VIEW_RESOURCE] ?: return emptyList()
        val view = holderViewsById(holder)[textViewId] ?: findView(root, textViewId) ?: return emptyList()
        if (!isViewWithinRoot(view, root)) return emptyList()
        return textTarget(view)?.let(::listOf).orEmpty()
    }
    private fun readVisibleText(view: View): String {
        val textView = wrapped(view)
            ?: view as? TextView
        KavaReflector.invoke(access(view).text, view)
            ?.let { it as? CharSequence }
            ?.toString()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        KavaReflector.readField(access(view).x, view)
            ?.let { it as? CharSequence }
            ?.toString()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return view.contentDescription?.toString().orEmpty()
            .ifBlank { textView?.text?.toString().orEmpty() }
    }
    private fun normalizeVisibleText(value: String): String {
        check(value.length <= MAX_TEXT_CHARS) { "Bubble visible text capacity" }
        var result = value
        repeat(2) {
            result = result
                .replace("&lt;", "<", ignoreCase = true)
                .replace("&gt;", ">", ignoreCase = true)
                .replace("&quot;", "\"", ignoreCase = true)
                .replace("&apos;", "'", ignoreCase = true)
                .replace("&amp;", "&", ignoreCase = true)
        }
        return buildString(result.length) {
            for (char in result) {
                when (char) {
                    '\u200B', '\u200C', '\u200D', '\u200E', '\u200F', '\u2060', '\uFEFF', '\uFFFC' -> Unit
                    '\u00A0', '\u2007', '\u202F' -> append(' ')
                    else -> append(char)
                }
            }
        }
            .replace(CHAT_PATTERN_0, " ")
            .replace(CHAT_PATTERN_1, "\n")
            .trim()
    }
    private fun textContainsMessage(text: String, target: String): Boolean {
        if (target.length < 2 || text.length > target.length * 3 + 12) return false
        return text.contains(target)
    }
    private fun isBubbleCandidate(view: View, root: View): Boolean {
        return view.background != null && isViewWithinRoot(view, root)
    }
    private fun isSystemTextTarget(view: View): Boolean {
        return view.id == bubbleViewIds[TEXT_BUBBLE_VIEW_RESOURCE]
    }
    private fun holderMainContainerView(holder: Any?): View? {
        holder ?: return null
        val holderClass = holder.javaClass
        holderMainContainerMethodCache[holderClass]?.let {
            return KavaReflector.invoke(it, holder) as? View
        }
        if (holderWithoutMainContainerMethod.contains(holderClass)) return null
        var current: Class<*>? = holderClass
        while (current != null && current != Any::class.java) {
            val method = KavaReflector.declaredMethods(current).firstOrNull {
                it.name == "getMainContainerView" &&
                    it.parameterTypes.isEmpty() &&
                    View::class.java.isAssignableFrom(it.returnType)
            }
            if (method != null) {
                holderMainContainerMethodCache[holderClass] = method
                return KavaReflector.invoke(method, holder) as? View
            }
            current = current.superclass
        }
        holderWithoutMainContainerMethod += holderClass
        return null
    }
    private fun findHolderView(
        holder: Any?,
        fieldName: String,
        cache: ConcurrentHashMap<Class<*>, Field>
    ): View? {
        holder ?: return null
        if (holder.javaClass in clickMisses) return null
        cache[holder.javaClass]?.let { return KavaReflector.readField(it, holder) as? View }
        var current: Class<*>? = holder.javaClass
        while (current != null && current != Any::class.java) {
            val field = KavaReflector.declaredFields(current).firstOrNull {
                it.name == fieldName && View::class.java.isAssignableFrom(it.type)
            }
            if (field != null) {
                cache[holder.javaClass] = field
                return KavaReflector.readField(field, holder) as? View
            }
            current = current.superclass
        }
        clickMisses.add(holder.javaClass)
        return null
    }
    private fun holderViewsById(holder: Any?): Map<Int, View> {
        holder ?: return emptyMap()
        val scan = currentScan
        if (scan != null && scan.holder === holder) scan.holderViews?.let { return it }
        val fields = holderViewFieldsCache[holder.javaClass] ?: run {
            val result = ArrayList<Field>()
            var current: Class<*>? = holder.javaClass
            while (current != null && current != Any::class.java) {
                result += KavaReflector.declaredFields(current).filter { field ->
                    View::class.java.isAssignableFrom(field.type)
                }
                current = current.superclass
            }
            accountFields(result.size)
            result.also { holderViewFieldsCache.putIfAbsent(holder.javaClass, it) }
        }
        return buildMap<Int, View> {
            fields.forEach { field ->
                val view = KavaReflector.readField(field, holder) as? View ?: return@forEach
                val id = view.id
                if (id != View.NO_ID) putIfAbsent(id, view)
            }
        }.also { views ->
            if (scan != null) {
                scan.holder = holder
                scan.holderViews = views
            }
        }
    }
    private fun isNativeMessageHolder(value: Any): Boolean {
        return value.javaClass.name.startsWith(CHATTING_VIEW_ITEMS_PACKAGE)
    }
    private fun isViewWithinRoot(view: View, root: View): Boolean {
        if (view === root) return true
        var current = view.parent
        var depth = 0
        while (current is View && depth < 16) {
            if (current === root) return true
            current = current.parent
            depth++
        }
        return false
    }
    private fun textTarget(view: View): TextTarget? {
        val textView = when {
            isMessageNeatTextView(view) -> {
                wrapped(view)
                    ?: view as? TextView
            }
            view is TextView -> view
            else -> null
        } ?: return null
        return TextTarget(view, textView)
    }
    private fun setTargetTextColor(target: TextTarget, color: Int) {
        if (isMessageNeatTextView(target.owner)) {
            setNeat(target.owner, color)
        }
        target.textView.setTextColor(color)
    }
    private fun isMessageNeatTextView(view: View): Boolean = access(view).neat
    private fun hasInsufficientContrast(textColor: Int, recommendedColor: Int): Boolean {
        val backgroundColor = if (recommendedColor == Color.BLACK) Color.WHITE else Color.BLACK
        val opaqueTextColor = compositeOver(textColor, backgroundColor)
        val lighter = maxOf(relativeLuminance(opaqueTextColor), relativeLuminance(backgroundColor))
        val darker = minOf(relativeLuminance(opaqueTextColor), relativeLuminance(backgroundColor))
        return (lighter + 0.05) / (darker + 0.05) < MIN_TEXT_CONTRAST
    }
    private fun compositeOver(foreground: Int, background: Int): Int {
        val alpha = Color.alpha(foreground) / 255.0
        if (alpha >= 1.0) return foreground
        fun channel(foregroundChannel: Int, backgroundChannel: Int): Int {
            return (foregroundChannel * alpha + backgroundChannel * (1.0 - alpha)).toInt()
        }
        return Color.rgb(
            channel(Color.red(foreground), Color.red(background)),
            channel(Color.green(foreground), Color.green(background)),
            channel(Color.blue(foreground), Color.blue(background))
        )
    }
    private fun relativeLuminance(color: Int): Double {
        fun channel(value: Int): Double {
            val normalized = value / 255.0
            return if (normalized <= 0.04045) normalized / 12.92
            else Math.pow((normalized + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(Color.red(color)) +
            0.7152 * channel(Color.green(color)) +
            0.0722 * channel(Color.blue(color))
    }
    private fun resolveNativeMessageFromArgs(args: Array<Any?>?): Any? {
        args ?: return null
        bindingContract?.let { return it.message(args.getOrNull(1)) }
        for (index in 1 until args.size) {
            resolveNativeMessage(args[index])?.let { return it }
        }
        return null
    }
    private fun resolveNativeMessage(source: Any?): Any? {
        return resolveNativeMessage(
            source,
            Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>()),
            depth = 0
        )
    }
    private fun resolveNativeMessage(source: Any?, visited: MutableSet<Any>, depth: Int): Any? {
        if (source == null || depth > 4 || !visited.add(source)) return null
        check(visited.size <= 256) { "Bubble nested message capacity" }
        val className = source.javaClass.name
        if (isLikelyNativeMessage(source)) return source
        if (className.startsWith("java.") || className.startsWith("android.")) return null
        if (source is View || source is ViewGroup) return null
        if (source is Collection<*>) {
            for (item in source) {
                resolveNativeMessage(item, visited, depth + 1)?.let { return it }
            }
            return null
        }
        for (field in messageNestedFields(source.javaClass)) {
            val value = KavaReflector.readField(field, source) ?: continue
            resolveNativeMessage(value, visited, depth + 1)?.let { return it }
        }
        return null
    }
    private fun isLikelyNativeMessage(value: Any): Boolean {
        val clazz = value.javaClass
        nativeMessageClassCache[clazz]?.let { return it }
        val result = KavaReflector.findFieldRecursive(clazz, "field_msgId") != null &&
            KavaReflector.findFieldRecursive(clazz, "field_msgSvrId") != null &&
            KavaReflector.findFieldRecursive(clazz, "field_type") != null &&
            KavaReflector.findFieldRecursive(clazz, "field_isSend") != null
        nativeMessageClassCache.putIfAbsent(clazz, result)
        return result
    }
    private fun messageNestedFields(type: Class<*>): List<Field> {
        return messageNestedFieldCache[type] ?: run {
            val fields = ArrayList<Field>()
            var current: Class<*>? = type
            while (current != null && current != Any::class.java) {
                fields += KavaReflector.declaredFields(current).filter { field ->
                    val fieldType = field.type
                    !fieldType.isPrimitive &&
                        !fieldType.isArray &&
                        fieldType != String::class.java &&
                        !Number::class.java.isAssignableFrom(fieldType)
                }
                current = current.superclass
            }
            accountFields(fields.size)
            fields.also { messageNestedFieldCache.putIfAbsent(type, it) }
        }
    }
    private fun readMessageValue(source: Any, getter: String, fieldName: String, fallbackField: String): Any? {
        val access = nativeAccess[source.javaClass] ?: run {
            check(nativeAccess.size < 256) { "Bubble native accessor capacity" }
            NativeAccess(source.javaClass).also { nativeAccess[source.javaClass] = it }
        }
        return KavaReflector.invoke(access.methods[getter], source)
            ?: KavaReflector.readField(access.fields[fieldName], source)
            ?: KavaReflector.readField(access.fields[fallbackField], source)
    }
    private fun directionFromLayout(root: View, target: View): Boolean? {
        val rootWidth = root.width.takeIf { it > 0 } ?: root.measuredWidth
        val targetWidth = target.width.takeIf { it > 0 } ?: target.measuredWidth
        if (rootWidth <= 0 || targetWidth <= 0) return null
        val rootLocation = IntArray(2)
        val targetLocation = IntArray(2)
        root.getLocationOnScreen(rootLocation)
        target.getLocationOnScreen(targetLocation)
        val rootCenter = rootLocation[0] + rootWidth / 2f
        val targetCenter = targetLocation[0] + targetWidth / 2f
        if (kotlin.math.abs(targetCenter - rootCenter) < rootWidth * 0.08f) return null
        return targetCenter > rootCenter
    }
    private fun parseInt(value: Any?): Int? {
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }
    }
    private fun findRootView(holder: Any): View? {
        bindingContract?.let { return if (it.itemView.declaringClass.isInstance(holder)) it.itemView.get(holder) as? View else null }
        return KavaReflector.readField(findRootField(holder.javaClass), holder) as? View
    }
    private fun findRootField(clazz: Class<*>): Field? {
        holderRootFieldCache[clazz]?.let { return it }
        if (clazz in rootMisses) return null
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
        rootMisses.add(clazz)
        return null
    }
    private fun isDarkMode(context: Context): Boolean {
        return (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }
    private data class BindState(val root: View?, val nativeHolder: Any?)
    private data class TextTarget(val owner: View, val textView: TextView)
    private data class TextColorState(
        val owner: WeakReference<View>, val text: WeakReference<TextView>,
        val colors: ColorStateList, val links: ColorStateList,
        val changeText: Boolean, val changeLink: Boolean, val color: Int,
        val ownerProtection: Boolean, val textProtection: Boolean,
        var textRestored: Boolean = false, var linksRestored: Boolean = false,
        var ownerReturned: Boolean = false, var textReturned: Boolean = false
    )
    private class OriginalState(val background: Drawable?, val drawable: Drawable,
        val padding: IntArray, val claim: Any = Any(), val texts: MutableList<TextColorState> = ArrayList(),
        var applying: Boolean = true, var appliedPadding: IntArray? = null, var ownedPadding: Boolean = false, var backgroundRestored: Boolean = false,
        var paddingRestored: Boolean = false, var claimReturned: Boolean = false)
    private fun collectTextTargets(root: View): List<TextTarget> {
        val targets = LinkedHashMap<TextView, TextTarget>()
        for (view in walk(root)) {
            val target = textTarget(view)
            if (target != null && (view === root || view.background == null)) targets.putIfAbsent(target.textView, target)
        }
        return targets.values.toList()
    }
    private fun applyDrawable(view: View, choice: BubbleImageOwner.Choice, autoContrast: Boolean, extra: List<TextTarget>) {
        val claim = Any()
        val state = OriginalState(view.background, choice.drawable, intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom), claim)
        states[view] = state
        // The claim is registered before calling out; even an interrupted Monet release is reversible.
        MonetSurfaceHandoff.claimBackground(view, claim)
        // Capture the actual native background after Monet has returned its temporary color.
        val nativeState = OriginalState(view.background, choice.drawable,
            intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom), claim)
        states[view] = nativeState
        val padding = nativeState.padding.copyOf()
        if (view.id == bubbleViewIds[TEXT_BUBBLE_VIEW_RESOURCE]) {
            val drawPadding = Rect()
            val hasPadding = choice.drawable.getPadding(drawPadding) && drawPadding.left + drawPadding.right > 0
            padding[0] = if (hasPadding) drawPadding.left else (padding[0] + padding[2]) / 2
            padding[2] = if (hasPadding) drawPadding.right else nativeState.padding[0] + nativeState.padding[2] - padding[0]
        }
        nativeState.appliedPadding = padding
        view.background = choice.drawable
        if (view.paddingLeft != padding[0] || view.paddingTop != padding[1] ||
            view.paddingRight != padding[2] || view.paddingBottom != padding[3]) {
            view.setPadding(padding[0], padding[1], padding[2], padding[3])
        }
        if (autoContrast) {
            val targets = LinkedHashMap<TextView, TextTarget>()
            (collectTextTargets(view) + extra).forEach { targets.putIfAbsent(it.textView, it) }
            for (target in targets.values) applyTextContrast(nativeState, target, choice.textColor)
        }
        view.invalidate()
        nativeState.applying = false
    }
    private fun applyTextContrast(state: OriginalState, target: TextTarget, color: Int) {
        if (BubbleTextHandoff.explicit(target.owner, target.textView)) return
        // Weak entries can disappear without an explicit restore. The maintained count is
        // an upper bound; reconcile only when it could otherwise deny an admission.
        if (textStateCount >= 1024) textStateCount = states.values.sumOf { it.texts.size }
        check(textStateCount < 1024) { "Bubble contrast capacity" }
        // Register exact baseline/protection before release/write; no strong owner/view back edges.
        val provisional = TextColorState(WeakReference(target.owner), WeakReference(target.textView),
            target.textView.textColors, target.textView.linkTextColors, false, false, color,
            MonetUiTheme.isForegroundProtected(target.owner), MonetUiTheme.isForegroundProtected(target.textView))
        state.texts += provisional; textStateCount++
        MonetServices.releaseForeground(target.owner)
        if (target.owner !== target.textView) MonetServices.releaseForeground(target.textView)
        check(resources.accepts(target.textView.textColors) && resources.accepts(target.textView.linkTextColors)) { "Bubble state-list capacity" }
        val changeText = hasInsufficientContrast(target.textView.currentTextColor, color)
        val changeLink = hasInsufficientContrast(target.textView.linkTextColors.defaultColor, color)
        val captured = provisional.copy(colors = target.textView.textColors, links = target.textView.linkTextColors,
            changeText = changeText, changeLink = changeLink)
        state.texts[state.texts.lastIndex] = captured
        MonetUiTheme.protectForeground(target.owner, true)
        MonetUiTheme.protectForeground(target.textView, true)
        if (changeText) setTargetTextColor(target, color)
        if (changeLink) target.textView.setLinkTextColor(color)
        BubbleTextHandoff.bind(target.owner, this)
        if (target.owner !== target.textView) BubbleTextHandoff.bind(target.textView, this)
        target.owner.invalidate(); target.textView.invalidate()
    }
    internal fun yieldText(view: View) {
        for (state in states.values.toList()) for (text in state.texts.toList()) {
            if (text.owner.get() === view || text.text.get() === view) restoreText(text)
        }
    }
    private fun restoreText(state: TextColorState) {
        val owner = state.owner.get()
        val text = state.text.get()
        val target = if (owner != null && text != null && textTarget(owner)?.textView === text) TextTarget(owner, text)
            else text?.let { TextTarget(it, it) }
        // Message color explicitly yields bubble contrast before capture. No foreign flags are cleared.
        if (target != null) {
            if (!state.textRestored) {
                if (state.changeText && text!!.currentTextColor == state.color) {
                    if (isMessageNeatTextView(target.owner)) setNeat(target.owner, state.colors.defaultColor)
                    text.setTextColor(state.colors)
                }
                state.textRestored = true
            }
            if (!state.linksRestored) {
                if (state.changeLink && text!!.linkTextColors.defaultColor == state.color) text.setLinkTextColor(state.links)
                state.linksRestored = true
            }
        } else { state.textRestored = true; state.linksRestored = true }
        if (!state.ownerReturned) {
            if (owner != null) {
                BubbleTextHandoff.unbind(owner, this)
                MonetUiTheme.protectForeground(owner, state.ownerProtection)
                MonetServices.refreshForeground(owner)
            }
            state.ownerReturned = true
        }
        if (!state.textReturned) {
            if (text != null && text !== owner) {
                BubbleTextHandoff.unbind(text, this)
                MonetUiTheme.protectForeground(text, state.textProtection)
                MonetServices.refreshForeground(text)
            }
            state.textReturned = true
        }
    }
    private fun restoreOriginal(view: View) {
        val state = states[view] ?: return
        if (!state.backgroundRestored) {
            state.ownedPadding = state.applying && view.background === state.drawable ||
                state.appliedPadding?.contentEquals(intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)) == true
            if (view.background === state.drawable) {
                view.background = state.background
            }
            state.backgroundRestored = true
        }
        if (!state.paddingRestored) {
            val applied = state.appliedPadding
            if (applied != null && (state.ownedPadding || intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom).contentEquals(applied)))
                view.setPadding(state.padding[0], state.padding[1], state.padding[2], state.padding[3])
            state.paddingRestored = true
        }
        var failure: Throwable? = null
        for (text in state.texts) try { restoreText(text) } catch (error: Throwable) { if (failure == null) failure = error }
        failure?.let { throw it }
        if (!state.claimReturned) { MonetSurfaceHandoff.releaseBackground(view, state.claim); state.claimReturned = true }
        textStateCount -= state.texts.size
        states.remove(view)
        view.invalidate()
    }
    internal fun refreshContrasts() {
        if (!active()) return
        resources.post("contrast") { safe {
            for (root in rows.keys.toList()) {
                restoreBoundBubble(root)
                applyBubble(messages[root]?.get(), BindState(root, rootHolders[root]?.get() ?: root.tag?.takeIf(::isNativeMessageHolder)))
            }
        } }
    }
    override fun close() {
        closed = true
        resources.stopUpdates()
        if (!cleaned) resources.cleanup(::cleanOnMain)
    }
    private fun cleanOnMain() {
        var failure: Throwable? = null
        for (view in states.keys.toList()) try { restoreOriginal(view) } catch (error: Throwable) { if (failure == null) failure = error }
        failure?.let { throw it }
        rows.clear(); rootHolders.clear(); messages.clear(); nativeAccess.clear(); viewAccess.clear(); rootMisses.clear(); clickMisses.clear()
        holderRootFieldCache.clear(); holderClickAreaFieldCache.clear(); holderViewFieldsCache.clear()
        holderMainContainerMethodCache.clear(); holderWithoutMainContainerMethod.clear()
        messageNestedFieldCache.clear(); nativeMessageClassCache.clear()
        fieldCount = 0; textStateCount = 0
        BubbleTextHandoff.detach(this)
        cleaned = true
    }
    override fun cleanupComplete() = cleaned && resources.drained()
    companion object {
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            context.requireHostCapability(HostCapability.MESSAGE_BUBBLE)
            val images = BubbleImageOwner.open(context, application)
            val resources = BubbleResources(context)
            context.own(resources)
            val owner = MessageBubbleRuntime(context, application, images, resources)
            context.own(owner)
            resources.cleanupReady = owner::cleanupComplete
            context.cache<String, Any>(owner).put("bubble-state", owner, 8L * 1024 * 1024)
            BubbleTextHandoff.attach(owner)
            owner.start()
        }
        const val HOST_PACKAGE = "com.tencent.mm"
        const val CHATTING_VIEW_ITEMS_PACKAGE = "com.tencent.mm.ui.chatting.viewitems."
        const val FOLD_SYSTEM_VIEW_CLASS =
            "com.tencent.mm.ui.chatting.viewitems.foldItem.ChattingItemFoldSys\$ExpandTextView"
        const val DEFAULT_BUBBLE_VIEW_RESOURCE = "bkg"
        const val TEXT_BUBBLE_VIEW_RESOURCE = "bkl"
        const val PAT_BUBBLE_CONTAINER_RESOURCE = "kpw"
        const val PAT_BUBBLE_TEXT_VIEW_CLASS = "com.tencent.mm.ui.widget.MMNeat7extView"
        const val VOICE_MESSAGE_TYPE = 34
        const val MIN_TEXT_CONTRAST = 4.5
        val VOIP_MESSAGE_TYPES = setOf(50, 1000052, 1000053)
        val RED_PACKET_TYPE_PATTERN = CHAT_PATTERN_2
        val TRANSFER_TYPE_PATTERN = CHAT_PATTERN_3
        val QUOTE_TYPE_PATTERN = CHAT_PATTERN_4
        val CHAT_RECORD_TYPE_PATTERN = CHAT_PATTERN_5
        val GROUP_SOLITAIRE_TYPE_PATTERN = CHAT_PATTERN_6
        val EXTRA_SYSTEM_BUBBLE_MESSAGE_TYPES = setOf(
            64,
            570425393,
            603979825,
            889192497,
            922746929,
            -1879048191,
            1077936177
        )
        val PAT_MESSAGE_TYPES = setOf(889192497, 922746929)
        val SPECIALIZED_BUBBLE_VIEW_RESOURCES = listOf(
            TEXT_BUBBLE_VIEW_RESOURCE,
            "brp",
            "brl",
            "bro",
            "bs0",
            "bs2"
        )
        val BUBBLE_VIEW_RESOURCES = listOf(
            DEFAULT_BUBBLE_VIEW_RESOURCE,
            PAT_BUBBLE_CONTAINER_RESOURCE
        ) + SPECIALIZED_BUBBLE_VIEW_RESOURCES
        const val MAX_TEXT_CHARS = 65536
    }
}
private val CHAT_PATTERN_0 = Regex("[ \\t\\x0B\\f\\r]+")
private val CHAT_PATTERN_1 = Regex(" *\\n *")
private val CHAT_PATTERN_2 = Regex("<type>\\s*2001\\s*</type>")
private val CHAT_PATTERN_3 = Regex("<type>\\s*(2000|2011)\\s*</type>")
private val CHAT_PATTERN_4 = Regex("<type>\\s*57\\s*</type>", RegexOption.IGNORE_CASE)
private val CHAT_PATTERN_5 = Regex("<type>\\s*19\\s*</type>", RegexOption.IGNORE_CASE)
private val CHAT_PATTERN_6 = Regex("<type>\\s*53\\s*</type>", RegexOption.IGNORE_CASE)
