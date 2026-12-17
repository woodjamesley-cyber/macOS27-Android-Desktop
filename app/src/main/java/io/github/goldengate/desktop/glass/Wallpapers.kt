package io.github.goldengate.desktop.glass

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Original, procedurally painted wallpapers (no Apple artwork is bundled). Each has a light and
 * a dark variant so the desktop follows the appearance setting, like dynamic wallpapers.
 */
enum class Wallpaper(val label: String) {
    GoldenGate("Golden Gate"),
    Tahoe("Tahoe"),
    Sonoma("Sonoma"),
    Sequoia("Sequoia"),
    GoldenHour("Golden Hour"),
    BayFog("Bay Fog"),
    Aurora("Aurora"),
    MidnightBloom("Midnight Bloom"),
    Citrus("Citrus"),
    Graphite("Graphite");

    companion object {
        fun byId(id: String): Wallpaper = entries.firstOrNull { it.name == id } ?: GoldenGate
    }
}

private fun withAlpha(color: Int, a: Int): Int = (color and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)
private fun withAlpha(color: Long, a: Int): Int = withAlpha(color.toInt(), a)
private fun rgb(hex: Long): Int = (0xFF000000L or (hex and 0xFFFFFFL)).toInt()
private fun argb(hex: Long): Int = hex.toInt()

private fun fillStyle(p: Paint, color: Int): Paint {
    p.shader = null; p.color = color; p.style = Paint.Style.FILL
    return p
}

private fun strokeStyle(p: Paint, color: Int, width: Float): Paint {
    p.shader = null; p.color = color; p.style = Paint.Style.STROKE
    p.strokeWidth = width; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
    return p
}

private fun vGradient(p: Paint, y0: Float, y1: Float, colors: IntArray, stops: FloatArray? = null) {
    p.shader = LinearGradient(0f, y0, 0f, y1, colors, stops, Shader.TileMode.CLAMP)
    p.style = Paint.Style.FILL
}

private fun dGradient(p: Paint, x0: Float, y0: Float, x1: Float, y1: Float, colors: IntArray, stops: FloatArray? = null) {
    p.shader = LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP)
    p.style = Paint.Style.FILL
}

/** A soft-edged ellipse glow (radial gradient squeezed through a canvas scale). */
private fun softEllipse(c: Canvas, p: Paint, cx: Float, cy: Float, rx: Float, ry: Float, color: Int, alpha: Int) {
    if (rx <= 0f || ry <= 0f || alpha <= 0) return
    val rgbOnly = color and 0x00FFFFFF
    c.save()
    c.scale(1f, ry / rx, cx, cy)
    p.shader = RadialGradient(
        cx, cy, rx,
        intArrayOf(rgbOnly or (alpha.coerceIn(0, 255) shl 24), rgbOnly or ((alpha * 0.5f).toInt().coerceIn(0, 255) shl 24), rgbOnly),
        floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
    )
    p.style = Paint.Style.FILL
    c.drawCircle(cx, cy, rx, p)
    c.restore()
}

private fun stars(c: Canvas, wf: Float, maxY: Float, seed: Int) {
    val rnd = Random(seed * 17 + 3)
    val count = (wf / 16f).toInt().coerceIn(18, 90)
    val star = Paint()
    repeat(count) {
        val x = rnd.nextFloat() * wf
        val y = rnd.nextFloat() * maxY
        val r = 0.55f + rnd.nextFloat() * 1.25f
        star.color = withAlpha(0xFFFFFF, 50 + rnd.nextInt(150))
        c.drawCircle(x, y, r, star)
    }
}

/** Gentle vignette and fine film grain to add depth and avoid banding on 8-bit panels. */
private fun finish(c: Canvas, p: Paint, w: Int, h: Int, dark: Boolean, seed: Int, vignette: Int = if (dark) 0x64 else 0x2A) {
    val dim = max(w, h).toFloat()
    p.shader = RadialGradient(
        w / 2f, h * 0.46f, dim * 0.88f,
        intArrayOf(0x00000000, withAlpha(0x000000, vignette)), floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP,
    )
    p.style = Paint.Style.FILL
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    val grain = Paint()
    val rnd = Random(seed + 1)
    val count = (w.toLong() * h / 130L).coerceAtMost(28000L).toInt()
    for (i in 0 until count) {
        grain.color = if (rnd.nextBoolean()) 0x0AFFFFFF else 0x0A000000
        c.drawPoint(rnd.nextFloat() * w, rnd.nextFloat() * h, grain)
    }
}

private data class RidgeSpec(val baseY: Float, val amp: Float, val freq: Float, val phase: Float, val top: Int, val bottom: Int)

private fun ridgeY(x: Float, wf: Float, baseY: Float, amp: Float, freq: Float, phase: Float): Float {
    val t = x / wf * 2f * PI.toFloat()
    return baseY - amp * (0.62f * sin(t * freq + phase) + 0.26f * sin(t * freq * 2.35f + phase * 1.9f) + 0.12f * sin(t * freq * 4.1f + phase * 0.7f))
}

private fun ridge(c: Canvas, p: Paint, wf: Float, hf: Float, spec: RidgeSpec, rimColor: Int = 0, rimAlpha: Int = 0) {
    val baseY = hf * spec.baseY
    val amp = hf * spec.amp
    val samples = 96
    val path = Path()
    val topPath = Path()
    val x0y = ridgeY(0f, wf, baseY, amp, spec.freq, spec.phase)
    path.moveTo(-4f, hf + 4f)
    path.lineTo(-4f, x0y)
    topPath.moveTo(-4f, x0y)
    for (i in 1..samples) {
        val x = wf * i / samples
        val y = ridgeY(x, wf, baseY, amp, spec.freq, spec.phase)
        path.lineTo(x, y)
        topPath.lineTo(x, y)
    }
    path.lineTo(wf + 4f, hf + 4f)
    path.close()
    vGradient(p, baseY - amp * 1.6f, hf, intArrayOf(spec.top, spec.bottom))
    c.drawPath(path, p)
    if (rimAlpha > 0) {
        strokeStyle(p, withAlpha(rimColor, rimAlpha), max(1.2f, hf * 0.0032f))
        c.drawPath(topPath, p)
    }
}

