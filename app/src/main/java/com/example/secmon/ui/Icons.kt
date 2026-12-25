package com.example.secmon.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** CORE line icons on a 24-unit grid. Decorative: the label beside them is spoken. */
@Composable
fun CoreIcon(name: String, color: Color, size: Dp = 24.dp) {
    Canvas(Modifier.size(size)) { drawCoreIcon(name, color) }
}

private fun DrawScope.drawCoreIcon(name: String, color: Color) {
    val u = size.minDimension / 24f
    val pen = Stroke(1.8f * u, cap = StrokeCap.Round)
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(vararg v: Float) {
        for (i in 0..v.size - 4 step 2)
            drawLine(color, p(v[i], v[i + 1]), p(v[i + 2], v[i + 3]), pen.width, StrokeCap.Round)
    }
    fun box(x: Float, y: Float, w: Float, h: Float, r: Float = 2f) =
        drawRoundRect(color, p(x, y), Size(w * u, h * u), CornerRadius(r * u), style = pen)
    fun ring(x: Float, y: Float, r: Float) = drawCircle(color, r * u, p(x, y), style = pen)
    fun dot(x: Float, y: Float, r: Float = 1.3f) = drawCircle(color, r * u, p(x, y))
    fun arc(x: Float, y: Float, r: Float, from: Float, sweep: Float) =
        drawArc(color, from, sweep, false, p(x - r, y - r), Size(2 * r * u, 2 * r * u), style = pen)
    when (name) {
        "home" -> { line(3.5f, 11f, 12f, 4f, 20.5f, 11f); line(6f, 9.5f, 6f, 20f, 18f, 20f, 18f, 9.5f) }
        "scan" -> { ring(12f, 12f, 8.5f); ring(12f, 12f, 4f); line(12f, 12f, 18f, 6f) }
        "verde" -> { box(4f, 4f, 16f, 7f); box(4f, 13f, 16f, 7f); dot(8f, 7.5f); dot(8f, 16.5f) }
        "devices" -> { box(3f, 5f, 13f, 10f); line(6f, 19f, 13f, 19f); box(17f, 9f, 5f, 11f, 1.5f) }
        "exec" -> { box(3f, 4f, 18f, 16f, 3f); line(7f, 9f, 10f, 12f, 7f, 15f); line(12.5f, 15f, 16.5f, 15f) }
        "nfc", "radio" -> { dot(6f, 12f, 1.6f); arc(6f, 12f, 5f, -50f, 100f); arc(6f, 12f, 9f, -50f, 100f); arc(6f, 12f, 13f, -50f, 100f) }
        "link" -> { ring(7f, 12f, 3.5f); ring(17f, 12f, 3.5f); line(10.5f, 12f, 13.5f, 12f) }
        "shield" -> { line(12f, 3f, 19.5f, 6f, 19f, 13f, 12f, 21f, 5f, 13f, 4.5f, 6f, 12f, 3f); line(9f, 11.5f, 11.3f, 14f, 15.5f, 9f) }
        "wrench" -> { ring(16f, 8f, 4f); line(13f, 11f, 5f, 19f); line(3.8f, 17.8f, 6.2f, 20.2f) }
        "target" -> { ring(12f, 12f, 6f); line(12f, 3f, 12f, 8f); line(12f, 16f, 12f, 21f); line(3f, 12f, 8f, 12f); line(16f, 12f, 21f, 12f) }
        "capture" -> { ring(12f, 12f, 8.5f); dot(12f, 12f, 3.6f) }
        "grid" -> { box(4f, 4f, 6.5f, 6.5f, 1.5f); box(13.5f, 4f, 6.5f, 6.5f, 1.5f); box(4f, 13.5f, 6.5f, 6.5f, 1.5f); box(13.5f, 13.5f, 6.5f, 6.5f, 1.5f) }
        "bolt" -> line(13f, 3f, 6f, 13f, 12f, 13f, 11f, 21f, 18f, 11f, 12f, 11f, 13f, 3f)
        "float" -> { box(3f, 4f, 18f, 15f, 3f); box(12f, 11f, 6f, 5f, 1f) }
        "push" -> { line(12f, 16f, 12f, 4f); line(7f, 9f, 12f, 4f, 17f, 9f); line(4f, 16f, 4f, 20f, 20f, 20f, 20f, 16f) }
        "copy" -> { box(8f, 8f, 12f, 12f); line(4f, 15f, 4f, 4f, 15f, 4f) }
        "tv" -> { box(3f, 5f, 18f, 12f); line(8f, 20.5f, 16f, 20.5f) }
        "phone" -> { box(7f, 3f, 10f, 18f, 2.5f); line(11f, 18f, 13f, 18f) }
        "chevron" -> line(9f, 6f, 15f, 12f, 9f, 18f)
        else -> ring(12f, 12f, 7f)
    }
}
