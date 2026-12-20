package com.example.secmon.core

/** Shell-listener flag (v3.7.1): sniffer flag for all web/apps.
 *  Flags when a web server/app creates/spawns a shell or a listener
 *  (React2Shell-style post-exploitation). Termux shellwatch is the
 *  evidence engine (ss/proc/log/authorized_keys, verde/TV via SSH);
 *  CORE probes shell ports on the 3 mesh devices and fuses
 *  shellwatch.json from Downloads/secmon-bridge. Dedupe: mesh-guard
 *  owns mesh containment, shellwatch owns this flag — one Scan runs
 *  both, no competing watchdog. Own devices only, detection only,
 *  contain reversible, unknown processes never killed. Honest limit:
 *  unrooted Android process visibility is limited; blocked = UNKNOWN,
 *  never claimed clean. */

data class ShellFlag(val sev: String, val device: String, val text: String,
                     val evidence: String = "", val fix: String = "") {
    fun digest(): String = "⚑ $sev $text"
    fun detail(): String = buildString {
        appendLine(digest())
        if (evidence.isNotBlank()) appendLine("  evidence: $evidence")
        if (fix.isNotBlank()) appendLine("  fix: $fix")
    }.trim()
}

object ShellWatchLogic {
    // Allowlisted listeners per device (own known services).
    val ALLOW = mapOf(
        "samsung" to setOf(8022, 8787, 8789, 15555, 15556, 15557, 18788, 47821),
        "verde" to setOf(8022, 8080),  // cam node localhost-only on verde
        "tv" to setOf(2222, 8022),
    )
    // Classic shell / reverse-shell ports: open = SHELL-LISTENER flag.
    val SHELL_PORTS = mapOf(4444 to "metasploit-default",
        4443 to "alt-shell", 1337 to "leet-shell",
        31337 to "back-orifice", 9001 to "tor/shell",
        6666 to "irc-shell", 1234 to "generic-shell")
    val PROBE_PORTS = SHELL_PORTS.keys.sorted()
    const val CHECKLIST =
        "Router 192.168.4.1: UPnP OFF · WPS PIN OFF · remote admin OFF · " +
        "Tailscale unknown peer revoke · rotate Bridge/node/MCP tokens " +
        "via clipboard · patch React RSC/Next.js · check authorized_keys"

    fun verdictOf(flags: List<ShellFlag>): String {
        val sev = flags.map { it.sev }.toSet()
        return when {
            "SHELL-LISTENER" in sev -> "SHELL-LISTENER EXPOSED"
            "WEB-SHELL" in sev -> "WEB-SHELL WARN"
            "LISTENER" in sev -> "LISTENER WARN"
            "UNKNOWN" in sev -> "UNKNOWN"
            else -> "OK"
        }
    }

    /** CORE port-probe evidence -> flag (mirror of shellwatch classify
     *  listener rules; process evidence comes from shellwatch.json). */
    fun portFlag(device: String, name: String, port: Int,
                 lanOpen: Boolean, tailOpen: Boolean): ShellFlag? = when {
        port in SHELL_PORTS && (lanOpen || tailOpen) -> ShellFlag(
            "SHELL-LISTENER", device,
            "$name shell-port listener :$port (${SHELL_PORTS[port]})",
            "open on " + listOfNotNull(
                if (lanOpen) "LAN" else null,
                if (tailOpen) "tailnet" else null).joinToString("+"),
            "Contain: snapshot+alert+quarantine; identify owner, " +
            "never kill unknown process")
        port !in (ALLOW[device] ?: emptySet()) && lanOpen -> ShellFlag(
            "LISTENER", device,
            "$name new listener :$port not in allowlist",
            "open on LAN", "Identify app; allowlist only own known service")
        else -> null
    }

    /** Fuse Termux shellwatch.json flags (process/log/keys evidence CORE
     *  cannot see unrooted). Tolerant regex parse, no JSON dependency. */
    fun parseExport(json: String): List<ShellFlag> {
        if (!json.contains("\"shellwatch\"")) return emptyList()
        val out = mutableListOf<ShellFlag>()
        val rx = Regex(
            "\"sev\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"device\"\\s*:\\s*" +
            "\"([^\"]+)\"\\s*,\\s*\"text\"\\s*:\\s*\"([^\"]*)\"" +
            "(?:\\s*,\\s*\"evidence\"\\s*:\\s*\"([^\"]*)\")?")
        rx.findAll(json).forEach { m ->
            out += ShellFlag(m.groupValues[1], m.groupValues[2],
                m.groupValues[3], m.groupValues[4],
                "Termux shellwatch evidence — contain from CORE/Mesh Security")
        }
        return out
    }

    fun summary(flags: List<ShellFlag>, scanned: Boolean): String {
        if (!scanned) return "SHELL-LISTENER not scanned yet — tap SCAN"
        if (flags.isEmpty()) return "SHELL-LISTENER OK 0 flags"
        val counts = listOf("SHELL-LISTENER", "WEB-SHELL", "LISTENER",
            "UNKNOWN").map { s -> s to flags.count { it.sev == s } }
            .filter { it.second > 0 }
            .joinToString(" · ") { "${it.first} ${it.second}" }
        return "SHELL-LISTENER $counts"
    }

    fun needsContain(flags: List<ShellFlag>): Boolean =
        flags.any { it.sev in setOf("SHELL-LISTENER", "WEB-SHELL", "LISTENER") }

    /** Reversible contain plan. Pure, tested. */
    fun containPlan(flags: List<ShellFlag>): List<String> =
        flags.filter { it.sev != "UNKNOWN" }.map { f ->
            "${f.device}: snapshot+alert+quarantine-label (${f.sev}) — " +
            "no kill of unknown process"
        }.distinct()

    private fun esc(s: String): String = s.replace("\\", "\\\\")
        .replace("\"", "\\\"").replace("\n", " ")

    fun exportJson(flags: List<ShellFlag>): String = buildString {
        append("{\"tool\":\"core-shellwatch\",\"version\":\"").append(CoreVersion.VERSION).append("\",")
        append("\"verdict\":\"${verdictOf(flags)}\",\"flags\":[")
        append(flags.joinToString(",") { f ->
            "{\"sev\":\"${f.sev}\",\"device\":\"${f.device}\"," +
            "\"text\":\"${esc(f.text)}\",\"evidence\":\"${esc(f.evidence)}\"}"
        })
        append("]}")
    }
}
