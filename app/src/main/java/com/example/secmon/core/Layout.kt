package com.example.secmon.core

/** Pure layout / plug-and-play logic: ordering, persistence encoding, snapping, health.
 *  Kept Android-free so it is unit-testable in CI. */
object LayoutLogic {
    val HOME_TOOLS = listOf("scan", "contain", "connect", "push", "node", "issues")  // v4.0.20 cam->node
    val NAV_TABS = listOf("home", "scan", "verde", "devices", "exec")
    val CONSOLE_CHIPS = listOf("digest", "verde connect", "mesh check", "rf live", "ble scan", "approve mine", "bridge status", "shell ping", "pentest", "help")
    val PENTEST_PHASES = listOf("Recon", "Ports & banners", "Wi-Fi audit", "Exposure & ranking", "APK checks", "Report")

    fun encode(ids: List<String>): String = ids.joinToString(",")
    fun decode(raw: String?): List<String> =
        raw?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()

    /** Saved order wins; unknown ids dropped, new defaults appended. Never loses a tool. */
    fun reconcile(saved: List<String>, defaults: List<String>): List<String> {
        val kept = saved.filter { it in defaults }.distinct()
        return kept + defaults.filter { it !in kept }
    }

    fun move(ids: List<String>, from: Int, to: Int): List<String> {
        if (from !in ids.indices || to !in ids.indices || from == to) return ids
        val out = ids.toMutableList()
        out.add(to, out.removeAt(from))
        return out
    }

    /** Snap a dragged offset to the nearest anchor when close; otherwise clamp. */
    fun snap(value: Float, anchors: List<Float>, threshold: Float = 36f): Float {
        val nearest = anchors.minByOrNull { kotlin.math.abs(it - value) } ?: return value
        return if (kotlin.math.abs(nearest - value) <= threshold) nearest else value
    }

    fun clampWidget(dx: Float, dy: Float): Pair<Float, Float> =
        dx.coerceIn(-40f, 220f) to dy.coerceIn(-420f, 40f)

    data class HealthItem(val id: String, val label: String, val ok: Boolean, val detail: String, val fixLabel: String)

    fun health(scanning: Boolean, bridgeOn: Boolean, helperSeenAgoSec: Long?,
               permsOk: Boolean, setupDone: Boolean): List<HealthItem> = listOf(
        HealthItem("scan", "Scanning", scanning,
            if (scanning) "listening for Wi-Fi/BLE/cell/LAN" else "off — signals will be stale",
            if (scanning) "Refresh" else "Start scan"),
        HealthItem("bridge", "Bridge", bridgeOn,
            if (bridgeOn) "localhost server on" else "off — Termux shell unavailable",
            if (bridgeOn) "Open Exec" else "Turn on"),
        HealthItem("helper", "Termux helper", helperSeenAgoSec != null && helperSeenAgoSec < 120,
            when {
                helperSeenAgoSec == null -> "never seen — run helper in Termux"
                helperSeenAgoSec < 120 -> "alive ${helperSeenAgoSec}s ago"
                else -> "last seen ${helperSeenAgoSec}s ago — restart helper"
            }, if (helperSeenAgoSec != null && helperSeenAgoSec < 120) "Test" else "Connect"),
        HealthItem("perms", "Permissions", permsOk,
            if (permsOk) "location/BLE/phone granted" else "some missing — scan will be partial",
            if (permsOk) "Review" else "Grant"),
        HealthItem("setup", "Setup wizard", setupDone,
            if (setupDone) "complete" else "not finished — 2 minutes, skips done steps",
            if (setupDone) "Re-run" else "Start setup"),
    )

    /** First wizard step that is not already done; -1 when all done (auto-skip). */
    fun firstPendingStep(done: List<Boolean>): Int = done.indexOfFirst { !it }

    /** Console command history: newest first, de-duplicated, capped. Blank ignored. */
    fun pushHistory(history: List<String>, cmd: String, cap: Int = 20): List<String> {
        val c = cmd.trim()
        if (c.isBlank()) return history
        return (listOf(c) + history.filter { it != c }).take(cap)
    }

    /** History cursor: -1 = current (blank) line, 0 = newest. Clamped both ends. */
    fun historyCursor(cursor: Int, delta: Int, size: Int): Int =
        if (size == 0) -1 else (cursor + delta).coerceIn(-1, size - 1)

    fun historyAt(history: List<String>, cursor: Int): String =
        history.getOrNull(cursor) ?: ""
}
