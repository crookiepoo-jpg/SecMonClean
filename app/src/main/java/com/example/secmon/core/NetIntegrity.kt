package com.example.secmon.core

import android.content.Context
import java.security.MessageDigest

/** Network-integrity detectors — all on-device, no root:
 *   GatewayGuard  — rogue-AP / evil-twin / DHCP-redirect watch (baseline the
 *                   AP + gateway + DNS, alert on change).
 *   TlsGuard      — TLS cert-fingerprint monitor (detect MITM / interception).
 *   RedirectGuard — follow a URL's redirect chain, flag off-domain hops. */
data class NetReport(
    val checks: List<AppCheck>, val verdict: String, val verdictStatus: CheckStatus)

private fun sha256Hex(b: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

private fun ipStr(i: Int): String =
    "${i and 0xff}.${i shr 8 and 0xff}.${i shr 16 and 0xff}.${i shr 24 and 0xff}"

// ---------------------------------------------------------------------------
object GatewayGuard {
    private const val PREFS = "net_gateway_baseline"

    /** Current AP + gateway fingerprint. BSSID needs location; "?" if blocked. */
    fun fingerprint(ctx: Context): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        runCatching {
            @Suppress("DEPRECATION")
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE)
                as android.net.wifi.WifiManager
            @Suppress("DEPRECATION") val info = wm.connectionInfo
            @Suppress("DEPRECATION") val dhcp = wm.dhcpInfo
            out["SSID (network name)"] = (info?.ssid ?: "?").trim('"')
            @Suppress("DEPRECATION")
            val bssid = info?.bssid
            out["BSSID (AP MAC)"] =
                if (bssid.isNullOrBlank() || bssid == "02:00:00:00:00:00") "? (enable location to read)"
                else bssid
            out["Gateway"] = if ((dhcp?.gateway ?: 0) != 0) ipStr(dhcp.gateway) else "?"
            out["DHCP server"] = if ((dhcp?.serverAddress ?: 0) != 0) ipStr(dhcp.serverAddress) else "?"
            out["DNS"] = if ((dhcp?.dns1 ?: 0) != 0) ipStr(dhcp.dns1) else "?"
        }
        if (out.isEmpty()) out["Wi-Fi"] = "not connected to Wi-Fi"
        return out
    }

    fun analyze(ctx: Context): NetReport {
        val cur = fingerprint(ctx)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hasBase = prefs.contains("SSID (network name)")
        val checks = mutableListOf<AppCheck>()
        var changed = false
        cur.forEach { (k, v) ->
            val base = prefs.getString(k, null)
            val status = when {
                !hasBase || base == null -> CheckStatus.INFO
                base == v -> CheckStatus.OK
                // BSSID unreadable now vs known before isn't a real change
                v.startsWith("?") -> CheckStatus.INFO
                else -> { changed = true; CheckStatus.BAD }
            }
            checks += AppCheck(k, status,
                v + (if (hasBase && base != null && base != v && !v.startsWith("?"))
                    "   ⚠ was: $base" else ""))
        }
        val vs = when { changed -> CheckStatus.BAD; !hasBase -> CheckStatus.INFO; else -> CheckStatus.OK }
        val verdict = when {
            changed -> "CHANGED — possible rogue AP / evil twin / DHCP redirect"
            !hasBase -> "NO BASELINE — tap Set baseline on a network you trust"
            else -> "GATEWAY OK"
        }
        return NetReport(checks, verdict, vs)
    }

    fun setBaseline(ctx: Context): String {
        val cur = fingerprint(ctx)
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        cur.forEach { (k, v) -> e.putString(k, v) }
        e.apply()
        return "Baseline set for ${cur["SSID (network name)"] ?: "this network"} — future scans alert on change"
    }
}

// ---------------------------------------------------------------------------
object TlsGuard {
    private const val PREFS = "net_tls_baseline"
    val DEFAULT_HOSTS = listOf("github.com", "google.com", "cloudflare.com")

