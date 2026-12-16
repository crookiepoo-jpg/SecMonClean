package com.example.secmon.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.FusionLogic
import com.example.secmon.core.IdentityLogic
import com.example.secmon.core.Source

/** CORE Devices + Mesh: group table, Samsung parent, verde/TV peers,
 *  ADB shield state, way-in for every row. */
@Composable
fun DevicesScreen(state: AppState, initialSeg: String = "devices") {
    var seg by remember(initialSeg) { mutableStateOf(initialSeg) }
    LaunchedEffect(Unit) { state.meshCheck() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("DEVICES", color = Mx.Phosphor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Samsung parent · verde + TV equal peers · gate shut = no ADB outside",
            color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Devices", seg == "devices") { seg = "devices" }
            Chip("Mesh", seg == "mesh") { seg = "mesh" }
            Chip("Timeline", seg == "timeline") { seg = "timeline" }
        }
        if (seg == "timeline") { TimelineScreen(state); return@Column }
        SectionTitle("Core group")
        Card(Modifier.fillMaxWidth()) {
            KV("☀ Samsung (parent)", "192.168.4.28 · 100.68.211.98 · gatekeeper")
            KV("Verde .26 (peer)", "192.168.4.26 · 100.86.112.88 · node/camera/guard · " +
                if (state.verdeState.phase == "LIVE") "UP" else state.verdeState.phase)
            KV("TV .23 TCL (peer)", "192.168.4.23 · Cast/receiver · 2 Xbox / 4 TV household")
            KV("Router .1", "192.168.4.1 · eero gateway · UPnP/remote-admin OFF")
            KV("Xbox .24 + .30", "approved/mine · manual🔒 ID 100% · Xbox OS")
            KV("Roku .161", "192.168.4.161 · streaming (SSDP Roku, not eero)")
            KV("Extender? .159", "192.168.4.159 · candidate, unproven — hub investigate")
        }
        if (seg == "mesh") {
            SectionTitle("Mesh / ADB shield")
            Card(Modifier.fillMaxWidth()) {
                AdbKv("ADB verde :5555", state.meshVerdeAdb)
                AdbKv("ADB TV :5555", state.meshTvAdb)
                KV("WAN public IP", state.wanIp.ifBlank { "not checked" })
                KV("Bridge", if (state.bridge.running) "ON :47821 localhost token" else "OFF")
                KV("Verde route", state.verdeState.base.ifBlank { "not connected" })
                Text("ADB has no source-IP allowlist: shielded = debugging OFF + " +
                    "watchdog auto-off + Samsung gate window, not invisible while ON.",
                    color = Mx.Amber, fontSize = 11.sp)
            }
            Spacer(Modifier.height(10.dp))
            BigButton("Mesh check", { state.meshCheck(force = true) }, Modifier.fillMaxWidth())
            SectionTitle("Termux mesh commands")
            Card(Modifier.fillMaxWidth()) {
                SelectableText("vpn-mesh verify\nvpn-mesh gate open 15\nvpn-mesh gate close\n" +
                    "trust-mesh dashboard\nadb-shield status\nssh verde\nmesh-shell status",
                    fontSize = 12.sp)
                CopyChip("Copy commands", "vpn-mesh verify")
            }
        } else {
            SectionTitle("Seen this scan (fused, way-in in Scan digest)")
            val fused = remember(state.signals) { FusionLogic.fuse(state.signals) }
            Card(Modifier.fillMaxWidth()) {
                if (fused.isEmpty()) Text("No scan yet — Scan tab > Start scan.",
                    color = Mx.Dim, fontSize = 12.sp)
                fused.take(30).forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(s.label, color = sectionColor(
                                when (s.source) { Source.BLE -> "BLE"; Source.WIFI -> "WiFi"
                                    Source.CELL -> "Cell"; Source.VERDE -> "Verde"
                                    Source.TV -> "TV"; else -> "LAN" }),
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("${s.source} · ${s.detail.take(90)}" +
                                if (s.approved) " · mine" else "",
                                color = Mx.Dim, fontSize = 11.sp)
                            state.identities[IdentityLogic.keyOf(s)]?.let { id ->
                                Text(id.line(), color = Mx.Phosphor, fontSize = 11.sp)
                                Text("evidence: ${id.evidence.sorted().joinToString(" · ").take(140)}",
                                    color = Mx.Dim, fontSize = 10.sp) }
                        }
                        if (!s.approved) Chip("Approve", false) { state.approve(s.id) }
                    }
                }
            }
            if (state.approveFeedback.isNotBlank())
                Text(state.approveFeedback, color = Mx.Phosphor, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Top-level composable (a local fun calling KV caused the v2.0.0 CI failure:
 *  composable invocations cannot happen from a non-composable local function). */
@Composable
private fun AdbKv(label: String, open: Boolean?) {
    KV(label, when (open) {
        true -> "OPEN — CRITICAL, debugging OFF or gate window only"
        false -> "closed ✓ shielded"
        null -> "not checked — tap Mesh check"
    })
}
