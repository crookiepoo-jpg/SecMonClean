package com.example.secmon.core

/** One-button self-ADB + proxy fix (v2.3.7).
 *  Pure logic: proxy state is reported set/cleared only — values never shown.
 *  The remedy itself runs in Termux via Bridge (scripts/self-adb-proxy-fix.sh):
 *  mDNS auto-connect to the already-paired Samsung itself (identity-verified
 *  by its own LAN/tailnet IPs, verde/TV rejected), clear global proxy/PAC,
 *  grant WRITE_SECURE_SETTINGS, read back and verify. Pairing still needs
 *  the one-time code by Android design; already-paired = no touch, no type. */
object SelfAdbLogic {
    enum class ProxyVerdict { CLEAN, TAILSCALE_BENIGN, UNKNOWN }

    private fun hostOf(value: String): String {
        var h = value.trim().substringAfter("://", value.trim())
        h = h.substringAfterLast("@").substringBefore("/")
        h = if (h.startsWith("[")) h.removePrefix("[").substringBefore("]")
            else if (h.count { it == ':' } > 1) h else h.substringBefore(":")
        return h.lowercase()
    }
    /** Loopback / CGNAT tailnet 100.64.0.0/10 / *.ts.net only. */
    fun benignHost(host: String): Boolean {
        if (host in setOf("localhost", "127.0.0.1", "::1") || host.endsWith(".ts.net")) return true
        val parts = host.split(".")
        if (parts.size == 4 && parts[0] == "100") {
            val o2 = parts[1].toIntOrNull() ?: return false
            return o2 in 64..127
        }
        return false
    }
    private fun valueBenign(v: String?): Boolean {
        val t = v?.trim().orEmpty()
        return t.isEmpty() || t == ":0" || t.equals("null", true) || benignHost(hostOf(t))
    }
    /** Recognize Tailscale VPN proxy as benign ONLY when Tailscale is the
     *  active/always-on VPN and every endpoint is loopback/tailnet. An
     *  external endpoint stays UNKNOWN (MITM) even with Tailscale on. */
    fun proxyVerdict(httpProxy: String?, pacUrl: String?,
                     tailscaleActive: Boolean): ProxyVerdict {
        val p = httpProxy?.trim().orEmpty(); val pac = pacUrl?.trim().orEmpty()
        val proxySet = p.isNotEmpty() && p != ":0" && !p.equals("null", true)
        val pacSet = pac.isNotEmpty() && !pac.equals("null", true)
        if (!proxySet && !pacSet) return ProxyVerdict.CLEAN
        return if (tailscaleActive && valueBenign(httpProxy) && valueBenign(pacUrl))
            ProxyVerdict.TAILSCALE_BENIGN else ProxyVerdict.UNKNOWN
    }

    /** true = unknown global proxy/PAC (MITM surface). Recognized Tailscale
     *  benign proxy is NOT dirty. */
    fun proxyDirty(httpProxy: String?, pacUrl: String?,
                   tailscaleActive: Boolean = false): Boolean =
        proxyVerdict(httpProxy, pacUrl, tailscaleActive) == ProxyVerdict.UNKNOWN

    fun proxyLine(dirty: Boolean?): String = when (dirty) {
        true -> "Unknown global proxy/PAC SET — MITM surface, tap Fix proxy"
        false -> "Global proxy/PAC clean ✓"
        null -> "Global proxy/PAC ? — tap Fix proxy to check + clear"
    }
    fun proxyLine(verdict: ProxyVerdict?): String = when (verdict) {
        ProxyVerdict.UNKNOWN -> "Unknown global proxy/PAC SET — MITM surface, tap Fix proxy"
        ProxyVerdict.TAILSCALE_BENIGN ->
            "Recognized Tailscale VPN proxy (benign) ✓ — no fix needed"
        ProxyVerdict.CLEAN -> "Global proxy/PAC clean ✓"
        null -> "Global proxy/PAC ? — tap Fix proxy to check + clear"
    }

    /** Bridge remedy command: shipped script first, proxy-fix fallback. */
    fun remedyCommand(): String =
        "bash ~/downloads/secmon-clean/scripts/self-adb-proxy-fix.sh 2>/dev/null || " +
        "proxy-fix --apply 2>/dev/null || " +
        "echo 'PENDING self-adb script missing — unzip core zip into ~/downloads/secmon-clean, retry'"

    fun queuedLine(jobId: String, directCleared: Boolean): String =
        (if (directCleared) "Proxy cleared direct ✓ · " else "") +
        "self-ADB remedy queued $jobId (helper must be polling) — " +
        "auto-connects paired Samsung, clears proxy/PAC, verifies. " +
        "If never paired: Wireless debugging ON + pair once, then this button is no-touch."
}
