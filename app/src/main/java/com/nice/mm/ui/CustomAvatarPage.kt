package com.nice.mm.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.CustomFriendAvatarSettings as S

/** Pure navigation: no persisted selection, files, Activity references, or category enable switch. */
internal object CustomAvatarNavigation {
    const val GROUP_TITLE = "头像扩展"
    const val CONTACTS_ROUTE = S.ROUTE + "/contacts"
    private const val EDIT_PREFIX = S.ROUTE + "/edit/"
    private const val CONTACTS_PREFIX = CONTACTS_ROUTE + "/"
    fun contactsRoute(id: String?): String = if (id == null) CONTACTS_ROUTE else CONTACTS_PREFIX + Uri.encode(id)
    fun isContactPicker(route: String?): Boolean = route == CONTACTS_ROUTE || route?.startsWith(CONTACTS_PREFIX) == true
    fun contactId(route: String): String? = if (route.startsWith(CONTACTS_PREFIX)) decodedId(route.removePrefix(CONTACTS_PREFIX)) else null
    fun owns(route: String?): Boolean = route == S.GROUP_ROUTE || route == S.ROUTE ||
        route?.startsWith(S.ROUTE + "/") == true
    fun editRoute(id: String): String {
        require(S.validId(id))
        return EDIT_PREFIX + Uri.encode(id)
    }
    fun editId(route: String): String? {
        if (!route.startsWith(EDIT_PREFIX)) return null
        return decodedId(route.removePrefix(EDIT_PREFIX))
    }
    private fun decodedId(encoded: String): String? {
        val id = Uri.decode(encoded)
        return id.takeIf { S.validId(it) && Uri.encode(it) == encoded }
    }
    fun parent(route: String?): String? = when {
        isContactPicker(route) -> route?.let(::contactId)?.let(::editRoute) ?: S.ROUTE
        route?.startsWith(EDIT_PREFIX) == true -> S.ROUTE
        route == S.ROUTE -> S.GROUP_ROUTE
        else -> null
    }
}

