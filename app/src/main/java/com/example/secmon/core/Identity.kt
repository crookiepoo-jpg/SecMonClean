package com.example.secmon.core

/** Persistent signal identity: evidence only accumulates, confidence only climbs.
 *  Manual labels are locked and never overwritten by inference. Pure/testable. */
data class IdentityRecord(
    val key: String, val label: String, val device: String, val os: String,
    val confidence: Int, val evidence: Set<String> = emptySet(),
    val manualLocked: Boolean = false, val firstSeen: Long = 0, val lastSeen: Long = 0,
    val sightings: Int = 0,
) {
    val nextEvidence: String get() = IdentityLogic.nextEvidence(this)
    val tier: String get() = IntuitiveLogic.identityTier(confidence, manualLocked)
    fun line(): String = "$label · ID $confidence% $tier · $device · OS $os" +
        if (manualLocked) " · manual🔒" else " · next: $nextEvidence"
    fun plain(): String = when (tier) {
        "Locked" -> "Known yours — identity final."
        "Confirmed" -> "Almost certain. Next: $nextEvidence."
        "Likely" -> "Probably this device. Next: $nextEvidence."
        "Learning" -> "Still learning. Next: $nextEvidence."
        else -> "Not identified yet. Next: $nextEvidence."
    }
}

object IdentityLogic {
    private val IP = Regex("""\b(\d{1,3}\.){3}\d{1,3}\b""")
    fun keyOf(s: Signal): String = FusionLogic.keyOf(s)

    /** Cody's manual identifications, seeded locked forever. */
    fun seeds(now: Long = System.currentTimeMillis()): Map<String, IdentityRecord> {
        fun seed(ip: String, label: String, device: String, os: String,
                 extra: Set<String> = emptySet()) =
            ip to IdentityRecord(ip, label, device, os, 100,
                setOf("manual:Cody confirmed household device") + extra,
                true, now, now, 1)
        return mapOf(
            seed("192.168.4.24", "Xbox 192.168.4.24", "Microsoft Xbox console", "Xbox OS"),
            seed("192.168.4.30", "Xbox 192.168.4.30", "Microsoft Xbox console", "Xbox OS"),
            seed("192.168.4.28", "Samsung 192.168.4.28", "Samsung Galaxy A42 5G (parent)", "Android 13"),
            seed("192.168.4.26", "Verde 192.168.4.26", "Verde server phone (Hotpepper)", "Android 14"),
            seed("192.168.4.23", "TV 192.168.4.23", "TCL BeyondTV5 (peer, untrusted LAN)", "Android TV 9"),
            seed("192.168.4.1", "Router 192.168.4.1", "eero gateway", "eeroOS (Linux)"),
            // v4.0.16 Roku AirPlay TVs, confirmed by mDNS _airplay._tcp
            // enumeration 2026-12-20 (model/manufacturer/srcvers only;
            // deviceid/serial/pk never stored).
            seed("192.168.4.31", "LR Roku 192.168.4.31",
                "TCL Roku TV P103X (LR)", "Roku OS 16.0.4",
                setOf("mDNS:_airplay._tcp", "AirPlay:srcvers 377.40.00",
                    "ECP:8060 limited")),
            seed("192.168.4.161", "Party Room Roku 192.168.4.161",
                "onn Roku TV C250X (Party Room)", "Roku OS 16.0.4",
                setOf("mDNS:_airplay._tcp", "AirPlay:srcvers 377.40.00")),
        )
    }

