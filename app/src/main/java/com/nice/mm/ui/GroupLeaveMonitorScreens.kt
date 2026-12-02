package com.nice.mm.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.GroupLeaveMonitorSettings as S
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Settings stay inside the existing outer Page; bounded picker dialogs own their own lists. */
@Composable
internal fun GroupLeaveMonitorPage(model: SettingsModel, route: String, navigate: (String) -> Unit) {
    when {
        route == "${S.ROUTE}/groups" -> GroupLeaveGroups(model, navigate)
        route.startsWith("${S.ROUTE}/group/") -> GroupLeaveGroupEditor(model, Uri.decode(route.substringAfter("${S.ROUTE}/group/")), navigate)
        route == "${S.ROUTE}/templates" -> GroupLeaveTemplates(model, navigate)
        route.startsWith("${S.ROUTE}/template/") -> GroupLeaveTemplateEditor(model, Uri.decode(route.substringAfter("${S.ROUTE}/template/")), navigate)
        else -> GroupLeaveMonitorHome(model, navigate)
    }
}

@Composable
private fun GroupLeaveMonitorHome(model: SettingsModel, navigate: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        Text("退群通知、邀请详情和进退群回复分别启用；三个总开关默认关闭。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        MonitorSwitchRow("启用退群通知", model.value(S.ENABLED), !model.busy) { model.update(S.ENABLED, it) }
        MonitorSwitchRow("启用邀请详情通知", model.value(S.INVITE_DETAIL_ENABLE), !model.busy) { model.update(S.INVITE_DETAIL_ENABLE, it) }
        MonitorSwitchRow("启用进退群回复", model.value(S.REPLY_ENABLE), !model.busy) { model.update(S.REPLY_ENABLE, it) }
        DetailCard("通知") {
            MonitorText(model, S.LEAVE_NOTICE_TEXT, "退群通知文案", 32768)
            PaymentChoiceRow("通知范围", if (model.value(S.NOTICE_SCOPE) == "specific") 1 else 0,
                listOf("全部群聊", "指定群聊"), !model.busy) {
                if (!model.busy) model.update(S.NOTICE_SCOPE, if (it == 1) "specific" else "all")
            }
            MonitorGroupListRow(model, S.NOTICE_GROUPS, "选择通知群")
            MonitorText(model, S.WXID_COLOR, "微信 ID 颜色", 64)
            MonitorText(model, S.INVITE_NOTICE_TEXT, "邀请详情文案", 32768)
        }
        DetailCard("回复范围") {
            MonitorSwitchRow("回复新成员入群", model.value(S.JOIN_REPLY_ENABLE), !model.busy) { model.update(S.JOIN_REPLY_ENABLE, it) }
            MonitorSwitchRow("回复成员退群", model.value(S.LEFT_REPLY_ENABLE), !model.busy) { model.update(S.LEFT_REPLY_ENABLE, it) }
            MonitorGroupListRow(model, S.LISTEN_GROUPS, "选择回复监听群")
            MonitorGroupListRow(model, S.JOIN_DISABLED_GROUPS, "禁用入群回复的群")
            MonitorGroupListRow(model, S.LEFT_DISABLED_GROUPS, "禁用退群回复的群")
            MonitorInt(model, S.DELAY_SECONDS, "整体延迟（秒）", 0, 600)
            OutlinedButton(onClick = { navigate("${S.ROUTE}/groups") }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("管理监控群") }
            OutlinedButton(onClick = { navigate("${S.ROUTE}/templates") }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("管理回复模板") }
        }
        DetailCard("全局回复内容") { GlobalReplyControls(model) }
    }
}

@Composable
private fun MonitorGroupListRow(model: SettingsModel, key: SettingKey<String>, title: String) {
    var show by rememberSaveable(key.id()) { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text("$title · 已选 ${monitorIds(model.value(key)).size} 个群")
    }
    if (show) MonitorGroupPicker(model, title, model.value(key), validSelection = { selected ->
        key.accepts(selected) && monitorGroupUnion(model.configuration + (key.id() to selected)).size <= 512
    }, dismiss = { show = false }) { groups ->
        saveMonitorPatch(model, mapOf(key to groups.keys.joinToString("|")))
    }
}

