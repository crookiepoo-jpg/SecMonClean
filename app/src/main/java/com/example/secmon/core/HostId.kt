package com.example.secmon.core

/** v4.1.31 Host identity — the ONE classifier for every source/IP/signal
 *  in the app. label() returns who / what / why plus a canonical category
 *  (cat) that drives a single app-wide color system. Known mesh devices
 *  come from MeshGuardLogic.DEVICES so labels stay in sync; well-known
 *  infrastructure (PCAPdroid capture tun, gateway, DNS, broadcast) is
 *  named; the rest is classified by range. Identification only — never
 *  probes.
 *
 *  Categories (cat) — stable keys the UI maps to colors:
 *    MINE       your named mesh devices
 *    TAILNET    your Tailscale peers (not in the named mesh)
 *    INFRA      gateway, DNS, capture interface, loopback
 *    LAN        other devices on your private network
 *    DISCOVERY  multicast / broadcast / link-local (mDNS, SSDP, DHCP)
 *    EXTERNAL   public internet hosts
 *    UNKNOWN    unrecognized */
data class HostLabel(
    val name: String, val kind: String, val why: String, val cat: String,
) {
    val tag: String get() = "$name · $kind"
}

object HostId {
    val CATEGORIES = listOf("MINE", "TAILNET", "INFRA", "LAN",
        "DISCOVERY", "EXTERNAL", "UNKNOWN")

    fun label(ipRaw: String): HostLabel {
        val ip = ipRaw.trim().substringBefore(":").substringBefore("/")
        if (ip.isBlank()) return HostLabel("—", "unknown", "no address on this frame", "UNKNOWN")

        // 1) Known mesh devices (LAN or tailnet) — authoritative
        MeshGuardLogic.DEVICES.firstOrNull { it.lan == ip || it.tail == ip }?.let {
            val where = if (it.tail == ip) "tailnet" else "LAN"
            return HostLabel(it.name, "your device",
                "mesh node '${it.id}' on your $where ($ip)", "MINE")
        }

        // 2) Well-known infrastructure
        when {
            ip.startsWith("10.215.173.") ->
                return HostLabel("PCAPdroid", "capture interface",
                    "PCAPdroid's own VPN tun — the local side of every captured " +
                    "flow, not a remote host", "INFRA")
            ip == "127.0.0.1" || ip == "::1" ->
                return HostLabel("This device", "loopback",
                    "traffic that never left the phone", "INFRA")
            ip == "192.168.4.1" ->
                return HostLabel("Router / gateway", "infrastructure",
                    "your LAN gateway — baseline it in Scan ▸ Gateway/AP", "INFRA")
            ip == "100.100.100.100" ->
                return HostLabel("Tailscale MagicDNS", "infrastructure",
                    "Tailscale's resolver for your tailnet — expected", "INFRA")
            ip == "255.255.255.255" ->
                return HostLabel("Broadcast", "LAN broadcast",
                    "sent to everyone on the LAN (DHCP, ARP, discovery)", "DISCOVERY")
        }

        // 3) Classify by range
        val p = ip.split(".").map { it.toIntOrNull() ?: -1 }
        if (p.size == 4 && p.none { it < 0 } && p.all { it in 0..255 }) {
            return when {
                p[0] in 224..239 -> HostLabel("Multicast $ip", "multicast",
                    "group traffic — mDNS/SSDP/discovery, usually apps & smart devices",
                    "DISCOVERY")
                p[0] == 169 && p[1] == 254 -> HostLabel("Link-local $ip", "link-local",
                    "self-assigned (no DHCP) — isolated to this link", "DISCOVERY")
                p[0] == 100 && p[1] in 64..127 -> HostLabel("Tailnet peer $ip", "your tailnet",
                    "a device on your Tailscale network (outside the named mesh)", "TAILNET")
                p[0] == 10 || (p[0] == 192 && p[1] == 168) ||
                    (p[0] == 172 && p[1] in 16..31) -> HostLabel("LAN host $ip", "local device",
                    "another device on your private network — identify it in Scan ▸ LAN", "LAN")
                else -> HostLabel("External $ip", "internet host",
                    "a public internet address — metadata only, never probed; " +
                    "the port/service tells you what it is", "EXTERNAL")
            }
        }
        return HostLabel(ip, "unknown", "unrecognized address format", "UNKNOWN")
    }

    /** Compact inline tag for a row, e.g. "verde · your device". */
    fun tag(ip: String): String = label(ip).tag

    /** Canonical category for an IP — drives the app-wide color system. */
    fun cat(ip: String): String = label(ip).cat
}
