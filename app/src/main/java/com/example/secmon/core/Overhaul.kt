package com.example.secmon.core

/** CORE v2.6 safe overhaul: one dedupe/efficiency core shared by every
 *  facet (Scan, Digest, Identity, HUB fusion, mesh). Own devices only;
 *  no new attack surface — same probes, fewer duplicates, less work. */
object OverhaulLogic {
    /** Dedupe by source+id (cross-source same id is a different sensor
     *  view and is kept for fusion). Strongest RSSI wins, then latest. */
    fun dedupe(signals: List<Signal>): List<Signal> {
        val best = LinkedHashMap<String, Signal>()
        for (s in signals) {
            val k = s.source.name + "|" + s.id
            val old = best[k]
            if (old == null || (s.rssi ?: -999) > (old.rssi ?: -999) ||
                ((s.rssi ?: -999) == (old.rssi ?: -999) && s.lastSeen > old.lastSeen))
                best[k] = s
        }
        return best.values.sortedByDescending { it.rssi ?: -999 }
    }

    /** Publish only on material change: new/removed ids, label/detail/
     *  approved flips, or RSSI move >= delta dB. Kills recompose storms
     *  from 1.5s live ticks while meters still move on real change. */
    fun materiallyChanged(old: List<Signal>, new: List<Signal>, rssiDelta: Int = 2): Boolean {
        if (old.size != new.size) return true
        val byKey = old.associateBy { it.source.name + "|" + it.id }
        return new.any { s ->
            val o = byKey[s.source.name + "|" + s.id] ?: return true
            o.label != s.label || o.detail != s.detail || o.approved != s.approved ||
                kotlin.math.abs((o.rssi ?: -999) - (s.rssi ?: -999)) >= rssiDelta
        }
    }

    /** Mesh probes: own Samsung/TV/verde only, run in parallel by caller.
     *  One list = one truth for Exec, Home and remedy verify (dedupe). */
    // v3.9.7 tailnet-only control probes: no LAN fallback route.
    // (LAN ADB exposure is a scan finding, not a control target.)
    val MESH_TARGETS = listOf(
        "127.0.0.1" to Ports.NODE_TUNNEL, // node tunnel local end ONLY
        "127.0.0.1" to Ports.BRIDGE,     // Samsung Bridge loopback
        "127.0.0.1" to Ports.RECEIVER,   // Samsung receiver loopback
        "127.0.0.1" to Ports.PROXY,      // Samsung proxy loopback
        "100.86.112.88" to Ports.VERDE_SSH, // verde SSH tailnet
        "100.86.112.88" to Ports.VERDE_WEB, // verde web tailnet
        "100.80.21.46" to Ports.TV_SSH,  // TV Termux sshd tailnet
        "100.80.21.46" to Ports.TV_SSHD, // TV SimpleSSHD tailnet
    )

    /** WAN IP changes rarely: cache 5 min instead of an HTTPS call on
     *  every mesh check. */
    fun wanCacheFresh(fetchedAt: Long, now: Long): Boolean =
        fetchedAt > 0 && now - fetchedAt < 300_000
}
