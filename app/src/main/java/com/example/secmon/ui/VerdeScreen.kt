package com.example.secmon.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.example.secmon.core.CompanionAccessibility
import com.example.secmon.core.CompanionClient
import com.example.secmon.core.CompanionService
import com.example.secmon.core.CompanionState
import com.example.secmon.core.CompanionStore
import com.example.secmon.core.VerdeLogic
import org.json.JSONObject

/** CORE Verde: Node + Intrusion, one tab. Samsung-only.
 *  v4.0.20: verde cam removed — DVR is the camera source,
 *  verde is server/node only. Default segment: node. */
@Composable
fun VerdeScreen(state: AppState) {
    val ctx = LocalContext.current
    var seg by remember { mutableStateOf("node") }
    var paste by remember { mutableStateOf("") }
    var confirmAction by remember { mutableStateOf<String?>(null) }
    val vs = state.verdeState
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("VERDE", pillText = vs.phase,
            pillColor = if (vs.phase == "LIVE") Mx.Phosphor else Mx.Amber)
        Text(vs.detail, color = Mx.Dim, fontSize = 12.sp)
        Text("node via Tailscale SSH :8022 tunnel 127.0.0.1:18788 · DVR is camera source · verde server only",
            color = Mx.Cyan, fontSize = 11.sp)
        if (vs.banner.isNotBlank())
            Text(vs.banner, color = Mx.Cyan, fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("node" to "Node", "intrusion" to "Intrusion")
                .forEach { (id, label) -> Chip(label, seg == id) { seg = id } }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(if (state.verdeBusy) "Working…" else "Connect",
                { state.verdeConnect() }, Modifier.weight(1f))
            BigButton("Refresh", { state.verdeRefresh() }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Card(Modifier.fillMaxWidth()) {
            var compCode by remember { mutableStateOf("") }
            var compMsg by remember { mutableStateOf("") }
            Text("TV display companion — no ADB", color = Mx.Phosphor,
                fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("MediaProjection capture + accessibility TV-mouse input, " +
                "loopback only. Paired: " +
                (if (CompanionStore.paired(ctx)) "yes" else "no") +
                " · Accessibility: " +
                (if (CompanionAccessibility.enabled(ctx)) "on" else "OFF") +
                " · Live: " + (if (CompanionState.live) "yes" else "no") +
                ". Termux: tv-display companion-code, type 6 digits once. " +
                "Consent dialog every session (Android-mandated).",
                color = Mx.Dim, fontSize = 12.sp)
            if (compMsg.isNotBlank())
                Text(compMsg, color = Mx.Cyan, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedTextField(
                value = compCode, onValueChange = { compCode = it.take(6) },
                label = { Text("Pair code (6 digits)") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("PAIR", {
                    compMsg = "pairing…"
                    Thread { val r = CompanionClient.pair(ctx, compCode)
                        android.os.Handler(android.os.Looper.getMainLooper())
                            .post { compMsg = r; compCode = "" } }.start()
                }, Modifier.weight(1f))
                BigButton("ACCESSIBILITY", {
                    ctx.startActivity(android.content.Intent(
                        android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("START COMPANION", {
                    compMsg = if (!CompanionStore.paired(ctx))
                        "VERDICT companion PENDING pair first. ERROR: tv-display companion-code"
                    else if (!CompanionAccessibility.enabled(ctx))
                        "VERDICT companion PENDING accessibility OFF. ERROR: tap ACCESSIBILITY, enable CORE companion"
                    else { ctx.startActivity(android.content.Intent(ctx,
                            CompanionActivity::class.java))
                        "VERDICT companion starting — accept screen-share consent. ERROR: none yet" }
                }, Modifier.weight(1f), filled = true)
                BigButton("STOP", { compMsg = CompanionService.stop(ctx) },
                    Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(10.dp))
        if (vs.phase == "NEED TOKEN" || vs.phase == "CONNECT FAILED") {
            Spacer(Modifier.height(10.dp))
            Card(Modifier.fillMaxWidth()) {
                Text("Node token (saved encrypted, never shown again)", color = Mx.Dim, fontSize = 12.sp)
                ActionField("Paste token", paste, { paste = it }, "Connect",
                    { state.verdeConnect(paste.trim()); paste = "" })
            }
        }
        when (seg) {
            "node" -> {
                SectionTitle("Node — check + restart + power")
                Card(Modifier.fillMaxWidth()) {
                    val s = vs.status
                    KV("phase", vs.phase)
                    KV("route", VerdeLogic.routeLabel(vs.base) + " " + vs.base)
                    val ver = s?.optString("version", "?") ?: "?"
                    val up = s?.optLong("uptime_s", -1) ?: -1
                    KV("node", "v$ver · up " +
                        (if (up < 0) "?" else "${up / 3600}h ${(up % 3600) / 60}m"))
                    // data freshness — so you can tell live from a stale snapshot
                    val ageMs = s?.optInt("status_age_ms", -1) ?: -1
                    val stale = s?.optBoolean("status_stale", false) ?: false
                    KV("data", when {
                        s == null -> "— connect + refresh"
                        stale -> "STALE" + (if (ageMs >= 0) " ${ageMs}ms" else "")
                        else -> "live" + (if (ageMs >= 0) " ${ageMs}ms" else "")
                    })
                    // battery — parsed, not raw JSON
                    val bat = s?.optJSONObject("battery")
                    val pct = bat?.optInt("percentage", -1) ?: -1
                    val bSt = bat?.optString("status", "") ?: ""
                    val src = bat?.optString("power_source", "none") ?: "none"
                    val chg = bat?.optBoolean("charging", false) ?: false
                    val tC = bat?.optDouble("temperature", Double.NaN) ?: Double.NaN
                    val bH = bat?.optString("health", "") ?: ""
                    KV("battery", if (bat == null) "?" else buildString {
                        append(if (pct in 0..100) "$pct%" else "n/a")
                        append(" · ")
                        append(if (chg) "charging" + (if (src != "none" && src.isNotBlank()) " ($src)" else "")
                               else "on battery")
                        if (bSt.isNotBlank() && bSt != "UNKNOWN") append(" · $bSt")
                        if (!tC.isNaN()) append(" · ${"%.1f".format(tC)}°C")
                        if (bH.isNotBlank() && bH != "UNKNOWN") append(" · $bH")
                    })
                    // power inference + low/critical
                    val pw = s?.optJSONObject("power")
                    val infer = pw?.optString("inference", "") ?: ""
                    if (infer.isNotBlank()) KV("power", infer + when {
                        pw?.optBoolean("critical", false) == true -> " · CRITICAL"
                        pw?.optBoolean("low", false) == true -> " · LOW"
                        else -> ""
                    })
                    // connection state (LAN gateway + tailnet route + flap count)
                    val conn = s?.optJSONObject("conn")
                    if (conn != null) KV("connection",
                        "lan ${conn.optString("lan_ip", "?")} · gw " +
                        (if (conn.optBoolean("gateway_ok", false)) "ok" else "down") +
                        " · tailnet " + (if (conn.optBoolean("tailnet_ok", false)) "ok" else "down") +
                        " · flaps ${conn.optInt("transitions", 0)}")
                    // host stats (load / mem / disk / cpu temp) — node v2.2+
                    val host = s?.optJSONObject("host")
                    if (host != null) {
                        val load = host.optJSONArray("load")
                        val loadStr = if (load != null && load.length() >= 1)
                            "%.2f".format(load.optDouble(0, 0.0)) else "?"
                        val ct = host.optDouble("cpu_temp_c", Double.NaN)
                        KV("host", "load $loadStr · mem ${host.optInt("mem_used_pct", -1)}% used " +
                            "(${host.optInt("mem_avail_mb", -1)}MB free) · " +
                            "disk ${host.optDouble("disk_free_gb", -1.0)}/${host.optDouble("disk_total_gb", -1.0)}GB free" +
                            (if (!ct.isNaN()) " · cpu ${"%.1f".format(ct)}°C" else ""))
                    }
                    // security quick line
                    val sec = s?.optJSONObject("security")
                    if (sec != null) KV("security",
                        "unacked ${sec.optInt("unacked", 0)} · lockdown " +
                        (if (sec.optBoolean("lockdown", false)) "ON" else "off") +
                        " · intrusion " + (if (sec.optBoolean("intrusion_enabled", true)) "on" else "OFF") +
                        " · tv-adb " + (if (sec.optBoolean("tv_adb_open", false)) "OPEN" else "closed"))
                    // network / activity
                    val wc = s?.optInt("wifi_count", -1) ?: -1
                    if (wc >= 0) KV("network",
                        "wifi $wc · bssids ${s?.optInt("bssids_seen_total", 0)} · motion ${s?.optInt("motion_events", 0)}")
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("CHECK NODE", { state.verdeCheckNode() },
                        Modifier.weight(1f), filled = true)
                    BigButton(if (confirmAction == "restart") "TAP AGAIN: RESTART" else "RESTART NODE", {
                        if (confirmAction == "restart") { confirmAction = null
                            state.verdeRestartNode()
                        } else confirmAction = "restart"
                    }, Modifier.weight(1f), color = Mx.Amber)
                }
                Text("Check = node /health + /status via tunnel. Restart = " +
                    "node restart via Bridge (manual, one pass). " +
                    "Camera source is the DVR, not verde.",
                    color = Mx.Dim, fontSize = 11.sp)
                SectionTitle("Power optimizer")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Optimize power", { state.verdeCommand("POWER OPTIMIZE",
                        "/power/optimize", "{}", tokenHeader = true) }, Modifier.weight(1f))
                    BigButton("Rollback", { state.verdeCommand("POWER ROLLBACK",
                        "/power/rollback", "{}", tokenHeader = true) }, Modifier.weight(1f))
                }
            }
            else -> {
                SectionTitle("Intrusion Center")
                val ev = vs.events
                Card(Modifier.fillMaxWidth()) {
                    KV("unacked", ev?.optInt("unacked", -1)?.toString() ?: "?")
                    KV("intrusion alerts", ev?.optBoolean("intrusion_enabled", true)?.toString() ?: "?")
                    KV("lockdown", ev?.optBoolean("lockdown", false)?.toString() ?: "?")
                    val arr = ev?.optJSONArray("events")
                    if (arr == null || arr.length() == 0)
                        Text("No events loaded — Connect + Refresh.", color = Mx.Dim, fontSize = 12.sp)
                    else for (i in maxOf(0, arr.length() - 12) until arr.length()) {
                        val e = arr.optJSONObject(i) ?: continue
                        Text("${e.optString("severity", "?").uppercase()} · ${e.optString("kind", "?")} · " +
                            "${e.optString("ip", "")} ${e.optString("detail", "").take(90)}" +
                            if (e.optBoolean("acked")) " ✓" else "",
                            color = if (e.optString("severity") == "critical") Mx.Bad else Mx.Text,
                            fontSize = 11.sp, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("Ack all", { state.verdeCommand("ACK ALL", "/security/ack",
                        JSONObject().put("id", "all").toString()) }, Modifier.weight(1f))
                    BigButton("Intrusion ON/OFF", {
                        val on = !(ev?.optBoolean("intrusion_enabled", true) ?: true)
                        state.verdeCommand("INTRUSION ${if (on) "ON" else "OFF"}",
                            "/security/intrusion", JSONObject().put("on", on).toString(),
                            tokenHeader = true)
                    }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                BigButton(if (confirmAction == "lockdown") "TAP AGAIN TO CONFIRM LOCKDOWN TOGGLE"
                    else "LOCKDOWN toggle", {
                    if (confirmAction == "lockdown") { confirmAction = null
                        val on = !(ev?.optBoolean("lockdown", false) ?: false)
                        state.verdeCommand("LOCKDOWN ${if (on) "ON" else "OFF"}",
                            "/security/lockdown", JSONObject().put("on", on).toString(),
                            tokenHeader = true)
                    } else confirmAction = "lockdown"
                }, Modifier.fillMaxWidth(), color = Mx.Bad)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
