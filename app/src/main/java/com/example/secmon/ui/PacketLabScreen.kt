package com.example.secmon.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.PacketLabLogic
import com.example.secmon.core.ShellWatchLogic

/** v2.10 Packet Lab: Wireshark-equivalent loop, snoop-first.
 *  Import btsnoop_hci.log (file picker or share to CORE), filter chips
 *  mirror Wireshark (btsmp/bthci_cmd/bthci_evt/btatt), tap row = detail
 *  hex+decode. Live loop folds existing BLE/classic scan events in —
 *  extends advert debugger, no second scanner. Read-only analysis. */
@Composable
fun PacketLabView(state: AppState) {
    var chip by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Int?>(null) }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.importPacketLabUri(uri)
    }
    LaunchedEffect(state.packetPaused) {
        while (!state.packetPaused) {
            state.packetLoopTick()
            kotlinx.coroutines.delay(2000)
        }
    }
    val rows = PacketLabLogic.filter(state.packetEvents, chip, query)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("PACKET LAB",
            pillText = if (state.packetPaused) "PAUSED" else "LOOP ON",
            pillColor = if (state.packetPaused) Mx.Amber else Mx.Phosphor)
        Text(PacketLabLogic.summary(state.packetEvents), color = Mx.Cyan, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Card(Modifier.fillMaxWidth()) {
            Text("SNOOP FIRST — btsnoop_hci.log", color = Mx.Text,
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(PacketLabLogic.SNOOP_GUIDE, color = Mx.Dim, fontSize = 12.sp)
            if (state.packetFeedback.isNotBlank())
                Text(state.packetFeedback, color = Mx.Cyan, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Import snoop log", {
                    picker.launch(arrayOf("*/*")) }, Modifier.weight(1f))
                BigButton(if (state.packetPaused) "Resume loop" else "Pause loop",
                    { state.packetPaused = !state.packetPaused }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Export JSON/CSV", { state.packetExport() },
                    Modifier.weight(1f))
                BigButton("Clear", { state.packetClear(); selected = null },
                    Modifier.weight(1f))
            }
        }
        SectionTitle("LIVE WIRE CAPTURE — PCAPdroid → UDP")
        Card(Modifier.fillMaxWidth()) {
            Text(if (state.packetUdpRunning) "● LISTENING :${state.PACKET_UDP_PORT}"
                 else "○ UDP collector idle", color =
                if (state.packetUdpRunning) Mx.Phosphor else Mx.Dim,
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("1) PCAPdroid ▸ Settings ▸ Dump mode = UDP Exporter · " +
                "collector 127.0.0.1 : ${state.PACKET_UDP_PORT}  2) Start the " +
                "collector here  3) Start capture in PCAPdroid. Packets decode " +
                "live below — tap any row for meaning + what to do. Read-only.",
                color = Mx.Dim, fontSize = 11.sp)
            if (state.packetUdpFeedback.isNotBlank())
                Text(state.packetUdpFeedback, color = Mx.Cyan, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (state.packetUdpRunning) "Listening…" else "▶ START UDP",
                    { state.startPacketUdp() }, Modifier.weight(1f),
                    filled = !state.packetUdpRunning)
                BigButton("■ STOP", { state.stopPacketUdp() },
                    Modifier.weight(1f), color = Mx.Amber)
            }
        }
        SectionTitle("CVE-2018-5383 pairing research")
        Card(Modifier.fillMaxWidth()) {
            Text(PacketLabLogic.cveVerdict(state.packetEvents),
                color = Mx.Amber, fontSize = 12.sp)
            Text("Timeline highlight: Pairing Request/Response → Public Key → " +
                "Confirm/Random → DHKey Check → Encryption Change. " +
                "Own captures only, read-only.", color = Mx.Dim, fontSize = 11.sp)
        }
        // v2.15 shell-listener flag in the sniffer (all web/apps).
        SectionTitle("Shell-listener flag — web/apps")
        Card(Modifier.fillMaxWidth()) {
            Text(ShellWatchLogic.summary(state.shellFlags, state.shellScanned),
                color = if (ShellWatchLogic.needsContain(state.shellFlags))
                    Mx.Bad else Mx.Cyan,
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("Web server/app spawns shell or listener = flag. " +
                "Evidence: shell ports + Termux shellwatch.json " +
                "(ss/proc/log/authorized_keys). UNKNOWN = blocked, not clean.",
                color = Mx.Dim, fontSize = 11.sp)
            if (state.shellFeedback.isNotBlank())
                Text(state.shellFeedback, color = Mx.Cyan, fontSize = 12.sp)
            state.shellFlags.take(12).forEach { f ->
                Column(Modifier.fillMaxWidth().clickable {
                        val key = f.device + f.text
                        state.shellDetail =
                            if (state.shellDetail == key) null else key }
                    .padding(vertical = 4.dp)) {
                    Text(f.digest(),
                        color = if (f.sev == "SHELL-LISTENER") Mx.Bad
                            else Mx.Amber,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (state.shellDetail == f.device + f.text) {
                        Text(f.detail(), color = Mx.Dim, fontSize = 11.sp)
                        BigButton("Contain shell-listener",
                            { state.runShellContain() },
                            Modifier.fillMaxWidth(), color = Mx.Amber)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (state.shellRunning) "Scanning…" else "▶ SHELL SCAN",
                    { state.runShellScan() }, Modifier.weight(1f), filled = true)
                BigButton("Contain", { state.runShellContain() },
                    Modifier.weight(1f), color = Mx.Amber)
            }
        }
        SectionTitle("Filters — Wireshark chips")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()) {
            PacketLabLogic.FILTERS.forEach { f ->
                Chip(f, chip == f) { chip = f }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(query, { query = it },
            label = { Text("filter protocol / type / address / text") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        SectionTitle("Packets (${rows.size}) — tap for detail")
        Card(Modifier.fillMaxWidth()) {
            if (rows.isEmpty())
                Text("No packets yet. Import btsnoop_hci.log, or Start scan " +
                    "for live loop events.", color = Mx.Amber, fontSize = 12.sp)
            rows.takeLast(120).reversed().forEach { e ->
                val color = when (e.proto) {
                    "btsmp" -> Mx.Bad; "bthci_cmd" -> Mx.Blue
                    "bthci_evt" -> Mx.Cyan; "btatt" -> Mx.Phosphor
                    "live" -> Mx.Magenta; else -> Mx.Text
                }
                Column(Modifier.fillMaxWidth().clickable {
                    selected = if (selected == e.seq) null else e.seq
                }.padding(vertical = 5.dp)) {
                    Text("#${e.seq} ${e.dir} ${e.proto} ${e.type}",
                        color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(e.summary, color = Mx.Dim, fontSize = 11.sp)
                    if (selected == e.seq) {
                        if (e.detail.isNotBlank())
                            Text(e.detail, color = Mx.Cyan, fontSize = 11.sp)
                        Spacer(Modifier.height(3.dp))
                        Text("What it means / what to do", color = Mx.Text,
                            fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(com.example.secmon.core.CyberdeckLogic.interpret(e),
                            color = Mx.Phosphor, fontSize = 11.sp)
                        if (e.hex.isNotBlank())
                            Text("hex ${e.hex}", color = Mx.Amber, fontSize = 10.sp)
                        if (e.address.isNotBlank())
                            Text("address ${e.address}", color = Mx.Dim, fontSize = 11.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
