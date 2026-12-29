package com.example.secmon.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.secmon.core.AdvertDebugLogic
import com.example.secmon.core.HelperLogic
import com.example.secmon.core.LayoutLogic
import com.example.secmon.core.MeshGuardLogic
import com.example.secmon.core.SelfAdbLogic
import com.example.secmon.core.ShellWatchLogic
import com.example.secmon.core.VerdeLiveLogic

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
            listOf("digest" to "Digest", "cyberdeck" to "Cyberdeck",
                "contain" to "Contain",
                "packet" to "Packet Lab", "map" to "OSINT",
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
                "cyberdeck" -> CyberdeckView(state)
                "contain" -> ContainView(state)
                else -> DigestView(state)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DigestView(state: AppState) {
    var expanded by remember { mutableStateOf<String?>(null) }
    var showAllBle by remember { mutableStateOf(false) }
    // v3.7.1 one-screen digest: detail tools collapsed behind tap,
    // BLE section open by default, every other section a summary row.
    var showTagTools by remember { mutableStateOf(false) }
    var showSandbox by remember { mutableStateOf(false) }
    var showBtPkg by remember { mutableStateOf(false) }
    var showAdvert by remember { mutableStateOf(false) }
    var builderPreset by rememberSaveable { mutableStateOf("core") }
    var builderLabel by rememberSaveable { mutableStateOf("CORE-TEST") }
    var openSections by remember { mutableStateOf(setOf("BLE")) }
    val ctx = LocalContext.current
    // v3.7.1: live NFC state every recomposition (remember{} went stale).
    val nfcState = run {
        val a = android.nfc.NfcAdapter.getDefaultAdapter(ctx)
        when { a == null -> "NFC not present"; a.isEnabled -> "NFC on"; else -> "NFC off" }
    }
    var nfcWriteText by remember { mutableStateOf("CORE") }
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
        ScreenHeader("DIGEST", pillText = HubDigest.verdict(rows),
            pillColor = severityColor(HubDigest.verdict(rows)))
        Text(HubDigest.summaryLine(state.signals, rows), color = Mx.Dim, fontSize = 12.sp)
        var fcmToken by remember { mutableStateOf(ctx.getSharedPreferences("core_fcm", android.content.Context.MODE_PRIVATE).getString("token", "") ?: "") }
        LaunchedEffect(Unit) {
            runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                .addOnSuccessListener { t -> fcmToken = t
                    ctx.getSharedPreferences("core_fcm", android.content.Context.MODE_PRIVATE).edit().putString("token", t).apply() } }
        }
        Spacer(Modifier.height(6.dp))
        var shizukuOut by remember { mutableStateOf("") }
        Card(Modifier.fillMaxWidth()) {
            val shizukuUp = runCatching { rikka.shizuku.Shizuku.pingBinder() }.getOrDefault(false)
            Text("Shizuku shell pipe: " + if (shizukuUp) "server UP" else "server down — start Shizuku app",
                color = Mx.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("Shell-uid privilege without root: settings/dumpsys/pm/appops.", color = Mx.Dim, fontSize = 11.sp)
            BigButton("Shizuku: run id (shell proof)", {
                shizukuOut = runCatching {
                    if (rikka.shizuku.Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        rikka.shizuku.Shizuku.requestPermission(7001); "permission requested — approve, tap again"
                    } else {
                        val proc = rikka.shizuku.Shizuku.newProcess(arrayOf("sh", "-c", "id; settings get global adb_enabled"), null, null)
                        proc.inputStream.bufferedReader().readText().trim().ifBlank { "exit " + proc.waitFor() }
                    }
                }.getOrElse { "ERROR " + it.message }
            }, Modifier.fillMaxWidth())
            if (shizukuOut.isNotBlank()) Text(shizukuOut, color = Mx.Text, fontSize = 11.sp)
        }
        Spacer(Modifier.height(6.dp))
        Card(Modifier.fillMaxWidth()) {
            Text("FCM push pipe: " + if (fcmToken.isBlank()) "registering…" else "registered · token …" + fcmToken.takeLast(6),
                color = Mx.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("Alerts reach Samsung on cellular/CGNAT. Token is private — copy only to your sender.", color = Mx.Dim, fontSize = 11.sp)
            BigButton("Copy FCM token", {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("CORE FCM token", fcmToken))
                android.widget.Toast.makeText(ctx, "Copied FCM token", android.widget.Toast.LENGTH_SHORT).show()
            }, Modifier.fillMaxWidth())
        }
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
                { state.updateScanning(!state.scanning) }, Modifier.weight(1f),
                color = if (state.scanning) Mx.Amber else Mx.Phosphor, filled = !state.scanning)
            BigButton("Refresh", { state.refreshNow(); state.meshCheck(force = true) }, Modifier.weight(1f))
        }
        // v3.7.1 BLE + NFC diagnostics — always visible, remedy buttons
        // (was buried in collapsed detail; weak/0 read as broken).
        Spacer(Modifier.height(8.dp))
        Card(Modifier.fillMaxWidth()) {
            Text("BLE + NFC — diagnostics", color = Mx.Phosphor, fontSize = 14.sp,
                fontWeight = FontWeight.Bold)
            Text(state.radioStatusLine(), color = Mx.Cyan, fontSize = 12.sp)
            state.statuses.firstOrNull { it.name == "BLE" }?.let {
                Text("BLE ${it.state}: ${it.detail}", color = Mx.Dim, fontSize = 11.sp) }
            if (state.radioFeedback.isNotBlank())
                Text(state.radioFeedback, color = Mx.Amber, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Fix BLE", { state.fixBle() }, Modifier.weight(1f))
                BigButton("Boost BLE", { state.boostBle() }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("NFC settings", { state.nfcSettings() }, Modifier.weight(1f))
                BigButton(if (state.nfcWritePending.isNotBlank())
                    "Write armed — tap tag" else "Write NFC tag",
                    { state.armNfcWrite(nfcWriteText) }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Field("NFC write text (own tag)", nfcWriteText, { nfcWriteText = it })
            Text("NFC: tap tag to back of phone, CORE foreground. Read = UID + techs + " +
                "NDEF text/URI. Write = own writable tag only.",
                color = Mx.Dim, fontSize = 11.sp)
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
            val worst = HubDigest.verdict(secRows)
            SectionTitle("$section · ${if (section == "BLE") state.signals.count { it.source == Source.BLE } else secRows.size} · $worst — tap to " +
                if (section in openSections) "collapse" else "expand")
            Chip(if (section in openSections) "Collapse $section" else "Expand $section",
                section in openSections) {
                openSections = if (section in openSections)
                    openSections - section else openSections + section }
            Card(Modifier.fillMaxWidth()) {
                if (section !in openSections) {
                    Text(secRows.joinToString(" · ") { it.label },
                        color = sectionColor(section), fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 2)
                    Text("$section · detected: ${secRows.first().detected} · tap for way-in",
                        color = Mx.Cyan, fontSize = 10.sp, maxLines = 1)
                } else {
                secRows.forEachIndexed { i, r ->
                    val key = "$section-$i-${r.label}"
                    Column(Modifier.fillMaxWidth().combinedClickable(
                        onClick = { expanded = if (expanded == key) null else key },
                        onLongClick = {
                            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("CORE target", HubDigest.targetOf(r)))
                            android.widget.Toast.makeText(ctx, "Copied target: ${HubDigest.targetOf(r)}", android.widget.Toast.LENGTH_SHORT).show()
                        }).padding(vertical = 5.dp)) {
                        Row(Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text((if (expanded == key) "▾ " else "▸ ") + (if (r.severity == "CRITICAL") "! " else "") + r.label,
                                color = sectionColor(section), fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1,
                                modifier = Modifier.weight(1f))
                            Text(listOfNotNull(r.rssi?.let { "$it dBm" },
                                r.severity.takeIf { it != "OK" }).joinToString(" · "),
                                color = severityColor(r.severity), fontSize = 12.sp)
                        }
                        if (r.detail.isNotBlank())
                            SelectableText(r.detail, color = Mx.Dim, fontSize = 11.sp)
                        Text(HubDigest.compactMeta(r),
                            color = Mx.Cyan, fontSize = 10.sp, maxLines = 1)
                        if (section == "BLE") RssiMeter(key, r.rssi, state.scanning)
                        if (expanded == key) {
                            SelectableText("target: ${HubDigest.targetOf(r)}", color = Mx.Phosphor, fontSize = 12.sp)
                            SelectableText("detected: ${r.detected}", color = Mx.Cyan, fontSize = 11.sp)
                            SelectableText("way-in: ${r.wayIn}", color = Mx.Amber, fontSize = 11.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BigButton("Copy target", {
                                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("CORE target", HubDigest.targetOf(r)))
                                    android.widget.Toast.makeText(ctx, "Copied target", android.widget.Toast.LENGTH_SHORT).show()
                                }, Modifier.weight(1f))
                                BigButton("Copy all", {
                                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("CORE digest row", HubDigest.fullText(r)))
                                    android.widget.Toast.makeText(ctx, "Copied row", android.widget.Toast.LENGTH_SHORT).show()
                                }, Modifier.weight(1f))
                                HubDigest.urlOf(r)?.let { url ->
                                    BigButton("Open URL", {
                                        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                                    }, Modifier.weight(1f))
                                }
                            }
                            Text("Long-press row = copy target · long-press text = highlight/copy", color = Mx.Dim, fontSize = 10.sp)
                            if (r.enumText.isNotBlank()) {
                                Text("FULL ENUMERATION", color = Mx.Cyan,
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                SelectableText(r.enumText, color = Mx.Text, fontSize = 11.sp)
                            }
                        }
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
                            SelectableText("${s.label} · ${s.detail}" + if (s.approved) " · mine" else "",
                                color = Mx.Text, fontSize = 12.sp)
                            RssiMeter(s.id, s.rssi, state.scanning)
                            if (s.fields.isNotEmpty())
                                SelectableText(s.enumText(), color = Mx.Dim, fontSize = 10.sp)
                        }
                    }
            }
        }
        SectionTitle("TAG SNIFF + BROADCAST — tap detail")
        Chip(if (showTagTools) "Hide detail" else "Show detail", showTagTools) {
            showTagTools = !showTagTools }
        if (showTagTools) {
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
        }
        SectionTitle("BLE SANDBOX DASHBOARD — tap detail")
        Chip(if (showSandbox) "Hide detail" else "Show detail", showSandbox) {
            showSandbox = !showSandbox }
        if (showSandbox) {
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
            BigButton(if (state.platcoProbeBusy) "Probing Platco… (read-only GATT)"
                else "Probe Platco — confirm controller / Xbox?",
                { state.probePlatco() }, Modifier.fillMaxWidth())
            Text("Read-only GATT: Device Info manufacturer/model/PnP + battery + " +
                "HID report-map. No write/bond/notifications. Advert HID alone " +
                "does not confirm Xbox.",
                color = Mx.Dim, fontSize = 11.sp)
            if (state.platcoProbeFeedback.isNotBlank())
                Text(state.platcoProbeFeedback, color = Mx.Cyan, fontSize = 12.sp)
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

        }
        SectionTitle("BLUETOOTH PACKAGE — CLASSIC + nRF DEBUGGER — tap detail")
        Chip(if (showBtPkg) "Hide detail" else "Show detail", showBtPkg) {
            showBtPkg = !showBtPkg }
        if (showBtPkg) {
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
                BigButton("Advert debugger", { state.btDebug(); showAdvert = true }, Modifier.weight(1f))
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
            if (showAdvert || state.advertOpen) {
                Spacer(Modifier.height(8.dp))
                Text(AdvertDebugLogic.header(state.advertDevices, state.scanning),
                    color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("Tap OPEN on a row: plain verdict + every advert field decoded. " +
                    "Then practice for real — GATT explore (read-only connect) or build " +
                    "your own advert below and broadcast it. Nothing writes/bonds/" +
                    "impersonates; pairing stays in Settings.",
                    color = Mx.Dim, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("↻ Refresh adverts", { state.advertRefresh() },
                        Modifier.weight(1f))
                    BigButton("Hide debugger", { showAdvert = false; state.advertOpen = false },
                        Modifier.weight(1f))
                }
                if (state.btDevFeedback.isNotBlank())
                    Text(state.btDevFeedback, color = Mx.Amber, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold)
                // v4.0.6 pinned detail: selected device detail also at top,
                // so expansion is visible even if the row is low on screen.
                state.advertDevices.firstOrNull { it.address == state.advertSel }?.let { d ->
                    Spacer(Modifier.height(6.dp))
                    Text("OPEN: ${d.name} · ${d.address}", color = Mx.Phosphor,
                        fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    AdvertDebugLogic.verdict(d).forEach { line ->
                        Text("• $line", color = Mx.Cyan, fontSize = 12.sp) }
                    Text("Advert fields, decoded:", color = Mx.Text, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold)
                    AdvertDebugLogic.decodeHex(d.rawAdv).forEach { f ->
                        Text("${f.label}: ${f.value}", color = Mx.Text, fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold)
                        Text("   ${f.plain}", color = Mx.Dim, fontSize = 11.sp)
                    }
                    if (d.rawAdv.isNotBlank())
                        SelectableText("raw advert hex: ${d.rawAdv}",
                            color = Mx.Dim, fontSize = 10.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigButton(if (state.gattBusy) "GATT exploring…"
                            else "🔍 GATT explore (read-only)",
                            { state.gattExplore(d.address) }, Modifier.weight(1f))
                        BigButton("Close row", { state.toggleAdvert(d.address) },
                            Modifier.weight(1f))
                    }
                    Text("GATT explore connects on your tap, lists every service, reads " +
                        "every readable characteristic and decodes it. Write/notify " +
                        "characteristics are listed, never touched. Bonding demanded = " +
                        "PENDING, pair in Settings on your tap.",
                        color = Mx.Dim, fontSize = 11.sp)
                    if (state.gattText.isNotBlank())
                        SelectableText(state.gattText, color = Mx.Cyan, fontSize = 11.sp)
                }
                if (state.advertDevices.isEmpty())
                    Text("No BLE adverts heard yet — scan is ON, wait a few seconds, " +
                        "bring the device close/wake it, tap Refresh adverts. " +
                        "Classic headphones never appear here (no BLE advert).",
                        color = Mx.Amber, fontSize = 12.sp)
                state.advertDevices.take(15).forEach { d ->
                    val open = state.advertSel == d.address
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Row(Modifier.fillMaxWidth(),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text((if (open) "▾ " else "▸ ") + d.name,
                                    color = Mx.Magenta, fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold)
                                Text("${d.address} · ${d.kind}" +
                                    if (d.manufacturer.isNotBlank()) " · ${d.manufacturer}" else "",
                                    color = Mx.Dim, fontSize = 11.sp)
                                Text("${d.rssi?.let { "$it dBm" } ?: "—"} · " +
                                    AdvertDebugLogic.zone(d.rssi).substringBefore(" —"),
                                    color = Mx.Dim, fontSize = 11.sp)
                            }
                            BigButton(if (open) "Close ▾" else "Open ▸",
                                { state.toggleAdvert(d.address) },
                                Modifier.width(110.dp))
                        }
                    }
                }
                // v4.0.6 advert builder: design own advert, preview bytes,
                // broadcast 30s, verify on another node. CORE- forced.
                Spacer(Modifier.height(10.dp))
                Text("ADVERT BUILDER — build + broadcast your own (practice/develop)",
                    color = Mx.Phosphor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("Pick a preset, edit the label (CORE- forced — can never " +
                    "impersonate another device), watch exact AD bytes + 31B budget, " +
                    "broadcast 30s auto-off, then find it on verde/TV scan or a " +
                    "second phone. That loop is real BLE development practice.",
                    color = Mx.Dim, fontSize = 11.sp)
                com.example.secmon.core.AdvertBuilderLogic.PRESETS.forEach { preset ->
                    Chip((if (builderPreset == preset.id) "● " else "○ ") + preset.label,
                        builderPreset == preset.id) { builderPreset = preset.id }
                    Spacer(Modifier.height(4.dp))
                }
                Field("Advert label (CORE- forced, max 12)", builderLabel,
                    { builderLabel = it })
                com.example.secmon.core.AdvertBuilderLogic
                    .preview(builderPreset, builderLabel).forEach { line ->
                        Text(line, color = Mx.Cyan, fontSize = 11.sp) }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("📡 Broadcast 30s", {
                        if (android.os.Build.VERSION.SDK_INT >= 31)
                            state.requestPerms(listOf(
                                android.Manifest.permission.BLUETOOTH_ADVERTISE))
                        state.advertBroadcast(builderPreset, builderLabel)
                    }, Modifier.weight(1f))
                    BigButton("Stop broadcast", { state.advertBroadcastStop() },
                        Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text("PRACTICE DRILLS", color = Mx.Phosphor, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold)
                com.example.secmon.core.GattDevLogic.DRILLS.forEach { drill ->
                    Text("• $drill", color = Mx.Dim, fontSize = 11.sp) }
            }
        }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** v3.3.0 Contain detail: the single owner for what used to be the
 *  Home Mesh Security / Live / Remedy / Toolchain / Health /
 *  Attention / Safe / Tools cards. Nothing deleted — detail access
 *  here, engines unchanged. ADB flagged only, left running. */
@Composable
fun ContainView(state: AppState) {
    val ctx = LocalContext.current
    var layoutMsg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("CONTAIN")
        Text("Contain = LOCK-DOWN ONLY (you tap it): clears a flagged external " +
            "proxy/PAC, flags open ADB (left running), quarantine-labels unknown hosts. " +
            "It does NOT restart anything. To fix what is down, use the REPAIR area below.",
            color = Mx.Dim, fontSize = 12.sp)
        SectionTitle("Mesh Security — 3 devices")
        Card(Modifier.fillMaxWidth()) {
            Text(MeshGuardLogic.summary(state.deviceRows()), color = Mx.Text,
                fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (state.deviceRows().isEmpty())
                Text("Samsung · verde · TV — tap Scan on Home or Exec scan",
                    color = Mx.Dim, fontSize = 12.sp)
            state.deviceRows().forEach { r ->
                Row(Modifier.fillMaxWidth().clickable {
                        state.guardDetail = if (state.guardDetail == r.id) null else r.id }
                    .padding(vertical = 5.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    StatusDot(when (r.verdict) {
                        "EXPOSED" -> Mx.Bad; "WARN" -> Mx.Amber; else -> Mx.Phosphor })
                    Text("  " + r.name, color = Mx.Text, fontSize = 14.sp,
                        modifier = Modifier.weight(1f))
                    Pill(r.verdict, when (r.verdict) {
                        "EXPOSED" -> Mx.Bad; "WARN" -> Mx.Amber; else -> Mx.Phosphor })
                }
                if (state.guardDetail == r.id)
                    SelectableText(r.detail(), color = Mx.Dim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(ShellWatchLogic.summary(state.shellFlags, state.shellScanned),
                color = if (ShellWatchLogic.needsContain(state.shellFlags))
                    Mx.Bad else Mx.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            state.shellFlags.filter { it.sev != "UNKNOWN" }.take(6).forEach { f ->
                Column(Modifier.fillMaxWidth().clickable {
                        val key = f.device + f.text
                        state.shellDetail = if (state.shellDetail == key) null else key }
                    .padding(vertical = 4.dp)) {
                    Text(f.digest(), color = Mx.Bad, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold)
                    if (state.shellDetail == f.device + f.text) {
                        SelectableText(f.detail(), color = Mx.Dim, fontSize = 11.sp)
                        BigButton("Contain shell-listener",
                            { state.runShellContain() }, Modifier.fillMaxWidth(),
                            color = Mx.Amber)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(if (state.guardRunning) "Scanning…" else "Scan",
                    { state.runGuardScan(); state.runLive() }, Modifier.weight(1f),
                    filled = true)
                BigButton("Contain (lock-down)", { state.runGuardContain() },
                    Modifier.weight(1f), color = Mx.Bad, filled = true)
            }
            Spacer(Modifier.height(8.dp))
            BigButton("Router checklist",
                { state.guardFeedback = MeshGuardLogic.ROUTER_CHECKLIST
                    state.actionFeedback = MeshGuardLogic.ROUTER_CHECKLIST },
                Modifier.fillMaxWidth())
            if (state.guardFeedback.isNotBlank())
                Text(state.guardFeedback, color = Mx.Dim, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp))
        }
        SectionTitle("REPAIR — one area · each button, one job")
        Card(Modifier.fillMaxWidth()) {
            Text(VerdeLiveLogic.summary(state.liveOpen), color = Mx.Text,
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
            VerdeLiveLogic.digest(state.liveOpen, null,
                "stationary fix, rings/RSSI only").forEach { line ->
                Text(line, color = Mx.Dim, fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().clickable {
                        state.liveDetail = if (state.liveDetail == line) null else line }
                        .padding(vertical = 3.dp))
                if (state.liveDetail == line)
                    SelectableText(line + "\nTermux: live (2s loop) · verde-optimize",
                        color = Mx.Cyan, fontSize = 11.sp)
            }
            Text(SelfAdbLogic.proxyLine(state.proxyVerdict),
                color = if (state.proxyDirty == true) Mx.Amber else Mx.Text,
                fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(8.dp))
            // Repair = restart what is down · Connect = bring bridge/tunnel up
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Repair", { state.runRepair() },
                    Modifier.weight(1f), color = Mx.Phosphor, filled = true)
                BigButton("Connect", { state.runConnect() },
                    Modifier.weight(1f), filled = true)
            }
            Spacer(Modifier.height(8.dp))
            // Fix proxy = clear hijacked proxy · Diagnose = bridge+helper+caps sweep
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Fix proxy", { state.selfAdbProxyFix() },
                    Modifier.weight(1f))
                BigButton("Diagnose", { state.runDiagnose() },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Optimize verde", { state.runVerdeOptimize() },
                    Modifier.weight(1f))
                BigButton("Copy helper cmd", { state.copyHelperCommand() },
                    Modifier.weight(1f))
            }
            Text(HelperLogic.helperLine(state.bridge.running,
                    state.bridge.helperLastSeen, System.currentTimeMillis(),
                    state.bridge.jobs.count { it.state == "queued" },
                    state.bridge.jobs.count { it.state == "running" }),
                color = Mx.Cyan, fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp))
            state.bridgeDeviceLines().forEach { line ->
                Text(line, color = if (line.contains("CONNECTED"))
                    Mx.Phosphor else Mx.Amber, fontSize = 11.sp)
            }
            if (state.helperFeedback.isNotBlank())
                Text(state.helperFeedback, color = Mx.Dim, fontSize = 11.sp)
            if (state.selfFixFeedback.isNotBlank())
                Text(state.selfFixFeedback, color = Mx.Dim, fontSize = 11.sp)
            if (state.liveFeedback.isNotBlank())
                Text(state.liveFeedback, color = Mx.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            BigButton("Copy issues", { state.copyLastIssues() },
                Modifier.fillMaxWidth())
            if (state.issuesFeedback.isNotBlank())
                Text(state.issuesFeedback, color = Mx.Cyan, fontSize = 11.sp)
        }
        SectionTitle("Health — tap Fix")
        Card(Modifier.fillMaxWidth()) {
            val seenAgo = if (state.bridge.helperLastSeen == 0L) null
                else (System.currentTimeMillis() - state.bridge.helperLastSeen) / 1000
            LayoutLogic.health(state.scanning, state.bridge.running, seenAgo,
                corePermsOk(ctx), state.store.setupDone).forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(if (h.ok) "✓" else "!",
                        color = if (h.ok) Mx.Phosphor else Mx.Amber,
                        fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.label, color = Mx.Text, fontSize = 14.sp)
                        Text(h.detail, color = Mx.Dim, fontSize = 11.sp)
                    }
                    Chip(h.fixLabel, false) {
                        when (h.id) {
                            "scan" -> if (state.scanning) state.refreshNow()
                                else state.updateScanning(true)
                            "bridge" -> if (!state.bridge.running) {
                                state.bridge.start(); state.store.bridgeOn = true
                                state.actionFeedback = "Bridge turned on." }
                                else state.goTab = "exec"
                            "helper" -> if (h.ok) state.helperDoctor() else state.runConnect()
                            "perms" -> if (h.ok) runCatching {
                                ctx.startActivity(android.content.Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:" + ctx.packageName)))
                            } else state.requestPerms(buildList {
                                add(android.Manifest.permission.ACCESS_FINE_LOCATION)
                                add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                                add(android.Manifest.permission.READ_PHONE_STATE)
                                if (android.os.Build.VERSION.SDK_INT >= 31) {
                                    add(android.Manifest.permission.BLUETOOTH_SCAN)
                                    add(android.Manifest.permission.BLUETOOTH_CONNECT) }
                                if (android.os.Build.VERSION.SDK_INT >= 33)
                                    add(android.Manifest.permission.POST_NOTIFICATIONS)
                            })
                            "setup" -> state.showSetup = true
                        }
                    }
                }
            }
        }
        val attention = state.signals.filter { !it.approved && (it.rssi ?: -999) > -60 }
        SectionTitle("Attention")
        Card(Modifier.fillMaxWidth()) {
            if (attention.isEmpty())
                Text("Nothing strong and unapproved nearby.", color = Mx.Dim, fontSize = 13.sp)
            attention.take(6).forEach { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(s.label, color = Mx.Text, fontSize = 14.sp)
                        Text("${s.source} · ${s.rssi ?: "?"} dBm · ~${s.estRangeM.toInt()} m",
                            color = Mx.Dim, fontSize = 11.sp)
                    }
                    Chip("Approve", false) { state.approve(s.id) }
                }
            }
        }
        SectionTitle("More — kept, one place")
        Card(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(if (state.safeMode) "SAFE MODE ON" else "SAFE MODE",
                    { state.updateSafeMode(!state.safeMode) }, Modifier.weight(1f),
                    color = if (state.safeMode) Mx.Amber else Mx.Bad)
                BigButton("Setup wizard", { state.showSetup = true },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Vault", { state.panel = "vault" }, Modifier.weight(1f))
                BigButton("Network Core", { state.panel = "netcore" },
                    Modifier.weight(1f))
                BigButton("APK Analyzer", { state.panel = "apk" },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Shell Analyzer", { state.panel = "shell" },
                    Modifier.weight(1f))
                BigButton("DNS / Redirect", { state.panel = "dns" },
                    Modifier.weight(1f), color = Mx.Amber)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Router Security", { state.panel = "router" },
                    Modifier.weight(1f), color = Mx.Amber)
                BigButton("SSH Keys", { state.panel = "sshkeys" },
                    Modifier.weight(1f), color = Mx.Amber)
            }
            Spacer(Modifier.height(8.dp))
            BigButton("Persistence Audit", { state.panel = "persist" },
                Modifier.fillMaxWidth(), color = Mx.Amber)
            Spacer(Modifier.height(8.dp))
            BigButton("Device Integrity", { state.panel = "device" },
                Modifier.fillMaxWidth(), color = Mx.Amber)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Away / Tunnel", { state.panel = "away" },
                    Modifier.weight(1f), filled = true)
                BigButton("WAN posture", { state.panel = "wan" },
                    Modifier.weight(1f), filled = true)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Cellular (IMSI)", { state.panel = "cell" },
                    Modifier.weight(1f), filled = true)
                BigButton("Tracker watch", { state.panel = "tracker" },
                    Modifier.weight(1f), filled = true)
            }
            SectionTitle("Network integrity")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Gateway / AP", { state.panel = "gateway" },
                    Modifier.weight(1f), color = Mx.Amber)
                BigButton("TLS certs", { state.panel = "tls" },
                    Modifier.weight(1f), color = Mx.Amber)
            }
            Spacer(Modifier.height(8.dp))
            BigButton("Redirect checker", { state.panel = "redirect" },
                Modifier.fillMaxWidth(), color = Mx.Amber)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Undo layout", {
                    layoutMsg = if (state.undoLayout()) "layout restored"
                        else "nothing to undo" }, Modifier.weight(1f))
                BigButton("Reset layout", {
                    state.resetLayout(); layoutMsg = "layout reset to defaults"
                }, Modifier.weight(1f))
            }
            if (layoutMsg.isNotBlank())
                Text(layoutMsg, color = Mx.Phosphor, fontSize = 12.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
}
