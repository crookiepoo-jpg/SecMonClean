package com.example.secmon.core

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** v4.1.43 WAN / internet-facing posture. The LAN guards see your own network;
 *  this sees how you look FROM the internet: public IP, ISP/ASN, geolocation,
 *  whether your WAN IP changed, and — tied to the verde tunnel — whether you're
 *  egressing through home (exit node) or straight out the local network. Also
 *  folds in the router's WAN-exposure findings. One HTTPS lookup, read-only. */
object WanGuard {
    private const val PREFS = "wan_baseline"
    private const val HOME_IP = "home_wan_ip"
    private const val LAST_IP = "last_wan_ip"

    private fun http(url: String, ms: Int = 4000): String? = runCatching {
        (URL(url).openConnection() as HttpURLConnection).run {
            connectTimeout = ms; readTimeout = ms; requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            inputStream.bufferedReader().use { it.readText() }.also { disconnect() }
        }
    }.getOrNull()

    /** Store the current public IP as "home" — the egress you see when the verde
     *  tunnel routes you through home. Call it once while on your home line. */
    fun setHome(ctx: Context): String {
        val ip = publicInfo()?.optString("ip").orEmpty()
        if (ip.isBlank()) return "Couldn't read public IP — check connectivity."
        ctx.getSharedPreferences(PREFS, 0).edit().putString(HOME_IP, ip).apply()
        return "Home WAN egress set to $ip. Away, a match means you're tunnelled through home."
    }

    private fun publicInfo(): JSONObject? {
        http("https://ipinfo.io/json")?.let { return runCatching { JSONObject(it) }.getOrNull() }
        // fallback: plain IP only
        http("https://api.ipify.org?format=json")?.let {
            return runCatching { JSONObject(it) }.getOrNull() }
        return null
    }

    fun analyze(ctx: Context): NetReport {
        val checks = mutableListOf<AppCheck>()
        val prefs = ctx.getSharedPreferences(PREFS, 0)
        val info = publicInfo()
        if (info == null) {
            checks += AppCheck("Public IP", CheckStatus.WARN,
                "couldn't reach an IP service — offline, captive portal, or lookups blocked")
            return NetReport(checks, "WAN unreachable — can't assess internet-facing side", CheckStatus.WARN)
        }
        val ip = info.optString("ip").ifBlank { "?" }
        val org = info.optString("org").ifBlank { info.optString("asn") }
        val city = info.optString("city"); val region = info.optString("region")
        val country = info.optString("country"); val host = info.optString("hostname")

        checks += AppCheck("Public IP", CheckStatus.INFO,
            "$ip — this is what the internet sees as you" + if (host.isNotBlank()) " ($host)" else "")
        if (org.isNotBlank()) checks += AppCheck("ISP / network (ASN)", CheckStatus.INFO,
            "$org — if this isn't your ISP or your tunnel's provider, your egress isn't what you expect")
        val loc = listOf(city, region, country).filter { it.isNotBlank() }.joinToString(", ")
        if (loc.isNotBlank()) checks += AppCheck("Geolocation", CheckStatus.INFO,
            "$loc — where your traffic appears to originate")

        // WAN IP change detection
        val last = prefs.getString(LAST_IP, null)
        checks += AppCheck("WAN IP change", if (last != null && last != ip) CheckStatus.INFO else CheckStatus.OK,
            when {
                last == null -> "baseline set to $ip"
                last != ip -> "changed: $last → $ip (normal for a DHCP lease or tunnel toggle; unexpected changes are worth noting)"
                else -> "stable ($ip)"
            })
        prefs.edit().putString(LAST_IP, ip).apply()

        // Egress identity vs home (verde exit node check)
        val home = prefs.getString(HOME_IP, null)
        checks += when {
            home == null -> AppCheck("Egress path", CheckStatus.INFO,
                "no home egress set — tap 'Set current as home' while on your home line, then this tells you when you're tunnelled")
            home == ip -> AppCheck("Egress path", CheckStatus.OK,
                "egressing through HOME ($ip) — verde tunnel / home line is carrying your traffic")
            else -> AppCheck("Egress path", CheckStatus.WARN,
                "egressing directly through this network ($ip), NOT home ($home) — turn on Tailscale with verde as exit node to route through home")
        }

        // Fold in router WAN-exposure findings (UPnP / remote admin / TR-069)
        runCatching {
            val r = RouterGuard.analyze(ctx)
            r.checks.filter { it.status == CheckStatus.WARN || it.status == CheckStatus.BAD }
                .forEach { checks += AppCheck("Exposure · ${it.name}", it.status, it.detail) }
        }

        val worst = checks.maxByOrNull { it.status.ordinal }?.status ?: CheckStatus.OK
        val verdict = when (worst) {
            CheckStatus.BAD -> "WAN exposure — close the red items (router-side)"
            CheckStatus.WARN -> if (home != null && home != ip)
                "Not tunnelled — your traffic is exiting through this network, not home"
                else "WAN: review the amber items"
            else -> "WAN posture clean" + if (home == ip && home != null) " — tunnelled through home" else ""
        }
        return NetReport(checks, verdict, worst)
    }
}
