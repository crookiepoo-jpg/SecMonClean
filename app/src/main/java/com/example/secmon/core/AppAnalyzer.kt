package com.example.secmon.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

enum class CheckStatus { OK, INFO, WARN, BAD }
data class AppCheck(val name: String, val status: CheckStatus, val detail: String)
data class AppReport(
    val pkg: String, val label: String,
    val checks: List<AppCheck>, val verdict: String, val verdictStatus: CheckStatus
)

/** Full on-device app analyzer — every tamper/attack-surface check at once,
 *  all from PackageManager + the public APK file (no root, no third-party calls).
 *  Covers: signing cert, install source, debuggable, cleartext, dangerous perms,
 *  high-risk capabilities (overlay/accessibility/installer/admin), exported
 *  surface, target SDK, shared UID, code surface, and the APK integrity hash. */
object AppAnalyzer {

    private val DANGEROUS = setOf(
        "android.permission.CAMERA", "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS",
        "android.permission.READ_SMS", "android.permission.RECEIVE_SMS", "android.permission.SEND_SMS",
        "android.permission.CALL_PHONE", "android.permission.READ_CALL_LOG",
        "android.permission.READ_EXTERNAL_STORAGE", "android.permission.BODY_SENSORS",
        "android.permission.READ_PHONE_STATE")

    private val HIGH_RISK = mapOf(
        "android.permission.SYSTEM_ALERT_WINDOW" to "draw-over-apps (overlay/tapjacking)",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "can install other APKs",
        "android.permission.BIND_DEVICE_ADMIN" to "device admin",
        "android.permission.QUERY_ALL_PACKAGES" to "enumerates all installed apps",
        "android.permission.READ_SMS" to "reads SMS (2FA risk)",
        "android.permission.RECEIVE_SMS" to "intercepts SMS (2FA risk)")

