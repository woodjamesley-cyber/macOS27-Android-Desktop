package io.github.goldengate.desktop.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.core.AppIds
import io.github.goldengate.desktop.core.AppRegistry
import io.github.goldengate.desktop.core.CalcEngine
import io.github.goldengate.desktop.core.DesktopController
import io.github.goldengate.desktop.core.Overlay
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.glass.GlassMaterial
import io.github.goldengate.desktop.glass.GlassSurface
import io.github.goldengate.desktop.glass.Tokens
import io.github.goldengate.desktop.ui.AppIcon
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.DeskTextField
import io.github.goldengate.desktop.ui.FileIcon
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.desktopGestures
import kotlinx.coroutines.delay

// ---------------------------------------------------------------- Spotlight

private data class SpotResult(
    val title: String,
    val subtitle: String,
    val section: String,
    val icon: @Composable () -> Unit,
    val run: () -> Unit,
)

/** Settings panes searchable from Spotlight (id → title). */
val settingsPanes = listOf(
    "appearance" to "Appearance", "wallpaper" to "Wallpaper", "dock" to "Desktop & Dock", "display" to "Displays",
    "sound" to "Sound", "notifications" to "Notifications", "focus" to "Focus", "controlcenter" to "Control Center",
    "privacy" to "Privacy & Security", "accessibility" to "Accessibility", "keyboard" to "Keyboard", "mouse" to "Mouse & Trackpad",
    "controllers" to "Game Controllers", "battery" to "Battery", "general" to "General", "about" to "About",
)

@Composable
fun SpotlightPanel(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val c = Desk.colors
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { focus.requestFocus() } }
    val results = remember(query, desk.fsVersion) { spotlightResults(desk, query) }
    LaunchedEffect(results.size) { selected = 0 }

    GlassSurface(
        modifier.widthIn(max = 640.dp).fillMaxWidth(0.92f).testTag("spotlight"),
        cornerRadius = 16.dp, material = GlassMaterial.Menu, elevation = 32.dp,
    ) {
        Column {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.Search, c.secondaryText, 22.dp, weight = 2f)
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = Desk.type.headline.copy(fontWeight = FontWeight.Normal, color = c.text, fontSize = 21.sp, letterSpacing = 0.sp),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { results.getOrNull(selected)?.let { desk.overlay = Overlay.None; it.run() } }),
                    modifier = Modifier.weight(1f).focusRequester(focus).testTag("spotlight-field").onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionDown -> { selected = (selected + 1).coerceAtMost(results.lastIndex.coerceAtLeast(0)); true }
                            Key.DirectionUp -> { selected = (selected - 1).coerceAtLeast(0); true }
                            Key.Enter, Key.NumPadEnter -> { results.getOrNull(selected)?.let { desk.overlay = Overlay.None; it.run() }; true }
                            Key.Escape -> { desk.overlay = Overlay.None; true }
                            else -> false
                        }
                    },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) DeskText("Spotlight Search", Desk.type.headline.copy(fontWeight = FontWeight.Normal, fontSize = 21.sp, letterSpacing = 0.sp), color = c.tertiaryText)
                            inner()
                        }
                    },
                )
            }
            if (results.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.separator))
                Column(Modifier.heightIn(max = 390.dp).verticalScroll(rememberScrollState()).padding(6.dp)) {
                    var lastSection: String? = null
                    results.forEachIndexed { i, r ->
                        if (r.section != lastSection) {
                            lastSection = r.section
                            DeskText(
                                r.section.uppercase(),
                                Desk.type.small.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
                                color = c.tertiaryText,
                                modifier = Modifier.padding(start = 10.dp, top = if (i == 0) 4.dp else 10.dp, bottom = 3.dp),
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (i == selected) c.accent else Color.Transparent)
                                .desktopGestures(key = "sr-$query-$i", onTap = { desk.overlay = Overlay.None; r.run() })
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("spotlight-result-$i"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) { r.icon() }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                DeskText(r.title, Desk.type.bodyStrong.copy(fontWeight = FontWeight.Medium), color = if (i == selected) Color.White else c.text, maxLines = 1)
                                if (r.subtitle.isNotBlank()) DeskText(r.subtitle, Desk.type.small, color = if (i == selected) Color.White.copy(alpha = 0.82f) else c.secondaryText, maxLines = 1)
                            }
                            if (i == selected) DeskText("↩", Desk.type.caption, color = Color.White.copy(alpha = 0.8f))
                        }
                    }
                }
            }
        }
    }
}

