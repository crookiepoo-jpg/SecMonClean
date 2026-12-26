package com.example.secmon.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.location.LocationManager
import android.os.Environment
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.secmon.core.Geo
import com.example.secmon.core.HostId
import com.example.secmon.core.MapLogic
import com.example.secmon.core.OsintLogic
import com.example.secmon.core.Signal
import com.example.secmon.core.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.hypot

/**
 * OSINT map v3.7.1 — real functionality, honest rings.
 * Tap a ring/badge = cluster detail, tap a row = signal case (identity
 * confidence, timeline, case notes, export, investigate actions).
 * Pinch zoom + drag pan + double-tap zoom + +/-/reset buttons.
 * Layer toggles WiFi/BLE/Cell/LAN (LAN counted + listed, never plotted).
 * Refresh actually scans (starts scanning if off) with status feedback.
 * RF = range RINGS only, direction unknown — no fake bearings, ever.
 * Approved/mine hidden here only (Show mine in gear).
 * Scan-tab CoreStyle design system throughout.
 */
private object TileCache {
    private val mem = LruCache<String, Bitmap>(96)
    fun get(key: String): Bitmap? = mem.get(key)
    fun put(key: String, bmp: Bitmap) { mem.put(key, bmp) }
}

private fun sourceColor(source: Source) = when (source) {
    Source.BLE -> Mx.Cyan; Source.WIFI -> Mx.Blue; Source.CELL -> Mx.Amber
    else -> Mx.Amber
}

@Composable
private fun MiniChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(50))
        .background(if (selected) CoreStyle.Accent else Mx.Panel.copy(alpha = 0.92f))
        .border(1.dp, if (selected) CoreStyle.AccentHi else Mx.Line, RoundedCornerShape(50))
        .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(text, color = CoreStyle.BodyColor, fontSize = CoreStyle.Subtitle)
    }
}

