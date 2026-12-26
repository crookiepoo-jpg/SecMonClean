package com.example.secmon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.HostId

/** v4.1.31 The ONE app-wide color system for sources (IPs / signals /
 *  addresses). Every screen colors a source by its HostId category, so the
 *  same who/what is the same color everywhere: green = your device, cyan =
 *  tailnet, blue = infra/capture, violet = LAN device, magenta = discovery,
 *  amber = internet, grey = unknown. Reserve red (Mx.Bad) for threats. */
object SrcPalette {
    fun color(cat: String): Color = when (cat) {
        "MINE" -> Mx.Phosphor
        "TAILNET" -> Mx.Cyan
        "INFRA" -> Mx.Blue
        "LAN" -> Mx.Violet
        "DISCOVERY" -> Mx.Magenta
        "EXTERNAL" -> Mx.Amber
        else -> Mx.Dim
    }
    fun colorForIp(ip: String): Color = color(HostId.cat(ip))
    val LEGEND: List<Pair<String, String>> = listOf(
        "MINE" to "Yours", "TAILNET" to "Tailnet",
        "INFRA" to "Infra/gateway", "LAN" to "Local/nearby",
        "DISCOVERY" to "Discovery", "EXTERNAL" to "Internet/outside",
        "UNKNOWN" to "Unknown")
}

/** Canonical category for ANY signal (RF or network), so BLE/WiFi/Cell and
 *  IP hosts share the one color system. Approved = yours; LAN hosts resolve
 *  through HostId (mesh/gateway/unknown); unidentified RF reads as a nearby
 *  local device until examined. */
fun sigCat(s: com.example.secmon.core.Signal): String {
    if (s.approved) return "MINE"
    return when (s.source) {
        com.example.secmon.core.Source.TAILSCALE -> "TAILNET"
        com.example.secmon.core.Source.VERDE, com.example.secmon.core.Source.TV -> "MINE"
        com.example.secmon.core.Source.MDNS, com.example.secmon.core.Source.SSDP -> "DISCOVERY"
        com.example.secmon.core.Source.LAN -> HostId.cat(s.label)
        com.example.secmon.core.Source.WIFI, com.example.secmon.core.Source.BLE,
        com.example.secmon.core.Source.CELL -> "LAN"
    }
}
fun sigColor(s: com.example.secmon.core.Signal): Color = SrcPalette.color(sigCat(s))

/** Short who/what line for a signal, consistent with its category color. */
fun sigWho(s: com.example.secmon.core.Signal): String {
    if (s.source == com.example.secmon.core.Source.LAN) {
        val l = HostId.label(s.label)
        if (l.cat == "MINE" || l.cat == "INFRA") return "${l.name} · ${l.kind}"
        val dev = s.fields.firstOrNull { it.first == "device" }?.second
        return dev ?: "${l.name} · ${l.kind}"
    }
    return when {
        s.approved -> "yours · ${s.source}"
        s.source == com.example.secmon.core.Source.TAILSCALE -> "tailnet host"
        s.source == com.example.secmon.core.Source.VERDE -> "verde node"
        s.source == com.example.secmon.core.Source.TV -> "TV node"
        s.source == com.example.secmon.core.Source.MDNS -> "mDNS service advertiser"
        s.source == com.example.secmon.core.Source.SSDP -> "SSDP / UPnP advertiser"
        s.source == com.example.secmon.core.Source.BLE -> "unidentified BLE device nearby"
        s.source == com.example.secmon.core.Source.WIFI -> "unidentified Wi-Fi AP / device nearby"
        s.source == com.example.secmon.core.Source.CELL -> "cell tower / modem"
        else -> "unidentified"
    }
}

/** Colored dot + "name · kind" tag for one source IP. Reusable everywhere. */
@Composable
fun SourceChip(ip: String, modifier: Modifier = Modifier) {
    val l = HostId.label(ip)
    val c = SrcPalette.color(l.cat)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(c))
        Spacer(Modifier.width(6.dp))
        Text("${l.name} · ${l.kind}", color = c, fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold)
    }
}

/** App-wide legend so the color code is self-documenting. Horizontally
 *  scrollable so it never overflows on a narrow screen. */
@Composable
fun SourceLegend(modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically) {
        SrcPalette.LEGEND.forEach { (cat, label) ->
            Row(Modifier.padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp))
                    .background(SrcPalette.color(cat)))
                Spacer(Modifier.width(4.dp))
                Text(label, color = Mx.Dim, fontSize = 10.sp)
            }
        }
    }
}
