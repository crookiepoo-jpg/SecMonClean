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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** v4.0.2 audit: AppState held in a ViewModel - survives rotation /
 *  dark-mode / font-scale recreation; onCleared cancels its scopes. */
class CoreViewModel(app: android.app.Application) :
    androidx.lifecycle.AndroidViewModel(app) {
    val state = AppState(app)
    override fun onCleared() { state.close() }
}

class MainActivity : ComponentActivity() {
    private lateinit var state: AppState
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (::state.isInitialized) com.example.secmon.core.CrashGuard.guard(
                this, "perms", Unit) { 
                if (it[state.termuxPerm] == true) state.startTermuxHelper()
                else if (it.keys.any { p -> p != state.termuxPerm }) {
                    state.scanner.startBle(); state.refresh() } }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent); setIntent(intent)
        com.example.secmon.core.CrashGuard.install(this)
        com.example.secmon.core.CrashGuard.guard(this, "deeplink", Unit) {
            handleDeepLink(intent) }
    }
    /** Token inject compatibility: core://connect?token=… and legacy
     *  verdeportal://connect?token=… Token saved encrypted, never shown. */
    private fun handleDeepLink(intent: android.content.Intent?) {
        // Packet Lab: share/open btsnoop_hci.log into CORE.
        val stream: android.net.Uri? = when (intent?.action) {
            android.content.Intent.ACTION_SEND ->
                @Suppress("DEPRECATION") intent.getParcelableExtra<android.net.Uri>(
                    android.content.Intent.EXTRA_STREAM)
            // core:// links are VIEW too: only real files are captures.
            android.content.Intent.ACTION_VIEW ->
                intent.data?.takeIf { it.scheme == "content" || it.scheme == "file" }
            else -> null
        }
        if (stream != null && ::state.isInitialized) {
            state.importPacketLabUri(stream); return
        }
        if (intent?.data?.host == "status" || intent?.getBooleanExtra("status_float", false) == true) {
            val msg = com.example.secmon.core.StatusFloat.start(this)
            com.example.secmon.core.Notify.toast(this, msg)
            return
        }
        if (intent?.data?.host == "repair" || intent?.getBooleanExtra("core_repair", false) == true) {
            if (::state.isInitialized) {
                val s = state
                val run = {
                    val out = s.enqueueRemedy(
                        com.example.secmon.core.StatusLogic.REPAIR_CMD, "Status widget repair")
                    s.toast("REPAIR queued · $out")
                }
                // Our own widget runs at once; any other app or page must ask.
                if (intent?.getStringExtra("core_nonce") ==
                    com.example.secmon.core.StatusFloat.nonce(this)) run()
                else s.pendingLink = "A link wants CORE to repair the verde node." to run
            }
            return
        }
        // v4.0.20: core://float (verde cam) removed — deep link is a
        // no-op; DVR is the camera source, verde is server only.
        if (intent?.data?.host == "float") return
        val token = intent?.data?.getQueryParameter("token") ?: return
        if (::state.isInitialized && token.length >= 16) {
            val s = state
            s.pendingLink = ("A link wants to replace your Verde token. " +
                "Allow only if you just opened a pairing link yourself.") to
                { s.verdeConnect(token) }
        }
    }
    override fun onResume() {
        super.onResume()
        // NFC tag sniff: foreground reader mode, UID + tech list only.
        runCatching {
            // v3.7.1 NFC reader live: all techs + NDEF text/URI read +
            // armed own-tag write. SKIP_NDEF_CHECK off so NDEF is parsed.
            android.nfc.NfcAdapter.getDefaultAdapter(this)?.enableReaderMode(this,
                { tag -> com.example.secmon.core.CrashGuard.guard(this, "nfc", Unit) {
                    handleNfcTag(tag) } },
                android.nfc.NfcAdapter.FLAG_READER_NFC_A or android.nfc.NfcAdapter.FLAG_READER_NFC_B or
                android.nfc.NfcAdapter.FLAG_READER_NFC_F or android.nfc.NfcAdapter.FLAG_READER_NFC_V or
                android.nfc.NfcAdapter.FLAG_READER_NFC_BARCODE,
                null)
        }
    }
    /** NFC tap (binder thread): read NDEF text/URI, or write if armed. */
    private fun handleNfcTag(tag: android.nfc.Tag) {
        val uid = tag.id?.joinToString("") { "%02x".format(it) } ?: ""
        val techs = tag.techList?.toList() ?: emptyList()
        if (!::state.isInitialized) return
        val pending = state.nfcWritePending
        if (com.example.secmon.core.NfcLogic.tapAction(pending) == "write") {
            val (ok, detail) = writeNdef(tag, pending)
            runOnUiThread { state.onNfcWriteResult(ok, detail) }
            return
        }
        var detail = ""
        runCatching {
            val ndef = android.nfc.tech.Ndef.get(tag)
            val msg = ndef?.cachedNdefMessage
            if (msg != null) {
                detail = msg.records.mapNotNull { r ->
                    when {
                        r.tnf == android.nfc.NdefRecord.TNF_WELL_KNOWN &&
                            r.type.contentEquals(android.nfc.NdefRecord.RTD_TEXT) ->
                            "text=" + com.example.secmon.core.NfcLogic
                                .decodeTextRecord(r.payload)
                        r.tnf == android.nfc.NdefRecord.TNF_WELL_KNOWN &&
                            r.type.contentEquals(android.nfc.NdefRecord.RTD_URI) ->
                            "uri=" + com.example.secmon.core.NfcLogic
                                .decodeUriRecord(r.payload)
                        r.tnf == android.nfc.NdefRecord.TNF_MIME_MEDIA ->
                            "mime=" + String(r.type, Charsets.UTF_8) +
                                " " + r.payload.size + "B"
                        else -> null
                    }
                }.joinToString(" · ")
                if (ndef != null) detail += (if (detail.isBlank()) "" else " · ") +
                    "ndef writable=${ndef.isWritable} max=${ndef.maxSize}B"
            } else if (ndef != null) detail = "ndef empty writable=${ndef.isWritable}"
        }
        runOnUiThread { state.onNfcTag(uid, techs, detail) }
    }
    private fun writeNdef(tag: android.nfc.Tag, text: String): Pair<Boolean, String> {
        val record = android.nfc.NdefRecord.createTextRecord("en", text)
        val msg = android.nfc.NdefMessage(arrayOf(record))
        val ndef = android.nfc.tech.Ndef.get(tag)
        if (ndef != null) return runCatching {
            ndef.connect()
            try {
                if (!ndef.isWritable) return false to "tag is read-only"
                if (msg.byteArrayLength > ndef.maxSize)
                    return false to "message ${msg.byteArrayLength}B > tag max ${ndef.maxSize}B"
                ndef.writeNdefMessage(msg)
                true to "wrote text record (${msg.byteArrayLength}B)"
            } finally { runCatching { ndef.close() } }
        }.getOrElse { false to "${it.javaClass.simpleName}: ${it.message ?: ""}" }
        val fmt = android.nfc.tech.NdefFormatable.get(tag)
            ?: return false to "tag is not NDEF/NdefFormatable (${tag.techList?.joinToString(",")})"
        return runCatching {
            fmt.connect()
            try { fmt.format(msg); true to "formatted + wrote text record" }
            finally { runCatching { fmt.close() } }
        }.getOrElse { false to "${it.javaClass.simpleName}: ${it.message ?: ""}" }
    }
    override fun onPause() {
        runCatching { android.nfc.NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this) }
        super.onPause()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v3.9.8 crash guard first: log capture before anything risky.
        com.example.secmon.core.CrashGuard.install(this)
        val bootErr = runCatching { state = androidx.lifecycle.ViewModelProvider(this)[CoreViewModel::class.java].state }.exceptionOrNull()
        if (bootErr != null) {
            com.example.secmon.core.CrashGuard.log(this, "startup", bootErr)
            setContent { CrashFallback(
                com.example.secmon.core.CrashGuard.lastCrash(this)) }
            return
        }
        // Plug-and-play: wizard asks one-by-one with why; no permission blast on first run.
        state.requestPerms = { perms -> permLauncher.launch(perms.toTypedArray()) }
        // v3.9.7 MANUAL ONLY: no launch auto-connect; tap Connect.
        if (state.scanning) state.updateScanning(true)
        // Recreated by rotation = same intent again: never run it twice.
        if (savedInstanceState == null)
            com.example.secmon.core.CrashGuard.guard(this, "deeplink", Unit) {
                handleDeepLink(intent) }
        setContent {
            // Visible press on every button: no theme meant no ripple.
            CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides
                androidx.compose.material3.ripple(color = androidx.compose.ui.graphics.Color.White)) {
                CrashBoundary(state)
            }
        }
    }
}

