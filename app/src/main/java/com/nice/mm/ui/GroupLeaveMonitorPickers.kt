package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nice.mm.SettingsModel
import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol as F
import com.nice.mm.runtime.config.ReceiverTransport
import android.os.Bundle
import android.os.ResultReceiver
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout

/** Reuses the existing bounded contact directory and avatar loader; no new host query path. */
@Composable
internal fun MonitorGroupPicker(
    model: SettingsModel,
    title: String,
    original: String,
    validSelection: (String) -> Boolean,
    dismiss: () -> Unit,
    save: (Map<String, String>) -> Boolean,
) {
    var selected by rememberSaveable(title) { mutableStateOf(ArrayList(monitorIds(original).distinct())) }
    var query by rememberSaveable(title) { mutableStateOf("") }
    DisposableEffect(model) {
        model.loadPaymentContacts()
        onDispose { model.cancelPaymentContacts() }
    }
    val contacts = remember(model.paymentContactsVersion, query) {
        model.paymentContacts.filter { it.group && it.id.length <= 256 && it.matchesSearch(query.trim()) }
    }
    val names = remember(model.paymentContactsVersion) { model.paymentContacts.associate { it.id to it.name } }
    val encoded = selected.joinToString("|")
    val valid = validSelection(encoded)
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(query, { if (it.length <= 128) query = it }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("搜索群名称或群 ID") })
                if (model.paymentContactsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (model.paymentContactsStatus.isNotEmpty()) Text(model.paymentContactsStatus,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (model.paymentContactsError.isNotEmpty()) Text(model.paymentContactsError, color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("已选 ${selected.size} 个群", Modifier.weight(1f))
                    TextButton(onClick = { model.loadPaymentContacts(true) }, enabled = !model.paymentContactsLoading) { Text("刷新") }
                    TextButton(onClick = {
                        val ids = contacts.map { it.id }
                        selected = ArrayList(if (ids.all { it in selected }) selected - ids.toSet() else (selected + ids).distinct())
                    }, enabled = contacts.isNotEmpty() && !model.busy) { Text("全选／取消") }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(contacts, key = { it.id }) { contact ->
                        val checked = contact.id in selected
                        fun toggle() { selected = ArrayList(if (checked) selected - contact.id else selected + contact.id) }
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .clickable(enabled = !model.busy, role = Role.Checkbox) { toggle() },
                            verticalAlignment = Alignment.CenterVertically) {
                            PaymentContactAvatar(model, contact)
                            Text(contact.name, Modifier.weight(1f).padding(end = 12.dp))
                            Checkbox(checked = checked, onCheckedChange = null, enabled = !model.busy)
                        }
                    }
                    if (contacts.isEmpty() && !model.paymentContactsLoading) item {
                        Text("暂无匹配的群聊", Modifier.padding(vertical = 16.dp))
                    }
                }
                if (!valid) Text("群名单与独立覆盖合计最多 512 个群，请减少选择。", color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = dismiss, Modifier.weight(1f).heightIn(min = 52.dp)) { Text("取消") }
                    Button(onClick = {
                        val result = selected.associateWith { names[it] ?: it }
                        if (save(result)) dismiss()
                    }, enabled = valid && !model.busy && model.paymentContactsVerified,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("保存选择") }
                }
            }
        }
    }
}

private data class MonitorFavoriteChoice(
    val id: String, val title: String, val type: Int, val snippet: String,
    val tags: List<String>, val totalSize: Long, val updateTime: Long,
)
private data class MonitorFavoritePage(val account: String, val rows: List<MonitorFavoriteChoice>, val hasMore: Boolean, val cursor: String)

private fun decodeMonitorFavoritePage(data: Bundle, requestedCursor: String): MonitorFavoritePage {
    check(data.getInt("version") == F.VERSION)
    val account = data.getString("account").orEmpty()
    val cursor = data.getString("cursor").orEmpty()
    val hasMore = data.getBoolean("hasMore")
    check(account.isNotBlank() && F.validText(account, F.MAX_ACCOUNT_CHARS))
    check(F.validText(cursor, F.MAX_CURSOR_CHARS) && (!hasMore || cursor.isNotEmpty() && cursor != requestedCursor))
    @Suppress("DEPRECATION")
    val rows = data.getParcelableArrayList<Bundle>("rows") ?: error("Missing favorites page")
    check(rows.size <= F.MAX_PAGE_ITEMS)
    val seen = HashSet<String>()
    var bytes = 4096 + 2 * (account.length + cursor.length)
    val decoded = rows.map { row ->
        val id = row.getString("id").orEmpty()
        val title = row.getString("title").orEmpty()
        val snippet = row.getString("snippet").orEmpty()
        val type = row.getInt("type")
        val tags = row.getStringArrayList("tags").orEmpty()
        val totalSize = row.getLong("totalSize")
        val updateTime = row.getLong("updateTime")
        check(tags.size <= F.MAX_TAGS && tags.all { F.validText(it, F.MAX_TAG_CHARS) })
        check(totalSize >= 0L && updateTime >= 0L)
        check(id.matches(Regex("[0-9]{1,19}")) && (id.toLongOrNull() ?: 0L) > 0L && seen.add(id))
        check(F.validText(title, F.MAX_TITLE_CHARS) && F.validText(snippet, F.MAX_SNIPPET_CHARS) && F.validType(type))
        bytes += F.rowBytes(id, title, snippet, tags)
        check(bytes <= F.MAX_PAGE_BYTES)
        MonitorFavoriteChoice(id, title.ifBlank { "收藏 $id" }, type, snippet, tags, totalSize, updateTime)
    }
    return MonitorFavoritePage(account, decoded, hasMore, cursor)
}

