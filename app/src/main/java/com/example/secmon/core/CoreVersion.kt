package com.example.secmon.core

import com.example.secmon.BuildConfig

/** v4.0.10 SINGLE version source: version.txt (repo root) is the
 *  only version literal. Gradle reads it into versionName AND
 *  BuildConfig.CORE_VERSION; every UI/export/UA/bridge surface
 *  reads it from here, so the Home header can never again show a
 *  stale hardcoded release (v3.9.7 while v4.0.9 was installed). */
object CoreVersion {
    val VERSION: String = BuildConfig.CORE_VERSION
    val LABEL: String = "v" + VERSION
    fun homeSubtitle(): String =
        LABEL + " \u00b7 Samsung admin \u00b7 verde \u00b7 tv \u00b7 muse MCP \u00b7 tailnet only"
    fun userAgent(): String = "CORE/" + VERSION + " (Android)"
}
