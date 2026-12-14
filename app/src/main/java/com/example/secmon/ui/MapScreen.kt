package com.example.secmon.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.LocationManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.secmon.core.Geo
import com.example.secmon.core.LayoutLogic
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import kotlin.math.*

/**
 * OSINT street map. Hybrid default (Esri satellite + reference labels), range pills,
 * signals plotted immediately while stationary on estimated range rings, edge markers
 * beyond radius, floating readout widget that never displaces the map.
 */
@Composable
fun MapScreen(state: AppState) {
    val ctx = LocalContext.current
    var rangeM by remember { mutableStateOf(state.store.mapRangeM) }
    var base by remember { mutableStateOf(state.store.mapBase) }
    var widgetWide by remember { mutableStateOf(state.store.widgetWide) }
    var widgetDx by remember { mutableStateOf(state.store.widgetDx) }
    var widgetDy by remember { mutableStateOf(state.store.widgetDy) }
    val haptic = LocalHapticFeedback.current
    val loc = remember { lastLocation(ctx) }
    val zoom = when { rangeM <= 40 -> 19; rangeM <= 90 -> 18; rangeM <= 200 -> 17; rangeM <= 400 -> 16; else -> 15 }
    var tiles by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    var showMine by remember { mutableStateOf(false) }
    // Approved/mine hidden from OSINT Map by default (still in Pentest + Network/LAN)
    val mapSignals = if (showMine) state.signals else state.signals.filter { !it.approved }
    val hiddenMine = state.signals.size - mapSignals.size

    LaunchedEffect(loc, zoom, base) {
        if (loc != null) tiles = withContext(Dispatchers.IO) { fetchTiles(loc.first, loc.second, zoom, base) }
    }

    Box(Modifier.fillMaxSize().background(Mx.Bg)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Mx.Panel)
            val c = Offset(size.width / 2, size.height / 2)
            if (loc != null) {
                val tilePx = 256f * (size.width / 768f).coerceAtLeast(1f)
                for (dy in -1..1) for (dx in -1..1) {
                    tiles["$dx,$dy"]?.let { bmp ->
                        drawImage(bmp, dstOffset = IntOffset((c.x + dx * tilePx - tilePx / 2).toInt(), (c.y + dy * tilePx - tilePx / 2).toInt()),
                            dstSize = IntSize(tilePx.toInt(), tilePx.toInt()))
                    }
                }
            }
            // range rings
            listOf(0.33f, 0.66f, 1f).forEach { f ->
                drawCircle(Mx.Phosphor.copy(alpha = 0.35f), size.minDimension / 2 * f, c,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
            }
            drawCircle(Mx.Blue, 9f, c) // you
            mapSignals.forEach { s ->
                val ang = Math.toRadians(Geo.spreadAngle(s.id))
                val frac = (s.estRangeM / rangeM).coerceIn(0.05, 1.0)
                val r = (frac * size.minDimension / 2).toFloat()
                val p = Offset(c.x + (r * cos(ang)).toFloat(), c.y + (r * sin(ang)).toFloat())
                drawCircle(if (s.approved) Mx.Phosphor else Mx.Amber, if (s.estRangeM > rangeM) 5f else 7f, p)
            }
        }
        Column(Modifier.align(Alignment.TopStart).padding(12.dp)) {
            Text("OSINT Map", color = Mx.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            SelectableText(if (loc == null) "no location fix — grant location, signals still plotted by range"
                 else "MGRS~ ${Geo.mgrsApprox(loc.first, loc.second)} · ${mapSignals.size} signals" +
                    if (hiddenMine > 0) " · $hiddenMine approved/mine hidden" else "",
                Mx.Dim, 11.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30 to "100ft", 80 to "1 blk", 160 to "2 blk", 320 to "3+ blk").forEach { (m, label) ->
                    Chip(label, rangeM == m) { rangeM = m; state.store.mapRangeM = m }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(if (showMine) "Hide mine" else "Show mine", showMine) { showMine = !showMine }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("hybrid" to "Hybrid", "satellite" to "Satellite", "streets" to "Streets").forEach { (b, label) ->
                    Chip(label, base == b) { base = b; state.store.mapBase = b }
                }
            }
        }
        // Floating readout widget: drag the ⠿ header to move; readout text is
        // selectable/copyable. Map stays full-screen.
        Box(Modifier.align(Alignment.BottomStart).offset(x = widgetDx.dp, y = widgetDy.dp).padding(12.dp)
            .width(if (widgetWide) 320.dp else 210.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        onDragEnd = {
                            val (cx, cy) = LayoutLogic.clampWidget(widgetDx, widgetDy)
                            widgetDx = LayoutLogic.snap(cx, listOf(0f, 90f, 180f))
                            widgetDy = LayoutLogic.snap(cy, listOf(0f, -140f, -280f, -400f))
                            state.store.widgetDx = widgetDx; state.store.widgetDy = widgetDy
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                    ) { _, drag ->
                        val (cx, cy) = LayoutLogic.clampWidget(widgetDx + drag.x / 3, widgetDy + drag.y / 3)
                        widgetDx = cx; widgetDy = cy
                    }
                }, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("⠿ Readout", color = Mx.Phosphor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip(if (widgetWide) "Narrow" else "Wide", false) {
                            widgetWide = !widgetWide; state.store.widgetWide = widgetWide
                        }
                        Chip("Snap home", false) {
                            widgetDx = 0f; widgetDy = 0f
                            state.store.widgetDx = 0f; state.store.widgetDy = 0f
                        }
                    }
                }
                val readoutText = buildString {
                    append("range ${rangeM}m · base $base · zoom $zoom")
                    mapSignals.take(if (widgetWide) 8 else 4).forEach { s ->
                        append("\n${s.source} ${s.label} ~${s.estRangeM.toInt()}m ${Geo.bearingLabel(Geo.spreadAngle(s.id))}?")
                    }
                }
                SelectableText(readoutText, Mx.Text, 11.sp)
                CopyChip("Copy readout", readoutText)
                Text("Drag ⠿ header to move · long-press text to highlight/copy. Direction unknown — ring is range estimate.",
                    color = Mx.Dim, fontSize = 10.sp)
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun lastLocation(ctx: Context): Pair<Double, Double>? {
    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
    for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
        runCatching { lm.getLastKnownLocation(p) }.getOrNull()?.let { return it.latitude to it.longitude }
    }
    return null
}

private fun fetchTiles(lat: Double, lon: Double, zoom: Int, base: String): Map<String, ImageBitmap> {
    val n = 2.0.pow(zoom)
    val xt = ((lon + 180) / 360 * n).toInt()
    val yt = ((1 - ln(tan(Math.toRadians(lat)) + 1 / cos(Math.toRadians(lat))) / PI) / 2 * n).toInt()
    val layers = when (base) {
        "streets" -> listOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile")
        "satellite" -> listOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile")
        else -> listOf(
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile",
            "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile")
    }
    val out = mutableMapOf<String, ImageBitmap>()
    for (dy in -1..1) for (dx in -1..1) {
        var bmp: android.graphics.Bitmap? = null
        for (layer in layers) {
            runCatching {
                val bytes = URL("$layer/$zoom/${yt + dy}/${xt + dx}").openStream().readBytes()
                val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                bmp = if (bmp == null) b else android.graphics.Bitmap.createBitmap(bmp!!).also { canvasBmp ->
                    android.graphics.Canvas(canvasBmp).drawBitmap(b, 0f, 0f, null)
                }
            }
        }
        bmp?.let { out["$dx,$dy"] = it.asImageBitmap() }
    }
    return out
}
