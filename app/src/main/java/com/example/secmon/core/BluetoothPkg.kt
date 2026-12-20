package com.example.secmon.core

/** v2.9.0 whole-Bluetooth package (pure logic, unit-testable).
 *  Why Cody's headphones were invisible: classic Bluetooth (BR/EDR)
 *  audio gear does NOT send BLE advertisements, so a BLE scan can never
 *  see it. It shows via classic discovery (inquiry) or the bonded list.
 *  Why BLE rows often have no name: many advertisers omit the name from
 *  the advert (31-byte budget / privacy); the name may only come from
 *  the scan response, the bonded-device cache, or classic discovery.
 *  Sandbox contract unchanged: read-only adverts + classic inquiry,
 *  no connect/write/clone/spoof/replay; pairing via Settings UI only.
 *  nRF-style debugger = advert inspector: raw AD structures decoded
 *  like Nordic nRF Connect, from the phone radio (no dongle needed). */
data class ClassicDevice(
    val name: String, val address: String, val rssi: Int? = null,
    val deviceClass: Int = 0, val bonded: Boolean = false,
    val type: Int = 0, val lastSeen: Long = System.currentTimeMillis(),
) {
    val classLabel: String get() = BtPkgLogic.classLabel(deviceClass)
    val isAudio: Boolean get() = BtPkgLogic.isAudioClass(deviceClass)
}

object BtPkgLogic {
    // BluetoothClass major/minor values (hardcoded: pure, no Android dep)
    fun majorLabel(major: Int): String = when (major) {
        0x100 -> "computer"; 0x200 -> "phone"; 0x300 -> "networking"
        0x400 -> "audio/video"; 0x500 -> "peripheral"; 0x600 -> "imaging"
        0x700 -> "wearable"; 0x800 -> "toy"; 0x900 -> "health"
        else -> "misc"
    }
    fun classLabel(cls: Int): String {
        if (cls == 0) return "classic (class unknown)"
        val minor = when (cls) {
            0x404 -> "wearable headset"; 0x408 -> "hands-free"
            0x410 -> "microphone"; 0x414 -> "loudspeaker"
            0x418 -> "HEADPHONES"; 0x41C -> "portable audio"
            0x420 -> "car audio"; 0x424 -> "set-top box"; 0x428 -> "hi-fi audio"
            0x42C -> "VCR"; 0x430 -> "video camera"; 0x434 -> "camcorder"
            0x438 -> "video monitor"; 0x43C -> "TV/display+speaker"
            0x440 -> "video conferencing"; 0x448 -> "gaming/toy"
            0x104 -> "desktop"; 0x108 -> "laptop"; 0x20C -> "smartphone"
            0x580 -> "keyboard"; 0x5C0 -> "pointing/mouse"; 0x540 -> "joystick/gamepad"
            0x704 -> "watch"; 0x708 -> "glasses"
            else -> ""
        }
        return if (minor.isNotBlank()) "$minor (classic ${majorLabel(cls and 0x1F00)})"
        else "classic ${majorLabel(cls and 0x1F00)}"
    }
    fun isAudioClass(cls: Int): Boolean = (cls and 0x1F00) == 0x400
    fun typeLabel(type: Int): String = when (type) {
        1 -> "classic"; 2 -> "BLE"; 3 -> "dual-mode"; else -> "unknown-type"
    }

    /** Where a displayed name came from — or why there is none. */
    fun nameVerdict(advertName: String?, bondedName: String?,
                    classicName: String?, address: String): String = when {
        !advertName.isNullOrBlank() && advertName != address ->
            "name from BLE advert/scan-response: $advertName"
        !classicName.isNullOrBlank() && classicName != address ->
            "no BLE broadcast name — name from classic discovery: $classicName"
        !bondedName.isNullOrBlank() && bondedName != address ->
            "no broadcast name — name from bonded cache: $bondedName"
        else -> "no broadcast name (advert omits it: 31B budget/privacy; " +
            "classic-only gear never BLE-advertises — run classic discovery)"
    }

