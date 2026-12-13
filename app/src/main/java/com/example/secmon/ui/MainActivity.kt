package com.example.secmon.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private lateinit var state: AppState
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (::state.isInitialized) state.refresh()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = AppState(this)
        if (state.store.bridgeOn) state.bridge.start()
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 31) perms += Manifest.permission.BLUETOOTH_SCAN
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        permLauncher.launch(perms.toTypedArray())
        if (state.scanning) state.updateScanning(true)
        setContent { SecMonApp(state) }
    }
}

@Composable
fun SecMonApp(state: AppState) {
    var tab by remember { mutableStateOf("home") }
    val tabs = listOf("home" to "Home", "network" to "Network", "map" to "OSINT Map",
        "timeline" to "Timeline", "console" to "Console")
    // Insets: status + navigation bars padded; IME handled per-screen (Console imePadding).
    // Bottom bar is never gated on IME — the v0.47 false-hide bug cannot recur.
    Column(Modifier.fillMaxSize().background(Mx.Bg).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.weight(1f)) {
            if (state.panel != null) PanelHost(state) else when (tab) {
                "home" -> HomeScreen(state) { tab = it }
                "network" -> NetworkScreen(state)
                "map" -> MapScreen(state)
                "timeline" -> TimelineScreen(state)
                "console" -> ConsoleScreen(state)
            }
        }
        Row(Modifier.fillMaxWidth().background(Mx.Panel).padding(vertical = 6.dp)) {
            tabs.forEach { (id, label) ->
                val sel = tab == id && state.panel == null
                Column(Modifier.weight(1f).heightIn(min = 56.dp)
                    .clickable { tab = id; state.panel = null }
                    .semantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(if (sel) "●" else "○", color = if (sel) Mx.Phosphor else Mx.Dim, fontSize = 12.sp)
                    Text(label, color = if (sel) Mx.Phosphor else Mx.Dim, fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}
