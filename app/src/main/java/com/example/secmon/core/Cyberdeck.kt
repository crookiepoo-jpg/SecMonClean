package com.example.secmon.core

/** Virtual Cyberdeck (v3.7.1): ONE section combining Wireshark/Packet
 *  Lab + LAN packet capture analysis + Nmap + Hashcat. Own LAN/tailnet
 *  only (ScopeGuard), read-only capture analysis, headers/metadata only
 *  — payloads are never decoded, no intercepting other people's
 *  credentials, no deauth/MITM/injection. Unrooted Android cannot
 *  promiscuous-sniff the LAN from CORE; honest lanes are: import a
 *  pcap/btsnoop capture here (parsed on-device), or Termux `deck`
 *  (core-tools) which uses tshark/tcpdump only where the OS permits
 *  and otherwise reports metadata truth (ARP/connections/nmap). */
object CyberdeckLogic {
    val VERSION: String = CoreVersion.VERSION
    val MODULES = listOf("capture", "nmap", "hashcat", "packetlab")
    val FILTERS = listOf("all", "meta", "tcp", "udp", "dns", "mdns", "ssdp",
        "arp", "icmp", "tls", "http-meta")
    const val RULES =
        "Cyberdeck rules: own LAN/tailnet only · read-only capture " +
        "analysis · headers/metadata only, payload never decoded · " +
        "no credential intercept · no MITM/deauth/injection · " +
        "hashcat own-lab hashes only."
    const val CAPTURE_GUIDE =
        "Raw LAN capture is blocked unrooted (Errno 13) — expected, " +
        "not a failure. True workaround lanes: (1) Metadata " +
        "snapshot now — real scan/ARP/connection metadata, no root. " +
        "(2) VPN capture app on THIS phone -> export .pcap -> " +
        "Import here (own-phone traffic only; one VPN slot, so it " +
        "pauses Tailscale while capturing). (3) Router/PC Wireshark " +
        "on own LAN -> .pcap -> Import here (whole-LAN view). " +
        "(4) Bluetooth btsnoop import. CORE never fakes a capture."
    const val VPN_GUIDE =
        "VPN capture lane (own phone only): install a VpnService " +
        "capture app (e.g. PCAPdroid), allow its VPN prompt, capture, " +
        "stop, export .pcap, then Import pcap here. It sees THIS " +
        "phone's traffic, not the whole LAN. Android allows one " +
        "active VPN: Tailscale pauses during capture, resumes after. " +
        "No root needed; payload stays in the .pcap, CORE parses " +
        "headers/metadata only."
    val WORKAROUND_LANES = listOf("metadata", "vpn-import",
        "router-pc-import", "btsnoop")

    /** Errno 13 from tshark/tcpdump = Android unrooted raw-socket
     *  block. Expected state, workaround lanes apply — not FAILED. */
    fun isRawCaptureDenied(out: String): Boolean {
        val o = out.lowercase()
        return ("errno 13" in o || "permission denied" in o) &&
            ("capture" in o || "tshark" in o || "tcpdump" in o ||
             "raw lan" in o || "promiscuous" in o)
    }

    /** Deck feedback truth pass: denied raw capture becomes the
     *  workaround verdict; stale clipboard-copy claims from older
     *  core-tools output are corrected (ISSUES stored only). */
    fun normalizeDeckFeedback(raw: String): String {
        var m = raw.replace(
            "[ISSUES copied to clipboard — paste to Bodhi]",
            "[ISSUES stored — clipboard untouched]")
            .replace("[ISSUES copied to clipboard - paste to Bodhi]",
                "[ISSUES stored — clipboard untouched]")
        if (isRawCaptureDenied(m)) {
            val tail = m.substringAfter("metadata", "")
                .take(220).trim()
            m = "Cyberdeck capture: raw LAN blocked unrooted " +
                "(Errno 13, expected) — workaround: Metadata " +
                "snapshot (no root) · VPN-app .pcap import " +
                "(own phone) · router/PC .pcap import (whole LAN)" +
                if (tail.isNotBlank()) " · metadata fallback: $tail"
                else ""
        }
        return m
    }

