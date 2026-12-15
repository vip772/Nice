package com.nice.mm.runtime.host.grouprename

import android.app.Application
import android.content.ContentValues
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.GroupRenameMonitorSettings as S
import com.nice.mm.core.grouprename.GroupRenameConfig
import com.nice.mm.core.grouprename.GroupRenameMonitor
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import java.util.concurrent.atomic.AtomicBoolean

/** One enable generation. Only immutable bounded chatroom scalars leave synchronous observers. */
internal class GroupRenameMonitorServices private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private val closed = AtomicBoolean()
    private val accountCheckQueued = AtomicBoolean()
    private val monitor = GroupRenameMonitor()
    private var lane: GroupRenameResources? = null
    private var sender: GroupRenameSender? = null
    private lateinit var directory: HostDirectory
    private lateinit var rooms: GroupRenameDirectory
    private lateinit var variables: GroupRenameVariables
    private var notices: GroupRenameNotices? = null
    private val noticeEnabled = feature.setting(S.NOTICE_ENABLE)
    private val sendEnabled = feature.setting(S.SEND_ENABLE)
    private val noticeGroups = GroupRenameConfig.groups(feature.setting(S.NOTICE_GROUPS))
    private val listenGroups = GroupRenameConfig.groups(feature.setting(S.LISTEN_GROUPS))
    private val templates = GroupRenameConfig.templates(feature.setting(S.TEMPLATES)).associateBy { it.id() }
    private val rules = GroupRenameConfig.rules(feature.setting(S.GROUP_RULES)).associateBy { it.groupId() }
    private val globalDelivery = GroupRenameConfig.Delivery(true, feature.setting(S.DELAY_SECONDS),
        feature.setting(S.PROMPT_TYPE), feature.setting(S.BOTH_ORDER), feature.setting(S.TEXT),
        feature.setting(S.CARD_TITLE), feature.setting(S.CARD_DESC))
    private fun checkAccountAfterForeignWrite() {
        if (!accountCheckQueued.compareAndSet(false, true)) return
        try {
            if (lane?.execute {
                try { current() } finally { accountCheckQueued.set(false) }
            } != true) accountCheckQueued.set(false)
        } catch (failure: Throwable) { accountCheckQueued.set(false); fail(failure) }
    }
    private fun active() = !closed.get() && feature.isActive
    private fun current(): Boolean {
        if (!active()) return false
        try { if (rooms.sameAccount()) return true }
        catch (failure: Exception) { feature.report(failure) }
        feature.requestReinstallation()
        return false
    }
    private fun start() {
        HostEnvironment.requireWorker()
        directory = feature.capability(HostDomains.DIRECTORY, this).get()
        rooms = GroupRenameDirectory(directory, feature.hostProfile())
        variables = GroupRenameVariables(application, rooms, directory)
        feature.cache<String, GroupRenameMonitorServices>(this).put("state", this, S.STATE_BYTES.toLong())
        lane = GroupRenameResources(feature, initiallyPaused = true)
        val loader = application.classLoader
        if (noticeEnabled) {
            notices = GroupRenameNotices(feature, loader)
            GroupRenameLinks.install(feature, loader)
        }
        if (sendEnabled) sender = GroupRenameSender(feature, loader, ::current, variables::mentionName)
        // First admitted work precedes every observer event on the same serial lane.
        lane!!.execute {
            try {
                for (room in directory.groups()) {
                    if (!current()) break
                    val snapshot = rooms.snapshot(room) ?: continue
                    monitor.preload(room, snapshot.members(), snapshot.names())
                }
            } catch (failure: Throwable) { fail(failure) }
        }
        installObservers(loader)
        // No baseline reads until all observers are installed; queued changes follow preload.
        lane!!.start()
    }
    private fun installObservers(loader: ClassLoader) {
        var installed = 0
        for (name in listOf("com.tencent.wcdb.database.SQLiteDatabase", "com.tencent.wcdb.compat.SQLiteDatabase",
            "android.database.sqlite.SQLiteDatabase")) {
            val type = try { Class.forName(name, false, loader) } catch (_: ClassNotFoundException) { continue }
            val methods = listOf(
                type.getDeclaredMethod("insertWithOnConflict", String::class.java, String::class.java, ContentValues::class.java, Integer.TYPE),
                type.getDeclaredMethod("updateWithOnConflict", String::class.java, ContentValues::class.java,
                    String::class.java, Array<String>::class.java, Integer.TYPE),
            )
            for (method in methods) {
                feature.after(method) { call ->
                    if (active() && (call.argument(0) as? String).equals("chatroom", true)) {
                        // A new account's first write must invalidate the old generation, not be ignored forever.
                        if (!rooms.ownsWrite(call.receiver())) {
                            checkAccountAfterForeignWrite()
                            return@after
                        }
                        val result = (call.result() as? Number)?.toLong()
                        val insert = method.name == "insertWithOnConflict"
                        if (result != null && if (insert) result >= 0 else result > 0) {
                            val values = call.argument(if (insert) 2 else 1) as? ContentValues
                            if (values != null && (values.containsKey("memberlist") || values.containsKey("roomdata"))) {
                                try {
                                    val where = if (insert) "" else call.argument(2) as? String ?: ""
                                    val args = if (insert) null else call.argument(3) as? Array<*>
                                    val room = values.getAsString("chatroomname")?.trim().orEmpty().ifEmpty {
                                        if (where.contains("chatroomname", true)) args?.firstOrNull() as? String ?: "" else ""
                                    }
                                    if (GroupRenameConfig.isGroup(room)) {
                                        lane?.capture(GroupRenameDirectory.captureWeight(room, values)) {
                                            val change = GroupRenameDirectory.capture(room, values)
                                            val action: () -> Unit = {
                                                try { changed(change) } catch (failure: Throwable) { fail(failure) }
                                            }
                                            action
                                        }
                                    }
                                } catch (failure: Throwable) { fail(failure) }
                            }
                        }
                    }
                }
                installed++
            }
        }
        check(installed > 0) { "Rename database observer unavailable" }
    }
    private fun changed(change: GroupRenameDirectory.Change) {
        if (!current()) return
        val snapshot = rooms.snapshot(change.room, change) ?: return
        val renames = monitor.change(change.room, snapshot.members(), snapshot.names(),
            change.membersChanged, change.dataChanged, System.currentTimeMillis())
        for (rename in renames) {
            if (!current()) return
            if (noticeEnabled && (feature.setting(S.NOTICE_SCOPE) != "specific" || change.room in noticeGroups)) {
                try {
                    if (monitor.admitInsert(change.room, rename, System.currentTimeMillis())) {
                        val source = feature.setting(S.NOTICE_TEXT)
                        val values = variables.values(change.room, rename, listOf(source))
                        notices?.insert(change.room, GroupRenameText.notice(source, values,
                            feature.setting(S.WXID_COLOR), change.room), ::current)
                    }
                } catch (failure: Exception) { feature.report(failure) }
            }
            try { sendNotice(change.room, rename) } catch (failure: Exception) { feature.report(failure) }
        }
    }
    private fun sendNotice(room: String, rename: GroupRenameMonitor.Rename) {
        if (!sendEnabled || room !in listenGroups || !active()) return
        val rule = rules[room]
        val template = templates[rule?.templateId()]
        val selected = GroupRenameConfig.resolve(globalDelivery, rule, template)
        if (!selected.enabled()) return
        val delay = selected.delaySeconds()
        val weight = 1024L + 2L * (room.length + rename.memberId().length + rename.oldName().length + rename.newName().length)
        if (lane?.delay(delay * 1000L, weight) {
            if (current()) {
                val prompt = selected.promptType()
                val order = selected.bothOrder()
                val text = selected.text()
                val title = selected.cardTitle()
                val description = selected.cardDesc()
                val values = variables.values(room, rename, listOf(text, title, description))
                val sendText = { if (current()) sender?.sendText(room, GroupRenameText.apply(GroupRenameText.choose(text), values)); Unit }
                val sendCard = {
                    if (current()) sender?.sendCard(room, GroupRenameText.apply(GroupRenameText.choose(title), values),
                        GroupRenameText.apply(GroupRenameText.choose(description), values), directory.avatarUrl(rename.memberId()))
                    Unit
                }
                val first = if (prompt == "card" || prompt == "both" && order == "card_first") sendCard else sendText
                first()
                if (prompt == "both" && current()) {
                    val second = if (order == "card_first") sendText else sendCard
                    if (lane?.delay(300L, 1024L + values.values.sumOf { it.length * 2L }) { if (current()) second() } != true)
                        throw java.util.concurrent.RejectedExecutionException("Rename second notice rejected")
                }
            }
        } != true) throw java.util.concurrent.RejectedExecutionException("Rename notice rejected")
    }
    private fun fail(failure: Throwable) {
        feature.report(failure)
        feature.abortInstallation()
        close()
    }
    override fun close() {
        closed.set(true)
        lane?.close()
        // No concurrent disconnect on the control thread: bounded I/O exits on its serial worker.
        if (cleanupComplete()) sender?.close()
    }
    @Synchronized override fun cleanupComplete(): Boolean {
        if (!closed.get() || lane?.complete() == false) return false
        sender?.close()
        sender = null
        monitor.close()
        return true
    }
    companion object {
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            feature.requireHostCapability(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR)
            val owner = GroupRenameMonitorServices(feature, application)
            feature.own(owner)
            owner.start()
        }
    }
}
