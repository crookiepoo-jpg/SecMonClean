package com.example.secmon.core

import android.content.Context

/** Router / gateway security — on-device, no root. The home router is the
 *  biggest single attack surface, and most of it is invisible from the apps
 *  people normally run. Checks:
 *   1. UPnP/IGD — auto port-forwarding is how malware opens your WAN silently.
 *   2. Telnet / alt-telnet — legacy plaintext admin, wormable (Mirai-class).
 *   3. TR-069 (CWMP :7547) — ISP remote-management, repeatedly exploited.
 *   4. Admin panel — which admin ports are open, and whether it's plain HTTP.
 *   5. SSDP device census — how many UPnP devices answer on the LAN. */
data class RouterReport(
    val checks: List<AppCheck>, val verdict: String, val verdictStatus: CheckStatus)

object RouterGuard {

    fun analyze(ctx: Context): RouterReport {
        val checks = mutableListOf<AppCheck>()
        val gw = gatewayIp(ctx)
        if (gw == null) {
            return RouterReport(
                listOf(AppCheck("Gateway", CheckStatus.INFO,
                    "no Wi-Fi gateway found (cellular/VPN only?) — connect to the LAN to audit the router")),
                "NO ROUTER", CheckStatus.INFO)
        }
        checks += AppCheck("Gateway", CheckStatus.INFO, "router at $gw")

        // 1. SSDP / UPnP discovery
        val ssdp = ssdpDiscover()
        val igd = ssdp.any { it.contains("InternetGatewayDevice", true) ||
            it.contains("WANIPConnection", true) || it.contains("WANPPPConnection", true) }
        checks += when {
            igd -> AppCheck("UPnP / IGD (auto port-forwarding)", CheckStatus.BAD,
                "router advertises UPnP IGD — apps/malware can open WAN ports with no prompt. Turn UPnP OFF in the router unless a device truly needs it.")
            ssdp.isNotEmpty() -> AppCheck("UPnP / IGD (auto port-forwarding)", CheckStatus.OK,
                "router is not advertising IGD port-control (good); ${ssdp.size} UPnP responses on LAN")
            else -> AppCheck("UPnP / IGD (auto port-forwarding)", CheckStatus.OK,
                "no UPnP responses — port-control surface not exposed")
        }

        // 2. Telnet (plaintext legacy admin)
        val telnet = probe(gw, 23) || probe(gw, 2323)
        checks += AppCheck("Telnet admin (23/2323)",
            if (telnet) CheckStatus.BAD else CheckStatus.OK,
            if (telnet) "OPEN — plaintext admin, wormable (Mirai-class). Disable telnet on the router now."
            else "closed")

        // 3. TR-069 / CWMP ISP remote management
        val tr069 = probe(gw, 7547)
        checks += AppCheck("TR-069 remote mgmt (7547)",
            if (tr069) CheckStatus.WARN else CheckStatus.OK,
            if (tr069) "OPEN — ISP remote-management port, repeatedly exploited. OK only if your ISP requires it; otherwise firewall it."
            else "closed")

        // 4. Admin panel ports
        val http80 = probe(gw, 80); val http8080 = probe(gw, 8080)
        val https443 = probe(gw, 443); val https8443 = probe(gw, 8443)
        val adminOpen = listOfNotNull(
            if (http80) "80" else null, if (http8080) "8080" else null,
            if (https443) "443" else null, if (https8443) "8443" else null)
        val plainOnly = (http80 || http8080) && !(https443 || https8443)
        checks += when {
            adminOpen.isEmpty() -> AppCheck("Admin panel", CheckStatus.OK,
                "no admin web port open to the LAN")
            plainOnly -> AppCheck("Admin panel", CheckStatus.WARN,
                "admin on plain HTTP only (${adminOpen.joinToString()}) — credentials sent unencrypted on the LAN. Prefer HTTPS admin; never expose admin to WAN.")
            else -> AppCheck("Admin panel", CheckStatus.INFO,
                "admin reachable on ${adminOpen.joinToString()} (normal on LAN) — confirm the password is changed from default and WAN admin is OFF")
        }

        // 5. DNS on gateway (cross-check)
        checks += AppCheck("Gateway DNS (53)",
            CheckStatus.INFO,
            if (probe(gw, 53)) "router answers DNS (normal) — verify its upstream in DNS/Redirect"
            else "router not serving DNS on :53")

        val vs = when {
            checks.any { it.status == CheckStatus.BAD } -> CheckStatus.BAD
            checks.any { it.status == CheckStatus.WARN } -> CheckStatus.WARN
            else -> CheckStatus.OK
        }
        val verdict = when (vs) {
            CheckStatus.BAD -> "EXPOSED"; CheckStatus.WARN -> "REVIEW"; else -> "ROUTER OK"
        }
        return RouterReport(checks, verdict, vs)
    }

    private fun probe(ip: String, port: Int, timeoutMs: Int = 700): Boolean = runCatching {
        java.net.Socket().use {
            it.connect(java.net.InetSocketAddress(ip, port), timeoutMs); true }
    }.getOrDefault(false)

    /** SSDP M-SEARCH: responses come back unicast to our ephemeral port, so no
     *  multicast lock is needed. Collects raw response headers for ~2.5s. */
    private fun ssdpDiscover(timeoutMs: Int = 2500): List<String> {
        val req = ("M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 2\r\n" +
            "ST: upnp:rootdevice\r\n\r\n").toByteArray()
        val out = mutableListOf<String>()
        runCatching {
            java.net.DatagramSocket().use { sock ->
                sock.soTimeout = 800
                sock.send(java.net.DatagramPacket(req, req.size,
                    java.net.InetAddress.getByName("239.255.255.250"), 1900))
                val end = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < end) {
                    val p = java.net.DatagramPacket(buf, buf.size)
                    if (runCatching { sock.receive(p); true }.getOrDefault(false))
                        out += String(p.data, 0, p.length)
                    else break
                }
            }
        }
        return out
    }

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
