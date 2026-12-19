package io.github.goldengate.vm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Holds the QEMU framebuffer (received over VNC) and turns touches into pointer /
 * mouse events. Drawn directly on the Compose canvas by [VncCanvas].
 * Touch mode: tap = left click, drag = left-button drag,
 * two-finger tap = right click, two-finger drag = scroll wheel.
 * Trackpad mode: moves a relative pointer, tap = left click, two-finger tap = right click.
 */
/**
 * True when a guest frame has more than a tiny amount of lit pixels. An empty black
 * screen, or just a small console prompt on black, returns false.
 */
internal fun frameHasContent(pixels: IntArray, count: Int = pixels.size): Boolean {
    if (count <= 0) return false
    var lit = 0
    var samples = 0
    var i = 0
    while (i < count) {
        if ((pixels[i] and 0x00FFFFFF) != 0) lit++
        samples++
        i += 7
    }
    return lit * 1000 >= samples * 3
}

class VncSurface {
    var onPointer: ((Int, Int, Int) -> Unit)? = null
    var touchMode: Boolean = true

    /** False while the guest screen is still blank (or only shows a small console prompt). */
    var hasContent by mutableStateOf(false)
        private set

    private var bitmap: Bitmap? = null
    private var fw = 0
    private var fh = 0
    private var scale = 1f
    private var offX = 0f
    private var offY = 0f
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dst = RectF()

    /** Bumped for every new frame so the Compose draw scope redraws. */
    var frameVersion by mutableIntStateOf(0)
        private set

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var moved = false
    private var twoFinger = false
    private var scrollAcc = 0f
    private var ptrX = -1f
    private var ptrY = -1f

    fun updateFrame(pixels: IntArray, w: Int, h: Int) {
        if (w <= 0 || h <= 0 || pixels.size < w * h) return
        if (bitmap == null || fw != w || fh != h) {
            bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            fw = w
            fh = h
            if (ptrX < 0) {
                ptrX = w / 2f
                ptrY = h / 2f
            }
        }
        bitmap?.setPixels(pixels, 0, w, 0, 0, w, h)
        if (!hasContent) hasContent = frameHasContent(pixels, w * h)
        frameVersion++
    }

    fun draw(canvas: Canvas, vw: Float, vh: Float) {
        canvas.drawColor(Color.BLACK)
        val b = bitmap ?: return
        if (vw <= 0f || vh <= 0f) return
        scale = min(vw / b.width, vh / b.height)
        val dw = b.width * scale
        val dh = b.height * scale
        offX = (vw - dw) / 2f
        offY = (vh - dh) / 2f
        dst.set(offX, offY, offX + dw, offY + dh)
        canvas.drawBitmap(b, null, dst, paint)
    }

    private fun toFb(x: Float, y: Float): Pair<Int, Int> {
        if (fw == 0 || fh == 0 || scale <= 0f) return 0 to 0
        val fx = ((x - offX) / scale).toInt().coerceIn(0, fw - 1)
        val fy = ((y - offY) / scale).toInt().coerceIn(0, fh - 1)
        return fx to fy
    }

    private fun send(mask: Int, x: Float, y: Float) {
        val (fx, fy) = toFb(x, y)
        onPointer?.invoke(mask, fx, fy)
    }

    fun onTouchEvent(e: MotionEvent): Boolean {
        if (bitmap == null) return true
        return if (touchMode) handleTouch(e) else handleTrackpad(e)
    }

