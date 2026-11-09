package com.nice.mm

import android.os.Bundle
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.config.ReceiverTransport
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.nice.mm.ui.NiceApp
import com.nice.mm.ui.theme.NiceTheme

class MainActivity : ComponentActivity() {
    private val model: SettingsModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        connectHost(intent)
        enableEdgeToEdge()
        setContent { NiceTheme { NiceApp(model) } }
    }
    @Suppress("DEPRECATION")
    private fun connectHost(source: Intent?) {
        val ready = source?.getParcelableExtra<ResultReceiver>("com.nice.mm.CONNECT") ?: return
        source.removeExtra("com.nice.mm.CONNECT")
        // Grant only the configuration URI to the supported host; provider still checks calling UID.
        try {
            grantUriPermission("com.tencent.mm", ConfigStore.URI, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: RuntimeException) {
            model.connectionFailed()
            return
        }
        val page = java.lang.ref.WeakReference(this)
        val reply = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                val current = page.get() ?: return
                if (!current.isFinishing && !current.isDestroyed) {
                    if (resultCode == 0) current.model.reload() else current.model.connectionFailed()
                }
            }
        }
        model.attachHost(ready)
        ready.send(0, Bundle().apply { putParcelable("reply", ReceiverTransport.remote(reply)) })
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        connectHost(intent)
    }
    override fun onResume() {
        super.onResume()
        model.reload()
    }
}