    fun companyName(id: Int): String = when (id) {
        0x004C -> "Apple"; 0x0006 -> "Microsoft"; 0x00E0 -> "Google"
        0x0075 -> "Samsung"; 0x0059 -> "Nordic Semiconductor"
        0x000F -> "Broadcom"; 0x001D -> "Qualcomm"; 0x0002 -> "Intel"
        0x0056 -> "Sony"; 0x00D2 -> "Bose"; 0x0087 -> "Garmin"
        0x01AB -> "Meta"; 0x038F -> "Xiaomi"; 0x004F -> "Logitech"
        else -> "company 0x%04X".format(id)
    }
    fun serviceName(shortUuid: String): String = when (shortUuid.lowercase()) {
        "1800" -> "Generic Access"; "1801" -> "Generic Attribute"
        "180a" -> "Device Info"; "180d" -> "Heart Rate"; "180f" -> "Battery"
        "1812" -> "HID"; "1816" -> "Cycling"; "181a" -> "Environmental"
        "feaa" -> "Eddystone"; "fe9f" -> "Exposure Notification"
        "fd6f" -> "Exposure/FindMy"; "fe2c" -> "Fast Pair"
        "fd5a" -> "Samsung"; "febe" -> "Bose"; "fe03" -> "Amazon"
        else -> "svc $shortUuid"
    }
    fun appearanceName(v: Int): String = when (v) {
        0 -> "unknown"; 64 -> "phone"; 128 -> "computer"; 192 -> "watch"
        256 -> "clock"; 320 -> "display"; 384 -> "remote control"
        448 -> "eye-glasses"; 512 -> "tag"; 576 -> "keyring"
        640 -> "media player"; 704 -> "barcode scanner"; 768 -> "thermometer"
        832 -> "heart-rate sensor"; 896 -> "blood-pressure"
        960 -> "HID"; 961 -> "keyboard"; 962 -> "mouse"; 963 -> "joystick"
        964 -> "gamepad"; 965 -> "digitizer"; 966 -> "card reader"
        1024 -> "glucose meter"; 1088 -> "running sensor"
        1152 -> "cycling"; 3136 -> "pulse oximeter"; 3200 -> "weight scale"
        3264 -> "outdoor sports"; else -> "appearance $v"
    }

    private fun hex(bytes: ByteArray, from: Int, len: Int): String =
        (from until minOf(from + len, bytes.size))
            .joinToString("") { "%02x".format(bytes[it]) }
    fun hexOf(bytes: ByteArray): String = hex(bytes, 0, bytes.size)

