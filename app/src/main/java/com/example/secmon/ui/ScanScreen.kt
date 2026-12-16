package com.example.secmon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.HubDigest
import com.example.secmon.core.Source

fun sectionColor(section: String): Color = when (section) {
    "BLE" -> Mx.Magenta; "WiFi" -> Mx.Blue; "Cell" -> Mx.Orange
    "NFC" -> Mx.Violet; "Verde" -> Mx.Phosphor; "TV" -> Mx.Amber
    "SecMon" -> Mx.Cyan; "ADB" -> Mx.Bad; "WAN" -> Mx.Amber
    else -> Mx.Text
}
fun severityColor(sev: String): Color = when (sev) {
    "CRITICAL" -> Mx.Bad; "WARNING" -> Mx.Amber; else -> Mx.Phosphor
}

/** CORE Scan: HUB digest first (one screen), then OSINT / Network / Pentest. */
@Composable
fun ScanScreen(state: AppState, initialSeg: String = "digest") {
    var seg by remember(initialSeg) { mutableStateOf(initialSeg) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("digest" to "Digest", "map" to "OSINT", "network" to "Network",
                "pentest" to "Pentest").forEach { (id, label) ->
                Chip(label, seg == id) { seg = id }
            }
        }
        Box(Modifier.weight(1f)) {
            when (seg) {
                "map" -> MapScreen(state)
                "network" -> NetworkScreen(state)
                "pentest" -> PentestScreen(state)
                else -> DigestView(state)
            }
        }
    }
}

@Composable
fun DigestView(state: AppState) {
    var expanded by remember { mutableStateOf<String?>(null) }
    var showAllBle by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val nfcState = remember {
        val a = android.nfc.NfcAdapter.getDefaultAdapter(ctx)
        when { a == null -> "NFC not present"; a.isEnabled -> "NFC on"; else -> "NFC off" }
    }
    val rows = remember(state.signals, state.verdeState.phase, state.meshVerdeAdb,
        state.meshTvAdb, state.bridge.running, state.wanIp, nfcState) {
        HubDigest.rows(state.signals, state.verdeState.phase == "LIVE",
            state.meshVerdeAdb, state.meshTvAdb, state.bridge.running, state.wanIp, nfcState)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("DIGEST", color = Mx.Phosphor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Pill(HubDigest.verdict(rows), severityColor(HubDigest.verdict(rows)))
        }
        Text(HubDigest.summaryLine(state.signals, rows), color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(if (state.scanning) "Stop scan" else "Start scan",
                { state.updateScanning(!state.scanning) }, Modifier.weight(1f))
            BigButton("Refresh", { state.refresh(); state.meshCheck(force = true) }, Modifier.weight(1f))
        }
        SectionTitle("TAG SNIFF + BROADCAST")
        Card(Modifier.fillMaxWidth()) {
            val tagCount = state.signals.count { "TAG " in it.detail }
            Text("BLE tags seen: $tagCount · beacon: ${if (state.beaconOn) "ON CORE-SAMSUNG" else "off"}",
                color = Mx.Text, fontSize = 13.sp)
            Text(state.nfcTagText.ifBlank { "NFC: tap a tag to the phone with CORE open" },
                color = Mx.Dim, fontSize = 12.sp)
            state.statuses.firstOrNull { it.name == "BLE" }?.let {
                Text("BLE ${it.state}: ${it.detail}", color = Mx.Cyan, fontSize = 12.sp) }
            if (state.tagFeedback.isNotBlank())
                Text(state.tagFeedback, color = Mx.Cyan, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Tag scan", { state.tagScan() }, Modifier.weight(1f))
                BigButton(if (state.beaconOn) "Beacon OFF" else "Beacon ON", {
                    if (android.os.Build.VERSION.SDK_INT >= 31)
                        state.requestPerms(listOf(android.Manifest.permission.BLUETOOTH_ADVERTISE))
                    state.toggleBeacon()
                }, Modifier.weight(1f))
            }
        }
        if (state.signals.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Card(Modifier.fillMaxWidth()) {
                Text("No signals yet. Start scan, Bluetooth + Location + Wi-Fi ON, then Refresh.",
                    color = Mx.Amber, fontSize = 13.sp)
            }
        }
        HubDigest.SECTIONS.forEach { section ->
            val secRows = rows.filter { it.section == section }
            if (secRows.isEmpty()) return@forEach
            SectionTitle("$section — tap row for way-in")
            Card(Modifier.fillMaxWidth()) {
                secRows.forEachIndexed { i, r ->
                    val key = "$section-$i-${r.label}"
                    Column(Modifier.fillMaxWidth().clickable {
                        expanded = if (expanded == key) null else key
                    }.padding(vertical = 5.dp)) {
                        Row(Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text((if (r.severity == "CRITICAL") "! " else "") + r.label,
                                color = sectionColor(section), fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text(listOfNotNull(r.rssi?.let { "$it dBm" },
                                r.severity.takeIf { it != "OK" }).joinToString(" · "),
                                color = severityColor(r.severity), fontSize = 12.sp)
                        }
                        if (r.detail.isNotBlank())
                            Text(r.detail, color = Mx.Dim, fontSize = 11.sp)
                        if (expanded == key) {
                            Text("detected: ${r.detected}", color = Mx.Cyan, fontSize = 11.sp)
                            Text("way-in: ${r.wayIn}", color = Mx.Amber, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        SectionTitle("All BLE (raw IDs, grouped view above is the digest)")
        Chip(if (showAllBle) "Hide raw BLE" else "Show raw BLE (${state.signals.count { it.source == Source.BLE }})",
            showAllBle) { showAllBle = !showAllBle }
        if (showAllBle) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                state.signals.filter { it.source == Source.BLE }
                    .sortedByDescending { it.rssi ?: -999 }.forEach { s ->
                        KV("${s.rssi ?: "?"} dBm", "${s.label} · ${s.detail}" +
                            if (s.approved) " · mine" else "")
                    }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
