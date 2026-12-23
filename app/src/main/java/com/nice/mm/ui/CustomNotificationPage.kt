package com.nice.mm.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.ResultReceiver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.contacts.PaymentContact
import com.nice.mm.contacts.matchesContactSearch
import com.nice.mm.contacts.notificationContactRows
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.CustomNotificationSettings as S
import com.nice.mm.core.feature.CustomNotificationSettings.Rule
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.runtime.config.CustomNotificationGroupMembersProtocol as MemberProtocol
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val NOTIFICATION_TITLE = "自定义通知"

/** Encoded talkers stay inside one route segment; member selection returns to the same draft. */
internal object CustomNotificationNavigation {
    const val RULES = S.ROUTE + "/rules"
    const val ADD = RULES + "/add"
    const val BATCH = RULES + "/batch"
    private const val EDIT = RULES + "/edit/"
    private const val DEFAULT = S.ROUTE + "/default/"
    private const val MEMBERS = "/members/"
    fun owns(route: String?): Boolean = route == S.ROUTE || route?.startsWith(S.ROUTE + "/") == true
    fun edit(talker: String) = EDIT + Uri.encode(talker)
    fun default(kind: String) = DEFAULT + kind
    fun members(editor: String, blocked: Boolean) = editor + MEMBERS + if (blocked) "block" else "only"
    fun isMembers(route: String) = route.endsWith(MEMBERS + "only") || route.endsWith(MEMBERS + "block")
    fun editor(route: String): String? {
        val base = if (isMembers(route)) route.substringBeforeLast(MEMBERS) else route
        if (base.startsWith(EDIT)) {
            val encoded = base.removePrefix(EDIT)
            val id = Uri.decode(encoded)
            if (id.isNotBlank() && id.length <= 512 && Uri.encode(id) == encoded) return base
        }
        return base.takeIf { it in listOf(default("private"), default("group"), default("official")) }
    }
    fun talker(editor: String) = if (editor.startsWith(EDIT)) Uri.decode(editor.removePrefix(EDIT)) else null
    fun defaultKind(editor: String) = editor.removePrefix(DEFAULT).takeIf { editor.startsWith(DEFAULT) }
    fun parent(route: String?): String? = when {
        route == null || !owns(route) -> null
        isMembers(route) -> editor(route)
        editor(route) != null -> if (defaultKind(route) == null) RULES else S.ROUTE
        route == ADD || route == BATCH -> RULES
        route == RULES -> S.ROUTE
        route == S.ROUTE -> Categories.CHAT.route
        else -> S.ROUTE
    }
}

private data class NotificationFlag(val id: String, val title: String, val description: String = "")
private val notificationFlags = listOf(
    NotificationFlag("enabled", "启用规则"),
    NotificationFlag("dnd", "免打扰", "不弹自定义通知，并拦截本规则对应的原生通知。"),
    NotificationFlag("ignoreWechatDnd", "忽略微信自带的消息免打扰"),
    NotificationFlag("vibrate", "震动"),
    NotificationFlag("sound", "铃声"),
    NotificationFlag("markRead", "已读按钮"),
    NotificationFlag("quickReply", "快捷回复"),
    NotificationFlag("quoteQuickReply", "引用消息回复"),
    NotificationFlag("mergeByTalker", "合并同会话通知"),
    NotificationFlag("showDetail", "显示消息详情"),
    NotificationFlag("muteEnable", "开启时段静默"),
    NotificationFlag("blockAtAll", "屏蔽@所有人"),
    NotificationFlag("blockAtMe", "屏蔽@我"),
)

/** All mutable editor data is local; the Java record remains the compare-before-save baseline. */
private data class NotificationDraft(
    val source: Rule,
    val flags: Map<String, Boolean>,
    val muteStart: String,
    val muteEnd: String,
    val ringtone: String,
    val onlyMembers: String,
    val blockMembers: String,
    val importRingtone: Boolean = false,
) {
    fun flag(id: String) = flags.getValue(id)
    fun withFlag(id: String, value: Boolean) = copy(flags = flags + (id to value))
    fun applyTo(rule: Rule, applied: List<String>): Rule {
        val previous = from(rule)
        return previous.copy(
            flags = previous.flags + flags.filterKeys { key -> key in applied && (rule.group() || key !in listOf("blockAtAll", "blockAtMe")) },
            muteStart = if ("muteEnable" in applied) muteStart else previous.muteStart,
            muteEnd = if ("muteEnable" in applied) muteEnd else previous.muteEnd,
        ).rule()
    }
    fun rule(): Rule = Rule(
        source.id(), source.talker(), source.label(), source.group(), source.official(),
        flag("enabled"), if (flag("dnd")) S.MODE_DND else S.MODE_NOTIFY,
        flag("vibrate"), flag("sound"), flag("markRead"), flag("quickReply"), flag("quoteQuickReply"),
        flag("mergeByTalker"), flag("showDetail"), flag("ignoreWechatDnd"), flag("muteEnable"),
        S.normalizeTime(muteStart, S.DEFAULT_MUTE_START), S.normalizeTime(muteEnd, S.DEFAULT_MUTE_END),
        ringtone, flag("blockAtAll"), flag("blockAtMe"),
        S.normalizeMemberRules(onlyMembers), S.normalizeMemberRules(blockMembers),
    )
    companion object {
        fun batch() = from(S.defaultRule(true, false)).withFlag("enabled", true)
        fun from(rule: Rule) = NotificationDraft(rule, linkedMapOf(
            "enabled" to rule.enabled(), "dnd" to (rule.mode() == S.MODE_DND),
            "ignoreWechatDnd" to rule.ignoreWechatDnd(), "vibrate" to rule.vibrate(),
            "sound" to rule.sound(), "markRead" to rule.markRead(), "quickReply" to rule.quickReply(),
            "quoteQuickReply" to rule.quoteQuickReply(), "mergeByTalker" to rule.mergeByTalker(),
            "showDetail" to rule.showDetail(), "muteEnable" to rule.muteEnable(),
            "blockAtAll" to rule.blockAtAll(), "blockAtMe" to rule.blockAtMe(),
        ), rule.muteStart(), rule.muteEnd(), rule.ringtone(), rule.onlyMembers(), rule.blockMembers())
    }
}

