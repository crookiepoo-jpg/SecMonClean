package com.example.secmon.ui

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.compose.runtime.*
import com.example.secmon.core.*
import com.example.secmon.data.Store
import java.io.File

/** One state holder, hoisted to MainActivity. Screens are stateless readers + callbacks. */
class AppState(ctx: Context) {
    val store = Store(ctx)
    val scanner = Scanner(ctx)
    val vault = Vault(ctx)
    val bridge = Bridge(store, File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "secmon-bridge"))
    var signals by mutableStateOf<List<Signal>>(emptyList())
    var statuses by mutableStateOf<List<SourceStatus>>(emptyList())
    var scanning by mutableStateOf(store.scanOn)
    var safeMode by mutableStateOf(store.safeMode)
    var consoleOut by mutableStateOf("SecMon clean 1.0. Type help.")
    var panel by mutableStateOf<String?>(null) // vault | netcore | apk | safe
    private val appCtx = ctx.applicationContext

    fun refresh() {
        scanner.scanOnce {
            val approved = store.approvedIds
            signals = scanner.signals.map { it.copy(approved = it.id in approved) }
            statuses = scanner.statuses
        }
    }
    fun updateScanning(on: Boolean) {
        scanning = on; store.scanOn = on
        val intent = Intent(appCtx, ScanService::class.java)
        if (on) { appCtx.startForegroundService(intent); scanner.startBle(); refresh() }
        else { appCtx.stopService(intent); scanner.stopBle() }
        store.log("scan", if (on) "scanning on" else "scanning off")
    }
    fun updateSafeMode(on: Boolean) {
        safeMode = on; store.safeMode = on
        store.log("safe", if (on) "Safe Mode ON" else "Safe Mode off")
    }
    fun approve(id: String) {
        store.approvedIds = store.approvedIds + id
        signals = signals.map { if (it.id == id) it.copy(approved = true) else it }
    }
    fun runConsole(raw: String): String {
        val cmd = raw.trim()
        val out = when {
            cmd == "help" -> "bridge status · shell run <cmd> · shell cancel · shell ping · token rotate · scan status · net status · lan list · help"
            cmd == "bridge status" -> bridge.status()
            cmd == "shell ping" -> bridge.enqueue("echo pong").let { "queued ${it.id} (helper must be polling)" }
            cmd.startsWith("shell run ") -> bridge.enqueue(cmd.removePrefix("shell run ")).let { "queued ${it.id}" }
            cmd == "shell cancel" -> bridge.cancel(null)
            cmd == "token rotate" -> { store.rotateToken(); "token rotated — old token dead. Tap [copy token], then Termux clipboard one-liner." }
            cmd == "scan status" -> statuses.joinToString("\n") { "${it.name}: ${it.state} — ${it.detail}" }.ifBlank { "no scan yet" }
            cmd == "net status" -> "${signals.size} signals · " + signals.groupBy { it.source }.entries.joinToString { "${it.key} ${it.value.size}" }
            cmd == "lan list" -> signals.filter { it.source == Source.LAN }.joinToString("\n") { "${it.label} ${it.detail}" }.ifBlank { "no LAN hosts yet" }
            cmd.isBlank() -> ""
            else -> "unknown command: $cmd — try help"
        }
        consoleOut = "> $cmd\n$out"
        store.log("console", cmd)
        return out
    }
}