private fun ribbon(
    c: Canvas, p: Paint, wf: Float, hf: Float,
    baseY: Float, amp: Float, thick: Float, freq: Float, phase: Float,
    topColor: Int, bottomColor: Int, edgeColor: Int, edgeAlpha: Int,
) {
    val samples = 84
    fun topY(x: Float): Float {
        val t = x / wf * 2f * PI.toFloat()
        return baseY + amp * (0.70f * sin(t * freq + phase) + 0.30f * sin(t * freq * 1.9f + phase * 1.6f))
    }
    fun thickAt(x: Float): Float {
        val t = x / wf * 2f * PI.toFloat()
        return thick * (0.58f + 0.42f * sin(t * freq * 0.8f + phase * 2.1f))
    }
    val band = Path()
    val topPath = Path()
    band.moveTo(-6f, topY(-6f))
    topPath.moveTo(-6f, topY(-6f))
    for (i in 1..samples) {
        val x = wf * i / samples
        val y = topY(x)
        band.lineTo(x, y)
        topPath.lineTo(x, y)
    }
    for (i in samples downTo 0) {
        val x = wf * i / samples
        band.lineTo(x, topY(x) + thickAt(x))
    }
    band.lineTo(-6f, topY(-6f) + thickAt(-6f))
    band.close()
    vGradient(p, baseY - amp * 1.3f, baseY + amp * 1.3f + thick, intArrayOf(topColor, bottomColor))
    c.drawPath(band, p)
    strokeStyle(p, withAlpha(edgeColor, edgeAlpha), max(1.0f, hf * 0.0022f))
    c.drawPath(topPath, p)
    // Bright specular streak just under the top edge.
    strokeStyle(p, withAlpha(0xFFFFFF, (edgeAlpha * 0.35f).toInt()), max(0.8f, hf * 0.0014f))
    c.save()
    c.translate(0f, thick * 0.16f)
    c.drawPath(topPath, p)
    c.restore()
}

object WallpaperPainter {

    fun paint(wallpaper: Wallpaper, dark: Boolean, width: Int, height: Int, seed: Int = wallpaper.ordinal * 31 + 7): Bitmap {
        val w = max(1, width)
        val h = max(1, height)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        when (wallpaper) {
            Wallpaper.GoldenGate -> paintGoldenGate(c, p, w, h, dark, seed)
            Wallpaper.Tahoe -> paintTahoe(c, p, w, h, dark, seed)
            Wallpaper.Sonoma -> paintSonoma(c, p, w, h, dark, seed)
            Wallpaper.Sequoia -> paintSequoia(c, p, w, h, dark, seed)
            else -> paintAbstract(c, p, wallpaper, dark, w, h, seed)
        }
        return bmp
    }

