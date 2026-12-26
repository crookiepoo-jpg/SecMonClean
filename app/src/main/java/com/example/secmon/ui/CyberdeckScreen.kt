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
    var scope by remember { mutableStateOf("192.168.4.0/24") }
    var hash by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.importCaptureUri(uri)
    }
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

        SectionTitle("LAN capture — feeds Packet Lab")
        Card(Modifier.fillMaxWidth()) {
            Text(CyberdeckLogic.CAPTURE_GUIDE, color = Mx.Dim, fontSize = 11.sp)
            Text(CyberdeckLogic.summary(state.packetEvents),
                color = Mx.Cyan, fontSize = 12.sp)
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
            Text("Captures feed the shared timeline — open the Packet Lab tab " +
                "for the full view: per-packet decode, host identity (who/what/" +
                "why), payload hex/ASCII, and Copy-for-AI. Capture 30s needs root " +
                "for raw LAN; unrooted returns the workaround verdict, never fake " +
                "packets.", color = Mx.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Export JSON/CSV", { state.packetExport() },
                    Modifier.weight(1f))
                BigButton("Clear", { state.packetClear() },
                    Modifier.weight(1f))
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