private val notificationDraftSaver = listSaver<NotificationDraft?, String>(
    save = { draft ->
        if (draft == null) emptyList() else listOf(
            S.encodeRules(listOf(draft.source)),
            notificationFlags.joinToString("") { if (draft.flag(it.id)) "1" else "0" },
            draft.muteStart, draft.muteEnd, draft.ringtone, draft.onlyMembers, draft.blockMembers,
            draft.importRingtone.toString(),
        )
    },
    restore = { values ->
        if (values.size != 8) null else runCatching {
            val source = S.parseRules(values[0]).single()
            NotificationDraft.from(source).copy(
                flags = notificationFlags.mapIndexed { index, flag -> flag.id to (values[1][index] == '1') }.toMap(),
                muteStart = values[2], muteEnd = values[3], ringtone = values[4],
                onlyMembers = values[5], blockMembers = values[6], importRingtone = values[7].toBoolean(),
            )
        }.getOrNull()
    },
)

/** Full-height owner: neither the rule list nor selectors is nested in Page's vertical scroll. */
@Composable
internal fun CustomNotificationPage(
    model: SettingsModel,
    route: String,
    navigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val encodedRules = model.value(S.RULES)
    val rules = remember(encodedRules) { S.parseRules(encodedRules) }
    val editor = CustomNotificationNavigation.editor(route)
    var editingRoute by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable(stateSaver = notificationDraftSaver) { mutableStateOf<NotificationDraft?>(null) }
    var error by rememberSaveable { mutableStateOf("") }
    val routeOwner = remember(route) { Any() }
    val latestRouteOwner by rememberUpdatedState(routeOwner)
    var saveOrigin by remember { mutableStateOf<Any?>(null) }
    val pageActive = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    val latestRoute by rememberUpdatedState(route)
    DisposableEffect(Unit) { onDispose { pageActive.set(false) } }
    LaunchedEffect(model.busy, saveOrigin) {
        val origin = saveOrigin
        if (origin != null && !model.busy) {
            saveOrigin = null
            if (latestRouteOwner === origin) error = model.message.ifBlank { "通知规则保存未完成，请重试。" }
        }
    }
    fun completedSave(saved: () -> Unit): () -> Unit {
        val origin = routeOwner
        return {
            if (pageActive.get()) {
                saveOrigin = null
                if (latestRouteOwner === origin) {
                    error = ""
                    saved()
                }
            }
        }
    }
    val kind = editor?.let(CustomNotificationNavigation::defaultKind)
    val defaultKey = when (kind) {
        "private" -> S.DEFAULT_PRIVATE
        "group" -> S.DEFAULT_GROUP
        "official" -> S.DEFAULT_OFFICIAL
        else -> null
    }
    val source = if (defaultKey != null) {
        S.parseDefaultRule(model.value(defaultKey), kind == "group", kind == "official")
    } else editor?.let(CustomNotificationNavigation::talker)?.let { id -> rules.firstOrNull { it.talker() == id } }
    LaunchedEffect(editor) {
        error = ""
        if (editor == null) {
            editingRoute = ""
            draft = null
        } else if (editingRoute != editor) {
            editingRoute = editor
            draft = source?.let(NotificationDraft::from)
        }
    }
    fun commit(key: SettingKey<String>, expected: String, encoded: String, saved: () -> Unit): Boolean {
        if (model.busy) { error = "已有操作正在处理，请稍后保存。"; return false }
        return try {
            val accepted = model.saveCustomNotification(key, expected, encoded, completedSave(saved))
            if (accepted) { error = ""; saveOrigin = routeOwner } else error = model.message
            accepted
        } catch (_: IllegalArgumentException) {
            error = "设置超出容量或格式无效，原配置未更改。"
            false
        }
    }
    fun saveRules(next: List<Rule>, expected: String = encodedRules, saved: () -> Unit = {}): Boolean = try {
        commit(S.RULES, expected, S.encodeRules(next), saved)
    } catch (_: IllegalArgumentException) {
        error = "规则超出容量或格式无效，原配置未更改。"
        false
    }
    Column(modifier.fillMaxSize()) {
        if (error.isNotEmpty()) Text(error, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
        when {
            route == S.ROUTE -> NotificationMain(model, rules, navigate, Modifier.weight(1f))
            route == CustomNotificationNavigation.RULES -> NotificationRuleList(
                model, rules, navigate, Modifier.weight(1f),
                save = { next, saved -> saveRules(next, saved = saved) },
            )
            route == CustomNotificationNavigation.ADD -> NotificationContactSelection(
                model, rules.mapTo(linkedSetOf()) { it.talker() }, Modifier.weight(1f), dismiss = { navigate(CustomNotificationNavigation.RULES) },
                save = { selected ->
                    val original = model.value(S.RULES)
                    val next = S.parseRules(original).associateBy { it.talker() }.toMutableMap()
                    selected.forEach { contact ->
                        val old = next[contact.id]
                        val official = contact.official || notificationOfficial(contact.id)
                        val initial = old ?: notificationNewRule(contact)
                        next[contact.id] = Rule(initial.id(), contact.id, contact.name, contact.group, official,
                            initial.enabled(), initial.mode(), initial.vibrate(), initial.sound(), initial.markRead(),
                            initial.quickReply(), initial.quoteQuickReply(), initial.mergeByTalker(), initial.showDetail(),
                            initial.ignoreWechatDnd(), initial.muteEnable(), initial.muteStart(), initial.muteEnd(),
                            initial.ringtone(), initial.blockAtAll(), initial.blockAtMe(), initial.onlyMembers(), initial.blockMembers())
                    }
                    saveRules(next.values.toList(), original) { navigate(CustomNotificationNavigation.RULES) }
                },
            )
            route == CustomNotificationNavigation.BATCH -> NotificationBatchEditor(
                model, rules, Modifier.weight(1f), dismiss = { navigate(CustomNotificationNavigation.RULES) },
                save = { original, next ->
                    if (model.value(S.RULES) != original) error = "会话规则已更新，请返回后重新打开批量配置。"
                    else saveRules(next, original) { navigate(CustomNotificationNavigation.RULES) }
                },
            )
            editor != null && draft != null && editingRoute == editor && source != null -> {
                val current = requireNotNull(draft)
                when {
                    CustomNotificationNavigation.isMembers(route) -> NotificationMemberSelection(
                        model, current, route.endsWith("/block"), Modifier.weight(1f),
                        dismiss = { navigate(editor) },
                        save = { value ->
                            draft = if (route.endsWith("/block")) current.copy(blockMembers = value) else current.copy(onlyMembers = value)
                            navigate(editor)
                        },
                    )
                    else -> NotificationRuleEditor(
                        model, current, kind != null, Modifier.weight(1f),
                        change = { if (editingRoute == editor && latestRoute == route) draft = it },
                        members = { blocked -> navigate(CustomNotificationNavigation.members(editor, blocked)) },
                        dismiss = { navigate(if (kind == null) CustomNotificationNavigation.RULES else S.ROUTE) },
                        save = {
                            try {
                                // A model reload may publish new settings before Compose replaces this callback.
                                val key = defaultKey ?: S.RULES
                                val original = model.value(key)
                                val currentRules = if (defaultKey == null) S.parseRules(original) else emptyList()
                                val actualSource = if (defaultKey != null) {
                                    S.parseDefaultRule(original, kind == "group", kind == "official")
                                } else currentRules.firstOrNull { it.talker() == current.source.talker() }
                                if (actualSource != current.source) error = "这条规则已更新，请返回后重新打开，避免覆盖新的设置。"
                                else {
                                    val prepared = if (defaultKey != null) {
                                        S.encodeDefaultRule(current.rule(), kind == "group", kind == "official")
                                    } else S.encodeRules(currentRules.map {
                                        if (it.talker() == current.source.talker()) current.rule() else it
                                    })
                                    val target = if (defaultKey != null) S.ROUTE else CustomNotificationNavigation.RULES
                                    val contentRingtone = Uri.parse(current.ringtone).scheme?.equals("content", ignoreCase = true) == true
                                    if (current.importRingtone || contentRingtone) {
                                        val accepted = model.saveCustomNotificationRingtone(
                                            key, original, prepared, current.source.talker(), Uri.parse(current.ringtone),
                                        ) {
                                            if (pageActive.get()) {
                                                saveOrigin = null
                                                if (latestRouteOwner === routeOwner) navigate(target)
                                            }
                                        }
                                        if (accepted) { error = ""; saveOrigin = routeOwner } else error = model.message
                                    } else commit(key, original, prepared) { navigate(target) }
                                }
                            } catch (_: IllegalArgumentException) {
                                error = "规则超出容量或格式无效，原配置未更改。"
                            }
                        },
                        delete = if (kind == null) ({
                            val original = model.value(S.RULES)
                            val currentRules = S.parseRules(original)
                            if (currentRules.firstOrNull { it.talker() == current.source.talker() } != current.source)
                                error = "这条规则已更新，请返回后重新打开。"
                            else saveRules(currentRules.filterNot { it.talker() == current.source.talker() }, original) {
                                navigate(CustomNotificationNavigation.RULES)
                            }
                        }) else null,
                    )
                }
            }
            editor != null && editingRoute != editor -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("规则已不存在或入口无效。")
                OutlinedButton(onClick = { navigate(CustomNotificationNavigation.RULES) }) { Text("返回会话规则") }
            }
        }
    }
}