@Composable
private fun GroupLeaveGroups(model: SettingsModel, navigate: (String) -> Unit) {
    val groups = remember(model.configuration) { monitorGroupUnion(model.configuration).sorted() }
    val names = remember(model.paymentContactsVersion) { model.paymentContacts.associate { it.id to it.name } }
    val overrides = remember(model.value(S.GROUP_OVERRIDES)) { monitorObject(model.value(S.GROUP_OVERRIDES)).keys().asSequence().toSet() }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("监控群管理", style = MaterialTheme.typography.headlineSmall)
        Text("通知名单和回复监听名单分别设置；每个群可使用独立覆盖或回复模板。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        MonitorGroupListRow(model, S.LISTEN_GROUPS, "选择监听群")
        for (group in groups) {
            val name = names[group] ?: group
            DetailCard(name) {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    val independent = group in overrides
                    Text(if (independent) "已配置独立覆盖" else "继承全局设置", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { navigate("${S.ROUTE}/group/${Uri.encode(group)}") }, enabled = !model.busy) { Text("编辑") }
                    TextButton(onClick = { removeMonitorGroup(model, group) }, enabled = !model.busy) { Text("移除监听") }
                }
            }
        }
        if (groups.isEmpty()) Text("还没有指定群。请先选择通知群或回复监听群。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { navigate(S.ROUTE) }) { Text("返回") }
    }
}

@Composable
private fun GroupLeaveGroupEditor(model: SettingsModel, groupId: String, navigate: (String) -> Unit) {
    val target = remember(groupId) { MonitorReplyTarget(groupId, template = false) }
    var revision by rememberSaveable(groupId) { mutableStateOf(0) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("群覆盖：$groupId", style = MaterialTheme.typography.headlineSmall)
        Text("未单独设置的文案继承全局；可以为当前群绑定回复模板。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        MonitorGroupBinding(model, groupId)
        key(groupId, revision) { NestedReplyControls(model, target) }
        OutlinedButton(onClick = {
            if (!model.busy) {
                val root = monitorObject(model.value(S.GROUP_OVERRIDES))
                root.remove(groupId)
                if (saveMonitorPatch(model, mapOf(S.GROUP_OVERRIDES to root.toString()))) revision++
            }
        }, enabled = !model.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("清除独立覆盖，继承全局") }
        TextButton(onClick = { navigate("${S.ROUTE}/groups") }) { Text("返回群管理") }
    }
}

@Composable
private fun GroupLeaveTemplates(model: SettingsModel, navigate: (String) -> Unit) {
    val templates = monitorArray(model.value(S.REPLY_TEMPLATES))
    val bindings = monitorArray(model.value(S.REPLY_TEMPLATE_BINDINGS))
    var selectedTemplate by rememberSaveable { mutableStateOf("") }
    var pickGroups by rememberSaveable { mutableStateOf(false) }
    val templateItems = (0 until templates.length()).map { templates.getJSONObject(it) }
    val selectedIndex = templateItems.indexOfFirst { it.optString("id") == selectedTemplate }
    val effectiveTemplate = if (selectedIndex >= 0) selectedTemplate else ""
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("回复模板", style = MaterialTheme.typography.headlineSmall)
        Text("模板启用和事件开关优先于每群禁用列表。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = {
            if (!model.busy) {
                val id = "template-${UUID.randomUUID()}"
                val current = monitorArray(model.value(S.REPLY_TEMPLATES))
                current.put(newMonitorTemplate(id, "模板 ${current.length() + 1}", model.configuration))
                if (saveMonitorPatch(model, mapOf(S.REPLY_TEMPLATES to current.toString()))) navigate("${S.ROUTE}/template/${Uri.encode(id)}")
            }
        }, enabled = !model.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("新建模板") }
        for (item in templateItems) {
            val id = item.getString("id")
            DetailCard(item.optString("name", "未命名模板")) {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (item.optBoolean("enabled", true)) "启用" else "停用", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { navigate("${S.ROUTE}/template/${Uri.encode(id)}") }, enabled = !model.busy) { Text("编辑") }
                    TextButton(onClick = { if (!model.busy) saveMonitorPatch(model, monitorDeleteTemplate(model.configuration, id)) }, enabled = !model.busy) { Text("删除") }
                }
            }
        }
        HorizontalDivider()
        Text("批量绑定模板", style = MaterialTheme.typography.titleMedium)
        PaymentChoiceRow("模板", if (selectedIndex >= 0) selectedIndex + 1 else 0,
            listOf("请选择模板") + templateItems.map { it.optString("name", "未命名模板") }, !model.busy) { index ->
            if (!model.busy) selectedTemplate = templateItems.getOrNull(index - 1)?.optString("id").orEmpty()
        }
        OutlinedButton(onClick = { pickGroups = true }, enabled = !model.busy && effectiveTemplate.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("选择群并绑定") }
        for (index in 0 until bindings.length()) {
            val item = bindings.getJSONObject(index)
            val group = item.getString("groupId")
            val templateName = templateItems.firstOrNull { it.optString("id") == item.optString("templateId") }?.optString("name") ?: "模板已不存在"
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${item.optString("label", group)} → $templateName", Modifier.weight(1f))
                TextButton(onClick = { removeMonitorBinding(model, group) }, enabled = !model.busy) { Text("移除") }
            }
        }
        TextButton(onClick = { navigate(S.ROUTE) }) { Text("返回") }
    }
    if (pickGroups && effectiveTemplate.isNotEmpty()) MonitorGroupPicker(model, "绑定监听群", "",
        validSelection = { selected ->
            val listen = (monitorIds(model.value(S.LISTEN_GROUPS)) + monitorIds(selected)).distinct().joinToString("|")
            S.LISTEN_GROUPS.accepts(listen) && monitorGroupUnion(model.configuration + (S.LISTEN_GROUPS.id() to listen)).size <= 512
        }, dismiss = { pickGroups = false }) { selected ->
        val latest = model.configuration
        val listen = (monitorIds(model.value(S.LISTEN_GROUPS)) + selected.keys).distinct().joinToString("|")
        val encoded = runCatching { monitorBindGroups(latest, selected, effectiveTemplate) }.getOrNull() ?: return@MonitorGroupPicker false
        saveMonitorPatch(model, mapOf(S.LISTEN_GROUPS to listen, S.REPLY_TEMPLATE_BINDINGS to encoded))
    }
}

