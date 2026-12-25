package com.example.secmon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.CoreVersion
import com.example.secmon.core.GuardRow
import com.example.secmon.core.MeshGuardLogic
import com.example.secmon.core.ShellWatchLogic
import com.example.secmon.core.VerdeLiveLogic

/** CORE v4.0.28 Home — redesigned for one-glance triage:
 *  (1) system VERDICT pill + banner answers "am I OK?" first,
 *  (2) SECURITY card elevated to the top (CORE's whole job) with an
 *      Investigate action, dedup'd (was printed twice),
 *  (3) per-device rows with a single health dot + one-line + inline
 *      [Repair] (replacing buried "fix: core repair" text),
 *  (4) clear button hierarchy: Scan primary, Contain guarded/amber,
 *      utilities demoted to a compact 2-col grid.
 *  Same data sources + nav as before; every capability still reachable.
 *  ADB stays flagged only, never auto-disabled. */
@Composable
fun HomeScreen(state: AppState, go: (String) -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        // One check on open, no live loop.
        state.meshCheck(); state.runLive()
        // v4.0.28: bridge-helper self-heals on open (owner request — this
        // was a manual Connect tap every single time). autoConnectBridge()
        // early-returns when the helper heartbeat is alive, so running it
        // here is idempotent and never loops; it only acts when down.
        // v4.0.29/30: skip while packet capture owns the VPN slot or capture
        // mode is armed — repair can't win the slot (one VPN on unrooted
        // Android). Self-heals automatically once capture stops.
        if (!state.captureMode && !state.captureHoldsVpn() && !state.bridge.isHelperAlive())
            state.autoConnectBridge()
    }

    val capture = state.captureHoldsVpn() || state.captureMode
    val scanned = state.guardRows.isNotEmpty()
    val rows = if (scanned) state.guardRows else MeshGuardLogic.DEVICES
    // ADB-left-running EXPOSED is the accepted posture (flagged, not an
    // alarm); a non-ADB EXPOSED or a shell-listener is a real ALERT.
    val genuineExposed = state.guardRows.sumOf { r ->
        r.findings.count { it.sev == "EXPOSED" && "ADB" !in it.text } }
    val adbExposed = state.guardRows.sumOf { r ->
        r.findings.count { it.sev == "EXPOSED" && "ADB" in it.text } }
    val warnCount = state.guardRows.count { it.verdict == "WARN" }
    val shellListener = state.shellFlags.count { it.sev == "SHELL-LISTENER" }
    val nodeDown = state.meshNodeTunnel == false
    val bridgeDown = !state.bridge.running

    val (verdict, vColor) = when {
        capture -> "CAPTURE" to Mx.Cyan
        !scanned -> "CHECK" to Mx.Amber
        genuineExposed > 0 || shellListener > 0 -> "ALERT" to Mx.Bad
        warnCount > 0 || adbExposed > 0 || nodeDown || bridgeDown -> "DEGRADED" to Mx.Amber
        else -> "HEALTHY" to Mx.Phosphor
    }
    val nodeTxt = when (state.meshNodeTunnel) { true -> "up"; false -> "down"; null -> "?" }
    val banner = when {
        state.captureHoldsVpn() ->
            "PCAP holds the VPN slot — Tailscale + mesh paused · tap Exit capture to restore"
        state.captureMode ->
            "Capture mode armed — auto-repair held · start PCAPdroid, then Exit to restore mesh"
        else -> (if (scanned) "${rows.size} devices" else "tap Scan to probe") +
            " · node $nodeTxt · bridge ${if (state.bridge.running) "on" else "off"}" +
            " · ${state.signals.size} signals"
    }

    // Security card colour + short pill
    val secColor = when {
        !scanned -> Mx.Dim
        genuineExposed > 0 || shellListener > 0 -> Mx.Bad
        adbExposed > 0 || warnCount > 0 -> Mx.Amber
        else -> Mx.Phosphor
    }
    val secShort = when {
        !scanned -> "?"
        genuineExposed > 0 -> "EXPOSED"
        shellListener > 0 -> "SHELL ⚑"
        adbExposed > 0 -> "ADB OPEN"
        warnCount > 0 -> "WARN"
        else -> "OK"
    }
    val secLine = MeshGuardLogic.summary(state.guardRows) + " · shell-listener " +
        if (shellListener > 0) "$shellListener ⚑" else if (state.shellScanned) "clear" else "?"

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("CORE", CoreVersion.homeSubtitle(), pillText = verdict, pillColor = vColor)
        Spacer(Modifier.height(10.dp))

        // (1) System verdict banner — the one-glance answer.
        VerdictBanner(verdict, banner, vColor)
        Spacer(Modifier.height(8.dp))

        // One-tap capture mode: arm → hold auto-repair + open PCAPdroid;
        // exit → restore the mesh. Resolves the one-VPN-slot conflict.
        if (state.captureMode || state.captureHoldsVpn()) {
            BigButton("■ Exit capture → restore mesh", { state.exitCaptureMode() },
                Modifier.fillMaxWidth(), color = Mx.Phosphor)
        } else {
            BigButton("◉ Capture mode (pauses mesh)", {
                state.enterCaptureMode()
                runCatching {
                    val i = ctx.packageManager.getLaunchIntentForPackage(
                        "com.emanuelef.remote_capture")
                    if (i != null) ctx.startActivity(i)
                    else com.example.secmon.core.Notify.toast(ctx,
                        "PCAPdroid not found — install it, then start capture")
                }
            }, Modifier.fillMaxWidth(), color = Mx.Cyan)
        }
        Spacer(Modifier.height(10.dp))

        // (2) Security — elevated to the top, shown once.
        SectionTitle("Security")
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StatusDot(secColor)
                Spacer(Modifier.width(8.dp))
                Text("MESH SECURITY", color = Mx.Text, fontSize = 14.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pill(secShort, secColor)
            }
            Spacer(Modifier.height(6.dp))
            Text(secLine, color = Mx.Dim, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            BigButton("Investigate", { state.runGuardScan(); go("scan") },
                Modifier.fillMaxWidth(), color = Mx.Cyan)
        }

        // (3) Devices — dot + one line + inline Repair.
        SectionTitle("Devices")
        Card(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { i, r ->
                DeviceRow(r, scanned) { state.runGuardContain(); go("scan:contain") }
                if (i < rows.size - 1) Spacer(Modifier.height(2.dp))
            }
            Text("ADB verde " + adbFlag(state.meshVerdeAdb) +
                " · TV " + adbFlag(state.meshTvAdb),
                color = Mx.Dim, fontSize = 11.sp,
                modifier = Modifier.padding(top = 8.dp))
            Text("Manual: rename TV→tv · key expiry · Tailscale always-on",
                color = Mx.Dim, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }

        // (4) Actions — clear hierarchy.
        Spacer(Modifier.height(12.dp))
        BigButton("Scan", {
            state.updateScanning(true); state.runGuardScan(); state.runLive(); go("scan")
        }, Modifier.fillMaxWidth(), filled = true)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Connect", { state.runConnect() }, Modifier.weight(1f))
            BigButton("Contain", { state.runGuardContain(); go("scan:contain") },
                Modifier.weight(1f), color = Mx.Amber)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Node " + when (state.meshNodeTunnel) {
                true -> "● LIVE"; false -> "○ fix"; null -> "18788"
            }, { state.runNode(); go("verde") }, Modifier.weight(1f), color = Mx.Phosphor)
            BigButton("Ops Center", {
                state.enqueueRemedy(
                    "command -v gui >/dev/null && (gui web 8790 >/dev/null 2>&1 & echo gui-web-starting) || echo 'PENDING core-gui not installed — unzip core-gui zip, run install, retry'",
                    "GUI ops center")
                android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed({ runCatching {
                        ctx.startActivity(android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("http://127.0.0.1:8790/"))) } }, 2500)
            }, Modifier.weight(1f), color = Mx.Cyan)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("NFC Debug", { go("nfc") }, Modifier.weight(1f), color = Mx.Cyan)
            BigButton("Status Float", {
                com.example.secmon.core.Notify.toast(ctx,
                    com.example.secmon.core.StatusFloat.start(ctx))
            }, Modifier.weight(1f), color = Mx.Phosphor)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Push", { state.runPush() }, Modifier.weight(1f))
            BigButton("Issues", { state.copyLastIssues() }, Modifier.weight(1f), color = Mx.Cyan)
        }
    }
}

