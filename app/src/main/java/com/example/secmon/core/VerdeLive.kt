package com.example.secmon.core

/** Verde Live (v2.16.0): live home connections + positioning summary.
 *  Same engine as Termux verde-live/live/verde-optimize; CORE card is
 *  the glanceable view, Termux loop is the 2s dashboard. Range
 *  rings/RSSI only, no fake bearings; LAN hosts counted, not plotted. */
data class LiveDevice(val id: String, val name: String, val lan: String,
                      val tail: String, val ports: List<Pair<String, Int>>)

object VerdeLiveLogic {
    val DEVICES = listOf(
        LiveDevice("samsung", "Samsung A42", "192.168.4.28", "100.68.211.98",
            listOf("receiver" to 8787, "mesh-proxy" to 15557, "bridge" to 47821)),
        LiveDevice("verde", "verde", "192.168.4.26", "100.86.112.88",
            listOf("sshd" to 8022, "web" to 8080, "node" to 8788)),
        LiveDevice("tv", "BeyondTV5 TV", "192.168.4.23", "100.80.21.46",
            listOf("SimpleSSHD" to 2222, "sshd" to 8022)),
    )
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
            val states = d.ports.map { (label, port) ->
                label + ":" + port + if (open[d.id + ":" + port] == true) "✓" else "✗" }
            val up = d.ports.count { open[d.id + ":" + it.second] == true }
            val verdict = when {
                up == d.ports.size -> "OK"
                up > 0 -> "WARN"
                else -> "DOWN"
            }
            lines += verdict + " " + d.name + " " + d.lan + " · " + d.tail +
                "  " + states.joinToString(" ")
        }
        lines += "Position: " + position + " · Wi-Fi " + ring(rssi) +
            " · LAN hosts counted, not plotted"
        return lines
    }
    fun summary(open: Map<String, Boolean>): String {
        if (open.isEmpty()) return "LIVE not probed yet — tap LIVE"
        val down = DEVICES.count { d ->
            d.ports.none { open[d.id + ":" + it.second] == true } }
        return if (down == 0) "LIVE all 3 devices answering"
        else "LIVE $down device(s) DOWN — tap LIVE / verde-optimize"
    }
    fun issues(open: Map<String, Boolean>): List<String> =
        DEVICES.flatMap { d ->
            d.ports.filter { open[d.id + ":" + it.second] != true }.map {
                "WARN " + d.name + " " + it.first + " :" + it.second +
                    " unreachable fix: verde-optimize / mesh-guard contain" } }
    const val PENDING_LIVE =
        "PENDING verde-live not installed — download verde-live-v1.0.0.zip, " +
        "unzip to ~/downloads, run install.sh (places ~/bin/live direct), retry"
}
