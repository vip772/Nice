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