/** Big coloured status strip under the header: dot + verdict word +
 *  one-line plain-language summary. Answers "am I OK?" in a glance. */
@Composable
private fun VerdictBanner(verdict: String, detail: String, color: Color) {
    val shape = RoundedCornerShape(CoreStyle.MetricRadius)
    Column(Modifier.fillMaxWidth().clip(shape).background(Mx.Matte)
        .border(1.dp, color.copy(alpha = 0.85f), shape).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color)
            Spacer(Modifier.width(10.dp))
            Text(verdict, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        Text(detail, color = Mx.Dim, fontSize = 12.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
    }
}

/** One device: health dot + name + worst-finding line + inline Repair. */
@Composable
private fun DeviceRow(row: GuardRow, scanned: Boolean, onRepair: () -> Unit) {
    val color = if (!scanned) Mx.Dim else when (row.verdict) {
        "EXPOSED" -> Mx.Bad; "WARN" -> Mx.Amber; "OK" -> Mx.Phosphor; else -> Mx.Dim
    }
    val line = if (!scanned) "not scanned — tap Scan · ${row.lan}"
        else row.findings.firstOrNull()?.text ?: "no findings · ${row.lan}"
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        StatusDot(color)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(row.name, color = Mx.Text, fontSize = 14.sp,
                fontWeight = FontWeight.Bold, maxLines = 1)
            Text(line, color = Mx.Dim, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        if (scanned && row.verdict != "OK") {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Mx.Surface2)
                .border(1.dp, Mx.Line, RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) { onRepair() }
                .padding(horizontal = 14.dp, vertical = 9.dp)) {
                Text("Repair", color = Mx.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Flag only: open ADB is reported, never turned off by CORE. */
private fun adbFlag(open: Boolean?): String = when (open) {
    true -> "OPEN ⚑"
    false -> "closed ✓"
    null -> "?"
}
