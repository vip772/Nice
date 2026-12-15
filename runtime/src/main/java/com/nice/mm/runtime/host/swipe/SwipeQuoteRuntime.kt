package com.nice.mm.runtime.host.swipe
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ContextWrapper
import android.content.Intent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.SwipeQuoteSettings
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs

/** pl/dev gesture and message branches; Nice owns installation, queues and configuration. */
internal class SwipeQuoteRuntime(
    private val context: FeatureContext,
    private val host: SwipeHost,
    private val resources: SwipeResources,
    private val logger: (String, Throwable?) -> Unit
) : com.nice.mm.core.lifecycle.DeferredCleanup {
    @Volatile private var cleanupScheduled = false
    @Volatile private var cleanupFinished = false
    override fun cleanupComplete(): Boolean = cleanupFinished
    override fun close() {
        resources.close()
        if (cleanupScheduled || cleanupFinished) return
        cleanupScheduled = true
        try {
            resources.cleanup {
                var failure: Throwable? = null
                fun release(action: () -> Unit) {
                    try { action() } catch (error: Throwable) {
                        if (failure == null) failure = error else failure?.addSuppressed(error)
                    }
                }
                release { repeatConfirmation?.dismiss(); repeatConfirmation = null }
                visuals.keys.toList().forEach { row -> release { clearSwipeVisual(row) } }
                if (failure == null) {
                    repeatPending.set(false)
                    recyclerStates.clear(); rootTargets.clear(); lastFooterRef.clear()
                    itemMethodCache.clear(); itemListFieldCache.clear(); holderRootFieldCache.clear()
                    messageTypes.clear(); nestedMessageFields.clear()
                    newQuoteMethodCache.clear(); quoteInfoMethodCache.clear(); quoteIdMethodCache.clear()
                    quoteVisibilityMethodCache.clear(); footerRefreshMethodCache.clear(); voiceContentGetterCache.clear()
                    messageIdAccessors.clear(); dexQuoteMethod = null
                    cleanupFinished = true
                } else logger("Swipe UI cleanup failed", failure)
                cleanupScheduled = false
            }
        } catch (failure: Throwable) { cleanupScheduled = false; throw failure }
    }
    private val messageIdAccessors = MessageIdAccessors()
    private val itemMethodCache = SwipeMemberMap<Class<*>, Method>()
    private val messageTypes = SwipeMemberMap<Class<*>, Boolean>()
    private val nestedMessageFields = SwipeMemberMap<Class<*>, List<Field>>()
    private val itemListFieldCache = SwipeMemberMap<Class<*>, Field>()
    private val holderRootFieldCache = SwipeMemberMap<Class<*>, Field>()
    private val newQuoteMethodCache = SwipeMemberMap<Class<*>, Method>()
    private val quoteInfoMethodCache = SwipeMemberMap<Class<*>, List<Method>>()
    private val quoteIdMethodCache = SwipeMemberMap<Class<*>, Method>()
    private val quoteVisibilityMethodCache = SwipeMemberMap<Class<*>, Method>()
    private val footerRefreshMethodCache = SwipeMemberMap<Class<*>, List<Method>>()
    private val voiceContentGetterCache = Collections.synchronizedMap(SwipeNullableMap<Class<*>, Method?>())
    private var repeatConfirmation: AlertDialog? = null
    @Volatile private var dexQuoteMethod: Method? = null
    @Volatile private var lastFooterRef = WeakReference<Any>(null)
    private val rootTargets = Collections.synchronizedMap(SwipeWeakMap<View, QuoteTarget>(256))
    private val recyclerStates = Collections.synchronizedMap(SwipeWeakMap<View, TouchState>(32))
    private val visuals = java.util.WeakHashMap<View, SwipeVisual>()
    private val chatListType = runCatching {
        host.targets.type("com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView")
    }.getOrNull()
    @Synchronized
    fun install(): Boolean {
        if (resources.isClosed()) return true
        // The reviewed V1 and I1 builds have no legacy info setter. Resolve that absence on the
        // installation worker instead of rediscovering it for every quoted message.
        findQuoteInfoMethods(host.targets.quoteMethod.declaringClass)
        val adapterOk = installAdapterBindHook()
        val touchOk = installRecyclerDispatchHook()
        val footerOk = installFooterLifecycleHook()
        val doneOk = installRetransmitDoneHook()
        return adapterOk && touchOk && footerOk && doneOk
    }

    private fun showToast(message: String) {
        resources.post("swipe-toast") {
            Toast.makeText(host.activity() ?: host.application, message, Toast.LENGTH_SHORT).show()
        }
    }
    private fun installAdapterBindHook(): Boolean {
        context.modify(host.targets.adapterBind) { call ->
            val result = call.proceed()
            if (resources.isActive()) bindMessageRoot(call.receiver(), call.argument(0), call.argument(1))
            result
        }
        return true
    }
    private fun installRecyclerDispatchHook(): Boolean {
        for (method in host.targets.touchMethods) {
            val intercept = method.name == "onInterceptTouchEvent"
            context.modify(method) { call ->
                val view = call.receiver() as? View ?: return@modify call.proceed()
                // The platform method is inherited by unrelated lists in the same process.
                if (chatListType != null && !chatListType.isInstance(view)) return@modify call.proceed()
                val event = call.argument(0) as? MotionEvent
                if (event != null && isEnabled() && handleTouch(view, event, recyclerStates, intercept)) true
                else call.proceed()
            }
        }
        return true
    }
    private fun installFooterLifecycleHook(): Boolean {
        context.after(host.targets.footerAttached) { call ->
            if (resources.isActive()) (call.receiver() as? View)?.let { lastFooterRef = WeakReference(it) }
        }
        context.after(host.targets.footerDetached) { call ->
            if (lastFooterRef.get() === call.receiver()) lastFooterRef = WeakReference(null)
        }
        return true
    }
    private fun installRetransmitDoneHook(): Boolean {
        if (!isRepeatEnabled()) return true
        context.modify(host.targets.retransmitDone) { call ->
            val activity = call.receiver() as? Activity
            if (activity != null && activity.intent.getBooleanExtra(EXTRA_NICE_SILENT_REPEAT, false)) {
                val targets = ArrayList<String>()
                activity.intent.getStringExtra("Select_Conv_User")?.split(',')?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }?.let { targets.addAll(it) }
                val result = Intent().apply {
                    putStringArrayListExtra("SendMsgUsernames", targets)
                    putExtra("sendResult", 0)
                }
                activity.setResult(Activity.RESULT_OK, result)
                activity.finish()
                null
            } else call.proceed()
        }
        return true
    }
    private fun bindMessageRoot(receiver: Any?, boundHolder: Any?, boundPosition: Any?) {
        val holder = boundHolder ?: return
        val position = boundPosition as? Int ?: return
        val chat = host.targets.chat
        val root = (if (chat != null) chat.itemView.get(holder) as? View else findRootView(holder)) ?: return
        clearSwipeVisual(root)
        rootTargets.remove(root)
        receiver ?: return
        val msg = if (chat != null) {
            // Only the audited wrapper can supply the row on 3220, never an adjacent record.
            chat.message(KavaReflector.invoke(chat.adapterItem, receiver, position)) ?: return
        } else resolveNativeMessage(adapterItem(receiver, position) ?: return) ?: return
        val msgId = messageId(msg)
        if (msgId <= 0L) {
            rootTargets.remove(root)
            return
        }
        // The chat controller can publish the row before currentTalker() is ready.
        // Prefer the talker carried by the bound message and resolve the current
        // page again only when the gesture is actually triggered.
        val talker = nativeMessageTalker(msg).ifBlank {
            host.currentTalker()
        }
        host.observeRow(root, talker)
        rootTargets[root] = QuoteTarget(talker, msgId, msg)
    }

    private fun handleTouch(
        view: View,
        event: MotionEvent,
        stateMap: MutableMap<View, TouchState>,
        fromIntercept: Boolean
    ): Boolean {
        val state = stateMap[view] ?: if (event.actionMasked == MotionEvent.ACTION_DOWN)
            TouchState().also { stateMap[view] = it } else return false
        // Interception never owns UP/CANCEL. Do not stamp its event as completed:
        // the same terminal event still has to reach onTouchEvent exactly once.
        if (fromIntercept &&
            (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)
        ) return state.dragging
        // Deduplicate the shared DOWN/MOVE and repeated terminal touch callbacks.
        if (state.lastEventTime == event.eventTime && state.lastAction == event.actionMasked) {
            return state.lastResult
        }
        state.lastEventTime = event.eventTime
        state.lastAction = event.actionMasked
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetSwipeVisual(state)
                state.downX = event.rawX
                state.downY = event.rawY
                // Resolve only once per gesture, after shared DOWN deduplication.
                state.hit = findRecyclerTarget(view, event.x, event.y)
                state.direction = SwipeDirection.NONE
                state.dragging = false
                state.armed = false
                state.hapticSent = false
                state.tracking = true
                state.triggered = false
                state.visualRow = null
                state.lastResult = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!state.tracking) return false.also { state.lastResult = it }
                if (state.triggered) return true.also { state.lastResult = it }
                val activeHit = state.hit ?: return false.also { state.lastResult = it }
                val dx = event.rawX - state.downX
                val dy = event.rawY - state.downY
                val quoteEnabled = isQuoteEnabled()
                val repeatEnabled = isRepeatEnabled()
                if (!state.dragging && abs(dy) > dp(32f) && abs(dy) > abs(dx) * 1.2f) {
                    resetSwipeVisual(state)
                    state.tracking = false
                    return false.also { state.lastResult = it }
                }
                if (!state.dragging) {
                    val quoteHorizontalEnough = abs(dx) > dp(6f) && abs(dx) > abs(dy) * 1.15f
                    val repeatHorizontalEnough = abs(dx) > dp(18f) && abs(dx) > abs(dy) * 1.35f
                    val direction = when {
                        // rawX follows the physical screen direction: negative is left, positive is right.
                        quoteHorizontalEnough && dx < 0f && quoteEnabled -> SwipeDirection.LEFT_QUOTE
                        repeatHorizontalEnough && dx > 0f && repeatEnabled -> SwipeDirection.RIGHT_REPEAT
                        else -> SwipeDirection.NONE
                    }
                    if (direction == SwipeDirection.NONE) return false.also { state.lastResult = it }
                    state.direction = direction
                    state.dragging = true
                }
                val drag = when (state.direction) {
                    SwipeDirection.LEFT_QUOTE -> (-dx).coerceAtLeast(0f)
                    SwipeDirection.RIGHT_REPEAT -> dx.coerceAtLeast(0f)
                    SwipeDirection.NONE -> return false.also { state.lastResult = it }
                }.coerceAtMost(dp(150f))
                view.parent?.requestDisallowInterceptTouchEvent(true)
                state.armed = drag >= triggerDistance(state.direction)
                updateSwipeVisual(state, activeHit, drag)
                if (state.armed && !state.hapticSent) {
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    state.hapticSent = true
                }
                return true.also { state.lastResult = it }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val activeHit = state.hit
                val triggered = if (event.actionMasked == MotionEvent.ACTION_UP && state.armed && activeHit != null) {
                    when (state.direction) {
                        SwipeDirection.LEFT_QUOTE -> activeHit.row?.let { showNativeQuote(it, activeHit.target) } ?: false
                        SwipeDirection.RIGHT_REPEAT -> activeHit.row?.let { confirmSwipeRepeat(it, activeHit.target) } ?: false
                        SwipeDirection.NONE -> false
                    }
                } else {
                    false
                }
                if (triggered) {
                    state.triggered = true
                }
                val consume = state.dragging || state.triggered
                resetSwipeVisual(state)
                state.tracking = false
                state.triggered = false
                state.hit = null
                state.direction = SwipeDirection.NONE
                state.dragging = false
                state.armed = false
                state.hapticSent = false
                view.parent?.requestDisallowInterceptTouchEvent(false)
                state.lastResult = consume
                return consume
            }
        }
        return false
    }

    private fun updateSwipeVisual(state: TouchState, hit: QuoteHit, drag: Float) {
        val row = hit.row ?: return
        if (state.visualRow !== row) {
            resetSwipeVisual(state)
            clearSwipeVisual(row) // Only cancels an already-owned return animation.
            state.visualRow = row
        }
        val visual = visuals[row] ?: run {
            if (visuals.size >= MAX_SWIPE_VISUALS) return
            SwipeVisual(row.translationX, row.alpha).also { visuals[row] = it }
        }
        val maxOffset = dp(132f)
        val offset = drag.coerceAtMost(maxOffset)
        val x = when (state.direction) {
            SwipeDirection.LEFT_QUOTE -> visual.baseX - offset
            SwipeDirection.RIGHT_REPEAT -> visual.baseX + offset
            SwipeDirection.NONE -> visual.baseX
        }
        applySwipeVisual(row, visual, x, visual.baseAlpha * (1f - 0.07f * (offset / maxOffset).coerceIn(0f, 1f)))
    }

    private fun applySwipeVisual(row: View, visual: SwipeVisual, x: Float, alpha: Float) {
        if (visual.ownsX) {
            if (row.translationX != visual.x) visual.ownsX = false
            else if (visual.x != x) {
                visual.x = x
                row.translationX = x
            }
        }
        if (visual.ownsAlpha) {
            if (row.alpha != visual.alpha) visual.ownsAlpha = false
            else if (visual.alpha != alpha) {
                visual.alpha = alpha
                row.alpha = alpha
            }
        }
    }

    private fun resetSwipeVisual(state: TouchState) {
        val row = state.visualRow ?: return
        state.visualRow = null
        val visual = visuals[row] ?: return
        if ((!visual.ownsX || visual.x == visual.baseX || row.translationX != visual.x) &&
            (!visual.ownsAlpha || visual.alpha == visual.baseAlpha || row.alpha != visual.alpha)) {
            clearSwipeVisual(row)
            return
        }
        val x = visual.x
        val alpha = visual.alpha
        val reference = WeakReference(row)
        // View.animate() is shared with the host on the same View. Own only this return
        // animation and stop writing each property as soon as the host replaces it.
        val animator = ValueAnimator.ofFloat(0f, 1f).setDuration(96L)
        visual.animator = animator
        animator.addUpdateListener { frame ->
            val current = reference.get() ?: return@addUpdateListener
            if (visual.animator !== frame || resources.isClosed() || !context.isActive) return@addUpdateListener
            val f = frame.animatedFraction
            applySwipeVisual(current, visual,
                if (f >= 1f) visual.baseX else x + (visual.baseX - x) * f,
                if (f >= 1f) visual.baseAlpha else alpha + (visual.baseAlpha - alpha) * f)
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                val current = reference.get() ?: return
                if (visual.animator !== animation) return
                visual.animator = null
                // Closing stops update callbacks before main-thread restoration runs.
                // An intervening animation end must not discard that restoration debt.
                if (!resources.isClosed() && context.isActive && visuals[current] === visual) visuals.remove(current)
            }
        })
        animator.start()
    }

    private fun clearSwipeVisual(row: View) {
        val visual = visuals[row] ?: return
        val animator = visual.animator
        visual.animator = null
        animator?.cancel()
        applySwipeVisual(row, visual, visual.baseX, visual.baseAlpha)
        visuals.remove(row)
    }

    private fun showNativeQuote(row: View, target: QuoteTarget): Boolean {
        val talker = host.currentTalker()
        if (talker.isEmpty() || (target.talker.isNotEmpty() && talker != target.talker)) return false
        val footer = findChatFooterForQuote(row) ?: return false
        if (invokeQuoteInfoMethod(footer, target.nativeMessage)) {
            invokeQuoteIdMethod(footer, target.msgId)
            refreshQuoteUi(footer)
            refreshLegacyFooterComponent(footer, target.msgId)
            focusChatInput(footer)
            return true
        }
        if (invokeNewQuoteMethod(footer, talker, target.msgId, target.nativeMessage)) {
            refreshQuoteUi(footer)
            focusChatInput(footer)
            return true
        }
        if (invokeQuoteIdMethod(footer, target.msgId)) {
            refreshQuoteUi(footer)
            refreshLegacyFooterComponent(footer, target.msgId)
            focusChatInput(footer)
            return true
        }
        return false
    }

    /** Fingerprint confirmation freezes and rechecks the original conversation before sending. */
    private fun confirmSwipeRepeat(row: View, target: QuoteTarget): Boolean {
        if (resources.isClosed() || !isRepeatEnabled()) return false
        if (repeatConfirmation != null) return true
        var rowContext = row.context
        while (rowContext is ContextWrapper && rowContext !is Activity) {
            val base = rowContext.baseContext
            if (base === rowContext) return false
            rowContext = base
        }
        val activity = rowContext as? Activity ?: return false
        if (activity.isFinishing || activity.isDestroyed || !row.isAttachedToWindow) return false
        val talker = host.currentTalker()
        if (talker.isEmpty() || (target.talker.isNotEmpty() && target.talker != talker)) return false
        // Freeze the conversation now, so a delayed confirmation cannot send into another chat.
        val pendingTarget = target.copy(talker = talker)
        var confirmed = false
        val confirm = confirm@{
            if (confirmed) return@confirm
            confirmed = true
            if (!resources.isClosed() && isRepeatEnabled() &&
                !activity.isFinishing && !activity.isDestroyed && row.isAttachedToWindow &&
                host.currentTalker() == pendingTarget.talker
            ) {
                if (!repeatNativeMessage(pendingTarget)) showToast("该消息暂不支持复读")
            }
        }
        val dialog = SwipeRepeatPresentation.fingerprint(activity, confirm)
        val detachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) { dialog.dismiss() }
        }
        dialog.setOnDismissListener {
            row.removeOnAttachStateChangeListener(detachListener)
            if (repeatConfirmation === dialog) repeatConfirmation = null
        }
        return runCatching {
            repeatConfirmation = dialog
            row.addOnAttachStateChangeListener(detachListener)
            dialog.show()
            true
        }.getOrElse {
            row.removeOnAttachStateChangeListener(detachListener)
            if (repeatConfirmation === dialog) repeatConfirmation = null
            runCatching { dialog.dismiss() }
            logger("显示右划复读确认框失败", it)
            false
        }
    }

    private val repeatPending = java.util.concurrent.atomic.AtomicBoolean()
    private fun repeatNativeMessage(target: QuoteTarget): Boolean {
        val talker = host.currentTalker()
        if (talker.isEmpty() || (target.talker.isNotEmpty() && talker != target.talker)) return false
        if (!repeatPending.compareAndSet(false, true)) return false
        return runCatching {
            resources.execute {
                var posted = false
                try {
                    if (!resources.isActive() || host.currentTalker() != talker || !host.sameAccount()) return@execute
                    val selection = repeatSelectionForTarget(target)
                    if (selection == null || isUnsupportedRepeatMessage(selection.message)) {
                        showToast("该消息暂不支持复读")
                        return@execute
                    }
                    val message = selection.message
                    if (message.isQuote() && repeatQuoteMessage(talker, message)) return@execute
                    if (message.isVoice() && repeatVoiceSilentlyAsync(talker, message, target.nativeMessage,
                            selection.storedMessage, selection.nativeMessage)) return@execute
                    val payload = buildRetransmitPayload(message, target.nativeMessage)
                    if (payload == null) { showToast("该消息暂不支持复读"); return@execute }
                    host.files.discardUnclaimed(payload.fileName)
                    posted = resources.post("swipe-retransmit") {
                        try {
                            if (host.currentTalker() == talker && host.sameAccount() && !startQuickRetransmit(talker, payload)) {
                                showToast("复读启动失败，请重试")
                            }
                        } finally { host.files.discardUnclaimed(); repeatPending.set(false) }
                    }
                } catch (failure: Throwable) {
                    logger("复读消息处理失败", failure)
                    showToast("该消息暂不支持复读")
                } finally {
                    if (!posted) { host.files.discardUnclaimed(); repeatPending.set(false) }
                }
            }
            true
        }.getOrElse { repeatPending.set(false); logger("复读消息处理失败", it); false }
    }
    private fun repeatSelectionForTarget(target: QuoteTarget): RepeatMessageSelection? {
        return runCatching {
            val storedMessage = runCatching { host.messageById(target.msgId, target.talker) }.getOrNull()
            val nativeMessage = messageFromNative(target.nativeMessage, target.talker, target.msgId)
            val message = chooseRepeatMessage(storedMessage, nativeMessage) ?: return@runCatching null
            RepeatMessageSelection(message, storedMessage, nativeMessage)
        }.getOrNull()
    }

    private fun chooseRepeatMessage(storedMessage: WeChatMessage?, nativeMessage: WeChatMessage?): WeChatMessage? {
        val stored = storedMessage
        val native = nativeMessage
        if (native != null && host.payloads.isRetransmittableAppMessage(native)) {
            if (stored == null ||
                !host.payloads.isRetransmittableAppMessage(stored) ||
                stored.bodyContent().isBlank()
            ) {
                return native
            }
        }
        return stored ?: native
    }

    private fun isUnsupportedRepeatMessage(message: WeChatMessage): Boolean {
        return message.isRedPacket() || message.isTransfer()
    }

    private fun repeatQuoteMessage(talker: String, message: WeChatMessage): Boolean {
        if (talker.isBlank() || message.msgId <= 0L) return false
        val title = message.getQuoteMsg()?.title?.takeIf { it.isNotBlank() }
            ?: WeChatMessage.xmlTag(message.bodyContent(), "title").takeIf { it.isNotBlank() }
            ?: message.bodyContent()
        return runCatching { host.sendQuote(talker, message.msgId, title) }.getOrDefault(false)
    }

    private fun repeatVoiceSilentlyAsync(
        talker: String,
        message: WeChatMessage,
        nativeSource: Any?,
        vararg durationCandidates: WeChatMessage?
    ): Boolean {
        if (talker.isBlank()) return false
        val voices = host.voices
        if (!voices.canSendSilently()) return false
        if (resources.isClosed()) return false
        return runCatching {
            val candidates = voiceMessageCandidates(message, durationCandidates)
            val fileName = candidates.asSequence().map { voiceFileName(it) }.firstOrNull { it.isNotBlank() }
                ?: return false
            val path = voices.resolvePath(nativeSource, fileName).takeIf { it.isNotBlank() } ?: return false
            val duration = resolveVoiceDuration(candidates, nativeSource, fileName)
            if (!resources.isActive() || host.currentTalker() != talker || !host.sameAccount()) return false
            voices.send(talker, path, duration)
        }.getOrElse { logger("复读语音准备失败", it); false }
    }

    private fun startQuickRetransmit(talker: String, payload: WeChatRetransmitPayload): Boolean {
        val activity = host.activity()
        val launchContext = activity ?: host.application
        val intent = Intent()
        intent.setClassName(host.application.packageName, MSG_RETRANSMIT_UI)
        if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.putExtra("Retr_MsgQuickShare", true)
        intent.putExtra("Select_Conv_User", talker)
        intent.putExtra("custom_send_text", "")
        intent.putExtra("Retr_Msg_Type", payload.retrType)
        intent.putExtra("Retr_Msg_Id", payload.msgId)
        intent.putExtra("Retr_MsgTalker", payload.sourceTalker)
        intent.putExtra("Retr_Msg_content", payload.content)
        intent.putExtra("Retr_File_Name", payload.fileName)
        intent.putExtra("Edit_Mode_Sigle_Msg", true)
        intent.putExtra("Retr_MsgFromScene", payload.msgFromScene)
        intent.putExtra("Retr_show_success_tips", false)
        intent.putExtra("Retr_go_to_chattingUI", false)
        intent.putExtra("Retr_start_where_you_are", true)
        intent.putExtra(EXTRA_NICE_SILENT_REPEAT, true)
        intent.putExtra("scene_from", 17)
        if (payload.length > 0) {
            intent.putExtra("Retr_length", payload.length)
        }
        val lease = host.files.handoff(payload.fileName, intent)
        return runCatching {
            launchContext.startActivity(intent)
            true
        }.getOrElse {
            host.files.cancel(lease)
            logger("复读启动微信转发失败", it)
            false
        }
    }

    private fun buildRetransmitPayload(message: WeChatMessage, nativeMessage: Any?): WeChatRetransmitPayload? {
        return host.payloads.build(message, nativeMessage)
    }

    private fun voiceFileName(message: WeChatMessage): String {
        message.imagePath.takeIf { it.isNotBlank() }?.let { return it }
        val body = message.bodyContent()
        val colonParts = body.trimEnd('\n', '\r').split(':')
        if (colonParts.size >= 3 && body.indexOf('<') < 0) {
            return when {
                colonParts.size == 4 -> colonParts[1]
                else -> colonParts[0]
            }.trim()
        }
        return WeChatMessage.xmlAttr(body, "filename")
            .ifBlank { WeChatMessage.xmlAttr(body, "voiceurl") }
            .ifBlank { WeChatMessage.xmlTag(body, "filename") }
    }

    private fun resolveVoiceDuration(messages: List<WeChatMessage>, nativeSource: Any?, fileName: String): Int {
        val msgId = messages.firstOrNull { it.msgId > 0L }?.msgId ?: 0L
        val contents = messages.flatMap { message ->
            buildList {
                add(message.bodyContent())
                if (message.content != message.bodyContent()) add(message.content)
            }
        }
        return host.durations.resolve(
            nativeSource,
            fileName,
            msgId,
            contents,
            DEFAULT_VOICE_DURATION_MS
        )
    }

    private fun voiceMessageCandidates(
        primary: WeChatMessage,
        others: Array<out WeChatMessage?>
    ): List<WeChatMessage> {
        val result = ArrayList<WeChatMessage>(others.size + 1)
        fun add(message: WeChatMessage?) {
            if (message == null || !message.isVoice()) return
            if (result.any { it === message }) return
            result += message
        }
        add(primary)
        others.forEach(::add)
        return result
    }

    private fun messageFromNative(nativeMessage: Any?, talker: String, msgId: Long): WeChatMessage? {
        val source = nativeMessage ?: return null
        val content = nativeMessageContent(source)
        val type = parseInt(readMessageValue(source, "getType", "field_type", "type"))
            ?.takeIf { it > 0 }
            ?: WeChatMessage.inferType(content)
        if (type <= 0) return null
        val imagePath = readMessageValue(source, "getImgPath", "field_imgPath", "imgPath") as? String ?: ""
        val sourceTalker = readMessageValue(source, "getTalker", "field_talker", "talker") as? String ?: talker
        val msgSource = readMessageValue(source, "getMsgSource", "field_msgSource", "msgSource") as? String ?: ""
        val isSend = parseInt(readMessageValue(source, "getIsSend", "field_isSend", "isSend")) ?: 0
        return WeChatMessage(
            msgId,
            0L,
            type,
            0,
            isSend,
            0L,
            sourceTalker,
            content,
            imagePath,
            "",
            "",
            0,
            msgSource,
            ""
        )
    }

    private fun nativeMessageTalker(source: Any): String {
        return (readMessageValue(source, "getTalker", "field_talker", "talker") as? String)
            ?.trim()
            .orEmpty()
    }

    private fun nativeMessageContent(source: Any): String {
        (KavaReflector.readField(source, "field_content") as? String)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        (KavaReflector.readField(source, "content") as? String)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        voiceContentGetter(source)?.let { method ->
            (KavaReflector.invoke(method, source) as? String)
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return (KavaReflector.invoke(KavaReflector.findMethod(source.javaClass, "getContent"), source) as? String).orEmpty()
    }

    private fun voiceContentGetter(source: Any): Method? {
        val clazz = source.javaClass
        return voiceContentGetterCache.getOrPut(clazz) {
            KavaReflector.declaredMethods(clazz)
                .filter { method ->
                    method.parameterTypes.isEmpty() &&
                        method.returnType == String::class.java &&
                        method.name in arrayOf("getContent", "j", "A1", "U1", "W0")
                }
                .mapNotNull { method ->
                    val value = KavaReflector.invoke(method, source) as? String ?: return@mapNotNull null
                    val score = voiceContentScore(value)
                    if (score <= 0) null else method to score
                }
                .maxByOrNull { it.second }
                ?.first
                ?: arrayOf("getContent", "j", "A1", "U1", "W0").firstNotNullOfOrNull { name ->
                    KavaReflector.findMethod(clazz, name)
                        ?.takeIf { it.parameterTypes.isEmpty() && it.returnType == String::class.java }
                }
        }
    }

    private fun voiceContentScore(value: String): Int {
        if (value.isBlank()) return 0
        var score = 1
        if (value.contains("voicelength", ignoreCase = true) || value.contains("length=", ignoreCase = true)) score += 12
        if (value.contains(':')) score += 4
        if (value.contains('<')) score += 2
        return score
    }

    private fun readMessageValue(source: Any, getter: String, fieldName: String, fallbackField: String): Any? {
        KavaReflector.invoke(KavaReflector.findMethod(source.javaClass, getter), source)?.let { return it }
        KavaReflector.readField(source, fieldName)?.let { return it }
        return KavaReflector.readField(source, fallbackField)
    }

    private fun parseInt(value: Any?): Int? {
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }
    }

    private fun findChatFooterForQuote(row: View): Any? {
        val cached = lastFooterRef.get()
        if (cached is View && cached.isAttachedToWindow) return cached
        row.rootView?.let { root ->
            findChatFooterInView(root)?.let { return it }
        }
        val activity = host.activity()
        val decor = activity?.window?.decorView
        if (decor != null) {
            findChatFooterInView(decor)?.let { return it }
        }
        return null
    }

    private fun findRootView(holder: Any): View? {
        (KavaReflector.readField(holder, "itemView") as? View)?.let { return it }
        return KavaReflector.readField(findRootField(holder.javaClass), holder) as? View
    }

    private fun findRootField(clazz: Class<*>): Field? {
        holderRootFieldCache[clazz]?.let { return it }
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
        itemMethodCache[adapter.javaClass]?.let {
            KavaReflector.invoke(it, adapter, position)
                ?.takeIf { item -> resolveNativeMessage(item) != null }
                ?.let { item -> return item }
            itemMethodCache.remove(adapter.javaClass, it)
        }
        for (methodName in ITEM_METHOD_NAMES) {
            var current: Class<*>? = adapter.javaClass
            while (current != null && current != Any::class.java) {
                val methods = KavaReflector.declaredMethods(current)
                    .filter {
                        it.parameterTypes.size == 1 &&
                            (it.parameterTypes[0] == Integer.TYPE || it.parameterTypes[0] == Int::class.java) &&
                            it.returnType != Void.TYPE &&
                            it.name == methodName
                    }
                for (method in methods) {
                    KavaReflector.invoke(method, adapter, position)
                        ?.takeIf { item -> resolveNativeMessage(item) != null }
                        ?.let { item ->
                            itemMethodCache[adapter.javaClass] = method
                            return item
                        }
                }
                current = current.superclass
            }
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
                it.name == "K" || it.name == "I" || it.name == "items" || it.name == "data" || it.name == "list"
            }
            if (field != null) {
                listItem(KavaReflector.readField(field, adapter), position)?.let {
                    itemListFieldCache[adapter.javaClass] = field
                    return it
                }
            }
            current = current.superclass
        }
        return findNestedListItem(adapter, position, Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()), 0)
    }

    private fun listItem(list: Any?, position: Int): Any? {
        if (list == null || position < 0) return null
        if (list is List<*> && position < list.size) return list[position]
        var current: Class<*>? = list.javaClass
        while (current != null && current != Any::class.java) {
            val field = KavaReflector.declaredFields(current).firstOrNull {
                java.util.List::class.java.isAssignableFrom(it.type) &&
                    it.name in arrayOf("o", "items", "data", "list")
            }
            if (field != null) {
                listItem(KavaReflector.readField(field, list), position)?.let { return it }
            }
            current = current.superclass
        }
        return KavaReflector.invoke(KavaReflector.findMethod(list.javaClass, "get", Integer.TYPE), list, position)
            ?: KavaReflector.invoke(KavaReflector.findMethod(list.javaClass, "get", Int::class.java), list, position)
    }

    private fun findNestedListItem(source: Any?, position: Int, visited: MutableSet<Any>, depth: Int): Any? {
        if (source == null || position < 0 || depth > 3 || !visited.add(source)) return null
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

    private fun messageId(msg: Any): Long = messageIdAccessors.read(msg)
    private fun resolveNativeMessage(source: Any): Any? {
        if (isLikelyNativeMessage(source) && messageId(source) > 0L) return source
        return resolveNativeMessage(source, Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()), 0)
    }

    private fun resolveNativeMessage(source: Any?, visited: MutableSet<Any>, depth: Int): Any? {
        if (source == null || depth > 4 || !visited.add(source)) return null
        val className = source.javaClass.name
        if (isLikelyNativeMessage(source) && messageId(source) > 0L) return source
        if (className.startsWith("java.") || className.startsWith("android.")) return null
        if (source is View || source is ViewGroup) return null
        if (source is Collection<*>) {
            for (item in source) {
                resolveNativeMessage(item, visited, depth + 1)?.let { return it }
            }
            return null
        }
        for (field in messageFields(source.javaClass)) {
            val value = KavaReflector.readField(field, source) ?: continue
            resolveNativeMessage(value, visited, depth + 1)?.let { return it }
        }
        return null
    }

    private fun messageFields(type: Class<*>): List<Field> {
        nestedMessageFields[type]?.let { return it }
        val fields = ArrayList<Field>()
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                val fieldType = field.type
                if (!fieldType.isPrimitive && !fieldType.isArray && fieldType != String::class.java &&
                    !Number::class.java.isAssignableFrom(fieldType)) fields += field
            }
            current = current.superclass
        }
        if (nestedMessageFields.size < 128) nestedMessageFields[type] = fields
        return fields
    }

    private fun isLikelyNativeMessage(value: Any): Boolean {
        val type = value.javaClass
        if (type.name.startsWith("com.tencent.mm.storage.")) return true
        messageTypes[type]?.let { return it }
        val supported = KavaReflector.declaredMethods(type).any { method ->
            method.parameterTypes.isEmpty() && (method.name == "getMsgId" || method.name == "getMsgID") &&
                (method.returnType == java.lang.Long.TYPE || method.returnType == java.lang.Long::class.java)
        }
        if (messageTypes.size < 128) messageTypes[type] = supported
        return supported
    }

    private fun parseLong(value: Any?): Long? {
        return when (value) {
            is Number -> value.toLong()
            is String -> value.trim().toLongOrNull()
            else -> null
        }
    }

    private fun findChatFooterInView(view: View): Any? {
        if (isChatFooter(view)) {
            lastFooterRef = WeakReference(view)
            return view
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findChatFooterInView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun isChatFooter(value: Any): Boolean {
        var current: Class<*>? = value.javaClass
        while (current != null && current != Any::class.java) {
            if (current.name == CHAT_FOOTER) return true
            current = current.superclass
        }
        return false
    }

    private fun findRecyclerTarget(recyclerView: View, x: Float, y: Float): QuoteHit? {
        val group = recyclerView as? ViewGroup ?: return null
        for (i in minOf(group.childCount, 128) - 1 downTo 0) {
            val child = group.getChildAt(i) ?: continue
            if (x < child.left || x > child.right || y < child.top || y > child.bottom) continue
            (rootTargets[child] ?: findTargetFromViewTree(child))?.let { target ->
                return QuoteHit(child, target)
            }
        }
        return null
    }

    private fun findTargetFromViewTree(view: View): QuoteTarget? {
        val pending = java.util.ArrayDeque<View>()
        pending.add(view)
        var remaining = 128
        while (pending.isNotEmpty() && remaining-- > 0) {
            val current = pending.removeLast()
            rootTargets[current]?.let { return it }
            if (current is ViewGroup) {
                val children = minOf(current.childCount, remaining - pending.size)
                for (i in children - 1 downTo 0) pending.add(current.getChildAt(i))
            }
        }
        return null
    }

    private fun refreshQuoteUi(footer: Any) {
        val method = findQuoteVisibilityMethod(footer.javaClass)
        if (method != null && KavaReflector.invokeSuccessfully(method, footer, View.VISIBLE)) {
            refreshViewTree(footer as? View)
            return
        }
        findTaggedQuoteView(footer)?.let { view ->
            view.visibility = View.VISIBLE
            refreshViewTree(view)
        }
    }

    private fun refreshLegacyFooterComponent(footer: Any, msgId: Long) {
        val component = findLegacyQuoteComponent(footer) ?: return
        writeLegacyQuoteState(component, footer, msgId)
        for (method in findFooterRefreshMethods(component.javaClass)) {
            KavaReflector.invokeSuccessfully(method, component)
        }
        refreshViewTree(footer as? View)
    }

    private fun findLegacyQuoteComponent(footer: Any): Any? {
        val chattingContext = KavaReflector.invokeMethod(footer, "getChattingContext") ?: return null
        val chattingContextHost = KavaReflector.invokeMethod(chattingContext, "a") ?: return null
        val manager = KavaReflector.readField(chattingContextHost, "c") ?: return null
        val interfaces = KavaReflector.loadClass("rb4.i1", host.loader)?.let { listOf(it) }
            ?: emptyList()
        for (interfaceClass in interfaces) {
            val method = KavaReflector.findCompatibleMethod(manager.javaClass, "a", interfaceClass) ?: continue
            val component = KavaReflector.invoke(method, manager, interfaceClass)
            if (component != null && findFooterRefreshMethods(component.javaClass).isNotEmpty()) return component
        }
        return null
    }

    private fun writeLegacyQuoteState(component: Any, footer: Any, msgId: Long) {
        val quoteField = KavaReflector.findFieldRecursive(component.javaClass, "i")
        if (quoteField != null &&
            (quoteField.type == java.lang.Long.TYPE || quoteField.type == java.lang.Long::class.java)
        ) {
            KavaReflector.writeField(quoteField, component, msgId)
        }
        val textField = KavaReflector.findFieldRecursive(component.javaClass, "g")
        if (textField != null && textField.type == String::class.java) {
            val text = KavaReflector.invokeMethod(footer, "getLastText") as? String ?: ""
            KavaReflector.writeField(textField, component, text)
        }
    }

    private fun findFooterRefreshMethods(clazz: Class<*>): List<Method> {
        footerRefreshMethodCache[clazz]?.let { return it }
        val result = ArrayList<Method>()
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            for (method in KavaReflector.declaredMethods(current)) {
                if (method.returnType != Void.TYPE || Modifier.isStatic(method.modifiers)) continue
                if (method.parameterTypes.isNotEmpty()) continue
                if (method.name == "M0") {
                    KavaReflector.accessible(method)?.let { result.add(it) }
                }
            }
            current = current.superclass
        }
        footerRefreshMethodCache[clazz] = result
        return result
    }

    private fun refreshViewTree(view: View?) {
        var current = view
        repeat(4) {
            val target = current ?: return
            target.requestLayout()
            target.invalidate()
            current = target.parent as? View
        }
    }

    private fun focusChatInput(footer: Any) {
        switchTextInputMode(footer)
        val footerView = footer as? View ?: return
        requestKeyboardLater(footerView, 80L, 0)
    }

    private fun requestKeyboardLater(footer: View, delay: Long, retry: Int) {
        resources.postDelayed("swipe-keyboard", delay) {
            val input = findNativeQuoteInput(footer) ?: return@postDelayed
            input.isFocusable = true
            input.isFocusableInTouchMode = true
            input.requestFocusFromTouch()
            input.requestFocus()
            if (input is EditText) {
                input.setSelection(input.text?.length ?: 0)
            }
            input.performClick()
            val imm = input.context.getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            if (retry < 2 && !input.hasFocus()) requestKeyboardLater(footer, 120L, retry + 1)
        }
    }

    private fun switchTextInputMode(footer: Any) {
        KavaReflector.invokeMethod(footer, "setToSendTextColor", true)
        val method = KavaReflector.findMethod(footer.javaClass, "setMode", Integer.TYPE)
            ?: KavaReflector.findMethod(footer.javaClass, "setMode", Int::class.java)
            ?: return
        if (KavaReflector.invokeSuccessfully(method, footer, 1)) return
        KavaReflector.invokeSuccessfully(method, footer, 0)
    }

    private fun findNativeQuoteInput(footer: Any): View? {
        KavaReflector.readField(footer, "m")?.let { holder ->
            val accessor = if (host.targets.modern) "i" else "g"
            (KavaReflector.invokeMethod(holder, accessor) as? View)?.let { return it }
            if (!host.targets.modern) return KavaReflector.invokeMethod(holder, "j") as? View
        }
        return null
    }

    private fun findQuoteVisibilityMethod(clazz: Class<*>): Method? {
        quoteVisibilityMethodCache[clazz]?.let { return it }
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            for (method in KavaReflector.declaredMethods(current)) {
                val types = method.parameterTypes
                if (method.returnType == Void.TYPE &&
                    !Modifier.isStatic(method.modifiers) &&
                    method.name == "setMsgQuoteRlVisibility" &&
                    types.size == 1 &&
                    (types[0] == Integer.TYPE || types[0] == Int::class.java)
                ) {
                    val accessible = KavaReflector.accessible(method)
                    if (accessible != null) quoteVisibilityMethodCache[clazz] = accessible
                    return accessible
                }
            }
            current = current.superclass
        }
        return null
    }

    private fun findTaggedQuoteView(footer: Any): View? {
        var current: Class<*>? = footer.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                if (!View::class.java.isAssignableFrom(field.type)) continue
                val view = KavaReflector.readField(field, footer) as? View ?: continue
                if (view.tag != null) return view
            }
            current = current.superclass
        }
        return null
    }

    private fun invokeNewQuoteMethod(footer: Any, talker: String, msgId: Long, nativeMessage: Any?): Boolean {
        val method = findNewQuoteMethod(footer.javaClass) ?: return false
        if (KavaReflector.invokeSuccessfully(method, footer, talker, msgId, null)) return true
        if (nativeMessage != null && isAssignable(method.parameterTypes.getOrNull(2), nativeMessage) &&
            KavaReflector.invokeSuccessfully(method, footer, talker, msgId, nativeMessage)
        ) {
            return true
        }
        newQuoteMethodCache.remove(footer.javaClass)
        if (method == dexQuoteMethod) dexQuoteMethod = null
        return false
    }

    private fun findNewQuoteMethod(clazz: Class<*>): Method? {
        dexLocatedQuoteMethod()?.takeIf { clazz.isAssignableFrom(it.declaringClass) || it.declaringClass.isAssignableFrom(clazz) }?.let {
            return it
        }
        newQuoteMethodCache[clazz]?.let { return it }
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            for (method in KavaReflector.declaredMethods(current)) {
                val types = method.parameterTypes
                if (method.returnType == Void.TYPE &&
                    !Modifier.isStatic(method.modifiers) &&
                    types.size == 3 &&
                    types[0] == String::class.java &&
                    (types[1] == java.lang.Long.TYPE || types[1] == java.lang.Long::class.java) &&
                    !types[2].isPrimitive &&
                    !types[2].name.startsWith("java.") &&
                    !types[2].name.startsWith("android.")
                ) {
                    val accessible = KavaReflector.accessible(method)
                    if (accessible != null) newQuoteMethodCache[clazz] = accessible
                    return accessible
                }
            }
            current = current.superclass
        }
        return null
    }

    private fun dexLocatedQuoteMethod(): Method? {
        dexQuoteMethod?.let { return it }
        dexQuoteMethod = host.targets.quoteMethod
        return dexQuoteMethod
    }

    private fun invokeQuoteInfoMethod(footer: Any, nativeMessage: Any?): Boolean {
        if (nativeMessage == null) return false
        val methods = findQuoteInfoMethods(footer.javaClass)
        if (methods.isEmpty()) return false
        fun invoke(message: Any): Boolean {
            val method = methods.firstOrNull { isAssignable(it.parameterTypes[0], message) } ?: return false
            return KavaReflector.invokeSuccessfully(method, footer, message)
        }
        // Bound rows already carry the native record. Only expand compatibility
        // wrappers when the direct object cannot be accepted by a real setter.
        if (invoke(nativeMessage)) return true
        for (message in nativeMessageCandidates(nativeMessage)) {
            if (invoke(message)) return true
        }
        return false
    }

    private fun nativeMessageCandidates(source: Any): List<Any> {
        val result = ArrayList<Any>()
        val sourceMsgId = messageId(source)
        var current: Class<*>? = source.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                val value = KavaReflector.readField(field, source) ?: continue
                if (value === source || result.any { it === value }) continue
                val className = value.javaClass.name
                if (!className.startsWith("com.tencent.mm.storage.") && sourceMsgId <= 0L) continue
                if (sourceMsgId > 0L && messageId(value) != sourceMsgId) continue
                result.add(value)
            }
            current = current.superclass
        }
        return result
    }

    private fun findQuoteInfoMethods(clazz: Class<*>): List<Method> {
        quoteInfoMethodCache[clazz]?.let { return it }
        val result = ArrayList<Method>()
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            for (method in KavaReflector.declaredMethods(current)) {
                val types = method.parameterTypes
                if (method.returnType == Void.TYPE &&
                    !Modifier.isStatic(method.modifiers) &&
                    method.name == "setLastQuoteMsgInfo" &&
                    types.size == 1 && !types[0].isPrimitive
                ) {
                    result.add(KavaReflector.accessible(method))
                }
            }
            current = current.superclass
        }
        // An empty result is stable metadata too; do not retry missing members on touch UP.
        quoteInfoMethodCache[clazz] = result
        return result
    }

    private fun invokeQuoteIdMethod(footer: Any, msgId: Long): Boolean {
        val method = findQuoteIdMethod(footer.javaClass) ?: return false
        if (KavaReflector.invokeSuccessfully(method, footer, msgId)) return true
        quoteIdMethodCache.remove(footer.javaClass)
        return false
    }

    private fun findQuoteIdMethod(clazz: Class<*>): Method? {
        quoteIdMethodCache[clazz]?.let { return it }
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            for (method in KavaReflector.declaredMethods(current)) {
                val types = method.parameterTypes
                if (method.returnType == Void.TYPE &&
                    !Modifier.isStatic(method.modifiers) &&
                    method.name == "setLastQuoteMsgId" &&
                    types.size == 1 &&
                    (types[0] == java.lang.Long.TYPE || types[0] == java.lang.Long::class.java)
                ) {
                    val accessible = KavaReflector.accessible(method)
                    if (accessible != null) quoteIdMethodCache[clazz] = accessible
                    return accessible
                }
            }
            current = current.superclass
        }
        return null
    }

    private fun isAssignable(parameterType: Class<*>?, value: Any?): Boolean {
        if (parameterType == null || value == null) return false
        return parameterType.isAssignableFrom(value.javaClass)
    }

    private fun isEnabled(): Boolean {
        return isQuoteEnabled() || isRepeatEnabled()
    }

    private fun isQuoteEnabled(): Boolean = context.setting(SwipeQuoteSettings.QUOTE_ENABLED)
    private fun isRepeatEnabled(): Boolean = context.setting(SwipeQuoteSettings.REPEAT_ENABLED)
    private fun dp(value: Float): Float = value * host.application.resources.displayMetrics.density
    private fun triggerDistance(direction: SwipeDirection): Float {
        return when (direction) {
            SwipeDirection.RIGHT_REPEAT -> dp(92f)
            SwipeDirection.LEFT_QUOTE -> dp(52f)
            SwipeDirection.NONE -> Float.MAX_VALUE
        }
    }

    private class QuoteHit(row: View, val target: QuoteTarget) {
        private val reference = WeakReference(row)
        val row: View? get() = reference.get()
    }

    private data class QuoteTarget(val talker: String, val msgId: Long, private val message: WeakReference<Any>) {
        constructor(talker: String, msgId: Long, nativeMessage: Any?) : this(talker, msgId, WeakReference(nativeMessage))
        val nativeMessage: Any? get() = message.get()
    }

    private data class RepeatMessageSelection(
        val message: WeChatMessage,
        val storedMessage: WeChatMessage?,
        val nativeMessage: WeChatMessage?
    )

    private enum class SwipeDirection {
        NONE,
        LEFT_QUOTE,
        RIGHT_REPEAT
    }

    private class TouchState {
        var downX = 0f
        var downY = 0f
        var hit: QuoteHit? = null
        private var rowRef = WeakReference<View>(null)
        var visualRow: View?
            get() = rowRef.get()
            set(value) { rowRef = WeakReference(value) }
        var direction = SwipeDirection.NONE
        var tracking = false
        var dragging = false
        var armed = false
        var hapticSent = false
        var triggered = false
        var lastEventTime = 0L
        var lastAction = -1
        var lastResult = false
    }

    private companion object {
        const val CHAT_FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
        const val MSG_RETRANSMIT_UI = "com.tencent.mm.ui.transmit.MsgRetransmitUI"
        const val EXTRA_NICE_SILENT_REPEAT = "com.nice.mm.swipe_silent_repeat"
        const val DEFAULT_VOICE_DURATION_MS = 1000
        val ITEM_METHOD_NAMES = arrayOf("getItem", "K0")
        val RECYCLER_VIEW_CLASSES = arrayOf(
            "androidx.recyclerview.widget.RecyclerView",
            "android.support.v7.widget.RecyclerView"
        )
    }

}

private class SwipeVisual(val baseX: Float, val baseAlpha: Float) {
    var x = baseX
    var alpha = baseAlpha
    var ownsX = true
    var ownsAlpha = true
    var animator: ValueAnimator? = null
}
private const val MAX_SWIPE_VISUALS = 256
