package com.example.secmon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/**
 * Long-press drag to reorder a vertical list. Lift = scale + shadow + haptic,
 * neighbours swap live as you cross them, order persists via onMove.
 * Tap still works normally (drag only after long-press).
 */
@Composable
fun <T> ReorderableColumn(
    items: List<T>,
    key: (T) -> String,
    itemHeightDp: Int = 64,
    onMove: (from: Int, to: Int) -> Unit,
    content: @Composable (T) -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    var dragIndex by remember { mutableStateOf(-1) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    val itemPx = with(density) { itemHeightDp.dp.toPx() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { index, item ->
            val currentIndex by rememberUpdatedState(index)
            val dragging = index == dragIndex
            Box(
                Modifier.fillMaxWidth().height(itemHeightDp.dp)
                    .zIndex(if (dragging) 2f else 0f)
                    .offset { IntOffset(0, if (dragging) dragOffsetY.roundToInt() else 0) }
                    .scale(if (dragging) 1.03f else 1f)
                    .shadow(if (dragging) 10.dp else 0.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (dragging) Mx.Surface2 else Mx.Panel)
                    .border(1.dp, if (dragging) Mx.Phosphor else Mx.Line, RoundedCornerShape(12.dp))
                    .semantics { contentDescription = "${key(item)} — long-press and drag to reorder" }
                    .pointerInput(key(item), items.size) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                dragIndex = currentIndex; dragOffsetY = 0f
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragEnd = { dragIndex = -1; dragOffsetY = 0f },
                            onDragCancel = { dragIndex = -1; dragOffsetY = 0f },
                        ) { change, drag ->
                            change.consume()
                            if (dragIndex < 0) return@detectDragGesturesAfterLongPress
                            dragOffsetY += drag.y
                            val target = (dragIndex + (dragOffsetY / itemPx).roundToInt())
                                .coerceIn(0, items.lastIndex)
                            if (target != dragIndex) {
                                onMove(dragIndex, target)
                                dragOffsetY -= (target - dragIndex) * itemPx
                                dragIndex = target
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) { content(item) }
        }
    }
    Text("Long-press and drag to reorder · order is saved", color = Mx.Dim, fontSize = 11.sp,
        modifier = Modifier.padding(top = 6.dp))
}
