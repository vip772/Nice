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
import com.nice.mm.contacts.PaymentContact
import com.nice.mm.core.feature.PinnedGroupSettings as S
import com.nice.mm.runtime.host.groupbar.BarGroup
import com.nice.mm.runtime.host.groupbar.GroupBarStore as Store
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PinnedMemberRows(
    val version: String,
    val label: String,
    val onlySelected: Boolean,
    val category: Int,
    val query: String,
    val contacts: List<PaymentContact>,
)

/** Hosted outside Page's scroll container so the directory owns all remaining height. */
@Composable
internal fun PinnedGroupMemberPage(
    model: SettingsModel,
    id: String,
    navigate: (String) -> Unit,
    modifier: Modifier,
) {
    val groups = pinnedGroups(model.value(S.GROUPS))
    val group = groups?.firstOrNull { it.id == id && !it.fixed }
    if (groups == null || group == null) {
        Column(
            modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("选择分组成员", style = MaterialTheme.typography.titleLarge)
            if (groups == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Text("该自定义分组已被移除。")
            OutlinedButton(onClick = { navigate(PinnedGroupNavigation.manageRoute) }) {
                Text("返回管理分组")
            }
        }
        return
    }
    PinnedGroupMemberSelection(model, group, navigate, modifier)
}

@Composable
private fun PinnedGroupMemberSelection(
    model: SettingsModel,
    group: BarGroup,
    navigate: (String) -> Unit,
    modifier: Modifier,
) {
    var selected by rememberSaveable(group.id) { mutableStateOf(group.members.toList()) }
    var category by rememberSaveable(group.id) { mutableStateOf(0) }
    var query by rememberSaveable(group.id) { mutableStateOf("") }
    var label by rememberSaveable(group.id) { mutableStateOf("") }
    var onlySelected by rememberSaveable(group.id) { mutableStateOf(false) }
    val session = remember(group.id) { UUID.randomUUID().toString() }
    var refresh by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var candidates by remember { mutableStateOf<PinnedGroupCandidates?>(null) }
    var loadError by remember { mutableStateOf("") }
    LaunchedEffect(group.id, refresh) {
        loading = true
        loadError = ""
        try {
            candidates = loadPinnedGroupCandidates(model, group.members, session)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadError = "读取成员候选失败，请重试。"
        } finally {
            loading = false
        }
    }
    val currentCandidates by rememberUpdatedState(candidates)
    DisposableEffect(model, group.id) {
        onDispose { closePinnedGroupCandidates(model, currentCandidates?.token.orEmpty(), session) }
    }
    var saving by remember { mutableStateOf(false) }
    var saveRequested by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val initiallySelected = remember(group.id) { group.members }
    val selectedIds = remember(selected) { selected.toHashSet() }
    val version = candidates?.token.orEmpty()
    val labels =
        remember(candidates) {
            candidates?.rows.orEmpty().flatMap { it.labels }.distinct().sorted()
        }
    LaunchedEffect(labels) { if (label !in labels) label = labels.firstOrNull().orEmpty() }
    val search = query.trim()
    // Key by the directory version, not its potentially 20,000-row structural equality.
    val filtered by
        produceState<PinnedMemberRows?>(
            null,
            version,
            category,
            search,
            label,
            onlySelected,
            selected,
        ) {
            val source = candidates?.rows.orEmpty()
            val selection = selected.toSet()
            value =
                withContext(Dispatchers.Default) {
                    val pinned = ArrayList<PaymentContact>()
                    val remaining = ArrayList<PaymentContact>()
                    val present = HashSet<String>()
                    for (row in source) {
                        val contact = row.contact
                        present += contact.id
                        val typeMatches =
                            when (category) {
                                1 -> row.friend
                                2 -> contact.group
                                3 -> row.official
                                4 -> row.friend && label in row.labels
                                else -> true
                            }
                        if (
                            typeMatches &&
                                (!onlySelected || contact.id in selection) &&
                                (search.isEmpty() ||
                                    contact.name.contains(search, true) ||
                                    row.aliases.contains(search, true))
                        ) {
                            if (contact.id in initiallySelected) pinned += contact
                            else remaining += contact
                        }
                    }
                    for (member in initiallySelected) {
                        if (member in present || onlySelected && member !in selection) continue
                        val missing = PaymentContact(member, member)
                        if (
                            (category == 0 ||
                                category == 2 && missing.group ||
                                category == 3 && member.startsWith("gh_")) &&
                                (search.isEmpty() || member.contains(search, true))
                        )
                            pinned += missing
                    }
                    PinnedMemberRows(
                        version,
                        label,
                        onlySelected,
                        category,
                        search,
                        pinned + remaining,
                    )
                }
        }
    val rows =
        filtered
            ?.takeIf {
                it.version == version &&
                    it.category == category &&
                    it.query == search &&
                    it.label == label &&
                    it.onlySelected == onlySelected
            }
            ?.contacts
    LaunchedEffect(saveRequested) {
        if (!saveRequested) return@LaunchedEffect
        saving = true
        val original = model.value(S.GROUPS)
        val snapshot = candidates
        val ids = selected
        val encoded =
            withContext(Dispatchers.Default) {
                val latest = Store.decode(original)
                val target = latest.firstOrNull { it.id == group.id && !it.fixed }
                if (target == null) null
                else
                    Store.encode(
                        latest.map {
                            if (it.id == group.id) it.copy(members = ids.toSet()) else it
                        }
                    )
            }
        val verified =
            if (snapshot == null || encoded == null || !S.GROUPS.accepts(encoded)) false
            else
                try {
                    verifyPinnedGroupCandidates(model, snapshot, session)
                } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                    false
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
        when {
            encoded == null -> error = "分组已被移除，请返回管理页。"
            !S.GROUPS.accepts(encoded) -> error = "所选成员超出容量，请减少选择。"
            model.value(S.GROUPS) != original -> error = "分组已更新，请重新保存。"
            model.busy || !verified -> error = "微信账户或候选已变化，请刷新名单后重试。"
            else -> {
                model.update(S.GROUPS, encoded)
                navigate(PinnedGroupNavigation.manageRoute)
            }
        }
        saving = false
        saveRequested = false
    }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("${group.name} · 选择成员", style = MaterialTheme.typography.titleLarge)
        PaymentChoiceRow("联系人类型", category, listOf("全部", "好友", "群聊", "公众号", "标签"), !saving) {
            category = it
        }
        if (category == 4)
            PaymentChoiceRow(
                "好友标签",
                labels.indexOf(label).coerceAtLeast(0),
                if (labels.isEmpty()) listOf("暂无标签") else labels,
                !saving && labels.isNotEmpty(),
            ) {
                label = labels[it]
            }
        PaymentChoiceRow("分组范围", if (onlySelected) 1 else 0, listOf("全部会话", group.name), !saving) {
            onlySelected = it == 1
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(128) },
            singleLine = true,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            placeholder = { Text("搜索昵称、群名称或 ID") },
        )
        Text("已选 ${selected.size} 项；已选但目录暂缺的成员仍会保留。", style = MaterialTheme.typography.bodySmall)
        if (loading || rows == null || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (loadError.isNotEmpty()) Text(loadError, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { refresh++ }, enabled = !saving && !loading) { Text("刷新名单") }
            val visibleIds = rows.orEmpty().map { it.id }.toSet()
            val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }
            TextButton(
                onClick = {
                    selected =
                        if (allSelected) selected.filterNot { it in visibleIds }
                        else (selected + visibleIds).distinct()
                },
                enabled = !saving && visibleIds.isNotEmpty(),
            ) {
                Text(if (allSelected) "取消全选" else "全选")
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(rows.orEmpty(), key = { it.id }) { contact ->
                val checked = contact.id in selectedIds
                fun toggle() {
                    selected = if (checked) selected - contact.id else selected + contact.id
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(
                        enabled = !saving && !model.busy,
                        role = Role.Checkbox,
                    ) {
                        toggle()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PaymentContactAvatar(model, contact)
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(contact.name.ifBlank { contact.id })
                        if (contact.name != contact.id)
                            Text(
                                contact.id,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                    }
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { toggle() },
                        enabled = !saving && !model.busy,
                    )
                }
            }
            if (rows?.isEmpty() == true && !loading) {
                item { Text("暂无匹配项", modifier = Modifier.padding(vertical = 16.dp)) }
            }
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { navigate(PinnedGroupNavigation.manageRoute) },
                enabled = !saving,
                modifier = Modifier.weight(1f),
            ) {
                Text("取消")
            }
            Button(
                onClick = { saveRequested = true },
                enabled =
                    !saving && !saveRequested && !model.busy && candidates != null && !loading,
                modifier = Modifier.weight(1f),
            ) {
                Text("保存")
            }
        }
    }
}
