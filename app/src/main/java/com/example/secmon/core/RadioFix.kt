package com.example.secmon.core

/** BLE + NFC weak/not-working fix (v3.7.1): pure diagnostics/remedy logic.
 *  Root causes fixed: (1) every Refresh force-restarted the BLE scan —
 *  Android throttles >5 scan starts/30s (SCAN_FAILED code 6) and returns
 *  zero results, so raw BLE read 0; one continuous low-latency scan is
 *  kept, restart only when dead/stale and outside the throttle window.
 *  (2) classic discovery cancel/restart on every scan fought BLE for the
 *  radio. (3) Start scan never requested Nearby-devices/location, so
 *  bonded seeding + results silently stayed empty. (4) NFC was status
 *  text buried in a collapsed card: no live state, no NDEF read, no
 *  writer, no remedy. Now: always-visible diagnostics + remedy buttons,
 *  foreground reader mode with NDEF text/URI read + own-tag write. */
object BleFixLogic {
    val VERSION: String = CoreVersion.VERSION
    /** Android scan-start throttle: >5 starts / 30s per app = code 6. */
    const val MIN_RESTART_MS = 8_000L
    const val STALE_MS = 45_000L
    const val CLASSIC_MIN_GAP_MS = 25_000L
    const val SCAN_WAIT_MS = 6_000L
    const val FRESH_MS = 10_000L
    const val SETTLE_MS = 1_000L

    /** Refresh can finish: adverts already flowing, or the first one had
     *  SETTLE_MS for others to follow, or SCAN_WAIT_MS ran out. */
    fun scanReady(startedAt: Long, lastResultAt: Long, now: Long): Boolean = when {
        now - startedAt >= SCAN_WAIT_MS -> true
        lastResultAt == 0L -> false
        lastResultAt <= startedAt -> startedAt - lastResultAt < FRESH_MS
        else -> now - startedAt >= SETTLE_MS
    }

    /** Decide whether a BLE (re)start is safe/useful right now. */
    fun restartDecision(running: Boolean, failed: Boolean, lastStartAt: Long,
                        lastResultAt: Long, now: Long, force: Boolean): String {
        if (!running || failed) return "start"
        val sinceStart = now - lastStartAt
        val sinceResult = if (lastResultAt == 0L) sinceStart else now - lastResultAt
        if (force && sinceStart >= MIN_RESTART_MS) return "restart"
        if (force) return "keep-throttle-guard"
        if (sinceResult >= STALE_MS && sinceStart >= MIN_RESTART_MS) return "restart-stale"
        return "keep-running"
    }
    fun classicDue(discovering: Boolean, lastClassicAt: Long, now: Long,
                   force: Boolean): Boolean =
        force || (!discovering && now - lastClassicAt >= CLASSIC_MIN_GAP_MS)

    /** Missing radio permissions, in request order (names only, pure). */
    fun missingPerms(sdk: Int, bleScan: Boolean, bleConnect: Boolean,
                     fineLoc: Boolean): List<String> {
        val out = mutableListOf<String>()
        if (sdk >= 31 && !bleScan) out += "BLUETOOTH_SCAN"
        if (sdk >= 31 && !bleConnect) out += "BLUETOOTH_CONNECT"
        if (!fineLoc) out += "ACCESS_FINE_LOCATION"
        return out
    }
    fun statusLine(btOn: Boolean, missing: List<String>, locOn: Boolean,
                   devices: Int, adverts: Int, diag: String): String = when {
        !btOn -> "BLE OFF — tap Fix BLE (opens Bluetooth settings)"
        missing.isNotEmpty() ->
            "BLE BLOCKED — missing ${missing.joinToString(", ")} · tap Fix BLE to grant"
        devices == 0 ->
            "BLE scanning, 0 yet · $diag · Location ${if (locOn) "on" else "OFF — Samsung may hide results, tap Fix BLE"} · keep scan on 10s near devices"
        else -> "BLE OK — $devices devices · $adverts adverts · continuous low-latency, no restart throttle"
    }
    fun remedy(btOn: Boolean, missing: List<String>, locOn: Boolean): String = when {
        !btOn -> "open-bluetooth-settings"
        missing.isNotEmpty() -> "request-permissions"
        !locOn -> "open-location-settings"
        else -> "boost-rescan"
    }
}

object NfcLogic {
    val VERSION: String = CoreVersion.VERSION
    fun statusLine(present: Boolean, on: Boolean, lastTag: String,
                   writePending: String): String = when {
        !present -> "NFC not present on this device — status only, no tag reads"
        !on -> "NFC OFF — tap NFC settings, turn NFC on, return to CORE"
        writePending.isNotBlank() ->
            "NFC WRITE ARMED — tap your own writable tag to write: $writePending"
        lastTag.isNotBlank() -> "NFC on · reader live · last: $lastTag"
        else -> "NFC on · reader live — tap a tag to the back of the phone (CORE foreground)"
    }
    /** Decode one NDEF Text record payload (status byte + lang + text). */
    fun decodeTextRecord(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        val langLen = payload[0].toInt() and 0x3F
        val utf16 = payload[0].toInt() and 0x80 != 0
        val start = 1 + langLen
        if (start >= payload.size) return ""
        return runCatching {
            String(payload, start, payload.size - start,
                if (utf16) Charsets.UTF_16 else Charsets.UTF_8)
        }.getOrDefault("")
    }
    val URI_PREFIXES = listOf("", "http://www.", "https://www.", "http://",
        "https://", "tel:", "mailto:", "ftp://anonymous:anonymous@",
        "ftp://ftp.", "ftps://", "sftp://", "smb://", "nfs://", "ftp://",
        "dav://", "news:", "telnet://", "imap:", "rtsp://", "urn:",
        "pop:", "sip:", "sips:", "tftp:", "btspp://", "btl2cap://",
        "btgoep://", "tcpobex://", "irdaobex://", "file://", "urn:epc:id:",
        "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:",
        "urn:nfc:")
    fun decodeUriRecord(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        val prefix = URI_PREFIXES.getOrElse(payload[0].toInt() and 0xFF) { "" }
        return prefix + String(payload, 1, payload.size - 1, Charsets.UTF_8)
    }
    /** What a tap should do: write if armed (own tag), else read. */
    fun tapAction(writePending: String): String =
        if (writePending.isNotBlank()) "write" else "read"
    fun writeVerdict(ok: Boolean, detail: String): String =
        if (ok) "NFC WRITE OK — $detail · tap again to read back"
        else "NFC WRITE FAILED — $detail · use your own writable NDEF tag, hold still on the back of the phone"
}
