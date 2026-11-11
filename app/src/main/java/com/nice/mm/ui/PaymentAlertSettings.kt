package com.nice.mm.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoRedPacketSettings
import com.nice.mm.core.feature.PaymentVibrationPattern

@Composable
internal fun PaymentSoundSettings(model: SettingsModel) {
    val snapshot = AutoRedPacketSettings.snapshot(model.configuration)
    if (!snapshot.getBoolean("hb_notify_sound_enable", false)) return
    val mode = snapshot.getInt("hb_notify_sound_mode", 0)
    val reference = snapshot.getString("hb_notify_sound_uri", "")
    val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            model.selectPaymentRingtone(uri, false)
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.selectPaymentRingtone(uri, true)
    }
    PaymentChoiceRow("铃声模式", mode, paymentChoices("hb_notify_sound_mode")!!, !model.busy) {
        model.savePaymentSettings(mapOf("hb_notify_sound_mode" to it, "hb_notify_sound_uri" to ""))
    }
    Row {
        TextButton(enabled = !model.busy, onClick = {
            if (mode == 1) audioPicker.launch(arrayOf("audio/*"))
            else systemPicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, reference.takeIf { it.isNotBlank() }?.let(Uri::parse))
            })
        }) { Text(if (mode == 1) "选择自定义铃声" else "选择系统铃声") }
        TextButton(enabled = !model.busy && (mode == 0 || reference.isNotBlank()), onClick = { model.previewPaymentRingtone(reference) }) { Text("试听") }
        TextButton(onClick = model::stopPaymentRingtone) { Text("停止") }
    }
    DisposableEffect(model) { onDispose { model.stopPaymentRingtone() } }
}

@Suppress("DEPRECATION")
@Composable
internal fun PaymentVibrationSettings(model: SettingsModel) {
    val snapshot = AutoRedPacketSettings.snapshot(model.configuration)
    if (!snapshot.getBoolean("hb_notify_vibrate_enable", false)) return
    val mode = snapshot.getInt("hb_notify_vibrate_mode", 0)
    val pattern = snapshot.getString("hb_notify_vibrate_pattern", "0,180,80,180")
    val context = LocalContext.current
    val vibrator = remember(context) { context.getSystemService(Vibrator::class.java) }
    PaymentChoiceRow("振动模式", mode, paymentChoices("hb_notify_vibrate_mode")!!, !model.busy) {
        model.savePaymentSettings(mapOf("hb_notify_vibrate_mode" to it))
    }
    if (mode == 1) {
        var draft by rememberSaveable(pattern) { mutableStateOf(pattern) }
        val valid = PaymentVibrationPattern.valid(draft)
        OutlinedTextField(value = draft, onValueChange = { if (it.length <= 160) draft = it },
            label = { Text("节奏（停顿、振动，毫秒）") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            enabled = !model.busy, isError = !valid)
        if (draft != pattern) TextButton(enabled = valid && !model.busy, onClick = {
            model.savePaymentSettings(mapOf("hb_notify_vibrate_pattern" to draft))
        }) { Text("保存") }
    }
    TextButton(enabled = vibrator?.hasVibrator() == true, onClick = {
        runCatching {
            vibrator?.cancel()
            val effect = if (mode == 0) VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE)
                else VibrationEffect.createWaveform(PaymentVibrationPattern.parse(pattern), -1)
            vibrator?.vibrate(effect)
        }
    }) { Text("试振") }
    DisposableEffect(vibrator) { onDispose { vibrator?.cancel() } }
}