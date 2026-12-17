package io.github.goldengate.desktop.apps

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.BuildConfig
import io.github.goldengate.desktop.core.DeskWindow
import io.github.goldengate.desktop.core.Shortcut
import io.github.goldengate.desktop.core.menu
import io.github.goldengate.desktop.fs.FileSystem
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.glass.GlassShaders
import io.github.goldengate.desktop.shell.WindowScaffold
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.FormSection
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.HSeparator
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.SidebarItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class GpuInfo(val renderer: String, val vendor: String, val version: String)

/** Queries the GPU through a throwaway 1×1 pbuffer EGL context. */
fun queryGpu(): GpuInfo = try {
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    val ver = IntArray(2)
    EGL14.eglInitialize(display, ver, 0, ver, 1)
    val attribs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
    val configs = arrayOfNulls<EGLConfig>(1); val num = IntArray(1)
    EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0)
    val ctx = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
    val surf = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
    EGL14.eglMakeCurrent(display, surf, surf, ctx)
    val info = GpuInfo(GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown", GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown", GLES20.glGetString(GLES20.GL_VERSION) ?: "Unknown")
    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
    EGL14.eglDestroySurface(display, surf); EGL14.eglDestroyContext(display, ctx); EGL14.eglTerminate(display)
    info
} catch (t: Throwable) { GpuInfo("Unavailable", "Unavailable", t.message ?: "") }

private fun uptime(ms: Long): String { val m = ms / 60_000; return "${m / 1440} days, ${(m / 60) % 24} hours, ${m % 60} minutes" }

private fun pretty(s: String): String = s.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