@Composable
private fun MonitorGroupBinding(model: SettingsModel, groupId: String) {
    val templates = monitorArray(model.value(S.REPLY_TEMPLATES))
    val items = (0 until templates.length()).map { templates.getJSONObject(it) }
    val bindings = monitorArray(model.value(S.REPLY_TEMPLATE_BINDINGS))
    val bound = (0 until bindings.length()).map { bindings.getJSONObject(it) }.firstOrNull { it.optString("groupId") == groupId }?.optString("templateId")
    val index = items.indexOfFirst { it.optString("id") == bound }
    PaymentChoiceRow("回复模板", if (index < 0) 0 else index + 1,
        listOf("不绑定模板") + items.map { it.optString("name", "未命名模板") }, !model.busy) { selected ->
        if (!model.busy) {
            if (selected == 0) removeMonitorBinding(model, groupId)
            else items.getOrNull(selected - 1)?.optString("id")?.let { templateId ->
                val label = model.paymentContacts.firstOrNull { it.id == groupId }?.name ?: groupId
                val encoded = runCatching { monitorBindGroups(model.configuration, mapOf(groupId to label), templateId) }.getOrNull() ?: return@let
                saveMonitorPatch(model, mapOf(S.REPLY_TEMPLATE_BINDINGS to encoded))
            }
        }
    }
}

@Composable
private fun GroupLeaveTemplateEditor(model: SettingsModel, templateId: String, navigate: (String) -> Unit) {
    val target = remember(templateId) { MonitorReplyTarget(templateId, template = true) }
    if (target.read(model.configuration) == null) {
        Text("模板已不存在。")
        TextButton(onClick = { navigate("${S.ROUTE}/templates") }) { Text("返回模板管理") }
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("编辑回复模板", style = MaterialTheme.typography.headlineSmall)
        NestedReplyControls(model, target)
        OutlinedButton(onClick = {
            if (!model.busy && saveMonitorPatch(model, monitorDeleteTemplate(model.configuration, templateId))) navigate("${S.ROUTE}/templates")
        }, enabled = !model.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("删除模板及其绑定") }
        TextButton(onClick = { navigate("${S.ROUTE}/templates") }) { Text("返回模板管理") }
    }
}

