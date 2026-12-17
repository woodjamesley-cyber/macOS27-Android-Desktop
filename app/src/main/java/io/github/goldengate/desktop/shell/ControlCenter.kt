package io.github.goldengate.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.goldengate.desktop.core.AppIds
import io.github.goldengate.desktop.core.Appearance
import io.github.goldengate.desktop.core.NetKind
import io.github.goldengate.desktop.core.Overlay
import io.github.goldengate.desktop.core.SystemPanel
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.glass.GlassMaterial
import io.github.goldengate.desktop.glass.GlassSurface
import io.github.goldengate.desktop.glass.Tokens
import io.github.goldengate.desktop.ui.DeskSlider
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.desktopGestures

/**
 * Control Center, laid out like macOS 26/27: rounded Liquid Glass modules in a two-column grid
 * (Connectivity, Focus, quick toggles), full-width Display and Sound sliders, a row of shortcut
 * tiles and the Now Playing widget. Android does not let ordinary apps toggle Wi-Fi (API 29+) or
 * Bluetooth (API 33+) directly, so those tiles show the live state and open the matching system
 * panel. Brightness applies to this app's window; volume changes the real media stream volume.
 */
@Composable
fun ControlCenterPanel(modifier: Modifier = Modifier) {
    val desk = LocalDesktop.current
    val s = desk.settings
    val st = desk.status
    val c = Desk.colors
    var brightness by remember { mutableFloatStateOf(desk.bridge?.appBrightness() ?: 0.7f) }
    LaunchedEffect(Unit) { st.refreshVolume(); st.refreshBluetooth() }

    Column(
        modifier.width(352.dp).padding(top = Tokens.menuBarHeight + 8.dp, end = 12.dp)
            .verticalScroll(rememberScrollState())
            .testTag("control-center"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Connectivity module.
            Module(Modifier.weight(1.14f)) {
                Column(Modifier.padding(horizontal = 11.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ToggleRow(
                        Glyph.Wifi, "Wi‑Fi",
                        when (st.network) { NetKind.Wifi -> "Connected"; NetKind.None -> "Off / No network"; else -> "Not on Wi‑Fi" },
                        on = st.network == NetKind.Wifi, tint = Color(0xFF0A84FF), tag = "cc-wifi",
                    ) { desk.dismissAll(); desk.bridge?.openSystemPanel(SystemPanel.Wifi) }
                    ToggleRow(
                        Glyph.Bluetooth, "Bluetooth",
                        when (st.bluetoothOn) { true -> "On"; false -> "Off"; null -> if (st.hasBluetoothPermission) "Unavailable" else "Tap to allow status" },
                        on = st.bluetoothOn == true, tint = Color(0xFF0A84FF), tag = "cc-bluetooth",
                    ) {
                        if (!st.hasBluetoothPermission) desk.bridge?.requestBluetoothPermission { st.refreshBluetooth() }
                        else { desk.dismissAll(); desk.bridge?.openSystemPanel(SystemPanel.Bluetooth) }
                    }
                    ToggleRow(Glyph.Globe, "Network", "Internet panel", on = st.network != NetKind.None, tint = Color(0xFF30D158), tag = "cc-network") {
                        desk.dismissAll(); desk.bridge?.openSystemPanel(SystemPanel.Internet)
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Module(Modifier.fillMaxWidth().height(66.dp).desktopGestures(key = "cc-focus", onTap = {
                    desk.updateSettings { it.copy(doNotDisturb = !it.doNotDisturb) }
                }).testTag("cc-focus")) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Circle(Glyph.Moon, s.doNotDisturb, Color(0xFF5E5CE6), 34.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            DeskText("Focus", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
                            DeskText(if (s.doNotDisturb) "Do Not Disturb" else "Off", Desk.type.small, color = c.secondaryText, maxLines = 1)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallTile(
                        Glyph.Sun, "Dark",
                        s.appearance == Appearance.Dark || (s.appearance == Appearance.Auto && c.dark),
                        "cc-dark", Color(0xFF5E5CE6), Modifier.weight(1f),
                    ) { desk.updateSettings { it.copy(appearance = if (c.dark) Appearance.Light else Appearance.Dark) } }
                    SmallTile(Glyph.Eye, "Night Shift", s.nightShift, "cc-nightshift", Color(0xFFFF9F0A), Modifier.weight(1f)) {
                        desk.updateSettings { it.copy(nightShift = !it.nightShift) }
                    }
                }
            }
        }
        // Display.
        Module(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeskText("Display", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold), color = c.text, modifier = Modifier.weight(1f))
                    DeskText("${(brightness * 100).toInt()}%", Desk.type.caption, color = c.secondaryText)
                }
                Spacer(Modifier.height(8.dp))
                DeskSlider(brightness, { v ->
                    brightness = v
                    desk.bridge?.setAppBrightness(v)
                }, Modifier.fillMaxWidth().testTag("cc-brightness"), glyph = Glyph.Sun, height = 28.dp,
                    onChangeFinished = { desk.showHud(Glyph.Sun, brightness, "Brightness") })
                DeskText("Applies to this app's screen while it's open.", Desk.type.small, color = c.tertiaryText, modifier = Modifier.padding(top = 6.dp))
            }
        }
        // Sound.
        Module(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeskText("Sound", Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold), color = c.text, modifier = Modifier.weight(1f))
                    DeskText("Output…", Desk.type.caption.copy(fontWeight = FontWeight.Medium), color = c.accent, modifier = Modifier.desktopGestures(key = "cc-out", onTap = {
                        desk.dismissAll(); desk.bridge?.openSystemPanel(SystemPanel.Volume)
                    }).padding(4.dp))
                }
                Spacer(Modifier.height(8.dp))
                DeskSlider(st.volume, { v -> st.changeVolume(v) }, Modifier.fillMaxWidth().testTag("cc-volume"),
                    glyph = if (st.volume <= 0.01f) Glyph.SpeakerMute else Glyph.Speaker, height = 28.dp,
                    onChangeFinished = { desk.showHud(Glyph.Speaker, st.volume, "Volume") })
            }
        }
        // Shortcut tiles.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallTile(Glyph.Mirror, "Cast Screen", false, "cc-cast", Color(0xFF0A84FF), Modifier.weight(1f)) { desk.dismissAll(); desk.bridge?.openSystemPanel(SystemPanel.Cast) }
            SmallTile(Glyph.Lock, "Lock Screen", false, "cc-lock", Color(0xFF8E8E93), Modifier.weight(1f)) { desk.overlay = Overlay.Locked }
            SmallTile(Glyph.Gear, "Settings", false, "cc-settings", Color(0xFF8E8E93), Modifier.weight(1f)) { desk.launch(AppIds.SETTINGS, "controlcenter") }
        }
        NowPlayingWidget(desk, compact = true)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Module(modifier: Modifier, content: @Composable () -> Unit) {
    GlassSurface(modifier, cornerRadius = 22.dp, material = GlassMaterial.Regular) { content() }
}