@Composable
fun SysInfoApp(win: DeskWindow) {
    val desk = LocalDesktop.current
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var section by remember { mutableIntStateOf(0) }
    var showReport by remember { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(0L) }
    val sections = listOf("Overview", "Hardware", "Graphics", "Memory", "Storage", "Software", "Input Devices")
    LaunchedEffect(section) { win.title = if (section == 0) "About This Mac" else "System Information" }
    LaunchedEffect(Unit) { while (true) { tick++; delay(2000) } }
    val gpu by produceState(GpuInfo("Querying…", "", ""), Unit) { value = withContext(Dispatchers.Default) { queryGpu() } }
    val am = remember { ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager }
    val mem = remember(tick) { ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) } }
    val rt = Runtime.getRuntime()
    val dm = remember { DisplayMetrics().also { @Suppress("DEPRECATION") (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(it) } }
    @Suppress("DEPRECATION") val refresh = remember { (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.refreshRate }
    val soc = (if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim() else "").ifBlank { Build.HARDWARE }
    val model = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim()
    val desktopVersion = "Golden Gate Desktop ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    fun rowsFor(index: Int): List<Pair<String, String>> = when (index) {
        0 -> listOf(
            "Chip" to pretty(soc),
            "Memory" to FileSystem.formatSize(mem.totalMem),
            "Startup Disk" to "Device storage · ${FileSystem.formatSize(desk.fs.freeSpace())} free",
            "Display" to "${dm.widthPixels} × ${dm.heightPixels} px · ${refresh.toInt()} Hz",
            "Graphics" to gpu.renderer,
            "Model" to model,
            "Software" to "$desktopVersion · Android ${Build.VERSION.RELEASE}",
        )
        1 -> listOf(
            "Model" to model, "Device" to Build.DEVICE, "Board" to Build.BOARD,
            "Hardware" to Build.HARDWARE, "Chip" to pretty(soc),
            "CPU cores" to "${rt.availableProcessors()}", "ABIs" to Build.SUPPORTED_ABIS.joinToString(", "),
            "Battery" to "${desk.status.batteryLevel}%${if (desk.status.charging) " (charging)" else ""}",
        )
        2 -> listOf(
            "Renderer" to gpu.renderer, "Vendor" to gpu.vendor, "OpenGL ES" to gpu.version,
            "Display" to "${dm.widthPixels} × ${dm.heightPixels} px", "Density" to "${dm.densityDpi} dpi (${dm.density}×)", "Refresh rate" to "${refresh.toInt()} Hz",
            "Liquid Glass path" to when { GlassShaders.supportsRefraction -> "AGSL refraction + RenderEffect blur (Full)"; GlassShaders.supportsBlur -> "RenderEffect blur (Balanced)"; else -> "Pre-blurred wallpaper (Efficient)" },
        )
        3 -> listOf(
            "Total RAM" to FileSystem.formatSize(mem.totalMem), "Available" to FileSystem.formatSize(mem.availMem), "Low memory" to if (mem.lowMemory) "Yes" else "No",
            "App heap used" to FileSystem.formatSize(rt.totalMemory() - rt.freeMemory()), "App heap max" to FileSystem.formatSize(rt.maxMemory()),
            "Memory class" to "${am.memoryClass} MB",
        )
        4 -> listOf(
            "Device storage" to FileSystem.formatSize(desk.fs.totalSpace()), "Free" to FileSystem.formatSize(desk.fs.freeSpace()),
            "Home folder" to "Private app storage", "Connected folders" to "${runCatching { desk.fs.grantedTrees().size }.getOrDefault(0)}",
        )
        5 -> listOf(
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", "Security patch" to (Build.VERSION.SECURITY_PATCH ?: "—"),
            "Build" to Build.DISPLAY, "Kernel" to (System.getProperty("os.version") ?: "—"), "Java VM" to "${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.version")}",
            "Uptime" to uptime(SystemClock.elapsedRealtime()), "Golden Gate Desktop" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "Open windows" to "${desk.wm.windows.size}",
        )
        else -> listOf(
            "Keyboard" to if (desk.input.keyboard) "Connected" else "Not connected", "Mouse" to if (desk.input.mouse) "Connected" else "Not connected",
            "Touchpad" to if (desk.input.touchpad) "Connected" else "Not connected", "Game controller" to if (desk.input.gamepad) "Connected" else "Not connected",
            "Touchscreen" to if (desk.input.touchscreen) "Yes" else "No",
        ) + desk.input.deviceNames.mapIndexed { i, n -> "Device ${i + 1}" to n }
    }
    val rows = rowsFor(section)
    val reportText = buildString {
        sections.forEachIndexed { i, name ->
            if (i == 0) return@forEachIndexed
            appendLine("== $name ==")
            rowsFor(i).forEach { (k, v) -> appendLine("$k: $v") }
            appendLine()
        }
    }.trim()

    WindowMenus(win, listOf(menu("Edit") {
        item("Copy Report", Shortcut(Key.C, shift = true)) {
            clipboard.setText(AnnotatedString(if (showReport) reportText else rows.joinToString("\n") { "${it.first}: ${it.second}" }))
        }
    }))

    WindowScaffold(
        title = if (section == 0) "About This Mac" else "System Information", subtitle = sections[section],
        sidebar = {
            val icons = listOf(Glyph.Apple, Glyph.Cpu, Glyph.Display, Glyph.Bolt, Glyph.Folder, Glyph.Info, Glyph.Keyboard)
            sections.forEachIndexed { i, s ->
                SidebarItem(s, icons.getOrElse(i) { Glyph.Info }, Color(0xFF0A84FF), section == i, { section = i; showReport = false }, Modifier.testTag("sysinfo-$s"))
            }
        },
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp)) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                when {
                    section == 0 && showReport -> SystemReportPane(reportText, onCopy = { clipboard.setText(AnnotatedString(reportText)) }, onBack = { showReport = false })
                    section == 0 -> AboutMacPane(
                        soc = pretty(soc),
                        mem = FileSystem.formatSize(mem.totalMem),
                        storage = "Device storage · ${FileSystem.formatSize(desk.fs.freeSpace())} free",
                        display = "${dm.widthPixels} × ${dm.heightPixels} px · ${refresh.toInt()} Hz",
                        graphics = gpu.renderer,
                        model = model,
                        software = "$desktopVersion · Android ${Build.VERSION.RELEASE}",
                        onMoreInfo = { section = 1 },
                        onReport = { showReport = true },
                    )
                    else -> {
                        if (section == 3) {
                            val used = 1f - mem.availMem / mem.totalMem.toFloat()
                            DeskText("Memory pressure", Desk.type.bodyStrong, modifier = Modifier.padding(bottom = 6.dp))
                            Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Desk.colors.controlFillPressed)) {
                                Box(
                                    Modifier.fillMaxWidth(used.coerceIn(0f, 1f)).height(12.dp).clip(RoundedCornerShape(6.dp))
                                        .background(if (used > 0.85f) Color(0xFFFF453A) else if (used > 0.65f) Color(0xFFFFD60A) else Color(0xFF32D74B)),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        FormSection(sections[section]) {
                            rows.forEachIndexed { i, (k, v) ->
                                FormRowNoRule(k, v)
                                if (i < rows.lastIndex) HSeparator(Modifier.padding(start = 12.dp))
                            }
                        }
                        DeskText("Values come from Android APIs on this device and refresh every 2 seconds.", Desk.type.small, color = Desk.colors.tertiaryText, modifier = Modifier.padding(start = 2.dp))
                    }
                }
            }
        }
    }
}