@Composable
private fun NotificationMain(model: SettingsModel, rules: List<Rule>, navigate: (String) -> Unit, modifier: Modifier) {
    Page(modifier) {
        Text(NOTIFICATION_TITLE, style = MaterialTheme.typography.headlineSmall)
        FeatureSwitchCard(
            title = "启用自定义通知",
            checked = model.value(S.ENABLED),
            enabled = !model.busy,
        ) {
            model.updateAll(mapOf(S.ENABLED to it))
        }
        listOf(Triple("private", "默认私聊通知", S.DEFAULT_PRIVATE),
            Triple("group", "默认群聊通知", S.DEFAULT_GROUP),
            Triple("official", "默认公众号通知", S.DEFAULT_OFFICIAL)).forEach { (kind, title, key) ->
            val rule = S.parseDefaultRule(model.value(key), kind == "group", kind == "official")
            NotificationLink(title, notificationSummary(rule), !model.busy) { navigate(CustomNotificationNavigation.default(kind)) }
        }
        NotificationLink("会话规则", "${rules.size} 个会话，${rules.count { it.enabled() }} 个启用", !model.busy) {
            navigate(CustomNotificationNavigation.RULES)
        }
    }
}

@Composable
private fun NotificationLink(title: String, summary: String = "", enabled: Boolean = true, action: () -> Unit) {
    OutlinedCard(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun notificationKind(rule: Rule) = when { rule.group() -> 2; rule.official() -> 3; else -> 1 }
private fun notificationOfficial(id: String) = id.startsWith("gh_") || id.endsWith("@app") || id == "newsapp"
private fun notificationTitle(rule: Rule) = (when (notificationKind(rule)) { 2 -> "群聊"; 3 -> "公众号"; else -> "私聊" }) + " · " + rule.label().ifBlank { rule.talker() }
private fun notificationSummary(rule: Rule): String = buildList {
    if (!rule.enabled()) add("未启用")
    if (rule.mode() == S.MODE_DND) add("免打扰")
    if (rule.vibrate()) add("震动")
    if (rule.sound()) add("铃声")
    if (rule.markRead()) add("已读按钮")
    if (rule.quickReply()) add(if (rule.quoteQuickReply()) "引用快捷回复" else "快捷回复")
    if (rule.mergeByTalker()) add("合并通知")
    if (rule.ignoreWechatDnd()) add("忽略微信免打扰")
    if (rule.muteEnable()) add("${rule.muteStart()}—${rule.muteEnd()}静默")
    if (rule.group()) {
        if (rule.onlyMembers().isNotBlank()) add("成员白名单 ${notificationMembers(rule.onlyMembers()).size} 项")
        if (rule.blockMembers().isNotBlank()) add("成员黑名单 ${notificationMembers(rule.blockMembers()).size} 项")
        if (rule.blockAtAll()) add("屏蔽@所有人")
        if (rule.blockAtMe()) add("屏蔽@我")
    }
}.joinToString(" / ").ifBlank { "点击配置通知规则" }

@Composable
private fun NotificationRuleList(
    model: SettingsModel, rules: List<Rule>, navigate: (String) -> Unit, modifier: Modifier,
    save: (List<Rule>, () -> Unit) -> Unit,
) {
    var category by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var deleteMode by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var baseline by rememberSaveable { mutableStateOf<String?>(null) }
    val stale = baseline != null && baseline != model.value(S.RULES)
    val visible = remember(rules, category, query) {
        rules.filter { (category == 0 || notificationKind(it) == category) &&
            (query.isBlank() || it.label().contains(query.trim(), true) || it.talker().contains(query.trim(), true)) }
            .sortedWith(compareBy<Rule> { !it.enabled() }.thenBy { it.group() }.thenBy { it.label().lowercase() })
    }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("会话规则", style = MaterialTheme.typography.titleLarge)
        if (stale) Text("会话规则已更新，请取消当前选择后重新操作。", color = MaterialTheme.colorScheme.error)
        PaymentChoiceRow("会话类型", category, listOf("全部", "私聊", "群聊", "公众号"), !model.busy) { category = it }
        OutlinedTextField(query, { query = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("搜索名称或 ID") })
        if (!deleteMode) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { navigate(CustomNotificationNavigation.ADD) }, enabled = !model.busy) { Text("添加会话") }
                OutlinedButton(onClick = { navigate(CustomNotificationNavigation.BATCH) }, enabled = !model.busy && rules.isNotEmpty()) { Text("批量配置") }
            }
        }
        TextButton(onClick = {
            deleteMode = !deleteMode; selected = emptyList()
            baseline = if (deleteMode) model.value(S.RULES) else null
        }, enabled = !model.busy && rules.isNotEmpty()) {
            Text(if (deleteMode) "取消批量删除" else "批量删除")
        }
        if (deleteMode) NotificationSelectVisible(visible.map { it.talker() }, selected, !model.busy) { selected = it }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(visible, key = { it.talker() }) { rule ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        if (deleteMode) NotificationCheckRow(notificationTitle(rule), rule.talker() in selected, !model.busy) {
                            selected = if (it) selected + rule.talker() else selected - rule.talker()
                        } else {
                            TextButton(onClick = { navigate(CustomNotificationNavigation.edit(rule.talker())) }, enabled = !model.busy) {
                                Text(notificationTitle(rule))
                            }
                            PaymentSwitchRow("启用此规则", rule.enabled(), !model.busy) { enabled ->
                                save(rules.map { current ->
                                    if (current.talker() == rule.talker()) NotificationDraft.from(current).withFlag("enabled", enabled).rule() else current
                                }) {}
                            }
                        }
                        Text(notificationSummary(rule), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (visible.isEmpty()) item { Text(if (rules.isEmpty()) "暂无会话规则，点击添加会话。" else "暂无匹配规则。", Modifier.padding(vertical = 16.dp)) }
        }
        if (deleteMode) NotificationActions("保存删除（${selected.size}）", !model.busy && selected.isNotEmpty() && !stale,
            { confirmDelete = true }, { deleteMode = false; selected = emptyList(); baseline = null })
        else OutlinedButton(onClick = { navigate(S.ROUTE) }, modifier = Modifier.fillMaxWidth()) { Text("返回") }
    }
    if (confirmDelete) NiceAlertDialog(
        purpose = DialogPurpose.Destructive,
        onDismissRequest = { confirmDelete = false }, title = { Text("删除会话规则") },
        text = { Text("将删除所选 ${rules.count { it.talker() in selected }} 条规则，相关会话随后使用默认规则。") },
        confirmButton = { NiceDialogButton(danger = true, onClick = {
            if (!stale) save(rules.filterNot { it.talker() in selected }) {
                confirmDelete = false; deleteMode = false; selected = emptyList(); baseline = null
            }
        }, enabled = !model.busy && !stale) { Text("保存删除") } },
        dismissButton = { NiceDialogButton(secondary = true, onClick = { confirmDelete = false }) { Text("取消") } },
    )
}

