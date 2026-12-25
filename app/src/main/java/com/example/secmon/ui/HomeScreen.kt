package com.example.secmon.ui

import androidx.compose.foundation.background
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
import com.example.secmon.core.Source

/** Overview: one status answer, four recap cards, your devices, then a
 *  grid with every tool. Tap a card to drill in. ADB is flagged only,
 *  never turned off by CORE. */
@Composable
fun HomeScreen(state: AppState, go: (String) -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        state.meshCheck(); state.runLive()
        // Bridge-helper self-heals on open unless packet capture owns the VPN
        // slot or capture mode is armed (repair can't win the slot then).
        if (!state.captureMode && !state.captureHoldsVpn() && !state.bridge.isHelperAlive())
            state.autoConnectBridge()
    }

    val capture = state.captureHoldsVpn() || state.captureMode
    val checked = state.deviceRows()
    val scanned = checked.isNotEmpty()
    val rows = if (scanned) checked else MeshGuardLogic.DEVICES
    val live = state.liveOpen

    // --- security signals ---
    val genuineExposed = checked.sumOf { r ->
        r.findings.count { it.sev == "EXPOSED" && "ADB" !in it.text } }
    val adbExposed = checked.sumOf { r ->
        r.findings.count { it.sev == "EXPOSED" && "ADB" in it.text } }
    val warnCount = checked.count { it.verdict == "WARN" }
    val shellListener = state.shellFlags.count { it.sev == "SHELL-LISTENER" }
    val shellOther = state.shellFlags.size - shellListener

    // --- mesh signals ---
    val meshUp = com.example.secmon.core.VerdeLiveLogic.okCount(live)
    val nodeDown = live.isNotEmpty() && !com.example.secmon.core.StatusLogic.nodeUp(live)
    val bridgeDown = live.isNotEmpty() && !com.example.secmon.core.StatusLogic.bridgeUp(live)
    val nodeTxt = if (live.isEmpty()) "?" else if (nodeDown) "down" else "up"

    // --- overall verdict (security + mesh + threat + capture) ---
    val (verdict, vColor) = when {
        capture -> "Capture mode" to Mx.Cyan
        !scanned -> "Not checked yet" to Mx.Dim
        genuineExposed > 0 || shellListener > 0 -> "Needs attention" to Mx.Bad
        warnCount > 0 || adbExposed > 0 || shellOther > 0 || nodeDown || bridgeDown ->
            "Partly working" to Mx.Amber
        else -> "All good" to Mx.Phosphor
    }
    val banner = when {
        state.captureHoldsVpn() ->
            "PCAP holds the VPN slot — Tailscale + mesh paused · tap Exit capture to restore"
        state.captureMode ->
            "Capture mode armed — auto-repair held · start PCAPdroid, then Exit to restore mesh"
        !scanned -> "Run a scan to check your devices and network."
        genuineExposed > 0 -> "$genuineExposed exposed service" +
            (if (genuineExposed == 1) "" else "s") + " found. Open Security to see which."
        shellListener > 0 -> "$shellListener app or server opened a shell listener."
        bridgeDown -> "The Termux helper isn't connected, so repairs can't run. Tap Connect."
        nodeDown -> "The verde node is down. Contain checks it and repairs it."
        adbExposed > 0 -> "ADB is open on $adbExposed device" +
            (if (adbExposed == 1) "" else "s") + ". Flagged only, left running."
        warnCount > 0 || shellOther > 0 -> "Some checks gave a warning."
        else -> "Your devices, node and bridge all answered."
    }

    val ble = state.signals.count { it.source == Source.BLE }
    val wifi = state.signals.count { it.source == Source.WIFI }
    val lan = state.signals.count { it.source == Source.LAN }
    val findings = genuineExposed + adbExposed + shellListener
    val (secVal, secColor) = when {
        !scanned -> "–" to Mx.Dim
        genuineExposed > 0 || shellListener > 0 -> "$findings" to Mx.Bad
        findings > 0 || warnCount > 0 -> "${maxOf(findings, warnCount)}" to Mx.Amber
        else -> "0" to Mx.Phosphor
    }
    val meshColor = if (meshUp >= 3) Mx.Phosphor else if (meshUp == 0) Mx.Bad else Mx.Amber
    val scan = { state.updateScanning(true); state.runGuardScan(); state.runLive(); Unit }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 14.dp)) {
        ScreenHeader("Overview", CoreVersion.homeSubtitle())
        Spacer(Modifier.height(14.dp))

        // Status: the one-glance answer plus the one thing to do next.
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(50))
                    .background(vColor.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    CoreIcon(if (capture) "capture" else "shield", vColor, 28.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(verdict, color = Mx.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(banner, color = Mx.Dim, fontSize = 14.sp, lineHeight = 19.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            if (capture) BigButton("Exit capture and restore mesh",
                { state.exitCaptureMode() }, Modifier.fillMaxWidth(), filled = true)
            else if (bridgeDown) BigButton("Connect",
                { state.runConnect() }, Modifier.fillMaxWidth(), filled = true)
            else BigButton(if (state.guardRunning) "Scanning…" else "Scan now",
                scan, Modifier.fillMaxWidth(), filled = true)
        }
        Spacer(Modifier.height(10.dp))

        // Recap cards.
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Recap("On your LAN", "$lan", if (lan == 1) "device" else "devices", Mx.Text,
                Modifier.weight(1f)) { go("scan:network") }
            Recap("Security", secVal, if (scanned) "to review" else "scan first", secColor,
                Modifier.weight(1f)) { state.runGuardScan(); go("scan:contain") }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Recap("Connections", "$meshUp/3", "node $nodeTxt · helper " +
                (if (live.isEmpty()) "?" else if (bridgeDown) "off" else "on"), meshColor,
                Modifier.weight(1f)) { go("devices") }
            Recap("Nearby", "${ble + wifi}", "$ble Bluetooth · $wifi Wi-Fi", Mx.Text,
                Modifier.weight(1f)) { go("scan") }
        }

        SectionTitle("Your devices")
        Card(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { i, r ->
                DeviceRow(r, scanned) {
                    if (bridgeDown) state.runConnect()
                    else { state.runGuardContain(); go("scan:contain") } }
                if (i < rows.size - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(Mx.Surface2))
            }
            Text("ADB verde " + adbFlag(state.meshVerdeAdb) + " · TV " + adbFlag(state.meshTvAdb) +
                (if (state.wanIp.isNotBlank()) " · WAN ${state.wanIp}" else ""),
                color = Mx.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
        }

        SectionTitle("Tools")
        ToolGrid(listOf(
            Tool("link", "Connect") { state.runConnect() },
            Tool("shield", "Contain") { state.runGuardContain(); go("scan:contain") },
            Tool("wrench", "Repair") { state.runRepair(); go("scan:contain") },
            Tool("exec", "Shell scan") { state.runShellScan() },
            Tool("target", "Pentest") { state.panel = "pentest" },
            Tool("capture", "Capture") {
                state.enterCaptureMode()
                runCatching {
                    val i = ctx.packageManager.getLaunchIntentForPackage(
                        "com.emanuelef.remote_capture")
                    if (i != null) ctx.startActivity(i)
                    else com.example.secmon.core.Notify.toast(ctx,
                        "PCAPdroid not found — install it, then start capture")
                }
            },
            Tool("grid", "Ops Center") {
                state.enqueueRemedy(
                    "command -v gui >/dev/null && (gui web 8790 >/dev/null 2>&1 & echo gui-web-starting) || echo 'PENDING core-gui not installed — unzip core-gui zip, run install, retry'",
                    "GUI ops center")
                android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed({ runCatching {
                        ctx.startActivity(android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("http://127.0.0.1:8790/"))) } }, 2500)
            },
            Tool("radio", "Fix BLE") { state.fixBle() },
            Tool("bolt", "Boost BLE") { state.boostBle() },
            Tool("nfc", "NFC") { go("nfc") },
            Tool("float", "Float") { com.example.secmon.core.Notify.toast(ctx,
                com.example.secmon.core.StatusFloat.start(ctx)) },
            Tool("push", "Push node") { state.runPush() },
            Tool("copy", "Copy issues") { state.copyLastIssues() },
        ))
        Spacer(Modifier.height(12.dp))
    }
}

