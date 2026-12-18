package com.example.secmon.core

/** Cam-share SMS link merged into CORE (v3.6.9): verde cam ONLY widget
 *  link, storage+compute on verde (serve/sessions/shares/consent),
 *  Samsung control dashboard only via cam-share-remote.sh (bundled
 *  payload v1.3.0 pushed to verde, Bridge-watched, clipboard ISSUES).
 *  Dashboard: connected/viewing devices, access list, revoke per
 *  device/all. Viewer must accept an elaborate EULA (Terms + Privacy, no
 *  Approve/Allow button) before the cam loads; analytics ONLY on EULA
 *  acceptance, decline = no cam and no IP/UA/meta stored. Public HTTPS
 *  via Tailscale Funnel auto-attempt; honest WARN + setup if Funnel
 *  unavailable (viewer needs no LAN/tailnet once public-verified).
 *  Token never shown in CORE feedback/issues (redacted). */
object CamShareLogic {
    const val DEFAULT_HOURS = 24
    val HOUR_CHOICES = listOf(1, 24, 72)
    const val REMOTE =
        "bash ~/downloads/secmon-clean/scripts/cam-share/cam-share-remote.sh "

    fun phoneValid(raw: String): Boolean {
        val d = raw.filter { it.isDigit() }
        return d.length in 7..15 && raw.none { it in ";|&\$`\\<>()'\"" }
    }
    fun phoneDigits(raw: String): String =
        (if (raw.trim().startsWith("+")) "+" else "") + raw.filter { it.isDigit() }
    fun hoursValid(h: Int): Boolean = h in 1..168
    fun deviceValid(id: String): Boolean =
        id.length == 12 && id.all { it in '0'..'9' || it in 'a'..'f' }

    fun command(action: String, number: String = "", hours: Int = DEFAULT_HOURS,
                deviceId: String = ""): String {
        val h = if (hoursValid(hours)) hours else DEFAULT_HOURS
        val body = when (action) {
            "auto" -> "auto --hours $h"
            "create" -> "create --hours $h"
            "text" -> "text " + phoneDigits(number) + " --hours $h"
            "status" -> "status"
            "dashboard" -> "dashboard"
            "public" -> "public"
            "revoke" -> "revoke"
            "revoke-device" -> "revoke-device " + deviceId.trim().lowercase()
            "log" -> "log"
            "stop" -> "stop"
            else -> "dashboard"
        }
        return REMOTE + body
    }

    /** Token/link/number never displayed unnecessarily in CORE/ISSUES. */
    fun redact(text: String): String =
        text.replace(Regex("/s/[A-Za-z0-9_\\-]{8,}"), "/s/REDACTED")
            .replace(Regex("(?i)(token=)[^\\s]+"), "$1REDACTED")
            .replace(Regex("(?i)(text\\s+)\\+?[0-9][0-9 .()-]{6,}[0-9]"),
                "$1NUMBER-REDACTED")
    /** Fresh link from verde job output (used once for SMS/clipboard,
     *  never stored/logged/shown). */
    fun extractLink(output: String): String? =
        Regex("https?://[^\\s]+/s/[A-Za-z0-9_\\-]+").findAll(output)
            .lastOrNull()?.value
    /** Public gate: only text when verde verified public HTTPS. */
    fun publicVerified(output: String): Boolean =
        output.contains("public-verified=True") ||
        output.contains("PUBLIC-VERIFIED True") ||
        output.contains("PUBLIC-VERIFIED=true")
    fun smsBody(link: String): String = "Verde cam (just the camera): $link"

    data class Device(val id: String, val state: String, val consent: String,
                      val line: String)
    /** Parse DEVICE lines from `cam-share dashboard` job output. */
    fun parseDevices(feedback: String): List<Device> =
        feedback.lineSequence().mapNotNull { line ->
            val m = Regex("DEVICE id=([0-9a-f]{12}) state=(\\S+) consent=(\\S+)")
                .find(line) ?: return@mapNotNull null
            Device(m.groupValues[1], m.groupValues[2], m.groupValues[3],
                line.trim())
        }.toList()

    fun summary(): String =
        "Cam-share: storage+compute on verde, Samsung control dashboard · cam widget only link (create/text/revoke/status) · " +
        "dashboard connected/viewing devices + access list + revoke " +
        "per device/all · EULA gate in link (no Approve button) · " +
        "analytics only on EULA acceptance · public HTTPS Funnel auto."
    fun consentLine(): String =
        "Viewer must accept the EULA (Terms + Privacy Notice) in the link " +
        "before the cam loads — no Approve button. Acceptance shares basic " +
        "device/browser analytics (location only on browser prompt); " +
        "decline = no cam, nothing stored. No covert tracking."
    fun funnelLine(): String =
        "Viewer needs no LAN/tailnet once PUBLIC-VERIFIED. If Funnel WARN: " +
        "link is Samsung/tailnet only — enable Funnel (Tailscale admin " +
        "allow funnel + tailscale funnel --bg 18888 on a CLI node, or " +
        "CAM_SHARE_BASE=https://…) then Public HTTPS check. Do not text " +
        "a local link."
}
