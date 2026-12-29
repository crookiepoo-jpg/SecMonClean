package com.example.secmon.core

import kotlin.math.pow

/** HUB v3.1 digest logic, ported into CORE (pure, unit-testable).
 *  One-screen, color-coded by section in UI, BLE grouped so rotating
 *  unnamed tags never flood the screen. Raw IDs only in detail. */
data class DigestRow(
    val section: String, val label: String, val detail: String,
    val rssi: Int? = null, val severity: String = "OK",
    val wayIn: String = "", val detected: String = "",
    val approved: Boolean = false, val count: Int = 1,
    /** v4.0.13 full enumeration fields, shown on row expand. */
    val enumText: String = "",
)

object HubDigest {
    val SECTIONS = listOf("BLE", "WiFi", "Cell", "LAN", "WAN", "ADB", "Verde", "TV", "SecMon", "NFC")

    /** Path-loss distance. tx defaults -59 dBm @1m; capped sane (HUB bug was 10^9 m). */
    fun distanceM(rssi: Int?, txPower: Int? = null): Double {
        if (rssi == null) return 0.0
        val tx = txPower?.takeIf { it in -90..-40 } ?: -59
        return 10.0.pow((tx - rssi) / 20.0).coerceIn(0.1, 80.0)
    }
    fun distanceLabel(rssi: Int?, txPower: Int? = null): String =
        if (rssi == null) "" else "~%.1fm".format(distanceM(rssi, txPower))

    /** Live BLE meter (v2.5.2): RSSI -> bar fraction / segments / zone.
     *  Scale -100 dBm (faint) .. -30 dBm (touching). Distance is the
     *  path-loss estimate above — range only, no bearing claimed. */
    fun meterFraction(rssi: Int?): Float =
        if (rssi == null) 0f else ((rssi + 100) / 70f).coerceIn(0f, 1f)
    fun meterBars(rssi: Int?, total: Int = 10): Int =
        if (rssi == null) 0 else (meterFraction(rssi) * total).toInt().coerceIn(0, total)
    fun meterZone(rssi: Int?): String = when {
        rssi == null -> "NO SIGNAL"
        rssi >= -50 -> "CLOSE"
        rssi >= -65 -> "ROOM"
        rssi >= -80 -> "FAR"
        else -> "FAINT"
    }
    fun meterLabel(rssi: Int?, txPower: Int? = null): String =
        if (rssi == null) "no advert yet" else
            "$rssi dBm · ${distanceLabel(rssi, txPower)} · ${meterZone(rssi)}"

