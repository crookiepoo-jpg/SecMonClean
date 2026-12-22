package com.example.secmon.core

/** Hardcore discovery fusion: same device seen by several sensors = one card,
 *  higher confidence. Merge key = IP if present, else MAC/BSSID, else id.
 *  Own-network discovery only; no deauth, no tracking other people. */
object FusionLogic {
    private val IP_RE = Regex("""\b(\d{1,3}\.){3}\d{1,3}\b""")
    private val MAC_RE = Regex("([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}")
    fun keyOf(s: Signal): String {
        // Node tunnel end is Samsung loopback, but the device is verde:
        // fuse tunnel/SSH/web sightings with verde LAN/tailnet sightings
        // under verde's identity-seed key, never as a separate host.
        val t = "${s.id} ${s.label} ${s.detail}".lowercase()
        if (s.source == Source.VERDE || t.contains("verde:node-tunnel") ||
            t.contains("node-ssh") || t.contains("node-tunnel") ||
            t.contains("192.168.4.26") || t.contains("100.86.112.88"))
            return "192.168.4.26"
        return IP_RE.find(s.label)?.value ?: IP_RE.find(s.id)?.value
            ?: IP_RE.find(s.detail)?.value
            ?: MAC_RE.find(s.id)?.value?.lowercase()
            ?: MAC_RE.find(s.detail)?.value?.lowercase() ?: s.id
    }
    fun fuse(signals: List<Signal>): List<Signal> =
        signals.groupBy { keyOf(it) }.values.map { group ->
            val best = group.maxByOrNull { it.confidence } ?: group.first()
            val sensors = group.map { it.source.name }.distinct()
            val conf = (best.confidence + (sensors.size - 1) * 15).coerceAtMost(99)
            best.copy(confidence = conf, sensors = sensors.joinToString("+"),
                detail = group.joinToString(" | ") { "${it.source}: ${it.detail}" }.take(300),
                approved = group.any { it.approved },
                rssi = group.mapNotNull { it.rssi }.maxOrNull() ?: best.rssi)
        }.sortedWith(compareByDescending<Signal> { it.confidence }.thenByDescending { it.rssi ?: -999 })
    fun modeLabel(wifiOn: Boolean, tailnet: Boolean): String = when {
        wifiOn && tailnet -> "Wi-Fi + Tailscale"
        wifiOn -> "Wi-Fi LAN"
        tailnet -> "OFF-Wi-Fi: cellular + Tailscale + BLE/cell"
        else -> "OFF-Wi-Fi: cellular + BLE/cell only"
    }
}