/** A form row without trailing widgets — label on the left, value on the right, like System Information. */
@Composable
private fun FormRowNoRule(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        DeskText(label, Desk.type.body, modifier = Modifier.width(130.dp))
        DeskText(value, Desk.type.body, color = Desk.colors.secondaryText, modifier = Modifier.weight(1f))
    }
}

/** The "About This Mac" overview: a small Mac illustration, product name, spec list and buttons. */
@Composable
private fun AboutMacPane(
    soc: String, mem: String, storage: String, display: String, graphics: String, model: String, software: String,
    onMoreInfo: () -> Unit, onReport: () -> Unit,
) {
    val c = Desk.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(4.dp))
        MacBookIllustration(Modifier.width(250.dp).height(160.dp))
        Spacer(Modifier.height(8.dp))
        DeskText("macOS Golden Gate", Desk.type.largeTitle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, textAlign = TextAlign.Center), color = c.text, modifier = Modifier.fillMaxWidth())
        DeskText("Version 27.2 · $software", Desk.type.caption.copy(textAlign = TextAlign.Center), color = c.secondaryText, modifier = Modifier.fillMaxWidth().padding(top = 3.dp, start = 8.dp, end = 8.dp))
        Spacer(Modifier.height(14.dp))
        Column(Modifier.fillMaxWidth().widthIn(max = 460.dp).clip(RoundedCornerShape(12.dp))
            .background(if (c.dark) Color(0x14FFFFFF) else Color(0xBFFFFFFF))
            .padding(vertical = 8.dp)) {
            val specs = listOf(
                "Chip" to soc, "Memory" to mem, "Startup Disk" to storage, "Display" to display,
                "Graphics" to graphics, "Model" to model, "Software" to software,
            )
            specs.forEachIndexed { i, (k, v) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp), verticalAlignment = Alignment.Top) {
                    DeskText(k, Desk.type.body.copy(fontWeight = FontWeight.Medium, textAlign = TextAlign.End), color = c.text, modifier = Modifier.width(104.dp))
                    Spacer(Modifier.width(12.dp))
                    DeskText(v, Desk.type.body, color = c.secondaryText, modifier = Modifier.weight(1f), maxLines = 2)
                }
                if (i < specs.lastIndex) HSeparator(Modifier.padding(horizontal = 14.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PushButton("More Info…", onMoreInfo, primary = true)
            PushButton("System Report…", onReport)
        }
        Spacer(Modifier.height(10.dp))
        DeskText("Values come from Android APIs on this device and refresh every 2 seconds.", Desk.type.small.copy(textAlign = TextAlign.Center), color = c.tertiaryText)
    }
}

