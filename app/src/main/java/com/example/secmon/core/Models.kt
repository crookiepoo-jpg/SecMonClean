package com.example.secmon.core

enum class Source { WIFI, BLE, CELL, LAN, MDNS, SSDP, TAILSCALE, VERDE, TV }
data class Signal(
    val id: String, val source: Source, val label: String, val detail: String,
    val rssi: Int? = null, val lastSeen: Long = System.currentTimeMillis(),
    val approved: Boolean = false, val confidence: Int = 50, val sensors: String = "",
    /** v4.0.13 full enumeration: every field the lane's OS API exposes. */
    val fields: List<Pair<String, String>> = emptyList(),
) {
    fun enumText(): String = EnumLogic.fieldText(fields)
    /** Rough range estimate from RSSI (metres). Honest approximation, not a fix. */
    val estRangeM: Double get() = when {
        rssi == null -> 60.0
        rssi >= -50 -> 5.0; rssi >= -65 -> 15.0; rssi >= -75 -> 35.0
        rssi >= -85 -> 70.0; else -> 140.0
    }
}
data class SourceStatus(val name: String, val state: String, val detail: String)
data class TimelineEvent(val ts: Long, val kind: String, val text: String)
data class ShellJob(val id: String, val cmd: String, @Volatile var state: String = "queued",
    @Volatile var output: String = "", @Volatile var exit: Int? = null, val label: String = "",
    val queuedAt: Long = System.currentTimeMillis(),
    @Volatile var startedAt: Long = 0, @Volatile var finishedAt: Long = 0,
    var seq: Long = 0)

/** One Bluetooth device from SecMon scan: BLE advertising + classic/bonded. */
data class BleDevice(
    val name: String, val address: String, val rssi: Int? = null,
    val kind: String = "BLE", val services: List<String> = emptyList(),
    val manufacturer: String = "", val txPower: Int? = null,
    val connectable: Boolean? = null, val bonded: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis(),
    val tagKind: String = "", val serviceData: String = "",
    // v2.9 nRF-style debugger fields
    val rawAdv: String = "", val nameSource: String = "",
    val phy: String = "", val legacy: Boolean? = null,
    // v4.0.13 full enumeration
    val flags: Int = -1, val solicitation: List<String> = emptyList(),
    val appearance: Int = -1, val firstSeen: Long = System.currentTimeMillis(),
    val advertCount: Int = 1, val intervalMs: Long = 0,
)
/** Pure JSON export for HUB dashboard import (unit-testable, no Android deps). */
object BleExportLogic {
    fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", " ").replace("\r", " ")
    fun kindOf(services: List<String>, manufacturer: String, bonded: Boolean): String {
        val s = services.joinToString(" ").lowercase()
        return when {
            "1812" in s || "hid" in s -> "HID keyboard/mouse"
            "180d" in s -> "heart-rate"
            "180f" in s -> "battery-service"
            "180a" in s -> "device-info"
            "fe9f" in s || "fd6f" in s -> "tracker/exposure-notification"
            "feaa" in s -> "beacon (Eddystone)"
            "004c" in manufacturer.lowercase() -> "Apple device/beacon"
            bonded -> "bonded classic/dual"
            else -> "BLE peripheral"
        }
    }
    fun devicesJson(devices: List<BleDevice>): String {
        val items = devices.sortedByDescending { it.rssi ?: -999 }.joinToString(",") { d ->
            val svcs = d.services.joinToString(",") { "\"${esc(it)}\"" }
            val sol = d.solicitation.joinToString(",") { "\"${esc(it)}\"" }
            "{\"name\":\"${esc(d.name)}\",\"address\":\"${esc(d.address)}\"," +
            "\"rssi\":${d.rssi?.toString() ?: "null"},\"kind\":\"${esc(d.kind)}\"," +
            "\"services\":[$svcs],\"manufacturer\":\"${esc(d.manufacturer)}\"," +
            "\"tx\":${d.txPower?.toString() ?: "null"}," +
            "\"connectable\":${d.connectable?.toString() ?: "null"}," +
            "\"tag\":\"${esc(d.tagKind)}\",\"service_data\":\"${esc(d.serviceData)}\"," +
            "\"bonded\":${d.bonded},\"last_seen\":${d.lastSeen}," +
            "\"raw_adv\":\"${esc(d.rawAdv)}\",\"name_source\":\"${esc(d.nameSource)}\"," +
            "\"phy\":\"${esc(d.phy)}\",\"legacy\":${d.legacy?.toString() ?: "null"}," +
            "\"flags\":\"${esc(EnumLogic.advFlags(d.flags))}\"," +
            "\"appearance\":\"${esc(EnumLogic.appearanceLabel(d.appearance))}\"," +
            "\"solicitation\":[$sol]," +
            "\"service_names\":\"${esc(EnumLogic.serviceList(d.services))}\"," +
            "\"first_seen\":${d.firstSeen},\"advert_count\":${d.advertCount}," +
            "\"interval_ms\":${d.intervalMs}}"
        }
        return "[$items]"
    }
    fun toJson(devices: List<BleDevice>, status: String): String =
        "{\"ok\":true,\"source\":\"secmon-ble\",\"status\":\"${esc(status)}\",\"count\":${devices.size},\"devices\":${devicesJson(devices)}}"
}

