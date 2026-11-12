package com.nice.mm.runtime.features.profile

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.profile.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

internal class ProfileGroupInfo(
    private val resources: ProfileResources,
    private val config: ProfileConfiguration,
    private val header: ProfileHeader,
    private val api: ProfileChatrooms,
    private val recovery: JoinTimeRecovery,
    private val context: com.nice.mm.core.feature.FeatureContext,
) {
    private val joinTimeProvider = JoinTimeProvider()
    private val inviterProvider = InviterProvider()
    @Volatile private var bindingStore: JoinTimeBindingStore? = null
    private val creationObserver =
        InitialGroupJoinObserver(resources).also {
            it.context = context
            it.recovery = recovery
        }
    private val membershipVersions =
        ProfileCache<String, Int>(context, 64) { key, _ -> profileTextBytes(key) + 64 }

    fun startBindings(context: Context) {
        bindingStore = JoinTimeBindingStore(context, this.context)
        creationObserver.start(hostClassLoader) { account, group, selected ->
            val store = bindingStore ?: return@start
            val run = generation.get()
            try {
                resources.execute(
                    {
                        if (
                            !active ||
                                generation.get() != run ||
                                bindingStore !== store ||
                                account != recovery.accountKey(hostClassLoader)
                        )
                            return@execute
                        try {
                            // Existing persisted groups are never retrospectively treated as new
                            // groups.
                            if (store.contains(account, group)) return@execute
                            val state = JoinTimeBindingStore.Group()
                            state.recordCreation(account, selected)
                            val current =
                                runCatching { api.getChatroom(group)?.memberIds?.toSet().orEmpty() }
                                    .getOrDefault(emptySet())
                            state.reconcile(current, System.currentTimeMillis())
                            val native =
                                runCatching { api.getNativeMemberJoinTimes(group).orEmpty() }
                                    .getOrDefault(emptyMap())
                            state.merge(native) { "native" }
                            state.bindInitialMembers(native[account] ?: 0L)
                            if (
                                generation.get() != run ||
                                    bindingStore !== store ||
                                    account != recovery.accountKey(hostClassLoader)
                            )
                                return@execute
                            store.write(account, group, state)
                            synchronized(cache) { cache.remove(group) }
                            header.refreshCurrentGroupProfile(group)
                        } catch (error: Throwable) {
                            resources.report(error)
                        }
                    },
                    256L + selected.sumOf { profileTextBytes(it) + 64 },
                )
            } catch (error: java.util.concurrent.RejectedExecutionException) {
                resources.report(error)
            }
        }
    }

    fun membershipChanged(group: String, members: Set<String>) {
        if (!active || group.isBlank() || members.isEmpty()) return
        val store = bindingStore ?: return
        val run = generation.get()
        val observedAt = System.currentTimeMillis()
        synchronized(cache) {
            membershipVersions[group] = (membershipVersions[group] ?: 0) + 1
            cache.remove(group)
        }
        try {
            resources.execute(
                {
                    if (!active || generation.get() != run || bindingStore !== store) return@execute
                    val account = recovery.accountKey(hostClassLoader)
                    if (account.isBlank() || !store.contains(account, group)) return@execute
                    val state = store.read(account, group)
                    state.reconcile(members, observedAt)
                    if (
                        !active ||
                            generation.get() != run ||
                            bindingStore !== store ||
                            account != recovery.accountKey(hostClassLoader)
                    )
                        return@execute
                    store.write(account, group, state)
                    synchronized(cache) { cache.remove(group) }
                    header.refreshCurrentGroupProfile(group)
                },
                256L + members.sumOf { profileTextBytes(it) + 64 },
            )
        } catch (error: Throwable) {
            resources.report(error)
        }
    }

    private fun closeBindings() {
        creationObserver.close()
        bindingStore = null
        membershipVersions.clear()
    }

    @Volatile private var active = false
    @Volatile private var hostClassLoader: ClassLoader? = null
    private val generation = AtomicInteger(0)
    private var cacheAccount = ""

    private data class Inviter(val text: String, val at: Long)

    private val inviters =
        ProfileCache<String, Inviter>(context, 64) { key, value ->
            profileTextBytes(key) + profileTextBytes(value.text) + 64
        }
    private val loadingInviters = mutableSetOf<String>()

    private data class Snapshot(
        val times: Map<String, Long>,
        val loadedAt: Long,
        val complete: Boolean,
    )

    private val cache =
        ProfileCache<String, Snapshot>(context, 32) { key, value ->
            profileTextBytes(key) + profileTimesBytes(value.times)
        }
    private val loadingGroups =
        ProfileCache<String, Int>(context, 32) { key, _ -> profileTextBytes(key) + 64 }
    private val REFRESH_MS = 15_000L

    fun installProvider(loader: ClassLoader? = null) {
        if (active) return
        active = true
        hostClassLoader = loader
        cacheAccount = recovery.accountKey(loader)
        generation.incrementAndGet()
        header.addProvider(joinTimeProvider)
        header.addProvider(inviterProvider)
    }

    fun removeProvider() {
        active = false
        closeBindings()
        hostClassLoader = null
        generation.incrementAndGet()
        header.removeProvider(joinTimeProvider)
        header.removeProvider(inviterProvider)
        synchronized(cache) {
            cache.clear()
            inviters.clear()
            loadingInviters.clear()
        }
        loadingGroups.clear()
    }

    // 仅在资料页请求进群时间时加载当前群，注册 Provider 不触发全群消息扫描。
    private fun scheduleGroup(
        groupId: String,
        requestedMember: String,
        run: Int = generation.get(),
    ) {
        if (!active || groupId.isBlank() || generation.get() != run) return
        if (loadingGroups.size >= 32) return
        synchronized(loadingGroups) {
            if (loadingGroups.containsKey(groupId)) return
            loadingGroups[groupId] = run
        }
        val membershipVersion = membershipVersions[groupId] ?: 0
        val work = Runnable {
            try {
                if (generation.get() != run || !active) return@Runnable
                val accountAtStart = recovery.accountKey(hostClassLoader)
                val store = bindingStore
                val state = store?.read(accountAtStart, groupId)
                val currentMembers =
                    runCatching {
                            api.getChatroom(groupId)
                                ?.memberIds
                                ?.filter { it.isNotBlank() }
                                ?.toSet()
                                .orEmpty()
                        }
                        .getOrDefault(emptySet())
                if (state != null && currentMembers.isNotEmpty()) {
                    state.reconcile(currentMembers, System.currentTimeMillis())
                }
                // Database/history failure must not prevent the independent native request.
                val times = mutableMapOf<String, Long>()
                var complete = false
                if (state != null) times.putAll(state.bindings.mapValues { it.value.time })
                // An already-bound profile needs only membership reconciliation, never history.
                val boundRequestedMember =
                    state?.bindings?.containsKey(requestedMember) == true &&
                        !(requestedMember in state.initialMembers &&
                            state.bindings[requestedMember]?.source == "history")
                try {
                    val result =
                        if (boundRequestedMember) api.getNativeMemberJoinTimes(groupId)
                        else if (state == null) api.getMemberJoinTimes(groupId)
                        else
                            api.getMemberJoinTimes(
                                groupId,
                                state.bindings.mapValues { it.value.time },
                                state.floors,
                            )
                    complete = boundRequestedMember || api.isJoinTimeResultComplete(result)
                    if (state == null) times.putAll(result)
                    else {
                        val eligible =
                            result.filter { (id, _) ->
                                id !in state.initialMembers ||
                                    api.memberJoinTimeSource(result, id) != "history"
                            }
                        state.merge(eligible) { api.memberJoinTimeSource(result, it) }
                        val creatorBinding = state.bindings[state.creator]
                        if (
                            creatorBinding?.source == "native" || creatorBinding?.source == "server"
                        )
                            state.bindInitialMembers(creatorBinding.time)
                        times.putAll(state.bindings.mapValues { it.value.time })
                    }
                } catch (error: Throwable) {
                    resources.report(error)
                }
                fun publish(): Boolean {
                    fun valid() =
                        active &&
                            generation.get() == run &&
                            accountAtStart.isNotBlank() &&
                            accountAtStart == recovery.accountKey(hostClassLoader) &&
                            (membershipVersions[groupId] ?: 0) == membershipVersion &&
                            bindingStore === store
                    if (!valid()) return false
                    if (state != null) store.write(accountAtStart, groupId, state)
                    synchronized(cache) {
                        if (
                            !active ||
                                generation.get() != run ||
                                accountAtStart.isBlank() ||
                                (membershipVersions[groupId] ?: 0) != membershipVersion ||
                                bindingStore !== store
                        )
                            return false
                        cache[groupId] =
                            Snapshot(times.toMap(), SystemClock.elapsedRealtime(), complete)
                    }
                    header.refreshCurrentGroupProfile(groupId)
                    return true
                }
                if (!publish() || boundRequestedMember) return@Runnable
                // Local query success does not imply every member has a timestamp.
                // Recovery is independent of local history/database availability.
                val recovered = recovery.read(hostClassLoader, groupId)
                if (recovered.isNotEmpty()) {
                    if (state == null) times.putAll(recovered)
                    else {
                        state.merge(recovered) { "server" }
                        state.bindInitialMembers(recovered[state.creator] ?: 0L)
                        times.clear()
                        times.putAll(state.bindings.mapValues { it.value.time })
                    }
                    publish()
                }
            } catch (t: Throwable) {
                resources.report(t)
            } finally {
                synchronized(loadingGroups) {
                    if (loadingGroups[groupId] == run) loadingGroups.remove(groupId)
                }
            }
        }
        try {
            resources.execute(work)
        } catch (t: Throwable) {
            synchronized(loadingGroups) {
                if (loadingGroups[groupId] == run) loadingGroups.remove(groupId)
            }
            resources.report(t)
        }
    }

    private fun cachedJoinTime(groupId: String, memberId: String): Long {
        if (cacheAccount.isBlank()) return 0L
        val snapshot = synchronized(cache) { cache[groupId] }
        // Retry incomplete reads as well as members with missing timestamps.
        if (
            snapshot == null ||
                ((!snapshot.complete || snapshot.times[memberId] == null) &&
                    SystemClock.elapsedRealtime() - snapshot.loadedAt >= REFRESH_MS)
        )
            scheduleGroup(groupId, memberId)
        return snapshot?.times?.get(memberId) ?: 0L
    }

    private fun profile(activity: Activity): Pair<String, String>? {
        val intent = activity.intent ?: return null
        val groupId =
            intent.getStringExtra("Contact_ChatRoomId")
                ?: intent.getStringExtra("RoomInfo_Id")
                ?: return null
        val memberId =
            intent.getStringExtra("room_member")
                ?: intent.getStringExtra("Contact_User")
                ?: intent.getStringExtra("Chat_User")
                ?: intent.getStringExtra("Contact_Username")
                ?: return null
        if (
            (!groupId.endsWith("@chatroom") && !groupId.endsWith("@im.chatroom")) ||
                memberId.isBlank() ||
                memberId == groupId
        )
            return null
        return groupId to memberId
    }

    private inner class JoinTimeProvider : ProfileHeader.Provider {
        override fun getHeaderText(activity: Activity): String? {
            val (groupId, memberId) = profile(activity) ?: return null
            val enabled =
                config
                    .preferences(ProfileGroupJoinTimeSettings.PREFS_NAME)
                    .getBoolean(
                        ProfileGroupJoinTimeSettings.KEY_ENABLE,
                        ProfileGroupJoinTimeSettings.DEFAULT_ENABLE,
                    )
            if (!enabled) return null
            val time = cachedJoinTime(groupId, memberId)
            if (time <= 0L) return null
            val formatted = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date(time))
            return "进群时间：$formatted"
        }

        override fun getHeaderColorSpec(activity: Activity): String =
            config
                .preferences(ProfileGroupJoinTimeSettings.PREFS_NAME)
                .getString(
                    ProfileGroupJoinTimeSettings.KEY_COLOR,
                    ProfileGroupJoinTimeSettings.DEFAULT_COLOR,
                )
    }

    private inner class InviterProvider : ProfileHeader.Provider {
        override fun getHeaderText(activity: Activity): String? {
            val (groupId, memberId) = profile(activity) ?: return null
            val enabled =
                config
                    .preferences(ProfileGroupInviterSettings.PREFS_NAME)
                    .getBoolean(
                        ProfileGroupInviterSettings.KEY_ENABLE,
                        ProfileGroupInviterSettings.DEFAULT_ENABLE,
                    )
            if (!enabled) return null
            val key = "$groupId\u0000$memberId"
            val cached = synchronized(cache) { inviters[key] }
            if (cached == null || SystemClock.elapsedRealtime() - cached.at >= REFRESH_MS) {
                val accepted =
                    synchronized(cache) {
                        active && loadingInviters.size < 8 && loadingInviters.add(key)
                    }
                if (accepted)
                    try {
                        resources.execute {
                            try {
                                val inviterId = api.getMemberInviter(groupId, memberId).orEmpty()
                                val name =
                                    if (inviterId.isBlank()) "自然进群"
                                    else
                                        api.getMemberDisplayName(groupId, inviterId)
                                            .orEmpty()
                                            .ifBlank { inviterId }
                                synchronized(cache) {
                                    if (active && resources.isActive)
                                        inviters[key] = Inviter(name, SystemClock.elapsedRealtime())
                                }
                                if (active) header.refreshCurrentProfile(groupId, memberId)
                            } finally {
                                synchronized(cache) { loadingInviters.remove(key) }
                            }
                        }
                    } catch (failure: Throwable) {
                        synchronized(cache) { loadingInviters.remove(key) }
                        resources.report(failure)
                    }
            }
            return cached?.let { "邀请人：${it.text}" }
        }

        override fun getHeaderColorSpec(activity: Activity): String =
            config
                .preferences(ProfileGroupInviterSettings.PREFS_NAME)
                .getString(
                    ProfileGroupInviterSettings.KEY_COLOR,
                    ProfileGroupInviterSettings.DEFAULT_COLOR,
                )
    }
}
