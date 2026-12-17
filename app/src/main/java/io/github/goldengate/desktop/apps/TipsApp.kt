package io.github.goldengate.desktop.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.core.AppRegistry
import io.github.goldengate.desktop.core.DeskWindow
import io.github.goldengate.desktop.core.allItems
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.shell.WindowScaffold
import io.github.goldengate.desktop.shell.hiddenShortcuts
import io.github.goldengate.desktop.shell.menuBarMenus
import io.github.goldengate.desktop.shell.systemMenu
import io.github.goldengate.desktop.ui.AppIcon
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.FormRow
import io.github.goldengate.desktop.ui.FormSection
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.SidebarHeader
import io.github.goldengate.desktop.ui.SidebarItem

private val topics = listOf(
    "welcome" to "Welcome", "windows" to "Windows", "dock" to "Dock", "menus" to "Menu Bar & Menus",
    "input" to "Input & Controllers", "glass" to "Liquid Glass", "files" to "Files & Privacy", "shortcuts" to "Keyboard Shortcuts", "apps" to "Apps",
)

private val tipText = mapOf(
    "welcome" to listOf(
        "Golden Gate Desktop" to "An unofficial desktop environment for Android inspired by the look of macOS 27. Everything you see — windows, the Dock, menus, Notification Center and Control Center — is interactive.",
        "Get around" to "Tap Dock icons to open apps. Tap the clock in the menu bar for Notification Center and the switches icon for Control Center. Use ⌘Space (or Ctrl+Space) for Spotlight, and open Safari for the web.",
    ),
    "windows" to listOf(
        "Move & resize" to "Drag a window by its toolbar. Drag any edge or corner to resize. Double-click (or double-tap) a toolbar to zoom.",
        "Traffic lights" to "Red closes, yellow minimizes to the Dock, green fills the screen. Long-press or right-click the toolbar for tiling options.",
        "Snapping" to "Drag a window to the left or right edge to tile it to half the screen, or to the top to fill. Drag into a corner for a quarter.",
        "Mission Control & Spaces" to "Swipe up with three fingers is not available on Android, so use Ctrl+↑, F3, the Dock's Mission Control icon or the controller's Y button. Add desktops in Mission Control and move windows between them from the Window menu.",
    ),
    "dock" to listOf(
        "Magnification" to "With a mouse, icons grow as you hover. On touch screens, the icon under your finger magnifies while you slide along the Dock.",
        "Customize" to "Long-press or right-click a Dock icon to keep it in the Dock, remove it, or quit the app. With a mouse, drag icons to rearrange them. Drop files on the Trash to delete them.",
    ),
    "menus" to listOf(
        "App menus" to "The menu bar shows the menus of the app in front. Every menu item performs a real action; unavailable items are dimmed.",
        "Status items" to "Wi‑Fi, battery, Bluetooth and volume reflect your device. Where Android doesn't let apps change a setting directly, the control opens the matching Android panel.",
    ),
    "input" to listOf(
        "Automatic input detection" to "The desktop notices whether you are using touch, a mouse, a touchpad, a keyboard or a game controller and adapts automatically — hover effects for mice, long-press menus for touch.",
        "Keyboard" to "⌘ shortcuts work with the Meta/Search key or Ctrl. ⌘Tab switches apps, ⌘W closes windows, ⌘Q quits apps, ⌘, opens Settings.",
        "Controllers" to "Move the pointer with the left stick, press A to click, X to right-click, B to go back, Y for Mission Control and L1/R1 to switch desktops.",
    ),
    "glass" to listOf(
        "Liquid Glass" to "Glass surfaces blur and bend what's behind them, with bright rims and soft shadows. On Android 13+ the refraction runs as a GPU shader; older devices use a lighter path.",
        "Make it yours" to "In Settings ▸ Appearance, slide Liquid Glass from Clear to Tinted, choose an accent color, or reduce transparency in Accessibility.",
    ),
    "files" to listOf(
        "Your home folder" to "Desktop, Documents, Downloads, Pictures and Music live in private app storage and need no permissions.",
        "Device folders" to "Use Finder ▸ Connect Folder… to grant access to a folder on your device through Android's picker. You can revoke access in Settings ▸ Privacy & Security.",
    ),
    "apps" to AppRegistry.apps.map { it.name to (it.keywords.joinToString(", ").ifEmpty { it.category }) },
)