@Composable
// CORE unified shell
fun SecMonApp(state: AppState) {
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("home") }
    val labels = mapOf("home" to "Home", "scan" to "Scan", "verde" to "Verde",
        "devices" to "Devices", "exec" to "Exec",
        "network" to "Network", "map" to "OSINT", "timeline" to "Timeline",
        "nfc" to "NFC")
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.goTab) {
        state.goTab?.let { tab = it; state.panel = null; state.showSetup = false; state.goTab = null }
    }
    // A button's result can sit in a card that is off screen: show it in the
    // banner too. Live/radio/issue lines refresh on their own, so not those.
    LaunchedEffect(state) {
        listOf({ state.guardFeedback }, { state.shellFeedback }, { state.ftpFeedback },
            { state.packetFeedback }, { state.deckFeedback }, { state.hashcatFeedback },
            { state.helperFeedback }, { state.meshFeedback }, { state.execFeedback },
            { state.bleFeedback }, { state.btDevFeedback }, { state.tagFeedback },
            { state.approveFeedback }, { state.selfFixFeedback }).forEach { read ->
            launch {
                snapshotFlow(read).drop(1).collect { if (it.isNotBlank()) state.actionFeedback = it }
            }
        }
    }
    state.pendingLink?.let { (text, run) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { state.pendingLink = null },
            containerColor = Mx.Surface2, textContentColor = Mx.Text,
            text = { Text(text, fontSize = 16.sp) },
            confirmButton = { BigButton("Allow", {
                state.pendingLink = null; run() }, filled = true) },
            dismissButton = { BigButton("Cancel", { state.pendingLink = null }) })
    }
    // Insets: status + navigation bars padded.
    // Bottom bar is never gated on IME — the v0.47 false-hide bug cannot recur.
    Column(Modifier.fillMaxSize().carbonWeave(Mx.Bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Box(Modifier.weight(1f)) {
            when {
                state.showSetup -> SetupScreen(state)
                state.panel != null -> PanelHost(state)
                else -> when (tab.substringBefore(":")) {
                    "home" -> HomeScreen(state) { tab = it }
                    "scan", "network", "map" -> key(tab) {
                        ScanScreen(state, tab.substringAfter(":", "digest")) }
                    "verde" -> VerdeScreen(state)
                    "nfc" -> NfcScreen(state)
                    "devices", "timeline" -> key(tab) {
                        DevicesScreen(state, tab.substringAfter(":", "devices")) }
                    "exec" -> ExecutiveScreen(state) { tab = it }
                    else -> HomeScreen(state) { tab = it }
                }
            }
        }
        // v3.7.1 global action banner: last button job verdict on every
        // tab, so no tap ends at an invisible QUEUED/save line.
        if (state.actionFeedback.isNotBlank())
            // Capped + tap-to-dismiss: banner must never eat the viewport
            // or block buttons under it (Exec Run, v3.9.2).
            Text(state.actionFeedback + "  ✕", color = Mx.Cyan, fontSize = 12.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
                    .carbonWeave(Mx.Panel, 20f)
                    .clickable { state.actionFeedback = "" }
                    .semantics { liveRegion =
                        androidx.compose.ui.semantics.LiveRegionMode.Polite }
                    .padding(horizontal = 14.dp, vertical = 8.dp))
        // Bottom nav: Cody's structure by default, long-press drag sideways to reorder.
        Row(Modifier.fillMaxWidth().background(Mx.Panel).padding(vertical = 6.dp)) {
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
                    .semantics(mergeDescendants = true) { contentDescription = label; role = androidx.compose.ui.semantics.Role.Tab; selected = sel },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Box(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(if (sel) Mx.Stripe else androidx.compose.ui.graphics.Color.Transparent)
                        .padding(horizontal = 18.dp, vertical = 4.dp)) {
                        CoreIcon(id, if (sel) Mx.Text else Mx.Dim, 22.dp)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(label, color = if (sel) Mx.Text else Mx.Dim, fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

/** v3.9.9: Compose forbids try/catch around composable calls
 *  (compile error MainActivity:267 in v3.9.8). Startup/AppState
 *  failures already degrade to CrashFallback in onCreate; a
 *  composition crash propagates to CrashGuard's uncaught handler,
 *  which logs the redacted cause to crash.log before Android's
 *  handler runs. No clipboard copy, no auto-repair loop. */
@Composable
fun CrashBoundary(state: AppState) {
    SecMonApp(state)
}

@Composable
fun CrashFallback(detail: String) {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("CORE recovered from a crash", fontSize = 22.sp,
            fontWeight = FontWeight.Bold)
        Text(detail.ifBlank { "cause logged to crash.log" },
            fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
        Text("Close and reopen CORE. Log: app files crash.log " +
            "(Exec: crash log). No auto-repair loop was started.",
            fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
    }
}
