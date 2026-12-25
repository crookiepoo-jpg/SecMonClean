package com.example.secmon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Noir: near-black surfaces, silver type, crimson as the only accent.
 *  Green / amber / red / cyan are reserved for status, never decoration. */
object Mx {
    val Bg = Color(0xFF0A0A0B); val Panel = Color(0xFF111113); val Surface2 = Color(0xFF232327)
    val Line = Color(0xFF34343A); val Phosphor = Color(0xFF5FD6A0); val Text = Color(0xFFF5F5F6)
    val Dim = Color(0xFFB4B4BC); val Amber = Color(0xFFF2B84B); val Bad = Color(0xFFFF6B70)
    val Blue = Color(0xFF8DB8E8); val Magenta = Color(0xFFD9A0D0); val Orange = Color(0xFFF0A060)
    val Violet = Color(0xFFB7A6E6); val Cyan = Color(0xFFA9D3E0)
    val Glow = Color(0xFFD5E6EC); val Terrain = Color(0xFF12171A)
    val CarbonHi = Color(0xFF2A2A2F); val CarbonLo = Color(0xFF0E0E10)
    val Stripe = Color(0xFFC8102E); val StripeHi = Color(0xFFFF6277); val StripeLo = Color(0xFF7A0A1C)
    val Honey = Stripe; val Pink = StripeHi; val Matte = Color(0xFF18181B)
}

/** CORE design system: one source for every screen. Change a value here
 *  and it changes everywhere. */
object CoreStyle {
    // spacing / shape
    val ScreenPadding = 16.dp; val Gap = 8.dp; val GapLg = 10.dp
    val CardRadius = 20.dp; val ChipRadius = 24.dp; val MetricRadius = 20.dp
    val FieldRadius = 14.dp; val CardPadding = 16.dp
    // type scale (Scan tab)
    val Title = 28.sp; val Subtitle = 13.sp; val CardTitle = 16.sp
    val RowTitle = 15.sp; val Body = 14.sp; val Detail = 12.sp
    val Caption = 12.sp; val ButtonText = 15.sp; val ChipText = 13.sp
    val SectionLabel = 16.sp; val MetricValue = 26.sp
    // semantic colours
    val TitleColor = Mx.Text; val BodyColor = Mx.Text
    val DetailColor = Mx.Dim; val DetectedColor = Mx.Cyan
    val WayInColor = Mx.Amber; val OkColor = Mx.Phosphor
    val WarnColor = Mx.Amber; val BadColor = Mx.Bad
    val Accent = Mx.Stripe; val AccentHi = Mx.StripeHi
}

private val ACRONYMS = setOf("CORE", "BLE", "NFC", "LAN", "WAN", "OSINT", "TV",
    "ADB", "RF", "HUB", "APK", "GATT", "BT", "HCI", "SMP", "FTP", "IP", "OS")
/** All-caps titles become sentence case; acronyms stay. */
internal fun displayTitle(s: String): String =
    if (s != s.uppercase()) s else s.split(" ")
        .joinToString(" ") { if (it in ACRONYMS) it else it.lowercase() }
        .replaceFirstChar { it.uppercase() }

/** Scan-tab screen header for every tab: phosphor uppercase title +
 *  optional verdict Pill right, Dim subtitle under. One layout everywhere. */
@Composable fun ScreenHeader(title: String, subtitle: String = "",
                           pillText: String? = null,
                           pillColor: Color = CoreStyle.OkColor) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Text(displayTitle(title), color = CoreStyle.TitleColor,
            fontSize = CoreStyle.Title, fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f, fill = false))
        if (pillText != null) Pill(pillText, pillColor)
    }
    if (subtitle.isNotBlank())
        Text(subtitle, color = CoreStyle.DetailColor, fontSize = CoreStyle.Subtitle)
}

/** Scan-tab empty state: amber body text inside the caller's Card. */
@Composable fun EmptyText(text: String) =
    Text(text, color = CoreStyle.WarnColor, fontSize = CoreStyle.Body)

/** Flat surface. Name kept: every screen already calls it. */
fun Modifier.carbonWeave(base: Color = Mx.Bg, cell: Float = 24f): Modifier = background(base)
@Composable fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(CoreStyle.CardRadius)
    Column(modifier.clip(shape).background(Mx.Matte)
        .padding(CoreStyle.CardPadding), content = content)
}