private data class TopicStyle(val glyph: Glyph, val tint: Color, val glyphs: List<Glyph>)

private val topicStyles = mapOf(
    "welcome" to TopicStyle(Glyph.Apple, Color(0xFF0A84FF), listOf(Glyph.Apple, Glyph.Hand)),
    "windows" to TopicStyle(Glyph.Monitor, Color(0xFF5E5CE6), listOf(Glyph.Monitor, Glyph.Expand, Glyph.Hand)),
    "dock" to TopicStyle(Glyph.Dock, Color(0xFF0A84FF), listOf(Glyph.Dock, Glyph.Pencil)),
    "menus" to TopicStyle(Glyph.ListView, Color(0xFF32ADE6), listOf(Glyph.ListView, Glyph.ControlCenter)),
    "input" to TopicStyle(Glyph.Keyboard, Color(0xFFFF9F0A), listOf(Glyph.Keyboard, Glyph.Keyboard, Glyph.Gamepad)),
    "glass" to TopicStyle(Glyph.Paint, Color(0xFFBF5AF2), listOf(Glyph.Paint, Glyph.Eye)),
    "files" to TopicStyle(Glyph.Folder, Color(0xFF30B0C7), listOf(Glyph.Folder, Glyph.Lock)),
    "shortcuts" to TopicStyle(Glyph.Keyboard, Color(0xFF636366), listOf(Glyph.Keyboard)),
    "apps" to TopicStyle(Glyph.Grid, Color(0xFF34C759), listOf(Glyph.Grid)),
)

private fun Color.shade(f: Float) = Color(
    (red * f).coerceIn(0f, 1f), (green * f).coerceIn(0f, 1f), (blue * f).coerceIn(0f, 1f), alpha,
)

/** macOS Tips: a padded sidebar of collections and a content column of illustrated tip cards. */
@Composable
fun TipsApp(win: DeskWindow) {
    val desk = LocalDesktop.current
    val arg = rememberWindowArgument(win)
    var topic by remember { mutableStateOf("welcome") }
    LaunchedEffect(arg) {
        topic = when {
            arg == null -> topic
            topics.any { it.first == arg } -> arg
            AppRegistry.apps.any { it.id == arg } -> "apps"
            else -> topic
        }
    }
    val label = topics.first { it.first == topic }.second
    LaunchedEffect(topic) { win.title = "Tips — $label" }
    val style = topicStyles[topic] ?: topicStyles.getValue("welcome")
    val c = Desk.colors

    WindowScaffold(
        title = "Tips",
        sidebarWidth = 226.dp,
        sidebar = {
            Column(Modifier.fillMaxSize().padding(top = 2.dp).verticalScroll(rememberScrollState())) {
                SidebarHeader("Discover")
                topics.forEach { (id, text) ->
                    val st = topicStyles[id] ?: style
                    SidebarItem(
                        text, st.glyph, st.tint, topic == id, { topic = id },
                        Modifier.testTag("tips-$id"), filledIcon = true,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.Lock, c.tertiaryText, 11.dp)
                    Spacer(Modifier.width(5.dp))
                    DeskText("Tips for Golden Gate Desktop", Desk.type.small, color = c.tertiaryText, maxLines = 1)
                }
                Spacer(Modifier.height(10.dp))
            }
        },
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                when (topic) {
                    "shortcuts" -> ShortcutsTips()
                    "apps" -> {
                        TopicHero("apps", label, style)
                        Spacer(Modifier.height(14.dp))
                        AppTips()
                    }
                    else -> {
                        TopicHero(topic, label, style)
                        Spacer(Modifier.height(14.dp))
                        tipText[topic].orEmpty().forEachIndexed { i, (h, body) ->
                            TipCard(style.glyphs.getOrElse(i) { style.glyph }, style.tint, h, body)
                        }
                    }
                }
            }
        }
    }
}