/** A small, original vector illustration of a laptop showing a tiny desktop. */
@Composable
private fun MacBookIllustration(modifier: Modifier = Modifier) {
    val dark = Desk.colors.dark
    Canvas(modifier) {
        val u = size.width / 250f
        val lidTop = 4f * u
        val lidBottom = 116f * u
        val lidLeft = 32f * u
        val lidRight = 218f * u
        val lidW = lidRight - lidLeft
        val lidH = lidBottom - lidTop
        // Soft ground shadow.
        drawOval(Color.Black.copy(alpha = 0.18f), topLeft = Offset(22f * u, lidBottom + 7f * u), size = Size(206f * u, 9f * u))
        // Lid: dark glass bezel with a metallic edge.
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFF232327), Color(0xFF0E0E11))),
            topLeft = Offset(lidLeft, lidTop), size = Size(lidW, lidH), cornerRadius = CornerRadius(9f * u, 9f * u),
        )
        drawRoundRect(
            Brush.linearGradient(listOf(Color(0xFFE4E5EA), Color(0xFF9C9DA6)), start = Offset(lidLeft, lidTop), end = Offset(lidRight, lidBottom)),
            topLeft = Offset(lidLeft, lidTop), size = Size(lidW, lidH), cornerRadius = CornerRadius(9f * u, 9f * u), style = Stroke(1.6f * u),
        )
        // Screen.
        val sx = lidLeft + 5f * u; val sy = lidTop + 5f * u
        val sw = lidW - 10f * u; val sh = lidH - 10f * u
        val screen = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(sx, sy, sx + sw, sy + sh, CornerRadius(4.5f * u, 4.5f * u)))
        }
        clipPath(screen) {
            // Wallpaper: warm sunset fading to deep indigo, with a sun and layered hills.
            drawRect(
                Brush.linearGradient(
                    listOf(Color(0xFFFFC27A), Color(0xFFF58A8F), Color(0xFF9A6AD8), Color(0xFF3C3A96)),
                    start = Offset(sx, sy), end = Offset(sx + sw * 0.4f, sy + sh),
                ),
                topLeft = Offset(sx, sy), size = Size(sw, sh),
            )
            drawCircle(Color(0xFFFFE6B8).copy(alpha = 0.85f), radius = 14f * u, center = Offset(sx + sw * 0.74f, sy + sh * 0.42f))
            drawCircle(Color.White.copy(alpha = 0.22f), radius = 24f * u, center = Offset(sx + sw * 0.74f, sy + sh * 0.42f))
            val hill1 = Path().apply {
                moveTo(sx, sy + sh * 0.78f)
                cubicTo(sx + sw * 0.22f, sy + sh * 0.58f, sx + sw * 0.4f, sy + sh * 0.82f, sx + sw * 0.6f, sy + sh * 0.72f)
                cubicTo(sx + sw * 0.78f, sy + sh * 0.64f, sx + sw * 0.9f, sy + sh * 0.78f, sx + sw, sy + sh * 0.70f)
                lineTo(sx + sw, sy + sh); lineTo(sx, sy + sh); close()
            }
            drawPath(hill1, Brush.verticalGradient(listOf(Color(0xFF4B3F9E).copy(alpha = 0.75f), Color(0xFF221E58)), startY = sy + sh * 0.55f, endY = sy + sh))
            val hill2 = Path().apply {
                moveTo(sx, sy + sh * 0.9f)
                cubicTo(sx + sw * 0.3f, sy + sh * 0.78f, sx + sw * 0.62f, sy + sh * 0.96f, sx + sw, sy + sh * 0.84f)
                lineTo(sx + sw, sy + sh); lineTo(sx, sy + sh); close()
            }
            drawPath(hill2, Color(0xFF17143C).copy(alpha = 0.88f))
            // Menu bar strip.
            drawRect(Color.White.copy(alpha = 0.24f), topLeft = Offset(sx, sy), size = Size(sw, 7.5f * u))
            drawCircle(Color.White.copy(alpha = 0.9f), 1.5f * u, Offset(sx + 7f * u, sy + 3.7f * u))
            drawRoundRect(Color.White.copy(alpha = 0.9f), Offset(sx + 12f * u, sy + 2.9f * u), Size(12f * u, 1.7f * u), CornerRadius(0.8f * u))
            for (i in 0 until 3) drawRoundRect(Color.White.copy(alpha = 0.75f), Offset(sx + sw - (26f - i * 7f) * u, sy + 3f * u), Size(4.5f * u, 1.5f * u), CornerRadius(0.7f * u))
            // A small floating window with traffic lights and toolbar.
            val wx = sx + sw * 0.16f; val wy = sy + sh * 0.28f; val ww = sw * 0.5f; val wh = sh * 0.42f
            drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(wx + 1.5f * u, wy + 2.5f * u), Size(ww, wh), CornerRadius(4f * u, 4f * u))
            drawRoundRect(Color(0xFFF6F6F9), Offset(wx, wy), Size(ww, wh), CornerRadius(4f * u, 4f * u))
            drawRoundRect(Color(0xFFE9E9EF), Offset(wx, wy), Size(ww, 9f * u), CornerRadius(4f * u, 4f * u))
            val dots = listOf(Color(0xFFFF5F57), Color(0xFFFEBC2E), Color(0xFF28C840))
            dots.forEachIndexed { i, col -> drawCircle(col, 2f * u, Offset(wx + (6f + i * 5.2f) * u, wy + 4.6f * u)) }
            // Sidebar strip + content rows.
            drawRect(Color(0xFFE4E8F4), Offset(wx, wy + 9f * u), Size(ww * 0.28f, wh - 9f * u))
            for (i in 0 until 3) drawRoundRect(Color(0xFF9AA4C0), Offset(wx + 3f * u, wy + (13f + i * 5f) * u), Size(ww * 0.17f, 1.8f * u), CornerRadius(0.9f * u))
            for (i in 0 until 3) drawRoundRect(Color(0xFFD4D7E2), Offset(wx + ww * 0.36f, wy + (14f + i * 5.5f) * u), Size(ww * 0.5f, 2.2f * u), CornerRadius(1f * u))
            // Dock pill with tiny icons.
            val dw = 64f * u; val dh = 8.5f * u
            val dx = sx + (sw - dw) / 2f; val dy = sy + sh - dh - 2.5f * u
            drawRoundRect(Color.White.copy(alpha = 0.34f), Offset(dx, dy), Size(dw, dh), CornerRadius(dh / 2))
            val iconCols = listOf(Color(0xFF4AA8FF), Color(0xFFFF9F0A), Color(0xFF34C759), Color(0xFFFF453A), Color(0xFF8E8E93))
            iconCols.forEachIndexed { i, col ->
                drawRoundRect(col, Offset(dx + (4.5f + i * 7.8f) * u, dy + 1.6f * u), Size(5.2f * u, 5.2f * u), CornerRadius(1.4f * u))
            }
        }
        // Lid lip + hinge.
        drawRect(Color(0xFF08080A), topLeft = Offset(lidLeft + 4f * u, lidBottom), size = Size(lidW - 8f * u, 2.2f * u))
        // Base: thin aluminium wedge.
        val base = Path().apply {
            moveTo(lidLeft - 12f * u, lidBottom + 2.2f * u)
            lineTo(lidRight + 12f * u, lidBottom + 2.2f * u)
            lineTo(lidRight + 22f * u, lidBottom + 11f * u)
            quadraticTo(125f * u, lidBottom + 14.5f * u, lidLeft - 22f * u, lidBottom + 11f * u)
            close()
        }
        drawPath(base, Brush.verticalGradient(listOf(Color(0xFFE7E8EC), Color(0xFFB0B1B9)), startY = lidBottom, endY = lidBottom + 14f * u))
        drawPath(base, Color.Black.copy(alpha = if (dark) 0.35f else 0.16f), style = Stroke(0.7f * u))
        // Trackpad notch.
        drawRoundRect(Color(0xFF9C9DA6), Offset(111f * u, lidBottom + 2.2f * u), Size(28f * u, 3f * u), CornerRadius(1.5f * u, 1.5f * u))
    }
}

/** Full text report, like System Information's "System Report". */
@Composable
private fun SystemReportPane(report: String, onCopy: () -> Unit, onBack: () -> Unit) {
    val c = Desk.colors
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        DeskText("System Report", Desk.type.headline, modifier = Modifier.weight(1f))
        PushButton("Copy", onCopy)
        Spacer(Modifier.width(8.dp))
        PushButton("Done", onBack, primary = true)
    }
    FormSection("Hardware, Software & Devices") {
        DeskText(report, Desk.type.mono.copy(fontSize = 12.sp), color = c.text, modifier = Modifier.fillMaxWidth().padding(14.dp))
    }
    DeskText("Values come from Android APIs on this device and refresh every 2 seconds.", Desk.type.small, color = c.tertiaryText, modifier = Modifier.padding(start = 2.dp))
}

@Suppress("unused")
private val unusedSize = Modifier.size(0.dp)
