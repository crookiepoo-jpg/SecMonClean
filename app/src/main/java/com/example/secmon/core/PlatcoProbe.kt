package com.example.secmon.core

/** Platco PR1 identity probe (v3.7.1): confirm controller / Xbox or not.
 *  Advert alone is NOT proof: Platco PR1 advertises HID 1812 + Device
 *  Info 180a + Battery 180f + appearance remote-control, but its advert
 *  manufacturer company id is not Microsoft. Confirmation needs GATT
 *  Device Info manufacturer/model/PnP ID + HID report-map usage.
 *  Probe contract (explicit tap only): read-only GATT reads of Device
 *  Info / Battery / HID info+report-map / Generic Access. NEVER write,
 *  never bond/pair, never enable notifications. If the peripheral
 *  demands bonding/encryption, stop and report PENDING — pairing stays
 *  in Android Bluetooth Settings on Cody's tap only. Serial is never
 *  stored or shown (present/masked only). */
data class PlatcoProbeResult(
    val address: String = "",
    val advertName: String = "",
    val rssi: Int? = null,
    val services: List<String> = emptyList(),
    val appearance: Int? = null,
    val deviceName: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val firmware: String = "",
    val hardware: String = "",
    val software: String = "",
    val serialPresent: Boolean = false,
    val pnpVendor: Int? = null,
    val pnpProduct: Int? = null,
    val pnpVersion: Int? = null,
    val battery: Int? = null,
    val hidInfo: String = "",
    val reportMap: String = "",
    val reportGamepad: Boolean = false,
    val reportJoystick: Boolean = false,
    val reportKeyboardMouse: Boolean = false,
    val bonded: Boolean = false,
    val gattOk: Boolean = false,
    val errors: List<String> = emptyList(),
)

data class PlatcoVerdict(
    val controllerConfidence: Int,
    val xboxConfidence: Int,
    val verdict: String,
    val controllerConfirmed: Boolean,
    val xboxConfirmed: Boolean,
    val evidence: List<String>,
    val nextStep: String,
) {
    fun line(): String =
        "$verdict · controller $controllerConfidence% · Xbox $xboxConfidence%"
}

object PlatcoProbeLogic {
    val VERSION: String = CoreVersion.VERSION
    const val MICROSOFT_PNP_VENDOR = 0x045E
    val XBOX_MODELS = listOf("1708", "1914", "1915", "1537", "1697",
        "xbox", "elite", "series x", "series s")
    /** Read-only GATT targets: service to characteristic short UUIDs.
     *  HID 2a4c (control point, write) and 2a4d (report, notify) are
     *  deliberately absent — probe never writes or subscribes. */
    val READ_TARGETS: List<Pair<String, String>> = listOf(
        "1800" to "2a00", // Generic Access: device name
        "1800" to "2a01", // Generic Access: appearance
        "180a" to "2a29", // Device Info: manufacturer
        "180a" to "2a24", // Device Info: model
        "180a" to "2a25", // Device Info: serial (present only, masked)
        "180a" to "2a26", // Device Info: firmware revision
        "180a" to "2a27", // Device Info: hardware revision
        "180a" to "2a28", // Device Info: software revision
        "180a" to "2a50", // Device Info: PnP ID (vendor/product)
        "180f" to "2a19", // Battery level
        "1812" to "2a4a", // HID information
        "1812" to "2a4b", // HID report map (usage decode, read-only)
    )
    val RULES = listOf(
        "explicit tap only — read-only GATT Device Info/HID/battery",
        "no write, no bond/pair, no notifications — ever",
        "bonding demanded = PENDING, pair in Settings on your tap",
        "serial never stored/shown — present/masked only",
        "advert HID alone never confirms Xbox — manufacturer/model/PnP decides",
    )

    fun shortUuid(uuid: String): String {
        val u = uuid.lowercase()
        return if (u.length == 36 && u.startsWith("0000") &&
            u.endsWith("-0000-1000-8000-00805f9b34fb")) u.substring(4, 8)
        else u
    }

    fun textOf(bytes: ByteArray?): String =
        bytes?.toString(Charsets.UTF_8)?.trim { it <= ' ' || it == '\u0000' }
            ?.take(64) ?: ""

    /** PnP ID 2a50: source(1) vendor(2 LE) product(2 LE) version(2 LE). */
    fun parsePnpId(bytes: ByteArray?): Triple<Int, Int, Int>? {
        if (bytes == null || bytes.size < 7) return null
        fun le16(o: Int) = (bytes[o].toInt() and 0xFF) or
            ((bytes[o + 1].toInt() and 0xFF) shl 8)
        return Triple(le16(1), le16(3), le16(5))
    }

    fun parseBattery(bytes: ByteArray?): Int? =
        bytes?.firstOrNull()?.toInt()?.and(0xFF)?.takeIf { it in 0..100 }

