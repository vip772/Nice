package com.nice.mm.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import com.nice.mm.SettingsModel
import com.nice.mm.core.feature.AutoRedPacketSettings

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
    PaymentChoiceRow("铃声模式", mode, paymentChoices("hb_notify_sound_mode")!!, !model.busy) { selected ->
        if (selected == 1) audioPicker.launch(arrayOf("audio/*"))
        else systemPicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                reference.takeIf { mode == 0 && it.isNotBlank() }?.let(Uri::parse))
        })
    }
}
