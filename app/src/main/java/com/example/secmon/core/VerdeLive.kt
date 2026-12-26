package com.example.secmon.core

/** Verde Live (v3.3.0): live home connections + positioning summary.
 *  Same engine as Termux verde-live/live/verde-optimize; CORE card is
 *  the glanceable view, Termux loop is the 2s dashboard. Range
 *  rings/RSSI only, no fake bearings; LAN hosts counted, not plotted. */
data class LiveDevice(val id: String, val name: String, val lan: String,
                      val tail: String, val ports: List<Pair<String, Int>>)

object VerdeLiveLogic {
    val DEVICES = listOf(
        LiveDevice("samsung", "Samsung A42", "192.168.4.28", "100.68.211.98",
            listOf("proxy" to Ports.PROXY, "bridge" to Ports.BRIDGE)),
        LiveDevice("verde", "verde", "192.168.4.26", "100.86.112.88",
            listOf("ssh" to Ports.VERDE_SSH, "node-ssh" to Ports.NODE_TUNNEL)),
        LiveDevice("tv", "BeyondTV5 TV", "192.168.4.23", "100.80.21.46",
            listOf("ssh" to Ports.TV_SSH, "sshd" to Ports.TV_SSHD)),
    )
    /** Nice to have: shown when off, never a fault. Everything else in
     *  DEVICES is required. The ONE health rule for every screen. */
    val OPTIONAL = setOf("samsung:" + Ports.PROXY, "tv:" + Ports.TV_SSH)
    const val HELPER_DOWN = "Termux helper not connected"
    private fun key(d: LiveDevice, p: Pair<String, Int>) = d.id + ":" + p.second
    private fun missing(d: LiveDevice, open: Map<String, Boolean>) =
        d.ports.filter { key(d, it) !in OPTIONAL && open[key(d, it)] != true }
    fun verdict(d: LiveDevice, open: Map<String, Boolean>): String = when {
        missing(d, open).isEmpty() -> "OK"
        d.ports.any { open[key(d, it)] == true } -> "WARN"
        else -> "DOWN"
    }
    fun states(d: LiveDevice, open: Map<String, Boolean>): List<String> = d.ports.map {
        it.first + ":" + it.second + when {
            open[key(d, it)] == true -> "✓"
            key(d, it) in OPTIONAL -> " off (optional)"
            else -> "✗" } }
    fun okCount(open: Map<String, Boolean>): Int = DEVICES.count { verdict(it, open) == "OK" }
    /** Required services that did not answer, as Mesh Security findings. */
    fun findings(id: String, open: Map<String, Boolean>): List<GuardFinding> =
        DEVICES.filter { it.id == id }.flatMap { d -> missing(d, open).map { (label, port) ->
            if (port == Ports.BRIDGE) GuardFinding("WARN", HELPER_DOWN,
                "Tap Connect, or run in Termux: " + HelperLogic.HELPER_CMD)
            else GuardFinding("WARN", "$label :$port unreachable",
                "Repair restarts the node; on the TV open SimpleSSHD") } }
    fun ring(rssi: Int?): String = when {
        rssi == null -> "ring ?"
        rssi >= -50 -> "ring near"
        rssi >= -65 -> "ring mid"
        rssi >= -80 -> "ring far"
        else -> "ring edge"
    }
    /** open: "deviceId:port" -> true. Returns digest lines. */
    fun digest(open: Map<String, Boolean>, rssi: Int?, position: String): List<String> {
        val lines = mutableListOf<String>()
        DEVICES.forEach { d ->
            lines += verdict(d, open) + " " + d.name + " tailnet " + d.tail +
                "  " + states(d, open).joinToString(" ")
        }
        lines += "Position: " + position + " · Wi-Fi " + ring(rssi) +
            " · LAN hosts counted, not plotted"
        return lines
    }
    fun summary(open: Map<String, Boolean>): String {
        if (open.isEmpty()) return "LIVE not probed yet — tap Scan"
        val bad = DEVICES.filter { verdict(it, open) != "OK" }
        return if (bad.isEmpty()) "LIVE all ${DEVICES.size} devices OK"
        else "LIVE ${DEVICES.size - bad.size}/${DEVICES.size} OK · " +
            bad.joinToString(" · ") { it.name + " " +
                if (verdict(it, open) == "DOWN") "DOWN" else "needs repair" }
    }
    fun issues(open: Map<String, Boolean>): List<String> =
        DEVICES.flatMap { d ->
            missing(d, open).map {
                "WARN " + d.name + " " + it.first + " :" + it.second +
                    " unreachable fix: core tailscale / core repair (manual)" } }
    const val PENDING_LIVE =
        "PENDING verde-live not installed — download verde-live-v1.0.0.zip, " +
        "unzip to ~/downloads, run install.sh (places ~/bin/live direct), retry"
}
