package com.example.secmon.core

/** Ports map v3.9.7 — ONE truth, Tailscale-first (2026-12-19 ACL).
 *  Samsung = admin/control, outbound to verde/tv/muse. Inbound to
 *  Samsung is ACL-blocked on every port except muse -> tcp:8795
 *  (termux-mcp-ts, approval-gated). Muse reaches verde/tv directly
 *  over the tailnet (SSH :8022, key installed). No reverse tunnels
 *  (ACL-dead), no LAN fallback for control probes: verde/tv are
 *  dialed at tailnet addresses only, Samsung services at loopback.
 *  v4.0.20: verde cam REMOVED — DVR is the camera source,
 *  verde is server/node only. Node runs ONLY over Tailscale SSH
 *  :8022 to verde 100.86.112.88; Samsung local tunnel end
 *  127.0.0.1:18788 (node-tunnel) is the only node endpoint
 *  CORE ever dials. No cam-tunnel port exists any more. LAN addresses remain identity/scan
 *  labels only, never a control route. */
object Ports {
    const val RECEIVER = 8787        // Samsung TV-event receiver
    const val PROXY = 15557          // Samsung mesh proxy status
    const val BRIDGE = 47821         // Samsung CORE Bridge (localhost)
    const val NODE_TUNNEL = 18788     // Samsung 127.0.0.1 node tunnel end (was cam-tunnel, removed v4.0.20)
    const val VERDE_SSH = 8022       // verde Termux sshd (tailnet)
    const val VERDE_WEB = 8080       // verde web
    const val TV_SSH = 8022          // TV Termux sshd
    const val TV_SSHD = 2222         // TV SimpleSSHD
    const val ADB = 5555             // flag only, left running
    const val MCP = 8795             // Samsung termux-mcp-ts (muse only, ACL)
    const val SAMSUNG_TAIL = "100.68.211.98"
    const val VERDE_TAIL = "100.86.112.88"
    const val TV_TAIL = "100.80.21.46"
    const val MUSE_TAIL = "100.80.90.121"
    const val NODE_BASE = "http://127.0.0.1:18788"
    const val NODE_ROUTE = "node via Tailscale SSH :8022 tunnel 127.0.0.1:18788 · DVR is camera source, verde server only"
    val MAP = listOf(
        "samsung admin outbound; inbound blocked except muse MCP:8795",
        "samsung receiver:8787 proxy:15557 bridge:47821 node-tunnel:18788 (loopback)",
        "verde ssh:8022 web:8080 (tailnet 100.86.112.88 / verde)",
        "tv ssh:8022 sshd:2222 (tailnet 100.80.21.46 / tv)",
        "muse 100.80.90.121 -> verde/tv ssh direct; -> samsung tcp:8795 only",
        "reverse tunnels REMOVED; no LAN control fallback")
    fun mapLine(): String = MAP.joinToString(" · ")
    /** Hosts CORE may dial for a labelled port (v3.9.7 tailnet-only).
     *  node-ssh + Samsung services: loopback ONLY (inbound to Samsung
     *  is ACL-blocked except muse MCP; CORE is on Samsung, so it
     *  never needs Samsung LAN/tailnet to reach itself). verde/tv:
     *  tailnet ONLY — LAN is a scan/identity label, never a fallback
     *  control route. `lan` is accepted for call-site compatibility
     *  and deliberately unused. */
    fun probeHosts(device: String, label: String, lan: String,
                   tail: String): List<String> = when {
        label == "node-ssh" -> listOf("127.0.0.1")
        device == "samsung" -> listOf("127.0.0.1")
        tail.isNotBlank() -> listOf(tail)
        else -> emptyList()
    }
    /** ACL verdict mirror (saved 2026-12-19): who may dial whom. */
    fun aclAllows(src: String, dst: String, port: Int): Boolean = when {
        src == "samsung" -> dst in setOf("verde", "tv", "muse")
        dst == "samsung" -> src == "muse" && port == MCP
        src in setOf("verde", "tv", "muse") ->
            dst in setOf("verde", "tv", "muse")
        else -> false
    }
}
