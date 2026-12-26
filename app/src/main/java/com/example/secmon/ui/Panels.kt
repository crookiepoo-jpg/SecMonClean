package com.example.secmon.ui

import android.telephony.SubscriptionManager
import com.example.secmon.core.CheckStatus
import android.telephony.TelephonyManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bottom-sheet style panels: Vault, Network Core, APK Analyzer, Safe Mode. One file, four small composables. */
@Composable
fun PanelHost(state: AppState) {
    val panel = state.panel ?: return
    if (panel == "pentest") { PentestScreen(state); return }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ScreenHeader(panel) }
            Chip("Close", false) { state.panel = null }
        }
        Spacer(Modifier.height(10.dp))
        when (panel) {
            "vault" -> VaultPanel(state)
            "netcore" -> NetCorePanel(state)
            "apk" -> ApkPanel(state)
            "shell" -> ShellAnalyze(state)
            "dns" -> DnsAnalyze(state)
            "router" -> RouterAnalyze(state)
            "sshkeys" -> SshKeysPanel(state)
            "persist" -> PersistPanel(state)
            "device" -> DeviceIntegrity(state)
            "away" -> AwayPosture(state)
            "wan" -> WanPosture(state)
            "cell" -> CellScan(state)
            "tracker" -> TrackerWatchPanel(state)
            "verdelock" -> VerdeLockdown(state)
            "gateway" -> GatewayWatch(state)
            "tls" -> TlsCerts(state)
            "redirect" -> RedirectCheck(state)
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
    var revealed by remember { mutableStateOf(setOf<String>()) }
    val bundlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) state.importCredentialUri(uri) }
    val backupSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) state.writeBackupUri(uri) }
    SelectableText("Key & Credential Manager", Mx.Text, 16.sp)
    Text("One spot for every credential. At rest: AES-256-GCM, hardware StrongBox-bound. Recovery: a portable backup encrypted with your Recovery key, auto-synced to verde — so a lost or reset phone never locks you out. Save the Recovery key off-phone once.",
        color = Mx.Amber, fontSize = 11.sp)
    Spacer(Modifier.height(10.dp))
    BigButton("🔒 Auto-collect + sync + clean up",
        { msg = state.autoSyncCredentials(); tick++ }, Modifier.fillMaxWidth(), filled = true)
    Text("One tap, full cycle: gathers credentials of any type (live mesh tokens, key/token/.env/pem files, any verde bundle) into this vault, writes a recoverable encrypted backup for verde, then deletes the exposed plaintext staging copies so everything lives in ONE spot. Runs automatically on launch too. Copies only — never touches live keys.",
        color = Mx.Dim, fontSize = 11.sp)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton("Collect only", { msg = state.autoCollectCredentials(); state.toast(msg); tick++ },
            Modifier.weight(1f))
        BigButton("Clean up / consolidate", { msg = state.cleanupCredentials(); state.toast(msg); tick++ },
            Modifier.weight(1f), color = Mx.Amber)
    }
    Spacer(Modifier.height(8.dp))
    BigButton("📂 Import verde bundle (pick file)",
        { bundlePicker.launch(arrayOf("*/*")); tick++ }, Modifier.fillMaxWidth(), filled = true)
    Text("Use this for the verde bundle: Android blocks silent reads of files other apps wrote, so pick cred-bundle.verde.txt from Downloads/secmon-bridge. Imports straight into the vault (watch for the toast).",
        color = Mx.Dim, fontSize = 11.sp)
    if (msg.isNotBlank()) Text(msg, color = Mx.Phosphor, fontSize = 11.sp,
        modifier = Modifier.padding(top = 8.dp))

    SectionTitle("Recovery key — SAVE THIS")
    val rkey = remember(tick) { state.recoveryKey() }
    var rkeyShown by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Text("This single key restores your whole vault on a new/reset phone (with the verde backup). Save it off-phone ONCE — without it a reset locks you out.",
            color = Mx.Amber, fontSize = 11.sp)
        SelectableText(if (rkeyShown) rkey else "•••••••• hidden", Mx.Text, 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(if (rkeyShown) "Hide" else "Reveal", false) { rkeyShown = !rkeyShown }
            Chip("Copy", false) { msg = state.secureCopy("recovery-key", rkey) }
        }
    }
    Spacer(Modifier.height(8.dp))
    SectionTitle("Portable backup / restore (recoverable anywhere)")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BigButton("Export portable", {
            body = state.vault.exportPortable(state.recoveryKey()); name = ""
            msg = "Portable backup is in the Secret field — encrypted with your Recovery key. Restores on ANY device." },
            Modifier.weight(1f), color = Mx.Amber)
        BigButton("Restore portable", {
            msg = runCatching { "Restored ${state.vault.importPortable(body, state.recoveryKey())} entries"; }
                .getOrDefault("Restore failed — wrong recovery key or not a portable backup"); tick++ },
            Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
    BigButton("💾 Save backup to file (for verde push)",
        { backupSaver.launch("vault-backup.enc") }, Modifier.fillMaxWidth(), color = Mx.Amber)
    Text("Saves the encrypted backup where you choose (e.g. Downloads/secmon-bridge) so push-backup-to-verde.sh can send it. Paste a backup into Secret then Restore portable to recover (uses your Recovery key).",
        color = Mx.Dim, fontSize = 10.sp)
    SectionTitle("Add / generate")
    ActionField("Entry name", name, { name = it }, "Store", {
        if (name.isNotBlank()) { state.vault.put(name.trim(), body); msg = "stored ${name.trim()}"; body = ""; tick++ } })
    Spacer(Modifier.height(6.dp))
    Field("Secret / content", body, { body = it }, singleLine = false)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Generate strong", false) { body = com.example.secmon.core.Vault.generateSecret(32, "strong") }
        Chip("Generate hex key", false) { body = com.example.secmon.core.Vault.generateSecret(64, "hex") }
        Chip("Clear", false) { body = "" }
    }
    Spacer(Modifier.height(6.dp))
    BigButton("Store entry", {
        if (name.isNotBlank()) { state.vault.put(name.trim(), body); msg = "stored ${name.trim()}"; body = ""; tick++ } },
        Modifier.fillMaxWidth(), filled = true)
    SectionTitle("Entries (${state.vault.count().also { state.vaultRev }})")
    val entries = remember(tick, state.vaultRev) { state.vault.list() }
    if (entries.isEmpty()) Text("Vault empty — tap 'Auto-collect all credentials' to pull in your tokens, keys and any verde bundle.",
        color = Mx.Dim, fontSize = 13.sp)
    entries.forEach { e ->
        val shown = e in revealed
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            SelectableText(e, Mx.Text, 14.sp)
            SelectableText(if (shown) (state.vault.get(e) ?: "(decrypt failed)") else "•••••••• hidden",
                Mx.Dim, 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(if (shown) "Hide" else "Reveal", false) {
                    revealed = if (shown) revealed - e else revealed + e }
                Chip("Copy", false) { msg = state.secureCopy(e, state.vault.get(e) ?: "") }
                Chip("Delete", false) { state.vault.delete(e); revealed = revealed - e; tick++ }
            }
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
    var imeiMsg by remember { mutableStateOf("") }
    ActionField("IMEI (15 digits)", imei, { imei = it.filter { c -> c.isDigit() }.take(15) }, "Decode", {
        imeiMsg = if (Geo.imeiLuhnValid(imei)) "✓ valid IMEI · TAC ${Geo.tacOf(imei)}" else "not a valid 15-digit IMEI (Luhn check failed)"
    }, imeAction = androidx.compose.ui.text.input.ImeAction.Done)
    if (imeiMsg.isNotBlank()) SelectableText(imeiMsg, Mx.Phosphor, 12.sp)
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
    var selected by remember { mutableStateOf<com.example.secmon.core.ApkInfo?>(null) }
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { runCatching { Apk.installed(ctx) }.getOrNull() }
        apps = loaded ?: emptyList()
        msg = if (loaded == null) "could not read app list" else "${apps.size} user apps"
    }
    val sel = selected
    if (sel != null) { DeepAnalyze(ctx, sel) { selected = null }; return }
    Text("Full on-device analysis — signing, source, perms, exports, cleartext, integrity hash — all at once with a live walkthrough. Deep decompile still runs jadx in Termux via the Bridge.", color = Mx.Dim, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    Chip("⚡ Analyze CORE (this app)", false) { selected = apps.find { it.pkg == ctx.packageName } }
    Spacer(Modifier.height(8.dp))
    ActionField("Search apps", query, { query = it }, "Search", { msg = "${apps.count { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }} matching apps" }, imeAction = androidx.compose.ui.text.input.ImeAction.Search)
    Text(msg, color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(vertical = 6.dp))
    val list = apps.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
    // NOTE: no LazyColumn here — this panel renders inside PanelHost's
    // verticalScroll Column, and a nested same-direction scroll crashes CORE.
    // Plain forEach (capped) like every other panel. Search narrows the list.
    list.take(60).forEach { app ->
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            SelectableText(app.label, Mx.Text, 15.sp)
            SelectableText(app.pkg, Mx.Dim, 11.sp)
            SelectableText(app.detail, Mx.Dim, 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CopyChip("Copy package", app.pkg)
                CopyChip("Copy details", "${app.label}\n${app.pkg}\n${app.detail}")
            }
            Spacer(Modifier.height(6.dp))
            Chip("⚡ Deep analyze", false) { selected = app }
            Spacer(Modifier.height(4.dp))
            Chip("Run jadx via Bridge", false) {
                msg = state.enqueueRemedy(
                    "mkdir -p ~/jadx-out && jadx -d ~/jadx-out/${app.pkg} '${app.apkPath}' 2>&1 | tail -20",
                    "jadx ${app.pkg}") +
                    " — DONE/FAILED verdict + ISSUES when finished"
                state.store.log("apk", "jadx ${app.pkg}")
            }
        }
    }
    if (list.size > 60)
        Text("… ${list.size - 60} more — type in Search to narrow", color = Mx.Dim, fontSize = 11.sp)
}

