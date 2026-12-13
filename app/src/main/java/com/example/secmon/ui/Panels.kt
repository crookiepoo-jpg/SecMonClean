package com.example.secmon.ui

import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.Apk
import com.example.secmon.core.Geo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bottom-sheet style panels: Vault, Network Core, APK Analyzer, Safe Mode. One file, four small composables. */
@Composable
fun PanelHost(state: AppState) {
    val panel = state.panel ?: return
    if (panel == "pentest") { PentestScreen(state); return }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(panel.replaceFirstChar { it.uppercase() }, color = Mx.Phosphor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Chip("Close", false) { state.panel = null }
        }
        Spacer(Modifier.height(10.dp))
        when (panel) {
            "vault" -> VaultPanel(state)
            "netcore" -> NetCorePanel(state)
            "apk" -> ApkPanel(state)
            "safe" -> SafePanel(state)
        }
    }
}

@Composable
private fun VaultPanel(state: AppState) {
    var name by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    Text("AES-256-GCM, Keystore-bound. New format vs old SecMon — export old Vault before installing over it. " +
        "Key does not survive factory reset or phone transfer; export is the backup.",
        color = Mx.Amber, fontSize = 12.sp)
    Spacer(Modifier.height(10.dp))
    Field("Entry name", name, { name = it })
    Spacer(Modifier.height(8.dp))
    Field("Content", body, { body = it }, singleLine = false)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("Store", {
            if (name.isNotBlank()) { state.vault.put(name.trim(), body); msg = "stored $name"; tick++ }
        }, Modifier.weight(1f))
        BigButton("Export all", { body = state.vault.exportAll(); msg = "export in Content field — copy it somewhere safe" }, Modifier.weight(1f))
    }
    Spacer(Modifier.height(8.dp))
    BigButton("Import from Content field", { msg = "imported ${state.vault.importAll(body)} entries"; tick++ }, Modifier.fillMaxWidth())
    if (msg.isNotBlank()) Text(msg, color = Mx.Phosphor, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    SectionTitle("Entries")
    val entries = remember(tick) { state.vault.list() }
    if (entries.isEmpty()) Text("Vault empty.", color = Mx.Dim, fontSize = 13.sp)
    entries.forEach { e ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(e, color = Mx.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Chip("Open", false) { name = e; body = state.vault.get(e) ?: "(decrypt failed)" }
            Spacer(Modifier.width(6.dp))
            Chip("Delete", false) { state.vault.delete(e); tick++ }
        }
    }
}

@Composable
private fun NetCorePanel(state: AppState) {
    val ctx = LocalContext.current
    var imei by remember { mutableStateOf("") }
    val tm = remember { ctx.getSystemService(TelephonyManager::class.java) }
    val sm = remember { ctx.getSystemService(SubscriptionManager::class.java) }
    Text("Everything this phone legitimately knows about its own cellular attachment. " +
        "Carrier-core access (SS7/HLR location, IMEI push) is carrier/law-enforcement only and is not in SecMon.",
        color = Mx.Dim, fontSize = 12.sp)
    Spacer(Modifier.height(10.dp))
    Card(Modifier.fillMaxWidth()) {
        KV("Carrier", tm?.networkOperatorName ?: "?")
        KV("PLMN", tm?.networkOperator ?: "?")
        KV("Carrier decode", Geo.carrierOf(tm?.networkOperator ?: ""))
        KV("SIM state", "${tm?.simState}")
        KV("Roaming", "${tm?.isNetworkRoaming}")
        KV("Data state", "${tm?.dataState}")
        val subs = runCatching { sm?.activeSubscriptionInfoList }.getOrNull().orEmpty()
        KV("Subscriptions", "${subs.size}")
        subs.forEach { s -> KV("SIM ${s.simSlotIndex}", "${s.carrierName} · ${s.mccString}${s.mncString} · ${s.countryIso}") }
    }
    SectionTitle("Serving / neighbour cells")
    Card(Modifier.fillMaxWidth()) {
        val cells = state.signals.filter { it.source.name == "CELL" }
        if (cells.isEmpty()) Text("No cell data yet — refresh scan.", color = Mx.Dim, fontSize = 13.sp)
        cells.forEach { KV(it.label, "${it.rssi} dBm · ${it.detail.take(80)}") }
    }
    SectionTitle("Own IMEI decode (manual entry, *#06#)")
    Field("IMEI (15 digits)", imei, { imei = it.filter { c -> c.isDigit() }.take(15) })
    Spacer(Modifier.height(8.dp))
    Card(Modifier.fillMaxWidth()) {
        KV("Luhn valid", "${Geo.imeiLuhnValid(imei)}")
        KV("TAC", Geo.tacOf(imei).ifBlank { "—" })
        KV("Serial part", imei.drop(8).take(6).ifBlank { "—" })
        Text("Android restricts apps reading IMEI directly; manual entry stays on-phone.",
            color = Mx.Dim, fontSize = 11.sp)
    }
}

@Composable
private fun ApkPanel(state: AppState) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<com.example.secmon.core.ApkInfo>>(emptyList()) }
    var msg by remember { mutableStateOf("loading…") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { Apk.installed(ctx) }
        msg = "${apps.size} user apps"
    }
    Text("Quick-look on device; real jadx decompilation runs in Termux through the Bridge.", color = Mx.Dim, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    Field("Search apps", query, { query = it })
    Text(msg, color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(vertical = 6.dp))
    val shown = apps.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
    LazyColumn(Modifier.height(520.dp)) {
        items(shown, key = { it.pkg }) { app ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(app.label, color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(app.pkg, color = Mx.Dim, fontSize = 11.sp)
                Text(app.detail, color = Mx.Dim, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                Chip("Run jadx via Bridge", false) {
                    val job = state.bridge.enqueue(
                        "mkdir -p ~/jadx-out && jadx -d ~/jadx-out/${app.pkg} '${app.apkPath}' 2>&1 | tail -20")
                    msg = "jadx queued ${job.id} — helper must be polling; output in Console"
                    state.store.log("apk", "jadx ${app.pkg}")
                }
            }
        }
    }
}

@Composable
private fun SafePanel(state: AppState) {
    Text("Safe Mode: one visible button for entering a potentially threatening environment. " +
        "It flags the state in-app, logs it to Timeline, and is your cue to silence the phone. " +
        "It does not wipe data or contact anyone.", color = Mx.Text, fontSize = 14.sp)
    Spacer(Modifier.height(12.dp))
    BigButton(if (state.safeMode) "SAFE MODE ON — tap to exit" else "ENTER SAFE MODE",
        { state.updateSafeMode(!state.safeMode) }, Modifier.fillMaxWidth(),
        color = if (state.safeMode) Mx.Amber else Mx.Bad)
    Spacer(Modifier.height(10.dp))
    Card(Modifier.fillMaxWidth()) {
        KV("State", if (state.safeMode) "ON" else "off")
        KV("Scanning", if (state.scanning) "on" else "off")
        Text("Recommended alongside: Do Not Disturb on, location sharing reviewed, Vault exported somewhere safe.",
            color = Mx.Dim, fontSize = 12.sp)
    }
}
