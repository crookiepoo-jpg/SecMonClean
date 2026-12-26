package com.example.secmon.core

import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate

/** Device integrity / tamper detection — on-device, no root. Catches the stuff
 *  a covert actor sets up: debugging surface, unauthorized MDM/device-admin,
 *  man-in-the-browser CA certs, VPN/accessibility interception, and custom
 *  build / weakened-config attacks. */
object DeviceGuard {

    @SuppressLint("PrivateApi")
    private fun prop(k: String): String = runCatching {
        val c = Class.forName("android.os.SystemProperties")
        (c.getMethod("get", String::class.java).invoke(null, k) as? String) ?: ""
    }.getOrDefault("")

    fun analyze(ctx: Context): NetReport {
        val cr = ctx.contentResolver
        val checks = mutableListOf<AppCheck>()
        fun gi(name: String, def: Int) = runCatching { Settings.Global.getInt(cr, name, def) }.getOrDefault(def)

        // ---- A. Developer / debugging surface ----
        checks += AppCheck("USB debugging (ADB)",
            if (gi(Settings.Global.ADB_ENABLED, 0) == 1) CheckStatus.WARN else CheckStatus.OK,
            if (gi(Settings.Global.ADB_ENABLED, 0) == 1)
                "ON — turn off in Developer options unless actively debugging" else "off")
        checks += AppCheck("Wireless debugging",
            if (gi("adb_wifi_enabled", 0) == 1) CheckStatus.BAD else CheckStatus.OK,
            if (gi("adb_wifi_enabled", 0) == 1)
                "ON — LAN-wide ADB foothold; turn off in Developer options" else "off")
        checks += AppCheck("Developer options",
            if (gi(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1) CheckStatus.INFO else CheckStatus.OK,
            if (gi(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1) "enabled" else "off")
        // Play Protect install verification (0 = disabled, a sideload-enabler)
        checks += AppCheck("Play Protect verify-apps",
            if (gi("package_verifier_enable", 1) == 0) CheckStatus.WARN else CheckStatus.OK,
            if (gi("package_verifier_enable", 1) == 0)
                "DISABLED — app install scanning is off; re-enable in Play Store ▸ Play Protect" else "on")

        // ---- B. Enterprise / MDM / device-admin ----
        runCatching {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val admins = dpm.activeAdmins ?: emptyList()
            val owners = admins.filter {
                runCatching { dpm.isDeviceOwnerApp(it.packageName) || dpm.isProfileOwnerApp(it.packageName) }
                    .getOrDefault(false) }
            when {
                owners.isNotEmpty() -> checks += AppCheck("Device/Profile owner (MDM)", CheckStatus.BAD,
                    "FULL MANAGEMENT by: ${owners.joinToString { it.packageName }} — an MDM/owner controls this device. If you didn't enroll it, factory-reset is the clean fix.")
                admins.isNotEmpty() -> checks += AppCheck("Device-admin apps", CheckStatus.WARN,
                    "${admins.size} active: ${admins.joinToString { it.packageName }} — legit for Find-My-Device; investigate any you don't recognize (Settings ▸ Security ▸ Device admin apps)")
                else -> checks += AppCheck("Device-admin apps", CheckStatus.OK, "none active")
            }
        }.onFailure { checks += AppCheck("Device-admin apps", CheckStatus.INFO, "could not read") }

        // ---- C. Interception surface (MITB / MITM) ----
        // User-installed CA certificates = someone can decrypt your HTTPS. Biggest MITB tell.
        runCatching {
            val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            val userCas = ks.aliases().toList().filter { it.startsWith("user:") }
            if (userCas.isEmpty())
                checks += AppCheck("User CA certificates", CheckStatus.OK,
                    "none — HTTPS trust store is stock")
            else {
                val names = userCas.mapNotNull { a ->
                    runCatching {
                        val cert = ks.getCertificate(a) as? X509Certificate
                        Regex("CN=([^,]+)").find(cert?.subjectX500Principal?.name ?: "")?.groupValues?.get(1)
                    }.getOrNull() }
                checks += AppCheck("User CA certificates", CheckStatus.BAD,
                    "${userCas.size} USER-INSTALLED: ${names.joinToString().ifBlank { "unnamed" }} — these can decrypt your HTTPS (MITM / man-in-the-browser). Remove in Settings ▸ Security ▸ Encryption & credentials ▸ Trusted credentials ▸ USER, unless you added it on purpose.")
            }
        }.onFailure { checks += AppCheck("User CA certificates", CheckStatus.INFO, "could not read trust store") }

        // Active VPN (could be interception — or just Tailscale)
        runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            checks += AppCheck("Active VPN", if (vpn) CheckStatus.INFO else CheckStatus.OK,
                if (vpn) "a VPN is routing traffic — expected if it's your Tailscale; investigate if you didn't start one"
                else "no VPN")
        }

        // Accessibility services (can read & act on screen content, incl. browser)
        runCatching {
            val svc = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            if (svc.isNullOrBlank())
                checks += AppCheck("Accessibility services", CheckStatus.OK, "none enabled")
            else {
                val pkgs = svc.split(":").mapNotNull { it.substringBefore("/").ifBlank { null } }.distinct()
                checks += AppCheck("Accessibility services", CheckStatus.WARN,
                    "enabled: ${pkgs.joinToString()} — these can read on-screen content (incl. your browser). Legit for real accessibility apps; a red flag otherwise.")
            }
        }

        // ---- D. Custom build / weakened config ----
        val tags = android.os.Build.TAGS ?: ""
        checks += AppCheck("Build signing",
            if (tags.contains("test-keys")) CheckStatus.WARN else CheckStatus.OK,
            if (tags.contains("test-keys")) "test-keys — unofficial/custom build" else "release-keys (official)")
        val vbs = prop("ro.boot.verifiedbootstate")
        checks += AppCheck("Verified boot",
            when (vbs) { "green", "" -> CheckStatus.OK; "yellow" -> CheckStatus.WARN; else -> CheckStatus.BAD },
            when (vbs) {
                "green" -> "green — locked, stock, verified"
                "" -> "not reported"
                "yellow" -> "yellow — custom OS with own keys"
                "orange" -> "ORANGE — bootloader UNLOCKED (anyone with physical access can modify the OS)"
                "red" -> "RED — boot verification FAILED (tampered OS)"
                else -> vbs
            })
        checks += AppCheck("ro.debuggable",
            if (prop("ro.debuggable") == "1") CheckStatus.WARN else CheckStatus.OK,
            if (prop("ro.debuggable") == "1") "1 — userdebug/eng build (world-debuggable)" else "0 (user build)")
        // SELinux
        val enforce = runCatching { File("/sys/fs/selinux/enforce").readText().trim() }.getOrDefault("")
        checks += AppCheck("SELinux",
            when (enforce) { "1" -> CheckStatus.OK; "0" -> CheckStatus.BAD; else -> CheckStatus.INFO },
            when (enforce) { "1" -> "enforcing"; "0" -> "PERMISSIVE — kernel security weakened"; else -> "unknown" })
        // Root indicators
        val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
            "/data/local/bin/su", "/data/local/xbin/su", "/system/app/Superuser.apk")
        val suFound = suPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val magisk = runCatching {
            ctx.packageManager.getPackageInfo("com.topjohnwu.magisk", 0); true }.getOrDefault(false)
        checks += AppCheck("Root indicators",
            if (suFound || magisk) CheckStatus.BAD else CheckStatus.OK,
            if (suFound || magisk) "ROOT present (" + (if (suFound) "su binary " else "") +
                (if (magisk) "Magisk" else "") + ") — full-device compromise surface if not yours"
            else "no su / Magisk found")

        val vs = when {
            checks.any { it.status == CheckStatus.BAD } -> CheckStatus.BAD
            checks.any { it.status == CheckStatus.WARN } -> CheckStatus.WARN
            else -> CheckStatus.OK
        }
        val verdict = when (vs) {
            CheckStatus.BAD -> "COMPROMISE INDICATORS"
            CheckStatus.WARN -> "REVIEW"
            else -> "DEVICE CLEAN"
        }
        return NetReport(checks, verdict, vs)
    }
}
