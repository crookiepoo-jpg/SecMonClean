package com.example.secmon.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** v4.1.47 Persistent record of unknown-device sightings over time, so a device
 *  that keeps showing up (and across locations) can be told from a passer-by.
 *  Keyed by MAC/BSSID. Local prefs only; pruned to 48h / 400 devices. */
object SightingStore {
    private const val PREFS = "sightings"
    private const val KEY = "v1"
    private const val MAX_AGE = 48L * 3600 * 1000
    private const val CAP = 400

    data class Sighting(var first: Long, var last: Long, var count: Int,
                        var maxRssi: Int, val places: MutableSet<String>)

    fun record(ctx: Context, addr: String, rssi: Int, place: String, now: Long) {
        if (addr.isBlank()) return
        val m = load(ctx)
        val s = m[addr] ?: Sighting(now, now, 0, -200, mutableSetOf()).also { m[addr] = it }
        s.last = now; s.count++
        if (rssi > s.maxRssi) s.maxRssi = rssi
        if (place.isNotBlank()) s.places.add(place)
        prune(m, now)
        save(ctx, m)
    }

    fun all(ctx: Context): Map<String, Sighting> = load(ctx)
    fun clear(ctx: Context) = ctx.getSharedPreferences(PREFS, 0).edit().remove(KEY).apply()

    private fun prune(m: MutableMap<String, Sighting>, now: Long) {
        val it = m.entries.iterator()
        while (it.hasNext()) if (now - it.next().value.last > MAX_AGE) it.remove()
        if (m.size > CAP)
            m.entries.sortedBy { it.value.last }.take(m.size - CAP).forEach { m.remove(it.key) }
    }

    private fun load(ctx: Context): MutableMap<String, Sighting> {
        val out = HashMap<String, Sighting>()
        runCatching {
            val root = JSONObject(ctx.getSharedPreferences(PREFS, 0).getString(KEY, "{}") ?: "{}")
            root.keys().forEach { k ->
                val o = root.getJSONObject(k)
                val places = mutableSetOf<String>()
                o.optJSONArray("p")?.let { for (i in 0 until it.length()) places.add(it.getString(i)) }
                out[k] = Sighting(o.optLong("f"), o.optLong("l"), o.optInt("c"), o.optInt("r", -200), places)
            }
        }
        return out
    }

    private fun save(ctx: Context, m: Map<String, Sighting>) {
        val root = JSONObject()
        m.forEach { (k, v) ->
            root.put(k, JSONObject().put("f", v.first).put("l", v.last).put("c", v.count)
                .put("r", v.maxRssi).put("p", JSONArray(v.places.toList())))
        }
        ctx.getSharedPreferences(PREFS, 0).edit().putString(KEY, root.toString()).apply()
    }
}
