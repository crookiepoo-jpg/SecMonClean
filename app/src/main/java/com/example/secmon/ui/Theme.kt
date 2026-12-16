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

/** Bright tactical satellite theme: pale terrain, navy text, cyan borders, translucent panels; daylight readable. */
object Mx {
    val Bg = Color(0xFFEAF4F8); val Panel = Color(0xE6F7FCFF); val Surface2 = Color(0xFFDCEEF6)
    val Line = Color(0xFF1687B8); val Phosphor = Color(0xFF007FA8); val Text = Color(0xFF082A42)
    val Dim = Color(0xFF416A80); val Amber = Color(0xFFB96A00); val Bad = Color(0xFFD92D3A)
    val Blue = Color(0xFF0077C8); val Magenta = Color(0xFF0097B8); val Orange = Color(0xFFC46A00)
    val Violet = Color(0xFF2478B8); val Cyan = Color(0xFF008FB8)
    val Glow = Color(0xFF55D8F5); val Terrain = Color(0xFFBFE6F2)
}

@Composable fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.clip(shape).background(Mx.Panel).border(1.dp, Mx.Line.copy(alpha = 0.85f), shape).padding(14.dp), content = content)
}
@Composable fun SectionTitle(text: String) =
    Text(text.uppercase(), color = Mx.Cyan, fontSize = 11.sp, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
@Composable fun Pill(text: String, color: Color) =
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Bg.copy(alpha = 0.72f)).border(1.dp, color.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp))
@Composable fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Mx.Phosphor, filled: Boolean = false) {
    Box(modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp))
        .background(if (filled) color else color.copy(alpha = 0.16f))
        .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
        .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 14.dp)
        .semantics { contentDescription = text },
        contentAlignment = Alignment.Center) {
        Text(text, color = if (filled) Color.White else color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