    fun analyze(ctx: Context, pkg: String, apkPath: String): AppReport {
        val pm = ctx.packageManager
        val checks = mutableListOf<AppCheck>()
        // Fetch in SEPARATE, targeted calls. One all-flags getPackageInfo on a
        // huge app (Facebook etc.) exceeds the Binder 1MB limit and fails; split
        // so each call stays small and one failure can't sink the whole report.
        fun info(f: Int) = runCatching { pm.getPackageInfo(pkg, f) }.getOrNull()
        val base = info(0)
        val app = base?.applicationInfo
        if (base == null || app == null)
            return AppReport(pkg, pkg, listOf(AppCheck("Readable", CheckStatus.BAD, "package not readable")),
                "SUSPECT", CheckStatus.BAD)
        val label = runCatching { pm.getApplicationLabel(app).toString() }.getOrDefault(pkg)
        val permInfo = info(PackageManager.GET_PERMISSIONS)
        val compInfo = info(PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS)

        // 1. Signing certificate
        val sigInfo = info(PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = runCatching { sigInfo?.signingInfo?.apkContentsSigners }.getOrNull() ?: emptyArray()
        if (signers.isEmpty())
            checks += AppCheck("Signing certificate", CheckStatus.WARN, "no signer info available")
        else {
            val sha = sha256(signers[0].toByteArray())
            checks += if (signers.size > 1)
                AppCheck("Signing certificate", CheckStatus.WARN,
                    "${signers.size} signers · sha256 ${sha.take(16)}…")
            else AppCheck("Signing certificate", CheckStatus.OK, "1 signer · sha256 ${sha.take(16)}…")
        }

        // 2. Install source
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName
            else @Suppress("DEPRECATION") pm.getInstallerPackageName(pkg)
        }.getOrNull()
        checks += when (installer) {
            "com.android.vending" -> AppCheck("Install source", CheckStatus.OK, "Play Store")
            null -> AppCheck("Install source", CheckStatus.WARN, "sideloaded / unknown origin")
            else -> AppCheck("Install source", CheckStatus.INFO, installer)
        }

        // 3. Debuggable
        val dbg = app.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        checks += AppCheck("Debuggable flag", if (dbg) CheckStatus.BAD else CheckStatus.OK,
            if (dbg) "FLAG_DEBUGGABLE set — dev build, inspectable" else "release build")

        // 4. Cleartext traffic
        val clear = app.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0
        checks += AppCheck("Cleartext traffic", if (clear) CheckStatus.WARN else CheckStatus.OK,
            if (clear) "allows plain HTTP (MITM risk)" else "HTTPS-only / network-security-config")

        // 5. Dangerous permissions
        val perms = permInfo?.requestedPermissions?.toList() ?: emptyList()
        val dangerous = perms.filter { it in DANGEROUS }
        checks += AppCheck("Dangerous permissions",
            if (dangerous.size >= 4) CheckStatus.WARN else if (dangerous.isEmpty()) CheckStatus.OK else CheckStatus.INFO,
            if (dangerous.isEmpty()) "none" else "${dangerous.size}: " +
                dangerous.joinToString { it.substringAfterLast('.') })

        // 6. High-risk capabilities
        val hr = perms.mapNotNull { HIGH_RISK[it] }.toMutableList()
        val accSvc = compInfo?.services?.any { it.permission == "android.permission.BIND_ACCESSIBILITY_SERVICE" } ?: false
        if (accSvc) hr += "accessibility service (can read/act on screen)"
        checks += AppCheck("High-risk capabilities",
            if (hr.isEmpty()) CheckStatus.OK else CheckStatus.WARN,
            if (hr.isEmpty()) "none" else hr.joinToString(" · "))

        // 7. Backup
        val backup = app.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0
        checks += AppCheck("Backup policy",
            if (backup && dangerous.isNotEmpty()) CheckStatus.WARN else CheckStatus.INFO,
            if (backup) "allowBackup on" else "backup disabled")

        // 8. Exported components (compInfo may be null if too large for Binder)
        if (compInfo == null)
            checks += AppCheck("Exported components", CheckStatus.INFO,
                "too large to enumerate (very big app)")
        else {
            // Explicit ComponentInfo typing — a mixed listOf(activities, services,
            // ...) makes Kotlin infer Object as the element type, and reading
            // .exported off Object produces bytecode ART rejects (VerifyError —
            // this was the real Deep Analyze failure). Same fix as Apk.kt.
            val parts: List<android.content.pm.ComponentInfo> =
                compInfo.activities.orEmpty().toList<android.content.pm.ComponentInfo>() +
                compInfo.services.orEmpty().toList<android.content.pm.ComponentInfo>() +
                compInfo.receivers.orEmpty().toList<android.content.pm.ComponentInfo>() +
                compInfo.providers.orEmpty().toList<android.content.pm.ComponentInfo>()
            val exported = parts.count { it.exported }
            checks += AppCheck("Exported components",
                if (exported >= 8) CheckStatus.WARN else if (exported == 0) CheckStatus.OK else CheckStatus.INFO,
                "$exported exported (attack surface)")
        }

        // 9. Target SDK
        val tsdk = app.targetSdkVersion
        checks += AppCheck("Target SDK",
            if (tsdk < 30) CheckStatus.WARN else CheckStatus.OK,
            "targetSdk $tsdk" + if (tsdk < 30) " — old, weaker platform protections" else "")

        // 10. Shared user ID
        @Suppress("DEPRECATION") val suid = base.sharedUserId
        if (suid != null)
            checks += AppCheck("Shared user ID", CheckStatus.WARN, "$suid (shares sandbox with other apps)")

        // Social-media apps ship as a base APK + many split APKs. Analyze all
        // of them, streaming, O(1) memory — never load file bytes or entry lists.
        val apks = buildList {
            add(apkPath)
            @Suppress("DEPRECATION") app.splitSourceDirs?.let { addAll(it.toList()) }
        }.filter { it.isNotBlank() }

        // 11. Code surface across base + splits (one streaming pass each)
        runCatching {
            var dex = 0; var so = 0; var total = 0; var readable = 0
            for (p in apks) runCatching {
                ZipFile(File(p)).use { z ->
                    readable++
                    val e = z.entries()
                    while (e.hasMoreElements()) {
                        val n = e.nextElement().name; total++
                        if (n.endsWith(".dex")) dex++ else if (n.endsWith(".so")) so++
                    }
                }
            }
            checks += AppCheck("Code surface", CheckStatus.INFO,
                "$readable/${apks.size} apk(s) · dex $dex · native libs $so · $total entries")
        }.onFailure { checks += AppCheck("Code surface", CheckStatus.INFO, "APK zip unreadable") }

        // 12. Integrity fingerprint — derived from the zip CENTRAL DIRECTORY
        // (per-entry name+CRC32+size) across base + all splits. Tamper-sensitive
        // (any changed byte changes a CRC) but reads no file content, so it is
        // fast and flat-memory even on 300MB+ split apps. Re-run to detect change.
        runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            var bytes = 0L
            for (p in apks) runCatching {
                ZipFile(File(p)).use { z ->
                    val e = z.entries()
                    while (e.hasMoreElements()) {
                        val ze = e.nextElement()
                        md.update(ze.name.toByteArray())
                        md.update(longBytes(ze.crc))
                        md.update(longBytes(ze.size))
                        if (ze.size > 0) bytes += ze.size
                    }
                }
            }
            val fp = md.digest().joinToString("") { "%02x".format(it) }
            checks += AppCheck("Integrity fingerprint", CheckStatus.INFO,
                "sha256 ${fp.take(24)}… · ${apks.size} apk(s) · ${bytes / (1024L * 1024L)}MB — re-run to detect tampering")
        }.onFailure { checks += AppCheck("Integrity fingerprint", CheckStatus.INFO, "fingerprint unavailable") }

