package com.nice.mm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoRedPacketSettings

@Composable
internal fun PaymentContactPicker(model: SettingsModel, source: String, dismiss: () -> Unit, modifier: Modifier) {
    val key = AutoRedPacketSettings.BY_SOURCE_KEY.getValue(source)
    val original = (model.configuration[key.id()] as? String).orEmpty()
    PaymentContactSelection(model, source, original, dismiss, modifier) {
        model.savePaymentSettings(mapOf(source to it))
        dismiss()
    }
}
@Composable
internal fun PaymentContactSelection(model: SettingsModel, source: String, original: String,
    dismiss: () -> Unit, modifier: Modifier = Modifier, title: String? = null, selectionKey: com.nice.mm.core.config.SettingKey<String>? = null, save: (String) -> Unit) {
    val key = selectionKey ?: AutoRedPacketSettings.BY_SOURCE_KEY[source]
        ?: com.nice.mm.core.feature.AutoTransferSettings.BY_SOURCE_KEY.getValue(source)
    var selected by rememberSaveable(source) { mutableStateOf(original.split('|').map(String::trim).filter(String::isNotEmpty).distinct()) }
    var category by rememberSaveable(source) { mutableStateOf(0) }
    var query by rememberSaveable(source) { mutableStateOf("") }
    DisposableEffect(model, source) {
        model.loadPaymentContacts()
        onDispose { model.cancelPaymentContacts() }
    }
    val initialSelected = remember(source) { original.split('|').map(String::trim).filter(String::isNotEmpty).toHashSet() }
    val visible = remember(model.paymentContactsVersion, category, query, initialSelected) {
        val search = query.trim()
        val contacts = model.paymentContacts
        val filtered = if (category == 0 && search.isEmpty()) contacts else contacts.filter { contact ->
            (category == 0 || (category == 1 && !contact.group) || (category == 2 && contact.group)) &&
                (search.isEmpty() || contact.name.contains(search, true) || contact.id.contains(search, true))
        }
        filtered.let { rows ->
            if (initialSelected.isEmpty()) rows else {
                val (pinned, remaining) = rows.partition { it.id in initialSelected }
                pinned + remaining
            }
        }
    }
    val selectedIds = remember(selected) { selected.toHashSet() }
    val encoded = remember(selected) { selected.joinToString("|") }
    val valid = key.accepts(encoded)
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(title ?: if (source.endsWith("whitelist")) "白名单" else "黑名单", style = MaterialTheme.typography.titleLarge)
        TabRow(selectedTabIndex = category) {
            listOf("全部", "好友", "群聊").forEachIndexed { index, label ->
                Tab(selected = category == index, onClick = { category = index }, text = { Text(label) })
            }
        }
        OutlinedTextField(value = query, onValueChange = { query = it.take(128) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true,
            placeholder = { Text("搜索昵称或群名称") })
        if (model.paymentContactsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (model.paymentContactsStatus.isNotEmpty()) {
            Text(model.paymentContactsStatus, style = MaterialTheme.typography.bodySmall)
        }
        if (model.paymentContactsError.isNotEmpty()) {
            Text(model.paymentContactsError, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { model.loadPaymentContacts(true) }) { Text("重试") }
        }
        TextButton(onClick = {
            val ids = visible.map { it.id }
            selected = if (ids.all { it in selectedIds }) selected - ids.toSet() else (selected + ids).distinct()
        }, enabled = visible.isNotEmpty()) { Text("全选／取消当前筛选") }
        TextButton(onClick = { model.loadPaymentContacts(true) }, enabled = !model.paymentContactsLoading) { Text("刷新") }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(visible, key = { it.id }) { contact ->
                val checked = contact.id in selectedIds
                fun toggle() { selected = if (checked) selected - contact.id else selected + contact.id }
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .clickable(role = Role.Checkbox) { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                    PaymentContactAvatar(model, contact)
                    Text(contact.name, modifier = Modifier.weight(1f).padding(end = 12.dp))
                    RadioButton(selected = checked, onClick = { toggle() })
                }
            }
            if (visible.isEmpty() && !model.paymentContactsLoading && model.paymentContactsError.isEmpty()) {
                item { Text("暂无匹配项", modifier = Modifier.padding(vertical = 16.dp)) }
            }
        }
        if (!valid) Text("所选名单超出容量，请减少选择", color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NiceDialogButton(onClick = dismiss, secondary = true, modifier = Modifier.weight(1f)) { Text("取消") }
            NiceDialogButton(enabled = valid && !model.busy && model.paymentContactsVerified, modifier = Modifier.weight(1f), onClick = {
                save(encoded)
            }) { Text("保存") }
        }
    }
}