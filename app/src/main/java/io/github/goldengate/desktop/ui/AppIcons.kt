package io.github.goldengate.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import io.github.goldengate.desktop.core.AppIds
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Original app icons drawn entirely in code, modelled on the recognisable look of a modern
 * desktop OS: continuous-corner squircles with rich gradients, layered glyphs, glass sheen and
 * a specular rim. No image assets or third-party artwork are used.
 */
@Composable
fun AppIcon(appId: String, size: Dp, modifier: Modifier = Modifier, dark: Boolean = false) {
    Canvas(modifier.size(size)) { drawAppIcon(appId, dark) }
}

private fun squircle(s: Size): Path {
    // Superellipse-like rounded square (continuous corners approximation).
    val w = s.width
    val h = s.height
    val r = w * 0.228f
    val k = r * 0.64f
    return Path().apply {
        moveTo(r, 0f)
        lineTo(w - r, 0f)
        cubicTo(w - r + k, 0f, w, r - k, w, r)
        lineTo(w, h - r)
        cubicTo(w, h - r + k, w - r + k, h, w - r, h)
        lineTo(r, h)
        cubicTo(r - k, h, 0f, h - r + k, 0f, h - r)
        lineTo(0f, r)
        cubicTo(0f, r - k, r - k, 0f, r, 0f)
        close()
    }
}

fun DrawScope.drawAppIcon(appId: String, dark: Boolean = false) {
    val pad = size.minDimension * 0.075f
    inset(pad) {
        // The Trash is a freestanding basket, not a squircle tile.
        if (appId == AppIds.TRASH || appId == AppIds.TRASH_FULL) {
            drawTrashBin(full = appId == AppIds.TRASH_FULL)
            return@inset
        }
        val shape = squircle(size)
        val w = size.width
        val h = size.height
        // Soft contact shadow under the tile.
        withTransform({ translate(0f, h * 0.035f) }) {
            drawPath(shape, Color.Black.copy(alpha = 0.10f))
        }
        withTransform({ translate(0f, h * 0.018f) }) {
            drawPath(shape, Color.Black.copy(alpha = 0.14f))
        }
        clipPath(shape) {
            drawIconArt(appId, dark)
        }
        // Specular rim.
        drawPath(
            shape,
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.85f),
                0.28f to Color.White.copy(alpha = 0.14f),
                0.72f to Color.White.copy(alpha = 0.05f),
                1f to Color.White.copy(alpha = 0.42f),
                start = Offset.Zero, end = Offset(w, h),
            ),
            style = Stroke(size.minDimension * 0.020f),
        )
        drawPath(shape, Color.Black.copy(alpha = 0.14f), style = Stroke(size.minDimension * 0.008f))
    }
}

/** Top glass sheen applied after the base colour, before the symbol. */
private fun DrawScope.gloss(strength: Float = 0.22f) {
    val w = size.width
    val h = size.height
    drawRect(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = strength),
            0.40f to Color.White.copy(alpha = strength * 0.10f),
            0.46f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.07f),
        ),
    )
    drawOval(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = strength * 0.85f), Color.Transparent),
            center = Offset(w * 0.24f, 0f), radius = h * 0.82f,
        ),
        topLeft = Offset(-w * 0.25f, -h * 0.36f),
        size = Size(w * 1.5f, h * 0.94f),
    )
}

private fun DrawScope.nativeText(
    text: String, cx: Float, baseline: Float, sizePx: Float, color: Color,
    bold: Boolean = false, family: String = "sans-serif", tracking: Float = 0f,
) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = android.graphics.Paint.Align.CENTER
        this.color = color.toArgb()
        textSize = sizePx
        typeface = android.graphics.Typeface.create(family, if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        isFakeBoldText = bold
        letterSpacing = tracking
    }
    drawContext.canvas.nativeCanvas.drawText(text, cx, baseline, paint)
}