@Composable
fun MapScreen(state: AppState) {
    val ctx = LocalContext.current
    var rangeM by remember { mutableStateOf(MapLogic.safeRange(state.store.mapRangeM)) }
    var base by remember { mutableStateOf(MapLogic.safeBase(state.store.mapBase)) }
    var showMine by remember { mutableStateOf(state.store.mapShowMine) }
    var showWifi by remember { mutableStateOf(state.store.mapLayerWifi) }
    var showBle by remember { mutableStateOf(state.store.mapLayerBle) }
    var showCell by remember { mutableStateOf(state.store.mapLayerCell) }
    var showLan by remember { mutableStateOf(state.store.mapLayerLan) }
    var controlsOpen by remember { mutableStateOf(false) }
    var readoutOpen by remember { mutableStateOf(false) }
    var loc by remember { mutableStateOf(lastLocation(ctx)) }
    val zoom = MapLogic.zoomForRange(rangeM)
    var tiles by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    var tileFailed by remember { mutableStateOf(false) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var scale by remember { mutableStateOf(1f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var selCluster by remember { mutableStateOf<Pair<Source, Int>?>(null) }
    var selSignalId by remember { mutableStateOf<String?>(null) }
    var watchId by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Tap a ring/badge · pinch/drag · double-tap zoom") }
    var refreshing by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableStateOf(0) }
    // learning positioning: signal.id -> triangulated fix (refines every pass)
    var fixes by remember { mutableStateOf<Map<String, com.example.secmon.core.GeoFix>>(emptyMap()) }

    val mapSignals by remember(state.signals, showMine) {
        derivedStateOf { if (showMine) state.signals else state.signals.filter { !it.approved } }
    }
    val hiddenMine = state.signals.size - mapSignals.size
    val visibleRf = remember(mapSignals, showWifi, showBle, showCell) {
        MapLogic.visibleRf(mapSignals, showWifi, showBle, showCell) }
    val clusters = remember(visibleRf, rangeM) { MapLogic.ringClusters(visibleRf, rangeM) }
    val rfCount = visibleRf.size
    val lanSignals = remember(mapSignals) { MapLogic.lanSignals(mapSignals) }
    val lanCount = lanSignals.size
    val nearest = remember(visibleRf) { MapLogic.nearest(visibleRf, 5) }
    val selSignal = state.signals.firstOrNull { it.id == selSignalId }
    val selRing = clusters.firstOrNull { it.source == selCluster?.first && it.band == selCluster?.second }
    val watched = state.signals.firstOrNull { it.id == watchId }
    val selKey = selSignal?.let { OsintLogic.caseKey(it) } ?: ""
    var noteText by remember(selKey) {
        mutableStateOf(if (selKey.isBlank()) "" else state.store.caseNote(selKey)) }
    var labelText by remember(selKey) {
        mutableStateOf(selSignal?.let {
            OsintLogic.identityFor(it, state.identities).label } ?: "") }

    fun doRefresh(why: String) {
        refreshing = true
        status = "Scanning WiFi/BLE/Cell/LAN… ($why)"
        if (!state.scanning) state.updateScanning(true) else state.refresh()
        loc = lastLocation(ctx) ?: loc
        refreshTick++
    }
    LaunchedEffect(refreshTick) {
        if (refreshTick == 0) return@LaunchedEffect
        delay(2500)
        refreshing = false
        val rf = MapLogic.rfSignals(state.signals).size
        val lan = MapLogic.nonRfCount(state.signals)
        status = "Scan updated: $rf RF · $lan LAN counted (not plotted)" +
            if (tileFailed) " · tiles FAILED (rings still live)" else ""
        // ---- learning geospatial positioning: record this pass, refine fixes ----
        val lf = loc
        if (lf != null) {
            withContext(Dispatchers.IO) {
                visibleRf.forEach { s ->
                    val d = s.estRangeM
                    val rssi = s.rssi
                    if (rssi != null && d.isFinite() && d in 1.0..350.0) {
                        val w = when {
                            rssi >= -50 -> 4.0; rssi >= -65 -> 3.0
                            rssi >= -75 -> 2.0; rssi >= -85 -> 1.0; else -> 0.5
                        }
                        com.example.secmon.core.GeoMemory.record(
                            ctx, OsintLogic.caseKey(s), lf.first, lf.second, d, w)
                    }
                }
                val fx = HashMap<String, com.example.secmon.core.GeoFix>()
                visibleRf.forEach { s ->
                    com.example.secmon.core.GeoMemory.fix(ctx, OsintLogic.caseKey(s))
                        ?.let { fx[s.id] = it } }
                withContext(Dispatchers.Main) { fixes = fx }
            }
        }
        state.autoCopyIssues("osint-map", "refresh", listOf(
            status, "range ${rangeM}m base $base zoom $zoom · ${fixes.size} triangulated",
            "nearest " + (MapLogic.nearest(MapLogic.rfSignals(state.signals), 1)
                .firstOrNull()?.let { MapLogic.signalLine(it) } ?: "none"),
            "positioned via multilateration; others range-only"))
    }
    LaunchedEffect(loc, zoom, base) {
        val l = loc ?: return@LaunchedEffect
        val (fetched, _, failed) = try {
            withContext(Dispatchers.IO) { fetchTiles(ctx, l.first, l.second, zoom, base) }
        } catch (e: CancellationException) { throw e }
        catch (_: Throwable) { Triple(emptyMap(), 0, 25) }
        if (fetched.isNotEmpty()) tiles = fetched
        tileFailed = failed == 25
    }

    Box(Modifier.fillMaxSize().carbonWeave(Mx.Bg)) {
        Canvas(Modifier.fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .pointerInput(clusters, fixes, visibleRf, loc, rangeM, pan, scale, canvasSize) {
                detectTapGestures(
                    onDoubleTap = {
                        rangeM = MapLogic.stepRange(rangeM, -1)
                        state.store.mapRangeM = rangeM
                        status = "Zoom in: range ${rangeM}m (double-tap)"
                    },
                    onTap = onTap@{ tap ->
                        val c = Offset(size.width / 2f, size.height / 2f) + pan
                        val half = minOf(size.width, size.height) / 2f * scale // IntSize in pointerInput: no minDimension
                        // triangulated-fix markers first (precise points)
                        val uf = loc
                        val markerHit = if (uf != null && fixes.isNotEmpty()) {
                            val tpx = MapLogic.tilePxFor(rangeM, half, uf.first, zoom)
                            visibleRf.firstOrNull { s ->
                                val gf = fixes[s.id] ?: return@firstOrNull false
                                val (dxp, dyp) = MapLogic.mapDeltaPx(uf.first, uf.second, gf.lat, gf.lon, zoom, tpx)
                                hypot(tap.x - (c.x + dxp), tap.y - (c.y + dyp)) < 40f
                            }
                        } else null
                        if (markerHit != null) {
                            selSignalId = markerHit.id; selCluster = null
                            status = "Fix · ${MapLogic.signalLine(markerHit)}"
                            return@onTap
                        }
                        val badgeHit = clusters.firstOrNull { cl ->
                            val r = (half * cl.radiusFrac.toFloat()).coerceAtLeast(10f)
                            hypot(tap.x - c.x, tap.y - (c.y - r)) < 44f
                        }
                        val distFrac = if (half > 0f)
                            hypot(tap.x - c.x, tap.y - c.y).toDouble() / half.toDouble() else -1.0
                        val hit = badgeHit ?: MapLogic.hitCluster(clusters, distFrac.toDouble())
                        if (hit != null) {
                            selCluster = hit.source to hit.band
                            selSignalId = null
                            val n = MapLogic.clusterSignals(visibleRf, hit, rangeM).size
                            status = "${hit.source} ring ${MapLogic.bandLabel(hit.band, rangeM)} · $n signals — tap a row"
                            state.store.log("osint", "ring ${hit.source} ${MapLogic.bandLabel(hit.band, rangeM)} $n signals")
                        } else {
                            selCluster = null; selSignalId = null
                            status = "Selection cleared · tap a ring/badge"
                        }
                    })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    scale = MapLogic.clampScale(scale * zoomChange)
                    pan = Offset(
                        MapLogic.clampPan(pan.x + panChange.x, size.width.toFloat()),
                        MapLogic.clampPan(pan.y + panChange.y, size.height.toFloat()))
                }
            }) {
            drawRect(Mx.Bg)
            val c = Offset(size.width / 2, size.height / 2) + pan
            val half = size.minDimension / 2 * scale
            val fix = loc
            if (fix != null && size.width > 0f && size.height > 0f) {
                val tilePx = MapLogic.tilePxFor(rangeM, half, fix.first, zoom)
                val (fx, fy) = MapLogic.tileFrac(fix.first, fix.second, zoom)
                val ox = c.x + ((0.5 - fx) * tilePx).toFloat()
                val oy = c.y + ((0.5 - fy) * tilePx).toFloat()
                for (dy in -2..2) for (dx in -2..2) {
                    tiles["$dx,$dy"]?.let { bmp ->
                        drawImage(bmp,
                            dstOffset = IntOffset((ox + dx * tilePx - tilePx / 2).toInt(),
                                (oy + dy * tilePx - tilePx / 2).toInt()),
                            dstSize = IntSize(tilePx.toInt().coerceAtLeast(1),
                                tilePx.toInt().coerceAtLeast(1)))
                    }
                }
            }
            // Carbon dark satellite wash + tactical grid; rings stay high contrast.
            drawRect(Mx.Terrain.copy(alpha = 0.38f))
            var gx = 0f; while (gx < size.width) { drawLine(Mx.Cyan.copy(alpha = 0.16f), Offset(gx, 0f), Offset(gx, size.height), 1f); gx += 72f }
            var gy = 0f; while (gy < size.height) { drawLine(Mx.Cyan.copy(alpha = 0.16f), Offset(0f, gy), Offset(size.width, gy), 1f); gy += 72f }
            listOf(0.16f, 0.42f, 0.72f, 0.97f).forEach { f ->
                drawCircle(Mx.Cyan.copy(alpha = 0.28f), half * f, c, style = Stroke(1f))
            }
            clusters.forEach { cl ->
                val col = sourceColor(cl.source)
                val r = (half * cl.radiusFrac.toFloat()).coerceAtLeast(10f)
                val selected = selRing?.source == cl.source && selRing.band == cl.band
                drawCircle(col.copy(alpha = 0.18f), r, c, style = Stroke(9f)) // glow
                if (selected) drawCircle(CoreStyle.BodyColor, r, c, style = Stroke(5f))
                drawCircle(col.copy(alpha = if (cl.beyond) 0.55f else 0.95f), r, c,
                    style = Stroke((2f + cl.count.coerceAtMost(12) * 0.7f) +
                        if (selected) 2f else 0f))
                val badge = Offset(c.x, c.y - r)
                val br = if (selected) 17f else 13f
                drawCircle(Mx.Bg.copy(alpha = 0.95f), br, badge)
                drawCircle(if (selected) CoreStyle.BodyColor else col, br, badge, style = Stroke(2f))
                drawContext.canvas.nativeCanvas.drawText(
                    "${cl.source.name.take(1)}${cl.count}", badge.x, badge.y + 4f,
                    Paint().apply {
                        color = col.toArgb(); textSize = 20f; isFakeBoldText = true
                        textAlign = Paint.Align.CENTER
                    })
            }
            // Triangulated signal fixes — geographically anchored; pan & zoom in register
            val uf = loc
            if (uf != null && fixes.isNotEmpty()) {
                val tpx = MapLogic.tilePxFor(rangeM, half, uf.first, zoom)
                val ppm = MapLogic.pxPerMeter(uf.first, zoom, tpx)
                visibleRf.forEach { s ->
                    val gf = fixes[s.id] ?: return@forEach
                    val (dxp, dyp) = MapLogic.mapDeltaPx(uf.first, uf.second, gf.lat, gf.lon, zoom, tpx)
                    val p = Offset(c.x + dxp, c.y + dyp)
                    if (!p.x.isFinite() || !p.y.isFinite()) return@forEach
                    val col = sourceColor(s.source)
                    val accPx = (gf.accM.toFloat() * ppm).coerceIn(6f, half)
                    val sel = selSignalId == s.id
                    drawCircle(col.copy(alpha = 0.10f), accPx, p)
                    drawCircle(col.copy(alpha = 0.55f), accPx, p, style = Stroke(if (sel) 3f else 1.5f))
                    drawCircle(Mx.Bg.copy(alpha = 0.9f), if (sel) 9f else 6f, p)
                    drawCircle(col, if (sel) 9f else 6f, p, style = Stroke(2.5f))
                    drawCircle(col, 2.5f, p)
                }
            }
            drawContext.canvas.nativeCanvas.drawText(
                "${rangeM}m", c.x + half * 0.97f, c.y - 6f,
                Paint().apply {
                    color = Mx.Dim.toArgb(); textSize = 22f; isFakeBoldText = true
                    textAlign = Paint.Align.RIGHT
                })
            drawCircle(Mx.Text, 11f, c)
            drawCircle(Mx.Stripe, 9f, c) // you: red-stripe accent
            drawCircle(Mx.Text, 3f, c)
        }

        // Top status pill (width-capped so buttons never overlap it).
        Box(Modifier.align(Alignment.TopStart).fillMaxWidth()
            .padding(start = 8.dp, top = 8.dp, end = 150.dp)
            .clip(RoundedCornerShape(10.dp)).background(Mx.Panel.copy(alpha = 0.92f))
            .border(1.dp, CoreStyle.Accent.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)) {
            Column {
                Text(buildString {
                    append(loc?.let { "MGRS~ ${Geo.mgrsApprox(it.first, it.second)}" }
                        ?: "no location fix — tap ⌖")
                    append(" · $rfCount RF ringed · ${rangeM}m")
                    if (showLan && lanCount > 0) append(" · $lanCount LAN (not plotted)")
                    if (hiddenMine > 0) append(" · $hiddenMine mine hidden")
                    if (tileFailed) append(" · tiles FAILED")
                }, color = Mx.Text, fontSize = 11.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(if (refreshing) "Scanning…" else status,
                    color = CoreStyle.DetectedColor, fontSize = 11.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                watched?.let { w ->
                    Text("👁 watching ${w.label} ~${w.estRangeM.toInt()}m" +
                        (w.rssi?.let { " $it dBm" } ?: ""),
                        color = CoreStyle.WayInColor, fontSize = 11.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Layer toggles: tap WiFi/BLE/Cell/LAN on/off (persisted).
        Row(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 78.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            MiniChip("${if (showWifi) "●" else "○"} WiFi ${mapSignals.count { it.source == Source.WIFI }}", showWifi) {
                showWifi = !showWifi; state.store.mapLayerWifi = showWifi
                status = "WiFi layer ${if (showWifi) "ON" else "OFF"}"
            }
            MiniChip("${if (showBle) "●" else "○"} BLE ${mapSignals.count { it.source == Source.BLE }}", showBle) {
                showBle = !showBle; state.store.mapLayerBle = showBle
                status = "BLE layer ${if (showBle) "ON" else "OFF"}"
            }
            MiniChip("${if (showCell) "●" else "○"} Cell ${mapSignals.count { it.source == Source.CELL }}", showCell) {
                showCell = !showCell; state.store.mapLayerCell = showCell
                status = "Cell layer ${if (showCell) "ON" else "OFF"}"
            }
            MiniChip("${if (showLan) "●" else "○"} LAN $lanCount", showLan) {
                showLan = !showLan; state.store.mapLayerLan = showLan
                status = "LAN ${if (showLan) "listed in readout (not plotted)" else "hidden"}"
            }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniChip("⌖", false) {
                val fresh = lastLocation(ctx)
                if (fresh != null) { loc = fresh; pan = Offset.Zero; scale = 1f
                    status = "Centred on location fix" }
                else status = "No location fix — grant Precise location + Location ON"
            }
            MiniChip(if (refreshing) "…" else "↻ Scan", refreshing) { doRefresh("map refresh") }
            MiniChip("⚙", controlsOpen) { controlsOpen = !controlsOpen }
        }
        // Zoom / reset-view controls (right edge, always reachable).
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniChip("+", false) {
                rangeM = MapLogic.stepRange(rangeM, -1); state.store.mapRangeM = rangeM
                status = "Zoom in: range ${rangeM}m"
            }
            MiniChip("−", false) {
                rangeM = MapLogic.stepRange(rangeM, 1); state.store.mapRangeM = rangeM
                status = "Zoom out: range ${rangeM}m"
            }
            MiniChip("◎", pan != Offset.Zero || scale != 1f) {
                pan = Offset.Zero; scale = 1f; status = "View reset (centred, 1x)"
            }
        }

        if (controlsOpen) {
            Column(Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = 8.dp)
                .clip(RoundedCornerShape(CoreStyle.ChipRadius)).background(Mx.Panel.copy(alpha = 0.94f))
                .border(1.dp, CoreStyle.Accent.copy(alpha = 0.85f), RoundedCornerShape(CoreStyle.ChipRadius)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MapLogic.RANGES.forEach { (m, label) ->
                        MiniChip(label, rangeM == m) { rangeM = m; state.store.mapRangeM = m }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("hybrid" to "Hybrid", "satellite" to "Sat", "streets" to "Streets")
                        .forEach { (b, label) ->
                            MiniChip(label, base == b) { base = b; state.store.mapBase = b }
                        }
                    MiniChip(if (showMine) "Hide mine" else "Show mine", showMine) {
                        showMine = !showMine; state.store.mapShowMine = showMine
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniChip("Reset view", false) { pan = Offset.Zero; scale = 1f }
                    MiniChip("Rescan", false) { doRefresh("gear rescan") }
                }
                Text("Rings = range only, direction unknown.\nB=BLE · W=WiFi · C=Cell · edge ring = beyond ${rangeM}m\nTap ring/badge = investigate · pinch/drag = zoom/pan",
                    color = Mx.Dim, fontSize = 10.sp)
            }
        }

        // Investigation panel: cluster rows or one signal case.
        if (selSignal != null || selRing != null) {
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 92.dp)
                .clip(RoundedCornerShape(CoreStyle.ChipRadius))
                .background(Mx.Panel.copy(alpha = 0.96f))
                .border(1.dp, CoreStyle.Accent, RoundedCornerShape(CoreStyle.ChipRadius))
                .heightIn(max = 340.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (selSignal == null && selRing != null) {
                    val rows = MapLogic.clusterSignals(visibleRf, selRing, rangeM)
                    Text("${selRing.source} ring · ${MapLogic.bandLabel(selRing.band, rangeM)} · ${rows.size} signals",
                        color = CoreStyle.TitleColor, fontSize = CoreStyle.RowTitle,
                        fontWeight = FontWeight.Bold)
                    Text("Range/RSSI only — direction unknown. Tap a signal to open its case.",
                        color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail)
                    rows.take(10).forEach { s -> SignalRow(s) { selSignalId = s.id } }
                    if (rows.size > 10) Text("+${rows.size - 10} more in Digest",
                        color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniChip("Rescan", false) { doRefresh("cluster rescan") }
                        MiniChip("Close ✕", false) { selCluster = null }
                    }
                }
                selSignal?.let { s ->
                    val now = System.currentTimeMillis()
                    val key = OsintLogic.caseKey(s)
                    Text("CASE · ${s.source} · ${s.label}", color = CoreStyle.TitleColor,
                        fontSize = CoreStyle.RowTitle, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("● ${sigWho(s)}", color = sigColor(s),
                        fontSize = CoreStyle.Detail, fontWeight = FontWeight.Bold)
                    val gf = fixes[s.id]
                    if (gf != null) {
                        Text("📍 Positioned · ~${gf.accM.toInt()}m accuracy · ${gf.obs} obs · quality ${gf.quality}%",
                            color = CoreStyle.DetectedColor, fontSize = CoreStyle.Detail,
                            fontWeight = FontWeight.Bold)
                        Text("Refines every pass — move around it to tighten the fix.",
                            color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniChip("Open in Maps", false) {
                                openGeo(ctx, "https://www.google.com/maps/search/?api=1&query=${gf.lat},${gf.lon}")
                            }
                            MiniChip("Street View", false) {
                                openGeo(ctx, "google.streetview:cbll=${gf.lat},${gf.lon}",
                                    "https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=${gf.lat},${gf.lon}")
                            }
                        }
                    } else {
                        Text("📍 Not yet positioned · ${com.example.secmon.core.GeoMemory.obsCount(ctx, key)}/3+ observations — move around it and it triangulates once the geometry is there.",
                            color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail)
                    }
                    if (s.source == Source.LAN) {
                        Text(HostId.label(s.label).why, color = CoreStyle.DetailColor,
                            fontSize = CoreStyle.Detail)
                        if (s.fields.isNotEmpty()) {
                            Text("Enumeration:", color = CoreStyle.WayInColor,
                                fontSize = CoreStyle.Detail, fontWeight = FontWeight.Bold)
                            s.fields.forEach { (k, v) ->
                                Text("$k: $v", color = CoreStyle.DetailColor,
                                    fontSize = CoreStyle.Detail) }
                        }
                    }
                    MapLogic.detailLines(s, now).drop(1).forEach {
                        Text(it, color = CoreStyle.BodyColor, fontSize = CoreStyle.Detail) }
                    OsintLogic.identityLines(s, state.identities).forEach {
                        Text(it, color = CoreStyle.DetectedColor, fontSize = CoreStyle.Detail) }
                    Text("Investigate:", color = CoreStyle.WayInColor,
                        fontSize = CoreStyle.Detail, fontWeight = FontWeight.Bold)
                    OsintLogic.investigateSteps(s, state.identities).forEach {
                        Text("• $it", color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail) }
                    OsintLogic.timelineLines(
                        OsintLogic.caseTimeline(state.store.timeline(200), s), now).forEach {
                        Text(it, color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail) }
                    Field("Case note", noteText, { noteText = it }, singleLine = false)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniChip("Save note", false) {
                            state.store.setCaseNote(key, noteText)
                            state.store.log("osint", "note ${s.label} $key: ${noteText.take(80)}")
                            status = "Case note saved for ${s.label}"
                        }
                        MiniChip(if (watchId == s.id) "Unwatch" else "👁 Watch", watchId == s.id) {
                            watchId = if (watchId == s.id) null else s.id
                            status = if (watchId == s.id)
                                "Watching ${s.label} live RSSI/range" else "Watch off"
                        }
                        MiniChip("Investigate ↻", false) {
                            state.store.log("osint", "investigate ${s.label} $key")
                            doRefresh("investigate ${s.label}")
                        }
                    }
                    Field("Manual label (locked)", labelText, { labelText = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniChip("🔒 Lock label", false) {
                            status = state.lockIdentity(s, labelText)
                        }
                        MiniChip(if (s.approved) "✓ Mine" else "Approve mine", s.approved) {
                            if (!s.approved) { state.approve(s.id)
                                state.store.log("osint", "approve ${s.label} $key") }
                            status = state.approveFeedback.ifBlank { "Approved ${s.label}" }
                        }
                        MiniChip("Export case", false) {
                            val json = OsintLogic.caseJson(s, state.identities,
                                state.store.caseNote(key), state.store.timeline(200), now)
                            val dir = File(Environment.getExternalStoragePublicDirectory(
                                Environment.DIRECTORY_DOWNLOADS), "secmon-bridge")
                            val ok = runCatching {
                                dir.mkdirs()
                                File(dir, OsintLogic.caseFileName(s)).writeText(json); true
                            }.getOrDefault(false)
                            state.store.log("osint", "export ${s.label} $key ok=$ok")
                            status = if (ok) "Exported ${OsintLogic.caseFileName(s)} to Downloads/secmon-bridge"
                                else "Export FAILED — Downloads not writable"
                            state.copyIssues("osint-map", "export-case",
                                listOf(status, MapLogic.signalLine(s),
                                    OsintLogic.identityLines(s, state.identities).first()))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CopyChip("Copy case", OsintLogic.caseText(s, state.identities,
                            state.store.caseNote(key), state.store.timeline(200), now))
                        MiniChip("← Ring", false) { selSignalId = null }
                        MiniChip("Close ✕", false) { selSignalId = null; selCluster = null }
                    }
                }
            }
        }

        // Bottom readout: nearest list (tappable) + LAN counted, never plotted.
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp)
            .clip(RoundedCornerShape(CoreStyle.ChipRadius)).background(Mx.Panel.copy(alpha = 0.94f))
            .border(1.dp, CoreStyle.Accent.copy(alpha = 0.85f), RoundedCornerShape(CoreStyle.ChipRadius))
            .padding(horizontal = 12.dp, vertical = 8.dp)) {
            val head = nearest.firstOrNull()
            Text(if (head == null) "No RF signals in enabled layers — tap ↻ Scan  ${if (readoutOpen) "▾" else "▸"}"
                else "Nearest ${head.source} ${head.label} ~${head.estRangeM.toInt()}m" +
                    (head.rssi?.let { " $it dBm" } ?: "") +
                    " · $rfCount ringed · $lanCount LAN  ${if (readoutOpen) "▾" else "▸"}",
                color = Mx.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clickable { readoutOpen = !readoutOpen }
                    .padding(vertical = 2.dp))
            if (readoutOpen) {
                SourceLegend(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                Text("Nearest (tap = case):", color = CoreStyle.WayInColor,
                    fontSize = CoreStyle.Detail, fontWeight = FontWeight.Bold)
                if (nearest.isEmpty()) EmptyText("No RF in enabled layers — toggle WiFi/BLE/Cell or ↻ Scan")
                nearest.forEach { s -> SignalRow(s) {
                    selSignalId = s.id; selCluster = null; readoutOpen = false } }
                if (showLan) {
                    Text("LAN/hosts counted, not plotted (tap = case):",
                        color = CoreStyle.WayInColor, fontSize = CoreStyle.Detail,
                        fontWeight = FontWeight.Bold)
                    if (lanSignals.isEmpty()) EmptyText("No LAN hosts this scan")
                    lanSignals.take(6).forEach { s ->
                        SignalRow(s) {
                            selSignalId = s.id; selCluster = null; readoutOpen = false } }
                    if (lanSignals.size > 6) Text("+${lanSignals.size - 6} more LAN in Digest/Network",
                        color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail)
                }
                val readoutText = buildString {
                    append("${rangeM}m · $base · z$zoom · layers WiFi=$showWifi BLE=$showBle Cell=$showCell LAN=$showLan")
                    nearest.forEach { append("\n" + MapLogic.signalLine(it)) }
                    append("\nLAN $lanCount counted, not plotted — see Digest/Network.")
                    append("\nrange/RSSI only — direction unknown")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CopyChip("Copy readout", readoutText)
                    MiniChip("↻ Rescan", false) { doRefresh("readout rescan") }
                }
            }
        }
    }
}

@Composable
private fun SignalRow(s: Signal, onClick: () -> Unit) {
    val c = sigColor(s)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(CoreStyle.ChipRadius))
        .background(Mx.Surface2.copy(alpha = 0.85f))
        .border(1.dp, Mx.Line, RoundedCornerShape(CoreStyle.ChipRadius))
        .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("● ", color = c, fontSize = CoreStyle.Body)
            Text(MapLogic.signalLine(s), color = CoreStyle.BodyColor,
                fontSize = CoreStyle.Body, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f))
            Text("›", color = CoreStyle.DetectedColor, fontSize = CoreStyle.Body,
                fontWeight = FontWeight.Bold)
        }
        Text(sigWho(s), color = c, fontSize = 10.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@SuppressLint("MissingPermission")
private fun lastLocation(ctx: Context): Pair<Double, Double>? {
    val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!fine && !coarse) return null
    val lm = runCatching { ctx.getSystemService(LocationManager::class.java) }.getOrNull() ?: return null
    val providers = runCatching { lm.allProviders }.getOrDefault(emptyList())
    return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .filter { it in providers }
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }?.let { MapLogic.safeLoc(it.latitude, it.longitude) }
}

private fun layerUrls(base: String): List<String> = when (base) {
    "streets" -> listOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile")
    "satellite" -> listOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile")
    else -> listOf(
        "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile",
        "https://server.arcgisonline.com/ArcGIS/rest/services/Reference/World_Boundaries_and_Places/MapServer/tile")
}

/** Parallel, cached 5x5 tile fetch (fills portrait + pan). Returns (tiles, fromCache, failed). */
private suspend fun fetchTiles(
    ctx: Context, lat: Double, lon: Double, zoom: Int, base: String,
): Triple<Map<String, ImageBitmap>, Int, Int> = coroutineScope {
    val safe = MapLogic.safeLoc(lat, lon) ?: return@coroutineScope Triple(emptyMap(), 0, 25)
    val (xt, yt) = MapLogic.tileXY(safe.first, safe.second, zoom.coerceIn(0, 19))
    val diskDir = File(ctx.cacheDir, "tiles").apply { runCatching { mkdirs() } }
    val jobs = (-2..2).flatMap { dy -> (-2..2).map { dx -> dx to dy } }.map { (dx, dy) ->
        async(Dispatchers.IO) { runCatching {
            val key = MapLogic.tileKey(MapLogic.safeBase(base), zoom, xt + dx, yt + dy)
            TileCache.get(key)?.takeIf { !it.isRecycled && it.width in 1..1024 && it.height in 1..1024 }
                ?.let { return@runCatching Triple("$dx,$dy", it.asImageBitmap(), true) }
            val disk = File(diskDir, key.replace('/', '_') + ".png")
            val fromDisk = runCatching {
                if (disk.exists() && disk.length() > 0)
                    BitmapFactory.decodeFile(disk.absolutePath) else null
            }.getOrNull()
            if (fromDisk != null && !fromDisk.isRecycled && fromDisk.width in 1..1024 && fromDisk.height in 1..1024) {
                TileCache.put(key, fromDisk)
                return@runCatching Triple("$dx,$dy", fromDisk.asImageBitmap(), true)
            }
            var bmp: Bitmap? = null
            for (layer in layerUrls(base)) {
                val b = downloadTile("$layer/$zoom/${yt + dy}/${xt + dx}") ?: continue
                val cur = bmp
                bmp = if (cur == null) b else runCatching {
                    Bitmap.createBitmap(cur).also { copy -> android.graphics.Canvas(copy).drawBitmap(b, 0f, 0f, null) }
                }.getOrDefault(cur)
            }
            bmp?.let {
                TileCache.put(key, it)
                runCatching {
                    disk.outputStream().use { out -> it.compress(Bitmap.CompressFormat.PNG, 90, out) }
                }
                Triple("$dx,$dy", it.asImageBitmap(), false)
            }
        }.getOrNull() }
    }
    val results = jobs.awaitAll().filterNotNull()
    Triple(results.associate { it.first to it.second },
        results.count { it.third }, 25 - results.size)
}

private fun downloadTile(url: String): Bitmap? {
    var conn: HttpURLConnection? = null
    return try {
        conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 4000; conn.readTimeout = 4000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", com.example.secmon.core.CoreVersion.userAgent())
        if (conn.responseCode !in 200..299) null else conn.inputStream.use { input ->
            val bytes = java.io.ByteArrayOutputStream().also { out ->
                val buf = ByteArray(8192); var total = 0
                while (true) { val n = input.read(buf); if (n < 0) break; total += n; if (total > 2_000_000) break; out.write(buf, 0, n) }
            }.toByteArray()
            if (bytes.size > 2_000_000) null else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth !in 1..1024 || bounds.outHeight !in 1..1024) null
                else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?.takeIf { !it.isRecycled && it.width in 1..1024 && it.height in 1..1024 }
            }
        }
    } catch (_: Throwable) { null } finally { runCatching { conn?.disconnect() } }
}

/** Open a position in Google Maps / Street View via intent (Tier-1, free, no API
 *  key). Tries [primary]; if nothing handles it, falls back to [fallback]. */
private fun openGeo(ctx: android.content.Context, primary: String, fallback: String? = null) {
    fun go(u: String): Boolean = runCatching {
        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse(u)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
    if (!go(primary)) fallback?.let { go(it) }
}
