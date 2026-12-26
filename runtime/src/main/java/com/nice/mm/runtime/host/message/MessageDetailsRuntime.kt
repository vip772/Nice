package com.nice.mm.runtime.host.message

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.MotionEvent
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.nio.ByteBuffer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.ArrayDeque
import java.util.Collections
import java.util.IdentityHashMap

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.host.chat.ChatBindingContract
import android.app.Application
import com.nice.mm.core.feature.MessageDetailsSettings as HchatExtraSettings

/** Message-time algorithms ported from pl/dev; Nice owns configuration, hooks and UI transport. */
internal class MessageDetailsRuntime(
    private val context: FeatureContext,
    private val application: Application,
    private val resources: MessageResources,
    private val logger: (String, Throwable?) -> Unit
) : com.nice.mm.core.lifecycle.DeferredCleanup {
    private val prefs = MessageConfiguration(context)
    private val targets = MessageTargets(context, application.classLoader)
    private val bindingContract = if (context.hostProfile() == HostProfile.V8080_3220)
        ChatBindingContract(application.classLoader) else null
    private val ui = MessageContentBridge(context, application, resources)
    @Volatile private var destroyed = false
    private fun active() = !destroyed && context.isActive()
    private data class MessageDetailsBinding(
        val root: View,
        val nativeTimeLabel: TextView?,
        val holder: Any,
        val nativeMessage: Any?,
        val details: MessageDetails
    )

    private data class MessageDetailsBindState(
        val holder: Any?,
        val root: View? = null,
        var message: Any? = null,
        var retainedLabel: TextView? = null
    )

    private class RowBind { var label: WeakReference<TextView>? = null }

    private data class AvatarDetailsAnchor(
        val parent: RelativeLayout,
        val positionView: View,
        val hidden: Boolean
    )

    private data class BottomDetailsAnchor(
        val parent: ViewGroup,
        val layoutView: View,
        val alignmentView: View
    )

    private data class AvatarDetailsSpacing(
        val originalTop: Int,
        val originalBottom: Int,
        val appliedTop: Int,
        val appliedBottom: Int,
        val originalClipToPadding: Boolean,
        val clipStates: List<AvatarDetailsClipState>
    )

    private data class AvatarDetailsClipState(
        val view: WeakReference<ViewGroup>,
        val originalClipChildren: Boolean
    )

    private data class MessageDetailsConfig(
        val enabled: Boolean,
        val position: String,
        val format: String,
        val tokens: Set<String>,
        val timeFormatter: DateTimeFormatter,
        val textSizeSp: Float,
        val avatarGapDp: Int,
        val leftMarginDp: Int,
        val rightMarginDp: Int,
        val clickShow: Boolean,
        val lightTextColor: Int,
        val darkTextColor: Int,
        val lightBgColor: Int,
        val darkBgColor: Int
    )

    private data class MessageAccessorKey(
        val type: Class<*>,
        val getter: String,
        val primaryField: String,
        val fallbackField: String
    )

    private data class MessageAccessor(
        val getter: Method?,
        val primaryField: Field?,
        val fallbackField: Field?
    )

    private enum class AvatarPositionResult {
        STABLE,
        NEEDS_LAYOUT,
        UNAVAILABLE
    }

    private val hookedMethods = Collections.newSetFromMap(MessageConcurrentMap<Method, Boolean>())
    private val hookedClasses = Collections.newSetFromMap(MessageConcurrentMap<Class<*>, Boolean>())
    private val declaredFieldCache = MessageConcurrentMap<Class<*>, List<Field>>()
    private val declaredMethodCache = MessageConcurrentMap<Class<*>, List<Method>>()
    private val recursiveFieldCache = MessageConcurrentMap<Class<*>, List<Field>>()
    private val recursiveMethodCache = MessageConcurrentMap<Class<*>, List<Method>>()
    private val holderRootFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val itemMethodCache = MessageConcurrentMap<Class<*>, List<Method>>()
    private val itemListFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderTimeFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderAvatarFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderClickAreaFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderMainContainerMethodCache = MessageConcurrentMap<Class<*>, Method>()
    private val holderWithoutMainContainerMethod = messageConcurrentSet<Class<*>>()
    private val holderContentFieldCache = MessageConcurrentMap<Class<*>, List<Field>>()
    private val noticeContentIds = MessageConcurrentMap<String, Int>()
    private val messageAccessorCache = MessageConcurrentMap<MessageAccessorKey, MessageAccessor>()
    private val nativeMessageClassCache = MessageConcurrentMap<Class<*>, Boolean>()
    private val messageNestedFieldCache = MessageConcurrentMap<Class<*>, List<Field>>()
    private val messageDetailsLabels = Collections.newSetFromMap(MessageWeakMap<TextView, Boolean>())
    private val messageDetailsBindings = MessageWeakMap<TextView, WeakReference<MessageDetailsBinding>>()
    private val messageDetailsClick = View.OnClickListener { view ->
        val binding = view.getTag(TAG_MESSAGE_BINDING) as? MessageDetailsBinding
        if (binding != null && active() && messageDetailsConfig.clickShow) {
            val fullDetails = binding.nativeMessage?.let {
                messageDetails(it, knownType = binding.details.type, includeContent = true)
            } ?: binding.details
            showMessageDetailsDialog(view.context, fullDetails)
        }
    }
    private val avatarDetailsSpacings = MessageWeakMap<RelativeLayout, AvatarDetailsSpacing>()
    private val messageDetailsAttachCallbacks = MessageDetailsAttachQueue()
    private val messageDetailsLayoutCallbacks = MessageDetailsLayoutObserver()
    private val messageDetailsRetryListeners = MessageDetailsPreDrawQueue()
    private val messageDetailsPendingLayout = MessageDetailsPendingLayoutObserver()
    private val messageDetailsPositionListeners = MessageDetailsPreDrawQueue()
    private val messageDetailsColorListeners = MessageDetailsPreDrawQueue()
    private val messageDetailsBindStates = ThreadLocal<ArrayDeque<MessageDetailsBindState>>()
    private val messageDetailsBindTokens = MessageWeakMap<View, RowBind>()
    @Volatile private var messageDetailsConfig = readMessageDetailsConfig()
    private val hideSelfAvatar = false
    private val hideOtherAvatar = false
    private var chattingDataAdapterClass: Class<*>? = null
    private val forwardedRecordTypes = ForwardedRecordTypeLabels(context, application, resources,
        enabled = { active() && messageDetailsConfig.enabled && "type" in messageDetailsConfig.tokens },
        styleLabel = ::applyForwardedRecordLabel, logger = logger)

    fun install() {
        check(installMessageDetails()) { "Message details bindings unavailable" }
        if ("type" in messageDetailsConfig.tokens) check(forwardedRecordTypes.install())
    }

    @Volatile private var cleanupScheduled = false
    @Volatile private var cleanupFinished = false
    override fun cleanupComplete() = cleanupFinished
    @Synchronized override fun close() {
        destroyed = true
        if (cleanupScheduled || cleanupFinished) return
        cleanupScheduled = true
        try {
            resources.cleanup {
                var failed = false
                fun release(action: () -> Unit) {
                    try { action() } catch (failure: Throwable) {
                        failed = true
                        logger("消息详情清理失败", failure)
                    }
                }
                try {
                    release { forwardedRecordTypes.destroy() }
                    tailRepairs.values.toList().forEach { finish -> release { finish() } }
                    val labels = synchronized(messageDetailsLabels) { messageDetailsLabels.toList() }
                    labels.forEach { label -> release { removeMessageDetailsLabel(label) } }
                    val spacings = synchronized(avatarDetailsSpacings) { avatarDetailsSpacings.entries.map { it.key to it.value } }
                    spacings.forEach { (parent, spacing) -> release {
                        restoreAvatarDetailsSpacing(parent, spacing)
                        synchronized(avatarDetailsSpacings) { avatarDetailsSpacings.remove(parent) }
                    } }
                    release { messageDetailsAttachCallbacks.clear() }
                    release { messageDetailsLayoutCallbacks.clear() }
                    release { messageDetailsRetryListeners.clear() }
                    release { messageDetailsPendingLayout.clear() }
                    release { messageDetailsPositionListeners.clear() }
                    release { messageDetailsColorListeners.clear() }
                    release { ui.close() }
                    if (!failed) {
                        synchronized(messageDetailsBindTokens) { messageDetailsBindTokens.clear() }
                        tailRepairs.clear(); tailRepairTokens.clear(); tailLastTouch.clear()
                        listOf(declaredFieldCache, declaredMethodCache, recursiveFieldCache, recursiveMethodCache,
                            holderRootFieldCache, itemMethodCache, itemListFieldCache, holderTimeFieldCache,
                            holderAvatarFieldCache, holderClickAreaFieldCache, holderMainContainerMethodCache,
                            holderContentFieldCache, noticeContentIds, messageAccessorCache, nativeMessageClassCache,
                            messageNestedFieldCache).forEach { it.clear() }
                        holderWithoutMainContainerMethod.clear()
                        hookedMethods.clear(); hookedClasses.clear(); tailTouchMethods.clear()
                        cleanupFinished = true
                    }
                } finally { cleanupScheduled = false }
            }
        } catch (failure: Throwable) { cleanupScheduled = false; throw failure }
    }
    private fun readMessageDetailsConfig(): MessageDetailsConfig {
        val position = when (prefs.getString(
            HchatExtraSettings.KEY_MESSAGE_DETAILS_POSITION,
            HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_POSITION
        )) {
            HchatExtraSettings.POSITION_AVATAR_ABOVE -> HchatExtraSettings.POSITION_AVATAR_ABOVE
            HchatExtraSettings.POSITION_AVATAR_BELOW -> HchatExtraSettings.POSITION_AVATAR_BELOW
            else -> HchatExtraSettings.POSITION_MESSAGE_BOTTOM
        }
        val format = prefs.getString(
            HchatExtraSettings.KEY_MESSAGE_DETAILS_FORMAT,
            HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_FORMAT
        ).orEmpty().ifBlank { HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_FORMAT }
        val timePattern = prefs.getString(
            HchatExtraSettings.KEY_MESSAGE_DETAILS_TIME_FORMAT,
            HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_TIME_FORMAT
        ).orEmpty().ifBlank { HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_TIME_FORMAT }
        val timeFormatter = runCatching { DateTimeFormatter.ofPattern(timePattern) }
            .getOrDefault(DEFAULT_MESSAGE_DETAILS_TIME_FORMATTER)
        val lightText = messageDetailsTextColor(false)
        val darkText = messageDetailsTextColor(true)
        val lightBg = messageDetailsBgColor(false)
        val darkBg = messageDetailsBgColor(true)
        return MessageDetailsConfig(
            enabled = prefs.getBoolean(
                HchatExtraSettings.KEY_MESSAGE_DETAILS,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS
            ),
            position = position,
            format = format,
            tokens = MESSAGE_DETAILS_TOKEN_PATTERN.findAll(format)
                .map { match -> match.groups[1]?.value ?: match.groups[2]?.value.orEmpty() }
                .toSet(),
            timeFormatter = timeFormatter,
            textSizeSp = prefs.getInt(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_TEXT_SIZE,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_TEXT_SIZE
            ).toFloat(),
            avatarGapDp = prefs.getInt(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_AVATAR_GAP,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_AVATAR_GAP
            ).coerceIn(0, 64),
            leftMarginDp = prefs.getInt(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_LEFT_MARGIN,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_LEFT_MARGIN
            ),
            rightMarginDp = prefs.getInt(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_RIGHT_MARGIN,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_RIGHT_MARGIN
            ),
            clickShow = prefs.getBoolean(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_CLICK_SHOW,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_CLICK_SHOW
            ),
            lightTextColor = resolveMessageDetailsColor(
                lightText,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_LIGHT_TEXT,
                darkText,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_DARK_TEXT,
                Color.RED
            ),
            darkTextColor = resolveMessageDetailsColor(
                darkText,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_DARK_TEXT,
                lightText,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_LIGHT_TEXT,
                Color.RED
            ),
            lightBgColor = resolveMessageDetailsColor(
                lightBg,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_LIGHT_BG,
                darkBg,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_DARK_BG,
                Color.TRANSPARENT
            ),
            darkBgColor = resolveMessageDetailsColor(
                darkBg,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_DARK_BG,
                lightBg,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_LIGHT_BG,
                Color.TRANSPARENT
            )
        )
    }
    private fun locateMessageViewBindMethod(): Method = targets.item()
    private fun locateChattingAdapterBindMethods(): List<Method> = targets.binds()
    private fun locateChattingDataAdapterClass(): Class<*> = targets.adapter().also { chattingDataAdapterClass = it }
    fun installMessageDetails(): Boolean {
        val touchReady = installTailTouchHook(ViewGroup::class.java.getMethod("dispatchTouchEvent", MotionEvent::class.java))
        val itemBind = locateMessageViewBindMethod()
        val adapterBinds = locateChattingAdapterBindMethods()
        val adapterClass = locateChattingDataAdapterClass()
        val binds = (listOf(itemBind) + adapterBinds).distinct()
        val complete = touchReady &&
            adapterBinds.any { it.parameterTypes.size == 2 } && adapterBinds.any { it.parameterTypes.size == 3 }
        for (bind in binds) {
            if (!hookedMethods.add(bind)) continue
            context.modify(bind) { call ->
                if (!active() || bind in adapterBinds && !adapterClass.isInstance(call.receiver())) {
                    return@modify call.proceed()
                }
                val args = Array<Any?>(call.argumentCount()) { call.argument(it) }
                val state = runCatching { captureMessageDetailsBindState(args) }
                    .getOrElse { logger("消息显示时间绑定前状态读取失败", it); MessageDetailsBindState(null) }
                val stack = messageDetailsBindStates.get()
                    ?: ArrayDeque<MessageDetailsBindState>().also(messageDetailsBindStates::set)
                stack.addLast(state)
                var success = false
                try {
                    val result = call.proceed()
                    success = true
                    result
                } finally {
                    stack.pollLast()
                    val outer = stack.lastOrNull { state.root != null && it.root === state.root }
                    if (outer != null && state.message != null) outer.message = state.message
                    if (stack.isEmpty()) messageDetailsBindStates.remove()
                    if (outer == null && active()) {
                        if (success) {
                            runCatching {
                                if (!bindBottomMessageDetails(call.receiver(), args, 0, state.holder, state.message,
                                        state.root, state.retainedLabel)) {
                                    discardRetainedLabel(state)
                                }
                            }.onFailure {
                                discardRetainedLabel(state)
                                logger("消息显示时间绑定失败", it)
                            }
                        } else discardRetainedLabel(state)
                    }
                }
            }
        }
        return complete
    }

    private fun captureMessageDetailsBindState(args: Array<Any?>?): MessageDetailsBindState {
        val adapterHolder = messageBindHolder(args) ?: return MessageDetailsBindState(null)
        val holderRoot = findRootView(adapterHolder) ?: return MessageDetailsBindState(null)
        if (isScrollingContainer(holderRoot)) return MessageDetailsBindState(null)
        val root = messageRowRoot(holderRoot)
        val holder = holderRoot.tag?.takeIf { isMessageDetailsHolder(it, root) }
        val state = MessageDetailsBindState(holder, root, resolveMessageFromBindArgs(args))
        // A full/payload adapter bind invokes the item hook synchronously. Clean each row
        // once and mount from its outermost hook after all native mutations finish.
        if (messageDetailsBindStates.get()?.any { it.root === root } == true) return state
        messageDetailsAttachCallbacks.cancel(root)
        messageDetailsLayoutCallbacks.cancel(root)
        val indexed = synchronized(messageDetailsBindTokens) {
            messageDetailsBindTokens.put(root, RowBind())?.label?.get()
        }
        messageDetailsRetryListeners.cancel(root)
        messageDetailsPendingLayout.cancel(root)
        val prior = (indexed?.getTag(TAG_MESSAGE_BINDING) as? MessageDetailsBinding)
            ?.takeIf { it.root === root && indexed?.tag == TAG_MESSAGE_DETAILS_VIEW }
        val indexedInRow = prior != null && indexed != null && isViewWithinRoot(indexed, root)
        // Only the verified plain-message holder's bottom RelativeLayout can keep the
        // module child through a native bind. Card/notice and avatar placements still retire.
        if (indexedInRow && indexed != null && prior != null && holder != null && prior.holder === holder &&
            isKnownNonCardHolder(holder) && WeChatMessageTypes.isText(prior.details.type) &&
            (state.message?.let { WeChatMessageTypes.isText(messageType(it)) } != false) &&
            messageDetailsConfig.position == HchatExtraSettings.POSITION_MESSAGE_BOTTOM &&
            indexed.parent is RelativeLayout && indexed.layoutParams is RelativeLayout.LayoutParams) {
            messageDetailsPositionListeners.cancel(indexed)
            state.retainedLabel = indexed
        } else {
            if (indexed != null && prior != null) removeMessageDetailsLabel(indexed)
            if (!indexedInRow) removeTaggedMessageDetailsViews(root)
        }
        return state
    }

    private fun discardRetainedLabel(state: MessageDetailsBindState) {
        val label = state.retainedLabel ?: return
        val binding = label.getTag(TAG_MESSAGE_BINDING) as? MessageDetailsBinding ?: return
        if (binding.root === state.root) {
            runCatching { removeMessageDetailsLabel(label) }.onFailure { logger("消息详情旧标签清理失败", it) }
        }
    }

    private fun bindBottomMessageDetails(
        bindObject: Any?,
        args: Array<Any?>?,
        attempt: Int,
        capturedHolder: Any? = null,
        capturedMessage: Any? = null,
        capturedRoot: View? = null,
        retainedLabel: TextView? = null
    ): Boolean {
        val holder = capturedHolder ?: messageBindHolder(args) ?: return false
        // Native BaseViewHolder can resolve to an inner music/card container.
        // Preserve the adapter row throughout delayed retries.
        val holderRoot = capturedRoot ?: findRootView(holder) ?: return false
        if (isScrollingContainer(holderRoot)) return false
        val root = capturedRoot ?: messageRowRoot(holderRoot)
        messageDetailsRetryListeners.cancel(root)
        val nativeMessage = capturedMessage ?: resolveMessageFromBindArgs(args)
            ?: resolveMessageFromAdapter(bindObject, messageBindPosition(args))
        if (nativeMessage == null) {
            retainedLabel?.let(::removeMessageDetailsLabel)
            if (attempt >= MESSAGE_DETAILS_MAX_RETRY) {
                removeTaggedMessageDetailsViews(root)
            }
            scheduleMessageDetailsRetry(root, bindObject, args, attempt, holder)
            return false
        }
        val messageType = messageType(nativeMessage)
        val details = messageDetails(nativeMessage, knownType = messageType)
        val viewTag = capturedHolder?.takeIf { isMessageDetailsHolder(it, root) }
            ?: holderRoot.tag?.takeIf { isMessageDetailsHolder(it, root) }
            ?: holder
        val label = findHolderTextView(viewTag, "timeTV", holderTimeFieldCache)
        val reusable = retainedLabel?.takeIf {
            val previous = it.getTag(TAG_MESSAGE_BINDING) as? MessageDetailsBinding
            previous != null && previous.root === root && previous.holder === viewTag &&
                messageDetailsConfig.position == HchatExtraSettings.POSITION_MESSAGE_BOTTOM &&
                WeChatMessageTypes.isText(details.type) && previous.details.isSelf == details.isSelf &&
                isViewWithinRoot(it, root)
        }
        if (retainedLabel != null && reusable == null) removeMessageDetailsLabel(retainedLabel)
        val inserted = insertMessageDetailsLabel(root, label, viewTag, details,
            preferredLabel = reusable, nativeMessage = nativeMessage)
        val cardMessage = !isCenteredNotice(details.type) &&
            !isKnownNonCardHolder(viewTag) &&
            (templateHolderClass(viewTag) != null ||
                isCardMessage(
                    details.type,
                    MessageTypeLabels.subtype(details.type, details.content, details.body)
                ))
        if (inserted) {
            if (cardMessage) messageDetailsPendingLayout.cancel(root)
        } else {
            // Card holders can be bound while the row and their native content are still 0x0.
            // Keep listening for the actual global layout instead of exhausting pre-draw retries.
            removeTaggedMessageDetailsViews(root)
            if (cardMessage) {
                val retryArgs = args?.copyOf()
                val token = messageDetailsBindToken(root)
                messageDetailsPendingLayout.observe(root) {
                    if (!isCurrentMessageDetailsBind(root, token)) return@observe true
                    bindBottomMessageDetails(
                        bindObject, retryArgs, MESSAGE_DETAILS_MAX_RETRY, viewTag, nativeMessage, root
                    )
                }
            } else {
                if (attempt >= MESSAGE_DETAILS_MAX_RETRY) {
                    val retryArgs = args?.copyOf()
                    val token = messageDetailsBindToken(root)
                    messageDetailsPendingLayout.observe(root) {
                        if (!isCurrentMessageDetailsBind(root, token)) return@observe true
                        bindBottomMessageDetails(
                            bindObject, retryArgs, MESSAGE_DETAILS_MAX_RETRY, viewTag, nativeMessage, root
                        )
                    }
                } else {
                    scheduleMessageDetailsRetry(root, bindObject, args, attempt, viewTag, nativeMessage)
                }
            }
        }
        return inserted
    }

    private fun resolveMessageFromBindArgs(args: Array<Any?>?): Any? {
        val item = args?.getOrNull(1) ?: return null
        // Adapter args[1] is a position; payloads and recycled holder fields are not messages.
        if (item is Number || item is Collection<*>) return null
        return resolveNativeMessage(item)
    }

    private fun scheduleMessageDetailsRetry(
        root: View,
        bindObject: Any?,
        args: Array<Any?>?,
        attempt: Int,
        holder: Any?,
        nativeMessage: Any? = null
    ) {
        if (attempt >= MESSAGE_DETAILS_MAX_RETRY) return
        val nextAttempt = attempt + 1
        val token = messageDetailsBindToken(root)
        val bindArgs = args?.copyOf()
        messageDetailsRetryListeners.schedule(root, root) {
            if (isCurrentMessageDetailsBind(root, token)) {
                bindBottomMessageDetails(bindObject, bindArgs, nextAttempt, holder, nativeMessage, root)
            }
        }
    }

    private fun messageDetailsBindToken(root: View): RowBind = synchronized(messageDetailsBindTokens) {
        messageDetailsBindTokens.getOrPut(root) { RowBind() }
    }

    private fun isCurrentMessageDetailsBind(root: View, token: Any): Boolean =
        active() && messageDetailsConfig.enabled && synchronized(messageDetailsBindTokens) {
            messageDetailsBindTokens[root] === token
        }

    private fun isCurrentMessageDetailsLabel(
        label: TextView, root: View, parent: ViewGroup, token: Any
    ): Boolean = isCurrentMessageDetailsBind(root, token) &&
        label.tag == TAG_MESSAGE_DETAILS_VIEW && label.parent === parent &&
        isViewWithinRoot(parent, root)

    private fun isMessageDetailsHolder(holder: Any, root: View): Boolean {
        val timeView = findHolderTextView(holder, "timeTV", holderTimeFieldCache) ?: return false
        return isViewWithinRoot(timeView, root)
    }

    private fun insertMessageDetailsLabel(
        root: View,
        nativeTimeLabel: TextView?,
        holder: Any,
        details: MessageDetails,
        preferredLabel: TextView? = null,
        nativeMessage: Any? = null
    ): Boolean {
        val config = messageDetailsConfig
        val position = config.position
        val centeredNotice = isCenteredNotice(details.type)
        val configuredAvatarHidden = configuredAvatarHidden(details.isSelf)
        val hiddenAvatarBelowUsesBottom =
            configuredAvatarHidden && position == HchatExtraSettings.POSITION_AVATAR_BELOW
        val resolvedAvatarAnchor = if (centeredNotice || hiddenAvatarBelowUsesBottom) {
            null
        } else {
            findAvatarDetailsAnchor(root, holder, configuredAvatarHidden)
        }
        val avatarAnchor = if (
            position == HchatExtraSettings.POSITION_MESSAGE_BOTTOM || hiddenAvatarBelowUsesBottom
        ) {
            null
        } else {
            resolvedAvatarAnchor
        }
        if (avatarAnchor == null) {
            restoreAvatarDetailsSpacingsAround(root)
        }
        val appSubtype = MessageTypeLabels.subtype(details.type, details.content, details.body)
        val cardMessage = !centeredNotice &&
            !isKnownNonCardHolder(holder) &&
            (isCardMessage(details.type, appSubtype) ||
                templateHolderClass(holder) != null)
        val bottomAnchor = if (avatarAnchor == null) {
            if (cardMessage) {
                // The native time/header and card may share one outer branch. Anchor below
                // that complete measured branch so details cannot split the message body.
                cardBottomAnchor(root, holder, details.type, appSubtype)
            } else {
                noticeContentAnchor(root, nativeTimeLabel, details.type)
                    ?: (if (!centeredNotice) rowContentDetailsAnchor(root, holder, nativeTimeLabel) else null)
                    ?: nativeTimeLabel?.let {
                        messageContentAnchor(holder, it) ?: timeLabelDetailsAnchor(it)
                    }
            }
        } else null
        val avatarContent = avatarAnchor
            ?.takeIf { it.hidden }
            ?.let { avatarDetailsContentView(holder, it.parent) }
        val parent: ViewGroup = avatarAnchor?.parent ?: bottomAnchor?.parent ?: return false
        if (parent !is RelativeLayout && parent !is LinearLayout &&
            parent !is android.widget.FrameLayout) return false

        val label = preferredLabel?.takeIf { it.tag == TAG_MESSAGE_DETAILS_VIEW }
            ?: findDirectMessageDetailsLabel(parent)
            ?: TextView(nativeTimeLabel?.context ?: root.context).also {
                it.tag = TAG_MESSAGE_DETAILS_VIEW
            }
        if (label.parent !== parent) {
            removeTaggedMessageDetailsViews(root, keep = label)
            val previousParent = label.parent as? ViewGroup
            previousParent?.removeView(label)
            MessageDetailsFinderColumn.restore(previousParent)
        }
        rememberMessageDetailsLabel(label)
        applyMessageDetailsLabel(label, details)
        if (config.clickShow) {
            if (!label.isClickable) label.setOnClickListener(messageDetailsClick)
        } else if (label.isClickable) {
            label.setOnClickListener(null)
            label.isClickable = false
        }
        val preserveTail = if (avatarAnchor == null) prepareTailLayoutRepair(root) else null
        val inserted = if (avatarAnchor != null) {
            addAvatarDetailsView(root, avatarAnchor, avatarContent, label, position, details.isSelf)
        } else {
            addBottomDetailsView(
                root,
                parent,
                bottomAnchor?.layoutView ?: return false,
                bottomAnchor.alignmentView,
                label,
                details,
                configuredAvatarHidden || resolvedAvatarAnchor?.hidden == true
            )
        }
        if (inserted) preserveTail?.invoke()
        if (inserted) {
            rememberMessageDetailsBinding(label, root, nativeTimeLabel, holder, nativeMessage, details)
            if (cardMessage && avatarAnchor == null) {
                observeCardDetailsLayout(root, label)
            } else {
                observeMessageDetailsAttachment(root, label)
            }
        } else {
            // A failed layout attempt must not leave a temporary label in an inner card
            // container while the pre-draw retry is pending.
            removeMessageDetailsLabel(label)
        }
        return inserted
    }

    private val tailRepairTokens = MessageWeakMap<ViewGroup, Any>()
    private val tailTouchMethods = messageConcurrentSet<Method>()
    private val tailRepairs = MessageWeakMap<ViewGroup, () -> Unit>()
    @Synchronized
    private fun installTailTouchHook(touchMethod: Method): Boolean {
        if (destroyed) return false
        if (touchMethod in tailTouchMethods) return true
        context.modify(touchMethod) { call ->
            val event = call.argument(0) as? MotionEvent
            if (event?.actionMasked == MotionEvent.ACTION_DOWN && active()) {
                val touched = call.receiver() as? ViewGroup
                if (touched != null && isScrollingContainer(touched)) {
                    tailRepairs[touched]?.invoke()
                    tailLastTouch[touched] = SystemClock.uptimeMillis()
                }
            }
            call.proceed()
        }
        tailTouchMethods.add(touchMethod)
        return true
    }
    private val tailLastTouch = MessageWeakMap<ViewGroup, Long>()
    private fun prepareTailLayoutRepair(root: View): (() -> Unit)? {
        val list = root.parent as? ViewGroup ?: return null
        if (!isScrollingContainer(list) || root.height <= 0 || list.height <= 0 ||
            list.canScrollVertically(1)) return null
        if (SystemClock.uptimeMillis() - (tailLastTouch[list] ?: 0L) < 1500L) return null
        for (index in 0 until list.childCount) {
            val child = list.getChildAt(index)
            if (child !== root && child.visibility == View.VISIBLE && child.bottom > root.bottom) return null
        }
        // Hook the actual dispatch implementation, without replacing the host's touch listener.
        val touchMethod = runCatching {
            list.javaClass.getMethod("dispatchTouchEvent", MotionEvent::class.java)
        }.getOrNull() ?: return null
        // The verified 3180 RecyclerView inherits the worker-installed ViewGroup target.
        // An unknown override skips this optional correction instead of installing on the UI thread.
        if (touchMethod !in tailTouchMethods) return null
        // Do not continually extend the correction window when layout observers reinsert a label.
        if (tailRepairTokens.containsKey(list)) return null
        val repairToken = Any()
        val bindToken = messageDetailsBindToken(root)
        val rowRef = WeakReference(root)
        val listRef = WeakReference(list)
        return {
            tailRepairTokens[list] = repairToken
            val deadline = SystemClock.uptimeMillis() + 1500L
            var corrections = 0
            var finished = false
            val observer = list.viewTreeObserver
            lateinit var listener: android.view.ViewTreeObserver.OnPreDrawListener
            lateinit var attach: View.OnAttachStateChangeListener
            lateinit var timeout: Runnable
            fun finish() {
                if (finished) return
                if (observer.isAlive) observer.removeOnPreDrawListener(listener)
                listRef.get()?.let { container ->
                    if (container.viewTreeObserver.isAlive) container.viewTreeObserver.removeOnPreDrawListener(listener)
                    container.removeOnAttachStateChangeListener(attach)
                    resources.cancel("message-tail-" + System.identityHashCode(container))
                    if (tailRepairTokens[container] === repairToken) {
                        tailRepairTokens.remove(container)
                        tailRepairs.remove(container)
                    }
                }
                finished = true
            }
            listener = android.view.ViewTreeObserver.OnPreDrawListener {
                val row = rowRef.get()
                val container = listRef.get()
                when {
                    finished -> true
                    row == null || container == null -> { finish(); true }
                    tailRepairTokens[container] !== repairToken -> { finish(); true }
                    !isCurrentMessageDetailsBind(row, bindToken) || row.parent !== container -> {
                        finish(); true
                    }
                    !row.isAttachedToWindow || !container.isShown -> { finish(); true }
                    SystemClock.uptimeMillis() > deadline || corrections >= 6 -> { finish(); true }
                    else -> {
                        var bottommost = true
                        for (index in 0 until container.childCount) {
                            val child = container.getChildAt(index)
                            if (child !== row && child.visibility == View.VISIBLE && child.bottom > row.bottom) bottommost = false
                        }
                        if (!bottommost) {
                            finish()
                            true
                        } else {
                            // Pre-draw runs after measure/layout. Pending layout requests alone must
                            // not reject valid geometry, as the previous timed repair did.
                            val delta = row.bottom - (container.height - container.paddingBottom)
                            if (delta > 1 && container.canScrollVertically(1)) {
                                val before = row.bottom
                                corrections++
                                container.scrollBy(0, delta)
                                if (row.bottom != before) {
                                    // Discard only a frame actually moved by this correction.
                                    container.postInvalidateOnAnimation()
                                    false
                                } else true
                            } else true
                        }
                    }
                }
            }
            attach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = Unit
                override fun onViewDetachedFromWindow(view: View) { finish() }
            }
            timeout = Runnable { finish() }
            tailRepairs[list] = { finish() }
            if (observer.isAlive) {
                list.addOnAttachStateChangeListener(attach)
                observer.addOnPreDrawListener(listener)
                // 投递被拒则超时兜底不存在：必须立刻 finish，否则 preDraw 与 attach 监听永远挂着。
                if (!resources.postDelayed("message-tail-" + System.identityHashCode(list), 1550L) { timeout.run() }) finish()
            } else finish()
        }
    }
    private fun observeCardDetailsLayout(root: View, label: TextView) {
        messageDetailsLayoutCallbacks.observe(root, label) { currentRoot, currentLabel ->
            if (!active() || !messageDetailsConfig.enabled) return@observe
            val binding = synchronized(messageDetailsBindings) { messageDetailsBindings[currentLabel]?.get() }
                ?: return@observe
            if (binding.root !== currentRoot) return@observe
            runCatching {
                insertMessageDetailsLabel(
                    currentRoot, binding.nativeTimeLabel, binding.holder, binding.details,
                    preferredLabel = currentLabel, nativeMessage = binding.nativeMessage
                )
            }.onFailure { logger("消息卡片布局恢复失败", it) }
        }
    }

    private fun observeMessageDetailsAttachment(root: View, label: TextView) {
        val reference = WeakReference(label)
        val token = messageDetailsBindToken(root)
        messageDetailsAttachCallbacks.observe(root) { attached ->
            if (!isCurrentMessageDetailsBind(attached, token)) return@observe
            val currentLabel = reference.get() ?: return@observe
            val binding = synchronized(messageDetailsBindings) { messageDetailsBindings[currentLabel]?.get() }
                ?: return@observe
            if (binding.root !== attached) return@observe
            runCatching {
                insertMessageDetailsLabel(
                    attached, binding.nativeTimeLabel, binding.holder, binding.details,
                    preferredLabel = currentLabel, nativeMessage = binding.nativeMessage
                )
            }.onFailure { logger("消息详情重新附着校验失败", it) }
        }
    }

    private fun findDirectMessageDetailsLabel(parent: ViewGroup): TextView? {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            if (child is TextView && child.tag == TAG_MESSAGE_DETAILS_VIEW) return child
        }
        return null
    }

    private fun applyMessageDetailsLabel(label: TextView, details: MessageDetails) {
        val text = formatMessageDetailsLabel(details)
        if (!TextUtils.equals(label.text, text)) {
            label.text = text
        }
        applyMessageDetailsColors(label)
        if (label.alpha != 1f) label.alpha = 1f
        if (!label.includeFontPadding) label.includeFontPadding = true
        val horizontalPadding = dp(label.context, 4f)
        val verticalPadding = dp(label.context, 2f)
        if (label.paddingLeft != horizontalPadding || label.paddingTop != verticalPadding ||
            label.paddingRight != horizontalPadding || label.paddingBottom != verticalPadding
        ) {
            label.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
        }
        val textSize = messageDetailsConfig.textSizeSp
        if (kotlin.math.abs(label.textSize / label.resources.displayMetrics.scaledDensity - textSize) > 0.01f) {
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
        }
    }

    private fun applyForwardedRecordLabel(label: TextView, text: String) {
        if (!TextUtils.equals(label.text, text)) label.text = text
        applyMessageDetailsColors(label)
        if (label.alpha != 1f) label.alpha = 1f
        if (!label.includeFontPadding) label.includeFontPadding = true
        val textSize = messageDetailsConfig.textSizeSp
        if (kotlin.math.abs(label.textSize / label.resources.displayMetrics.scaledDensity - textSize) > 0.01f) {
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
        }
        val horizontalPadding = dp(label.context, 4f)
        val verticalPadding = dp(label.context, 2f)
        if (label.paddingLeft != horizontalPadding || label.paddingRight != horizontalPadding ||
            label.paddingTop != verticalPadding || label.paddingBottom != verticalPadding) {
            label.setPadding(horizontalPadding, verticalPadding, horizontalPadding, verticalPadding)
        }
    }

    private fun applyMessageDetailsColors(label: TextView) {
        val textColor = messageDetailsResolvedTextColor(label.context)
        if (label.currentTextColor != textColor) label.setTextColor(textColor)
        val bgColor = messageDetailsResolvedBgColor(label.context)
        // Android clamps a radius larger than half the bounds to a capsule.
        // No layout listener, height-dependent background replacement or extra padding.
        val radius = 10_000f
        val background = label.background as? GradientDrawable
        if (background == null) {
            label.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(bgColor)
            }
        } else {
            if (background.color?.defaultColor != bgColor) background.setColor(bgColor)
            if (background.cornerRadius != radius) background.cornerRadius = radius
        }
    }

    private fun rememberMessageDetailsLabel(label: TextView) {
        synchronized(messageDetailsLabels) {
            messageDetailsLabels.add(label)
        }
    }

    private fun rememberMessageDetailsBinding(
        label: TextView,
        root: View,
        nativeTimeLabel: TextView?,
        holder: Any,
        nativeMessage: Any?,
        details: MessageDetails
    ) {
        synchronized(messageDetailsBindings) {
            val binding = MessageDetailsBinding(root, nativeTimeLabel, holder, nativeMessage, details)
            label.setTag(TAG_MESSAGE_BINDING, binding)
            messageDetailsBindings[label] = WeakReference(binding)
        }
        synchronized(messageDetailsBindTokens) {
            val token = messageDetailsBindTokens.getOrPut(root) { RowBind() }
            if (token.label?.get() !== label) token.label = WeakReference(label)
        }
    }

    private fun addAvatarDetailsView(
        root: View,
        target: AvatarDetailsAnchor,
        content: View?,
        label: TextView,
        position: String,
        isSelf: Boolean
    ): Boolean {
        val parent = target.parent
        val oldParent = label.parent as? ViewGroup
        val alreadyAttached = oldParent === parent
        if (oldParent != null && !alreadyAttached) oldParent.removeView(label)
        val gap = dp(label.context, messageDetailsConfig.avatarGapDp.toFloat())
        val previousParams = label.layoutParams as? RelativeLayout.LayoutParams
        val params = previousParams?.takeIf { alreadyAttached && it.rules.all { rule -> rule == 0 } }
            ?: RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT
            )
        configureAvatarDetailsLabel(label)
        if (label.translationX != 0f) label.translationX = 0f
        if (label.translationY != 0f) label.translationY = 0f
        if (label.gravity != Gravity.CENTER) label.gravity = Gravity.CENTER
        if (label.textAlignment != View.TEXT_ALIGNMENT_CENTER) {
            label.textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        if (!alreadyAttached || target.hidden) label.visibility = View.INVISIBLE
        measureAvatarDetailsLabel(label)
        val initialReservedSpace = if (position == HchatExtraSettings.POSITION_AVATAR_ABOVE) {
            label.measuredHeight + gap
        } else {
            0
        }
        applyAvatarDetailsSpacing(root, parent, position, initialReservedSpace)
        if (!alreadyAttached) {
            parent.addView(label, params)
        } else if (params !== previousParams) {
            label.layoutParams = params
        }
        if (!scheduleAvatarDetailsPosition(label, root, target, content, position, gap, isSelf, 0)) {
            parent.removeView(label)
            restoreAvatarDetailsSpacingsAround(root)
            return false
        }
        refreshMessageDetailsColorsAfterAttach(label, newlyAttached = !alreadyAttached)
        return true
    }

    private fun scheduleAvatarDetailsPosition(
        label: TextView,
        root: View,
        target: AvatarDetailsAnchor,
        content: View?,
        position: String,
        gap: Int,
        isSelf: Boolean,
        attempt: Int
    ): Boolean {
        val parent = target.parent
        val token = messageDetailsBindToken(root)
        return messageDetailsPositionListeners.schedule(label, parent) {
            if (!isCurrentMessageDetailsLabel(label, root, parent, token)) return@schedule
            when (positionAvatarDetailsLabel(label, root, target, content, position, gap, isSelf, attempt >= 2)) {
                AvatarPositionResult.STABLE -> label.visibility = View.VISIBLE
                AvatarPositionResult.NEEDS_LAYOUT -> {
                    layoutAvatarDetailsLabelNow(label, parent)
                    label.visibility = View.VISIBLE
                    if (attempt < MESSAGE_DETAILS_POSITION_MAX_RETRY) {
                        scheduleAvatarDetailsPosition(label, root, target, content, position, gap, isSelf, attempt + 1)
                    }
                }
                AvatarPositionResult.UNAVAILABLE -> {
                    if (attempt < MESSAGE_DETAILS_POSITION_MAX_RETRY) {
                        scheduleAvatarDetailsPosition(label, root, target, content, position, gap, isSelf, attempt + 1)
                    } else {
                        removeMessageDetailsLabel(label)
                        restoreAvatarDetailsSpacingsAround(root)
                    }
                }
            }
        }
    }

    private fun layoutAvatarDetailsLabelNow(label: TextView, parent: RelativeLayout) {
        val params = label.layoutParams as? RelativeLayout.LayoutParams ?: return
        val width = params.width.takeIf { it > 0 } ?: label.measuredWidth
        val height = label.measuredHeight
        if (width <= 0 || height <= 0) return
        val left = parent.paddingLeft + params.leftMargin
        val top = parent.paddingTop + params.topMargin
        label.layout(left, top, left + width, top + height)
    }

    private fun applyAvatarDetailsSpacing(
        root: View,
        parent: RelativeLayout,
        position: String,
        space: Int
    ) {
        restoreAvatarDetailsSpacingsAround(root, keep = parent)
        val existing = synchronized(avatarDetailsSpacings) { avatarDetailsSpacings[parent] }
        val originalTop = existing?.originalTop ?: parent.paddingTop
        val originalBottom = existing?.originalBottom ?: parent.paddingBottom
        val reserved = space.coerceAtLeast(0)
        val appliedTop = originalTop + if (position == HchatExtraSettings.POSITION_AVATAR_ABOVE) reserved else 0
        val appliedBottom = originalBottom + if (position == HchatExtraSettings.POSITION_AVATAR_BELOW) reserved else 0
        val originalClipToPadding = existing?.originalClipToPadding ?: parent.clipToPadding
        val clipStates = existing?.clipStates ?: disableAvatarDetailsClipping(root, parent)
        clipStates.forEach { state -> state.view.get()?.clipChildren = false }
        if (parent.paddingTop != appliedTop || parent.paddingBottom != appliedBottom) {
            parent.setPadding(parent.paddingLeft, appliedTop, parent.paddingRight, appliedBottom)
        }
        parent.clipToPadding = false
        synchronized(avatarDetailsSpacings) {
            avatarDetailsSpacings[parent] = AvatarDetailsSpacing(
                originalTop,
                originalBottom,
                appliedTop,
                appliedBottom,
                originalClipToPadding,
                clipStates
            )
        }
    }

    private fun disableAvatarDetailsClipping(root: View, parent: RelativeLayout): List<AvatarDetailsClipState> {
        val states = ArrayList<AvatarDetailsClipState>()
        var current: View? = parent
        while (current != null && current !== root) {
            if (current is ViewGroup) {
                states += AvatarDetailsClipState(WeakReference(current), current.clipChildren)
                current.clipChildren = false
            }
            current = current.parent as? View
        }
        return states
    }

    private fun expandAvatarAboveSpacing(parent: RelativeLayout, extra: Int): Boolean {
        if (extra <= 0) return false
        val spacing = synchronized(avatarDetailsSpacings) { avatarDetailsSpacings[parent] } ?: return false
        val updated = spacing.copy(appliedTop = spacing.appliedTop + extra)
        parent.setPadding(parent.paddingLeft, updated.appliedTop, parent.paddingRight, updated.appliedBottom)
        synchronized(avatarDetailsSpacings) {
            avatarDetailsSpacings[parent] = updated
        }
        return true
    }

    private fun expandAvatarBelowSpacing(parent: RelativeLayout, extra: Int): Boolean {
        if (extra <= 0) return false
        val spacing = synchronized(avatarDetailsSpacings) { avatarDetailsSpacings[parent] } ?: return false
        if (spacing.appliedBottom != spacing.originalBottom) return false
        val updated = spacing.copy(appliedBottom = spacing.appliedBottom + extra)
        parent.setPadding(parent.paddingLeft, updated.appliedTop, parent.paddingRight, updated.appliedBottom)
        synchronized(avatarDetailsSpacings) {
            avatarDetailsSpacings[parent] = updated
        }
        return true
    }

    private fun restoreAvatarDetailsSpacingsAround(root: View, keep: RelativeLayout? = null) {
        val entries = synchronized(avatarDetailsSpacings) {
            if (avatarDetailsSpacings.isEmpty()) return
            var matches: ArrayList<Pair<RelativeLayout, AvatarDetailsSpacing>>? = null
            for ((parent, spacing) in avatarDetailsSpacings) {
                if (parent === keep || !isViewWithinRoot(parent, root)) continue
                if (matches == null) matches = ArrayList(1)
                matches.add(parent to spacing)
            }
            matches ?: return
        }
        var failure: Throwable? = null
        entries.forEach { (parent, spacing) ->
            try {
                restoreAvatarDetailsSpacing(parent, spacing)
                synchronized(avatarDetailsSpacings) { avatarDetailsSpacings.remove(parent) }
            } catch (error: Throwable) {
                if (failure == null) failure = error else failure?.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }

    private fun restoreAvatarDetailsSpacing(parent: RelativeLayout, spacing: AvatarDetailsSpacing) {
        val restoredTop = if (parent.paddingTop == spacing.appliedTop) spacing.originalTop else parent.paddingTop
        val restoredBottom = if (parent.paddingBottom == spacing.appliedBottom) {
            spacing.originalBottom
        } else {
            parent.paddingBottom
        }
        if (restoredTop != parent.paddingTop || restoredBottom != parent.paddingBottom) {
            parent.setPadding(parent.paddingLeft, restoredTop, parent.paddingRight, restoredBottom)
        }
        parent.clipToPadding = spacing.originalClipToPadding
        var failure: Throwable? = null
        spacing.clipStates.forEach { state ->
            val view = state.view.get() ?: return@forEach
            try {
                if (!view.clipChildren) view.clipChildren = state.originalClipChildren
            } catch (error: Throwable) {
                if (failure == null) failure = error else failure?.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }

    private fun isViewWithinRoot(view: View, root: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current === root) return true
            current = current.parent as? View
        }
        return false
    }

    private fun positionAvatarDetailsLabel(
        label: TextView,
        root: View,
        target: AvatarDetailsAnchor,
        content: View?,
        position: String,
        gap: Int,
        isSelf: Boolean,
        fallbackBelow: Boolean
    ): AvatarPositionResult {
        val parent = target.parent
        val positionView = target.positionView
        if (label.parent !== parent || positionView.height <= 0 || (!target.hidden && positionView.width <= 0)) {
            return AvatarPositionResult.UNAVAILABLE
        }
        measureAvatarDetailsLabel(label)
        val horizontalBounds = avatarDetailsHorizontalBounds(root, parent)
            ?: return AvatarPositionResult.UNAVAILABLE
        val avatarBounds = if (positionView === parent) {
            Rect(parent.paddingLeft, parent.paddingTop, parent.width - parent.paddingRight, parent.height - parent.paddingBottom)
        } else {
            Rect(0, 0, positionView.width, positionView.height).also {
                parent.offsetDescendantRectToMyCoords(positionView, it)
            }
        }
        val params = label.layoutParams as? RelativeLayout.LayoutParams
            ?: return AvatarPositionResult.UNAVAILABLE
        val labelWidth = label.measuredWidth
        val minLeft = horizontalBounds.left
        val maxLeft = (horizontalBounds.right - labelWidth).coerceAtLeast(minLeft)
        val contentBounds = content
            ?.takeIf { target.hidden && it.width > 0 && it.height > 0 && isViewWithinRoot(it, parent) }
            ?.let { view ->
                Rect(0, 0, view.width, view.height).also {
                    parent.offsetDescendantRectToMyCoords(view, it)
                }
            }
        val left = if (target.hidden) {
            if (isSelf) {
                (contentBounds?.right?.minus(labelWidth) ?: maxLeft).coerceIn(minLeft, maxLeft)
            } else {
                (contentBounds?.left ?: minLeft).coerceIn(minLeft, maxLeft)
            }
        } else {
            (avatarBounds.left + (avatarBounds.width() - labelWidth) / 2).coerceIn(minLeft, maxLeft)
        }
        val top = if (position == HchatExtraSettings.POSITION_AVATAR_ABOVE) {
            avatarBounds.top - label.measuredHeight - gap
        } else {
            avatarBounds.bottom + gap
        }
        if (position == HchatExtraSettings.POSITION_AVATAR_BELOW) {
            val overflow = top + label.measuredHeight - parent.height
            if (overflow > 0 && expandAvatarBelowSpacing(parent, overflow)) {
                return AvatarPositionResult.NEEDS_LAYOUT
            }
        }
        if (top < 0 && position == HchatExtraSettings.POSITION_AVATAR_ABOVE && !fallbackBelow) {
            return if (expandAvatarAboveSpacing(parent, -top)) {
                AvatarPositionResult.NEEDS_LAYOUT
            } else {
                AvatarPositionResult.UNAVAILABLE
            }
        }
        val resolvedTop = if (top >= 0) top else avatarBounds.bottom + gap
        val resolvedLeftMargin = left - parent.paddingLeft
        val resolvedTopMargin = resolvedTop - parent.paddingTop
        if (params.width == labelWidth &&
            params.leftMargin == resolvedLeftMargin &&
            params.topMargin == resolvedTopMargin
        ) {
            return AvatarPositionResult.STABLE
        }
        params.width = labelWidth
        params.leftMargin = resolvedLeftMargin
        params.marginStart = params.leftMargin
        params.topMargin = resolvedTopMargin
        label.layoutParams = params
        return AvatarPositionResult.NEEDS_LAYOUT
    }

    private fun configureAvatarDetailsLabel(label: TextView) {
        if (label.maxLines != 1) {
            label.setSingleLine(true)
            label.maxLines = 1
            label.setHorizontallyScrolling(false)
        }
        if (label.ellipsize != null) label.ellipsize = null
        if (label.minWidth != 0) label.minWidth = 0
        if (label.maxWidth != Int.MAX_VALUE) label.maxWidth = Int.MAX_VALUE
    }

    private fun measureAvatarDetailsLabel(label: TextView) {
        label.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
    }

    private fun avatarDetailsHorizontalBounds(root: View, parent: RelativeLayout): Rect? {
        val rootWidth = root.width.takeIf { it > 0 } ?: root.measuredWidth.takeIf { it > 0 }
        if (rootWidth != null && root is ViewGroup && isViewWithinRoot(parent, root)) {
            val bounds = Rect(0, 0, rootWidth, root.height.coerceAtLeast(1))
            if (root !== parent) {
                root.offsetRectIntoDescendantCoords(parent, bounds)
            }
            if (bounds.width() > 0) return bounds
        }
        val parentWidth = parent.width.takeIf { it > 0 } ?: parent.measuredWidth.takeIf { it > 0 }
            ?: return null
        return Rect(0, 0, parentWidth, parent.height.coerceAtLeast(1))
    }

    private fun addBottomDetailsView(
        root: View,
        parent: ViewGroup,
        content: View,
        alignmentView: View,
        label: TextView,
        details: MessageDetails,
        avatarHidden: Boolean
    ): Boolean {
        // In a horizontal header, index-after means beside the merchant, never below a card.
        if (parent is LinearLayout && parent.orientation != LinearLayout.VERTICAL) return false
        if (label.maxLines != Int.MAX_VALUE) {
            label.setSingleLine(false)
            label.maxLines = Int.MAX_VALUE
            label.setHorizontallyScrolling(false)
        }
        if (label.ellipsize != null) label.ellipsize = null
        if (label.maxWidth != Int.MAX_VALUE) label.maxWidth = Int.MAX_VALUE
        val oldParent = label.parent as? ViewGroup
        val alreadyAttached = oldParent === parent
        if (oldParent != null && !alreadyAttached) oldParent.removeView(label)
        val config = messageDetailsConfig
        if (isCenteredNotice(details.type)) {
            return addCenteredDetailsView(parent, content, label)
        }
        val edge = dp(label.context, config.leftMarginDp.toFloat())
        val right = dp(label.context, config.rightMarginDp.toFloat())
        if (label.translationX != 0f) label.translationX = 0f
        if (label.translationY != 0f) label.translationY = 0f
        if (parent is RelativeLayout) {
            ensureViewId(content)
            val expectedParams = RelativeLayout.LayoutParams(
                RelativeLayout.LayoutParams.WRAP_CONTENT,
                RelativeLayout.LayoutParams.WRAP_CONTENT
            )
            expectedParams.addRule(RelativeLayout.BELOW, content.id)
            expectedParams.topMargin = dp(label.context, 2f)
            if (details.isSelf) {
                if (avatarHidden) {
                    expectedParams.addRule(RelativeLayout.ALIGN_PARENT_END)
                    (label.layoutParams as? RelativeLayout.LayoutParams)?.let { current ->
                        expectedParams.marginEnd = current.marginEnd
                        expectedParams.rightMargin = current.rightMargin
                    }
                } else {
                    expectedParams.addRule(RelativeLayout.ALIGN_PARENT_END)
                    expectedParams.marginEnd = right
                    expectedParams.rightMargin = right
                }
                if (label.gravity != Gravity.END) label.gravity = Gravity.END
                if (label.textAlignment != View.TEXT_ALIGNMENT_TEXT_END) {
                    label.textAlignment = View.TEXT_ALIGNMENT_TEXT_END
                }
            } else {
                if (avatarHidden) {
                    expectedParams.addRule(RelativeLayout.ALIGN_PARENT_START)
                    (label.layoutParams as? RelativeLayout.LayoutParams)?.let { current ->
                        expectedParams.marginStart = current.marginStart
                        expectedParams.leftMargin = current.leftMargin
                    }
                } else {
                    expectedParams.addRule(RelativeLayout.ALIGN_PARENT_START)
                    expectedParams.marginStart = edge
                    expectedParams.leftMargin = edge
                }
                if (label.gravity != Gravity.START) label.gravity = Gravity.START
                if (label.textAlignment != View.TEXT_ALIGNMENT_TEXT_START) {
                    label.textAlignment = View.TEXT_ALIGNMENT_TEXT_START
                }
            }
            // Alignment may be cancelled during recycling; it must never own visibility.
            val expectedVisibility = View.VISIBLE
            if (label.visibility != expectedVisibility) label.visibility = expectedVisibility
            if (!alreadyAttached) {
                parent.addView(label, expectedParams)
            } else if (!sameRelativeLayoutParams(label.layoutParams, expectedParams, label.layoutDirection)) {
                label.layoutParams = expectedParams
            }
            if (avatarHidden) {
                scheduleBottomDetailsAlignment(label, root, parent, alignmentView, details.isSelf, 0)
            } else {
                messageDetailsPositionListeners.cancel(label)
            }
            refreshMessageDetailsColorsAfterAttach(label, newlyAttached = !alreadyAttached)
            return true
        }
        val params = ViewGroup.MarginLayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = dp(label.context, 2f)
        if (details.isSelf) {
            if (!avatarHidden) params.marginEnd = right
            if (label.gravity != Gravity.END) label.gravity = Gravity.END
            if (label.textAlignment != View.TEXT_ALIGNMENT_TEXT_END) {
                label.textAlignment = View.TEXT_ALIGNMENT_TEXT_END
            }
        } else {
            if (!avatarHidden) params.marginStart = edge
            if (label.gravity != Gravity.START) label.gravity = Gravity.START
            if (label.textAlignment != View.TEXT_ALIGNMENT_TEXT_START) {
                label.textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            }
        }
        when (parent) {
            is android.widget.FrameLayout -> {
                // Card branches can finish binding before their first layout. Treat zero
                // geometry as pending; otherwise topMargin becomes 2dp and the details
                // label is incorrectly accepted at the top of the message row.
                if (content.parent !== parent || parent.width <= 0 ||
                    content.width <= 0 || content.bottom <= 0
                ) {
                    return false
                }
                val frameParams = android.widget.FrameLayout.LayoutParams(params).apply {
                    gravity = Gravity.TOP or if (details.isSelf) Gravity.END else Gravity.START
                    topMargin = content.bottom + dp(label.context, 2f)
                    if (details.isSelf) {
                        marginEnd = parent.width - content.right
                        rightMargin = marginEnd
                    } else {
                        marginStart = content.left
                        leftMargin = marginStart
                    }
                }
                if (!alreadyAttached) {
                    parent.addView(label, frameParams)
                } else if (label.layoutParams !is android.widget.FrameLayout.LayoutParams) {
                    label.layoutParams = frameParams
                } else if (label.layoutParams != frameParams) {
                    label.layoutParams = frameParams
                }
                if (label.visibility != View.VISIBLE) label.visibility = View.VISIBLE
                messageDetailsPositionListeners.cancel(label)
                refreshMessageDetailsColorsAfterAttach(label, newlyAttached = !alreadyAttached)
            }
            is LinearLayout -> {
                val linearParams = if (parent is MessageDetailsFinderColumn) {
                    parent.timeLayoutParams(label, details.isSelf, params.topMargin,
                        (root.width - root.paddingLeft - root.paddingRight - edge - right).coerceAtLeast(content.width))
                } else LinearLayout.LayoutParams(params)
                linearParams.gravity = if (details.isSelf) Gravity.END else Gravity.START
                if (avatarHidden && parent !is MessageDetailsFinderColumn) {
                    (label.layoutParams as? ViewGroup.MarginLayoutParams)?.let { current ->
                        if (details.isSelf) {
                            linearParams.marginEnd = current.marginEnd
                            linearParams.rightMargin = current.rightMargin
                        } else {
                            linearParams.marginStart = current.marginStart
                            linearParams.leftMargin = current.leftMargin
                        }
                    }
                    if (label.visibility != View.VISIBLE) label.visibility = View.VISIBLE
                } else {
                    if (label.visibility != View.VISIBLE) label.visibility = View.VISIBLE
                }
                val contentIndex = parent.indexOfChild(content)
                val expectedIndex = contentIndex.takeIf { it >= 0 }?.plus(1) ?: parent.childCount
                if (!alreadyAttached) {
                    parent.addView(label, expectedIndex, linearParams)
                } else {
                    val currentIndex = parent.indexOfChild(label)
                    if (currentIndex != expectedIndex) {
                        parent.removeView(label)
                        val insertAt = parent.indexOfChild(content).takeIf { it >= 0 }?.plus(1)
                            ?: parent.childCount
                        parent.addView(label, insertAt, linearParams)
                    } else if (!sameLinearLayoutParams(label.layoutParams, linearParams)) {
                        label.layoutParams = linearParams
                    }
                }
                if (avatarHidden && parent !is MessageDetailsFinderColumn) {
                    scheduleBottomDetailsAlignment(label, root, parent, alignmentView, details.isSelf, 0)
                } else {
                    messageDetailsPositionListeners.cancel(label)
                }
                refreshMessageDetailsColorsAfterAttach(label, newlyAttached = !alreadyAttached)
            }
            else -> return false
        }
        return true
    }

    private fun scheduleBottomDetailsAlignment(
        label: TextView,
        root: View,
        parent: ViewGroup,
        alignmentView: View,
        isSelf: Boolean,
        attempt: Int
    ) {
        val token = messageDetailsBindToken(root)
        if (!messageDetailsPositionListeners.schedule(label, parent) {
            if (!isCurrentMessageDetailsLabel(label, root, parent, token)) return@schedule
            if (positionBottomDetailsLabel(label, parent, alignmentView, isSelf)) {
                label.visibility = View.VISIBLE
            } else if (attempt < MESSAGE_DETAILS_POSITION_MAX_RETRY) {
                scheduleBottomDetailsAlignment(label, root, parent, alignmentView, isSelf, attempt + 1)
            } else {
                label.visibility = View.VISIBLE
            }
        }) {
            label.visibility = View.VISIBLE
        }
    }

    private fun positionBottomDetailsLabel(
        label: TextView,
        parent: ViewGroup,
        alignmentView: View,
        isSelf: Boolean
    ): Boolean {
        if (label.parent !== parent || parent.width <= 0 || alignmentView.width <= 0 ||
            !isViewWithinRoot(alignmentView, parent)
        ) {
            return false
        }
        val bounds = Rect(0, 0, alignmentView.width, alignmentView.height)
        parent.offsetDescendantRectToMyCoords(alignmentView, bounds)
        val params = label.layoutParams as? ViewGroup.MarginLayoutParams ?: return false
        var changed = false
        if (isSelf) {
            val margin = (parent.width - parent.paddingRight - bounds.right).coerceAtLeast(0)
            if (params.marginEnd != margin || params.rightMargin != margin) {
                params.marginEnd = margin
                params.rightMargin = margin
                changed = true
            }
        } else {
            val margin = (bounds.left - parent.paddingLeft).coerceAtLeast(0)
            if (params.marginStart != margin || params.leftMargin != margin) {
                params.marginStart = margin
                params.leftMargin = margin
                changed = true
            }
        }
        if (changed) label.layoutParams = params
        return true
    }

    private fun refreshMessageDetailsColorsAfterAttach(label: TextView, newlyAttached: Boolean) {
        if (!newlyAttached) return
        if (destroyed) return
        applyMessageDetailsColors(label)
        messageDetailsColorListeners.schedule(label, label) {
            if (active() && label.parent != null && label.tag == TAG_MESSAGE_DETAILS_VIEW) {
                applyMessageDetailsColors(label)
            }
        }
    }

    private fun sameRelativeLayoutParams(
        current: ViewGroup.LayoutParams?,
        expected: RelativeLayout.LayoutParams,
        layoutDirection: Int
    ): Boolean {
        val value = current as? RelativeLayout.LayoutParams ?: return false
        // RelativeLayout resolves START/END into LEFT/RIGHT in the installed params.
        // Compare in the same direction, without changing the installed params.
        val resolved = RelativeLayout.LayoutParams(value)
        resolved.resolveLayoutDirection(layoutDirection)
        expected.resolveLayoutDirection(layoutDirection)
        return resolved.width == expected.width &&
            resolved.height == expected.height &&
            resolved.leftMargin == expected.leftMargin &&
            resolved.topMargin == expected.topMargin &&
            resolved.rightMargin == expected.rightMargin &&
            resolved.bottomMargin == expected.bottomMargin &&
            resolved.marginStart == expected.marginStart &&
            resolved.marginEnd == expected.marginEnd &&
            resolved.alignWithParent == expected.alignWithParent &&
            resolved.rules.contentEquals(expected.rules)
    }

    private fun sameLinearLayoutParams(current: ViewGroup.LayoutParams?, expected: LinearLayout.LayoutParams): Boolean {
        val value = current as? LinearLayout.LayoutParams ?: return false
        return value.width == expected.width &&
            value.height == expected.height &&
            value.leftMargin == expected.leftMargin &&
            value.topMargin == expected.topMargin &&
            value.rightMargin == expected.rightMargin &&
            value.bottomMargin == expected.bottomMargin &&
            value.marginStart == expected.marginStart &&
            value.marginEnd == expected.marginEnd &&
            value.gravity == expected.gravity &&
            value.weight == expected.weight
    }

    private fun messageBindPosition(args: Array<Any?>?): Int? {
        args ?: return null
        return args.getOrNull(2) as? Int
            ?: args.firstOrNull { it is Int } as? Int
    }

    private fun messageBindHolder(args: Array<Any?>?): Any? {
        args ?: return null
        return args.getOrNull(0)?.takeIf { findRootView(it) != null }
            ?: args.firstOrNull { arg -> arg != null && findRootView(arg) != null }
    }

    private fun resolveMessageFromAdapter(bindObject: Any?, position: Int?): Any? {
        if (bindObject == null || position == null) return null
        val adapter = chattingAdapterFromBindObject(bindObject) ?: return null
        return resolveNativeMessage(adapterItem(adapter, position))
    }

    private fun chattingAdapterFromBindObject(source: Any): Any? {
        val adapterClass = chattingDataAdapterClass ?: return null
        if (adapterClass.isInstance(source)) return source
        itemListFieldCache[source.javaClass]?.let { field ->
            KavaReflector.readField(field, source)?.let { return it }
        }
        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            for (field in declaredFields(current)) {
                if (!adapterClass.isAssignableFrom(field.type)) continue
                val value = KavaReflector.readField(field, source) ?: continue
                if (hasGetItemMethod(value.javaClass)) {
                    itemListFieldCache[source.javaClass] = field
                    return value
                }
            }
            current = current.superclass
        }
        return null
    }

    private fun hasGetItemMethod(clazz: Class<*>): Boolean {
        return methodsRecursive(clazz).any { method ->
            method.name == "getItem" &&
                method.parameterTypes.size == 1 &&
                (method.parameterTypes[0] == Integer.TYPE || method.parameterTypes[0] == java.lang.Integer::class.java)
        }
    }

    private fun findRootView(holder: Any): View? {
        bindingContract?.let { return if (it.itemView.declaringClass.isInstance(holder)) it.itemView.get(holder) as? View else null }
        return KavaReflector.readField(findRootField(holder.javaClass), holder) as? View
    }

    private fun findRootField(clazz: Class<*>): Field? {
        holderRootFieldCache[clazz]?.let { return it }
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val field = declaredFields(current).firstOrNull {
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

    private fun findHolderTextView(holder: Any, fieldName: String, cache: MessageConcurrentMap<Class<*>, Field>): TextView? {
        cache[holder.javaClass]?.let { return KavaReflector.readField(it, holder) as? TextView }
        val field = fieldsRecursive(holder.javaClass).firstOrNull {
            it.name == fieldName && TextView::class.java.isAssignableFrom(it.type)
        } ?: return null
        cache[holder.javaClass] = field
        return KavaReflector.readField(field, holder) as? TextView
    }

    private fun findHolderView(
        holder: Any,
        fieldName: String,
        cache: MessageConcurrentMap<Class<*>, Field>
    ): View? {
        cache[holder.javaClass]?.let { return KavaReflector.readField(it, holder) as? View }
        val field = fieldsRecursive(holder.javaClass).firstOrNull {
            it.name == fieldName && View::class.java.isAssignableFrom(it.type)
        } ?: return null
        cache[holder.javaClass] = field
        return KavaReflector.readField(field, holder) as? View
    }

    private fun findHolderAvatarView(holder: Any): View? {
        holderAvatarFieldCache[holder.javaClass]?.let {
            return KavaReflector.readField(it, holder) as? View
        }
        val fields = fieldsRecursive(holder.javaClass)
            .filter { View::class.java.isAssignableFrom(it.type) }
        val field = fields.firstOrNull { it.name.equals("avatarIV", ignoreCase = true) }
            ?: fields.firstOrNull { it.name.contains("avatar", ignoreCase = true) }
            ?: return null
        holderAvatarFieldCache[holder.javaClass] = field
        return KavaReflector.readField(field, holder) as? View
    }

    private fun findAvatarDetailsAnchor(
        root: View,
        holder: Any,
        expectedHidden: Boolean = false
    ): AvatarDetailsAnchor? {
        // Some message holders keep several avatar fields and reuse the same holder class.
        // Prefer the avatar that is actually attached to this message row so a cached field
        // from another layout variant cannot move the label to a different horizontal anchor.
        val holderAvatar = findHolderAvatarView(holder)
            ?.takeIf { isViewWithinRoot(it, root) }
        val avatar = holderAvatar?.takeIf {
            it.javaClass.name == CHATTING_AVATAR_VIEW_CLASS &&
                (expectedHidden || isVisibleAvatar(it))
        } ?: findChattingAvatarView(root)
            ?: holderAvatar
            ?: return null
        var child = avatar
        var relativeParent: RelativeLayout? = null
        var mask: View? = null
        val directParent = avatar.parent as? View
        while (child !== root) {
            val parent = child.parent as? ViewGroup ?: return null
            if (parent.javaClass.name == MASK_LAYOUT_CLASS) {
                mask = parent
            }
            if (parent is RelativeLayout) {
                relativeParent = parent
            }
            if (parent === root) {
                val targetParent = relativeParent ?: return null
                val hidden = expectedHidden || avatar.visibility != View.VISIBLE || mask?.layoutParams?.width == 0
                val positionView = if (hidden) mask ?: directParent ?: avatar else avatar
                return AvatarDetailsAnchor(targetParent, positionView, hidden)
            }
            if (isScrollingContainer(parent)) return null
            child = parent
        }
        return null
    }

    private fun findChattingAvatarView(root: View): View? {
        findChattingAvatarView(root, visibleOnly = true)?.let { return it }
        return findChattingAvatarView(root, visibleOnly = false)
    }

    private fun findChattingAvatarView(root: View, visibleOnly: Boolean): View? {
        var remaining = 256
        fun find(view: View, depth: Int): View? {
            if (remaining-- <= 0 || depth > 16) return null
            if (view.javaClass.name == CHATTING_AVATAR_VIEW_CLASS && (!visibleOnly || isVisibleAvatar(view))) {
                return view
            }
            if (view !is ViewGroup) return null
            for (index in 0 until view.childCount) {
                if (remaining <= 0) break
                find(view.getChildAt(index), depth + 1)?.let { return it }
            }
            return null
        }
        return find(root, 0)
    }

    private fun isVisibleAvatar(view: View): Boolean {
        return view.visibility == View.VISIBLE &&
            (view.width > 0 || view.measuredWidth > 0) &&
            (view.height > 0 || view.measuredHeight > 0)
    }

    private fun isScrollingContainer(view: View): Boolean {
        val name = view.javaClass.name
        return name.contains("RecyclerView") || name.contains("ListView") || name.contains("ScrollView")
    }

    private fun removeMessageDetailsLabel(label: TextView) {
        label.setOnClickListener(null)
        label.isClickable = false
        messageDetailsPositionListeners.cancel(label)
        messageDetailsColorListeners.cancel(label)
        val parent = label.parent as? ViewGroup
        parent?.removeView(label)
        MessageDetailsFinderColumn.restore(parent)
        val binding = label.getTag(TAG_MESSAGE_BINDING) as? MessageDetailsBinding
        if (binding != null) synchronized(messageDetailsBindTokens) {
            val token = messageDetailsBindTokens[binding.root]
            if (token?.label?.get() === label) token.label = null
        }
        synchronized(messageDetailsBindings) { messageDetailsBindings.remove(label) }
        label.setTag(TAG_MESSAGE_BINDING, null)
        synchronized(messageDetailsLabels) { messageDetailsLabels.remove(label) }
    }

    private fun removeTaggedMessageDetailsViews(root: View, keep: View? = null) {
        if (root !is ViewGroup) return
        var index = root.childCount - 1
        while (index >= 0) {
            // Removing a label can restore/reparent its Finder card and empty this group.
            // getChildAt is nullable when that restoration invalidates a remaining index.
            val child = root.getChildAt(index--) ?: continue
            if (child !== keep && child is TextView && child.tag == TAG_MESSAGE_DETAILS_VIEW) {
                removeMessageDetailsLabel(child)
            } else {
                val childCount = (child as? ViewGroup)?.childCount ?: 0
                if (childCount > 0) removeTaggedMessageDetailsViews(child, keep)
            }
        }
    }

    private fun adapterItem(adapter: Any, position: Int): Any? {
        if (position < 0) return null
        bindingContract?.let {
            return runCatching { it.adapterItem.invoke(adapter, position) }
                .onFailure(context::report).getOrNull()
        }
        for (method in adapterItemMethods(adapter.javaClass)) {
            KavaReflector.invoke(method, adapter, position)?.let { return it }
        }
        return adapterListItem(adapter, position)
    }

    /** Cache the ordered virtual getter candidates, including the empty plan. */
    private fun adapterItemMethods(clazz: Class<*>): List<Method> {
        itemMethodCache[clazz]?.let { return it }
        val methods = ArrayList<Method>(4)
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val method = declaredMethods(current).firstOrNull {
                it.parameterTypes.size == 1 &&
                    (it.parameterTypes[0] == Integer.TYPE || it.parameterTypes[0] == Int::class.java) &&
                    (it.name == "J0" || it.name == "getItem" || it.name == "get")
            }
            if (method != null && methods.none {
                    it.name == method.name && it.parameterTypes.contentEquals(method.parameterTypes)
                }) methods.add(method)
            current = current.superclass
        }
        val snapshot = methods.toList()
        return itemMethodCache.putIfAbsent(clazz, snapshot) ?: snapshot
    }

    private fun adapterListItem(adapter: Any, position: Int): Any? {
        itemListFieldCache[adapter.javaClass]?.let { field ->
            listItem(KavaReflector.readField(field, adapter), position)?.let { return it }
        }
        var current: Class<*>? = adapter.javaClass
        while (current != null && current != Any::class.java) {
            val field = declaredFields(current).firstOrNull {
                it.name == "K" || it.name == "items" || it.name == "data" || it.name == "list"
            }
            if (field != null) {
                itemListFieldCache[adapter.javaClass] = field
                return listItem(KavaReflector.readField(field, adapter), position)
            }
            current = current.superclass
        }
        return findNestedListItem(
            adapter,
            position,
            Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()),
            0
        )
    }

    private fun listItem(list: Any?, position: Int): Any? {
        if (list == null || position < 0) return null
        if (list is List<*> && position < list.size) return list[position]
        return KavaReflector.invoke(KavaReflector.findMethod(list.javaClass, "get", Integer.TYPE), list, position)
            ?: KavaReflector.invoke(KavaReflector.findMethod(list.javaClass, "get", Int::class.java), list, position)
    }

    private fun findNestedListItem(source: Any?, position: Int, visited: MutableSet<Any>, depth: Int): Any? {
        if (source == null || position < 0 || depth > 3 || visited.size >= 64 || !visited.add(source)) return null
        listItem(source, position)?.takeIf { resolveNativeMessage(it) != null }?.let { return it }
        val className = source.javaClass.name
        if (className.startsWith("java.") || className.startsWith("android.")) return null
        if (source is View || source is ViewGroup) return null
        for (field in messageNestedFields(source.javaClass)) {
            val value = KavaReflector.readField(field, source) ?: continue
            findNestedListItem(value, position, visited, depth + 1)?.let { return it }
        }
        return null
    }

    private fun resolveNativeMessage(source: Any?): Any? {
        if (source == null) return null
        bindingContract?.let { return it.message(source) }
        if (isLikelyNativeMessage(source) && messageId(source) > 0L) return source
        return resolveNativeMessage(
            source,
            Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()),
            0
        )
    }

    private fun resolveNativeMessage(source: Any?, visited: MutableSet<Any>, depth: Int): Any? {
        if (source == null || depth > 4 || visited.size >= 64 || !visited.add(source)) return null
        val className = source.javaClass.name
        if (isLikelyNativeMessage(source) && messageId(source) > 0L) return source
        if (className.startsWith("java.") || className.startsWith("android.")) return null
        if (source is View || source is ViewGroup) return null
        if (source is Collection<*>) {
            for (item in source.take(64)) {
                if (visited.size >= 64) break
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

    private fun messageNestedFields(type: Class<*>): List<Field> {
        return messageNestedFieldCache[type] ?: fieldsRecursive(type)
            .filter { field ->
                val fieldType = field.type
                !fieldType.isPrimitive &&
                    !fieldType.isArray &&
                    fieldType != String::class.java &&
                    !Number::class.java.isAssignableFrom(fieldType)
            }
            .also { messageNestedFieldCache.putIfAbsent(type, it) }
    }

    private fun isLikelyNativeMessage(value: Any): Boolean {
        val clazz = value.javaClass
        nativeMessageClassCache[clazz]?.let { return it }
        val result = KavaReflector.findFieldRecursive(clazz, "field_msgId") != null &&
            KavaReflector.findFieldRecursive(clazz, "field_msgSvrId") != null &&
            KavaReflector.findFieldRecursive(clazz, "field_type") != null &&
            KavaReflector.findFieldRecursive(clazz, "field_content") != null
        nativeMessageClassCache.putIfAbsent(clazz, result)
        return result
    }

    private fun messageId(message: Any): Long {
        parseLong(readMessageValue(message, "getMsgId", "field_msgId", "msgId"))
            ?.takeIf { it > 0L }?.let { return it }
        parseLong(readMessageValue(message, "getMsgID", "msgID", "id"))
            ?.takeIf { it > 0L }?.let { return it }
        parseLong(readMessageValue(message, "getId", "id", "field_msgId"))
            ?.takeIf { it > 0L }?.let { return it }
        parseLong(readMessageValue(message, "", "field_msgId", "msgId"))
            ?.takeIf { it > 0L }?.let { return it }
        parseLong(readMessageValue(message, "", "msgID", "id"))
            ?.takeIf { it > 0L }?.let { return it }
        return 0L
    }

    private fun messageType(message: Any): Int {
        return parseInt(readMessageValue(message, "getType", "field_type", "type"))
            ?: readInt(message, "field_type", "type")
    }

    private fun messageDetails(
        message: Any,
        knownType: Int? = null,
        includeContent: Boolean = false
    ): MessageDetails {
        val config = messageDetailsConfig
        val tokens = config.tokens
        val needsAtUsers = includeContent || tokens.any {
            it == "atUserList" || it == "rawAtUserList" || it == "mentionedUsers"
        }
        val type = knownType ?: messageType(message)
        // App XML determines reference/card layout even with a time-only template.
        val needsContent = includeContent || needsAtUsers || "type" in tokens || "appType" in tokens ||
            WeChatMessageTypes.isApp(type)
        val content = if (needsContent) {
            readMessageString(message, "getContent", "field_content", "content")
        } else {
            ""
        }
        val talker = if (includeContent || "talker" in tokens) {
            readMessageString(message, "getTalker", "field_talker", "talker")
        } else {
            ""
        }
        val msgSource = if (needsAtUsers) {
            readMessageString(message, "getMsgSource", "field_msgSource", "msgSource")
                .ifBlank { readMessageSourceFromLvBuffer(message) }
        } else {
            ""
        }
        val body = if (needsContent) stripGroupSenderPrefix(content) else ""
        val serverId = if (includeContent || "msgSvrId" in tokens) {
            parseLong(readMessageValue(message, "getMsgSvrId", "field_msgSvrId", "msgSvrId")) ?: 0L
        } else {
            0L
        }
        val messageId = if ("msgId" in tokens) messageId(message) else 0L
        val createTime = if ("time" in tokens || "relativeTime" in tokens || "createTime" in tokens) {
            parseLong(readMessageValue(message, "getCreateTime", "field_createTime", "createTime")) ?: 0L
        } else {
            0L
        }
        return MessageDetails(
            type = type,
            id = messageId,
            serverId = serverId,
            talker = talker,
            sender = senderOf(talker, content),
            content = content,
            body = body,
            msgSource = msgSource,
            atUserList = if (needsAtUsers) atUserList(msgSource, content) else "",
            nativeClassName = message.javaClass.simpleName,
            createTime = createTime,
            isSelf = (parseInt(readMessageValue(message, "isSend", "field_isSend", "isSend"))
                ?: parseInt(readMessageValue(message, "getIsSend", "field_isSend", "isSend"))
                ?: readInt(message, "field_isSend", "isSend")) == 1
        )
    }

    private fun showMessageDetailsDialog(context: Context, details: MessageDetails) {
        val raw = stripGroupSenderPrefix(details.content).ifBlank { details.body }.ifBlank { details.msgSource }
        if (raw.length > 512 * 1024) {
            Toast.makeText(context, "消息内容超出详情容量", Toast.LENGTH_SHORT).show()
            return
        }
        val formatted = prefs.getBoolean(HchatExtraSettings.KEY_MESSAGE_DETAILS_FORMAT_CONTENT,
            HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_FORMAT_CONTENT) || looksLikeXml(raw)
        ui.show(context, details.talker, details.nativeClassName, raw,
            if (formatted) formatXmlLikeContent(raw) else raw, mentionTargets(details))
    }
    private fun looksLikeXml(text: String): Boolean {
        val value = text.trim()
        return value.startsWith("<") && value.endsWith(">") && value.indexOf('>') > 1
    }

    private fun formatMessageDetailsLabel(details: MessageDetails): String {
        val config = messageDetailsConfig
        val createTime = details.createTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        var formattedTime: String? = null
        fun formatTime(): String {
            return formattedTime ?: LocalDateTime
                .ofInstant(Instant.ofEpochMilli(createTime), ZoneId.systemDefault())
                .format(config.timeFormatter)
                .also { formattedTime = it }
        }
        if (config.format == HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_FORMAT) return formatTime()
        return replaceMessageDetailsTokens(config.format) { name ->
            when (name) {
                "time" -> formatTime()
                "relativeTime" -> relativeMessageTime(createTime)
                "type" -> MessageTypeLabels.label(details.type, details.content, details.body)
                "appType" -> MessageTypeLabels.subtype(details.type, details.content, details.body)?.toString().orEmpty()
                "baseType" -> WeChatMessageTypes.normalize(details.type).toString()
                "direction" -> if (details.isSelf) "发出" else "收到"
                "talker" -> details.talker
                "createTime" -> details.createTime.takeIf { it > 0L }?.toString().orEmpty()
                "typeDec" -> details.type.toString()
                "typeHex" -> "0x" + Integer.toUnsignedString(details.type, 16)
                "msgId" -> details.id.toString()
                "msgSvrId" -> details.serverId.toString()
                "atUserList" -> semanticAtUserList(details)
                "rawAtUserList" -> details.atUserList
                "mentionedUsers" -> mentionedUsersLabel(details)
                else -> null
            }
        }
    }

    private fun relativeMessageTime(createTime: Long): String {
        val zone = ZoneId.systemDefault()
        val days = LocalDate.now(zone).toEpochDay() -
            Instant.ofEpochMilli(createTime).atZone(zone).toLocalDate().toEpochDay()
        if (days > 1L) return "${days}天前"
        if (days == 1L) return "昨天"
        val diff = System.currentTimeMillis() - createTime
        if (diff <= 0L) return "刚刚"
        val minutes = diff / 60000L
        val hours = diff / 3600000L
        return when {
            minutes < 1L -> "刚刚"
            hours < 1L -> "${minutes}分钟前"
            else -> "${hours.coerceAtLeast(1L)}小时前"
        }
    }

    private fun mentionedUsersLabel(details: MessageDetails): String {
        return when (atMentionType(details)) {
            MessageMentions.AtMentionType.AT_ALL -> "@所有人"
            MessageMentions.AtMentionType.ANNOUNCEMENT_ALL -> "群公告"
            MessageMentions.AtMentionType.AT_ME -> "@我"
            MessageMentions.AtMentionType.OTHERS -> "@${parseAtUserIds(details.atUserList).size}人"
            MessageMentions.AtMentionType.NONE -> ""
        }
    }

    private fun semanticAtUserList(details: MessageDetails): String {
        return when (atMentionType(details)) {
            MessageMentions.AtMentionType.AT_ALL -> "@所有人"
            MessageMentions.AtMentionType.ANNOUNCEMENT_ALL -> "群公告全体"
            else -> details.atUserList
        }
    }

    private fun mentionTargets(details: MessageDetails): List<String> {
        return when (atMentionType(details)) {
            MessageMentions.AtMentionType.AT_ALL -> listOf("@所有人（全体群成员）")
            MessageMentions.AtMentionType.ANNOUNCEMENT_ALL -> listOf("群公告全体")
            else -> parseAtUserIds(details.atUserList)
                .filterNot { it == "announcement@all" || it == "notify@all" }
        }
    }

    private fun atMentionType(details: MessageDetails): MessageMentions.AtMentionType {
        val self = ui.selfId()
        val cached = details.mentionClassification
        if (cached != null && cached.first == self) return cached.second
        return MessageMentions.classifyAtMention(details.msgSource, details.body, self).also {
            details.mentionClassification = self to it
        }
    }

    private fun parseAtUserIds(atUserList: String): List<String> {
        return atUserList.split(',', ';', '|', ' ')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun atUserList(msgSource: String, content: String): String {
        val source = msgSource.ifBlank { content }
        val fromXml = AT_USER_LIST_PATTERN
            .find(source)
            ?.let { match -> match.groupValues.getOrNull(1).orEmpty().ifBlank { match.groupValues.getOrNull(2).orEmpty() } }
            ?.trim()
            .orEmpty()
        if (fromXml.isNotBlank()) return fromXml
        MessageMentions.msgSourceValue(source, ".msgsource.atuserlist").takeIf { it.isNotBlank() }?.let { return it }
        MessageMentions.msgSourceValue(source, "atuserlist").takeIf { it.isNotBlank() }?.let { return it }
        return when {
            source.contains("announcement@all") -> "announcement@all"
            source.contains("notify@all") -> "notify@all"
            else -> ""
        }
    }

    private fun replaceMessageDetailsTokens(source: String, valueFor: (String) -> String?): String {
        return MESSAGE_DETAILS_TOKEN_PATTERN.replace(source) { match ->
            val name = match.groups[1]?.value ?: match.groups[2]?.value.orEmpty()
            valueFor(name) ?: match.value
        }
    }

    private fun readMessageSourceFromLvBuffer(message: Any): String {
        val buffer = readMessageValue(message, "getLvBuffer", "field_lvbuffer", "lvbuffer") as? ByteArray
            ?: return ""
        if (buffer.size < 9 || buffer.first() != '{'.code.toByte() || buffer.last() != '}'.code.toByte()) {
            return ""
        }
        return runCatching {
            val bytes = ByteBuffer.wrap(buffer).apply { position(1) }
            val firstLength = readLvBufferLength(bytes) ?: return@runCatching ""
            if (bytes.remaining() < firstLength) return@runCatching ""
            bytes.position(bytes.position() + firstLength)
            if (bytes.remaining() < 4) return@runCatching ""
            bytes.position(bytes.position() + 4)
            val sourceLength = readLvBufferLength(bytes) ?: return@runCatching ""
            if (sourceLength == 0 || bytes.remaining() < sourceLength) return@runCatching ""
            val sourceBytes = ByteArray(sourceLength)
            bytes.get(sourceBytes)
            sourceBytes.toString(Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun readLvBufferLength(buffer: ByteBuffer): Int? {
        if (buffer.remaining() < 2) return null
        val length = buffer.short.toInt() and 0xffff
        return length.takeIf { it <= LV_BUFFER_STRING_MAX_LENGTH }
    }

    private fun configuredAvatarHidden(isSelf: Boolean): Boolean {
        return if (isSelf) hideSelfAvatar else hideOtherAvatar
    }

    // These rows have no avatar: the system row and pat row are centered by WeChat itself.
    private fun isCenteredNotice(type: Int): Boolean = WeChatMessageTypes.isSystem(type) || when (type) {
        64, 570425393, 603979825, 285222674, 889192497, 922746929 -> true
        else -> false
    }
    private fun isKnownNonCardHolder(holder: Any): Boolean =
        holder.javaClass.name == if (bindingContract != null) "ao5.d3" else "kn5.c3"

    private fun templateHolderClass(holder: Any): Class<*>? =
        MessageDetailsCardHierarchy.templateHolderClass(holder.javaClass, bindingContract != null)

    private fun isCardMessage(type: Int, appSubtype: Int?): Boolean {
        return MessageDetailsCardHierarchy.isCardMessage(type, appSubtype)
    }
    private fun noticeContentAnchor(root: View, timeLabel: TextView?, type: Int): BottomDetailsAnchor? {
        if (!isCenteredNotice(type)) return null
        val name = if (type == 889192497 || type == 922746929) "kpw" else "bkl"
        val id = noticeContentIds.getOrPut(name) {
            root.resources.getIdentifier(name, "id", "com.tencent.mm")
        }
        if (id == 0) return null
        val content = root.findViewById<View>(id) ?: return null
        val parent = (timeLabel?.parent as? ViewGroup) ?: (root as? ViewGroup) ?: return null
        if (parent !is RelativeLayout && (parent !is LinearLayout || parent.orientation != LinearLayout.VERTICAL)) {
            return null
        }
        val layoutView = directChildOf(parent, content) ?: return null
        return BottomDetailsAnchor(parent, layoutView, content)
    }

    private fun addCenteredDetailsView(parent: ViewGroup, content: View, label: TextView): Boolean {
        messageDetailsPositionListeners.cancel(label)
        label.translationX = 0f
        label.translationY = 0f
        label.gravity = Gravity.CENTER
        label.textAlignment = View.TEXT_ALIGNMENT_CENTER
        label.visibility = View.VISIBLE
        val newlyAttached = label.parent !== parent
        when (parent) {
            is RelativeLayout -> {
                ensureViewId(content)
                val params = RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    addRule(RelativeLayout.BELOW, content.id)
                    addRule(RelativeLayout.CENTER_HORIZONTAL)
                    topMargin = dp(label.context, 2f)
                }
                if (newlyAttached) parent.addView(label, params)
                else if (!sameRelativeLayoutParams(label.layoutParams, params, label.layoutDirection)) label.layoutParams = params
            }
            is LinearLayout -> {
                if (parent.orientation != LinearLayout.VERTICAL) return false
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = dp(label.context, 2f)
                }
                val contentIndex = parent.indexOfChild(content)
                if (contentIndex < 0) return false
                if (newlyAttached) parent.addView(label, contentIndex + 1, params)
                else if (parent.indexOfChild(label) != contentIndex + 1) {
                    parent.removeView(label)
                    parent.addView(label, parent.indexOfChild(content) + 1, params)
                } else if (!sameLinearLayoutParams(label.layoutParams, params)) label.layoutParams = params
            }
            else -> return false
        }
        refreshMessageDetailsColorsAfterAttach(label, newlyAttached)
        return true
    }

    private fun messageRowRoot(view: View): View {
        var current = view
        repeat(10) {
            val parent = current.parent as? ViewGroup ?: return view
            if (isScrollingContainer(parent)) return current
            current = parent
        }
        return view
    }

    private fun holderCardContainer(holder: Any, row: ViewGroup): View? {
        templateHolderClass(holder)?.let { declaringClass ->
            val field = declaredFields(declaringClass).firstOrNull {
                it.name == "b" && LinearLayout::class.java.isAssignableFrom(it.type)
            } ?: return null
            val content = KavaReflector.readField(field, holder) as? LinearLayout ?: return null
            return content.takeIf { isViewWithinRoot(it, row) }
        }
        val holderName = holder.javaClass.name
        val knownField = if (bindingContract != null) when (holderName) {
            "com.tencent.mm.ui.chatting.viewitems.c4" -> "clickArea"
            "com.tencent.mm.ui.chatting.viewitems.cf" -> "c"
            "com.tencent.mm.ui.chatting.viewitems.x1" -> "q"
            else -> null
        } else when (holderName) {
            // 8.0.78 b4.a assigns clickArea to bkg, the red-packet card FrameLayout.
            // 8.0.78 ChattingItemDyeingTemplate uses cs.b (bkn), the complete
            // vertical template body. Its header/avatar is not the message bottom.
            "com.tencent.mm.ui.chatting.viewitems.b4" -> "clickArea"
            "com.tencent.mm.ui.chatting.viewitems.bf" -> "c"
            "com.tencent.mm.ui.chatting.viewitems.w1" -> "q"
            else -> null
        }
        if (knownField != null) {
            val content = fieldsRecursive(holder.javaClass).firstOrNull {
                it.name == knownField && View::class.java.isAssignableFrom(it.type)
            }?.let { KavaReflector.readField(it, holder) as? View }
                ?: return null
            return content.takeIf { isViewWithinRoot(it, row) }
        }
        if (holderName == if (bindingContract != null) "com.tencent.mm.ui.chatting.viewitems.jd"
            else "com.tencent.mm.ui.chatting.viewitems.id") {
            // id.e is the inner gbh footer in vf/x0. The caller promotes this
            // inner view to the message-row direct content branch before insertion,
            // so details are appended after the complete header-plus-card body.
            val innerCard = fieldsRecursive(holder.javaClass).firstOrNull {
                it.name == "e" && View::class.java.isAssignableFrom(it.type)
            }?.let { KavaReflector.readField(it, holder) as? View }
                ?: return null
            return innerCard.takeIf { isViewWithinRoot(it, row) }
        }
        val fieldName = if (bindingContract != null) when (holderName) {
            "ao5.w9" -> "b"
            "com.tencent.mm.ui.chatting.viewitems.lb" -> "f"
            else -> return null
        } else when {
            holderName == "kn5.d9" -> "b"
            holderName == "com.tencent.mm.ui.chatting.viewitems.kb" -> "f"
            else -> return null
        }
        val field = fieldsRecursive(holder.javaClass).firstOrNull {
            it.name == fieldName && android.widget.FrameLayout::class.java.isAssignableFrom(it.type)
        } ?: return null
        val card = KavaReflector.readField(field, holder) as? android.widget.FrameLayout ?: return null
        return card.takeIf { isViewWithinRoot(it, row) }
    }
    private fun noteCardContainer(holder: Any, row: ViewGroup): View? {
        // 8.0.78 kn5.h4.b owns stp in both receive e1w and send e2b layouts.
        // Resolve the semantic declared type, never the nickname/time/header geometry.
        val fields = messageContentFields(holder)
        val noteField = fields.firstOrNull {
            it.type.name == "com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingNoteMvvmView"
        } ?: return holderMainContentView(holder, row)
        val note = KavaReflector.readField(noteField, holder) as? View ?: return null
        return note.takeIf { it.visibility == View.VISIBLE && isViewWithinRoot(it, row) }
    }
    private fun forwardedRecordContainer(holder: Any, row: ViewGroup): View? {
        // 8.0.78 runtime diagnostic: kn5.z4.b is the complete 917x531 record card.
        // Resolve the declaring class explicitly so a subclass cannot shadow its field.
        val declaringClass = generateSequence(holder.javaClass) { it.superclass }
            .firstOrNull { it.name == if (bindingContract != null) "ao5.a5" else "kn5.z4" }
        if (declaringClass != null) {
            val field = declaredFields(declaringClass).firstOrNull {
                it.name == "b" && View::class.java.isAssignableFrom(it.type)
            } ?: return null
            val content = KavaReflector.readField(field, holder) as? View ?: return null
            return content.takeIf {
                it.javaClass.name == "com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingRecordMvvmView" &&
                    it.visibility == View.VISIBLE && isViewWithinRoot(it, row)
            }
        }
        return holderMainContentView(holder, row)
    }
    private fun finderFeedBottomAnchor(root: View, holder: Any): BottomDetailsAnchor? {
        // 8.0.78 r7/t7 bind p7.r to id/bkg. Both directions need a card-width
        // column: receive's native column also contains the wider nickname header.
        if (!isFinderFeedHolder(holder)) return null
        val card = messageContentFields(holder).firstOrNull { it.name == "r" }
            ?.let { KavaReflector.readField(it, holder) as? View } ?: return null
        if (card.visibility != View.VISIBLE || !isViewWithinRoot(card, root) ||
            card.width <= 0 || card.height <= 0) return null
        val column = MessageDetailsFinderColumn.wrap(card) ?: return null
        return BottomDetailsAnchor(column, card, card)
    }
    private fun cardBottomAnchor(root: View, holder: Any, type: Int, appSubtype: Int?): BottomDetailsAnchor? {
        if (isFinderFeedHolder(holder)) {
            return finderFeedBottomAnchor(root, holder)
        }
        val row = root as? ViewGroup ?: return null
        if (row !is RelativeLayout && row !is android.widget.FrameLayout &&
            !(row is LinearLayout && row.orientation == LinearLayout.VERTICAL)
        ) return null
        val excludedBranches = buildSet<View> {
            findHolderTextView(holder, "timeTV", holderTimeFieldCache)
                ?.let { directChildOf(row, it) }?.let(::add)
            findHolderAvatarView(holder)?.let { directChildOf(row, it) }?.let(::add)
            findChattingAvatarView(root)?.let { directChildOf(row, it) }?.let(::add)
        }
        // Forwarded records and favorite notes require their complete semantic card body.
        // Require the semantic container and wait for layout rather than guessing a branch.
        val completeRecordCard = appSubtype == 19 || appSubtype == 24
        val holderCard = (when (appSubtype) {
            19 -> forwardedRecordContainer(holder, row)
            24 -> noteCardContainer(holder, row)
            else -> holderCardContainer(holder, row)
        })
            ?: if (WeChatMessageTypes.isLocation(type) ||
                WeChatMessageTypes.normalize(type) in setOf(42, 66)) {
                holderMainContentView(holder, row) ?: messageContentView(holder, row)
            } else null
        val holderDirectBranch = holderCard?.let { MessageDetailsCardHierarchy.contentBranch(row, it) }
        // Verified content can share its outer branch with the avatar.
        val holderBranch = holderDirectBranch
            ?.takeUnless { it.tag == TAG_MESSAGE_DETAILS_VIEW }
            ?.takeIf { isMeasuredCardBranch(it, row) }
        val knownCardHolder = templateHolderClass(holder) != null ||
            if (bindingContract != null) when (holder.javaClass.name) {
                "ao5.w9", "com.tencent.mm.ui.chatting.viewitems.lb",
                "com.tencent.mm.ui.chatting.viewitems.jd", "com.tencent.mm.ui.chatting.viewitems.cf",
                "com.tencent.mm.ui.chatting.viewitems.x1", "com.tencent.mm.ui.chatting.viewitems.c4" -> true
                else -> false
            } else when (holder.javaClass.name) {
            "kn5.d9", "com.tencent.mm.ui.chatting.viewitems.kb",
            "com.tencent.mm.ui.chatting.viewitems.id",
            "com.tencent.mm.ui.chatting.viewitems.bf",
            "com.tencent.mm.ui.chatting.viewitems.w1",
            "com.tencent.mm.ui.chatting.viewitems.b4" -> true
            else -> false
        }
        // A verified card holder must never fall back to a guessed X2C/TextView branch.
        // Wait for its verified content to attach and let the existing retry handle it.
        val branch = holderBranch ?: if (knownCardHolder || completeRecordCard) null else run {
            val candidates = buildList<View> {
                for (index in 0 until row.childCount) add(row.getChildAt(index))
            }
            candidates.asSequence()
                .mapNotNull { directChildOf(row, it) }
                .filter { it !in excludedBranches && it.tag != TAG_MESSAGE_DETAILS_VIEW }
                .filter { isMeasuredCardBranch(it, row) }
                .distinct()
                .maxWithOrNull(
                    compareBy<View> { it.bottom }
                        .thenBy { viewScoreForBottomDetails(it) }
                )
        }
        return branch?.let { BottomDetailsAnchor(row, it, it) }
    }

    private fun isFinderFeedHolder(holder: Any): Boolean =
        holder.javaClass.name == if (bindingContract != null) "com.tencent.mm.ui.chatting.viewitems.q7"
            else "com.tencent.mm.ui.chatting.viewitems.p7"
    private fun isMeasuredCardBranch(view: View, row: ViewGroup): Boolean {
        if (view.parent !== row || view.visibility != View.VISIBLE || row.width <= 0) return false
        val width = view.width.takeIf { it > 0 } ?: view.measuredWidth
        val height = view.height.takeIf { it > 0 } ?: view.measuredHeight
        if (width <= dp(view.context, 72f) || height <= dp(view.context, 40f) || view.bottom <= 0) {
            return false
        }
        return true
    }

    private fun timeLabelDetailsAnchor(label: TextView): BottomDetailsAnchor? {
        val parent = label.parent as? ViewGroup ?: return null
        if (parent !is RelativeLayout && parent !is android.widget.FrameLayout &&
            !(parent is LinearLayout && parent.orientation == LinearLayout.VERTICAL)) return null
        if (label.visibility == View.GONE || !isViewWithinRoot(label, parent)) return null
        return BottomDetailsAnchor(parent, label, label)
    }

    // Native timeTV may live inside an unsupported X2C/ConstraintLayout container.
    // Promote verified holder content to the adapter row rather than inserting there.
    private fun rowContentDetailsAnchor(root: View, holder: Any, time: TextView?): BottomDetailsAnchor? {
        val row = root as? ViewGroup ?: return null
        if (row !is RelativeLayout && row !is android.widget.FrameLayout &&
            !(row is LinearLayout && row.orientation == LinearLayout.VERTICAL)) return null
        val content = holderCardContainer(holder, row)
            ?: holderMainContentView(holder, row)
            ?: messageContentView(holder, row, time)
            ?: return null
        val branch = directChildOf(row, content) ?: return null
        if (branch.tag == TAG_MESSAGE_DETAILS_VIEW || branch.visibility != View.VISIBLE ||
            branch.width <= 0 || branch.height <= 0) return null
        return BottomDetailsAnchor(row, branch, content)
    }
    private fun messageContentAnchor(holder: Any, label: TextView): BottomDetailsAnchor? {
        val labelParent = label.parent as? ViewGroup ?: return null
        if (labelParent !is RelativeLayout && labelParent !is LinearLayout) return null
        holderMainContentView(holder, labelParent)?.let { mainContent ->
            val layoutView = directChildOf(labelParent, mainContent) ?: return@let
            return BottomDetailsAnchor(labelParent, layoutView, mainContent)
        }
        messageContentView(holder, labelParent, label)?.let { content ->
            val layoutView = directChildOf(labelParent, content) ?: return@let
            return BottomDetailsAnchor(labelParent, layoutView, content)
        }
        return null
    }

    private fun holderMainContentView(holder: Any, parent: ViewGroup): View? {
        val holderClass = holder.javaClass
        val method = holderMainContainerMethodCache[holderClass] ?: run {
            if (holderWithoutMainContainerMethod.contains(holderClass)) return null
            val resolved = methodsRecursive(holderClass).firstOrNull { candidate ->
                candidate.name == "getMainContainerView" &&
                    candidate.parameterTypes.isEmpty() &&
                    View::class.java.isAssignableFrom(candidate.returnType)
            }
            if (resolved == null) {
                holderWithoutMainContainerMethod += holderClass
                return null
            }
            holderMainContainerMethodCache[holderClass] = resolved
            resolved
        }
        val view = KavaReflector.invoke(method, holder) as? View ?: return null
        if (view.visibility == View.GONE || !isViewWithinRoot(view, parent)) return null
        val clickArea = findHolderView(holder, "clickArea", holderClickAreaFieldCache)
        if (view === clickArea && !hasMessageSizedBounds(view, parent)) return null
        return view
    }

    private fun hasMessageSizedBounds(view: View, parent: ViewGroup): Boolean {
        if (view.width <= 0 || parent.width <= 0 || !isViewWithinRoot(view, parent)) return false
        val bounds = Rect(0, 0, view.width, view.height)
        parent.offsetDescendantRectToMyCoords(view, bounds)
        val inset = dp(view.context, 8f)
        return bounds.width() < parent.width - parent.paddingLeft - parent.paddingRight - inset ||
            bounds.left > parent.paddingLeft + inset ||
            bounds.right < parent.width - parent.paddingRight - inset
    }

    private fun avatarDetailsContentView(holder: Any, parent: RelativeLayout): View? {
        holderMainContentView(holder, parent)?.let { return it }
        return messageContentView(holder, parent)
    }

    private fun messageContentFields(holder: Any): List<Field> =
        holderContentFieldCache.getOrPut(holder.javaClass) {
            fieldsRecursive(holder.javaClass)
                .filter { View::class.java.isAssignableFrom(it.type) }
                .filterNot { isAuxiliaryMessageViewField(it.name) }
        }

    private fun messageContentView(holder: Any, parent: ViewGroup, excluded: View? = null): View? {
        val rootView = findRootView(holder)
        val clickArea = findHolderView(holder, "clickArea", holderClickAreaFieldCache)
        val fields = messageContentFields(holder)
        return fields
            .asSequence()
            .mapNotNull { KavaReflector.readField(it, holder) as? View }
            .distinct()
            .filter {
                it !== excluded && it !== rootView && it !== clickArea &&
                    it.visibility != View.GONE && isViewWithinRoot(it, parent)
            }
            .maxByOrNull { viewScoreForBottomDetails(it) }
            ?.takeIf { viewScoreForBottomDetails(it) > 0 }
    }

    private fun isAuxiliaryMessageViewField(name: String): Boolean {
        val lower = name.lowercase()
        return lower == "timetv" ||
            lower == "avatariv" ||
            lower == "usertv" ||
            lower == "clickarea" ||
            lower.contains("time") ||
            lower.contains("avatar") ||
            lower.contains("click") ||
            lower.contains("history") ||
            lower.contains("nomore") ||
            lower.contains("mask") ||
            lower.contains("checkbox") ||
            lower.contains("check")
    }

    private fun directChildOf(parent: ViewGroup, view: View): View? {
        if (view === parent) return null
        var current: View = view
        val visited = HashSet<View>()
        while (visited.add(current)) {
            val next = current.parent as? View ?: return null
            if (next === parent) return current
            current = next
        }
        return null
    }

    private fun viewScoreForBottomDetails(view: View): Int {
        val params = view.layoutParams
        val width = view.width.takeIf { it > 0 }
            ?: view.measuredWidth.takeIf { it > 0 }
            ?: params?.width?.takeIf { it > 0 }
            ?: 0
        val height = view.height.takeIf { it > 0 }
            ?: view.measuredHeight.takeIf { it > 0 }
            ?: params?.height?.takeIf { it > 0 }
            ?: 0
        var score = width.coerceAtMost(dp(view.context, 420f)) + height.coerceAtMost(dp(view.context, 420f))
        if (view is TextView) score += 80
        if (view is ViewGroup) score += view.childCount.coerceAtMost(8) * 20
        if (params?.width == ViewGroup.LayoutParams.WRAP_CONTENT || params?.width == ViewGroup.LayoutParams.MATCH_PARENT) score += 40
        if (view.contentDescription?.toString().orEmpty().contains("avatar", ignoreCase = true)) score -= 600
        if (width in 1..dp(view.context, 72f) && height in 1..dp(view.context, 72f)) score -= 500
        return score
    }

    private fun ensureViewId(view: View) {
        if (view.id == View.NO_ID) {
            view.id = View.generateViewId()
        }
    }

    private fun messageDetailsResolvedTextColor(context: Context): Int {
        val config = messageDetailsConfig
        return if (isNightMode(context)) config.darkTextColor else config.lightTextColor
    }

    private fun messageDetailsResolvedBgColor(context: Context): Int {
        val config = messageDetailsConfig
        return if (isNightMode(context)) config.darkBgColor else config.lightBgColor
    }

    private fun resolveMessageDetailsColor(
        currentValue: String,
        currentDefault: String,
        alternateValue: String,
        alternateDefault: String,
        fallback: Int
    ): Int {
        val currentColor = parseColorSettingOrNull(currentValue)
        val alternateColor = parseColorSettingOrNull(alternateValue)
        val currentIsDefault = isSameColor(currentValue, currentDefault)
        val alternateIsDefault = isSameColor(alternateValue, alternateDefault)
        return when {
            currentColor != null && !currentIsDefault -> currentColor
            alternateColor != null && !alternateIsDefault -> alternateColor
            currentColor != null -> currentColor
            alternateColor != null -> alternateColor
            else -> fallback
        }
    }

    private fun isSameColor(value: String, other: String): Boolean {
        val color = parseColorSettingOrNull(value)
        val otherColor = parseColorSettingOrNull(other)
        return color != null && otherColor != null && color == otherColor
    }

    private fun messageDetailsTextColor(night: Boolean): String {
        return if (night) {
            prefs.getString(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_DARK_TEXT,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_DARK_TEXT
            ).orEmpty()
        } else {
            prefs.getString(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_LIGHT_TEXT,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_LIGHT_TEXT
            ).orEmpty()
        }
    }

    private fun messageDetailsBgColor(night: Boolean): String {
        return if (night) {
            prefs.getString(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_DARK_BG,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_DARK_BG
            ).orEmpty()
        } else {
            prefs.getString(
                HchatExtraSettings.KEY_MESSAGE_DETAILS_LIGHT_BG,
                HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_LIGHT_BG
            ).orEmpty()
        }
    }

    private fun isNightMode(context: Context): Boolean {
        return (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    private fun parseColorSettingOrNull(value: String): Int? {
        return runCatching { Color.parseColor(value.trim()) }.getOrNull()
    }

    private fun formatXmlLikeContent(raw: String): String {
        return raw.replace("><", ">\n<")
    }

    private fun senderOf(talker: String, content: String): String {
        if (talker.endsWith("@chatroom")) {
            val idx = content.indexOf(":\n")
            if (idx > 0) return content.substring(0, idx)
        }
        return talker
    }

    private fun stripGroupSenderPrefix(content: String): String {
        val idx = content.indexOf(":\n")
        val prefix = if (idx > 0) content.substring(0, idx) else ""
        return if (prefix.isNotBlank() && !prefix.contains("<") && !prefix.contains("\n")) {
            content.substring(idx + 2)
        } else {
            content
        }
    }

    private fun readMessageString(source: Any, getter: String, fieldName: String, fallbackField: String): String {
        return readMessageValue(source, getter, fieldName, fallbackField) as? String ?: ""
    }

    private fun readMessageValue(source: Any, getter: String, fieldName: String, fallbackField: String): Any? {
        val key = MessageAccessorKey(source.javaClass, getter, fieldName, fallbackField)
        val accessor = messageAccessorCache[key] ?: MessageAccessor(
            getter = KavaReflector.findMethod(source.javaClass, getter),
            primaryField = KavaReflector.findFieldRecursive(source.javaClass, fieldName),
            fallbackField = KavaReflector.findFieldRecursive(source.javaClass, fallbackField)
        ).also { messageAccessorCache.putIfAbsent(key, it) }
        KavaReflector.invoke(accessor.getter, source)?.let { return it }
        KavaReflector.readField(accessor.primaryField, source)?.let { return it }
        return KavaReflector.readField(accessor.fallbackField, source)
    }

    private fun readLong(receiver: Any?, vararg names: String): Long {
        if (receiver == null) return 0L
        names.forEach { name ->
            val value = KavaReflector.readField(receiver, name)
            if (value is Number) return value.toLong()
        }
        return 0L
    }

    private fun readInt(receiver: Any?, vararg names: String): Int {
        if (receiver == null) return 0
        names.forEach { name ->
            val value = KavaReflector.readField(receiver, name)
            if (value is Number) return value.toInt()
        }
        return 0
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

    private fun dp(context: Context, value: Float): Int {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()
    }

    private fun declaredFields(type: Class<*>): List<Field> =
        declaredFieldCache[type] ?: KavaReflector.declaredFields(type)
            .also { declaredFieldCache.putIfAbsent(type, it) }

    private fun declaredMethods(type: Class<*>): List<Method> =
        declaredMethodCache[type] ?: KavaReflector.declaredMethods(type)
            .also { declaredMethodCache.putIfAbsent(type, it) }

    private fun methodsRecursive(clazz: Class<*>?): List<Method> {
        if (clazz == null) return emptyList()
        return recursiveMethodCache[clazz] ?: buildList {
            var current: Class<*>? = clazz
            while (current != null && current != Any::class.java) {
                addAll(declaredMethods(current))
                current = current.superclass
            }
        }.also { recursiveMethodCache.putIfAbsent(clazz, it) }
    }

    private fun fieldsRecursive(clazz: Class<*>?): List<Field> {
        if (clazz == null) return emptyList()
        return recursiveFieldCache[clazz] ?: buildList {
            var current: Class<*>? = clazz
            while (current != null && current != Any::class.java) {
                addAll(declaredFields(current))
                current = current.superclass
            }
        }.also { recursiveFieldCache.putIfAbsent(clazz, it) }
    }

    companion object {
        private const val TAG_MESSAGE_BINDING = 0x7e4e1001
        private const val TAG_MESSAGE_DETAILS_VIEW = "nice_message_details_view"
        private const val LV_BUFFER_STRING_MAX_LENGTH = 3072
        private val MESSAGE_DETAILS_TOKEN_PATTERN = Regex("\\$\\{([A-Za-z][A-Za-z0-9]*)\\}|\\$([A-Za-z][A-Za-z0-9]*)")
        private val AT_USER_LIST_PATTERN = Regex(
            "<atuserlist><!\\[CDATA\\[(.*?)]]></atuserlist>|<atuserlist>(.*?)</atuserlist>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val DEFAULT_MESSAGE_DETAILS_TIME_FORMATTER =
            DateTimeFormatter.ofPattern(HchatExtraSettings.DEFAULT_MESSAGE_DETAILS_TIME_FORMAT)
        private const val MASK_LAYOUT_CLASS = "com.tencent.mm.ui.base.MaskLayout"
        private const val CHATTING_AVATAR_VIEW_CLASS = "com.tencent.mm.ui.chatting.view.ChattingAvatarImageView"
        private const val MESSAGE_DETAILS_MAX_RETRY = 2
        private const val MESSAGE_DETAILS_POSITION_MAX_RETRY = 4

    }
}

private data class MessageDetails(
    val type: Int,
    val id: Long,
    val serverId: Long,
    val talker: String,
    val sender: String,
    val content: String,
    val body: String,
    val msgSource: String,
    val atUserList: String,
    val nativeClassName: String,
    val createTime: Long,
    val isSelf: Boolean
) {
    // Snapshot-local memoization; never shared by mutable native message objects.
    var mentionClassification: Pair<String, MessageMentions.AtMentionType>? = null
}
