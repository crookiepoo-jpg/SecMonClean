package com.example.secmon.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.security.NetworkSecurityPolicy
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore

/** v4.1.35 Away / hostile-network posture. When Cody is off his own LAN, the
 *  defensive surface changes: the network is untrusted, so the questions are
 *  "is my traffic tunnelled through verde?", "is anyone intercepting?", and
 *  "is this AP trying something?". Reuses the mesh registry for verde's
 *  tailnet endpoint. On-device, no root, read-only. */
object AwayGuard {

    // verde's endpoints from the registry (tail = Tailscale IP, reachable away).
    private val verde = MeshGuardLogic.DEVICES.firstOrNull { it.id == "verde" }
    private const val HOME_SUBNET = "192.168.4."

    private fun ipStr(i: Int) =
        "${i and 0xff}.${i shr 8 and 0xff}.${i shr 16 and 0xff}.${i shr 24 and 0xff}"

    private fun reachable(host: String, port: Int, ms: Int = 450): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress(host, port), ms); true }
    }.getOrDefault(false)

    fun analyze(ctx: Context): NetReport {
        val checks = mutableListOf<AppCheck>()
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = runCatching { cm?.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()

        // ---- Where am I: home LAN or away? ----
        @Suppress("DEPRECATION")
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE)
            as? android.net.wifi.WifiManager
        @Suppress("DEPRECATION") val dhcp = wm?.dhcpInfo
        val gw = if ((dhcp?.gateway ?: 0) != 0) ipStr(dhcp!!.gateway) else ""
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val home = gw.startsWith(HOME_SUBNET) || reachable(verde?.lan ?: "192.168.4.26", 8022, 300)
        checks += AppCheck("Network location",
            if (home) CheckStatus.OK else CheckStatus.INFO,
            if (home) "on your home LAN (gateway $gw) — you control this network"
            else "AWAY — " + (if (onWifi) "on Wi-Fi you don't control (gateway ${gw.ifBlank { "?" }})"
                else "on mobile/other data") + ". Treat it as hostile.")

        // ---- Is my traffic tunnelled? ----
        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        checks += AppCheck("Encrypted tunnel (VPN)",
            when { vpn -> CheckStatus.OK; home -> CheckStatus.INFO; else -> CheckStatus.BAD },
            when {
                vpn -> "a VPN tunnel is up — if it's Tailscale with verde as exit node, all traffic egresses through home"
                home -> "no VPN, but you're on your own LAN"
                else -> "NO TUNNEL on an untrusted network — turn on Tailscale and select verde as exit node before using anything sensitive"
            })

        // ---- Can I reach verde off-LAN (the tunnel endpoint)? ----
        val vt = verde?.tail ?: "100.86.112.88"
        val verdeTail = reachable(vt, 8022) || reachable(vt, 8788)
        checks += AppCheck("verde reachable (tailnet $vt)",
            if (verdeTail) CheckStatus.OK else CheckStatus.WARN,
            if (verdeTail) "verde answers over Tailscale — your exit node / services are usable from here"
            else "verde not reachable over tailnet — Tailscale may be down on this device or on verde; " +
                "without it there's no exit node to route through")

        // ---- Captive portal / network validation ----
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val captive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
        checks += AppCheck("Captive portal",
            if (captive || (!validated && !home)) CheckStatus.WARN else CheckStatus.OK,
            if (captive) "captive portal detected — don't enter real credentials; portals can harvest them"
            else if (!validated && !home) "network not validated for internet yet — may be a portal or a block"
            else "network validated, no portal")

        // ---- Man-in-the-browser: user-installed CA certs ----
        val userCas = runCatching {
            val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            ks.aliases().toList().count { it.startsWith("user:") }
        }.getOrDefault(0)
        checks += AppCheck("User CA certificates",
            if (userCas > 0) CheckStatus.BAD else CheckStatus.OK,
            if (userCas > 0) "$userCas user-installed CA(s) — these let someone decrypt your HTTPS (MITM). " +
                "Remove in Settings ▸ Security ▸ Encryption & credentials unless you added them on purpose"
            else "no user CAs — HTTPS trust chain is clean")

        // ---- Cleartext traffic ----
        val cleartext = runCatching {
            NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted
        }.getOrDefault(true)
        checks += AppCheck("Cleartext (HTTP) allowed",
            if (cleartext && !home) CheckStatus.WARN else CheckStatus.OK,
            if (cleartext) "unencrypted HTTP is allowed system-wide — on a hostile network prefer HTTPS-only apps"
            else "cleartext blocked")

        // ---- Private DNS ----
        val pdns = runCatching {
            Settings.Global.getString(ctx.contentResolver, "private_dns_mode") ?: "off"
        }.getOrDefault("off")
        checks += AppCheck("Private DNS (DoT)",
            if (pdns == "off" && !home) CheckStatus.WARN else CheckStatus.OK,
            if (pdns == "off") "off — on untrusted Wi-Fi the network sees every lookup; set a provider in Settings ▸ Network ▸ Private DNS (or rely on the verde tunnel)"
            else "on ($pdns) — lookups are encrypted")

        val worst = checks.maxByOrNull { it.status.ordinal }?.status ?: CheckStatus.OK
        val verdict = when (worst) {
            CheckStatus.BAD -> if (home) "Issue to fix even on your own LAN"
                else "EXPOSED on this network — turn on the verde tunnel and fix the red items before trusting it"
            CheckStatus.WARN -> if (home) "Home LAN — minor items to tighten"
                else "Away — harden the amber items before using anything sensitive"
            else -> if (home) "Home LAN — hardened" else "Away — tunnelled and hardened"
        }
        return NetReport(checks, verdict, worst)
    }
}
