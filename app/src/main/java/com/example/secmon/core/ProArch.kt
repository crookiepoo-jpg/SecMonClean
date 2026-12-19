package com.example.secmon.core

/** CORE v3.9.7 Tailscale-max architecture — everything except mini-PC.
 *  Samsung = admin/control (outbound to verde/tv/muse), verde =
 *  server/camera node, TV = client+sshd, muse = MCP/SSH client.
 *  ACL saved 2026-12-19 (host grants, no tags, key expiry disabled,
 *  TV renamed tv): inbound to Samsung blocked except muse tcp:8795;
 *  muse -> verde/tv SSH direct; verde/tv/muse intercommunicate.
 *  No reverse tunnels (ACL-dead), no LAN control fallback, no
 *  Tailscale SSH section. ADB bootstrap/flag-only last (never
 *  auto-disabled). Pure logic mirror of core-tools v1.4.6
 *  `core pro …` / `core tailscale`; Termux lane does the work,
 *  CORE queues via Bridge v2. No clipboard ISSUES, no repeat
 *  notifications, manual-only cam/connect. */
object ProArchLogic {
    data class Desired(val name: String, val host: String, val port: Int,
                       val required: Boolean, val route: String)

    val DESIRED = listOf(
        Desired("samsung-bridge", "127.0.0.1", 47821, true, "localhost"),
        Desired("samsung-receiver", "127.0.0.1", 8787, true, "localhost+LAN-TV"),
        Desired("samsung-proxy", "127.0.0.1", 15557, true, "localhost/tailnet"),
        Desired("cam-tunnel", "127.0.0.1", 18788, true, "ssh-tunnel->verde-node-local"),
        Desired("verde-ssh", "100.86.112.88", 8022, true, "tailscale-ssh"),
        Desired("verde-web", "100.86.112.88", 8080, true, "tailnet"),
        Desired("verde-homedroid", "100.86.112.88", 8800, false, "tailnet-optional"),
        Desired("verde-cam-site", "100.86.112.88", 18888, false, "tailnet-optional-website"),
        Desired("tv-ssh", "100.80.21.46", 8022, true, "tailscale-ssh"),
        Desired("tv-simplesshd", "100.80.21.46", 2222, true, "tailnet-fallback"),
        Desired("samsung-mcp", "127.0.0.1", 8795, false, "muse-only-acl-manual"))

    val COMMANDS = listOf(
        "tailscale", "pro doctor", "pro reconcile", "pro reconcile --check",
        "pro acl", "pro ssh", "pro ssh harden", "pro metrics",
        "pro bind", "pro secrets", "pro secrets --fix",
        "pro deploy list", "pro snapshot", "pro rollback", "pro backup")

    fun summary(): String =
        "TAILSCALE MAX (no mini-PC): Samsung=admin outbound · verde=node · TV=client · muse=MCP/SSH\n" +
        "ACL saved: inbound Samsung blocked except muse tcp:8795 · muse->verde/tv SSH direct\n" +
        "no reverse tunnels · no LAN control fallback · key expiry disabled · TV=tv\n" +
        "desired-state reconcile · localhost/tailnet binds · metrics · deploy ledger · secrets 600\n" +
        "run: " + COMMANDS.joinToString(" · ")

    /** The ACL actually saved 2026-12-19 (host grants, no tags).
     *  Samsung outbound verde/tv/muse; verde/tv/muse intercommunicate;
     *  only inbound to Samsung is muse tcp:8795. No ssh section
     *  (Tailscale SSH disabled), no reverse-tunnel dial-back. */
    fun aclPolicy(): String = """
{
  "hosts": {
    "samsung": "100.68.211.98", "verde": "100.86.112.88",
    "tv": "100.80.21.46", "muse": "100.80.90.121"
  },
  "grants": [
    {"src": ["samsung"], "dst": ["verde", "tv", "muse"], "ip": ["*"]},
    {"src": ["verde", "tv", "muse"],
     "dst": ["verde", "tv", "muse"], "ip": ["*"]},
    {"src": ["muse"], "dst": ["samsung"], "ip": ["tcp:8795"]}
  ],
  "tests": [
    {"src": "samsung", "accept": ["verde:22", "tv:22"]},
    {"src": "verde", "deny": ["samsung:22", "samsung:8022", "samsung:8795"]},
    {"src": "tv", "deny": ["samsung:22", "samsung:8022", "samsung:8795"]},
    {"src": "muse", "accept": ["samsung:8795"],
     "deny": ["samsung:22", "samsung:8022"]}
  ]
}
""".trimIndent()

