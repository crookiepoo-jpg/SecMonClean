package com.example.secmon.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import kotlinx.coroutines.delay

@Composable
fun ConsoleScreen(state: AppState) {
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    var bridgeLine by remember { mutableStateOf(state.bridge.status()) }
    LaunchedEffect(Unit) {
        while (true) {
            bridgeLine = state.bridge.status()
            val done = state.bridge.jobs.lastOrNull { it.state == "done" }
            if (done != null && state.consoleOut.contains(done.id) && !state.consoleOut.contains("exit")) {
                state.consoleOut += "\nexit ${done.exit}\n${done.output.take(4000)}"
            }
            delay(1500)
        }
    }
    Column(Modifier.fillMaxSize().imePadding().padding(16.dp)) {
        Text("Console", color = Mx.Phosphor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(bridgeLine, color = Mx.Dim, fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Copy token", {
                val cm = ctx.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("secmon token", state.store.token()))
                state.consoleOut = "token copied — Termux: termux-clipboard-get | tr -d '\\n' > ~/.secmon_token && chmod 600 ~/.secmon_token"
            }, Modifier.weight(1f))
            BigButton(if (state.bridge.running) "Bridge ON" else "Bridge OFF", {
                if (state.bridge.running) { state.bridge.stop(); state.store.bridgeOn = false }
                else { state.bridge.start(); state.store.bridgeOn = true }
            }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        var helpQuery by remember { mutableStateOf("") }
        Field("Search commands / help", helpQuery, { helpQuery = it })
        Spacer(Modifier.height(6.dp))
        val allCmds = listOf("setup", "layout reset", "pentest", "bridge status", "shell run <cmd>",
            "shell cancel", "shell ping", "token rotate", "scan status", "net status", "lan list", "help")
        val shownCmds = allCmds.filter { helpQuery.isBlank() || it.contains(helpQuery, true) }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            shownCmds.forEach { c -> Chip(c, input == c) { input = c.removeSuffix(" <cmd>") + if (c.contains("<cmd>")) " " else "" } }
        }
        if (shownCmds.isEmpty()) Text("No command matches — try: bridge, shell, scan, setup", color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Text("Quick chips — long-press drag to reorder", color = Mx.Dim, fontSize = 11.sp)
        ReorderableColumn(state.chipOrder, key = { it }, itemHeightDp = 44,
            onMove = { f, t -> state.reorder("chips", f, t) }) { c ->
            Row(Modifier.fillMaxSize().clickable { input = c },
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("⠿  $c", color = Mx.Phosphor, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth().background(Mx.Panel).padding(10.dp)) {
            Text(state.consoleOut, color = Mx.Phosphor, fontSize = 13.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.verticalScroll(rememberScrollState()))
        }
        Spacer(Modifier.height(8.dp))
        Field("Command (full Termux syntax via shell run …)", input, { input = it })
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Run", { state.runConsole(input); input = "" }, Modifier.weight(1f))
            BigButton("Clear", { input = ""; state.consoleOut = "" }, Modifier.weight(1f))
        }
    }
}