@Composable
private fun NestedReplyControls(model: SettingsModel, target: MonitorReplyTarget) {
    val obj = target.read(model.configuration) ?: return
    if (target.template) {
        for ((field, title) in listOf("enabled" to "模板启用", "joinEnabled" to "允许入群回复", "leftEnabled" to "允许退群回复")) {
            MonitorSwitchRow(title, obj.optBoolean(field, true), !model.busy) { writeReplyField(model, target, field, it) }
        }
        MonitorTextInput("${target.identity}:name", "name", obj.optString("name"), "模板名称", 4096, !model.busy,
            valid = { it.isNotBlank() }) { writeReplyField(model, target, "name", it, deferred = true) }
    }
    NestedChoice(model, target, obj, "promptType", "提示类型", listOf("global", "text", "card", "both"), listOf("继承全局", "文字", "名片", "文字+名片"), "global")
    val promptType = obj.optString("promptType", "global")
    if (promptType != "global") {
        if (promptType == "both") {
            NestedChoice(model, target, obj, "bothOrder", "文字与名片顺序", listOf("text_first", "card_first"), listOf("文字优先", "名片优先"), model.value(S.BOTH_ORDER))
        }
        for ((field, key, label) in listOf(
            Triple("joinText", S.JOIN_TEXT, "入群文字"), Triple("leftText", S.LEFT_TEXT, "退群文字"),
            Triple("joinCardTitle", S.JOIN_CARD_TITLE, "入群名片标题"), Triple("joinCardDesc", S.JOIN_CARD_DESC, "入群名片描述"),
            Triple("leftCardTitle", S.LEFT_CARD_TITLE, "退群名片标题"), Triple("leftCardDesc", S.LEFT_CARD_DESC, "退群名片描述"),
        )) {
            val max = when (key) { S.JOIN_CARD_TITLE, S.LEFT_CARD_TITLE -> 4096; S.JOIN_CARD_DESC, S.LEFT_CARD_DESC -> 8192; else -> 32768 }
            val inherited = model.value(key)
            MonitorTextInput("${target.identity}:$field", field, obj.optString(field, inherited),
                if (obj.has(field)) label else "$label（继承全局）", max, !model.busy,
                inherit = inherited, reset = { writeReplyField(model, target, field, null) }) {
                writeReplyField(model, target, field, it, deferred = true)
            }
        }
    }
    NestedChoice(model, target, obj, "mediaMode", "媒体来源", listOf("global", "custom", "none"), listOf("继承全局", "单独设置", "不发送媒体"), "global")
    if (obj.optString("mediaMode", "global") == "custom") {
        NestedChoice(model, target, obj, "mediaOrder", "媒体顺序", listOf("none", "before", "after"), listOf("不发送", "提示前", "提示后"), model.value(S.MEDIA_ORDER))
        MonitorTextInput("${target.identity}:mediaSequence", "mediaSequence", obj.optString("mediaSequence", model.value(S.MEDIA_SEQUENCE)),
            "媒体序列（最多64项，保留顺序与重复，超出拒绝不截断）", 1024, !model.busy) {
            writeReplyField(model, target, "mediaSequence", it, deferred = true)
        }
        for ((field, key) in monitorMediaKeys) {
            val label = monitorMediaLabel(field)
            val mode = monitorMediaMode(field)
            val array = obj.optJSONArray(field) ?: JSONArray()
            MonitorMediaRows(model, "${target.identity}:$field", label, mode, array,
                project = { snapshot -> target.withoutMedia(snapshot, field) }, save = { references ->
                    writeReplyField(model, target, field, JSONArray(references))
                }, remove = { index, reference ->
                    val latest = target.read(model.configuration)?.optJSONArray(field) ?: JSONArray()
                    val next = monitorRemoveMedia(latest.toString(), index, reference)
                    writeReplyField(model, target, field, monitorArray(next))
                }, clear = { writeReplyField(model, target, field, JSONArray()) })
        }
        for ((field, label) in listOf("joinFavorites" to "入群收藏", "leftFavorites" to "退群收藏")) {
            MonitorFavoriteRow(model, "${target.identity}:$field", label, obj.optString(field, "")) {
                writeReplyField(model, target, field, it)
            }
        }
    }
    NestedChoice(model, target, obj, "delayMode", "延迟来源", listOf("global", "custom"), listOf("继承全局", "自定义延迟"), "global")
    if (obj.optString("delayMode", "global") == "custom") {
        for ((field, key) in monitorDelayKeys) {
            MonitorNumberInput("${target.identity}:$field", obj.optInt(field, model.value(key)), monitorDelayLabel(field), 0, 600000, !model.busy) {
                writeReplyField(model, target, field, it, deferred = true)
            }
        }
    }
}

