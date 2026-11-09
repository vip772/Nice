package com.nice.mm

import android.os.Bundle
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nice.mm.ui.theme.NiceTheme

/** Translucent Compose surface; no host theme or framework AlertDialog is involved. */
class EmojiChoiceActivity : ComponentActivity() {
    private var delivered = false
    @Suppress("DEPRECATION")
    private fun finishChoice(index: Int) {
        if (!delivered) {
            delivered = true
            intent.getParcelableExtra<ResultReceiver>("choice")?.send(index, null)
        }
        finish()
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        @Suppress("DEPRECATION")
        val target = intent.getParcelableExtra<ResultReceiver>("choice")
        val page = java.lang.ref.WeakReference(this)
        val dismiss = object : ResultReceiver(android.os.Handler(mainLooper)) {
            override fun onReceiveResult(code: Int, data: Bundle?) { page.get()?.finishChoice(-1) }
        }
        target?.send(2, Bundle().apply {
            putParcelable("dismiss", com.nice.mm.runtime.config.ReceiverTransport.remote(dismiss))
        })
        setContent {
            NiceTheme {
                BackHandler { finishChoice(-1) }
                AlertDialog(
                    onDismissRequest = { finishChoice(-1) },
                    title = { Text("发送表情") },
                    text = { Text("普通发送保持原样；艾特发送会提醒最多499位其他群成员。") },
                    confirmButton = {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { finishChoice(0) }, shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD8E8), contentColor = Color(0xFF651C40))) {
                                Text("普通")
                            }
                            Button(onClick = { finishChoice(1) }, shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFDDB6), contentColor = Color(0xFF4A2800))) {
                                Text("艾特")
                            }
                        }
                    },
                    dismissButton = { TextButton(onClick = { finishChoice(-1) }) { Text("取消") } }
                )
            }
        }
    }
    override fun onDestroy() {
        if (isFinishing && !delivered) finishChoice(-1)
        super.onDestroy()
    }
}
