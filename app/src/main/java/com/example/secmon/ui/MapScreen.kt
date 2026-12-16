package com.example.secmon.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.LocationManager
import android.util.LruCache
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.secmon.core.Geo
import com.example.secmon.core.LayoutLogic
import com.example.secmon.core.MapLogic
import com.example.secmon.core.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos
import kotlin.math.sin

/**
 * OSINT street map v1.3 — performance overhaul.
 * Was: 18 sequential tile downloads (9 tiles x 2 layers), no cache, no
 * timeouts, tiles blanked on every range/base change (flicker), location
 * read once, every signal re-hashed/recomputed per draw.
 * Now: memory+disk tile cache, parallel fetch of cache misses only, 4s
 * timeouts, previous tiles stay up while loading (no flicker), plotted
 * points precomputed once per signal change, honest status/error line.
 * Signals plot immediately while stationary on RSSI range rings; direction
 * is unknown and labelled as such. Approved/mine hidden here only.
 */
private object TileCache {
    private val mem = LruCache<String, Bitmap>(64)
    fun get(key: String): Bitmap? = mem.get(key)
    fun put(key: String, bmp: Bitmap) { mem.put(key, bmp) }
}

private data class Plotted(val xFrac: Float, val yFrac: Float, val beyond: Boolean, val approved: Boolean)

