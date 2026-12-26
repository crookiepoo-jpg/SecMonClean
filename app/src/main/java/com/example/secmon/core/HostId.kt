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
                else -> {
                    val svc = publicService(p)
                    if (svc != null) HostLabel("$svc ($ip)", "known service",
                        "$svc — a well-known provider. Expected for apps that legitimately use it; " +
                        "still verify it's an app you actually run.", "EXTERNAL")
                    else HostLabel("External $ip", "UNVERIFIED internet host",
                        "public address not matched to a known provider — confirm which app is talking " +
                        "to it (tap to resolve its DNS name); unexpected = investigate.", "EXTERNAL")
                }
            }
        }
        return HostLabel(ip, "unknown", "unrecognized address format", "UNKNOWN")
    }

    /** Best-effort owner of a well-known public IP range (offline heuristic).
     *  Cloud ranges host many tenants, so these name the PROVIDER, not the app. */
    private fun publicService(p: List<Int>): String? {
        val a = p[0]; val b = p[1]; val c = p[2]
        return when {
            a == 17 -> "Apple"
            a == 8 && b == 8 && c == 8 -> "Google DNS"
            a == 8 && b == 8 && c == 4 -> "Google DNS"
            a == 1 && b == 1 && c == 1 -> "Cloudflare DNS"
            a == 1 && b == 0 && c == 0 -> "Cloudflare DNS"
            a == 9 && b == 9 && c == 9 -> "Quad9 DNS"
            a == 208 && b == 67 -> "OpenDNS"
            // Google / GCP
            a == 142 && b == 250 -> "Google"; a == 172 && b in 217..253 -> "Google"
            a == 216 && b == 58 -> "Google"; a == 209 && b == 85 -> "Google"
            a == 74 && b == 125 -> "Google"; a == 64 && b == 233 -> "Google"
            a == 173 && b == 194 -> "Google"; a == 35 && b in 190..247 -> "Google Cloud"
            // Cloudflare
            a == 104 && b in 16..31 -> "Cloudflare"; a == 172 && b in 64..71 -> "Cloudflare"
            a == 162 && b == 158 -> "Cloudflare"; a == 188 && b == 114 -> "Cloudflare"
            // Meta / Facebook / Instagram / WhatsApp
            a == 157 && b == 240 -> "Meta (Facebook/IG/WhatsApp)"
            a == 31 && b == 13 -> "Meta"; a == 69 && b == 171 -> "Meta"; a == 179 && b == 60 -> "Meta"
            // Microsoft / Azure
            a == 13 && b in 64..107 -> "Microsoft/Azure"; a == 20 -> "Microsoft/Azure"
            a == 40 -> "Microsoft/Azure"; a == 52 && b in 96..255 -> "Microsoft/Azure"
            // Amazon AWS
            a == 54 -> "Amazon AWS"; a == 3 -> "Amazon AWS"; a == 18 -> "Amazon AWS"
            a == 52 -> "Amazon AWS"; a == 99 && b in 77..87 -> "Amazon CloudFront"
            // CDNs
            a == 151 && b == 101 -> "Fastly CDN"; a == 23 && b in 32..79 -> "Akamai CDN"
            a == 104 && b in 64..127 -> "Akamai CDN"
            // Comms
            a == 140 && b == 82 -> "GitHub"; a == 199 && b == 232 -> "Fastly (Reddit/GitHub)"
            else -> null
        }
    }

    /** Compact inline tag for a row, e.g. "verde · your device". */
    fun tag(ip: String): String = label(ip).tag

    /** Canonical category for an IP — drives the app-wide color system. */
    fun cat(ip: String): String = label(ip).cat
}