    /** Connect over TLS, fingerprint the leaf cert, compare to baseline. First
     *  sight of a host sets its baseline (note: baseline a host on a network you
     *  trust). A later fingerprint change = the cert was re-signed = interception. */
    fun check(ctx: Context, host: String): AppCheck = runCatching {
        val conn = (java.net.URL("https://${host.trim()}").openConnection()
            as javax.net.ssl.HttpsURLConnection)
        conn.connectTimeout = 6000; conn.readTimeout = 6000
        conn.connect()
        val leaf = conn.serverCertificates.firstOrNull()
            as? java.security.cert.X509Certificate
        conn.disconnect()
        if (leaf == null) return AppCheck(host, CheckStatus.WARN, "no certificate returned")
        val fp = sha256Hex(leaf.encoded)
        val issuer = runCatching {
            val n = leaf.issuerX500Principal.name
            Regex("O=([^,]+)").find(n)?.groupValues?.get(1) ?: n.take(40)
        }.getOrDefault("?")
        // Active SSL spoofing: is this very cert issued by a USER-installed CA?
        // If so the TLS session is being decrypted right now (MITM/MITB).
        val issuerDn = leaf.issuerX500Principal.name
        val intercepted = runCatching {
            val ks = java.security.KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            ks.aliases().toList().filter { it.startsWith("user:") }.any { a ->
                (ks.getCertificate(a) as? java.security.cert.X509Certificate)
                    ?.subjectX500Principal?.name == issuerDn }
        }.getOrDefault(false)
        if (intercepted)
            return AppCheck(host, CheckStatus.BAD,
                "⚠ INTERCEPTED — $host's cert is issued by a USER-installed CA ($issuer). This HTTPS is being decrypted right now (SSL spoofing / MITM). Remove the user CA: Settings ▸ Security ▸ Trusted credentials ▸ USER.")
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val base = prefs.getString(host, null)
        when {
            base == null -> {
                prefs.edit().putString(host, fp).apply()
                AppCheck(host, CheckStatus.INFO, "issuer $issuer · sha256 ${fp.take(20)}… · baseline set")
            }
            base == fp -> AppCheck(host, CheckStatus.OK,
                "issuer $issuer · sha256 ${fp.take(20)}… · matches baseline")
            else -> AppCheck(host, CheckStatus.BAD,
                "⚠ CERT CHANGED — possible interception · now $issuer ${fp.take(16)}… (was ${base.take(16)}…)")
        }
    }.getOrElse { AppCheck(host, CheckStatus.WARN, "could not connect: ${it.javaClass.simpleName}") }

    fun clearBaseline(ctx: Context, host: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(host).apply()
    }
}

// ---------------------------------------------------------------------------
object RedirectGuard {
    private fun baseDomain(h: String): String {
        val p = h.split("."); return if (p.size >= 2) p.takeLast(2).joinToString(".") else h
    }

    /** Follow a URL's redirect chain hop-by-hop (no auto-follow), flag any hop
     *  that leaves the starting registrable domain. */
    fun trace(input: String): NetReport {
        val checks = mutableListOf<AppCheck>()
        var url = if (input.startsWith("http", true)) input.trim() else "https://${input.trim()}"
        val startHost = runCatching { java.net.URL(url).host }.getOrDefault("")
        if (startHost.isBlank())
            return NetReport(listOf(AppCheck("URL", CheckStatus.WARN, "could not parse: $input")),
                "BAD URL", CheckStatus.WARN)
        val dom = baseDomain(startHost)
        var leftDomain = false; var finalHost = startHost; var hops = 0
        runCatching {
            while (hops < 12) {
                val c = (java.net.URL(url).openConnection() as java.net.HttpURLConnection)
                c.instanceFollowRedirects = false
                c.connectTimeout = 6000; c.readTimeout = 6000
                c.requestMethod = "GET"
                val code = c.responseCode
                val loc = c.getHeaderField("Location")
                val h = runCatching { java.net.URL(url).host }.getOrDefault("?")
                finalHost = h
                val onDom = h.endsWith(dom)
                if (!onDom) leftDomain = true
                checks += AppCheck("hop ${hops + 1}  ($code)",
                    if (onDom) CheckStatus.OK else CheckStatus.WARN, url)
                c.disconnect()
                if (code in 300..399 && !loc.isNullOrBlank()) {
                    url = if (loc.startsWith("http", true)) loc
                        else java.net.URL(java.net.URL(url), loc).toString()
                    hops++
                } else break
            }
        }.onFailure { checks += AppCheck("error", CheckStatus.WARN, it.javaClass.simpleName) }
        val vs = if (leftDomain) CheckStatus.WARN else CheckStatus.OK
        val verdict = if (leftDomain) "REDIRECTS OFF-DOMAIN → $finalHost (confirm this is expected)"
            else "STAYS ON-DOMAIN → $finalHost"
        return NetReport(checks, verdict, vs)
    }
}