    // ---------------------------------------------------------------------------------------------
    // Golden Gate: sunset over the bay with the bridge silhouette, fog banks and water reflections.
    // ---------------------------------------------------------------------------------------------
    private fun paintGoldenGate(c: Canvas, p: Paint, w: Int, h: Int, dark: Boolean, seed: Int) {
        val wf = w.toFloat(); val hf = h.toFloat()
        val horizon = hf * 0.635f
        val skyCols = if (dark) intArrayOf(
            argb(0xFF060A22), argb(0xFF101848), argb(0xFF2B2262), argb(0xFF612F6E), argb(0xFF9E4269), argb(0xFFD46A5C),
        ) else intArrayOf(
            argb(0xFF1C388C), argb(0xFF3C4DB4), argb(0xFF8752B3), argb(0xFFDE6C7E), argb(0xFFFF9B62), argb(0xFFFFD48E),
        )
        vGradient(p, 0f, horizon, skyCols, floatArrayOf(0f, 0.26f, 0.52f, 0.74f, 0.90f, 1f))
        c.drawRect(0f, 0f, wf, horizon, p)
        if (dark) stars(c, wf, horizon * 0.60f, seed)

        // Sun / moon and glow.
        val sunX = wf * 0.655f
        val sunY = horizon - hf * 0.105f
        if (dark) {
            softEllipse(c, p, sunX, horizon, wf * 0.46f, hf * 0.115f, argb(0xFFFF8C5A), 120)
            softEllipse(c, p, sunX, sunY, hf * 0.30f, hf * 0.14f, argb(0xFFFFA36A), 70)
            val mx = wf * 0.80f; val my = hf * 0.165f; val mr = max(2f, hf * 0.030f)
            softEllipse(c, p, mx, my, mr * 5.5f, mr * 5.5f, argb(0xFFCFE0FF), 60)
            fillStyle(p, argb(0xFFFFF3D8)); c.drawCircle(mx, my, mr, p)
            fillStyle(p, withAlpha(0xFFB9C6EA, 90)); c.drawCircle(mx - mr * 0.28f, my - mr * 0.22f, mr * 0.22f, p)
            c.drawCircle(mx + mr * 0.30f, my + mr * 0.28f, mr * 0.16f, p)
        } else {
            softEllipse(c, p, sunX, sunY, hf * 0.42f, hf * 0.34f, argb(0xFFFFDD9A), 190)
            softEllipse(c, p, sunX, sunY, hf * 0.18f, hf * 0.16f, argb(0xFFFFF6D8), 235)
            fillStyle(p, argb(0xFFFFFAE6)); c.drawCircle(sunX, sunY, max(1.5f, hf * 0.048f), p)
        }

        // Distant headlands on both sides of the Golden Gate.
        val hillColor = if (dark) argb(0xFF110F33) else argb(0xFF4C3172)
        val leftHill = Path().apply {
            moveTo(0f, horizon + 1f)
            lineTo(0f, horizon - hf * 0.080f)
            cubicTo(wf * 0.055f, horizon - hf * 0.112f, wf * 0.13f, horizon - hf * 0.100f, wf * 0.185f, horizon - hf * 0.052f)
            cubicTo(wf * 0.245f, horizon - hf * 0.018f, wf * 0.30f, horizon - hf * 0.010f, wf * 0.37f, horizon)
            lineTo(wf * 0.37f, horizon + 1f)
            close()
        }
        fillStyle(p, hillColor); c.drawPath(leftHill, p)
        val rightHill = Path().apply {
            moveTo(wf * 0.66f, horizon + 1f)
            lineTo(wf * 0.66f, horizon - hf * 0.004f)
            cubicTo(wf * 0.74f, horizon - hf * 0.052f, wf * 0.86f, horizon - hf * 0.078f, wf, horizon - hf * 0.050f)
            lineTo(wf, horizon + 1f)
            close()
        }
        fillStyle(p, withAlpha(hillColor, 235)); c.drawPath(rightHill, p)

        // Water.
        val waterCols = if (dark) intArrayOf(
            argb(0xFF3A2A60), argb(0xFF1B1C4D), argb(0xFF0C1130), argb(0xFF05081B),
        ) else intArrayOf(
            argb(0xFFF29A6E), argb(0xFFC8648A), argb(0xFF6C449E), argb(0xFF2C2568),
        )
        vGradient(p, horizon, hf, waterCols, floatArrayOf(0f, 0.24f, 0.62f, 1f))
        c.drawRect(0f, horizon, wf, hf, p)

        // Horizon haze.
        softEllipse(c, p, sunX, horizon, wf * 0.55f, hf * 0.035f, if (dark) argb(0xFFFFA070) else argb(0xFFFFE0A8), if (dark) 70 else 120)

        // Sun reflection shimmering down the water.
        val reflColor = if (dark) argb(0xFFFF9A66) else argb(0xFFFFE4B4)
        var yy = horizon + hf * 0.008f
        var k = 0
        while (yy < hf * 0.975f) {
            val t = ((yy - horizon) / (hf - horizon)).coerceIn(0f, 1f)
            val rx = wf * (0.035f + 0.10f * t)
            val ry = hf * 0.006f + hf * 0.011f * t
            val drift = sin(k * 1.9f) * wf * 0.010f
            softEllipse(c, p, sunX + drift, yy, rx, ry, reflColor, ((if (dark) 85 else 125) * (1f - t * 0.55f)).toInt())
            yy += hf * (0.016f + 0.022f * t)
            k++
        }
        // A few crisp glints on the water.
        val glint = strokeStyle(Paint(), reflColor, max(1f, hf * 0.0022f))
        val grnd = Random(seed + 9)
        repeat(16) { i ->
            val gy = horizon + hf * (0.02f + grnd.nextFloat() * 0.34f)
            val gw = wf * (0.015f + grnd.nextFloat() * 0.055f)
            val gx = sunX + (grnd.nextFloat() - 0.5f) * wf * 0.20f
            glint.color = withAlpha(reflColor, (if (dark) 90 else 130) - i * 3)
            c.drawLine(gx - gw, gy, gx + gw, gy, glint)
        }

        // Fog banks drifting across the bay.
        val fogColor = if (dark) argb(0xFF8C7FB8) else argb(0xFFFFE4D0)
        softEllipse(c, p, wf * 0.22f, horizon - hf * 0.035f, wf * 0.40f, hf * 0.060f, fogColor, if (dark) 34 else 62)
        softEllipse(c, p, wf * 0.80f, horizon - hf * 0.090f, wf * 0.34f, hf * 0.050f, fogColor, if (dark) 30 else 55)
        softEllipse(c, p, wf * 0.50f, horizon + hf * 0.030f, wf * 0.60f, hf * 0.035f, fogColor, if (dark) 24 else 46)

        // ---- Bridge.
        val deckY = horizon - hf * 0.014f
        val x1 = wf * 0.175f
        val x2 = wf * 0.415f
        val towerTop = horizon - hf * 0.325f
        val bridgeColor = if (dark) argb(0xFF04050F) else argb(0xFF2A1742)
        val rimWarm = if (dark) argb(0xFF6A4A7A) else argb(0xFFFFB07A)

        val sagY = deckY - hf * 0.050f
        val leftStartY = deckY - hf * 0.090f
        fun leftCableY(x: Float): Float {
            val t = (x / x1).coerceIn(0f, 1f)
            return leftStartY + (towerTop - leftStartY) * (t * t * (3f - 2f * t))
        }
        fun mainCableY(x: Float): Float {
            val t = ((x - x1) / (x2 - x1)).coerceIn(0f, 1f)
            return towerTop + (sagY - towerTop) * (1f - (2f * t - 1f) * (2f * t - 1f))
        }
        fun rightCableY(x: Float): Float {
            val t = ((x - x2) / (wf - x2)).coerceIn(0f, 1f)
            return towerTop + (deckY - towerTop) * (t * t)
        }

        // Vertical suspender cables.
        val susp = strokeStyle(Paint(), withAlpha(bridgeColor, 210), max(0.7f, hf * 0.0016f))
        val step = max(3.6f, wf * 0.0145f)
        var sx = step * 0.55f
        while (sx < wf) {
            val cy = when {
                sx < x1 -> leftCableY(sx)
                sx <= x2 -> mainCableY(sx)
                else -> rightCableY(sx)
            }
            if (cy < deckY - hf * 0.003f) c.drawLine(sx, cy, sx, deckY, susp)
            sx += step
        }

        // Main cables.
        val cable = strokeStyle(Paint(), bridgeColor, max(1.5f, hf * 0.0052f))
        val cablePath = Path().apply {
            moveTo(0f, leftStartY)
            for (i in 1..20) { val x = x1 * i / 20f; lineTo(x, leftCableY(x)) }
            for (i in 1..30) { val x = x1 + (x2 - x1) * i / 30f; lineTo(x, mainCableY(x)) }
            for (i in 1..26) { val x = x2 + (wf - x2) * i / 26f; lineTo(x, rightCableY(x)) }
        }
        c.drawPath(cablePath, cable)

        // Tower legs, cross bracing and stepped tops.
        val legGap = max(3.4f, wf * 0.0135f)
        val legW = max(1.7f, wf * 0.0062f)
        val braceW = max(1.1f, hf * 0.0032f)
        val diag = strokeStyle(Paint(), bridgeColor, max(0.9f, hf * 0.0024f))
        val bh = deckY - towerTop
        fun tower(tx: Float) {
            fillStyle(p, bridgeColor)
            c.drawRect(tx - legGap / 2f - legW / 2f, towerTop, tx - legGap / 2f + legW / 2f, deckY + hf * 0.02f, p)
            c.drawRect(tx + legGap / 2f - legW / 2f, towerTop, tx + legGap / 2f + legW / 2f, deckY + hf * 0.02f, p)
            c.drawRect(tx - legGap * 0.44f, towerTop - hf * 0.010f, tx + legGap * 0.44f, towerTop + hf * 0.014f, p)
            for (frac in floatArrayOf(0.10f, 0.30f, 0.52f, 0.74f, 0.92f)) {
                val y = towerTop + bh * frac
                c.drawRect(tx - legGap / 2f, y - braceW / 2f, tx + legGap / 2f, y + braceW / 2f, p)
            }
            c.drawLine(tx - legGap / 2f, towerTop + bh * 0.30f, tx + legGap / 2f, towerTop + bh * 0.10f, diag)
            c.drawLine(tx + legGap / 2f, towerTop + bh * 0.30f, tx - legGap / 2f, towerTop + bh * 0.10f, diag)
            // Warm rim light on the sun-facing side.
            val rim = strokeStyle(Paint(), withAlpha(rimWarm, if (dark) 120 else 150), max(0.8f, hf * 0.0022f))
            c.drawLine(tx + legGap / 2f + legW / 2f, towerTop, tx + legGap / 2f + legW / 2f, deckY, rim)
        }
        tower(x1); tower(x2)

        // Deck and railing.
        fillStyle(p, bridgeColor)
        c.drawRect(0f, deckY, wf, deckY + max(2f, hf * 0.0075f), p)
        strokeStyle(p, withAlpha(bridgeColor, 200), max(1f, hf * 0.0026f))
        c.drawLine(0f, deckY - hf * 0.008f, wf, deckY - hf * 0.008f, p)

        // Road deck lights.
        val dotR = max(0.9f, hf * 0.0026f)
        val lightColor = if (dark) argb(0xFFFFE2A0) else argb(0xFFFFF3D2)
        val lstep = max(9f, wf * 0.048f)
        var lx = lstep * 0.5f
        while (lx < wf) {
            val a = if (dark) 235 else 190
            if (dark) {
                softEllipse(c, p, lx, deckY + hf * 0.016f, dotR * 6f, dotR * 6f, lightColor, 60)
            }
            fillStyle(p, withAlpha(lightColor, a))
            c.drawCircle(lx, deckY + hf * 0.016f, dotR, p)
            lx += lstep
        }
        // Tiny red beacons on the tower tops.
        fillStyle(p, withAlpha(0xFFFF5348, if (dark) 240 else 170))
        c.drawCircle(x1, towerTop - hf * 0.012f, max(1f, hf * 0.0032f), p)
        c.drawCircle(x2, towerTop - hf * 0.012f, max(1f, hf * 0.0032f), p)

        // Low fog drifting through the bridge base.
        softEllipse(c, p, wf * 0.30f, horizon + hf * 0.018f, wf * 0.50f, hf * 0.035f, fogColor, if (dark) 26 else 48)
        softEllipse(c, p, wf * 0.74f, horizon + hf * 0.040f, wf * 0.42f, hf * 0.030f, fogColor, if (dark) 22 else 40)

        finish(c, p, w, h, dark, seed, if (dark) 0x70 else 0x2A)
    }

