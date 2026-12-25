package com.example.secmon.core

/** v2.10.0 Packet Lab: Wireshark-equivalent loop, snoop-first.
 *  Primary source = Android Bluetooth HCI snoop log (btsnoop_hci.log):
 *  enable Developer Options > Bluetooth HCI snoop log, toggle Bluetooth,
 *  pair own device, import/share the log here. Read-only analysis of own
 *  captures only: no injection, no exploit payload, no deauth/clone.
 *  Extends the v2.8/v2.9 BLE sandbox + advert debugger (dedupe: same
 *  Bluetooth section, packet timeline is the new layer, not a new scanner). */
data class PacketEvent(
    val seq: Int, val tsMs: Long, val dir: String, val proto: String,
    val type: String, val summary: String, val detail: String = "",
    val hex: String = "", val address: String = "",
) {
    val line: String get() = "#$seq $dir $proto $type $summary"
}

object PacketLabLogic {
    val FILTERS = listOf("all", "btsmp", "bthci_cmd", "bthci_evt", "btatt", "live")
    const val SNOOP_GUIDE =
        "Snoop loop: Settings > Developer Options > Enable Bluetooth HCI " +
        "snoop log ON > toggle Bluetooth OFF/ON > pair your own device > " +
        "copy btsnoop_hci.log to Downloads > Import snoop log here. " +
        "Termux twin: btcap loop watches ~/downloads/btsnoop_hci.log."
    const val CVE_NOTE =
        "CVE-2018-5383: invalid-curve public key during pairing. Fixed " +
        "Android 2018-06-05 patch / iOS 11.4 / macOS 10.13.6. Samsung " +
        "A42 patch level is far newer: expect validation PASS/abort on " +
        "invalid keys. Read-only timeline only."

    fun smpName(op: Int): String = when (op) {
        0x01 -> "Pairing Request"; 0x02 -> "Pairing Response"
        0x03 -> "Pairing Confirm"; 0x04 -> "Pairing Random"
        0x05 -> "Pairing Failed"; 0x06 -> "Encryption Information"
        0x07 -> "Central Identification"; 0x08 -> "Identity Information"
        0x09 -> "Identity Address Information"; 0x0A -> "Signing Information"
        0x0B -> "Security Request"; 0x0C -> "Public Key"
        0x0D -> "DHKey Check"; 0x0E -> "Keypress Notification"
        else -> "SMP 0x%02x".format(op)
    }
    fun attName(op: Int): String = when (op) {
        0x01 -> "Error Response"; 0x02 -> "Exchange MTU Request"
        0x03 -> "Exchange MTU Response"; 0x04 -> "Find Information Request"
        0x08 -> "Read By Type Request"; 0x09 -> "Read By Type Response"
        0x0A -> "Read Request"; 0x0B -> "Read Response"
        0x12 -> "Write Request"; 0x13 -> "Write Response"
        0x1B -> "Handle Value Notification"; 0x1D -> "Handle Value Indication"
        0x52 -> "Write Command"
        else -> "ATT 0x%02x".format(op)
    }
    fun hciEventName(code: Int): String = when (code) {
        0x05 -> "Disconnection Complete"; 0x08 -> "Encryption Change"
        0x0E -> "Command Complete"; 0x0F -> "Command Status"
        0x13 -> "Number Of Completed Packets"; 0x3E -> "LE Meta"
        else -> "HCI Event 0x%02x".format(code)
    }
    fun hex(bytes: ByteArray, max: Int = 96): String =
        bytes.take(max).joinToString("") { "%02x".format(it) } +
            if (bytes.size > max) "…" else ""

