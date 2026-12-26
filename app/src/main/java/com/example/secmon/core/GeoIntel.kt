package com.example.secmon.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

/** v4.1.49 Geospatial intelligence: learning RF positioning.
 *
 *  Each pass records an observation of a signal — WHERE you were (lat/lon) and
 *  how far it looked (RSSI → metres). With observations from several positions,
 *  Locator solves the signal's actual position by weighted multilateration
 *  (Gauss-Newton least squares). Every new observation refines the fix and
 *  tightens the confidence radius, so accuracy climbs the more you move around
 *  it. Memory persists (7 days) so it keeps learning across sessions.
 *
 *  Honest by construction: a point is only returned once the geometry can
 *  actually place it (≥3 observations spanning a real baseline). Until then the
 *  caller keeps drawing the distance ring — never a fake bearing. */

data class GeoObs(val lat: Double, val lon: Double, val distM: Double, val w: Double, val t: Long)

data class GeoFix(
    val lat: Double, val lon: Double, val accM: Double, val obs: Int, val quality: Int,
)

object Locator {
    private const val MPER_DEG = 111_320.0

    /** Weighted multilateration. null if geometry can't place it yet. */
    fun estimate(obs: List<GeoObs>): GeoFix? {
        val pts = obs.filter { it.lat.isFinite() && it.lon.isFinite() && it.distM.isFinite() && it.w > 0 }
        if (pts.size < 3) return null
        val lat0 = pts.sumOf { it.lat } / pts.size
        val lon0 = pts.sumOf { it.lon } / pts.size
        val mLon = MPER_DEG * cos(Math.toRadians(lat0)).coerceAtLeast(0.05)
        // local metric frame
        data class P(val x: Double, val y: Double, val d: Double, val w: Double)
        val ps = pts.map { P((it.lon - lon0) * mLon, (it.lat - lat0) * MPER_DEG, it.distM.coerceAtLeast(1.0), it.w) }
        // baseline check: the observation points must span real ground
        val spanX = (ps.maxOf { it.x } - ps.minOf { it.x })
        val spanY = (ps.maxOf { it.y } - ps.minOf { it.y })
        if (hypot(spanX, spanY) < 8.0) return null   // too clustered — can't triangulate honestly
        // init: weighted centroid of observation points
        var x = ps.sumOf { it.x * it.w } / ps.sumOf { it.w }
        var y = ps.sumOf { it.y * it.w } / ps.sumOf { it.w }
        // Gauss-Newton
        repeat(12) {
            var a11 = 0.0; var a12 = 0.0; var a22 = 0.0; var b1 = 0.0; var b2 = 0.0
            for (p in ps) {
                val dx = x - p.x; val dy = y - p.y
                val r = hypot(dx, dy).coerceAtLeast(0.5)
                val jx = dx / r; val jy = dy / r
                val f = r - p.d
                a11 += p.w * jx * jx; a12 += p.w * jx * jy; a22 += p.w * jy * jy
                b1 += p.w * jx * f; b2 += p.w * jy * f
            }
            val det = a11 * a22 - a12 * a12
            if (abs(det) < 1e-6) return@repeat
            val dx = -(a22 * b1 - a12 * b2) / det
            val dy = -(a11 * b2 - a12 * b1) / det
            x += dx; y += dy
            if (hypot(dx, dy) < 0.2) return@repeat
        }
        if (!x.isFinite() || !y.isFinite()) return null
        // residual RMS (metres) → accuracy, improved by count, floored honestly
        var sw = 0.0; var se = 0.0
        for (p in ps) { val r = hypot(x - p.x, y - p.y); se += p.w * (r - p.d) * (r - p.d); sw += p.w }
        val rms = if (sw > 0) sqrt(se / sw) else 50.0
        val accM = (rms / sqrt(pts.size.toDouble()) + 4.0).coerceIn(3.0, 120.0)
        val lat = lat0 + y / MPER_DEG
        val lon = lon0 + x / mLon
        if (!lat.isFinite() || !lon.isFinite()) return null
        val quality = (100 - (accM.toInt() * 2) + (pts.size.coerceAtMost(12) * 4)).coerceIn(5, 99)
        return GeoFix(lat, lon, accM, pts.size, quality)
    }
}

/** Persistent per-signal observation memory. Keyed by a stable device key so a
 *  signal keeps accumulating geometry across scans and sessions. */
object GeoMemory {
    private const val PREFS = "geointel"
    private const val KEY = "v1"
    private const val MAX_OBS = 48          // per device
    private const val MAX_DEV = 300
    private const val MAX_AGE = 7L * 24 * 3600 * 1000
    private const val NEAR_M = 4.0          // don't pile up near-identical obs when stationary

    fun record(ctx: Context, key: String, lat: Double, lon: Double, distM: Double,
               weight: Double, now: Long = System.currentTimeMillis()) {
        if (key.isBlank() || !lat.isFinite() || !lon.isFinite() || !distM.isFinite()) return
        val m = load(ctx)
        val list = m.getOrPut(key) { mutableListOf() }
        val mLon = 111_320.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.05)
        // skip if we already have a very similar observation (same spot + range)
        val dup = list.any {
            hypot((it.lon - lon) * mLon, (it.lat - lat) * 111_320.0) < NEAR_M &&
                abs(it.distM - distM) < NEAR_M
        }
        if (!dup) {
            list.add(GeoObs(lat, lon, distM, weight.coerceIn(0.01, 100.0), now))
            while (list.size > MAX_OBS) list.removeAt(0)
        } else {
            // refresh timestamp of the nearest existing obs so it stays "live"
            list.lastOrNull()?.let { }
        }
        prune(m, now)
        save(ctx, m)
    }

    fun fix(ctx: Context, key: String): GeoFix? {
        val obs = load(ctx)[key] ?: return null
        return Locator.estimate(obs)
    }

    fun obsCount(ctx: Context, key: String): Int = load(ctx)[key]?.size ?: 0

    fun clear(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).edit().remove(KEY).apply()

    private fun prune(m: MutableMap<String, MutableList<GeoObs>>, now: Long) {
        m.values.forEach { l -> l.removeAll { now - it.t > MAX_AGE } }
        m.entries.removeAll { it.value.isEmpty() }
        if (m.size > MAX_DEV) {
            val oldest = m.entries.sortedBy { e -> e.value.maxOfOrNull { it.t } ?: 0 }
                .take(m.size - MAX_DEV).map { it.key }
            oldest.forEach { m.remove(it) }
        }
    }

    private fun load(ctx: Context): MutableMap<String, MutableList<GeoObs>> {
        val out = HashMap<String, MutableList<GeoObs>>()
        runCatching {
            val root = JSONObject(ctx.getSharedPreferences(PREFS, 0).getString(KEY, "{}") ?: "{}")
            root.keys().forEach { k ->
                val arr = root.getJSONArray(k); val l = ArrayList<GeoObs>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONArray(i)
                    l.add(GeoObs(o.getDouble(0), o.getDouble(1), o.getDouble(2), o.getDouble(3), o.getLong(4)))
                }
                out[k] = l
            }
        }
        return out
    }

    private fun save(ctx: Context, m: Map<String, List<GeoObs>>) {
        val root = JSONObject()
        m.forEach { (k, l) ->
            val arr = JSONArray()
            l.forEach { arr.put(JSONArray().put(it.lat).put(it.lon).put(it.distM).put(it.w).put(it.t)) }
            root.put(k, arr)
        }
        ctx.getSharedPreferences(PREFS, 0).edit().putString(KEY, root.toString()).apply()
    }
}
