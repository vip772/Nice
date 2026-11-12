package com.nice.mm.runtime.features.profile

import android.app.Activity
import android.app.Application
import android.content.ContentValues
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.ProfileExtensionSettings as S
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.profile.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Complete profile installation. Helpers are private to this enable generation, never global
 * services.
 */
object ProfileExtensionFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        val resources = ProfileResources(context)
        val config = ProfileConfiguration(context)
        val loader = application.classLoader
        val targets = ProfileTargets(context)
        val header = ProfileHeader(context, resources, targets)
        context.own(header)
        val ids = ProfileIdRows(context, resources)
        if (context.setting(S.SHOW_ID)) {
            header.addProvider(
                object : ProfileHeader.Provider {
                    override fun getHeaderText(activity: Activity): String? =
                        ids.resolveProfileId(activity, ProfileIdRows.ProfileKind.CONTACT)?.let {
                            "微信 ID：$it"
                        }
                }
            )
            context.own(ids)
            ids.install(loader)
        }
        val needsDatabase =
            context.setting(S.ADD_TIME) ||
                context.setting(S.JOIN_TIME) ||
                context.setting(S.INVITER)
        val database = if (needsDatabase) ProfileDatabase(context) else null
        if (context.setting(S.ADD_TIME)) {
            val addTime = ProfileAddTimeProvider(context, resources, header, database!!)
            context.own(addTime)
            header.addProvider(addTime)
        }
        if (context.setting(S.JOIN_TIME) || context.setting(S.INVITER)) {
            val recovery = JoinTimeRecovery(context, resources)
            context.own(recovery)
            val groups =
                ProfileGroupInfo(
                    resources,
                    config,
                    header,
                    ProfileChatrooms(database!!, resources),
                    recovery,
                    context,
                )
            context.own(AutoCloseable { groups.removeProvider() })
            groups.installProvider(loader)
            if (context.setting(S.JOIN_TIME)) {
                recovery.open()
                groups.startBindings(application)
                installMembership(context, database, groups)
            }
        }
        if (context.setting(S.REAL_NAME)) {
            val query = ProfileRealNameQuery(context, resources, loader, targets)
            context.own(query)
            val provider =
                ProfileRealNameProvider(
                    context,
                    config,
                    resources,
                    header,
                    query,
                    ProfileRealNameStore(application, context),
                )
            context.own(provider)
            header.addProvider(provider)
        }
        header.install(loader)
    }

    private fun installMembership(
        context: FeatureContext,
        database: ProfileDatabase,
        groups: ProfileGroupInfo,
    ) {
        // These three verified 3180 wrappers delegate to the lower WCDB targets owned by
        // payment/recall.
        // Observing the wrapper result preserves that delegation and requires no second lower-level
        // Hook.
        val type = database.wrapperType()
        check(type.name in setOf("kh5.z", "kh5.b0", "b83.l"))
        val signatures =
            listOf(
                "q" to
                    arrayOf(
                        String::class.java,
                        ContentValues::class.java,
                        String::class.java,
                        Array<String>::class.java,
                    ),
                "l" to arrayOf(String::class.java, String::class.java, ContentValues::class.java),
                "m" to arrayOf(String::class.java, String::class.java, ContentValues::class.java),
                "w" to arrayOf(String::class.java, String::class.java, ContentValues::class.java),
            )
        signatures.forEach { (name, parameters) ->
            val method =
                ProfileReflection.findMethod(type, name, *parameters)
                    ?: error("Membership signature unavailable")
            check(
                method.returnType ==
                    if (name == "q") Int::class.javaPrimitiveType else Long::class.javaPrimitiveType
            )
            context.after(method) { call ->
                val result = (call.result() as? Number)?.toLong() ?: return@after
                if (
                    (if (name == "q") result <= 0 else result < 0) ||
                        !database.observes(call.receiver()) ||
                        call.argument(0) != "chatroom"
                )
                    return@after
                val values =
                    call.argument(if (name == "q") 1 else 2) as? ContentValues ?: return@after
                if (!values.containsKey("memberlist")) return@after
                val arguments = if (name == "q") call.argument(3) as? Array<*> else null
                val group =
                    values.getAsString("chatroomname")
                        ?: if (
                            name == "q" &&
                                (call.argument(2) as? String).orEmpty().contains("chatroomname")
                        )
                            arguments?.firstOrNull() as? String
                        else null
                val members = values.getAsString("memberlist").orEmpty()
                if (group != null && group.length <= 512 && members.length <= 256 * 1024)
                    groups.membershipChanged(
                        group,
                        members.split(';').filter(String::isNotBlank).toSet(),
                    )
            }
        }
    }
}

/** Source date format and lookup fallback; database reads are cached off the UI thread. */
internal class ProfileAddTimeProvider(
    private val context: FeatureContext,
    private val resources: ProfileResources,
    private val header: ProfileHeader,
    private val database: ProfileDatabase,
) : ProfileHeader.Provider, AutoCloseable {
    private val results =
        ProfileCache<String, Pair<Long, Long>>(context, 64) { key, _ ->
            profileTextBytes(key) + 128
        }
    private val pending = mutableSetOf<String>()
    @Volatile private var closed = false

    override fun getHeaderText(activity: Activity): String? {
        val id =
            activity.intent.getStringExtra("Contact_User")
                ?: activity.intent.getStringExtra("Contact_Username")
                ?: return null
        val entry = synchronized(results) { results[id] }
        val time = entry?.first
        val group =
            activity.intent.getStringExtra("Contact_ChatRoomId")
                ?: activity.intent.getStringExtra("RoomInfo_Id")
        if (
            entry == null ||
                time == 0L && android.os.SystemClock.elapsedRealtime() - entry.second >= 15_000L
        ) {
            synchronized(results) {
                if (closed || pending.size >= 8 || !pending.add(id)) return null
            }
            try {
                resources.execute {
                    try {
                        val loaded = database.getContactCreateTime(id)
                        synchronized(results) {
                            if (!closed && resources.isActive)
                                results[id] = loaded to android.os.SystemClock.elapsedRealtime()
                        }
                        if (!closed && resources.isActive) header.refreshCurrentProfile(group, id)
                    } finally {
                        synchronized(results) { pending.remove(id) }
                    }
                }
            } catch (failure: Throwable) {
                synchronized(results) { pending.remove(id) }
                resources.report(failure)
            }
            return null
        }
        if (time == null || time <= 0) return null
        return "添加时间：${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date(time))}"
    }

    override fun getHeaderColorSpec(activity: Activity): String = context.setting(S.ADD_COLOR)

    override fun close() {
        closed = true
        synchronized(results) {
            results.clear()
            pending.clear()
        }
        header.removeProvider(this)
    }
}