/** Live walkthrough: streams each check in (scanning -> result), then a verdict. */
@Composable
private fun DeepAnalyze(ctx: android.content.Context, app: com.example.secmon.core.ApkInfo, onBack: () -> Unit) {
    var report by remember(app.pkg) { mutableStateOf<com.example.secmon.core.AppReport?>(null) }
    var shown by remember(app.pkg) { mutableStateOf(0) }
    LaunchedEffect(app.pkg) {
        report = withContext(Dispatchers.IO) {
            // Never let analysis crash CORE — catch EVERYTHING (incl. OOM on
            // huge apps like Facebook) and degrade to an error report.
            try { com.example.secmon.core.AppAnalyzer.analyze(ctx, app.pkg, app.apkPath) }
            catch (t: Throwable) {
                // Log it so the exact cause shows in the debug float + last_crash.
                com.example.secmon.core.CrashGuard.log(ctx, "deep-analyze", t)
                com.example.secmon.core.AppReport(app.pkg, app.label,
                    listOf(com.example.secmon.core.AppCheck("Analyze",
                        com.example.secmon.core.CheckStatus.BAD,
                        "analysis failed safely: " + t.javaClass.simpleName +
                            (t.message?.let { ": $it" } ?: ""))),
                    "ERROR", com.example.secmon.core.CheckStatus.BAD)
            }
        }
        val n = report?.checks?.size ?: 0
        shown = 0
        for (i in 1..n) { delay(320); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText(app.label, Mx.Text, 16.sp) }
        Chip("Back", false) { onBack() }
    }
    SelectableText(app.pkg, Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("reading package…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("analyzing… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("apk:${app.pkg}", it) }
    if (shown < n) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            StatusDot(Mx.Cyan)
            Spacer(Modifier.width(10.dp))
            Text("⟳ " + rep.checks[shown].name + " …", color = Mx.Cyan, fontSize = 13.sp)
        }
    }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        val ok = rep.checks.count { it.status == com.example.secmon.core.CheckStatus.OK }
        val warn = rep.checks.count { it.status == com.example.secmon.core.CheckStatus.WARN }
        val bad = rep.checks.count { it.status == com.example.secmon.core.CheckStatus.BAD }
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c)
                Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text("$ok clear · $warn to review · $bad critical",
                color = Mx.Dim, fontSize = 12.sp)
            Text("Tap any finding to expand it, read what it means, open App info to fix, or mark it reviewed.",
                color = Mx.Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy report", rep.label + "\n" + rep.pkg + "\nVERDICT " + rep.verdict + "\n" +
            rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
    }
}