    // ---------------------------------------------------------------------------------------------
    // Tahoe: layered translucent glass ribbons over a luminous blue/violet gradient.
    // ---------------------------------------------------------------------------------------------
    private fun paintTahoe(c: Canvas, p: Paint, w: Int, h: Int, dark: Boolean, seed: Int) {
        val wf = w.toFloat(); val hf = h.toFloat()
        val base = if (dark) intArrayOf(
            argb(0xFF03102B), argb(0xFF0A2A5E), argb(0xFF15477C), argb(0xFF3A2E88),
        ) else intArrayOf(
            argb(0xFF63C8FF), argb(0xFF3A87FF), argb(0xFF5E6BFF), argb(0xFF9B6BFF),
        )
        dGradient(p, 0f, 0f, wf, hf, base, floatArrayOf(0f, 0.38f, 0.72f, 1f))
        c.drawRect(0f, 0f, wf, hf, p)
        if (dark) {
            softEllipse(c, p, wf * 0.18f, hf * 0.20f, wf * 0.58f, hf * 0.42f, argb(0xFF2BC8FF), 95)
            softEllipse(c, p, wf * 0.82f, hf * 0.28f, wf * 0.52f, hf * 0.40f, argb(0xFF7A5BFF), 98)
            softEllipse(c, p, wf * 0.50f, hf * 0.95f, wf * 0.72f, hf * 0.34f, argb(0xFF1F8FD0), 78)
        } else {
            softEllipse(c, p, wf * 0.16f, hf * 0.18f, wf * 0.58f, hf * 0.44f, argb(0xFF9FF0FF), 150)
            softEllipse(c, p, wf * 0.85f, hf * 0.26f, wf * 0.52f, hf * 0.42f, argb(0xFFC3A6FF), 130)
            softEllipse(c, p, wf * 0.55f, hf * 0.92f, wf * 0.74f, hf * 0.36f, argb(0xFF6FA8FF), 120)
        }
        if (dark) {
            ribbon(c, p, wf, hf, hf * 0.30f, hf * 0.060f, hf * 0.050f, 1.10f, 0.30f, withAlpha(0xFF4FD8FF, 135), withAlpha(0xFF1F7FCF, 30), argb(0xFFBFF4FF), 125)
            ribbon(c, p, wf, hf, hf * 0.42f, hf * 0.070f, hf * 0.065f, 1.35f, 2.10f, withAlpha(0xFF7A6BFF, 130), withAlpha(0xFF3F3BC0, 30), argb(0xFFD9C8FF), 110)
            ribbon(c, p, wf, hf, hf * 0.55f, hf * 0.080f, hf * 0.075f, 0.90f, 4.00f, withAlpha(0xFF40E0D0, 125), withAlpha(0xFF1A7F9A, 24), argb(0xFFA8FFF2), 130)
            ribbon(c, p, wf, hf, hf * 0.70f, hf * 0.085f, hf * 0.090f, 1.20f, 1.20f, withAlpha(0xFF3D7BFF, 130), withAlpha(0xFF153A9A, 18), argb(0xFFB8D8FF), 120)
            ribbon(c, p, wf, hf, hf * 0.86f, hf * 0.070f, hf * 0.095f, 1.00f, 3.40f, withAlpha(0xFF4A9BFF, 120), withAlpha(0xFF122C7A, 12), argb(0xFFCBE6FF), 95)
        } else {
            ribbon(c, p, wf, hf, hf * 0.26f, hf * 0.060f, hf * 0.050f, 1.10f, 0.40f, withAlpha(0xFFFFFF, 150), withAlpha(0xFFFFFF, 22), 0xFFFFFF, 150)
            ribbon(c, p, wf, hf, hf * 0.38f, hf * 0.075f, hf * 0.070f, 1.30f, 2.40f, withAlpha(0xFF9EEBFF, 135), withAlpha(0xFF2B8BFF, 22), 0xFFFFFF, 125)
            ribbon(c, p, wf, hf, hf * 0.52f, hf * 0.085f, hf * 0.085f, 0.95f, 4.20f, withAlpha(0xFFFFFF, 135), withAlpha(0xFF8A7BFF, 26), 0xFFFFFF, 140)
            ribbon(c, p, wf, hf, hf * 0.68f, hf * 0.090f, hf * 0.100f, 1.20f, 1.30f, withAlpha(0xFF6BB8FF, 135), withAlpha(0xFF264FBF, 24), argb(0xFFE6F3FF), 120)
            ribbon(c, p, wf, hf, hf * 0.86f, hf * 0.075f, hf * 0.110f, 1.05f, 3.30f, withAlpha(0xFF7FA6FF, 135), withAlpha(0xFF1E3AA8, 18), argb(0xFFDDEEFF), 105)
        }
        // Broad glassy highlight sweeping across the top-left.
        softEllipse(c, p, wf * 0.28f, hf * 0.10f, wf * 0.46f, hf * 0.16f, 0xFFFFFF, if (dark) 26 else 78)
        finish(c, p, w, h, dark, seed, if (dark) 0x66 else 0x24)
    }

