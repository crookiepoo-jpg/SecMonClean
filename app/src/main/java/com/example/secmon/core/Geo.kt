package com.example.secmon.core

import kotlin.math.*

object Geo {
    /** Simplified MGRS-style readout: UTM zone/band + easting/northing digits.
     *  Good for relative reference; labelled approximate in UI. */
    fun mgrsApprox(lat: Double, lon: Double): String {
        val zone = ((lon + 180) / 6).toInt() + 1
        val bands = "CDEFGHJKLMNPQRSTUVWX"
        val band = bands[((lat + 80) / 8).toInt().coerceIn(0, bands.length - 1)]
        val easting = (((lon - (zone * 6 - 183)) * 111320 * cos(Math.toRadians(lat))) + 500000).toLong()
        val northing = ((lat * 110540) % 100000).toLong().let { if (it < 0) it + 100000 else it }
        return "%02d%c %05d %05d".format(zone, band, easting % 100000, northing)
    }
    fun bearingLabel(deg: Double): String {
        val pts = listOf("N","NE","E","SE","S","SW","W","NW")
        return pts[(((deg % 360) + 360) % 360 / 45).roundToInt() % 8]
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
    fun zoomForRange(rangeM: Int): Int = when {
        rangeM <= 40 -> 19; rangeM <= 90 -> 18; rangeM <= 200 -> 17; rangeM <= 400 -> 16; else -> 15
    }
    /** Slippy-map tile x/y for lat/lon at zoom. */
    fun tileXY(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val n = 2.0.pow(zoom)
        val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n.toInt() - 1)
        val latRad = Math.toRadians(lat.coerceIn(-85.05, 85.05))
        val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt()
            .coerceIn(0, n.toInt() - 1)
        return x to y
    }
    /** Fraction of map radius for a signal: inside range, or pinned to edge. */
    fun radiusFrac(estRangeM: Double, rangeM: Int): Double =
        (estRangeM / rangeM.coerceAtLeast(1)).coerceIn(0.06, 1.0)
    fun beyondRange(estRangeM: Double, rangeM: Int): Boolean = estRangeM > rangeM
    /** Cache key: base+zoom+tile. Same tile never re-fetched in a session. */
    fun tileKey(base: String, zoom: Int, x: Int, y: Int): String = "$base/$zoom/$y/$x"
    /** Nearest-first, capped for the readout so it never hogs the map. */
    fun nearest(signals: List<Signal>, cap: Int): List<Signal> =
        signals.sortedBy { it.estRangeM }.take(cap.coerceAtLeast(0))
}
