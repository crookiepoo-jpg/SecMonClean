package com.example.secmon.core

import kotlin.math.*

object Geo {
    /** Simplified MGRS-style readout: UTM zone/band + easting/northing digits.
     *  Good for relative reference; labelled approximate in UI. */
    fun mgrsApprox(latIn: Double, lonIn: Double): String {
        val lat = if (latIn.isFinite()) latIn.coerceIn(-90.0, 90.0) else 0.0
        val lon = if (lonIn.isFinite()) lonIn.coerceIn(-180.0, 180.0) else 0.0
        val zone = (((lon + 180) / 6).toInt() + 1).coerceIn(1, 60)
        val bands = "CDEFGHJKLMNPQRSTUVWX"
        val band = bands[((lat + 80) / 8).toInt().coerceIn(0, bands.length - 1)]
        val easting = (((lon - (zone * 6 - 183)) * 111320 * cos(Math.toRadians(lat))) + 500000).toLong()
        val northing = ((lat * 110540) % 100000).toLong().let { if (it < 0) it + 100000 else it }
        return "%02d%c %05d %05d".format(zone, band, easting % 100000, northing)
    }
    fun bearingLabel(deg: Double): String {
        val pts = listOf("N","NE","E","SE","S","SW","W","NW")
        val safe = if (deg.isFinite()) deg else 0.0
        return pts[(((safe % 360) + 360) % 360 / 45).roundToInt() % 8]
    }
    /** Deterministic spread angle for direction-unknown signals (stable per id). */
    fun spreadAngle(id: String): Double = (id.hashCode().mod(360)).toDouble()
    fun imeiLuhnValid(imei: String): Boolean {
        val d = imei.filter { it.isDigit() }
        if (d.length != 15) return false
        var sum = 0
        for ((i, c) in d.reversed().withIndex()) {
            var n = c.digitToInt()
            if (i % 2 == 1) { n *= 2; if (n > 9) n -= 9 }
            sum += n
        }
        return sum % 10 == 0
    }
    fun tacOf(imei: String): String = imei.filter { it.isDigit() }.take(8)
    private val carriers = mapOf(
        "310260" to "T-Mobile US", "310410" to "AT&T", "311480" to "Verizon",
        "310120" to "Sprint/T-Mobile", "313100" to "FirstNet/AT&T", "311490" to "Verizon",
    )
    fun carrierOf(mccMnc: String): String = carriers[mccMnc] ?: "unknown carrier"
}

/** Pure map math (v1.3): zoom/range/tile/plotting, unit-tested, no Android deps.
 *  Signals have no direction fix: angle is a stable spread, radius is the
 *  RSSI range estimate. The UI says so — never fake a bearing. */
