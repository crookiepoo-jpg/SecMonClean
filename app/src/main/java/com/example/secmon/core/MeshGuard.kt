package com.example.secmon.core

/** Mesh Security (v3.7.1): detection + containment for the 3-device
 *  mesh — Samsung A42 parent, verde server node, BeyondTV5 TV. One
 *  owner (mesh-guard Termux tool + this card), extends connect/mesh,
 *  no competing watchdog, no shield/gate resurrection. Own devices
 *  only; containment reversible + verify-after. Honest limits: unrooted
 *  Android has no root firewall, router settings are manual, ADB is
 *  LAN-wide while Wireless debugging is ON. */

data class GuardFinding(val sev: String, val text: String, val fix: String = "")

data class GuardRow(
    val id: String, val name: String, val lan: String, val tail: String,
    val findings: List<GuardFinding> = emptyList(),
) {
    val verdict: String get() = MeshGuardLogic.verdictOf(findings)
    fun digest(): String = "$name $verdict · $lan · $tail"
    fun detail(): String = buildString {
        appendLine(digest())
        if (findings.isEmpty()) appendLine("  OK no findings")
        findings.forEach { f ->
            appendLine("  ${f.sev} ${f.text}")
            if (f.fix.isNotBlank()) appendLine("       fix: ${f.fix}")
        }
    }.trim()
}

object MeshGuardLogic {
    val DEVICES = listOf(
        GuardRow("samsung", "Samsung A42", "192.168.4.28", "100.68.211.98"),
        GuardRow("verde", "verde", "192.168.4.26", "100.86.112.88"),
        GuardRow("tv", "BeyondTV5 TV", "192.168.4.23", "100.80.21.46"),
    )
    val APPROVED_LAN = setOf("192.168.4.1", "192.168.4.23", "192.168.4.24",
        "192.168.4.26", "192.168.4.28", "192.168.4.30",
        "192.168.4.159", "192.168.4.161")
    const val ROUTER_CHECKLIST =
        "Router 192.168.4.1: UPnP OFF · WPS PIN OFF · remote admin OFF · " +
        "guest isolation for TV · no port-forwards to 5555/8022"
    const val MANUAL_PENDING =
        "Manual PENDING: rename TV tailnet 3->tv + disable key expiry · " +
        "Tailscale Always-on + battery Unrestricted · SimpleSSHD boot · " +
        "verde wall USB-C"

    fun verdictOf(findings: List<GuardFinding>): String = when {
        findings.any { it.sev == "EXPOSED" } -> "EXPOSED"
        findings.any { it.sev == "WARN" } -> "WARN"
        else -> "OK"
    }

    /** Port truth -> finding. kind: bad=ADB exposure, tail=tailnet
     *  service, svc=LAN service that should answer. */
    fun portFinding(label: String, port: Int, kind: String,
                    lanOpen: Boolean, tailOpen: Boolean): GuardFinding? = when {
        kind == "bad" && lanOpen -> GuardFinding("EXPOSED",
            "$label :$port OPEN on LAN (Wireless debugging, LAN-wide)",
            "ADB flagged only, left running — CORE never auto-disables it; SSH/tailnet carries mesh")
        kind == "tail" && lanOpen && !tailOpen -> GuardFinding("WARN",
            "$label :$port LAN-only, tailnet path down",
            "Check Tailscale on device; bind tailnet-only where owned")
        kind == "tail" && !lanOpen && !tailOpen -> GuardFinding("WARN",
            "$label :$port unreachable (service down?)",
            "Repair restarts the service to known-good via SSH")
        kind == "svc" && !lanOpen -> GuardFinding("WARN",
            "$label :$port unreachable (service down?)",
            "Repair restarts the service to known-good via SSH")
        else -> null
    }

    private val RANK = listOf("EXPOSED", "WARN")
    /** Scan findings plus the latest live service state, worst first, so
     *  every screen shows the same devices with the same verdict. */
    fun unify(rows: List<GuardRow>, open: Map<String, Boolean>): List<GuardRow> {
        val live = if (open.isEmpty()) rows else rows.map { r ->
            r.copy(findings = r.findings.filterNot { "unreachable" in it.text } +
                VerdeLiveLogic.findings(r.id, open)) }
        return live.map { r -> r.copy(findings = r.findings.sortedBy {
            RANK.indexOf(it.sev).let { i -> if (i < 0) RANK.size else i } }) }
    }

