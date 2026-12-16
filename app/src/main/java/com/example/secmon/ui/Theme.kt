package com.example.secmon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Carbon dark mode: 1080 HD carbon-fibre weave, near-black panels, pure-white
 *  high-contrast text, bright cyan/green accents for easy viewing. */
object Mx {
    val Bg = Color(0xFF050708); val Panel = Color(0xF20D1114); val Surface2 = Color(0xFF1A2127)
    val Line = Color(0xFF4A5A66); val Phosphor = Color(0xFF3DFFA8); val Text = Color(0xFFFFFFFF)
    val Dim = Color(0xFFD3DEE6); val Amber = Color(0xFFFFC400); val Bad = Color(0xFFFF5566)
    val Blue = Color(0xFF55C2FF); val Magenta = Color(0xFFFF6BE5); val Orange = Color(0xFFFF9E2C)
    val Violet = Color(0xFFB18CFF); val Cyan = Color(0xFF35D6FF)
    val Glow = Color(0xFF7DEBFF); val Terrain = Color(0xFF06222E)
    val CarbonHi = Color(0xFF2B343C); val CarbonLo = Color(0xFF090D10)
}

/** Procedural 2x2 twill carbon-fibre weave (no bitmap, crisp at 1080 HD).
 *  Subtle tonal cells + diagonal sheen; text stays pure white on top. */
fun Modifier.carbonWeave(base: Color = Mx.Bg, cell: Float = 24f): Modifier = drawBehind {
    drawRect(base)
    var y = 0f; var row = 0
    while (y < size.height) {
        var x = 0f; var col = 0
        while (x < size.width) {
            val hi = (row + col) % 2 == 0
            drawRect(if (hi) Mx.CarbonHi else Mx.CarbonLo,
                Offset(x, y), Size(cell, cell), alpha = 0.62f)
            // fibre sheen: one bright diagonal strand per cell
            drawLine(Mx.Glow.copy(alpha = if (hi) 0.10f else 0.04f),
                Offset(x, y + cell), Offset(x + cell, y), strokeWidth = 2f)
            x += cell; col++
        }
        y += cell; row++
    }
}

@Composable fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.clip(shape).carbonWeave(Mx.Panel, 20f).border(1.dp, Mx.Line, shape).padding(14.dp), content = content)
}
@Composable fun SectionTitle(text: String) =
    Text(text.uppercase(), color = Mx.Cyan, fontSize = 11.sp, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
@Composable fun Pill(text: String, color: Color) =
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Panel.copy(alpha = 0.92f)).border(1.dp, color.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp))
@Composable fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Mx.Phosphor, filled: Boolean = false) {
    Box(modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp))
        .background(if (filled) color else color.copy(alpha = 0.16f))
        .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 14.dp)
        .semantics { contentDescription = text },
        contentAlignment = Alignment.Center) {
        Text(text, color = if (filled) Color(0xFF001018) else color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
@Composable fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(50))
        .background(if (selected) Mx.Phosphor.copy(alpha = 0.22f) else Mx.Surface2)
        .border(1.dp, if (selected) Mx.Phosphor else Mx.Line, RoundedCornerShape(50))
        .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 10.dp)
        .semantics { contentDescription = text }) {
        Text(text, color = if (selected) Mx.Phosphor else Mx.Dim, fontSize = 13.sp)
    }
}
/** Every text field in the app goes through here: explicit white text, visible cursor. */
@Composable fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, singleLine: Boolean = true,
                        onSubmit: (() -> Unit)? = null, imeAction: ImeAction = ImeAction.Send) {
    Column(modifier) {
        Text(label, color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
        BasicTextField(value, onChange, singleLine = singleLine,
            keyboardOptions = KeyboardOptions(imeAction = if (singleLine) imeAction else ImeAction.Default),
            keyboardActions = KeyboardActions(
                onSend = { onSubmit?.invoke() }, onDone = { onSubmit?.invoke() },
                onSearch = { onSubmit?.invoke() }, onGo = { onSubmit?.invoke() }),
            textStyle = TextStyle(color = Mx.Text, fontSize = 16.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(Mx.Cyan),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(Mx.Surface2).border(1.dp, Mx.Line, RoundedCornerShape(10.dp))
                .padding(12.dp).semantics { contentDescription = label })
    }
}

/** Field + big visible action button beside it. No field in SecMon relies on
 *  the keyboard alone to submit — the button is always on screen. */
@Composable fun ActionField(label: String, value: String, onChange: (String) -> Unit,
                          actionLabel: String, onAction: () -> Unit,
                          modifier: Modifier = Modifier, imeAction: ImeAction = ImeAction.Send) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom) {
        Field(label, value, onChange, Modifier.weight(1f), onSubmit = onAction, imeAction = imeAction)
        BigButton(actionLabel, onAction, Modifier.width(104.dp).height(56.dp), filled = true)
    }
}

/** Selectable text: long-press to highlight, drag handles, Copy. Used for
 *  output/findings/reports/details. Drag-reorder stays on ⠿ handles/tiles,
 *  never on these text areas, so the two gestures don't fight. */
@Composable fun SelectableText(text: String, color: Color = Mx.Text, fontSize: androidx.compose.ui.unit.TextUnit = 13.sp,
                             fontFamily: FontFamily? = null, modifier: Modifier = Modifier) {
    SelectionContainer(modifier) {
        Text(text, color = color, fontSize = fontSize, fontFamily = fontFamily)
    }
}

/** Explicit copy button with ✓ feedback. Copies exactly [text]. */
@Composable fun CopyChip(label: String, text: String) {
    val clipboard = LocalClipboardManager.current
    var done by remember(text) { mutableStateOf(false) }
    Chip(if (done) "✓ Copied" else label, done) {
        clipboard.setText(AnnotatedString(text)); done = true
    }
}
@Composable fun KV(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, color = Mx.Dim, fontSize = 12.sp, modifier = Modifier.weight(0.38f))
        SelectionContainer(Modifier.weight(0.62f)) {
            Text(v, color = Mx.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