@Suppress("UNUSED_PARAMETER")
private fun DrawScope.drawIconArt(appId: String, dark: Boolean) {
    val w = size.width
    val h = size.height
    val u = minOf(w, h) / 24f
    fun o(x: Float, y: Float) = Offset(x * u, y * u)
    val white = Color.White
    when (appId) {
        // ------------------------------------------------------------------ Finder
        AppIds.FINDER -> {
            // Light glassy half (right side of the face) fills the tile.
            drawRect(Brush.linearGradient(listOf(Color(0xFFE3F2FF), Color(0xFFA8D6FF), Color(0xFF6FB4FC)), start = Offset(0f, 0f), end = Offset(w, h)))
            // Darker blue half on the left, edged by a face-profile curve.
            val left = Path().apply {
                moveTo(0f, 0f)
                lineTo(12.9f * u, 0f)
                cubicTo(11.7f * u, 2.2f * u, 11.0f * u, 4.7f * u, 11.1f * u, 7.2f * u)
                cubicTo(11.15f * u, 9.4f * u, 12.4f * u, 10.3f * u, 13.3f * u, 11.5f * u)
                cubicTo(13.9f * u, 12.4f * u, 13.5f * u, 13.5f * u, 12.3f * u, 14.3f * u)
                cubicTo(11.4f * u, 15.2f * u, 11.3f * u, 17.3f * u, 11.9f * u, 19.3f * u)
                cubicTo(12.2f * u, 20.5f * u, 12.7f * u, 21.7f * u, 13.1f * u, 24f * u)
                lineTo(0f, 24f * u)
                close()
            }
            drawPath(left, Brush.linearGradient(listOf(Color(0xFF4DB4FF), Color(0xFF1F7FF0), Color(0xFF0F5FD6)), start = Offset(0f, 0f), end = Offset(13f * u, 24f * u)))
            // Embossed edge where the two halves meet.
            val seam = Path().apply {
                moveTo(12.9f * u, 0f)
                cubicTo(11.7f * u, 2.2f * u, 11.0f * u, 4.7f * u, 11.1f * u, 7.2f * u)
                cubicTo(11.15f * u, 9.4f * u, 12.4f * u, 10.3f * u, 13.3f * u, 11.5f * u)
                cubicTo(13.9f * u, 12.4f * u, 13.5f * u, 13.5f * u, 12.3f * u, 14.3f * u)
                cubicTo(11.4f * u, 15.2f * u, 11.3f * u, 17.3f * u, 11.9f * u, 19.3f * u)
                cubicTo(12.2f * u, 20.5f * u, 12.7f * u, 21.7f * u, 13.1f * u, 24f * u)
            }
            withTransform({ translate(0.45f * u, 0.1f * u) }) {
                drawPath(seam, Color(0xFF0A4CB5).copy(alpha = 0.30f), style = Stroke(0.55f * u, cap = StrokeCap.Round))
            }
            drawPath(seam, Color.White.copy(alpha = 0.55f), style = Stroke(0.30f * u, cap = StrokeCap.Round))
            gloss(0.20f)
            // Eyes.
            val eye = Color(0xFF0A2A5E)
            drawOval(eye, topLeft = Offset(6.9f * u, 8.2f * u), size = Size(2.1f * u, 3.5f * u))
            drawOval(eye, topLeft = Offset(15.1f * u, 8.2f * u), size = Size(2.1f * u, 3.5f * u))
            drawOval(Color.White.copy(alpha = 0.30f), topLeft = Offset(7.3f * u, 8.5f * u), size = Size(0.55f * u, 0.9f * u))
            drawOval(Color.White.copy(alpha = 0.34f), topLeft = Offset(15.5f * u, 8.5f * u), size = Size(0.55f * u, 0.9f * u))
            // Smile.
            val smile = Path().apply {
                moveTo(7.1f * u, 15.0f * u)
                cubicTo(8.5f * u, 18.4f * u, 15.5f * u, 18.4f * u, 16.9f * u, 15.0f * u)
            }
            drawPath(smile, eye, style = Stroke(1.35f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // ------------------------------------------------------------------ Safari
        AppIds.BROWSER -> {
            drawRect(Brush.radialGradient(listOf(Color(0xFF48B4FF), Color(0xFF1478F2), Color(0xFF0A4CC4)), center = Offset(w * 0.5f, h * 0.36f), radius = h * 0.85f))
            gloss(0.28f)
            val c = Offset(w / 2f, h / 2f)
            // Compass dial.
            drawCircle(Brush.radialGradient(listOf(Color(0xFF5DBEFF), Color(0xFF1E7FEF), Color(0xFF0B54CC)), center = Offset(c.x, c.y - 3f * u), radius = 9.2f * u), 9.15f * u, c)
            drawCircle(Color.White.copy(alpha = 0.95f), 9.15f * u, c, style = Stroke(0.85f * u))
            drawCircle(Color(0xFF0B47B4).copy(alpha = 0.5f), 8.65f * u, c, style = Stroke(0.16f * u))
            // Tick marks: 60 minutes, every fifth longer.
            for (i in 0 until 60) {
                val a = (i * 6.0 - 90.0) * PI / 180.0
                val major = i % 5 == 0
                val inner = if (major) 6.9f else 7.7f
                drawLine(
                    Color.White.copy(alpha = if (major) 0.95f else 0.62f),
                    Offset((c.x + cos(a) * inner * u).toFloat(), (c.y + sin(a) * inner * u).toFloat()),
                    Offset((c.x + cos(a) * 8.35f * u).toFloat(), (c.y + sin(a) * 8.35f * u).toFloat()),
                    (if (major) 0.42f else 0.18f) * u, StrokeCap.Round,
                )
            }
            // Needle: red to the north-east, white to the south-west.
            rotate(45f, c) {
                val shadow = Path().apply {
                    moveTo(c.x, c.y - 7.4f * u); lineTo(c.x + 2.7f * u, c.y + 0.5f * u); lineTo(c.x - 2.7f * u, c.y + 0.5f * u); close()
                }
                withTransform({ translate(0.3f * u, 0.45f * u) }) { drawPath(shadow, Color.Black.copy(alpha = 0.22f)) }
                val north = Path().apply {
                    moveTo(c.x, c.y - 7.4f * u); lineTo(c.x + 2.6f * u, c.y + 0.4f * u); lineTo(c.x - 2.6f * u, c.y + 0.4f * u); close()
                }
                drawPath(north, Brush.linearGradient(listOf(Color(0xFFFF6A5E), Color(0xFFFF2D20)), start = Offset(c.x, c.y - 7f * u), end = Offset(c.x, c.y)))
                drawPath(north, Color(0xFFC4140C).copy(alpha = 0.55f), style = Stroke(0.16f * u, join = StrokeJoin.Round))
                val south = Path().apply {
                    moveTo(c.x, c.y + 7.4f * u); lineTo(c.x + 2.6f * u, c.y - 0.4f * u); lineTo(c.x - 2.6f * u, c.y - 0.4f * u); close()
                }
                drawPath(south, Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFD7E6FF)), start = Offset(c.x, c.y), end = Offset(c.x, c.y + 7f * u)))
                drawPath(south, Color(0xFF0B47B4).copy(alpha = 0.35f), style = Stroke(0.16f * u, join = StrokeJoin.Round))
            }
            // Pivot.
            drawCircle(Color(0xFF0B47B4).copy(alpha = 0.55f), 1.25f * u, c)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFCBD9F2)), center = Offset(c.x - 0.3f * u, c.y - 0.35f * u), radius = 1.2f * u), 0.95f * u, c)
        }

        // ------------------------------------------------------------------ Launchpad
        AppIds.LAUNCHER -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFFF7F8FB), Color(0xFFD3D8E2), Color(0xFFB4BBC9)), start = Offset(0f, 0f), end = Offset(w * 0.4f, h)))
            gloss(0.30f)
            val colors = listOf(
                Color(0xFFFF5F57), Color(0xFFFF9F0A), Color(0xFFFFD60A),
                Color(0xFF30D158), Color(0xFF64D2FF), Color(0xFF0A84FF),
                Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF375F),
            )
            val cell = 4.35f * u
            val gap = 1.15f * u
            val start = (w - (3 * cell + 2 * gap)) / 2f
            for (r in 0 until 3) for (col in 0 until 3) {
                val x = start + col * (cell + gap)
                val y = 4.3f * u + r * (cell + gap)
                val base = colors[r * 3 + col]
                val top = Offset(x, y)
                val sz = Size(cell, cell)
                withTransform({ translate(0.12f * u, 0.28f * u) }) {
                    drawRoundRect(Color.Black.copy(alpha = 0.16f), topLeft = top, size = sz, cornerRadius = CornerRadius(1.15f * u))
                }
                drawRoundRect(
                    Brush.verticalGradient(listOf(lighten(base, 0.35f), base, darken(base, 0.14f)), startY = y, endY = y + cell),
                    topLeft = top, size = sz, cornerRadius = CornerRadius(1.15f * u),
                )
                drawRoundRect(Color.White.copy(alpha = 0.55f), topLeft = Offset(x + 0.55f * u, y + 0.45f * u), size = Size(cell * 0.62f, cell * 0.24f), cornerRadius = CornerRadius(0.6f * u))
                drawRoundRect(Color.White.copy(alpha = 0.55f), topLeft = top, size = sz, cornerRadius = CornerRadius(1.15f * u), style = Stroke(0.14f * u))
            }
        }

        // ------------------------------------------------------------------ Notes
        AppIds.NOTES -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFFFEFCF3), Color(0xFFF6F1E2), Color(0xFFECE6D4)), startY = 0f, endY = h))
            // Yellow header.
            val band = 8.4f * u
            drawRect(Brush.verticalGradient(listOf(Color(0xFFFFE173), Color(0xFFFFD042), Color(0xFFF9BC22)), startY = 0f, endY = band), topLeft = Offset.Zero, size = Size(w, band))
            // Tear-off perforation: scallops of paper biting into the yellow band.
            val scallop = 0.62f * u
            var x = 0.6f * u
            while (x < w + scallop) {
                drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFFDF6), Color(0xFFF7F2E3)), startY = band - 1.4f * u, endY = band + 1.2f * u), scallop, Offset(x, band))
                x += 1.62f * u
            }
            drawRect(Color(0x18000000), topLeft = Offset(0f, band + 0.55f * u), size = Size(w, 0.35f * u))
            // Ruled paper lines.
            val lineColor = Color(0xFFBDB8A6).copy(alpha = 0.62f)
            for (i in 0 until 4) {
                val y = (11.4f + i * 2.45f) * u
                drawLine(lineColor, Offset(3.3f * u, y), Offset(if (i == 3) 13.5f * u else 20.7f * u, y), 0.42f * u, StrokeCap.Round)
            }
            gloss(0.16f)
        }

        // ------------------------------------------------------------------ Calendar
        AppIds.CALENDAR -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF4F4F7)), startY = 0f, endY = h))
            val cal = Calendar.getInstance()
            val days = arrayOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
            val band = 7.3f * u
            drawRect(Brush.verticalGradient(listOf(Color(0xFFFF5147), Color(0xFFF0241A)), startY = 0f, endY = band), topLeft = Offset.Zero, size = Size(w, band))
            drawRect(Color.White.copy(alpha = 0.22f), topLeft = Offset(0f, 0f), size = Size(w, 0.5f * u))
            nativeText(days[cal.get(Calendar.DAY_OF_WEEK) - 1], w / 2f, 5.25f * u, 3.35f * u, white, bold = true, tracking = 0.06f)
            drawRect(Color.Black.copy(alpha = 0.12f), topLeft = Offset(0f, band), size = Size(w, 0.35f * u))
            nativeText(cal.get(Calendar.DAY_OF_MONTH).toString(), w / 2f, 19.6f * u, 12.6f * u, Color(0xFF1C1C1E), bold = false, family = "sans-serif")
            gloss(0.14f)
        }

        // ------------------------------------------------------------------ Clock
        AppIds.CLOCK -> {
            drawRect(Brush.radialGradient(listOf(Color(0xFF3A3A40), Color(0xFF161618), Color(0xFF040405)), center = Offset(w * 0.5f, h * 0.42f), radius = h * 0.85f))
            gloss(0.22f)
            val c = Offset(w / 2f, h / 2f)
            drawCircle(Color.Black.copy(alpha = 0.45f), 9.45f * u, Offset(c.x, c.y + 0.4f * u))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFF4F5F8), Color(0xFFB9BEC9)), startY = c.y - 9.4f * u, endY = c.y + 9.4f * u), 9.35f * u, c)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF2F2F5), Color(0xFFDFE1E7)), center = Offset(c.x, c.y - 2.5f * u), radius = 9.2f * u), 8.75f * u, c)
            drawCircle(Color.Black.copy(alpha = 0.18f), 8.75f * u, c, style = Stroke(0.16f * u))
            // Minute ticks.
            for (i in 0 until 60) {
                val a = (i * 6.0 - 90.0) * PI / 180.0
                val major = i % 5 == 0
                val r0 = if (major) 6.9f else 7.75f
                val col = if (major) Color(0xFF1C1C1E) else Color(0xFF1C1C1E).copy(alpha = 0.45f)
                drawLine(
                    col,
                    Offset((c.x + cos(a) * r0 * u).toFloat(), (c.y + sin(a) * r0 * u).toFloat()),
                    Offset((c.x + cos(a) * 8.15f * u).toFloat(), (c.y + sin(a) * 8.15f * u).toFloat()),
                    (if (major) 0.55f else 0.18f) * u, StrokeCap.Round,
                )
            }
            val cal = Calendar.getInstance()
            val hour = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
            val minute = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f
            val second = cal.get(Calendar.SECOND)
            fun hand(deg: Double, len: Float, tail: Float, width: Float, color: Color) {
                val a = (deg - 90.0) * PI / 180.0
                val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
                drawLine(color, Offset(c.x - dx * tail * u, c.y - dy * tail * u), Offset(c.x + dx * len * u, c.y + dy * len * u), width * u, StrokeCap.Round)
            }
            hand(hour * 30.0, 4.9f, 0f, 1.05f, Color(0xFF1C1C1E))
            hand(minute * 6.0, 6.9f, 0f, 0.78f, Color(0xFF1C1C1E))
            hand(second * 6.0, 7.35f, 1.7f, 0.30f, Color(0xFFFF9F0A))
            drawCircle(Color(0xFF1C1C1E), 0.85f * u, c)
            drawCircle(Color(0xFFFF9F0A), 0.45f * u, c)
        }

        // ------------------------------------------------------------------ Photos
        AppIds.PHOTOS -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF3F4F8)), startY = 0f, endY = h))
            val c = Offset(w / 2f, h / 2f)
            val petals = listOf(
                Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFFFFCC00), Color(0xFF34C759),
                Color(0xFF00C7BE), Color(0xFF007AFF), Color(0xFF5856D6), Color(0xFFFF2D55),
            )
            drawCircle(Color.Black.copy(alpha = 0.07f), 7.5f * u, Offset(c.x, c.y + 0.5f * u))
            for (i in 0 until 8) {
                val col = petals[i]
                rotate(i * 45f, c) {
                    drawOval(
                        Brush.verticalGradient(listOf(col.copy(alpha = 0.86f), col.copy(alpha = 0.62f)), startY = c.y - 7.2f * u, endY = c.y + 1.4f * u),
                        topLeft = Offset(c.x - 2.15f * u, c.y - 7.15f * u),
                        size = Size(4.3f * u, 8.35f * u),
                    )
                    drawOval(Color.White.copy(alpha = 0.22f), topLeft = Offset(c.x - 1.45f * u, c.y - 6.5f * u), size = Size(1.35f * u, 2.3f * u))
                }
            }
            drawCircle(Color.White.copy(alpha = 0.92f), 1.55f * u, c)
            drawCircle(Color.White.copy(alpha = 0.55f), 2.35f * u, c, style = Stroke(0.5f * u))
            gloss(0.16f)
        }

        // ------------------------------------------------------------------ Music
        AppIds.MUSIC -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFFFF6A80), Color(0xFFFB3658), Color(0xFFE51F44)), start = Offset(0f, 0f), end = Offset(w * 0.6f, h)))
            gloss(0.26f)
            val c = Offset(w / 2f, h / 2f)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent), center = Offset(c.x, c.y), radius = 10.5f * u), 10.5f * u, c)
            // Soft shadow behind the note.
            withTransform({ translate(0.35f * u, 0.55f * u) }) {
                drawIconNote(white.copy(alpha = 0.24f), w / 2f, h / 2f, u)
            }
            drawIconNote(white, w / 2f, h / 2f, u)
        }

        // ------------------------------------------------------------------ Terminal
        AppIds.TERMINAL -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF3A3B42), Color(0xFF1B1C20), Color(0xFF08080A)), startY = 0f, endY = h))
            gloss(0.18f)
            drawRoundRect(Color.White.copy(alpha = 0.10f), topLeft = Offset(0.9f * u, 0.9f * u), size = Size(w - 1.8f * u, h - 1.8f * u), cornerRadius = CornerRadius(3.4f * u), style = Stroke(0.22f * u))
            // Faint title strip.
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f))), topLeft = Offset(0f, 0f), size = Size(w, 3.4f * u))
            drawCircle(Color(0xFFFF5F57), 0.5f * u, Offset(2.4f * u, 1.75f * u))
            drawCircle(Color(0xFFFEBC2E), 0.5f * u, Offset(4.1f * u, 1.75f * u))
            drawCircle(Color(0xFF28C840), 0.5f * u, Offset(5.8f * u, 1.75f * u))
            val ink = Color(0xFFF4F4F6)
            val chevron = Path().apply { moveTo(6.4f * u, 8.6f * u); lineTo(10.6f * u, 12.4f * u); lineTo(6.4f * u, 16.2f * u) }
            drawPath(chevron, ink, style = Stroke(1.75f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(ink, Offset(12.2f * u, 16.2f * u), Offset(17.8f * u, 16.2f * u), 1.75f * u, StrokeCap.Round)
        }

        // ------------------------------------------------------------------ Calculator
        AppIds.CALCULATOR -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF4A4A52), Color(0xFF26262B), Color(0xFF121215)), startY = 0f, endY = h))
            gloss(0.20f)
            // Display.
            drawRoundRect(Color(0xFF0B0B0D), topLeft = Offset(3.4f * u, 3.0f * u), size = Size(17.2f * u, 4.4f * u), cornerRadius = CornerRadius(1.2f * u))
            drawRoundRect(Color.White.copy(alpha = 0.10f), topLeft = Offset(3.4f * u, 3.0f * u), size = Size(17.2f * u, 4.4f * u), cornerRadius = CornerRadius(1.2f * u), style = Stroke(0.18f * u))
            drawLine(Color.White.copy(alpha = 0.35f), Offset(15.4f * u, 5.2f * u), Offset(18.2f * u, 5.2f * u), 0.42f * u, StrokeCap.Round)
            // Keys: 4 x 4.
            val kw = 3.86f * u
            val kh = 2.56f * u
            val gap = 0.66f * u
            val startX = (w - (4 * kw + 3 * gap)) / 2f
            val startY = 8.55f * u
            for (r in 0 until 4) for (col in 0 until 4) {
                val x = startX + col * (kw + gap)
                val y = startY + r * (kh + gap)
                val brush = when {
                    col == 3 -> Brush.verticalGradient(listOf(Color(0xFFFFB13B), Color(0xFFFF9500), Color(0xFFF07F00)), startY = y, endY = y + kh)
                    r == 0 -> Brush.verticalGradient(listOf(Color(0xFFD4D4D9), Color(0xFFA9A9B0)), startY = y, endY = y + kh)
                    else -> Brush.verticalGradient(listOf(Color(0xFF7C7C85), Color(0xFF585860), Color(0xFF47474E)), startY = y, endY = y + kh)
                }
                drawRoundRect(Color.Black.copy(alpha = 0.28f), topLeft = Offset(x, y + 0.22f * u), size = Size(kw, kh), cornerRadius = CornerRadius(1.25f * u))
                drawRoundRect(brush, topLeft = Offset(x, y), size = Size(kw, kh), cornerRadius = CornerRadius(1.25f * u))
                drawRoundRect(Color.White.copy(alpha = 0.22f), topLeft = Offset(x + 0.35f * u, y + 0.22f * u), size = Size(kw - 0.7f * u, 0.5f * u), cornerRadius = CornerRadius(0.25f * u))
            }
        }

        // ------------------------------------------------------------------ Files
        AppIds.FILES -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFF63B6FF), Color(0xFF2C86F5), Color(0xFF1361D8)), start = Offset(0f, 0f), end = Offset(w * 0.55f, h)))
            gloss(0.24f)
            // White macOS-style folder.
            val top = 7.0f * u
            val back = Path().apply {
                moveTo(3.4f * u, top + 1.3f * u)
                quadraticTo(3.4f * u, top, 4.8f * u, top)
                lineTo(9.3f * u, top)
                quadraticTo(10.3f * u, top, 10.9f * u, top + 1.1f * u)
                lineTo(11.4f * u, top + 1.9f * u)
                lineTo(19.2f * u, top + 1.9f * u)
                quadraticTo(20.6f * u, top + 1.9f * u, 20.6f * u, top + 3.3f * u)
                lineTo(20.6f * u, 18.4f * u)
                lineTo(3.4f * u, 18.4f * u)
                close()
            }
            withTransform({ translate(0.25f * u, 0.5f * u) }) { drawPath(back, Color(0xFF0A3F9E).copy(alpha = 0.35f)) }
            drawPath(back, Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFCFE2FF)), startY = top, endY = 18.4f * u))
            val frontTop = top + 3.0f * u
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFEAF2FF), Color(0xFFC7DCFF)), startY = frontTop, endY = 19.2f * u),
                topLeft = Offset(2.9f * u, frontTop), size = Size(18.2f * u, 15.2f * u - frontTop + 1.0f * u), cornerRadius = CornerRadius(1.3f * u),
            )
            drawLine(Color(0xFF9CC2FF).copy(alpha = 0.8f), Offset(3.6f * u, frontTop + 0.35f * u), Offset(20.4f * u, frontTop + 0.35f * u), 0.28f * u, StrokeCap.Round)
            // Small blue glyph on the folder.
            drawRoundRect(Color(0xFF2C86F5), topLeft = Offset(9.0f * u, 11.4f * u), size = Size(6.0f * u, 0.7f * u), cornerRadius = CornerRadius(0.35f * u))
            drawRoundRect(Color(0xFF2C86F5).copy(alpha = 0.65f), topLeft = Offset(9.0f * u, 13.0f * u), size = Size(4.0f * u, 0.7f * u), cornerRadius = CornerRadius(0.35f * u))
        }

        // ------------------------------------------------------------------ System Information
        AppIds.SYSINFO -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFF2B7E91), Color(0xFF155162), Color(0xFF0A2A36)), start = Offset(0f, 0f), end = Offset(w * 0.6f, h)))
            gloss(0.22f)
            // Pins.
            val pin = Color(0xFFD5DEE8)
            for (x in listOf(8.4f, 10.7f, 13.3f, 15.6f)) {
                drawRoundRect(pin, topLeft = Offset(x * u - 0.42f * u, 3.9f * u), size = Size(0.84f * u, 2.5f * u), cornerRadius = CornerRadius(0.3f * u))
                drawRoundRect(pin, topLeft = Offset(x * u - 0.42f * u, 17.6f * u), size = Size(0.84f * u, 2.5f * u), cornerRadius = CornerRadius(0.3f * u))
            }
            for (y in listOf(8.4f, 10.7f, 13.3f, 15.6f)) {
                drawRoundRect(pin, topLeft = Offset(3.9f * u, y * u - 0.42f * u), size = Size(2.5f * u, 0.84f * u), cornerRadius = CornerRadius(0.3f * u))
                drawRoundRect(pin, topLeft = Offset(17.6f * u, y * u - 0.42f * u), size = Size(2.5f * u, 0.84f * u), cornerRadius = CornerRadius(0.3f * u))
            }
            // Chip body.
            withTransform({ translate(0f, 0.4f * u) }) {
                drawRoundRect(Color.Black.copy(alpha = 0.35f), topLeft = Offset(6.1f * u, 6.1f * u), size = Size(11.8f * u, 11.8f * u), cornerRadius = CornerRadius(2.0f * u))
            }
            drawRoundRect(Brush.linearGradient(listOf(Color(0xFFF4F7FA), Color(0xFFC2CCD8), Color(0xFF8F9CAB)), start = Offset(6f * u, 6f * u), end = Offset(18f * u, 18f * u)), topLeft = Offset(6.1f * u, 6.1f * u), size = Size(11.8f * u, 11.8f * u), cornerRadius = CornerRadius(2.0f * u))
            drawRoundRect(Brush.linearGradient(listOf(Color(0xFF0E3A47), Color(0xFF1E6C80), Color(0xFF123F4D)), start = Offset(8.4f * u, 8.4f * u), end = Offset(15.6f * u, 15.6f * u)), topLeft = Offset(8.5f * u, 8.5f * u), size = Size(7.0f * u, 7.0f * u), cornerRadius = CornerRadius(1.1f * u))
            // Circuit traces.
            drawLine(Color(0xFF7FE7F2).copy(alpha = 0.75f), Offset(12f * u, 8.9f * u), Offset(12f * u, 11.2f * u), 0.35f * u, StrokeCap.Round)
            drawLine(Color(0xFF7FE7F2).copy(alpha = 0.75f), Offset(12f * u, 11.2f * u), Offset(10.0f * u, 11.2f * u), 0.35f * u, StrokeCap.Round)
            drawLine(Color(0xFF7FE7F2).copy(alpha = 0.75f), Offset(12f * u, 11.2f * u), Offset(14.0f * u, 11.2f * u), 0.35f * u, StrokeCap.Round)
            drawLine(Color(0xFF7FE7F2).copy(alpha = 0.75f), Offset(10.0f * u, 11.2f * u), Offset(10.0f * u, 13.9f * u), 0.35f * u, StrokeCap.Round)
            drawLine(Color(0xFF7FE7F2).copy(alpha = 0.75f), Offset(14.0f * u, 11.2f * u), Offset(14.0f * u, 13.2f * u), 0.35f * u, StrokeCap.Round)
            drawCircle(Color(0xFF9FF3FF), 0.55f * u, Offset(12f * u, 11.2f * u))
            drawCircle(Color(0xFF9FF3FF), 0.45f * u, Offset(10.0f * u, 14.0f * u))
            drawCircle(Color(0xFF9FF3FF), 0.45f * u, Offset(14.0f * u, 13.3f * u))
            drawRoundRect(Color.White.copy(alpha = 0.35f), topLeft = Offset(6.6f * u, 6.7f * u), size = Size(4.2f * u, 0.8f * u), cornerRadius = CornerRadius(0.4f * u))
        }

        // ------------------------------------------------------------------ Mission Control
        AppIds.MISSION -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFF445580), Color(0xFF232C4D), Color(0xFF0E1428)), start = Offset(0f, 0f), end = Offset(w * 0.6f, h)))
            gloss(0.24f)
            fun miniWindow(x: Float, y: Float, ww: Float, wh: Float, accent: Color) {
                val r = 1.05f * u
                withTransform({ translate(0.18f * u, 0.35f * u) }) {
                    drawRoundRect(Color.Black.copy(alpha = 0.35f), topLeft = Offset(x * u, y * u), size = Size(ww * u, wh * u), cornerRadius = CornerRadius(r))
                }
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFDFDFF), Color(0xFFDDE3EF)), startY = y * u, endY = (y + wh) * u), topLeft = Offset(x * u, y * u), size = Size(ww * u, wh * u), cornerRadius = CornerRadius(r))
                // Title bar with dots.
                val bar = 1.35f * u
                drawRoundRect(accent.copy(alpha = 0.9f), topLeft = Offset(x * u, y * u), size = Size(ww * u, bar), cornerRadius = CornerRadius(r))
                drawRect(Color.White.copy(alpha = 0.55f), topLeft = Offset(x * u, y * u + bar - 0.2f * u), size = Size(ww * u, 0.3f * u))
                drawCircle(Color(0xFFFF5F57), 0.28f * u, Offset((x + 0.75f) * u, (y + 0.58f) * u))
                drawCircle(Color(0xFFFEBC2E), 0.28f * u, Offset((x + 1.55f) * u, (y + 0.58f) * u))
                drawCircle(Color(0xFF28C840), 0.28f * u, Offset((x + 2.35f) * u, (y + 0.58f) * u))
            }
            miniWindow(3.9f, 4.6f, 7.8f, 6.0f, Color(0xFF3FA2FF))
            miniWindow(12.3f, 4.6f, 7.8f, 6.0f, Color(0xFFFF9F5A))
            miniWindow(3.9f, 11.8f, 16.2f, 7.2f, Color(0xFFA48BFF))
            // Content lines in the wide window.
            drawRoundRect(Color(0xFFB9C2D6).copy(alpha = 0.7f), topLeft = Offset(4.9f * u, 14.4f * u), size = Size(9.5f * u, 0.55f * u), cornerRadius = CornerRadius(0.28f * u))
            drawRoundRect(Color(0xFFB9C2D6).copy(alpha = 0.55f), topLeft = Offset(4.9f * u, 15.7f * u), size = Size(6.5f * u, 0.55f * u), cornerRadius = CornerRadius(0.28f * u))
        }

        // ------------------------------------------------------------------ Tips
        AppIds.HELP -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFFFFE785), Color(0xFFFFC43B), Color(0xFFF59A12)), start = Offset(0f, 0f), end = Offset(w * 0.5f, h)))
            gloss(0.26f)
            val c = Offset(w / 2f, 10.0f * u)
            // Glow rays.
            for (i in 0 until 8) {
                val a = (i * 45.0) * PI / 180.0
                val r0 = 6.3f * u; val r1 = 7.6f * u
                if (i % 2 == 0) drawLine(Color.White.copy(alpha = 0.75f), Offset((c.x + cos(a) * r0).toFloat(), (c.y + sin(a) * r0).toFloat()), Offset((c.x + cos(a) * r1).toFloat(), (c.y + sin(a) * r1).toFloat()), 0.55f * u, StrokeCap.Round)
            }
            // Bulb.
            drawCircle(Color.Black.copy(alpha = 0.16f), 4.9f * u, Offset(c.x, c.y + 0.45f * u))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFFBE6), Color(0xFFFFE9A8)), center = Offset(c.x - 1.2f * u, c.y - 1.5f * u), radius = 5.4f * u), 4.8f * u, c)
            drawCircle(Color(0xFFE3A008).copy(alpha = 0.45f), 4.8f * u, c, style = Stroke(0.22f * u))
            // Filament.
            val fil = Path().apply {
                moveTo(c.x - 1.7f * u, c.y + 0.4f * u)
                lineTo(c.x - 0.9f * u, c.y - 0.9f * u)
                lineTo(c.x, c.y + 0.7f * u)
                lineTo(c.x + 0.9f * u, c.y - 0.9f * u)
                lineTo(c.x + 1.7f * u, c.y + 0.4f * u)
            }
            drawPath(fil, Color(0xFFE58A00), style = Stroke(0.42f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            // Base.
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFAEB6C2), Color(0xFF6F7785)), startY = 14.2f * u, endY = 16.6f * u), topLeft = Offset(9.6f * u, 14.3f * u), size = Size(4.8f * u, 2.2f * u), cornerRadius = CornerRadius(0.7f * u))
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF8E96A4), Color(0xFF59606D)), startY = 16.7f * u, endY = 18.8f * u), topLeft = Offset(10.3f * u, 16.8f * u), size = Size(3.4f * u, 1.8f * u), cornerRadius = CornerRadius(0.6f * u))
            drawRoundRect(Color.Black.copy(alpha = 0.22f), topLeft = Offset(10.8f * u, 18.9f * u), size = Size(2.4f * u, 0.7f * u), cornerRadius = CornerRadius(0.35f * u))
        }

        // ------------------------------------------------------------------ Fallback
        else -> {
            drawRect(Brush.linearGradient(listOf(Color(0xFFB3B9C6), Color(0xFF6C7486), Color(0xFF3F4658)), start = Offset(0f, 0f), end = Offset(w * 0.5f, h)))
            gloss(0.24f)
            val l = 6.3f * u; val r = 17.7f * u; val t = 4.2f * u; val b = 19.8f * u; val fold = 4.2f * u
            val page = Path().apply {
                moveTo(l, t); lineTo(r - fold, t); lineTo(r, t + fold); lineTo(r, b); lineTo(l, b); close()
            }
            drawPath(page, Color.White.copy(alpha = 0.94f))
            val ear = Path().apply { moveTo(r - fold, t); lineTo(r - fold, t + fold); lineTo(r, t + fold); close() }
            drawPath(ear, Color(0xFFC9D0DC))
            for (i in 0 until 3) {
                val y = (10.5f + i * 2.6f) * u
                drawLine(Color(0xFF9AA2B1), Offset(8.2f * u, y), Offset((if (i == 2) 12.5f else 15.8f) * u, y), 0.6f * u, StrokeCap.Round)
            }
        }
    }
}

