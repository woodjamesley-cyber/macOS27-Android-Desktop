package io.github.goldengate.vm

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Small RFB 3.8 (VNC) client used to show the QEMU display inside the app.
 * The QEMU process listens on 127.0.0.1 only, with no authentication.
 */
class VncClient(private val port: Int, private val listener: Listener) {
    interface Listener {
        fun onConnected(width: Int, height: Int)
        /** Called on the reader thread with the live framebuffer (ARGB ints, row-major). */
        fun onFrame(width: Int, height: Int, pixels: IntArray)
        fun onClosed(reason: String?)
    }

    @Volatile private var socket: Socket? = null
    @Volatile private var running = false
    @Volatile var width = 0
        private set
    @Volatile var height = 0
        private set
    private var out: OutputStream? = null
    private val lock = Any()

    fun start() {
        if (running) return
        running = true
        Thread({ run() }, "ggvm-vnc").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
    }

    private fun connect(): Socket {
        val deadline = System.currentTimeMillis() + 90_000
        var last: Exception? = null
        while (running && System.currentTimeMillis() < deadline) {
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress("127.0.0.1", port), 1500)
                return s
            } catch (e: Exception) {
                last = e
                Thread.sleep(350)
            }
        }
        throw last ?: IllegalStateException("Display did not open")
    }

    private fun run() {
        var reason: String? = null
        try {
            val s = connect()
            socket = s
            val input = DataInputStream(BufferedInputStream(s.getInputStream(), 256 * 1024))
            val o = s.getOutputStream()
            out = o

            val banner = ByteArray(12)
            input.readFully(banner) // "RFB xxx.yyy\n"
            o.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
            o.flush()
            val nsec = input.readUnsignedByte()
            val types = ByteArray(nsec)
            input.readFully(types)
            if (!types.contains(1.toByte())) {
                throw IllegalStateException("Display wants a password (not supported)")
            }
            o.write(1)
            o.flush()
            if (input.readInt() != 0) throw IllegalStateException("Display refused the connection")

            o.write(1) // ClientInit: shared session
            o.flush()

            var w = input.readUnsignedShort()
            var h = input.readUnsignedShort()
            input.skipBytes(16) // server pixel format; we ask for our own below
            val nameLen = input.readInt()
            if (nameLen > 0) input.skipBytes(nameLen)
            if (w <= 0 || h <= 0 || w > 4096 || h > 4096) throw IllegalStateException("Unsupported display size ${w}x$h")
            width = w
            height = h

            // SetPixelFormat: 32 bpp, depth 24, little endian, true colour, RGB888 at shifts 16/8/0.
            o.write(
                byteArrayOf(
                    0, 0, 0, 0,
                    32, 24, 0, 1,
                    0, 255.toByte(), 0, 255.toByte(), 0, 255.toByte(),
                    16, 8, 0,
                    0, 0, 0,
                )
            )
            // SetEncodings: Raw (0) + DesktopSize (-223) so QEMU tells us when the guest
            // changes resolution (for example 720x400 text mode -> 1024x768 graphics mode).
            o.write(
                byteArrayOf(
                    2, 0, 0, 2,
                    0, 0, 0, 0,
                    0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x21,
                )
            )
            o.flush()

            var fb = IntArray(w * h)
            listener.onConnected(w, h)
            requestUpdate(false)

            while (running) {
                val type = input.readUnsignedByte()
                when (type) {
                    0 -> { // FramebufferUpdate
                        input.readUnsignedByte()
                        val n = input.readUnsignedShort()
                        var changed = false
                        var resized = false
                        for (i in 0 until n) {
                            val x = input.readUnsignedShort()
                            val y = input.readUnsignedShort()
                            val rw = input.readUnsignedShort()
                            val rh = input.readUnsignedShort()
                            val enc = input.readInt()
                            if (enc == 0) { // Raw
                                val row = ByteArray(rw * 4)
                                for (yy in 0 until rh) {
                                    input.readFully(row)
                                    val fy = y + yy
                                    if (fy < 0 || fy >= h) continue
                                    var oi = fy * w + x
                                    var bi = 0
                                    val maxX = minOf(rw, w - x)
                                    for (xx in 0 until maxX) {
                                        val v = (row[bi].toInt() and 0xFF) or
                                            ((row[bi + 1].toInt() and 0xFF) shl 8) or
                                            ((row[bi + 2].toInt() and 0xFF) shl 16)
                                        fb[oi++] = (0xFF shl 24) or v
                                        bi += 4
                                    }
                                }
                                changed = true
                            } else if (enc == -223) { // DesktopSize: the guest changed resolution
                                if (rw > 0 && rh > 0 && rw <= 4096 && rh <= 4096 && (rw != w || rh != h)) {
                                    w = rw
                                    h = rh
                                    width = w
                                    height = h
                                    fb = IntArray(w * h)
                                    resized = true
                                    changed = true
                                }
                            } else if (enc == -224 || enc == -308 || enc == 0x574d5600) { // cursor / extended: ignore payload-free ones
                            } else {
                                throw IllegalStateException("Unexpected display encoding $enc")
                            }
                        }
                        if (resized) listener.onConnected(w, h)
                        if (changed) listener.onFrame(w, h, fb)
                        requestUpdate(!resized)
                    }
                    1 -> { // SetColourMapEntries
                        input.skipBytes(1)
                        val n = input.readUnsignedShort()
                        input.skipBytes(n * 6)
                    }
                    2 -> { /* Bell */ }
                    3 -> { // ServerCutText
                        input.skipBytes(3)
                        val len = input.readInt()
                        var left = len
                        while (left > 0) {
                            val skipped = input.skipBytes(left).toLong()
                            if (skipped <= 0) break
                            left -= skipped.toInt()
                        }
                    }
                    else -> throw IllegalStateException("Unexpected display message $type")
                }
            }
        } catch (e: Exception) {
            reason = e.message ?: e.javaClass.simpleName
        } finally {
            running = false
            runCatching { socket?.close() }
            listener.onClosed(reason)
        }
    }

    private fun requestUpdate(incremental: Boolean) {
        val w = width
        val h = height
        val msg = byteArrayOf(
            3, if (incremental) 1 else 0,
            0, 0, 0, 0,
            ((w shr 8) and 0xFF).toByte(), (w and 0xFF).toByte(),
            ((h shr 8) and 0xFF).toByte(), (h and 0xFF).toByte(),
        )
        synchronized(lock) {
            runCatching { out?.write(msg); out?.flush() }
        }
    }

    fun sendPointer(buttonMask: Int, x: Int, y: Int) {
        val w = width
        val h = height
        if (w == 0 || h == 0) return
        val px = x.coerceIn(0, w - 1)
        val py = y.coerceIn(0, h - 1)
        val msg = byteArrayOf(
            5, (buttonMask and 0xFF).toByte(),
            ((px shr 8) and 0xFF).toByte(), (px and 0xFF).toByte(),
            ((py shr 8) and 0xFF).toByte(), (py and 0xFF).toByte(),
        )
        synchronized(lock) {
            runCatching { out?.write(msg); out?.flush() }
        }
    }

    fun sendKey(keysym: Int, down: Boolean) {
        val msg = byteArrayOf(
            4, if (down) 1 else 0, 0, 0,
            ((keysym shr 24) and 0xFF).toByte(), ((keysym shr 16) and 0xFF).toByte(),
            ((keysym shr 8) and 0xFF).toByte(), (keysym and 0xFF).toByte(),
        )
        synchronized(lock) {
            runCatching { out?.write(msg); out?.flush() }
        }
    }

    fun tapKey(keysym: Int, ctrl: Boolean = false, alt: Boolean = false) {
        if (ctrl) sendKey(Keysyms.CONTROL_L, true)
        if (alt) sendKey(Keysyms.ALT_L, true)
        sendKey(keysym, true)
        sendKey(keysym, false)
        if (alt) sendKey(Keysyms.ALT_L, false)
        if (ctrl) sendKey(Keysyms.CONTROL_L, false)
    }
}