/** Pure RF diagnostics/fix logic for live BLE/Wi-Fi/cell/NFC pull (unit-testable). */
object RfLogic {
    fun fixes(btPresent: Boolean, btOn: Boolean, bleScan: Boolean, fineLoc: Boolean,
              locOn: Boolean, wifiOn: Boolean, nfcPresent: Boolean, nfcOn: Boolean): List<String> {
        val f = mutableListOf<String>()
        if (!btPresent) f += "No Bluetooth hardware detected"
        else if (!btOn) f += "Turn Bluetooth ON: Settings > Connected devices > Bluetooth"
        if (!bleScan) f += "Grant Nearby devices/Bluetooth scan: Settings > Apps > SecMon > Permissions > Nearby devices > Allow"
        if (!fineLoc) f += "Grant Precise location (Wi-Fi/BLE scan results): Settings > Apps > SecMon > Permissions > Location > Allow only while in use + Precise"
        if (!locOn) f += "Turn Location ON: swipe down > Location (Android hides Wi-Fi/BLE scan results when off)"
        if (!wifiOn) f += "Turn Wi-Fi ON for Wi-Fi RF scan (BLE/cell/NFC still work off-Wi-Fi)"
        if (nfcPresent && !nfcOn) f += "Turn NFC ON: Settings > Connected devices > Connection preferences > NFC"
        if (!nfcPresent) f += "NFC not present on this device (status only, no tag reads)"
        return f
    }
    fun diagJson(btPresent: Boolean, btOn: Boolean, bleScan: Boolean, bleConnect: Boolean,
                 fineLoc: Boolean, locOn: Boolean, wifiPresent: Boolean, wifiOn: Boolean,
                 cellPerm: Boolean, nfcPresent: Boolean, nfcOn: Boolean, airplane: Boolean): String {
        val fx = fixes(btPresent, btOn, bleScan, fineLoc, locOn, wifiOn, nfcPresent, nfcOn)
            .joinToString(",") { "\"${BleExportLogic.esc(it)}\"" }
        return "{\"bluetooth_present\":$btPresent,\"bluetooth_on\":$btOn,\"ble_scan_perm\":$bleScan," +
            "\"ble_connect_perm\":$bleConnect,\"fine_location_perm\":$fineLoc,\"location_on\":$locOn," +
            "\"wifi_present\":$wifiPresent,\"wifi_on\":$wifiOn,\"cell_perm\":$cellPerm," +
            "\"nfc_present\":$nfcPresent,\"nfc_on\":$nfcOn,\"airplane\":$airplane,\"fixes\":[$fx]}"
    }
}
