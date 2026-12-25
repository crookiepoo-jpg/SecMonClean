package com.example.secmon.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.secmon.core.LayoutLogic
import kotlinx.coroutines.delay

/**
 * Console. Layout rule (v1.2.1 fix): command field + big RUN button pinned
 * directly under the header, always on screen above the keyboard — never
 * pushed off the bottom by the chip list. Tap a chip = runs it now.
 * Long-press drag reorder lives behind "Reorder chips" so the tall list
 * can't bury the input again. Output text is selectable (long-press to
 * highlight/copy); Copy all + Share sit above it.
 */
@Composable
fun ConsoleScreen(state: AppState) {
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    var history by remember { mutableStateOf<List<String>>(emptyList()) }
    var cursor by remember { mutableStateOf(-1) }
    var showReorder by remember { mutableStateOf(false) }
    var bridgeLine by remember { mutableStateOf(state.bridge.status()) }
    var lastJobShown by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val outScroll = rememberScrollState()

    fun run(cmd: String) {
        val c = cmd.trim()
        if (c.isBlank()) return
        history = LayoutLogic.pushHistory(history, c)
        cursor = -1
        state.runConsole(c) // echoes "> cmd" + output into consoleOut
        input = ""
    }
    fun copyAll() {
        val cm = ctx.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("secmon console", state.consoleOut))
        copied = true
    }

    LaunchedEffect(Unit) {
        while (true) {
            bridgeLine = state.bridge.status()
            val done = state.bridge.jobs.lastOrNull { it.state == "done" }
            if (done != null && done.id != lastJobShown && state.consoleOut.contains(done.id)) {
                lastJobShown = done.id
                state.consoleOut += "\nexit ${done.exit}\n${done.output.take(4000)}"
            }
            delay(1500)
        }
    }
    LaunchedEffect(state.consoleOut) { outScroll.animateScrollTo(outScroll.maxValue) }

    Column(Modifier.fillMaxSize().imePadding().padding(16.dp)) {
        ScreenHeader("Console", bridgeLine,
            pillText = if (state.bridge.running) "BRIDGE ON" else "BRIDGE OFF",
            pillColor = if (state.bridge.running) Mx.Phosphor else Mx.Dim)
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
        Spacer(Modifier.height(10.dp))
        ActionField("Command (full Termux syntax via shell run …)", input, { input = it },
            "▶ RUN", { run(input) })
        Text("Tap RUN or keyboard Send · tap a chip to run it · long-press output to highlight/copy",
            color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            state.chipOrder.forEach { c -> Chip("▶ $c", false) { run(c) } }
            Chip("shell run …", false) { input = "shell run " }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Chip("↑ Prev", false) {
                cursor = LayoutLogic.historyCursor(cursor, 1, history.size)
                input = LayoutLogic.historyAt(history, cursor)
            }
            Chip("↓ Next", false) {
                cursor = LayoutLogic.historyCursor(cursor, -1, history.size)
                input = LayoutLogic.historyAt(history, cursor)
            }
            Chip(if (copied) "✓ Copied" else "Copy all", copied) { copyAll() }
            Chip("Share", false) {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "SecMon console output")
                    putExtra(Intent.EXTRA_TEXT, state.consoleOut)
                }
                ctx.startActivity(Intent.createChooser(send, "Share console output"))
            }
            Chip("Clear output", false) { state.consoleOut = ""; copied = false }
            Chip(if (showReorder) "Done reordering" else "⠿ Reorder chips", showReorder) {
                showReorder = !showReorder
            }
            history.take(5).forEach { h -> Chip("↻ $h", false) { run(h) } }
        }
        if (showReorder) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.height(220.dp).verticalScroll(rememberScrollState())) {
                ReorderableColumn(state.chipOrder, key = { it }, itemHeightDp = 44,
                    onMove = { f, t -> state.reorder("chips", f, t) }) { c ->
                    Row(Modifier.fillMaxSize().clickable { run(c) },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("⠿  $c", color = Mx.Phosphor, fontSize = 14.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        var helpQuery by remember { mutableStateOf("") }
        val allCmds = listOf("setup", "layout reset", "pentest", "bridge status", "shell run <cmd>",
            "shell cancel", "shell ping", "token rotate", "scan status", "net status", "lan list", "help")
        val shownCmds = allCmds.filter { helpQuery.isBlank() || it.contains(helpQuery, true) }
        ActionField("Search commands / help", helpQuery, { helpQuery = it }, "Go", {
            val first = shownCmds.firstOrNull()
            when {
                first == null -> state.consoleOut = "no command matches \"$helpQuery\" — try: bridge, shell, scan, setup"
                first.contains("<cmd>") -> input = "shell run "
                else -> run(first)
            }
        }, imeAction = ImeAction.Search)
        if (shownCmds.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shownCmds.forEach { c ->
                    Chip(c, false) {
                        if (c.contains("<cmd>")) input = "shell run " else run(c)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth().background(Mx.Panel).padding(10.dp)) {
            SelectionContainer {
                Text(state.consoleOut, color = Mx.Phosphor, fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.verticalScroll(outScroll))
            }
        }
    }
}