    fun parseAppearance(bytes: ByteArray?): Int? =
        if (bytes == null || bytes.size < 2) null
        else (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8)

    /** HID info 2a4a: bcdHID(2 LE) country(1) flags(1). */
    fun parseHidInfo(bytes: ByteArray?): String {
        if (bytes == null || bytes.size < 4) return ""
        val bcd = (bytes[0].toInt() and 0xFF) or
            ((bytes[1].toInt() and 0xFF) shl 8)
        return "HID %x.%02x country=%d flags=0x%02x".format(
            bcd shr 8, bcd and 0xFF, bytes[2].toInt() and 0xFF,
            bytes[3].toInt() and 0xFF)
    }

    data class ReportMapInfo(
        val summary: String, val gamepad: Boolean,
        val joystick: Boolean, val keyboardMouse: Boolean,
    )

    /** Decode HID report-map top-level usages (read-only evidence).
     *  Generic Desktop page 0x01: joystick 0x04, gamepad 0x05,
     *  keyboard 0x06, mouse 0x02. Item walk only, nothing sent. */
    fun parseReportMap(bytes: ByteArray?): ReportMapInfo {
        if (bytes == null || bytes.isEmpty())
            return ReportMapInfo("", false, false, false)
        var page = -1
        val usages = mutableListOf<String>()
        var gamepad = false; var joystick = false; var kbMouse = false
        var i = 0
        while (i < bytes.size) {
            val prefix = bytes[i].toInt() and 0xFF
            if (prefix == 0xFE) { // long item: size, tag, data
                if (i + 1 >= bytes.size) break
                i += 3 + (bytes[i + 1].toInt() and 0xFF); continue
            }
            val sizeCode = prefix and 0x03
            val size = if (sizeCode == 3) 4 else sizeCode
            val type = (prefix shr 2) and 0x03
            val tag = (prefix shr 4) and 0x0F
            if (i + size >= bytes.size + 1) break
            var value = 0
            for (k in 0 until size) {
                if (i + 1 + k < bytes.size)
                    value = value or ((bytes[i + 1 + k].toInt() and 0xFF) shl (8 * k))
            }
            if (type == 1 && tag == 0) page = value // Usage Page (global)
            if (type == 2 && tag == 0) { // Usage (local)
                val label = when {
                    page == 0x01 && value == 0x05 -> "gamepad"
                    page == 0x01 && value == 0x04 -> "joystick"
                    page == 0x01 && value == 0x06 -> "keyboard"
                    page == 0x01 && value == 0x02 -> "mouse"
                    page == 0x01 && value == 0x01 -> "pointer"
                    page == 0x09 -> "button"
                    page == 0x02 -> "simulation"
                    else -> "page0x%02x/usage0x%02x".format(page, value)
                }
                if (label !in usages) usages += label
                if (label == "gamepad") gamepad = true
                if (label == "joystick") joystick = true
                if (label == "keyboard" || label == "mouse") kbMouse = true
            }
            i += 1 + size
        }
        val summary = "report-map ${bytes.size}B usages=" +
            usages.take(8).joinToString(",").ifBlank { "none-decoded" }
        return ReportMapInfo(summary, gamepad, joystick, kbMouse)
    }

