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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** Carbon + red stripe: black carbon weave, glossy red diagonal stripe accent
 *  (photo ref), pure-white high-contrast text. Cyan/green keep signal meaning. */
object Mx {
    val Bg = Color(0xFF050708); val Panel = Color(0xF20D1114); val Surface2 = Color(0xFF1A2127)
    val Line = Color(0xFF4A5A66); val Phosphor = Color(0xFF3DFFA8); val Text = Color(0xFFFFFFFF)
    val Dim = Color(0xFFD3DEE6); val Amber = Color(0xFFFFC400); val Bad = Color(0xFFFF5566)
    val Blue = Color(0xFF55C2FF); val Magenta = Color(0xFFFF6BE5); val Orange = Color(0xFFFF9E2C)
    val Violet = Color(0xFFB18CFF); val Cyan = Color(0xFF35D6FF)
    val Glow = Color(0xFF7DEBFF); val Terrain = Color(0xFF06222E)
    val CarbonHi = Color(0xFF2B343C); val CarbonLo = Color(0xFF090D10)
    val Stripe = Color(0xFFE0112B); val StripeHi = Color(0xFFFF6B6B); val StripeLo = Color(0xFF7A0014)
    val Honey = Color(0xFFFF2038); val Pink = Color(0xFFFF4D6D); val Matte = Color(0xF20A0A0C)
}

/** CORE design system (v3.7.1) — CSS-like single source, extracted from the
 *  Scan tab (Digest), Cody's reference layout: phosphor 24sp header + verdict
 *  Pill, Dim 12sp subtitle, MetricBox row, SectionTitle, carbon Card,
 *  coloured row title / Dim detail / Cyan detected / Amber way-in.
 *  Every screen (Home/Verde/Devices/Exec/Pentest/Map/Network/Packet/Panels/
 *  Setup/Timeline) and the float widget use these tokens/components only —
 *  change a value here, it changes everywhere. Carbon/red, high contrast. */
object CoreStyle {
    // spacing / shape
    val ScreenPadding = 16.dp; val Gap = 8.dp; val GapLg = 10.dp
    val CardRadius = 16.dp; val ChipRadius = 12.dp; val MetricRadius = 14.dp
    val FieldRadius = 14.dp; val CardPadding = 16.dp
    // type scale (Scan tab)
    val Title = 24.sp; val Subtitle = 12.sp; val CardTitle = 15.sp
    val RowTitle = 14.sp; val Body = 13.sp; val Detail = 11.sp
    val Caption = 10.sp; val ButtonText = 15.sp; val ChipText = 13.sp
    val SectionLabel = 12.sp; val MetricValue = 20.sp
    // semantic colours
    val TitleColor = Mx.Phosphor; val BodyColor = Mx.Text
    val DetailColor = Mx.Dim; val DetectedColor = Mx.Cyan
    val WayInColor = Mx.Amber; val OkColor = Mx.Phosphor
    val WarnColor = Mx.Amber; val BadColor = Mx.Bad
    val Accent = Mx.Stripe; val AccentHi = Mx.StripeHi
}

/** Scan-tab screen header for every tab: phosphor uppercase title +
 *  optional verdict Pill right, Dim subtitle under. One layout everywhere. */
@Composable fun ScreenHeader(title: String, subtitle: String = "",
                           pillText: String? = null,
                           pillColor: Color = CoreStyle.OkColor) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), color = CoreStyle.TitleColor,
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

/** Procedural 2x2 twill carbon-fibre weave (no bitmap, crisp at 1080 HD).
 *  Subtle tonal cells + diagonal sheen; text stays pure white on top. */
fun Modifier.carbonWeave(base: Color = Mx.Bg, cell: Float = 24f): Modifier = drawWithCache {
    val brush = carbonTile(cell)
    val glow = Brush.radialGradient(
        listOf(Mx.Honey.copy(alpha = 0.16f), Color.Transparent),
        center = Offset(size.width / 2f, size.height / 2f),
        radius = maxOf(size.width, size.height) * 0.62f)
    onDrawBehind { drawRect(base); drawRect(brush); drawRect(glow) }
}

