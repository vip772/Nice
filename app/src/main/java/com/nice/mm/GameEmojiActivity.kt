package com.nice.mm

import android.os.Bundle
import android.os.Handler
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nice.mm.core.feature.GameEmojiResults
import com.nice.mm.runtime.config.ReceiverTransport
import com.nice.mm.ui.theme.NiceTheme

/** Independent Nice result card. Close it before replying so later send choices never overlap it. */
class GameEmojiActivity : ComponentActivity() {
    private var delivered = false
    private var dialogVisible by mutableStateOf(true)
    private val session = HostSession(this) { delivered = true; dialogVisible = false }
    private var target: ResultReceiver? = null
    private val dispatch = Handler(android.os.Looper.getMainLooper())

    private fun complete(value: Int) {
        if (delivered) return
        delivered = true
        dialogVisible = false
        val reply = target.takeIf { session.check() }
        target = null
        finish()
        if (reply != null && !dispatch.post { reply.send(value, null) }) reply.send(value, null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!session.attach(intent)) return
        @Suppress("DEPRECATION")
        val receiver = intent.getParcelableExtra<ResultReceiver>("game_reply")
        val type = intent.getIntExtra("game_type", 0)
        if (receiver == null || type !in 1..2) { delivered = true; finish(); return }
        target = receiver
        window.setBackgroundDrawableResource(android.R.color.transparent)
        val page = java.lang.ref.WeakReference(this)
        val dismiss = object : ResultReceiver(Handler(mainLooper)) {
            override fun onReceiveResult(code: Int, data: Bundle?) { page.get()?.complete(-1) }
        }
        receiver.send(100, Bundle().apply { putParcelable("dismiss", ReceiverTransport.remote(dismiss)) })
        setContent {
            NiceTheme {
                BackHandler { complete(-1) }
                if (dialogVisible) AlertDialog(
                    onDismissRequest = { complete(-1) },
                    title = { Text(if (type == 2) "选择骰子点数" else "选择猜拳结果") },
                    text = {
                        Column {
                            GameEmojiResults.forType(type).forEach { result ->
                                TextButton(onClick = { complete(result.value()) }, modifier = Modifier.fillMaxWidth()) {
                                    Text(result.label())
                                }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = { TextButton(onClick = { complete(-1) }) { Text("取消") } }
                )
            }
        }
    }

    override fun onResume() { super.onResume(); session.check() }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        if (session.check()) super.dispatchTouchEvent(event) else true

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        if (session.check()) super.dispatchKeyEvent(event) else true

    override fun onDestroy() {
        if (isFinishing && !delivered) complete(-1)
        target = null
        session.close()
        super.onDestroy()
    }
}