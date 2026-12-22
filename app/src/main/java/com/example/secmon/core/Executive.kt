package com.example.secmon.core

/** Whitehat executive layer (v2.1): scope guard, connection manager model,
 *  authorized pipelines, posture score, playbooks, executive report.
 *  Pure Kotlin, Android-free, unit-tested in CI. Own LAN / tailnet only:
 *  public targets are refused (info-only), never probed. */
object ScopeGuard {
    /** True only for loopback, RFC1918 LAN, CGNAT tailnet (100.64/10), .local. */
    fun isAuthorized(host: String): Boolean {
        val h = host.trim().lowercase().substringBefore(":").substringBefore("/")
        if (h == "localhost" || h.endsWith(".local")) return true
        val p = h.split(".").map { it.toIntOrNull() ?: return false }
        if (p.size != 4 || p.any { it !in 0..255 }) return false
        return when {
            p[0] == 127 -> true
            p[0] == 10 -> true
            p[0] == 192 && p[1] == 168 -> true
            p[0] == 172 && p[1] in 16..31 -> true
            p[0] == 100 && p[1] in 64..127 -> true // Tailscale CGNAT range
            else -> false
        }
    }
    fun verdict(host: String): String =
        if (isAuthorized(host)) "AUTHORIZED scope (own LAN/tailnet): $host"
        else "REFUSED: $host is outside own LAN/tailnet — info-only, not probed"
}

data class ConnNode(val id: String, val label: String, val role: String,
                    val endpoint: String, val state: String, val detail: String)
data class Pipe(val id: String, val label: String, val desc: String)
data class Posture(val score: Int, val grade: String, val reasons: List<String>)

object ExecutiveLogic {
    val PIPELINES = listOf(
        Pipe("rf-assess", "RF assess", "Refresh RF scan + mesh check, digest verdict"),
        Pipe("pentest-deep", "Pentest deep (nmap)", "Bridge nmap service scan, own /24 only"),
        Pipe("investigate", "Investigate", "HUB flagship investigation via Bridge"),
        Pipe("mesh-verify", "Mesh verify", "Verde node/ssh · TV ssh/agent · proxy · LAN ADB"),
        Pipe("server-push", "Server push", "Push node bundle to verde via Tailscale SSH"),
        Pipe("stream", "Node", "Connect verde node (DVR is camera source)"),
        Pipe("report", "Executive report", "Generate posture + findings report"),
        Pipe("self-adb-proxy", "Fix proxy (self-ADB)", "Auto-connect paired Samsung, clear global proxy/PAC, verify"),
    )
    val OFFENSE_PLAYBOOK = listOf(
        "Recon" to "Digest + LAN discovery: know every host before touching anything",
        "Validate" to "Pentest deep (nmap -sV) on own /24: confirm exposure, no exploitation",
        "Investigate" to "Unknown host? HUB investigate case stays open until checklist exhausted",
        "Report" to "Executive report: findings ranked, fixes attached, scope stated",
    )
    val DEFENSE_PLAYBOOK = listOf(
        "Mesh" to "Shield/gate removed: tailnet direct + Samsung proxy; ADB flagged only, left running",
        "Node" to "Verde CHECK NODE /health+/status via tunnel; intrusion alerts immediate",
        "Approve mine" to "Own gear hidden from OSINT/Home, still audited in Pentest/Network",
        "Safe Mode" to "One tap: scanning posture hardened, attention list front",
    )

    fun posture(verdeLive: Boolean, verdeAdbOpen: Boolean?, tvAdbOpen: Boolean?,
                bridgeOn: Boolean, scanning: Boolean,
                critical: Int, high: Int, unapprovedStrong: Int): Posture {
        var score = 100; val reasons = mutableListOf<String>()
        if (verdeAdbOpen == true) { score -= 25; reasons += "ADB OPEN on verde LAN (-25) — flagged only, left running, never auto-disabled" }
        if (tvAdbOpen == true) { score -= 25; reasons += "ADB OPEN on TV LAN (-25) — flagged only, left running, never auto-disabled" }
        if (verdeAdbOpen == false && tvAdbOpen == false) reasons += "ADB closed on verde+TV LAN ✓ (mesh via ssh/node/proxy)"
        if (!verdeLive) { score -= 10; reasons += "Verde node not LIVE (-10) — Connect in Verde/Exec" }
        else reasons += "Verde node LIVE ✓"
        if (!scanning) { score -= 10; reasons += "Scanning off — signals stale (-10)" }
        if (!bridgeOn) { score -= 5; reasons += "Bridge off — Termux pipelines unavailable (-5)" }
        if (critical > 0) { score -= minOf(30, critical * 15); reasons += "$critical CRITICAL pentest findings" }
        if (high > 0) { score -= minOf(20, high * 8); reasons += "$high HIGH pentest findings" }
        if (unapprovedStrong > 0) { score -= minOf(10, unapprovedStrong * 2)
            reasons += "$unapprovedStrong strong unapproved signals nearby" }
        score = score.coerceIn(0, 100)
        val grade = when { score >= 90 -> "A"; score >= 80 -> "B"; score >= 65 -> "C"
            score >= 50 -> "D"; else -> "F" }
        return Posture(score, grade, reasons)
    }

    fun nodes(verdePhase: String, verdeBase: String, verdeAdbOpen: Boolean?,
              tvAdbOpen: Boolean?, bridgeOn: Boolean, wanIp: String): List<ConnNode> = listOf(
        ConnNode("samsung", "Samsung", "admin/control", "this phone · inbound blocked except muse MCP:8795",
            if (bridgeOn) "BRIDGE ON" else "BRIDGE OFF",
            "receiver:8787 proxy:15557 bridge:47821 MCP:8795 · outbound verde/tv/muse"),
        ConnNode("verde", "Verde", "peer server", verdeBase.ifBlank { Ports.NODE_BASE },
            verdePhase, "camera via Tailscale SSH :8022 tunnel 127.0.0.1:18788 · web:8080 · ADB " +
                when (verdeAdbOpen) { true -> "OPEN!"; false -> "closed ✓"; null -> "?" }),
        ConnNode("tv", "TV BeyondTV5", "client (untrusted)", "100.80.21.46 / tv",
            when (tvAdbOpen) { true -> "ADB OPEN!"; false -> "MESH"; null -> "?" },
            "ssh:8022 sshd:2222 tailnet · muse direct SSH · no LAN control fallback"),
        ConnNode("router", "Router / eero", "gateway", "192.168.4.1", "LAN",
            "UPnP/WPS/remote-admin off is the goal"),
        ConnNode("wan", "WAN", "outside", wanIp.ifBlank { "unknown" },
            if (wanIp.isBlank()) "?" else "SEEN", "public IP as seen from phone; never a target"),
    )

    fun report(ts: String, posture: Posture, digest: String, pentestSummary: String,
               nodes: List<ConnNode>, scope: String): String = buildString {
        append("# CORE Executive Report\n$ts\n\n")
        append("## Posture ${posture.score}/100 (${posture.grade})\n")
        posture.reasons.forEach { append("- $it\n") }
        append("\n## Digest\n$digest\n")
        append("\n## Pentest (whitehat, own LAN)\n${pentestSummary.ifBlank { "not run yet" }}\n")
        append("\n## Connections\n")
        nodes.forEach { append("- ${it.label} [${it.role}] ${it.endpoint} — ${it.state}: ${it.detail}\n") }
        append("\n## Scope\n$scope\n")
        append("Authorized scope only: own LAN/tailnet. Public targets refused, info-only.\n")
    }
}
