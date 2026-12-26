package com.example.secmon.core

import android.content.Context
import android.location.LocationManager

/** v4.1.47 Tracker / follower / surveillance watch. The other guards classify a
 *  device (TagLogic = AirTag/SmartTag/Tile) or say mine-vs-unknown (ApprovedLogic);
 *  this one answers the surveillance question they don't: is an unknown device
 *  FOLLOWING me? It persists sightings (SightingStore) and flags a device that
 *  recurs over time AND across locations (moved with you). Read-only, no probing.
 *  Reuses ApprovedLogic + the known tracker service tokens; no overlap with the
 *  signal scan, Contain, or CellGuard. */
object TrackerWatch {
    private val TAG_TOKENS = listOf("airtag", "find my", "findmy", "smarttag",
        "fd5a", "fef3", "find-network", "tile", "fe9f", "tracker", " tag")

    private fun isTracker(s: Signal): Boolean {
        val t = (s.label + " " + s.detail).lowercase()
        return TAG_TOKENS.any { t.contains(it) }
    }

    private fun addr(s: Signal): String = ApprovedLogic.macOf(s).ifBlank { s.label }

    /** Coarse current location (~100 m) for counting distinct places; "" if none. */
    private fun place(ctx: Context): String = runCatching {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = lm.getProviders(true)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (loc != null) "%.3f,%.3f".format(loc.latitude, loc.longitude) else ""
    }.getOrDefault("")

    fun analyze(ctx: Context, signals: List<Signal>): NetReport {
        val now = System.currentTimeMillis()
        val pl = place(ctx)
        val unknown = signals.filter {
            (it.source == Source.BLE || it.source == Source.WIFI) && !it.approved
        }
        // 1) record this sweep
        unknown.forEach { val a = addr(it); if (a.isNotBlank())
            SightingStore.record(ctx, a, it.rssi ?: -100, pl, now) }
        val store = SightingStore.all(ctx)

        // 2) evaluate currently-visible unknowns against their history
        val checks = mutableListOf<AppCheck>()
        var followers = 0
        unknown.distinctBy { addr(it) }.forEach { s ->
            val h = store[addr(s)] ?: return@forEach
            val durMin = ((h.last - h.first) / 60000).toInt()
            val places = h.places.size
            val tag = isTracker(s)
            val close = (s.rssi ?: -100) >= -70        // ~3 m or nearer
            val veryClose = (s.rssi ?: -100) >= -60     // ~1.5 m or nearer
            val status = when {
                tag && (places >= 2 || durMin >= 20) -> CheckStatus.BAD
                tag && veryClose -> CheckStatus.BAD      // tracker-type right on you, unapproved
                tag && close -> CheckStatus.WARN
                places >= 2 -> CheckStatus.WARN
                tag && durMin >= 10 -> CheckStatus.WARN
                durMin >= 45 && h.count >= 10 -> CheckStatus.WARN
                else -> CheckStatus.INFO
            }
            if (status == CheckStatus.BAD || status == CheckStatus.WARN) followers++
            val why = buildString {
                append(if (tag) "tracker / find-network beacon" else "unknown ${s.source}")
                append(" · seen ${h.count}× over ${durMin}m")
                if (places >= 2) append(" · at $places locations (moved WITH you)")
                append(" · now ${s.rssi ?: "?"} dBm (peak ${h.maxRssi})")
                if (veryClose) append(" · ON/NEXT TO YOU (<~1.5m)")
                else if (close) append(" · very close (<~3m)")
                append(when (status) {
                    CheckStatus.BAD -> " → likely FOLLOWING you. If it isn't yours: on iPhone/Android use the official 'unknown tracker' scan to make it beep, inspect your bag/car/clothing, and if you feel unsafe contact police — don't just discard it."
                    CheckStatus.WARN -> " → persistent unknown; move a few hundred metres and re-scan — if it's still here it's following you."
                    else -> " → seen briefly; not a follower yet."
                })
            }
            checks += AppCheck(
                "${if (tag) "TRACKER" else s.source.name} ${s.label.take(24).ifBlank { addr(s).take(17) }}",
                status, why)
        }
        if (checks.isEmpty()) checks += AppCheck("Nearby unknown devices", CheckStatus.OK,
            "no persistent unknown BLE/Wi-Fi devices right now. Re-scan as you move to catch a follower.")

        checks.add(0, AppCheck("Watch window", CheckStatus.INFO,
            "tracking ${store.size} device(s) over up to 48h" +
            (if (pl.isBlank()) " · location off — add Location for move-with-you detection" else "")))

        val worst = checks.maxByOrNull { it.status.ordinal }?.status ?: CheckStatus.OK
        val verdict = when (worst) {
            CheckStatus.BAD -> "Possible tracker FOLLOWING you — $followers flagged"
            CheckStatus.WARN -> "$followers persistent unknown(s) — move and re-scan to confirm"
            else -> "No followers — nearby unknowns are transient"
        }
        return NetReport(checks, verdict, worst)
    }
}
