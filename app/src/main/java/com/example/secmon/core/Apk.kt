package com.example.secmon.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ApkInfo(val pkg: String, val label: String, val version: String, val detail: String, val apkPath: String)

object Apk {
    /** List load is LIGHT + crash-proof: no per-app zip/cert work here (that
     *  caused ANR→crash on phones with many apps), and every platform call is
     *  guarded so one bad package can't take down the panel. Full analysis is
     *  done on demand in Deep analyze (AppAnalyzer.analyze). */
    fun installed(ctx: Context): List<ApkInfo> {
        val pm = ctx.packageManager
        val apps = runCatching { pm.getInstalledApplications(PackageManager.GET_META_DATA) }
            .getOrDefault(emptyList())
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
        return apps.mapNotNull { app ->
            runCatching {
                val pi = runCatching {
                    pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                }.getOrNull()
                val label = runCatching { pm.getApplicationLabel(app).toString() }
                    .getOrDefault(app.packageName)
                val perms = pi?.requestedPermissions?.size ?: 0
                ApkInfo(app.packageName, label, pi?.versionName ?: "?",
                    "v${pi?.versionName ?: "?"} · targetSdk ${app.targetSdkVersion} · " +
                        "perms $perms · tap Deep analyze for full report",
                    app.sourceDir ?: "")
            }.getOrNull()
        }.sortedBy { it.label.lowercase() }
    }
    fun summary(ctx: Context, pkg: String): String {
        val pm = ctx.packageManager
        val pi = runCatching {
            pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return "package not readable"
        val perms = pi.requestedPermissions?.toList() ?: emptyList()
        val dangerous = perms.filter { it in DANGEROUS }
        val cert = pi.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        val sha = cert?.let { MessageDigest.getInstance("SHA-256").digest(it).joinToString("") { b -> "%02x".format(b) } } ?: "?"
        val dex = runCatching {
            ZipFile(File(pi.applicationInfo!!.sourceDir)).use { z ->
                val names = z.entries().toList().map { it.name }
                "dex ${names.count { it.endsWith(".dex") }} · libs ${names.count { it.endsWith(".so") }} · entries ${names.size}"
            }
        }.getOrDefault("zip unreadable")
        return "v${pi.versionName} · targetSdk ${pi.applicationInfo?.targetSdkVersion} · " +
            "perms ${perms.size} (dangerous: ${dangerous.joinToString { it.substringAfterLast('.') }.ifBlank { "none" }}) · " +
            "$dex · cert sha256 ${sha.take(16)}…"
    }
    /** Static APK findings for Pentest: dangerous perms, exported components,
     *  debuggable/backup/cleartext. No invocation of third-party components. */
    fun auditFindings(ctx: Context): List<Finding> {
        val pm = ctx.packageManager
        val out = mutableListOf<Finding>()
        val apps = runCatching { pm.getInstalledApplications(PackageManager.GET_META_DATA) }
            .getOrDefault(emptyList()).filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
        for (app in apps) {
            val pi = runCatching {
                pm.getPackageInfo(app.packageName,
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or
                    PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS)
            }.getOrNull() ?: continue
            val label = pm.getApplicationLabel(app).toString()
            val dangerous = (pi.requestedPermissions?.toList() ?: emptyList()).filter { it in DANGEROUS }
            // One explicit element type: the inferred mix of array types compiled
            // to code Android refuses to load (VerifyError on the whole class).
            val parts: List<android.content.pm.ComponentInfo> =
                pi.activities.orEmpty().toList<android.content.pm.ComponentInfo>() +
                pi.services.orEmpty().toList<android.content.pm.ComponentInfo>() +
                pi.receivers.orEmpty().toList<android.content.pm.ComponentInfo>() +
                pi.providers.orEmpty().toList<android.content.pm.ComponentInfo>()
            val exported = parts.count { it.exported }
            if (app.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0)
                out += Finding(Severity.HIGH, "Debuggable app installed", label,
                    "${app.packageName} FLAG_DEBUGGABLE", "Remove dev build or install release build.", "backup-debuggable")
            if (app.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0 && dangerous.isNotEmpty())
                out += Finding(Severity.LOW, "Backup allowed with dangerous perms", label,
                    "${app.packageName} allowBackup + ${dangerous.size} dangerous perms",
                    "Sensitive apps should disable backup or exclude secrets.", "backup-debuggable")
            if (app.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0)
                out += Finding(Severity.MEDIUM, "App allows cleartext traffic", label,
                    "${app.packageName} usesCleartextTraffic", "Prefer HTTPS-only apps; avoid on public Wi-Fi.", "cleartext-app")
            if (exported >= 8 && dangerous.size >= 2)
                out += Finding(Severity.MEDIUM, "Large exported surface + dangerous perms", label,
                    "${app.packageName} exported=$exported dangerous=${dangerous.joinToString { it.substringAfterLast('.') }}",
                    "Review in APK Analyzer; uninstall if unneeded.", "exported-components")
            else if (dangerous.size >= 4)
                out += Finding(Severity.LOW, "Many dangerous permissions", label,
                    "${app.packageName} ${dangerous.joinToString { it.substringAfterLast('.') }}",
                    "Check each permission is justified; revoke in Settings.", "exported-components")
            val overlay = (pi.requestedPermissions?.toList() ?: emptyList())
                .any { it == "android.permission.SYSTEM_ALERT_WINDOW" }
            if (overlay) out += Finding(Severity.MEDIUM, "Draw-over-apps permission", label,
                "${app.packageName} SYSTEM_ALERT_WINDOW",
                "Confirm you granted overlay deliberately; revoke if not.", "tapjacking-overlay")
        }
        return PentestLogic.rank(out)
    }
    private val DANGEROUS = setOf(
        "android.permission.CAMERA", "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION", "android.permission.READ_CONTACTS",
        "android.permission.READ_SMS", "android.permission.CALL_PHONE",
        "android.permission.READ_EXTERNAL_STORAGE", "android.permission.BODY_SENSORS")
}
