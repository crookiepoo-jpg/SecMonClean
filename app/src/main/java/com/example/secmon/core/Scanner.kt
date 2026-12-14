package com.example.secmon.core

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.net.InetAddress

/** All discovery in one place. Each source reports honest status; failures are data, not silence. */
class Scanner(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile var signals: List<Signal> = emptyList(); private set
    @Volatile var statuses: List<SourceStatus> = emptyList(); private set
    private var bleCallback: ScanCallback? = null
    private val bleSeen = mutableMapOf<String, Signal>()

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

    fun scanOnce(onDone: () -> Unit = {}) {
        scope.launch {
            val out = mutableListOf<Signal>(); val st = mutableListOf<SourceStatus>()
            out += wifi(st); out += cell(st); out += lan(st); out += bleSeen.values
            st += bleStatus()
            signals = out.sortedByDescending { it.rssi ?: -999 }
            statuses = st
            withContext(Dispatchers.Main) { onDone() }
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
                    "${r.BSSID} · ${r.frequency} MHz · ${r.capabilities}", r.level)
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
                    c.cellIdentity.toString(), c.cellSignalStrength.dbm)
            }
        }.getOrElse { st += SourceStatus("Cell", "error", it.message ?: "no cell info"); emptyList() }
    }

    private fun lan(st: MutableList<SourceStatus>): List<Signal> {
        val found = mutableListOf<Signal>()
        runCatching {
            val wm = ctx.applicationContext.getSystemService(WifiManager::class.java)
            @Suppress("DEPRECATION") val ip = wm.connectionInfo.ipAddress
            if (ip == 0) { st += SourceStatus("LAN", "blocked", "not on Wi-Fi"); return emptyList() }
            val base = "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}."
            val jobs = (1..254).map { host ->
                scope.async {
                    val addr = InetAddress.getByName(base + host)
                    if (addr.isReachable(250)) Signal("lan:$base$host", Source.LAN, base + host,
                        addr.canonicalHostName ?: "host", null) else null
                }
            }
            runBlocking { jobs.awaitAll().filterNotNull().also { found += it } }
            st += SourceStatus("LAN", "ok", "${found.size} hosts on ${base}0/24")
        }.onFailure { st += SourceStatus("LAN", "error", it.message ?: "sweep failed") }
        return found
    }

    @SuppressLint("MissingPermission")
    fun startBle() {
        if (Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_SCAN)) return
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!adapter.isEnabled) return
        val cb = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) {
                val name = runCatching { result.device.name }.getOrNull() ?: result.device.address
                bleSeen["ble:${result.device.address}"] = Signal(
                    "ble:${result.device.address}", Source.BLE, name,
                    "${result.device.address} · ${result.scanRecord?.serviceUuids?.size ?: 0} services", result.rssi)
            }
        }
        bleCallback = cb
        runCatching { adapter.bluetoothLeScanner?.startScan(cb) }
    }
    @SuppressLint("MissingPermission")
    fun stopBle() {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        bleCallback?.let { runCatching { adapter.bluetoothLeScanner?.stopScan(it) } }
        bleCallback = null
    }
    private fun bleStatus(): SourceStatus {
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        return when {
            adapter == null -> SourceStatus("BLE", "blocked", "no Bluetooth")
            !adapter.isEnabled -> SourceStatus("BLE", "off", "turn Bluetooth on")
            Build.VERSION.SDK_INT >= 31 && !granted(Manifest.permission.BLUETOOTH_SCAN) ->
                SourceStatus("BLE", "blocked", "Bluetooth scan permission needed")
            else -> SourceStatus("BLE", "ok", "${bleSeen.size} devices")
        }
    }
}