    fun aclSteps(): List<String> = listOf(
        "ACL already saved 2026-12-19 (host grants, key expiry disabled, TV=tv)",
        "Samsung -> verde/tv/muse; inbound Samsung blocked except muse tcp:8795",
        "nothing to paste; verify: core tailscale (Samsung outbound verde/tv SSH)",
        "new device? add it to hosts+grants in admin console first")

    fun classifyBind(ip: String): String = when {
        ip == "127.0.0.1" || ip == "::1" -> "loopback"
        ip == "0.0.0.0" || ip == "::" -> "all"
        else -> {
            val o = ip.split(".").mapNotNull { it.toIntOrNull() }
            when {
                o.size == 4 && o[0] == 100 && o[1] in 64..127 -> "tailnet"
                o.size == 4 && (o[0] == 10 || o[0] == 192 ||
                    (o[0] == 172 && o[1] in 16..31)) -> "lan"
                else -> "other"
            }
        }
    }

    /** Sensitive-port bind verdict. ADB 5555 flagged only, left
     *  running per Cody; receiver 8787 LAN is TV-intended (WARN). */
    fun bindVerdict(port: Int, bindClass: String): String = when (port) {
        47821, 18788, 18788 - 10000, 18888, 8790, 8792, 8793 ->
            if (bindClass == "loopback") "OK" else "EXPOSED"
        8795 -> // MCP: loopback+tailnet only, muse-only by ACL
            if (bindClass == "loopback" || bindClass == "tailnet") "OK" else "EXPOSED"
        15557 -> if (bindClass == "lan" || bindClass == "all") "EXPOSED" else "OK"
        8787, 5555 -> if (bindClass == "lan" || bindClass == "all") "WARN" else "OK"
        else -> if (bindClass == "lan" || bindClass == "all") "WARN" else "OK"
    }

    fun reconcileVerdict(requiredUp: Int, requiredTotal: Int,
                         optionalDown: Int): String = when {
        requiredUp >= requiredTotal && optionalDown == 0 ->
            "OK desired state met $requiredUp/$requiredTotal"
        requiredUp >= requiredTotal ->
            "OK required $requiredUp/$requiredTotal · optional down $optionalDown"
        else -> "FAIL drift required $requiredUp/$requiredTotal — pro reconcile"
    }

    /** Versioned deploy gate: filename version must equal inner
     *  version.txt; traversal entries refused. */
    fun deployVerdict(filename: String, innerVersion: String,
                      hasTraversal: Boolean): String {
        val m = Regex("""v?(\d+\.\d+\.\d+)\.zip$""").find(filename)
            ?: return "FAIL no version in filename"
        if (hasTraversal) return "FAIL zip traversal entry refused"
        return if (m.groupValues[1] == innerVersion.trim())
            "OK deploy ${m.groupValues[1]} verified"
        else "FAIL version mismatch file=${m.groupValues[1]} inner=${innerVersion.trim()}"
    }

    fun secretModeOk(mode: Int): Boolean = mode and 0b00111111 == 0

    /** Allowlisted Bridge command for a `pro …` Exec arg, or null.
     *  No free-form shell through the pro lane. */
    fun shellCommand(argRaw: String): String? {
        val arg = argRaw.trim().lowercase()
        if (arg in setOf("tailscale", "ts", "mesh")) return "core tailscale"
        val fixed = setOf("doctor", "init", "acl", "ssh", "ssh harden",
            "reconcile", "reconcile --check", "metrics", "bind",
            "secrets", "secrets --fix", "deploy list", "snapshot",
            "rollback", "backup")
        if (arg in fixed) return "core pro $arg"
        if (arg.startsWith("deploy check ")) {
            val path = arg.removePrefix("deploy check ").trim()
            if (Regex("""^~/downloads/[a-z0-9._-]+\.zip$""").matches(path))
                return "core pro deploy check $path"
        }
        if (arg.startsWith("rollback ")) {
            val id = arg.removePrefix("rollback ").trim()
            if (Regex("""^[a-z0-9._-]+$""").matches(id))
                return "core pro rollback $id"
        }
        return null
    }
}
