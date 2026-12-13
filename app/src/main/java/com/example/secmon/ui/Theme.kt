package com.example.secmon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Single source of theme tokens. Pro-dark mint-on-black, restrained. */
object Mx {
    val Bg = Color(0xFF050807); val Panel = Color(0xFF0C1210); val Surface2 = Color(0xFF14201B)
    val Line = Color(0xFF234036); val Phosphor = Color(0xFF3DFFA8); val Text = Color(0xFFE8F5EE)
    val Dim = Color(0xFF9FB8AD); val Amber = Color(0xFFFFC24D); val Bad = Color(0xFFFF5A5A)
    val Blue = Color(0xFF4DC3FF)
}

@Composable fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.clip(shape).background(Mx.Panel).border(1.dp, Mx.Line, shape).padding(14.dp), content = content)
}
@Composable fun SectionTitle(text: String) =
    Text(text.uppercase(), color = Mx.Dim, fontSize = 11.sp, letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
@Composable fun Pill(text: String, color: Color) =
    Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp))
@Composable fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Mx.Phosphor) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.16f))
        .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
        .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 14.dp)
        .semantics { contentDescription = text }) {
        Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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
@Composable fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    Column(modifier) {
        Text(label, color = Mx.Dim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
        BasicTextField(value, onChange, singleLine = singleLine,
            textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(Mx.Phosphor),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(Mx.Surface2).border(1.dp, Mx.Line, RoundedCornerShape(10.dp))
                .padding(12.dp).semantics { contentDescription = label })
    }
}
@Composable fun KV(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, color = Mx.Dim, fontSize = 12.sp, modifier = Modifier.weight(0.38f))
        Text(v, color = Mx.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.62f))
    }
}
