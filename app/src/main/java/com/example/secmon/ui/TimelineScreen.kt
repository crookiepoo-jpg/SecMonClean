package com.example.secmon.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun TimelineScreen(state: AppState) {
    var tick by remember { mutableStateOf(0) }
    val events = remember(tick) { state.store.timeline() }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ScreenHeader("Timeline", pillText = "${events.size}", pillColor = Mx.Blue)
        Text("case log · scans, shell, safe mode, console", color = Mx.Dim, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Refresh", { tick++
                state.actionFeedback = "Timeline updated: ${state.store.timeline().size} events." }, Modifier.weight(1f))
            CopyChip("Copy all", events.joinToString("\n") { "${fmt.format(Date(it.ts))} [${it.kind}] ${it.text}" })
        }
        Spacer(Modifier.height(8.dp))
        if (events.isEmpty()) Text("No events yet.", color = Mx.Dim, fontSize = 13.sp)
        LazyColumn(Modifier.weight(1f)) {
            items(events) { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(fmt.format(Date(e.ts)), color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.width(110.dp))
                    Pill(e.kind, Mx.Blue)
                    Spacer(Modifier.width(8.dp))
                    SelectableText(e.text, Mx.Text, 13.sp, modifier = Modifier.weight(1f))
                    CopyChip("Copy", "${fmt.format(Date(e.ts))} [${e.kind}] ${e.text}")
                }
            }
        }
    }
}
