package com.example.secmon.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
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
import com.example.secmon.core.BleDashboardLogic
import com.example.secmon.core.BtPkgLogic

fun sectionColor(section: String): Color = when (section) {
    "BLE" -> Mx.Magenta; "WiFi" -> Mx.Blue; "Cell" -> Mx.Orange
    "NFC" -> Mx.Violet; "Verde" -> Mx.Phosphor; "TV" -> Mx.Amber
    "SecMon" -> Mx.Cyan; "ADB" -> Mx.Bad; "WAN" -> Mx.Amber
    else -> Mx.Text
}
fun severityColor(sev: String): Color = when (sev) {
    "CRITICAL" -> Mx.Bad; "WARNING" -> Mx.Amber; else -> Mx.Phosphor
}

/** Live BLE RSSI meter (v2.5.2): animated segmented bar + dBm/~m/zone +
 *  trend arrow vs previous reading. Range only — no bearing. */
@Composable
fun RssiMeter(key: String, rssi: Int?, live: Boolean) {
    var prev by remember(key) { mutableStateOf<Int?>(null) }
    var cur by remember(key) { mutableStateOf<Int?>(null) }
    LaunchedEffect(key, rssi) {
        if (rssi != null && rssi != cur) { prev = cur; cur = rssi }
    }
    val frac by animateFloatAsState(HubDigest.meterFraction(rssi), label = "rssi")
    val bars = (frac * 10).toInt().coerceIn(0, 10)
    val barColor = when {
        rssi == null -> Mx.Dim
        rssi >= -65 -> Mx.Phosphor
        rssi >= -80 -> Mx.Amber
        else -> Mx.Bad
    }
    val trend = when {
        prev == null || cur == null -> ""
        (cur!! - prev!!) >= 2 -> " ▲ closer"
        (prev!! - cur!!) >= 2 -> " ▼ farther"
        else -> " ● steady"
    }
    Row(Modifier.fillMaxWidth().padding(top = 3.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(10) { i ->
                Box(Modifier.width(14.dp).height(10.dp)
                    .background(if (i < bars) barColor else Mx.Surface2, RoundedCornerShape(2.dp)))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text((if (live) "LIVE " else "") + HubDigest.meterLabel(rssi) + trend,
            color = barColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** CORE Scan: HUB digest first (one screen), then OSINT / Network / Pentest. */
@Composable
fun ScanScreen(state: AppState, initialSeg: String = "digest") {
    var seg by remember(initialSeg) { mutableStateOf(initialSeg) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("digest" to "Digest", "packet" to "Packet Lab", "map" to "OSINT",
                "network" to "Network", "pentest" to "Pentest").forEach { (id, label) ->
                Chip(label, seg == id) { seg = id }
            }
        }
        Box(Modifier.weight(1f)) {
            when (seg) {
                "map" -> MapScreen(state)
                "network" -> NetworkScreen(state)
                "pentest" -> PentestScreen(state)
                "packet" -> PacketLabView(state)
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
    // Live meter: while scanning, pull fresh advert RSSIs every 1.5s
    // (no scan restart) so all BLE meters move as you walk.
    LaunchedEffect(state.scanning) {
        while (state.scanning) {
            kotlinx.coroutines.delay(1500)
            state.liveBleTick()
        }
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
            MetricBox("BLE", "${state.signals.count { it.source == Source.BLE }}",
                "tags + peripherals", Mx.Magenta, Modifier.weight(1f))
            MetricBox("Wi-Fi", "${state.signals.count { it.source == Source.WIFI }}",
                "access points", Mx.Blue, Modifier.weight(1f))
            MetricBox("LAN", "${state.signals.count { it.source == Source.LAN }}",
                "hosts, not places", Mx.Phosphor, Modifier.weight(1f))
        }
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
        SectionTitle("BLE SANDBOX DASHBOARD")
        Card(Modifier.fillMaxWidth()) {
            val dashRows = BleDashboardLogic.rows(state.signals, state.bleLabels)
            Text(BleDashboardLogic.summary(dashRows, state.beaconOn),
                color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("sandbox: " + BleDashboardLogic.SANDBOX_RULES.joinToString(" · "),
                color = Mx.Dim, fontSize = 11.sp)
            if (state.bleFeedback.isNotBlank())
                Text(state.bleFeedback, color = Mx.Cyan, fontSize = 12.sp)
            if (state.beaconTestLeft > 0)
                Text(BleDashboardLogic.beaconTestLine("HIGH tx broadcasting", state.beaconTestLeft),
                    color = Mx.Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Label Platco Xbox", { state.labelPlatcoXbox() }, Modifier.weight(1f))
                BigButton("Pair in Settings", { state.pairInSettings() }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Beacon test 30s HIGH", {
                    if (android.os.Build.VERSION.SDK_INT >= 31)
                        state.requestPerms(listOf(android.Manifest.permission.BLUETOOTH_ADVERTISE))
                    state.beaconTest()
                }, Modifier.weight(1f))
                BigButton("Beacon OFF", { state.beaconTestStop() }, Modifier.weight(1f))
            }
            dashRows.take(8).forEach { r ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text((if (r.platco) "🎮 " else "") + r.label +
                            if (r.approved) " · mine" else "",
                            color = if (r.platco) Mx.Phosphor else Mx.Magenta,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                        Text("${r.rssi?.let { "$it dBm" } ?: "—"} ${r.zone}",
                            color = Mx.Dim, fontSize = 11.sp)
                    }
                    Text("${r.address} · ${r.kind} · ${r.action}" +
                        if (r.suggested.isNotBlank() && r.label != r.suggested)
                            " · suggested: ${r.suggested}" else "",
                        color = Mx.Dim, fontSize = 11.sp)
                    RssiMeter(r.id, r.rssi, state.scanning)
                }
            }
            if (dashRows.isEmpty())
                Text("No BLE yet — Start scan, controller on/nearby, Refresh.",
                    color = Mx.Amber, fontSize = 12.sp)
        }

        SectionTitle("BLUETOOTH PACKAGE — CLASSIC + nRF DEBUGGER")
        Card(Modifier.fillMaxWidth()) {
            Text(BtPkgLogic.summary(state.classicDevices,
                state.signals.count { it.source == Source.BLE }, state.classicDiscovering),
                color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("Headphones/speakers are classic BT — they never BLE-advertise, so BLE scan " +
                "can't see them. Classic discovery + bonded list finds them. BLE rows with no " +
                "name: advert omits it (31B budget/privacy); name may come from scan-response, " +
                "bonded cache, or classic discovery — row shows name source.",
                color = Mx.Dim, fontSize = 11.sp)
            Text(state.classicDiag, color = Mx.Cyan, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (state.classicDiscovering) "Classic scanning…" else "Classic scan",
                    { state.classicScan() }, Modifier.weight(1f))
                BigButton("Advert debugger", { state.btDebug() }, Modifier.weight(1f))
            }
            state.classicDevices.take(10).forEach { c ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text((if (c.isAudio) "🎧 " else "") + c.name +
                            if (c.bonded) " · bonded" else " · discovered",
                            color = if (c.isAudio) Mx.Phosphor else Mx.Magenta,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                        Text(c.rssi?.let { "$it dBm" } ?: "—", color = Mx.Dim, fontSize = 11.sp)
                    }
                    Text("${c.address} · ${c.classLabel} · ${BtPkgLogic.typeLabel(c.type)}" +
                        if (c.bonded) " · pair state OK" else " · pair in Settings if yours",
                        color = Mx.Dim, fontSize = 11.sp)
                    RssiMeter("bt:" + c.address, c.rssi, state.scanning)
                }
            }
            if (state.classicDevices.isEmpty())
                Text("No classic yet — tap Classic scan (headphones on; pairing mode if never bonded).",
                    color = Mx.Amber, fontSize = 12.sp)
            if (state.btDebugText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text("nRF-style advert inspector (raw AD decode, sandboxed read-only):",
                    color = Mx.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(state.btDebugText, color = Mx.Dim, fontSize = 10.sp)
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
                        if (section == "BLE") RssiMeter(key, r.rssi, state.scanning)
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
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text("${s.label} · ${s.detail}" + if (s.approved) " · mine" else "",
                                color = Mx.Text, fontSize = 12.sp)
                            RssiMeter(s.id, s.rssi, state.scanning)
                        }
                    }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