    fun bleKind(s: Signal): String =
        s.detail.split("·").getOrNull(1)?.trim()?.ifBlank { "BLE peripheral" } ?: "BLE peripheral"
    /** Advert "tx power" (e.g. Platco tx 5 dBm) is transmit power, NOT
     *  RSSI@1m — using it capped every row at ~80.0m (screenshot bug).
     *  Only a plausible measured-power value (-90..-40) is honoured. */
    fun bleTx(s: Signal): Int? =
        Regex("tx (-?\\d+)").find(s.detail)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in -90..-40 }
    /** Cody's own Xbox controller — approved/mine, never CRITICAL. */
    fun isMineBle(s: Signal): Boolean =
        s.approved || "platco" in (s.label + " " + s.detail).lowercase()
    fun isNamedBle(s: Signal): Boolean {
        val addr = s.id.removePrefix("ble:")
        return s.label.isNotBlank() && !s.label.equals(addr, true) &&
            !Regex("^[0-9A-Fa-f:]{17}$").matches(s.label)
    }
    fun bleSeverity(s: Signal): String {
        val d = (s.label + " " + s.detail).lowercase()
        return when {
            ("hid" in d || "tracker" in d || "exposure" in d) && !isMineBle(s) -> "CRITICAL"
            !isMineBle(s) && (s.rssi ?: -999) >= -60 -> "WARNING"
            else -> "OK"
        }
    }
    fun bleLabel(s: Signal): String = when {
        isNamedBle(s) -> s.label
        "hid" in bleKind(s).lowercase() -> "BLE HID device"
        "tracker" in bleKind(s).lowercase() || "exposure" in bleKind(s).lowercase() -> "BLE tracker-like"
        "apple" in bleKind(s).lowercase() -> "Apple beacon"
        else -> "BLE ${bleKind(s)}"
    }

    /** Named/critical/approved individual; unnamed background grouped by kind. */
    fun bleRows(signals: List<Signal>, top: Int = 200): List<DigestRow> {
        val ble = signals.filter { it.source == Source.BLE }
            .sortedWith(compareByDescending<Signal> { bleSeverity(it) == "CRITICAL" }
                .thenByDescending { it.rssi ?: -999 })
        // v3.9.2: only unnamed FAINT background groups — grouping every
        // unnamed device by kind collapsed the list to 1 row.
        val individual = ble.filter { isNamedBle(it) || bleSeverity(it) == "CRITICAL" ||
            it.approved || (it.rssi ?: -999) >= -85 }
        val background = ble - individual.toSet()
        val rows = individual.map { s ->
            DigestRow("BLE", bleLabel(s),
                "${bleKind(s)} · ${distanceLabel(s.rssi, bleTx(s))}" + if (isMineBle(s)) " · mine" else "",
                s.rssi, bleSeverity(s),
                if (bleSeverity(s) == "CRITICAL") "HID pairing / tracker following — reject pairing, locate"
                else if (isMineBle(s)) "approved/mine — pair only via Android Bluetooth Settings"
                else "BLE advertisement — identify or approve if yours",
                "SecMon BLE advertisement scan", isMineBle(s),
                enumText = s.enumText())
        }.toMutableList()
        background.groupBy { bleKind(it) }.entries
            .sortedByDescending { it.value.maxOf { s -> s.rssi ?: -999 } }
            .forEach { (kind, group) ->
                val best = group.maxByOrNull { it.rssi ?: -999 }!!
                rows += DigestRow("BLE", "${group.size}x $kind (grouped)",
                    "${group.size} faint devices grouped · strongest ${best.rssi} dBm · ${distanceLabel(best.rssi, bleTx(best))} · raw IDs in All BLE below",
                    best.rssi, "OK", "background advertisements — expand in Scan for raw IDs",
                    "SecMon BLE advertisement scan", count = group.size)
            }
        return rows.sortedWith(compareByDescending<DigestRow> { it.severity == "CRITICAL" }
            .thenByDescending { it.rssi ?: -999 }).take(top.coerceAtLeast(1)) +
            if (rows.size > top) listOf(DigestRow("BLE", "+${rows.size - top} more BLE rows",
                "grouped background — tap Scan > Digest > All BLE", severity = "OK",
                detected = "SecMon BLE advertisement scan")) else emptyList()
    }

    fun cellLabel(s: Signal): String {
        val mcc = Regex("mMcc=(\\d+)").find(s.detail)?.groupValues?.get(1)
        val mnc = Regex("mMnc=(\\d+)").find(s.detail)?.groupValues?.get(1)
        val carrier = if (mcc != null && mnc != null)
            Geo.carrierOf(mcc + mnc).takeIf { it != "unknown carrier" }
                ?: Geo.carrierOf(mcc + mnc.padStart(3, '0')) else ""
        return s.label + if (carrier.isNotBlank() && carrier != "unknown carrier") " · $carrier" else ""
    }

    fun verdict(rows: List<DigestRow>): String = when {
        rows.any { it.severity == "CRITICAL" } -> "CRITICAL"
        rows.any { it.severity == "WARNING" } -> "WARNING"
        else -> "OK"
    }

    /** Full all-sections digest. System facts passed in; never probed here. */
    fun rows(signals: List<Signal>, verdeUp: Boolean, verdeAdbOpen: Boolean?,
             tvAdbOpen: Boolean?, bridgeOn: Boolean, wanIp: String = "",
             nfcState: String = "unknown"): List<DigestRow> {
        val out = mutableListOf<DigestRow>()
        val ble = bleRows(signals)
        out += ble.ifEmpty { listOf(DigestRow("BLE", "no BLE seen this scan",
            "Bluetooth + Location ON, then Refresh", null, "OK",
            "BLE advertisement — identify or approve if yours",
            "SecMon BLE advertisement scan")) }
        signals.filter { it.source == Source.WIFI }.sortedByDescending { it.rssi ?: -999 }
            .forEach { s ->
                val open = !s.detail.contains("WPA") && !s.detail.contains("WEP")
                out += DigestRow("WiFi", s.label, s.detail.substringAfter("·").trim(),
                    s.rssi, if (open && !s.approved) "WARNING" else "OK",
                    if (open) "open network — evil-twin / sniffing watch" else "evil-twin watch (same SSID, new BSSID)",
                    "SecMon Wi-Fi scan", s.approved, enumText = s.enumText())
            }
        if (signals.none { it.source == Source.WIFI }) out += DigestRow("WiFi",
            "no WiFi seen this scan", "Wi-Fi ON + Location, then Refresh", null, "OK",
            "evil-twin watch (same SSID, new BSSID)", "SecMon Wi-Fi scan")
        signals.filter { it.source == Source.CELL }.sortedByDescending { it.rssi ?: -999 }
            .forEach { s -> out += DigestRow("Cell", cellLabel(s), "${s.rssi ?: "?"} dBm",
                s.rssi, "OK", "rogue-tower watch (new cell, weak neighbours)",
                "SecMon TelephonyManager cell info", s.approved,
                enumText = s.enumText()) }
        if (signals.none { it.source == Source.CELL }) out += DigestRow("Cell",
            "no cell seen this scan", "telephony permission / SIM", null, "OK",
            "rogue-tower watch (new cell, weak neighbours)",
            "SecMon TelephonyManager cell info")
        signals.filter { it.source == Source.LAN }.forEach { s ->
            out += DigestRow("LAN", s.label, s.detail, null,
                if (s.approved) "OK" else "WARNING",
                "open ports (detail) — identify/approve if yours",
                "SecMon LAN sweep + ARP", s.approved, enumText = s.enumText())
        }
        if (signals.none { it.source == Source.LAN }) out += DigestRow("LAN",
            "no LAN hosts seen this scan", "join home Wi-Fi, then Refresh", null, "OK",
            "open ports (detail) — identify/approve if yours",
            "SecMon LAN sweep + ARP")
        signals.filter { it.source == Source.SSDP }.forEach { s ->
            out += DigestRow("LAN", "UPnP ${s.label}", s.detail, null,
                if (s.approved) "OK" else "WARNING",
                "UPnP/SSDP responder — identify; UPnP maps = WAN exposure",
                "SSDP M-SEARCH (passive, no control)", s.approved,
                enumText = s.enumText())
        }
        signals.filter { it.source == Source.MDNS }.forEach { s ->
            out += DigestRow("LAN", "mDNS ${s.label}", s.detail, null,
                if (s.approved) "OK" else "OK",
                "mDNS service advert — identify service/owner",
                "NsdManager mDNS browse", s.approved, enumText = s.enumText())
        }
        out += DigestRow("WAN", if (wanIp.isBlank()) "public IP not checked" else wanIp,
            "router 192.168.4.1 · UPnP/remote-admin check in Devices", null,
            "OK", // unchecked WAN is unknown, not a warning (avoids false verdict)
            "WAN exposure = UPnP port maps + remote admin — keep both OFF",
            "public-IP lookup (info only, never probed)")
        listOf("verde 192.168.4.26" to verdeAdbOpen, "TV 192.168.4.23" to tvAdbOpen)
            .forEach { (name, open) ->
                out += DigestRow("ADB", "$name:5555 " + when (open) {
                    true -> "OPEN"; false -> "closed"; null -> "not checked" },
                    "listed, never auto-used", null,
                    if (open == true) "CRITICAL" else if (open == null) "WARNING" else "OK",
                    "ADB shell — mesh proxy/tailnet; LAN open = flagged only, left running, never auto-disabled",
                    "TCP 5555 check")
            }
        out += DigestRow("Verde", if (verdeUp) "server UP · tailnet 100.86.112.88 / verde" else "server DOWN/unknown",
            "cam via Tailscale SSH :8022 tunnel 127.0.0.1:18788", null,
            if (verdeUp) "OK" else "WARNING",
            "token + Samsung allowlist; no LAN cam path",
            "tunnel /health via 127.0.0.1:18788 only")
        val tv = signals.firstOrNull { it.source == Source.TV }
        out += DigestRow("TV", tv?.let { "BeyondTV5 ${it.detail}" } ?: "BeyondTV5 .23 not seen this scan",
            "TCL · Cast/receiver", null, if (tvAdbOpen == true) "CRITICAL" else "OK",
            "Cast/receiver/ssh — ADB via Samsung proxy :15556", "port check 8008/8443/5555")
        out += DigestRow("SecMon", "Bridge " + if (bridgeOn) "ON :47821" else "OFF",
            "RF/BLE live pull for HUB + Termux shell", null,
            if (bridgeOn) "OK" else "WARNING",
            "localhost token — rotate if ever pasted/screenshotted",
            "Bridge port/token-file check")
        out += DigestRow("NFC", nfcState, "tag tap only (foreground)", null, "OK",
            "no background tag sniffing", "NfcAdapter state")
        return out
    }

    /** v3.7.1 compact row meta: type · detection · way-in hint (one line). */
    fun compactMeta(r: DigestRow): String =
        "${r.section} · detected: ${r.detected} · tap way-in"

    /** v4.1.52 copy target: first URL, else first IPv4/host:port, else label. */
    fun targetOf(r: DigestRow): String {
        val hay = listOf(r.label, r.detail, r.enumText).joinToString(" ")
        Regex("https?://[^\\s·]+").find(hay)?.let { return it.value.trimEnd('.', ',', ')') }
        Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d{1,5})?\\b").find(hay)?.let { return it.value }
        Regex("\\b[0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5}\\b").find(hay)?.let { return it.value }
        return r.label.removePrefix("UPnP ").removePrefix("mDNS ").trim()
    }
    fun urlOf(r: DigestRow): String? =
        Regex("https?://[^\\s·]+").find(listOf(r.label, r.detail, r.enumText).joinToString(" "))
            ?.value?.trimEnd('.', ',', ')')
    fun fullText(r: DigestRow): String = buildString {
        appendLine(r.label)
        if (r.detail.isNotBlank()) appendLine(r.detail)
        appendLine("section: ${r.section}")
        appendLine("detected: ${r.detected}")
        appendLine("way-in: ${r.wayIn}")
        appendLine("target: ${targetOf(r)}")
        if (r.enumText.isNotBlank()) { appendLine("FULL ENUMERATION"); append(r.enumText) }
    }.trim()

    fun summaryLine(signals: List<Signal>, rows: List<DigestRow>): String {
        fun n(src: Source) = signals.count { it.source == src }
        return "${verdict(rows)} · BLE ${n(Source.BLE)} · WiFi ${n(Source.WIFI)} · " +
            "Cell ${n(Source.CELL)} · LAN ${n(Source.LAN)} · " +
            "${rows.count { it.severity == "CRITICAL" }} critical · " +
            "${rows.count { it.severity == "WARNING" }} warning"
    }
}