/** Dedicated Shell-listener analysis — live walkthrough across all 3 devices,
 *  fuses Termux shellwatch evidence, one verdict. Defensive only: never kills. */
@Composable
private fun ShellAnalyze(state: AppState) {
    data class SRow(val name: String, val status: com.example.secmon.core.CheckStatus, val detail: String)
    var rows by remember { mutableStateOf<List<SRow>?>(null) }
    var verdict by remember { mutableStateOf("") }
    var vstatus by remember { mutableStateOf(CheckStatus.OK) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        rows = null; shown = 0
        val f = runCatching { state.probeShellParallel() }.getOrDefault(emptyList())
        val built = mutableListOf<SRow>()
        com.example.secmon.core.MeshGuardLogic.DEVICES.forEach { d ->
            val df = f.filter { it.device == d.id && it.sev != "UNKNOWN" }
            val st = when {
                df.any { it.sev == "SHELL-LISTENER" } -> CheckStatus.BAD
                df.any { it.sev == "LISTENER" || it.sev == "WEB-SHELL" } -> CheckStatus.WARN
                else -> CheckStatus.OK
            }
            built += SRow("${d.name} — shell ports", st,
                if (df.isEmpty()) "no reverse-shell / listener ports open (LAN + tailnet)"
                else df.joinToString("\n") { it.digest() })
        }
        val unknown = f.any { it.sev == "UNKNOWN" }
        val fusedFindings = f.filter { it.sev != "UNKNOWN" && it.fix.contains("shellwatch", true) }
        built += when {
            unknown -> SRow("Process / log / key evidence", CheckStatus.INFO,
                "shellwatch companion not installed — CORE port-probe only. Install it to fuse process, log and authorized_keys evidence CORE can't see unrooted.")
            fusedFindings.isEmpty() -> SRow("Process / log / key evidence", CheckStatus.OK,
                "no process/log/key anomalies in fused evidence")
            else -> SRow("Process / log / key evidence", CheckStatus.WARN,
                fusedFindings.joinToString("\n") { it.digest() })
        }
        rows = built
        verdict = com.example.secmon.core.ShellWatchLogic.verdictOf(f)
        vstatus = when {
            f.any { it.sev == "SHELL-LISTENER" } -> CheckStatus.BAD
            f.any { it.sev == "WEB-SHELL" || it.sev == "LISTENER" } -> CheckStatus.WARN
            built.all { it.status == CheckStatus.OK } -> CheckStatus.OK
            else -> CheckStatus.INFO
        }
        shown = 0
        for (i in 1..built.size) { delay(300); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Shell-listener analysis", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Reverse-shell / listener sweep across Samsung · verde · TV, plus fused evidence. Defensive — flags and quarantines, never kills.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val r = rows
    if (r == null) { Text("probing 3 devices…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = r.size
    if (shown < n) Text("analyzing… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    r.take(shown).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
            StatusDot(statusColor(row.status))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(row.name, color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                SelectableText(row.detail, Mx.Dim, 11.sp)
            }
        }
    }
    if (shown < n) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            StatusDot(Mx.Cyan); Spacer(Modifier.width(10.dp))
            Text("⟳ " + r[shown].name + " …", color = Mx.Cyan, fontSize = 13.sp)
        }
    }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(vstatus)
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(verdict, color = c, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Contain (snapshot+quarantine)", false) { state.runShellContain() }
            Chip("Re-scan", false) { scanNo++ }
        }
        if (state.shellFeedback.isNotBlank())
            Text(state.shellFeedback, color = Mx.Dim, fontSize = 11.sp,
                modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy report", "SHELL-LISTENER VERDICT " + verdict + "\n" +
            r.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
    }
}

/** Dedicated DNS / redirect integrity — live walkthrough, on-device, no root.
 *  Catches rogue DNS silently rerouting traffic (phishing / MITM). */
@Composable
private fun DnsAnalyze(state: AppState) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<com.example.secmon.core.DnsReport?>(null) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        report = null; shown = 0
        report = withContext(Dispatchers.IO) { com.example.secmon.core.DnsGuard.analyze(ctx) }
        val n = report?.checks?.size ?: 0
        for (i in 1..n) { delay(300); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("DNS / redirect integrity", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Detects rogue DNS silently rerouting your domains to attacker IPs — the redirect attack the proxy check can't see. On-device, no root.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("checking resolver + canaries…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("analyzing… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("dns", it) }
    if (shown < n) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            StatusDot(Mx.Cyan); Spacer(Modifier.width(10.dp))
            Text("⟳ " + rep.checks[shown].name + " …", color = Mx.Cyan, fontSize = 13.sp)
        }
    }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        val bad = rep.checks.count { it.status == CheckStatus.BAD }
        val warn = rep.checks.count { it.status == CheckStatus.WARN }
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text("$bad critical · $warn to review", color = Mx.Dim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Private DNS settings", false) {
                runCatching { ctx.startActivity(android.content.Intent(
                    android.provider.Settings.ACTION_WIRELESS_SETTINGS)) }
            }
            Chip("Re-scan", false) { scanNo++ }
        }
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy report", "DNS VERDICT " + rep.verdict + "\n" +
            rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
    }
}