object MapLogic {
    val RANGES = listOf(30 to "100ft", 80 to "1 blk", 160 to "2 blk", 320 to "3+ blk")
    /** Stored range -> valid chip. Plausible legacy values snap to nearest;
     *  corrupt/out-of-band values (0, negative, 9999) fall back to default
     *  160 instead of silently clamping to the widest range. */
    fun safeRange(rangeM: Int): Int =
        if (rangeM in 15..640) RANGES.map { it.first }.minByOrNull { kotlin.math.abs(it - rangeM) } ?: 160
        else 160
    fun safeBase(base: String?): String = if (base in listOf("hybrid", "satellite", "streets")) base!! else "hybrid"
    fun safeLoc(lat: Double, lon: Double): Pair<Double, Double>? =
        if (lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    fun zoomForRange(rangeM: Int): Int = when {
        rangeM <= 40 -> 19; rangeM <= 90 -> 18; rangeM <= 200 -> 17; rangeM <= 400 -> 16; else -> 15
    }
    /** Slippy-map tile x/y for lat/lon at zoom. */
    fun tileXY(latIn: Double, lonIn: Double, zoomIn: Int): Pair<Int, Int> {
        val zoom = zoomIn.coerceIn(0, 19)
        val lat = if (latIn.isFinite()) latIn else 0.0
        val lon = if (lonIn.isFinite()) lonIn.coerceIn(-180.0, 180.0) else 0.0
        val n = 2.0.pow(zoom)
        val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n.toInt() - 1)
        val latRad = Math.toRadians(lat.coerceIn(-85.05, 85.05))
        val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt()
            .coerceIn(0, n.toInt() - 1)
        return x to y
    }
    /** Fraction of map radius for a signal: inside range, or pinned to edge. */
    fun radiusFrac(estRangeM: Double, rangeM: Int): Double {
        // Unknown estimate plots near centre (min frac), never pinned to edge.
        if (!estRangeM.isFinite()) return 0.06
        val safeRange = if (rangeM > 0) rangeM else 160
        return (estRangeM.coerceAtLeast(0.0) / safeRange).coerceIn(0.06, 1.0)
    }
    fun beyondRange(estRangeM: Double, rangeM: Int): Boolean =
        estRangeM.isFinite() && estRangeM > rangeM.coerceAtLeast(1)
    /** Cache key: base+zoom+tile. Same tile never re-fetched in a session. */
    fun tileKey(base: String, zoom: Int, x: Int, y: Int): String = "$base/$zoom/$y/$x"
    /** Only RF sources have a range estimate worth ringing around the user.
     *  LAN/mDNS/SSDP/Tailscale/Verde/TV are network hosts, not places:
     *  never plotted geographically (v2.2 — fake LAN dots killed). */
    fun isRf(source: Source): Boolean = source in listOf(Source.WIFI, Source.BLE, Source.CELL)
    fun rfSignals(signals: List<Signal>): List<Signal> = signals.filter { isRf(it.source) }
    fun nonRfCount(signals: List<Signal>): Int = signals.count { !isRf(it.source) }

    /** One honest range ring: count of RF signals of one source in one
     *  distance band. No bearing exists, so no dot position is invented —
     *  the ring IS the location claim ("somewhere this far out"). */
    data class RingCluster(val source: Source, val band: Int, val count: Int,
                           val radiusFrac: Double, val beyond: Boolean, val nearestM: Double)
    /** Bands: 0 near <=20m, 1 <=60m, 2 <=range, 3 beyond range (edge ring). */
    fun bandOf(estRangeM: Double, rangeM: Int): Int = when {
        !estRangeM.isFinite() -> 1
        estRangeM <= 20.0 -> 0
        estRangeM <= 60.0 -> 1
        estRangeM <= rangeM.coerceAtLeast(1) -> 2
        else -> 3
    }
    fun ringClusters(signals: List<Signal>, rangeM: Int): List<RingCluster> =
        rfSignals(signals).groupBy { it.source to bandOf(it.estRangeM, rangeM) }
            .map { (key, group) ->
                val nearest = group.minOf { if (it.estRangeM.isFinite()) it.estRangeM else 60.0 }
                // Ring sits at the band's representative radius, nudged per
                // source so WiFi/BLE/Cell rings don't paint over each other.
                val base = when (key.second) { 0 -> 0.16; 1 -> 0.42; 2 -> 0.72; else -> 0.97 }
                val nudge = when (key.first) { Source.WIFI -> -0.035; Source.CELL -> 0.035; else -> 0.0 }
                RingCluster(key.first, key.second, group.size,
                    (base + nudge).coerceIn(0.08, 1.0), key.second == 3, nearest)
            }.sortedWith(compareBy({ it.band }, { it.source.name }))

    /** Nearest-first, capped for the readout so it never hogs the map. */
    fun nearest(signals: List<Signal>, cap: Int): List<Signal> =
        signals.sortedBy { if (it.estRangeM.isFinite()) it.estRangeM else Double.MAX_VALUE }.take(cap.coerceIn(0, 100))
}