    // ---------------------------------------------------------------------------------------------
    // Sonoma: rolling golden-hour hills with layered ridges and drifting haze.
    // ---------------------------------------------------------------------------------------------
    private fun paintSonoma(c: Canvas, p: Paint, w: Int, h: Int, dark: Boolean, seed: Int) {
        val wf = w.toFloat(); val hf = h.toFloat()
        val sky = if (dark) intArrayOf(
            argb(0xFF090D2A), argb(0xFF181A46), argb(0xFF34285C), argb(0xFF6A3C62), argb(0xFFB8585A),
        ) else intArrayOf(
            argb(0xFFFFF0D2), argb(0xFFFFD9A0), argb(0xFFFFBC80), argb(0xFFFFA06E), argb(0xFFFF9468),
        )
        vGradient(p, 0f, hf * 0.66f, sky, floatArrayOf(0f, 0.32f, 0.62f, 0.86f, 1f))
        c.drawRect(0f, 0f, wf, hf, p)
        if (dark) stars(c, wf, hf * 0.36f, seed)
        // Sun and its glow.
        val sunX = wf * 0.30f; val sunY = hf * 0.33f
        if (dark) {
            softEllipse(c, p, wf * 0.62f, hf * 0.60f, wf * 0.58f, hf * 0.20f, argb(0xFFFF8A5A), 110)
            softEllipse(c, p, sunX, sunY, hf * 0.30f, hf * 0.30f, argb(0xFFB9C6FF), 60)
            fillStyle(p, argb(0xFFF6F1E2)); c.drawCircle(sunX, sunY, max(1.5f, hf * 0.030f), p)
        } else {
            softEllipse(c, p, sunX, sunY, hf * 0.55f, hf * 0.50f, argb(0xFFFFF3CC), 200)
            softEllipse(c, p, sunX, sunY, hf * 0.17f, hf * 0.17f, argb(0xFFFFFBE8), 245)
            fillStyle(p, argb(0xFFFFFDF2)); c.drawCircle(sunX, sunY, max(1.5f, hf * 0.048f), p)
        }
        val rims = !dark
        val specs = if (dark) listOf(
            RidgeSpec(0.60f, 0.050f, 1.10f, 0.4f, argb(0xFF3E3A68), argb(0xFF2C2850)),
            RidgeSpec(0.655f, 0.072f, 0.90f, 2.2f, argb(0xFF2E2A56), argb(0xFF211D42)),
            RidgeSpec(0.725f, 0.085f, 1.25f, 4.1f, argb(0xFF201D42), argb(0xFF171433)),
            RidgeSpec(0.805f, 0.095f, 0.85f, 1.3f, argb(0xFF15132F), argb(0xFF0E0C24)),
            RidgeSpec(0.895f, 0.100f, 1.10f, 3.2f, argb(0xFF0B0A1D), argb(0xFF070612)),
            RidgeSpec(0.995f, 0.085f, 0.95f, 5.0f, argb(0xFF05040E), argb(0xFF020208)),
        ) else listOf(
            RidgeSpec(0.60f, 0.050f, 1.10f, 0.4f, argb(0xFFF7B988), argb(0xFFE7956B)),
            RidgeSpec(0.655f, 0.072f, 0.90f, 2.2f, argb(0xFFE79C68), argb(0xFFC87850)),
            RidgeSpec(0.725f, 0.085f, 1.25f, 4.1f, argb(0xFFCB7E52), argb(0xFFA55F3E)),
            RidgeSpec(0.805f, 0.095f, 0.85f, 1.3f, argb(0xFF96593B), argb(0xFF6F402C)),
            RidgeSpec(0.895f, 0.100f, 1.10f, 3.2f, argb(0xFF5C3726), argb(0xFF39221B)),
            RidgeSpec(0.995f, 0.085f, 0.95f, 5.0f, argb(0xFF35201A), argb(0xFF1D1110)),
        )
        specs.forEachIndexed { i, spec ->
            ridge(c, p, wf, hf, spec, rimColor = if (dark) argb(0xFF8A6AA8) else argb(0xFFFFE2AE), rimAlpha = if (i < 4) (if (dark) 40 else 85 - i * 12) else 0)
            // Warm mist pooling in the valley after each far ridge.
            if (i < 4) {
                val mistY = hf * (spec.baseY + 0.035f)
                softEllipse(c, p, wf * (0.25f + i * 0.18f), mistY, wf * 0.55f, hf * 0.035f, if (dark) argb(0xFF8C7FD0) else argb(0xFFFFE9C8), if (dark) 26 else 62 - i * 8)
            }
        }
        // A few slim cypress silhouettes on a near ridge.
        val treeColor = if (dark) argb(0xFF04040A) else argb(0xFF2B1712)
        val trnd = Random(seed + 21)
        fillStyle(p, treeColor)
        for (i in 0 until 7) {
            val tx = wf * (0.52f + trnd.nextFloat() * 0.40f)
            val baseY = hf * 0.905f + trnd.nextFloat() * hf * 0.02f
            val th = hf * (0.035f + trnd.nextFloat() * 0.035f)
            val tw = th * 0.22f
            val tree = Path().apply {
                moveTo(tx, baseY - th)
                cubicTo(tx + tw * 0.9f, baseY - th * 0.55f, tx + tw, baseY - th * 0.2f, tx + tw * 0.55f, baseY)
                lineTo(tx - tw * 0.55f, baseY)
                cubicTo(tx - tw, baseY - th * 0.2f, tx - tw * 0.9f, baseY - th * 0.55f, tx, baseY - th)
                close()
            }
            c.drawPath(tree, p)
        }
        finish(c, p, w, h, dark, seed, if (dark) 0x68 else 0x26)
    }

