package com.example.secmon.core

/** Mesh Security (v3.0.0): detection + containment for the 3-device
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
        "guest isolation for TV · no port-forwards to 5555/8022/8788"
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
            "Contain restarts service to known-good via SSH if reachable")
        kind == "svc" && !lanOpen -> GuardFinding("WARN",
            "$label :$port unreachable (service down?)",
            "Contain restarts service to known-good via SSH if reachable")
        else -> null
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


    /** v3.0.0 Contain/Connect service restart + verify (live ISSUES
     *  WARN=2: verde node :8788 + TV sshd :8022 unreachable). Routes,
     *  in order: mesh-guard contain (helper, Tailscale/SSH) ->
     *  verde-optimize -> ssh verde tailnet restart node -> TV via
     *  SimpleSSHD :2222 tailnet/LAN start Termux sshd. Then probe
     *  100.86.112.88:8788 and 100.80.21.46:8022 (LAN fallback) and
     *  print VERIFY PASS/FAIL per service. ADB is flagged only and
     *  left running: no adb-off, no debugging toggle, ever. */
    val RESTART_CMD: String =
        "export PATH=\"\$HOME/bin:\$PATH\"; " +
        "echo 'ADB flagged only, left running'; " +
        "command -v mesh-guard >/dev/null 2>&1 && CORE_ADB_FLAG_ONLY=1 mesh-guard contain || " +
        "echo 'PENDING mesh-guard not installed — download mesh-guard-v1.1.3.zip, unzip to ~/downloads, run install.sh, retry'; " +
        "command -v verde-optimize >/dev/null 2>&1 && verde-optimize || echo 'WARN verde-optimize missing'; " +
        "ssh -o BatchMode=yes -o ConnectTimeout=5 verde " +
        "'srv restart 2>/dev/null || verde-persistence --apply 2>/dev/null || " +
        "(pkill -f node_server.py; nohup python3 ~/node/node_server.py >/dev/null 2>&1 &); echo verde node restart sent' " +
        "2>/dev/null || ssh -o BatchMode=yes -o ConnectTimeout=5 -p 8022 100.86.112.88 " +
        "'srv restart 2>/dev/null || echo WARN verde ssh restart failed' || echo 'WARN verde ssh unreachable (Tailscale/SSH)'; " +
        "ssh -o BatchMode=yes -o ConnectTimeout=5 -p 2222 100.80.21.46 " +
        "'am start -n com.termux/.app.TermuxActivity >/dev/null 2>&1; sshd 2>/dev/null; echo TV sshd start sent via SimpleSSHD' " +
        "2>/dev/null || ssh -o BatchMode=yes -o ConnectTimeout=5 -p 2222 192.168.4.23 " +
        "'sshd 2>/dev/null; echo TV sshd start sent via SimpleSSHD LAN' " +
        "|| echo 'WARN TV SimpleSSHD :2222 unreachable — TV Termux sshd :8022 not restarted'; " +
        "sleep 3; " +
        "probe() { timeout 3 bash -c \"</dev/tcp/\$1/\$2\" 2>/dev/null; }; " +
        "if probe 100.86.112.88 8788 || probe 192.168.4.26 8788; then echo 'VERIFY PASS verde node :8788 up'; " +
        "else echo 'VERIFY FAIL WARN verde node :8788 unreachable fix: core connect'; fi; " +
        "if probe 100.80.21.46 8022 || probe 192.168.4.23 8022; then echo 'VERIFY PASS TV sshd :8022 up'; " +
        "else echo 'VERIFY FAIL WARN TV sshd :8022 unreachable fix: core connect'; fi"
    fun restartPlan(): List<String> = listOf(
        "mesh-guard contain via helper (Tailscale/SSH routes)",
        "verde node :8788 restart via verde-optimize + ssh verde",
        "TV sshd :8022 restart via SimpleSSHD :2222",
        "verify 100.86.112.88:8788 + 100.80.21.46:8022, LAN fallback",
        "ADB flagged only, left running")

    private fun esc(s: String): String = s.replace("\\", "\\\\")
        .replace("\"", "\\\"").replace("\n", " ")

    fun exportJson(rows: List<GuardRow>): String = buildString {
        append("{\"tool\":\"core-mesh-guard\",\"version\":\"3.0.0\",\"rows\":[")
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
