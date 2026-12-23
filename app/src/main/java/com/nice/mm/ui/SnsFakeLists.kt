package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.contacts.PaymentContact
import com.nice.mm.core.feature.SnsFakeSettings as S
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SnsCommentPool(model: SettingsModel, navigate: (String) -> Unit, modifier: Modifier) {
    val raw = model.value(S.COMMENT_CONTENTS)
    val contents = remember(raw) { snsStrings(raw) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var draft by remember { mutableStateOf("") }
    var baseline by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    fun save(next: List<String>): Boolean {
        val encoded = snsEncode(next)
        if (!S.COMMENT_CONTENTS.accepts(encoded)) { error = "评论池已超过存储容量，请减少内容。"; return false }
        model.update(S.COMMENT_CONTENTS, encoded)
        error = ""
        return true
    }
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("评论池", style = MaterialTheme.typography.headlineSmall)
        Text("每条最多 1000 字；随机评论为每位选中的人独立抽取。")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { navigate(S.COMMENT_ROUTE) }) { Text("返回") }
            Button(enabled = !model.busy && contents != null, onClick = { editing = -1; draft = ""; baseline = raw }) { Text("添加评论") }
        }
        if (contents == null) Text("评论池格式无效，请返回恢复默认后重试。", color = MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(contents.orEmpty().size) { index ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("评论 ${index + 1}", style = MaterialTheme.typography.titleMedium)
                        Text(contents!![index])
                        Row {
                            TextButton(enabled = !model.busy, onClick = { editing = index; draft = contents[index]; baseline = raw }) { Text("编辑") }
                            TextButton(enabled = !model.busy, onClick = { save(contents.filterIndexed { i, _ -> i != index }) }) { Text("删除") }
                        }
                    }
                }
            }
            if (contents?.isEmpty() == true) item { Text("暂无评论，随机评论时将使用手动输入。") }
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    }
    if (editing != null) NiceAlertDialog(purpose = DialogPurpose.Edit, onDismissRequest = { editing = null }, title = { Text("编辑评论") },
        text = { Column {
            OutlinedTextField(value = draft, onValueChange = { if (it.length <= 1000) draft = it },
                minLines = 3, maxLines = 8, label = { Text("评论内容") }, supportingText = { Text("${draft.length}/1000") })
            if (baseline != raw) Text("评论池已变化，请取消后重新编辑。", color = MaterialTheme.colorScheme.error)
        } }, confirmButton = { NiceDialogButton(enabled = !model.busy && draft.isNotBlank() && baseline == raw, onClick = {
            val index = editing ?: return@NiceDialogButton
            val next = contents?.toMutableList() ?: return@NiceDialogButton
            if (index == -1) next.add(draft) else next[index] = draft
            if (save(next)) editing = null
        }) { Text("保存") } }, dismissButton = { NiceDialogButton(secondary = true, onClick = { editing = null }) { Text("取消") } })
}

@Composable
internal fun SnsExcludedContacts(model: SettingsModel, navigate: (String) -> Unit, modifier: Modifier) {
    val original = remember { model.value(S.LIKE_EXCLUDED_IDS) }
    val initial = remember { snsStrings(original) }
    var selected by remember { mutableStateOf(initial.orEmpty().toSet()) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val account = remember(model.paymentContactsVersion) { model.paymentContactsAccount }
    DisposableEffect(model) { model.loadPaymentContacts(); onDispose { model.cancelPaymentContacts() } }
    val rows by produceState<List<PaymentContact>?>(null, model.paymentContactsVersion, query) {
        val source = model.paymentContacts
        val search = query.trim()
        value = withContext(Dispatchers.Default) {
            val friends = source.filter { !it.group }
            val known = friends.mapTo(HashSet()) { it.id }
            (friends + initial.orEmpty().filter { it !in known }.map { PaymentContact(it, it) })
                .filter { search.isEmpty() || it.name.contains(search, true) || it.id.contains(search, true) }
                .sortedByDescending { it.id in initial.orEmpty() }
        }
    }
    val encoded = remember(selected) { snsEncode(selected) }
    val valid = S.LIKE_EXCLUDED_IDS.accepts(encoded)
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("排除名单", style = MaterialTheme.typography.headlineSmall)
        Text("此页选择普通好友；目录暂缺的已选 ID 仍保留。仅影响随机和自动勾选。")
        OutlinedTextField(value = query, onValueChange = { query = it.take(128) }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("搜索昵称或 ID") })
        Text("已选 ${selected.size} 人")
        if (model.paymentContactsLoading || rows == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (model.paymentContactsStatus.isNotEmpty()) Text(model.paymentContactsStatus)
        if (model.paymentContactsError.isNotEmpty()) Text(model.paymentContactsError, color = MaterialTheme.colorScheme.error)
        Row {
            TextButton(enabled = !model.paymentContactsLoading, onClick = { model.loadPaymentContacts(true) }) { Text("刷新") }
            TextButton(enabled = !model.busy, onClick = { selected = emptySet() }) { Text("清空选择") }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(rows.orEmpty(), key = { it.id }) { contact ->
                val checked = contact.id in selected
                fun toggle() { selected = if (checked) selected - contact.id else selected + contact.id }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = !model.busy) { toggle() },
                    verticalAlignment = Alignment.CenterVertically) {
                    PaymentContactAvatar(model, contact)
                    Column(Modifier.weight(1f)) { Text(contact.name); Text(contact.id, style = MaterialTheme.typography.bodySmall) }
                    Checkbox(checked, onCheckedChange = { toggle() }, enabled = !model.busy)
                }
            }
            if (rows?.isEmpty() == true) item { Text("暂无匹配好友") }
        }
        if (!valid) Text("名单超出存储容量，请减少选择。", color = MaterialTheme.colorScheme.error)
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { navigate(S.LIKE_ROUTE) }, modifier = Modifier.weight(1f)) { Text("取消") }
            Button(enabled = initial != null && valid && !model.busy && model.paymentContactsVerified,
                modifier = Modifier.weight(1f), onClick = {
                    if (account.isNotEmpty() && account != model.paymentContactsAccount) error = "账户已变化，请返回后重新打开名单。"
                    else if (model.value(S.LIKE_EXCLUDED_IDS) != original) error = "名单已更新，请返回后重新打开。"
                    else { model.update(S.LIKE_EXCLUDED_IDS, encoded); navigate(S.LIKE_ROUTE) }
                }) { Text("保存") }
        }
    }
}
