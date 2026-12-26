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

/** v4.1.29 Packet Lab: all capture sources grouped — live wire (PCAPdroid
 *  UDP Exporter -> CORE :5123) + Bluetooth HCI snoop — then one timeline with
 *  Wireshark filters. Tap any packet for decode + what-it-means/what-to-do.
 *  Read-only analysis of own captures: no injection, no deauth, no clone. */
@Composable
fun PacketLabView(state: AppState) {
    var chip by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Int?>(null) }
    val ptrCache = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(selected) {
        val e = state.packetEvents.firstOrNull { it.seq == selected } ?: return@LaunchedEffect
        val dst = e.summary.substringAfter("-> ", "").substringBefore(" ").substringBefore(":").trim()
        listOf(e.address, dst).forEach { ip ->
            if (ip.count { it == '.' } >= 3 && ip !in ptrCache &&
                com.example.secmon.core.HostId.cat(ip) == "EXTERNAL") {
                val name = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { java.net.InetAddress.getByName(ip).canonicalHostName }.getOrNull()
                }
                if (!name.isNullOrBlank() && name != ip) ptrCache[ip] = name
            }
        }
    }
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
        Spacer(Modifier.height(4.dp))
        SourceLegend(Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))

        // ============ CAPTURE SOURCES — all packet intake together ============
        SectionTitle("CAPTURE ① — Live wire (PCAPdroid → UDP)")
        Card(Modifier.fillMaxWidth()) {
            Text(if (state.packetUdpRunning) "● LISTENING :${state.PACKET_UDP_PORT}"
                 else "○ UDP collector idle", color =
                if (state.packetUdpRunning) Mx.Phosphor else Mx.Dim,
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("1) PCAPdroid ▸ Settings ▸ Dump mode = UDP Exporter · " +
                "collector 127.0.0.1 : ${state.PACKET_UDP_PORT}  2) START here  " +
                "3) Start capture in PCAPdroid. Packets decode live in the " +
                "timeline below — tap any row for meaning + what to do. Read-only.",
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
        SectionTitle("CAPTURE ② — Bluetooth snoop (btsnoop_hci.log)")
        Card(Modifier.fillMaxWidth()) {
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
        }
        SectionTitle("Timeline — export / clear")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()) {
            BigButton("Export JSON/CSV", { state.packetExport() }, Modifier.weight(1f))
            BigButton("Clear", { state.packetClear(); selected = null }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        CopyChip("🧠 Copy capture for AI",
            com.example.secmon.core.CyberdeckLogic.aiExport(state.packetEvents))

        // ============ TIMELINE ============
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
        val talkers = state.packetEvents
            .filter { it.address.count { c -> c == '.' } >= 3 }
            .groupingBy { it.address }.eachCount().entries
            .sortedByDescending { it.value }.take(12)
        if (talkers.isNotEmpty()) {
            SectionTitle("Who's on the wire (${talkers.size})")
            Card(Modifier.fillMaxWidth()) {
                talkers.forEach { (ip, n) ->
                    val l = com.example.secmon.core.HostId.label(ip)
                    val c = SrcPalette.color(l.cat)
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("● ${l.name} · ${l.kind} — $n pkts", color = c,
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("$ip · ${l.why}", color = Mx.Dim, fontSize = 10.sp)
                    }
                }
            }
        }
        SectionTitle("Packets (${rows.size}) — tap for detail")
        Card(Modifier.fillMaxWidth()) {
            if (rows.isEmpty())
                Text("No packets yet. START the UDP collector + Start capture in " +
                    "PCAPdroid, or import btsnoop_hci.log.", color = Mx.Amber,
                    fontSize = 12.sp)
            rows.takeLast(120).reversed().forEach { e ->
                val color = when (e.proto) {
                    "btsmp" -> Mx.Bad; "bthci_cmd" -> Mx.Blue
                    "bthci_evt" -> Mx.Cyan; "btatt" -> Mx.Phosphor
                    "live" -> Mx.Magenta; else -> Mx.Text
                }
                val isIp = e.address.count { it == '.' } >= 3
                Column(Modifier.fillMaxWidth().clickable {
                    selected = if (selected == e.seq) null else e.seq
                }.padding(vertical = 5.dp)) {
                    Text("#${e.seq} ${e.dir} ${e.proto} ${e.type}",
                        color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(e.summary, color = Mx.Dim, fontSize = 11.sp)
                    if (isIp)
                        Text("● src: ${com.example.secmon.core.HostId.tag(e.address)}",
                            color = SrcPalette.colorForIp(e.address), fontSize = 10.sp)
                    if (selected == e.seq) {
                        if (e.detail.isNotBlank())
                            Text(e.detail, color = Mx.Cyan, fontSize = 11.sp)
                        Spacer(Modifier.height(3.dp))
                        if (isIp) {
                            val sl = com.example.secmon.core.HostId.label(e.address)
                            Text("● SOURCE — ${sl.name} · ${sl.kind}",
                                color = SrcPalette.color(sl.cat),
                                fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(sl.why, color = Mx.Dim, fontSize = 11.sp)
                            ptrCache[e.address]?.let { ptr ->
                                Text("   ↳ DNS: $ptr ${matchNote(sl.name, ptr)}",
                                    color = Mx.Cyan, fontSize = 10.sp) }
                            val dstIp = e.summary.substringAfter("-> ", "")
                                .substringBefore(" ").substringBefore(":").trim()
                            if (dstIp.count { it == '.' } >= 3) {
                                val dl = com.example.secmon.core.HostId.label(dstIp)
                                Text("● DEST — ${dl.name} · ${dl.kind}",
                                    color = SrcPalette.color(dl.cat),
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text(dl.why, color = Mx.Dim, fontSize = 11.sp)
                                ptrCache[dstIp]?.let { ptr ->
                                    Text("   ↳ DNS: $ptr ${matchNote(dl.name, ptr)}",
                                        color = Mx.Cyan, fontSize = 10.sp) }
                            }
                            Spacer(Modifier.height(3.dp))
                        }
                        Text("What it means / what to do", color = Mx.Text,
                            fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(com.example.secmon.core.CyberdeckLogic.interpret(e),
                            color = Mx.Phosphor, fontSize = 11.sp)
                        if (e.hex.isNotBlank()) {
                            Text("hex  ${e.hex}", color = Mx.Amber, fontSize = 10.sp)
                            Text("text ${asciiOf(e.hex)}", color = Mx.Cyan, fontSize = 10.sp)
                        }
                        if (e.address.isNotBlank())
                            Text("address ${e.address}", color = Mx.Dim, fontSize = 11.sp)
                    }
                }
            }
        }

        // ============ BLUETOOTH PAIRING ANALYSIS ============
        SectionTitle("CVE-2018-5383 pairing research")
        Card(Modifier.fillMaxWidth()) {
            Text(PacketLabLogic.cveVerdict(state.packetEvents),
                color = Mx.Amber, fontSize = 12.sp)
            Text("Timeline highlight: Pairing Request/Response → Public Key → " +
                "Confirm/Random → DHKey Check → Encryption Change. " +
                "Own captures only, read-only.", color = Mx.Dim, fontSize = 11.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Render captured payload hex as printable ASCII (. for non-printable), so
 *  plaintext (HTTP/DNS/etc.) is readable at a glance. */
private fun asciiOf(hex: String): String {
    val sb = StringBuilder(hex.length / 2)
    var i = 0
    while (i + 1 < hex.length) {
        val c = hex.substring(i, i + 2).toIntOrNull(16) ?: 0
        sb.append(if (c in 32..126) c.toChar() else '.')
        i += 2
    }
    return sb.toString()
}

/** Cross-check a reverse-DNS hostname against the IP-range-derived provider name:
 *  a mismatch can mean misattribution or spoofing. Empty for unknown externals. */
private fun matchNote(label: String, ptr: String): String {
    val l = label.lowercase(); val h = ptr.lowercase()
    val expect = when {
        l.contains("google") -> listOf("google", "1e100")
        l.contains("cloudflare") -> listOf("cloudflare")
        l.contains("apple") -> listOf("apple", "icloud", "aaplimg")
        l.contains("meta") || l.contains("facebook") -> listOf("facebook", "fbcdn", "instagram", "whatsapp", "fbinfra")
        l.contains("microsoft") || l.contains("azure") -> listOf("microsoft", "azure", "msft", "windows")
        l.contains("amazon") || l.contains("aws") || l.contains("cloudfront") -> listOf("amazonaws", "aws", "cloudfront", "amazon")
        l.contains("fastly") -> listOf("fastly")
        l.contains("akamai") -> listOf("akamai", "akadns", "akamaiedge")
        l.contains("github") -> listOf("github")
        l.contains("quad9") -> listOf("quad9")
        else -> emptyList()
    }
    if (expect.isEmpty()) return ""
    return if (expect.any { h.contains(it) }) "✓ matches known" else "⚠ doesn't match expected provider"
}
