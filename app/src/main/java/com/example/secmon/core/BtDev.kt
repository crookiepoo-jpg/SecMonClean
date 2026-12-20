package com.example.secmon.core

/** v4.0.6 Bluetooth debug/develop practice [pure logic].
 *  Real hands-on lanes, own-device/nearby read-only:
 *  1] GATT explorer — connect on explicit tap, discover every service,
 *     read every readable characteristic, decode values. NEVER write,
 *     never bond/pair, never enable notifications. Serial masked.
 *  2] Advert builder — design your OWN advert [CORE- label forced so it
 *     can never impersonate another device], preview exact AD bytes +
 *     31-byte budget + plain decode, broadcast 30s auto-off, verify on
 *     verde/TV/second scan. Manufacturer preset uses test company
 *     0xFFFF only — never another maker's ID.
 *  Manual-only: nothing here runs without a tap. No clipboard, no
 *  repeat notifications. Deferred lanes stay out. */
object GattDevLogic {
    const val MAX_READS = 48
    const val TIMEOUT_MS = 25_000L

    fun charName(short: String): String = when (short.lowercase()) {
        "2a00" -> "Device Name"; "2a01" -> "Appearance"
        "2a02" -> "Peripheral Privacy Flag"; "2a03" -> "Reconnection Address"
        "2a04" -> "Preferred Connection Params"; "2a05" -> "Service Changed"
        "2a19" -> "Battery Level"; "2a24" -> "Model Number"
        "2a25" -> "Serial Number (masked)"; "2a26" -> "Firmware Revision"
        "2a27" -> "Hardware Revision"; "2a28" -> "Software Revision"
        "2a29" -> "Manufacturer Name"; "2a2a" -> "IEEE Regulatory List"
        "2a37" -> "Heart Rate Measurement"; "2a38" -> "Body Sensor Location"
        "2a4a" -> "HID Information"; "2a4b" -> "HID Report Map"
        "2a4c" -> "HID Control Point (write — never touched)"
        "2a4d" -> "HID Report (notify — never subscribed)"
        "2a4e" -> "Protocol Mode"; "2a50" -> "PnP ID"
        "2a6e" -> "Temperature"; "2a6f" -> "Humidity"
        else -> "characteristic $short"
    }

    /** Android BluetoothGattCharacteristic property bits -> plain text. */
    fun propsText(props: Int): String {
        val out = mutableListOf<String>()
        if (props and 0x02 != 0) out += "READ"
        if (props and 0x04 != 0) out += "WRITE-NO-RESPONSE"
        if (props and 0x08 != 0) out += "WRITE"
        if (props and 0x10 != 0) out += "NOTIFY"
        if (props and 0x20 != 0) out += "INDICATE"
        if (props and 0x01 != 0) out += "BROADCAST"
        if (props and 0x40 != 0) out += "SIGNED-WRITE"
        if (props and 0x80 != 0) out += "EXTENDED"
        return out.joinToString("|").ifBlank { "none" }
    }

    fun readable(props: Int): Boolean = props and 0x02 != 0

    /** Decode a read value: known chars typed, else printable text +
     *  hex + LE ints. Serial [2a25] is present/masked only. */
    fun decodeValue(short: String, bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return "(empty)"
        if (short.lowercase() == "2a25")
            return "present (masked, never shown/stored)"
        when (short.lowercase()) {
            "2a19" -> PlatcoProbeLogic.parseBattery(bytes)?.let {
                return "$it% battery" }
            "2a01" -> PlatcoProbeLogic.parseAppearance(bytes)?.let {
                return "$it ${BtPkgLogic.appearanceName(it)}" }
            "2a50" -> PlatcoProbeLogic.parsePnpId(bytes)?.let { (v, p, ver) ->
                return "vendor=0x%04X (%s) product=0x%04X version=0x%04X"
                    .format(v, BtPkgLogic.companyName(v), p, ver) }
            "2a4a" -> PlatcoProbeLogic.parseHidInfo(bytes)
                .takeIf { it.isNotBlank() }?.let { return it }
            "2a4b" -> return PlatcoProbeLogic.parseReportMap(bytes).summary
        }
        val hex = BtPkgLogic.hexOf(bytes)
        val text = PlatcoProbeLogic.textOf(bytes)
        val printable = text.isNotBlank() && text.all { it.code in 32..126 }
        val le = when {
            bytes.size == 1 -> " uint8=${bytes[0].toInt() and 0xFF}"
            bytes.size == 2 -> " uint16le=" +
                ((bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8))
            bytes.size == 4 -> " uint32le=" + (0..3).fold(0L) { a, i ->
                a or ((bytes[i].toLong() and 0xFF) shl (8 * i)) }
            else -> ""
        }
        return (if (printable) "\"$text\" " else "") + "hex=$hex$le (${bytes.size}B)"
    }

    fun serviceLine(short: String, charCount: Int): String =
        "▸ service $short ${BtPkgLogic.serviceName(short)} · $charCount characteristic(s)"

