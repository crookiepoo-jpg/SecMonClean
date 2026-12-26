package com.example.secmon.core

import android.content.Context
import android.net.ConnectivityManager
import android.provider.Settings

/** DNS / traffic-redirect integrity — all on-device, no root.
 *  Catches the attack CORE's proxy check misses: a rogue DNS server that
 *  silently reroutes your domains to attacker-controlled IPs (phishing,
 *  credential capture, ad/MITM injection). Checks:
 *   1. Private DNS (DoT) posture — encrypted DNS resists on-path tampering.
 *   2. NXDOMAIN hijack — a non-existent domain that resolves = rogue DNS.
 *   3. Canary resolution — well-known domains must map to their real IPs.
 *   4. Active DNS servers — which resolver the device is actually using.
 *   5. Gateway resolver — is DNS the router, or an unexpected external host. */
data class DnsReport(
    val checks: List<AppCheck>, val verdict: String, val verdictStatus: CheckStatus)

object DnsGuard {

    // Stable, well-known anchors: these domains have fixed, publicly-known IPs.
    private val CANARIES = listOf(
        "one.one.one.one" to setOf("1.1.1.1", "1.0.0.1"),
        "dns.google" to setOf("8.8.8.8", "8.8.4.4"))

    private val KNOWN_GOOD_RESOLVERS = setOf(
        "1.1.1.1", "1.0.0.1", "8.8.8.8", "8.8.4.4", "9.9.9.9", "149.112.112.112")

    fun analyze(ctx: Context): DnsReport {
        val checks = mutableListOf<AppCheck>()

        // 1. Private DNS (DoT) posture
        val mode = runCatching {
            Settings.Global.getString(ctx.contentResolver, "private_dns_mode")
        }.getOrNull()
        val spec = runCatching {
            Settings.Global.getString(ctx.contentResolver, "private_dns_specifier")
        }.getOrNull()
        checks += when (mode) {
            "hostname" -> AppCheck("Private DNS (encrypted)", CheckStatus.OK,
                "DoT on via ${spec ?: "provider"} — resists on-path DNS tampering")
            "opportunistic" -> AppCheck("Private DNS (encrypted)", CheckStatus.INFO,
                "opportunistic — encrypts when the resolver supports it; set a provider for guaranteed DoT")
            else -> AppCheck("Private DNS (encrypted)", CheckStatus.WARN,
                "OFF — plain DNS is interceptable. Settings ▸ Network ▸ Private DNS ▸ set a hostname (e.g. one.one.one.one)")
        }

        // 2. NXDOMAIN hijack — a domain that cannot exist must NOT resolve.
        val nxName = "nx" + System.nanoTime().toString(36) + ".coreinvalidtld"
        val nxIps = runCatching {
            java.net.InetAddress.getAllByName(nxName).map { it.hostAddress }
        }.getOrNull()
        checks += if (nxIps.isNullOrEmpty())
            AppCheck("NXDOMAIN hijack test", CheckStatus.OK,
                "a non-existent domain correctly failed to resolve")
        else AppCheck("NXDOMAIN hijack test", CheckStatus.BAD,
            "ROGUE DNS: a fake domain resolved to ${nxIps.joinToString()} — your resolver is redirecting/landing-paging traffic")

        // 3. Canary resolution — known domains must map to their real IPs.
        var canaryTested = 0
        CANARIES.forEach { (domain, expected) ->
            val got = runCatching {
                java.net.InetAddress.getAllByName(domain).map { it.hostAddress }.toSet()
            }.getOrNull()
            when {
                got == null -> { /* offline / no answer — skip, not a fault */ }
                got.intersect(expected).isNotEmpty() -> {
                    canaryTested++
                    checks += AppCheck("Resolve $domain", CheckStatus.OK,
                        "→ ${got.joinToString()} (matches known IPs)")
                }
                else -> {
                    canaryTested++
                    checks += AppCheck("Resolve $domain", CheckStatus.BAD,
                        "REDIRECT: → ${got.joinToString()} but should be ${expected.joinToString()} — DNS is sending you elsewhere")
                }
            }
        }
        if (canaryTested == 0)
            checks += AppCheck("Canary resolution", CheckStatus.INFO,
                "no canary answered — device may be offline")

        // 4. Active DNS servers (which resolver is actually in use)
        val dnsServers = runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val lp = cm.getLinkProperties(cm.activeNetwork)
            lp?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()
        }.getOrDefault(emptyList())
        val gateway = gatewayIp(ctx)
        if (dnsServers.isEmpty())
            checks += AppCheck("Active DNS servers", CheckStatus.INFO, "could not read (permission or VPN)")
        else {
            // Tailscale MagicDNS (100.100.100.100 / fd7a:115c:a1e0::/48) is the
            // user's own mesh resolver, routed inside the tailnet — expected.
            fun isTailscale(s: String) = s == "100.100.100.100" || s.startsWith("fd7a:115c:a1e0")
            val tail = dnsServers.filter { isTailscale(it) }
            val unexpected = dnsServers.filter { s ->
                !isTailscale(s) && s !in KNOWN_GOOD_RESOLVERS && s != gateway &&
                    !s.startsWith("192.168.") && !s.startsWith("10.") &&
                    !s.startsWith("fe80") && !s.startsWith("::1") && s != "127.0.0.1"
            }
            checks += when {
                unexpected.isNotEmpty() -> AppCheck("Active DNS servers", CheckStatus.WARN,
                    "external/unexpected resolver in use: ${unexpected.joinToString()} — confirm you set this")
                tail.isNotEmpty() -> AppCheck("Active DNS servers", CheckStatus.OK,
                    "Tailscale MagicDNS (your mesh): ${tail.joinToString()} — expected")
                else -> AppCheck("Active DNS servers", CheckStatus.OK,
                    dnsServers.joinToString() + (if (gateway != null) " · gateway $gateway" else ""))
            }
        }

        // 5. Gateway resolver reachability (is the router answering DNS)
        if (gateway != null) {
            val gwDns = runCatching {
                java.net.Socket().use {
                    it.connect(java.net.InetSocketAddress(gateway, 53), 800); true }
            }.getOrDefault(false)
            checks += AppCheck("Gateway DNS ($gateway:53)",
                if (gwDns) CheckStatus.INFO else CheckStatus.INFO,
                if (gwDns) "router is answering DNS (normal for home LAN)"
                else "router not serving DNS on :53 (DNS handled upstream)")
        }

        val vs = when {
            checks.any { it.status == CheckStatus.BAD } -> CheckStatus.BAD
            checks.any { it.status == CheckStatus.WARN } -> CheckStatus.WARN
            else -> CheckStatus.OK
        }
        val verdict = when (vs) {
            CheckStatus.BAD -> "REDIRECT DETECTED"
            CheckStatus.WARN -> "REVIEW"
            else -> "DNS CLEAN"
        }
        return DnsReport(checks, verdict, vs)
    }

    /** Best-effort default-gateway IP (DHCP lease). Returns null if unknown. */
    private fun gatewayIp(ctx: Context): String? = runCatching {
        @Suppress("DEPRECATION")
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE)
            as android.net.wifi.WifiManager
        @Suppress("DEPRECATION")
        val gw = wm.dhcpInfo?.gateway ?: 0
        if (gw == 0) null else
            "${gw and 0xff}.${gw shr 8 and 0xff}.${gw shr 16 and 0xff}.${gw shr 24 and 0xff}"
    }.getOrNull()
}
