package com.example.secmon.core

/** v2.7 intuitive layer: one plain-language next step, one mesh health
 *  score, identity tiers. Pure logic, own-device state only. */
data class NextAction(val id: String, val title: String, val detail: String,
                      val button: String, val urgent: Boolean = false)

data class MeshHealth(val score: Int, val label: String, val detail: String,
                      val up: Int, val total: Int)

object IntuitiveLogic {
    /** The single most useful tap right now, in priority order. */
    fun nextAction(scanning: Boolean, bridgeOn: Boolean, verdeLive: Boolean,
                   verdeAdb: Boolean?, tvAdb: Boolean?, proxyDirty: Boolean?,
                   signalCount: Int, strongUnknown: Int): NextAction = when {
        tvAdb == true -> NextAction("fix-tv-adb", "TV debugging is exposed",
            "TV LAN ADB :5555 is open. One tap turns it off and verifies the port closed.",
            "Fix TV debugging OFF", urgent = true)
        verdeAdb == true -> NextAction("fix-verde-adb", "Verde debugging is exposed",
            "Verde LAN ADB :5555 is open. One tap turns it off and verifies the port closed.",
            "Fix verde debugging OFF", urgent = true)
        proxyDirty == true -> NextAction("fix-proxy", "Unknown proxy set",
            "Not recognized as Tailscale. One tap clears it via self-ADB and verifies.",
            "Fix proxy", urgent = true)
        !scanning -> NextAction("start-scan", "Start scanning",
            "BLE, Wi-Fi, cell and LAN signals feed the digest, identity and HUB.",
            "Start scan")
        signalCount == 0 -> NextAction("refresh", "No signals yet",
            "Bluetooth + Location + Wi-Fi ON, then refresh. BLE diagnostics name any blocker.",
            "Refresh scan")
        !bridgeOn -> NextAction("bridge-on", "Bridge is OFF",
            "Bridge connects CORE to Termux tools, HUB and mesh remedies on this phone.",
            "Bridge ON")
        !verdeLive -> NextAction("verde-connect", "Verde not connected",
            "Wake verde (wall USB-C, Termux foreground), then connect LAN then tailnet.",
            "Connect verde")
        strongUnknown > 0 -> NextAction("review-strong", "$strongUnknown strong unknown nearby",
            "Review the digest: approve if yours, investigate if not. Way-in shown per row.",
            "Review digest")
        else -> NextAction("all-good", "All core paths healthy",
            "Scanning, Bridge and verde are up, no exposed debugging. Digest is current.",
            "Open digest")
    }

    /** Mesh health from the five peer paths; exposed ADB caps the score. */
    fun meshHealth(verdeNode: Boolean?, verdeSsh: Boolean?, tvSsh: Boolean?,
                   tvAgent: Boolean?, proxy: Boolean?,
                   verdeAdb: Boolean?, tvAdb: Boolean?): MeshHealth {
        val paths = listOf(verdeNode, verdeSsh, tvSsh, tvAgent, proxy)
        val checked = paths.count { it != null }
        val up = paths.count { it == true }
        if (checked == 0) return MeshHealth(0, "Not checked",
            "Tap Verify mesh to probe verde, TV and proxy paths.", 0, paths.size)
        var score = up * 100 / paths.size
        val exposed = listOf(verdeAdb, tvAdb).count { it == true }
        if (exposed > 0) score = minOf(score, 40)
        val label = when {
            exposed > 0 -> "Exposed — fix debugging"
            score >= 100 -> "Mesh strong"
            score >= 60 -> "Mesh partial"
            score > 0 -> "Mesh weak"
            else -> "Mesh down"
        }
        val detail = "$up/${paths.size} paths up" +
            if (exposed > 0) " · $exposed ADB port(s) exposed on LAN" else " · debugging closed"
        return MeshHealth(score, label, detail, up, paths.size)
    }

    fun identityTier(confidence: Int, manualLocked: Boolean): String = when {
        manualLocked -> "Locked"
        confidence >= 90 -> "Confirmed"
        confidence >= 70 -> "Likely"
        confidence >= 45 -> "Learning"
        else -> "Unknown"
    }
}
