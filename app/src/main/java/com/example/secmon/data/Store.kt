package com.example.secmon.data

import android.content.Context
import com.example.secmon.core.ApprovedSet
import com.example.secmon.core.LayoutLogic
import com.example.secmon.core.IdentityLogic
import com.example.secmon.core.IdentityRecord
import com.example.secmon.core.TimelineEvent
import java.security.SecureRandom

/** Small persistent store: prefs + append-only timeline file. No database sprawl. */
class Store(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("secmon_clean", Context.MODE_PRIVATE)
    private val timelineFile = ctx.filesDir.resolve("timeline.tsv")
    private companion object {
        /** One writer thread for every Store: ordered, never on main. */
        val io: java.util.concurrent.ExecutorService =
            java.util.concurrent.Executors.newSingleThreadExecutor { r ->
                Thread(r, "core-store").apply { isDaemon = true } }
        const val TIMELINE_MAX_BYTES = 2_000_000L
        const val TIMELINE_KEEP_LINES = 5_000
    }
    private fun write(block: () -> Unit) = io.execute { runCatching(block) }
    /** Let queued writes land before a read; bounded so UI never hangs. */
    private fun settle() {
        runCatching { io.submit(Runnable {}).get(300, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }
    /** Write beside the file, then swap: a kill mid-write keeps the old copy. */
    private fun swap(f: java.io.File, text: String) {
        val tmp = java.io.File(f.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) f.writeText(text)
    }
    init {
        write {
            if (timelineFile.length() > TIMELINE_MAX_BYTES)
                swap(timelineFile, timelineFile.readLines()
                    .takeLast(TIMELINE_KEEP_LINES).joinToString("\n", postfix = "\n"))
        }
    }

    var scanOn: Boolean get() = prefs.getBoolean("scan_on", true); set(v) = prefs.edit().putBoolean("scan_on", v).apply()
    var bridgeOn: Boolean get() = prefs.getBoolean("bridge_on", true); set(v) = prefs.edit().putBoolean("bridge_on", v).apply()
    var safeMode: Boolean get() = prefs.getBoolean("safe_mode", false); set(v) = prefs.edit().putBoolean("safe_mode", v).apply()
    var mapRangeM: Int get() = prefs.getInt("map_range", 160); set(v) = prefs.edit().putInt("map_range", v).apply()
    var mapBase: String get() = prefs.getString("map_base", "hybrid") ?: "hybrid"; set(v) = prefs.edit().putString("map_base", v).apply()
    // Map layers (v1.3): persisted toggles, defaults on
    var mapLayerSignals: Boolean get() = prefs.getBoolean("map_layer_signals", true); set(v) = prefs.edit().putBoolean("map_layer_signals", v).apply()
    var mapLayerRings: Boolean get() = prefs.getBoolean("map_layer_rings", true); set(v) = prefs.edit().putBoolean("map_layer_rings", v).apply()
    var mapShowMine: Boolean get() = prefs.getBoolean("map_show_mine", false); set(v) = prefs.edit().putBoolean("map_show_mine", v).apply()
    // v3.7.1 OSINT layer toggles (WiFi/BLE/Cell rings, LAN counted list)
    var mapLayerWifi: Boolean get() = prefs.getBoolean("map_layer_wifi", true); set(v) = prefs.edit().putBoolean("map_layer_wifi", v).apply()
    var mapLayerBle: Boolean get() = prefs.getBoolean("map_layer_ble", true); set(v) = prefs.edit().putBoolean("map_layer_ble", v).apply()
    var mapLayerCell: Boolean get() = prefs.getBoolean("map_layer_cell", true); set(v) = prefs.edit().putBoolean("map_layer_cell", v).apply()
    var mapLayerLan: Boolean get() = prefs.getBoolean("map_layer_lan", true); set(v) = prefs.edit().putBoolean("map_layer_lan", v).apply()
    var approvedIds: Set<String> get() = prefs.getStringSet("approved", emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet("approved", v).apply() }
    // Approved own network/extenders/devices (v1.2.9): BSSIDs/SSIDs/MACs/IPs + legacy ids
    var approved: ApprovedSet
        get() = ApprovedSet(
            prefs.getStringSet("approved_bssids", emptySet()) ?: emptySet(),
            prefs.getStringSet("approved_ssids", emptySet()) ?: emptySet(),
            prefs.getStringSet("approved_macs", emptySet()) ?: emptySet(),
            prefs.getStringSet("approved_ips", emptySet()) ?: emptySet(),
            approvedIds).normalized()
        set(v) { val n = v.normalized(); approvedIds = n.ids
            prefs.edit().putStringSet("approved_bssids", n.bssids)
                .putStringSet("approved_ssids", n.ssids)
                .putStringSet("approved_macs", n.macs)
                .putStringSet("approved_ips", n.ips).apply() }
    // Plug-and-play + drag-and-drop layout (v1.2)
    var setupDone: Boolean get() = prefs.getBoolean("setup_done", false); set(v) = prefs.edit().putBoolean("setup_done", v).apply()
    var tvEndpoint: String get() = prefs.getString("tv_endpoint", "") ?: ""; set(v) = prefs.edit().putString("tv_endpoint", v.trim()).apply()
    var widgetDx: Float get() = prefs.getFloat("widget_dx", 0f); set(v) = prefs.edit().putFloat("widget_dx", v).apply()
    var widgetDy: Float get() = prefs.getFloat("widget_dy", 0f); set(v) = prefs.edit().putFloat("widget_dy", v).apply()
    var widgetWide: Boolean get() = prefs.getBoolean("widget_wide", false); set(v) = prefs.edit().putBoolean("widget_wide", v).apply()
    var pinnedFindings: Set<String> get() = prefs.getStringSet("pinned_findings", emptySet()) ?: emptySet()
        set(v) = prefs.edit().putStringSet("pinned_findings", v).apply()
    fun order(key: String, defaults: List<String>): List<String> =
        LayoutLogic.reconcile(LayoutLogic.decode(prefs.getString("order_$key", null)), defaults)
    fun setOrder(key: String, ids: List<String>) =
        prefs.edit().putString("order_$key", LayoutLogic.encode(ids)).apply()
    // v2.8 sandboxed BLE dashboard labels (local prefs only)
    var bleLabelsRaw: String get() = prefs.getString("ble_labels", "") ?: ""
        set(v) = prefs.edit().putString("ble_labels", v).apply()
    var layoutUndo: String get() = prefs.getString("layout_undo", "") ?: ""
        set(v) = prefs.edit().putString("layout_undo", v).apply()
    // v3.7.1 Platco probe verdict (summary only, serial never stored)
    var platcoProbeRaw: String get() = prefs.getString("platco_probe", "") ?: ""
        set(v) = prefs.edit().putString("platco_probe", v.take(3000)).apply()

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
    private val pentestFile = ctx.filesDir.resolve("pentest-report.md")
    fun savePentest(report: String, summary: String) {
        write { swap(pentestFile, report) }
        prefs.edit().putString("pentest_summary", summary)
            .putLong("pentest_ts", System.currentTimeMillis()).apply()
    }
    fun pentestSummary(): String = prefs.getString("pentest_summary", "") ?: ""
    private val execFile = ctx.filesDir.resolve("exec-report.md")
    fun saveExecReport(report: String) {
        write { swap(execFile, report) }
        prefs.edit().putLong("exec_ts", System.currentTimeMillis()).apply()
    }
    fun execReport(): String = runCatching {
        settle()
        if (execFile.exists()) execFile.readText() else ""
    }.getOrDefault("")
    fun pentestReport(): String = runCatching {
        settle()
        if (pentestFile.exists()) pentestFile.readText() else ""
    }.getOrDefault("")
    private val identityFile = ctx.filesDir.resolve("identity-db.tsv")
    fun identities(): Map<String, IdentityRecord> = runCatching {
        if (identityFile.exists()) IdentityLogic.decode(identityFile.readText()) else emptyMap()
    }.getOrDefault(emptyMap())
    fun saveIdentities(db: Map<String, IdentityRecord>) {
        write { swap(identityFile, IdentityLogic.encode(db)) } }
    // v3.7.1 OSINT case notes, keyed by identity key
    fun caseNote(key: String): String = prefs.getString("osint_note_" + key, "") ?: ""
    fun setCaseNote(key: String, note: String) =
        prefs.edit().putString("osint_note_" + key, note.take(2000)).apply()
    fun log(kind: String, text: String) {
        val at = System.currentTimeMillis()
        write { timelineFile.appendText("$at\t$kind\t${text.replace('\t',' ').replace('\n',' ')}\n") }
    }
    fun timeline(limit: Int = 200): List<TimelineEvent> = runCatching {
        settle()
        if (!timelineFile.exists()) emptyList() else timelineFile.readLines().takeLast(limit).reversed().mapNotNull {
            val p = it.split("\t", limit = 3); if (p.size == 3) TimelineEvent(p[0].toLongOrNull() ?: 0, p[1], p[2]) else null
        }
    }.getOrDefault(emptyList())
}