/** Cancellation closes the local continuation, so an older page or closed dialog cannot publish. */
private suspend fun requestMonitorFavoritePage(model: SettingsModel, account: String, cursor: String, type: Int, search: String): Pair<Int, Bundle?> =
    withTimeout(15000) {
        suspendCancellableCoroutine { continuation ->
            val reply = object : ResultReceiver(null) {
                override fun onReceiveResult(code: Int, data: Bundle?) {
                    if (continuation.isActive) continuation.resume(code to data)
                }
            }
            val request = Bundle().apply {
                putInt("version", F.VERSION)
                putString("account", account)
                putString("cursor", cursor)
                putInt("type", type)
                putString("search", search)
                putParcelable("reply", ReceiverTransport.remote(reply))
            }
            if (!model.requestGroupLeaveFavorites(request) && continuation.isActive) continuation.resume(F.FAILED to null)
        }
    }

@Composable
internal fun MonitorFavoritePicker(model: SettingsModel, title: String, original: String, dismiss: () -> Unit, save: (String) -> Boolean) {
    var selected by rememberSaveable(title) { mutableStateOf(ArrayList(monitorIds(original))) }
    var query by rememberSaveable(title) { mutableStateOf("") }
    var type by rememberSaveable(title) { mutableStateOf(F.TYPE_ALL) }
    var cursor by rememberSaveable(title) { mutableStateOf("") }
    var history by rememberSaveable(title) { mutableStateOf(arrayListOf<String>()) }
    var account by rememberSaveable(title) { mutableStateOf("") }
    var rows by remember { mutableStateOf(emptyList<MonitorFavoriteChoice>()) }
    var nextCursor by remember { mutableStateOf("") }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var committing by remember { mutableStateOf(false) }
    var verified by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var accountWarning by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }
    var generation by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val media = rememberMonitorFavoriteMedia(model, account, refresh)
    val context = androidx.compose.ui.platform.LocalContext.current
    val dateFormat = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
    val types = listOf(F.TYPE_ALL, 1, 2, 3, 4, 5, 8, F.TYPE_OTHER)
    val labels = listOf("全部", "文字", "图片", "语音", "视频", "链接", "文件", "其他")
    fun resetPage() { cursor = ""; history = arrayListOf() }
    fun accountChanged() {
        selected = arrayListOf()
        account = ""
        rows = emptyList()
        nextCursor = ""
        hasMore = false
        verified = false
        accountWarning = "微信账号已变化，已清空本次选择。请刷新后重新选择。"
    }
    LaunchedEffect(query, type, cursor, refresh) {
        val request = ++generation
        loading = true
        verified = false
        error = ""
        try {
            if (query.isNotEmpty()) delay(250)
            val expected = account
            val (code, data) = requestMonitorFavoritePage(model, expected, cursor, type, query)
            when (code) {
                F.ACCOUNT_CHANGED -> accountChanged()
                F.BUSY -> error = "收藏列表正在读取，请稍后刷新。"
                F.OK -> {
                    val page = decodeMonitorFavoritePage(data ?: error("Missing favorites response"), cursor)
                    if (expected.isNotEmpty() && page.account != expected) accountChanged()
                    else {
                        account = page.account
                        rows = page.rows
                        nextCursor = page.cursor
                        hasMore = page.hasMore
                        verified = true
                    }
                }
                else -> error = data?.getString("reason")?.takeIf { F.validText(it, 256) && it.isNotBlank() }
                    ?: "读取收藏失败，请从微信重新进入 Nice 后重试。"
            }
        } catch (_: TimeoutCancellationException) {
            error = "读取收藏超时，请刷新重试。"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "收藏列表返回无效，请刷新重试。"
        } finally { if (generation == request) loading = false }
    }
    val selectionValid = selected.size <= 64 && selected.all { it.matches(Regex("[0-9]+")) && (it.toLongOrNull() ?: 0L) > 0L }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("选择$title", style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(query, { next ->
                    if (F.validText(next, F.MAX_SEARCH_CHARS)) { query = next; resetPage() }
                }, Modifier.fillMaxWidth(), enabled = !committing, singleLine = true, label = { Text("搜索标题、来源、标签或 ID") })
                PaymentChoiceRow("类型", types.indexOf(type).coerceAtLeast(0), labels, !committing) { type = types[it]; resetPage() }
                if (loading || committing) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (accountWarning.isNotEmpty()) Text(accountWarning, color = MaterialTheme.colorScheme.error)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("已选 ${selected.size} / 64 项", Modifier.weight(1f))
                    TextButton(onClick = { selected = arrayListOf() }, enabled = !committing && !model.busy) { Text("清空选择") }
                    TextButton(onClick = { resetPage(); refresh++ }, enabled = !committing && !loading) { Text("刷新") }
                    val pageSelected = rows.isNotEmpty() && rows.all { it.id in selected }
                    TextButton(onClick = {
                        val next = monitorToggleFavoritePage(selected, rows.map { it.id })
                        if (next == null) error = "最多选择 64 项收藏，已保留原选择。"
                        else { selected = ArrayList(next); error = "" }
                    }, enabled = rows.isNotEmpty() && verified && !loading && !committing && !model.busy) {
                        Text(if (pageSelected) "取消本页" else "选择本页")
                    }
                }
                if (media == null && account.isNotEmpty()) Text("媒体预览暂不可用，请刷新重试。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(rows, key = { it.id }) { item ->
                        val checked = monitorFavoriteChecked(selected, item.id)
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(
                            enabled = verified && !loading && !committing && !model.busy, role = Role.Checkbox,
                        ) {
                            val next = monitorToggleFavorite(selected, item.id)
                            if (next == null) error = "最多选择 64 项收藏，已保留原选择。"
                            else { selected = ArrayList(next); error = "" }
                        }, verticalAlignment = Alignment.CenterVertically) {
                            MonitorFavoriteMedia(media, item.id, item.type, verified && !loading && !committing && !model.busy)
                            Column(Modifier.weight(1f).padding(vertical = 8.dp, horizontal = 4.dp)) {
                                Text(item.title, maxLines = 2)
                                if (item.snippet.isNotBlank()) Text(item.snippet, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                if (item.tags.isNotEmpty()) Text(item.tags.joinToString(" · ") { "#$it" },
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2)
                                val details = listOfNotNull(
                                    item.totalSize.takeIf { it > 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) },
                                    item.updateTime.takeIf { it > 0 }?.let { dateFormat.format(java.util.Date(it)) },
                                ).joinToString(" · ")
                                if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Checkbox(checked = checked, onCheckedChange = null, enabled = verified && !loading && !committing && !model.busy)
                        }
                    }
                    if (rows.isEmpty() && !loading) item {
                        Text(if (hasMore) "当前页没有匹配项，可继续下一页。" else "暂无匹配收藏。", Modifier.padding(vertical = 16.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { resetPage(); refresh++ }, enabled = !loading && !committing) { Text("首页") }
                    TextButton(onClick = {
                        cursor = history.last(); history = ArrayList(history.dropLast(1))
                    }, enabled = history.isNotEmpty() && !loading && !committing && verified) { Text("上一页") }
                    TextButton(onClick = {
                        history = ArrayList((history + cursor).takeLast(30))
                        cursor = nextCursor
                    }, enabled = hasMore && !loading && !committing && verified) { Text("下一页") }
                }
                if (!selectionValid) Text("收藏 ID 无效或超过 64 项，请清空后重新选择。", color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = dismiss, Modifier.weight(1f).heightIn(min = 52.dp)) { Text("取消") }
                    Button(onClick = {
                        val expected = account
                        val selectedIds = selected.toList()
                        committing = true
                        scope.launch {
                            try {
                                val (code, data) = requestMonitorFavoritePage(model, expected, "", F.TYPE_ALL, "")
                                if (code == F.ACCOUNT_CHANGED) accountChanged()
                                else if (code == F.OK && data != null) {
                                    val page = decodeMonitorFavoritePage(data, "")
                                    if (page.account != expected) accountChanged()
                                    else if (save(selectedIds.joinToString("|"))) dismiss()
                                } else error = "暂时无法核对当前账号，请刷新后重试。"
                            } catch (_: TimeoutCancellationException) { error = "核对账号超时，请重试。" }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { error = "核对账号失败，已保留选择。" }
                            finally { committing = false }
                        }
                    }, enabled = selectionValid && verified && !loading && !committing && !model.busy && account.isNotEmpty(),
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("保存选择") }
                }
            }
        }
    }
}
