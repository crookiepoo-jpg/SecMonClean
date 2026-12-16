package com.example.secmon.core

/** One-button self-ADB + proxy fix (v2.3.6).
 *  Pure logic: proxy state is reported set/cleared only — values never shown.
 *  The remedy itself runs in Termux via Bridge (scripts/self-adb-proxy-fix.sh):
 *  mDNS auto-connect to the already-paired Samsung itself (identity-verified
 *  by its own LAN/tailnet IPs, verde/TV rejected), clear global proxy/PAC,
 *  grant WRITE_SECURE_SETTINGS, read back and verify. Pairing still needs
 *  the one-time code by Android design; already-paired = no touch, no type. */
object SelfAdbLogic {
    /** true = a global proxy/PAC is set (MITM surface), false = clean. */
    fun proxyDirty(httpProxy: String?, pacUrl: String?): Boolean {
        val p = httpProxy?.trim().orEmpty()
        val pac = pacUrl?.trim().orEmpty()
        val proxySet = p.isNotEmpty() && p != ":0" && !p.equals("null", true)
        val pacSet = pac.isNotEmpty() && !pac.equals("null", true)
        return proxySet || pacSet
    }

    fun proxyLine(dirty: Boolean?): String = when (dirty) {
        true -> "Global proxy/PAC SET — MITM surface, tap Fix proxy"
        false -> "Global proxy/PAC clean ✓"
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