/** Big rounded hero card at the top of a collection, like the artwork cards in Tips. */
@Composable
private fun TopicHero(topic: String, label: String, style: TopicStyle) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth().height(160.dp).clip(shape)
            .background(Brush.linearGradient(listOf(style.tint, style.tint.shade(0.52f)))),
    ) {
        if (topic == "welcome") {
            Canvas(Modifier.fillMaxSize()) { drawGoldenGateScene() }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.42f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.52f))))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                DeskText("TIPS & TRICKS", Desk.type.small.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp), color = Color.White.copy(alpha = 0.85f))
                DeskText("Welcome to Golden Gate Desktop", Desk.type.title.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2)
            }
        } else {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)) {
                GlyphIcon(style.glyph, Color.White.copy(alpha = 0.17f), 124.dp, weight = 1.4f)
            }
            Row(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(style.glyph, Color.White, 21.dp, weight = 2f) }
                Spacer(Modifier.width(11.dp))
                Column {
                    DeskText("TIPS & TRICKS", Desk.type.small.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp), color = Color.White.copy(alpha = 0.82f))
                    DeskText(label, Desk.type.title.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1)
                }
            }
        }
    }
}

/** Original code-drawn sunset over the bay with a suspension bridge, for the Welcome hero. */
private fun DrawScope.drawGoldenGateScene() {
    val w = size.width
    val h = size.height
    drawRect(
        Brush.verticalGradient(
            0f to Color(0xFF2B2367), 0.36f to Color(0xFF8E3F8E), 0.64f to Color(0xFFF0785A),
            0.82f to Color(0xFFFFC36B), 1f to Color(0xFFFFE0A8),
        ),
    )
    val sunX = w * 0.70f
    val sunY = h * 0.58f
    val sunR = h * 0.105f
    drawCircle(Brush.radialGradient(listOf(Color(0x77FFE9B0), Color(0x00FFE9B0)), center = Offset(sunX, sunY), radius = sunR * 4.4f), sunR * 4.4f, Offset(sunX, sunY))
    drawCircle(Color(0xFFFFF1C9), sunR, Offset(sunX, sunY))

    // Distant hills.
    val hills = Path().apply {
        moveTo(0f, h * 0.76f)
        quadraticTo(w * 0.14f, h * 0.62f, w * 0.32f, h * 0.74f)
        quadraticTo(w * 0.50f, h * 0.66f, w * 0.68f, h * 0.76f)
        quadraticTo(w * 0.86f, h * 0.68f, w, h * 0.72f)
        lineTo(w, h); lineTo(0f, h); close()
    }
    drawPath(hills, Color(0xFF4B2C6E).copy(alpha = 0.85f))

    // Water.
    val water = Path().apply { moveTo(0f, h * 0.78f); lineTo(w, h * 0.76f); lineTo(w, h); lineTo(0f, h); close() }
    drawPath(water, Brush.verticalGradient(listOf(Color(0xFF5A3A85), Color(0xFF1F1745)), startY = h * 0.76f, endY = h))
    for (i in 0 until 6) {
        val y = h * (0.81f + i * 0.032f)
        val half = w * (0.085f - i * 0.011f)
        drawLine(Color(0xFFFFD89A).copy(alpha = 0.42f - i * 0.055f), Offset(sunX - half, y), Offset(sunX + half, y), strokeWidth = h * 0.011f)
    }

    // Suspension bridge silhouette.
    val ink = Color(0xFF241A40)
    val deckY = h * 0.72f
    val towerA = w * 0.21f
    val towerB = w * 0.47f
    val topY = h * 0.34f
    val sagY = h * 0.655f
    drawLine(ink, Offset(0f, deckY), Offset(w, deckY), strokeWidth = h * 0.028f)
    for (x in listOf(towerA, towerB)) {
        drawLine(ink, Offset(x - w * 0.009f, deckY + h * 0.10f), Offset(x - w * 0.009f, topY), strokeWidth = w * 0.011f)
        drawLine(ink, Offset(x + w * 0.009f, deckY + h * 0.10f), Offset(x + w * 0.009f, topY), strokeWidth = w * 0.011f)
        for (k in 0 until 3) {
            val y = topY + (deckY - topY) * (0.16f + k * 0.29f)
            drawLine(ink, Offset(x - w * 0.012f, y), Offset(x + w * 0.012f, y), strokeWidth = h * 0.014f)
        }
    }
    val cable = Path().apply {
        moveTo(0f, h * 0.46f)
        quadraticTo(towerA * 0.5f, h * 0.47f, towerA - w * 0.009f, topY)
        quadraticTo((towerA + towerB) / 2f, h * 0.97f, towerB - w * 0.009f, topY)
        quadraticTo((towerB + w) / 2f, h * 0.47f, w, h * 0.46f)
    }
    drawPath(cable, ink, style = Stroke(width = h * 0.017f))
    // Vertical suspender cables.
    fun cableY(x: Float): Float = when {
        x < towerA -> h * 0.46f + (topY - h * 0.46f) * (x / towerA)
        x > towerB -> topY + (h * 0.46f - topY) * ((x - towerB) / (w - towerB))
        else -> {
            val mid = (towerA + towerB) / 2f
            val half = (towerB - towerA) / 2f
            val t = (x - mid) / half
            sagY - (sagY - topY) * t * t
        }
    }
    val step = w * 0.018f
    var x = step
    while (x < w) {
        val y = cableY(x)
        if (y < deckY) drawLine(ink.copy(alpha = 0.9f), Offset(x, y), Offset(x, deckY), strokeWidth = h * 0.0065f)
        x += step
    }
    // Warm deck lights.
    var lx = w * 0.04f
    while (lx < w) {
        drawCircle(Color(0xFFFFD27A), h * 0.008f, Offset(lx, deckY - h * 0.02f))
        lx += w * 0.075f
    }
}