/** Recap card: label, big number, plain detail. */
@Composable
private fun Recap(label: String, value: String, detail: String, color: Color,
                  modifier: Modifier, onClick: () -> Unit) =
    MetricBox(label, value, detail, color, modifier.heightIn(min = 112.dp)
        .clip(RoundedCornerShape(CoreStyle.MetricRadius))
        .clickable(role = Role.Button) { onClick() })

private class Tool(val icon: String, val label: String, val run: () -> Unit)

@Composable
private fun ToolGrid(tools: List<Tool>) {
    val shape = RoundedCornerShape(CoreStyle.CardRadius)
    tools.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { t ->
                Column(Modifier.weight(1f).heightIn(min = 92.dp).clip(shape)
                    .background(Mx.Matte).clickable(role = Role.Button) { t.run() }
                    .padding(horizontal = 6.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    CoreIcon(t.icon, Mx.Text, 26.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(t.label, color = Mx.Text, fontSize = 13.sp,
                        fontWeight = FontWeight.Medium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** One device: icon + name + worst finding + status word or Repair. */
@Composable
private fun DeviceRow(row: GuardRow, scanned: Boolean, onRepair: () -> Unit) {
    val color = if (!scanned) Mx.Dim else when (row.verdict) {
        "EXPOSED" -> Mx.Bad; "WARN" -> Mx.Amber; "OK" -> Mx.Phosphor; else -> Mx.Dim
    }
    val line = if (!scanned) "Not checked · ${row.lan}"
        else row.findings.firstOrNull()?.text ?: "No findings · ${row.lan}"
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(50)).background(Mx.Surface2),
            contentAlignment = Alignment.Center) {
            CoreIcon(when (row.id) { "samsung" -> "phone"; "tv" -> "tv"; else -> "verde" }, Mx.Text, 22.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.name, color = Mx.Text, fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(line, color = if (scanned && row.verdict != "OK") color else Mx.Dim, fontSize = 13.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
        }
        // Offer Repair only for what Repair can fix; open ADB is flagged only.
        val fixable = row.findings.any { "unreachable" in it.text ||
            it.text == com.example.secmon.core.VerdeLiveLogic.HELPER_DOWN }
        if (scanned && fixable) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(Mx.Surface2)
                .clickable(role = Role.Button) { onRepair() }
                .padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text("Repair", color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        } else if (scanned) Pill(when (row.verdict) {
            "OK" -> "OK"; "WARN" -> "Check"; else -> "Exposed" }, color)
    }
}

/** Flag only: open ADB is reported, never turned off by CORE. */
private fun adbFlag(open: Boolean?): String = when (open) {
    true -> "OPEN ⚑"
    false -> "closed ✓"
    null -> "?"
}
