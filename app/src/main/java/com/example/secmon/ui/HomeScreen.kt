package com.example.secmon.ui

import android.Manifest
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.HubDigest
import com.example.secmon.core.IntuitiveLogic
import com.example.secmon.core.LayoutLogic
import com.example.secmon.core.MeshGuardLogic
import com.example.secmon.core.ShellWatchLogic
import com.example.secmon.core.HelperLogic
import com.example.secmon.core.SelfAdbLogic
import com.example.secmon.core.VerdeLiveLogic
import com.example.secmon.core.Source
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(state: AppState, go: (String) -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var layoutMsg by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { state.meshCheck(); while (true) { tick++; delay(5000) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("CORE", color = Mx.Phosphor, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("SecMon + Verde Portal + HUB · one product · drag tiles to make it yours", color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        // v2.7 intuitive: the single most useful tap, plain language.
        val next = IntuitiveLogic.nextAction(state.scanning, state.bridge.running,
            state.verdeState.phase == "LIVE", state.meshVerdeAdb, state.meshTvAdb,
            state.proxyDirty, state.signals.size,
            state.signals.count { !it.approved && (it.rssi ?: -999) > -60 })
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (next.urgent) Mx.Bad else Mx.Phosphor)
                Text("  DO THIS NEXT", color = Mx.Dim, fontSize = 11.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text(next.title, color = Mx.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(next.detail, color = Mx.Dim, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            BigButton(next.button, {
                when (next.id) {
                    "fix-tv-adb" -> state.queuePipe("adb-off-tv")
                    "fix-verde-adb" -> state.queuePipe("adb-off-verde")
                    "fix-proxy" -> state.selfAdbProxyFix()
                    "start-scan" -> state.updateScanning(true)
                    "refresh" -> state.refresh()
                    "bridge-on" -> { state.bridge.start(); state.store.bridgeOn = true }
                    "verde-connect" -> state.verdeConnect()
                    else -> go("scan")
                }
            }, Modifier.fillMaxWidth(), filled = next.urgent,
                color = if (next.urgent) Mx.Bad else Mx.Phosphor)
            if (state.remedyFeedback.isNotBlank())
                Text(state.remedyFeedback, color = Mx.Phosphor, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(10.dp))
        val mesh = IntuitiveLogic.meshHealth(state.meshVerdeNode, state.meshVerdeSsh,
            state.meshTvSsh, state.meshTvAgent, state.meshProxy,
            state.meshVerdeAdb, state.meshTvAdb)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricBox("Signals", "${state.signals.size}",
                if (state.scanning) "scanning live" else "scan off",
                if (state.scanning) Mx.Phosphor else Mx.Amber, Modifier.weight(1f))
            MetricBox("Mesh", "${mesh.score}", mesh.label,
                if (mesh.score >= 60) Mx.Phosphor else Mx.Amber, Modifier.weight(1f))
            MetricBox("Verde", state.verdeState.phase, "node/camera peer",
                if (state.verdeState.phase == "LIVE") Mx.Phosphor else Mx.Amber, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            val rows = remember(state.signals, state.verdeState.phase, state.meshVerdeAdb,
                state.meshTvAdb, state.bridge.running, state.wanIp) {
                HubDigest.rows(state.signals, state.verdeState.phase == "LIVE",
                    state.meshVerdeAdb, state.meshTvAdb, state.bridge.running, state.wanIp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("DIGEST " + HubDigest.verdict(rows),
                    color = severityColor(HubDigest.verdict(rows)),
                    fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Pill("Verde " + state.verdeState.phase,
                    if (state.verdeState.phase == "LIVE") Mx.Phosphor else Mx.Amber)
            }
            Text(HubDigest.summaryLine(state.signals, rows), color = Mx.Dim, fontSize = 12.sp)
            Text("ADB verde " + when (state.meshVerdeAdb) { true -> "OPEN!"; false -> "closed ✓"; null -> "?" } +
                " · TV " + when (state.meshTvAdb) { true -> "OPEN!"; false -> "closed ✓"; null -> "?" } +
                " · Bridge " + if (state.bridge.running) "ON" else "OFF",
                color = Mx.Text, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Scan digest", { go("scan") }, Modifier.weight(1f))
                BigButton("Verde camera", { go("verde") }, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (state.scanning) "Scanning ON" else "Scanning OFF",
                    color = if (state.scanning) Mx.Phosphor else Mx.Amber, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Pill("${state.signals.size} signals", Mx.Phosphor)
            }
            Spacer(Modifier.height(6.dp))
            if (state.statuses.isEmpty()) Text("No scan yet — tap Start scan.", color = Mx.Dim, fontSize = 13.sp)
            state.statuses.forEach { s -> KV(s.name, "${s.state} — ${s.detail}") }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (state.scanning) "Stop scan" else "Start scan", { state.updateScanning(!state.scanning) }, Modifier.weight(1f))
                BigButton("Refresh", { state.refresh() }, Modifier.weight(1f))
            }
        }

        // v2.14 Mesh Security: 3-device verdicts, ONE Scan, ONE Contain.
        SectionTitle("Mesh Security — 3 devices")
        Card(Modifier.fillMaxWidth()) {
            Text(MeshGuardLogic.summary(state.guardRows),
                color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (state.guardRows.isEmpty()) {
                Text("Samsung · verde · TV — ADB exposure, proxy/PAC, unknown LAN, service health",
                    color = Mx.Dim, fontSize = 12.sp)
            }
            state.guardRows.forEach { r ->
                Row(Modifier.fillMaxWidth().clickable {
                        state.guardDetail = if (state.guardDetail == r.id) null else r.id }
                    .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(when (r.verdict) {
                        "EXPOSED" -> Mx.Bad; "WARN" -> Mx.Amber; else -> Mx.Phosphor })
                    Text("  " + r.name, color = Mx.Text, fontSize = 14.sp,
                        fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Pill(r.verdict, when (r.verdict) {
                        "EXPOSED" -> Mx.Bad; "WARN" -> Mx.Amber; else -> Mx.Phosphor })
                }
                if (state.guardDetail == r.id) {
                    SelectableText(r.detail(), color = Mx.Dim, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigButton("Contain", { state.runGuardContain() },
                            Modifier.weight(1f), color = Mx.Amber)
                        BigButton("Router checklist", {
                            state.guardFeedback = MeshGuardLogic.ROUTER_CHECKLIST },
                            Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            // v2.15 shell-listener flag rows (same one Scan).
            Spacer(Modifier.height(6.dp))
            Text(ShellWatchLogic.summary(state.shellFlags, state.shellScanned),
                color = if (ShellWatchLogic.needsContain(state.shellFlags))
                    Mx.Bad else Mx.Cyan,
                fontSize = 13.sp, fontWeight = FontWeight.Bold)
            state.shellFlags.filter { it.sev != "UNKNOWN" }.take(6).forEach { f ->
                Column(Modifier.fillMaxWidth().clickable {
                        val key = f.device + f.text
                        state.shellDetail =
                            if (state.shellDetail == key) null else key }
                    .padding(vertical = 4.dp)) {
                    Text(f.digest(), color = Mx.Bad, fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold)
                    if (state.shellDetail == f.device + f.text) {
                        SelectableText(f.detail(), color = Mx.Dim, fontSize = 11.sp)
                        BigButton("Contain shell-listener",
                            { state.runShellContain() },
                            Modifier.fillMaxWidth(), color = Mx.Amber)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            BigButton(if (state.guardRunning) "Scanning…" else "▶ MESH SECURITY SCAN",
                { state.runGuardScan() }, Modifier.fillMaxWidth(), filled = true)
            if (MeshGuardLogic.needsContain(state.guardRows)) {
                Spacer(Modifier.height(8.dp))
                BigButton("■ CONTAIN", { state.runGuardContain() },
                    Modifier.fillMaxWidth(), color = Mx.Bad, filled = true)
            }
            // v2.15 helper lifecycle + one-tap Auto-connect (no typing).
            Spacer(Modifier.height(8.dp))
            Text(HelperLogic.helperLine(state.bridge.running,
                    state.bridge.helperLastSeen, System.currentTimeMillis(),
                    state.bridge.jobs.count { it.state == "queued" },
                    state.bridge.jobs.count { it.state == "running" }),
                color = Mx.Cyan, fontSize = 11.sp)
            state.bridgeDeviceLines().forEach { line ->
                Text(line, color = if (line.contains("CONNECTED"))
                    Mx.Phosphor else Mx.Amber, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.height(6.dp))
            BigButton("Bridge doctor", { state.bridgeDoctor() },
                Modifier.fillMaxWidth())
            if (state.helperFeedback.isNotBlank())
                Text(state.helperFeedback, color = Mx.Dim, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Auto-connect", { state.autoConnectBridge() },
                    Modifier.weight(1f), filled = true)
                BigButton("Copy helper cmd", { state.copyHelperCommand() },
                    Modifier.weight(1f))
                BigButton("Doctor", { state.helperDoctor() },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            BigButton("Copy issues", { state.copyLastIssues() },
                Modifier.fillMaxWidth())
            if (state.issuesFeedback.isNotBlank())
                Text(state.issuesFeedback, color = Mx.Cyan, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp))
            if (state.guardFeedback.isNotBlank()) Text(state.guardFeedback,
                color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }

        // v2.16 Live connections + positioning (verde-live engine).
        SectionTitle("Live connections — 3 devices")
        Card(Modifier.fillMaxWidth()) {
            Text(VerdeLiveLogic.summary(state.liveOpen),
                color = Mx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            VerdeLiveLogic.digest(state.liveOpen, null,
                "stationary fix, rings/RSSI only").forEach { line ->
                Text(line, color = if (line.startsWith("DOWN")) Mx.Bad
                    else if (line.startsWith("WARN")) Mx.Amber else Mx.Dim,
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth().clickable {
                        state.liveDetail = if (state.liveDetail == line) null else line }
                        .padding(vertical = 3.dp))
                if (state.liveDetail == line)
                    SelectableText(line + "\nTermux: live (2s loop) · verde-optimize",
                        color = Mx.Cyan, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton(if (state.liveRunning) "Probing…" else "▶ LIVE",
                    { state.runLive() }, Modifier.weight(1f), filled = true)
                BigButton("Optimize verde", { state.runVerdeOptimize() },
                    Modifier.weight(1f))
            }
            if (state.liveFeedback.isNotBlank())
                Text(state.liveFeedback, color = Mx.Dim, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp))
        }

        // One-button self-ADB + proxy fix remedy (v2.3.6).
        SectionTitle("Remedy — one button")
        Card(Modifier.fillMaxWidth()) {
            Text(SelfAdbLogic.proxyLine(state.proxyVerdict),
                color = if (state.proxyDirty == true) Mx.Amber else Mx.Text, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            BigButton("Fix proxy (self-ADB)", { state.selfAdbProxyFix() }, Modifier.fillMaxWidth())
            if (state.selfFixFeedback.isNotBlank()) Text(state.selfFixFeedback,
                color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }

        // Plug-and-play health checklist: one-tap fix each.
        SectionTitle("Health — tap Fix")
        Card(Modifier.fillMaxWidth()) {
            val seenAgo = if (state.bridge.helperLastSeen == 0L) null
                else (System.currentTimeMillis() - state.bridge.helperLastSeen) / 1000
            LayoutLogic.health(state.scanning, state.bridge.running, seenAgo,
                corePermsOk(ctx), state.store.setupDone).forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (h.ok) "✓" else "!", color = if (h.ok) Mx.Phosphor else Mx.Amber,
                        fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.label, color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(h.detail, color = Mx.Dim, fontSize = 11.sp)
                    }
                    Chip(h.fixLabel, h.ok) {
                        when (h.id) {
                            "scan" -> if (state.scanning) state.refresh() else state.updateScanning(true)
                            "bridge" -> if (state.bridge.running) go("exec")
                                else { state.bridge.start(); state.store.bridgeOn = true }
                            "helper" -> state.showSetup = true
                            "perms" -> state.requestPerms(buildList {
                                add(Manifest.permission.ACCESS_FINE_LOCATION)
                                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                add(Manifest.permission.READ_PHONE_STATE)
                                if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
                                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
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
            if (attention.isEmpty()) Text("Nothing strong and unapproved nearby. Refresh scan to re-check.",
                color = Mx.Dim, fontSize = 13.sp)
            attention.take(6).forEach { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(s.label, color = Mx.Text, fontSize = 14.sp)
                        Text("${s.source} · ${s.rssi ?: "?"} dBm · ~${s.estRangeM.toInt()} m", color = Mx.Dim, fontSize = 11.sp)
                    }
                    Chip("Approve", false) { state.approve(s.id) }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        BigButton(if (state.safeMode) "SAFE MODE ON — tap to exit" else "SAFE MODE",
            { state.updateSafeMode(!state.safeMode) }, Modifier.fillMaxWidth(),
            color = if (state.safeMode) Mx.Amber else Mx.Bad)

        SectionTitle("Tools — long-press drag to reorder")
        val tools: Map<String, Pair<String, () -> Unit>> = mapOf(
            "scan" to ("◉ Scan — digest · OSINT · Network · Pentest" to { go("scan") }),
            "verde" to ("⬢ Verde — camera · Guard · Intrusion" to { go("verde") }),
            "devices" to ("⬣ Devices — group · Mesh · Timeline" to { go("devices") }),
            "pentest" to ("▶ Pentest — recon · Wi-Fi · exposure · findings" to { go("scan:pentest") }),
            "map" to ("OSINT Map — street map + signals" to { go("scan:map") }),
            "network" to ("Network — discovery + topology" to { go("scan:network") }),
            "exec" to ("Executive — offense/defense · connections · pipelines" to { go("exec") }),
            "timeline" to ("Timeline — case log" to { go("devices:timeline") }),
            "vault" to ("Vault — encrypted store" to { state.panel = "vault" }),
            "safe" to ("Safe Mode info" to { state.panel = "safe" }),
            "netcore" to ("Network Core — carrier/cell" to { state.panel = "netcore" }),
            "apk" to ("APK Analyzer — jadx via Bridge" to { state.panel = "apk" }),
            "setup" to ("Setup wizard — plug-and-play" to { state.showSetup = true }),
        )
        ReorderableColumn(state.homeOrder, key = { it }, itemHeightDp = 60,
            onMove = { f, t -> state.reorder("home", f, t) }) { id ->
            val (label, action) = tools[id] ?: (id to {})
            Row(Modifier.fillMaxSize().clickable { action() },
                verticalAlignment = Alignment.CenterVertically) {
                Text("⠿", color = Mx.Dim, fontSize = 18.sp, modifier = Modifier.width(32.dp))
                Text(label, color = Mx.Phosphor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Undo layout", {
                layoutMsg = if (state.undoLayout()) "layout restored" else "nothing to undo"
            }, Modifier.weight(1f))
            BigButton("Reset layout", { state.resetLayout(); layoutMsg = "layout reset to defaults" },
                Modifier.weight(1f))
        }
        if (layoutMsg.isNotBlank()) Text(layoutMsg, color = Mx.Phosphor, fontSize = 12.sp,
            modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(16.dp))
        Text("Wi-Fi ${state.signals.count { it.source == Source.WIFI }} · BLE ${state.signals.count { it.source == Source.BLE }} · " +
            "Cell ${state.signals.count { it.source == Source.CELL }} · LAN ${state.signals.count { it.source == Source.LAN }} · " +
            "mDNS ${state.signals.count { it.source == Source.MDNS }} · SSDP ${state.signals.count { it.source == Source.SSDP }} · " +
            "Tailnet/verde/TV ${state.signals.count { it.source in listOf(Source.TAILSCALE, Source.VERDE, Source.TV) }}",
            color = Mx.Dim, fontSize = 12.sp)
    }
}
