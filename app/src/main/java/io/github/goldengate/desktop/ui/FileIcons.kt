package io.github.goldengate.desktop.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.fs.FileKind
import io.github.goldengate.desktop.fs.FsEntry
import io.github.goldengate.desktop.fs.FsRef
import io.github.goldengate.desktop.glass.Desk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small in-memory thumbnail cache for image files (decoded off the main thread). */
object Thumbnails {
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cached(key: String): ImageBitmap? = cache.get(key)

    suspend fun load(context: Context, ref: FsRef, maxPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = ref.key + "@" + maxPx
        cache.get(key)?.let { return@withContext it }
        try {
            fun open() = when (ref) {
                is FsRef.Local -> ref.file.inputStream()
                is FsRef.Saf -> context.contentResolver.openInputStream(ref.uri)
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
            val bmp = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            bmp?.asImageBitmap()?.also { cache.put(key, it) }
        } catch (_: Throwable) { null }
    }
}

/** Finder-style icon for a file or folder. Images show a real thumbnail. */
@Composable
fun FileIcon(entry: FsEntry, size: Dp, modifier: Modifier = Modifier) {
    if (entry.kind == FileKind.Image) {
        val ctx = LocalContext.current
        val px = (size.value * 2.5f).toInt().coerceAtLeast(64)
        var bmp by remember(entry.ref.key) { mutableStateOf(Thumbnails.cached(entry.ref.key + "@" + px)) }
        LaunchedEffect(entry.ref.key, entry.modified) { if (bmp == null) bmp = Thumbnails.load(ctx, entry.ref, px) }
        val b = bmp
        if (b != null) {
            Box(modifier.size(size), contentAlignment = Alignment.Center) {
                val ratio = b.width / b.height.toFloat()
                val w = if (ratio >= 1f) size * 0.92f else size * 0.92f * ratio
                val h = if (ratio >= 1f) size * 0.92f / ratio else size * 0.92f
                Image(
                    b, entry.name,
                    Modifier.size(w, h).shadow(3.dp, RoundedCornerShape(3.dp)).clip(RoundedCornerShape(3.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            return
        }
    }
    val ext = entry.name.substringAfterLast('.', "").take(4).uppercase()
    val dark = Desk.colors.dark
    Canvas(modifier.size(size)) {
        if (entry.isDirectory) drawFolder(entry.name) else drawDocument(entry.kind, ext, dark)
    }
}

/** The classic tabbed desktop folder, with a soft body gradient and an embossed symbol. */
fun DrawScope.drawFolder(name: String = "") {
    val w = size.width; val h = size.height
    val top = h * 0.17f
    val bottom = h * 0.87f
    // Soft contact shadow under the folder.
    drawOval(Color.Black.copy(alpha = 0.16f), topLeft = Offset(w * 0.12f, bottom - h * 0.04f), size = Size(w * 0.76f, h * 0.12f))
    // Back panel with the tab.
    val back = Path().apply {
        moveTo(w * 0.055f, top + h * 0.075f)
        quadraticTo(w * 0.055f, top, w * 0.115f, top)
        lineTo(w * 0.375f, top)
        quadraticTo(w * 0.43f, top, w * 0.47f, top + h * 0.055f)
        lineTo(w * 0.505f, top + h * 0.095f)
        lineTo(w * 0.885f, top + h * 0.095f)
        quadraticTo(w * 0.945f, top + h * 0.095f, w * 0.945f, top + h * 0.16f)
        lineTo(w * 0.945f, bottom)
        lineTo(w * 0.055f, bottom)
        close()
    }
    drawPath(back, Brush.verticalGradient(listOf(Color(0xFF3F9BF0), Color(0xFF2475DD)), startY = top, endY = bottom))
    // Inner darker slot where the front edge sits.
    drawRoundRect(
        Color(0xFF1762C6).copy(alpha = 0.70f),
        topLeft = Offset(w * 0.07f, top + h * 0.20f), size = Size(w * 0.86f, h * 0.07f), cornerRadius = CornerRadius(w * 0.04f),
    )
    // Front panel.
    val frontTop = top + h * 0.235f
    val frontH = bottom - frontTop
    drawRoundRect(
        Brush.verticalGradient(listOf(Color(0xFF93D2FF), Color(0xFF5FB2F6), Color(0xFF358CE8)), startY = frontTop, endY = bottom),
        topLeft = Offset(w * 0.04f, frontTop), size = Size(w * 0.92f, frontH), cornerRadius = CornerRadius(w * 0.075f),
    )
    // Glossy top edge and side glints.
    drawLine(Color.White.copy(alpha = 0.65f), Offset(w * 0.10f, frontTop + h * 0.022f), Offset(w * 0.90f, frontTop + h * 0.022f), h * 0.018f, StrokeCap.Round)
    drawRect(
        Brush.horizontalGradient(0f to Color.White.copy(alpha = 0.28f), 0.16f to Color.Transparent, 0.84f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.10f)),
        topLeft = Offset(w * 0.04f, frontTop), size = Size(w * 0.92f, frontH),
    )
    drawLine(Color(0xFF1D6BD4).copy(alpha = 0.35f), Offset(w * 0.085f, bottom - h * 0.03f), Offset(w * 0.915f, bottom - h * 0.03f), h * 0.016f, StrokeCap.Round)
    // Special folders get a light embossed symbol, like Finder.
    val key = name.lowercase()
    val glyph = when {
        key.startsWith("document") -> Glyph.Doc
        key.startsWith("download") -> Glyph.Download
        key.startsWith("picture") || key.startsWith("photo") -> Glyph.Image
        key.startsWith("music") -> Glyph.Music
        key.startsWith("desktop") -> Glyph.Desktop
        key.startsWith("movie") || key.startsWith("video") -> Glyph.Play
        key.startsWith("application") -> Glyph.Grid
        key.startsWith("trash") -> Glyph.Trash
        else -> null
    }
    if (glyph != null) {
        val gs = w * 0.30f
        translate(w / 2f - gs / 2f, frontTop + frontH / 2f - gs / 2f + h * 0.01f) {
            drawIntoGlyph(glyph, gs, Color.White.copy(alpha = 0.82f))
        }
    }
}

private fun DrawScope.drawIntoGlyph(glyph: Glyph, s: Float, color: Color) {
    val old = drawContext.size
    drawContext.size = Size(s, s)
    drawGlyph(glyph, color, 2.1f)
    drawContext.size = old
}

/** A clean white document page with a folded corner, faint text lines and a coloured badge. */
fun DrawScope.drawDocument(kind: FileKind, ext: String, dark: Boolean) {
    val w = size.width; val h = size.height
    val l = w * 0.17f; val r = w * 0.83f; val t = h * 0.055f; val b = h * 0.945f
    val fold = w * 0.215f
    val page = Path().apply {
        moveTo(l + w * 0.045f, t)
        lineTo(r - fold, t)
        lineTo(r, t + fold)
        lineTo(r, b - w * 0.045f)
        quadraticTo(r, b, r - w * 0.045f, b)
        lineTo(l + w * 0.045f, b)
        quadraticTo(l, b, l, b - w * 0.045f)
        lineTo(l, t + w * 0.045f)
        quadraticTo(l, t, l + w * 0.045f, t)
        close()
    }
    // Soft drop shadow.
    drawOval(Color.Black.copy(alpha = 0.16f), topLeft = Offset(l + w * 0.02f, b - h * 0.05f), size = Size(r - l - w * 0.04f, h * 0.09f))
    drawPath(page, Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF5F6FA), Color(0xFFE9ECF2)), startY = t, endY = b))
    drawPath(page, Color(0xFF8E93A0).copy(alpha = 0.42f), style = Stroke(w * 0.012f))
    // Folded corner.
    val ear = Path().apply { moveTo(r - fold, t); lineTo(r - fold, t + fold); lineTo(r, t + fold); close() }
    drawPath(ear, Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFCDD3DE)), start = Offset(r - fold, t), end = Offset(r, t + fold)))
    drawLine(Color(0xFFA9B0BF).copy(alpha = 0.6f), Offset(r - fold, t + fold), Offset(r - fold, t), w * 0.009f, StrokeCap.Round)
    drawLine(Color(0xFFA9B0BF).copy(alpha = 0.6f), Offset(r - fold, t + fold), Offset(r, t + fold), w * 0.009f, StrokeCap.Round)
    val accent = when (kind) {
        FileKind.Text, FileKind.Markdown -> Color(0xFF8E8E93)
        FileKind.Csv -> Color(0xFF30A14E)
        FileKind.Pdf -> Color(0xFFE5453A)
        FileKind.Audio -> Color(0xFFFF375F)
        FileKind.Video -> Color(0xFF5E5CE6)
        FileKind.Web -> Color(0xFF0A84FF)
        FileKind.Archive -> Color(0xFFB08A4E)
        FileKind.Image -> Color(0xFF34C759)
        else -> Color(0xFF8E8E93)
    }
    if (kind == FileKind.Text || kind == FileKind.Markdown || kind == FileKind.Other) {
        // Faux text lines.
        val lh = h * 0.068f
        var y = t + fold + lh * 1.05f
        var i = 0
        while (y < b - h * 0.34f) {
            val len = if (i % 4 == 3) 0.52f else 0.94f
            val x0 = l + w * 0.085f
            val full = (r - l) - w * 0.17f
            drawLine(Color(0xFFCDD1D9), Offset(x0, y), Offset(x0 + full * len, y), h * 0.021f, StrokeCap.Round)
            y += lh; i++
        }
    } else {
        val gs = w * 0.34f
        translate(w / 2f - gs / 2f, t + fold * 0.75f) {
            drawIntoGlyph(when (kind) {
                FileKind.Audio -> Glyph.Music; FileKind.Video -> Glyph.Play; FileKind.Web -> Glyph.Globe
                FileKind.Csv -> Glyph.Grid; FileKind.Archive -> Glyph.Folder; FileKind.Pdf -> Glyph.Doc; else -> Glyph.Doc
            }, gs, accent)
        }
    }
    // Coloured badge with the file extension, like a Finder info badge.
    if (ext.isNotBlank()) {
        val bandH = h * 0.155f
        val bandW = r - l - w * 0.12f
        val bandTop = b - bandH - h * 0.055f
        drawRoundRect(Brush.verticalGradient(listOf(accent, darken(accent, 0.16f)), startY = bandTop, endY = bandTop + bandH), topLeft = Offset(l + w * 0.06f, bandTop), size = Size(bandW, bandH), cornerRadius = CornerRadius(bandH * 0.32f))
        drawRoundRect(Color.White.copy(alpha = 0.25f), topLeft = Offset(l + w * 0.06f, bandTop + bandH * 0.10f), size = Size(bandW, bandH * 0.28f), cornerRadius = CornerRadius(bandH * 0.16f))
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
            color = Color.White.toArgb()
            textSize = bandH * 0.72f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            isFakeBoldText = true
        }
        val baseline = bandTop + bandH * 0.5f - (paint.descent() + paint.ascent()) / 2f
        drawContext.canvas.nativeCanvas.drawText(ext, w / 2f, baseline, paint)
    }
}

private fun darken(c: Color, amount: Float): Color = Color(c.red * (1f - amount), c.green * (1f - amount), c.blue * (1f - amount), c.alpha)

/** File extension badge text drawn over [FileIcon] by callers that need it. */
@Composable
fun ExtBadge(ext: String, size: Dp) {
    DeskText(ext, Desk.type.caption.copy(fontSize = (size.value * 0.13f).coerceAtLeast(6f).sp, fontWeight = FontWeight.Bold), color = Color.White)
}
