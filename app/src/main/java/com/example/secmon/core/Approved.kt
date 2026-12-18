package com.example.secmon.core

/** Approved own network/extenders/devices (v1.2.9).
 *  Approved = mine: hidden from OSINT Map clutter + Home attention noise,
 *  but STILL shown in Pentest findings and Network/LAN (labelled Approved/mine).
 *  Pentest is never suppressed — real exposure on own gear must stay visible. */

data class ConnectionInfo(val ssid: String = "", val bssid: String = "", val ip: String = "", val gateway: String = "")

data class ApprovedSet(
    val bssids: Set<String> = emptySet(),
    val ssids: Set<String> = emptySet(),
    val macs: Set<String> = emptySet(),
    val ips: Set<String> = emptySet(),
    val ids: Set<String> = emptySet(),
) {
    val count: Int get() = bssids.size + ssids.size + macs.size + ips.size + ids.size
    fun normalized() = ApprovedSet(
        bssids.map { it.lowercase().trim().replace("-", ":") }.filter { it.isNotBlank() }.toSet(),
        ssids.map { it.trim().removeSurrounding("\"") }.filter { it.isNotBlank() && it != "(hidden)" }.toSet(),
        macs.map { it.lowercase().trim().replace("-", ":") }.filter { it.isNotBlank() }.toSet(),
        ips.map { it.trim() }.filter { it.isNotBlank() }.toSet(),
        ids.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet(),
    )
    operator fun plus(o: ApprovedSet): ApprovedSet = ApprovedSet(
        bssids + o.bssids, ssids + o.ssids, macs + o.macs, ips + o.ips, ids + o.ids).normalized()
    operator fun minus(o: ApprovedSet): ApprovedSet = ApprovedSet(
        bssids - o.normalized().bssids, ssids - o.normalized().ssids,
        macs - o.normalized().macs, ips - o.normalized().ips, ids - o.normalized().ids).normalized()
}

data class MineCandidate(
    val kind: String,          // AP | Gateway | LAN host | This phone
    val label: String,
    val detail: String,
    val approval: ApprovedSet,
)

object ApprovedLogic {
    private val MAC_RE = Regex("([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}")
    private val IP_RE = Regex("\\b(\\d{1,3}\\.){3}\\d{1,3}\\b")

    fun macOf(s: Signal): String =
        MAC_RE.find(s.id)?.value?.lowercase()?.replace("-", ":") ?: MAC_RE.find(s.detail)?.value?.lowercase()?.replace("-", ":") ?: ""
    fun ipOf(s: Signal): String =
        IP_RE.find(s.label)?.value ?: IP_RE.find(s.id)?.value ?: IP_RE.find(s.detail)?.value ?: ""

    /** Approval keys for one signal (for approve/unapprove per row). */
    fun approvalFor(s: Signal): ApprovedSet = when (s.source) {
        Source.WIFI -> ApprovedSet(
            bssids = setOfNotNull(macOf(s).ifBlank { null }),
            ssids = if (s.label.isNotBlank() && s.label != "(hidden)") setOf(s.label.trim()) else emptySet(),
            ids = setOf(s.id)).normalized()
        Source.LAN -> ApprovedSet(
            ips = setOfNotNull(ipOf(s).ifBlank { null }),
            macs = setOfNotNull(macOf(s).ifBlank { null }),
            ids = setOf(s.id)).normalized()
        else -> ApprovedSet(
            macs = setOfNotNull(macOf(s).ifBlank { null }), ids = setOf(s.id)).normalized()
    }

    fun isApproved(s: Signal, a: ApprovedSet): Boolean {
        // Known-mine: Platco PR1 is Cody's Xbox controller (approved/mine,
        // hidden OSINT/Home only, still shown Network/Pentest).
        if ("platco" in (s.label + " " + s.detail).lowercase()) return true
        val n = a.normalized()
        if (s.id.lowercase() in n.ids) return true
        val mac = macOf(s)
        if (mac.isNotBlank() && (mac in n.bssids || mac in n.macs)) return true
        if (s.source == Source.WIFI && s.label.trim().removeSurrounding("\"") in n.ssids) return true
        val ip = ipOf(s)
        if (ip.isNotBlank() && ip in n.ips) return true
        return false
    }