        val vs = when {
            checks.any { it.status == CheckStatus.BAD } -> CheckStatus.BAD
            checks.any { it.status == CheckStatus.WARN } -> CheckStatus.WARN
            else -> CheckStatus.OK
        }
        val verdict = when (vs) {
            CheckStatus.BAD -> "SUSPECT"; CheckStatus.WARN -> "REVIEW"; else -> "CLEAN"
        }
        return AppReport(pkg, label, checks, verdict, vs)
    }

    /** Plain-English explanation + recommended action per check, for the
     *  expandable "review" area. */
    fun advice(name: String): String = when (name) {
        "Signing certificate" -> "The app's code-signing certificate. One stable signer is normal. If this sha256 changes between versions, the app was re-signed — a sign of repackaging/tampering. Compare it to a known-good copy."
        "Install source" -> "Where the app was installed from. Play Store = vetted. 'sideloaded / unknown origin' means it came from outside a store — fine if you did it on purpose, a red flag if you didn't."
        "Debuggable flag" -> "A real release app should NOT be debuggable. If set, it's a dev build whose internals can be inspected or attached to. Reinstall the official release."
        "Cleartext traffic" -> "Whether the app may use plain HTTP. 'allows plain HTTP' means its traffic can be read or altered on untrusted Wi-Fi. Prefer HTTPS-only apps; avoid using it on public networks."
        "Dangerous permissions" -> "Runtime permissions that touch sensitive data (camera, mic, location, SMS, contacts). Open App info → Permissions and revoke any this app doesn't genuinely need."
        "High-risk capabilities" -> "Powerful abilities: draw-over-apps (overlay/tapjacking), accessibility (can read & act on your screen), install other APKs, read SMS (2FA theft), or enumerate all installed apps. Legitimate for some apps — if unexpected here, revoke in App info or uninstall."
        "Backup policy" -> "allowBackup on means the app's data can be pulled via adb backup. Low risk unless the app stores secrets."
        "Exported components" -> "Components other apps can invoke. A high count is a larger attack surface, but normal for complex or system apps. Only the developer can reduce it — judge it against what the app is."
        "Target SDK" -> "A lower targetSdk means weaker platform protections apply to the app. Old apps (below 30) are riskier. Update it, or replace it if abandoned."
        "Shared user ID" -> "The app shares its sandbox with other apps signed by the same key — they can read each other's data. Rare and expected only for same-vendor system apps; suspicious otherwise."
        "Code surface" -> "Count of code (dex) and native (.so) files across the base + split APKs. Informational — a baseline of what's inside the package."
        "Integrity fingerprint" -> "A tamper-detection hash over every file's CRC across all APKs. Re-run Deep Analyze later: if this changes without an app update, the app was modified on-device."
        else -> "Review this finding in context of what the app is supposed to do."
    }

    private fun longBytes(v: Long): ByteArray {
        val b = ByteArray(8)
        for (i in 0..7) b[i] = (v shr (i * 8)).toByte()
        return b
    }

    private fun sha256(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun sha256File(path: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        File(path).inputStream().use { s ->
            val buf = ByteArray(1 shl 20)
            while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
