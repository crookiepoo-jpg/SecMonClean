package com.example.secmon.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import com.example.secmon.core.CyberdeckLogic
import com.example.secmon.core.HashcatLogic
import com.example.secmon.core.PacketLabLogic
import com.example.secmon.core.ShellWatchLogic

/** v3.7.1 Virtual Cyberdeck: ONE section — Wireshark/Packet Lab +
 *  LAN capture analysis + Nmap + Hashcat. Own LAN/tailnet only,
 *  read-only, headers/metadata only, no credential intercept.
 *  Reuses Packet Lab events, Pentest nmap lane, Hashcat lab lane —
 *  consolidation, not duplicates. Scan-tab CoreStyle. */
@Composable
fun CyberdeckView(state: AppState) {
    var chip by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Int?>(null) }
    var scope by remember { mutableStateOf("192.168.4.0/24") }
    var hash by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.importCaptureUri(uri)
    }
    val rows = CyberdeckLogic.filter(state.packetEvents, chip, query)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(16.dp)) {
        ScreenHeader("CYBERDECK", "virtual deck · capture · nmap · hashcat · own LAN/tailnet only",
            pillText = "READ-ONLY", pillColor = Mx.Phosphor)
        Text(CyberdeckLogic.deckSummary(state.packetEvents.size,
            ShellWatchLogic.summary(state.shellFlags, state.shellScanned),
            HashcatLogic.summary()), color = Mx.Cyan, fontSize = 12.sp)
        Text(CyberdeckLogic.RULES, color = Mx.Amber, fontSize = 11.sp)
        if (state.deckFeedback.isNotBlank())
            Text(state.deckFeedback, color = Mx.Cyan, fontSize = 12.sp)

        SectionTitle("Deck status — Termux lane")
        Card(Modifier.fillMaxWidth()) {
            Text("tshark/tcpdump/nmap/hashcat truth from Termux `deck` " +
                "(core-tools v1.1.9+). Missing tool = honest PENDING.",
                color = Mx.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Deck status", { state.queueDeck("status") },
                    Modifier.weight(1f), filled = true)
                BigButton("Install tools", { state.queueDeck("install") },
                    Modifier.weight(1f))
            }
        }

        SectionTitle("LAN capture — Wireshark lane")
        Card(Modifier.fillMaxWidth()) {
            Text(CyberdeckLogic.CAPTURE_GUIDE, color = Mx.Dim, fontSize = 11.sp)
            Text(CyberdeckLogic.summary(state.packetEvents),
                color = Mx.Cyan, fontSize = 12.sp)
            Text(PacketLabLogic.summary(state.packetEvents) + " · " +
                PacketLabLogic.cveVerdict(state.packetEvents),
                color = Mx.Amber, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Metadata snapshot (no root)",
                    { state.deckMetadataSnapshot() }, Modifier.weight(1f),
                    filled = true)
                BigButton("Import pcap / snoop", {
                    picker.launch(arrayOf("*/*")) }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("VPN capture guide",
                    { state.deckFeedback =
                        CyberdeckLogic.VPN_GUIDE }, Modifier.weight(1f))
                BigButton("Capture 30s (Termux)",
                    { state.queueDeck("capture", "30") }, Modifier.weight(1f))
            }
            Text("Capture 30s needs root for raw LAN; unrooted it " +
                "returns the workaround verdict, never fake packets.",
                color = Mx.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Export JSON/CSV", { state.packetExport() },
                    Modifier.weight(1f))
                BigButton("Clear", { state.packetClear(); selected = null },
                    Modifier.weight(1f))
            }
            val talkers = CyberdeckLogic.talkers(state.packetEvents)
            if (talkers.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Top talkers (metadata only)", color = Mx.Text,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
                talkers.forEach {
                    Text(it, color = Mx.Dim, fontSize = 11.sp) }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (CyberdeckLogic.FILTERS + PacketLabLogic.FILTERS)
                .distinct().forEach { f ->
                    Chip(f, chip == f) { chip = f }
                }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(query, { query = it },
            label = { Text("filter protocol / host / port / text") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        SectionTitle("Packets (${rows.size}) — tap for detail")
        Card(Modifier.fillMaxWidth()) {
            if (rows.isEmpty()) EmptyText(
                "No capture yet. Metadata snapshot (no root), or import .pcap/btsnoop.")
            rows.takeLast(120).reversed().forEach { e ->
                val color = when (e.proto) {
                    "dns", "mdns" -> Mx.Cyan; "arp" -> Mx.Amber
                    "tls" -> Mx.Phosphor; "http-meta" -> Mx.Bad
                    "btsmp" -> Mx.Bad; "live" -> Mx.Magenta
                    "tcp" -> Mx.Blue; "udp" -> Mx.Violet
                    else -> Mx.Text
                }
                Column(Modifier.fillMaxWidth().clickable {
                    selected = if (selected == e.seq) null else e.seq
                }.padding(vertical = 5.dp)) {
                    Text("#${e.seq} ${e.dir} ${e.proto} ${e.type}",
                        color = color, fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(e.summary, color = Mx.Dim, fontSize = 11.sp,
                        maxLines = 2)
                    if (selected == e.seq) {
                        if (e.detail.isNotBlank())
                            Text(e.detail, color = Mx.Cyan, fontSize = 11.sp)
                        if (e.hex.isNotBlank())
                            Text("hex ${e.hex}", color = Mx.Amber,
                                fontSize = 10.sp)
                        if (e.address.isNotBlank())
                            Text("host ${e.address}", color = Mx.Dim,
                                fontSize = 11.sp)
                    }
                }
            }
        }

        SectionTitle("Nmap — own scope only")
        Card(Modifier.fillMaxWidth()) {
            OutlinedTextField(scope, { scope = it },
                label = { Text("scope (own LAN/tailnet CIDR)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CyberdeckLogic.NMAP_PROFILES.forEach { p ->
                    Chip(p, false) { state.queueDeckNmap(p, scope) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Import bridge nmap",
                    { state.deckFeedback = state.importBridgeNmap()
                        state.actionFeedback = state.deckFeedback },
                    Modifier.weight(1f))
                BigButton("Pentest detail",
                    { state.panel = "pentest" }, Modifier.weight(1f))
            }
            Text("Outside own LAN/tailnet = REFUSED, never probed. " +
                "Results merge into Pentest findings.",
                color = Mx.Dim, fontSize = 11.sp)
        }

        SectionTitle("Hashcat — own lab only")
        Card(Modifier.fillMaxWidth()) {
            Text(HashcatLogic.summary(), color = Mx.Dim, fontSize = 11.sp)
            if (state.hashcatFeedback.isNotBlank())
                Text(state.hashcatFeedback, color = Mx.Cyan, fontSize = 12.sp)
            OutlinedTextField(hash, { hash = it },
                label = { Text("own lab hash (identify)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (hash.isNotBlank())
                Text(HashcatLogic.describe(hash), color = Mx.Amber,
                    fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Safe test", { state.queueHashcat("test") },
                    Modifier.weight(1f), filled = true)
                BigButton("Status", { state.queueHashcat("status") },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Benchmark", { state.queueHashcat("benchmark") },
                    Modifier.weight(1f))
                BigButton("Verde check", { state.queueHashcat("verde") },
                    Modifier.weight(1f))
            }
            Text("Wordlist/mask runs: Pentest → HASHCAT (own-lab gate). " +
                "No capture/handshake modes, no other people's hashes.",
                color = Mx.Dim, fontSize = 11.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
}