/** The white beamed double note used by the Music icon. */
private fun DrawScope.drawIconNote(color: Color, cx: Float, cy: Float, u: Float) {
    // Note heads (tilted ovals).
    rotate(-18f, Offset(cx - 2.9f * u, cy + 4.2f * u)) {
        drawOval(color, topLeft = Offset(cx - 5.0f * u, cy + 2.55f * u), size = Size(4.2f * u, 3.2f * u))
    }
    rotate(-18f, Offset(cx + 3.5f * u, cy + 3.0f * u)) {
        drawOval(color, topLeft = Offset(cx + 1.4f * u, cy + 1.35f * u), size = Size(4.2f * u, 3.2f * u))
    }
    // Stems.
    drawLine(color, Offset(cx - 1.05f * u, cy + 3.8f * u), Offset(cx - 1.05f * u, cy - 5.0f * u), 1.05f * u, StrokeCap.Round)
    drawLine(color, Offset(cx + 5.35f * u, cy + 2.6f * u), Offset(cx + 5.35f * u, cy - 6.2f * u), 1.05f * u, StrokeCap.Round)
    // Beamed top.
    drawLine(color, Offset(cx - 1.05f * u, cy - 5.2f * u), Offset(cx + 5.35f * u, cy - 6.4f * u), 2.25f * u, StrokeCap.Round)
}