    /** nRF-Connect-style AD-structure decode of a raw advert. */
    fun parseAdvert(bytes: ByteArray): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i + 1 < bytes.size) {
            val len = bytes[i].toInt() and 0xFF
            if (len == 0 || i + len >= bytes.size + 1) break
            val type = bytes[i + 1].toInt() and 0xFF
            val v = i + 2; val n = len - 1
            if (v + n > bytes.size) break
            fun le16(o: Int) = (bytes[o].toInt() and 0xFF) or
                ((bytes[o + 1].toInt() and 0xFF) shl 8)
            out += when (type) {
                0x01 -> "flags 0x${hex(bytes, v, n)}" +
                    if (n > 0) " (${flagsText(bytes[v].toInt() and 0xFF)})" else ""
                0x02, 0x03 -> "UUID16 ${if (type == 0x02) "incomplete" else "complete"}: " +
                    (0 until n step 2).filter { v + it + 1 < v + n }
                        .joinToString(",") { val u = "%04x".format(le16(v + it))
                            "$u ${serviceName(u)}" }
                0x04, 0x05 -> "UUID32: ${hex(bytes, v, n)}"
                0x06, 0x07 -> "UUID128: ${hex(bytes, v, n)}"
                0x08 -> "short name: ${String(bytes, v, n, Charsets.UTF_8)}"
                0x09 -> "complete name: ${String(bytes, v, n, Charsets.UTF_8)}"
                0x0A -> "tx power ${if (n > 0) bytes[v].toInt() else 0} dBm"
                0x0D -> "device class ${hex(bytes, v, n)}"
                0x16 -> if (n >= 2) { val u = "%04x".format(le16(v))
                    "service data $u ${serviceName(u)}: ${hex(bytes, v + 2, n - 2)}" }
                    else "service data ${hex(bytes, v, n)}"
                0x19 -> if (n >= 2) "appearance ${appearanceName(le16(v))}"
                    else "appearance ${hex(bytes, v, n)}"
                0x20 -> "service data32: ${hex(bytes, v, n)}"
                0x21 -> "service data128: ${hex(bytes, v, n)}"
                0xFF -> if (n >= 2) { val c = le16(v)
                    "manufacturer ${companyName(c)}: ${hex(bytes, v + 2, n - 2)}" }
                    else "manufacturer ${hex(bytes, v, n)}"
                else -> "AD 0x%02x: %s".format(type, hex(bytes, v, n))
            }
            i += len + 1
        }
        return out
    }
    fun flagsText(f: Int): String = listOfNotNull(
        if (f and 0x01 != 0) "LE limited" else null,
        if (f and 0x02 != 0) "LE general" else null,
        if (f and 0x04 != 0) "BR/EDR not supported" else null,
        if (f and 0x08 != 0) "LE+BR/EDR controller" else null,
        if (f and 0x10 != 0) "LE+BR/EDR host" else null,
    ).joinToString(",").ifBlank { "none" }

    /** One debugger line per BLE device (nRF-style summary). */
    fun debugLine(d: BleDevice): String {
        val ads = if (d.rawAdv.isNotBlank())
            parseAdvert(d.rawAdv.chunked(2).map { it.toInt(16).toByte() }
                .toByteArray()).joinToString(" · ")
        else "no raw advert captured (bonded/classic only)"
        return "${d.name} ${d.address} ${d.rssi?.let { "$it dBm" } ?: "—"} " +
            "${d.kind} connectable=${d.connectable ?: "?"} phy=${d.phy.ifBlank { "?" }} " +
            "legacy=${d.legacy ?: "?"} name-src=${d.nameSource.ifBlank { "?" }} | $ads"
    }

    fun classicJson(devices: List<ClassicDevice>): String =
        devices.sortedByDescending { it.rssi ?: -999 }.joinToString(",", "[", "]") { d ->
            "{\"name\":\"${BleExportLogic.esc(d.name)}\",\"address\":\"${d.address}\"," +
            "\"rssi\":${d.rssi?.toString() ?: "null"},\"class\":\"${BleExportLogic.esc(d.classLabel)}\"," +
            "\"audio\":${d.isAudio},\"bonded\":${d.bonded}," +
            "\"type\":\"${typeLabel(d.type)}\",\"last_seen\":${d.lastSeen}}"
        }

    fun summary(classic: List<ClassicDevice>, bleCount: Int, discovering: Boolean): String =
        "Bluetooth pkg: BLE $bleCount · classic ${classic.size} " +
        "(${classic.count { it.isAudio }} audio, ${classic.count { it.bonded }} bonded) · " +
        "classic discovery ${if (discovering) "RUNNING ~12s" else "idle — tap Classic scan"}"

    fun hubLines(classic: List<ClassicDevice>): List<String> =
        classic.map { "CORE-BT ${it.address} ${it.name} ${it.classLabel} " +
            "rssi=${it.rssi ?: "?"} bonded=${it.bonded}" }
}


/** v4.0.6 Advert debugger, detailed + easy: structured AD decode with
 *  plain-English explanation per field, tap-row verdict. Read-only:
 *  decode only, never connect/write/clone/spoof/replay. */
data class AdvertField(val label: String, val value: String, val plain: String)