@Composable
private fun NestedChoice(model: SettingsModel, target: MonitorReplyTarget, obj: JSONObject, field: String, label: String,
                         values: List<String>, labels: List<String>, default: String) {
    PaymentChoiceRow(label, values.indexOf(obj.optString(field, default)).coerceAtLeast(0), labels, !model.busy) {
        writeReplyField(model, target, field, values[it])
    }
}

@Composable
private fun GlobalReplyControls(model: SettingsModel) {
    PaymentChoiceRow("提示类型", listOf("text", "card", "both").indexOf(model.value(S.PROMPT_TYPE)).coerceAtLeast(0), listOf("文字", "名片", "文字+名片"), !model.busy) {
        if (!model.busy) model.update(S.PROMPT_TYPE, listOf("text", "card", "both")[it])
    }
    PaymentChoiceRow("文字与名片顺序", if (model.value(S.BOTH_ORDER) == "card_first") 1 else 0, listOf("文字优先", "名片优先"), !model.busy) {
        if (!model.busy) model.update(S.BOTH_ORDER, if (it == 1) "card_first" else "text_first")
    }
    MonitorText(model, S.JOIN_TEXT, "入群文字", 32768)
    MonitorText(model, S.LEFT_TEXT, "退群文字", 32768)
    MonitorText(model, S.JOIN_CARD_TITLE, "入群名片标题", 4096)
    MonitorText(model, S.JOIN_CARD_DESC, "入群名片描述", 8192)
    MonitorText(model, S.LEFT_CARD_TITLE, "退群名片标题", 4096)
    MonitorText(model, S.LEFT_CARD_DESC, "退群名片描述", 8192)
    PaymentChoiceRow("媒体顺序", listOf("none", "before", "after").indexOf(model.value(S.MEDIA_ORDER)).coerceAtLeast(0), listOf("不发送", "提示前", "提示后"), !model.busy) {
        if (!model.busy) model.update(S.MEDIA_ORDER, listOf("none", "before", "after")[it])
    }
    MonitorText(model, S.MEDIA_SEQUENCE, "媒体序列（image,voice,emoji,video,file,favorite；最多64项，保留顺序与重复，超出拒绝不截断）", 1024)
    for ((field, key) in monitorMediaKeys) {
        MonitorMediaRows(model, key.id(), monitorMediaLabel(field), monitorMediaMode(field), monitorArray(model.value(key)),
            project = { snapshot -> snapshot + (key.id() to "[]") }, save = { references ->
                saveMonitorString(model, key, JSONArray(references).toString(), deferred = false)
            }, remove = { index, reference ->
                saveMonitorString(model, key, monitorRemoveMedia(model.value(key), index, reference), deferred = false)
            }, clear = { saveMonitorString(model, key, "[]", deferred = false) })
    }
    MonitorFavoriteRow(model, S.JOIN_FAVORITES.id(), "入群收藏", model.value(S.JOIN_FAVORITES)) {
        saveMonitorString(model, S.JOIN_FAVORITES, it, deferred = false)
    }
    MonitorFavoriteRow(model, S.LEFT_FAVORITES.id(), "退群收藏", model.value(S.LEFT_FAVORITES)) {
        saveMonitorString(model, S.LEFT_FAVORITES, it, deferred = false)
    }
    for ((field, key) in monitorDelayKeys) MonitorInt(model, key, monitorDelayLabel(field), 0, 600000)
}

