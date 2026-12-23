package com.example.secmon.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.example.secmon.core.CoreVersion
import com.example.secmon.core.MeshGuardLogic
import com.example.secmon.core.ShellWatchLogic
import com.example.secmon.core.VerdeLiveLogic
import kotlinx.coroutines.delay

/** CORE v3.7.1 Home: ONE screen, no scroll. Live 3-device digest +
 *  five buttons + Cam. Every capability stays reachable once, in
 *  Scan/Contain detail, its tab, or Exec bare commands (old commands are
 *  aliases) — see CONSOLIDATION.md. ADB is flagged only, never
 *  auto-disabled; it is left running. */
@Composable
fun HomeScreen(state: AppState, go: (String) -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        // v3.9.7 MANUAL ONLY: one check on open, no live loop.
        state.meshCheck(); state.runLive()
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("CORE", CoreVersion.homeSubtitle())
        Spacer(Modifier.height(10.dp))
        Card(Modifier.fillMaxWidth()) {
            Text(VerdeLiveLogic.summary(state.liveOpen), color = Mx.Text,
                fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            VerdeLiveLogic.digest(state.liveOpen, null,
                "stationary fix, rings/RSSI only").forEach { line ->
                Text(line, color = when {
                    line.startsWith("DOWN") -> Mx.Bad
                    line.startsWith("WARN") -> Mx.Amber
                    else -> Mx.Dim
                }, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(MeshGuardLogic.summary(state.guardRows) + " · " +
                ShellWatchLogic.summary(state.shellFlags, state.shellScanned),
                color = Mx.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("ADB verde " + adbFlag(state.meshVerdeAdb) +
                " · TV " + adbFlag(state.meshTvAdb) +
                " · Bridge " + if (state.bridge.running) "ON" else "OFF" +
                " · ${state.signals.size} signals",
                color = Mx.Text, fontSize = 12.sp)
            state.bridgeDeviceLines().forEach { line ->
                Text(line, color = if (line.contains("CONNECTED"))
                    Mx.Phosphor else Mx.Amber, fontSize = 11.sp)
            }
            val feedback = listOf(state.guardFeedback, state.liveFeedback,
                state.helperFeedback, state.issuesFeedback)
                .firstOrNull { it.isNotBlank() && !it.contains("not scanned") &&
                    !it.contains("not probed") && !it.contains("not checked") }
            if (feedback != null)
                Text(feedback, color = Mx.Dim, fontSize = 11.sp, maxLines = 3,
                    modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        BigButton("GUI OPS CENTER", {
            // v3.7.1: start gui web in Termux first (watched), then open;
            // opening a dead localhost page was a dead button.
            state.enqueueRemedy(
                "command -v gui >/dev/null && (gui web 8790 >/dev/null 2>&1 & echo gui-web-starting) || echo 'PENDING core-gui not installed — unzip core-gui zip, run install, retry'",
                "GUI ops center")
            android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed({ runCatching {
                    ctx.startActivity(android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("http://127.0.0.1:8790/"))) } }, 2500)
        }, Modifier.fillMaxWidth(), color = Mx.Cyan)
        Spacer(Modifier.weight(1f))
        BigButton("Scan", {
            state.updateScanning(true); state.runGuardScan(); state.runLive()
            go("scan")
        }, Modifier.fillMaxWidth(), filled = true)
        Spacer(Modifier.height(8.dp))
        BigButton("Contain", { state.runGuardContain(); go("scan:contain") },
            Modifier.fillMaxWidth(), color = Mx.Amber)
        Spacer(Modifier.height(8.dp))
        BigButton("Connect", { state.runConnect() }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        BigButton("Push", { state.runPush() }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        BigButton("Node " + when (state.meshNodeTunnel) {
            true -> "● LIVE node-ssh:18788"; false -> "○ DOWN — tap fix"; null -> "node-ssh:18788"
        }, { state.runNode(); go("verde") },
            Modifier.fillMaxWidth(), color = Mx.Phosphor)
        Spacer(Modifier.height(8.dp))
        BigButton("NFC Debug — reader + HCE", { go("nfc") },
            Modifier.fillMaxWidth(), color = Mx.Cyan)
        Spacer(Modifier.height(8.dp))
        BigButton("STATUS FLOAT — connections over apps", {
            com.example.secmon.core.Notify.toast(ctx,
                com.example.secmon.core.StatusFloat.start(ctx))
        }, Modifier.fillMaxWidth(), color = Mx.Phosphor)
        Spacer(Modifier.height(8.dp))
        BigButton("Issues", { state.copyLastIssues() },
            Modifier.fillMaxWidth(), color = Mx.Cyan)
    }
}

/** Flag only: open ADB is reported, never turned off by CORE. */
private fun adbFlag(open: Boolean?): String = when (open) {
    true -> "OPEN ⚑ flagged, left running"
    false -> "closed ✓"
    null -> "?"
}
