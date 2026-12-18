package com.example.secmon.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var state: AppState
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (::state.isInitialized) { state.scanner.startBle(forceRestart = true); state.refresh() }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent); setIntent(intent); handleDeepLink(intent)
    }
    /** Token inject compatibility: core://connect?token=… and legacy
     *  verdeportal://connect?token=… Token saved encrypted, never shown. */
    private fun handleDeepLink(intent: android.content.Intent?) {
        // Packet Lab: share/open btsnoop_hci.log into CORE.
        val stream: android.net.Uri? = when (intent?.action) {
            android.content.Intent.ACTION_SEND ->
                @Suppress("DEPRECATION") intent.getParcelableExtra<android.net.Uri>(
                    android.content.Intent.EXTRA_STREAM)
            android.content.Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (stream != null && ::state.isInitialized) {
            state.importPacketLabUri(stream); return
        }
        if (intent?.data?.host == "status" || intent?.getBooleanExtra("status_float", false) == true) {
            val msg = com.example.secmon.core.StatusFloat.start(this)
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (intent?.data?.host == "repair" || intent?.getBooleanExtra("core_repair", false) == true) {
            if (::state.isInitialized) {
                val out = state.enqueueRemedy(
                    com.example.secmon.core.StatusLogic.REPAIR_CMD, "Status widget repair")
                android.widget.Toast.makeText(this,
                    "REPAIR queued · $out", android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }
        if (intent?.data?.host == "float" || intent?.getBooleanExtra("float_cam", false) == true) {
            val msg = com.example.secmon.core.FloatCam.start(this)
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val token = intent?.data?.getQueryParameter("token") ?: return
        if (::state.isInitialized && token.length >= 16) state.verdeConnect(token)
    }
    override fun onResume() {
        super.onResume()
        // NFC tag sniff: foreground reader mode, UID + tech list only.
        runCatching {
            android.nfc.NfcAdapter.getDefaultAdapter(this)?.enableReaderMode(this,
                { tag ->
                    val uid = tag.id?.joinToString("") { "%02x".format(it) } ?: ""
                    val techs = tag.techList?.toList() ?: emptyList()
                    runOnUiThread { if (::state.isInitialized) state.onNfcTag(uid, techs) }
                },
                android.nfc.NfcAdapter.FLAG_READER_NFC_A or android.nfc.NfcAdapter.FLAG_READER_NFC_B or
                android.nfc.NfcAdapter.FLAG_READER_NFC_F or android.nfc.NfcAdapter.FLAG_READER_NFC_V,
                null)
        }
    }
    override fun onPause() {
        runCatching { android.nfc.NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this) }
        super.onPause()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = AppState(this)
        // Plug-and-play: wizard asks one-by-one with why; no permission blast on first run.
        state.requestPerms = { perms -> permLauncher.launch(perms.toTypedArray()) }
        if (state.store.bridgeOn) state.autoConnectBridge()
        if (state.scanning) state.updateScanning(true)
        handleDeepLink(intent)
        setContent { SecMonApp(state) }
    }
}

@Composable
// CORE unified shell
fun SecMonApp(state: AppState) {
    var tab by remember { mutableStateOf("home") }
    val labels = mapOf("home" to "Home", "scan" to "Scan", "verde" to "Verde",
        "devices" to "Devices", "exec" to "Exec",
        "network" to "Network", "map" to "OSINT", "timeline" to "Timeline")
    val haptic = LocalHapticFeedback.current
    // Insets: status + navigation bars padded.
    // Bottom bar is never gated on IME — the v0.47 false-hide bug cannot recur.
    Column(Modifier.fillMaxSize().carbonWeave(Mx.Bg).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.weight(1f)) {
            when {
                state.showSetup -> SetupScreen(state)
                state.panel != null -> PanelHost(state)
                else -> when (tab.substringBefore(":")) {
                    "home" -> HomeScreen(state) { tab = it }
                    "scan", "network", "map" -> key(tab) {
                        ScanScreen(state, tab.substringAfter(":", "digest")) }
                    "verde" -> VerdeScreen(state)
                    "devices", "timeline" -> key(tab) {
                        DevicesScreen(state, tab.substringAfter(":", "devices")) }
                    "exec" -> ExecutiveScreen(state) { tab = it }
                    else -> HomeScreen(state) { tab = it }
                }
            }
        }
        // Bottom nav: Cody's structure by default, long-press drag sideways to reorder.
        Row(Modifier.fillMaxWidth().carbonWeave(Mx.Panel, 20f).redStripe(14f).padding(vertical = 6.dp)) {
            state.navOrder.forEachIndexed { index, id ->
                val label = labels[id] ?: id
                val sel = tab.substringBefore(":") == id && state.panel == null && !state.showSetup
                val currentIndex by rememberUpdatedState(index)
                var dragX by remember(id) { mutableStateOf(0f) }
                var dragging by remember(id) { mutableStateOf(false) }
                Column(Modifier.weight(1f).heightIn(min = 56.dp)
                    .zIndex(if (dragging) 2f else 0f)
                    .offset { IntOffset(if (dragging) dragX.roundToInt() else 0, 0) }
                    .scale(if (dragging) 1.08f else 1f)
                    .clickable { tab = id; state.panel = null; state.showSetup = false }
                    .pointerInput(id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                dragging = true; dragX = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragEnd = { dragging = false; dragX = 0f },
                            onDragCancel = { dragging = false; dragX = 0f },
                        ) { change, drag ->
                            change.consume()
                            dragX += drag.x
                            val stepPx = 120f
                            if (dragX > stepPx && currentIndex < state.navOrder.lastIndex) {
                                state.reorder("nav", currentIndex, currentIndex + 1); dragX = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (dragX < -stepPx && currentIndex > 0) {
                                state.reorder("nav", currentIndex, currentIndex - 1); dragX = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                    .semantics { contentDescription = "$label — long-press drag to reorder" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text(if (sel) "●" else "○", color = if (sel) Mx.StripeHi else Mx.Dim, fontSize = 12.sp)
                    Text(label, color = if (sel) Mx.Text else Mx.Dim, fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}
