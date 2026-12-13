package com.example.secmon.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.Source

@Composable
fun HomeScreen(state: AppState, go: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("SECMON", color = Mx.Phosphor, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("clean 1.0 · situation", color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (state.scanning) "Scanning ON" else "Scanning OFF",
                    color = if (state.scanning) Mx.Phosphor else Mx.Amber, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Pill("${state.signals.size} signals", Mx.Phosphor)
            }
            Spacer(Modifier.height(6.dp))
            if (state.statuses.isEmpty()) Text("No scan yet — turn scanning on.", color = Mx.Dim, fontSize = 13.sp)
            state.statuses.forEach { s ->
                KV(s.name, "${s.state} — ${s.detail}")
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (state.scanning) "Stop scan" else "Start scan", { state.updateScanning(!state.scanning) }, Modifier.weight(1f))
                BigButton("Refresh", { state.refresh() }, Modifier.weight(1f))
            }
        }
        val attention = state.signals.filter { !it.approved && (it.rssi ?: -999) > -60 }
        SectionTitle("Attention")
        Card(Modifier.fillMaxWidth()) {
            if (attention.isEmpty()) Text("Nothing strong and unapproved nearby.", color = Mx.Dim, fontSize = 13.sp)
            attention.take(6).forEach { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(s.label, color = Mx.Text, fontSize = 14.sp)
                        Text("${s.source} · ${s.rssi ?: "?"} dBm · ~${s.estRangeM.toInt()} m", color = Mx.Dim, fontSize = 11.sp)
                    }
                    Chip("Approve", false) { state.approve(s.id) }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        BigButton(if (state.safeMode) "SAFE MODE ON — tap to exit" else "SAFE MODE",
            { state.updateSafeMode(!state.safeMode) }, Modifier.fillMaxWidth(),
            color = if (state.safeMode) Mx.Amber else Mx.Bad)
        SectionTitle("Go")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("OSINT Map", { go("map") }, Modifier.weight(1f))
            BigButton("Network", { go("network") }, Modifier.weight(1f))
        }
        SectionTitle("Scan & test")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Console", { go("console") }, Modifier.weight(1f))
            BigButton("Timeline", { go("timeline") }, Modifier.weight(1f))
        }
        SectionTitle("Evidence")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Vault", { state.panel = "vault" }, Modifier.weight(1f))
            BigButton("Safe Mode info", { state.panel = "safe" }, Modifier.weight(1f))
        }
        SectionTitle("Analyze")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Network Core", { state.panel = "netcore" }, Modifier.weight(1f))
            BigButton("APK Analyzer", { state.panel = "apk" }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        Text("Wi-Fi ${state.signals.count { it.source == Source.WIFI }} · BLE ${state.signals.count { it.source == Source.BLE }} · " +
            "Cell ${state.signals.count { it.source == Source.CELL }} · LAN ${state.signals.count { it.source == Source.LAN }}",
            color = Mx.Dim, fontSize = 12.sp)
    }
}