private val carbonTiles = java.util.concurrent.ConcurrentHashMap<Float, ShaderBrush>()
/** Weave tile, drawn once per cell size and shared by every card. */
private fun carbonTile(cell: Float): ShaderBrush = carbonTiles.getOrPut(cell) {
    // 240 is a whole number of weave periods for 20px and 24px cells: no seams.
    val tilePx = 240
    val bmp = android.graphics.Bitmap.createBitmap(tilePx, tilePx,
        android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    fun argb(col: Color, a: Float) = android.graphics.Color.argb(
        (a * 255).toInt(), (col.red * 255).toInt(),
        (col.green * 255).toInt(), (col.blue * 255).toInt())
    var y = 0f; var row = 0
    while (y < tilePx) {
        var x = 0f; var col = 0
        while (x < tilePx) {
            val hi = (row + col) % 2 == 0
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = argb(if (hi) Mx.CarbonHi else Mx.CarbonLo, 0.62f)
            c.drawRect(x, y, x + cell, y + cell, paint)
            paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = 2f
            paint.color = argb(Mx.Glow, if (hi) 0.10f else 0.04f)
            c.drawLine(x, y + cell, x + cell, y, paint)
            x += cell; col++
        }
        y += cell; row++
    }
    val hr = 13f; var hy = hr; var hrow = 0
    paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = 1.4f
    paint.color = argb(Mx.Honey, 0.20f)
    while (hy < tilePx + hr) {
        var hx = if (hrow % 2 == 0) hr else hr * 2f
        while (hx < tilePx + hr) {
            c.drawCircle(hx, hy, hr * 0.42f, paint); hx += hr * 2f
        }
        hy += hr * 1.55f; hrow++
    }
    ShaderBrush(ImageShader(bmp.asImageBitmap(),
        TileMode.Repeated, TileMode.Repeated))
}

/** Glossy red diagonal stripe: deep-red band + bright gloss line + dark edge,
 *  clipped to the host shape. Corner accent on cards, top band on nav/map. */
fun Modifier.redStripe(band: Float = 26f): Modifier = drawBehind {
    val w = size.width
    drawLine(Mx.StripeLo, Offset(w - band * 4.2f, -band), Offset(w + band, band * 3.2f), band * 1.15f)
    drawLine(Mx.Stripe, Offset(w - band * 4.0f, -band), Offset(w + band, band * 3.0f), band)
    drawLine(Mx.StripeHi.copy(alpha = 0.85f), Offset(w - band * 4.35f, -band), Offset(w + band, band * 2.65f), band * 0.28f)
}
@Composable fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(CoreStyle.CardRadius)
    Column(modifier.clip(shape).carbonWeave(Mx.Matte, 20f).redStripe(12f)
        .border(1.dp, Mx.Line.copy(alpha = 0.55f), shape).padding(CoreStyle.CardPadding), content = content)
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
    Column(modifier.clip(shape).background(Mx.Matte)
        .border(1.dp, Mx.Line.copy(alpha = 0.55f), shape).padding(12.dp)) {
        Text(label.uppercase(), color = CoreStyle.DetailColor, fontSize = CoreStyle.Caption,
            fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1)
        Text(value, color = color, fontSize = CoreStyle.MetricValue, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(detail, color = CoreStyle.DetailColor, fontSize = CoreStyle.Detail, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
    }
}
@Composable fun SectionTitle(text: String) =
    Row(Modifier.padding(top = 18.dp, bottom = 6.dp).semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(CoreStyle.Accent))
        Text("  " + text.uppercase(), color = CoreStyle.BodyColor, fontSize = CoreStyle.SectionLabel,
            fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
    }
@Composable fun Pill(text: String, color: Color) =
    Text(text, color = color, fontSize = CoreStyle.Detail, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Mx.Panel.copy(alpha = 0.92f)).border(1.dp, color.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp))
@Composable fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Mx.Phosphor, filled: Boolean = false) {
    val shape = RoundedCornerShape(CoreStyle.CardRadius)
    Box(modifier.heightIn(min = 58.dp).clip(shape)
        .background(if (filled) Brush.horizontalGradient(listOf(Mx.StripeLo, Mx.Stripe)) else SolidColor(Mx.Matte))
        .border(1.dp, if (filled) Mx.Pink else color.copy(alpha = 0.65f), shape)
        .clickable(role = Role.Button) { onClick() }
        .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = if (filled) CoreStyle.BodyColor else color, fontSize = CoreStyle.ButtonText,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
    }
}
@Composable fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(CoreStyle.ChipRadius)
    Box(Modifier.heightIn(min = 48.dp).clip(shape)
        .background(if (selected) Mx.Stripe else Mx.Matte)
        .border(1.dp, if (selected) Mx.StripeHi else Mx.Line, shape)
        .selectable(selected = selected, role = Role.Tab) { onClick() }
        .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = if (selected) CoreStyle.BodyColor else CoreStyle.DetailColor, fontSize = CoreStyle.ChipText,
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
    // Stacked label+value: weighted Row inside Card Column rendered blank
    // labels + huge gaps on Devices (v3.5.3 screenshot). Compact, visible.
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, color = Mx.Phosphor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        SelectionContainer {
            Text(v, color = Mx.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}