/** SSH authorized_keys monitor — Bridge-backed. Detects added/removed keys
 *  across the mesh (the #1 silent SSH persistence spot). Needs the Termux
 *  companion `sshkeys-watch`; honest PENDING if it isn't installed. */
@Composable
private fun SshKeysPanel(state: AppState) {
    SelectableText("SSH key tamper monitor", Mx.Text, 16.sp)
    SelectableText("An attacker who adds a key to ~/.ssh/authorized_keys gets permanent access that survives reboots and password changes — the top persistence spot for an SSH mesh. This baselines your keys on Samsung + verde + TV and flags anything added or removed. Runs via the Bridge (Termux companion sshkeys-watch).", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Set baseline", false) { state.runSshKeyBaseline() }
        Chip("Audit keys", false) { state.runSshKeyAudit() }
    }
    Spacer(Modifier.height(8.dp))
    if (state.sshKeysFeedback.isNotBlank())
        SelectableText(state.sshKeysFeedback, Mx.Dim, 12.sp)
    Spacer(Modifier.height(8.dp))
    CopyChip("Copy result", state.sshKeysFeedback)
    Spacer(Modifier.height(6.dp))
    SelectableText("First time: tap Set baseline. After that, Audit flags ADDED keys (investigate immediately) or REMOVED keys. Re-baseline after any change you made yourself.", Mx.Dim, 10.sp)
}

/** Persistence audit — Bridge-backed. Detects boot/cron/startup hooks added
 *  across the mesh (how malware survives reboot). Companion: persist-watch. */
