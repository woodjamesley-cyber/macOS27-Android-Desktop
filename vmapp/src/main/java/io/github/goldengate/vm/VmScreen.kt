package io.github.goldengate.vm

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private fun keysymForAndroidKey(e: KeyEvent): Int? = when (e.keyCode) {
    KeyEvent.KEYCODE_DEL -> Keysyms.BACKSPACE
    KeyEvent.KEYCODE_FORWARD_DEL -> Keysyms.DELETE
    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Keysyms.RETURN
    KeyEvent.KEYCODE_TAB -> Keysyms.TAB
    KeyEvent.KEYCODE_ESCAPE -> Keysyms.ESCAPE
    KeyEvent.KEYCODE_DPAD_LEFT -> Keysyms.LEFT
    KeyEvent.KEYCODE_DPAD_RIGHT -> Keysyms.RIGHT
    KeyEvent.KEYCODE_DPAD_UP -> Keysyms.UP
    KeyEvent.KEYCODE_DPAD_DOWN -> Keysyms.DOWN
    KeyEvent.KEYCODE_MOVE_HOME -> Keysyms.HOME
    KeyEvent.KEYCODE_MOVE_END -> Keysyms.END
    KeyEvent.KEYCODE_PAGE_UP -> Keysyms.PAGE_UP
    KeyEvent.KEYCODE_PAGE_DOWN -> Keysyms.PAGE_DOWN
    KeyEvent.KEYCODE_INSERT -> Keysyms.INSERT
    KeyEvent.KEYCODE_F1 -> Keysyms.fKey(1)
    KeyEvent.KEYCODE_F2 -> Keysyms.fKey(2)
    KeyEvent.KEYCODE_F3 -> Keysyms.fKey(3)
    KeyEvent.KEYCODE_F4 -> Keysyms.fKey(4)
    KeyEvent.KEYCODE_F5 -> Keysyms.fKey(5)
    KeyEvent.KEYCODE_F6 -> Keysyms.fKey(6)
    KeyEvent.KEYCODE_F7 -> Keysyms.fKey(7)
    KeyEvent.KEYCODE_F8 -> Keysyms.fKey(8)
    KeyEvent.KEYCODE_F9 -> Keysyms.fKey(9)
    KeyEvent.KEYCODE_F10 -> Keysyms.fKey(10)
    KeyEvent.KEYCODE_F11 -> Keysyms.fKey(11)
    KeyEvent.KEYCODE_F12 -> Keysyms.fKey(12)
    else -> null
}