private fun spotlightResults(desk: DesktopController, q: String): List<SpotResult> {
    val t = q.trim()
    if (t.isEmpty()) return emptyList()
    val out = ArrayList<SpotResult>()
    val lower = t.lowercase()
    if (CalcEngine.looksLikeMath(t)) {
        CalcEngine.tryEvaluate(t)?.let { v ->
            val s = CalcEngine.format(v)
            out += SpotResult("= $s", "Calculator · tap to open", "Calculator", { AppIcon(AppIds.CALCULATOR, 28.dp) }) { desk.launch(AppIds.CALCULATOR, "expr:$t") }
        }
    }
    AppRegistry.apps.filter { a -> a.name.lowercase().contains(lower) || a.keywords.any { it.startsWith(lower) } }
        .sortedBy { if (it.name.lowercase().startsWith(lower)) 0 else 1 }
        .forEach { a -> out += SpotResult(a.name, "Application", "Applications", { AppIcon(a.id, 28.dp) }) { desk.launch(a.id) } }
    settingsPanes.filter { it.second.lowercase().contains(lower) }.forEach { (id, title) ->
        out += SpotResult(title, "System Settings", "System Settings", { AppIcon(AppIds.SETTINGS, 28.dp) }) { desk.launch(AppIds.SETTINGS, id) }
    }
    if (t.length >= 2) desk.fs.search(t, 12).forEach { e ->
        out += SpotResult(e.name, desk.fs.displayPath(desk.fs.parentOf(e.ref) ?: e.ref), "Documents", { FileIcon(e, 28.dp) }) { desk.openEntry(e) }
    }
    out += SpotResult("Search the web for “$t”", "Safari", "Safari", { AppIcon(AppIds.BROWSER, 28.dp) }) {
        desk.launch(AppIds.BROWSER, "url:https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(t, "UTF-8"), newWindow = true)
    }
    return out
}

// ---------------------------------------------------------------- Apps launcher (Launchpad)

@Composable
fun LauncherPanel(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    var query by remember { mutableStateOf("") }
    val apps = AppRegistry.apps.filter { query.isBlank() || it.name.contains(query, true) || it.keywords.any { k -> k.contains(query, true) } }
    val appear = remember { Animatable(if (desk.settings.reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 420f)) }
    BoxWithConstraints(
        modifier.fillMaxSize()
            .graphicsLayer { alpha = appear.value; val s = 1.06f - 0.06f * appear.value; scaleX = s; scaleY = s }
            .desktopGestures(key = "launcher-bg", onTap = { desk.overlay = Overlay.None })
            .testTag("launcher"),
    ) {
        // Launchpad blurs the wallpaper behind a full-screen glass sheet.
        GlassSurface(Modifier.fillMaxSize(), cornerRadius = 0.dp, material = GlassMaterial.Regular, drawRim = false) {}
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x52000000), Color(0x2A000000), Color(0x5A000000)))))

        val cols = ((maxWidth.value - 40f) / 112f).toInt().coerceIn(3, 8)
        val iconSize = when { cols >= 7 -> 72.dp; cols >= 5 -> 66.dp; else -> 60.dp }
        val searchWidth = (maxWidth.value * 0.5f).coerceIn(190f, 300f).dp
        val labelShadow = Shadow(Color(0x99000000), Offset(0f, 1f), 6f)
        Column(
            Modifier.fillMaxSize().padding(top = Tokens.menuBarHeight + 18.dp, start = 20.dp, end = 20.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.width(searchWidth)) {
                DeskTextField(
                    query, { query = it }, Modifier.fillMaxWidth().testTag("launcher-search"),
                    placeholder = "Search", glyph = Glyph.Search, rounded = 12.dp,
                )
            }
            Spacer(Modifier.height(24.dp))
            LazyVerticalGrid(
                GridCells.Fixed(cols),
                Modifier.widthIn(max = (cols * 122).dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            ) {
                items(apps, key = { it.id }) { a ->
                    Column(
                        Modifier.desktopGestures(
                            key = "la-${a.id}",
                            onTap = { desk.launch(a.id) },
                            onSecondary = { p ->
                                desk.showContextMenu(p, io.github.goldengate.desktop.core.entries {
                                    item("Open") { desk.launch(a.id) }
                                    val pinned = a.id in desk.settings.dockApps
                                    item(if (pinned) "Remove from Dock" else "Add to Dock") {
                                        desk.updateSettings { s -> s.copy(dockApps = if (pinned) s.dockApps - a.id else s.dockApps + a.id) }
                                    }
                                })
                            },
                        ).testTag("launcher-app-${a.id}").padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppIcon(a.id, iconSize)
                        Spacer(Modifier.height(6.dp))
                        DeskText(
                            a.name,
                            Desk.type.caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, shadow = labelShadow),
                            color = Color.White, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- ⌘Tab switcher

@Composable
fun AppSwitcherPanel(index: Int, modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val apps = switcherApps(desk)
    if (apps.isEmpty()) return
    val sel = index.mod(apps.size)
    GlassSurface(modifier.testTag("app-switcher"), cornerRadius = 26.dp, material = GlassMaterial.Menu, elevation = 32.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                apps.forEachIndexed { i, id ->
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp))
                            .background(if (i == sel) Color.White.copy(alpha = 0.20f) else Color.Transparent)
                            .desktopGestures(key = "sw-$id", onTap = { desk.overlay = Overlay.None; activateApp(desk, id) })
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.graphicsLayer { val sc = if (i == sel) 1.08f else 0.9f; scaleX = sc; scaleY = sc }) { AppIcon(id, 64.dp) }
                    }
                }
            }
            DeskText(
                AppRegistry.name(apps[sel]), Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold),
                color = Desk.colors.text, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Running apps in most-recently-used order (the window list is ordered back-to-front). */
fun switcherApps(desk: DesktopController): List<String> = desk.wm.windows.reversed().map { it.appId }.distinct()

fun activateApp(desk: DesktopController, appId: String) {
    val wins = desk.wm.windows.filter { it.appId == appId }
    val target = wins.lastOrNull { it.space == desk.wm.currentSpace } ?: wins.lastOrNull() ?: return
    if (target.space != desk.wm.currentSpace) desk.wm.switchSpace(target.space)
    desk.wm.focus(target.id)
}

// ---------------------------------------------------------------- Force Quit

@Composable
fun ForceQuitPanel(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val c = Desk.colors
    var sel by remember { mutableStateOf<String?>(null) }
    val running = desk.runningApps()
    GlassSurface(modifier.width(380.dp).testTag("force-quit"), cornerRadius = 14.dp, material = GlassMaterial.Menu, elevation = 32.dp) {
        Column(Modifier.padding(16.dp)) {
            DeskText("Force Quit Applications", Desk.type.title.copy(fontWeight = FontWeight.SemiBold), color = c.text)
            DeskText(
                "If an app doesn't respond, select its name and click Force Quit.",
                Desk.type.caption, color = c.secondaryText, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            Column(
                Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(8.dp))
                    .background(c.contentBackground).border(0.5.dp, c.separator, RoundedCornerShape(8.dp)).padding(4.dp),
            ) {
                if (running.isEmpty()) DeskText("No apps are running.", Desk.type.body, color = c.secondaryText, modifier = Modifier.padding(12.dp))
                running.forEachIndexed { i, id ->
                    if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(0.5.dp).background(c.separator))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                            .background(if (sel == id) c.accent else Color.Transparent)
                            .desktopGestures(key = "fq-$id", onTap = { sel = id }).padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(id, 20.dp); Spacer(Modifier.width(8.dp))
                        DeskText(AppRegistry.name(id), Desk.type.body, color = if (sel == id) Color.White else c.text)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                PushButton("Cancel", { desk.overlay = Overlay.None }, Modifier.width(92.dp))
                PushButton("Force Quit", {
                    sel?.let { id -> desk.wm.windows.filter { it.appId == id }.map { it.id }.forEach { desk.wm.close(it) }; if (id == AppIds.MUSIC) desk.music.pause() }
                    sel = null
                }, Modifier.width(108.dp), primary = true, enabled = sel != null)
            }
        }
    }
}

// ---------------------------------------------------------------- Mission Control (Spaces bar)

private val spaceThumbs = listOf(
    Color(0xFFF2A65A) to Color(0xFF3A2C7A),
    Color(0xFF6EC6FF) to Color(0xFF1E3C8C),
    Color(0xFFFF8FB1) to Color(0xFF5B2A86),
    Color(0xFF7BE0C3) to Color(0xFF1F5F7A),
    Color(0xFFFFD36E) to Color(0xFFB0413E),
    Color(0xFFA78BFA) to Color(0xFF2E1A66),
)

@Composable
fun MissionControlBar(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val wm = desk.wm
    Row(
        modifier.padding(top = Tokens.menuBarHeight + 10.dp).testTag("spaces-bar"),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until wm.spaceCount) {
            val current = i == wm.currentSpace
            val thumb = spaceThumbs[i % spaceThumbs.size]
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(width = 120.dp, height = 68.dp).clip(RoundedCornerShape(8.dp))
                        .background(Brush.linearGradient(listOf(thumb.first, thumb.second)))
                        .border(if (current) 2.5.dp else 0.5.dp, if (current) Color.White else Color.White.copy(alpha = 0.38f), RoundedCornerShape(8.dp))
                        .desktopGestures(key = "space-$i", onTap = { wm.switchSpace(i) }, onSecondary = { p ->
                            desk.showContextMenu(p, io.github.goldengate.desktop.core.entries {
                                item("Remove Desktop", enabled = wm.spaceCount > 1) { wm.removeSpace(i); desk.updateSettings { it.copy(spaces = wm.spaceCount) } }
                            })
                        })
                        .testTag("space-$i"),
                ) {
                    // Miniature windows.
                    wm.windowsOn(i).filter { !it.minimized }.forEach { w ->
                        val sx = 120f / wm.area.w.coerceAtLeast(1f)
                        Box(
                            Modifier.padding(start = (w.x * sx).dp.coerceAtLeast(0.dp), top = ((w.y - wm.area.y) * sx).dp.coerceAtLeast(0.dp))
                                .size((w.w * sx).dp, (w.h * sx).dp).clip(RoundedCornerShape(2.dp))
                                .background(if (Desk.colors.dark) Color(0xFF2C2C2E) else Color(0xFFF5F5F7)),
                        )
                    }
                    // Miniature menu bar and Dock for a desktop-like thumbnail.
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(5.dp).background(Color.Black.copy(alpha = 0.16f)))
                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(width = 34.dp, height = 6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.5f)))
                }
                Box(
                    Modifier.padding(top = 4.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (current) Color.Black.copy(alpha = 0.4f) else Color.Transparent).padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    DeskText("Desktop ${i + 1}", Desk.type.caption, color = Color.White.copy(alpha = if (current) 1f else 0.8f))
                }
            }
        }
        if (wm.spaceCount < 6) Box(
            Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))
                .border(0.6.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .desktopGestures(key = "space-add", onTap = { wm.addSpace(); desk.updateSettings { it.copy(spaces = wm.spaceCount) } })
                .testTag("space-add"),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Plus, Color.White, 19.dp, weight = 2.2f) }
    }
}