@Composable
private fun TipCard(glyph: Glyph, tint: Color, title: String, body: String) {
    val c = Desk.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (c.dark) Color(0x1FFFFFFF) else Color(0xF2FFFFFF),
                        if (c.dark) Color(0x12FFFFFF) else Color(0xD9FFFFFF),
                    ),
                ),
            )
            .border(0.6.dp, if (c.dark) Color(0x26FFFFFF) else Color(0x14000000), shape)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(9.dp))
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.88f), tint.shade(0.76f)))),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(glyph, Color.White, 19.dp, weight = 2f) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            DeskText(title, Desk.type.bodyStrong.copy(fontSize = 14.sp), maxLines = 2)
            Spacer(Modifier.height(2.dp))
            DeskText(body, Desk.type.body.copy(lineHeight = 18.sp), color = c.secondaryText)
        }
    }
}

@Composable
private fun AppTips() {
    val c = Desk.colors
    AppRegistry.apps.forEach { app ->
        val shape = RoundedCornerShape(14.dp)
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (c.dark) Color(0x1FFFFFFF) else Color(0xF2FFFFFF),
                            if (c.dark) Color(0x12FFFFFF) else Color(0xD9FFFFFF),
                        ),
                    ),
                )
                .border(0.6.dp, if (c.dark) Color(0x26FFFFFF) else Color(0x14000000), shape)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.id, 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                DeskText(app.name, Desk.type.bodyStrong, maxLines = 1)
                DeskText(app.keywords.joinToString(" · ").ifEmpty { app.category }, Desk.type.caption, color = c.secondaryText, maxLines = 2)
            }
            DeskText(app.category, Desk.type.small.copy(fontWeight = FontWeight.SemiBold), color = c.tertiaryText, maxLines = 1)
        }
    }
}

@Composable
private fun ShortcutsTips() {
    val desk = LocalDesktop.current
    Column(Modifier.fillMaxWidth()) {
        DeskText("Keyboard Shortcuts", Desk.type.largeTitle.copy(fontSize = 26.sp), modifier = Modifier.padding(bottom = 2.dp))
        DeskText(
            "Work faster with the keyboard. ⌘ works with the Meta/Search key or Ctrl.",
            Desk.type.body, color = Desk.colors.secondaryText, modifier = Modifier.padding(bottom = 14.dp),
        )
        val all = (listOf(systemMenu(desk)) + menuBarMenus(desk) + hiddenShortcuts(desk))
        all.forEach { m ->
            val items = m.allItems().filter { it.shortcut != null }.toList()
            if (items.isNotEmpty()) FormSection(if (m.title == "hidden") "Desktop" else m.title.ifBlank { "System" }) {
                items.forEachIndexed { i, it ->
                    FormRow(it.label, divider = i < items.lastIndex) {
                        DeskText(it.shortcut!!.label, Desk.type.mono, color = Desk.colors.secondaryText)
                    }
                }
            }
        }
    }
}
