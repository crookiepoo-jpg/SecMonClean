package com.example.secmon.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.ConsolidatedLogic
import com.example.secmon.core.ExecutiveLogic
import com.example.secmon.core.HubDigest
import com.example.secmon.core.IntuitiveLogic
import com.example.secmon.core.Severity
import com.example.secmon.core.VerdeLogic

/** Executive tab (v2.1, replaces Console UI): whitehat offense/defense,
 *  connection manager/manipulator, pipelines, server/streaming, mesh (no shield/gate).
 *  Bridge stays internal backend; every tap shows feedback. */
@Composable
fun ExecutiveScreen(state: AppState, go: (String) -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { state.meshCheck() }
    val crit = state.pentestResult?.findings?.count { it.severity == Severity.CRITICAL } ?: 0
    val high = state.pentestResult?.findings?.count { it.severity == Severity.HIGH } ?: 0
    val strong = state.signals.count { !it.approved && (it.rssi ?: -999) > -60 }
    val posture = remember(state.verdeState.phase, state.meshVerdeAdb, state.meshTvAdb,
        state.bridge.running, state.scanning, crit, high, strong) {
        ExecutiveLogic.posture(state.verdeState.phase == "LIVE", state.meshVerdeAdb,
            state.meshTvAdb, state.bridge.running, state.scanning, crit, high, strong)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Executive", color = Mx.Phosphor, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Whitehat offense/defense · connection manager · pipelines · own LAN/tailnet only",
            color = Mx.Dim, fontSize = 12.sp)
        if (state.execFeedback.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Card(Modifier.fillMaxWidth()) {
                Text(state.execFeedback, color = Mx.Phosphor, fontSize = 13.sp)
            }
        }
        SectionTitle("Posture")
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${posture.score}/100  ${posture.grade}",
                    color = if (posture.score >= 80) Mx.Phosphor else Mx.Amber,
                    fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Pill("Verde " + state.verdeState.phase,
                    if (state.verdeState.phase == "LIVE") Mx.Phosphor else Mx.Amber)
            }
            posture.reasons.forEach { Text("• $it", color = Mx.Text, fontSize = 12.sp) }
            Spacer(Modifier.height(8.dp))
            Text(HubDigest.summaryLine(state.signals, HubDigest.rows(state.signals,
                state.verdeState.phase == "LIVE", state.meshVerdeAdb, state.meshTvAdb,
                state.bridge.running, state.wanIp)), color = Mx.Dim, fontSize = 12.sp)
        }

        SectionTitle("Offense — whitehat, own LAN")
        Card(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (state.pentestRunning) "Pentest running…" else "Run pentest",
                    { state.runPentest(); go("scan:pentest") }, Modifier.weight(1f))
                BigButton("Scan digest", { go("scan") }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Deep scan (nmap)", { state.queuePipe("pentest-deep") }, Modifier.weight(1f))
                BigButton("Import bridge", { state.execFeedback = state.importBridgeNmap() },
                    Modifier.weight(1f))
            }
            Text(state.pentestPhase, color = Mx.Dim, fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp))
            ExecutiveLogic.OFFENSE_PLAYBOOK.forEach { (k, v) -> KV(k, v) }
        }

        SectionTitle("Defense")
        Card(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("LOCK verde", { state.verdeCommand("LOCK NOW", "/guard/command",
                    VerdeLogic.guardCommandBody("lock"), tokenHeader = true)
                    state.execFeedback = "LOCK NOW sent (Samsung-only) — banner in Verde" },
                    Modifier.weight(1f), color = Mx.Bad)
                BigButton("CHECK node", { state.verdeCommand("CHECK NODE", "/guard/check",
                    "{}", tokenHeader = true)
                    state.execFeedback = "CHECK NODE sent" }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("UNLOCK verde", { state.verdeCommand("UNLOCK", "/guard/command",
                    VerdeLogic.guardCommandBody("unlock"), tokenHeader = true)
                    state.execFeedback = "UNLOCK sent" }, Modifier.weight(1f))
                BigButton(if (state.safeMode) "Safe Mode ON" else "Safe Mode",
                    { state.updateSafeMode(!state.safeMode)
                      state.execFeedback = "Safe Mode " + if (state.safeMode) "ON" else "off" },
                    Modifier.weight(1f), color = Mx.Amber)
            }
            ExecutiveLogic.DEFENSE_PLAYBOOK.forEach { (k, v) -> KV(k, v) }
        }

        SectionTitle("Connection manager")
        Card(Modifier.fillMaxWidth()) {
            ExecutiveLogic.nodes(state.verdeState.phase, state.verdeState.base,
                state.meshVerdeAdb, state.meshTvAdb, state.bridge.running,
                state.wanIp).forEach { n ->
                KV("${n.label} · ${n.role}", "${n.endpoint} — ${n.state}")
                Text(n.detail, color = Mx.Dim, fontSize = 11.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Verde connect", { state.verdeConnect()
                    state.execFeedback = "Verde connecting LAN then tailnet…" }, Modifier.weight(1f))
                BigButton(if (state.bridge.running) "Bridge OFF" else "Bridge ON", {
                    if (state.bridge.running) { state.bridge.stop(); state.store.bridgeOn = false }
                    else { state.bridge.start(); state.store.bridgeOn = true }
                    state.execFeedback = "Bridge " + if (state.bridge.running) "ON" else "OFF"
                }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Mesh proxy start", { state.queuePipe("mesh-proxy-start") },
                    Modifier.weight(1f), color = Mx.Amber)
                BigButton("Mesh upgrade TV+verde", { state.queuePipe("mesh-upgrade") },
                    Modifier.weight(1f))
            }
            val mesh = IntuitiveLogic.meshHealth(state.meshVerdeNode, state.meshVerdeSsh,
                state.meshTvSsh, state.meshTvAgent, state.meshProxy,
                state.meshVerdeAdb, state.meshTvAdb)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(if (mesh.score >= 60) Mx.Phosphor else Mx.Amber)
                Text("  Mesh ${mesh.score}/100 · ${mesh.label} · ${mesh.detail}",
                    color = Mx.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            ConfidenceBar(mesh.score / 100f,
                if (mesh.score >= 60) Mx.Phosphor else Mx.Amber)
            Text("Mesh (shield/gate removed): verde node " +
                (if (state.meshVerdeNode == true) "UP" else "?") + " · verde ssh " +
                (if (state.meshVerdeSsh == true) "UP" else "?") + " · TV ssh " +
                (if (state.meshTvSsh == true) "UP" else "?") + " · proxy " +
                (if (state.meshProxy == true) "UP" else "?") +
                ". LAN ADB open = exposed, no auto-off — debugging OFF steady-state.",
                color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            if (state.meshVerdeAdb == true || state.meshTvAdb == true) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.meshVerdeAdb == true)
                        BigButton("Fix: verde debugging OFF",
                            { state.queuePipe("adb-off-verde") }, Modifier.weight(1f), color = Mx.Bad)
                    if (state.meshTvAdb == true)
                        BigButton("Fix: TV debugging OFF",
                            { state.queuePipe("adb-off-tv") }, Modifier.weight(1f), color = Mx.Bad)
                }
                BigButton("Verify mesh", { state.meshCheck(force = true)
                    state.execFeedback = "Verifying mesh paths…" }, Modifier.fillMaxWidth())
            }
            if (state.remedyFeedback.isNotBlank())
                Text(state.remedyFeedback, color = Mx.Phosphor, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp))
            Text("Remedy buttons execute via Bridge helper with live feedback + auto-verify; Verify re-probes.",
                color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }

        SectionTitle("Pipelines — server · streaming · piping")
        Card(Modifier.fillMaxWidth()) {
            ExecutiveLogic.PIPELINES.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(p.label, color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(p.desc, color = Mx.Dim, fontSize = 11.sp)
                    }
                    Chip("Run", false) {
                        if (p.id == "stream") { state.queuePipe("stream"); go("verde") }
                        else state.queuePipe(p.id)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            BigButton("Verde camera / stream", { go("verde") }, Modifier.fillMaxWidth())
        }

        SectionTitle("All projects — one CORE")
        Card(Modifier.fillMaxWidth()) {
            ConsolidatedLogic.GROUPS.forEach { g ->
                Text(g, color = Mx.Phosphor, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                ConsolidatedLogic.TOOLS.filter { it.group == g }.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .background(Mx.Surface2.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t.label, color = Mx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(t.desc, color = Mx.Dim, fontSize = 11.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Chip("Run", false) { state.queueTool(t.id) }
                    }
                }
            }
            Text("Each project once — duplicates merged, complements labelled. Missing tool = PENDING + zip name, never faked.",
                color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }

        SectionTitle("Executive report")
        Card(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Generate report", { state.generateExecutiveReport() }, Modifier.weight(1f))
                if (state.execReport.isNotBlank()) CopyChip("Copy report", state.execReport)
                BigButton("Copy issues", { state.copyLastIssues() },
                    Modifier.weight(1f))
            }
            if (state.execReport.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Chip("Share report", false) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "CORE Executive Report")
                        putExtra(Intent.EXTRA_TEXT, state.execReport)
                    }
                    ctx.startActivity(Intent.createChooser(send, "Share executive report"))
                }
                Spacer(Modifier.height(8.dp))
                SelectableText(state.execReport.take(3000), color = Mx.Text, fontSize = 12.sp)
            } else Text("No report yet — Generate builds posture + digest + pentest + connections.",
                color = Mx.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(16.dp))
    }
}
