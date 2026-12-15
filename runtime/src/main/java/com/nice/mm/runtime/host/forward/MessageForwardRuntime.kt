package com.nice.mm.runtime.host.forward
import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.MessageForwardSettings as S
import com.nice.mm.runtime.host.forward.MultiSelectMessageResolver.ForwardSource

private typealias ForwardSelectionSend = (List<String>, Int, String) -> Unit

internal class MessageForwardHooker(
    private val host: ForwardHost,
    private val snsResolver: SnsForwardContentResolver,
    private val logger: (String, Throwable?) -> Unit
) {
    private val context = host.context
    @Volatile private var closed = false
    private val contactSession = ForwardContacts(host)
    private val resources = ForwardScope(context)
    private val pendingPreparations = ConcurrentHashMap.newKeySet<AtomicBoolean>()
    private val loadingDialogs = ConcurrentHashMap.newKeySet<ForwardUi.DialogHandle>()
    private val activeSends = ConcurrentHashMap.newKeySet<SelectedMessageSendHandle>()
    private val main = ForwardHandler(context)
    private val multiSends = MultiMessageForward(host, main)
    private val hookedMethods = Collections.newSetFromMap(ConcurrentHashMap<Method, Boolean>())
    private val bindingsByItem = Collections.synchronizedMap(WeakHashMap<MenuItem, MessageBinding>())
    private val bindingsByGroup = ConcurrentHashMap<Int, MessageBinding>()
    private val favoriteBindingsByItem = Collections.synchronizedMap(WeakHashMap<MenuItem, FavoriteBinding>())
    @Volatile private var lastFavoriteHandledItem: WeakReference<MenuItem>? = null
    @Volatile private var lastFavoriteHandledAt = 0L
    private val messageIdMethods = ConcurrentHashMap<Class<*>, Method>()
    private val executor = ForwardExecutor(context)
    private val systemShare = MessageForwardSystemShare(host)
    private val chatLivePhotoResolver = ChatLivePhotoResolver(host, logger)
    private var snsEditor: SnsForwardEditor? = null

    fun install() {
        if (context.setting(S.SNS_ENABLED)) {
            val editor = SnsForwardEditor(host, snsResolver, ::putPreparedImageItems)
            context.own(editor)
            snsEditor = editor
            host.snsEditor = editor
            editor.install()
        }
        if (context.setting(S.CHAT_ENABLED)) {
            chatLivePhotoResolver.warmup()
            host.single.menuCreateMethods(context, logger).also { check(it.isNotEmpty()) }.forEach { method ->
                context.modify(method) { call -> val result = call.proceed(); if (!closed) addForwardMenu(call); result }
            }
            host.single.menuClickMethods(context, logger).also { check(it.isNotEmpty()) }.forEach { method ->
                context.modify(method) { call ->
                    if (!closed && (call.argument(0) as? MenuItem)?.itemId == host.single.HCHAT_FORWARD_MENU_ITEM_ID) {
                        // Snapshot/media resolution runs on the owned worker, never inside the native menu hook.
                        handleForwardClick(call); null
                    } else call.proceed()
                }
            }
        }
        if (context.setting(S.MULTI_ENABLED)) {
            host.multiResolver.warmForward()
            val create = checkNotNull(host.multi.menuCreateMethod(context, logger))
            val click = checkNotNull(host.multi.menuClickMethod(context, logger))
            val exit = checkNotNull(host.multi.multiSelectExitMethod(context, click, logger))
            context.modify(create) { call -> val result=call.proceed(); if (!closed) addMultiForwardMenu(call); result }
            context.modify(click) { call ->
                if (!closed && (call.argument(0) as? MenuItem)?.itemId == MULTI_FORWARD_MENU_ITEM_ID) {
                    handleMultiForwardClick(call, exit); null
                } else call.proceed()
            }
        }
        if (context.setting(S.FAVORITE_ENABLED)) {
            // Resolve both adapter methods on the installation worker before the first UI callback.
            host.favoriteResolver
            host.favoriteMenus.menuCreateMethods().also { check(it.isNotEmpty()) }.forEach { method ->
                context.modify(method) { call -> val result=call.proceed(); if (!closed) addFavoriteForwardMenu(call); result }
            }
            host.favoriteMenus.menuClickMethods().also { check(it.isNotEmpty()) }.forEach { method ->
                context.modify(method) { call ->
                    if (!closed && (call.argument(0) as? MenuItem)?.itemId == FAVORITE_FORWARD_MENU_ITEM_ID) {
                        handleFavoriteForwardClick(call); null
                    } else call.proceed()
                }
            }
            host.favoriteMenus.selectClickMethods().forEach { method ->
                context.modify(method) { call ->
                    if (!closed && handleFavoriteSelectClick(call)) null else call.proceed()
                }
            }
        }
    }
    @Synchronized
    fun destroy() {
        if (closed) return
        closed = true
        contactSession.close()
        pendingPreparations.forEach { it.set(true) }
        pendingPreparations.clear()
        activeSends.forEach { runCatching { it.stopPending() } }
        activeSends.clear()
        multiSends.close()
        resources.close()
        hookedMethods.clear()
        main.removeCallbacksAndMessages(null)
        val dialogs = loadingDialogs.toList()
        loadingDialogs.clear()
        main.post { dialogs.forEach { runCatching { it.close() } } }
        bindingsByItem.clear()
        bindingsByGroup.clear()
        favoriteBindingsByItem.clear()
        lastFavoriteHandledItem = null
        lastFavoriteHandledAt = 0L
        executor.shutdown()
        host.ui.close()
    }

    private fun submitPreparation(action: () -> Unit): Boolean {
        if (closed) return false
        return try { executor.execute(action); true }
        catch (failure: java.util.concurrent.RejectedExecutionException) {
            context.report(failure)
            toast(currentActivity(), "转发忙，请稍后重试")
            false
        }
    }
    private fun addForwardMenu(param: FeatureInvocation) {
        clearBindings()
        if (!singleForwardEnabled()) return
        val args = param.arguments() ?: return
        val menu = args.getOrNull(0) ?: return
        val view = args.getOrNull(1) as? View ?: return
        host.observeSource(view)
        val nativeMessage = resolveNativeMessage(view.tag) ?: return
        if (nativeMessageType(nativeMessage) == null) return
        val item = addMenuItem(menu, view, readMenuGroupId(menu)) ?: return
        val binding = MessageBinding(nativeMessage)
        bindingsByItem[item] = binding
        bindingsByGroup[item.groupId] = binding
        moveAfterRepeat(menu, item)
    }

    private fun handleForwardClick(param: FeatureInvocation) {
        if (!singleForwardEnabled()) return
        val item = param.arguments()?.firstNotNullOfOrNull { it as? MenuItem } ?: return
        if (item.itemId != host.single.HCHAT_FORWARD_MENU_ITEM_ID) return
        val binding = consumeBinding(item)
        val activity = currentActivity()
        if (binding == null || activity == null) {
            toast(activity, "消息不可转发")
            return
        }
        submitPreparation {
            val snapshot = SelectedMessageSnapshot.fromNative(host, binding.nativeMessage)
                ?: SelectedMessageSnapshot.fromNativeForMoments(host, binding.nativeMessage)
            main.post {
                if (!closed && !activity.isFinishing && !activity.isDestroyed) {
                    if (snapshot == null) toast(activity, "无法读取该消息") else showActions(activity, snapshot)
                }
            }
        }
    }

    private fun addMultiForwardMenu(param: FeatureInvocation) {
        if (!multiForwardEnabled()) return
        // Native m5 has no captured list. Its b5.w0() delegate performs DB lookups;
        // validate the n5.d snapshot on click/worker instead of querying during menu creation.
        val menu = param.argument(0) ?: return
        addPlainMenuItem(menu, MULTI_FORWARD_MENU_ITEM_ID, MENU_TITLE)
    }

    private fun handleMultiForwardClick(
        param: FeatureInvocation,
        exitMethod: Method
    ) {
        if (!multiForwardEnabled()) return
        val item = param.arguments()?.firstNotNullOfOrNull { it as? MenuItem } ?: return
        if (item.itemId != MULTI_FORWARD_MENU_ITEM_ID) return

        val activity = currentActivity() ?: return
        if (!host.sameAccount()) return
        val selected = host.multiResolver.captureForward(param.receiver())
        if (selected.isEmpty()) {
            toast(activity, "未找到选中的消息")
            return
        }
        val exitTarget = host.multiUi.resolveExitTarget(param.receiver(), exitMethod, logger)
        if (exitTarget == null || !exitTarget.exit(logger)) {
            toast(activity, "无法退出多选状态，请稍后重试")
            return
        }
        runCatching {
            val share = selected.singleOrNull()?.let { source ->
                { shareMessage(activity) { resolveSelected(source, false) } }
            }
            showActions(activity, { prepareChatMoments(activity) { prepareSelectedMoments(activity, selected) } },
                { targets, channel, title -> multiSends.start(activity, selected, targets, channel, title) }, share)
        }.onFailure { toast(activity, "无法打开N转发面板") }
    }

    private fun resolveSelected(source: ForwardSource, moments: Boolean): SelectedMessageSnapshot? {
        if (!host.sameAccount() || !host.multiResolver.isCurrent(source)) return null
        return SelectedMessageSnapshot.fromSelected(host, checkNotNull(source.message), source.talker, moments)
            ?.takeIf { it.msgId == source.id && host.multiResolver.isCurrent(source) }
    }

    private fun prepareSelectedMoments(activity: Activity, selected: List<ForwardSource>): MomentsPreparation {
        momentsCombinationError(selected.map { WeChatMessageTypes.normalize(it.type) })?.let { return MomentsPreparation(error = it) }
        val ordered = selected.sortedWith(compareBy<ForwardSource> { it.time }.thenBy { it.id })
        return prepareMomentsIntent(activity, ordered.size) { index -> resolveSelected(ordered[index], true) }
    }

    private fun addFavoriteForwardMenu(param: FeatureInvocation) {
        if (!favoriteForwardEnabled()) return
        val menu = param.argument(0) ?: return
        val view = param.argument(1) as? View
        val favorite = host.favoriteResolver.menuItem(param.receiver(), view) ?: return
        val localId = host.favoriteResolver.localId(favorite)
        val activity = host.favoriteResolver.activity(view?.context) ?: currentActivity() ?: return
        host.observeSource(view)
        val item = addIconMenuItem(menu, view, readMenuGroupId(menu),
            FAVORITE_FORWARD_MENU_ITEM_ID, FAVORITE_FORWARD_MENU_TITLE) ?: return
        synchronized(favoriteBindingsByItem) {
            // Only the currently built menu can be consumed; no cross-page pending-ID fallback.
            favoriteBindingsByItem.clear()
            favoriteBindingsByItem[item] = FavoriteBinding(localId, WeakReference(activity))
        }
    }

    private fun handleFavoriteForwardClick(param: FeatureInvocation) {
        if (!favoriteForwardEnabled()) return
        val item = param.argument(0) as? MenuItem ?: return
        if (item.itemId != FAVORITE_FORWARD_MENU_ITEM_ID) return
        val now = SystemClock.elapsedRealtime()
        if (lastFavoriteHandledItem?.get() === item && now - lastFavoriteHandledAt < FAVORITE_CLICK_DEDUP_MS) return
        val binding = synchronized(favoriteBindingsByItem) {
            favoriteBindingsByItem.remove(item).also { favoriteBindingsByItem.clear() }
        } ?: return
        val activity = binding.activity.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        lastFavoriteHandledItem = WeakReference(item)
        lastFavoriteHandledAt = now
        main.post {
            if (favoriteForwardEnabled() && !activity.isFinishing && !activity.isDestroyed)
                showFavoriteActions(activity, binding.localId)
        }
    }

    /** Only voice rows in a recipient-bearing selector are consumed. Browsing/other types stay native. */
    private fun handleFavoriteSelectClick(param: FeatureInvocation): Boolean {
        if (!favoriteForwardEnabled()) return false
        val view = param.argument(1) as? View ?: return false
        val activity = host.favoriteResolver.activity(view.context) ?: return false
        val name = activity.javaClass.name
        if (name !in FAVORITE_SELECT_PAGES) return false
        if (name != FAVORITE_SELECT_PAGE && activity.intent?.getIntExtra("key_search_type", 0) != 1) return false
        val favorite = host.favoriteResolver.rowItem(view) ?: return false
        if (!host.favoriteResolver.isVoice(favorite)) return false
        val localId = host.favoriteResolver.localId(favorite)
        val target = activity.intent?.getStringExtra("key_to_user").orEmpty().trim()
        if (!target.matches(FAVORITE_TARGET_ID)) { toast(activity, "当前聊天不可用"); return true }
        if (activity.isFinishing || activity.isDestroyed) return true
        if (activity.intent?.getBooleanExtra("key_is_biz_chat", false) == true) {
            toast(activity, "暂不支持企业会话语音转发"); return true
        }
        host.favoriteVoiceDialog.show(activity, localId, target)
        return true
    }

    private fun sendFavorite(
        activity: Activity,
        localId: Long,
        targetIds: List<String>,
        channel: Int = host.coordinator.CHANNEL_MODULE,
        title: String = "转发收藏"
    ) {
        sendContentItems(
            activity = activity,
            items = listOf(favoriteContent(localId)),
            targetIds = targetIds,
            channel = channel,
            title = title
        )
    }

    private fun sendContentItems(
        activity: Activity, items: List<ScheduledTaskContentItem>, targetIds: List<String>, channel: Int, title: String
    ) {
        startSend(activity, targetIds, title, { host.coordinator.validationError(channel, items) }) { targets, complete ->
            host.coordinator.enqueueScheduledItems(channel, items, targets, 0, 0, complete)
        }
    }

    /** Cancellation can arrive before the worker publishes its handle. Keep that request. */
    private fun startSend(activity: Activity, targetIds: List<String>, title: String,
        validate: () -> String?,
        enqueue: (List<String>, (Int, Int, Boolean) -> Unit) -> SelectedMessageSendHandle?) {
        if (closed) return
        val targets = targetIds.map(String::trim).filter(String::isNotBlank).distinct()
        if (targets.isEmpty()) { toast(activity, "请选择转发对象"); return }
        val reference = java.util.concurrent.atomic.AtomicReference<SelectedMessageSendHandle?>()
        val canceled = AtomicBoolean(false)
        val finishing = AtomicBoolean(false)
        val progress = host.ui.showLoading(activity, {
            if (!finishing.get()) { canceled.set(true); reference.get()?.cancel() }
        }, title, "正在发送…")
        loadingDialogs.add(progress)
        fun complete(success: Int, total: Int, stopped: Boolean, error: String? = null) {
            if (!finishing.compareAndSet(false, true)) return
            reference.get()?.let(activeSends::remove)
            loadingDialogs.remove(progress)
            val message = error ?: when {
                stopped -> "$title 已取消: $success/$total"
                success == total -> "$title 完成: $success/$total"
                else -> "$title 部分失败: $success/$total"
            }
            if (!main.post { progress.close(); if (!closed) toast(activity, message) }) progress.close()
        }
        if (!submitPreparation {
            try {
                if (closed || canceled.get()) { complete(0, targets.size, true); return@submitPreparation }
                val error = validate()
                if (error != null) { complete(0, targets.size, false, error); return@submitPreparation }
                if (closed || canceled.get()) { complete(0, targets.size, true); return@submitPreparation }
                val handle = enqueue(targets) { success, total, stopped -> complete(success, total, stopped) }
                reference.set(handle)
                if (handle == null) complete(0, targets.size, false, "$title 启动失败")
                else {
                    if (!finishing.get()) activeSends.add(handle)
                    if (finishing.get()) activeSends.remove(handle)
                    if (closed || canceled.get()) handle.cancel()
                }
            } catch (failure: Throwable) {
                context.report(failure)
                complete(0, targets.size, false, "$title 启动失败")
            }
        }) complete(0, targets.size, false, "转发忙，请稍后重试")
    }

    private fun favoriteContent(localId: Long): ScheduledTaskContentItem {
        return ScheduledTaskContentItem(
            ScheduledTaskSettings.TYPE_FAVORITE,
            localId.toString()
        )
    }

    private fun showFavoriteActions(activity: Activity, localId: Long) {
        host.ui.showChoices(
            activity = activity,
            title = FAVORITE_FORWARD_MENU_TITLE,
            summary = "",
            choices = listOf(
                "转发到朋友圈" to "",
                "转发给好友" to "",
                "分享" to "",
                "群发助手" to "",
                "转发至好友标签" to ""
            ),
            onSelected = { index ->
                when (index) {
                    0 -> forwardFavoriteToMoments(activity, localId)
                    1 -> chooseFavoriteDirectTargets(activity, localId)
                    2 -> shareFavorite(activity, localId)
                    3 -> chooseFavoriteMassSendChannel(activity, localId)
                    4 -> chooseFavoriteLabels(activity, localId)
                }
            },
            onDismiss = {}
        )
    }

    private fun chooseFavoriteDirectTargets(activity: Activity, localId: Long) {
        showContacts(
            activity = activity,
            friendsOnly = false,
            title = "选择转发对象",
            confirmText = "转发"
        ) { targets ->
            sendFavorite(
                activity = activity,
                localId = localId,
                targetIds = targets.map { it.id },
                title = "转发给好友"
            )
        }
    }

    private fun chooseFavoriteMassSendChannel(activity: Activity, localId: Long) {
        host.ui.showChoices(
            activity = activity,
            title = "选择群发通道",
            summary = "",
            choices = listOf(
                "模块通道" to "支持好友、群聊、公众号和好友标签",
                "微信原生群发助手" to "仅选择好友并按原生队列发送"
            ),
            onSelected = { index ->
                val channel = if (index == 1) {
                    host.coordinator.CHANNEL_OFFICIAL
                } else {
                    host.coordinator.CHANNEL_MODULE
                }
                val official = channel == host.coordinator.CHANNEL_OFFICIAL
                showContacts(
                    activity = activity,
                    friendsOnly = official,
                    title = if (official) "选择官方群发好友" else "选择群发对象",
                    confirmText = "发送"
                ) { targets ->
                    sendFavorite(
                        activity = activity,
                        localId = localId,
                        targetIds = targets.map { it.id },
                        channel = channel,
                        title = "群发助手"
                    )
                }
            },
            onDismiss = {}
        )
    }

    private fun chooseFavoriteLabels(activity: Activity, localId: Long) {
        chooseLabelTargets(activity) { targetIds ->
            sendFavorite(
                activity = activity,
                localId = localId,
                targetIds = targetIds,
                title = "转发至好友标签"
            )
        }
    }

    private fun forwardFavoriteToMoments(activity: Activity, localId: Long) {
        loadFavoriteShareData(activity, localId, "转发到朋友圈") { data ->
            val intent = when (data.type) {
                1 -> Intent().setClassName(activity.packageName, SNS_UPLOAD_ACTIVITY).apply {
                    putExtra("Ksnsupload_type", 9)
                    putExtra("Kdescription", data.text)
                }
                2 -> data.path?.let { path ->
                    Intent().setClassName(activity.packageName, SNS_UPLOAD_ACTIVITY).apply {
                        putStringArrayListExtra("sns_kemdia_path_list", arrayListOf(path))
                    }
                }
                4 -> data.path?.let { path ->
                    Intent().setClassName(activity.packageName, SNS_UPLOAD_ACTIVITY).apply {
                        putExtra("Ksnsupload_type", 14)
                        putExtra("KSightPath", path)
                        putExtra("KSightThumbPath", path)
                    }
                }
                else -> null
            }
            if (intent == null) {
                val error = if (data.type == 2 || data.type == 4) {
                    "收藏媒体文件不存在"
                } else {
                    "该收藏类型暂不支持转发到朋友圈"
                }
                toast(activity, error)
            } else {
                startMomentsEditor(activity, intent)
            }
        }
    }

    private fun shareFavorite(activity: Activity, localId: Long) {
        loadFavoriteShareData(activity, localId, "分享收藏") { data ->
            submitPreparation {
                systemShare.shareFavorite(activity, data.type, data.text, data.path)?.let { toast(activity, it) }
            }
        }
    }

    private fun loadFavoriteShareData(
        activity: Activity,
        localId: Long,
        title: String,
        onLoaded: (FavoriteShareData) -> Unit
    ) {
        if (closed) return
        val canceled = AtomicBoolean(false)
        pendingPreparations.add(canceled)
        val closingForTransition = AtomicBoolean(false)
        val loading = host.ui.showLoading(
            activity = activity,
            onDismiss = {
                if (!closingForTransition.get()) canceled.set(true)
            },
            title = title,
            message = "正在读取收藏..."
        )
        loadingDialogs.add(loading)
        if (!submitPreparation {
            if (closed) { pendingPreparations.remove(canceled); return@submitPreparation }
            val result = runCatching {
                val favoriteApi = host.media()?.favorites()
                    ?: throw IllegalStateException("收藏接口不可用")
                val item = favoriteApi.get(localId)
                    ?: throw IllegalStateException("收藏内容不可用")
                val text = if (item.type == 1) {
                    favoriteApi.textContent(localId).orEmpty().ifBlank { item.title }
                } else {
                    item.title
                }
                val path = if (item.type == 2 || item.type == 4) {
                    favoriteApi.previewPath(localId)?.takeIf { File(it).isFile }
                } else {
                    null
                }
                FavoriteShareData(item.type, text, path)
            }
            pendingPreparations.remove(canceled)
            if (!main.post {
                if (closed) { loadingDialogs.remove(loading); loading.close(); return@post }
                if (canceled.get()) { loadingDialogs.remove(loading); loading.close(); return@post }
                closingForTransition.set(true)
                loadingDialogs.remove(loading)
                loading.close()
                val decor = activity.window?.decorView ?: return@post
                decor.postOnAnimation {
                    if (closed || canceled.get() || activity.isFinishing || activity.isDestroyed) {
                        return@postOnAnimation
                    }
                    result.onSuccess(onLoaded).onFailure {
                        logger("读取收藏转发内容失败: localId=$localId", it)
                        toast(activity, "收藏内容不可用")
                    }
                }
            }) {
                canceled.set(true)
                loadingDialogs.remove(loading)
                loading.close()
            }
        }) {
            canceled.set(true)
            pendingPreparations.remove(canceled)
            loadingDialogs.remove(loading)
            loading.close()
        }
    }

    fun showSnsActions(activity: Activity, snapshot: SnsForwardSnapshot) {
        if (closed) return
        host.ui.showChoices(
            activity = activity,
            title = SNS_FORWARD_MENU_TITLE,
            summary = "",
            choices = listOf(
                "转发到朋友圈" to "",
                "转发给好友" to "",
                "分享" to "",
                "群发助手" to "",
                "转发至好友标签" to ""
            ),
            onSelected = { index ->
                when (index) {
                    0 -> if (snapshot.isImage || snapshot.isVideo) snsEditor?.open(activity, snapshot)
                        else forwardPreparedSnsToMoments(activity, PreparedSnsForward(snapshot.text))
                    1 -> chooseSnsDirectTargets(activity, snapshot)
                    2 -> prepareSnsForward(activity, snapshot, "分享朋友圈") { prepared ->
                        submitPreparation { systemShare.shareSns(activity, prepared)?.let { toast(activity, it) } }
                    }
                    3 -> chooseSnsMassSendChannel(activity, snapshot)
                    4 -> chooseSnsLabels(activity, snapshot)
                }
            },
            onDismiss = {}
        )
    }

    private fun chooseSnsDirectTargets(activity: Activity, snapshot: SnsForwardSnapshot) {
        showContacts(
            activity = activity,
            friendsOnly = false,
            title = "选择转发对象",
            confirmText = "转发"
        ) { targets ->
            prepareSnsForward(activity, snapshot, "转发给好友") { prepared ->
                sendContentItems(
                    activity = activity,
                    items = prepared.contentItems(),
                    targetIds = targets.map { it.id },
                    channel = host.coordinator.CHANNEL_MODULE,
                    title = "转发给好友"
                )
            }
        }
    }

    private fun chooseSnsMassSendChannel(activity: Activity, snapshot: SnsForwardSnapshot) {
        host.ui.showChoices(
            activity = activity,
            title = "选择群发通道",
            summary = "",
            choices = listOf(
                "模块通道" to "支持好友、群聊、公众号和好友标签",
                "微信原生群发助手" to "仅选择好友并按原生队列发送"
            ),
            onSelected = { index ->
                val channel = if (index == 1) {
                    host.coordinator.CHANNEL_OFFICIAL
                } else {
                    host.coordinator.CHANNEL_MODULE
                }
                val official = channel == host.coordinator.CHANNEL_OFFICIAL
                showContacts(
                    activity = activity,
                    friendsOnly = official,
                    title = if (official) "选择官方群发好友" else "选择群发对象",
                    confirmText = "发送"
                ) { targets ->
                    prepareSnsForward(activity, snapshot, "群发助手") { prepared ->
                        sendContentItems(
                            activity = activity,
                            items = prepared.contentItems(),
                            targetIds = targets.map { it.id },
                            channel = channel,
                            title = "群发助手"
                        )
                    }
                }
            },
            onDismiss = {}
        )
    }

    private fun chooseSnsLabels(activity: Activity, snapshot: SnsForwardSnapshot) {
        chooseLabelTargets(activity) { targetIds ->
            prepareSnsForward(activity, snapshot, "转发至好友标签") { prepared ->
                sendContentItems(
                    activity = activity,
                    items = prepared.contentItems(),
                    targetIds = targetIds,
                    channel = host.coordinator.CHANNEL_MODULE,
                    title = "转发至好友标签"
                )
            }
        }
    }

    private fun prepareSnsForward(
        activity: Activity,
        snapshot: SnsForwardSnapshot,
        title: String,
        onPrepared: (PreparedSnsForward) -> Unit
    ) {
        if (closed) return
        val canceled = AtomicBoolean(false)
        pendingPreparations.add(canceled)
        val closingForTransition = AtomicBoolean(false)
        val loading = host.ui.showLoading(
            activity = activity,
            onDismiss = {
                if (!closingForTransition.get()) snsResolver.cancel(canceled)
            },
            title = title,
            message = if (snapshot.isImage || snapshot.isVideo) "" else "正在读取朋友圈..."
        )
        loadingDialogs.add(loading)
        if (!submitPreparation {
            if (closed) { pendingPreparations.remove(canceled); return@submitPreparation }
            val result = runCatching { snsResolver.prepare(snapshot, canceled) }
            pendingPreparations.remove(canceled)
            if (!main.post {
                if (closed) { loadingDialogs.remove(loading); loading.close(); return@post }
                if (canceled.get()) { loadingDialogs.remove(loading); loading.close(); return@post }
                closingForTransition.set(true)
                loadingDialogs.remove(loading)
                // A send-progress child keeps this window; terminal share/editor work retires it.
                // Do not schedule from the WeChat decor that the Nice window currently covers.
                loading.transition {
                    if (closed || canceled.get() || activity.isFinishing || activity.isDestroyed) {
                        return@transition
                    }
                    result.onSuccess(onPrepared).onFailure {
                        if (it !is InterruptedException) {
                            logger("准备朋友圈转发内容失败: id=${snapshot.id}", it)
                            toast(activity, it.message ?: "朋友圈内容准备失败")
                        }
                    }
                }
            }) {
                canceled.set(true)
                loadingDialogs.remove(loading)
                loading.close()
            }
        }) {
            canceled.set(true)
            pendingPreparations.remove(canceled)
            loadingDialogs.remove(loading)
            loading.close()
        }
    }

    private fun forwardPreparedSnsToMoments(
        activity: Activity,
        prepared: PreparedSnsForward
    ) {
        val intent = Intent().setClassName(activity.packageName, SNS_UPLOAD_ACTIVITY)
        when {
            prepared.video.isNotBlank() -> {
                intent.putExtra("Ksnsupload_type", 14)
                intent.putExtra("KSightPath", prepared.video)
                intent.putExtra("KSightThumbPath", prepared.videoThumb)
                intent.putExtra("Kdescription", prepared.text)
            }
            prepared.images.isNotEmpty() -> {
                if (!putPreparedImageItems(intent, prepared.imageItems)) {
                    intent.putStringArrayListExtra(
                        "sns_kemdia_path_list",
                        prepared.images.toCollection(ArrayList())
                    )
                }
                intent.putExtra("Kdescription", prepared.text)
            }
            prepared.text.isNotBlank() -> {
                intent.putExtra("Ksnsupload_type", 9)
                intent.putExtra("Kdescription", prepared.text)
            }
            else -> {
                toast(activity, "朋友圈内容为空")
                return
            }
        }
        intent.putStringArrayListExtra(MOMENTS_LEASE_PATHS,
            prepared.imageItems.flatMapTo(ArrayList()) { listOf(it.imagePath, it.liveVideoPath) }.apply { add(prepared.video); add(prepared.videoThumb) })
        startMomentsEditor(activity, intent)
    }

    private fun showActions(activity: Activity, snapshot: SelectedMessageSnapshot) {
        val supportsForwarding = snapshot.retransmit != null || snapshot.voicePath.isNotBlank()
        val send: ForwardSelectionSend? = if (supportsForwarding) { targets, channel, title ->
            sendSnapshot(activity, snapshot, targets, channel, title)
        } else null
        val share: (() -> Unit)? = if (supportsForwarding) ({ shareMessage(activity) { snapshot } }) else null
        showActions(activity, { prepareChatMoments(activity) { prepareMomentsIntent(activity, 1) { snapshot } } }, send, share)
    }

    private fun showActions(
        activity: Activity, moments: () -> Unit, send: ForwardSelectionSend?, share: (() -> Unit)?
    ) {
        val actions = buildList<Pair<String, () -> Unit>> {
            add("转发到朋友圈" to moments)
            if (send != null) add("转发给好友" to { chooseDirectTargets(activity, send) })
            if (share != null) add("分享" to share)
            if (send != null) {
                add("群发助手" to { chooseMassSendChannel(activity, send) })
                add("转发至好友标签" to { chooseLabels(activity, send) })
            }
        }
        host.ui.showChoices(activity, MENU_TITLE, "", actions.map { it.first to "" },
            onSelected = { actions[it].second() }, onDismiss = {})
    }

    private fun shareMessage(activity: Activity, source: () -> SelectedMessageSnapshot?) {
        submitPreparation {
            val snapshot = source()
            if (snapshot == null) toast(activity, "选中消息无法分享")
            else systemShare.share(activity, snapshot)?.let { toast(activity, it) }
        }
    }

    private fun prepareChatMoments(activity: Activity, prepare: () -> MomentsPreparation) {
        if (closed) return
        val canceled = AtomicBoolean(false)
        pendingPreparations.add(canceled)
        if (!submitPreparation {
            val result = runCatching {
                if (closed || canceled.get()) throw InterruptedException()
                prepare()
            }
            pendingPreparations.remove(canceled)
            main.post {
                if (closed || canceled.get() || activity.isFinishing || activity.isDestroyed) return@post
                result.onSuccess { prepared ->
                    if (host.sameAccount()) prepared.intent?.let { startMomentsEditor(activity, it) }
                        ?: toast(activity, prepared.error)
                }.onFailure {
                    logger("准备聊天媒体转朋友圈失败", it)
                    toast(activity, "朋友圈媒体准备失败")
                }
            }
        }) pendingPreparations.remove(canceled)
    }

    private fun prepareMomentsIntent(
        activity: Activity, count: Int, snapshotAt: (Int) -> SelectedMessageSnapshot?
    ): MomentsPreparation {
        val description = StringBuilder()
        val photos = ArrayList<SelectedMessageSnapshot>()
        var videoSnapshot: SelectedMessageSnapshot? = null
        for (index in 0 until count) {
            if (closed || Thread.currentThread().isInterrupted) throw InterruptedException()
            val snapshot = snapshotAt(index) ?: return MomentsPreparation(error = "第 ${index + 1} 条消息无法读取")
            val type = WeChatMessageTypes.normalize(snapshot.type)
            if (type == WeChatMessageTypes.IMAGE) {
                if (photos.size == MAX_MOMENTS_IMAGES) return MomentsPreparation(error = "朋友圈最多选择 $MAX_MOMENTS_IMAGES 张图片")
                photos.add(snapshot)
            }
            if (type in MOMENTS_VIDEO_TYPES) {
                if (videoSnapshot != null) return MomentsPreparation(error = "朋友圈一次只能选择一个视频")
                videoSnapshot = snapshot
            }
            if (videoSnapshot != null && photos.isNotEmpty()) return MomentsPreparation(error = "图片和视频不能同时转发到朋友圈")
            val line = momentsDescription(snapshot)
            if (line.isNotBlank()) {
                // The native editor takes one Intent, not a stream; bound the caption, not the selection.
                if (description.length + line.length + 2 > 128 * 1024) {
                    return MomentsPreparation(error = "朋友圈配文太长，无法交给微信编辑器")
                }
                if (description.isNotEmpty()) description.append("\n\n")
                description.append(line)
            }
        }
        val text = description.toString()
        val imageItems = photos
            .map { snapshot ->
                val imagePath = host.mediaFiles.image(snapshot)
                val livePhoto = chatLivePhotoResolver.resolve(snapshot)
                PreparedSnsImage(
                    imagePath = imagePath,
                    liveVideoPath = livePhoto?.videoPath.orEmpty(),
                    liveVideoDurationMillis = livePhoto?.durationMillis ?: 0,
                    liveVideoWidth = livePhoto?.width ?: 0,
                    liveVideoHeight = livePhoto?.height ?: 0,
                    liveVideoSizeBytes = livePhoto?.sizeBytes ?: 0L
                )
            }
        val images = imageItems.map { it.imagePath }
        val video = videoSnapshot?.let(::resolveSelectedVideoPath).orEmpty()
        if (images.any { !File(it).isFile }) {
            return MomentsPreparation(error = "部分选中图片文件不存在")
        }
        if (videoSnapshot != null && video.isBlank()) {
            return MomentsPreparation(error = "选中视频文件不存在")
        }
        if (video.isNotBlank() && !File(video).isFile) {
            return MomentsPreparation(error = "选中视频文件不存在")
        }

        val intent = Intent().setClassName(activity.packageName, SNS_UPLOAD_ACTIVITY)
        when {
            video.isNotBlank() -> {
                intent.putExtra("Ksnsupload_type", 14)
                intent.putExtra("KSightPath", video)
                val thumb = host.media()?.videos()?.ensureThumbPath(video, "").orEmpty()
                if (thumb.isBlank()) return MomentsPreparation(error = "无法生成视频缩略图")
                intent.putExtra("KSightThumbPath", thumb)
                intent.putExtra("Kdescription", text)
            }
            images.isNotEmpty() -> {
                if (!putPreparedImageItems(intent, imageItems)) {
                    if (imageItems.any { it.isLivePhoto }) {
                        return MomentsPreparation(error = "实况图片视频未能交给微信朋友圈编辑器")
                    }
                    intent.putStringArrayListExtra(
                        "sns_kemdia_path_list",
                        images.toCollection(ArrayList())
                    )
                }
                intent.putExtra("Kdescription", text)
            }
            else -> {
                intent.putExtra("Ksnsupload_type", 9)
                intent.putExtra("Kdescription", text)
            }
        }
        intent.putStringArrayListExtra(MOMENTS_LEASE_PATHS, imageItems.flatMapTo(ArrayList()) { listOf(it.imagePath, it.liveVideoPath) })
        return MomentsPreparation(intent = intent)
    }

    private fun putPreparedImageItems(
        intent: Intent,
        items: List<PreparedSnsImage>
    ): Boolean {
        return SnsLivePhotoIntentBuilder.putImageItems(
            intent = intent,
            items = items,
            classLoader = host.loader,
            logger = logger
        )
    }

    private fun resolveSelectedVideoPath(snapshot: SelectedMessageSnapshot): String =
        host.mediaFiles.video(snapshot)
    private fun momentsCombinationError(types: List<Int>): String? {
        if (types.isEmpty()) return "未找到选中的消息"
        val imageCount = types.count { it == WeChatMessageTypes.IMAGE }
        val videoCount = types.count { it in MOMENTS_VIDEO_TYPES }
        if (imageCount > MAX_MOMENTS_IMAGES) return "朋友圈最多选择 $MAX_MOMENTS_IMAGES 张图片"
        if (videoCount > 1) return "朋友圈一次只能选择一个视频"
        if (imageCount > 0 && videoCount > 0) return "图片和视频不能同时转发到朋友圈"
        return null
    }

    private fun momentsDescription(snapshot: SelectedMessageSnapshot): String {
        val raw = snapshot.retransmit?.content.orEmpty().ifBlank { snapshot.content }
        val message = WeChatMessage(
            snapshot.msgId,
            0L,
            snapshot.type,
            0,
            0,
            snapshot.createTime,
            snapshot.sourceTalker,
            raw,
            snapshot.imagePath,
            "",
            "",
            0
        )
        val body = message.bodyContent().trim()
        return when {
            message.isText() -> readablePlainText(body)
            message.isImage() || message.isVideo() ||
                WeChatMessageTypes.normalize(message.type) == 62 -> ""
            message.isVoice() -> {
                val seconds = (snapshot.voiceDurationMillis / 1000f)
                    .takeIf { it > 0f }
                    ?.let { value -> if (value % 1f == 0f) value.toInt().toString() else "%.1f".format(value) }
                labeledMomentsText("语音", seconds?.let { "${it}秒" }.orEmpty())
            }
            message.isEmoji() -> "[表情]"
            message.isShareCard() -> labeledMomentsText(
                "名片",
                firstReadableValue(
                    WeChatMessage.xmlAttr(body, "nickname"),
                    WeChatMessage.xmlTag(body, "nickname"),
                    WeChatMessage.xmlAttr(body, "alias"),
                    WeChatMessage.xmlTag(body, "username")
                )
            )
            message.isLocation() -> labeledMomentsText(
                "位置",
                firstReadableValue(
                    WeChatMessage.xmlAttr(body, "label"),
                    WeChatMessage.xmlAttr(body, "poiname"),
                    WeChatMessage.xmlTag(body, "label"),
                    WeChatMessage.xmlTag(body, "poiname")
                )
            )
            message.isRedPacket() -> "[红包]"
            message.isTransfer() -> labeledMomentsText(
                "转账",
                message.getTransferMsg()?.description.orEmpty()
            )
            message.isQuote() -> {
                val quote = message.getQuoteMsg()
                labeledMomentsText(
                    "引用",
                    listOf(quote?.title.orEmpty(), quote?.content.orEmpty())
                        .map(::readableMessageDetail)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" | ")
                )
            }
            message.isFile() -> labeledMomentsText(
                "文件",
                message.getFileMsg()?.let { it.title.ifBlank { it.fileName } }.orEmpty()
            )
            message.isVideoNumberVideo() -> appMomentsText("视频号", body)
            message.isMiniProgram() -> appMomentsText("小程序", body)
            message.isLink() -> appMomentsText("链接", body)
            message.isMusic() -> appMomentsText("音乐", body)
            message.isNote() -> appMomentsText("接龙", body)
            message.isVoipVideo() -> "[视频通话]"
            message.isVoipVoice() -> "[语音通话]"
            message.isVoip() -> "[通话记录]"
            message.isRecalled() -> "[撤回消息]"
            message.isPat() -> labeledMomentsText("拍一拍", readablePlainText(body))
            message.isSystem() -> labeledMomentsText("系统消息", readableMessageDetail(body))
            message.isApp() -> appMomentsText("卡片", body)
            else -> labeledMomentsText(snapshot.label(), readableMessageDetail(body))
        }
    }

    private fun appMomentsText(label: String, raw: String): String {
        val detail = firstReadableValue(
            WeChatMessage.xmlTag(raw, "title"),
            WeChatMessage.xmlTag(raw, "des"),
            WeChatMessage.xmlTag(raw, "description"),
            WeChatMessage.xmlTag(raw, "content")
        )
        val url = firstReadableValue(
            WeChatMessage.xmlTag(raw, "url"),
            WeChatMessage.xmlTag(raw, "weburl")
        ).takeIf { it.startsWith("http://") || it.startsWith("https://") }.orEmpty()
        return labeledMomentsText(
            label,
            listOf(detail, url).filter { it.isNotBlank() }.distinct().joinToString("\n")
        )
    }

    private fun readableMessageDetail(raw: String): String {
        val detail = firstReadableValue(
            WeChatMessage.xmlTag(raw, "title"),
            WeChatMessage.xmlTag(raw, "des"),
            WeChatMessage.xmlTag(raw, "description"),
            WeChatMessage.xmlTag(raw, "content")
        )
        if (detail.isNotBlank()) return detail
        return readablePlainText(raw).takeUnless { raw.trimStart().startsWith("<") }.orEmpty()
    }

    private fun firstReadableValue(vararg values: String): String {
        return values.asSequence()
            .map(::readablePlainText)
            .firstOrNull { it.isNotBlank() && !it.trimStart().startsWith("<") }
            .orEmpty()
    }

    private fun labeledMomentsText(label: String, detail: String): String {
        val readable = readablePlainText(detail)
        return if (readable.isBlank()) "[$label]" else "[$label] $readable"
    }

    private fun readablePlainText(value: String): String {
        return value.trim()
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }

    /** Transfer managed files before launching; UI close must not delete media the native editor still reads. */
    private fun startMomentsEditor(activity: Activity, intent: Intent) {
        val paths = buildList {
            addAll(intent.getStringArrayListExtra("sns_kemdia_path_list").orEmpty())
            addAll(intent.getStringArrayListExtra(MOMENTS_LEASE_PATHS).orEmpty())
            intent.getStringExtra("KSightPath")?.let(::add)
            intent.getStringExtra("KSightThumbPath")?.let(::add)
        }.filter { it.isNotBlank() }.distinct()
        var tokens = emptyList<String>()
        runCatching {
            check(!closed && context.isActive() && !activity.isFinishing && !activity.isDestroyed)
            tokens = host.disk.handoff(paths, intent)
            check(!closed && context.isActive())
            activity.startActivity(intent)
        }.onFailure {
            tokens.forEach(host.disk::cancel)
            logger("打开朋友圈编辑界面失败", it)
            toast(activity, "朋友圈编辑界面不可用")
        }
    }

    private fun chooseDirectTargets(activity: Activity, send: ForwardSelectionSend) {
        showContacts(
            activity = activity,
            friendsOnly = false,
            title = "选择转发对象",
            confirmText = "转发"
        ) { targets ->
            send(targets.map { it.id }, host.coordinator.CHANNEL_MODULE, "转发给好友")
        }
    }

    private fun chooseMassSendChannel(activity: Activity, send: ForwardSelectionSend) {
        host.ui.showChoices(
            activity = activity,
            title = "选择群发通道",
            summary = "",
            choices = listOf(
                "模块通道" to "支持好友、群聊、公众号和好友标签",
                "微信原生群发助手" to "仅选择好友并按原生队列发送"
            ),
            onSelected = { index ->
                val channel = if (index == 1) {
                    host.coordinator.CHANNEL_OFFICIAL
                } else {
                    host.coordinator.CHANNEL_MODULE
                }
                if (closed) return@showChoices
                val official = channel == host.coordinator.CHANNEL_OFFICIAL
                showContacts(
                    activity = activity,
                    friendsOnly = official,
                    title = if (official) "选择官方群发好友" else "选择群发对象",
                    confirmText = "发送"
                ) { targets ->
                    send(targets.map { it.id }, channel, "群发助手")
                }
            },
            onDismiss = {}
        )
    }

    private fun chooseLabels(activity: Activity, send: ForwardSelectionSend) {
        chooseLabelTargets(activity) { targetIds ->
            send(targetIds, host.coordinator.CHANNEL_MODULE, "转发至好友标签")
        }
    }

    private fun chooseLabelTargets(activity: Activity, onSelected: (List<String>) -> Unit) {
        loadContacts(activity, friendsOnly = false, title = "转发至好友标签", withLabels = true) { contacts ->
            val friends = contacts.filter { !it.group && !it.official && it.labels.isNotEmpty() }
            val byLabel = sortedMapOf<String, MutableList<String>>()
            friends.forEach { friend -> friend.labels.forEach { label ->
                byLabel.getOrPut(label) { ArrayList() }.add(friend.id)
            } }
            val options = byLabel.map { (label, targets) ->
                LabelTargets("好友标签 · $label", "${targets.size} 人", targets)
            }
            if (options.isEmpty()) {
                toast(activity, "没有可用的好友标签")
                return@loadContacts
            }
            host.ui.showMultiChoices(
                activity = activity,
                title = "选择好友标签",
                summary = "",
                choices = options.map { it.title to it.summary },
                onConfirm = { selected ->
                    val targetIds = selected.asSequence()
                        .mapNotNull(options::getOrNull)
                        .flatMap { it.targetIds.asSequence() }
                        .distinct()
                        .toList()
                    onSelected(targetIds)
                },
                onDismiss = {}
            )
        }
    }

    private fun sendSnapshot(
        activity: Activity, snapshot: SelectedMessageSnapshot, targetIds: List<String>, channel: Int, title: String
    ) {
        val prepared = listOf(snapshot)
        startSend(activity, targetIds, title, { host.coordinator.snapshotValidationError(channel, prepared) }) { targets, complete ->
            host.coordinator.enqueueScheduledSnapshots(channel, prepared, targets, onComplete = complete)
        }
    }

    private fun showContacts(
        activity: Activity,
        friendsOnly: Boolean,
        title: String,
        confirmText: String,
        onSelected: (List<ForwardContact>) -> Unit
    ) {
        loadContacts(activity, friendsOnly, title) { contacts ->
            host.ui.showContacts(
                activity = activity,
                contacts = contacts,
                onConfirm = onSelected,
                onDismiss = {},
                title = title,
                confirmText = confirmText,
                showGroupFilter = !friendsOnly
            )
        }
    }

    private fun loadContacts(
        activity: Activity,
        friendsOnly: Boolean,
        title: String,
        withLabels: Boolean = false,
        onLoaded: (List<ForwardContact>) -> Unit
    ) {
        if (closed || !host.sameAccount()) return
        val deliver: (List<ForwardContact>) -> Unit = deliver@ { contacts ->
            if (closed || !host.sameAccount() || activity.isFinishing || activity.isDestroyed) return@deliver
            if (contacts.isEmpty()) {
                toast(activity, "没有可用联系人")
            } else {
                onLoaded(contacts)
            }
        }
        contactSession.cached(friendsOnly, withLabels)?.let {
            deliver(it)
            return
        }
        if (closed) return
        val canceled = AtomicBoolean(false)
        pendingPreparations.add(canceled)
        val closingForTransition = AtomicBoolean(false)
        val loading = host.ui.showLoading(
            activity = activity,
            onDismiss = {
                if (!closingForTransition.get()) canceled.set(true)
            },
            title = title,
            message = "正在载入联系人..."
        )
        loadingDialogs.add(loading)
        if (!submitPreparation {
            if (closed) { pendingPreparations.remove(canceled); return@submitPreparation }
            val result = runCatching { contactSession.load(friendsOnly, withLabels) }
            pendingPreparations.remove(canceled)
            if (!main.post {
                if (closed) { loadingDialogs.remove(loading); loading.close(); return@post }
                if (canceled.get()) { loadingDialogs.remove(loading); loading.close(); return@post }
                closingForTransition.set(true)
                loadingDialogs.remove(loading)
                // Deliver while the loading window is connected. The picker replaces its content
                // without waiting for a frame from the now-covered host Activity.
                loading.transition {
                    result.onSuccess(deliver).onFailure {
                        logger("转发读取联系人失败", it)
                        toast(activity, "联系人列表不可用")
                    }
                }
            }) {
                canceled.set(true)
                loadingDialogs.remove(loading)
                loading.close()
            }
        }) {
            canceled.set(true)
            pendingPreparations.remove(canceled)
            loadingDialogs.remove(loading)
            loading.close()
        }
    }

    private fun addMenuItem(menu: Any, view: View, groupId: Int): MenuItem? {
        return addIconMenuItem(
            menu = menu,
            view = view,
            groupId = groupId,
            itemId = host.single.HCHAT_FORWARD_MENU_ITEM_ID,
            title = MENU_TITLE
        )
    }

    internal fun addIconMenuItem(
        menu: Any,
        view: View?,
        groupId: Int,
        itemId: Int,
        title: String
    ): MenuItem? {
        findMenuItem(menu, itemId)?.let { return it }
        val iconRes = menuIconResId(view, "icons_filled_share")
        if (iconRes != 0) {
            val iconMethod = KavaReflector.declaredMethods(menu.javaClass).firstOrNull { method ->
                val types = method.parameterTypes
                method.name == "c" &&
                    types.size == 5 &&
                    types[0] == Integer.TYPE &&
                    types[1] == Integer.TYPE &&
                    types[2] == Integer.TYPE &&
                    types[3].isAssignableFrom(String::class.java) &&
                    types[4] == Integer.TYPE
            }
            if (KavaReflector.invokeSuccessfully(iconMethod, menu, groupId, itemId, 0, title, iconRes)) {
                return findMenuItem(menu, itemId)
            }
        }
        val added = KavaReflector.invokeMethod(menu, "add", groupId, itemId, 0, title)
            ?: KavaReflector.invokeMethod(menu, "add", groupId, itemId, 0, title as CharSequence)
        if (added is MenuItem) {
            if (iconRes != 0) runCatching { added.setIcon(iconRes) }
            return added
        }
        if (added != null) return findMenuItem(menu, itemId)
        val fallback = KavaReflector.invokeMethod(menu, "f", itemId, title)
            ?: KavaReflector.invokeMethod(menu, "f", itemId, title as CharSequence)
        return (fallback as? MenuItem) ?: findMenuItem(menu, itemId)
    }

    private fun addPlainMenuItem(menu: Any, itemId: Int, title: String) {
        if (KavaReflector.invokeMethod(menu, "findItem", itemId) != null) return
        val added = KavaReflector.invokeMethod(
            menu,
            "add",
            0,
            itemId,
            0,
            title
        ) ?: KavaReflector.invokeMethod(
            menu,
            "add",
            0,
            itemId,
            0,
            title as CharSequence
        )
        if (added != null) return
        KavaReflector.invokeMethod(menu, "f", itemId, title)
            ?: KavaReflector.invokeMethod(
                menu,
                "f",
                itemId,
                title as CharSequence
            )
    }

    private fun moveAfterRepeat(menu: Any, item: MenuItem) {
        var current: Class<*>? = menu.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                if (!java.util.List::class.java.isAssignableFrom(field.type)) continue
                @Suppress("UNCHECKED_CAST")
                val items = KavaReflector.readField(field, menu) as? MutableList<Any?> ?: continue
                val itemIndex = items.indexOfFirst { candidate ->
                    candidate === item ||
                        (candidate as? MenuItem)?.itemId == host.single.HCHAT_FORWARD_MENU_ITEM_ID
                }
                if (itemIndex < 0) continue
                val moved = items.removeAt(itemIndex)
                val repeatIndex = items.indexOfFirst { candidate ->
                    (candidate as? MenuItem)?.itemId == host.single.HCHAT_REPEAT_MENU_ITEM_ID
                }
                val targetIndex = if (repeatIndex >= 0) repeatIndex + 1 else 0
                items.add(targetIndex.coerceAtMost(items.size), moved)
                return
            }
            current = current.superclass
        }
    }

    private fun findMenuItem(
        menu: Any,
        itemId: Int = host.single.HCHAT_FORWARD_MENU_ITEM_ID
    ): MenuItem? {
        return KavaReflector.invokeMethod(
            menu,
            "findItem",
            itemId
        ) as? MenuItem
    }

    private fun menuIconResId(view: View?, iconName: String): Int {
        val iconContext = view?.context ?: host.activity() ?: return 0
        val resources = iconContext.resources
        val packageName = iconContext.packageName
        for (type in arrayOf("raw", "drawable")) {
            val id = resources.getIdentifier(iconName, type, packageName)
            if (id != 0) return id
        }
        return 0
    }

    private fun readMenuGroupId(menu: Any): Int {
        val size = (KavaReflector.invokeMethod(menu, "size") as? Number)?.toInt() ?: 0
        for (index in 0 until size) {
            val item = KavaReflector.invokeMethod(menu, "getItem", index) as? MenuItem ?: continue
            return item.groupId
        }
        return 0
    }

    private fun resolveNativeMessage(source: Any?): Any? {
        val tag = if (source is View) source.tag else source
        if (tag == null) return null
        if (isNativeMessageClass(tag.javaClass) && messageId(tag) > 0L) return tag
        var current: Class<*>? = tag.javaClass
        while (current != null && current != Any::class.java) {
            for (field in KavaReflector.declaredFields(current)) {
                if (KavaReflector.isStatic(field) || !isNativeMessageClass(field.type)) continue
                val value = KavaReflector.readField(field, tag) ?: continue
                if (messageId(value) > 0L) return value
            }
            current = current.superclass
        }
        current = tag.javaClass
        while (current != null && current != Any::class.java) {
            for (method in KavaReflector.declaredMethods(current)) {
                if (KavaReflector.isStatic(method) || method.parameterTypes.isNotEmpty()) continue
                if (!isNativeMessageClass(method.returnType)) continue
                val value = KavaReflector.invoke(method, tag) ?: continue
                if (messageId(value) > 0L) return value
            }
            current = current.superclass
        }
        return null
    }

    private fun isNativeMessageClass(clazz: Class<*>): Boolean {
        return clazz.name.startsWith("com.tencent.mm.storage.")
    }

    private fun nativeMessageType(message: Any): Int? {
        val type = (KavaReflector.invokeMethod(message, "getType") as? Number)?.toInt()
            ?: (KavaReflector.readField(message, "field_type") as? Number)?.toInt()
            ?: (KavaReflector.readField(message, "type") as? Number)?.toInt()
            ?: return null
        return WeChatMessageTypes.normalize(type)
    }

    private fun messageId(message: Any): Long {
        messageIdMethods[message.javaClass]?.let { method ->
            (KavaReflector.invoke(method, message) as? Number)?.toLong()?.let { return it }
        }
        val method = KavaReflector.declaredMethods(message.javaClass).firstOrNull { candidate ->
            candidate.parameterTypes.isEmpty() &&
                candidate.name in setOf("getMsgId", "getMsgID", "getId") &&
                (candidate.returnType == java.lang.Long.TYPE || candidate.returnType == java.lang.Long::class.java)
        }
        if (method != null) {
            messageIdMethods.putIfAbsent(message.javaClass, method)
            (KavaReflector.invoke(method, message) as? Number)?.toLong()?.let { return it }
        }
        for (name in arrayOf("field_msgId", "msgId", "msgID")) {
            (KavaReflector.readField(message, name) as? Number)?.toLong()?.let { return it }
        }
        return 0L
    }

    private fun consumeBinding(item: MenuItem): MessageBinding? {
        val binding = bindingsByItem.remove(item) ?: bindingsByGroup.remove(item.groupId)
        clearBindings()
        return binding
    }

    private fun clearBindings() {
        bindingsByItem.clear()
        bindingsByGroup.clear()
    }

    private fun currentActivity(): Activity? {
        return (host.activity() as? Activity)
            ?.takeUnless { it.isFinishing || it.isDestroyed }
    }

    private fun toast(activity: Activity?, message: String) {
        val target = activity?.takeUnless { it.isFinishing } ?: currentActivity() ?: return
        main.post { if (!closed) Toast.makeText(target, message, Toast.LENGTH_SHORT).show() }
    }

    private fun singleForwardEnabled(): Boolean {
        if (closed) return false
        return context.isActive() && context.setting(S.CHAT_ENABLED)
    }

    private fun multiForwardEnabled(): Boolean {
        if (closed) return false
        return context.isActive() && context.setting(S.MULTI_ENABLED)
    }

    private fun favoriteForwardEnabled(): Boolean {
        if (closed) return false
        return context.isActive() && context.setting(S.FAVORITE_ENABLED)
    }

    private data class FavoriteBinding(val localId: Long, val activity: WeakReference<Activity>)

    private data class MessageBinding(val nativeMessage: Any)

    private data class MomentsPreparation(
        val intent: Intent? = null,
        val error: String = ""
    )

    private data class FavoriteShareData(
        val type: Int,
        val text: String,
        val path: String?
    )

    private data class LabelTargets(
        val title: String,
        val summary: String,
        val targetIds: List<String>
    )

    companion object {
        private const val FAVORITE_SELECT_PAGE = "com.tencent.mm.plugin.fav.ui.FavSelectUI"
        private val FAVORITE_SELECT_PAGES = setOf(FAVORITE_SELECT_PAGE,
            "com.tencent.mm.plugin.fav.ui.FavSearchUI", "com.tencent.mm.plugin.fav.ui.FavFilterUI")
        private val FAVORITE_TARGET_ID = Regex("[A-Za-z0-9_@.\\-]{1,128}")
        private const val MENU_TITLE = "N转发"
        private const val MULTI_FORWARD_MENU_ITEM_ID = 0x48434d50
        private const val FAVORITE_FORWARD_MENU_ITEM_ID = 0x48434641
        private const val FAVORITE_FORWARD_MENU_TITLE = "N转发"
        private const val FAVORITE_CLICK_DEDUP_MS = 1_500L
        private const val SNS_FORWARD_MENU_TITLE = "N转发"
        private const val SNS_UPLOAD_ACTIVITY = "com.tencent.mm.plugin.sns.ui.SnsUploadUI"
        private const val MOMENTS_LEASE_PATHS = "com.nice.mm.forward.moments_files"
        private const val MAX_MOMENTS_IMAGES = 9
        private val MOMENTS_VIDEO_TYPES = setOf(WeChatMessageTypes.VIDEO, 62)
    }
}
