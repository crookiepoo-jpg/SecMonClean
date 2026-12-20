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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.ConsolidatedLogic
import com.example.secmon.core.ExecutiveLogic
import com.example.secmon.core.ProArchLogic
import com.example.secmon.core.Severity

/** Exec: ONE family, bare commands — `scan|contain|connect|push|ftp|bt|
 *  caps|issues|doctor` (v4.0.11: `core ` prefix unnecessary, optional alias). No capability lost: every pre-v3 command and
 *  `tool <legacy-id>` still works in the command box below; only the
 *  duplicate All-projects buttons retired. ADB flagged, left running. */
@Composable
fun ExecutiveScreen(state: AppState, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var cmd by remember { mutableStateOf("") }
    // v3.9.2: Run must always be tappable — command card first, keyboard
    // dismissed on run so it never covers the button/feedback.
    fun runCmd() { keyboard?.hide(); focus.clearFocus(); state.runConsole(cmd) }
    LaunchedEffect(Unit) { state.meshCheck() }
    val crit = state.pentestResult?.findings?.count { it.severity == Severity.CRITICAL } ?: 0
    val high = state.pentestResult?.findings?.count { it.severity == Severity.HIGH } ?: 0
    val strong = state.signals.count { !it.approved && (it.rssi ?: -999) > -60 }
    val posture = ExecutiveLogic.posture(state.verdeState.phase == "LIVE",
        state.meshVerdeAdb, state.meshTvAdb, state.bridge.running,
        state.scanning, crit, high, strong)
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("Exec")
        Text("scan|contain|connect|push|ftp|bt|caps|issues|doctor · core prefix optional · own LAN/tailnet only",
            color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        // Command FIRST: Run was below the fold, clipped by the banner/nav
        // and covered by the keyboard — Cody could not tap it.
        SectionTitle("Command — bare, or any old alias")
        Card(Modifier.fillMaxWidth()) {
            Field("Command (e.g. scan)", cmd, { cmd = it },
                Modifier.fillMaxWidth(), onSubmit = { runCmd() })
            Spacer(Modifier.height(10.dp))
            BigButton("▶ Run command", { runCmd() },
                Modifier.fillMaxWidth().heightIn(min = 64.dp), filled = true)
            if (state.consoleOut.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                SelectableText(state.consoleOut.takeLast(3000),
                    color = Mx.Text, fontSize = 11.sp)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Posture ${posture.score}/100 ${posture.grade}",
                    color = if (posture.score >= 80) Mx.Phosphor else Mx.Amber,
                    fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Pill("Verde " + state.verdeState.phase,
                    if (state.verdeState.phase == "LIVE") Mx.Phosphor else Mx.Amber)
            }
            posture.reasons.forEach { Text("• $it", color = Mx.Text, fontSize = 12.sp) }
            if (state.execFeedback.isNotBlank())
                Text(state.execFeedback, color = Mx.Phosphor, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
        }
        SectionTitle("Pro architecture — no mini-PC")
        Card(Modifier.fillMaxWidth()) {
            Text(ProArchLogic.summary(), color = Mx.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Pro doctor", { state.runConsole("pro doctor") },
                    Modifier.weight(1f))
                BigButton("Reconcile", { state.runConsole("pro reconcile") },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("ACL policy", { state.runConsole("pro acl") },
                    Modifier.weight(1f))
                BigButton("Metrics", { state.runConsole("pro metrics") },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Bind audit", { state.runConsole("pro bind") },
                    Modifier.weight(1f))
                BigButton("Snapshot", { state.runConsole("pro snapshot") },
                    Modifier.weight(1f))
            }
            Text("TAP-NEEDED once: tag devices in Tailscale admin BEFORE " +
                "pasting ACL (lockout-safe order in pro acl). " +
                "Rollback: pro deploy list, then pro rollback.",
                color = Mx.Amber, fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp))
        }
        SectionTitle("commands — one family")
        Card(Modifier.fillMaxWidth()) {
            ConsolidatedLogic.TOOLS.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    .background(Mx.Surface2.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.label, color = Mx.Text, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold)
                        Text(t.desc, color = Mx.Dim, fontSize = 11.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Chip("Run", false) {
                        when (t.id) {
                            "scan" -> { state.queueTool(t.id); go("scan") }
                            "contain" -> { state.queueTool(t.id); go("scan:contain") }
                            "ftp" -> { state.queueTool(t.id); go("scan:pentest") }
                            "bt" -> { state.queueTool(t.id); go("scan:packet") }
                            else -> state.queueTool(t.id)
                        }
                    }
                }
            }
            Text("Legacy aliases kept: tool <id> for all " +
                "${ConsolidatedLogic.LEGACY_TOOLS.size} pre-v3 tools, plus every " +
                "old command below. Missing tool = PENDING + zip, never faked.",
                color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }
        SectionTitle("Report")
        Card(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Generate report", { state.generateExecutiveReport() },
                    Modifier.weight(1f))
                BigButton("Copy issues", { state.copyLastIssues() }, Modifier.weight(1f))
            }
            if (state.execReport.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CopyChip("Copy report", state.execReport)
                    Chip("Share report", false) {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "CORE Executive Report")
                            putExtra(Intent.EXTRA_TEXT, state.execReport)
                        }
                        ctx.startActivity(Intent.createChooser(send, "Share executive report"))
                    }
                }
                Spacer(Modifier.height(8.dp))
                SelectableText(state.execReport.take(3000), color = Mx.Text, fontSize = 12.sp)
            }
        }
        // Bottom clearance so the last buttons scroll clear of banner/nav.
        Spacer(Modifier.height(120.dp))
    }
}
