package com.example.secmon.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.Geo
import com.example.secmon.core.Source
import kotlin.math.cos
import kotlin.math.sin

/** Traditional network discovery / defence. Abstract topology only — no geography here. */
@Composable
fun NetworkScreen(state: AppState) {
    var filter by remember { mutableStateOf<Source?>(null) }
    val shown = state.signals.filter { filter == null || it.source == filter }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Network", color = Mx.Phosphor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("discovery · pentest & defence · abstract topology", color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Card(Modifier.fillMaxWidth().height(220.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(Mx.Phosphor, 10f, c)
                listOf(0.33f, 0.66f, 1f).forEach { f ->
                    drawCircle(Mx.Line, size.minDimension / 2 * f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                }
                shown.take(60).forEach { s ->
                    val ang = Math.toRadians(Geo.spreadAngle(s.id))
                    val r = (s.estRangeM / 150.0).coerceIn(0.08, 1.0).toFloat() * size.minDimension / 2
                    val p = Offset(c.x + (r * cos(ang)).toFloat(), c.y + (r * sin(ang)).toFloat())
                    drawLine(Mx.Line, c, p, 1f)
                    drawCircle(if (s.approved) Mx.Phosphor else Mx.Amber, 6f, p)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("All", filter == null) { filter = null }
            Source.values().forEach { src -> Chip(src.name, filter == src) { filter = src } }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Rescan", { state.refresh() }, Modifier.weight(1f))
            BigButton("Approve all shown", { shown.forEach { state.approve(it.id) } }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        BigButton("▶ Pentest this network (own LAN)", { state.panel = "pentest" }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Identify mine", { state.refresh(); state.identifyMine() }, Modifier.weight(1f))
            BigButton("Approve mine all", { state.approveMine(null) }, Modifier.weight(1f))
        }
        Text("Approved/mine (${state.approved.count} keys): hidden from OSINT Map + Home attention, still shown here + in Pentest.",
            color = Mx.Dim, fontSize = 11.sp)
        if (state.mineCandidates.isNotEmpty()) {
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("My network / extenders / LAN — tap Approve per item or Approve mine all",
                    color = Mx.Phosphor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                state.mineCandidates.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            SelectableText("[${c.kind}] ${c.label}", Mx.Text, 13.sp)
                            SelectableText(c.detail, Mx.Dim, 11.sp)
                        }
                        Chip("Approve", false) {
                            state.approved = state.approved + c.approval
                            state.store.approved = state.approved; state.refresh()
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) Text("Nothing discovered yet. Start scanning on Home, then Rescan.", color = Mx.Dim, fontSize = 13.sp)
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { s ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            SelectableText(s.label, Mx.Text, 15.sp)
                            SelectableText("${s.source} · ${s.detail}", Mx.Dim, 11.sp)
                            CopyChip("Copy", "${s.label} · ${s.source} · ${s.detail}")
                            Text("rssi ${s.rssi ?: "?"} · ~${s.estRangeM.toInt()} m · ${if (s.approved) "Approved/mine" else "unapproved"}",
                                color = if (s.approved) Mx.Phosphor else Mx.Amber, fontSize = 11.sp)
                        }
                        if (s.approved) Chip("Unapprove", true) { state.unapprove(s.id) }
                        else Chip("Approve", false) { state.approve(s.id) }
                    }
                }
            }
        }
    }
}