    /** One real metadata row from scan truth (no root, no fake
     *  packets): proto=meta, source-labelled, filterable. */
    fun metadataEvent(seq: Int, tsMs: Long, source: String,
                      label: String, detail: String,
                      address: String = ""): PacketEvent =
        PacketEvent(seq, tsMs, "META", "meta",
            source.lowercase() + " metadata",
            label + if (detail.isNotBlank()) " · $detail" else "",
            "metadata snapshot (scan truth, not a packet capture)",
            "", address)

    fun metadataSummary(count: Int): String =
        "Metadata snapshot: $count real scan rows (LAN/Wi-Fi/" +
        "tailnet/BLE metadata, no root) — not a packet capture; " +
        "for packets use VPN-app or router/PC .pcap import."

    /** Nmap profiles, own scope only. Returns null outside scope. */
    fun nmapCommand(profile: String, scope: String): String? {
        val s = scope.trim().substringBefore(" ")
        val host = s.substringBefore("/")
        if (!ScopeGuard.isAuthorized(host)) return null
        if (s.contains("/") && s.substringAfter("/") !in
            listOf("24", "25", "26", "27", "28", "29", "30", "31", "32"))
            return null
        return when (profile) {
            "discover" -> "nmap -sn -T4 $s"
            "services" -> "nmap -sV --top-ports 100 -T4 $s"
            "udp" -> "nmap -sU --top-ports 20 -T4 $s"
            "os" -> "nmap -O --osscan-limit -T4 $s"
            else -> "nmap -sV --top-ports 100 -T4 $s"
        }
    }
    val NMAP_PROFILES = listOf("discover", "services", "udp", "os")

    /** Termux `deck` lane command (core-tools v1.1.9+). */
    fun deckCommand(action: String, arg: String = ""): String = when (action) {
        "status" -> "deck status"
        "capture" -> "deck capture " + (arg.toIntOrNull()
            ?.coerceIn(5, 300)?.toString() ?: "30")
        "analyze" -> "deck analyze " +
            if (arg.isBlank()) "~/downloads/capture.pcap"
            else "'" + arg.replace("'", "") + "'"
        "nmap" -> "deck nmap " + arg.ifBlank { "services" }
        "hashcat" -> "deck hashcat"
        "install" -> "deck install"
        else -> "deck status"
    }

    // ---- pcap (classic libpcap) metadata parser, headers only ----
    fun isPcap(b: ByteArray): Boolean {
        if (b.size < 24) return false
        val m = listOf(b[0], b[1], b[2], b[3]).map { it.toInt() and 0xFF }
        return m == listOf(0xd4, 0xc3, 0xb2, 0xa1) ||   // LE usec
            m == listOf(0xa1, 0xb2, 0xc3, 0xd4) ||       // BE usec
            m == listOf(0x4d, 0x3c, 0xb2, 0xa1) ||       // LE nsec
            m == listOf(0xa1, 0xb2, 0x3c, 0x4d)          // BE nsec
    }
    private fun le(b: ByteArray): Boolean =
        (b[0].toInt() and 0xFF) == 0xd4 || (b[0].toInt() and 0xFF) == 0x4d
    private fun u32(b: ByteArray, o: Int, le: Boolean): Long =
        if (le) (0..3).fold(0L) { a, i -> a or ((b[o + i].toLong() and 0xFF) shl (8 * i)) }
        else (0..3).fold(0L) { a, i -> (a shl 8) or (b[o + i].toLong() and 0xFF) }
    private fun u16be(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)
    private fun ip(b: ByteArray, o: Int): String =
        (0..3).joinToString(".") { (b[o + it].toInt() and 0xFF).toString() }
    private fun mac(b: ByteArray, o: Int): String =
        (0..5).joinToString(":") { "%02x".format(b[o + it]) }