@Composable
private fun NotificationActions(title: String, enabled: Boolean, save: () -> Unit, dismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = dismiss, modifier = Modifier.weight(1f)) { Text("取消") }
        Button(onClick = save, enabled = enabled, modifier = Modifier.weight(1f)) { Text(title) }
    }
}

@Composable
private fun NotificationCheckRow(title: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Checkbox) { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp))
        Checkbox(checked, onCheckedChange = change, enabled = enabled)
    }
}

@Composable
private fun NotificationSelectVisible(ids: List<String>, selected: List<String>, enabled: Boolean, change: (List<String>) -> Unit) {
    val all = ids.isNotEmpty() && ids.all { it in selected }
    TextButton(onClick = { change(if (all) selected - ids.toSet() else (selected + ids).distinct()) }, enabled = enabled && ids.isNotEmpty()) {
        Text(if (all) "取消全选当前筛选" else "全选当前筛选")
    }
}

@Composable
private fun NotificationRuleEditor(
    model: SettingsModel, draft: NotificationDraft, isDefault: Boolean, modifier: Modifier,
    change: (NotificationDraft) -> Unit, members: (Boolean) -> Unit, dismiss: () -> Unit,
    save: () -> Unit, delete: (() -> Unit)?,
) {
    var confirmDelete by rememberSaveable(draft.source.talker()) { mutableStateOf(false) }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(if (isDefault) draft.source.label() else notificationTitle(draft.source), style = MaterialTheme.typography.titleLarge)
        if (!isDefault) Text(draft.source.talker(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            item { NotificationRuleFields(draft, !model.busy, isDefault, change, members) }
            if (delete != null) item {
                OutlinedButton(onClick = { confirmDelete = true }, enabled = !model.busy, modifier = Modifier.fillMaxWidth()) { Text("删除此会话规则", color = MaterialTheme.colorScheme.error) }
            }
        }
        NotificationActions("保存", !model.busy && notificationTimesValid(draft), save, dismiss)
    }
    if (confirmDelete && delete != null) NiceAlertDialog(
        purpose = DialogPurpose.Destructive,
        onDismissRequest = { confirmDelete = false }, title = { Text("删除此会话规则") },
        text = { Text("保存删除后，该会话将使用对应的默认规则。") },
        confirmButton = { NiceDialogButton(danger = true, onClick = { delete(); confirmDelete = false }, enabled = !model.busy) { Text("保存删除") } },
        dismissButton = { NiceDialogButton(secondary = true, onClick = { confirmDelete = false }) { Text("取消") } },
    )
}

