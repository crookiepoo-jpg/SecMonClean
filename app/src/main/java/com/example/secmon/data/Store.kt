package com.example.secmon.data

import android.content.Context
import com.example.secmon.core.TimelineEvent
import java.security.SecureRandom

/** Small persistent store: prefs + append-only timeline file. No database sprawl. */
class Store(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("secmon_clean", Context.MODE_PRIVATE)
    private val timelineFile = ctx.filesDir.resolve("timeline.tsv")

    var scanOn: Boolean get() = prefs.getBoolean("scan_on", true); set(v) = prefs.edit().putBoolean("scan_on", v).apply()
    var bridgeOn: Boolean get() = prefs.getBoolean("bridge_on", true); set(v) = prefs.edit().putBoolean("bridge_on", v).apply()
    var safeMode: Boolean get() = prefs.getBoolean("safe_mode", false); set(v) = prefs.edit().putBoolean("safe_mode", v).apply()
    var mapRangeM: Int get() = prefs.getInt("map_range", 160); set(v) = prefs.edit().putInt("map_range", v).apply()
    var mapBase: String get() = prefs.getString("map_base", "hybrid") ?: "hybrid"; set(v) = prefs.edit().putString("map_base", v).apply()
    var approvedIds: Set<String> get() = prefs.getStringSet("approved", emptySet()) ?: emptySet()
        set(v) = prefs.edit().putStringSet("approved", v).apply()

    fun token(): String {
        var t = prefs.getString("bridge_token", null)
        if (t.isNullOrBlank()) { t = newToken(); prefs.edit().putString("bridge_token", t).apply() }
        return t
    }
    fun rotateToken(): String { val t = newToken(); prefs.edit().putString("bridge_token", t).apply(); return t }
    private fun newToken(): String {
        val b = ByteArray(24); SecureRandom().nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }
    fun log(kind: String, text: String) {
        runCatching { timelineFile.appendText("${System.currentTimeMillis()}\t$kind\t${text.replace('\t',' ').replace('\n',' ')}\n") }
    }
    fun timeline(limit: Int = 200): List<TimelineEvent> = runCatching {
        if (!timelineFile.exists()) emptyList() else timelineFile.readLines().takeLast(limit).reversed().mapNotNull {
            val p = it.split("\t", limit = 3); if (p.size == 3) TimelineEvent(p[0].toLongOrNull() ?: 0, p[1], p[2]) else null
        }
    }.getOrDefault(emptyList())
}