@Composable
fun MapScreen(state: AppState) {
    val ctx = LocalContext.current
    var rangeM by remember { mutableStateOf(MapLogic.safeRange(state.store.mapRangeM)) }
    var base by remember { mutableStateOf(MapLogic.safeBase(state.store.mapBase)) }
    var showMine by remember { mutableStateOf(state.store.mapShowMine) }
    var layerSignals by remember { mutableStateOf(state.store.mapLayerSignals) }
    var layerRings by remember { mutableStateOf(state.store.mapLayerRings) }
    var widgetWide by remember { mutableStateOf(state.store.widgetWide) }
    var widgetDx by remember { mutableStateOf(state.store.widgetDx.takeIf { it.isFinite() } ?: 0f) }
    var widgetDy by remember { mutableStateOf(state.store.widgetDy.takeIf { it.isFinite() } ?: 0f) }
    val haptic = LocalHapticFeedback.current
    var loc by remember { mutableStateOf(lastLocation(ctx)) }
    val zoom = MapLogic.zoomForRange(rangeM)
    var tiles by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    var tileStatus by remember { mutableStateOf("tiles: —") }

    val mapSignals by remember(state.signals, showMine) {
        derivedStateOf { if (showMine) state.signals else state.signals.filter { !it.approved } }
    }
    val hiddenMine = state.signals.size - mapSignals.size
    // Precompute plot positions once per change — Canvas draw stays trivial.
    val plotted = remember(mapSignals, rangeM) {
        mapSignals.take(600).map { s ->
            val ang = Math.toRadians(Geo.spreadAngle(s.id))
            val r = MapLogic.radiusFrac(s.estRangeM, rangeM)
            Plotted((r * cos(ang)).toFloat(), (r * sin(ang)).toFloat(),
                MapLogic.beyondRange(s.estRangeM, rangeM), s.approved)
        }
    }

    LaunchedEffect(loc, zoom, base) {
        val l = loc ?: run { tileStatus = "tiles: no location fix"; return@LaunchedEffect }
        tileStatus = "tiles: loading… (cached tiles stay up)"
        val (fetched, cached, failed) = try {
            withContext(Dispatchers.IO) { fetchTiles(ctx, l.first, l.second, zoom, base) }
        } catch (e: CancellationException) { throw e }
        catch (_: Throwable) { Triple(emptyMap(), 0, 9) }
        // Merge, never blank: old tiles remain until replacements land.
        if (fetched.isNotEmpty()) tiles = tiles + fetched
        tileStatus = when {
            failed == 9 -> "tiles: FAILED (offline?) — signals + rings still live. Tap ↻ Loc / switch base to retry."
            failed > 0 -> "tiles: ${9 - failed}/9 up · $cached cached · $failed failed (retry on range/base change)"
            else -> "tiles: 9/9 up · $cached from cache"
        }
    }

    Box(Modifier.fillMaxSize().background(Mx.Bg)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Mx.Panel)
            val c = Offset(size.width / 2, size.height / 2)
            if (loc != null && size.width > 0f && size.height > 0f) {
                val tilePx = (256f * (size.width / 768f)).coerceIn(1f, 4096f)
                for (dy in -1..1) for (dx in -1..1) {
                    tiles["$dx,$dy"]?.let { bmp ->
                        drawImage(bmp,
                            dstOffset = IntOffset((c.x + dx * tilePx - tilePx / 2).toInt(),
                                (c.y + dy * tilePx - tilePx / 2).toInt()),
                            dstSize = IntSize(tilePx.toInt().coerceAtLeast(1), tilePx.toInt().coerceAtLeast(1)))
                    }
                }
            }
            if (layerRings) {
                listOf(0.33f, 0.66f, 1f).forEach { f ->
                    drawCircle(Mx.Phosphor.copy(alpha = 0.35f), size.minDimension / 2 * f, c,
                        style = Stroke(1.5f))
                }
            }
            if (layerSignals) {
                val half = size.minDimension / 2
                plotted.forEach { p ->
                    val px = if (p.xFrac.isFinite()) p.xFrac.coerceIn(-1f, 1f) else 0f
                    val py = if (p.yFrac.isFinite()) p.yFrac.coerceIn(-1f, 1f) else 0f
                    val pt = Offset(c.x + px * half, c.y + py * half)
                    val col = if (p.approved) Mx.Phosphor else Mx.Amber
                    if (p.beyond) drawCircle(col, 8f, pt, style = Stroke(2f)) // edge ring = beyond range
                    else {
                        drawCircle(Mx.Bg, 8f, pt)
                        drawCircle(col, 6.5f, pt)
                    }
                }
            }
            drawCircle(Mx.Bg, 11f, c)
            drawCircle(Mx.Blue, 9f, c) // you
        }

        Column(Modifier.align(Alignment.TopStart).padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("OSINT Map", color = Mx.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Chip("↻ Loc", false) { loc = lastLocation(ctx) }
                Chip("↻ Scan", false) { state.refresh() }
            }
            SelectableText(
                loc?.let { "MGRS~ ${Geo.mgrsApprox(it.first, it.second)} · ${mapSignals.size} signals" }
                    ?: "no location fix — grant location; signals still plotted by range" +
                    if (hiddenMine > 0) " · $hiddenMine approved/mine hidden" else "",
                Mx.Dim, 11.sp)
            Text(tileStatus, color = if (tileStatus.contains("FAILED")) Mx.Bad else Mx.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MapLogic.RANGES.forEach { (m, label) ->
                    Chip(label, rangeM == m) { rangeM = m; state.store.mapRangeM = m }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("hybrid" to "Hybrid", "satellite" to "Satellite", "streets" to "Streets")
                    .forEach { (b, label) ->
                        Chip(label, base == b) { base = b; state.store.mapBase = b }
                    }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Signals", layerSignals) {
                    layerSignals = !layerSignals; state.store.mapLayerSignals = layerSignals
                }
                Chip("Rings", layerRings) {
                    layerRings = !layerRings; state.store.mapLayerRings = layerRings
                }
                Chip(if (showMine) "Hide mine" else "Show mine", showMine) {
                    showMine = !showMine; state.store.mapShowMine = showMine
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("● you  ● signal in range  ○ beyond range (edge)  ● approved/mine",
                color = Mx.Dim, fontSize = 10.sp)
        }

        // Floating readout: compact, draggable by ⠿ header, never displaces map.
        Box(Modifier.align(Alignment.BottomStart).offset(x = widgetDx.dp, y = widgetDy.dp)
            .padding(12.dp).width(if (widgetWide) 320.dp else 220.dp)) {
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
                    Text("⠿ Nearest", color = Mx.Phosphor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                val bySource = remember(mapSignals) {
                    Source.values().mapNotNull { src ->
                        val n = mapSignals.count { it.source == src }
                        if (n > 0) "${src.name} $n" else null
                    }.joinToString(" · ")
                }
                val readoutText = buildString {
                    append("${rangeM}m · $base · z$zoom")
                    if (bySource.isNotBlank()) append("\n$bySource")
                    val near = MapLogic.nearest(mapSignals, if (widgetWide) 8 else 4)
                    if (near.isEmpty()) append("\nno signals — ↻ Scan (approved/mine hidden here)")
                    near.forEach { s ->
                        append("\n${s.source} ${s.label} ~${(if (s.estRangeM.isFinite()) s.estRangeM else 60.0).toInt()}m" +
                            (s.rssi?.let { " ${it}dBm" } ?: "") +
                            if (s.approved) " ✓mine" else "")
                    }
                }
                SelectableText(readoutText, Mx.Text, 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CopyChip("Copy readout", readoutText)
                }
                Text("Ring = RSSI range estimate; direction unknown (stable spread, not a bearing).",
                    color = Mx.Dim, fontSize = 10.sp)
            }
        }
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

/** Parallel, cached tile fetch. Returns (tiles, fromCache, failed). */
private suspend fun fetchTiles(
    ctx: Context, lat: Double, lon: Double, zoom: Int, base: String,
): Triple<Map<String, ImageBitmap>, Int, Int> = coroutineScope {
    val safe = MapLogic.safeLoc(lat, lon) ?: return@coroutineScope Triple(emptyMap(), 0, 9)
    val (xt, yt) = MapLogic.tileXY(safe.first, safe.second, zoom.coerceIn(0, 19))
    val diskDir = File(ctx.cacheDir, "tiles").apply { runCatching { mkdirs() } }
    val jobs = (-1..1).flatMap { dy -> (-1..1).map { dx -> dx to dy } }.map { (dx, dy) ->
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
        results.count { it.third }, 9 - results.size)
}

private fun downloadTile(url: String): Bitmap? {
    var conn: HttpURLConnection? = null
    return try {
        conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 4000; conn.readTimeout = 4000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "CORE/2.1.4 (Android)")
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
