package com.example.secmon.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.NfcDebug
import com.example.secmon.core.NfcHceLog

/** NFC Debug: reader (sender) + HCE (receiver) side, plus the device's
 *  contactless service/AID map. Other apps' secure payment APDUs cannot be
 *  read — per-AID OS/SE routing isolates them; CORE shows what the OS exposes. */
@Composable
fun NfcScreen(state: AppState) {
    val ctx = LocalContext.current
    var adapter by remember { mutableStateOf("") }
    var svcs by remember { mutableStateOf<List<NfcDebug.Svc>>(emptyList()) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(tick) {
        adapter = NfcDebug.adapterState(ctx)
        svcs = NfcDebug.services(ctx)
    }
    val on = adapter.startsWith("NFC ON")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("NFC DEBUG", pillText = if (on) "ON" else "OFF",
            pillColor = if (on) Mx.Phosphor else Mx.Amber)
        Text("Reader (sender) + HCE (receiver) debug. Other apps' secure payment " +
            "APDUs can't be read — OS/secure-element isolation, not an app gap.",
            color = Mx.Dim, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Refresh", { tick++ }, Modifier.weight(1f))
            BigButton("NFC settings", {
                ctx.startActivity(android.content.Intent(
                    android.provider.Settings.ACTION_NFC_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        SectionTitle("Adapter")
        Card(Modifier.fillMaxWidth()) { KV("state", adapter.ifBlank { "…" }) }

        SectionTitle("Contactless services (${svcs.size})")
        Card(Modifier.fillMaxWidth()) {
            if (svcs.isEmpty())
                Text("none listed — NFC off, or no HCE services.",
                    color = Mx.Dim, fontSize = 12.sp)
            else svcs.forEach { s ->
                KV((if (s.defaultPayment) "★ " else "") + s.label,
                    s.pkg + (if (s.aids.isNotEmpty())
                        "\naids: " + s.aids.joinToString(", ") else ""))
            }
        }

        SectionTitle("Reader — last tag (sender side)")
        Card(Modifier.fillMaxWidth()) {
            KV("tag", state.nfcTagText.ifBlank {
                "tap a card/tag to the phone with CORE in the foreground" })
        }

        SectionTitle("HCE receiver log")
        Card(Modifier.fillMaxWidth()) {
            val log = NfcHceLog.lines
            if (log.isEmpty())
                Text("Tap this phone to a reader selecting AID F0010203040506 " +
                    "to log incoming APDUs. Tap Refresh to update.",
                    color = Mx.Dim, fontSize = 12.sp)
            else log.take(40).forEach {
                Text(it, color = Mx.Text, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        if (NfcHceLog.lines.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            BigButton("Clear HCE log", { NfcHceLog.clear(); tick++ }, Modifier.fillMaxWidth(), color = Mx.Amber)
        }
        Spacer(Modifier.height(16.dp))
    }
}