    fun score(r: PlatcoProbeResult): PlatcoVerdict {
        val ev = mutableListOf<String>()
        var controller = 0
        var xbox = 0
        val name = (r.advertName + " " + r.deviceName).lowercase()
        val svc = r.services.map { shortUuid(it) }.toSet()
        if ("platco" in name) { controller += 15; ev += "advert name Platco PR1" }
        if ("1812" in svc) { controller += 20; ev += "HID service 1812" }
        if ("180a" in svc) { controller += 5; ev += "Device Info 180a" }
        if ("180f" in svc) { controller += 5; ev += "Battery 180f" }
        when (r.appearance) {
            964 -> { controller += 25; ev += "appearance gamepad" }
            963 -> { controller += 20; ev += "appearance joystick" }
            384 -> { controller += 10; ev += "appearance remote control" }
            960 -> { controller += 10; ev += "appearance HID" }
            961, 962 -> ev += "appearance keyboard/mouse (not gamepad)"
        }
        if (r.reportGamepad) { controller += 35; ev += "HID report-map gamepad usage" }
        if (r.reportJoystick) { controller += 30; ev += "HID report-map joystick usage" }
        if (r.reportKeyboardMouse && !r.reportGamepad && !r.reportJoystick)
            ev += "HID report-map keyboard/mouse only"
        if (r.battery != null) { controller += 5; ev += "battery ${r.battery}%" }
        if (r.bonded) { controller += 5; ev += "bonded in Android" }

        val mfr = r.manufacturer.lowercase()
        val model = r.model.lowercase()
        val microsoft = "microsoft" in mfr || r.pnpVendor == MICROSOFT_PNP_VENDOR
        if ("microsoft" in mfr) { xbox += 40; ev += "manufacturer Microsoft" }
        if (r.pnpVendor == MICROSOFT_PNP_VENDOR) {
            xbox += 30; ev += "PnP vendor 0x045E Microsoft"
        }
        if (XBOX_MODELS.any { it in model }) {
            xbox += 30; controller += 15; ev += "model ${r.model} (Xbox family)"
        }
        if ("xbox" in name) { xbox += 25; ev += "name Xbox" }
        if (r.manufacturer.isNotBlank() && !microsoft) {
            ev += "manufacturer ${r.manufacturer} (not Microsoft)"
            xbox = minOf(xbox, 20)
        }
        if (r.pnpVendor != null && r.pnpVendor != MICROSOFT_PNP_VENDOR) {
            ev += "PnP vendor 0x%04X (not Microsoft 0x045E)".format(r.pnpVendor)
            xbox = minOf(xbox, 20)
        }
        controller = controller.coerceIn(0, 99)
        xbox = xbox.coerceIn(0, 99)
        val controllerConfirmed = r.reportGamepad || r.reportJoystick ||
            r.appearance == 964 || r.appearance == 963 ||
            (microsoft && XBOX_MODELS.any { it in model }) ||
            controller >= 85
        val xboxConfirmed = microsoft && controllerConfirmed &&
            (XBOX_MODELS.any { it in model } || "xbox" in name ||
                r.pnpVendor == MICROSOFT_PNP_VENDOR) && xbox >= 60
        val verdict = when {
            xboxConfirmed -> "CONFIRMED Xbox controller"
            controllerConfirmed && r.manufacturer.isNotBlank() && !microsoft ->
                "CONFIRMED game controller — Xbox NOT confirmed"
            controllerConfirmed -> "CONFIRMED game controller — Xbox unconfirmed"
            controller >= 50 -> "LIKELY game controller — Xbox unconfirmed"
            controller >= 25 -> "POSSIBLE HID peripheral — controller unconfirmed"
            else -> "UNKNOWN — not enough evidence"
        }
        val next = when {
            xboxConfirmed -> "none — identity confirmed; Label Xbox / pair in Settings if wanted"
            !r.gattOk -> "tap Probe Platco (read-only GATT) with controller on/nearby; " +
                "if bonding demanded, pair in Settings on your tap, then probe again"
            r.manufacturer.isBlank() && r.model.isBlank() ->
                "GATT gave no manufacturer/model — pair in Settings on your tap, then probe again"
            else -> "manufacturer/model above decides it — no Microsoft evidence = not confirmed Xbox"
        }
        return PlatcoVerdict(controller, xbox, verdict,
            controllerConfirmed, xboxConfirmed, ev, next)
    }

    /** One-screen probe report (UI + stored ISSUES (manual copy only)). No serial. */
    fun lines(r: PlatcoProbeResult): List<String> {
        val v = score(r)
        val out = mutableListOf<String>()
        out += "Platco probe: ${v.line()}"
        out += "device ${r.advertName.ifBlank { r.deviceName }.ifBlank { "?" }} " +
            "${r.address} rssi=${r.rssi?.toString() ?: "?"} bonded=${r.bonded} " +
            "gatt=${if (r.gattOk) "read-ok" else "not-read"}"
        out += "services " + r.services.map { shortUuid(it) }
            .joinToString(",").ifBlank { "none" } +
            " appearance=" + (r.appearance?.let {
                "$it ${BtPkgLogic.appearanceName(it)}" } ?: "?")
        if (r.manufacturer.isNotBlank() || r.model.isNotBlank())
            out += "manufacturer=${r.manufacturer.ifBlank { "?" }} " +
                "model=${r.model.ifBlank { "?" }} fw=${r.firmware.ifBlank { "?" }} " +
                "hw=${r.hardware.ifBlank { "?" }} sw=${r.software.ifBlank { "?" }}"
        if (r.pnpVendor != null)
            out += "PnP vendor=0x%04X product=0x%04X version=0x%04X"
                .format(r.pnpVendor, r.pnpProduct ?: 0, r.pnpVersion ?: 0)
        if (r.battery != null) out += "battery ${r.battery}%"
        if (r.hidInfo.isNotBlank()) out += r.hidInfo
        if (r.reportMap.isNotBlank()) out += r.reportMap
        out += "serial " + if (r.serialPresent) "present (masked, never stored)"
            else "not read"
        out += "evidence: " + v.evidence.joinToString(" · ").ifBlank { "none" }
        r.errors.forEach { out += "WARN $it" }
        out += "next: ${v.nextStep}"
        out += "read-only GATT — no write/bond/notifications; pairing Settings-only on your tap"
        return out
    }

    fun summary(r: PlatcoProbeResult): String = lines(r).joinToString("\n")
}