// ---------------------------------------------------------------- Dialog sheet (macOS alert)

@Composable
fun DialogPanel(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val d = desk.dialog ?: return
    val c = Desk.colors
    var text by remember(d) { mutableStateOf(d.input ?: "") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(d) { if (d.input != null) { delay(60); runCatching { focus.requestFocus() } } }
    GlassSurface(modifier.width(320.dp).testTag("dialog"), cornerRadius = 14.dp, material = GlassMaterial.Menu, elevation = 32.dp) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            d.glyph?.let {
                Box(
                    Modifier.size(54.dp).clip(RoundedCornerShape(13.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF65B5FF), Color(0xFF0A6BE0)))),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(it, Color.White, 29.dp) }
            }
            if (d.glyph != null) Spacer(Modifier.height(12.dp)) else Spacer(Modifier.height(2.dp))
            DeskText(d.title, Desk.type.title.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center), color = c.text)
            if (d.message.isNotBlank()) {
                DeskText(
                    d.message, Desk.type.caption.copy(textAlign = TextAlign.Center, fontSize = 12.sp),
                    color = c.secondaryText, modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (d.input != null) {
                Spacer(Modifier.height(12.dp))
                DeskTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus).testTag("dialog-input"), onSubmit = {
                    desk.dialog = null; d.onConfirm(text)
                })
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.cancel != null) PushButton(d.cancel, { desk.dialog = null }, Modifier.weight(1f).testTag("dialog-cancel"))
                PushButton(d.confirm, { desk.dialog = null; d.onConfirm(text) }, Modifier.weight(1f).testTag("dialog-confirm"), primary = true, destructive = d.destructive)
            }
        }
    }
}

// ---------------------------------------------------------------- HUD (brightness/volume)

@Composable
fun HudPanel(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val h = desk.hud ?: return
    val c = Desk.colors
    // macOS 27 shows brightness and volume as a compact glass tile with a large glyph and a level bar.
    GlassSurface(modifier.width(116.dp).testTag("hud"), cornerRadius = 24.dp, material = GlassMaterial.Regular, elevation = 22.dp) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 15.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GlyphIcon(h.glyph, c.text, 30.dp, weight = 1.8f)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.controlFillPressed)) {
                Box(
                    Modifier.fillMaxWidth(h.value.coerceIn(0f, 1f)).height(8.dp).clip(CircleShape)
                        .background(if (c.dark) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.72f)),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Lock & sleep

@Composable
fun SleepScreen(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    Box(modifier.fillMaxSize().background(Color.Black).desktopGestures(key = "sleep", onTap = { desk.overlay = Overlay.Locked }).testTag("sleep-screen"))
}
