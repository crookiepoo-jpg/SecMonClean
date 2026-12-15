package com.example.secmon.core

enum class Source { WIFI, BLE, CELL, LAN, MDNS, SSDP, TAILSCALE, VERDE, TV }
data class Signal(
    val id: String, val source: Source, val label: String, val detail: String,
    val rssi: Int? = null, val lastSeen: Long = System.currentTimeMillis(),
    val approved: Boolean = false, val confidence: Int = 50, val sensors: String = "",
) {
    /** Rough range estimate from RSSI (metres). Honest approximation, not a fix. */
    val estRangeM: Double get() = when {
        rssi == null -> 60.0
        rssi >= -50 -> 5.0; rssi >= -65 -> 15.0; rssi >= -75 -> 35.0
        rssi >= -85 -> 70.0; else -> 140.0
    }
}
data class SourceStatus(val name: String, val state: String, val detail: String)
data class TimelineEvent(val ts: Long, val kind: String, val text: String)
data class ShellJob(val id: String, val cmd: String, var state: String = "queued", var output: String = "", var exit: Int? = null)

/** One Bluetooth device from SecMon scan: BLE advertising + classic/bonded. */
data class BleDevice(
    val name: String, val address: String, val rssi: Int? = null,
    val kind: String = "BLE", val services: List<String> = emptyList(),
    val manufacturer: String = "", val txPower: Int? = null,
    val connectable: Boolean? = null, val bonded: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis(),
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
    fun toJson(devices: List<BleDevice>, status: String): String {
        val items = devices.sortedByDescending { it.rssi ?: -999 }.joinToString(",") { d ->
            val svcs = d.services.joinToString(",") { "\"${esc(it)}\"" }
            "{\"name\":\"${esc(d.name)}\",\"address\":\"${esc(d.address)}\"," +
            "\"rssi\":${d.rssi?.toString() ?: "null"},\"kind\":\"${esc(d.kind)}\"," +
            "\"services\":[$svcs],\"manufacturer\":\"${esc(d.manufacturer)}\"," +
            "\"tx\":${d.txPower?.toString() ?: "null"}," +
            "\"connectable\":${d.connectable?.toString() ?: "null"}," +
            "\"bonded\":${d.bonded},\"last_seen\":${d.lastSeen}}"
        }
        return "{\"ok\":true,\"source\":\"secmon-ble\",\"status\":\"${esc(status)}\"," +
            "\"count\":${devices.size},\"devices\":[$items]}"
    }
}