@Composable
private fun MonitorMediaRows(model: SettingsModel, identity: String, label: String, mode: Int, array: JSONArray,
                             project: (Map<String, Any>) -> Map<String, Any>, save: (List<String>) -> Boolean,
                             remove: (Int, String) -> Boolean, clear: () -> Boolean) {
    val latestSave by rememberUpdatedState(save)
    val latestProject by rememberUpdatedState(project)
    var selecting by rememberSaveable(identity) { mutableStateOf(false) }
    var pendingDocuments by rememberSaveable(identity) { mutableStateOf(arrayListOf<Uri>()) }
    var appliedReferences by rememberSaveable(identity) { mutableStateOf("") }
    var mediaError by rememberSaveable(identity) { mutableStateOf("") }
    fun importPending() {
        if (model.busy || pendingDocuments.isEmpty()) return
        val projection = latestProject
        val applySelection = latestSave
        model.importGroupLeaveMedia(pendingDocuments.toList(), mode, project = projection) { references ->
            if (applySelection(references)) appliedReferences = JSONArray(references).toString()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { documents ->
        val expected = selecting
        selecting = false
        if (expected && documents.isNotEmpty()) {
            if (documents.size > S.MAX_MEDIA_ATTACHMENTS) mediaError = "一次最多选择 64 项文件，已保留原选择。"
            else {
                mediaError = ""
                pendingDocuments = ArrayList(documents)
                appliedReferences = ""
                importPending()
            }
        }
    }
    DetailCard(label) {
        Text("已选 ${array.length()} 项", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (mediaError.isNotEmpty()) Text(mediaError, color = MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = {
            val mime = when (mode) { 3, 6 -> "image/*"; 4 -> "audio/*"; 5 -> "video/*"; else -> "*/*" }
            selecting = true
            picker.launch(arrayOf(mime))
        }, enabled = !model.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("选择$label（可多选，替换当前选择）") }
        if (pendingDocuments.isNotEmpty() && appliedReferences != array.toString()) {
            TextButton(onClick = { importPending() }, enabled = !model.busy) { Text("重试导入所选 ${pendingDocuments.size} 项") }
        }
        for (index in 0 until array.length()) {
            val reference = array.getString(index)
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1}. ${monitorMediaFileLabel(reference)}", Modifier.weight(1f), maxLines = 1)
                TextButton(onClick = {
                    if (!model.busy && remove(index, reference)) { pendingDocuments = arrayListOf(); appliedReferences = "" }
                }, enabled = !model.busy) { Text("移除") }
            }
        }
        if (array.length() > 0 || pendingDocuments.isNotEmpty()) TextButton(onClick = {
            if (!model.busy && clear()) { pendingDocuments = arrayListOf(); appliedReferences = "" }
        }, enabled = !model.busy) { Text("清空$label") }
    }
}

@Composable
private fun MonitorFavoriteRow(model: SettingsModel, identity: String, label: String, value: String, save: (String) -> Boolean) {
    var show by rememberSaveable(identity) { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text("$label · 已选 ${monitorIds(value).size} 项")
    }
    if (show) MonitorFavoritePicker(model, label, value, dismiss = { show = false }, save = save)
}

@Composable
private fun MonitorSwitchRow(title: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = enabled, role = Role.Switch) { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

private fun acceptsMonitorText(field: String, value: String, max: Int): Boolean {
    if (value.length > max || '\u0000' in value) return false
    return when (field) {
        "media_sequence", "mediaSequence" -> value.count { it == ',' } < 64
        "join_favorites", "left_favorites", "joinFavorites", "leftFavorites" -> value.count { it == ',' || it == '|' } < 64
        else -> true
    }
}

/** A failed save or a numeric empty intermediate keeps its draft across configuration recomposition. */
@Composable
private fun MonitorTextInput(identity: String, field: String, value: String, label: String, max: Int, enabled: Boolean,
                             valid: (String) -> Boolean = { true }, inherit: String? = null, reset: (() -> Boolean)? = null,
                             save: (String) -> Boolean) {
    var draft by rememberSaveable(identity) { mutableStateOf(value) }
    var edited by rememberSaveable(identity) { mutableStateOf(false) }
    LaunchedEffect(value) { if (!edited) draft = value }
    val validDraft = acceptsMonitorText(field, draft, max) && valid(draft)
    OutlinedTextField(draft, { next ->
        if (enabled && acceptsMonitorText(field, next, max)) {
            draft = next
            edited = true
            if (valid(next)) save(next)
        }
    }, Modifier.fillMaxWidth(), enabled = enabled, label = { Text(label) },
        isError = !validDraft, maxLines = if (field.endsWith("Text") || field.endsWith("Desc") || field.endsWith("_text") || field.endsWith("_desc")) 5 else 1,
        supportingText = {
            if (!validDraft) Text("当前输入无效，未保存。")
            else if (draft != value) Text("当前输入尚未保存。")
        })
    if (draft != value || reset != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        if (draft != value) TextButton(onClick = { if (enabled && validDraft) save(draft) }, enabled = enabled && validDraft) { Text("重试保存") }
        if (reset != null && inherit != null) TextButton(onClick = {
            if (enabled && reset()) { draft = inherit; edited = false }
        }, enabled = enabled) { Text("继承全局") }
    }
}

@Composable
private fun MonitorText(model: SettingsModel, key: SettingKey<String>, label: String, max: Int) {
    MonitorTextInput(key.id(), key.id().substringAfterLast('.'), model.value(key), label, max, !model.busy) {
        saveMonitorString(model, key, it, deferred = true)
    }
}

@Composable
private fun MonitorNumberInput(identity: String, value: Int, label: String, min: Int, max: Int, enabled: Boolean, save: (Int) -> Boolean) {
    MonitorTextInput(identity, "number", value.toString(), label, 7, enabled,
        valid = { next -> next.toIntOrNull()?.let { it in min..max } == true }) { next ->
        next.toIntOrNull()?.takeIf { it in min..max }?.let(save) ?: false
    }
}

@Composable
private fun MonitorInt(model: SettingsModel, key: SettingKey<Int>, label: String, min: Int, max: Int) {
    MonitorNumberInput(key.id(), model.value(key), label, min, max, !model.busy) {
        if (!model.busy && key.accepts(it)) { model.update(key, it, deferred = true); true } else false
    }
}

private fun writeReplyField(model: SettingsModel, target: MonitorReplyTarget, field: String, value: Any?, deferred: Boolean = false): Boolean {
    if (model.busy || target.template && target.read(model.configuration) == null) return false
    val encoded = target.patch(model.configuration, field, value).getValue(target.key) as String
    return saveMonitorString(model, target.key, encoded, deferred)
}

private fun saveMonitorString(model: SettingsModel, key: SettingKey<String>, value: String, deferred: Boolean): Boolean {
    if (model.busy || !key.accepts(value)) return false
    model.update(key, value, deferred = deferred)
    return true
}

private fun saveMonitorPatch(model: SettingsModel, changes: Map<SettingKey<*>, Any>): Boolean {
    if (model.busy || changes.any { (key, value) -> !key.accepts(value) }) return false
    model.updateAll(changes)
    return true
}

private fun removeMonitorBinding(model: SettingsModel, groupId: String): Boolean {
    if (model.busy) return false
    val source = monitorArray(model.value(S.REPLY_TEMPLATE_BINDINGS))
    val next = JSONArray()
    for (index in 0 until source.length()) source.getJSONObject(index).takeIf { it.optString("groupId") != groupId }?.let(next::put)
    return saveMonitorPatch(model, mapOf(S.REPLY_TEMPLATE_BINDINGS to next.toString()))
}

private fun removeMonitorGroup(model: SettingsModel, groupId: String) {
    if (!model.busy) saveMonitorPatch(model, monitorDeleteGroup(model.configuration, groupId))
}

private fun monitorMediaLabel(field: String): String = (if (field.startsWith("join")) "入群" else "退群") + when {
    field.endsWith("Images") -> "图片"; field.endsWith("Voices") -> "语音"; field.endsWith("Emojis") -> "表情"
    field.endsWith("Videos") -> "视频"; else -> "文件"
}

private fun monitorMediaMode(field: String): Int = when {
    field.endsWith("Images") -> 3; field.endsWith("Voices") -> 4; field.endsWith("Emojis") -> 6
    field.endsWith("Videos") -> 5; else -> 7
}

private fun monitorMediaFileLabel(reference: String): String {
    val id = reference.removePrefix("nice-media:")
    return "${id.take(12)}…${id.substringAfterLast('.', "文件")}"
}

private fun monitorDelayLabel(field: String): String = when (field) {
    "promptDelayMs" -> "提示延迟（毫秒）"; "imageDelayMs" -> "图片延迟（毫秒）"; "voiceDelayMs" -> "语音延迟（毫秒）"
    "emojiDelayMs" -> "表情延迟（毫秒）"; "videoDelayMs" -> "视频延迟（毫秒）"; "fileDelayMs" -> "文件延迟（毫秒）"
    else -> "收藏延迟（毫秒）"
}
