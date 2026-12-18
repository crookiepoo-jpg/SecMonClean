package com.example.secmon.core

/** Ports map v3.3.0 — ONE truth, Samsung end. Cam operation (control,
 *  health, stream, restart, watchdog) runs ONLY over Tailscale SSH
 *  :8022 to verde tailnet 100.86.112.88 (MagicDNS verde); the Samsung
 *  local tunnel end 127.0.0.1:18788 is the only cam endpoint CORE
 *  ever dials. No LAN cam path, no external node listener. */
object Ports {
    const val RECEIVER = 8787        // Samsung TV-event receiver
    const val PROXY = 15557          // Samsung mesh proxy status
    const val BRIDGE = 47821         // Samsung CORE Bridge (localhost)
    const val CAM_TUNNEL = 18788     // Samsung 127.0.0.1 tunnel end
    const val VERDE_SSH = 8022       // verde Termux sshd (tailnet)
    const val VERDE_WEB = 8080       // verde web
    const val TV_SSH = 8022          // TV Termux sshd
    const val TV_SSHD = 2222         // TV SimpleSSHD
    const val ADB = 5555             // flag only, left running
    const val CAM_BASE = "http://127.0.0.1:18788"
    const val CAM_ROUTE = "cam via Tailscale SSH :8022 tunnel 127.0.0.1:18788"
    val MAP = listOf(
        "samsung receiver:8787 proxy:15557 bridge:47821 cam-tunnel:18788",
        "verde ssh:8022 web:8080 (tailnet 100.86.112.88 / verde)",
        "tv ssh:8022 sshd:2222")
    fun mapLine(): String = MAP.joinToString(" · ")
    /** Hosts CORE may dial for a labelled port. cam-ssh is localhost
     *  ONLY — never verde LAN/tailnet (no LAN cam probe, ever). */
    fun probeHosts(device: String, label: String, lan: String,
                   tail: String): List<String> = when {
        label == "cam-ssh" -> listOf("127.0.0.1")
        device == "samsung" -> listOf("127.0.0.1", lan, tail)
        else -> listOf(lan, tail)
    }
}