/** The surrounding Page owns scrolling. All secondary/tertiary controls inherit Nice's theme. */
@Composable
internal fun CustomAvatarPage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    if (route == S.GROUP_ROUTE) {
        Text(CustomAvatarNavigation.GROUP_TITLE, style = MaterialTheme.typography.headlineSmall)
        OutlinedCard(onClick = { navigate(S.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(S.TITLE, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium)
                Switch(checked = model.value(S.ENABLED), enabled = !model.busy,
                    onCheckedChange = { model.update(S.ENABLED, it) })
            }
        }
        OutlinedCard(onClick = { navigate(com.nice.mm.core.feature.RoundAvatarSettings.ROUTE) }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(com.nice.mm.core.feature.RoundAvatarSettings.TITLE, Modifier.weight(1f).padding(end = 12.dp),
                    style = MaterialTheme.typography.titleMedium)
                Switch(checked = model.value(com.nice.mm.core.feature.RoundAvatarSettings.ENABLED), enabled = !model.busy,
                    onCheckedChange = { model.update(com.nice.mm.core.feature.RoundAvatarSettings.ENABLED, it) })
            }
        }
        return
    }
    val id = CustomAvatarNavigation.editId(route)
    if (route != S.ROUTE && id == null) {
        Text("头像入口无效，未读取或修改任何头像。", color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { navigate(S.ROUTE) }) { Text("返回自定义头像") }
        return
    }
    val entries = remember(model.value(S.ENTRIES)) { S.entries(model.value(S.ENTRIES)) }
    val contacts = remember(model.paymentContactsVersion) { model.paymentContacts.associateBy { it.id } }
    DisposableEffect(model) {
        model.loadPaymentContacts()
        onDispose { model.cancelPaymentContacts() }
    }
    Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
    PaymentSwitchRow("启用自定义头像", model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
    Text("仅修改本机显示，不会更改微信中的原头像。", style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!model.value(S.ENABLED)) return
    OutlinedButton(onClick = { navigate(CustomAvatarNavigation.contactsRoute(id)) },
        modifier = Modifier.fillMaxWidth(), enabled = !model.busy) { Text("选择好友或群聊") }
    if (id != null) {
        val label = contacts[id]?.name?.ifBlank { id } ?: id
        CustomAvatarEditor(model, id, label, entries[id].orEmpty())
    }
    Text("应用范围", style = MaterialTheme.typography.titleMedium)
    listOf(S.CHAT to "聊天消息", S.CONVERSATION to "会话列表", S.CONTACTS to "通讯录",
        S.PROFILE to "资料页", S.MOMENTS to "朋友圈", S.OTHER_UI to "其他微信界面",
        S.DESKTOP_SHORTCUT to "桌面快捷方式", S.NOTIFICATIONS to "消息通知",
        S.MOMENTS_NOTIFICATIONS to "朋友圈通知").forEach { (key, label) ->
        PaymentSwitchRow(label, model.value(key), !model.busy) { model.update(key, it) }
    }
    Text("消息通知替换微信原生通知中可识别的好友或群聊头像。朋友圈通知开关保留头像使用偏好；本功能不主动生成朋友圈通知，不提供来源项目的独立通知功能。",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("快捷入口", style = MaterialTheme.typography.titleMedium)
    PaymentSwitchRow("会话列表长按菜单", model.value(S.CONVERSATION_MENU), !model.busy) {
        model.update(S.CONVERSATION_MENU, it)
    }
    Text("长按好友或群聊会话可进入头像设置。", style = MaterialTheme.typography.bodySmall)
    Text("已设置头像（${entries.size}/${S.MAX_AVATARS}）", style = MaterialTheme.typography.titleMedium)
    Text("图片按原逻辑采样后中心裁成正方形 PNG，最长边1024像素；随统一配置备份。达到128项时拒绝新增，不截断已有配置。",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // Finite viewport prevents both infinite-height nesting and eagerly queuing all 128 previews.
    val configuredRows = remember(entries) { entries.entries.toList() }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(configuredRows, key = { it.key }) { (configuredId, reference) ->
            OutlinedCard(onClick = { navigate(CustomAvatarNavigation.editRoute(configuredId)) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CustomAvatarPreview(model, reference)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(contacts[configuredId]?.name?.ifBlank { configuredId } ?: configuredId,
                            style = MaterialTheme.typography.titleMedium)
                        Text("点击更换或恢复微信头像", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomAvatarEditor(model: SettingsModel, id: String, label: String, reference: String) {
    // Route keys recreate the launcher when changing recipients. A result never targets the new recipient.
    key(id) {
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) model.importCustomAvatar(id, uri)
        }
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(id, style = MaterialTheme.typography.bodySmall)
                CustomAvatarPreview(model, reference)
                TextButton(onClick = { picker.launch(arrayOf("image/*")) }, enabled = !model.busy) {
                    Text(if (reference.isEmpty()) "设置头像" else "更换头像")
                }
                TextButton(onClick = { model.restoreCustomAvatar(id) }, enabled = !model.busy && reference.isNotEmpty()) {
                    Text("恢复微信头像")
                }
            }
        }
    }
}

@Composable
private fun CustomAvatarPreview(model: SettingsModel, reference: String) {
    var image by remember(reference) { mutableStateOf<Bitmap?>(null) }
    // Contact-account changes invalidate the shared avatar queue/generation; restart cancelled previews.
    DisposableEffect(model, model.paymentContactsAccount, reference) {
        val cancel = model.loadCustomAvatar(reference) { image = it }
        onDispose { cancel() }
    }
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        image?.let { Image(it.asImageBitmap(), contentDescription = "自定义头像", modifier = Modifier.fillMaxSize()) }
            ?: Text(if (reference.isEmpty()) "未设置" else "头像", style = MaterialTheme.typography.bodySmall)
    }
}

/** Full-height single-selection page; reuses the shared cached contact directory and avatar loader. */
@Composable
internal fun CustomAvatarContactPicker(model: SettingsModel, route: String, navigate: (String) -> Unit, modifier: Modifier) {
    val original = CustomAvatarNavigation.contactId(route)
    var selected by rememberSaveable(route) { mutableStateOf(original.orEmpty()) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(0) }
    DisposableEffect(model) {
        model.loadPaymentContacts()
        onDispose { model.cancelPaymentContacts() }
    }
    val visible = remember(model.paymentContactsVersion, category, query) {
        val search = query.trim()
        model.paymentContacts.filter { contact ->
            S.validId(contact.id) && (category == 0 || category == 1 && !contact.group || category == 2 && contact.group) &&
                (search.isEmpty() || contact.name.contains(search, true) || contact.id.contains(search, true))
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("选择好友或群聊", style = MaterialTheme.typography.titleLarge)
        TabRow(selectedTabIndex = category) {
            listOf("全部", "好友", "群聊").forEachIndexed { index, title ->
                Tab(selected = category == index, onClick = { category = index }, text = { Text(title) })
            }
        }
        OutlinedTextField(value = query, onValueChange = { query = it.take(128) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), placeholder = { Text("搜索昵称或群名称") })
        if (model.paymentContactsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (model.paymentContactsStatus.isNotEmpty()) Text(model.paymentContactsStatus, style = MaterialTheme.typography.bodySmall)
        if (model.paymentContactsError.isNotEmpty()) Text(model.paymentContactsError, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { model.loadPaymentContacts(true) }, enabled = !model.paymentContactsLoading) { Text("刷新") }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(visible, key = { it.id }) { contact ->
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .clickable(role = Role.RadioButton) { selected = contact.id }, verticalAlignment = Alignment.CenterVertically) {
                    PaymentContactAvatar(model, contact)
                    Text(contact.name, Modifier.weight(1f).padding(end = 12.dp))
                    RadioButton(selected = selected == contact.id, onClick = { selected = contact.id })
                }
            }
            if (visible.isEmpty() && !model.paymentContactsLoading) item { Text("暂无匹配项", Modifier.padding(vertical = 16.dp)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { navigate(original?.let(CustomAvatarNavigation::editRoute) ?: S.ROUTE) }, modifier = Modifier.weight(1f)) { Text("取消") }
            Button(onClick = { navigate(CustomAvatarNavigation.editRoute(selected)) }, modifier = Modifier.weight(1f),
                enabled = !model.busy && model.paymentContactsVerified && S.validId(selected) &&
                    model.paymentContacts.any { it.id == selected }) { Text("确定") }
        }
    }
}