@Composable
private fun PersistPanel(state: AppState) {
    SelectableText("Persistence audit", Mx.Text, 16.sp)
    SelectableText("Malware survives a reboot by hooking into boot scripts, cron, or shell startup files. This baselines Termux:Boot (~/.termux/boot), crontab, and login shell rc files on Samsung + verde + TV, then flags anything ADDED or changed. Runs via the Bridge (companion persist-watch).", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Set baseline", false) { state.runPersistBaseline() }
        Chip("Audit", false) { state.runPersistAudit() }
    }
    Spacer(Modifier.height(8.dp))
    if (state.persistFeedback.isNotBlank())
        SelectableText(state.persistFeedback, Mx.Dim, 12.sp)
    Spacer(Modifier.height(8.dp))
    CopyChip("Copy result", state.persistFeedback)
    Spacer(Modifier.height(6.dp))
    SelectableText("First time: Set baseline. After that, Audit flags ADDED boot/cron/startup entries (investigate) or changed ones. Re-baseline after any change you made yourself.", Mx.Dim, 10.sp)
}

/** Dedicated Router / gateway security — live walkthrough, on-device, no root. */
@Composable
private fun RouterAnalyze(state: AppState) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<com.example.secmon.core.RouterReport?>(null) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        report = null; shown = 0
        report = withContext(Dispatchers.IO) { com.example.secmon.core.RouterGuard.analyze(ctx) }
        val n = report?.checks?.size ?: 0
        for (i in 1..n) { delay(300); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Router / gateway security", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Audits the home router — UPnP auto-port-forwarding, telnet, ISP remote-mgmt, and admin exposure. On-device, no root. Read-only: never logs in.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("probing gateway + UPnP…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("analyzing… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("router", it) }
    if (shown < n) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            StatusDot(Mx.Cyan); Spacer(Modifier.width(10.dp))
            Text("⟳ " + rep.checks[shown].name + " …", color = Mx.Cyan, fontSize = 13.sp)
        }
    }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        val bad = rep.checks.count { it.status == CheckStatus.BAD }
        val warn = rep.checks.count { it.status == CheckStatus.WARN }
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text("$bad critical · $warn to review", color = Mx.Dim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Chip("Re-scan", false) { scanNo++ }
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy report", "ROUTER VERDICT " + rep.verdict + "\n" +
            rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
    }
}

/** Device integrity — covert dev tools, MDM/device-admin, MITB CA certs,
 *  custom-build / weakened-config detection. On-device walkthrough. */
