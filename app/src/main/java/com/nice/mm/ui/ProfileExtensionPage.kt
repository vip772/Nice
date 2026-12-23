package com.nice.mm.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.core.config.SettingKey
import com.nice.mm.core.feature.ProfileExtensionSettings as S

/** Five independent switches; the same configuration drives backup and host installation. */
@Composable
internal fun ProfileExtensionPage(
    model: SettingsModel,
    section: String,
    navigate: (String) -> Unit,
) {
    if (section == "colors") {
        Text("资料页颜色", style = MaterialTheme.typography.headlineSmall)
        Text("默认颜色随微信主题变化，自定义颜色按设置显示", style = MaterialTheme.typography.bodyMedium)
        GradientEditor(model, S.ADD_COLOR, "添加时间颜色", 2)
        GradientEditor(model, S.REAL_COLOR, "实名尾字颜色", 3)
        GradientEditor(model, S.JOIN_COLOR, "进群时间颜色", 3)
        GradientEditor(model, S.INVITER_COLOR, "邀请人颜色", 3)
        return
    }
    if (section.isNotEmpty()) {
        Text("该功能入口不可用")
        return
    }
    Text("资料页扩展", style = MaterialTheme.typography.headlineSmall)
    ProfileSwitch(model, "显示微信 ID", S.SHOW_ID)
    ProfileSwitch(model, "显示添加时间", S.ADD_TIME)
    ProfileSwitch(model, "显示实名尾字", S.REAL_NAME)
    if (model.value(S.REAL_NAME)) ProfilePrefix(model)
    ProfileSwitch(model, "显示进群时间", S.JOIN_TIME)
    ProfileSwitch(model, "显示邀请人", S.INVITER)
    OutlinedCard(onClick = { navigate(S.ROUTE + "/colors") }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("显示颜色", style = MaterialTheme.typography.titleMedium)
            Text("添加时间支持双色，其余信息支持三色渐变", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ProfileSwitch(model: SettingsModel, title: String, key: SettingKey<Boolean>) {
    FeatureSwitchCard(title, model.value(key), !model.busy) { model.update(key, it) }
}

@Composable
private fun ProfilePrefix(model: SettingsModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    val saved = model.value(S.PREFIX)
    OutlinedButton(
        onClick = {
            draft = saved
            open = true
        },
        enabled = !model.busy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("实名前缀：${saved.trim().ifEmpty { S.DEFAULT_PREFIX }}")
    }
    if (open)
        NiceAlertDialog(
            purpose = DialogPurpose.Edit,
            onDismissRequest = { open = false },
            title = { Text("实名尾字前缀") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(1024) },
                    singleLine = true,
                    label = { Text("留空使用默认前缀") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                NiceDialogButton(
                    onClick = {
                        model.update(S.PREFIX, draft)
                        open = false
                    },
                    enabled = !model.busy,
                ) {
                    Text("确定")
                }
            },
            dismissButton = { NiceDialogButton(secondary = true, onClick = { open = false }) { Text("取消") } },
        )
}
