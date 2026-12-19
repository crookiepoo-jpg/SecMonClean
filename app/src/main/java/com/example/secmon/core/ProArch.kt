package com.example.secmon.core

/** CORE v3.9.2 professional architecture — everything except mini-PC.
 *  Samsung = control, verde = server/camera node, TV = client+sshd.
 *  Tailscale ACL tags + SSH keys primary, reverse tunnel fallback,
 *  ADB bootstrap/flag-only last (never auto-disabled). Services
 *  localhost/tailnet only, desired-state reconcile, metrics,
 *  versioned deploy ledger + snapshot/rollback, secrets mode 600.
 *  Pure logic mirror of core-tools v1.4.0 `core pro …`; the Termux
 *  lane does the work, CORE queues it via Bridge v2 (urgent-safe,
 *  streamed). No clipboard ISSUES, no repeat notifications,
 *  deferred lanes stay deferred, no capability lost. */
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
        Desired("tv-ssh", "100.80.21.46", 8022, true, "tailscale-ssh"),
        Desired("tv-simplesshd", "100.80.21.46", 2222, true, "tailnet-fallback"))

    val COMMANDS = listOf(
        "pro doctor", "pro reconcile", "pro reconcile --check",
        "pro acl", "pro ssh", "pro ssh harden", "pro metrics",
        "pro bind", "pro secrets", "pro secrets --fix",
        "pro deploy list", "pro snapshot", "pro rollback", "pro backup")

    fun summary(): String =
        "PRO architecture (no mini-PC): Samsung=control · verde=node · TV=client\n" +
        "Tailscale ACL tags (control/node/tv, least-privilege ports) + SSH keys\n" +
        "desired-state reconcile · localhost/tailnet binds · metrics JSONL\n" +
        "deploy ledger + snapshot/rollback · secrets 600 · config backup\n" +
        "run: " + COMMANDS.joinToString(" · ")

    /** Tailscale ACL policy (valid JSON subset of HuJSON). Tag devices
     *  FIRST — ACL replaces allow-all, untagged = lockout. */
    fun aclPolicy(): String = """
{
  "tagOwners": {
    "tag:core-control": ["autogroup:admin"],
    "tag:core-node": ["autogroup:admin"],
    "tag:core-tv": ["autogroup:admin"]
  },
  "acls": [
    {"action": "accept", "src": ["tag:core-control"],
     "dst": ["tag:core-node:8022,8080,8800", "tag:core-tv:8022,2222"]},
    {"action": "accept", "src": ["tag:core-node"],
     "dst": ["tag:core-tv:8022,2222", "tag:core-control:8022"]},
    {"action": "accept", "src": ["tag:core-tv"],
     "dst": ["tag:core-node:8022,8080", "tag:core-control:8022"]}
  ],
  "ssh": [
    {"action": "accept", "src": ["tag:core-control"],
     "dst": ["tag:core-node", "tag:core-tv"],
     "users": ["autogroup:nonroot"]}
  ]
}
""".trimIndent()

    fun aclSteps(): List<String> = listOf(
        "1 tag Samsung=tag:core-control verde=tag:core-node TV=tag:core-tv FIRST",
        "2 paste ~/.core-pro/tailscale-acl.hujson into Access Controls",
        "3 save, then pro reconcile (tagging first avoids lockout)",
        "4 rename TV machine 3->tv + disable key expiry")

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
        47821, 18788, 18788 - 10000, 18888, 8790, 8792 ->
            if (bindClass == "loopback") "OK" else "EXPOSED"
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