@Composable
private fun DeviceIntegrity(state: AppState) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<com.example.secmon.core.NetReport?>(null) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        report = null; shown = 0
        report = withContext(Dispatchers.IO) { com.example.secmon.core.DeviceGuard.analyze(ctx) }
        val n = report?.checks?.size ?: 0
        for (i in 1..n) { delay(140); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Device integrity", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Detects covert debugging, unauthorized MDM/device-admin, man-in-the-browser CA certs, VPN/accessibility interception, and custom-build / weakened-config tampering. On-device, no root.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("checking device…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("scanning… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("device", it) }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        val bad = rep.checks.count { it.status == CheckStatus.BAD }
        val warn = rep.checks.count { it.status == CheckStatus.WARN }
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text("$bad critical · $warn to review", color = Mx.Dim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Security settings", false) {
                runCatching { ctx.startActivity(android.content.Intent(
                    android.provider.Settings.ACTION_SECURITY_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            Chip("Re-scan", false) { scanNo++ }
        }
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy report", "DEVICE INTEGRITY " + rep.verdict + "\n" +
            rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
    }
}

/** Verde physical lockdown — the new secure system (replaces the old
 *  /security/lockdown toggle). Goal: if someone picks verde up while Cody is
 *  out, it's useless to them, and he's alerted. Tunnel-only sshd + key-only +
 *  Android device hardening + tamper sentinel. */
@Composable
private fun VerdeLockdown(state: AppState) {
    val ctx = LocalContext.current
    val verde = com.example.secmon.core.MeshGuardLogic.DEVICES.firstOrNull { it.id == "verde" }
    val tail = verde?.tail ?: "100.86.112.88"
    var reach by remember { mutableStateOf<Boolean?>(null) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        reach = null
        reach = withContext(Dispatchers.IO) {
            runCatching { java.net.Socket().use {
                it.connect(java.net.InetSocketAddress(tail, 8022), 600); true } }
                .getOrDefault(false)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Verde physical lockdown", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("The new secure model (the old lockdown toggle is gone). Goal: if verde is picked up or plugged into a hostile network while you're away, it's useless to anyone but you — reachable only through your tailnet, key-only, and it alerts you if it's touched.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))

    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            StatusDot(when (reach) { true -> Mx.Phosphor; false -> Mx.Bad; else -> Mx.Dim })
            Spacer(Modifier.width(10.dp))
            Text(when (reach) {
                true -> "verde reachable over tailnet ($tail)"
                false -> "verde NOT reachable over tailnet"
                else -> "checking verde…" },
                color = when (reach) { true -> Mx.Phosphor; false -> Mx.Bad; else -> Mx.Cyan },
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(Modifier.height(8.dp))

    SectionTitle("1 · Software lockdown (run on verde)")
    Card(Modifier.fillMaxWidth()) {
        SelectableText("In Termux on verde, add your Samsung CORE public key to ~/.ssh/authorized_keys FIRST, then run the lockdown script. It binds sshd to the tailnet ONLY (not the LAN, not any hostile network), makes it key-only, holds a wake-lock, and starts a tamper sentinel (power-unplug / reboot / new-login alerts).", Mx.Dim, 11.sp)
        Spacer(Modifier.height(6.dp))
        CopyChip("Copy arm command", "bash verde-lockdown.sh $tail")
    }
    Spacer(Modifier.height(8.dp))

    SectionTitle("2 · Physical lockdown (verde's Android settings)")
    Card(Modifier.fillMaxWidth()) {
        listOf(
            "Screen lock: strong PIN/password (not pattern), auto-lock immediately",
            "Turn OFF Smart Lock (trusted places/devices/face) — those bypass the lock",
            "Encryption ON (default on modern Android) — confirm in Security",
            "Developer options: USB debugging OFF, Wireless debugging OFF",
            "USB: 'No data transfer' default; disable file access while locked",
            "Lock screen: hide sensitive notifications; no quick-settings while locked",
            "Bootloader LOCKED (OEM unlocking OFF) so it can't be reflashed",
            "Find My Device ON — so you can remote-lock or wipe if it's taken",
        ).forEach { Text("• $it", color = Mx.Dim, fontSize = 11.sp,
            modifier = Modifier.padding(vertical = 1.dp)) }
        Spacer(Modifier.height(6.dp))
        Chip("Open verde-side steps need the device", false) {}
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Re-check tunnel", false) { scanNo++ }
        CopyChip("Copy full checklist",
            "VERDE PHYSICAL LOCKDOWN\n1) bash verde-lockdown.sh $tail (sshd tailnet-only, key-only, sentinel)\n" +
            "2) Strong PIN/password, immediate auto-lock\n3) Smart Lock OFF\n4) Encryption ON\n" +
            "5) USB + wireless debugging OFF\n6) USB no-data-while-locked\n7) Hide lockscreen notifications\n" +
            "8) Bootloader LOCKED / OEM unlock OFF\n9) Find My Device ON")
    }
    Spacer(Modifier.height(16.dp))
}

/** Tracker / follower / surveillance watch — flags unknown devices that recur
 *  over time and across locations (following you). */
@Composable
private fun TrackerWatchPanel(state: AppState) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<com.example.secmon.core.NetReport?>(null) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        report = null; shown = 0
        report = withContext(Dispatchers.IO) {
            com.example.secmon.core.TrackerWatch.analyze(ctx, state.signals) }
        val n = report?.checks?.size ?: 0
        for (i in 1..n) { delay(90); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Tracker / surveillance watch", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Finds unknown BLE/Wi-Fi devices that keep following you — recurring over time AND across locations. It remembers sightings for 48h; the more you re-scan as you move, the more certain it gets. Reuses the tracker-type database and mine-vs-unknown logic. Read-only. Add Location permission for move-with-you detection.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("checking for followers…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("checking… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("tracker", it) }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Re-scan", false) { scanNo++ }
            Chip("Clear history", false) {
                com.example.secmon.core.SightingStore.clear(ctx); scanNo++ }
            CopyChip("Copy report", "TRACKER WATCH " + rep.verdict + "\n" +
                rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
        }
    }
}

/** Cellular scan — serving + neighbour cells and IMSI-catcher heuristics. */
@Composable
private fun CellScan(state: AppState) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<com.example.secmon.core.NetReport?>(null) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        report = null; shown = 0
        report = withContext(Dispatchers.IO) { com.example.secmon.core.CellGuard.analyze(ctx) }
        val n = report?.checks?.size ?: 0
        for (i in 1..n) { delay(100); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Cellular scan", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Serving tower + neighbour cells and IMSI-catcher (Stingray) tells: 2G downgrade, a lone strong cell with no neighbours, or a serving tower whose operator doesn't match your SIM. Can't actively scan the radio (unrooted) — this reads what the modem reports. Needs Location + Phone permission.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("reading cells…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("reading… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("cell", it) }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Re-scan", false) { scanNo++ }
            CopyChip("Copy cell report", "CELLULAR " + rep.verdict + "\n" +
                rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
        }
    }
}

/** WAN / internet-facing posture — public IP, ISP/ASN, geo, IP-change, and the
 *  egress check (are you tunnelled through home or exiting this network?). */
@Composable
private fun WanPosture(state: AppState) {
    val ctx = LocalContext.current
    val cscope = rememberCoroutineScope()
    var report by remember { mutableStateOf<com.example.secmon.core.NetReport?>(null) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }
    LaunchedEffect(scanNo) {
        report = null; shown = 0
        report = withContext(Dispatchers.IO) { com.example.secmon.core.WanGuard.analyze(ctx) }
        val n = report?.checks?.size ?: 0
        for (i in 1..n) { delay(120); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("WAN / internet-facing posture", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("How you look from the internet: public IP, ISP/ASN, geolocation, WAN-IP changes, and whether you're egressing through home (verde exit node) or straight out this network. Folds in router WAN-exposure findings. One HTTPS lookup, read-only.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("checking WAN…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("checking… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("wan", it) }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (msg.isNotBlank()) Text(msg, color = Mx.Phosphor, fontSize = 11.sp,
            modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Set current as home", false) {
                cscope.launch {
                    msg = withContext(Dispatchers.IO) { com.example.secmon.core.WanGuard.setHome(ctx) }
                    scanNo++
                }
            }
            Chip("Re-check", false) { scanNo++ }
        }
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy WAN report", "WAN POSTURE " + rep.verdict + "\n" +
            rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
    }
}

/** Away / hostile-network posture — tunnel status + hardening when off-LAN. */
@Composable
private fun AwayPosture(state: AppState) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<com.example.secmon.core.NetReport?>(null) }
    var shown by remember { mutableStateOf(0) }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        report = null; shown = 0
        report = withContext(Dispatchers.IO) { com.example.secmon.core.AwayGuard.analyze(ctx) }
        val n = report?.checks?.size ?: 0
        for (i in 1..n) { delay(120); shown = i }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Away / tunnel posture", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("For when you're off your own LAN. Checks whether you're on an untrusted network, whether your traffic is tunnelled through verde (Tailscale exit node), and whether anything on this network is set up to intercept you. On-device, no root.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("checking this network…", color = Mx.Cyan, fontSize = 13.sp); return }
    val n = rep.checks.size
    if (shown < n) Text("checking… $shown / $n", color = Mx.Cyan, fontSize = 12.sp,
        modifier = Modifier.padding(bottom = 6.dp))
    rep.checks.take(shown).forEach { ExpandableFinding("away", it) }
    if (shown >= n) {
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        val bad = rep.checks.count { it.status == CheckStatus.BAD }
        val warn = rep.checks.count { it.status == CheckStatus.WARN }
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            Text("$bad critical · $warn to review", color = Mx.Dim, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Open Tailscale", false) {
                val pm = ctx.packageManager
                val i = pm.getLaunchIntentForPackage("com.tailscale.ipn")
                if (i != null) runCatching { ctx.startActivity(
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                else runCatching { ctx.startActivity(android.content.Intent(
                    android.provider.Settings.ACTION_WIRELESS_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            Chip("Re-check", false) { scanNo++ }
        }
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy posture", "AWAY POSTURE " + rep.verdict + "\n" +
            rep.checks.joinToString("\n") { "[" + it.status + "] " + it.name + ": " + it.detail })
    }
}

/** Gateway / AP watch — rogue-AP / evil-twin / DHCP-redirect detection. */
@Composable
private fun GatewayWatch(state: AppState) {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf<com.example.secmon.core.NetReport?>(null) }
    var msg by remember { mutableStateOf("") }
    var scanNo by remember { mutableStateOf(0) }
    LaunchedEffect(scanNo) {
        report = withContext(Dispatchers.IO) { com.example.secmon.core.GatewayGuard.analyze(ctx) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Gateway / AP watch", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Baselines the Wi-Fi you trust (network name, AP MAC, gateway, DHCP, DNS). A later change — same name, different AP MAC — is an evil-twin / rogue-AP / DHCP-redirect tell. On-device.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    val rep = report
    if (rep == null) { Text("reading network…", color = Mx.Cyan, fontSize = 13.sp); return }
    rep.checks.forEach { ExpandableFinding("gateway", it) }
    Spacer(Modifier.height(10.dp))
    val c = statusColor(rep.verdictStatus)
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            StatusDot(c); Spacer(Modifier.width(10.dp))
            Text(rep.verdict, color = c, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
    if (msg.isNotBlank()) Text(msg, color = Mx.Phosphor, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Set baseline (trusted net)", false) {
            msg = com.example.secmon.core.GatewayGuard.setBaseline(ctx); scanNo++ }
        Chip("Re-scan", false) { scanNo++ }
    }
}

/** TLS cert-fingerprint monitor — detect MITM / interception by cert change. */
@Composable
private fun TlsCerts(state: AppState) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.example.secmon.core.AppCheck>>(emptyList()) }
    var running by remember { mutableStateOf(false) }
    fun run(hosts: List<String>) { scope.launch {
        running = true
        results = withContext(Dispatchers.IO) { hosts.map { com.example.secmon.core.TlsGuard.check(ctx, it) } }
        running = false } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("TLS cert monitor", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Fingerprints a site's TLS certificate and baselines it. If the fingerprint later changes, something is re-signing the connection — a MITM / interception proxy. Baseline on a network you trust.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    ActionField("Host (e.g. yourbank.com)", host, { host = it }, "Check",
        { if (host.isNotBlank()) run(listOf(host)) })
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip("Check common sites", false) { run(com.example.secmon.core.TlsGuard.DEFAULT_HOSTS) }
        if (host.isNotBlank()) Chip("Re-baseline $host", false) {
            com.example.secmon.core.TlsGuard.clearBaseline(ctx, host); run(listOf(host)) }
    }
    Spacer(Modifier.height(8.dp))
    if (running) Text("checking certificates…", color = Mx.Cyan, fontSize = 12.sp)
    results.forEach { ExpandableFinding("tls", it) }
}

/** Redirect-chain checker — follow a URL's hops, flag off-domain redirects. */
@Composable
private fun RedirectCheck(state: AppState) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<com.example.secmon.core.NetReport?>(null) }
    var running by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SelectableText("Redirect checker", Mx.Text, 16.sp) }
        Chip("Back", false) { state.panel = null }
    }
    SelectableText("Follows a link's redirect chain hop by hop and flags any hop that leaves the starting domain — catches shady short-links and open-redirect hand-offs before you land.", Mx.Dim, 11.sp)
    Spacer(Modifier.height(10.dp))
    ActionField("URL or domain", url, { url = it }, "Trace", {
        if (url.isNotBlank()) scope.launch {
            running = true
            report = withContext(Dispatchers.IO) { com.example.secmon.core.RedirectGuard.trace(url) }
            running = false } })
    Spacer(Modifier.height(8.dp))
    if (running) Text("following redirects…", color = Mx.Cyan, fontSize = 12.sp)
    report?.let { rep ->
        rep.checks.forEach { ExpandableFinding("redirect", it) }
        Spacer(Modifier.height(10.dp))
        val c = statusColor(rep.verdictStatus)
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                StatusDot(c); Spacer(Modifier.width(10.dp))
                Text(rep.verdict, color = c, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        CopyChip("Copy chain", rep.verdict + "\n" + rep.checks.joinToString("\n") { it.name + " " + it.detail })
    }
}

/** Shared expandable, reviewable finding row used by EVERY analyzer section:
 *  tap to expand plain-English advice + a settings/fix action + "Mark reviewed"
 *  (persisted per scope|check). scopeKey e.g. "dns", "device", "apk:<pkg>". */
@Composable
private fun ExpandableFinding(scopeKey: String, c: com.example.secmon.core.AppCheck) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("sec_reviewed", android.content.Context.MODE_PRIVATE) }
    val key = "$scopeKey|${c.name}"
    var expanded by remember(key) { mutableStateOf(false) }
    var isRev by remember(key) { mutableStateOf(prefs.getBoolean(key, false)) }
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 5.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            StatusDot(if (isRev) Mx.Dim else statusColor(c.status))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text((if (isRev) "✓ " else "") + c.name,
                    color = if (isRev) Mx.Dim else Mx.Text,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold)
                SelectableText(c.detail, Mx.Dim, 11.sp)
            }
            Text(if (expanded) "▾" else "▸", color = Mx.Dim, fontSize = 14.sp)
        }
        if (expanded) {
            SelectableText(com.example.secmon.core.SecAdvice.forCheck(c.name), Mx.Cyan, 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(settingsLabel(scopeKey), false) { openSettingsFor(ctx, scopeKey) }
                Chip(if (isRev) "Reviewed ✓" else "Mark reviewed", false) {
                    isRev = !isRev; prefs.edit().putBoolean(key, isRev).apply() }
            }
        }
    }
}
private fun settingsLabel(scope: String): String = when {
    scope.startsWith("apk:") -> "App info / fix"
    scope == "device" || scope == "tls" -> "Security settings"
    scope == "cell" -> "SIM / network settings"
    scope == "tracker" -> "Bluetooth settings"
    scope == "dns" || scope == "gateway" || scope == "away" || scope == "wan" -> "Wi-Fi / network settings"
    else -> "Open Settings"
}
private fun openSettingsFor(ctx: android.content.Context, scope: String) {
    val i = when {
        scope.startsWith("apk:") -> android.content.Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:" + scope.removePrefix("apk:")))
        scope == "device" || scope == "tls" ->
            android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
        scope == "tracker" ->
            android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
        scope == "dns" || scope == "gateway" || scope == "away" || scope == "wan" || scope == "cell" ->
            android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)
        else -> android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
    }.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }
}

@Composable
private fun CheckRow(c: com.example.secmon.core.AppCheck) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        StatusDot(statusColor(c.status))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, color = Mx.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            SelectableText(c.detail, Mx.Dim, 11.sp)
        }
    }
}

private fun statusColor(s: com.example.secmon.core.CheckStatus): androidx.compose.ui.graphics.Color = when (s) {
    com.example.secmon.core.CheckStatus.OK -> Mx.Phosphor
    com.example.secmon.core.CheckStatus.INFO -> Mx.Cyan
    com.example.secmon.core.CheckStatus.WARN -> Mx.Amber
    com.example.secmon.core.CheckStatus.BAD -> Mx.Bad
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
