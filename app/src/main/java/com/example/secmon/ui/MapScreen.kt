package com.example.secmon.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.location.LocationManager
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.secmon.core.Geo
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

/**
 * OSINT map v2.2 — honest rings, full-screen.
 * v2.1 plotted every signal as a dot at a hash-spread angle: fake bearings,
 * LAN hosts scattered over the countryside, controls + readout hogging
 * half the screen. Cody: "Map fucked." Correct.
 * Now: map is the screen. RF signals (WiFi/BLE/Cell) draw as range RINGS
 * around you, clustered by source+distance band with a count badge — the
 * ring is the whole location claim, no invented direction. LAN/mDNS/SSDP/
 * Tailscale/Verde/TV are network hosts, not places: counted in the readout,
 * never plotted. Controls hide behind one ⚙; readout is one collapsible
 * line. Approved/mine hidden here only (Show mine in ⚙).
 */
private object TileCache {
    private val mem = LruCache<String, Bitmap>(64)
    fun get(key: String): Bitmap? = mem.get(key)
    fun put(key: String, bmp: Bitmap) { mem.put(key, bmp) }
}

private fun sourceColor(source: Source): Color = when (source) {
    Source.BLE -> Mx.Cyan; Source.WIFI -> Mx.Blue; Source.CELL -> Mx.Amber
    else -> Mx.Amber
}

@Composable
private fun MiniChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(50))
        .background(if (selected) CoreStyle.Accent else Mx.Panel.copy(alpha = 0.92f))
        .border(1.dp, if (selected) CoreStyle.AccentHi else Mx.Line, RoundedCornerShape(50))
        .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(text, color = if (selected) CoreStyle.BodyColor else CoreStyle.BodyColor, fontSize = CoreStyle.Subtitle)
    }
}

