package com.example.secmon.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.secmon.core.LayoutLogic
import kotlinx.coroutines.delay

fun permGranted(ctx: Context, perm: String): Boolean =
    ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

fun corePermsOk(ctx: Context): Boolean =
    permGranted(ctx, Manifest.permission.ACCESS_FINE_LOCATION) &&
        (Build.VERSION.SDK_INT < 31 || permGranted(ctx, Manifest.permission.BLUETOOTH_SCAN))

/**
 * Plug-and-play first-run wizard. One thing at a time, plain why, auto-skips
 * anything already set up, no typing secrets (clipboard token install).
 */
@Composable
fun SetupScreen(state: AppState) {
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var tv by remember { mutableStateOf(state.store.tvEndpoint) }
    val refreshTick = tick
    LaunchedEffect(Unit) { while (true) { tick++; delay(2000) } }
    val helperAlive = state.bridge.helperLastSeen > 0 &&
        System.currentTimeMillis() - state.bridge.helperLastSeen < 120_000
    val stepsDone = listOf(
        permGranted(ctx, Manifest.permission.ACCESS_FINE_LOCATION),
        Build.VERSION.SDK_INT < 31 || permGranted(ctx, Manifest.permission.BLUETOOTH_SCAN),
        permGranted(ctx, Manifest.permission.READ_PHONE_STATE),
        Build.VERSION.SDK_INT < 33 || permGranted(ctx, Manifest.permission.POST_NOTIFICATIONS),
        state.scanning,
        state.bridge.running && helperAlive,
        state.store.tvEndpoint.isNotBlank(),
        state.pentestScopeConfirmed,
    )
    var step by remember { mutableStateOf(LayoutLogic.firstPendingStep(stepsDone).let { if (it < 0) 7 else it }) }
    val titles = listOf("Location", "Bluetooth scan", "Phone state", "Notifications",
        "Scanning on", "Termux bridge", "TV Agent (optional)", "Pentest scope")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ScreenHeader("Setup") }
            Chip("Skip setup", false) { state.finishSetup() }
        }
        Text("Plug-and-play: one step at a time, done steps are skipped automatically. " +
            "Step ${step + 1} of ${titles.size} · ${stepsDone.count { it }} already done.",
            color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            titles.indices.forEach { i ->
                Pill(if (stepsDone[i]) "✓" else "${i + 1}", if (i == step) Mx.Phosphor else Mx.Dim)
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Text(titles[step], color = Mx.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            when (step) {
                0 -> {
                    Text("Why: Wi-Fi scan results and the OSINT map need location on Android. " +
                        "It stays on this phone.", color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    if (stepsDone[0]) Text("✓ Granted", color = Mx.Phosphor, fontSize = 14.sp)
                    else BigButton("Grant location", {
                        state.requestPerms(listOf(Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION))
                    }, Modifier.fillMaxWidth())
                }
                1 -> {
                    Text("Why: BLE beacons/devices nearby. No pairing, no connecting — listen only.",
                        color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    if (stepsDone[1]) Text("✓ Granted / not needed", color = Mx.Phosphor, fontSize = 14.sp)
                    else BigButton("Grant Bluetooth scan", {
                        if (Build.VERSION.SDK_INT >= 31)
                            state.requestPerms(listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT))
                    }, Modifier.fillMaxWidth())
                }
                2 -> {
                    Text("Why: Network Core carrier/SIM readout. Optional — everything else works without it.",
                        color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    if (stepsDone[2]) Text("✓ Granted", color = Mx.Phosphor, fontSize = 14.sp)
                    else BigButton("Grant phone state", {
                        state.requestPerms(listOf(Manifest.permission.READ_PHONE_STATE))
                    }, Modifier.fillMaxWidth())
                }
                3 -> {
                    Text("Why: scan service + Safe Mode notifications. Optional but recommended.",
                        color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    if (stepsDone[3]) Text("✓ Granted / not needed", color = Mx.Phosphor, fontSize = 14.sp)
                    else BigButton("Grant notifications", {
                        if (Build.VERSION.SDK_INT >= 33)
                            state.requestPerms(listOf(Manifest.permission.POST_NOTIFICATIONS))
                    }, Modifier.fillMaxWidth())
                }
                4 -> {
                    Text("Scanning on by default: Wi-Fi/BLE/cell/LAN with per-source status on Home. " +
                        "Turn it off anytime from Home.", color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    BigButton(if (state.scanning) "✓ Scanning ON" else "Start scanning",
                        { state.updateScanning(true) }, Modifier.fillMaxWidth())
                }
                5 -> {
                    Text("Straight Termux bridge: full shell syntax + jadx from SecMon. " +
                        "No typing the token — copy it, install from clipboard in Termux.",
                        color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(state.bridge.status(), color = Mx.Phosphor, fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(8.dp))
                    BigButton("Copy token", {
                        val cm = ctx.getSystemService(ClipboardManager::class.java)
                        cm.setPrimaryClip(ClipData.newPlainText("secmon token", state.store.token()))
                        if (!state.bridge.running) { state.bridge.start(); state.store.bridgeOn = true }
                    }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("Termux:\ntermux-clipboard-get | tr -d '\\n' > ~/.secmon_token && chmod 600 ~/.secmon_token\n" +
                        "bash ~/termux-bridge.sh --doctor\ntmux new -s secbridge 'bash ~/termux-bridge.sh'",
                        color = Mx.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    if (helperAlive) Text("✓ Helper alive — bridge ready", color = Mx.Phosphor, fontSize = 14.sp)
                }
                6 -> {
                    Text("Optional: TV Agent source-change notifications endpoint. " +
                        "Leave blank to skip — nothing breaks.", color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    var tvSaved by remember { mutableStateOf(false) }
                    ActionField("TV endpoint (e.g. http://192.168.4.28:8787/tv-event)", tv, { tv = it; tvSaved = false },
                        "Save", { state.store.tvEndpoint = tv; tvSaved = true },
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done)
                    if (tvSaved) Text("✓ Endpoint saved", color = Mx.Phosphor, fontSize = 12.sp)
                }
                else -> {
                    Text("Pentest runs only against your own LAN, scope confirmed each time. " +
                        "Detection + fixes, no exploitation.", color = Mx.Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Chip(if (state.pentestScopeConfirmed) "✓ Scope confirmed: my own LAN"
                        else "Confirm scope: my own LAN", state.pentestScopeConfirmed) {
                        state.pentestScopeConfirmed = !state.pentestScopeConfirmed
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Back", { if (step > 0) step-- }, Modifier.weight(1f))
            if (step < titles.lastIndex) {
                BigButton(if (stepsDone[step]) "Next (done ✓)" else "Skip / Next",
                    { step++ }, Modifier.weight(1f))
            } else {
                BigButton("Finish setup", { state.finishSetup() }, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Re-run anytime: Home → Setup, or Console: setup. Layout: long-press drag tiles/nav/chips; " +
            "Home has Undo/Reset layout.", color = Mx.Dim, fontSize = 11.sp)
    }
}