@Composable
fun VmScreen(runtime: QemuRuntime, config: VmConfig, onBack: () -> Unit) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var runKey by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("Preparing emulator engine…") }
    var detail by remember { mutableStateOf("") }
    var connected by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var engineProgress by remember { mutableFloatStateOf(1f) }
    var keysVisible by remember { mutableStateOf(false) }
    var keyboardVisible by remember { mutableStateOf(false) }
    var trackpad by remember { mutableStateOf(false) }
    var ctrlDown by remember { mutableStateOf(false) }
    var altDown by remember { mutableStateOf(false) }
    var textState by remember { mutableStateOf("") }
    var vnc by remember { mutableStateOf<VncClient?>(null) }
    var running by remember { mutableStateOf<RunningVm?>(null) }
    val surface = remember { VncSurface() }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    fun stopAll() {
        vnc?.stop()
        vnc = null
        running?.stop()
        running = null
    }

    fun tap(keysym: Int) {
        val c = vnc ?: return
        c.tapKey(keysym, ctrl = ctrlDown, alt = altDown)
        if (ctrlDown || altDown) {
            ctrlDown = false
            altDown = false
        }
    }

    fun sendText(new: String) {
        val c = vnc ?: return
        if (new.isEmpty()) {
            textState = ""
            return
        }
        val old = textState
        val add = if (old.isNotEmpty() && new.startsWith(old)) new.substring(old.length) else new
        for (ch in add) {
            val ks = Keysyms.forChar(ch) ?: continue
            c.tapKey(ks, ctrl = ctrlDown, alt = altDown)
            if (ctrlDown || altDown) {
                ctrlDown = false
                altDown = false
            }
        }
        textState = ""
    }

    DisposableEffect(Unit) {
        onDispose { stopAll() }
    }

    LaunchedEffect(runKey) {
        stopAll()
        connected = false
        errorText = null
        detail = ""
        status = "Preparing emulator engine…"
        elapsed = 0L
        val vmDir = File(runtime.filesDir, "vms/" + config.id)
        val started = withContext(Dispatchers.IO) {
            runCatching {
                runtime.ensureExtracted { p -> mainHandler.post { engineProgress = p } }
                val disk = runtime.ensureDisk(config, vmDir)
                runtime.startVm(config, vmDir, disk)
            }
        }
        val r = started.getOrElse { e ->
            errorText = "Could not start the emulator: ${e.message}"
            status = "Failed to start"
            return@LaunchedEffect
        }
        running = r
        status = "Waiting for the display…"
        val t0 = System.currentTimeMillis()
        val client = VncClient(
            r.vncPort,
            object : VncClient.Listener {
                private var pending = false
                override fun onConnected(width: Int, height: Int) {
                    mainHandler.post {
                        connected = true
                        status = "Running"
                        detail = "${width}×${height}"
                    }
                }

                override fun onFrame(width: Int, height: Int, pixels: IntArray) {
                    if (pending) return
                    pending = true
                    mainHandler.postDelayed({
                        pending = false
                        surface.updateFrame(pixels, width, height)
                    }, 24)
                }

                override fun onClosed(reason: String?) {
                    mainHandler.post {
                        if (connected && r.process.isAlive) {
                            status = "Display closed: ${reason ?: "stopped"}"
                            connected = false
                        }
                    }
                }
            },
        )
        vnc = client
        client.start()
        while (true) {
            delay(500)
            elapsed = (System.currentTimeMillis() - t0) / 1000
            if (!r.process.isAlive) {
                val code = r.process.exitValue()
                client.stop()
                connected = false
                val log = runCatching { r.errLog.takeIf { it.isFile }?.readText()?.trim().orEmpty() }.getOrDefault("")
                if (!connected && errorText == null) {
                    status = "VM stopped (exit $code)"
                    if (elapsed < 120 || log.contains("Error", ignoreCase = true) || log.contains("failed", ignoreCase = true)) {
                        // When exec() fails (wrong CPU type or page size), Android's execvp() retries
                        // the ELF file through the shell, which then prints "ELF" and "syntax error".
                        val hint = if (log.contains("ELF") && log.contains("syntax error")) {
                            "The emulator binary cannot run on this device (CPU type or page size).\n\n"
                        } else ""
                        errorText = "QEMU exited with code $code.\n\n$hint" + log.takeLast(1500)
                    }
                }
                detail = log.lines().lastOrNull { it.isNotBlank() }?.take(140) ?: ""
                break
            }
        }
    }

    LaunchedEffect(keyboardVisible) {
        if (keyboardVisible) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }

    fun onHardwareKey(e: KeyEvent): Boolean {
        val c = vnc ?: return false
        if (!connected) return false
        val down = e.action == KeyEvent.ACTION_DOWN
        // Modifier keys: track their state and forward real key down/up events.
        when (e.keyCode) {
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> {
                c.sendKey(Keysyms.CONTROL_L, down); ctrlDown = down; return true
            }
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> {
                c.sendKey(Keysyms.ALT_L, down); altDown = down; return true
            }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                c.sendKey(Keysyms.SHIFT_L, down); return true
            }
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> {
                c.sendKey(Keysyms.SUPER_L, down); return true
            }
        }
        if (!down) return false
        val special = keysymForAndroidKey(e)
        if (special != null) {
            c.tapKey(special, ctrl = ctrlDown, alt = altDown)
            if (ctrlDown || altDown) { ctrlDown = false; altDown = false }
            return true
        }
        val uc = e.unicodeChar
        if (uc > 0) {
            var ch = uc.toChar()
            if ((ctrlDown || altDown) && ch.isLetter()) ch = ch.lowercaseChar()
            val ks = Keysyms.forChar(ch)
            if (ks != null) {
                c.tapKey(ks, ctrl = ctrlDown, alt = altDown)
                if (ctrlDown || altDown) { ctrlDown = false; altDown = false }
                return true
            }
        }
        return false
    }

    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { onHardwareKey(it.nativeKeyEvent) }) {
        Column(Modifier.fillMaxSize()) {
            // ---- Top bar ----
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF0B1224)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GgButton("←", { stopAll(); onBack() }, compact = true)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    GgText(config.name, size = 15, bold = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape)
                                .background(if (connected) Palette.Good else if (errorText != null) Palette.Danger else Palette.Gold)
                        )
                        Spacer(Modifier.width(6.dp))
                        GgText(
                            if (connected) "Running · $detail" else status,
                            size = 11, color = Palette.Dim,
                        )
                    }
                }
                GgText(formatClock(elapsed), size = 13, color = Palette.Dim)
            }

            // ---- VM display ----
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                surface.onPointer = { mask, x, y -> vnc?.sendPointer(mask, x, y) }
                surface.touchMode = trackpad
                VncCanvas(surface, Modifier.fillMaxSize())
                if (!connected) {
                    Column(
                        Modifier.align(Alignment.Center).padding(22.dp).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (errorText != null) {
                            GgText("Virtual machine did not start", size = 17, bold = true, color = Palette.Danger)
                            Spacer(Modifier.height(8.dp))
                            GgText(errorText ?: "", size = 12, color = Palette.Dim)
                        } else {
                            GgText("Starting the virtual machine…", size = 16, bold = true)
                            Spacer(Modifier.height(10.dp))
                            if (status == "Preparing emulator engine…") {
                                Box(Modifier.width(240.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF16203C))) {
                                    Box(Modifier.fillMaxWidth(engineProgress.coerceIn(0f, 1f)).height(8.dp).background(Palette.Gold))
                                }
                                Spacer(Modifier.height(6.dp))
                                GgText("Unpacking QEMU… ${(engineProgress * 100).toInt()}%", size = 12, color = Palette.Dim)
                            } else {
                                GgText("The first boot may take several minutes in software emulation. Keep the app open.", size = 12, color = Palette.Dim)
                            }
                        }
                    }
                } else if (!surface.hasContent) {
                    // QEMU is running but the guest has not drawn a real screen yet (for example
                    // still in the BIOS, kernel or first-boot setup). Say so, because this can
                    // look like a frozen black screen for several minutes on a phone.
                    Column(
                        Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp, vertical = 14.dp)
                            .clip(RoundedCornerShape(12.dp)).background(Color(0xE60B1224))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GgText("Booting in software emulation…", size = 14, bold = true, color = Palette.Gold)
                        Spacer(Modifier.height(4.dp))
                        GgText(
                            "This is slow on a phone. The first start can take several minutes, and the screen can stay black for a while. Keep the app open.",
                            size = 12, color = Palette.Text,
                        )
                    }
                }
            }

            // ---- On-screen special keys ----
            if (keysVisible) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFF0B1224)).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GgButton("Esc", { tap(Keysyms.ESCAPE) }, compact = true)
                    GgButton("Tab", { tap(Keysyms.TAB) }, compact = true)
                    GgButton("Ctrl", { ctrlDown = !ctrlDown }, compact = true, selected = ctrlDown)
                    GgButton("Alt", { altDown = !altDown }, compact = true, selected = altDown)
                    GgButton("Win", { tap(Keysyms.SUPER_L) }, compact = true)
                    GgButton("←", { tap(Keysyms.LEFT) }, compact = true)
                    GgButton("↑", { tap(Keysyms.UP) }, compact = true)
                    GgButton("↓", { tap(Keysyms.DOWN) }, compact = true)
                    GgButton("→", { tap(Keysyms.RIGHT) }, compact = true)
                    GgButton("Home", { tap(Keysyms.HOME) }, compact = true)
                    GgButton("End", { tap(Keysyms.END) }, compact = true)
                    GgButton("PgUp", { tap(Keysyms.PAGE_UP) }, compact = true)
                    GgButton("PgDn", { tap(Keysyms.PAGE_DOWN) }, compact = true)
                    GgButton("Del", { tap(Keysyms.DELETE) }, compact = true)
                    GgButton("Enter", { tap(Keysyms.RETURN) }, compact = true)
                    for (i in 1..12) GgButton("F$i", { tap(Keysyms.fKey(i)) }, compact = true)
                }
            }

            // ---- Bottom controls ----
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF0B1224)).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GgButton(if (keyboardVisible) "⌨ Hide keys" else "⌨ Keyboard", { keyboardVisible = !keyboardVisible }, compact = true, selected = keyboardVisible)
                GgButton("Keys", { keysVisible = !keysVisible }, compact = true, selected = keysVisible)
                GgButton(if (trackpad) "Trackpad" else "Touch", { trackpad = !trackpad }, compact = true, selected = trackpad)
                GgButton("⟳ Restart", { stopAll(); runKey++ }, compact = true)
                GgButton("■ Stop", { stopAll(); onBack() }, compact = true, danger = true)
            }
        }

        if (keyboardVisible) {
            BasicTextField(
                value = textState,
                onValueChange = { sendText(it) },
                textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                cursorBrush = SolidColor(Color.Transparent),
                modifier = Modifier
                    .size(1.dp)
                    .align(Alignment.Center)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DEL) {
                            vnc?.tapKey(Keysyms.BACKSPACE)
                            true
                        } else false
                    },
            )
        }
    }
}
