package com.example.secmon.core

/** Cam-share SMS link merged into CORE (v3.7.1): verde cam ONLY widget
 *  link, storage+compute on verde (serve/sessions/shares/consent),
 *  Samsung control dashboard only via cam-share-remote.sh (bundled
 *  payload v1.3.0 pushed to verde, Bridge-watched, stored ISSUES (manual copy only)).
 *  Dashboard: connected/viewing devices, access list, revoke per
 *  device/all. Viewer must accept an elaborate EULA (Terms + Privacy, no
 *  Approve/Allow button) before the cam loads; analytics ONLY on EULA
 *  acceptance, decline = no cam and no IP/UA/meta stored. Public HTTPS
 *  via Tailscale Funnel auto-attempt; honest WARN + setup if Funnel
 *  unavailable (viewer needs no LAN/tailnet once public-verified).
 *  Token never shown in CORE feedback/issues (redacted). */
object CamShareLogic {
    const val DEFAULT_HOURS = 24
    const val TIMEOUT_SEC = 200  // v3.9.7 install ladder + 4-provider caps; warm prewarmed = seconds
    /** Stage progress while the verde job runs (output arrives at
     *  end, so CORE shows honest stage + countdown, never a bare
     *  RUNNING 113s/300s hang). */
    fun progressLine(elapsedSec: Long): String {
        val stage = when {
            elapsedSec < 3 -> "helper auto-heal + ssh to verde (prewarmed)"
            elapsedSec < 10 -> "public route verify (cached base first)"
            elapsedSec < 60 -> "cloudflared ladder on verde: pkg (log captured) -> official binary ~/bin, then quick tunnel"
            elapsedSec < 120 -> "pinggy -> localhost.run -> serveo fallback tunnels (per-provider caps)"
            elapsedSec < 170 -> "verifying public link + creating link (DIAG arch/dns/outbound if none verifies)"
            else -> "finishing — fast-fail verdict at ${TIMEOUT_SEC}s"
        }
        return "stage: $stage · ${elapsedSec}s/${TIMEOUT_SEC}s hard cap · Cancel below stops it"
    }
    val HOUR_CHOICES = listOf(1, 24, 72)
    const val REMOTE =
        "bash ~/downloads/secmon-clean/scripts/cam-share/cam-share-remote.sh "