object AdvertDebugLogic {
    fun decodeHex(hex: String): List<AdvertField> {
        val clean = hex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        if (clean.length < 4 || clean.length % 2 != 0) return listOf(
            AdvertField("No advert captured", "—",
                "No raw BLE advert stored for this device yet. Tap Advert debugger " +
                "with scan on and the device nearby; classic/bonded-only gear never " +
                "sends BLE adverts, so it will always show this."))
        return decode(clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
    }

    fun decode(bytes: ByteArray): List<AdvertField> {
        val out = mutableListOf<AdvertField>()
        var i = 0
        fun hex(from: Int, len: Int) = BtPkgLogic.hexOf(
            bytes.copyOfRange(from, minOf(from + len, bytes.size)))
        while (i + 1 < bytes.size) {
            val len = bytes[i].toInt() and 0xFF
            if (len == 0) break
            val type = bytes[i + 1].toInt() and 0xFF
            val v = i + 2; val n = len - 1
            if (v + n > bytes.size) {
                out += AdvertField("⚠ Truncated field",
                    "AD 0x%02x claims %d bytes, only %d left".format(type, n, bytes.size - v),
                    "Advert is cut off or malformed. Treat identity claims from it as " +
                    "untrusted; a well-behaved device never sends this.")
                break
            }
            fun le16(o: Int) = (bytes[o].toInt() and 0xFF) or
                ((bytes[o + 1].toInt() and 0xFF) shl 8)
            out += when (type) {
                0x01 -> AdvertField("Flags", hex(v, n),
                    "How it wants to be found: " +
                    BtPkgLogic.flagsText(if (n > 0) bytes[v].toInt() and 0xFF else 0) +
                    ". 'BR/EDR not supported' = BLE-only device.")
                0x02, 0x03 -> AdvertField(
                    "Services offered (${if (type == 0x02) "partial list" else "full list"})",
                    (0 until n step 2).filter { v + it + 1 < v + n }
                        .joinToString(", ") { val u = "%04x".format(le16(v + it))
                            "$u ${BtPkgLogic.serviceName(u)}" },
                    "What the device can do if connected. HID = keyboard/mouse/" +
                    "controller, Battery/Device Info are normal, Fast Pair/Eddystone " +
                    "= setup/beacon. A service listed is a claim, not proof.")
                0x04, 0x05 -> AdvertField("Services (32-bit)", hex(v, n),
                    "Less common service IDs. Rare on consumer gear.")
                0x06, 0x07 -> AdvertField("Services (128-bit)", hex(v, n),
                    "Custom/vendor service ID. Identifies the product family, " +
                    "not the individual device.")
                0x08 -> AdvertField("Short name", String(bytes, v, n, Charsets.UTF_8),
                    "Name the device broadcasts. Anyone nearby can copy a name — " +
                    "name alone never proves identity.")
                0x09 -> AdvertField("Name", String(bytes, v, n, Charsets.UTF_8),
                    "Full broadcast name. Anyone nearby can copy a name — " +
                    "name alone never proves identity.")
                0x0A -> AdvertField("Transmit power",
                    "${if (n > 0) bytes[v].toInt() else 0} dBm",
                    "How loud it claims to shout. Compared with received signal " +
                    "(RSSI) it gives a rough distance — walls/body skew it.")
                0x0D -> AdvertField("Device class", hex(v, n),
                    "Classic-Bluetooth category (phone/headphones/etc).")
                0x16 -> if (n >= 2) { val u = "%04x".format(le16(v))
                    AdvertField("Service data · $u ${BtPkgLogic.serviceName(u)}",
                        hex(v + 2, n - 2),
                        "Live data inside the advert (battery %, tracker ID, " +
                        "beacon payload). This is the part trackers/beacons use.")
                } else AdvertField("Service data", hex(v, n), "Live advert payload.")
                0x19 -> AdvertField("Appearance",
                    if (n >= 2) BtPkgLogic.appearanceName(le16(v)) else hex(v, n),
                    "What the device says it looks like. Self-declared — a " +
                    "controller can claim 'remote control', a tracker can claim 'tag'.")
                0x20, 0x21 -> AdvertField("Service data (wide UUID)", hex(v, n),
                    "Live advert payload under a custom service ID.")
                0xFF -> if (n >= 2) { val c = le16(v)
                    AdvertField("Manufacturer · ${BtPkgLogic.companyName(c)}",
                        hex(v + 2, n - 2),
                        "Maker ID + vendor payload (model/state/serial fragments). " +
                        "Apple/Microsoft/Google/Samsung payloads are usually phones, " +
                        "buds, watches or find-my style beacons.")
                } else AdvertField("Manufacturer data", hex(v, n), "Vendor payload.")
                else -> AdvertField("AD type 0x%02x".format(type), hex(v, n),
                    "Uncommon field type. Not decoded — raw bytes shown so " +
                    "nothing is hidden.")
            }
            i += len + 1
        }
        if (out.isEmpty()) out += AdvertField("Empty advert", hex(0, bytes.size),
            "Bytes captured but no readable fields. Weak/corrupt reception or " +
            "a device sending a bare beacon.")
        return out
    }

    /** Address privacy guess from first octet top bits (random-address
     *  encoding). Heuristic: public addresses can share the pattern. */
    fun addressKind(address: String): String {
        val first = address.substringBefore(':').toIntOrNull(16) ?: return "address type unknown"
        return when (first and 0xC0) {
            0xC0 -> "random static address (fixed fake MAC — trackable until reset)"
            0x40 -> "resolvable private address (rotates; normal phone/watch privacy)"
            0x00 -> "non-resolvable private address (rotates; anonymous beacon style)"
            else -> "public or reserved address (real burned-in MAC if public)"
        }
    }

    fun zone(rssi: Int?): String = when {
        rssi == null -> "distance unknown (no signal reading)"
        rssi >= -55 -> "very close — same spot/arm's reach"
        rssi >= -70 -> "close — same room"
        rssi >= -85 -> "nearby — next room / through a wall"
        else -> "far or shielded — faint, may be a neighbour's"
    }

    /** Plain verdict lines for one tapped device. */
    fun verdict(d: BleDevice): List<String> {
        val fields = decodeHex(d.rawAdv)
        val lines = mutableListOf<String>()
        lines += "Likely: ${d.kind}" +
            if (d.manufacturer.isNotBlank()) " · maker ${d.manufacturer}" else ""
        lines += "Signal: ${d.rssi?.let { "$it dBm" } ?: "—"} — ${zone(d.rssi)}" +
            (d.txPower?.let { " · claims tx $it dBm" } ?: "")
        lines += "Connectable: " + when (d.connectable) {
            true -> "yes — it accepts connections (pairing still only in Settings)"
            false -> "no — broadcast-only beacon, cannot be connected to"
            null -> "unknown"
        }
        lines += "Name: " + BtPkgLogic.nameVerdict(
            if (d.nameSource.contains("advert", true)) d.name else null,
            if (d.bonded) d.name else null, null, d.address)
        lines += "Address: ${d.address} — ${addressKind(d.address)}"
        if (d.phy.isNotBlank() || d.legacy != null)
            lines += "Radio: phy=${d.phy.ifBlank { "?" }} legacy=${d.legacy ?: "?"} " +
                "(legacy = old-style advert, coded/2M phy = newer long-range/fast)"
        if (fields.any { it.label.startsWith("⚠") })
            lines += "⚠ Malformed advert — do not trust its identity claims."
        if (d.rawAdv.isBlank())
            lines += "No raw advert: classic/bonded only, or BLE scan has not " +
                "heard it yet — keep scan on, bring it close, tap Refresh."
        return lines
    }

    fun header(devices: List<BleDevice>, scanning: Boolean): String =
        "Advert debugger: ${devices.size} BLE device(s) heard · scan " +
        (if (scanning) "ON (live)" else "OFF — tap Advert debugger to start") +
        " · tap OPEN on a row to decode + GATT explore + build your own"
}
