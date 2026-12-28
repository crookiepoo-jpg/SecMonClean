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
    fun copyLastIssues(): String {
        val out = if (lastIssues.isBlank())
            copyIssues("core", "issues",
                listOf(guardFeedback, shellFeedback, ftpFeedback,
                    packetFeedback, execFeedback), force = true)
        else copyIssues("core", "issues",
            lastIssues.lines().filter { it.startsWith("- ") }
                .map { it.removePrefix("- ") }, force = true)
        actionFeedback = out
        return out
    }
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
    var meshNodeTunnel by mutableStateOf<Boolean?>(null)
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
    // v4.0.20: cam-share state removed (verde cam gone, DVR is camera source)
    // v3.7.1: global action banner (every tab) + toast — button outcome
    // is visible where Cody tapped, never only below the fold.
    var actionFeedback by mutableStateOf("")
    var vaultRev by mutableStateOf(0)   // bumps when the vault changes async (picker import)
    /** Set by any screen to switch tabs, e.g. "exec" or "scan:contain". */
    var goTab by mutableStateOf<String?>(null)
    /** Link from another app or web page, waiting for a tap to confirm. */
    var pendingLink by mutableStateOf<Pair<String, () -> Unit>?>(null)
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
    /** Read a shared capture off the main thread, refusing oversized files. */
    private suspend fun readCapture(uri: android.net.Uri): Pair<ByteArray?, String> =
        withContext(Dispatchers.IO) {
            runCatching {
                appCtx.contentResolver.openInputStream(uri)?.use {
                    PacketLabLogic.readCapped(it) }
            }.fold(
                { it to "Import FAILED: file is empty, unreadable or over " +
                    "${PacketLabLogic.MAX_IMPORT_BYTES / 1_048_576} MB" },
                { null to "Import FAILED: could not read shared file" })
        }
    fun importPacketLab(bytes: ByteArray, name: String, parsed: List<PacketEvent>): String {
        if (!PacketLabLogic.isBtsnoop(bytes)) {
            packetFeedback = "Import FAILED: $name is not btsnoop_hci.log " +
                "(missing btsnoop header). Enable HCI snoop, toggle Bluetooth, pair, re-export."
            autoCopyIssues("packetlab", "import", listOf(packetFeedback))
            return packetFeedback
        }
        packetEvents = (parsed + packetEvents.filter { it.proto == "live" }).takeLast(PacketLabLogic.MAX_EVENTS)
        packetFeedback = "Imported $name: ${parsed.size} packets · " +
            PacketLabLogic.summary(parsed) + " · filter btsmp for pairing"
        store.log("packetlab", packetFeedback)
        packetExport(packetFeedback + " · ")
        return packetFeedback
    }
    fun importPacketLabUri(uri: android.net.Uri) {
        coreScope.launch {
            packetFeedback = "Importing…"
            val (bytes, err) = readCapture(uri)
            if (bytes == null) packetFeedback = err
            else importPacketLab(bytes, uri.lastPathSegment ?: "btsnoop_hci.log",
                withContext(Dispatchers.Default) { PacketLabLogic.parseBtsnoop(bytes) })
        }
    }
    /** v3.7.1 Cyberdeck capture import: .pcap (LAN, metadata only)
     *  or btsnoop_hci.log (Bluetooth) — one picker, honest verdict. */
    fun importCapture(bytes: ByteArray, name: String, parsed: List<PacketEvent>): String {
        deckFeedback = when {
            com.example.secmon.core.CyberdeckLogic.isPcap(bytes) -> {
                packetEvents = (parsed + packetEvents.filter {
                    it.proto == "live" }).takeLast(PacketLabLogic.MAX_EVENTS)
                "Imported $name: ${parsed.size} packets · " +
                    com.example.secmon.core.CyberdeckLogic.summary(parsed) +
                    " · headers/metadata only, payload not decoded"
            }
            PacketLabLogic.isBtsnoop(bytes) -> importPacketLab(bytes, name, parsed)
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
            deckFeedback = "Importing…"
            val (bytes, err) = readCapture(uri)
            if (bytes == null) deckFeedback = err
            else importCapture(bytes, uri.lastPathSegment ?: "capture.pcap",
                withContext(Dispatchers.Default) {
                    if (com.example.secmon.core.CyberdeckLogic.isPcap(bytes))
                        com.example.secmon.core.CyberdeckLogic.parsePcap(bytes)
                    else PacketLabLogic.parseBtsnoop(bytes) })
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
    fun packetExport(prefix: String = ""): String {
        val events = packetEvents
        packetFeedback = prefix + "exporting…"
        coreScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching {
                val dir = File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
                dir.mkdirs()
                File(dir, "packetlab.json").writeText(PacketLabLogic.exportJson(events))
                File(dir, "packetlab.csv").writeText(PacketLabLogic.exportCsv(events))
                true }.getOrDefault(false) }
            packetFeedback = prefix + if (ok)
                "Exported packetlab.json/csv to Downloads/secmon-bridge " +
                "(HUB: btcap analyze / hub packetlab) · " + PacketLabLogic.summary(events)
                else "Export FAILED: Downloads not writable"
        }
        return packetFeedback
    }
    fun packetClear() { packetEvents = emptyList(); packetFeedback = "Packet Lab cleared" }

    // ---- Live PCAP-over-UDP collector (PCAPdroid UDP Exporter -> CORE) ----
    val PACKET_UDP_PORT = 5123
    var packetUdpRunning by mutableStateOf(false)
    var packetUdpFeedback by mutableStateOf("")
    private var packetUdpSocket: java.net.DatagramSocket? = null
    private var packetUdpJob: Job? = null
    // incremental pcap-stream state (datagrams don't align to pcap records)
    private val pcapBuf = java.io.ByteArrayOutputStream()
    private var pcapOff = 0; private var pcapLe = true
    private var pcapLink = 1; private var pcapHdr = false; private var pcapSeq = 0
    private val liveEvents = ArrayDeque<com.example.secmon.core.PacketEvent>()

    private fun u32le(b: ByteArray, o: Int, le: Boolean): Int {
        val x0 = b[o].toInt() and 0xFF; val x1 = b[o + 1].toInt() and 0xFF
        val x2 = b[o + 2].toInt() and 0xFF; val x3 = b[o + 3].toInt() and 0xFF
        return if (le) x0 or (x1 shl 8) or (x2 shl 16) or (x3 shl 24)
        else x3 or (x2 shl 8) or (x1 shl 16) or (x0 shl 24)
    }

    /** Feed one UDP datagram of the pcap stream; parse any complete records. */
    private fun feedPcap(data: ByteArray, len: Int) {
        pcapBuf.write(data, 0, len)
        val b = pcapBuf.toByteArray()
        if (!pcapHdr) {
            if (b.size < 24) return
            val m0 = b[0].toInt() and 0xFF
            pcapLe = (m0 == 0xd4 || m0 == 0x4d)          // d4c3b2a1 / 4d3cb2a1 = LE
            pcapLink = u32le(b, 20, pcapLe)
            pcapHdr = true; pcapOff = 24
        }
        while (pcapOff + 16 <= b.size) {
            val incl = u32le(b, pcapOff + 8, pcapLe)
            if (incl < 0 || incl > 262144) { pcapOff += 1; continue }   // resync on junk
            if (pcapOff + 16 + incl > b.size) break                      // wait for more
            val tsSec = u32le(b, pcapOff, pcapLe).toLong() and 0xFFFFFFFFL
            val pkt = b.copyOfRange(pcapOff + 16, pcapOff + 16 + incl)
            pcapSeq++
            runCatching {
                liveEvents.addLast(com.example.secmon.core.CyberdeckLogic
                    .decodeFrame(pcapSeq, tsSec * 1000, pkt, pcapLink))
            }
            while (liveEvents.size > PacketLabLogic.MAX_EVENTS) liveEvents.removeFirst()
            pcapOff += 16 + incl
        }
        if (pcapOff > 65536) {   // compact: drop parsed bytes, keep the tail
            val rest = b.copyOfRange(pcapOff, b.size)
            pcapBuf.reset(); pcapBuf.write(rest); pcapOff = 0
        }
    }

    fun startPacketUdp(): String {
        if (packetUdpRunning) return "Already listening on UDP :$PACKET_UDP_PORT"
        pcapBuf.reset(); pcapOff = 0; pcapHdr = false; pcapSeq = 0; liveEvents.clear()
        packetUdpJob = coreScope.launch(Dispatchers.IO) {
            runCatching {
                val sock = java.net.DatagramSocket(null).apply {
                    reuseAddress = true; soTimeout = 1000
                    bind(java.net.InetSocketAddress(PACKET_UDP_PORT))
                }
                packetUdpSocket = sock
                packetUdpRunning = true
                packetUdpFeedback = "Listening on UDP :$PACKET_UDP_PORT — in PCAPdroid set Dump mode = UDP Exporter, collector 127.0.0.1 : $PACKET_UDP_PORT, then Start capture"
                val dp = java.net.DatagramPacket(ByteArray(65535), 65535)
                var lastPush = 0L
                while (isActive && packetUdpRunning) {
                    if (runCatching { sock.receive(dp); true }.getOrDefault(false))
                        feedPcap(dp.data, dp.length)
                    val now = System.currentTimeMillis()
                    if (now - lastPush > 500 && liveEvents.isNotEmpty()) {
                        lastPush = now
                        val snap = liveEvents.toList()
                        withContext(Dispatchers.Main) {
                            val ble = packetEvents.filter { it.proto == "live" }
                                .takeLast(PacketLabLogic.LIVE_CAP)
                            packetEvents = snap.takeLast(PacketLabLogic.MAX_EVENTS) + ble
                            packetUdpFeedback = "LIVE :$PACKET_UDP_PORT · ${snap.size} packets · " +
                                com.example.secmon.core.CyberdeckLogic.summary(snap)
                        }
                    }
                }
            }.onFailure {
                packetUdpFeedback = "UDP collector error: ${it.javaClass.simpleName} — port in use, or capture not started"
            }
            packetUdpRunning = false
            runCatching { packetUdpSocket?.close() }
        }
        return "Starting UDP collector on :$PACKET_UDP_PORT"
    }

    fun stopPacketUdp(): String {
        packetUdpRunning = false
        runCatching { packetUdpSocket?.close() }
        packetUdpJob?.cancel()
        packetUdpFeedback = "UDP collector stopped · ${liveEvents.size} packets captured"
        return packetUdpFeedback
    }
    private var beaconTestJob: kotlinx.coroutines.Job? = null
    private var meshCheckedAt = 0L
    private var wanFetchedAt = 0L // v2.6 WAN cache
    private var meshBusy = false
    private val coreScope = CoroutineScope(SupervisorJob() + Dispatchers.Main +
        com.example.secmon.core.CrashGuard.handler(ctx, "appstate"))

    // Auto-collect + back up credentials shortly after launch, so the vault and
    // the verde backup stay current with no manual step. Copies only; safe.
    init {
        coreScope.launch(Dispatchers.IO) {
            delay(4000)
            runCatching { autoSyncCredentials() }
        }
    }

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
            // v3.9.7 MANUAL ONLY: node down never auto-repairs/retries.
            if (verdeState.phase != "LIVE") {
                verdeState = verdeState.copy(banner =
                    com.example.secmon.core.ManualLoopsLogic.NODE_DOWN_HINT)
            }
        }
    }
    fun verdeRefresh() { if (verdeBusy) { toast("Verde busy — refresh after verdict"); return }
        coreScope.launch {
        verdeState = runCatching { verde.refresh(verdeState) }.getOrDefault(verdeState)
        actionFeedback = "Verde " + verdeState.phase.lowercase() +
            if (verdeState.banner.isBlank()) "" else ": " + verdeState.banner } }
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
                r?.body ?: "CHECK NODE FAILED — no route, tap Connect / Repair")
            verdeBusy = false; store.log("verde", verdeState.banner)
            actionFeedback = verdeState.banner; toast(verdeState.banner)
            if (r != null && r.code == 200) verdeRefresh()
        }
    }
    /** RESTART NODE: Bridge node restart over the Tailscale SSH lane,
     *  manual one pass, no guard command. Restarts verde's node via
     *  verde-node over Tailscale SSH :8022 (cam removed, DVR is source). */
    fun verdeRestartNode(): String {
        val out = enqueueRemedy(
            "ssh -p 8022 -o BatchMode=yes -o ConnectTimeout=8 " +
            "-o StrictHostKeyChecking=accept-new u0_a316@100.86.112.88 " +
            "'pgrep -x sshd >/dev/null || sshd; ~/bin/verde-node restart'",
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
            meshNodeTunnel = probes[2]; meshVerdeSsh = probes[3]
            meshTvSsh = probes[4]; meshTvAgent = probes[5]; meshProxy = probes[6]
            if (wan.isNotBlank()) wanIp = wan
            meshCheckedAt = System.currentTimeMillis(); meshBusy = false
            if (force && meshFeedback.startsWith("Verifying")) meshFeedback =
                "Checked: node " + (if (meshNodeTunnel == true) "up" else "down") +
                " · verde ssh " + (if (meshVerdeSsh == true) "up" else "down") +
                " · TV ssh " + (if (meshTvSsh == true) "up" else "down")
            store.log("mesh", "nodeTunnel=$meshNodeTunnel verdeSsh=$meshVerdeSsh tvSsh=$meshTvSsh " +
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
            val alwaysOn = runCatching { android.provider.Settings.Secure.getString(
                resolver, "always_on_vpn_app") }.getOrNull()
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
    /** Scan + live state merged: what every screen shows. Empty = not checked. */
    fun deviceRows(): List<GuardRow> =
        if (guardRows.isEmpty() && liveOpen.isEmpty()) emptyList()
        else MeshGuardLogic.unify(guardRows.ifEmpty { MeshGuardLogic.DEVICES }, liveOpen)
    var guardRunning by mutableStateOf(false)
    var guardFeedback by mutableStateOf("Mesh Security not scanned yet — tap SCAN")
    var guardDetail by mutableStateOf<String?>(null)
    fun runGuardScan(): String {
        if (guardRunning) { actionFeedback = "Already scanning. Results in a few seconds."
            return "Mesh Security already scanning" }
        guardRunning = true; guardFeedback = "Mesh Security scanning 3 devices…"
        coreScope.launch {
            var probedShell: List<ShellFlag> = emptyList()
            val rows = withContext(Dispatchers.IO) {
                fun open(host: String, port: Int) = runCatching {
                    java.net.Socket().use {
                        it.connect(java.net.InetSocketAddress(host, port), 900); true }
                }.getOrDefault(false)
                // Services come from the shared live probe; here only what
                // must NOT be reachable, plus verde SSH that is LAN-only.
                val probes = listOf(
                    listOf("samsung", "ADB", "5555", "bad", "192.168.4.28", "100.68.211.98"),
                    listOf("verde", "ADB", "5555", "bad", "192.168.4.26", "100.86.112.88"),
                    listOf("verde", "sshd", "8022", "tail", "192.168.4.26", "100.86.112.88"),
                    listOf("tv", "ADB", "5555", "bad", "192.168.4.23", "100.80.21.46"),
                )
                val found = mutableMapOf<String, MutableList<GuardFinding>>()
                probes.map { pr -> async {
                    val port = pr[2].toInt()
                    pr[0] to MeshGuardLogic.portFinding(pr[1], port, pr[3],
                        open(pr[4], port), open(pr[5], port))
                } }.awaitAll().forEach { (id, f) ->
                    if (f != null) found.getOrPut(id) { mutableListOf() } += f }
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
            if (liveOpen.isEmpty()) runLive()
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
    /** Contain = LOCK-DOWN ONLY (manual — you tap it). Isolates/flags:
     *  clears a flagged external proxy/PAC, flags open ADB (left running,
     *  never auto-disabled), quarantine-labels + alerts unknown LAN hosts.
     *  NO service restart — that is Repair's job. Reversible. */
    fun runGuardContain(): String {
        val plan = MeshGuardLogic.containPlan(deviceRows())
        // Clear a hijacked external proxy/PAC only when the scan flagged one.
        val proxy = if (plan.any { "clear-external-proxy" in it })
            " · " + selfAdbProxyFix() else ""
        guardFeedback = "Lock-down applied (no restart; ADB flagged only, left running): " +
            (if (plan.isEmpty()) "nothing to contain — mesh clean"
             else plan.joinToString("; ")) + proxy +
            " · tap Repair to restart anything that is down"
        return guardFeedback
    }
    /** Repair = the single fix: restarts whatever mesh service is DOWN via
     *  Tailscale SSH :8022 (`core contain`, else full `core repair`), then
     *  verifies. Checks first, one pass, real exit code. Absorbs old Node. */
    fun runRepair(): String {
        val out = enqueueRemedy(MeshGuardLogic.RESTART_CMD, "Repair")
        helperFeedback = "Repair queued (checks first, restarts only what is down; " +
            MeshGuardLogic.restartPlan().joinToString("; ") + ") · " + out
        return helperFeedback
    }
    /** Diagnose = one sweep: bridge + helper + capabilities (doze/appops).
     *  Absorbs Caps doctor + Bridge doctor + Doctor into one button. */
    fun runDiagnose(): String {
        val b = bridgeDoctor()
        queueTool("caps"); helperDoctor()
        helperFeedback = b + "\n· caps + helper doctor queued"
        return helperFeedback
    }
    /** Connect: Bridge auto-connect Samsung first, no typing, plus node
     *  restart+verify via Tailscale SSH :8022 tunnel only and TV sshd
     *  :8022 via SimpleSSHD. Camera removed (DVR source). ADB flagged. */
    fun runConnect(): String {
        // v3.9.7 MANUAL ONLY: explicit tap = ONE connect pass, no loop.
        val a = autoConnectBridge(); verdeConnect()
        helperFeedback = "Connect (manual, one pass): $a"
        return helperFeedback
    }
    /** v4.0.20 Node: ONE lane — helper runs `core repair`:
     *  node control/health/restart/watchdog ONLY over Tailscale SSH
     *  :8022 to verde tailnet, node via 127.0.0.1:18788 tunnel.
     *  Verde cam removed; DVR is the camera source. */
    fun runNode(): String = runRepair()  // merged: Node == Repair (one job)
    /** v3.3.0 Push: server-push via node tunnel 127.0.0.1:18788
     *  (SHA verified by old push script); PENDING if script missing. */
    fun runPush(): String {
        // v4.0.1: Push = verde-node v1.5.0 bootstrap over Tailscale SSH
        // (core node push installs payload + restarts node, then node
        // tunnel). Old old push script required pre-v1.5 /update/status
        // on the RUNNING node + a script in ~/downloads — both dead ends
        // in screenshots. Manual one pass, no loop.
        val out = enqueueRemedy(
            "export PATH=\"\$HOME/bin:\$PATH\"; " +
            "ssh -p 8022 -o BatchMode=yes -o ConnectTimeout=8 " +
            "-o StrictHostKeyChecking=accept-new u0_a316@100.86.112.88 " +
            "'~/bin/verde-node restart'",
            "Push")
        execFeedback = "Push queued (verde-node restart via Tailscale SSH, manual) · $out"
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
                StatusLogic.probeAll()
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
        "SHELL-LISTENER not scanned yet — open Shell Analyzer to scan")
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
    /** Fast parallel shell-listener probe for the dedicated Shell Analyzer.
     *  All 7 ports x 3 devices x (LAN+tailnet) run concurrently (~1s total vs
     *  ~30s sequential), then fuses Termux shellwatch.json evidence. */
    suspend fun probeShellParallel(): List<ShellFlag> = coroutineScope {
        fun open(host: String, port: Int) = runCatching {
            java.net.Socket().use {
                it.connect(java.net.InetSocketAddress(host, port), 700); true }
        }.getOrDefault(false)
        val jobs = MeshGuardLogic.DEVICES.flatMap { d ->
            ShellWatchLogic.PROBE_PORTS.map { port ->
                async(Dispatchers.IO) {
                    ShellWatchLogic.portFlag(d.id, d.name, port,
                        open(d.lan, port), open(d.tail, port))
                }
            }
        }
        val flags = jobs.awaitAll().filterNotNull().toMutableList()
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
        val fused = runCatching {
            ShellWatchLogic.parseExport(File(dir, "shellwatch.json").readText())
        }.getOrDefault(emptyList())
        if (fused.isEmpty()) flags += ShellFlag("UNKNOWN", "samsung",
            "shellwatch.json not fused yet (process/log/keys evidence)",
            "run shellwatch scan in Termux; CORE port probe only",
            "Install shellwatch companion, run shellwatch scan")
        (flags + fused).distinctBy { it.sev + it.device + it.text }
    }

    // ---- Key & Credential Manager: one unified auto-collect into the vault ----
    /** Parse a plaintext credential bundle (name=base64value lines, as written
     *  by verde's cred-harvest) and store each decoded secret in the vault
     *  under verde/<name>. Base64 keeps multi-line keys on one line. */
    fun importCredentialBundle(text: String): Int {
        var n = 0
        text.lines().forEach { raw ->
            val t = raw.trim()
            if (t.isBlank() || t.startsWith("#")) return@forEach
            val i = t.indexOf('=')
            if (i <= 0) return@forEach
            val k = t.take(i).trim().replace(Regex("[^A-Za-z0-9._/-]"), "_")
            val v = runCatching {
                String(android.util.Base64.decode(t.substring(i + 1).trim(), android.util.Base64.DEFAULT))
            }.getOrNull()
            if (k.isNotBlank() && !v.isNullOrBlank()) { vault.put("verde/$k", v); n++ }
        }
        return n
    }

    /** ONE operation: collect credentials of any type the phone can reach — live
     *  mesh tokens, credential-type files in the shared bridge folder, and any
     *  bundle verde sent via cred-harvest — and store them all encrypted in the
     *  vault. Scoped to your own devices' own files; nothing leaves the phone. */
    fun autoCollectCredentials(): String {
        var n = 0; var fromVerde = 0; val added = mutableListOf<String>()
        fun save(name: String, secret: String?) {
            if (!secret.isNullOrBlank() && secret != "null") {
                vault.put(name, secret); n++; added += name }
        }
        // 1. Live mesh tokens CORE already holds
        save("mesh-bridge-node-token", runCatching { store.token() }.getOrNull())
        save("mesh-companion-mcp-token",
            runCatching { com.example.secmon.core.CompanionStore.token(appCtx) }.getOrNull())
        if (store.tvEndpoint.isNotBlank()) save("mesh-tv-endpoint", store.tvEndpoint)
        // 2. Credential-type files in the shared bridge folder (this phone + verde drops)
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
        val credRx = Regex("(?i)(id_(rsa|ed25519|ecdsa)|\\.pem\$|\\.key\$|authorized_keys|" +
            "known_hosts|\\.env\$|\\.netrc|token|secret|cred|pairing|api[_-]?key)")
        runCatching {
            dir.listFiles()?.forEach { f ->
                if (!f.isFile) return@forEach
                if (f.name.endsWith(".credbundle") || f.name == "cred-bundle.verde.txt") {
                    fromVerde += importCredentialBundle(runCatching { f.readText() }.getOrDefault(""))
                    return@forEach
                }
                if (credRx.containsMatchIn(f.name))
                    save("file/${f.name}", runCatching { f.readText() }.getOrNull())
            }
        }
        val total = n + fromVerde
        return if (total == 0)
            "No credentials found to collect. Run cred-harvest on verde to send its keys/tokens, " +
            "or check that CORE has storage permission for Downloads/secmon-bridge."
        else "Collected $total credential(s)" + (if (fromVerde > 0) " ($fromVerde from verde)" else "") +
            " into the vault, encrypted. A recoverable backup was written for verde — save your " +
            "Recovery key below so a lost/reset phone can't lock you out."
    }

    /** Import a verde credential bundle the user PICKS via the system file picker.
     *  Required because scoped storage blocks CORE from silently reading a file
     *  Termux wrote in Downloads — the picker gives a readable content URI. */
    fun importCredentialUri(uri: android.net.Uri) {
        coreScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { appCtx.contentResolver.openInputStream(uri)?.use {
                    it.readBytes().decodeToString() } }.getOrNull()
            }
            if (text.isNullOrBlank()) { toast("⚠ Couldn't read that file"); return@launch }
            val n = importCredentialBundle(text)
            vaultRev++
            toast(if (n > 0) "✓ Imported $n credential(s) — vault now has ${vault.count()}"
                  else "No credentials parsed from that file")
            actionFeedback = "Bundle import: $n credential(s) into the vault"
        }
    }

    /** Write the portable (recovery-key-encrypted) backup to a location the user
     *  PICKS, so Termux can then push it to verde. Scoped storage blocks a silent
     *  write to Downloads, so this uses the system create-document picker. */
    fun writeBackupUri(uri: android.net.Uri) {
        coreScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { appCtx.contentResolver.openOutputStream(uri)?.use {
                    it.write(vault.exportPortable(recoveryKey()).toByteArray()); true } ?: false }
                    .getOrDefault(false)
            }
            toast(if (ok) "✓ Encrypted backup saved — now push it to verde" else "⚠ Backup save failed")
        }
    }

    /** Get-or-create the portable recovery key (stored in the vault). This is the
     *  ONE secret to save off-device — with it + the verde backup, a reset or
     *  swapped phone recovers everything. Never auto-written to shared storage. */
    fun recoveryKey(): String {
        vault.get("recovery-key")?.let { return it }
        val k = com.example.secmon.core.Vault.generateSecret(28, "strong")
        vault.put("recovery-key", k); return k
    }

    /** AUTO path: collect all credentials into core, then write a portable,
     *  recovery-key-encrypted backup to the bridge folder for verde to pull.
     *  Safe to call on launch / after rotation — it only copies, never deletes,
     *  and the backup on shared storage is encrypted. */
    fun autoSyncCredentials(): String {
        val collected = autoCollectCredentials()
        val ok = runCatching {
            val dir = File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "secmon-bridge").apply { mkdirs() }
            File(dir, "vault-backup.enc").writeText(vault.exportPortable(recoveryKey()))
            true
        }.getOrDefault(false)
        val cleaned = cleanupCredentials()
        store.log("vault", "auto-sync creds=${vault.count()} backup=$ok")
        toast(if (ok) "✓ Vault synced — ${vault.count()} entries, backup written, cleaned up"
              else "⚠ Vault: ${vault.count()} entries — backup write failed (storage?)")
        return collected + (if (ok) " · encrypted backup written for verde."
            else " · backup write failed (storage permission?).") + " " + cleaned
    }

    /** Consolidate to ONE spot: after credentials are safely in the vault, delete
     *  the exposed PLAINTEXT staging copies in the bridge folder (NOT live keys on
     *  verde/Samsung — only the staged copies CORE already imported), and drop
     *  duplicate vault entries that hold an identical secret. The encrypted
     *  recovery backup (vault-backup.enc) is kept. */
    fun cleanupCredentials(): String {
        var filesDel = 0; var dupDel = 0
        val dir = File(Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
        val credRx = Regex("(?i)(id_(rsa|ed25519|ecdsa)|\\.pem\$|\\.key\$|authorized_keys|" +
            "known_hosts|\\.env\$|\\.netrc|token|secret|cred|pairing|api[_-]?key)")
        runCatching {
            dir.listFiles()?.forEach { f ->
                if (!f.isFile) return@forEach
                if (f.name == "vault-backup.enc") return@forEach   // keep encrypted backup
                if (f.name.endsWith(".credbundle") || f.name == "cred-bundle.verde.txt" ||
                    credRx.containsMatchIn(f.name)) { if (f.delete()) filesDel++ }
            }
        }
        // dedupe vault entries by identical decrypted value (keep the cleaner name)
        val seen = HashMap<String, String>()
        fun better(a: String, b: String): String {
            val af = a.startsWith("file/") || a.contains("/found/")
            val bf = b.startsWith("file/") || b.contains("/found/")
            if (af != bf) return if (af) b else a
            return if (a.length <= b.length) a else b
        }
        vault.list().forEach { name ->
            if (name == "recovery-key") return@forEach
            val v = vault.get(name) ?: return@forEach
            val kept = seen[v]
            if (kept == null) seen[v] = name
            else { val keep = better(kept, name); val drop = if (keep == kept) name else kept
                vault.delete(drop); dupDel++; seen[v] = keep }
        }
        store.log("vault", "cleanup files=$filesDel dupes=$dupDel")
        return "Cleaned up: removed $filesDel exposed plaintext file(s) and $dupDel duplicate(s). " +
            "Credentials now live in one spot — the encrypted vault."
    }

    /** Copy a secret with auto-clear (45s) and the sensitive flag so it stays
     *  out of clipboard history / previews (Android 13+). */
    fun secureCopy(label: String, text: String): String {
        val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText(label, text)
        if (android.os.Build.VERSION.SDK_INT >= 33)
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true) }
        cm.setPrimaryClip(clip)
        coreScope.launch {
            delay(45_000)
            runCatching {
                if (cm.primaryClip?.getItemAt(0)?.text?.toString() == text)
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("", "")) }
        }
        return "Copied — clears in 45s, marked sensitive"
    }

    // ---- Persistence audit (Bridge-backed) ----
    var persistFeedback by mutableStateOf(
        "Persistence not audited yet — set a baseline first, then Audit")
    fun runPersistAudit(): String {
        val out = enqueueRemedy(
            "command -v persist-watch >/dev/null 2>&1 && persist-watch || " +
            "echo 'PENDING persist-watch not installed — unzip persist-watch zip in ~/downloads, run install.sh, retry'",
            "Persistence audit") { output, _ -> persistFeedback = output.ifBlank { "no output" } }
        persistFeedback = out
        return out
    }
    fun runPersistBaseline(): String {
        val out = enqueueRemedy(
            "command -v persist-watch >/dev/null 2>&1 && persist-watch baseline || " +
            "echo 'PENDING persist-watch not installed'",
            "Persistence baseline") { output, _ -> persistFeedback = output.ifBlank { "no output" } }
        persistFeedback = out
        return out
    }

    // ---- SSH authorized_keys monitor (Bridge-backed) ----
    var sshKeysFeedback by mutableStateOf(
        "SSH key audit not run yet — set a baseline first, then Audit")
    fun runSshKeyAudit(): String {
        val out = enqueueRemedy(
            "command -v sshkeys-watch >/dev/null 2>&1 && sshkeys-watch || " +
            "echo 'PENDING sshkeys-watch not installed — unzip sshkeys-watch zip in ~/downloads, run install.sh, retry'",
            "SSH key audit") { output, _ -> sshKeysFeedback = output.ifBlank { "no output" } }
        sshKeysFeedback = out
        return out
    }
    fun runSshKeyBaseline(): String {
        val out = enqueueRemedy(
            "command -v sshkeys-watch >/dev/null 2>&1 && sshkeys-watch baseline || " +
            "echo 'PENDING sshkeys-watch not installed'",
            "SSH key baseline") { output, _ -> sshKeysFeedback = output.ifBlank { "no output" } }
        sshKeysFeedback = out
        return out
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

    private var announceScan = false
    /** Refresh from a tap: says it started, then says what it found. */
    fun refreshNow() {
        announceScan = true
        actionFeedback = if (refresh()) "Scanning Wi-Fi, Bluetooth and LAN…"
            else "A scan is already running. Results in a few seconds."
    }
    fun refresh(): Boolean = scanner.scanOnce {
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
            if (announceScan) { announceScan = false
                actionFeedback = "Scan finished: ${signals.size} signals, " +
                    "${signals.count { it.source == Source.LAN }} on your LAN." }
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
    var helperFeedback by mutableStateOf("Helper not checked yet — tap Connect")
    private val remedyWatchers = mutableMapOf<String, kotlinx.coroutines.Job>()
    private fun publishJob(m0: String, label: String = "") {
        // v3.7.1 routed feedback: only the owning card updates, so a
        // concurrent auto-repair/mesh job can no longer overwrite the
        // hashcat/deck result Cody is waiting on. Secrets redacted.
        val m = if (HelperLogic.feedbackRoute(label) == "deck")
            com.example.secmon.core.CyberdeckLogic
                .normalizeDeckFeedback(IssuesLogic.redact(m0))
            else IssuesLogic.redact(m0)
        actionFeedback = m; remedyFeedback = m; execFeedback = m
        when (HelperLogic.feedbackRoute(label)) {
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
        // throttled, no loop; node/connect manual-only unchanged).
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
                    j.output, waited, cap)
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
                    store.log("remedy", IssuesLogic.redact(m))
                    remedyWatchers.remove(job.id)
                    // Success or not, show what is true now.
                    meshCheck(force = true); runLive()
                    // v3.9.2 node auto-repair NEVER copies/toasts ISSUES:
                    // evidence v3.7.4 auto-repair copied. Silent
                    // store only; its shell job (core repair) is also
                    // filtered by core-tools v1.2.5 clip-guard.
                    val silentAuto = label == "Node auto-repair" || label == "Node repair (manual)"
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
    val termuxPerm = "com.termux.permission.RUN_COMMAND"
    fun termuxAllowed(): Boolean = appCtx.checkSelfPermission(termuxPerm) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    fun startTermuxHelper(): Boolean = if (!termuxAllowed()) {
        // Android blocks the start without this grant: ask, then MainActivity
        // starts the helper as soon as it is allowed.
        requestPerms(listOf(termuxPerm)); false
    } else runCatching {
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
    /** v4.0.30: one-tap capture mode. ON = user intends to run PCAPdroid, so
     *  CORE holds the auto bridge-repair (it can't win the VPN slot) and marks
     *  the mesh intentionally paused; OFF = restore the mesh. Detection
     *  (captureHoldsVpn) is the backstop if the process is killed mid-capture. */
    var captureMode by mutableStateOf(false)
    /** Arm capture: hold auto-repair; PCAPdroid is launched from the UI. */
    fun enterCaptureMode(): String {
        captureMode = true
        store.log("capture", "capture mode ON — mesh auto-repair held")
        helperFeedback = "Capture mode ON — start PCAPdroid; Tailscale/mesh pauses while it captures."
        return helperFeedback
    }
    /** Disarm capture + restore mesh once the VPN slot is free. */
    fun exitCaptureMode(): String {
        captureMode = false
        store.log("capture", "capture mode OFF — restoring mesh")
        helperFeedback = if (captureHoldsVpn())
            "Capture mode OFF — stop capture in PCAPdroid first; mesh self-heals when the VPN slot frees."
        else { val a = autoConnectBridge(); verdeConnect()
            "Capture mode OFF — restoring mesh: $a" }
        return helperFeedback
    }
    /** v4.0.29: unrooted Android has ONE VPN slot. PCAPdroid captures via
     *  its own VPNService, which evicts Tailscale and takes the whole mesh
     *  pipeline down with it (node tunnel 18788, bridge helper, verde/TV
     *  SSH) — the "server pipeline off" symptom. True = a VPN is up but it
     *  is NOT Tailscale (capture owns the slot), so a bridge repair cannot
     *  succeed until capture stops. Mesh self-heals once the slot is freed. */
    fun captureHoldsVpn(): Boolean = runCatching {
        val cm = appCtx.getSystemService(android.net.ConnectivityManager::class.java)
        val vpnUp = cm?.allNetworks?.any { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(
                android.net.NetworkCapabilities.TRANSPORT_VPN) == true } == true
        if (!vpnUp) return@runCatching false
        // always_on_vpn_app is @hide on Android 12+ (throws SecurityException
        // when read by a normal app) — must be guarded or it crashes.
        val alwaysOnTs = runCatching {
            android.provider.Settings.Secure.getString(
                appCtx.contentResolver, "always_on_vpn_app") == "com.tailscale.ipn"
        }.getOrDefault(false)
        val tailnetAddr = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .any { it.hostAddress?.startsWith("100.") == true }
        }.getOrDefault(false)
        !(alwaysOnTs || tailnetAddr)
    }.getOrDefault(false)

    private var autoConnectAt = 0L
    fun autoConnectBridge(rotate: Boolean = false): String {
        val nowMs = System.currentTimeMillis()
        // v4.1.20 ANTI-FLAP: never rewrite pairing.txt + restart the Termux
        // helper more than once per 90s (unless an explicit token rotate). A
        // transient helper-heartbeat gap was bypassing the old 20s guard (it
        // only applied when the helper was alive), so autoConnect rewrote the
        // pairing and restarted the helper on a loop — that restart dropped the
        // bridge ("Samsung DOWN" blip), which failed verde's connect and
        // triggered "verde needs repair", which re-triggered autoConnect. The
        // 90s floor breaks that self-reinforcing flap cycle.
        if (!rotate && autoConnectAt > 0 && nowMs - autoConnectAt < 90_000)
            return if (bridge.isHelperAlive(nowMs)) helperFeedback
            else "Auto-connect cooling down (last attempt <90s ago) — waiting for helper heartbeat 47821…"
        autoConnectAt = nowMs
        if (rotate) { store.rotateToken()
            // Future-capture: a rotated token is auto-saved to the vault so it's
            // never lost. Old value kept under a .prev name for one rotation.
            runCatching {
                vault.get("mesh-bridge-node-token")?.let {
                    vault.put("mesh-bridge-node-token.prev", it) }
                vault.put("mesh-bridge-node-token", store.token()) }
        }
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
             else "NOT started: " + if (termuxAllowed())
                 "Termux refused. Open Termux once and run: core bridge install — "
                 else "allow CORE to run commands in Termux (Settings > Apps > CORE > " +
                     "Permissions > Additional permissions) — ") +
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
                    store.log("helper", "CONNECTED heartbeat ${waited}s"); runLive()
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
            meshNodeTunnel, meshVerdeSsh, meshTvSsh, meshTvAgent,
            aliveOverride = bridge.isHelperAlive())
        helperFeedback = lines.joinToString("\n")
        copyIssues("bridge", "doctor", lines)
        store.log("bridge", helperFeedback)
        return helperFeedback + "\n" + issuesFeedback
    }
    fun bridgeDeviceLines(): List<String> = HelperLogic.deviceLines(
        bridge.running && bridge.isHelperAlive(),
        meshNodeTunnel, meshVerdeSsh, meshTvSsh, meshTvAgent)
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
                "mesh verify running: node tunnel 127.0.0.1:18788 · verde ssh/web · TV ssh · receiver/proxy/bridge · LAN ADB" }
            "server-push" -> enqueueRemedy(
                "core node status", "Server-push status")
            "stream" -> { verdeConnect(); "verde node connecting via node tunnel 127.0.0.1:18788 — Node/Intrusion in Verde tab (DVR is camera source)" }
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
            "dvr" -> { verdeConnect(); "DVR is camera source — verde node connecting (Node/Intrusion in Verde tab)" }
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
            cmd == "verde" || cmd == "verde connect" -> { verdeConnect(); "verde node connecting via tunnel 127.0.0.1:18788 (Tailscale SSH :8022)…" }
            cmd == "verde node" || cmd == "node repair" -> runNode()
            cmd == "ports" ->
                com.example.secmon.core.Ports.mapLine() + "\n" +
                com.example.secmon.core.Ports.NODE_ROUTE
            cmd == "verde check" -> { verdeCheckNode(); "CHECK NODE sent (/health + /status)" }
            cmd == "verde restart" -> verdeRestartNode()
            cmd == "mesh" || cmd == "mesh check" -> { meshCheck(force = true);
                "mesh check running: node tunnel · verde ssh/web · TV ssh · receiver/proxy/bridge · LAN ADB" }
            cmd == "help" -> "scan|contain|connect|push|ftp|bt|caps|issues|doctor (core prefix optional) · ports · verde node · aliases: exec report · conn status · pipe <id> · mesh check|proxy start|upgrade · scope <host> · digest · status · verde connect|check|restart · mesh check · approve mine · approve mine all · approved list · approved clear · setup · layout reset · pentest · ble scan · ble export · tag scan · tag export · beacon on|off|status · bt classic|debug|export · platco probe · packetlab status|loop|pause|export|clear · deck status|metadata|vpn|capture [sec]|nmap discover|services|udp|os|hashcat|install|summary · mesh-guard status|scan|contain|verify · live · verde-live · verde-optimize · shellwatch status|scan|watch|contain|verify · caps doctor|go|node|docker|docker-alt|verde|install|hashcat status|install|benchmark|test|verde|identify <hash> · ftp scan|host <ip>|cycle [sec]|cycle stop|export · nfc tag · nfc status · nfc write <text> · ble fix · ble boost · ble status · rf · rf diag · rf live · pro doctor|reconcile|acl|ssh|metrics|bind|secrets|deploy list|snapshot|rollback|backup · bridge status|doctor|connect|proof|metrics · helper doctor · issues · shell run <cmd> · shell cancel · shell ping · token rotate · scan status · net status · lan list · help\nRUN button or keyboard Send submits · tap chip runs it · ↑Prev/↓Next history · long-press any output/finding/report text to highlight + copy; Copy buttons throughout"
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
