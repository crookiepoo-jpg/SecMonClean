package com.example.secmon.core

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean
import java.net.InetAddress
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Socket
import java.net.InetSocketAddress
import android.location.LocationManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.io.File
import android.nfc.NfcAdapter
import android.provider.Settings

/** All discovery in one place. Each source reports honest status; failures are data, not silence. */
class Scanner(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO +
        CrashGuard.handler(ctx, "scanner"))
    @Volatile var signals: List<Signal> = emptyList(); private set
    @Volatile var statuses: List<SourceStatus> = emptyList(); private set
    private var bleCallback: ScanCallback? = null
    private val bleSeen = mutableMapOf<String, Signal>()
    private val bleDevices = mutableMapOf<String, BleDevice>()
    private val inFlight = AtomicBoolean(false)
    private val mdnsSeen = mutableMapOf<String, Signal>()
    @Volatile private var mdnsStarted = false
    val beacon = OwnBeacon(ctx)
    @Volatile var nfcTagText: String = ""
    @Volatile var bleDiag: String = "not started"; private set
    @Volatile private var bleFail: String = ""
    @Volatile private var bleResults: Int = 0
    @Volatile private var bleLastResultAt: Long = 0L
    @Volatile private var bleStartedAt: Long = 0L
    @Volatile private var lastClassicAt: Long = 0L
    @Volatile var bleAdverts: Int = 0; private set
    // v2.9 classic Bluetooth (headphones etc. never BLE-advertise)
    private val classicSeen = mutableMapOf<String, ClassicDevice>()
    @Volatile var classicDiag: String = "not started"; private set
    @Volatile var classicDiscovering: Boolean = false; private set
    private var classicReceiver: BroadcastReceiver? = null

    private fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    /** Current Wi-Fi connection: SSID/BSSID/self IP/gateway for approve-mine. */
    @SuppressLint("MissingPermission", "DEPRECATION")
    fun currentConnection(): ConnectionInfo = runCatching {
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
        val info = wm.connectionInfo
        fun ip(v: Int) = if (v == 0) "" else
            "${v and 0xff}.${v shr 8 and 0xff}.${v shr 16 and 0xff}.${v shr 24 and 0xff}"
        ConnectionInfo(
            ssid = (info?.ssid ?: "").removeSurrounding("\""),
            bssid = info?.bssid ?: "",
            ip = ip(info?.ipAddress ?: 0),
            gateway = ip(wm.dhcpInfo?.gateway ?: 0))
    }.getOrDefault(ConnectionInfo())

    /** One scan at a time (overlapping refreshes caused recompose storms);
     *  Wi-Fi/cell in parallel with the LAN sweep instead of serially. */
    fun scanOnce(onDone: () -> Unit = {}) {
        if (!inFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                val st = java.util.Collections.synchronizedList(mutableListOf<SourceStatus>())
                startMdns()
                startBle() // v3.7.1: never force-restart per Refresh (Android scan throttle = 0 results)
                startClassicDiscovery()
                val bleWait = async { delay(BleFixLogic.SCAN_WAIT_MS) }
                val wifiD = async { wifi(st) }
                val cellD = async { cell(st) }
                val lanD = async { lan(st) }
                val ssdpD = async { ssdp(st) }
                val tailD = async { tailnetVerdeTv(st) }
                bleWait.await()
                val out = wifiD.await() + cellD.await() + lanD.await() + ssdpD.await() + tailD.await() +
                    mergedBtSignals() +
                    synchronized(mdnsSeen) { mdnsSeen.values.toList() }
                gpsStatus(st)
                st += bleStatus()
                st += SourceStatus("Classic BT", if (classicDiscovering) "discovering" else "ok",
                    classicDiag)
                signals = OverhaulLogic.dedupe(out) // v2.6 source+id, strongest wins
                statuses = st.toList()
                withContext(Dispatchers.Main) { onDone() }
            } finally { inFlight.set(false) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun wifi(st: MutableList<SourceStatus>): List<Signal> {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) { st += SourceStatus("Wi-Fi", "blocked", "location permission needed"); return emptyList() }
        return runCatching {
            val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION") wm.startScan()
            val results = wm.scanResults.orEmpty()
            st += SourceStatus("Wi-Fi", "ok", "${results.size} networks")
            results.map { r ->
                Signal("wifi:${r.BSSID}", Source.WIFI, r.SSID.ifBlank { "(hidden)" },
                    "${r.BSSID} · ch${channelOf(r.frequency)} · ${r.frequency} MHz · width${r.channelWidth} · ${r.capabilities}", r.level, confidence = 80)
            }
        }.getOrElse { st += SourceStatus("Wi-Fi", "error", it.message ?: "scan failed"); emptyList() }
    }

    @SuppressLint("MissingPermission")
    private fun cell(st: MutableList<SourceStatus>): List<Signal> {
        return runCatching {
            val tm = ctx.getSystemService(TelephonyManager::class.java)
            val cells = tm.allCellInfo.orEmpty()
            st += SourceStatus("Cell", "ok", "${cells.size} cells · ${tm.networkOperatorName ?: "?"}")
            cells.mapIndexed { i, c ->
                Signal("cell:$i:${c.cellIdentity}", Source.CELL,
                    if (c.isRegistered) "Serving cell" else "Neighbour cell",
                    c.cellIdentity.toString(), c.cellSignalStrength.dbm, confidence = 70)
            }
        }.getOrElse { st += SourceStatus("Cell", "error", it.message ?: "no cell info"); emptyList() }
    }

    private fun lan(st: MutableList<SourceStatus>): List<Signal> {
        val found = mutableListOf<Signal>()
        runCatching {
            val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION") val ip = wm.connectionInfo.ipAddress
            if (ip == 0) { st += SourceStatus("LAN", "off-wifi", "Wi-Fi off — cellular/Tailscale/BLE/cell mode"); return emptyList() }
            val dhcp = wm.dhcpInfo
            fun dip(v: Int) = "${v and 0xff}.${v shr 8 and 0xff}.${v shr 16 and 0xff}.${v shr 24 and 0xff}"
            st += SourceStatus("DHCP", "ok", "gw ${dip(dhcp?.gateway ?: 0)} dns ${dip(dhcp?.dns1 ?: 0)}/${dip(dhcp?.dns2 ?: 0)} lease ${dhcp?.leaseDuration ?: 0}s")
            val base = "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}."
            val sem = Semaphore(48)
            val jobs = (1..254).map { host ->
                scope.async {
                    sem.withPermit {
                        val addr = InetAddress.getByName(base + host)
                        // No canonicalHostName: reverse DNS stalls the sweep.
                        if (addr.isReachable(200)) Signal("lan:$base$host", Source.LAN, base + host,
                            "host reachable", rssi = null, confidence = 75) else null
                    }
                }
            }
            runBlocking { jobs.awaitAll().filterNotNull().also { found += it } }
            // ARP table adds MACs (fusion key) for hosts that answered.
            val arp = runCatching { File("/proc/net/arp").readLines().drop(1)
                .mapNotNull { val f = it.split(Regex("\\s+")); if (f.size > 3 && f[3] != "00:00:00:00:00:00") f[0] to f[3] else null }.toMap() }
                .getOrDefault(emptyMap())
            val merged = found.map { s -> arp[s.label]?.let { s.copy(detail = "host · MAC $it", confidence = 90) } ?: s }
            found.clear(); found += merged
            st += SourceStatus("LAN", "ok", "${found.size} hosts on ${base}0/24 · ARP MACs ${arp.size}")
        }.onFailure { st += SourceStatus("LAN", "error", it.message ?: "sweep failed") }
        return found
    }

    @SuppressLint("MissingPermission")
    fun startBle(forceRestart: Boolean = false) {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) { bleDiag = "blocked: no Bluetooth adapter"; return }
        if (!adapter.isEnabled) { bleDiag = "off: Bluetooth disabled"; bleCallback = null; return }
        if (Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_SCAN)) {
            bleDiag = "blocked: BLUETOOTH_SCAN (Nearby devices) not granted"; bleCallback = null; return
        }
        // Bonded devices are real BLE info even when no adverts arrive: put in digest too.
        if (Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            runCatching { adapter.bondedDevices.orEmpty().forEach { d ->
                val kind = when (d.type) { 1 -> "classic bonded"; 2 -> "BLE bonded"; 3 -> "dual bonded"; else -> "bonded" }
                val nm = runCatching { d.name }.getOrNull() ?: d.address
                synchronized(bleDevices) { if (bleDevices[d.address]?.rssi == null) bleDevices[d.address] =
                    BleDevice(name = nm, address = d.address, kind = kind, bonded = true) }
                synchronized(classicSeen) { classicSeen.putIfAbsent(d.address, ClassicDevice(
                    nm, d.address, null,
                    runCatching { d.bluetoothClass?.deviceClass ?: 0 }.getOrDefault(0),
                    bonded = true, type = runCatching { d.type }.getOrDefault(0))) }
                synchronized(bleSeen) { bleSeen.putIfAbsent("ble:${d.address}", Signal(
                    "ble:${d.address}", Source.BLE, nm,
                    "${d.address} · $kind · bonded (no advert yet)", null, confidence = 85)) }
            } }.onFailure { bleDiag = "bonded read failed: ${it.javaClass.simpleName} ${it.message ?: ""}" }
        }
        // v3.7.1 throttle guard: keep ONE continuous scan. Restarting on
        // every Refresh trips Android's >5-starts/30s throttle (code 6)
        // and raw BLE reads 0. Restart only dead/failed/stale, spaced out.
        val decision = BleFixLogic.restartDecision(
            running = bleCallback != null, failed = bleFail.isNotBlank(),
            lastStartAt = bleStartedAt, lastResultAt = bleLastResultAt,
            now = System.currentTimeMillis(), force = forceRestart)
        if (decision == "keep-running" || decision == "keep-throttle-guard") {
            bleDiag = "scanning low-latency continuous ($decision, results $bleResults)"
            return
        }
        if (bleCallback != null) {
            runCatching { adapter.bluetoothLeScanner?.stopScan(bleCallback) }
            bleCallback = null
        }
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) = handleBle(result)
            override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach { handleBle(it) } }
            override fun onScanFailed(errorCode: Int) {
                bleFail = "scan failed code $errorCode " + when (errorCode) {
                    1 -> "(already started)"; 2 -> "(app registration failed — toggle Bluetooth, retry)"
                    3 -> "(internal error)"; 4 -> "(feature unsupported)"
                    5 -> "(out of hardware resources)"; 6 -> "(scanning too frequently — wait 30s)"
                    else -> ""
                }
                bleDiag = bleFail
                if (bleCallback === this) bleCallback = null // next Refresh truly restarts
            }
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) { bleDiag = "blocked: bluetoothLeScanner null (BT restarting?)"; return }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            // v3.9.2: plain legacy+extended default PHY — extended-only/
            // all-PHY settings missed adverts on the A42 radio.
            .build()
        bleCallback = cb; bleStartedAt = System.currentTimeMillis(); bleFail = ""
        runCatching { scanner.startScan(null, settings, cb) }
            .onSuccess { bleDiag = "scanning low-latency (results $bleResults)" }
            .onFailure {
                bleCallback = null
                bleFail = "startScan threw ${it.javaClass.simpleName}: ${it.message ?: ""}"
                bleDiag = bleFail
            }
    }
    @SuppressLint("MissingPermission")
    private fun handleBle(result: ScanResult) {
        bleResults++; bleAdverts = bleResults; bleLastResultAt = System.currentTimeMillis()
        val addr = result.device.address
        val rec = result.scanRecord
        val advName = runCatching { rec?.deviceName }.getOrNull()
        val devName = runCatching { result.device.name }.getOrNull()
        val name = advName ?: devName ?: addr
        val nameSource = when {
            advName != null -> "advert/scan-response"
            devName != null -> "bonded/cache (no broadcast name)"
            else -> "none (advert omits name)" }
        val services = rec?.serviceUuids.orEmpty().map { it.uuid.toString() }
        val mfr = buildString {
            val data = rec?.manufacturerSpecificData
            if (data != null) for (i in 0 until data.size()) {
                append("%04x:".format(data.keyAt(i)))
                append(data.valueAt(i).take(12).joinToString("") { "%02x".format(it) }); append(" ")
            }
        }.trim()
        val svcData = buildString {
            val sd = rec?.serviceData
            if (sd != null) for ((u, bytes) in sd) {
                append(u.uuid.toString().substring(4, 8)); append(":")
                append(bytes.take(16).joinToString("") { "%02x".format(it) }); append(" ")
            }
        }.trim()
        val verdict = TagLogic.classify(services, mfr, svcData, name)
        val bonded = runCatching { result.device.bondState == 12 }.getOrDefault(false)
        val dev = BleDevice(name, addr, result.rssi,
            if (verdict.isTag) verdict.kind else BleExportLogic.kindOf(services, mfr, bonded),
            services, mfr,
            if (result.txPower == Int.MIN_VALUE) null else result.txPower,
            runCatching { result.isConnectable }.getOrNull(), bonded,
            tagKind = if (verdict.isTag) verdict.kind else "", serviceData = svcData,
            rawAdv = runCatching { rec?.bytes?.let { BtPkgLogic.hexOf(it) } ?: "" }
                .getOrDefault(""),
            nameSource = nameSource,
            phy = runCatching { listOf(result.primaryPhy, result.secondaryPhy)
                .joinToString("/") { when (it) { 1 -> "1M"; 2 -> "2M"; 3 -> "Coded"; else -> "$it" } } }
                .getOrDefault(""),
            legacy = runCatching { result.isLegacy }.getOrNull())
        synchronized(bleDevices) { bleDevices[addr] = dev }
        synchronized(bleSeen) { bleSeen["ble:$addr"] = Signal(
            "ble:$addr", Source.BLE, name,
            "$addr · ${if (dev.tagKind.isNotBlank()) "TAG " else ""}${dev.kind} · ${services.size} services · tx ${dev.txPower ?: "?"} · name:$nameSource",
            result.rssi, confidence = 70) }
        bleDiag = "scanning low-latency (results $bleResults, devices ${synchronized(bleSeen) { bleSeen.size }})"
    }

    /** v2.9 classic inquiry: finds headphones/speakers/car audio that
     *  never BLE-advertise. Read-only; pairing stays in Settings UI. */
    @SuppressLint("MissingPermission", "DEPRECATION")
    fun startClassicDiscovery(force: Boolean = false) {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) { classicDiag = "blocked: no Bluetooth adapter"; return }
        if (!adapter.isEnabled) { classicDiag = "off: Bluetooth disabled"; return }
        if (Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_SCAN)) {
            classicDiag = "blocked: BLUETOOTH_SCAN not granted"; return }
        // v3.7.1: classic inquiry fights BLE for the radio — don't
        // cancel/restart it on every scan; explicit Classic scan forces.
        if (!BleFixLogic.classicDue(classicDiscovering, lastClassicAt,
                System.currentTimeMillis(), force)) return
        lastClassicAt = System.currentTimeMillis()
        registerClassicReceiver()
        runCatching {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            classicDiscovering = adapter.startDiscovery()
            classicDiag = if (classicDiscovering)
                "inquiry running ~12s (classic audio/headphones appear here)"
            else "startDiscovery returned false (BT busy — retry)"
        }.onFailure { classicDiag = "discovery failed: ${it.javaClass.simpleName} ${it.message ?: ""}" }
    }
    @SuppressLint("MissingPermission", "DEPRECATION")
    private fun registerClassicReceiver() {
        if (classicReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d = intent.getParcelableExtra<BluetoothDevice>(
                            BluetoothDevice.EXTRA_DEVICE) ?: return
                        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI,
                            Short.MIN_VALUE).toInt().takeIf { it != Short.MIN_VALUE.toInt() }
                        val cls = intent.getParcelableExtra<android.bluetooth.BluetoothClass>(
                            BluetoothDevice.EXTRA_CLASS)?.deviceClass
                            ?: runCatching { d.bluetoothClass?.deviceClass ?: 0 }.getOrDefault(0)
                        val nm = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)
                            ?: runCatching { d.name }.getOrNull() ?: d.address
                        synchronized(classicSeen) { classicSeen[d.address] = ClassicDevice(
                            nm, d.address, rssi, cls,
                            bonded = runCatching { d.bondState == 12 }.getOrDefault(false),
                            type = runCatching { d.type }.getOrDefault(0)) }
                        classicDiag = "inquiry: ${synchronized(classicSeen) { classicSeen.size }} classic devices"
                    }
                    android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        classicDiscovering = false
                        classicDiag = "inquiry done: ${synchronized(classicSeen) { classicSeen.size }} classic " +
                            "(${classicDevices().count { it.isAudio }} audio) — Classic scan re-runs"
                    }
                }
            }
        }
        val f = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33)
                ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED)
            else ctx.registerReceiver(r, f)
            classicReceiver = r
        }.onFailure { classicDiag = "receiver failed: ${it.message ?: ""}" }
    }
    fun classicDevices(): List<ClassicDevice> =
        synchronized(classicSeen) { classicSeen.values.toList() }
            .sortedByDescending { it.rssi ?: -999 }
    /** BLE + classic merged one row per address; classic name/class
     *  enriches a nameless BLE row, classic-only gear gets its own row. */
    fun mergedBtSignals(): List<Signal> {
        val ble = synchronized(bleSeen) { bleSeen.values.toList() }
        val byAddr = ble.associateBy { it.id.removePrefix("ble:") }.toMutableMap()
        classicDevices().forEach { c ->
            val cur = byAddr[c.address]
            byAddr[c.address] = if (cur == null) Signal(
                "ble:${c.address}", Source.BLE, c.name,
                "${c.address} · CLASSIC ${c.classLabel} · ${BtPkgLogic.typeLabel(c.type)}" +
                    if (c.bonded) " · bonded" else " · discovered (pair in Settings)",
                c.rssi, confidence = 85)
            else cur.copy(
                label = if (cur.label == c.address && c.name != c.address) c.name else cur.label,
                detail = cur.detail + " · classic ${c.classLabel}",
                rssi = cur.rssi ?: c.rssi)
        }
        return byAddr.values.toList()
    }
    fun classicExportJson(): String =
        "{\"ok\":true,\"source\":\"core-classic-bt\",\"discovering\":$classicDiscovering," +
        "\"diag\":\"${BleExportLogic.esc(classicDiag)}\",\"count\":${classicDevices().size}," +
        "\"classic\":${BtPkgLogic.classicJson(classicDevices())}}"
    /** nRF-style advert debugger export (raw AD decode per device). */
    fun bleDebugText(): String {
        val devs = synchronized(bleDevices) { bleDevices.values.toList() }
            .sortedByDescending { it.rssi ?: -999 }
        return (listOf(BtPkgLogic.summary(classicDevices(), devs.size, classicDiscovering)) +
            devs.take(12).map { BtPkgLogic.debugLine(it) } +
            classicDevices().take(8).map {
                "CLASSIC ${it.name} ${it.address} ${it.rssi?.let { r -> "$r dBm" } ?: "—"} " +
                "${it.classLabel} bonded=${it.bonded}" }).joinToString("\n")
    }
    fun bleDevicesSnapshot(): List<BleDevice> =
        synchronized(bleDevices) { bleDevices.values.toList() }
            .sortedByDescending { it.rssi ?: -999 }
    fun bleDevice(address: String): BleDevice? =
        synchronized(bleDevices) { bleDevices[address] ?: bleDevices.values
            .firstOrNull { it.address.equals(address, true) } }

    /** Platco PR1 identity probe (v3.7.1, explicit tap only): READ-ONLY
     *  GATT reads (Device Info manufacturer/model/PnP, Battery, HID
     *  info/report-map, Generic Access name/appearance). Never writes,
     *  never bonds/pairs, never enables notifications. Bonding demanded
     *  = PENDING error; pairing stays in Settings on Cody's tap.
     *  Always disconnects/closes; 25s hard timeout. Serial masked. */
    @SuppressLint("MissingPermission", "DEPRECATION")
    fun probePlatco(address: String,
                    onProgress: (String) -> Unit,
                    onDone: (PlatcoProbeResult) -> Unit) {
        val seen = bleDevice(address)
        var result = PlatcoProbeResult(
            address = address, advertName = seen?.name ?: "",
            rssi = seen?.rssi, services = seen?.services ?: emptyList(),
            bonded = seen?.bonded ?: false)
        val errors = mutableListOf<String>()
        fun fail(msg: String) {
            errors += msg
            onDone(result.copy(errors = errors.toList()))
        }
        if (!Regex("(?i)^([0-9a-f]{2}:){5}[0-9a-f]{2}$").matches(address)) {
            fail("PENDING bad BLE address — Start scan, Refresh, probe again"); return
        }
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            fail("PENDING Bluetooth off — turn Bluetooth on, controller on/nearby, probe again"); return
        }
        if (Build.VERSION.SDK_INT >= 31 &&
            !granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            fail("PENDING BLUETOOTH_CONNECT permission — grant Nearby devices, probe again"); return
        }
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            fail("PENDING device not known to Android — Start scan near controller, Refresh"); return
        }
        result = result.copy(bonded =
            runCatching { device.bondState == BluetoothDevice.BOND_BONDED }
                .getOrDefault(result.bonded))
        val done = AtomicBoolean(false)
        val readHandled = AtomicBoolean(true)
        val queue = ArrayDeque<Pair<String, BluetoothGattCharacteristic>>()
        var gattRef: BluetoothGatt? = null
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        fun finish() {
            if (!done.compareAndSet(false, true)) return
            handler.removeCallbacksAndMessages(null)
            runCatching { gattRef?.disconnect() }
            runCatching { gattRef?.close() }
            onDone(result.copy(errors = errors.toList()))
        }
        fun readNext(gatt: BluetoothGatt) {
            if (done.get()) return
            val next = queue.removeFirstOrNull()
            if (next == null) {
                result = result.copy(gattOk = true)
                onProgress("Platco probe reads done — disconnecting")
                finish(); return
            }
            val (label, ch) = next
            if (ch.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0) {
                errors += "$label not readable (skipped, read-only probe)"
                readNext(gatt); return
            }
            readHandled.set(false)
            onProgress("Platco probe reading $label (read-only)…")
            val started = runCatching { gatt.readCharacteristic(ch) }
                .getOrDefault(false)
            if (!started) {
                errors += "$label read would not start"
                readNext(gatt)
            }
        }
        fun applyRead(short: String, value: ByteArray?) {
            when (short) {
                "2a00" -> result = result.copy(
                    deviceName = PlatcoProbeLogic.textOf(value))
                "2a01" -> result = result.copy(
                    appearance = PlatcoProbeLogic.parseAppearance(value)
                        ?: result.appearance)
                "2a29" -> result = result.copy(
                    manufacturer = PlatcoProbeLogic.textOf(value))
                "2a24" -> result = result.copy(
                    model = PlatcoProbeLogic.textOf(value))
                "2a25" -> result = result.copy(serialPresent =
                    PlatcoProbeLogic.textOf(value).isNotBlank())
                "2a26" -> result = result.copy(
                    firmware = PlatcoProbeLogic.textOf(value))
                "2a27" -> result = result.copy(
                    hardware = PlatcoProbeLogic.textOf(value))
                "2a28" -> result = result.copy(
                    software = PlatcoProbeLogic.textOf(value))
                "2a50" -> PlatcoProbeLogic.parsePnpId(value)?.let { (v, p, ver) ->
                    result = result.copy(pnpVendor = v, pnpProduct = p,
                        pnpVersion = ver) }
                "2a19" -> result = result.copy(
                    battery = PlatcoProbeLogic.parseBattery(value))
                "2a4a" -> result = result.copy(
                    hidInfo = PlatcoProbeLogic.parseHidInfo(value))
                "2a4b" -> {
                    val info = PlatcoProbeLogic.parseReportMap(value)
                    result = result.copy(reportMap = info.summary,
                        reportGamepad = info.gamepad,
                        reportJoystick = info.joystick,
                        reportKeyboardMouse = info.keyboardMouse)
                }
            }
        }
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt,
                                                 status: Int, newState: Int) {
                if (done.get()) return
                if (newState == BluetoothProfile.STATE_CONNECTED &&
                    status == BluetoothGatt.GATT_SUCCESS) {
                    onProgress("Platco probe connected — discovering services (read-only)…")
                    if (!runCatching { gatt.discoverServices() }.getOrDefault(false)) {
                        errors += "PENDING service discovery would not start — controller on/nearby, probe again"
                        finish()
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!result.gattOk) errors +=
                        "PENDING GATT disconnected status=$status — controller on/nearby, " +
                        "if bonding demanded pair in Settings on your tap, then probe again"
                    finish()
                }
            }
            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (done.get()) return
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    errors += "PENDING service discovery failed status=$status — probe again near controller"
                    finish(); return
                }
                val services = gatt.services.orEmpty()
                if (services.isNotEmpty()) result = result.copy(
                    services = services.map { it.uuid.toString() })
                PlatcoProbeLogic.READ_TARGETS.forEach { (svcShort, chShort) ->
                    val svc = services.firstOrNull {
                        PlatcoProbeLogic.shortUuid(it.uuid.toString()) == svcShort }
                    val ch = svc?.characteristics?.firstOrNull {
                        PlatcoProbeLogic.shortUuid(it.uuid.toString()) == chShort }
                    if (ch != null) queue.addLast("$svcShort/$chShort" to ch)
                }
                if (queue.isEmpty()) {
                    errors += "PENDING no readable Device Info/HID/battery characteristics found"
                    finish(); return
                }
                onProgress("Platco probe ${queue.size} read-only characteristics queued…")
                readNext(gatt)
            }
            private fun handleRead(gatt: BluetoothGatt,
                                   ch: BluetoothGattCharacteristic,
                                   value: ByteArray?, status: Int) {
                if (done.get() || !readHandled.compareAndSet(false, true)) return
                val short = PlatcoProbeLogic.shortUuid(ch.uuid.toString())
                if (status == BluetoothGatt.GATT_SUCCESS) applyRead(short, value)
                else if (status == 5 || status == 15) errors +=
                    "PENDING $short needs bonding/encryption (status=$status) — " +
                    "pair in Android Settings on your tap, then probe again (CORE never bonds)"
                else errors += "WARN $short read failed status=$status"
                readNext(gatt)
            }
            override fun onCharacteristicRead(gatt: BluetoothGatt,
                ch: BluetoothGattCharacteristic, status: Int) {
                @Suppress("DEPRECATION")
                handleRead(gatt, ch, ch.value?.copyOf(), status)
            }
            override fun onCharacteristicRead(gatt: BluetoothGatt,
                ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                handleRead(gatt, ch, value.copyOf(), status)
            }
        }
        handler.postDelayed({
            if (!done.get()) {
                errors += "PENDING Platco probe timeout 25s — controller on/nearby, probe again"
                finish()
            }
        }, 25_000L)
        onProgress("Platco probe connecting read-only GATT (no pair/write)…")
        gattRef = runCatching {
            device.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull()
        if (gattRef == null) {
            errors += "PENDING connectGatt returned null — Bluetooth on, controller nearby, probe again"
            finish()
        }
    }
    /** v4.0.6 GATT explorer (explicit tap, own/nearby device):
     *  discover ALL services, read every readable characteristic
     *  (cap GattDevLogic.MAX_READS), decode values. NEVER write,
     *  never bond, never enable notifications. Serial masked. */
    fun gattExplore(address: String, onProgress: (String) -> Unit,
                    onDone: (String) -> Unit) {
        val seen = bleDevice(address)
        val lines = mutableListOf<String>()
        lines += "GATT explore ${seen?.name ?: "?"} $address " +
            "rssi=${seen?.rssi?.toString() ?: "?"} bonded=${seen?.bonded ?: "?"}"
        lines += "read-only: no write/bond/notifications; serial masked"
        fun fail(msg: String) { lines += msg; onDone(lines.joinToString("\n")) }
        if (!Regex("(?i)^([0-9a-f]{2}:){5}[0-9a-f]{2}$").matches(address)) {
            fail("PENDING bad BLE address — scan, open row, tap GATT explore again"); return }
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) {
            fail("PENDING Bluetooth off — turn Bluetooth on, device nearby, tap again"); return }
        if (Build.VERSION.SDK_INT >= 31 &&
            !granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            fail("PENDING BLUETOOTH_CONNECT permission — grant Nearby devices, tap again"); return }
        val device = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            ?: run { fail("PENDING device not known to Android — scan near it first"); return }
        val done = AtomicBoolean(false)
        val handled = AtomicBoolean(true)
        val queue = ArrayDeque<Pair<String, BluetoothGattCharacteristic>>()
        var gattRef: BluetoothGatt? = null
        var reads = 0
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        fun finish(note: String) {
            if (!done.compareAndSet(false, true)) return
            handler.removeCallbacksAndMessages(null)
            runCatching { gattRef?.disconnect() }; runCatching { gattRef?.close() }
            lines += note
            onDone(lines.joinToString("\n"))
        }
        fun readNext(gatt: BluetoothGatt) {
            if (done.get()) return
            val next = queue.removeFirstOrNull()
            if (next == null) {
                finish("DONE GATT explore: $reads read(s), disconnected ✓"); return }
            val (label, ch) = next
            handled.set(false); reads++
            onProgress("GATT reading $label ($reads) read-only…")
            if (!runCatching { gatt.readCharacteristic(ch) }.getOrDefault(false)) {
                lines += "    $label read would not start"
                handled.set(true); readNext(gatt)
            }
        }
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt,
                                                 status: Int, newState: Int) {
                if (done.get()) return
                if (newState == BluetoothProfile.STATE_CONNECTED &&
                    status == BluetoothGatt.GATT_SUCCESS) {
                    onProgress("GATT connected — discovering services…")
                    if (!runCatching { gatt.discoverServices() }.getOrDefault(false))
                        finish("PENDING service discovery would not start — device on/nearby, tap again")
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    finish("PENDING GATT disconnected status=$status — device on/nearby; " +
                        "if bonding demanded pair in Settings on your tap, then explore again")
                }
            }
            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (done.get()) return
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finish("PENDING service discovery failed status=$status — tap again near device"); return }
                val services = gatt.services.orEmpty()
                if (services.isEmpty()) {
                    finish("PENDING no GATT services exposed (broadcast-only or needs bonding)"); return }
                services.forEach { svc ->
                    val sShort = PlatcoProbeLogic.shortUuid(svc.uuid.toString())
                    lines += GattDevLogic.serviceLine(sShort, svc.characteristics.size)
                    svc.characteristics.forEach { ch ->
                        val cShort = PlatcoProbeLogic.shortUuid(ch.uuid.toString())
                        if (GattDevLogic.readable(ch.properties) &&
                            queue.size < GattDevLogic.MAX_READS) {
                            lines += "    $cShort ${GattDevLogic.charName(cShort)} " +
                                "[${GattDevLogic.propsText(ch.properties)}] = …"
                            queue.addLast("$sShort/$cShort" to ch)
                        } else lines += GattDevLogic.charLine(cShort, ch.properties, null)
                    }
                }
                if (queue.isEmpty()) {
                    finish("DONE services listed; no readable characteristics (write/notify only — never touched)")
                    return }
                onProgress("GATT ${queue.size} readable characteristic(s) queued…")
                readNext(gatt)
            }
            private fun handle(gatt: BluetoothGatt,
                               ch: BluetoothGattCharacteristic,
                               value: ByteArray?, status: Int) {
                if (done.get() || !handled.compareAndSet(false, true)) return
                val cShort = PlatcoProbeLogic.shortUuid(ch.uuid.toString())
                val idx = lines.indexOfLast { it.contains("$cShort ") && it.endsWith("= …") }
                val text = when {
                    status == BluetoothGatt.GATT_SUCCESS ->
                        GattDevLogic.charLine(cShort, ch.properties,
                            GattDevLogic.decodeValue(cShort, value))
                    status == 5 || status == 15 ->
                        "    $cShort ${GattDevLogic.charName(cShort)} PENDING needs " +
                        "bonding/encryption (status=$status) — pair in Settings on your tap"
                    else -> "    $cShort read failed status=$status"
                }
                if (idx >= 0) lines[idx] = text else lines += text
                readNext(gatt)
            }
            override fun onCharacteristicRead(gatt: BluetoothGatt,
                ch: BluetoothGattCharacteristic, status: Int) {
                @Suppress("DEPRECATION") handle(gatt, ch, ch.value?.copyOf(), status)
            }
            override fun onCharacteristicRead(gatt: BluetoothGatt,
                ch: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                handle(gatt, ch, value.copyOf(), status)
            }
        }
        handler.postDelayed({
            if (!done.get()) finish("PENDING GATT explore timeout 25s — device on/nearby, tap again")
        }, GattDevLogic.TIMEOUT_MS)
        onProgress("GATT connecting read-only (no pair/write)…")
        gattRef = runCatching {
            device.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull()
        if (gattRef == null)
            finish("PENDING connectGatt returned null — Bluetooth on, device nearby, tap again")
    }
    @SuppressLint("MissingPermission")
    fun stopBle() {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        bleCallback?.let { runCatching { adapter.bluetoothLeScanner?.stopScan(it) } }
        bleCallback = null; bleDiag = "stopped (results $bleResults)"
    }
    /** BLE export JSON for HUB dashboard. scanSeconds>0: (re)start scan and wait. */
    fun bleExportJson(scanSeconds: Int = 0): String {
        if (scanSeconds > 0) { startBle(); Thread.sleep(scanSeconds.coerceIn(1, 20) * 1000L) }
        val st = bleStatus()
        val devices = synchronized(bleDevices) { bleDevices.values.toList() }
        return BleExportLogic.toJson(devices, "${st.state}: ${st.detail}")
    }
    /** Live BLE snapshot for the meter (v2.5.2): current advert RSSIs,
     *  no scan restart — the low-latency callback keeps this map fresh. */
    fun bleSignals(): List<Signal> =
        mergedBtSignals().sortedByDescending { it.rssi ?: -999 }
    fun tagDevices(): List<BleDevice> =
        synchronized(bleDevices) { bleDevices.values.filter { it.tagKind.isNotBlank() }
            .sortedByDescending { it.rssi ?: -999 } }
    /** Tag sniff export for HUB fusion: BLE tags + own beacon + last NFC tap. */
    fun tagExportJson(scanSeconds: Int = 0): String {
        if (scanSeconds > 0) { startBle(); Thread.sleep(scanSeconds.coerceIn(1, 20) * 1000L) }
        val tags = tagDevices()
        val fusion = TagLogic.hubLines(tags, beacon.on, nfcTagText)
            .joinToString(",") { "\"${BleExportLogic.esc(it)}\"" }
        return "{\"ok\":true,\"source\":\"core-tags\",\"count\":${tags.size}," +
            "\"tags\":${BleExportLogic.devicesJson(tags)}," +
            "\"beacon\":${TagLogic.beaconJson(beacon.on, beacon.status)}," +
            "\"nfc\":${nfcJson()},\"fusion\":[$fusion]}"
    }
    private fun channelOf(freq: Int): Int = when {
        freq in 2412..2484 -> (freq - 2407) / 5
        freq in 5000..5900 -> (freq - 5000) / 5
        freq in 5955..7115 -> (freq - 5950) / 5
        else -> 0
    }
    private fun portOpen(host: String, port: Int, ms: Int = 700): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress(host, port), ms); true } }.getOrDefault(false)
    private fun httpOk(url: String): Boolean = runCatching {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 1500; c.readTimeout = 1500
        val ok = c.responseCode in 200..499; c.disconnect(); ok }.getOrDefault(false)

    /** Tailscale + verde node + TV vantage. Works off-Wi-Fi via cellular/Tailscale. */
    private fun tailnetVerdeTv(st: MutableList<SourceStatus>): List<Signal> {
        val out = mutableListOf<Signal>()
        val vpn = runCatching { NetworkInterface.getNetworkInterfaces().toList()
            .any { it.isUp && (it.name.startsWith("tun") || it.name.startsWith("tailscale")) } }.getOrDefault(false)
        st += SourceStatus("Tailscale", if (vpn) "ok" else "unknown",
            if (vpn) "VPN interface up" else "no tun interface seen (app may still route)")
        // Cam health ONLY via Samsung tunnel end (Tailscale SSH :8022).
        if (httpOk(Ports.CAM_BASE + "/health"))
            out += Signal("verde:cam-tunnel", Source.VERDE, "127.0.0.1:18788",
                "verde cam via Tailscale SSH :8022 tunnel health OK", rssi = null, confidence = 95)
        if (portOpen("100.86.112.88", Ports.VERDE_SSH))
            out += Signal("tailscale:100.86.112.88", Source.TAILSCALE, "100.86.112.88",
                "verde ssh:8022 tailnet · web:8080", rssi = null, confidence = 95)
        val tvPorts = listOf(8008, 8443, 5555).filter { portOpen("192.168.4.23", it) }
        if (tvPorts.isNotEmpty())
            out += Signal("tv:192.168.4.23", Source.TV, "192.168.4.23",
                "BeyondTV5 vantage · open ${tvPorts.joinToString(",")}" +
                if (5555 in tvPorts) " · ADB OPEN exposure" else "", rssi = null, confidence = 90)
        st += SourceStatus("Verde/TV", "ok", "${out.size} known-node signals")
        return out
    }

    /** SSDP/UPnP discovery on own LAN (passive M-SEARCH, no control actions). */
    private fun ssdp(st: MutableList<SourceStatus>): List<Signal> {
        val out = mutableListOf<Signal>()
        runCatching {
            val msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n").toByteArray()
            MulticastSocket().use { sock ->
                sock.soTimeout = 2500
                sock.send(DatagramPacket(msg, msg.size, InetAddress.getByName("239.255.255.250"), 1900))
                val buf = ByteArray(2048)
                while (true) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try { sock.receive(pkt) } catch (e: Exception) { break }
                    val body = String(pkt.data, 0, pkt.length)
                    val server = Regex("""(?im)^SERVER:\s*(.+)""").find(body)?.groupValues?.get(1)?.trim() ?: "UPnP device"
                    val loc = Regex("""(?im)^LOCATION:\s*(.+)""").find(body)?.groupValues?.get(1)?.trim() ?: ""
                    val ip = pkt.address.hostAddress ?: continue
                    if (out.none { it.id == "ssdp:$ip" })
                        out += Signal("ssdp:$ip", Source.SSDP, ip, "$server · $loc", rssi = null, confidence = 85)
                }
            }
            st += SourceStatus("SSDP", "ok", "${out.size} UPnP responders")
        }.onFailure { st += SourceStatus("SSDP", "error", it.message ?: "ssdp failed") }
        return out
    }

    /** mDNS via NsdManager, common own-LAN service types, collected async. */
    private fun startMdns() {
        if (mdnsStarted) return; mdnsStarted = true
        runCatching {
            val nsd = ctx.getSystemService(NsdManager::class.java) ?: return
            listOf("_http._tcp", "_googlecast._tcp", "_airplay._tcp", "_ssh._tcp", "_smb._tcp").forEach { type ->
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(t: String) {}
                    override fun onDiscoveryStopped(t: String) {}
                    override fun onStartDiscoveryFailed(t: String, e: Int) {}
                    override fun onStopDiscoveryFailed(t: String, e: Int) {}
                    override fun onServiceLost(info: NsdServiceInfo) {}
                    override fun onServiceFound(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION") nsd.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(i: NsdServiceInfo, e: Int) {}
                            override fun onServiceResolved(i: NsdServiceInfo) {
                                val ip = i.host?.hostAddress ?: return
                                synchronized(mdnsSeen) { mdnsSeen["mdns:$ip:${i.port}"] = Signal(
                                    "mdns:$ip:${i.port}", Source.MDNS, ip,
                                    "${i.serviceName} · ${i.serviceType} :${i.port}", rssi = null, confidence = 88) }
                            }
                        })
                    }
                })
            }
        }
    }
    @SuppressLint("MissingPermission")
    private fun gpsStatus(st: MutableList<SourceStatus>) {
        runCatching {
            val lm = ctx.getSystemService(LocationManager::class.java)
            val loc = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { lm?.getLastKnownLocation(it) }.maxByOrNull { it.time }
            st += if (loc != null) SourceStatus("GPS", "ok",
                "stationary fix ±${loc.accuracy.toInt()}m · ${loc.provider}")
            else SourceStatus("GPS", "blocked", "no fix yet — map still plots by range")
        }.onFailure { st += SourceStatus("GPS", "error", it.message ?: "gps failed") }
    }
    /** RF diagnostics: every radio/permission that can silently yield zero data, with exact fix. */
    @SuppressLint("MissingPermission")
    fun rfDiagnosticsJson(): String {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
        val lm = ctx.getSystemService(LocationManager::class.java)
        val nfc = runCatching { NfcAdapter.getDefaultAdapter(ctx) }.getOrNull()
        val locOn = runCatching { lm?.isLocationEnabled == true }.getOrDefault(false)
        val airplane = runCatching {
            Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        }.getOrDefault(false)
        return RfLogic.diagJson(
            btPresent = adapter != null, btOn = adapter?.isEnabled == true,
            bleScan = Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_SCAN),
            bleConnect = Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_CONNECT),
            fineLoc = granted(Manifest.permission.ACCESS_FINE_LOCATION), locOn = locOn,
            wifiPresent = wm != null, wifiOn = wm?.isWifiEnabled == true,
            cellPerm = granted(Manifest.permission.READ_PHONE_STATE),
            nfcPresent = nfc != null, nfcOn = nfc?.isEnabled == true, airplane = airplane)
    }
    @SuppressLint("MissingPermission", "DEPRECATION")
    private fun wifiJson(): Pair<String, Int> {
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) return "[]" to 0
        val wm = ctx.applicationContext.getSystemService(WifiManager::class.java) ?: return "[]" to 0
        if (!wm.isWifiEnabled) return "[]" to 0
        runCatching { wm.startScan() }
        val r = runCatching { wm.scanResults.orEmpty() }.getOrDefault(emptyList())
            .sortedByDescending { it.level }
        val items = r.joinToString(",") { x ->
            "{\"ssid\":\"${BleExportLogic.esc(x.SSID.ifBlank { "(hidden)" })}\",\"bssid\":\"${x.BSSID}\"," +
            "\"rssi\":${x.level},\"freq\":${x.frequency},\"channel\":${channelOf(x.frequency)}," +
            "\"width\":${x.channelWidth},\"caps\":\"${BleExportLogic.esc(x.capabilities ?: "")}\"}"
        }
        return "[$items]" to r.size
    }
    @SuppressLint("MissingPermission")
    private fun cellJson(): Pair<String, Int> {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return "[]" to 0
        val cells = runCatching { tm.allCellInfo.orEmpty() }.getOrDefault(emptyList())
        val items = cells.mapIndexed { i, c ->
            "{\"id\":$i,\"registered\":${c.isRegistered},\"dbm\":${c.cellSignalStrength.dbm}," +
            "\"identity\":\"${BleExportLogic.esc(c.cellIdentity.toString())}\"}"
        }.joinToString(",")
        return "[$items]" to cells.size
    }
    private fun nfcJson(): String {
        val nfc = runCatching { NfcAdapter.getDefaultAdapter(ctx) }.getOrNull()
        return "{\"present\":${nfc != null},\"on\":${nfc?.isEnabled == true}," +
            "\"last_tag\":\"${BleExportLogic.esc(nfcTagText)}\"," +
            "\"note\":\"foreground reader mode: tap tag to CORE to read UID+techs\"}"
    }
    /** One RF snapshot JSON line: BLE + Wi-Fi + cell + NFC + diagnostics. Live stream = repeated lines. */
    fun rfSnapshotJson(seq: Int = 0, type: String = "rf_snapshot"): String {
        startBle()
        val ble = synchronized(bleDevices) { bleDevices.values.toList() }
        val (wifi, wifiN) = wifiJson(); val (cell, cellN) = cellJson()
        val st = bleStatus()
        return "{\"ok\":true,\"type\":\"$type\",\"source\":\"secmon-rf\",\"seq\":$seq," +
            "\"ts\":${System.currentTimeMillis()},\"ble_status\":\"${BleExportLogic.esc(st.state + ": " + st.detail)}\"," +
            "\"counts\":{\"ble\":${ble.size},\"classic\":${classicDevices().size},\"wifi\":$wifiN,\"cell\":$cellN,\"tags\":${tagDevices().size}}," +
            "\"ble\":${BleExportLogic.devicesJson(ble)},\"classic\":${BtPkgLogic.classicJson(classicDevices())},\"wifi\":$wifi,\"cell\":$cell," +
            "\"tags\":${BleExportLogic.devicesJson(tagDevices())}," +
            "\"beacon\":${TagLogic.beaconJson(beacon.on, beacon.status)}," +
            "\"nfc\":${nfcJson()},\"packetlab\":{\"source\":\"btsnoop_hci.log\"," +
            "\"export\":\"Downloads/secmon-bridge/packetlab.json\"," +
            "\"guide\":\"Packet Lab tab import; Termux btcap loop\"}," +
            "\"diagnostics\":${rfDiagnosticsJson()}}"
    }
    /** v3.7.1 always-visible BLE/NFC diagnostics for Digest card. */
    fun bleStatusPublic(): SourceStatus = bleStatus()
    fun missingRadioPerms(): List<String> = BleFixLogic.missingPerms(
        Build.VERSION.SDK_INT,
        Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_SCAN),
        Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_CONNECT),
        granted(Manifest.permission.ACCESS_FINE_LOCATION))
    fun btOn(): Boolean =
        ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    fun locOn(): Boolean = runCatching {
        ctx.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
    }.getOrDefault(false)
    fun bleDeviceCount(): Int = synchronized(bleSeen) { bleSeen.size }
    fun nfcPresentOn(): Pair<Boolean, Boolean> {
        val nfc = runCatching { NfcAdapter.getDefaultAdapter(ctx) }.getOrNull()
        return (nfc != null) to (nfc?.isEnabled == true)
    }
    private fun bleStatus(): SourceStatus {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        val locOn = runCatching { ctx.getSystemService(LocationManager::class.java)?.isLocationEnabled == true }
            .getOrDefault(false)
        val n = synchronized(bleSeen) { bleSeen.size }
        val age = if (bleLastResultAt == 0L) "no advert yet"
            else "last advert ${(System.currentTimeMillis() - bleLastResultAt) / 1000}s ago"
        return when {
            adapter == null -> SourceStatus("BLE", "blocked", "no Bluetooth adapter")
            !adapter.isEnabled -> SourceStatus("BLE", "off", "turn Bluetooth ON, then Refresh")
            Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_SCAN) ->
                SourceStatus("BLE", "blocked", "grant Nearby devices (BLUETOOTH_SCAN): Home > Health > Fix, or Settings > Apps > CORE > Permissions")
            bleFail.isNotBlank() -> SourceStatus("BLE", "error", "$bleFail · $n devices · Refresh restarts scan")
            bleCallback == null -> SourceStatus("BLE", "error", "scanner not running ($bleDiag) · Refresh restarts")
            n == 0 -> SourceStatus("BLE", "scanning",
                "0 yet · $bleDiag · $age · BT on · scan perm ok · Location ${if (locOn) "on" else "OFF (tap Fix BLE — Samsung may hide results)"} · continuous scan, keep on 10s near devices (no restart throttle)")
            else -> SourceStatus("BLE", "ok", "$n devices · $bleResults adverts · $age")
        }
    }

}