    fun candidateApproved(c: MineCandidate, a: ApprovedSet): Boolean {
        val n = a.normalized(); val k = c.approval.normalized()
        return (k.bssids.isNotEmpty() && k.bssids.all { it in n.bssids }) ||
            (k.ips.isNotEmpty() && k.ips.all { it in n.ips }) ||
            (k.ids.isNotEmpty() && k.ids.all { it in n.ids })
    }

    /** OSINT Map + Home attention view: approved mine removed. Network/LAN and
     *  Pentest deliberately do NOT use this — they show everything. */
    fun visibleOutsideLan(signals: List<Signal>, a: ApprovedSet): List<Signal> =
        signals.filter { !isApproved(it, a) }

    /** Identify my network + extenders + LAN hosts from current connection + scan.
     *  Same-SSID BSSIDs = mesh/extenders; connected BSSID always included even
     *  if SSID hidden; gateway + LAN hosts listed for approve-all or pick. */
    fun identifyMine(signals: List<Signal>, conn: ConnectionInfo): List<MineCandidate> {
        val out = mutableListOf<MineCandidate>()
        val ssid = conn.ssid.trim().removeSurrounding("\"")
        val bssid = conn.bssid.lowercase().trim()
        val wifi = signals.filter { it.source == Source.WIFI }
        val mineAps = wifi.filter { s ->
            (ssid.isNotBlank() && ssid != "<unknown ssid>" && s.label.trim() == ssid) ||
                (bssid.isNotBlank() && macOf(s) == bssid)
        }
        mineAps.sortedByDescending { it.rssi ?: -999 }.forEach { s ->
            val connected = bssid.isNotBlank() && macOf(s) == bssid
            out += MineCandidate(
                if (connected) "AP (connected)" else "AP / extender",
                s.label, "${s.detail} · ${s.rssi ?: "?"} dBm", approvalFor(s))
        }
        if (mineAps.isEmpty() && bssid.isNotBlank()) {
            out += MineCandidate("AP (connected)", ssid.ifBlank { "(hidden)" }, bssid,
                ApprovedSet(bssids = setOf(bssid),
                    ssids = if (ssid.isNotBlank() && ssid != "<unknown ssid>") setOf(ssid) else emptySet()))
        }
        if (conn.gateway.isNotBlank()) {
            out += MineCandidate("Gateway", conn.gateway, "router / gateway",
                ApprovedSet(ips = setOf(conn.gateway), ids = setOf("lan:${conn.gateway}")))
        }
        if (conn.ip.isNotBlank()) {
            out += MineCandidate("This phone", conn.ip, "self",
                ApprovedSet(ips = setOf(conn.ip), ids = setOf("lan:${conn.ip}")))
        }
        signals.filter { it.source == Source.LAN }
            .filter { ipOf(it) != conn.gateway && ipOf(it) != conn.ip }
            .sortedBy { ipOf(it).substringAfterLast('.').toIntOrNull() ?: 0 }
            .forEach { s ->
                out += MineCandidate("LAN host", s.label, s.detail, approvalFor(s))
            }
        return out.distinctBy { it.kind + it.label + it.detail }
    }

    fun describe(a: ApprovedSet): String {
        val n = a.normalized()
        if (n.count == 0) return "nothing approved yet — run: approve mine"
        return buildString {
            append("approved/mine: ${n.count} keys")
            if (n.ssids.isNotEmpty()) append("\nSSIDs: ${n.ssids.sorted().joinToString()}")
            if (n.bssids.isNotEmpty()) append("\nBSSIDs: ${n.bssids.sorted().joinToString()}")
            if (n.ips.isNotEmpty()) append("\nIPs: ${n.ips.sorted().joinToString()}")
            if (n.macs.isNotEmpty()) append("\nMACs: ${n.macs.sorted().joinToString()}")
            append("\nShown in Pentest + Network/LAN; hidden from OSINT Map + Home attention.")
        }
    }
}
