package com.nice.mm.runtime.features.profile

import android.os.SystemClock
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.profile.*

internal class ProfileRealNameProvider(
    private val context: FeatureContext,
    private val config: ProfileConfiguration,
    private val resources: ProfileResources,
    private val header: ProfileHeader,
    private val query: ProfileRealNameQuery,
    private val store: ProfileRealNameStore,
) : ProfileHeader.Provider, AutoCloseable {
    private val prefs = config.preferences(ProfileRealNameTailSettings.PREFS_NAME)
    private val lock = Any()
    private var closed = false

    private data class Result(val name: String, val time: Long)

    private val results =
        ProfileCache<String, Result>(context, 64) { key, value ->
            profileTextBytes(key) + profileTextBytes(value.name) + 64
        }
    private val pending = mutableMapOf<String, Long>()
    private val started = mutableMapOf<String, Long>()
    private var nextToken = 0L

    override fun getHeaderText(activity: android.app.Activity): String? {
        if (!prefs.getBoolean(ProfileRealNameTailSettings.KEY_ENABLE, false)) return null
        val intent = activity.intent ?: return null
        val member =
            sequenceOf("room_member", "Contact_User", "Chat_User", "Contact_Username")
                .mapNotNull { intent.getStringExtra(it)?.takeIf(String::isNotBlank) }
                .firstOrNull() ?: return null
        if (!RealNameRules.isValidWxid(member)) return null
        val group =
            intent.getStringExtra("Contact_ChatRoomId") ?: intent.getStringExtra("RoomInfo_Id")
        val now = SystemClock.elapsedRealtime()
        val result =
            synchronized(lock) {
                if (closed) return null
                results[member]?.takeIf { it.name.isNotBlank() || now - it.time < 60_000L }
            }
        if (result == null && RealNameRules.isSupportedQueryId(member)) request(member, group)
        return ProfileRealNameTailSettings.headerText(
            result?.name.orEmpty(),
            prefs.getString(
                ProfileRealNameTailSettings.KEY_PREFIX,
                ProfileRealNameTailSettings.DEFAULT_PREFIX,
            ),
        )
    }

    override fun getHeaderColorSpec(activity: android.app.Activity): String =
        prefs.getString(
            ProfileRealNameTailSettings.KEY_COLOR,
            ProfileRealNameTailSettings.DEFAULT_COLOR,
        )

    private fun request(member: String, group: String?) {
        val token =
            synchronized(lock) {
                if (closed) return
                val now = SystemClock.elapsedRealtime()
                started.entries.removeAll {
                    if (now - it.value >= 20_000L) {
                        pending.remove(it.key)
                        true
                    } else false
                }
                if (pending.containsKey(member) || pending.size >= 8) return
                (++nextToken).also {
                    pending[member] = it
                    started[member] = now
                }
            }
        try {
            resources.execute {
                if (!active(member, token)) return@execute
                try {
                    val cached = store.cachedTail(member)
                    if (cached.isNotBlank()) {
                        complete(member, group, token, cached)
                        return@execute
                    }
                    val accepted =
                        resources.post("real-query-$token", 0) {
                            if (!active(member, token)) return@post
                            try {
                                if (
                                    !query.query(member, group.orEmpty()) { name ->
                                        complete(member, group, token, name)
                                        if (name.isNotBlank() && resources.isActive)
                                            try {
                                                resources.execute { store.saveTail(member, name) }
                                            } catch (failure: Throwable) {
                                                resources.report(failure)
                                            }
                                    }
                                )
                                    complete(member, group, token, "")
                            } catch (failure: Throwable) {
                                complete(member, group, token, "")
                                resources.report(failure)
                            }
                        }
                    if (!accepted) complete(member, group, token, "")
                } catch (failure: Throwable) {
                    complete(member, group, token, "")
                    resources.report(failure)
                }
            }
        } catch (failure: Throwable) {
            complete(member, group, token, "")
            resources.report(failure)
        }
    }

    private fun active(member: String, token: Long): Boolean =
        synchronized(lock) { !closed && resources.isActive && pending[member] == token }

    private fun complete(member: String, group: String?, token: Long, raw: String) {
        synchronized(lock) {
            if (closed || !resources.isActive || pending[member] != token) return
            pending.remove(member)
            started.remove(member)
            results[member] =
                Result(RealNameRules.normalizeMaskedName(raw), SystemClock.elapsedRealtime())
        }
        header.refreshCurrentProfile(group, member)
    }

    override fun close() {
        synchronized(lock) {
            closed = true
            pending.clear()
            started.clear()
            results.clear()
        }
        header.removeProvider(this)
    }
}