@Composable
private fun NotificationRuleFields(
    draft: NotificationDraft, enabled: Boolean, isDefault: Boolean,
    change: (NotificationDraft) -> Unit, members: (Boolean) -> Unit,
    applied: List<String>? = null, apply: (List<String>) -> Unit = {},
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        notificationFlags.forEach { field ->
            val groupField = field.id == "blockAtAll" || field.id == "blockAtMe"
            if (groupField && !draft.source.group()) return@forEach
            if (applied == null && field.id == "quoteQuickReply" && !draft.flag("quickReply")) return@forEach
            val included = applied == null || field.id in applied
            if (applied != null) NotificationCheckRow("应用：${field.title}", included, enabled) {
                apply(if (it) applied + field.id else applied - field.id)
            }
            if (included) {
                PaymentSwitchRow(field.title, draft.flag(field.id), enabled) { change(draft.withFlag(field.id, it)) }
                if (field.description.isNotBlank()) Text(field.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (field.id == "muteEnable" && draft.flag("muteEnable")) {
                    NotificationTimeField("开始时间", draft.muteStart, enabled) { change(draft.copy(muteStart = it)) }
                    NotificationTimeField("结束时间", draft.muteEnd, enabled) { change(draft.copy(muteEnd = it)) }
                    Text("支持跨午夜；开始和结束相同时全天静默。", style = MaterialTheme.typography.bodySmall)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
        if (applied == null) {
            NotificationRingtone(draft.ringtone, draft.importRingtone, enabled) { value, fromFile ->
                change(draft.copy(ringtone = value, importRingtone = fromFile))
            }
            if (draft.source.group() && !isDefault) {
                NotificationLink("仅显示成员通知", "已设置 ${notificationMembers(draft.onlyMembers).size} 项", enabled) { members(false) }
                NotificationLink("屏蔽成员通知", "已设置 ${notificationMembers(draft.blockMembers).size} 项", enabled) { members(true) }
            }
        } else Text("仅修改勾选应用的设置；群聊 @ 规则只应用于群聊。每个会话原有铃声文件和成员名单保留。", style = MaterialTheme.typography.bodySmall)
    }
}

private fun notificationTimeValid(value: String): Boolean {
    val parts = value.split(':').map { it.toIntOrNull() }
    return parts.size in 2..3 && parts[0]?.let { it in 0..23 } == true &&
        parts[1]?.let { it in 0..59 } == true && (parts.size == 2 || parts[2]?.let { it in 0..59 } == true)
}
private fun notificationTimesValid(draft: NotificationDraft) = !draft.flag("muteEnable") || (notificationTimeValid(draft.muteStart) && notificationTimeValid(draft.muteEnd))

@Composable
private fun NotificationTimeField(title: String, value: String, enabled: Boolean, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 8) change(it) }, label = { Text("$title（时:分:秒）") },
        modifier = Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        isError = !notificationTimeValid(value), supportingText = { if (!notificationTimeValid(value)) Text("请输入有效时间，例如 23:00:00") })
}

@Composable
private fun NotificationRingtone(value: String, fromFile: Boolean, enabled: Boolean, change: (String, Boolean) -> Unit) {
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            if (uri != null) change(uri.toString(), false)
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) change(uri.toString(), true)
    }
    Text("通知铃声", style = MaterialTheme.typography.titleMedium)
    val selected = when { value.isBlank() -> 0; fromFile || value.startsWith("nice-media:") -> 2; else -> 1 }
    PaymentChoiceRow("选择铃声", selected, listOf("跟随系统", "选择系统铃声", "从文件选择"), enabled) {
        when (it) {
            0 -> change("", false)
            1 -> system.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, value.takeIf { selected == 1 }?.let(Uri::parse))
            })
            2 -> file.launch(arrayOf("audio/*"))
        }
    }
    if (value.isNotBlank()) {
        Text(if (value.startsWith("nice-media:")) "已保存自定义铃声" else Uri.parse(value).lastPathSegment ?: "已选择铃声", style = MaterialTheme.typography.bodySmall)
        if (fromFile) Text("保存规则时导入音频，单个文件不超过 5 MiB。", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { change("", false) }, enabled = enabled) { Text("恢复系统铃声") }
    }
}

@Composable
private fun NotificationBatchEditor(
    model: SettingsModel, rules: List<Rule>, modifier: Modifier, dismiss: () -> Unit,
    save: (String, List<Rule>) -> Unit,
) {
    val original = rememberSaveable { model.value(S.RULES) }
    val originalRules = remember(original) { S.parseRules(original) }
    var draft by rememberSaveable(stateSaver = notificationDraftSaver) {
        mutableStateOf<NotificationDraft?>(NotificationDraft.batch())
    }
    var applied by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val current = requireNotNull(draft)
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("批量配置 · ${rules.size} 条", style = MaterialTheme.typography.titleLarge)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp)) {
            item { NotificationRuleFields(current, !model.busy, false, { draft = it }, {}, applied) { applied = it } }
        }
        NotificationActions("保存到 ${originalRules.size} 条规则", !model.busy && applied.isNotEmpty() && ("muteEnable" !in applied || notificationTimesValid(current)), {
            val next = originalRules.map { current.applyTo(it, applied) }
            save(original, next)
        }, dismiss)
    }
}

