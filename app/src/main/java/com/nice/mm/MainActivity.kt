package com.nice.mm

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
    private var requestedRoute by androidx.compose.runtime.mutableStateOf<String?>(null)
    private val model: SettingsModel by viewModels()
    private val session = HostSession(this) { model.detachHost() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!session.attach(intent)) return
        connectHost(intent)
        requestedRoute = intent?.getStringExtra("com.nice.mm.ROUTE")
        enableEdgeToEdge()
        setContent {
            val returnToHost = model.pluginSettingsReturn
            LaunchedEffect(returnToHost) {
                if (returnToHost && model.consumePluginSettingsReturn() && session.check()) finish()
            }
            if (model.monetThemeResolved) NiceTheme(model.monetTheme) { NiceApp(model, requestedRoute) }
        }
    }
    @Suppress("DEPRECATION")
    private fun connectHost(source: Intent?) {
        val ready = source?.getParcelableExtra<ResultReceiver>("com.nice.mm.CONNECT") ?: return
        source.removeExtra("com.nice.mm.CONNECT")
        model.attachHost(ready)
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
                if (!current.isFinishing && !current.isDestroyed && current.session.check() && current.model.isAttachedHost(ready)) {
                    if (resultCode == 0) { current.model.connectionRestored(); current.model.reload() }
                    else current.model.connectionFailed()
                }
            }
        }
        ready.send(0, Bundle().apply { putParcelable("reply", ReceiverTransport.remote(reply)) })
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedRoute = intent.getStringExtra("com.nice.mm.ROUTE")
        model.detachHost()
        if (session.attach(intent)) connectHost(intent)
    }
    override fun onStart() {
        super.onStart()
        if (session.check()) model.startObserving()
    }
    override fun onStop() {
        model.stopObserving()
        super.onStop()
    }
    override fun onResume() {
        super.onResume()
        if (session.check()) {
            model.refreshLicense()
            model.reload()
            model.preparePaymentContacts()
            model.pluginsResumed()
        }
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
        session.close()
        if (isFinishing) model.detachHost()
        super.onDestroy()
    }
}