    // ---------------------------------------------------------------------------------------------
    // Sequoia: misty layered forest ridges with soft light between them.
    // ---------------------------------------------------------------------------------------------
    private fun paintSequoia(c: Canvas, p: Paint, w: Int, h: Int, dark: Boolean, seed: Int) {
        val wf = w.toFloat(); val hf = h.toFloat()
        val sky = if (dark) intArrayOf(
            argb(0xFF031018), argb(0xFF07222C), argb(0xFF0D3640), argb(0xFF1A4E4E),
        ) else intArrayOf(
            argb(0xFFCFF0F3), argb(0xFFA6DCD0), argb(0xFFBEE6D4), argb(0xFFE4F4E0),
        )
        vGradient(p, 0f, hf * 0.70f, sky, floatArrayOf(0f, 0.38f, 0.72f, 1f))
        c.drawRect(0f, 0f, wf, hf, p)
        if (dark) stars(c, wf, hf * 0.34f, seed)
        // Soft sun (day) or moon (night) in the upper right.
        val sx = wf * 0.74f; val sy = hf * 0.17f
        if (dark) {
            softEllipse(c, p, sx, sy, hf * 0.34f, hf * 0.34f, argb(0xFFB9E6E0), 55)
            fillStyle(p, argb(0xFFEAF7F2)); c.drawCircle(sx, sy, max(1.5f, hf * 0.032f), p)
        } else {
            softEllipse(c, p, sx, sy, hf * 0.62f, hf * 0.56f, argb(0xFFFFF9DC), 170)
            softEllipse(c, p, sx, sy, hf * 0.16f, hf * 0.16f, argb(0xFFFFFFFF), 210)
        }
        // Slanting sunbeams (day only).
        if (!dark) {
            val beam = Path()
            beam.moveTo(wf * 0.66f, 0f); beam.lineTo(wf * 0.82f, 0f); beam.lineTo(wf * 0.46f, hf * 0.72f); beam.lineTo(wf * 0.30f, hf * 0.72f); beam.close()
            vGradient(p, 0f, hf * 0.72f, intArrayOf(withAlpha(0xFFFFF6D8, 46), withAlpha(0xFFFFF6D8, 0)))
            c.drawPath(beam, p)
            val beam2 = Path()
            beam2.moveTo(wf * 0.84f, 0f); beam2.lineTo(wf * 0.92f, 0f); beam2.lineTo(wf * 0.66f, hf * 0.66f); beam2.lineTo(wf * 0.58f, hf * 0.66f); beam2.close()
            vGradient(p, 0f, hf * 0.66f, intArrayOf(withAlpha(0xFFFFF6D8, 30), withAlpha(0xFFFFF6D8, 0)))
            c.drawPath(beam2, p)
        }
        val specs = if (dark) listOf(
            RidgeSpec(0.52f, 0.045f, 1.00f, 0.6f, argb(0xFF12383F), argb(0xFF0C2A31)),
            RidgeSpec(0.60f, 0.065f, 1.20f, 2.5f, argb(0xFF0F3038), argb(0xFF0A252C)),
            RidgeSpec(0.685f, 0.080f, 0.95f, 4.3f, argb(0xFF0C2930), argb(0xFF081D23)),
            RidgeSpec(0.765f, 0.090f, 1.15f, 1.5f, argb(0xFF092127), argb(0xFF06171C)),
            RidgeSpec(0.85f, 0.100f, 0.90f, 3.4f, argb(0xFF06191E), argb(0xFF041014)),
            RidgeSpec(0.94f, 0.100f, 1.05f, 5.2f, argb(0xFF041216), argb(0xFF020A0D)),
            RidgeSpec(1.02f, 0.080f, 0.90f, 0.9f, argb(0xFF020B0E), argb(0xFF010506)),
        ) else listOf(
            RidgeSpec(0.52f, 0.045f, 1.00f, 0.6f, argb(0xFFB7DDD2), argb(0xFF8FC6B8)),
            RidgeSpec(0.60f, 0.065f, 1.20f, 2.5f, argb(0xFF86C0B1), argb(0xFF62A493)),
            RidgeSpec(0.685f, 0.080f, 0.95f, 4.3f, argb(0xFF5C998B), argb(0xFF3E7C6E)),
            RidgeSpec(0.765f, 0.090f, 1.15f, 1.5f, argb(0xFF397668), argb(0xFF265C52)),
            RidgeSpec(0.85f, 0.100f, 0.90f, 3.4f, argb(0xFF1F594F), argb(0xFF133C37)),
            RidgeSpec(0.94f, 0.100f, 1.05f, 5.2f, argb(0xFF0F3A35), argb(0xFF082422)),
            RidgeSpec(1.02f, 0.080f, 0.90f, 0.9f, argb(0xFF092522), argb(0xFF03100F)),
        )
        specs.forEachIndexed { i, spec ->
            ridge(c, p, wf, hf, spec, rimColor = if (dark) argb(0xFF7FD0C8) else argb(0xFFF2FFF6), rimAlpha = if (i < 5) (if (dark) 26 else 70 - i * 10) else 0)
            if (i < 5) {
                val mistY = hf * (spec.baseY + 0.028f)
                softEllipse(c, p, wf * (0.28f + (i % 3) * 0.22f), mistY, wf * 0.58f, hf * 0.032f, if (dark) argb(0xFF9FD8D0) else argb(0xFFFFFFFF), if (dark) 26 else 96 - i * 12)
            }
        }
        finish(c, p, w, h, dark, seed, if (dark) 0x66 else 0x22)
    }