    fun unknownHosts(observed: List<String>): List<String> =
        observed.filter { it !in APPROVED_LAN }.distinct().sorted()

    fun summary(rows: List<GuardRow>): String {
        if (rows.isEmpty()) return "Mesh Security not scanned yet — tap SCAN"
        val counts = listOf("EXPOSED", "WARN", "OK")
            .map { v -> v to rows.count { it.verdict == v } }
            .filter { it.second > 0 }
            .joinToString(" · ") { "${it.first} ${it.second}" }
        return "MESH SECURITY $counts"
    }

    fun needsContain(rows: List<GuardRow>): Boolean =
        rows.any { it.verdict == "EXPOSED" || it.verdict == "WARN" }

    /** Reversible contain actions from findings. Pure, tested. */
    fun containPlan(rows: List<GuardRow>): List<String> {
        val out = mutableListOf<String>()
        rows.forEach { r ->
            r.findings.forEach { f ->
                when {
                    "OPEN on LAN" in f.text && "ADB" in f.text ->
                        out += "${r.id}: adb-flag-only (flagged, left running, never auto-disabled)"
                    "proxy/PAC EXPOSED" in f.text ->
                        out += "${r.id}: clear-external-proxy (Tailscale benign untouched)"
                    "unreachable" in f.text ->
                        out += "${r.id}: restart-service via SSH to known-good"
                    "unknown LAN host" in f.text ->
                        out += "${r.id}: quarantine-label + alert (no deauth)"
                }
            }
        }
        return out.distinct()
    }


    /** Contain/Connect restart + verify. Node lane is ONE owner
     *  (`core repair`): node control/health/restart/watchdog over
     *  Tailscale SSH :8022 to verde tailnet 100.86.112.88 (MagicDNS
     *  verde), verified at Samsung tunnel end 127.0.0.1:18788. No LAN
     *  path. TV sshd :8022 via SimpleSSHD :2222 tailnet/LAN.
     *  Camera removed (DVR is the source). ADB flagged only. */
    val RESTART_CMD: String =
        "export PATH=\"\$HOME/bin:\$PATH\"; " +
        "echo 'repair: verde sshd+node, samsung bridge (TV optional, ADB flagged only)'; " +
        "ssh -p 8022 -o BatchMode=yes -o ConnectTimeout=8 -o StrictHostKeyChecking=accept-new " +
        "u0_a316@100.86.112.88 'pgrep -x sshd >/dev/null || sshd; ~/bin/verde-node restart' 2>&1 | tail -2; " +
        "\"\$HOME/bin/core\" bridge repair 2>&1 | tail -1; " +
        "sleep 2; curl -s http://127.0.0.1:18788/health >/dev/null 2>&1 " +
        "&& echo 'REPAIR OK: node reachable' || echo 'REPAIR: node not reachable yet (check Tailscale)'"
    fun restartPlan(): List<String> = listOf(
        "core contain: node tunnel 18788 repaired only if down, via Tailscale SSH :8022 (no LAN path)",
        "TV SimpleSSHD :2222 checked only (TV sshd :8022 = manual core repair)",
        "Samsung receiver :8787 + proxy :15557 = manual core repair",
        "ADB flagged only, left running")

    private fun esc(s: String): String = s.replace("\\", "\\\\")
        .replace("\"", "\\\"").replace("\n", " ")

    fun exportJson(rows: List<GuardRow>): String = buildString {
        append("{\"tool\":\"core-mesh-guard\",\"version\":\"").append(CoreVersion.VERSION).append("\",\"rows\":[")
        rows.forEachIndexed { i, r ->
            if (i > 0) append(",")
            append("{\"id\":\"${r.id}\",\"name\":\"${esc(r.name)}\",")
            append("\"lan\":\"${r.lan}\",\"tail\":\"${r.tail}\",")
            append("\"verdict\":\"${r.verdict}\",\"findings\":[")
            append(r.findings.joinToString(",") { f ->
                "{\"sev\":\"${f.sev}\",\"text\":\"${esc(f.text)}\"}"
            })
            append("]}")
        }
        append("]}")
    }
}