/** A circular toggle icon, tinted with a soft gradient when on like the macOS Control Center tiles. */
@Composable
private fun Circle(glyph: Glyph, on: Boolean, onColor: Color = Desk.colors.accent, size: Dp = 32.dp) {
    val c = Desk.colors
    Box(
        Modifier.size(size).clip(CircleShape).then(
            if (on) Modifier.background(Brush.verticalGradient(listOf(onColor.copy(alpha = 0.92f), onColor)))
            else Modifier.background(c.controlFillPressed),
        ),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, if (on) Color.White else c.text.copy(alpha = 0.9f), size * 0.5f, weight = 1.8f)
    }
}

@Composable
private fun ToggleRow(glyph: Glyph, title: String, subtitle: String, on: Boolean, tint: Color, tag: String, onTap: () -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().desktopGestures(key = tag, onTap = onTap).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Circle(glyph, on, tint, 34.dp)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            DeskText(title, Desk.type.bodyStrong.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1)
            DeskText(subtitle, Desk.type.small, color = c.secondaryText, maxLines = 1)
        }
    }
}

@Composable
private fun SmallTile(glyph: Glyph, label: String, on: Boolean, tag: String, tint: Color, modifier: Modifier, onTap: () -> Unit) {
    val c = Desk.colors
    Module(modifier.height(72.dp).desktopGestures(key = tag, onTap = onTap).testTag(tag)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Circle(glyph, on, tint, 32.dp)
            Spacer(Modifier.height(5.dp))
            DeskText(label, Desk.type.small.copy(fontWeight = FontWeight.Medium), color = c.text, maxLines = 1)
        }
    }
}