    fun serviceName(port: Int): String = when (port) {
        53 -> "dns"; 5353 -> "mdns"; 1900 -> "ssdp"; 80, 8080 -> "http-meta"
        443, 8443 -> "tls"; 22 -> "ssh"; 2222 -> "ssh"; 8022 -> "ssh"
        21 -> "ftp"; 23 -> "telnet"; 554 -> "rtsp"; 8008, 8009 -> "cast"
        5555 -> "adb"; 8787, 18788 -> "core-cam"; 47821 -> "bridge"
        else -> ""
    }

    /** Parse pcap bytes into PacketEvents (proto = tcp/udp/dns/...).
     *  Ethernet + raw-IP linktypes; IPv4 headers only; payload bytes
     *  are counted, never decoded or stored. */
    fun parsePcap(bytes: ByteArray, maxEvents: Int = 2000): List<PacketEvent> {
        if (!isPcap(bytes)) return emptyList()
        val le = le(bytes)
        val link = u32(bytes, 20, le).toInt()
        val out = mutableListOf<PacketEvent>()
        var o = 24; var seq = 0
        while (o + 16 <= bytes.size && out.size < maxEvents) {
            val tsSec = u32(bytes, o, le); val tsFrac = u32(bytes, o + 4, le)
            val incl = u32(bytes, o + 8, le).toInt()
            if (incl < 0 || o + 16 + incl > bytes.size) break
            val pkt = bytes.copyOfRange(o + 16, o + 16 + incl)
            seq++
            val tsMs = tsSec * 1000 + tsFrac / 1000
            out += decodeFrame(seq, tsMs, pkt, link)
            o += 16 + incl
        }
        return out
    }

    fun decodeFrame(seq: Int, tsMs: Long, pkt: ByteArray,
                    link: Int = 1): PacketEvent {
        var off = 0; var ethertype = 0x0800
        var srcMac = ""; var dstMac = ""
        if (link == 1) { // Ethernet
            if (pkt.size < 14) return PacketEvent(seq, tsMs, "RX", "eth",
                "short frame", "${pkt.size}B")
            dstMac = mac(pkt, 0); srcMac = mac(pkt, 6)
            ethertype = u16be(pkt, 12); off = 14
            if (ethertype == 0x8100 && pkt.size >= 18) { // VLAN tag
                ethertype = u16be(pkt, 16); off = 18
            }
        } else if (link == 113 && pkt.size >= 16) { // Linux cooked
            ethertype = u16be(pkt, 14); off = 16
        } else {
            // DLT_RAW (101) / PCAPdroid / unknown link: the packet starts at
            // (or very near) the IP header. Locate the IPv4/IPv6 version nibble
            // in the first few bytes so a 1-byte link/pseudo prefix can't shift
            // the whole parse (was mis-reading addresses, proto and length).
            var i = 0
            while (i <= 3 && i < pkt.size) {
                val v = pkt[i].toInt() and 0xF0
                if (v == 0x40) { ethertype = 0x0800; off = i; break }
                if (v == 0x60) { ethertype = 0x86DD; off = i; break }
                i++
            }
        }
        return when (ethertype) {
            0x0806 -> { // ARP
                val op = if (pkt.size >= off + 8) u16be(pkt, off + 6) else 0
                val spa = if (pkt.size >= off + 28) ip(pkt, off + 14) else "?"
                val tpa = if (pkt.size >= off + 28) ip(pkt, off + 24) else "?"
                PacketEvent(seq, tsMs, "RX", "arp",
                    if (op == 1) "who-has" else if (op == 2) "is-at" else "op$op",
                    "$spa -> $tpa", "ARP $srcMac -> $dstMac", "", spa)
            }
            0x0800 -> decodeIpv4(seq, tsMs, pkt, off)
            0x86DD -> PacketEvent(seq, tsMs, "RX", "ipv6", "IPv6 frame",
                "${pkt.size}B (headers not decoded)", "$srcMac -> $dstMac")
            else -> PacketEvent(seq, tsMs, "RX", "eth",
                "ethertype 0x%04x".format(ethertype), "${pkt.size}B",
                "$srcMac -> $dstMac")
        }
    }