    fun charLine(short: String, props: Int, value: String?): String =
        "    $short ${charName(short)} [${propsText(props)}]" +
            when {
                value != null -> " = $value"
                readable(props) -> " = (read failed/pending)"
                else -> " — not readable, listed only (never written/subscribed)"
            }

    val DRILLS = listOf(
        "Drill 1 — decode: open a row, match each advert field to the raw hex.",
        "Drill 2 — GATT: tap GATT explore on your controller/buds; find Device Info manufacturer/model + battery. Write/notify chars are listed, never touched.",
        "Drill 3 — build: change the CORE- label/payload, watch AD bytes + 31B budget change, broadcast 30s, find it in verde/TV scan or a second phone.",
        "Drill 4 — distance: walk away with row open; RSSI zone vs real metres teaches tx-power/RSSI error through walls.",
        "Drill 5 — identity: advert name/services are claims. GATT manufacturer/PnP is stronger evidence; bonding state is Android's, pairing stays in Settings.",
    )
}

/** Advert builder presets. Own-device only: CORE- label forced,
 *  generic/own UUIDs, test manufacturer 0xFFFF. No impersonation. */
object AdvertBuilderLogic {
    data class Preset(val id: String, val label: String,
                      val service16: String?, val plain: String)
    val PRESETS = listOf(
        Preset("core", "CORE beacon (own UUID)", null,
            "CORE's own 128-bit UUID + your label as service data. Safest practice advert."),
        Preset("battery", "Battery service 180F", "180f",
            "Generic Battery service + label payload. Teaches service-data layout."),
        Preset("devinfo", "Device Info 180A", "180a",
            "Generic Device Info service + label payload."),
        Preset("mfrtest", "Manufacturer test FFFF", null,
            "Manufacturer data under test company 0xFFFF + label. Never another maker's ID."),
    )
    const val MAX_LABEL = 12
    const val BUDGET = 31

    /** Force CORE- prefix, strip anything not [A-Z0-9-], cap length. */
    fun cleanLabel(raw: String): String {
        var s = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it == '-' }
            .trim('-')
        if (!s.startsWith("CORE")) s = "CORE-" + s.removePrefix("-")
        s = s.take(MAX_LABEL).trimEnd('-')
        // v4.0.8 CI fix: empty label became "CORE-" -> trimmed to
        // "CORE", failing cleanLabel("") == "CORE-TEST".
        if (s.isBlank() || s == "CORE") s = "CORE-TEST"
        return s
    }

    /** Exact AD-structure bytes the design represents [flags + service
     *  + payload + tx]. Android adds flags/tx itself on air; the service
     *  + payload bytes are byte-exact. */
    fun adBytes(presetId: String, rawLabel: String, txDbm: Int = -59): ByteArray {
        val label = cleanLabel(rawLabel).toByteArray(Charsets.US_ASCII)
        val out = mutableListOf<Byte>()
        fun field(type: Int, data: ByteArray) {
            out += (data.size + 1).toByte(); out += type.toByte()
            data.forEach { out += it }
        }
        field(0x01, byteArrayOf(0x06)) // flags LE general + BR/EDR not supported
        when (presetId) {
            "battery", "devinfo" -> {
                val u = if (presetId == "battery") 0x180F else 0x180A
                field(0x03, byteArrayOf((u and 0xFF).toByte(), (u shr 8).toByte()))
                field(0x16, byteArrayOf((u and 0xFF).toByte(), (u shr 8).toByte()) + label)
            }
            "mfrtest" -> field(0xFF, byteArrayOf(0xFF.toByte(), 0xFF.toByte()) + label)
            else -> { // core own 128-bit UUID, little-endian on air
                val uuid = TagLogic.BEACON_UUID.replace("-", "")
                    .chunked(2).map { it.toInt(16).toByte() }.reversed()
                    .toByteArray()
                field(0x07, uuid)
                field(0x21, uuid + label)
            }
        }
        field(0x0A, byteArrayOf(txDbm.toByte()))
        return out.toByteArray()
    }

    fun preview(presetId: String, rawLabel: String): List<String> {
        val bytes = adBytes(presetId, rawLabel)
        val preset = PRESETS.firstOrNull { it.id == presetId } ?: PRESETS[0]
        val over = bytes.size > BUDGET
        val lines = mutableListOf<String>()
        lines += "${preset.label} · label ${cleanLabel(rawLabel)}"
        lines += preset.plain
        lines += "AD bytes ${bytes.size}/$BUDGET " +
            if (over) "⚠ OVER legacy 31B budget — shorten label (Android may drop fields)"
            else "✓ fits legacy 31B advert"
        lines += "hex: " + BtPkgLogic.hexOf(bytes)
        AdvertDebugLogic.decode(bytes).forEach {
            lines += "• ${it.label}: ${it.value}" }
        lines += "On air Android adds flags/tx; service+payload bytes above are exact. " +
            "Custom name field is NOT broadcast (that would need renaming the phone's " +
            "Bluetooth name — CORE never does that); label rides in the payload."
        return lines
    }

    fun fits(presetId: String, rawLabel: String): Boolean =
        adBytes(presetId, rawLabel).size <= BUDGET
}