@Composable
fun MapScreen(state: AppState) {
    val ctx = LocalContext.current
    var rangeM by remember { mutableStateOf(MapLogic.safeRange(state.store.mapRangeM)) }
    var base by remember { mutableStateOf(MapLogic.safeBase(state.store.mapBase)) }
    var showMine by remember { mutableStateOf(state.store.mapShowMine) }
    var controlsOpen by remember { mutableStateOf(false) }
    var readoutOpen by remember { mutableStateOf(false) }
    var loc by remember { mutableStateOf(lastLocation(ctx)) }
    val zoom = MapLogic.zoomForRange(rangeM)
    var tiles by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    var tileFailed by remember { mutableStateOf(false) }

    val mapSignals by remember(state.signals, showMine) {
        derivedStateOf { if (showMine) state.signals else state.signals.filter { !it.approved } }
    }
    val hiddenMine = state.signals.size - mapSignals.size
    val clusters = remember(mapSignals, rangeM) { MapLogic.ringClusters(mapSignals, rangeM) }
    val rfCount = remember(mapSignals) { MapLogic.rfSignals(mapSignals).size }
    val lanCount = remember(mapSignals) { MapLogic.nonRfCount(mapSignals) }
    val nearest = remember(mapSignals) { MapLogic.nearest(MapLogic.rfSignals(mapSignals), 5) }

    LaunchedEffect(loc, zoom, base) {
        val l = loc ?: return@LaunchedEffect
        val (fetched, _, failed) = try {
            withContext(Dispatchers.IO) { fetchTiles(ctx, l.first, l.second, zoom, base) }
        } catch (e: CancellationException) { throw e }
        catch (_: Throwable) { Triple(emptyMap(), 0, 9) }
        if (fetched.isNotEmpty()) tiles = tiles + fetched
        tileFailed = failed == 9
    }

    Box(Modifier.fillMaxSize().carbonWeave(Mx.Bg)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Mx.Bg)
            val c = Offset(size.width / 2, size.height / 2)
            val half = size.minDimension / 2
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
            // Carbon dark satellite wash + tactical grid; rings/badges stay high contrast.
            drawRect(Mx.Terrain.copy(alpha = 0.38f))
            var gx = 0f; while (gx < size.width) { drawLine(Mx.Cyan.copy(alpha = 0.16f), Offset(gx, 0f), Offset(gx, size.height), 1f); gx += 72f }
            var gy = 0f; while (gy < size.height) { drawLine(Mx.Cyan.copy(alpha = 0.16f), Offset(0f, gy), Offset(size.width, gy), 1f); gy += 72f }
            // Faint reference rings at band edges.
            listOf(0.16f, 0.42f, 0.72f, 0.97f).forEach { f ->
                drawCircle(Mx.Cyan.copy(alpha = 0.28f), half * f, c, style = Stroke(1f))
            }
            // Signal rings: thickness grows with count; badge = source + count.
            clusters.forEach { cl ->
                val col = sourceColor(cl.source)
                val r = (half * cl.radiusFrac.toFloat()).coerceAtLeast(10f)
                drawCircle(col.copy(alpha = 0.18f), r, c, style = Stroke(9f)) // glow
                drawCircle(col.copy(alpha = if (cl.beyond) 0.55f else 0.95f), r, c,
                    style = Stroke((2f + cl.count.coerceAtMost(12) * 0.7f)))
                val badge = Offset(c.x, c.y - r)
                drawCircle(Mx.Bg.copy(alpha = 0.95f), 13f, badge)
                drawCircle(col, 13f, badge, style = Stroke(2f))
                drawContext.canvas.nativeCanvas.drawText(
                    "${cl.source.name.take(1)}${cl.count}", badge.x, badge.y + 4f,
                    Paint().apply {
                        color = col.toArgb(); textSize = 20f; isFakeBoldText = true
                        textAlign = Paint.Align.CENTER
                    })
            }
            drawCircle(Mx.Text, 11f, c)
            drawCircle(Mx.Stripe, 9f, c) // you: red-stripe accent
            drawCircle(Mx.Text, 3f, c)
        }

        // Top-left: one compact status pill. Top-right: loc/scan/⚙.
        Box(Modifier.align(Alignment.TopStart).padding(8.dp)
            .clip(RoundedCornerShape(10.dp)).background(Mx.Panel.copy(alpha = 0.92f))
            .border(1.dp, Mx.Stripe.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(buildString {
                append(loc?.let { "MGRS~ ${Geo.mgrsApprox(it.first, it.second)}" } ?: "no location fix")
                append(" · $rfCount RF ringed")
                if (lanCount > 0) append(" · $lanCount LAN (not plotted)")
                if (hiddenMine > 0) append(" · $hiddenMine mine hidden")
                if (tileFailed) append(" · tiles FAILED")
            }, color = Mx.Text, fontSize = 11.sp)
        }
        Row(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 44.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Pill("● WiFi", Mx.Blue); Pill("● BLE", Mx.Cyan); Pill("● Cell", Mx.Amber)
            if (lanCount > 0) Pill("LAN $lanCount", Mx.Dim)
        }
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniChip("⌖", false) { loc = lastLocation(ctx) }
            MiniChip("↻", false) { state.refresh() }
            MiniChip("⚙", controlsOpen) { controlsOpen = !controlsOpen }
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
                Text("Rings = range only, direction unknown.\nB=BLE · W=WiFi · C=Cell · edge ring = beyond ${rangeM}m",
                    color = Mx.Dim, fontSize = 10.sp)
            }
        }

        // Bottom readout: one line, tap to expand. Never hogs the map.
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(8.dp)
            .clip(RoundedCornerShape(CoreStyle.ChipRadius)).background(Mx.Panel.copy(alpha = 0.94f))
            .border(1.dp, CoreStyle.Accent.copy(alpha = 0.85f), RoundedCornerShape(CoreStyle.ChipRadius))
            .clickable { readoutOpen = !readoutOpen }
            .padding(horizontal = 12.dp, vertical = 8.dp)) {
            val head = nearest.firstOrNull()
            Text(if (head == null) "No RF signals — tap ↻ (approved/mine hidden here)  ${if (readoutOpen) "▾" else "▸"}"
                else "Nearest ${head.source} ${head.label} ~${head.estRangeM.toInt()}m" +
                    (head.rssi?.let { " $it dBm" } ?: "") +
                    " · ${clusters.sumOf { it.count }} ringed · $lanCount LAN  ${if (readoutOpen) "▾" else "▸"}",
                color = Mx.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (readoutOpen) {
                val bySource = Source.values().mapNotNull { src ->
                    val n = mapSignals.count { it.source == src }
                    if (n > 0) "${src.name} $n" else null
                }.joinToString(" · ")
                val readoutText = buildString {
                    append("${rangeM}m · $base · z$zoom")
                    if (bySource.isNotBlank()) append("\n$bySource")
                    nearest.forEach { s ->
                        append("\n${s.source} ${s.label} ~${s.estRangeM.toInt()}m" +
                            (s.rssi?.let { " ${it}dBm" } ?: "") + if (s.approved) " ✓mine" else "")
                    }
                    append("\nLAN/hosts counted, not plotted — see Digest/Network.")
                }
                SelectableText(readoutText, Mx.Dim, 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CopyChip("Copy readout", readoutText)
                }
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
        conn.setRequestProperty("User-Agent", "CORE/2.3.3 (Android)")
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