/** Small status dot: green up, amber unknown/warn, red exposed/down. */
@Composable fun StatusDot(color: Color) =
    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(color))

/** Confidence bar for identity rows: fraction 0..1, tier colour. */
@Composable fun ConfidenceBar(fraction: Float, color: Color = Mx.Phosphor) {
    val f = fraction.coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Mx.Surface2)) {
        Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
    }
}

/** Metric box: label on top, big value, one-line detail. Scan/Home headers. */
@Composable fun MetricBox(label: String, value: String, detail: String,
                        color: Color = Mx.Phosphor, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(CoreStyle.MetricRadius)
    Column(modifier.clip(shape).background(Mx.Matte).padding(14.dp)) {
        Text(label, color = CoreStyle.DetailColor, fontSize = CoreStyle.Caption,
            fontWeight = FontWeight.Medium, maxLines = 1)
        Text(value, color = color, fontSize = CoreStyle.MetricValue, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(detail, color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
    }
}
@Composable fun SectionTitle(text: String) =
    Row(Modifier.padding(top = 18.dp, bottom = 6.dp).semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(displayTitle(text), color = CoreStyle.BodyColor, fontSize = CoreStyle.SectionLabel,
            fontWeight = FontWeight.SemiBold)
    }
@Composable fun Pill(text: String, color: Color) =
    Text(text, color = color, fontSize = CoreStyle.Detail, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp))
@Composable fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Mx.Phosphor, filled: Boolean = false) {
    val shape = RoundedCornerShape(CoreStyle.CardRadius)
    Box(modifier.heightIn(min = 58.dp).clip(shape)
        .background(if (filled) Mx.Stripe else Mx.Surface2)
        .clickable(role = Role.Button) { onClick() }
        .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = if (filled || color == Mx.Phosphor || color == Mx.Cyan) CoreStyle.BodyColor else color, fontSize = CoreStyle.ButtonText,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
    }
}
@Composable fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(CoreStyle.ChipRadius)
    Box(Modifier.heightIn(min = 48.dp).clip(shape)
        .background(if (selected) Mx.Text else Mx.Surface2)
        .selectable(selected = selected, role = Role.Tab) { onClick() }
        .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = if (selected) Mx.Bg else CoreStyle.DetailColor, fontSize = CoreStyle.ChipText,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 2)
    }
}
/** Every text field in the app goes through here: explicit white text, visible cursor. */
@Composable fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, singleLine: Boolean = true,
                        onSubmit: (() -> Unit)? = null, imeAction: ImeAction = ImeAction.Send) {
    Column(modifier) {
        Text(label, color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail, modifier = Modifier.padding(bottom = 4.dp).clearAndSetSemantics { })
        BasicTextField(value, onChange, singleLine = singleLine,
            keyboardOptions = KeyboardOptions(imeAction = if (singleLine) imeAction else ImeAction.Default),
            keyboardActions = KeyboardActions(
                onSend = { onSubmit?.invoke() }, onDone = { onSubmit?.invoke() },
                onSearch = { onSubmit?.invoke() }, onGo = { onSubmit?.invoke() }),
            textStyle = TextStyle(color = Mx.Text, fontSize = 16.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(Mx.StripeHi),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(CoreStyle.FieldRadius))
                .background(Mx.Surface2).border(1.dp, Mx.Line, RoundedCornerShape(CoreStyle.FieldRadius))
                .padding(12.dp).semantics { contentDescription = label })
    }
}

/** Field + big visible action button beside it. No field in SecMon relies on
 *  the keyboard alone to submit — the button is always on screen. */
@Composable fun ActionField(label: String, value: String, onChange: (String) -> Unit,
                          actionLabel: String, onAction: () -> Unit,
                          modifier: Modifier = Modifier, imeAction: ImeAction = ImeAction.Send) {
    // Submitting closes the keyboard, so the result is not hidden behind it.
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val submit = { focus.clearFocus(); onAction() }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom) {
        Field(label, value, onChange, Modifier.weight(1f), onSubmit = submit, imeAction = imeAction)
        BigButton(actionLabel, submit, Modifier.width(104.dp).height(56.dp), filled = true)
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
    // Stacked label+value: weighted Row inside Card Column rendered blank
    // labels + huge gaps on Devices (v3.5.3 screenshot). Compact, visible.
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, color = Mx.Phosphor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        SelectionContainer {
            Text(v, color = Mx.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
