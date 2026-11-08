package com.nice.mm

import android.os.Bundle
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
        enableEdgeToEdge()
        setContent { NiceTheme { NiceApp(model) } }
    }
    override fun onResume() {
        super.onResume()
        model.reload()
    }
}