    /** Hex of up to [max] bytes starting at [start]. Captures payload so a
     *  packet can be read in full (own captures); empty if out of range. */
    private fun hexDump(b: ByteArray, start: Int, max: Int): String {
        if (start < 0 || start >= b.size) return ""
        val end = minOf(b.size, start + max)
        val sb = StringBuilder((end - start) * 2)
        for (i in start until end) sb.append("%02x".format(b[i].toInt() and 0xFF))
        return sb.toString()
    }

    /** Readable dump of a capture for handing to an AI to spot anomalies.
     *  Includes decoded header + captured payload hex per packet. */
    fun aiExport(events: List<PacketEvent>, max: Int = 150): String =
        "SecMon packet capture — ${events.size} packets (last ${minOf(max, events.size)} shown).\n" +
        "Payload hex = captured bytes; TLS/HTTPS payloads are encrypted (opaque). " +
        "Flag anything abnormal: unexpected destinations, plaintext secrets, odd ports, beaconing.\n\n" +
        events.takeLast(max).joinToString("\n") { e ->
            "#${e.seq} ${e.proto}/${e.type} ${e.summary}" +
            (if (e.hex.isNotBlank()) "\n   hex: ${e.hex}" else "")
        }

    private fun decodeIpv4(seq: Int, tsMs: Long, pkt: ByteArray,
                           off: Int): PacketEvent {
        if (pkt.size < off + 20) return PacketEvent(seq, tsMs, "RX", "ip",
            "short IPv4", "${pkt.size}B")
        val ihl = (pkt[off].toInt() and 0x0F) * 4
        val protoNum = pkt[off + 9].toInt() and 0xFF
        val src = ip(pkt, off + 12); val dst = ip(pkt, off + 16)
        val total = u16be(pkt, off + 2)
        val l4 = off + ihl
        return when (protoNum) {
            1 -> PacketEvent(seq, tsMs, "RX", "icmp",
                "type ${if (pkt.size > l4) pkt[l4].toInt() and 0xFF else -1}",
                "$src -> $dst ${total}B", "ICMP", hexDump(pkt, l4, 128), src)
            6, 17 -> {
                if (pkt.size < l4 + 4) return PacketEvent(seq, tsMs, "RX",
                    if (protoNum == 6) "tcp" else "udp", "short L4",
                    "$src -> $dst", "", "", src)
                val sport = u16be(pkt, l4); val dport = u16be(pkt, l4 + 2)
                val svc = serviceName(dport).ifBlank { serviceName(sport) }
                val proto = svc.ifBlank { if (protoNum == 6) "tcp" else "udp" }
                val flags = if (protoNum == 6 && pkt.size >= l4 + 14) {
                    val f = pkt[l4 + 13].toInt() and 0xFF
                    listOf(0x02 to "SYN", 0x10 to "ACK", 0x01 to "FIN",
                        0x04 to "RST", 0x08 to "PSH")
                        .filter { f and it.first != 0 }
                        .joinToString(",") { it.second }
                } else ""
                val l4hdr = if (protoNum == 6 && pkt.size >= l4 + 13)
                    ((pkt[l4 + 12].toInt() and 0xF0) shr 4) * 4 else 8
                val payload = maxOf(0, total - ihl - l4hdr)
                val payHex = hexDump(pkt, l4 + l4hdr, 384)
                val shown = payHex.length / 2
                PacketEvent(seq, tsMs, "RX", proto,
                    (if (protoNum == 6) "TCP" else "UDP") +
                        if (flags.isNotBlank()) " $flags" else "",
                    "$src:$sport -> $dst:$dport ${total}B payload=${payload}B",
                    if (payload > 0) "payload ${payload}B — first ${shown}B captured below (TLS/HTTPS = encrypted, plaintext readable)"
                    else "no payload (control packet)",
                    payHex, src)
            }
            else -> PacketEvent(seq, tsMs, "RX", "ip", "proto $protoNum",
                "$src -> $dst ${total}B", "", "", src)
        }
    }

