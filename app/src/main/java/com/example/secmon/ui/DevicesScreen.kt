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
import com.example.secmon.core.IntuitiveLogic
import com.example.secmon.core.Source

/** CORE Devices + Mesh: group table, Samsung parent, verde/TV peers,
 *  mesh state (shield/gate removed), way-in for every row. */
@Composable
fun DevicesScreen(state: AppState, initialSeg: String = "devices") {
    var seg by remember(initialSeg) { mutableStateOf(initialSeg) }
    LaunchedEffect(Unit) { state.meshCheck() }
    val meshOk = state.meshNodeTunnel == true && state.bridge.running
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("DEVICES",
            pillText = if (meshOk) "OK" else "CHECK",
            pillColor = if (meshOk) Mx.Phosphor else Mx.Amber)
        Text("Samsung parent · verde + TV equal peers · tailnet mesh, no shield/gate",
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
            KV("☀ Samsung (admin)", "tailnet 100.68.211.98 · inbound blocked except muse MCP:8795 · receiver:8787 proxy:15557 bridge:47821")
            KV("Verde .26 (peer)", "tailnet 100.86.112.88 / verde · ssh:8022 web:8080 node-ssh:18788 · " +
                if (state.verdeState.phase == "LIVE") "UP" else state.verdeState.phase)
            KV("TV TCL (client)", "tailnet 100.80.21.46 / tv · ssh:8022 sshd:2222 · 2 Xbox / 4 TV household")
            KV("Router .1", "192.168.4.1 · eero gateway · UPnP/remote-admin OFF")
            KV("Xbox .24 + .30", "approved/mine · manual🔒 ID 100% · Xbox OS")
            KV("LR Roku .31", "192.168.4.31 · TCL Roku TV P103X · Roku OS 16.0.4 · AirPlay 377.40.00 · ECP limited · manual🔒")
            KV("Party Room Roku .161", "192.168.4.161 · onn Roku TV C250X · Roku OS 16.0.4 · AirPlay 377.40.00 · manual🔒 (not eero)")
            KV("Extender? .159", "192.168.4.159 · candidate, unproven — hub investigate")
        }
        if (seg == "mesh") {
            val mesh = IntuitiveLogic.meshHealth(state.meshNodeTunnel, state.meshVerdeSsh,
                state.meshTvSsh, state.meshTvAgent, state.meshProxy,
                state.meshVerdeAdb, state.meshTvAdb)
            SectionTitle("Mesh health")
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    StatusDot(if (mesh.score >= 60) Mx.Phosphor else Mx.Amber)
                    Text("  ${mesh.score}/100 · ${mesh.label}", color = Mx.Text,
                        fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                ConfidenceBar(mesh.score / 100f,
                    if (mesh.score >= 60) Mx.Phosphor else Mx.Amber)
                Text(mesh.detail, color = Mx.Dim, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
            SectionTitle("Mesh (shield/gate removed)")
            Card(Modifier.fillMaxWidth()) {
                MeshKv("Node tunnel 127.0.0.1:18788 (Tailscale SSH :8022)", state.meshNodeTunnel)
                if (state.meshNodeTunnel != true) FixChip("Fix: node restart (Tailscale SSH)") {
                    state.runNode() }
                MeshKv("Verde ssh :8022 (tailnet)", state.meshVerdeSsh)
                if (state.meshVerdeSsh != true) FixChip("Fix: mesh upgrade verde") {
                    state.queuePipe("mesh-upgrade") }
                MeshKv("TV ssh:8022 / sshd:2222", state.meshTvSsh)
                if (state.meshTvSsh != true) FixChip("Fix: mesh upgrade TV") {
                    state.queuePipe("mesh-upgrade") }
                MeshKv("Samsung receiver :8787", state.meshTvAgent)
                if (state.meshTvAgent != true) FixChip("Fix: mesh upgrade TV (agent relaunch)") {
                    state.queuePipe("mesh-upgrade") }
                MeshKv("Mesh proxy :15557", state.meshProxy)
                if (state.meshProxy != true) FixChip("Fix: start mesh proxy") {
                    state.queuePipe("mesh-proxy-start") }
                AdbKv("ADB verde LAN :5555", state.meshVerdeAdb)
                if (state.meshVerdeAdb == true) FixChip("⚑ verde ADB flagged, left running") {
                    state.meshFeedback = state.adbFlagLine("verde") }
                AdbKv("ADB TV LAN :5555", state.meshTvAdb)
                if (state.meshTvAdb == true) FixChip("⚑ TV ADB flagged, left running") {
                    state.meshFeedback = state.adbFlagLine("TV") }
                if (state.meshFeedback.isNotBlank())
                    Text(state.meshFeedback, color = Mx.Phosphor, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp))
                KV("WAN public IP", state.wanIp.ifBlank { "not checked" })
                KV("Bridge", if (state.bridge.running) "ON :47821 localhost token" else "OFF")
                KV("Verde route", state.verdeState.base.ifBlank { "not connected" })
                Text("No shield/gate: proxy is tailnet-bind + tailnet-source only. " +
                    "ADB flagged only, left running — CORE never auto-disables it.",
                    color = Mx.Amber, fontSize = 11.sp)
            }
            Spacer(Modifier.height(10.dp))
            BigButton("Verify: mesh check", { state.meshCheck(force = true)
                state.meshFeedback = "Verifying mesh paths…" }, Modifier.fillMaxWidth())
            SectionTitle("Termux mesh commands")
            Card(Modifier.fillMaxWidth()) {
                SelectableText("mesh status\nmesh upgrade-all\nmesh proxy start\n" +
                    "ssh verde\nssh tv\ntrust-mesh dashboard\nmesh-shell status",
                    fontSize = 12.sp)
                CopyChip("Copy commands", "mesh status")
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
                                ConfidenceBar(id.confidence / 100f,
                                    if (id.confidence >= 70) Mx.Phosphor else Mx.Amber)
                                Text(id.plain(), color = Mx.Text, fontSize = 11.sp)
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
        true -> "OPEN ⚑ flagged, left running, never auto-disabled"
        false -> "closed ✓"
        null -> "not checked — tap Mesh check"
    })
}

@Composable
private fun MeshKv(label: String, open: Boolean?) {
    KV(label, when (open) {
        true -> "OPEN ✓ mesh path up"
        false -> "closed — mesh upgrade / wake peer"
        null -> "not checked — tap Mesh check"
    })
}

/** Cody rule: every error/threat gets a functional button that starts the
 *  remedy execution (feedback in meshFeedback, Verify re-probes). */
@Composable
private fun FixChip(label: String, onFix: () -> Unit) {
    Chip(label, false) { onFix() }
    Spacer(Modifier.height(4.dp))
}
