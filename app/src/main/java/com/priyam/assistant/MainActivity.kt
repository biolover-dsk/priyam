package com.priyam.assistant

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SetupScreen(
                        onEnableAccessibility = { openAccessibilitySettings() },
                        onEnableNotificationAccess = { openNotificationAccessSettings() },
                        onStartPriyam = { requestMicAndStart() }
                    )
                }
            }
        }
    }

    private fun requestMicAndStart() {
        micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun startVoiceService() {
        val intent = Intent(this, PriyamVoiceService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openNotificationAccessSettings() {
        startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
    }
}

@Composable
fun SetupScreen(
    onEnableAccessibility: () -> Unit,
    onEnableNotificationAccess: () -> Unit,
    onStartPriyam: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Priyam Setup", style = MaterialTheme.typography.headlineMedium)
        Text("1) Accessibility service ON karo (taaki Priyam apps me click/type kar sake)")
        Button(onClick = onEnableAccessibility) { Text("Open Accessibility Settings") }

        Text("2) Notification access ON karo (taaki Priyam WhatsApp messages padh sake)")
        Button(onClick = onEnableNotificationAccess) { Text("Open Notification Access") }

        val context = LocalContext.current
        var key by remember { mutableStateOf(context.getSharedPreferences("priyam", android.content.Context.MODE_PRIVATE).getString("gemini_key", "") ?: "") }
        Text("3) Gemini API key daalo (AI brain ke liye)")
        OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Gemini API Key") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { context.getSharedPreferences("priyam", android.content.Context.MODE_PRIVATE).edit().putString("gemini_key", key.trim()).apply() }) { Text("Save Key") }
        Text("4) Mic permission do aur Priyam start karo")
        Button(onClick = onStartPriyam) { Text("Start Priyam") }
    }
}
