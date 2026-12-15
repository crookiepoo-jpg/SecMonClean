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
