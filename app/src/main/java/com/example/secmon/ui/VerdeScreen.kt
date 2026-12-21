package com.example.secmon.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.example.secmon.core.CamShareLogic
import com.example.secmon.core.FloatCam
import com.example.secmon.core.CompanionAccessibility
import com.example.secmon.core.CompanionClient
import com.example.secmon.core.CompanionService
import com.example.secmon.core.CompanionState
import com.example.secmon.core.CompanionStore
import com.example.secmon.core.VerdeLogic
import kotlinx.coroutines.delay
import org.json.JSONObject

/** CORE Verde: Portal camera + Node + Intrusion, one tab. Samsung-only. */
@Composable
fun VerdeScreen(state: AppState) {
    val ctx = LocalContext.current
    var floatMsg by remember { mutableStateOf("") }
    var seg by remember { mutableStateOf("camera") }
    var paste by remember { mutableStateOf("") }
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var frameMsg by remember { mutableStateOf("") }
    var camMode by remember { mutableStateOf("balanced") }
    var confirmAction by remember { mutableStateOf<String?>(null) }
    var shareHours by remember { mutableStateOf(CamShareLogic.DEFAULT_HOURS) }
    val vs = state.verdeState
    LaunchedEffect(Unit) {
        // v3.9.7 MANUAL ONLY: no prewarm, no auto-connect, no refresh loop.
        // Tap Connect / Refresh explicitly.
    }
    LaunchedEffect(seg, vs.phase) {
        if (seg != "camera") return@LaunchedEffect
        while (true) {
            if (state.verdeState.phase == "LIVE") {
                val bmp = runCatching { state.verde.snapshot() }.getOrNull()
                if (bmp != null) { frame = bmp; frameMsg = "" }
                else frameMsg = "camera snapshot failed — VerdeCam may be restarting"
            }
            delay(2500)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        ScreenHeader("VERDE", pillText = vs.phase,
            pillColor = if (vs.phase == "LIVE") Mx.Phosphor else Mx.Amber)
        Text(vs.detail, color = Mx.Dim, fontSize = 12.sp)
        Text("cam via Tailscale SSH :8022 tunnel 127.0.0.1:18788 · no LAN cam path",
            color = Mx.Cyan, fontSize = 11.sp)
        if (vs.banner.isNotBlank())
            Text(vs.banner, color = Mx.Cyan, fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("camera" to "Camera", "node" to "Node", "intrusion" to "Intrusion")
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
        Card(Modifier.fillMaxWidth()) {
            Text("Floating verde cam — over other apps", color = Mx.Phosphor,
                fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Drag header to move · corner ◢ resize · ⛶ expand · − collapse · " +
                "📷 snapshot · BOOST/BALANCED/QUALITY. Overlay: " +
                if (FloatCam.canOverlay(ctx)) "allowed ✓"
                else "NOT allowed — tap FLOAT CAM, allow Display over other apps",
                color = Mx.Dim, fontSize = 12.sp)
            if (floatMsg.isNotBlank())
                Text(floatMsg, color = Mx.Cyan, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("FLOAT CAM", { floatMsg = FloatCam.start(ctx) },
                    Modifier.weight(1f), filled = true)
                BigButton("Close float", { floatMsg = FloatCam.stop(ctx) },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Pin home shortcut", {
                    floatMsg = runCatching {
                        val sm = ctx.getSystemService(android.content.pm.ShortcutManager::class.java)
                        if (!sm.isRequestPinShortcutSupported)
                            "Pin not supported — long-press home screen, Widgets, CORE Verde Cam Float"
                        else {
                            val info = android.content.pm.ShortcutInfo.Builder(ctx, "float_verde_cam")
                                .setShortLabel("Float cam")
                                .setLongLabel("Floating verde camera")
                                .setIcon(android.graphics.drawable.Icon.createWithResource(
                                    ctx, android.R.drawable.ic_menu_camera))
                                .setIntent(android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse("core://float"), ctx,
                                    MainActivity::class.java))
                                .build()
                            if (sm.requestPinShortcut(info, null))
                                "Shortcut pin requested — confirm on home screen"
                            else "Pin request refused — use Widgets, CORE Verde Cam Float"
                        }
                    }.getOrElse { "Pin failed: " + it.message }
                }, Modifier.weight(1f))
                BigButton("Home widget help", {
                    floatMsg = "Long-press home screen → Widgets → CORE → Verde Cam Float. " +
                        "Tap widget toggles float; it stays on home screen."
                }, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Card(Modifier.fillMaxWidth()) {
            Text("Cam-share link — SMS widget only + dashboard", color = Mx.Phosphor,
                fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("One tap: enter number → Text link → SEND. Link " +
                "prewarms on open, public-verified only, EULA-gated, " +
                "cam widget only. Dashboard/revoke below.",
                color = Mx.Dim, fontSize = 12.sp)
            // v3.7.1: verdict ABOVE the buttons — below-fold feedback
            // made every tap look save/queued-only with no outcome.
            if (state.camShareFeedback.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(if (state.camShareBusy) "▶ " + state.camShareFeedback
                    else state.camShareFeedback,
                    color = Mx.Cyan, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold)
            }
            if (state.camShareBusy) {
                Spacer(Modifier.height(8.dp))
                BigButton("Cancel cam-share (NOT SENT)",
                    { state.cancelCamShare() }, Modifier.fillMaxWidth(),
                    color = Mx.Bad)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CamShareLogic.HOUR_CHOICES.forEach { h ->
                    Chip("${h}h", shareHours == h) { shareHours = h }
                }
            }
            Spacer(Modifier.height(8.dp))
            ActionField("Her number", state.camShareNumber,
                { state.camShareNumber = it },
                "Text link", { state.queueCamShare("text", state.camShareNumber, shareHours) })
            Spacer(Modifier.height(8.dp))
            // v3.7.1 fallback delivery: if Messages/text failed, the
            // last real link is still here (in-memory, hidden).
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Messages again",
                    { state.openCamShareMessages() }, Modifier.weight(1f))
                BigButton("Copy link",
                    { state.copyLastCamShareLink() }, Modifier.weight(1f))
                BigButton("Share link",
                    { state.shareLastCamShareLink() }, Modifier.weight(1f))
            }
            if (state.camShareLinkReady) {
                Text(if (state.camShareLinkPublic)
                    "Last link ready · PUBLIC-VERIFIED · Messages again / Copy / Share"
                    else "Last link ready · public NOT verified · do not text until Public HTTPS check passes",
                    color = Mx.Cyan, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (state.camShareBusy) "Working…" else "Create link", { state.queueCamShare("create", hours = shareHours) },
                    Modifier.weight(1f), filled = true)
                BigButton(if (state.camShareBusy) "Working…" else "Dashboard", { state.queueCamShare("dashboard") },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Status", { state.queueCamShare("status") }, Modifier.weight(1f))
                BigButton("Public HTTPS check", { state.queueCamShare("public") },
                    Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Cam website", { state.queueCamSite("site") },
                    Modifier.weight(1f), filled = true)
                BigButton("Site public", { state.queueCamSite("public") },
                    Modifier.weight(1f))
                BigButton("Site status", { state.queueCamSite("status") },
                    Modifier.weight(1f))
            }
            Text("Cam website = cam-site v1.2.2 controller via Bridge " +
                "(allowlist site/public/status); missing controller " +
                "shows PENDING naming cam-site-v1.2.2.zip.",
                color = Mx.Dim, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton("Consented log", { state.queueCamShare("log") }, Modifier.weight(1f))
                BigButton(if (confirmAction == "share-revoke") "TAP AGAIN: REVOKE ALL"
                    else "Revoke all", {
                    if (confirmAction == "share-revoke") { confirmAction = null
                        state.queueCamShare("revoke")
                    } else confirmAction = "share-revoke"
                }, Modifier.weight(1f), color = Mx.Bad)
            }
            val attempts = CamShareLogic.parseAttempts(state.camShareFeedback)
            if (attempts.isNotEmpty()) {
                SectionTitle("Link attempts (stage / reason)")
                attempts.forEach { a ->
                    Text(a.line, color = Mx.Dim, fontSize = 11.sp)
                }
            }
            val devices = CamShareLogic.parseDevices(state.camShareFeedback)
            if (devices.isNotEmpty()) {
                SectionTitle("Connected / viewing devices")
                devices.forEach { d ->
                    Text(d.line, color = if (d.state == "VIEWING") Mx.Phosphor
                        else Mx.Text, fontSize = 11.sp)
                    if (d.state != "REVOKED") {
                        BigButton("Revoke device ${d.id}",
                            { state.queueCamShare("revoke-device", deviceId = d.id) },
                            Modifier.fillMaxWidth(), color = Mx.Bad)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
        if (vs.phase == "NEED TOKEN" || vs.phase == "CONNECT FAILED") {
            Spacer(Modifier.height(10.dp))
            Card(Modifier.fillMaxWidth()) {
                Text("Node token (saved encrypted, never shown again)", color = Mx.Dim, fontSize = 12.sp)
                ActionField("Paste token", paste, { paste = it }, "Connect",
                    { state.verdeConnect(paste.trim()); paste = "" })
            }
        }
        when (seg) {
            "camera" -> {
                SectionTitle("Live camera — snapshot poll 2.5s")
                Card(Modifier.fillMaxWidth()) {
                    val bmp = frame
                    if (bmp != null) Image(bmp.asImageBitmap(), "Verde camera",
                        Modifier.fillMaxWidth().aspectRatio(4f / 3f),
                        contentScale = ContentScale.Crop)
                    else Text(if (vs.phase == "LIVE") "Waiting for frame… $frameMsg"
                        else "CAMERA OFFLINE — connect first", color = Mx.Amber, fontSize = 14.sp)
                    if (frameMsg.isNotBlank() && bmp != null)
                        Text(frameMsg, color = Mx.Amber, fontSize = 11.sp)
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("boost", "balanced", "quality").forEach { mode ->
                        Chip(mode.uppercase(), camMode == mode) {
                            camMode = mode
                            state.verdeCommand("Camera $mode", "/camera/mode?mode=$mode")
                        }
                    }
                }
                vs.status?.let { st ->
                    SectionTitle("Node status")
                    Card(Modifier.fillMaxWidth()) {
                        KV("route", VerdeLogic.routeLabel(vs.base) + " " + vs.base)
                        KV("version", st.optString("version", "?"))
                        KV("battery", st.optJSONObject("battery")?.toString()?.take(120) ?: "?")
                        KV("power", st.optJSONObject("power_opt")?.optString("profile", "?") ?: "?")
                        KV("uptime", st.optLong("uptime_s", -1).let {
                            if (it < 0) "?" else "${it / 3600}h ${(it % 3600) / 60}m" })
                    }
                }
            }
            "node" -> {
                SectionTitle("Node — check + restart + power")
                Card(Modifier.fillMaxWidth()) {
                    KV("phase", vs.phase)
                    KV("route", VerdeLogic.routeLabel(vs.base) + " " + vs.base)
                    KV("version", vs.status?.optString("version", "?") ?: "?")
                    KV("uptime", vs.status?.optLong("uptime_s", -1)?.let {
                        if (it < 0) "?" else "${it / 3600}h ${(it % 3600) / 60}m" } ?: "?")
                    KV("battery", vs.status?.optJSONObject("battery")?.toString()?.take(120) ?: "?")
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
                    "core cam restart via Bridge (manual, one pass).",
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