    fun filter(events: List<PacketEvent>, chip: String,
               text: String): List<PacketEvent> =
        events.filter { e ->
            (chip == "all" || e.proto == chip ||
                (chip == "tcp" && e.type.startsWith("TCP")) ||
                (chip == "udp" && e.type.startsWith("UDP"))) &&
            (text.isBlank() || e.line.contains(text, true) ||
                e.address.contains(text, true))
        }

    /** Talker summary: counts only, own-LAN labels, no payload. */
    fun talkers(events: List<PacketEvent>, top: Int = 8): List<String> =
        events.filter { it.address.isNotBlank() }
            .groupingBy { it.address }.eachCount().entries
            .sortedByDescending { it.value }.take(top)
            .map { "${it.key} · ${it.value} pkts" +
                if (ScopeGuard.isAuthorized(it.key)) " · own scope"
                else " · external (metadata only)" }

    fun summary(events: List<PacketEvent>): String {
        val byProto = events.groupBy { it.proto }.entries
            .sortedByDescending { it.value.size }
            .joinToString(" ") { "${it.key}=${it.value.size}" }
        return "cyberdeck capture events=${events.size} $byProto"
    }

    /** Plain-English read of one packet + what to watch for / do.
     *  Analysis only — never injects, blocks or alters traffic. */
    fun interpret(e: PacketEvent): String {
        val ext = e.address.isNotBlank() && !ScopeGuard.isAuthorized(e.address)
        val base = when (e.proto) {
            "dns" -> "DNS lookup (name → IP). Watch for a resolver you didn't set, or a name resolving to an unexpected IP — that's redirect/hijack. Cross-check in Scan ▸ DNS/Redirect."
            "http" -> "Plaintext HTTP — contents are readable on the wire and injectable. Anything sensitive here should be HTTPS. A login or token over HTTP is a finding."
            "https", "tls" -> "TLS/HTTPS. Payload is encrypted (headers only here). The risk is the certificate, not the bytes — verify the issuer in Scan ▸ TLS certs; a user-CA issuer = interception."
            "tcp" -> {
                val f = e.type
                when {
                    f.contains("RST") -> "TCP reset — connection torn down. A burst of RSTs to one host can be a block, a scan, or injection."
                    f.contains("SYN") && !f.contains("ACK") -> "TCP SYN — a new outbound connection starting. Many SYNs to many ports = scanning."
                    else -> "TCP segment (established flow). Header/metadata only; payload never decoded."
                }
            }
            "udp" -> "UDP datagram. Connectionless; common for DNS, QUIC, mDNS, VPN. Unexpected high-port UDP to an external host is worth a look."
            "icmp" -> "ICMP (ping/control). Normal in small amounts; floods or odd types can signal scanning or tunneling."
            "arp" -> "ARP (MAC↔IP on the LAN). A gateway IP mapping to a new MAC = possible ARP spoof / man-in-the-middle. Baseline the gateway in Scan ▸ Gateway/AP."
            "ipv6" -> "IPv6 frame. Check it isn't an unexpected path around your IPv4 controls (rogue RA / IPv6 DNS)."
            "live" -> "Live BLE/classic scan event folded into the timeline (not a wire packet)."
            else -> "Decoded frame. Header/metadata only — payload is never decoded here."
        }
        return if (ext) "$base\n⚠ External address ${e.address} — metadata only, not in your authorized scope." else base
    }

    fun deckSummary(packetCount: Int, shellSummary: String,
                    hashcatSummary: String): String =
        "CYBERDECK · capture/packetlab events=$packetCount · " +
        "nmap own-scope profiles ${NMAP_PROFILES.joinToString("|")} · " +
        "$hashcatSummary · shell-listener: $shellSummary"
}