    private fun handleTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y
                downTime = System.currentTimeMillis(); moved = false; twoFinger = false; scrollAcc = 0f
                send(1, e.x, e.y) // left button down at the touch point
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.pointerCount == 2) {
                    twoFinger = true
                    moved = false
                    scrollAcc = 0f
                    // release the left button so a two-finger gesture can right-click or scroll
                    send(0, lastX, lastY)
                    lastY = e.getY(1)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (twoFinger) {
                    if (e.pointerCount >= 2) {
                        val y = (e.getY(0) + e.getY(1)) / 2f
                        val dy = y - lastY
                        lastY = y
                        if (abs(dy) > 1f) moved = true
                        scrollAcc += dy
                        while (scrollAcc > 18f) {
                            send(8, lastX, lastY); send(0, lastX, lastY); scrollAcc -= 18f // wheel up
                        }
                        while (scrollAcc < -18f) {
                            send(16, lastX, lastY); send(0, lastX, lastY); scrollAcc += 18f // wheel down
                        }
                    }
                } else {
                    if (hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > 10.0) moved = true
                    lastX = e.x; lastY = e.y
                    send(1, e.x, e.y)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // Keep twoFinger state until the final finger lifts.
            }
            MotionEvent.ACTION_UP -> {
                if (twoFinger) {
                    twoFinger = false
                    if (!moved) {
                        send(4, downX, downY) // right button down
                        send(0, downX, downY)
                    }
                    send(0, lastX, lastY)
                } else {
                    lastX = e.x; lastY = e.y
                    send(0, e.x, e.y)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                twoFinger = false
                send(0, lastX, lastY)
            }
        }
        return true
    }

    private fun handleTrackpad(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y
                downTime = System.currentTimeMillis(); moved = false; twoFinger = false; scrollAcc = 0f
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.pointerCount == 2) {
                    twoFinger = true
                    lastY = e.getY(1)
                    scrollAcc = 0f
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (twoFinger) {
                    if (e.pointerCount >= 2) {
                        val y = (e.getY(0) + e.getY(1)) / 2f
                        val dy = y - lastY
                        lastY = y
                        if (abs(dy) > 1f) moved = true
                        scrollAcc += dy
                        while (scrollAcc > 18f) {
                            onPointer?.invoke(8, ptrX.toInt(), ptrY.toInt())
                            onPointer?.invoke(0, ptrX.toInt(), ptrY.toInt())
                            scrollAcc -= 18f
                        }
                        while (scrollAcc < -18f) {
                            onPointer?.invoke(16, ptrX.toInt(), ptrY.toInt())
                            onPointer?.invoke(0, ptrX.toInt(), ptrY.toInt())
                            scrollAcc += 18f
                        }
                    }
                } else {
                    val dx = e.x - lastX
                    val dy = e.y - lastY
                    lastX = e.x; lastY = e.y
                    if (abs(e.x - downX) + abs(e.y - downY) > 10f) moved = true
                    ptrX = (ptrX + dx * 1.6f).coerceIn(0f, (fw - 1).toFloat())
                    ptrY = (ptrY + dy * 1.6f).coerceIn(0f, (fh - 1).toFloat())
                    onPointer?.invoke(0, ptrX.toInt(), ptrY.toInt())
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
            }
            MotionEvent.ACTION_UP -> {
                if (twoFinger) {
                    twoFinger = false
                    if (!moved) {
                        onPointer?.invoke(4, ptrX.toInt(), ptrY.toInt())
                        onPointer?.invoke(0, ptrX.toInt(), ptrY.toInt())
                    }
                } else if (!moved && System.currentTimeMillis() - downTime < 600) {
                    onPointer?.invoke(1, ptrX.toInt(), ptrY.toInt())
                    onPointer?.invoke(0, ptrX.toInt(), ptrY.toInt())
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                twoFinger = false
            }
        }
        return true
    }
}

/** Draws the VNC framebuffer and forwards touches to [surface]. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun VncCanvas(surface: VncSurface, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .clipToBounds()
            .background(androidx.compose.ui.graphics.Color.Black)
            .pointerInteropFilter { ev -> surface.onTouchEvent(ev) },
    ) {
        surface.frameVersion // read state so a new frame triggers a redraw
        drawIntoCanvas { canvas ->
            surface.draw(canvas.nativeCanvas, size.width, size.height)
        }
    }
}
