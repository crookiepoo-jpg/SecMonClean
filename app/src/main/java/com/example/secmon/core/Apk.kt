package com.example.secmon.core

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

data class ApkInfo(val pkg: String, val label: String, val version: String, val detail: String, val apkPath: String)

object Apk {
    fun installed(ctx: Context): List<ApkInfo> {
        val pm = ctx.packageManager
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
            .map { app ->
                val pi = runCatching { pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS) }.getOrNull()
                ApkInfo(app.packageName, pm.getApplicationLabel(app).toString(),
                    pi?.versionName ?: "?", summary(ctx, app.packageName), app.sourceDir)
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
    private val DANGEROUS = setOf(
        "android.permission.CAMERA", "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION", "android.permission.READ_CONTACTS",
        "android.permission.READ_SMS", "android.permission.CALL_PHONE",
        "android.permission.READ_EXTERNAL_STORAGE", "android.permission.BODY_SENSORS")
}
