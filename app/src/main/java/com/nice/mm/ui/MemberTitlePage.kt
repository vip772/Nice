package com.nice.mm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.MemberTitleSettings as S
import com.nice.mm.core.membertitle.MemberTitleModel

/** Settings page for the independent group-member title feature. */
@Composable
internal fun MemberTitlePage(model: SettingsModel) {
    val savedOwner = model.value(S.OWNER_TITLE)
    val savedAdmin = model.value(S.ADMIN_TITLE)
    val savedMember = model.value(S.MEMBER_TITLE)
    var ownerTitle by remember(savedOwner) { mutableStateOf(savedOwner) }
    var adminTitle by remember(savedAdmin) { mutableStateOf(savedAdmin) }
    var memberTitle by remember(savedMember) { mutableStateOf(savedMember) }
    val savedOwnerColor = model.value(S.OWNER_COLOR)
    val savedAdminColor = model.value(S.ADMIN_COLOR)
    val savedMemberColor = model.value(S.MEMBER_COLOR)
    val savedCustomColor = model.value(S.CUSTOM_COLOR)
    val savedOwnerTextColor = model.value(S.OWNER_TEXT_COLOR)
    val savedAdminTextColor = model.value(S.ADMIN_TEXT_COLOR)
    val savedMemberTextColor = model.value(S.MEMBER_TEXT_COLOR)
    val savedCustomTextColor = model.value(S.CUSTOM_TEXT_COLOR)
    var ownerColor by remember(savedOwnerColor) { mutableStateOf(savedOwnerColor) }
    var adminColor by remember(savedAdminColor) { mutableStateOf(savedAdminColor) }
    var memberColor by remember(savedMemberColor) { mutableStateOf(savedMemberColor) }
    var customColor by remember(savedCustomColor) { mutableStateOf(savedCustomColor) }
    var ownerTextColor by remember(savedOwnerTextColor) { mutableStateOf(savedOwnerTextColor) }
    var adminTextColor by remember(savedAdminTextColor) { mutableStateOf(savedAdminTextColor) }
    var memberTextColor by remember(savedMemberTextColor) { mutableStateOf(savedMemberTextColor) }
    var customTextColor by remember(savedCustomTextColor) { mutableStateOf(savedCustomTextColor) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(S.TITLE, style = MaterialTheme.typography.headlineSmall)
        PaymentSwitchRow("启用群员头衔", model.value(S.ENABLED), !model.busy) {
            model.update(S.ENABLED, it)
        }
        PaymentSwitchRow("显示普通群员头衔", model.value(S.SHOW_MEMBER), !model.busy) {
            model.update(S.SHOW_MEMBER, it)
        }
        Text(
            "群聊昵称行显示群主、管理员或群员头衔；颜色支持单色和水平渐变。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("头衔名称", style = MaterialTheme.typography.titleMedium)
                TitleDraftField("群主头衔", ownerTitle, !model.busy) { ownerTitle = MemberTitleModel.cleanTitle(it) }
                TitleDraftField("管理员头衔", adminTitle, !model.busy) { adminTitle = MemberTitleModel.cleanTitle(it) }
                TitleDraftField("群员头衔", memberTitle, !model.busy) { memberTitle = MemberTitleModel.cleanTitle(it) }
                OutlinedButton(
                    onClick = {
                        model.updateAll(
                            mapOf(
                                S.OWNER_TITLE to MemberTitleModel.cleanTitle(ownerTitle).ifEmpty { S.OWNER_TITLE.defaultValue() },
                                S.ADMIN_TITLE to MemberTitleModel.cleanTitle(adminTitle).ifEmpty { S.ADMIN_TITLE.defaultValue() },
                                S.MEMBER_TITLE to MemberTitleModel.cleanTitle(memberTitle).ifEmpty { S.MEMBER_TITLE.defaultValue() },
                                S.OWNER_COLOR to MemberTitleModel.cleanColorSpec(ownerColor).ifEmpty { S.OWNER_COLOR.defaultValue() },
                                S.ADMIN_COLOR to MemberTitleModel.cleanColorSpec(adminColor).ifEmpty { S.ADMIN_COLOR.defaultValue() },
                                S.MEMBER_COLOR to MemberTitleModel.cleanColorSpec(memberColor).ifEmpty { S.MEMBER_COLOR.defaultValue() },
                                S.CUSTOM_COLOR to MemberTitleModel.cleanColorSpec(customColor).ifEmpty { S.CUSTOM_COLOR.defaultValue() },
                                S.OWNER_TEXT_COLOR to MemberTitleModel.cleanColorSpec(ownerTextColor).ifEmpty { S.OWNER_TEXT_COLOR.defaultValue() },
                                S.ADMIN_TEXT_COLOR to MemberTitleModel.cleanColorSpec(adminTextColor).ifEmpty { S.ADMIN_TEXT_COLOR.defaultValue() },
                                S.MEMBER_TEXT_COLOR to MemberTitleModel.cleanColorSpec(memberTextColor).ifEmpty { S.MEMBER_TEXT_COLOR.defaultValue() },
                                S.CUSTOM_TEXT_COLOR to MemberTitleModel.cleanColorSpec(customTextColor).ifEmpty { S.CUSTOM_TEXT_COLOR.defaultValue() },
                            ),
                        )
                    },
                    enabled = !model.busy && (
                        titleDraftChanged(ownerTitle, savedOwner, adminTitle, savedAdmin, memberTitle, savedMember) ||
                            ownerColor != savedOwnerColor || adminColor != savedAdminColor || memberColor != savedMemberColor ||
                            customColor != savedCustomColor || ownerTextColor != savedOwnerTextColor ||
                            adminTextColor != savedAdminTextColor || memberTextColor != savedMemberTextColor ||
                            customTextColor != savedCustomTextColor
                        ),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("保存设置") }
            }
        }

        Text("头衔背景颜色", style = MaterialTheme.typography.titleMedium)
        GradientEditor(value = ownerColor, defaultValue = S.OWNER_COLOR.defaultValue(), title = "群主颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { ownerColor = it }
        GradientEditor(value = adminColor, defaultValue = S.ADMIN_COLOR.defaultValue(), title = "管理员颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { adminColor = it }
        GradientEditor(value = memberColor, defaultValue = S.MEMBER_COLOR.defaultValue(), title = "群员颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { memberColor = it }
        GradientEditor(value = customColor, defaultValue = S.CUSTOM_COLOR.defaultValue(), title = "自定义头衔颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { customColor = it }

        Text("头衔文字颜色", style = MaterialTheme.typography.titleMedium)
        GradientEditor(value = ownerTextColor, defaultValue = S.OWNER_TEXT_COLOR.defaultValue(), title = "群主文字颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { ownerTextColor = it }
        GradientEditor(value = adminTextColor, defaultValue = S.ADMIN_TEXT_COLOR.defaultValue(), title = "管理员文字颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { adminTextColor = it }
        GradientEditor(value = memberTextColor, defaultValue = S.MEMBER_TEXT_COLOR.defaultValue(), title = "群员文字颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { memberTextColor = it }
        GradientEditor(value = customTextColor, defaultValue = S.CUSTOM_TEXT_COLOR.defaultValue(), title = "自定义头衔文字颜色", colorStops = 2, enabled = !model.busy, collapseDuplicate = true) { customTextColor = it }
    }
}

@Composable
private fun TitleDraftField(
    label: String,
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun titleDraftChanged(
    owner: String,
    savedOwner: String,
    admin: String,
    savedAdmin: String,
    member: String,
    savedMember: String,
): Boolean = owner != savedOwner || admin != savedAdmin || member != savedMember