/** Realistic wire-mesh Trash basket; `full` adds crumpled paper. */
private fun DrawScope.drawTrashBin(full: Boolean) {
    val w = size.width
    val h = size.height
    val u = minOf(w, h) / 24f
    val cx = 12f * u
    // Soft shadow under the bin.
    drawOval(Color.Black.copy(alpha = 0.22f), topLeft = Offset(5.6f * u, 20.6f * u), size = Size(12.8f * u, 2.2f * u))
    // Paper balls poking out of the top.
    if (full) {
        fun paper(px: Float, py: Float, r: Float, base: Color) {
            drawCircle(Color.Black.copy(alpha = 0.20f), r, Offset(px * u + 0.25f * u, py * u + 0.35f * u))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE9ECF2), Color(0xFFC4CAD6)), center = Offset(px * u - r * 0.35f, py * u - r * 0.4f), radius = r * 1.6f), r, Offset(px * u, py * u))
            // Fold lines.
            val f = Path().apply {
                moveTo(px * u - r * 0.5f, py * u - r * 0.2f)
                lineTo(px * u, py * u + r * 0.1f)
                lineTo(px * u + r * 0.45f, py * u - r * 0.35f)
            }
            drawPath(f, Color(0xFF9AA3B2).copy(alpha = 0.65f), style = Stroke(0.32f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(Color(0xFF9AA3B2).copy(alpha = 0.45f), Offset(px * u - r * 0.15f, py * u + r * 0.1f), Offset(px * u + r * 0.2f, py * u + r * 0.55f), 0.28f * u, StrokeCap.Round)
        }
        paper(8.6f, 5.9f, 2.45f, Color.White)
        paper(13.0f, 4.9f, 2.65f, Color.White)
        paper(16.5f, 6.4f, 1.95f, Color.White)
    }
    // Basket body.
    val body = Path().apply {
        moveTo(4.9f * u, 7.4f * u)
        lineTo(19.1f * u, 7.4f * u)
        lineTo(17.5f * u, 20.4f * u)
        quadraticTo(17.3f * u, 21.9f * u, 15.9f * u, 21.9f * u)
        lineTo(8.1f * u, 21.9f * u)
        quadraticTo(6.7f * u, 21.9f * u, 6.5f * u, 20.4f * u)
        close()
    }
    drawPath(body, Brush.horizontalGradient(listOf(Color(0x66FFFFFF), Color(0x33E4EAF4), Color(0x55A9B4C6), Color(0x77FFFFFF), Color(0x44A0AABD), Color(0x66FFFFFF)), startX = 4.9f * u, endX = 19.1f * u))
    drawPath(body, Color.White.copy(alpha = 0.78f), style = Stroke(0.42f * u, join = StrokeJoin.Round))
    // Vertical wire mesh.
    for (i in 0 until 7) {
        val t = i / 6f
        val topX = (5.5f + t * 12.0f) * u
        val botX = (8.0f + t * 8.0f) * u
        val path = Path().apply {
            moveTo(topX, 7.8f * u)
            quadraticTo((topX + botX) / 2f, 15f * u, botX, 21.4f * u)
        }
        drawPath(path, Color.White.copy(alpha = if (i == 0 || i == 6) 0.62f else 0.38f), style = Stroke(0.30f * u, cap = StrokeCap.Round))
    }
    // Horizontal wire rings.
    for ((row, y) in listOf(10.6f, 14.4f, 18.2f).withIndex()) {
        val inset = row * 0.9f
        val left = (5.6f + inset) * u
        val right = (18.4f - inset) * u
        drawOval(Color.White.copy(alpha = 0.42f), topLeft = Offset(left, y * u - 0.75f * u), size = Size(right - left, 1.5f * u), style = Stroke(0.28f * u))
    }
    // Rim.
    drawOval(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE3E8F0), Color(0xFFB9C2D2)), startY = 5.1f * u, endY = 8.4f * u), topLeft = Offset(4.3f * u, 5.4f * u), size = Size(15.4f * u, 3.2f * u))
    drawOval(Color.White.copy(alpha = 0.9f), topLeft = Offset(4.3f * u, 5.4f * u), size = Size(15.4f * u, 3.2f * u), style = Stroke(0.34f * u))
    drawOval(Color(0xFF7F899C).copy(alpha = 0.34f), topLeft = Offset(5.4f * u, 6.15f * u), size = Size(13.2f * u, 1.85f * u))
    drawOval(Color.White.copy(alpha = 0.75f), topLeft = Offset(5.4f * u, 6.15f * u), size = Size(13.2f * u, 1.85f * u), style = Stroke(0.22f * u))
    // Front highlight.
    drawLine(Color.White.copy(alpha = 0.55f), Offset(7.2f * u, 8.2f * u), Offset(8.6f * u, 20.6f * u), 0.55f * u, StrokeCap.Round)
    // Small embossed mark on the front, like a bin badge.
    drawCircle(Color.White.copy(alpha = 0.22f), 2.3f * u, Offset(12f * u, 14.9f * u))
}

private fun lighten(c: Color, amount: Float): Color = Color(
    red = c.red + (1f - c.red) * amount,
    green = c.green + (1f - c.green) * amount,
    blue = c.blue + (1f - c.blue) * amount,
    alpha = c.alpha,
)

private fun darken(c: Color, amount: Float): Color = Color(
    red = c.red * (1f - amount),
    green = c.green * (1f - amount),
    blue = c.blue * (1f - amount),
    alpha = c.alpha,
)