    fun phoneValid(raw: String): Boolean {
        // v3.7.1: formatted numbers "(555) 123-4567" were REJECTED by
        // the old shell-char denylist (parens) — a silent no-text.
        val d = raw.filter { it.isDigit() }
        return d.length in 7..15 &&
            raw.all { it.isDigit() || it in "+()-. " }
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
            "prewarm" -> "prewarm --hours $h"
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

    /** Cam website (cam-site v1.2.2 controller on Samsung, website
     *  on verde): Bridge allowlist ONLY site/public/status — no
     *  free-form shell through this lane. Missing controller is an
     *  honest PENDING naming the zip, never a dead button. */
    val SITE_ACTIONS = listOf("site", "public", "status")
    const val SITE_PENDING =
        "PENDING cam-site controller not installed — install " +
        "cam-site-v1.2.2.zip (unzip to ~/downloads, run its " +
        "install.sh), then tap Cam website again"
    fun siteCommand(action: String): String? {
        if (action !in SITE_ACTIONS) return null
        return "export PATH=\"\$HOME/bin:\$PATH\"; " +
            "command -v cam-site >/dev/null 2>&1 && cam-site $action || " +
            "{ echo '$SITE_PENDING'; exit 3; }"
    }

    /** Token/link/number never displayed unnecessarily in CORE/ISSUES. */
    fun redact(text: String): String =
        text.replace(Regex("/s/[A-Za-z0-9_\\-]{8,}"), "/s/REDACTED")
            .replace(Regex("(?i)(token=)[^\\s]+"), "$1REDACTED")
            .replace(Regex("(?i)(text\\s+)\\+?[0-9][0-9 .()-]{6,}[0-9]"),
                "$1NUMBER-REDACTED")
    /** Internet HTTPS only. Local/LAN/tailnet/http links are NEVER
     *  textable: off-LAN viewer gets site-could-not-be-reached
     *  (v4.0.8 root cause: a 127.0.0.1:18888 link escaped). */
    fun isPublicHttpsLink(link: String?): Boolean {
        if (link.isNullOrBlank() || link.endsWith("/s/REDACTED")) return false
        val m = Regex("^https://([^/:]+)(?::[0-9]+)?/s/[A-Za-z0-9_\\-]+$")
            .matchEntire(link.trim()) ?: return false
        val host = m.groupValues[1].lowercase()
        if (host == "localhost" || host.endsWith(".local") ||
            host.endsWith(".ts.net") || host.endsWith(".lan") ||
            host.endsWith(".home")) return false
        if (Regex("^(127\\.|10\\.|192\\.168\\.|169\\.254\\.|0\\.)")
                .containsMatchIn(host)) return false
        Regex("^172\\.(\\d+)\\.").find(host)?.let {
            if (it.groupValues[1].toInt() in 16..31) return false }
        Regex("^100\\.(\\d+)\\.").find(host)?.let {
            if (it.groupValues[1].toInt() in 64..127) return false }
        return ':' !in host
    }
    /** Fresh PUBLIC link from verde job output (used once for
     *  SMS/clipboard, never stored/logged/shown). Local/private
     *  links are dropped here; never accept a redacted token, so they can never be texted/copied. */
    fun extractLink(output: String): String? {
        val result = Regex("CAM_SHARE_RESULT[^\\n]*\\blink=(https://[^\\s]+/s/[A-Za-z0-9_\\-]+)")
            .findAll(output).map { it.groupValues[1] }
            .lastOrNull { isPublicHttpsLink(it) }
        if (result != null) return result
        return Regex("https://[^\\s]+/s/[A-Za-z0-9_\\-]+").findAll(output)
            .map { it.value }.lastOrNull { isPublicHttpsLink(it) }
    }
    /** Route that made the link public (funnel/tunnel/base/none). */
    fun publicRoute(output: String): String =
        Regex("CAM_SHARE_RESULT[^\\n]*\\broute=(\\S+)").findAll(output)
            .lastOrNull()?.groupValues?.get(1) ?: "unknown"
    /** Public gate: the SAME result must carry a public HTTPS link
     *  AND the verified flag. A stray PUBLIC-VERIFIED line elsewhere
     *  in output never unlocks a local link. */
    fun publicVerified(output: String): Boolean {
        val link = extractLink(output) ?: return false
        val resultLine = output.lineSequence().lastOrNull {
            it.contains("CAM_SHARE_RESULT") && it.contains(link) }
        if (resultLine != null) return Regex(
            "public-verified=(True|true)").containsMatchIn(resultLine)
        return output.contains("PUBLIC-VERIFIED True") ||
            output.contains("PUBLIC-VERIFIED=true")
    }
    fun smsBody(link: String): String = "Verde cam (just the camera): $link"

    data class Device(val id: String, val state: String, val consent: String,
                      val line: String)
    data class Attempt(val stage: String, val reason: String,
                       val line: String)
    /** Parse ATTEMPT lines (stage/reason only, no token/number). */
    fun parseAttempts(feedback: String): List<Attempt> =
        feedback.lineSequence().mapNotNull { line ->
            val m = Regex("ATTEMPT ts=\\S+ \\S+ stage=(\\S+) reason=(\\S+)")
                .find(line) ?: return@mapNotNull null
            Attempt(m.groupValues[1], m.groupValues[2], line.trim())
        }.toList()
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
        "analytics only on EULA acceptance · public HTTPS: Funnel first, " +
        "verified tunnel fallback · Copy/Share fallback if Messages fails."
    fun consentLine(): String =
        "Viewer must accept the EULA (Terms + Privacy Notice) in the link " +
        "before the cam loads — no Approve button. Acceptance shares basic " +
        "device/browser analytics (location only on browser prompt); " +
        "decline = no cam, nothing stored. No covert tracking."
    fun funnelLine(): String =
        "Viewer needs no LAN/tailnet once PUBLIC-VERIFIED. Route order: " +
        "persisted base → Tailscale Funnel → verified HTTPS tunnel ladder " +
        "(cloudflared pkg-log/binary install → pinggy → localhost.run → serveo, " +
        "per-provider caps, token+EULA gated, Revoke kills it). " +
        "NOT SENT verdict = no public route verified; use Public HTTPS " +
        "check, then Text link again. Never text a local link."
}