    // ---------------------------------------------------------------------------------------------
    // Abstract gradient wallpapers (Golden Hour, Bay Fog, Aurora, Midnight Bloom, Citrus, Graphite).
    // ---------------------------------------------------------------------------------------------
    private class AbstractSpec(
        val lightStops: IntArray, val darkStops: IntArray,
        val lightBlobs: IntArray, val darkBlobs: IntArray,
        val waves: Boolean,
    )

    private fun specFor(wp: Wallpaper): AbstractSpec = when (wp) {
        Wallpaper.BayFog -> AbstractSpec(
            intArrayOf(argb(0xFFDCE8F5), argb(0xFFA8C3E6), argb(0xFF7FA0D9), argb(0xFF5875C2)),
            intArrayOf(argb(0xFF0E1A2E), argb(0xFF1B2F52), argb(0xFF2A4A7A), argb(0xFF0A1220)),
            intArrayOf(argb(0xFFFFFFFF), argb(0xFF9EC9FF), argb(0xFFB8A8FF)),
            intArrayOf(argb(0xFF3B6FB8), argb(0xFF27508F), argb(0xFF5B4DA8)),
            true,
        )
        Wallpaper.Aurora -> AbstractSpec(
            intArrayOf(argb(0xFFB8F2E6), argb(0xFF6FD3C7), argb(0xFF5A8FE0), argb(0xFF7A5BD6)),
            intArrayOf(argb(0xFF04161C), argb(0xFF0B3A40), argb(0xFF1C2F6B), argb(0xFF120A2E)),
            intArrayOf(argb(0xFF7CFFCB), argb(0xFF4FC3FF), argb(0xFFC07CFF)),
            intArrayOf(argb(0xFF1FD19B), argb(0xFF2B7FD6), argb(0xFF8A3FD1)),
            true,
        )
        Wallpaper.MidnightBloom -> AbstractSpec(
            intArrayOf(argb(0xFFF6D5F0), argb(0xFFE39AD8), argb(0xFF9C6BE0), argb(0xFF4D49B8)),
            intArrayOf(argb(0xFF0B0820), argb(0xFF24103F), argb(0xFF4A1457), argb(0xFF07051A)),
            intArrayOf(argb(0xFFFF9BE0), argb(0xFF8E7BFF), argb(0xFFFFC2A8)),
            intArrayOf(argb(0xFFD4338F), argb(0xFF5B2FD9), argb(0xFF1E46B0)),
            false,
        )
        Wallpaper.Citrus -> AbstractSpec(
            intArrayOf(argb(0xFFFFF4C2), argb(0xFFFFD66B), argb(0xFFFF9F45), argb(0xFFF2625A)),
            intArrayOf(argb(0xFF2A1606), argb(0xFF5C2D0A), argb(0xFF8F3E13), argb(0xFF1E0D05)),
            intArrayOf(argb(0xFFFFF07A), argb(0xFFFFA14F), argb(0xFFFF6B8A)),
            intArrayOf(argb(0xFFE88A1A), argb(0xFFC2410C), argb(0xFF9C1D4F)),
            false,
        )
        Wallpaper.Graphite -> AbstractSpec(
            intArrayOf(argb(0xFFEDEEF2), argb(0xFFCFD2DA), argb(0xFFA9AEBB), argb(0xFF7E8494)),
            intArrayOf(argb(0xFF111214), argb(0xFF1E2024), argb(0xFF2D3038), argb(0xFF0A0B0D)),
            intArrayOf(argb(0xFFFFFFFF), argb(0xFFB7C0D6), argb(0xFFD9D2E8)),
            intArrayOf(argb(0xFF3A4152), argb(0xFF262B36), argb(0xFF4A4458)),
            true,
        )
        else -> AbstractSpec( // GoldenHour
            intArrayOf(argb(0xFFFFB36B), argb(0xFFFF7A6B), argb(0xFFB45AC9), argb(0xFF4A3FB8)),
            intArrayOf(argb(0xFF2B1A4F), argb(0xFF5A2466), argb(0xFF9A3A55), argb(0xFF1A1033)),
            intArrayOf(argb(0xFFFFD36E), argb(0xFFFF5F8F), argb(0xFF7B5CFF)),
            intArrayOf(argb(0xFFFF8A4C), argb(0xFFB3328A), argb(0xFF3E2CA8)),
            true,
        )
    }