    private data class Rule(val needles: List<String>, val device: String,
        val os: String, val conf: Int, val ev: String)
    private val RULES = listOf(
        Rule(listOf("xbox"), "Microsoft Xbox console", "Xbox OS", 92, "name/service:Xbox"),
        Rule(listOf("p103x", "c250x"), "Roku TV (TCL/onn)", "Roku OS", 96,
            "mDNS:AirPlay model"),
        Rule(listOf("roku"), "Roku TV/box", "Roku OS", 90, "SSDP/mDNS:Roku"),
        Rule(listOf("eero"), "eero gateway/extender", "eeroOS (Linux)", 90, "SSDP:eero"),
        Rule(listOf("tcl", "beyondtv", "android tv", "googlecast", "_googlecast"),
            "Android TV", "Android TV", 88, "mDNS/SSDP:Cast/AndroidTV"),
        Rule(listOf("airplay", "_airplay", "appletv", "apple tv"), "Apple TV", "tvOS", 88, "mDNS:AirPlay"),
        Rule(listOf("iphone", "ipad", "004c", "apple"), "Apple device", "iOS/macOS", 72, "BLE/OUI:Apple"),
        Rule(listOf("samsung", "galaxy"), "Samsung phone/TV", "Android/Tizen", 74, "OUI/name:Samsung"),
        Rule(listOf("platco", "hid", "1812"), "HID keyboard/mouse", "BLE HID peripheral", 82, "BLE:HID service"),
        Rule(listOf("fe9f", "fd6f", "tracker", "tile", "airtag"), "BLE tracker/beacon", "BLE tracker firmware", 78, "BLE:tracker service"),
        Rule(listOf("printer", "_ipp", "ipp"), "Printer", "Printer firmware (Linux-based)", 84, "mDNS:IPP printer"),
        Rule(listOf("synology", "qnap", "_smb", "smb", "445"), "NAS/file server", "Linux NAS OS", 76, "port/service:SMB"),
        Rule(listOf("ssh", "8022", "22"), "SSH host", "Linux/Unix likely", 62, "port:SSH"),
        Rule(listOf("adb", "5555"), "Android debug host", "Android", 86, "port:ADB"),
        Rule(listOf("verde", "hotpepper", "node-ssh", "18788"), "Verde server phone", "Android", 94, "node-tunnel:Verde"),
        Rule(listOf("tailscale", "100."), "Tailnet peer", "Tailscale client OS unknown", 58, "net:Tailscale"),
        Rule(listOf("microsoft"), "Microsoft device", "Windows/Xbox OS", 70, "OUI/company:Microsoft"),
        Rule(listOf("lg"), "LG TV/device", "webOS/Android", 68, "OUI/name:LG"),
        Rule(listOf("sony"), "Sony TV/device", "Android TV", 70, "OUI/name:Sony"),
        Rule(listOf("amazon", "echo", "fire"), "Amazon Echo/Fire", "Fire OS", 76, "name/OUI:Amazon"),
        Rule(listOf("google", "chromecast", "nest"), "Google/Nest/Chromecast", "Android/Cast OS", 74, "mDNS/OUI:Google"),
    )
    private val OUI = mapOf(
        "00:50:f2" to "Microsoft", "7c:ed:8d" to "Microsoft", "98:5f:d3" to "Microsoft",
        "b8:27:eb" to "Raspberry Pi", "dc:a6:32" to "Raspberry Pi", "e4:5f:01" to "Raspberry Pi",
        "00:17:88" to "Philips Hue", "ec:fa:bc" to "Espressif ESP", "24:0a:c4" to "Espressif ESP",
        "d8:a0:1d" to "Roku", "b0:a7:37" to "Roku", "cc:6d:a0" to "Roku")

    /** v4.0.16 known Roku AirPlay TVs by LAN IP (labels only). */
    val KNOWN_ROKU = mapOf(
        "192.168.4.31" to "LR · TCL Roku TV P103X",
        "192.168.4.161" to "Party Room · onn Roku TV C250X")
    fun knownRokuLabel(ip: String): String = KNOWN_ROKU[ip] ?: ""

    /** mDNS TXT keys never stored/shown: device-unique identifiers. */
    val SENSITIVE_TXT = setOf("deviceid", "serialnumber", "pk", "pi",
        "psi", "gid", "fex")
    fun safeTxt(txt: Map<String, String>): Map<String, String> =
        txt.filterKeys { it.lowercase() !in SENSITIVE_TXT }

    fun evidenceOf(s: Signal): Set<String> {
        val t = "${s.label} ${s.detail} ${s.sensors}".lowercase()
        val ev = mutableSetOf("source:${s.source}")
        RULES.forEach { r -> if (r.needles.any { it in t }) ev += r.ev }
        OUI.forEach { (oui, vendor) -> if (oui in t) ev += "OUI:$vendor" }
        IP.find(t)?.value?.let { ev += "ip:$it" }
        if ("hostname" in t || "dhcp" in t) ev += "DHCP:hostname"
        if (s.source == Source.MDNS) ev += "mDNS:service"
        if (s.source == Source.SSDP) ev += "SSDP:device"
        if (s.source == Source.BLE) ev += "BLE:advert"
        if (s.source == Source.WIFI) ev += "WiFi:BSSID/SSID"
        return ev
    }

    fun infer(s: Signal, evidence: Set<String>): Triple<String, String, Int> {
        val t = ("${s.label} ${s.detail} ${s.sensors} " + evidence.joinToString(" ")).lowercase()
        val hit = RULES.filter { r -> r.needles.any { it in t } }.maxByOrNull { it.conf }
        val ouiVendor = OUI.entries.firstOrNull { it.key in t }?.value
        val base = hit?.conf ?: if (ouiVendor != null) 55 else 25
        val bonus = (evidence.size - 1).coerceAtLeast(0) * 4 +
            if (s.sensors.contains("+")) 8 else 0
        return Triple(hit?.device ?: ouiVendor?.let { "$it device" } ?: "Unknown ${s.source} signal",
            hit?.os ?: "unknown", (base + bonus).coerceAtMost(98))
    }