    private fun u32be(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF) shl 24) or ((b[o + 1].toLong() and 0xFF) shl 16) or
        ((b[o + 2].toLong() and 0xFF) shl 8) or (b[o + 3].toLong() and 0xFF)
    private fun u64be(b: ByteArray, o: Int): Long =
        (0 until 8).fold(0L) { acc, i -> (acc shl 8) or (b[o + i].toLong() and 0xFF) }

    /** Parse btsnoop_hci.log bytes. Returns events; empty + caller checks
     *  isBtsnoop for honest error. Truncated tail record is ignored. */
    fun isBtsnoop(bytes: ByteArray): Boolean =
        bytes.size >= 16 && String(bytes, 0, 7, Charsets.US_ASCII) == "btsnoop"

    fun parseBtsnoop(bytes: ByteArray): List<PacketEvent> {
        if (!isBtsnoop(bytes)) return emptyList()
        val out = mutableListOf<PacketEvent>()
        var o = 16; var seq = 0
        while (o + 24 <= bytes.size) {
            val incl = u32be(bytes, o + 4).toInt()
            val flags = u32be(bytes, o + 8)
            val tsUs = u64be(bytes, o + 16)
            if (incl < 0 || o + 24 + incl > bytes.size) break
            val pkt = bytes.copyOfRange(o + 24, o + 24 + incl)
            seq++
            // btsnoop epoch = microseconds since 0000-01-01; unix offset:
            val tsMs = (tsUs - 62167219200000000L) / 1000
            val dir = if (flags and 1L == 1L) "RX" else "TX"
            out += decodeHci(seq, tsMs, dir, pkt)
            o += 24 + incl
        }
        return out
    }

    fun decodeHci(seq: Int, tsMs: Long, dir: String, pkt: ByteArray): PacketEvent {
        if (pkt.isEmpty()) return PacketEvent(seq, tsMs, dir, "HCI", "empty", "empty record")
        val body = pkt.copyOfRange(1, pkt.size)
        return when (pkt[0].toInt() and 0xFF) {
            0x01 -> { // HCI Command: opcode LE16 + param len
                val op = if (body.size >= 2)
                    (body[0].toInt() and 0xFF) or ((body[1].toInt() and 0xFF) shl 8) else 0
                PacketEvent(seq, tsMs, dir, "bthci_cmd", "HCI Command",
                    "opcode 0x%04x ogf=0x%02x ocf=0x%03x params=${maxOf(0, body.size - 3)}B"
                        .format(op, op shr 10, op and 0x3FF),
                    "HCI command packet", hex(pkt))
            }
            0x04 -> { // HCI Event: code + param len
                val code = if (body.isNotEmpty()) body[0].toInt() and 0xFF else 0
                val extra = when {
                    code == 0x08 && body.size >= 5 ->
                        "status=${body[1].toInt() and 0xFF} handle=0x%04x encryption=${body[4].toInt() and 0xFF}"
                            .format((body[2].toInt() and 0xFF) or ((body[3].toInt() and 0xFF) shl 8))
                    code == 0x3E && body.size >= 2 ->
                        "subevent=0x%02x".format(body[1].toInt() and 0xFF)
                    else -> "params=${maxOf(0, body.size - 2)}B"
                }
                PacketEvent(seq, tsMs, dir, "bthci_evt", hciEventName(code),
                    extra, "HCI event packet", hex(pkt))
            }
            0x02 -> decodeAcl(seq, tsMs, dir, pkt, body)
            0x03 -> PacketEvent(seq, tsMs, dir, "HCI", "SCO", "${body.size}B voice", "", hex(pkt))
            else -> PacketEvent(seq, tsMs, dir, "HCI", "type 0x%02x".format(pkt[0]),
                "${pkt.size}B", "unknown HCI packet type", hex(pkt))
        }
    }

    private fun decodeAcl(seq: Int, tsMs: Long, dir: String,
                          pkt: ByteArray, body: ByteArray): PacketEvent {
        if (body.size < 8) return PacketEvent(seq, tsMs, dir, "HCI", "ACL short",
            "${body.size}B", "", hex(pkt))
        val handle = (body[0].toInt() and 0xFF) or ((body[1].toInt() and 0xFF) shl 8)
        val l2len = (body[4].toInt() and 0xFF) or ((body[5].toInt() and 0xFF) shl 8)
        val cid = (body[6].toInt() and 0xFF) or ((body[7].toInt() and 0xFF) shl 8)
        val payload = body.copyOfRange(8, body.size)
        val h = "handle=0x%03x".format(handle and 0x0FFF)
        return when (cid) {
            0x0006 -> { // SMP
                val op = if (payload.isNotEmpty()) payload[0].toInt() and 0xFF else 0
                val extra = when (op) {
                    0x01, 0x02 -> if (payload.size >= 7)
                        "ioCap=${payload[1].toInt() and 0xFF} oob=${payload[2].toInt() and 0xFF} " +
                        "authReq=0x%02x maxKey=${payload[4].toInt() and 0xFF}"
                            .format(payload[3].toInt() and 0xFF) else ""
                    0x05 -> "reason=${if (payload.size > 1) payload[1].toInt() and 0xFF else -1}"
                    0x0C -> "ECDH public key ${payload.size - 1}B (x+y) — validation point"
                    else -> "${payload.size}B"
                }
                PacketEvent(seq, tsMs, dir, "btsmp", smpName(op),
                    "$h $extra", "L2CAP CID 0x0006 SMP len=$l2len", hex(pkt))
            }
            0x0004 -> { // ATT
                val op = if (payload.isNotEmpty()) payload[0].toInt() and 0xFF else 0
                val handleAtt = if (payload.size >= 3)
                    " attHandle=0x%04x".format(
                        (payload[1].toInt() and 0xFF) or ((payload[2].toInt() and 0xFF) shl 8))
                    else ""
                PacketEvent(seq, tsMs, dir, "btatt", attName(op),
                    "$h$handleAtt ${payload.size}B", "L2CAP CID 0x0004 ATT len=$l2len", hex(pkt))
            }
            else -> PacketEvent(seq, tsMs, dir, "L2CAP", "CID 0x%04x".format(cid),
                "$h len=$l2len ${payload.size}B", "ACL/L2CAP data", hex(pkt))
        }
    }

    fun filter(events: List<PacketEvent>, chip: String, text: String): List<PacketEvent> =
        events.filter { e ->
            (chip == "all" || e.proto == chip || (chip == "live" && e.proto == "live")) &&
            (text.isBlank() || e.line.contains(text, true) ||
                e.detail.contains(text, true) || e.address.contains(text, true))
        }

    /** v4.0.2 audit: ONE cap for import + live loop. Imported capture
     *  packets (proto != "live") are never trimmed by a live tick;
     *  only live rows ring-trim to LIVE_CAP. */
    const val MAX_EVENTS = 2000
    const val MAX_IMPORT_BYTES = 64 * 1_048_576
    /** Whole stream, or null when empty or larger than [max]. */
    fun readCapped(input: java.io.InputStream, max: Int = MAX_IMPORT_BYTES): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(65_536)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray().takeIf { it.isNotEmpty() }
    }
    const val LIVE_CAP = 500
    fun mergeLoop(current: List<PacketEvent>, incoming: List<PacketEvent>,
                  paused: Boolean): List<PacketEvent> {
        if (paused) return current
        val seen = current.map { it.seq to it.summary }.toSet()
        val merged = current + incoming.filter { (it.seq to it.summary) !in seen }
        val imported = merged.filter { it.proto != "live" }.takeLast(MAX_EVENTS)
        val live = merged.filter { it.proto == "live" }.takeLast(LIVE_CAP)
        return (imported + live).takeLast(MAX_EVENTS + LIVE_CAP)
    }

    fun liveEvent(seq: Int, label: String, address: String, detail: String,
                  rssi: Int?): PacketEvent =
        PacketEvent(seq, System.currentTimeMillis(), "RX", "live", "scan event",
            "$label ${rssi?.let { "$it dBm" } ?: ""} $detail".trim(),
            "CORE BLE/classic scan loop (extends advert debugger)", "", address)

    /** CVE-2018-5383 pairing verdict from timeline only. */
    fun cveVerdict(events: List<PacketEvent>): String {
        val pk = events.indexOfFirst { it.proto == "btsmp" && it.type == "Public Key" }
        if (pk < 0) return "UNKNOWN — no SMP Public Key in capture yet. " +
            "Enable HCI snoop, pair own device, import btsnoop_hci.log."
        val after = events.drop(pk + 1)
        val failed = after.any { it.type == "Pairing Failed" }
        val continued = after.any { it.type == "DHKey Check" || it.type == "Encryption Change" }
        return when {
            failed -> "VALIDATION LIKELY PASS — pairing aborted after Public Key " +
                "(invalid key rejected or pairing cancelled). $CVE_NOTE"
            continued -> "CONTINUED — DHKey/encryption followed Public Key. " +
                "Normal for a valid key on patched devices; capture alone " +
                "cannot prove invalid-key acceptance. $CVE_NOTE"
            else -> "UNKNOWN — Public Key seen, no DHKey/encryption/failure yet. $CVE_NOTE"
        }
    }

    fun summary(events: List<PacketEvent>): String {
        val byProto = events.groupBy { it.proto }.entries
            .joinToString(" ") { "${it.key}=${it.value.size}" }
        val smp = events.count { it.proto == "btsmp" }
        return "packetlab events=${events.size} smp=$smp $byProto"
    }
    fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n")
    fun exportJson(events: List<PacketEvent>): String =
        "{\"ok\":true,\"source\":\"core-packetlab\",\"count\":${events.size}," +
        "\"summary\":\"${esc(summary(events))}\",\"cve\":\"${esc(cveVerdict(events))}\"," +
        "\"events\":[" + events.joinToString(",") { e ->
            "{\"seq\":${e.seq},\"ts\":${e.tsMs},\"dir\":\"${e.dir}\",\"proto\":\"${e.proto}\"," +
            "\"type\":\"${esc(e.type)}\",\"summary\":\"${esc(e.summary)}\"," +
            "\"address\":\"${esc(e.address)}\",\"hex\":\"${e.hex}\"}" } + "]}"
    fun exportCsv(events: List<PacketEvent>): String {
        val q = 34.toChar().toString()
        fun cell(v: Any): String = q + v.toString().replace(q, q + q) + q
        return "seq,ts_ms,dir,proto,type,summary,address,hex\n" +
            events.joinToString("\n") { e ->
                listOf(e.seq, e.tsMs, e.dir, e.proto, e.type, e.summary,
                    e.address, e.hex).joinToString(",") { cell(it) } }
    }
}