private fun notificationNewRule(contact: PaymentContact): Rule {
    val official = contact.official || notificationOfficial(contact.id)
    val template = S.defaultRule(contact.group, official)
    return Rule(contact.id, contact.id, contact.name, contact.group, official, true,
        template.mode(), template.vibrate(), template.sound(), template.markRead(), template.quickReply(),
        template.quoteQuickReply(), template.mergeByTalker(), template.showDetail(), template.ignoreWechatDnd(),
        template.muteEnable(), template.muteStart(), template.muteEnd(), template.ringtone(),
        template.blockAtAll(), template.blockAtMe(), "", "")
}

/** Uses the notification-scoped directory; taps edit only the local rule draft. */
@Composable
private fun NotificationContactSelection(
    model: SettingsModel, existingTalkers: Set<String>, modifier: Modifier, dismiss: () -> Unit, save: (List<PaymentContact>) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var category by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedLabel by rememberSaveable { mutableStateOf("") }
    var selectionError by rememberSaveable { mutableStateOf("") }
    var selectionAccountEpoch by rememberSaveable { mutableStateOf(model.notificationContactsAccountEpoch) }
    var selectionDirectoryVersion by rememberSaveable { mutableStateOf(model.notificationContactsVersion) }
    var verifying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(model.notificationContactsAccountEpoch, model.notificationContactsVersion) {
        if (selectionAccountEpoch != model.notificationContactsAccountEpoch ||
            selectionDirectoryVersion != model.notificationContactsVersion) {
            selected = emptyList()
            selectionError = ""
            selectionAccountEpoch = model.notificationContactsAccountEpoch
            selectionDirectoryVersion = model.notificationContactsVersion
        }
    }
    val availableNewRules = (S.MAX_RULES - existingTalkers.size).coerceAtLeast(0)
    val selectedNewRules = selected.count { it !in existingTalkers }
    val accountReady = selectionAccountEpoch == model.notificationContactsAccountEpoch &&
        selectionDirectoryVersion == model.notificationContactsVersion && model.notificationContactsAccount.isNotBlank() &&
        model.notificationContactsVerified && !model.notificationContactsLoading
    val canSelect = accountReady && !model.busy && !verifying
    fun updateSelection(next: List<String>) {
        if (next.count { it !in existingTalkers } > availableNewRules) {
            selectionError = "最多可配置 ${S.MAX_RULES} 条会话规则；请减少新增选择后再保存。"
            return
        }
        selected = next.distinct()
        selectionError = ""
    }
    DisposableEffect(model) {
        model.loadNotificationContacts()
        onDispose { model.cancelNotificationContacts() }
    }
    val labels = remember(model.notificationContactsVersion) {
        model.notificationContacts.asSequence().filter { !it.group && !it.official && !notificationOfficial(it.id) }
            .flatMap { it.labels.asSequence() }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER).toList()
    }
    LaunchedEffect(labels, category) {
        if (category == 4 && selectedLabel !in labels) selectedLabel = labels.firstOrNull().orEmpty()
    }
    val rows = remember(model.notificationContactsVersion, category, query, selectedLabel) {
        notificationContactRows(model.notificationContacts, category, query, selectedLabel)
    }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("添加通知会话", style = MaterialTheme.typography.titleLarge)
        PaymentChoiceRow("会话类型", category, listOf("全部", "私聊", "群聊", "公众号", "标签"), !model.busy) { category = it }
        if (category == 4) {
            if (labels.isEmpty()) Text("暂无联系人标签。", style = MaterialTheme.typography.bodySmall)
            else PaymentChoiceRow("联系人标签", labels.indexOf(selectedLabel), labels, !model.busy) { selectedLabel = labels[it] }
        }
        OutlinedTextField(query, { query = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("搜索备注、昵称、微信号或标签") })
        if (model.notificationContactsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (model.notificationContactsStatus.isNotBlank()) Text(model.notificationContactsStatus, style = MaterialTheme.typography.bodySmall)
        if (model.notificationContactsError.isNotBlank()) {
            Text(model.notificationContactsError, color = MaterialTheme.colorScheme.error)
            if (accountReady && rows.isNotEmpty()) Text("可选择已读取的会话；保存前会重新校验微信账户，刷新成功后再显示完整名单。",
                style = MaterialTheme.typography.bodySmall)
        }
        if (verifying) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (selectionError.isNotBlank()) Text(selectionError, color = MaterialTheme.colorScheme.error)
        if (selectedNewRules > availableNewRules) Text("规则已更新，当前选择超过 ${S.MAX_RULES} 条上限；请取消部分新增选择。", color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NotificationSelectVisible(rows.map { it.id }, selected, canSelect) { updateSelection(it) }
            TextButton(onClick = { model.loadNotificationContacts(true) }, enabled = !model.notificationContactsLoading && !verifying) { Text("刷新") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(rows, key = { it.id }) { contact ->
                val checked = contact.id in selected
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(enabled = canSelect, role = Role.Checkbox) {
                    updateSelection(if (checked) selected - contact.id else selected + contact.id)
                }, verticalAlignment = Alignment.CenterVertically) {
                    PaymentContactAvatar(model, contact, model.notificationContactsAccount)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(contact.name)
                        Text(contact.id, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (contact.labels.isNotEmpty()) Text(contact.labels.joinToString(" / "),
                            maxLines = 2, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Checkbox(checked, onCheckedChange = { value ->
                        updateSelection(if (value) selected + contact.id else selected - contact.id)
                    }, enabled = canSelect)
                }
            }
            if (rows.isEmpty() && !model.notificationContactsLoading && model.notificationContactsError.isBlank()) item { Text("暂无匹配会话。", Modifier.padding(vertical = 16.dp)) }
        }
        NotificationActions("保存所选（${selected.size}）", canSelect && selected.isNotEmpty() && selectedNewRules <= availableNewRules, {
            val epoch = model.notificationContactsAccountEpoch
            val directoryVersion = model.notificationContactsVersion
            val account = model.notificationContactsAccount
            if (!model.notificationContactsVerified || model.notificationContactsLoading ||
                selectionAccountEpoch != epoch || selectionDirectoryVersion != directoryVersion || account.isBlank()) {
                selectionError = "账户或名单状态已变化，请刷新后重新选择。"
            } else {
                val chosen = selected.toSet()
                verifying = true
                scope.launch {
                    try {
                        val verified = withTimeoutOrNull(10000) {
                            suspendCancellableCoroutine<Boolean> { continuation ->
                                val cancel = model.verifyNotificationContacts { valid ->
                                    if (continuation.isActive) continuation.resume(valid)
                                }
                                continuation.invokeOnCancellation { cancel() }
                            }
                        } == true
                        val current = model.notificationContacts.filter { it.id in chosen }
                        if (!verified || model.notificationContactsAccountEpoch != epoch || model.notificationContactsVersion != directoryVersion ||
                            model.notificationContactsAccount != account || !model.notificationContactsVerified ||
                            model.notificationContactsLoading || current.size != chosen.size || selected.toSet() != chosen) {
                            selectionError = "账户或已读取名单已变化，旧选择未保存；请刷新后重新选择。"
                        } else save(current)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { selectionError = "账户校验未完成，所选会话未保存，请重试。" }
                    finally { verifying = false }
                }
            }
        }, dismiss)
    }
}

private fun notificationMembers(value: String) = value.replace('，', ',').replace(';', ',').replace('；', ',').replace('\n', ',')
    .split(',').map(String::trim).filter(String::isNotEmpty).distinct()

private data class NotificationMember(val id: String, val name: String, val searchAliases: List<String>)
private fun notificationMemberChosen(entries: List<String>, member: NotificationMember): Boolean =
    entries.any { it == member.id || it.startsWith("${member.id}:") }

/** Keep old id:name entries selectable, but new choices use the source's raw member ID only. */
private fun notificationMemberRules(entries: List<String>, member: NotificationMember, checked: Boolean): String {
    require(MemberProtocol.validMember(member.id))
    val remaining = entries.filterNot { it == member.id || it.startsWith("${member.id}:") }
    return S.normalizeMemberRules((if (checked) remaining + member.id else remaining).joinToString(","))
}

private data class NotificationMemberPage(val offset: Int, val total: Int, val next: Int, val rows: List<NotificationMember>)
private class NotificationMemberSession(val group: String) {
    val id = UUID.randomUUID().toString()
    var token = ""
    var account = ""
    var nextOffset = 0
    var closed = false
}

private suspend fun notificationMemberRequest(model: SettingsModel, session: NotificationMemberSession, offset: Int, verify: Boolean = false): Bundle =
    withTimeoutOrNull(15000) {
        suspendCancellableCoroutine { continuation ->
            val received = java.util.concurrent.atomic.AtomicBoolean()
            val reply = object : ResultReceiver(null) {
                override fun onReceiveResult(code: Int, data: Bundle?) {
                    if (!continuation.isActive || session.closed || !received.compareAndSet(false, true)) return
                    val valid = code == 0 && data != null && data.getInt("version") == MemberProtocol.VERSION &&
                        data.getString("session") == session.id && data.getString("group") == session.group
                    continuation.resume(if (valid) requireNotNull(data) else Bundle().apply { putBoolean("failed", true) })
                }
            }
            val sent = model.requestCustomNotificationGroupMembers(Bundle().apply {
                putInt("version", MemberProtocol.VERSION)
                putString("session", session.id)
                putString("group", session.group)
                putString("token", session.token)
                putString("account", session.account)
                putInt("offset", offset)
                if (verify) putBoolean("verify", true)
                putParcelable("reply", ReceiverTransport.remote(reply))
            })
            if (!sent && received.compareAndSet(false, true) && continuation.isActive)
                continuation.resume(Bundle().apply { putBoolean("failed", true) })
        }
    } ?: Bundle().apply { putBoolean("failed", true) }

/** Search streams pages and keeps at most one 128-row page; it never collects an entire group. */
private suspend fun notificationMemberPage(model: SettingsModel, session: NotificationMemberSession, start: Int, query: String): NotificationMemberPage {
    check(session.token.isEmpty() || start == session.nextOffset)
    var offset = if (session.token.isEmpty()) 0 else start
    // Byte-limited replies can contain fewer than 128 rows; strict offset progress bounds all 1000 members.
    while (true) {
        val response = notificationMemberRequest(model, session, offset)
        check(!session.closed && !response.getBoolean("failed"))
        val token = response.getString("token").orEmpty()
        val account = response.getString("account").orEmpty()
        check(MemberProtocol.validToken(token) && account.isNotBlank() && account.length <= S.MAX_ID_CHARS)
        check((session.token.isEmpty() || session.token == token) && (session.account.isEmpty() || session.account == account))
        session.token = token
        session.account = account
        @Suppress("DEPRECATION")
        val rows = response.getParcelableArrayList<Bundle>("rows") ?: error("Member page unavailable")
        val total = response.getInt("total", -1)
        val next = response.getInt("next", -1)
        check(response.getInt("offset", -1) == offset && rows.size <= MemberProtocol.MAX_PAGE_ITEMS &&
            total in 0..MemberProtocol.MAX_GROUP_MEMBERS && next == offset + rows.size && next <= total &&
            (next > offset || next == total) && response.getBoolean("more") == (next < total))
        session.nextOffset = next
        val ids = HashSet<String>()
        var bytes = 4096
        val parsed = rows.map { row ->
            val id = row.getString("id").orEmpty()
            val name = row.getString("name").orEmpty()
            val aliases = row.getStringArrayList(MemberProtocol.SEARCH_ALIASES) ?: error("Member aliases unavailable")
            check(MemberProtocol.validMember(id) && name.length <= MemberProtocol.MAX_NAME_CHARS && ids.add(id) &&
                aliases.size <= MemberProtocol.MAX_SEARCH_ALIASES &&
                aliases.all { it.isNotBlank() && com.nice.mm.runtime.config.ContactDirectoryProtocol.validSearchAlias(it) } &&
                aliases.distinct().size == aliases.size)
            bytes += com.nice.mm.runtime.config.ContactDirectoryProtocol.notificationRowBytes(id, name, "", aliases)
            NotificationMember(id, name.ifBlank { id }, aliases)
        }
        check(bytes <= MemberProtocol.MAX_PAGE_BYTES)
        val matches = if (query.isEmpty()) parsed else parsed.filter {
            matchesContactSearch(it.id, it.name, it.searchAliases, query)
        }
        if (next == total || offset >= start && matches.isNotEmpty()) return NotificationMemberPage(offset, total, next, matches)
        check(next > offset)
        offset = next
    }
}

private fun closeNotificationMembers(model: SettingsModel, session: NotificationMemberSession) {
    if (session.closed) return
    session.closed = true
    model.requestCustomNotificationGroupMembers(Bundle().apply {
        putInt("version", MemberProtocol.VERSION)
        putBoolean("close", true)
        putString("session", session.id)
        putString("group", session.group)
        putString("token", session.token)
        putString("account", session.account)
        putParcelable("reply", ReceiverTransport.remote(object : ResultReceiver(null) {}))
    })
}

/** A member list is a rule draft. Confirming here does not persist the enclosing notification rule. */
@Composable
private fun NotificationMemberSelection(
    model: SettingsModel, draft: NotificationDraft, blocked: Boolean, modifier: Modifier,
    dismiss: () -> Unit, save: (String) -> Unit,
) {
    val group = draft.source.talker()
    val original = if (blocked) draft.blockMembers else draft.onlyMembers
    var value by rememberSaveable(group, blocked) { mutableStateOf(original) }
    var query by rememberSaveable(group, blocked) { mutableStateOf("") }
    var manual by rememberSaveable(group, blocked) { mutableStateOf(false) }
    var offset by remember { mutableStateOf(0) }
    var previous by remember { mutableStateOf(emptyList<Int>()) }
    var refresh by remember { mutableStateOf(0) }
    val session = remember(model, group, refresh) { NotificationMemberSession(group) }
    var page by remember { mutableStateOf<NotificationMemberPage?>(null) }
    var loading by remember { mutableStateOf(true) }
    var verifying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    DisposableEffect(session) { onDispose { closeNotificationMembers(model, session) } }
    LaunchedEffect(session, offset, query) {
        loading = true
        page = null
        error = ""
        try {
            if (query.isNotBlank()) delay(250)
            page = notificationMemberPage(model, session, offset, query.trim())
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = "群成员读取失败、超出支持容量或账户已变化；名单未截断保存，请刷新后重试。" }
        finally { loading = false }
    }
    val entries = remember(value) { notificationMembers(value) }
    val normalized = remember(value) { runCatching { S.normalizeMemberRules(value) }.getOrNull() }
    fun toggle(member: NotificationMember, checked: Boolean) {
        runCatching { notificationMemberRules(entries, member, checked) }
            .onSuccess { value = it; error = "" }
            .onFailure { error = "成员规则已达容量或身份无效，请先减少选择。" }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (blocked) "屏蔽成员通知" else "仅显示成员通知", style = MaterialTheme.typography.titleLarge)
        Text(draft.source.label().ifBlank { group }, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(query, {
            query = it.take(128); offset = 0; previous = emptyList(); refresh++
        }, Modifier.fillMaxWidth(), enabled = !verifying, singleLine = true, label = { Text("搜索群成员昵称或 ID") })
        if (loading || verifying) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { offset = 0; previous = emptyList(); refresh++; manual = false }, enabled = !loading && !verifying) { Text("刷新成员") }
            TextButton(onClick = { manual = !manual }, enabled = !verifying) { Text(if (manual) "使用名单" else "手动填写") }
            Text("已选 ${entries.size}/${S.MAX_MEMBERS}", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(page?.rows.orEmpty(), key = { it.id }) { member ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    NotificationCheckRow(member.name, notificationMemberChosen(entries, member), !verifying) { toggle(member, it) }
                    Text(member.id, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!loading && page?.rows?.isEmpty() == true) item { Text("暂无匹配成员，已选规则仍会保留。", Modifier.padding(vertical = 16.dp)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { offset = previous.last(); previous = previous.dropLast(1); refresh++ }, enabled = previous.isNotEmpty() && !loading && !verifying) { Text("上一页") }
            TextButton(onClick = { page?.let { previous = previous + offset; offset = it.next } }, enabled = page?.let { it.next < it.total } == true && !loading && !verifying) { Text("下一页") }
        }
        OutlinedTextField(value, { if (it.length <= S.MAX_MEMBER_CHARS) value = it }, Modifier.fillMaxWidth(), enabled = !verifying,
            maxLines = 3, label = { Text("已选成员／手动规则") }, isError = normalized == null,
            supportingText = { Text("支持成员 ID、昵称或匹配规则；保存整条通知规则后生效。") })
        NotificationActions("保存到草稿", !model.busy && !verifying && normalized != null && (manual || !loading && page != null), {
            if (manual) save(requireNotNull(normalized)) else scope.launch {
                verifying = true
                try {
                    val reply = notificationMemberRequest(model, session, 0, verify = true)
                    if (reply.getBoolean("failed") || reply.getString("token") != session.token || reply.getString("account") != session.account) {
                        error = "账户或群成员名单已变化，请刷新后重新保存。"
                    } else if (!session.closed) save(requireNotNull(normalized))
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { error = "名单校验未完成，请重试。" }
                finally { verifying = false }
            }
        }, dismiss)
    }
}