    /** Merge one sighting. Manual locked: label/device/OS/confidence frozen,
     *  evidence/sightings still accumulate. Confidence never decreases. */
    fun merge(old: IdentityRecord?, s: Signal, now: Long = System.currentTimeMillis()): IdentityRecord {
        val ev = (old?.evidence ?: emptySet()) + evidenceOf(s)
        if (old?.manualLocked == true) return old.copy(evidence = ev,
            lastSeen = now, sightings = old.sightings + 1)
        val (device, os, conf) = infer(s, ev)
        val better = conf >= (old?.confidence ?: 0)
        return IdentityRecord(keyOf(s),
            label = if (better && s.label.isNotBlank()) s.label else old?.label ?: s.label,
            device = if (better) device else old!!.device,
            os = if (better) os else old!!.os,
            confidence = maxOf(conf, old?.confidence ?: 0), evidence = ev,
            firstSeen = old?.firstSeen?.takeIf { it > 0 } ?: now, lastSeen = now,
            sightings = (old?.sightings ?: 0) + 1)
    }

    fun updateAll(db: Map<String, IdentityRecord>, signals: List<Signal>,
                  now: Long = System.currentTimeMillis()): Map<String, IdentityRecord> {
        val out = db.toMutableMap()
        // Household seeds are manual truth: they replace stored inference,
        // keeping accumulated evidence/sightings. Stored manual labels win.
        seeds(now).forEach { (k, seed) ->
            val old = out[k]
            if (old?.manualLocked != true) out[k] = seed.copy(
                evidence = seed.evidence + (old?.evidence ?: emptySet()),
                firstSeen = old?.firstSeen?.takeIf { it > 0 } ?: now,
                sightings = maxOf(1, old?.sightings ?: 1))
        }
        FusionLogic.fuse(signals).forEach { s -> out[keyOf(s)] = merge(out[keyOf(s)], s, now) }
        return out
    }

    /** Manual label lock (v3.7.1): Cody's label/device/OS/confidence frozen
     *  at 100%, evidence/sightings keep accumulating. Never overwritten. */
    fun lockManual(db: Map<String, IdentityRecord>, s: Signal, label: String,
                   now: Long = System.currentTimeMillis()): Map<String, IdentityRecord> {
        val old = db[keyOf(s)] ?: merge(null, s, now)
        val locked = old.copy(
            label = label.ifBlank { old.label }, confidence = 100,
            evidence = old.evidence + evidenceOf(s) + "manual:Cody locked label",
            manualLocked = true, lastSeen = now,
            firstSeen = old.firstSeen.takeIf { it > 0 } ?: now,
            sightings = old.sightings + 1)
        return db + (keyOf(s) to locked)
    }

    fun nextEvidence(r: IdentityRecord): String = when {
        r.manualLocked -> "locked — manual ID final"
        r.confidence >= 95 -> "confirm model/firmware banner"
        r.evidence.none { it.startsWith("OUI") } -> "MAC OUI vendor"
        r.evidence.none { it.startsWith("mDNS") || it.startsWith("SSDP") } -> "mDNS/SSDP service"
        r.evidence.none { it.startsWith("DHCP") } -> "DHCP hostname"
        r.evidence.none { it.startsWith("port") } -> "open-port fingerprint"
        else -> "repeat sightings + banner"
    }

    // TSV persistence, no JSON/Android deps. Fields escaped.
    private fun esc(s: String) = s.replace("%", "%25").replace("\t", "%09")
        .replace("\n", "%0A").replace(",", "%2C")
    private fun unesc(s: String) = s.replace("%2C", ",").replace("%0A", "\n")
        .replace("%09", "\t").replace("%25", "%")
    fun encode(db: Map<String, IdentityRecord>): String = db.values
        .sortedBy { it.key }.joinToString("\n") { r -> listOf(r.key, r.label, r.device, r.os,
            r.confidence.toString(), r.evidence.joinToString(",") { esc(it) },
            if (r.manualLocked) "1" else "0", r.firstSeen.toString(),
            r.lastSeen.toString(), r.sightings.toString()).joinToString("\t") { esc(it) } }
    fun decode(text: String): Map<String, IdentityRecord> = text.lines()
        .mapNotNull { line -> val p = line.split("\t").map { unesc(it) }
            if (p.size < 10) null else IdentityRecord(p[0], p[1], p[2], p[3],
                p[4].toIntOrNull() ?: 0,
                if (p[5].isBlank()) emptySet() else p[5].split(",").map { unesc(it) }.toSet(),
                p[6] == "1", p[7].toLongOrNull() ?: 0, p[8].toLongOrNull() ?: 0,
                p[9].toIntOrNull() ?: 0) }.associateBy { it.key }
}
