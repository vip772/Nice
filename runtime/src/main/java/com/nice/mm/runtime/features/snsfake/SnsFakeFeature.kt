package com.nice.mm.runtime.features.snsfake

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.SnsFakeSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.host.HostNotReadyException
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.forward.ForwardContact
import com.nice.mm.runtime.host.forward.ForwardContacts
import com.nice.mm.runtime.host.forward.ForwardHost
import com.nice.mm.runtime.host.forward.SnsForwardContentResolver
import com.nice.mm.runtime.host.forward.SnsForwardMenus
import com.nice.mm.runtime.host.snsfake.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Three independent settings share the reviewed SNS menu and interaction target adapters. */
object SnsFakeFeature {
    @JvmStatic fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        context.requireHostCapability(when (context.id()) {
            S.LIKE_ID -> HostCapability.SNS_FAKE_LIKE
            S.COMMENT_ID -> HostCapability.SNS_FAKE_COMMENT
            S.FORWARD_ID -> HostCapability.SNS_FAKE_FORWARD
            else -> error("Unknown SNS owner")
        })
        context.requireHostCapability(HostCapability.DIRECTORY)
        val host = ForwardHost(context, application, initializeDisk = false)
        context.own(host)
        context.own(host.ui)
        val resolver = SnsForwardContentResolver(host) { _, error -> if (error != null) context.report(error) }
        context.own(resolver)
        val account = host.directory.account()
        if (!host.sameAccount()) throw HostNotReadyException()
        val store = FakeRecordStore(context, application, account) { host.sameAccount() }
        val interactionNative: FakeInteractionNative?
        var forwardNative: FakeForwardNative? = null
        if (context.id() != S.FORWARD_ID) {
            val codec = FakeInteractionCodec()
            val native = FakeInteractionNative(context, application.classLoader, codec)
            interactionNative = native
            val likes = context.id() == S.LIKE_ID && context.setting(S.LIKE_ENABLED)
            val comments = context.id() == S.COMMENT_ID && context.setting(S.COMMENT_ENABLED)
            native.recordReadMethods.forEach { method ->
                context.modify(method) { call ->
                    val result = call.proceed()
                    val row = call.receiver()
                    val id = native.rowId(row)?.toULongOrNull()?.toLong() ?: return@modify result
                    val saved = store.post(id) ?: return@modify result
                    if (context.isActive && host.sameAccount()) {
                        val entry = decodeEntry(saved)
                        native.applyToRow(row, entry, entry, likes, comments)
                    }
                    result
                }
            }
            context.modify(native.improveReadMethod) { call ->
                val result = call.proceed()
                val id = native.improveRowId(call.receiver())
                val saved = store.post(id)
                if (id != 0L && saved != null && result is ByteArray && host.sameAccount())
                    native.mergeDisplay(result, decodeEntry(saved), likes, comments)
                else result
            }
            context.after(native.storedMethod) { call ->
                val id = (call.argument(0) as? Number)?.toLong() ?: return@after
                if (call.result() == true && context.isActive && store.post(id) != null) context.submit {
                    val entry = decodeEntry(store.post(id) ?: return@submit)
                    runCatching { native.apply(id, entry, entry, likes, comments) }
                        .onFailure { if (context.isActive) context.report(it) }
                }
            }
            if (context.id() == S.COMMENT_ID) installReplyGuards(context, native, store)
            if (store.token != 0) context.submit {
                val ids = store.snapshot().keys().asSequence().mapNotNull { it.toULongOrNull()?.toLong() }.toList()
                runCatching {
                    ids.forEach { id ->
                        val current = decodeEntry(store.post(id) ?: JSONObject())
                        check(native.apply(id, current, current, false, false)) { "互动记录清理失败" }
                    }
                    store.clearAcknowledged()
                }.onFailure { if (context.isActive) context.report(it) }
            }
        } else interactionNative = null
        val itemId = when (context.id()) { S.LIKE_ID -> 0x4e464c4b; S.COMMENT_ID -> 0x4e46434d; else -> 0x4e464657 }
        val title = when (context.id()) {
            S.LIKE_ID -> S.menuText(context.setting(S.LIKE_MENU_TEXT), "伪集赞")
            S.COMMENT_ID -> S.menuText(context.setting(S.COMMENT_MENU_TEXT), "伪评论")
            else -> S.menuText(context.setting(S.FORWARD_MENU_TEXT), "伪转发")
        }
        val hidden = when (context.id()) {
            S.LIKE_ID -> context.setting(S.LIKE_HIDE_MENU)
            S.COMMENT_ID -> context.setting(S.COMMENT_HIDE_MENU)
            else -> context.setting(S.FORWARD_HIDE_MENU)
        }
        if (context.setting(when (context.id()) {
                S.LIKE_ID -> S.LIKE_ENABLED
                S.COMMENT_ID -> S.COMMENT_ENABLED
                else -> S.FORWARD_ENABLED
            }) && !hidden) {
            val menus = SnsForwardMenus(host, resolver, null, itemId, title) { activity, snapshot ->
                when (context.id()) {
                    S.LIKE_ID -> showLikes(context, host, store, requireNotNull(interactionNative), activity, snapshot.id)
                    S.COMMENT_ID -> showComments(context, host, store, requireNotNull(interactionNative), activity, snapshot.id)
                    else -> showForward(context, host, store, requireNotNull(forwardNative), activity, snapshot.id, snapshot.text)
                }
            }
            context.own(menus); menus.install()
        }
        if (context.id() == S.FORWARD_ID) {
            val forward = FakeForwardNative(context, application.classLoader,
                { if (host.sameAccount()) account else "" }, { store.forwardIds() }, { id -> store.register(id) },
                { id -> store.unregister(id) })
            forwardNative = forward
            // FakeForwardNative owns itself. The ID lease also covers menu-off restoration.
            context.own(LocalPostIds.register(account, store::forwardIds))
            forward.installProtections()
            if (store.token != 0) context.submit {
                val ids = store.forwardIds().toList()
                runCatching {
                    ids.forEach { check(forward.delete(it)) { "伪转发清理失败" } }
                    store.clearAcknowledged()
                }.onFailure { if (context.isActive) context.report(it) }
            }
        }
    }

    private fun installReplyGuards(context: FeatureContext, native: FakeInteractionNative,
        store: FakeRecordStore) {
        native.replyGuardMethods.forEach { method ->
            context.modify(method) { call ->
                val row = call.argument(0)
                val id = native.rowId(row)?.toULongOrNull()?.toLong() ?: 0L
                val entry = decodeEntry(store.post(id) ?: return@modify call.proceed())
                val reply = call.argument(3)
                if (native.shouldBlockReply(row, reply, entry)) null else call.proceed()
            }
        }
    }

    private fun showLikes(context: FeatureContext, host: ForwardHost, store: FakeRecordStore,
        native: FakeInteractionNative, activity: Activity, post: String) {
        try {
            context.submit {
                val postId = post.toULong().toLong()
                val previous = decodeEntry(store.post(postId) ?: JSONObject())
                val initial = previous.likes.map { it.wxId }.toSet()
                val contacts = ForwardContacts(host).load(true, false).sortedBy { it.id !in initial }
                host.main.post {
                    if (!context.isActive()) return@post
                    host.ui.showSelectedContacts(activity, contacts, initial, "伪集赞", "保存") { selected ->
                        context.submit {
                            val likes = selected.map { FakeLike(it.id, it.name) }
                            store.updatePost(postId) { value ->
                                value.put("likes", JSONArray(likes.map { like -> JSONObject().apply { put("id", like.wxId); put("name", like.displayName) } }))
                            }
                            val current = decodeEntry(store.post(postId) ?: JSONObject())
                            check(native.apply(postId, current, previous, true, false)) { "伪集赞保存失败" }
                        }
                    }
                }
            }
        } catch (error: Throwable) { context.report(error) }
    }

    private fun showComments(context: FeatureContext, host: ForwardHost, store: FakeRecordStore,
        native: FakeInteractionNative, activity: Activity, post: String) {
        try {
            context.submit {
                val postId = post.toULong().toLong()
                val initial = decodeEntry(store.post(postId) ?: JSONObject())
                    .comments.mapTo(HashSet()) { it.authorWxId }
                val contacts = ForwardContacts(host).load(true, false).sortedBy { it.id !in initial }
                host.main.post {
                    if (!context.isActive()) return@post
                    host.ui.showSelectedContacts(activity, contacts, initial, "伪评论联系人", "保存 / 追加") { selected ->
                        if (selected.isEmpty()) {
                            if (initial.isNotEmpty()) context.submit {
                                synchronized(store) {
                                    val previous = decodeEntry(store.post(postId) ?: JSONObject())
                                    store.updatePost(postId) { it.remove("comments") }
                                    val current = decodeEntry(store.post(postId) ?: JSONObject())
                                    check(native.apply(postId, current, previous, false, true)) { "伪评论清空失败" }
                                }
                            }
                            return@showSelectedContacts
                        }
                        val additions = selected.filterNot { it.id in initial }
                        if (additions.isEmpty()) return@showSelectedContacts
                        host.ui.showEdit(activity, "追加评论内容", 5, Bundle().apply {
                            putInt("maxLength", 1000)
                            putBoolean("allowEmpty", false)
                        }) { data ->
                            context.submit {
                                val text = data.getString("text").orEmpty()
                                synchronized(store) {
                                    val previous = decodeEntry(store.post(postId) ?: JSONObject())
                                    store.updatePost(postId) { value ->
                                        appendFakeComments(value, additions, text, System.currentTimeMillis())
                                    }
                                    val current = decodeEntry(store.post(postId) ?: JSONObject())
                                    check(native.apply(postId, current, previous, false, true)) { "伪评论保存失败" }
                                }
                            }
                        }
                    }
                }
            }
        } catch (error: Throwable) { context.report(error) }
    }

    private fun showForward(context: FeatureContext, host: ForwardHost, store: FakeRecordStore,
        forward: FakeForwardNative, activity: Activity, post: String, initial: String) {
        host.ui.showEdit(activity, "伪转发正文", 5, Bundle().apply {
            putString("initial", initial); putInt("maxLength", 10000); putBoolean("allowEmpty", true)
        }) { data ->
            val text = data.getString("text").orEmpty()
            host.ui.showEdit(activity, "伪转发时间", 7, Bundle().apply {
                putLong("timeMillis", System.currentTimeMillis())
            }) { time ->
                context.submit {
                    // Forward creation is intentionally delegated to the native writer; no network publish path is used.
                    val source = post.toULong().toLong()
                    forward.create(source, text, time.getLong("timeMillis"))
                    host.main.post {
                        if (context.isActive()) runCatching { forward.refreshPage(activity) }.onFailure(context::report)
                    }
                }
            }
        }
    }

    private fun decodeEntry(root: JSONObject): FakeEntry {
        val likes = ArrayList<FakeLike>(); val comments = ArrayList<FakeComment>()
        val likeArray = root.optJSONArray("likes") ?: JSONArray()
        for (i in 0 until likeArray.length()) likeArray.optJSONObject(i)?.let { likes += FakeLike(it.optString("id"), it.optString("name")) }
        val commentArray = root.optJSONArray("comments") ?: JSONArray()
        for (i in 0 until commentArray.length()) commentArray.optJSONObject(i)?.let {
            comments += FakeComment(it.optString("id"), it.optString("author"), it.optString("name"), it.optString("text"), it.optLong("time"))
        }
        return FakeEntry(likes, comments)
    }
}

internal fun appendFakeComments(
    post: JSONObject,
    authors: List<ForwardContact>,
    text: String,
    timeMillis: Long,
) {
    val comments = post.optJSONArray("comments") ?: JSONArray()
    val existingAuthors = HashSet<String>()
    for (index in 0 until comments.length()) {
        val comment = comments.optJSONObject(index) ?: continue
        existingAuthors.add(comment.optString("author"))
    }
    for (author in authors) {
        if (!existingAuthors.add(author.id)) continue
        comments.put(JSONObject().apply {
            put("id", UUID.randomUUID().toString())
            put("author", author.id)
            put("name", author.name)
            put("text", text)
            put("time", timeMillis)
        })
    }
    if (comments.length() > 0) post.put("comments", comments)
}
