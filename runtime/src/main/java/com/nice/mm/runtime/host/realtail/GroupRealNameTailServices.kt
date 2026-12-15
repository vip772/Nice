package com.nice.mm.runtime.host.realtail

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.GroupRealNameTailSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.realtail.GroupRealNameTailMessageSender
import com.nice.mm.core.realtail.GroupRealNameTailRules
import com.nice.mm.core.realtail.GroupRealNameTailScheduler
import com.nice.mm.core.realtail.GroupRealNameTailStore
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.membertitle.MemberTitleContract
import com.nice.mm.runtime.host.payment.PaymentMessagePayload
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Independent group-chat tail generation. Native username rows are composed through ChatNameSurface. */
internal class GroupRealNameTailServices private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private val closed = AtomicBoolean()
    private lateinit var lane: RealNameTailResources
    private val store = GroupRealNameTailStore()
    private val rows = RealNameTailRows(feature)
    private val loader = application.classLoader
    private val profile = feature.requireHostCapability(HostCapability.REAL_NAME_TAIL)
    private val contract = MemberTitleContract(loader, profile)
    private val payload = PaymentMessagePayload(profile.versionCode(), loader)
    private val storedType = Class.forName("com.tencent.mm.modelbase.q0", false, loader)
    private val messageType = Class.forName(
        if (profile == HostProfile.V8080_3220) "com.tencent.mm.storage.f9" else "com.tencent.mm.storage.e9", false, loader,
    )
    private val storedMessage = field(storedType, "a", messageType)
    private val talker = field(messageType, "field_talker", String::class.java)
    private val localId = field(messageType, "field_msgId", java.lang.Long.TYPE)
    private val sent = field(messageType, "field_isSend", Integer.TYPE)
    private val messageEnabled = feature.setting(S.MESSAGE_QUERY)
    private val visibleEnabled = feature.setting(S.VISIBLE_QUERY)
    private val showProfile = feature.setting(S.SHOW_GENDER) || feature.setting(S.SHOW_REGION)
    private lateinit var directory: HostDirectory
    private var schedulerReady = false
    private var persistenceReady = false
    private var account = ""
    private lateinit var accountDatabase: WeakReference<Any>
    private lateinit var persistence: RealNameTailPersistence
    private lateinit var scheduler: GroupRealNameTailScheduler
    private var query: GroupRealNameTailQuery? = null
    private var pat: GroupRealNameTailPat? = null
    private var prefetcher: GroupRealNameTailProfilePrefetcher? = null
    private var directoryLease: AutoCloseable? = null
    private var dexLease: AutoCloseable? = null
    private val accountEpoch = AtomicLong()
    private val lastAccountCheck = AtomicLong()
    private val accountCheckQueued = AtomicBoolean()
    private val profileLock = Any()
    private val profiles = LinkedHashMap<String, HostDirectory.RealTailContact>(16, 0.75f, true)
    private var profileBytes = 0L
    private var dirtyMembers = LinkedHashSet<String>()
    private var allRowsDirty = false
    private var rowRefreshQueued = false
    private val contactLoading = LinkedHashSet<String>()
    private val prefetchAt = LinkedHashMap<String, Long>()
    private val profileRefreshAt = LinkedHashMap<String, Long>()
    private var applySequence = 0L
    @Volatile private var finalSaveQueued = false
    @Volatile private var finalSaved = false
    @Volatile private var uiCleanupQueued = false
    @Volatile private var uiClean = false

    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) { verifyAccountSoon(force = true) }
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) {
            if (!active()) return
            rows.snapshot().forEach { (view, binding) ->
                try {
                    if (activityOf(view.context) === activity) remove(view, binding)
                } catch (failure: Throwable) { feature.reportCleanup(failure) }
            }
        }
    }

    private fun active() = !closed.get() && feature.isActive

    private fun start() {
        HostEnvironment.requireWorker()
        lane = RealNameTailResources(feature)
        directoryLease = feature.capability(HostDomains.DIRECTORY)
        directory = (directoryLease as com.nice.mm.core.host.CapabilityLease<HostDirectory>).get()
        account = directory.account()
        if (account.isBlank() || account.length > 512) throw IllegalStateException("Real-name account identity")
        accountDatabase = WeakReference(directory.databaseIdentity())
        persistence = RealNameTailPersistence(application, account)
        scheduler = GroupRealNameTailScheduler(
            store,
            SystemClock::elapsedRealtime,
            { bound -> java.util.concurrent.ThreadLocalRandom.current().nextInt(bound) },
            GroupRealNameTailScheduler.Starter { room, member, completion -> startQuery(room, member, completion) },
            { member -> saved(member) },
            { schedulePump() },
        )
        schedulerReady = true
        feature.cache<String, Ledger>(this).put(LEDGER, Ledger(store, scheduler, rows, profiles), CACHE_BYTES)
        scheduler.resetEpoch(account)
        try { persistence.restore(store) }
        catch (failure: Exception) { feature.report(failure); store.clear() }
        persistenceReady = true
        if (visibleEnabled || messageEnabled) {
            query = GroupRealNameTailQuery(feature, loader, { active() && account.isNotBlank() }, accountEpoch::get)
        }
        if (messageEnabled) pat = GroupRealNameTailPat(loader, profile)
        if (showProfile) {
            dexLease = feature.capability(HostDomains.DEX)
            val dex = (dexLease as com.nice.mm.core.host.CapabilityLease<com.nice.mm.core.host.DexLocator>).get()
            prefetcher = GroupRealNameTailProfilePrefetcher(feature, loader, dex)
        }
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        feature.modify(contract.binder) { call ->
            // Tail wraps MemberTitle on this target. Retire the old member before the inner
            // owner tries to attach the new identity to the same native nickname view.
            val view = if (active() && Looper.myLooper() == Looper.getMainLooper()) {
                try {
                    contract.view(call.argument(0))?.also { current ->
                        rows.binding(current)?.let { remove(current, it) }
                    }
                } catch (failure: Throwable) { feature.report(failure); null }
            } else null
            val result = call.proceed()
            if (view != null && active()) {
                try { bound(call, view) } catch (failure: Throwable) { feature.report(failure) }
            }
            result
        }
        feature.modify(contract.refresh) { call ->
            val result = call.proceed()
            if (active()) {
                val component = call.receiver()
                if (Looper.myLooper() == Looper.getMainLooper()) refreshComponent(component)
                else scheduleRowRefresh()
            }
            result
        }
        if (messageEnabled) {
            feature.modify(payload.resultEntryPoint()) { call ->
                val result = call.proceed()
                if (active()) try { receive(result, payload.unwrap(call.argument(0))) }
                catch (failure: Throwable) { feature.report(failure) }
                result
            }
            feature.modify(pat!!.entryPoint) { call ->
                if (active()) try {
                    val room = call.argument(1) as? String
                    val member = pat?.sender(call.argument(0))
                    if (room != null && member != null && GroupRealNameTailRules.isRoom(room)
                        && GroupRealNameTailRules.isSupportedQueryId(member) && member != account) {
                        scheduler.onMessage(room, member)
                        if (store.hasTail(member)) scheduleRowRefresh(member)
                        verifyAccountSoon(force = false)
                    }
                } catch (failure: Throwable) { feature.report(failure) }
                call.proceed()
            }
        }
        lastAccountCheck.set(SystemClock.elapsedRealtime())
        refreshRows()
    }

    private fun startQuery(room: String, member: String, completion: GroupRealNameTailScheduler.Completion): Boolean {
        if (!active() || account.isBlank() || query == null) return false
        val generation = accountEpoch.get()
        return query!!.start(room, member) { result ->
            if (active() && generation == accountEpoch.get()) completion.complete(result)
        }
    }

    private fun receive(result: Any?, originalPayload: Any?) {
        if (!active() || !storedType.isInstance(result)) return
        val message = storedMessage.get(result) ?: return
        if (!messageType.isInstance(message) || localId.getLong(message) <= 0 || sent.getInt(message) != 0) return
        val room = talker.get(message) as? String ?: return
        if (!GroupRealNameTailRules.isRoom(room)) return
        val member = GroupRealNameTailMessageSender.resolve(
            payload.content(originalPayload), payload.from(originalPayload), room,
        )
        if (!GroupRealNameTailRules.isSupportedQueryId(member) || member == account) return
        // Original AddMsg payload stays callback-local; only admitted scalar identities escape.
        scheduler.onMessage(room, member)
        if (store.hasTail(member)) scheduleRowRefresh(member)
        verifyAccountSoon(force = false)
    }

    private fun bound(call: com.nice.mm.core.feature.FeatureInvocation, view: TextView) {
        val chat = call.argument(1) ?: return
        val room = contract.room(chat)
        val member = call.argument(3) as? String ?: return
        if (!GroupRealNameTailRules.isRoom(room) || !GroupRealNameTailRules.isSupportedQueryId(member)
            || member != member.trim() || member == account || contract.isOutgoing(call.argument(2))) return
        val component = contract.component(chat) ?: return
        val binding = rows.bind(view, room, member, chat, component) ?: return
        binding.retryKey = "apply-${++applySequence}"
        render(view, binding)
    }

    private fun allowed(binding: RealNameTailRows.Binding?, cleanup: Boolean = false): Boolean {
        val component = binding?.component?.get() ?: return false
        return try { contract.allows(component) } catch (failure: Exception) {
            if (cleanup) feature.reportCleanup(failure) else feature.report(failure)
            false
        }
    }

    private fun valid(view: TextView, binding: RealNameTailRows.Binding): Boolean =
        active() && rows.isCurrent(view, binding) && contract.isRoom(binding.chat.get(), binding.room)

    private fun render(view: TextView, binding: RealNameTailRows.Binding, allowRetry: Boolean = true) {
        if (!valid(view, binding)) { remove(view, binding); return }
        val nativeAllowed = allowed(binding)
        val raw = store.cachedTail(binding.member)
        val profile = synchronized(profileLock) { profiles[binding.member] }
        val rendered = rows.render(view, binding, raw, profile, nativeAllowed)
        val nativeText = view.text?.toString().orEmpty()
        val anonymous = nativeText.startsWith("微信用户(") || nativeText.startsWith("微信用户（")
        if (raw.isNotEmpty()) {
            if (allowRetry && nativeAllowed && !anonymous && !rendered) scheduleDelayedApply(view, binding)
            if (nativeAllowed && !anonymous && (rows.needsProfile(profile) || rows.needsName(view, binding))) requestContact(binding.member)
        } else {
            if (visibleEnabled && nativeAllowed) scheduler.onVisible(binding.room, binding.member)
        }
    }

    private fun scheduleDelayedApply(view: TextView, binding: RealNameTailRows.Binding) {
        val weakView = WeakReference(view)
        val weakBinding = WeakReference(binding)
        lane.post(binding.retryKey, APPLY_DELAY_MS) {
            val current = weakView.get() ?: return@post
            val identity = weakBinding.get() ?: return@post
            if (valid(current, identity) && allowed(identity)) render(current, identity, allowRetry = false)
        }
    }

    private fun refreshComponent(component: Any?) {
        if (!active() || Looper.myLooper() != Looper.getMainLooper()) return
        rows.snapshot().forEach { (view, binding) ->
            if (binding.component.get() === component) try { render(view, binding) }
            catch (failure: Throwable) { feature.report(failure) }
        }
    }

    private fun refreshRows(members: Set<String>? = null) {
        if (!active() || Looper.myLooper() != Looper.getMainLooper()) return
        rows.snapshot().forEach { (view, binding) ->
            if (members == null || binding.member in members) try { render(view, binding) }
            catch (failure: Throwable) { feature.report(failure) }
        }
    }

    private fun dirtyMemberLocked(member: String?) {
        if (allRowsDirty) return
        if (member == null || dirtyMembers.size >= MAX_PROFILES && member !in dirtyMembers) {
            allRowsDirty = true
            dirtyMembers.clear()
        } else dirtyMembers += member
    }

    private fun scheduleRowRefresh(member: String? = null) {
        synchronized(profileLock) {
            if (!active()) return
            dirtyMemberLocked(member)
            if (rowRefreshQueued) return
            rowRefreshQueued = true
        }
        // One delivery owns all dirty members; repeated events don't replace the Handler post.
        var accepted = false
        try {
            accepted = lane.post("refresh", 0, ::deliverRowRefresh)
        } finally {
            if (!accepted) synchronized(profileLock) { rowRefreshQueued = false }
        }
    }

    private fun deliverRowRefresh() {
        val members = synchronized(profileLock) {
            val pending = if (allRowsDirty) null else dirtyMembers
            if (pending != null) dirtyMembers = LinkedHashSet() else dirtyMembers.clear()
            allRowsDirty = false
            rowRefreshQueued = false
            pending
        }
        if (members == null || members.isNotEmpty()) refreshRows(members)
    }

    private fun removeProfileLocked(member: String) {
        profiles.remove(member)?.let { profileBytes -= profileWeight(member, it) }
    }

    private fun requestContact(member: String) {
        if (!active() || member.isBlank() || member.length > GroupRealNameTailRules.MAX_MEMBER_LENGTH) return
        synchronized(profileLock) {
            val cached = profiles[member]
            val previous = prefetchAt[member]
            val retryMissing = showProfile && rows.needsProfile(cached) &&
                (previous == null || SystemClock.elapsedRealtime() - previous >= PROFILE_COOLDOWN_MS)
            if (cached != null && !retryMissing || contactLoading.contains(member) || contactLoading.size >= MAX_CONTACT_READS) return
            contactLoading.add(member)
        }
        try {
            lane.execute("contact:$member") {
                try {
                    if (!verifyDirectoryIdentity()) return@execute
                    val contact = directory.realTailContact(member)
                    validateContact(contact)
                    if (!verifyDirectoryIdentity()) return@execute
                    synchronized(profileLock) {
                        if (!active()) return@execute
                        val previous = profiles.put(member, contact)
                        if (previous != null) profileBytes -= profileWeight(member, previous)
                        profileBytes += profileWeight(member, contact)
                        while (profiles.size > MAX_PROFILES || profileBytes > MAX_PROFILE_BYTES) {
                            val evicted = profiles.keys.first()
                            removeProfileLocked(evicted)
                            dirtyMemberLocked(evicted)
                        }
                    }
                    if (showProfile && rows.needsProfile(contact)) requestPrefetch(member)
                    scheduleRowRefresh(member)
                } catch (failure: Exception) { feature.report(failure) }
                finally { synchronized(profileLock) { contactLoading.remove(member) } }
            }
        } catch (failure: RejectedExecutionException) {
            synchronized(profileLock) { contactLoading.remove(member) }
            feature.report(failure)
        }
    }

    private fun validateContact(contact: HostDirectory.RealTailContact) {
        if (contact.displayName().length > MAX_DISPLAY_CHARS || contact.region().length > MAX_REGION_CHARS)
            throw RejectedExecutionException("Real-name contact text capacity")
    }

    private fun profileWeight(member: String, contact: HostDirectory.RealTailContact): Long =
        512L + 2L * (member.length + contact.displayName().length + contact.region().length)

    /** Called on the single managed worker lane. A successful request is not proof of persistence. */
    private fun requestPrefetch(member: String) {
        val provider = prefetcher ?: return
        val now = SystemClock.elapsedRealtime()
        synchronized(profileLock) {
            val previous = prefetchAt[member]
            if (previous != null && now - previous < PROFILE_COOLDOWN_MS) return
            if (!prefetchAt.containsKey(member) && prefetchAt.size >= MAX_PROFILES) prefetchAt.remove(prefetchAt.keys.first())
            prefetchAt[member] = now
        }
        try {
            if (provider.request(member)) {
                synchronized(profileLock) {
                    profileRefreshAt[member] = now + PROFILE_REFRESH_MS
                    while (profileRefreshAt.size > MAX_PROFILES) profileRefreshAt.remove(profileRefreshAt.keys.first())
                }
                planProfileRefresh()
            }
        } catch (failure: Exception) { feature.report(failure) }
    }

    private fun planProfileRefresh() {
        val due = synchronized(profileLock) { profileRefreshAt.values.minOrNull() } ?: run {
            lane.cancel("profile-refresh"); return
        }
        lane.post("profile-refresh", (due - SystemClock.elapsedRealtime()).coerceAtLeast(0)) {
            val now = SystemClock.elapsedRealtime()
            val members = synchronized(profileLock) {
                profileRefreshAt.entries.filter { it.value <= now }.map { it.key }.also { ids -> ids.forEach(profileRefreshAt::remove) }
            }
            members.forEach { member ->
                synchronized(profileLock) { removeProfileLocked(member) }
                requestContact(member)
            }
            planProfileRefresh()
        }
    }

    private fun saved(member: String) {
        if (!active()) return
        schedulePersist()
        scheduleRowRefresh(member)
    }

    private fun schedulePersist() {
        if (!active()) return
        try {
            lane.execute("persist") {
                if (active()) {
                    persistence.save(store)
                    persistedRevision = store.revision()
                }
            }
        } catch (failure: RejectedExecutionException) { feature.report(failure) }
    }

    @Volatile private var persistedRevision = -1L

    private fun verifyAccountSoon(force: Boolean) {
        if (!active()) return
        val now = SystemClock.elapsedRealtime()
        val last = lastAccountCheck.get()
        if (!force && now - last < ACCOUNT_CHECK_INTERVAL_MS) return
        if (!accountCheckQueued.compareAndSet(false, true)) return
        try {
            lane.execute("account-check") {
                try {
                    if (active()) {
                        if (verifyDirectoryIdentity()) lastAccountCheck.set(SystemClock.elapsedRealtime())
                    }
                } catch (failure: Exception) { feature.report(failure) }
                finally {
                    accountCheckQueued.set(false)
                    lane.post("account-check-done", 0) { schedulePump() }
                }
            }
        } catch (failure: RejectedExecutionException) {
            accountCheckQueued.set(false)
            feature.report(failure)
        }
    }

    private fun verifyDirectoryIdentity(): Boolean {
        HostEnvironment.requireWorker()
        if (!active()) return false
        val database = directory.databaseIdentity()
        if (database !== accountDatabase.get() || directory.account() != account) {
            accountEpoch.incrementAndGet()
            // Nice invalidates and closes this generation before reinstalling. Its persistence
            // wrapper stays bound to the old account; no old callback can populate the next one.
            feature.requestReinstallation()
            return false
        }
        return true
    }

    private fun schedulePump() {
        if (!active()) return
        val delay = scheduler.nextDelayMillis()
        if (delay < 0) { lane.cancel(PUMP); return }
        lane.post(PUMP, delay) {
            if (!active()) return@post
            if (accountCheckQueued.get()) return@post
            try { scheduler.pump() } catch (failure: Throwable) { feature.report(failure) }
            try { query?.expire() } catch (failure: Throwable) { feature.report(failure) }
            schedulePump()
        }
    }

    private fun remove(view: TextView, binding: RealNameTailRows.Binding) {
        lane.cancel(binding.retryKey)
        val nativeAllowed = allowed(binding, cleanup = true)
        rows.remove(view, nativeAllowed)
    }

    private fun cleanupUi() {
        if (uiClean || uiCleanupQueued) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            uiCleanupQueued = true
            cleanOnMain()
        } else {
            uiCleanupQueued = true
            try { lane.cleanupUi(CLEAN_UI) { cleanOnMain() } }
            catch (failure: Throwable) { uiCleanupQueued = false; feature.reportCleanup(failure) }
        }
    }

    private fun cleanOnMain() {
        uiCleanupQueued = false
        var failed = false
        try { rows.close { binding -> allowed(binding, cleanup = true) } }
        catch (failure: Throwable) { failed = true; feature.reportCleanup(failure) }
        uiClean = !failed && rows.snapshot().isEmpty()
    }

    private fun scheduleFinalSave() {
        if (!persistenceReady) { finalSaved = true; return }
        if (finalSaved || finalSaveQueued) return
        finalSaveQueued = true
        try {
            lane.cleanupWorker(FINAL_SAVE) {
                try {
                    persistence.save(store)
                    persistedRevision = store.revision()
                    finalSaved = true
                } finally { finalSaveQueued = false }
            }
        } catch (failure: Throwable) { finalSaveQueued = false; feature.reportCleanup(failure) }
    }

    override fun close() {
        closed.set(true)
        if (!::lane.isInitialized) {
            uiClean = true; finalSaved = true
            if (activeOwner === this) activeOwner = null
            return
        }
        lane.closeNormal()
        try { pat?.close() } catch (failure: Throwable) { feature.reportCleanup(failure) }
        if (schedulerReady) try { scheduler.close() } catch (failure: Throwable) { feature.reportCleanup(failure) }
        try { prefetcher?.close() } catch (failure: Throwable) { feature.reportCleanup(failure) }
        try {
            val currentQuery = query
            if (currentQuery != null && !currentQuery.cleanupComplete()) {
                if (Looper.myLooper() == Looper.getMainLooper()) currentQuery.close()
                else lane.cleanupUi("query-close") { try { currentQuery.close() } catch (failure: Throwable) { feature.reportCleanup(failure) } }
            }
        } catch (failure: Throwable) { feature.reportCleanup(failure) }
        synchronized(profileLock) {
            profiles.clear(); profileBytes = 0L
            dirtyMembers.clear(); allRowsDirty = false; rowRefreshQueued = false
            contactLoading.clear(); prefetchAt.clear(); profileRefreshAt.clear()
        }
        cleanupUi()
        scheduleFinalSave()
        if (cleanupComplete()) activeOwner = null
    }

    override fun cleanupComplete(): Boolean {
        if (!closed.get() || !uiClean || !finalSaved || finalSaveQueued) return false
        val queryClear = try { query?.cleanupComplete() != false } catch (_: Throwable) { false }
        if (!queryClear) return false
        val laneClear = !::lane.isInitialized || lane.complete()
        if (laneClear && activeOwner === this) activeOwner = null
        return laneClear
    }

    private data class Ledger(
        val names: GroupRealNameTailStore,
        val scheduler: GroupRealNameTailScheduler,
        val rows: RealNameTailRows,
        val profiles: Map<String, HostDirectory.RealTailContact>,
    )

    companion object {
        private const val LEDGER = "real-name-tail-state"
        private const val CACHE_BYTES = 6L * 1024 * 1024
        private const val MAX_DISPLAY_CHARS = 2051
        private const val MAX_REGION_CHARS = 131071
        private const val MAX_PROFILE_BYTES = 448L * 1024
        private const val MAX_PROFILES = 128
        private const val MAX_CONTACT_READS = 8
        private const val APPLY_DELAY_MS = 120L
        private const val PROFILE_REFRESH_MS = 2500L
        private const val PROFILE_COOLDOWN_MS = 10 * 60 * 1000L
        private const val ACCOUNT_CHECK_INTERVAL_MS = 15_000L
        private const val PUMP = "scheduler-pump"
        private const val CLEAN_UI = "rows-close"
        private const val FINAL_SAVE = "final-save"
        @Volatile private var activeOwner: GroupRealNameTailServices? = null

        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            check(activeOwner == null) { "Previous real-name tail cleanup remains owned" }
            val owner = GroupRealNameTailServices(feature, application)
            activeOwner = owner
            try {
                feature.own(owner)
                owner.start()
            } catch (failure: Throwable) {
                owner.close()
                throw failure
            }
        }

        private fun field(owner: Class<*>, name: String, type: Class<*>): Field =
            HostReflection.findField(owner, name).also {
                require(it.type == type && !java.lang.reflect.Modifier.isStatic(it.modifiers))
                it.isAccessible = true
            }

        private fun activityOf(context: Context): Activity? {
            var current = context
            repeat(16) {
                if (current is Activity) return current
                val next = (current as? ContextWrapper)?.baseContext ?: return null
                if (next === current) return null
                current = next
            }
            return null
        }
    }
}
