package com.example.secmon.ui

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.compose.runtime.*
import com.example.secmon.core.*
import com.example.secmon.data.Store
import java.io.File
import kotlinx.coroutines.*

/** One state holder, hoisted to MainActivity. Screens are stateless readers + callbacks. */
class AppState(ctxIn: Context) {
    // v4.0.2 audit: application context only — never retain an Activity.
    private val ctx: Context = ctxIn.applicationContext
    val store = Store(ctx)
    val scanner = Scanner(ctx)
    val vault = Vault(ctx)
    val bridge = Bridge(store, File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "secmon-bridge"), scanner)
    var signals by mutableStateOf<List<Signal>>(emptyList())
    var identities by mutableStateOf(store.identities())
    var statuses by mutableStateOf<List<SourceStatus>>(emptyList())
    var scanning by mutableStateOf(store.scanOn)
    var safeMode by mutableStateOf(store.safeMode)
    var consoleOut by mutableStateOf("CORE internal command bus (Console UI removed v2.1).")
    var execFeedback by mutableStateOf("")
    // v3.3.0 stored ISSUES (manual copy only): paste to Bodhi after runs.
    var lastIssues by mutableStateOf("")
    var issuesFeedback by mutableStateOf("")
    private var lastCopiedIssues = ""
    /** v3.9.2: NO automatic clipboard copying of issues, ever.
     *  Every run (failure or success) only STORES the short summary
     *  in lastIssues. Clipboard is written ONLY when force=true,
     *  which is exclusively the manual Copy issues button / typed
     *  `issues` command. Cam-share link copy stays allowed. */
    fun copyIssues(tool: String, cmd: String, lines: List<String>,
                   rc: Int = 0, force: Boolean = false): String {
        val text = IssuesLogic.build(tool, cmd, lines, rc)
        lastIssues = text
        if (!force) {
            issuesFeedback =
                "Issues stored — tap Copy issues if needed (clipboard untouched)"
            return issuesFeedback
        }
        val ok = runCatching {
            val cm = appCtx.getSystemService(
                android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText(
                "CORE issues", text))
            true
        }.getOrDefault(false)
        if (ok) lastCopiedIssues = text
        issuesFeedback = if (ok)
            "Issues copied to clipboard — paste to Bodhi"
        else "Issues ready — tap Copy issues"
        return issuesFeedback
    }
    fun copyLastIssues(): String =
        if (lastIssues.isBlank())
            copyIssues("core", "issues",
                listOf(guardFeedback, shellFeedback, ftpFeedback,
                    packetFeedback, execFeedback), force = true)
        else copyIssues("core", "issues",
            lastIssues.lines().filter { it.startsWith("- ") }
                .map { it.removePrefix("- ") }, force = true)
    fun autoCopyIssues(tool: String, cmd: String, lines: List<String>) {
        // v3.9.2 name kept for callers; stores only, NEVER copies.
        copyIssues(tool, cmd, lines)
    }
    var execReport by mutableStateOf(store.execReport())
    var panel by mutableStateOf<String?>(null) // vault | netcore | apk | safe | pentest
    // Drag-and-drop layout + plug-and-play (v1.2)
    var homeOrder by mutableStateOf(store.order("home", LayoutLogic.HOME_TOOLS))
    var navOrder by mutableStateOf(
        store.order("nav", LayoutLogic.NAV_TABS).let {
            if (it.size > 5 || "network" in it) LayoutLogic.NAV_TABS else it })
    var chipOrder by mutableStateOf(store.order("chips", LayoutLogic.CONSOLE_CHIPS))
    var phaseOrder by mutableStateOf(store.order("phases", LayoutLogic.PENTEST_PHASES))
    var pinnedFindings by mutableStateOf(store.pinnedFindings)
    var approved by mutableStateOf(store.approved)
    var mineCandidates by mutableStateOf<List<MineCandidate>>(emptyList())
    var approveFeedback by mutableStateOf("")
    var showSetup by mutableStateOf(!store.setupDone)
    // CORE unified (v2.0): Verde Portal + HUB digest + mesh, one state.
    val verde = VerdeClient(ctx)
    var verdeState by mutableStateOf(VerdeState())
    var verdeBusy by mutableStateOf(false)
    var meshVerdeAdb by mutableStateOf<Boolean?>(null)
    var meshTvAdb by mutableStateOf<Boolean?>(null)
    // Mesh upgrade v2.3.2: shield/gate removed — direct tailnet paths.
    var meshCamTunnel by mutableStateOf<Boolean?>(null)
    var meshVerdeSsh by mutableStateOf<Boolean?>(null)
    var meshTvSsh by mutableStateOf<Boolean?>(null)
    var meshTvAgent by mutableStateOf<Boolean?>(null)
    var meshProxy by mutableStateOf<Boolean?>(null)
    var meshFeedback by mutableStateOf("")
    var remedyFeedback by mutableStateOf("")
    private var remedyWatch: kotlinx.coroutines.Job? = null
    // One-button self-ADB + proxy fix (v2.3.6).
    var proxyDirty by mutableStateOf<Boolean?>(null)
    var proxyVerdict by mutableStateOf<com.example.secmon.core.SelfAdbLogic.ProxyVerdict?>(null)
    var selfFixFeedback by mutableStateOf("")
    var wanIp by mutableStateOf("")
    // v2.5.0 tag sniff + own beacon broadcast
    var beaconOn by mutableStateOf(false)
    var tagFeedback by mutableStateOf("")
    var nfcTagText by mutableStateOf("")
    // v3.7.1 BLE/NFC diagnostics + remedy (always-visible Digest card)
    var radioFeedback by mutableStateOf("")
    var nfcWritePending by mutableStateOf("")
    // v2.8 sandboxed BLE dashboard + own-beacon broadcast test
    var bleLabels by mutableStateOf(BleDashboardLogic.decodeLabels(store.bleLabelsRaw))
    var bleFeedback by mutableStateOf("")
    // v3.7.1 Platco PR1 read-only GATT identity probe
    var platcoProbeBusy by mutableStateOf(false)
    var platcoProbeFeedback by mutableStateOf(store.platcoProbeRaw)
    var beaconTestLeft by mutableStateOf(0)
    // v2.9 whole-Bluetooth package: classic discovery + nRF-style debugger
    var classicDevices by mutableStateOf<List<com.example.secmon.core.ClassicDevice>>(emptyList())
    var classicDiag by mutableStateOf("classic not started — tap Classic scan (headphones live here)")
    var classicDiscovering by mutableStateOf(false)
    var btDebugText by mutableStateOf("")
    var advertDevices by mutableStateOf<List<com.example.secmon.core.BleDevice>>(emptyList())
    var advertOpen by mutableStateOf(false)
    // v4.0.6 row-expand fix: selection lives in AppState (survives live
    // 1.5s advert refresh + tab switches; v4.0.5 local remember reset).
    var advertSel by mutableStateOf<String?>(null)
    var gattBusy by mutableStateOf(false)
    var gattText by mutableStateOf("")
    var btDevFeedback by mutableStateOf("")
    private var btDevJob: kotlinx.coroutines.Job? = null
    // v2.10 Packet Lab (snoop-first Wireshark loop)
    var packetEvents by mutableStateOf<List<com.example.secmon.core.PacketEvent>>(emptyList())
    var packetPaused by mutableStateOf(false)
    var packetFeedback by mutableStateOf("")
    var hashcatFeedback by mutableStateOf("")
    var camShareFeedback by mutableStateOf("")
    var camShareBusy by mutableStateOf(false)
    private var camShareCancelled = false
    // v3.7.1: number + last link kept in AppState (survive tab switch,
    // in-memory only, never persisted/shown/logged) for Copy/Share/
    // Messages-again fallback when the first text attempt fails.
    var camShareNumber by mutableStateOf("")
    var camShareLinkReady by mutableStateOf(false)
    var camShareLinkPublic by mutableStateOf(false)
    private var lastCamShareLink: String? = null
    private var camShareLinkAt = 0L
    private var camSharePrewarming = false
    private var camSharePrewarmAt = 0L
    private var pendingCamShareText = ""
    // v3.7.1: global action banner (every tab) + toast — button outcome
    // is visible where Cody tapped, never only below the fold.
    var actionFeedback by mutableStateOf("")
    fun toast(msg: String) =
        com.example.secmon.core.Notify.toast(appCtx, msg)
    var deckFeedback by mutableStateOf("")
    fun packetLoopTick() {
        val live = signals.filter { it.source == Source.BLE }.take(20)
            .mapIndexed { i, sig -> PacketLabLogic.liveEvent(100000 + i,
                sig.label, sig.id, sig.detail, sig.rssi) } +
            classicDevices.take(10).mapIndexed { i, c ->
                PacketLabLogic.liveEvent(200000 + i, c.name, c.address,
                    c.classLabel + if (c.bonded) " bonded" else " discovered", c.rssi) }
        packetEvents = PacketLabLogic.mergeLoop(packetEvents, live, packetPaused)
    }
    fun importPacketLab(bytes: ByteArray, name: String): String {
        if (!PacketLabLogic.isBtsnoop(bytes)) {
            packetFeedback = "Import FAILED: $name is not btsnoop_hci.log " +
                "(missing btsnoop header). Enable HCI snoop, toggle Bluetooth, pair, re-export."
            autoCopyIssues("packetlab", "import", listOf(packetFeedback))
            return packetFeedback
        }
        val parsed = PacketLabLogic.parseBtsnoop(bytes)
        packetEvents = (parsed + packetEvents.filter { it.proto == "live" }).takeLast(PacketLabLogic.MAX_EVENTS)
        packetFeedback = "Imported $name: ${parsed.size} packets · " +
            PacketLabLogic.summary(parsed) + " · filter btsmp for pairing"
        store.log("packetlab", packetFeedback)
        packetExport()
        return packetFeedback
    }
    fun importPacketLabUri(uri: android.net.Uri) {
        coreScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { appCtx.contentResolver.openInputStream(uri)
                    ?.use { it.readBytes() } }.getOrNull() }
            if (bytes == null) packetFeedback = "Import FAILED: could not read shared file"
            else importPacketLab(bytes, uri.lastPathSegment ?: "btsnoop_hci.log")
        }
    }
    /** v3.7.1 Cyberdeck capture import: .pcap (LAN, metadata only)
     *  or btsnoop_hci.log (Bluetooth) — one picker, honest verdict. */
    fun importCapture(bytes: ByteArray, name: String): String {
        deckFeedback = when {
            com.example.secmon.core.CyberdeckLogic.isPcap(bytes) -> {
                val parsed = com.example.secmon.core.CyberdeckLogic
                    .parsePcap(bytes)
                packetEvents = (parsed + packetEvents.filter {
                    it.proto == "live" }).takeLast(PacketLabLogic.MAX_EVENTS)
                "Imported $name: ${parsed.size} packets · " +
                    com.example.secmon.core.CyberdeckLogic.summary(parsed) +
                    " · headers/metadata only, payload not decoded"
            }
            PacketLabLogic.isBtsnoop(bytes) -> importPacketLab(bytes, name)
            else -> "Import FAILED: $name is neither .pcap nor " +
                "btsnoop_hci.log — capture own LAN (deck capture) or " +
                "enable HCI snoop, then retry"
        }
        store.log("cyberdeck", deckFeedback)
        autoCopyIssues("cyberdeck", "import", listOf(deckFeedback))
        if (deckFeedback.startsWith("Imported")) packetExport()
        return deckFeedback
    }
    fun importCaptureUri(uri: android.net.Uri) {
        coreScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { appCtx.contentResolver.openInputStream(uri)
                    ?.use { it.readBytes() } }.getOrNull() }
            if (bytes == null)
                deckFeedback = "Import FAILED: could not read shared file"
            else importCapture(bytes, uri.lastPathSegment ?: "capture.pcap")
        }
    }
    /** v3.7.1 Cyberdeck Termux lane: `deck` (core-tools v1.1.9+),
     *  Bridge-queued + watched, stored ISSUES (manual copy only). */
    fun queueDeck(action: String, arg: String = ""): String {
        val cmd = com.example.secmon.core.CyberdeckLogic
            .deckCommand(action, arg)
        val out = enqueueRemedy(cmd, "Cyberdeck $action")
        deckFeedback = out
        store.log("cyberdeck", "$action: queued")
        return out
    }
    /** v4.0.12 raw-capture workaround: real metadata snapshot
     *  from current scan truth. No root, no fake packets. */
    fun deckMetadataSnapshot(): String {
        val now = System.currentTimeMillis()
        val rows = signals.take(300).mapIndexed { i, sig ->
            com.example.secmon.core.CyberdeckLogic.metadataEvent(
                300000 + i, sig.lastSeen, sig.source.name, sig.label,
                sig.detail + (sig.rssi?.let { " · $it dBm" } ?: ""),
                sig.id)
        } + statuses.mapIndexed { i, st ->
            com.example.secmon.core.CyberdeckLogic.metadataEvent(
                400000 + i, now, st.name, st.state, st.detail)
        }
        packetEvents = (rows + packetEvents.filter {
            it.proto != "meta" && it.proto != "live" })
            .takeLast(PacketLabLogic.MAX_EVENTS)
        deckFeedback = com.example.secmon.core.CyberdeckLogic
            .metadataSummary(rows.size) +
            if (rows.isEmpty()) " Tap Scan first, then snapshot."
            else " Filter: meta."
        store.log("cyberdeck", deckFeedback)
        return deckFeedback
    }
    fun queueDeckNmap(profile: String, scope: String): String {
        val cmd = com.example.secmon.core.CyberdeckLogic
            .nmapCommand(profile, scope)
        if (cmd == null) {
            deckFeedback = "REFUSED nmap: $scope outside own " +
                "LAN/tailnet scope — never probed"
            copyIssues("core", "deck nmap $profile", listOf(deckFeedback))
            return deckFeedback
        }
        val out = enqueueRemedy(
            "command -v nmap >/dev/null || pkg install -y nmap; $cmd",
            "Cyberdeck nmap $profile")
        deckFeedback = "$out · then Import bridge nmap"
        store.log("cyberdeck", "nmap $profile $scope queued")
        return deckFeedback
    }
    fun packetExport(): String {
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
        val ok = runCatching {
            dir.mkdirs()
            File(dir, "packetlab.json").writeText(PacketLabLogic.exportJson(packetEvents))
            File(dir, "packetlab.csv").writeText(PacketLabLogic.exportCsv(packetEvents))
            true }.getOrDefault(false)
        packetFeedback = if (ok) "Exported packetlab.json/csv to Downloads/secmon-bridge " +
            "(HUB: btcap analyze / hub packetlab) · " + PacketLabLogic.summary(packetEvents)
            else "Export FAILED: Downloads not writable"
        return packetFeedback
    }
    fun packetClear() { packetEvents = emptyList(); packetFeedback = "Packet Lab cleared" }
    private var beaconTestJob: kotlinx.coroutines.Job? = null
    private var meshCheckedAt = 0L
    private var wanFetchedAt = 0L // v2.6 WAN cache
    private var meshBusy = false
    private val coreScope = CoroutineScope(SupervisorJob() + Dispatchers.Main +
        com.example.secmon.core.CrashGuard.handler(ctx, "appstate"))
    fun verdeConnect(token: String? = null, autoRepair: Boolean = false) {
        if (verdeBusy) { verdeState = verdeState.copy(banner =
            "Verde busy — current connect/command still running, wait for verdict")
            toast("Verde busy — wait for verdict"); return }
        verdeBusy = true
        verdeState = verdeState.copy(phase = "CONNECTING", banner = "Connecting…")
        coreScope.launch {
            verdeState = runCatching { verde.connect(token) }
                .getOrElse { VerdeState("CONNECT FAILED", "", it.message ?: "failed") }
            verdeBusy = false; store.log("verde", verdeState.phase + " " + verdeState.base)
            // v3.9.7 MANUAL ONLY: cam down never auto-repairs/retries.
            if (verdeState.phase != "LIVE") {
                verdeState = verdeState.copy(banner =
                    com.example.secmon.core.ManualLoopsLogic.CAM_DOWN_HINT)
            }
        }
    }
    fun verdeRefresh() { if (verdeBusy) { toast("Verde busy — refresh after verdict"); return }
        coreScope.launch {
        verdeState = runCatching { verde.refresh(verdeState) }.getOrDefault(verdeState) } }
    fun verdeCommand(label: String, path: String, json: String? = null, tokenHeader: Boolean = false) {
        if (verdeBusy) { verdeState = verdeState.copy(banner =
            "$label not sent — Verde busy, wait for verdict then tap again")
            toast("$label not sent — Verde busy"); return }
        verdeBusy = true; toast("▶ $label sending to verde…")
        verdeState = verdeState.copy(banner = "$label…")
        coreScope.launch {
            val r = runCatching { verde.command(path, json, tokenHeader) }.getOrNull()
            verdeState = verdeState.copy(banner =
                if (r == null) "$label FAILED — no route" else "$label HTTP ${r.code} ${r.body.take(120)}")
            verdeBusy = false; store.log("verde", "$label HTTP ${r?.code}")
            actionFeedback = verdeState.banner; toast(verdeState.banner)
            copyIssues("core", "verde $label", listOf(verdeState.banner),
                if (r != null && r.code in 200..299) 0 else 2)
            verdeRefresh()
        }
    }
    /** v4.0.9 CHECK NODE: /health + /status via tunnel, manual
     *  one pass. Guard lane removed — no Samsung-only 403. */
    fun verdeCheckNode() {
        if (verdeBusy) { verdeState = verdeState.copy(banner =
            "CHECK NODE not sent — Verde busy, wait for verdict then tap again")
            toast("CHECK NODE not sent — Verde busy"); return }
        verdeBusy = true; toast("▶ CHECK NODE…")
        verdeState = verdeState.copy(banner = "CHECK NODE…")
        coreScope.launch {
            val r = runCatching { verde.checkNode() }.getOrNull()
            verdeState = verdeState.copy(banner =
                r?.body ?: "CHECK NODE FAILED — no route, tap Connect / core cam restart")
            verdeBusy = false; store.log("verde", verdeState.banner)
            actionFeedback = verdeState.banner; toast(verdeState.banner)
            if (r != null && r.code == 200) verdeRefresh()
        }
    }
    /** v4.0.9 RESTART NODE: Bridge `core cam restart` (Tailscale
     *  SSH lane), manual one pass, no guard command. */
    fun verdeRestartNode(): String {
        val out = enqueueRemedy("core cam restart || ~/bin/core cam restart",
            "Restart node (manual)")
        verdeState = verdeState.copy(banner = "RESTART NODE queued · $out")
        return verdeState.banner
    }
    fun meshCheck(force: Boolean = false) {
        if (meshBusy) return
        if (!force && meshCheckedAt > 0 &&
            System.currentTimeMillis() - meshCheckedAt < 60_000) return
        meshBusy = true
        coreScope.launch {
            val mesh = withContext(Dispatchers.IO) {
                fun open(host: String, port: Int) = runCatching {
                    java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, port), 900); true }
                }.getOrDefault(false)
                // v2.6: WAN cached 5 min; all own-device probes in
                // parallel (was 7 sequential 900ms connects).
                val wan = if (OverhaulLogic.wanCacheFresh(wanFetchedAt,
                        System.currentTimeMillis())) "" else runCatching {
                    val c = java.net.URL("https://api.ipify.org").openConnection()
                        as java.net.HttpURLConnection
                    c.connectTimeout = 4000; c.readTimeout = 4000
                    c.inputStream.bufferedReader().readText().trim().also { c.disconnect() }
                }.getOrDefault("")
                if (wan.isNotBlank()) wanFetchedAt = System.currentTimeMillis()
                val raw = coroutineScope {
                    OverhaulLogic.MESH_TARGETS.map { (h, port) ->
                        async(Dispatchers.IO) { open(h, port) } }.awaitAll() }
                listOf(raw[0], raw[1], raw[2], raw[3] || raw[4],
                    raw[5] || raw[6], raw[7], raw[8]) to wan
            }
            val (probes, wan) = mesh
            meshVerdeAdb = probes[0]; meshTvAdb = probes[1]
            meshCamTunnel = probes[2]; meshVerdeSsh = probes[3]
            meshTvSsh = probes[4]; meshTvAgent = probes[5]; meshProxy = probes[6]
            if (wan.isNotBlank()) wanIp = wan
            meshCheckedAt = System.currentTimeMillis(); meshBusy = false
            store.log("mesh", "camTunnel=$meshCamTunnel verdeSsh=$meshVerdeSsh tvSsh=$meshTvSsh " +
                "tvAgent=$meshTvAgent proxy=$meshProxy verdeAdb=$meshVerdeAdb tvAdb=$meshTvAdb " +
                "wan=${wan.ifBlank { "?" }} shield=removed")
        }
    }
    /** One button: read proxy state, try direct clear, queue self-ADB remedy
     *  via Bridge (mDNS auto-connect paired Samsung, identity-verified),
     *  then re-read to verify. Values never shown. */
    fun selfAdbProxyFix(): String {
        val resolver = appCtx.contentResolver
        fun tailscaleActive(): Boolean {
            val alwaysOn = android.provider.Settings.Secure.getString(
                resolver, "always_on_vpn_app")
            if (alwaysOn == "com.tailscale.ipn") return true
            // VPN transport up + tailnet address present = Tailscale active.
            val cm = appCtx.getSystemService(android.net.ConnectivityManager::class.java)
            val vpnUp = cm?.allNetworks?.any { n ->
                cm.getNetworkCapabilities(n)?.hasTransport(
                    android.net.NetworkCapabilities.TRANSPORT_VPN) == true } == true
            val tailnetAddr = runCatching {
                java.net.NetworkInterface.getNetworkInterfaces().toList()
                    .flatMap { it.inetAddresses.toList() }
                    .any { it.hostAddress?.startsWith("100.") == true }
            }.getOrDefault(false)
            return vpnUp && tailnetAddr
        }
        fun readVerdict() = SelfAdbLogic.proxyVerdict(
            android.provider.Settings.Global.getString(resolver, "http_proxy"),
            android.provider.Settings.Global.getString(resolver, "global_proxy_pac_url"),
            tailscaleActive())
        fun readDirty() = readVerdict() ==
            com.example.secmon.core.SelfAdbLogic.ProxyVerdict.UNKNOWN
        proxyVerdict = runCatching { readVerdict() }.getOrNull()
        proxyDirty = proxyVerdict?.let {
            it == com.example.secmon.core.SelfAdbLogic.ProxyVerdict.UNKNOWN }
        var directCleared = false
        if (proxyDirty == true) {
            directCleared = runCatching {
                android.provider.Settings.Global.putString(resolver, "http_proxy", ":0")
                listOf("global_http_proxy_host", "global_http_proxy_port",
                    "global_http_proxy_exclusion_list", "global_proxy_pac_url").forEach {
                    android.provider.Settings.Global.putString(resolver, it, null) }
                !readDirty()
            }.getOrDefault(false)
            if (directCleared) proxyDirty = false
        }
        val out0 = enqueueRemedy(SelfAdbLogic.remedyCommand(), "Proxy fix (self-ADB)")
        val out = SelfAdbLogic.queuedLine("watched", directCleared) + " · " + out0
        selfFixFeedback = out; execFeedback = out
        store.log("selfadb", "proxyDirty=$proxyDirty direct=$directCleared job=$out0")
        coreScope.launch { delay(8000)
            proxyVerdict = runCatching { readVerdict() }.getOrNull()
            proxyDirty = proxyVerdict?.let {
                it == com.example.secmon.core.SelfAdbLogic.ProxyVerdict.UNKNOWN }
            when (proxyVerdict) {
                com.example.secmon.core.SelfAdbLogic.ProxyVerdict.CLEAN ->
                    selfFixFeedback = "Proxy/PAC verified clean ✓ ($out)"
                com.example.secmon.core.SelfAdbLogic.ProxyVerdict.TAILSCALE_BENIGN ->
                    selfFixFeedback = "Recognized Tailscale VPN proxy (benign) ✓ ($out)"
                else -> Unit } }
        return out
    }
    var requestPerms: (List<String>) -> Unit = {}
    private fun snapshotLayout() {
        store.layoutUndo = listOf(homeOrder, navOrder, chipOrder, phaseOrder)
            .joinToString("|") { LayoutLogic.encode(it) }
    }
    fun reorder(kind: String, from: Int, to: Int) {
        snapshotLayout()
        when (kind) {
            "home" -> { homeOrder = LayoutLogic.move(homeOrder, from, to); store.setOrder("home", homeOrder) }
            "nav" -> { navOrder = LayoutLogic.move(navOrder, from, to); store.setOrder("nav", navOrder) }
            "chips" -> { chipOrder = LayoutLogic.move(chipOrder, from, to); store.setOrder("chips", chipOrder) }
            "phases" -> { phaseOrder = LayoutLogic.move(phaseOrder, from, to); store.setOrder("phases", phaseOrder) }
        }
    }
    fun resetLayout() {
        snapshotLayout()
        homeOrder = LayoutLogic.HOME_TOOLS; navOrder = LayoutLogic.NAV_TABS
        chipOrder = LayoutLogic.CONSOLE_CHIPS; phaseOrder = LayoutLogic.PENTEST_PHASES
        store.setOrder("home", homeOrder); store.setOrder("nav", navOrder)
        store.setOrder("chips", chipOrder); store.setOrder("phases", phaseOrder)
        store.widgetDx = 0f; store.widgetDy = 0f; store.widgetWide = false
        store.log("layout", "reset to defaults")
    }
    fun undoLayout(): Boolean {
        val parts = store.layoutUndo.split("|")
        if (parts.size != 4) return false
        homeOrder = LayoutLogic.reconcile(LayoutLogic.decode(parts[0]), LayoutLogic.HOME_TOOLS)
        navOrder = LayoutLogic.reconcile(LayoutLogic.decode(parts[1]), LayoutLogic.NAV_TABS)
        chipOrder = LayoutLogic.reconcile(LayoutLogic.decode(parts[2]), LayoutLogic.CONSOLE_CHIPS)
        phaseOrder = LayoutLogic.reconcile(LayoutLogic.decode(parts[3]), LayoutLogic.PENTEST_PHASES)
        store.setOrder("home", homeOrder); store.setOrder("nav", navOrder)
        store.setOrder("chips", chipOrder); store.setOrder("phases", phaseOrder)
        return true
    }
    fun togglePin(findingKey: String) {
        pinnedFindings = if (findingKey in pinnedFindings) pinnedFindings - findingKey else pinnedFindings + findingKey
        store.pinnedFindings = pinnedFindings
    }
    fun finishSetup() { store.setupDone = true; showSetup = false; store.log("setup", "wizard complete") }
    // Pentest state
    val pentestEngine = PentestEngine(ctx)
    var pentestRunning by mutableStateOf(false)
    var pentestPhase by mutableStateOf(store.pentestSummary().ifBlank { "not run yet" })
    var pentestResult by mutableStateOf<PentestResult?>(null)
    var pentestScopeConfirmed by mutableStateOf(false)
    var pentestProgress by mutableStateOf(0.0)
    var pentestStartedAt by mutableStateOf(0L)
    private val pentestScope = CoroutineScope(SupervisorJob() + Dispatchers.Main +
        com.example.secmon.core.CrashGuard.handler(ctx, "pentest"))
    // v2.14 Mesh Security: detection + containment, one owner (mesh-guard)
    var guardRows by mutableStateOf<List<GuardRow>>(emptyList())
    var guardRunning by mutableStateOf(false)
    var guardFeedback by mutableStateOf("Mesh Security not scanned yet — tap SCAN")
    var guardDetail by mutableStateOf<String?>(null)
    fun runGuardScan(): String {
        if (guardRunning) return "Mesh Security already scanning"
        guardRunning = true; guardFeedback = "Mesh Security scanning 3 devices…"
        coreScope.launch {
            var probedShell: List<ShellFlag> = emptyList()
            val rows = withContext(Dispatchers.IO) {
                fun open(host: String, port: Int) = runCatching {
                    java.net.Socket().use {
                        it.connect(java.net.InetSocketAddress(host, port), 900); true }
                }.getOrDefault(false)
                // id, label, port, kind, lan, tail
                val probes = listOf(
                    listOf("samsung", "TV receiver", "8787", "svc", "192.168.4.28", "100.68.211.98"),
                    listOf("samsung", "ADB", "5555", "bad", "192.168.4.28", "100.68.211.98"),
                    listOf("verde", "cam-ssh tunnel", "18788", "cam", "127.0.0.1", "127.0.0.1"),
                    listOf("verde", "web", "8080", "tail", "192.168.4.26", "100.86.112.88"),
                    listOf("verde", "sshd", "8022", "tail", "192.168.4.26", "100.86.112.88"),
                    listOf("verde", "ADB", "5555", "bad", "192.168.4.26", "100.86.112.88"),
                    listOf("tv", "SimpleSSHD", "2222", "svc", "192.168.4.23", "100.80.21.46"),
                    listOf("tv", "TV Termux sshd", "8022", "svc", "192.168.4.23", "100.80.21.46"),
                    listOf("tv", "ADB", "5555", "bad", "192.168.4.23", "100.80.21.46"),
                )
                val found = mutableMapOf<String, MutableList<GuardFinding>>()
                probes.forEach { pr ->
                    val port = pr[2].toInt()
                    // cam: Samsung tunnel end ONLY, never verde LAN/tailnet
                    val f = if (pr[3] == "cam")
                        MeshGuardLogic.portFinding(pr[1], port, "svc",
                            open("127.0.0.1", port), false)
                    else MeshGuardLogic.portFinding(pr[1], port, pr[3],
                        open(pr[4], port), open(pr[5], port))
                    if (f != null) found.getOrPut(pr[0]) { mutableListOf() } += f
                }
                if (proxyVerdict == SelfAdbLogic.ProxyVerdict.UNKNOWN) {
                    found.getOrPut("samsung") { mutableListOf() } += GuardFinding(
                        "EXPOSED", "global proxy/PAC EXPOSED (external, MITM surface)",
                        "Contain clears external proxy/PAC only")
                }
                val unknown = MeshGuardLogic.unknownHosts(
                    signals.filter { it.source == Source.LAN }.map { it.label })
                if (unknown.isNotEmpty()) {
                    found.getOrPut("samsung") { mutableListOf() } += GuardFinding(
                        "WARN", "unknown LAN host(s): " + unknown.take(8).joinToString(", "),
                        "Quarantine label + alert; identify or guest-isolate")
                }
                // v2.15 one Scan includes shell-listener flag evidence.
                probedShell = shellProbeFlags()
                probedShell.filter { it.sev != "UNKNOWN" }.forEach { f ->
                    found.getOrPut(f.device) { mutableListOf() } += GuardFinding(
                        if (f.sev == "SHELL-LISTENER") "EXPOSED" else "WARN",
                        "⚑ ${f.sev} ${f.text}", f.fix)
                }
                MeshGuardLogic.DEVICES.map { d ->
                    d.copy(findings = found[d.id] ?: emptyList()) }
            }
            guardRows = rows; guardRunning = false
            shellFlags = probedShell; shellScanned = true
            shellFeedback = ShellWatchLogic.summary(probedShell, true) +
                " · verdict " + ShellWatchLogic.verdictOf(probedShell)
            guardFeedback = MeshGuardLogic.summary(rows) + " · " +
                shellFeedback + " · " + MeshGuardLogic.MANUAL_PENDING
            store.log("mesh-guard", guardFeedback)
            autoCopyIssues("mesh-guard", "scan",
                rows.flatMap { r -> listOf(r.digest()) +
                    r.findings.map { it.sev + " " + it.text +
                        " fix: " + it.fix } } +
                    shellFlags.map { it.sev + " " + it.text +
                        " fix: " + it.fix })
            val dir = File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
            runCatching { dir.mkdirs()
                File(dir, "mesh-guard.json").writeText(MeshGuardLogic.exportJson(rows)) }
            meshCheck(force = true)
        }
        return guardFeedback
    }
    /** One Contain: mesh-guard Termux engine does reversible actions +
     *  verify-after + snapshots; CORE queues it via Bridge, watched. */
    fun runGuardContain(): String {
        val plan = MeshGuardLogic.containPlan(guardRows) +
            MeshGuardLogic.restartPlan()
        val out = enqueueRemedy(MeshGuardLogic.RESTART_CMD, "Mesh contain")
        guardFeedback = "Contain queued (cam via Tailscale SSH :8022 tunnel + TV sshd " +
            ":8022, verify after; ADB flagged only, left running): " +
            plan.joinToString("; ") + " · " + out
        return guardFeedback
    }
    /** v3.3.0 Connect: Bridge auto-connect Samsung first, no typing,
     *  plus cam restart+verify via Tailscale SSH :8022 tunnel only
     *  and TV sshd :8022 via SimpleSSHD. ADB flagged only. */
    fun runConnect(): String {
        // v3.9.7 MANUAL ONLY: explicit tap = ONE connect pass, no loop.
        val a = autoConnectBridge(); verdeConnect()
        helperFeedback = "Connect (manual, one pass): $a"
        return helperFeedback
    }
    /** v3.3.0 Cam: ONE lane — helper runs `core cam restart`:
     *  control/health/restart/watchdog ONLY over Tailscale SSH
     *  :8022 to verde tailnet, stream via 127.0.0.1:18788 tunnel.
     *  No LAN cam path, no ADB cam fallback. */
    fun runCam(): String {
        // v3.9.7 MANUAL ONLY: explicit tap = ONE repair pass, no retry loop.
        val out = enqueueRemedy("core repair || ~/bin/core repair", "Cam repair (manual)")
        helperFeedback = "Cam repair (manual, one pass): $out"
        return helperFeedback
    }
    /** v3.3.0 Push: server-push via cam tunnel 127.0.0.1:18788
     *  (SHA verified by old push script); PENDING if script missing. */
    fun runPush(): String {
        // v4.0.1: Push = verde-node v1.5.0 bootstrap over Tailscale SSH
        // (core node push installs payload + restarts node, then cam
        // tunnel). Old old push script required pre-v1.5 /update/status
        // on the RUNNING node + a script in ~/downloads — both dead ends
        // in screenshots. Manual one pass, no loop.
        val out = enqueueRemedy(
            "core node push && core cam restart || ~/bin/core node push && ~/bin/core cam restart",
            "Push")
        execFeedback = "Push queued (verde-node v1.5.0 via Tailscale SSH, manual) · $out"
        return execFeedback
    }
    // Verde Live: home connections/positioning, Termux verde-live engine
    var liveOpen by mutableStateOf<Map<String, Boolean>>(emptyMap())
    var liveRunning by mutableStateOf(false)
    var liveFeedback by mutableStateOf("Live not probed yet — tap LIVE")
    var liveDetail by mutableStateOf<String?>(null)
    fun runLive(): String {
        if (liveRunning) return "Live already probing"
        liveRunning = true; liveFeedback = "Live probing 3 devices…"
        coreScope.launch {
            val open = withContext(Dispatchers.IO) {
                fun probe(host: String, port: Int) = runCatching {
                    java.net.Socket().use {
                        it.connect(java.net.InetSocketAddress(host, port), 700); true }
                }.getOrDefault(false)
                val m = mutableMapOf<String, Boolean>()
                VerdeLiveLogic.DEVICES.forEach { d ->
                    d.ports.forEach { (label, port) ->
                        m[d.id + ":" + port] =
                            com.example.secmon.core.Ports.probeHosts(
                                d.id, label, d.lan, d.tail)
                                .any { probe(it, port) } } }
                m
            }
            liveOpen = open; liveRunning = false
            com.example.secmon.core.StatusFloat.saveSnapshot(appCtx, open)
            liveFeedback = VerdeLiveLogic.summary(open)
            store.log("verde-live", liveFeedback)
            autoCopyIssues("verde-live", "live", VerdeLiveLogic.issues(open))
        }
        return liveFeedback
    }
    fun runVerdeOptimize(): String {
        val out = enqueueRemedy(
            "export PATH=\"\$HOME/bin:\$PATH\"; command -v verde-optimize >/dev/null 2>&1 && verde-optimize || { echo '" + VerdeLiveLogic.PENDING_LIVE + "'; exit 3; }",
            "Verde optimize")
        liveFeedback = "Verde optimize queued · " + out
        return liveFeedback
    }
    // v2.15 Shell-listener flag: web/app spawned shell or listener.
    // CORE probes shell ports + fuses Termux shellwatch.json evidence.
    var shellFlags by mutableStateOf<List<ShellFlag>>(emptyList())
    var shellScanned by mutableStateOf(false)
    var shellRunning by mutableStateOf(false)
    var shellFeedback by mutableStateOf(
        "SHELL-LISTENER not scanned yet — Mesh Security SCAN includes it")
    var shellDetail by mutableStateOf<String?>(null)
    /** Blocking probe (IO dispatcher): shell ports on 3 devices LAN+tail
     *  plus shellwatch.json process/log/keys evidence fusion. */
    private fun shellProbeFlags(): List<ShellFlag> {
        fun open(host: String, port: Int) = runCatching {
            java.net.Socket().use {
                it.connect(java.net.InetSocketAddress(host, port), 700); true }
        }.getOrDefault(false)
        val out = mutableListOf<ShellFlag>()
        MeshGuardLogic.DEVICES.forEach { d ->
            ShellWatchLogic.PROBE_PORTS.forEach { port ->
                ShellWatchLogic.portFlag(d.id, d.name, port,
                    open(d.lan, port), open(d.tail, port))?.let { out += it }
            }
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
        val fused = runCatching {
            ShellWatchLogic.parseExport(
                File(dir, "shellwatch.json").readText())
        }.getOrDefault(emptyList())
        if (fused.isEmpty()) {
            out += ShellFlag("UNKNOWN", "samsung",
                "shellwatch.json not fused yet (process/log/keys evidence)",
                "run shellwatch scan in Termux; CORE port probe only",
                "Install shellwatch-v1.0.1.zip, run shellwatch scan")
        }
        return (out + fused).distinctBy { it.sev + it.device + it.text }
    }
    fun runShellScan(): String {
        if (shellRunning) return "Shell-listener scan already running"
        shellRunning = true; shellFeedback = "SHELL-LISTENER scanning 3 devices…"
        coreScope.launch {
            val flags = withContext(Dispatchers.IO) { shellProbeFlags() }
            shellFlags = flags; shellScanned = true; shellRunning = false
            shellFeedback = ShellWatchLogic.summary(flags, true) +
                " · verdict " + ShellWatchLogic.verdictOf(flags)
            store.log("shellwatch", shellFeedback)
            autoCopyIssues("shellwatch", "scan",
                flags.map { it.sev + " " + it.text + " fix: " + it.fix })
            val dir = File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
            runCatching { dir.mkdirs()
                File(dir, "shellwatch-core.json")
                    .writeText(ShellWatchLogic.exportJson(flags)) }
        }
        return shellFeedback
    }
    /** Reversible contain via Termux shellwatch engine + verify-after;
     *  snapshot/alert/quarantine, never kills unknown processes. */
    fun runShellContain(): String {
        val plan = ShellWatchLogic.containPlan(shellFlags)
        val out = enqueueRemedy(
            "export PATH=\"\$HOME/bin:\$PATH\"; command -v shellwatch >/dev/null 2>&1 && shellwatch contain || { echo 'PENDING shellwatch not installed — download shellwatch-v1.0.1.zip, unzip to ~/downloads, run install.sh, retry'; exit 3; }",
            "Shell-listener contain")
        shellFeedback = "Contain queued: " +
            plan.joinToString("; ").ifBlank { "verify-only, nothing flagged" } +
            " · " + out
        return shellFeedback
    }
    // v2.12 FTP probe scan + timed host cycle (one targeted host at a time)
    val ftpEngine = FtpEngine(ctx)
    var ftpRows by mutableStateOf<List<FtpRow>>(emptyList())
    var ftpRunning by mutableStateOf(false)
    var ftpFeedback by mutableStateOf("FTP not scanned yet — LAN scan or Cycle (own LAN, read-only)")
    var ftpCycleInterval by mutableStateOf(FtpLogic.CYCLE_DEFAULT_SEC)
    var ftpCycling by mutableStateOf(false)
    var ftpCyclePaused by mutableStateOf(false)
    var ftpCycleDone by mutableStateOf(0)
    var ftpCycleTotal by mutableStateOf(0)
    var ftpCycleHost by mutableStateOf("")
    var ftpCycleLeft by mutableStateOf(0)
    private var ftpCycleJob: kotlinx.coroutines.Job? = null
    fun ftpKnownHosts(): List<String> = (
        (pentestResult?.hosts?.map { it.ip } ?: emptyList()) +
        identities.keys.filter { it.count { c -> c == '.' } == 3 } +
        signals.filter { it.source == Source.LAN }.map { it.label }
        ).distinct().filter { ScopeGuard.isAuthorized(it) }
    private fun ftpMerge(row: FtpRow) {
        ftpRows = FtpLogic.rank(ftpRows.filter { it.host != row.host } + row)
    }
    fun runFtpScan(): String {
        if (ftpRunning || ftpCycling) return "FTP already running — " + ftpFeedback
        ftpRunning = true; ftpFeedback = "FTP LAN scan starting (known hosts + /24 tcp/21)…"
        pentestScope.launch {
            val rows = withContext(Dispatchers.IO) {
                ftpEngine.scanLan(ftpKnownHosts(),
                    onPhase = { ph -> pentestScope.launch { ftpFeedback = ph } },
                    onRow = { row -> pentestScope.launch { ftpMerge(row) } })
            }
            ftpRows = FtpLogic.rank((ftpRows.filter { old -> rows.none { it.host == old.host } } + rows))
            ftpRunning = false
            ftpFeedback = FtpLogic.summary(ftpRows) + " · read-only, 1 host/sec"
            store.log("ftp", ftpFeedback); ftpExport()
            autoCopyIssues("ftp-scan", "scan",
                ftpRows.map { it.verdict + " " + it.digest() +
                    " fix: " + it.fix() })
        }
        return ftpFeedback
    }
    fun runFtpHost(host: String): String {
        val h = host.trim()
        if (!ScopeGuard.isAuthorized(h)) {
            ftpFeedback = ScopeGuard.verdict(h); return ftpFeedback
        }
        if (ftpRunning || ftpCycling) return "FTP already running — " + ftpFeedback
        ftpRunning = true; ftpFeedback = "FTP probing $h:21 read-only…"
        pentestScope.launch {
            val row = withContext(Dispatchers.IO) { ftpEngine.probe(h) }
            ftpMerge(row); ftpRunning = false
            ftpFeedback = row.digest() + " · " + row.fix()
            store.log("ftp", ftpFeedback); ftpExport()
            autoCopyIssues("ftp-scan", "scan",
                ftpRows.map { it.verdict + " " + it.digest() +
                    " fix: " + it.fix() })
        }
        return ftpFeedback
    }
    /** Timed cycle: queue LAN hosts, ONE targeted host per interval,
     *  deep probe, update row, advance. Closed skips fast. Loop until
     *  queue ends or Stop; Pause/Resume hold the countdown. */
    fun startFtpCycle(sec: Int = ftpCycleInterval): String {
        if (ftpCycling) return "FTP cycle already running — " + ftpFeedback
        if (ftpRunning) return "FTP scan running — wait or cancel first"
        ftpCycleInterval = FtpLogic.normalizeInterval(sec)
        val known = ftpKnownHosts()
        val base = ftpEngine.subnetBase()
        val queue = if (known.isNotEmpty()) known
            else if (base.isNotBlank()) (1..254).map { base + it } else emptyList()
        if (queue.isEmpty()) {
            ftpFeedback = "FTP cycle blocked: not on Wi-Fi and no known LAN hosts"
            return ftpFeedback
        }
        ftpCycling = true; ftpCyclePaused = false
        ftpCycleDone = 0; ftpCycleTotal = queue.size; ftpCycleLeft = 0
        ftpFeedback = "FTP cycle ON ${ftpCycleInterval}s/host · ${queue.size} hosts queued · one at a time"
        ftpCycleJob = pentestScope.launch {
            for (host in queue) {
                if (!ftpCycling) break
                ftpCycleHost = host
                ftpFeedback = FtpLogic.cycleProgress(ftpCycleDone, ftpCycleTotal, host, 0) +
                    " probing…"
                val t0 = System.currentTimeMillis()
                val row = withContext(Dispatchers.IO) { ftpEngine.probe(host) }
                if (!ftpCycling) break
                ftpMerge(row); ftpCycleDone += 1
                val waitMs = if (ftpCycleDone >= ftpCycleTotal) 0L
                    else FtpLogic.cycleWaitMs(row.verdict, ftpCycleInterval,
                        System.currentTimeMillis() - t0)
                var leftMs = waitMs
                while (leftMs > 0 && ftpCycling) {
                    ftpCycleLeft = ((leftMs + 999) / 1000).toInt()
                    ftpFeedback = FtpLogic.cycleProgress(ftpCycleDone, ftpCycleTotal,
                        host, ftpCycleLeft) + " · " + row.digest() +
                        if (ftpCyclePaused) " · PAUSED" else ""
                    delay(250)
                    if (!ftpCyclePaused) leftMs -= 250
                }
                ftpCycleLeft = 0
            }
            val wasCycling = ftpCycling
            ftpCycling = false; ftpCyclePaused = false; ftpCycleHost = ""
            ftpFeedback = (if (wasCycling) "FTP cycle done " else "FTP cycle stopped ") +
                "$ftpCycleDone/$ftpCycleTotal · " + FtpLogic.summary(ftpRows)
            store.log("ftp", ftpFeedback); ftpExport()
            autoCopyIssues("ftp-scan", "scan",
                ftpRows.map { it.verdict + " " + it.digest() +
                    " fix: " + it.fix() })
        }
        return ftpFeedback
    }
    fun pauseFtpCycle(): String {
        if (!ftpCycling) return "FTP cycle not running"
        ftpCyclePaused = !ftpCyclePaused
        ftpFeedback = if (ftpCyclePaused) "FTP cycle PAUSED at $ftpCycleHost ($ftpCycleDone/$ftpCycleTotal)"
            else "FTP cycle resumed $ftpCycleDone/$ftpCycleTotal"
        return ftpFeedback
    }
    fun stopFtpCycle(): String {
        if (!ftpCycling) return "FTP cycle not running"
        ftpCycling = false; ftpCyclePaused = false
        ftpFeedback = "FTP cycle stopping after current host… $ftpCycleDone/$ftpCycleTotal"
        return ftpFeedback
    }
    fun ftpExport(): String {
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
        val ok = runCatching {
            dir.mkdirs()
            File(dir, "ftp-scan.json").writeText(FtpLogic.exportJson(ftpRows))
            true }.getOrDefault(false)
        return if (ok) "Exported ftp-scan.json to Downloads/secmon-bridge · " +
            FtpLogic.summary(ftpRows) else "FTP export FAILED: Downloads not writable"
    }
    private val appCtx = ctx.applicationContext
    fun appCtxForCrash(): android.content.Context = appCtx
    /** v4.0.2 audit: ViewModel onCleared — cancel scopes, stop scanner/bridge. */
    fun close() {
        runCatching { scanner.stopBle() }
        runCatching { bridge.stop() }
        coreScope.cancel(); pentestScope.cancel()
    }

    fun refresh() {
        scanner.scanOnce {
            approved = store.approved
            val next = OverhaulLogic.dedupe(scanner.signals.map {
                it.copy(approved = ApprovedLogic.isApproved(it, approved)) })
            // v2.6: publish only on material change (dedupe core).
            if (OverhaulLogic.materiallyChanged(signals, next)) signals = next
            // Constant identification: every refresh fuses evidence into the
            // persistent DB; manual labels locked, confidence only climbs.
            val merged = IdentityLogic.updateAll(identities, next)
            if (merged != identities) { identities = merged; store.saveIdentities(merged) }
            if (scanner.statuses != statuses) statuses = scanner.statuses
            syncClassic()
        }
    }
    /** Live BLE meter tick (v2.5.2): swap in fresh advert RSSIs without a
     *  full rescan/restart, so every BLE meter moves in near-real time. */
    fun liveBleTick() {
        if (!scanning) return
        syncClassic()
        if (advertOpen) advertDevices = scanner.bleDevicesSnapshot()
        val ble = scanner.bleSignals().map { it.copy(approved = ApprovedLogic.isApproved(it, approved)) }
        radioFeedback = radioStatusLine()
        if (ble.isEmpty()) return
        val next = OverhaulLogic.dedupe(signals.filter { it.source != Source.BLE } + ble)
        if (OverhaulLogic.materiallyChanged(signals, next)) signals = next
    }
    fun updateScanning(on: Boolean) {
        // v3.7.1: Start scan requests missing radio permissions first —
        // without Nearby devices/location BLE silently returned 0.
        if (on) requestRadioPerms()
        scanning = on; store.scanOn = on
        val intent = Intent(appCtx, ScanService::class.java)
        if (on) { com.example.secmon.core.CrashGuard.guard(appCtx, "scan-fgs", Unit) {
                appCtx.startForegroundService(intent) }; scanner.startBle(); refresh() }
        else { appCtx.stopService(intent); scanner.stopBle() }
        store.log("scan", if (on) "scanning on" else "scanning off")
    }
    fun updateSafeMode(on: Boolean) {
        safeMode = on; store.safeMode = on
        store.log("safe", if (on) "Safe Mode ON" else "Safe Mode off")
    }
    fun approve(id: String) {
        val sig = signals.firstOrNull { it.id == id }
        val before = approved.count
        approved = approved + (sig?.let { ApprovedLogic.approvalFor(it) }
            ?: ApprovedSet(ids = setOf(id)))
        store.approved = approved
        signals = signals.map { it.copy(approved = ApprovedLogic.isApproved(it, approved)) }
        approveFeedback = "✓ Approved ${sig?.label ?: id} — ${approved.count} keys saved" +
            if (approved.count == before) " (already approved)" else ""
        store.log("approved", approveFeedback)
    }
    /** v3.7.1 OSINT: lock a manual label (confidence 100%, never overwritten). */
    fun lockIdentity(sig: Signal, label: String): String {
        identities = IdentityLogic.lockManual(identities, sig, label)
        store.saveIdentities(identities)
        val msg = "Manual label locked: ${label.ifBlank { sig.label }} · ID 100%"
        store.log("osint", "lock ${sig.label} ${IdentityLogic.keyOf(sig)} -> ${label.ifBlank { sig.label }}")
        return msg
    }
    fun approveAllShown(shown: List<Signal>) {
        if (shown.isEmpty()) { approveFeedback = "Nothing shown to approve — Rescan first"; return }
        shown.forEach { approved += ApprovedLogic.approvalFor(it) }
        store.approved = approved
        signals = signals.map { it.copy(approved = ApprovedLogic.isApproved(it, approved)) }
        approveFeedback = "✓ Approved ${shown.size} shown — ${approved.count} keys saved. Hidden OSINT/Home only."
        store.log("approved", approveFeedback)
    }
    fun toggleCandidate(c: MineCandidate) {
        val was = ApprovedLogic.candidateApproved(c, approved)
        approved = if (was) approved - c.approval else approved + c.approval
        store.approved = approved
        signals = signals.map { it.copy(approved = ApprovedLogic.isApproved(it, approved)) }
        mineCandidates = mineCandidates.toList()
        approveFeedback = if (was) "Removed approval: ${c.label} — ${approved.count} keys saved"
            else "✓ Approved ${c.label} — ${approved.count} keys saved. Hidden OSINT/Home only."
        store.log("approved", approveFeedback)
    }
    fun unapprove(id: String) {
        val sig = signals.firstOrNull { it.id == id }
        approved = approved - (sig?.let { ApprovedLogic.approvalFor(it) }
            ?: ApprovedSet(ids = setOf(id)))
        store.approved = approved
        signals = signals.map { it.copy(approved = ApprovedLogic.isApproved(it, approved)) }
        approveFeedback = "Removed approval: ${sig?.label ?: id} — ${approved.count} keys saved"
    }
    /** Identify my network/extenders/gateway/LAN hosts; returns numbered list text. */
    fun identifyMine(): String {
        val conn = scanner.currentConnection()
        mineCandidates = ApprovedLogic.identifyMine(signals, conn)
        if (mineCandidates.isEmpty())
            return "nothing identified — join your Wi-Fi, Start scan + Refresh, then approve mine again"
        return buildString {
            append("My network candidates (connected ${conn.ssid.ifBlank { "?" }} ${conn.bssid}):")
            mineCandidates.forEachIndexed { i, c ->
                append("\n${i + 1}. [${c.kind}] ${c.label} · ${c.detail}")
            }
            append("\napprove mine all  — approve everything above")
            append("\napprove mine 1,3  — approve only those numbers")
            append("\nApproved gear: hidden from OSINT Map + Home attention; STILL in Pentest + Network/LAN.")
        }
    }
    fun approveMine(picks: List<Int>?): String {
        if (mineCandidates.isEmpty()) identifyMine()
        val chosen = if (picks == null) mineCandidates
            else picks.mapNotNull { mineCandidates.getOrNull(it - 1) }
        if (chosen.isEmpty()) { approveFeedback = "Nothing identified — tap Identify mine first"; return "nothing approved — run approve mine first, check numbers" }
        chosen.forEach { approved += it.approval }
        store.approved = approved
        signals = signals.map { it.copy(approved = ApprovedLogic.isApproved(it, approved)) }
        store.log("approved", "approved mine: ${chosen.size} candidates, ${approved.count} keys")
        approveFeedback = "✓ Approved mine: ${chosen.size} items — ${approved.count} keys saved"
        return "approved ${chosen.size} (mine). Hidden from OSINT Map + Home attention; still in Pentest + Network/LAN.\n" +
            ApprovedLogic.describe(approved)
    }
    fun clearApproved(): String {
        approved = ApprovedSet(); store.approved = approved
        signals = signals.map { it.copy(approved = false) }
        store.log("approved", "cleared all approvals")
        return "all approvals cleared — everything shows everywhere again"
    }
    /** One-tap pentest (v1.3): the Run button itself is the own-LAN scope
     *  confirmation — label says so. No separate confirm tap to hunt for. */
    fun runPentest() {
        if (pentestRunning) { pentestPhase = "pentest already running — $pentestPhase"
            toast("Pentest already running"); return }
        pentestScopeConfirmed = true
        pentestRunning = true; pentestPhase = "starting…"; pentestProgress = 0.02
        pentestStartedAt = System.currentTimeMillis()
        pentestScope.launch {
            refresh()
            delay(600)
            val base = withContext(Dispatchers.IO) {
                pentestEngine.run(signals,
                    onPhase = { ph -> pentestScope.launch { pentestPhase = ph } },
                    onProgress = { f -> pentestScope.launch { pentestProgress = f } })
            }
            val apkFindings = withContext(Dispatchers.IO) {
                runCatching { Apk.auditFindings(appCtx) }.getOrDefault(emptyList())
            }
            val merged = base.copy(
                findings = PentestLogic.rank(base.findings + apkFindings),
                phases = base.phases + "APK checks: ${apkFindings.size} findings")
            pentestResult = merged
            pentestProgress = 1.0
            pentestPhase = "done · ${merged.hosts.size} hosts · ${merged.findings.size} findings · " +
                "${(System.currentTimeMillis() - pentestStartedAt) / 1000}s"
            pentestRunning = false
            val summary = "last run: ${merged.hosts.size} hosts, ${merged.findings.size} findings (" +
                Severity.values().joinToString(" ") { sv -> "${sv.label} ${merged.findings.count { it.severity == sv }}" } + ")"
            store.savePentest(PentestLogic.reportMarkdown(merged), summary)
            store.log("pentest", summary + " scope ${merged.scope}")
        }
    }
    fun cancelPentest() { pentestEngine.cancelled = true; pentestPhase = "cancelling…" }
    /** Optional deep scan: nmap in Termux via straight bridge, own /24 only. */
    fun pentestDeepScanCmd(): String {
        val scope = pentestResult?.scope?.substringBefore(" ") ?: "192.168.4.0/24"
        return "nmap -sV --top-ports 100 -T4 $scope"
    }
    fun queueDeepScan(): String {
        val cmd = pentestDeepScanCmd()
        val out = enqueueRemedy(
            "command -v nmap >/dev/null || pkg install -y nmap; $cmd",
            "Deep scan (nmap)")
        store.log("pentest", "deep scan: $out")
        return "$out — when DONE tap Import bridge nmap output"
    }
    fun importBridgeNmap(): String {
        val done = bridge.jobs.lastOrNull { it.state == "done" && it.output.contains("Nmap scan report") }
            ?: return "no finished nmap job yet — queue deep scan, wait, retry"
        val (hosts, findings) = PentestLogic.parseNmap(done.output)
        val cur = pentestResult
        val merged = if (cur == null) PentestResult(System.currentTimeMillis(), "bridge nmap",
            hosts, findings, listOf("bridge nmap imported: ${hosts.size} hosts"))
        else cur.copy(hosts = (cur.hosts + hosts).distinctBy { it.ip },
            findings = PentestLogic.rank(cur.findings + findings),
            phases = cur.phases + "bridge nmap imported: ${hosts.size} hosts, ${findings.size} findings")
        pentestResult = merged
        store.savePentest(PentestLogic.reportMarkdown(merged),
            "last run + bridge: ${merged.hosts.size} hosts, ${merged.findings.size} findings")
        store.log("pentest", "bridge nmap imported ${hosts.size} hosts")
        return "imported ${hosts.size} hosts, ${findings.size} findings"
    }
    // v2.15 helper lifecycle: per-job watcher, ALL feedback surfaces
    // updated (Mesh card included — dead "watching" state fixed),
    // QUEUED->RUNNING->DONE/FAILED/STALE with output tail + timeout.
    var helperFeedback by mutableStateOf("Helper not checked yet — tap Auto-connect")
    private val remedyWatchers = mutableMapOf<String, kotlinx.coroutines.Job>()
    private fun publishJob(m0: String, label: String = "") {
        // v3.7.1 routed feedback: only the owning card updates, so a
        // concurrent auto-repair/mesh job can no longer overwrite the
        // cam-share/hashcat/deck result Cody is waiting on.
        // cam-share token/link never shown unnecessarily in CORE/logs
        val m = if (HelperLogic.feedbackRoute(label) == "deck")
            com.example.secmon.core.CyberdeckLogic
                .normalizeDeckFeedback(CamShareLogic.redact(m0))
            else CamShareLogic.redact(m0)
        actionFeedback = m; remedyFeedback = m; execFeedback = m
        when (HelperLogic.feedbackRoute(label)) {
            "camshare" -> camShareFeedback = m
            "hashcat" -> hashcatFeedback = m
            "deck" -> deckFeedback = m
            "guard" -> { guardFeedback = m; meshFeedback = m }
            "shell" -> shellFeedback = m
            "helper" -> { helperFeedback = m; meshFeedback = m }
            else -> meshFeedback = m
        }
    }
    fun enqueueRemedy(cmd: String, label: String,
                      onDone: ((String, Boolean) -> Unit)? = null): String {
        if (!bridge.running) { bridge.start(); store.bridgeOn = true }
        // v3.7.1 duplicate-tap guard: helper is serial; queueing the
        // same job again buried the first result and made taps look dead.
        val active = bridge.jobs.filter {
            it.state == "queued" || it.state == "running" }
        if (HelperLogic.alreadyRunning(label, active.map { it.label })) {
            val dup = active.first { it.label == label }
            val line = HelperLogic.jobLine(label, dup.id,
                HelperLogic.phase(dup.state, dup.queuedAt, dup.startedAt,
                    System.currentTimeMillis()), dup.exit, dup.output,
                (System.currentTimeMillis() - dup.queuedAt) / 1000) +
                " · already running — not queued twice"
            publishJob(line, label); toast("▶ $label already running…")
            return line
        }
        // v3.9.7: explicit tap = start helper if dead (user-initiated,
        // throttled, no loop; cam/connect manual-only unchanged).
        ensureHelperForJob()
        val job = bridge.enqueue(cmd, label)
        val out = HelperLogic.jobLine(label, job.id, "QUEUED", null, "", 0)
        publishJob(out, label); toast(HelperLogic.toastLine(label, "QUEUED"))
        // v3.9.7 MANUAL ONLY: helper down = honest PENDING, no auto-connect.
        remedyWatchers[job.id]?.cancel()
        remedyWatchers[job.id] = coreScope.launch {
            var lastPhase = ""; var lastLine = ""; var lastPublish = 0L
            while (true) {
                delay(250)  // v3.9.2 pipeline: streamed output shows live
                bridge.sweepStale()
                val j = bridge.jobs.firstOrNull { it.id == job.id } ?: break
                val now = System.currentTimeMillis()
                val cap = HelperLogic.runTimeoutFor(label)
                val phase = HelperLogic.phase(j.state, j.queuedAt, j.startedAt, now, cap,
                    HelperLogic.queueTimeoutFor(label))
                val waited = (now - j.queuedAt) / 1000
                val m = HelperLogic.jobLine(label, j.id, phase, j.exit,
                    j.output, waited, cap) +
                    if (phase == "RUNNING" && (label.startsWith("Cam-share") ||
                        label.startsWith("Cam website")))
                        " · " + CamShareLogic.progressLine(waited) else ""
                // publish on real change (phase/streamed tail), else
                // 5s countdown refresh — no 1s recompose churn
                if (m != lastLine && (phase != lastPhase ||
                        now - lastPublish >= 1000 || HelperLogic.isTerminal(phase))) {
                    publishJob(m, label); lastPhase = phase
                    lastLine = m; lastPublish = now
                } else if (now - lastPublish >= 5000) {
                    publishJob(m, label); lastLine = m; lastPublish = now
                }
                if (HelperLogic.isTerminal(phase)) {
                    store.log("remedy", CamShareLogic.redact(m))
                    remedyWatchers.remove(job.id)
                    if (phase == "DONE") meshCheck(force = true)
                    // v3.9.2 cam auto-repair NEVER copies/toasts ISSUES:
                    // evidence v3.7.4 cam auto-repair copied. Silent
                    // store only; its shell job (core repair) is also
                    // filtered by core-tools v1.2.5 clip-guard.
                    val silentAuto = label == "Cam auto-repair" || label == "Cam repair (manual)"
                    if (!silentAuto) toast(HelperLogic.toastLine(label, phase))
                    if (onDone == null && !silentAuto)
                        copyIssues("core", label, listOf(m),
                            if (phase == "DONE") 0 else 2)
                    else if (silentAuto)
                        lastIssues = IssuesLogic.build("core", label,
                            listOf(m), if (phase == "DONE") 0 else 2)
                    onDone?.invoke(j.output, phase == "DONE")
                    break
                }
            }
        }
        return out
    }
    /** One-tap Auto-connect CORE<->Termux Bridge, no typing: token stays
     *  app-private + one-time pairing file in secmon-bridge (helper
     *  imports to ~/.secmon_token mode 600, deletes pairing file) +
     *  clipboard copy. Heartbeat watched to CONNECTED or honest
     *  PENDING + exact command. Token never displayed. */
    /** Start helper watchdog in Termux via RUN_COMMAND background
     *  service — no typing, no foreground steal. One owner (flock in
     *  helper). False = permission/allow-external-apps not granted yet;
     *  tools install sets allow-external-apps, Android grant is once. */
    fun startTermuxHelper(): Boolean = runCatching {
        val i = Intent("com.termux.RUN_COMMAND").apply {
            setClassName("com.termux", "com.termux.app.RunCommandService")
            putExtra("com.termux.RUN_COMMAND_PATH",
                "/data/data/com.termux/files/usr/bin/bash")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS",
                arrayOf("-lc", HelperLogic.TERMUX_START_CMD))
            putExtra("com.termux.RUN_COMMAND_WORKDIR",
                "/data/data/com.termux/files/home")
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        }
        if (android.os.Build.VERSION.SDK_INT >= 26)
            appCtx.startForegroundService(i) else appCtx.startService(i)
        true
    }.getOrDefault(false)
    private var ensureHelperAt = 0L
    /** Silent one-shot helper start on explicit user tap only. */
    private fun ensureHelperForJob() {
        if (bridge.isHelperAlive()) return
        val nowMs = System.currentTimeMillis()
        if (nowMs - ensureHelperAt < 15_000) return
        ensureHelperAt = nowMs
        if (!bridge.running) { bridge.start(); store.bridgeOn = true }
        runCatching {
            val dir = File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
            dir.mkdirs()
            File(dir, "pairing.txt").writeText(
                HelperLogic.pairingFile(store.token()))
        }
        startTermuxHelper()
        store.log("helper", "ensure-on-tap start sent (was not polling)")
    }
    private var autoConnectAt = 0L
    fun autoConnectBridge(rotate: Boolean = false): String {
        val nowMs = System.currentTimeMillis()
        if (!rotate && nowMs - autoConnectAt < 20_000 &&
            bridge.isHelperAlive(nowMs))
            return helperFeedback
        if (!rotate && nowMs - autoConnectAt < 20_000 && autoConnectAt > 0)
            return "Auto-connect already in flight — waiting heartbeat 47821…"
        autoConnectAt = nowMs
        if (rotate) store.rotateToken()
        if (!bridge.running) { bridge.start(); store.bridgeOn = true }
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
        val wrote = runCatching {
            dir.mkdirs()
            File(dir, "pairing.txt").writeText(
                HelperLogic.pairingFile(store.token()))
            true
        }.getOrDefault(false)
        // v3.9.2: pairing file is the only lane; auto-connect NEVER
        // writes the clipboard (manual Copy token button exists).
        val started = startTermuxHelper()
        val startSeen = bridge.helperLastSeen
        val m = if (wrote) "Auto-connect: pairing written + helper " +
            (if (started) "start sent to Termux (background, no typing) — "
             else "start PENDING (grant Termux RUN_COMMAND / allow-external-apps) — ") +
            "waiting heartbeat 47821…"
            else "PENDING Auto-connect: cannot write pairing file — " +
            "grant storage, or run: " + HelperLogic.INSTALL_CMD
        publishJob(m, "Helper auto-connect"); store.log("helper", "auto-connect rotate=$rotate wrote=$wrote")
        coreScope.launch {
            var waited = 0
            while (waited < 60) {
                delay(1000); waited++
                if ((bridge.helperLastSeen > startSeen ||
                        waited >= 2) && bridge.isHelperAlive()) {
                    publishJob("CONNECTED CORE<->Termux helper · " +
                        bridge.status(), "Helper auto-connect")
                    store.log("helper", "CONNECTED heartbeat ${waited}s")
                    return@launch
                }
            }
            publishJob("PENDING helper not polling after 60s — one command " +
                "in Termux: " + HelperLogic.HELPER_CMD +
                " · doctor: " + HelperLogic.DOCTOR_CMD, "Helper auto-connect")
            toast("⚠ Helper not polling — run: " + HelperLogic.HELPER_CMD)
            store.log("helper", "PENDING no heartbeat 60s")
        }
        return m
    }
    fun copyHelperCommand(): String {
        runCatching {
            val cm = appCtx.getSystemService(
                android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText(
                "helper command", HelperLogic.HELPER_CMD))
        }
        helperFeedback = "Helper command copied — paste in Termux: " +
            HelperLogic.HELPER_CMD
        return helperFeedback
    }
    fun helperDoctor(): String = enqueueRemedy(HelperLogic.DOCTOR_CMD,
        "Helper doctor")
    /** Bridge doctor one-screen: Samsung first/default, verde/TV relay
     *  fallback, per-device CONNECTED/PENDING + clipboard issues. */
    fun bridgeDoctor(): String {
        meshCheck(force = true)
        val lines = HelperLogic.doctorLines(bridge.running,
            bridge.helperLastSeen, System.currentTimeMillis(),
            meshCamTunnel, meshVerdeSsh, meshTvSsh, meshTvAgent,
            aliveOverride = bridge.isHelperAlive())
        helperFeedback = lines.joinToString("\n")
        copyIssues("bridge", "doctor", lines)
        store.log("bridge", helperFeedback)
        return helperFeedback + "\n" + issuesFeedback
    }
    fun bridgeDeviceLines(): List<String> = HelperLogic.deviceLines(
        bridge.running && bridge.isHelperAlive(),
        meshCamTunnel, meshVerdeSsh, meshTvSsh, meshTvAgent)
    /** ADB flag only (v3.3.0): open ADB is reported, never
     *  auto-disabled. It is left running. */
    fun adbFlagLine(name: String): String =
        "⚑ ADB $name flagged open — left running, CORE never auto-disables it"
    /** Executive pipelines (v2.1): every Run shows feedback; Bridge jobs are
     *  queued honestly (helper must poll), never faked as done. */
    fun queuePipe(id: String): String {
        val out = when (id) {
            "rf-assess" -> { refresh(); meshCheck(force = true)
                "RF assess running: scan refresh + mesh check — digest updates on Home/Exec" }
            "pentest-deep" -> queueDeepScan()
            "investigate" -> enqueueRemedy(
                "command -v hub >/dev/null && hub investigate || echo 'hub CLI not installed in Termux — install HUB, then retry'", "Investigate")
            "mesh-verify" -> { meshCheck(force = true)
                "mesh verify running: cam tunnel 127.0.0.1:18788 · verde ssh/web · TV ssh · receiver/proxy/bridge · LAN ADB" }
            "server-push" -> enqueueRemedy(
                "core node status; core cam status", "Server-push status")
            "stream" -> { verdeConnect(); "verde stream connecting via cam tunnel 127.0.0.1:18788 — camera in Verde tab" }
            "report" -> { generateExecutiveReport(); "executive report generated below" }
            "mesh-proxy-start" -> enqueueRemedy(
                "mesh proxy start 2>/dev/null || bash ~/downloads/mesh-upgrade/mesh-upgrade.sh proxy start || echo 'mesh-upgrade not installed — unzip mesh-upgrade-v1.0.0.zip, run install'", "Mesh proxy start")
            "adb-off-verde" -> adbFlagLine("verde")
            "adb-off-tv" -> adbFlagLine("TV")
            "self-adb-proxy" -> selfAdbProxyFix()
            "mesh-upgrade" -> enqueueRemedy(
                "mesh upgrade-all 2>/dev/null || bash ~/downloads/mesh-upgrade/mesh-upgrade.sh upgrade-all || echo 'mesh-upgrade not installed — unzip mesh-upgrade-v1.0.0.zip, run install'", "Mesh upgrade")
            else -> "unknown pipeline: $id"
        }
        execFeedback = out; meshFeedback = out; store.log("exec", "$id: $out"); return out
    }
    /** v3.3.0 one family dispatch; legacy tool ids still resolve
     *  as aliases (no capability lost, duplicate buttons retired). */

    /** v3.7.1 Hashcat lab: queue Termux `caps hashcat` via Bridge,
     *  watched, stored ISSUES (manual copy only). Own hashes/lab only. */
    fun queueHashcat(action: String, hash: String = "", mode: Int = -1,
                     wordlist: String = HashcatLogic.DEFAULT_WORDLIST,
                     mask: String = HashcatLogic.DEFAULT_MASK): String {
        if (action in listOf("wordlist", "mask")) {
            if (!HashcatLogic.hashValid(hash) || mode !in HashcatLogic.ALLOWED_MODES) {
                hashcatFeedback = "PENDING hashcat: paste own lab hash + identified mode first"
                return hashcatFeedback
            }
            if (action == "wordlist" && !HashcatLogic.wordlistValid(wordlist)) {
                hashcatFeedback = "PENDING hashcat: wordlist path invalid"
                return hashcatFeedback
            }
            if (action == "mask" && !HashcatLogic.maskValid(mask)) {
                hashcatFeedback = "PENDING hashcat: mask needs ?l ?u ?d ?s ?a (e.g. ?l?l?l?l?d?d)"
                return hashcatFeedback
            }
        }
        val cmd = HashcatLogic.command(action, hash, mode, wordlist, mask)
        val out = enqueueRemedy(cmd, "Hashcat $action")
        hashcatFeedback = out
        store.log("hashcat", "$action: $out")
        return out
    }
    /** v3.7.1 Cam-share SMS link + dashboard: queue Termux
     *  `cam-share` via Bridge, watched, stored ISSUES (manual copy only) (token
     *  redacted). Widget only, consent-first analytics, Funnel honest. */
    private fun copyCamLink(link: String) {
        runCatching {
            val cm = appCtx.getSystemService(
                android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText(
                "cam-share link", link)) }
    }
    /** Open Messages prefilled (CORE foreground). Returns opened.
     *  CORE cannot send SMS itself — verdict always says tap SEND. */
    fun openCamShareMessages(number: String = camShareNumber): Boolean {
        val link = lastCamShareLink
        if (link != null && (!camShareLinkPublic ||
                !CamShareLogic.isPublicHttpsLink(link))) {
            // v4.0.8: never text a local link, even via Messages again.
            lastCamShareLink = null; camShareLinkReady = false
            camShareLinkPublic = false
            camShareFeedback = "NOT SENT — link was local/not public-verified, " +
                "cleared. Tap Public HTTPS check, then Text link."
            actionFeedback = camShareFeedback; toast(camShareFeedback)
            return false
        }
        if (link == null) {
            camShareFeedback = "PENDING no cam-share link yet — tap Text link or Create link first"
            toast(camShareFeedback); return false
        }
        if (!CamShareLogic.phoneValid(number)) {
            camShareFeedback = "PENDING enter her number first (digits, optional +), then Messages again"
            toast(camShareFeedback); return false
        }
        camShareNumber = number
        val sms = android.content.Intent(
            android.content.Intent.ACTION_SENDTO,
            android.net.Uri.parse("smsto:" + CamShareLogic.phoneDigits(number)))
            .putExtra("sms_body", CamShareLogic.smsBody(link))
            .putExtra(android.content.Intent.EXTRA_TEXT,
                CamShareLogic.smsBody(link))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { appCtx.startActivity(sms); true }
            .getOrDefault(false)
        copyCamLink(link)  // clipboard LAST, fallback if Messages fails
        camShareFeedback = if (opened)
            "TEXT READY — Messages opened prefilled: tap SEND (not sent yet) · link also copied as fallback"
            else "NOT SENT — Messages did not open; link copied — paste into Messages, or tap Share link"
        actionFeedback = camShareFeedback; toast(camShareFeedback)
        lastIssues = IssuesLogic.build("core", "cam-share text",
            listOf(camShareFeedback), if (opened) 0 else 2)
        return opened
    }
    fun copyLastCamShareLink(): String {
        val link = lastCamShareLink
        camShareFeedback = if (link == null)
            "PENDING no cam-share link yet — tap Text link or Create link first"
            else if (!camShareLinkPublic ||
                !CamShareLogic.isPublicHttpsLink(link)) {
                lastCamShareLink = null; camShareLinkReady = false
                camShareLinkPublic = false
                "NOT COPIED — link was local/not public-verified, cleared. " +
                    "Tap Public HTTPS check, then Text link."
            } else { copyCamLink(link)
                "OK PUBLIC-VERIFIED link copied (hidden here) — paste into Messages" }
        actionFeedback = camShareFeedback; toast(camShareFeedback)
        return camShareFeedback
    }
    fun shareLastCamShareLink(): String {
        val link = lastCamShareLink
        if (link != null && (!camShareLinkPublic ||
                !CamShareLogic.isPublicHttpsLink(link))) {
            lastCamShareLink = null; camShareLinkReady = false
            camShareLinkPublic = false
            camShareFeedback = "NOT SENT — link was local/not public-verified, " +
                "cleared. Tap Public HTTPS check, then Text link."
            actionFeedback = camShareFeedback; toast(camShareFeedback)
            return camShareFeedback
        }
        if (link == null) {
            camShareFeedback = "PENDING no cam-share link yet — tap Text link or Create link first"
            toast(camShareFeedback); return camShareFeedback
        }
        val send = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT,
                CamShareLogic.smsBody(link))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val chooser = android.content.Intent.createChooser(send, "Share verde cam link")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { appCtx.startActivity(chooser); true }
            .getOrDefault(false)
        copyCamLink(link)
        camShareFeedback = if (opened)
            "SHARE READY — pick Messages/her contact in the share sheet, then tap SEND · link also copied"
            else "NOT SENT — share sheet did not open; link copied — paste into Messages"
        actionFeedback = camShareFeedback; toast(camShareFeedback)
        lastIssues = IssuesLogic.build("core", "cam-share share",
            listOf(camShareFeedback), if (opened) 0 else 2)
        return camShareFeedback
    }
    /** v3.9.2: Cancel a hung cam-share job — verdict now, not at cap. */
    fun cancelCamShare(): String {
        val job = bridge.jobs.firstOrNull {
            it.label.startsWith("Cam-share") &&
                (it.state == "running" || it.state == "queued") }
        camShareCancelled = true; camShareBusy = false
        camSharePrewarming = false; pendingCamShareText = ""
        camShareFeedback = if (job != null) {
            bridge.cancel(job.id)
            "CANCELLED cam-share ${job.id} — NOT SENT. Tap Text link to retry " +
                "(hard cap ${CamShareLogic.TIMEOUT_SEC}s)."
        } else "CANCELLED — no cam-share job running; NOT SENT."
        actionFeedback = camShareFeedback; toast(camShareFeedback)
        copyIssues("core", "cam-share cancel", listOf(camShareFeedback), 2)
        return camShareFeedback
    }
    /** v3.9.2 auto-heal helper BEFORE cam-share: evidence was helper
     *  not polling (QUEUED 21s/45s stale). Force-restart helper via
     *  RUN_COMMAND + pairing, bypassing the 20s auto-connect throttle,
     *  so the job is picked up in seconds — no manual core bridge repair. */
    fun healHelperForCamShare(): Boolean {
        // v3.9.7 MANUAL ONLY: no auto-heal; report alive, user taps Connect.
        if (!bridge.running) { bridge.start(); store.bridgeOn = true }
        return bridge.isHelperAlive()
    }
    /** v3.9.2 prewarm: opening Verde silently creates+verifies the
     *  public link in background, so Text link is one tap / instant.
     *  Guarded: fresh link or recent prewarm = no job, no pileup. */
    fun prewarmCamShare(): String {
        // v3.9.7 MANUAL ONLY: prewarm loop disabled; Text link is explicit.
        return "prewarm off (manual only)"
    }
    fun queueCamShare(action: String, number: String = "",
                      hours: Int = CamShareLogic.DEFAULT_HOURS,
                      deviceId: String = ""): String {
        // One tap while prewarming: remember number, Messages opens
        // automatically the second the link verdict lands.
        if (camShareBusy && camSharePrewarming && action == "text" &&
            CamShareLogic.phoneValid(number)) {
            pendingCamShareText = CamShareLogic.phoneDigits(number)
            camShareNumber = number
            camShareFeedback = "▶ Link warming — Messages will open " +
                "automatically, then tap SEND"
            toast(camShareFeedback); return camShareFeedback
        }
        if (camShareBusy) {
            camShareFeedback = "▶ Cam-share already running — wait for " +
                "the verdict above the buttons, then tap again (not queued twice)"
            toast(camShareFeedback); return camShareFeedback
        }
        // Instant path: prewarmed public link fresh = Messages NOW,
        // zero queue, zero ssh. This is the normal one-tap flow.
        if (action == "text" && CamShareLogic.phoneValid(number) &&
            camShareLinkPublic && lastCamShareLink != null &&
            System.currentTimeMillis() - camShareLinkAt < 10 * 60_000L) {
            camShareNumber = number
            openCamShareMessages(CamShareLogic.phoneDigits(number))
            camShareFeedback = camShareFeedback + " · prewarmed link, instant"
            actionFeedback = camShareFeedback
            return camShareFeedback
        }
        if (action == "text" && !CamShareLogic.phoneValid(number)) {
            camShareFeedback = "NOT SENT — enter her number first (digits, optional +), then Text link"
            toast(camShareFeedback); return camShareFeedback
        }
        if (action == "revoke-device" && !CamShareLogic.deviceValid(deviceId)) {
            camShareFeedback = "PENDING cam-share: tap Dashboard first, then Revoke on a device row"
            toast(camShareFeedback); return camShareFeedback
        }
        if (number.isNotBlank()) camShareNumber = number
        healHelperForCamShare()
        camShareBusy = true
        camShareFeedback = "▶ Cam-share $action running on verde…"
        actionFeedback = camShareFeedback
        val cmd = CamShareLogic.command(action, number, hours, deviceId)
        val digits = CamShareLogic.phoneDigits(number)
        // v3.7.1: real link arrives ONCE on CAM_SHARE_RESULT (human
        // lines redacted; /s/REDACTED never accepted). CORE foreground
        // opens Messages; Copy/Share/Messages-again fallback kept.
        // Public gate: never text a local/tailnet link. Clipboard:
        // link LAST, ISSUES stored only, never overwriting the link.
        camShareCancelled = false
        val out = enqueueRemedy(cmd, "Cam-share $action") { raw, done ->
            camShareBusy = false; camSharePrewarming = false
            if (camShareCancelled) return@enqueueRemedy
            val link = CamShareLogic.extractLink(raw)
            val pub = CamShareLogic.publicVerified(raw)
            val route = CamShareLogic.publicRoute(raw)
            if (link != null) {
                lastCamShareLink = link; camShareLinkAt =
                    System.currentTimeMillis()
                camShareLinkReady = true; camShareLinkPublic = pub
            }
            if (action == "revoke" || action == "stop") {
                lastCamShareLink = null
                camShareLinkReady = false; camShareLinkPublic = false
            }
            when {
                action == "text" && link != null && pub -> {
                    // done may be false if remote rc!=0 despite a
                    // verified link — link truth wins, still text it.
                    openCamShareMessages(digits)
                    camShareFeedback = camShareFeedback +
                        " · public-verified route=$route"
                    actionFeedback = camShareFeedback
                }
                action == "text" && link != null && !pub -> {
                    lastCamShareLink = null; camShareLinkReady = false
                    camShareLinkPublic = false
                    camShareFeedback = "NOT SENT — public HTTPS not verified (route=$route), " +
                        "link NOT texted/copied: off-LAN viewer could not open it. " +
                        "Tap Public HTTPS check, then Text link again."
                    actionFeedback = camShareFeedback; toast(camShareFeedback)
                    lastIssues = IssuesLogic.build("core", "cam-share text",
                        listOf(camShareFeedback), 2)
                }
                action == "text" && link == null -> {
                    camShareFeedback = "NOT SENT — no link returned from verde. " +
                        "Tap Public HTTPS check; if that fails run core repair, then Text link again."
                    actionFeedback = camShareFeedback; toast(camShareFeedback)
                    copyIssues("core", "cam-share text", listOf(camShareFeedback), 2)
                }
                (action == "create" || action == "auto") && link != null &&
                    pendingCamShareText.isNotBlank() && pub -> {
                    val num = pendingCamShareText; pendingCamShareText = ""
                    openCamShareMessages(num)
                    camShareFeedback = camShareFeedback +
                        " · prewarmed, public-verified route=$route"
                    actionFeedback = camShareFeedback
                }
                (action == "create" || action == "auto") && link != null -> {
                    if (pub) copyCamLink(link) else {
                        lastCamShareLink = null; camShareLinkReady = false
                        camShareLinkPublic = false
                    }
                    camShareFeedback = (if (pub)
                        "OK PUBLIC-VERIFIED route=$route link copied (hidden here) — tap Messages again or Share link to send it"
                        else "NOT COPIED public NOT verified (route=$route) — local link cleared, never text it; Public HTTPS check first") +
                        " · dashboard/revoke in this card"
                    actionFeedback = camShareFeedback; toast(camShareFeedback)
                    lastIssues = IssuesLogic.build("core", "cam-share $action",
                        listOf(camShareFeedback), if (pub) 0 else 2)
                }
                action == "public" -> {
                    camShareFeedback = if (pub)
                        "OK PUBLIC-VERIFIED route=$route — viewer needs no LAN/tailnet. Now tap Text link."
                        else "FAIL public HTTPS not verified (route=$route) — link would NOT open off-LAN. " +
                            CamShareLogic.redact(HelperLogic.outputTail(raw, 2))
                    actionFeedback = camShareFeedback; toast(camShareFeedback)
                    copyIssues("core", "cam-share public", listOf(camShareFeedback),
                        if (pub) 0 else 2)
                }
                action == "dashboard" -> {
                    // Device + attempt stage/reason lines, no token/number.
                    val keep = raw.lineSequence().filter {
                        it.startsWith("CAM-SHARE DASHBOARD") ||
                        it.startsWith("links active") ||
                        it.startsWith("ACCESS ") || it.startsWith("DEVICE ") ||
                        it.startsWith("ATTEMPT ") }.take(30)
                    camShareFeedback = CamShareLogic.redact(
                        keep.joinToString("\n").ifBlank {
                            HelperLogic.jobLine("Cam-share dashboard", "",
                                if (done) "DONE" else "FAILED", null, raw, 0) })
                    copyIssues("core", "cam-share dashboard",
                        listOf(camShareFeedback), if (done) 0 else 2)
                }
                else -> {
                    camShareFeedback = CamShareLogic.redact(
                        HelperLogic.jobLine("Cam-share $action", "",
                            if (done) "DONE" else "FAILED", null, raw, 0))
                    copyIssues("core", "cam-share $action",
                        listOf(camShareFeedback), if (done) 0 else 2)
                }
            }
        }
        if (out.contains("already running")) camShareBusy = false
        camShareFeedback = CamShareLogic.redact(out) +
            if (action == "text") " · creating public link on verde, Messages opens when ready — then tap SEND"
            else " · link/token hidden in CORE (clipboard/Messages only)"
        lastIssues = IssuesLogic.build("core", "cam-share $action",
            listOf(camShareFeedback))
        store.log("cam-share", "$action: queued")
        return camShareFeedback
    }
    /** Cam website button/lane: Bridge allowlist site/public/status
     *  only (CamShareLogic.siteCommand); missing controller returns
     *  honest PENDING naming cam-site-v1.2.2.zip. Feedback lands on
     *  the cam-share card; ISSUES stored only, never clipboard. */
    fun queueCamSite(action: String = "site"): String {
        val cmd = CamShareLogic.siteCommand(action) ?: run {
            val refused = "REFUSED cam-site $action — allowlist: " +
                "cam-site site|public|status"
            camShareFeedback = refused; actionFeedback = refused
            toast(refused); return refused
        }
        healHelperForCamShare()
        camShareFeedback = "▶ Cam website $action running via Bridge…"
        actionFeedback = camShareFeedback
        val out = enqueueRemedy(cmd, "Cam website $action") { raw, done ->
            camShareFeedback = CamShareLogic.redact(
                HelperLogic.jobLine("Cam website $action", "",
                    if (done) "DONE" else "FAILED", null, raw, 0))
            actionFeedback = camShareFeedback; toast(camShareFeedback)
            copyIssues("core", "cam-site $action",
                listOf(camShareFeedback), if (done) 0 else 2)
        }
        camShareFeedback = CamShareLogic.redact(out)
        store.log("cam-site", "$action: queued")
        return camShareFeedback
    }
    fun queueTool(id: String): String {
        val out = when (id) {
            "scan" -> { updateScanning(true); runLive(); runGuardScan() }
            "contain" -> runGuardContain()
            "connect" -> runConnect()
            "push" -> runPush()
            "ftp" -> startFtpCycle(10)
            "bt" -> { classicScan(); packetLoopTick()
                "bt: classic scan + Packet Lab loop (snoop import in Scan>Packet Lab)" }
            "hashcat" -> queueHashcat("status")
            "cam-share" -> queueCamShare("dashboard")
            "cyberdeck" -> queueDeck("status")
            "caps" -> enqueueRemedy(
                com.example.secmon.core.ConsolidatedLogic.command(
                    com.example.secmon.core.ConsolidatedLogic.tool("caps")!!),
                "caps")
            "issues" -> copyLastIssues()
            "doctor" -> bridgeDoctor()
            else -> {
                val t = com.example.secmon.core.ConsolidatedLogic.anyTool(id)
                    ?: return "unknown tool: $id — try: help"
                enqueueRemedy(
                    com.example.secmon.core.ConsolidatedLogic.command(t), t.label)
            }
        }
        execFeedback = out; meshFeedback = out
        store.log("exec", "tool $id: $out"); return out
    }
    /** Label a BLE signal mine (local prefs + approval). Platco = Xbox. */
    fun labelBle(sig: Signal, label: String) {
        val addr = BleDashboardLogic.addressOf(sig).lowercase()
        bleLabels = bleLabels + (addr to label)
        store.bleLabelsRaw = BleDashboardLogic.encodeLabels(bleLabels)
        approve(sig.id)
        bleFeedback = "✓ Labelled $label ($addr) — mine, hidden OSINT/Home only"
        store.log("ble-dash", bleFeedback)
    }
    fun labelPlatcoXbox() {
        val sig = signals.firstOrNull { it.source == Source.BLE &&
            BleDashboardLogic.isPlatco(it.label, it.detail) }
        if (sig == null) { bleFeedback = "PENDING Platco PR1 not seen — Start scan near controller, Refresh"; return }
        labelBle(sig, BleDashboardLogic.PLATCO_LABEL)
    }

    /** Platco PR1 confirm probe (v3.7.1, explicit tap): read-only GATT
     *  Device Info manufacturer/model/PnP + Battery + HID report-map.
     *  No write/bond/notifications; pairing Settings-only on Cody tap.
     *  Advert HID alone never confirms Xbox. Clipboard ISSUES after. */
    fun probePlatco(): String {
        if (platcoProbeBusy) return "Platco probe already running (read-only GATT)…"
        val sig = signals.firstOrNull { it.source == Source.BLE &&
            BleDashboardLogic.isPlatco(it.label, it.detail) }
        if (sig == null) {
            platcoProbeFeedback = "PENDING Platco PR1 not seen — controller on/nearby, " +
                "Start scan, Refresh, then Probe Platco"
            bleFeedback = platcoProbeFeedback
            copyIssues("core", "platco probe", listOf(platcoProbeFeedback), 2)
            return platcoProbeFeedback
        }
        if (android.os.Build.VERSION.SDK_INT >= 31)
            requestPerms(listOf(android.Manifest.permission.BLUETOOTH_CONNECT))
        val addr = BleDashboardLogic.addressOf(sig)
        platcoProbeBusy = true
        platcoProbeFeedback = "Platco probe connecting read-only GATT to $addr " +
            "(no pair/write/notifications)…"
        bleFeedback = platcoProbeFeedback
        scanner.probePlatco(addr,
            onProgress = { msg -> coreScope.launch {
                platcoProbeFeedback = msg; bleFeedback = msg } },
            onDone = { result -> coreScope.launch {
                platcoProbeBusy = false
                val lines = PlatcoProbeLogic.lines(result)
                val verdict = PlatcoProbeLogic.score(result)
                platcoProbeFeedback = lines.joinToString("\n")
                store.platcoProbeRaw = platcoProbeFeedback
                if (verdict.xboxConfirmed) labelBle(sig, BleDashboardLogic.PLATCO_LABEL)
                bleFeedback = verdict.line() + " · " + verdict.nextStep
                store.log("platco-probe", verdict.line())
                copyIssues("core", "platco probe", lines,
                    if (result.gattOk) 0 else 2)
            } })
        return platcoProbeFeedback
    }
    /** Pair own controller via Android's own Bluetooth Settings UI only.
     *  Sandbox: CORE never bonds/connects/writes itself. */
    fun pairInSettings() {
        labelPlatcoXbox()
        bleFeedback += " · opening Bluetooth Settings — tap Platco PR1 > Pair"
        runCatching { appCtx.startActivity(Intent(
            android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { bleFeedback = "PENDING open Settings > Connected devices > Bluetooth > Platco PR1 > Pair" }
        store.log("ble-dash", "pair via Settings UI")
    }
    /** Powerful own-beacon broadcast test: HIGH tx, low-latency advert,
     *  30s hard auto-off. Own CORE-SAMSUNG UUID only, non-connectable,
     *  never spoof/clone/replay another device. */
    fun beaconTest(): String {
        beaconTestJob?.cancel()
        if (scanner.beacon.on) scanner.beacon.stop()
        val started = scanner.beacon.start(highPower = true)
        beaconOn = scanner.beacon.on
        if (!beaconOn) { bleFeedback = started; tagFeedback = started; return started }
        beaconTestLeft = BleDashboardLogic.BEACON_TEST_SECONDS
        bleFeedback = BleDashboardLogic.beaconTestLine("HIGH tx broadcasting", beaconTestLeft) +
            " · verify on TV/verde scan or hub tags"
        tagFeedback = bleFeedback; store.log("beacon-test", bleFeedback)
        beaconTestJob = coreScope.launch {
            while (beaconTestLeft > 0) { delay(1000); beaconTestLeft--
                if (beaconTestLeft > 0) bleFeedback =
                    BleDashboardLogic.beaconTestLine("HIGH tx broadcasting", beaconTestLeft) }
            scanner.beacon.stop(); beaconOn = false
            bleFeedback = "beacon test DONE — auto-off ✓ own CORE-SAMSUNG only; check TV/verde/hub tags saw it"
            tagFeedback = bleFeedback; store.log("beacon-test", bleFeedback)
        }
        return bleFeedback
    }
    fun beaconTestStop() {
        beaconTestJob?.cancel(); beaconTestLeft = 0
        scanner.beacon.stop(); beaconOn = false
        bleFeedback = "beacon test stopped — beacon OFF"; tagFeedback = bleFeedback
    }
    fun syncClassic() {
        classicDevices = scanner.classicDevices()
        classicDiag = scanner.classicDiag
        classicDiscovering = scanner.classicDiscovering
    }
    /** Classic inquiry for headphones/speakers (never BLE-advertise). */
    fun classicScan(): String {
        scanner.startClassicDiscovery(force = true); syncClassic()
        bleFeedback = "classic discovery: $classicDiag · bonded audio shows instantly, " +
            "inquiry finds the rest in ~12s — headphones must be on/pairing-mode if never bonded"
        store.log("bt-classic", bleFeedback); return bleFeedback
    }
    /** v4.0.6 Advert debugger (manual tap): starts BLE scan if off,
     *  opens live tap-row inspector. No auto loops. */
    fun btDebug(): String {
        if (!scanning) updateScanning(true)
        advertOpen = true
        advertDevices = scanner.bleDevicesSnapshot()
        btDebugText = scanner.bleDebugText()
        bleFeedback = com.example.secmon.core.AdvertDebugLogic.header(advertDevices, scanning)
        store.log("bt-debug", bleFeedback)
        return bleFeedback
    }
    fun advertRefresh() {
        advertDevices = scanner.bleDevicesSnapshot()
        btDebugText = scanner.bleDebugText()
    }
    /** v4.0.6 explicit row open/close (AppState-owned, tap-proof). */
    fun toggleAdvert(address: String) {
        advertSel = if (advertSel == address) null else address
        if (advertSel != null) advertRefresh()
    }
    /** v4.0.6 GATT explorer for any advert row: explicit tap,
     *  read-only, no write/bond/notifications. */
    fun gattExplore(address: String): String {
        if (gattBusy) return "GATT explore already running — wait for DONE/PENDING"
        if (android.os.Build.VERSION.SDK_INT >= 31)
            requestPerms(listOf(android.Manifest.permission.BLUETOOTH_CONNECT))
        gattBusy = true
        gattText = "GATT explore $address connecting read-only…"
        btDevFeedback = gattText
        scanner.gattExplore(address,
            onProgress = { msg -> coreScope.launch {
                btDevFeedback = msg } },
            onDone = { text -> coreScope.launch {
                gattBusy = false; gattText = text
                btDevFeedback = text.lineSequence().lastOrNull() ?: text
                store.log("bt-gatt", btDevFeedback)
            } })
        return gattText
    }
    /** v4.0.6 advert builder broadcast: own CORE- label, 30s hard
     *  auto-off, verify on verde/TV/second scan. Manual tap only. */
    fun advertBroadcast(presetId: String, rawLabel: String): String {
        if (!com.example.secmon.core.AdvertBuilderLogic.fits(presetId, rawLabel)) {
            btDevFeedback = "PENDING advert over 31B budget — shorten label, tap Broadcast again"
            return btDevFeedback }
        if (android.os.Build.VERSION.SDK_INT >= 31)
            requestPerms(listOf(android.Manifest.permission.BLUETOOTH_ADVERTISE))
        btDevJob?.cancel()
        val started = scanner.beacon.startCustom(presetId, rawLabel)
        beaconOn = scanner.beacon.on
        btDevFeedback = started +
            if (beaconOn) " · auto-off 30s · verify: verde/TV scan or second phone sees " +
                com.example.secmon.core.AdvertBuilderLogic.cleanLabel(rawLabel)
            else ""
        store.log("bt-advert-builder", btDevFeedback)
        if (beaconOn) btDevJob = coreScope.launch {
            delay(30_000)
            scanner.beacon.stop(); beaconOn = false
            btDevFeedback = "advert broadcast DONE — auto-off ✓ own CORE- label only"
        }
        return btDevFeedback
    }
    fun advertBroadcastStop(): String {
        btDevJob?.cancel()
        btDevFeedback = scanner.beacon.stop() + " — advert OFF"
        beaconOn = false
        return btDevFeedback
    }
    fun toggleBeacon() {
        tagFeedback = if (scanner.beacon.on) scanner.beacon.stop() else scanner.beacon.start()
        beaconOn = scanner.beacon.on; store.log("beacon", tagFeedback)
    }
    fun tagScan() { scanner.startBle(); refresh()
        tagFeedback = "tag sniff running — BLE tags classify in Digest (TAG rows), hub tags for fusion" }
    fun onNfcTag(uidHex: String, techs: List<String>, detail: String = "") {
        val text = "${TagLogic.nfcKind(techs)} uid=${TagLogic.maskUid(uidHex)} techs=${techs.size}" +
            if (detail.isNotBlank()) " · $detail" else ""
        scanner.nfcTagText = text; nfcTagText = text
        tagFeedback = "NFC tag read: $text"; radioFeedback = tagFeedback
        store.log("nfc", text)
        copyIssues("core", "nfc tag", listOf(tagFeedback, radioStatusLine()))
    }
    /** v3.7.1 radio diagnostics line (BLE + NFC), Digest card + Exec. */
    fun radioStatusLine(): String {
        val missing = scanner.missingRadioPerms()
        val ble = BleFixLogic.statusLine(scanner.btOn(), missing, scanner.locOn(),
            scanner.bleDeviceCount(), scanner.bleAdverts, scanner.bleDiag)
        val (present, on) = scanner.nfcPresentOn()
        val nfc = NfcLogic.statusLine(present, on, nfcTagText, nfcWritePending)
        return "$ble\n$nfc"
    }
    fun requestRadioPerms() {
        val missing = scanner.missingRadioPerms()
        if (missing.isEmpty()) return
        val perms = missing.map {
            when (it) {
                "BLUETOOTH_SCAN" -> android.Manifest.permission.BLUETOOTH_SCAN
                "BLUETOOTH_CONNECT" -> android.Manifest.permission.BLUETOOTH_CONNECT
                else -> android.Manifest.permission.ACCESS_FINE_LOCATION
            }
        }
        if (android.os.Build.VERSION.SDK_INT < 31)
            requestPerms(listOf(android.Manifest.permission.ACCESS_FINE_LOCATION))
        else requestPerms(perms)
    }
    /** Fix BLE remedy button: grant perms / BT settings / location
     *  settings / safe boost rescan — whichever the diagnosis says. */
    fun fixBle(): String {
        val missing = scanner.missingRadioPerms()
        val remedy = BleFixLogic.remedy(scanner.btOn(), missing, scanner.locOn())
        radioFeedback = when (remedy) {
            "open-bluetooth-settings" -> {
                runCatching { appCtx.startActivity(Intent(
                    android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                "BLE OFF — Bluetooth settings opened: turn Bluetooth ON, return, Start scan"
            }
            "request-permissions" -> {
                requestRadioPerms()
                "BLE BLOCKED — requesting ${missing.joinToString(", ")}: tap Allow, scan restarts itself"
            }
            "open-location-settings" -> {
                runCatching { appCtx.startActivity(Intent(
                    android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                "Location OFF — Samsung may hide BLE/Wi-Fi results: turn Location ON, return, Refresh"
            }
            else -> boostBle()
        }
        bleFeedback = radioFeedback; tagFeedback = radioFeedback
        store.log("ble-fix", radioFeedback)
        copyIssues("core", "ble fix", listOf(radioFeedback, radioStatusLine()),
            if (remedy == "boost-rescan") 0 else 2)
        return radioFeedback
    }
    /** Boost: one safe restart (throttle-guarded) + classic inquiry. */
    fun boostBle(): String {
        if (!scanning) updateScanning(true)
        scanner.startBle(forceRestart = true)
        scanner.startClassicDiscovery(force = true); syncClassic()
        refresh()
        radioFeedback = "BLE boost — continuous low-latency scan + classic inquiry · " +
            scanner.bleDiag + " · keep scan on 10s near devices"
        bleFeedback = radioFeedback
        copyIssues("core", "ble boost", listOf(radioFeedback, radioStatusLine()))
        return radioFeedback
    }
    fun nfcSettings(): String {
        val (present, on) = scanner.nfcPresentOn()
        radioFeedback = if (!present)
            "NFC not present on this device — no tag reads possible"
        else {
            runCatching { appCtx.startActivity(Intent(
                android.provider.Settings.ACTION_NFC_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            if (on) "NFC already ON — reader live in CORE foreground, tap tag to back of phone"
            else "NFC OFF — NFC settings opened: turn NFC ON, return to CORE, tap tag"
        }
        tagFeedback = radioFeedback
        copyIssues("core", "nfc settings", listOf(radioFeedback, radioStatusLine()),
            if (present && on) 0 else 2)
        return radioFeedback
    }
    /** Arm own-tag NDEF write; next tap writes, then read-back. */
    fun armNfcWrite(text: String): String {
        val t = text.trim().ifBlank { "CORE" }.take(120)
        val (present, on) = scanner.nfcPresentOn()
        radioFeedback = when {
            !present -> "NFC WRITE FAILED — NFC not present on this device"
            !on -> "NFC WRITE PENDING — NFC off: tap NFC settings, turn on, arm again"
            else -> { nfcWritePending = t
                "NFC WRITE ARMED — tap your own writable tag to write: $t" }
        }
        tagFeedback = radioFeedback
        copyIssues("core", "nfc write arm", listOf(radioFeedback),
            if (nfcWritePending.isNotBlank()) 0 else 2)
        return radioFeedback
    }
    fun onNfcWriteResult(ok: Boolean, detail: String) {
        if (ok) nfcWritePending = ""
        radioFeedback = NfcLogic.writeVerdict(ok, detail)
        tagFeedback = radioFeedback; store.log("nfc-write", radioFeedback)
        copyIssues("core", "nfc write", listOf(radioFeedback, radioStatusLine()),
            if (ok) 0 else 2)
    }
    fun generateExecutiveReport(): String {
        val crit = pentestResult?.findings?.count { it.severity == Severity.CRITICAL } ?: 0
        val high = pentestResult?.findings?.count { it.severity == Severity.HIGH } ?: 0
        val strong = signals.count { !it.approved && (it.rssi ?: -999) > -60 }
        val posture = ExecutiveLogic.posture(verdeState.phase == "LIVE", meshVerdeAdb,
            meshTvAdb, bridge.running, scanning, crit, high, strong)
        val rows = HubDigest.rows(signals, verdeState.phase == "LIVE", meshVerdeAdb,
            meshTvAdb, bridge.running, wanIp)
        val ts = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date())
        execReport = ExecutiveLogic.report(ts, posture,
            HubDigest.verdict(rows) + " · " + HubDigest.summaryLine(signals, rows),
            store.pentestSummary(),
            ExecutiveLogic.nodes(verdeState.phase, verdeState.base, meshVerdeAdb,
                meshTvAdb, bridge.running, wanIp),
            pentestResult?.scope ?: "192.168.4.0/24 + tailnet (own devices)")
        store.saveExecReport(execReport)
        execFeedback = "Executive report generated: posture ${posture.score}/100 (${posture.grade})"
        store.log("exec", execFeedback)
        return execReport
    }
    fun runConsole(raw: String): String {
        // v4.0.11: bare commands; leading `core ` optional alias.
        val cmd = com.example.secmon.core.ConsolidatedLogic.normalizeExec(raw)
        val out = when {
            cmd == "core" || cmd == "help core" ->
                com.example.secmon.core.ConsolidatedLogic.describe() +
                "\nold commands still work as aliases (help lists them)"
            cmd == "scan" -> queueTool("scan")
            cmd == "enum" || cmd == "enumerate" || cmd == "enumeration" ->
                scanner.enumerationReport("all").take(6000)
            cmd.startsWith("enum ") ->
                scanner.enumerationReport(cmd.removePrefix("enum ").trim()).take(6000)
            cmd.startsWith("enumerate ") ->
                scanner.enumerationReport(cmd.removePrefix("enumerate ").trim()).take(6000)
            cmd == "contain" -> queueTool("contain")
            cmd == "connect" -> queueTool("connect")
            cmd == "push" -> queueTool("push")
            cmd == "ftp" -> queueTool("ftp")
            cmd == "bt" -> queueTool("bt")
            cmd.startsWith("bt ") -> when (cmd.removePrefix("bt ").trim()) {
                "classic", "scan" -> classicScan()
                "probe" -> probePlatco()
                "debug" -> btDebug().take(1800)
                "export" -> scanner.classicExportJson().take(1200)
                "packetlab", "snoop", "loop" -> { packetLoopTick()
                    PacketLabLogic.summary(packetEvents) }
                else -> "usage: bt [classic|scan|debug|export|packetlab|probe]"
            }
            cmd == "hashcat" -> queueHashcat("status")
            cmd.startsWith("hashcat ") ->
                runConsole("caps hashcat " + cmd.removePrefix("hashcat ").trim())
            cmd == "caps" -> queueTool("caps")
            cmd == "issues" -> copyLastIssues()
            cmd == "doctor" -> bridgeDoctor()
            cmd == "ops audit" ||
                cmd == "audit ops" -> {
                val open = ProArchLogic.DESIRED.associate { d ->
                    d.name to (meshVerdeSsh == true || d.name == "samsung-bridge" && bridge.running) }
                OpsAuditLogic.report(open, bridge.isHelperAlive(),
                    com.example.secmon.core.CrashGuard.lastCrash(appCtx)) +
                    "\n" + enqueueRemedy("core pro audit", "Ops audit")
            }
            cmd == "crash" || cmd == "crash log" ->
                com.example.secmon.core.CrashGuard.lastCrash(appCtx)
                    .ifBlank { "OK no crash logged (crash.log empty)" }
            cmd == "pro" || cmd == "arch" ->
                ProArchLogic.summary()
            cmd.startsWith("pro ") -> {
                val arg = cmd.removePrefix("pro ").trim()
                val shell = ProArchLogic.shellCommand(arg)
                if (shell == null)
                    "REFUSED pro $arg — allowlist: " +
                        ProArchLogic.COMMANDS.joinToString(" · ")
                else enqueueRemedy(shell, "Pro $arg")
            }
            cmd == "cam" -> runCam()
            cmd == "cam-share" || cmd == "share" ->
                queueCamShare("dashboard")
            cmd == "cam-share auto" -> queueCamShare("auto")
            cmd == "cam-share create" -> queueCamShare("create")
            cmd.startsWith("cam-share text ") ->
                queueCamShare("text", cmd.removePrefix("cam-share text ").trim())
            cmd == "cam-share status" -> queueCamShare("status")
            cmd == "cam-share dashboard" -> queueCamShare("dashboard")
            cmd == "cam-share public" -> queueCamShare("public")
            cmd == "cam-share revoke" -> queueCamShare("revoke")
            cmd.startsWith("cam-share revoke-device ") ->
                queueCamShare("revoke-device", deviceId =
                    cmd.removePrefix("cam-share revoke-device ").trim())
            cmd == "cam-share log" -> queueCamShare("log")
            cmd == "cam-share stop" -> queueCamShare("stop")
            cmd == "cam-site" || cmd == "cam website" -> queueCamSite("site")
            cmd == "cam-site site" -> queueCamSite("site")
            cmd == "cam-site public" -> queueCamSite("public")
            cmd == "cam-site status" -> queueCamSite("status")
            cmd.startsWith("cam-site ") ->
                "REFUSED $cmd — allowlist: cam-site site|public|status"
            cmd == "float" || cmd == "cam float" ->
                com.example.secmon.core.FloatCam.start(appCtx)
            cmd == "float stop" || cmd == "cam float stop" ->
                com.example.secmon.core.FloatCam.stop(appCtx)
            cmd == "status float" || cmd == "float status" ->
                com.example.secmon.core.StatusFloat.start(appCtx)
            cmd == "status float stop" || cmd == "float status stop" ->
                com.example.secmon.core.StatusFloat.stop(appCtx)
            cmd == "setup" -> { showSetup = true; "opening setup wizard" }
            cmd == "layout reset" -> { resetLayout(); "layout reset to defaults (undo in Home)" }
            cmd == "approve mine" || cmd == "identify mine" -> { refresh(); identifyMine() }
            cmd == "approve mine all" -> approveMine(null)
            cmd.startsWith("approve mine ") -> approveMine(
                cmd.removePrefix("approve mine ").split(",").mapNotNull { it.trim().toIntOrNull() })
            cmd == "approved list" -> ApprovedLogic.describe(approved)
            cmd == "approved clear" -> clearApproved()
            cmd == "ble scan" || cmd == "ble export" -> { scanner.startBle()
                "BLE scan running - wait ~8s, then ble export (JSON for HUB dashboard). " +
                scanner.bleExportJson(0).take(900) }
            cmd == "rf" || cmd == "rf diag" || cmd == "rf status" -> scanner.rfSnapshotJson(0, "rf_status").take(1800)
            cmd == "rf live" -> { scanner.startBle(); "RF live via Bridge: HUB hub rf 30  (BLE/Wi-Fi/cell/NFC JSON lines). Diag: " + scanner.rfDiagnosticsJson().take(900) }
            cmd == "tag scan" || cmd == "tags" -> { tagScan(); tagFeedback }
            cmd == "tag export" || cmd == "tag status" -> scanner.tagExportJson(0).take(1200)
            cmd == "beacon on" -> { if (!scanner.beacon.on) toggleBeacon(); tagFeedback }
            cmd == "beacon off" -> { if (scanner.beacon.on) toggleBeacon(); tagFeedback }
            cmd == "beacon status" -> TagLogic.beaconJson(scanner.beacon.on, scanner.beacon.status)
            cmd == "beacon test" -> beaconTest()
            cmd == "ble dash" || cmd == "ble dashboard" ->
                BleDashboardLogic.summary(BleDashboardLogic.rows(signals, bleLabels), beaconOn) +
                "\n" + BleDashboardLogic.SANDBOX_RULES.joinToString("\n") { "sandbox: $it" }
            cmd == "bt classic" || cmd == "classic scan" || cmd == "bt scan" -> classicScan()
            cmd == "bt debug" || cmd == "ble debug" || cmd == "nrf" -> btDebug().take(1800)
            cmd == "bt export" -> scanner.classicExportJson().take(1200)
            cmd == "platco probe" || cmd == "probe platco" ||
                cmd == "bt probe" || cmd == "controller probe" -> probePlatco()
            cmd == "deck" || cmd == "cyberdeck" ||
                cmd == "deck status" ->
                queueDeck("status")
            cmd == "deck metadata" || cmd == "deck snapshot" ->
                deckMetadataSnapshot()
            cmd == "deck vpn" || cmd == "deck workaround" ->
                com.example.secmon.core.CyberdeckLogic.VPN_GUIDE
            cmd.startsWith("deck capture") ->
                queueDeck("capture", cmd.removePrefix("deck capture").trim())
            cmd.startsWith("deck nmap") -> queueDeckNmap(
                cmd.removePrefix("deck nmap").trim()
                    .ifBlank { "services" }, "192.168.4.0/24")
            cmd == "deck install" -> queueDeck("install")
            cmd == "deck hashcat" -> queueHashcat("status")
            cmd == "deck summary" ->
                com.example.secmon.core.CyberdeckLogic.deckSummary(
                    packetEvents.size,
                    ShellWatchLogic.summary(shellFlags, shellScanned),
                    HashcatLogic.summary())
            cmd == "packetlab" || cmd == "packetlab status" ->
                PacketLabLogic.summary(packetEvents) + "\n" + PacketLabLogic.cveVerdict(packetEvents)
            cmd == "packetlab loop" -> { packetPaused = false; packetLoopTick()
                "packet loop ON (2s live fold-in; snoop import is primary) · " +
                PacketLabLogic.summary(packetEvents) }
            cmd == "packetlab pause" -> { packetPaused = true; "packet loop PAUSED" }
            cmd == "packetlab export" -> packetExport()
            cmd == "packetlab clear" -> { packetClear(); packetFeedback }
            cmd == "nfc tag" -> nfcTagText.ifBlank { "no NFC tag tapped yet — CORE foreground, tap tag to phone" }
            cmd == "ble fix" || cmd == "fix ble" -> fixBle()
            cmd == "ble boost" || cmd == "ble rescan" -> boostBle()
            cmd == "ble status" || cmd == "radio status" -> radioStatusLine()
            cmd == "nfc status" -> radioStatusLine()
            cmd == "nfc settings" -> nfcSettings()
            cmd.startsWith("nfc write") -> armNfcWrite(cmd.removePrefix("nfc write").trim())
            cmd == "nfc clear" -> { nfcWritePending = ""; "NFC write disarmed — reader mode read-only" }
            cmd == "pentest" -> { panel = "pentest"; "opening Pentest — one tap: Run my-LAN pentest" }
            cmd == "exec report" || cmd == "report" -> generateExecutiveReport().take(1800)
            cmd == "conn status" -> ExecutiveLogic.nodes(verdeState.phase, verdeState.base,
                meshVerdeAdb, meshTvAdb, bridge.running, wanIp)
                .joinToString("\n") { "${it.label} [${it.role}] ${it.endpoint} — ${it.state}" }
            cmd.startsWith("pipe ") -> queuePipe(cmd.removePrefix("pipe ").trim())
            cmd == "gate open" || cmd == "gate close" ->
                "gate/shield removed (mesh upgrade) — mesh is always on, tailnet-only proxy. Try: mesh check"
            cmd == "mesh proxy start" -> queuePipe("mesh-proxy-start")
            cmd == "fix proxy" || cmd == "self adb" -> selfAdbProxyFix()
            cmd == "ftp scan" || cmd == "ftp lan" -> { panel = "pentest"; runFtpScan() }
            cmd.startsWith("ftp host ") -> runFtpHost(cmd.removePrefix("ftp host "))
            cmd == "ftp cycle" -> startFtpCycle()
            cmd.startsWith("ftp cycle ") -> {
                val arg = cmd.removePrefix("ftp cycle ").trim()
                when {
                    arg == "stop" -> stopFtpCycle()
                    arg == "pause" || arg == "resume" -> pauseFtpCycle()
                    arg.toIntOrNull() != null -> startFtpCycle(arg.toInt())
                    else -> "usage: ftp cycle [5|10|30|60] · ftp cycle pause|resume|stop"
                }
            }
            cmd == "ftp export" -> ftpExport()
            cmd == "ftp status" -> FtpLogic.summary(ftpRows) + "\n" +
                ftpRows.joinToString("\n") { it.digest() }
            cmd == "mesh-guard" || cmd == "mesh-guard status" ||
                cmd == "mesh-guard scan" -> runGuardScan()
            cmd == "mesh-guard contain" -> runGuardContain()
            cmd == "mesh-guard verify" -> MeshGuardLogic.summary(guardRows) + "\n" +
                guardRows.joinToString("\n") { it.detail() } + "\n" +
                MeshGuardLogic.ROUTER_CHECKLIST
            cmd == "live" || cmd == "verde-live" || cmd == "live status" -> runLive()
            cmd == "verde-optimize" || cmd == "live optimize" -> runVerdeOptimize()
            cmd == "shellwatch" || cmd == "shellwatch status" ||
                cmd == "shellwatch scan" -> runShellScan()
            cmd == "shellwatch contain" -> runShellContain()
            cmd.startsWith("shellwatch watch") -> enqueueRemedy(
                "export PATH=\"\$HOME/bin:\$PATH\"; command -v shellwatch >/dev/null 2>&1 && shellwatch watch 30 || { echo 'PENDING shellwatch not installed — download shellwatch-v1.0.1.zip, unzip to ~/downloads, run install.sh, retry'; exit 3; }",
                "Shellwatch watch")
            cmd == "shellwatch verify" ->
                ShellWatchLogic.summary(shellFlags, shellScanned) + "\n" +
                shellFlags.joinToString("\n") { it.detail() } + "\n" +
                ShellWatchLogic.CHECKLIST
            cmd == "caps doctor" || cmd == "caps status" -> queueTool("caps-doctor")
            cmd == "caps go" || cmd == "go" -> queueTool("caps-go")
            cmd == "caps node" || cmd == "node" -> queueTool("caps-node")
            cmd == "caps docker" || cmd == "docker" -> queueTool("caps-docker")
            cmd == "caps verde" || cmd == "verde host" -> queueTool("caps-verde")
            cmd == "caps docker-alt" || cmd == "docker alt" -> queueTool("caps-docker-alt")
            cmd == "caps hashcat" || cmd == "caps hashcat status" -> queueHashcat("status")
            cmd == "caps hashcat install" -> queueHashcat("install")
            cmd == "caps hashcat benchmark" || cmd == "caps hashcat bench" -> queueHashcat("benchmark")
            cmd == "caps hashcat test" -> queueHashcat("test")
            cmd == "caps hashcat verde" -> queueHashcat("verde")
            cmd == "caps hashcat verde-test" -> queueHashcat("verde-test")
            cmd.startsWith("caps hashcat identify ") ->
                HashcatLogic.describe(cmd.removePrefix("caps hashcat identify ").trim())
            cmd == "caps install" -> enqueueRemedy("command -v caps >/dev/null 2>&1 && caps install || echo 'PENDING caps not installed - download toolchain-capabilities-v1.0.1.zip, unzip to ~/downloads, run install.sh'", "Caps install")
            cmd == "tools" -> com.example.secmon.core.ConsolidatedLogic.describe()
            cmd.startsWith("tool ") -> queueTool(cmd.removePrefix("tool ").trim())
            cmd == "mesh upgrade" -> queuePipe("mesh-upgrade")
            cmd.startsWith("scope ") -> ScopeGuard.verdict(cmd.removePrefix("scope ").trim())
            cmd == "digest" || cmd == "status" -> HubDigest.summaryLine(signals,
                HubDigest.rows(signals, verdeState.phase == "LIVE", meshVerdeAdb, meshTvAdb,
                    bridge.running, wanIp))
            cmd == "verde" || cmd == "verde connect" -> { verdeConnect(); "verde cam connecting via tunnel 127.0.0.1:18788 (Tailscale SSH :8022)…" }
            cmd == "ports" ->
                com.example.secmon.core.Ports.mapLine() + "\n" +
                com.example.secmon.core.Ports.CAM_ROUTE
            cmd == "verde check" -> { verdeCheckNode(); "CHECK NODE sent (/health + /status)" }
            cmd == "verde restart" -> verdeRestartNode()
            cmd == "mesh" || cmd == "mesh check" -> { meshCheck(force = true);
                "mesh check running: cam tunnel · verde ssh/web · TV ssh · receiver/proxy/bridge · LAN ADB" }
            cmd == "help" -> "scan|contain|connect|push|ftp|bt|caps|issues|doctor (core prefix optional) · ports · cam · aliases: exec report · conn status · pipe <id> · mesh check|proxy start|upgrade · scope <host> · digest · status · verde connect|check|restart · mesh check · approve mine · approve mine all · approved list · approved clear · setup · layout reset · pentest · ble scan · ble export · tag scan · tag export · beacon on|off|status · bt classic|debug|export · platco probe · packetlab status|loop|pause|export|clear · deck status|metadata|vpn|capture [sec]|nmap discover|services|udp|os|hashcat|install|summary · mesh-guard status|scan|contain|verify · live · verde-live · verde-optimize · shellwatch status|scan|watch|contain|verify · caps doctor|go|node|docker|docker-alt|verde|install|hashcat status|install|benchmark|test|verde|identify <hash> · cam-share auto|create|text <number>|status|dashboard|public|revoke|revoke-device <id>|log|stop · cam-site site|public|status · ftp scan|host <ip>|cycle [sec]|cycle stop|export · nfc tag · nfc status · nfc write <text> · ble fix · ble boost · ble status · rf · rf diag · rf live · pro doctor|reconcile|acl|ssh|metrics|bind|secrets|deploy list|snapshot|rollback|backup · bridge status|doctor|connect|proof|metrics · helper doctor · issues · shell run <cmd> · shell cancel · shell ping · token rotate · scan status · net status · lan list · help\nRUN button or keyboard Send submits · tap chip runs it · ↑Prev/↓Next history · long-press any output/finding/report text to highlight + copy; Copy buttons throughout"
            cmd == "bridge status" || cmd == "bridge doctor" ->
                bridgeDoctor()
            cmd == "bridge proof" -> {
                val (job, nonce) = bridge.enqueueProof()
                "Bridge proof queued ${job.id} — helper must echo nonce " +
                "$nonce via a real job; verdict on job card / bridge status"
            }
            cmd == "bridge metrics" -> bridge.metrics()
            cmd == "bridge connect" || cmd == "helper connect" ||
                cmd == "auto-connect" -> autoConnectBridge()
            cmd == "helper doctor" -> helperDoctor()
            cmd == "issues" -> copyLastIssues()
            cmd == "helper copy" -> copyHelperCommand()
            cmd == "shell ping" -> enqueueRemedy("echo pong", "Shell ping")
            cmd.startsWith("shell run ") -> enqueueRemedy(
                cmd.removePrefix("shell run "), "Shell run")
            cmd == "shell cancel" -> bridge.cancel(null)
            cmd == "token rotate" -> autoConnectBridge(rotate = true)
            cmd == "scan status" -> statuses.joinToString("\n") { "${it.name}: ${it.state} — ${it.detail}" }.ifBlank { "no scan yet" }
            cmd == "net status" -> "${signals.size} signals · " + signals.groupBy { it.source }.entries.joinToString { "${it.key} ${it.value.size}" }
            cmd == "lan list" -> signals.filter { it.source == Source.LAN }.joinToString("\n") { "${it.label} ${it.detail}" }.ifBlank { "no LAN hosts yet" }
            cmd.isBlank() -> ""
            else -> "unknown command: $cmd — try help"
        }
        consoleOut = (if (consoleOut.isBlank()) "> $cmd\n$out" else "$consoleOut\n\n> $cmd\n$out").takeLast(12000)
        store.log("console", cmd)
        return out
    }
}
