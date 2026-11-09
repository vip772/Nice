package com.nice.mm

import android.os.Bundle
import android.os.ResultReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nice.mm.ui.theme.NiceTheme

/** Translucent Compose surface; no host theme or framework AlertDialog is involved. */
class EmojiChoiceActivity : ComponentActivity() {
    private var delivered = false
    private val session = HostSession(this) { delivered = true }
    @Suppress("DEPRECATION")
    private fun finishChoice(index: Int) {
        if (!delivered && session.check()) {
            delivered = true
            intent.getParcelableExtra<ResultReceiver>("choice")?.send(index, null)
        }
        finish()
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!session.attach(intent)) return
        window.setBackgroundDrawableResource(android.R.color.transparent)
        @Suppress("DEPRECATION")
        val target = intent.getParcelableExtra<ResultReceiver>("choice")
        if (target == null) { finish(); return }
        val page = java.lang.ref.WeakReference(this)
        val dismiss = object : ResultReceiver(android.os.Handler(mainLooper)) {
            override fun onReceiveResult(code: Int, data: Bundle?) { page.get()?.finishChoice(-1) }
        }
        target.send(2, Bundle().apply {
            putParcelable("dismiss", com.nice.mm.runtime.config.ReceiverTransport.remote(dismiss))
        })
        setContent {
            NiceTheme {
                BackHandler { finishChoice(-1) }
                Box(
                    Modifier.fillMaxSize().clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { finishChoice(-1) }
                    ), contentAlignment = Alignment.Center
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button(onClick = { finishChoice(0) }, shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD8E8), contentColor = Color(0xFF651C40))) {
                            Text("普通")
                        }
                        Button(onClick = { finishChoice(1) }, shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFDDB6), contentColor = Color(0xFF4A2800))) {
                            Text("艾特")
                        }
                    }
                }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        session.check()
    }
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (!session.check()) return true
        return super.dispatchTouchEvent(event)
    }
    // Framework Window.Callback override; retain AndroidX dispatch after the session guard.
    // AndroidX core restricts its implementation; this override must delegate to it.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (!session.check()) return true
        return super.dispatchKeyEvent(event)
    }
    override fun onDestroy() {
        if (isFinishing && !delivered) finishChoice(-1)
        session.close()
        super.onDestroy()
    }
}