    private fun paintAbstract(c: Canvas, p: Paint, wp: Wallpaper, dark: Boolean, w: Int, h: Int, seed: Int) {
        val wf = w.toFloat(); val hf = h.toFloat()
        val spec = specFor(wp)
        val stops = if (dark) spec.darkStops else spec.lightStops
        val blobs = if (dark) spec.darkBlobs else spec.lightBlobs
        // Diagonal base gradient gives more depth than a plain vertical one.
        dGradient(p, 0f, 0f, wf * 0.42f, hf, stops, floatArrayOf(0f, 0.36f, 0.70f, 1f))
        c.drawRect(0f, 0f, wf, hf, p)
        val rnd = Random(seed)
        // Large luminous colour fields.
        for (i in 0 until 6) {
            val color = blobs[i % blobs.size]
            val cx = (0.12f + rnd.nextFloat() * 0.76f) * wf
            val cy = (0.08f + rnd.nextFloat() * 0.84f) * hf
            val rx = wf * (0.30f + rnd.nextFloat() * 0.34f)
            val ry = rx * (0.75f + rnd.nextFloat() * 0.35f)
            softEllipse(c, p, cx, cy, rx, ry, color, if (dark) 110 + rnd.nextInt(50) else 120 + rnd.nextInt(55))
        }
        // Secondary bright accent glow.
        softEllipse(c, p, wf * (0.25f + rnd.nextFloat() * 0.5f), hf * (0.15f + rnd.nextFloat() * 0.3f), wf * 0.26f, hf * 0.22f, blobs[(rnd.nextInt(blobs.size)) % blobs.size], if (dark) 90 else 105)
        if (spec.waves) {
            for (i in 0 until 4) {
                val top = hf * (0.42f + i * 0.14f)
                val path = Path()
                val y0 = top
                path.moveTo(-wf * 0.1f, y0)
                path.cubicTo(wf * 0.25f, y0 - hf * (0.30f - i * 0.04f), wf * 0.62f, y0 + hf * 0.16f, wf * 1.12f, y0 - hf * 0.10f)
                path.lineTo(wf * 1.12f, hf * 1.15f)
                path.lineTo(-wf * 0.1f, hf * 1.15f)
                path.close()
                vGradient(p, y0 - hf * 0.28f, hf, intArrayOf(blobs[(i + 1) % blobs.size] and 0x00FFFFFF or (if (dark) 46 shl 24 else 62 shl 24), withAlpha(stops[stops.size - 1], if (dark) 130 else 70)))
                p.alpha = 255
                c.drawPath(path, p)
            }
            // Soft highlight ribbon near the top.
            softEllipse(c, p, wf * 0.30f, hf * 0.16f, wf * 0.42f, hf * 0.12f, 0xFFFFFF, if (dark) 30 else 75)
            // Translucent white ribbon gradient overlay (kept subtle).
            softEllipse(c, p, wf * 0.70f, hf * 0.72f, wf * 0.40f, hf * 0.16f, 0xFFFFFF, 18)
        }
        finish(c, p, w, h, dark, seed)
    }

    fun lowRes(src: Bitmap, factor: Int = 14): Bitmap {
        val w = max(4, src.width / factor)
        val h = max(4, src.height / factor)
        // Two-step downscale for a smoother result that reads as blur once upscaled.
        val mid = Bitmap.createScaledBitmap(src, max(8, src.width / 4), max(8, src.height / 4), true)
        return Bitmap.createScaledBitmap(mid, w, h, true)
    }

    fun decodeCustom(path: String, maxW: Int, maxH: Int): Bitmap? = try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= maxW && opts.outHeight / (sample * 2) >= maxH) sample *= 2
        val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: null
        raw?.let { centerCrop(it, maxW, maxH) }
    } catch (t: Throwable) {
        null
    }

    fun centerCrop(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = max(w / src.width.toFloat(), h / src.height.toFloat())
        val sw = (w / scale).toInt().coerceIn(1, src.width)
        val sh = (h / scale).toInt().coerceIn(1, src.height)
        val x = (src.width - sw) / 2
        val y = (src.height - sh) / 2
        val cropped = Bitmap.createBitmap(src, x, y, sw, sh)
        return Bitmap.createScaledBitmap(cropped, max(1, min(w, 4096)), max(1, min(h, 4096)), true)
    }
}
