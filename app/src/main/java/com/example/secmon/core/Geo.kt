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
