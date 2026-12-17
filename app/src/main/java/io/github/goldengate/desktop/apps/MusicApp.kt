package io.github.goldengate.desktop.apps

import android.provider.OpenableColumns
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.audio.Song
import io.github.goldengate.desktop.core.DeskWindow
import io.github.goldengate.desktop.core.DesktopController
import io.github.goldengate.desktop.core.Shortcut
import io.github.goldengate.desktop.core.entries
import io.github.goldengate.desktop.core.menu
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.glass.GlassMaterial
import io.github.goldengate.desktop.glass.GlassSurface
import io.github.goldengate.desktop.shell.WindowScaffold
import io.github.goldengate.desktop.ui.DeskSlider
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.DeskTextField
import io.github.goldengate.desktop.ui.EmptyState
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.HSeparator
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.SidebarHeader
import io.github.goldengate.desktop.ui.SidebarItem
import io.github.goldengate.desktop.ui.ToolbarButton
import io.github.goldengate.desktop.ui.desktopGestures
import java.util.Locale

/** Original generated "album art": a soft gradient orb derived from the song's hue. */
@Composable
fun Artwork(song: Song?, size: Dp, modifier: Modifier = Modifier) {
    val hue = song?.hue ?: 220f
    val a = Color.hsv(((hue % 360) + 360) % 360, 0.65f, 0.95f)
    val b = Color.hsv(((hue + 60) % 360 + 360) % 360, 0.75f, 0.55f)
    val shape = RoundedCornerShape(size * 0.14f)
    Box(
        modifier.size(size).clip(shape).background(Brush.linearGradient(listOf(a, b))),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), center = Offset(this.size.width * 0.3f, this.size.height * 0.3f), radius = this.size.width * 0.6f))
            drawCircle(Color.White.copy(alpha = 0.18f), this.size.width * 0.22f, Offset(this.size.width * 0.68f, this.size.height * 0.7f))
            drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent, Color.Black.copy(alpha = 0.12f))))
        }
        if (song == null) GlyphIcon(Glyph.Music, Color.White, size * 0.4f)
    }
}

fun formatMs(ms: Int): String { val s = ms / 1000; return String.format(Locale.US, "%d:%02d", s / 60, s % 60) }

private val musicRed = Color(0xFFFA2D48)

@Composable
fun MusicApp(win: DeskWindow) {
    val desk = LocalDesktop.current
    val m = desk.music
    val c = Desk.colors
    var section by remember { mutableIntStateOf(0) } // 0 songs, 1 imported
    var search by remember { mutableStateOf("") }
    LaunchedEffect(m.current) { win.title = m.current?.let { "${it.title} — ${it.artist}" } ?: "Music" }

    fun importSong() {
        desk.bridge?.pickDocument(arrayOf("audio/*")) { uri ->
            if (uri != null) {
                var name = "Imported song"
                runCatching { desk.app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur -> if (cur.moveToFirst()) name = cur.getString(0) ?: name } }
                m.addExternal(uri, name)
                section = 1
            }
        }
    }
    fun playPause() {
        if (m.current == null) m.library.firstOrNull()?.let { m.play(it) } else m.toggle()
    }

    WindowMenus(win, listOf(
        menu("File") { item("Add to Library…", Shortcut(Key.O)) { importSong() } },
        menu("Controls") {
            item(if (m.playing) "Pause" else "Play", Shortcut(Key.P)) { playPause() }
            item("Next", Shortcut(Key.DirectionRight)) { m.next() }
            item("Previous", Shortcut(Key.DirectionLeft)) { m.previous() }
            separator()
            item("Increase Volume", Shortcut(Key.DirectionUp)) { m.setVol(m.volume + 0.1f) }
            item("Decrease Volume", Shortcut(Key.DirectionDown)) { m.setVol(m.volume - 0.1f) }
            separator()
            item("Shuffle", checked = m.shuffle) { m.shuffle = !m.shuffle }
            item("Repeat", checked = m.repeat) { m.repeat = !m.repeat }
        },
    ))

    val songs = m.library.filter { (section == 0 || !it.generated) && (search.isBlank() || it.title.contains(search, true) || it.artist.contains(search, true)) }

    WindowScaffold(
        title = "Music",
        sidebarWidth = 200.dp,
        sidebar = {
            DeskTextField(
                search, { search = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                placeholder = "Search", glyph = Glyph.Search, rounded = 8.dp,
            )
            SidebarHeader("Library")
            SidebarItem("Songs", Glyph.Music, musicRed, section == 0, { section = 0 }, badge = m.library.count { it.generated }.toString(), filledIcon = true)
            SidebarItem("Imported", Glyph.Download, Color(0xFF8E8E93), section == 1, { section = 1 }, badge = m.library.count { !it.generated }.takeIf { it > 0 }?.toString(), filledIcon = true)
            Spacer(Modifier.weight(1f))
        },
        toolbar = {
            ToolbarButton(Glyph.Plus, { importSong() }, Modifier.testTag("music-import"), description = "Add to Library")
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 520.dp
            Column(Modifier.fillMaxSize()) {
                // Large title header
                Row(
                    Modifier.fillMaxWidth().padding(start = 22.dp, end = 18.dp, top = 14.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(Modifier.weight(1f)) {
                        DeskText(
                            if (section == 1) "Imported" else "Songs",
                            Desk.type.largeTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
                            color = c.text,
                        )
                        DeskText(
                            "${songs.size} ${if (songs.size == 1) "song" else "songs"}",
                            Desk.type.caption, color = c.secondaryText,
                        )
                    }
                    PushButton(
                        if (m.playing) "Pause" else "Play", { playPause() },
                        primary = true, glyph = if (m.playing) Glyph.Pause else Glyph.Play,
                        enabled = songs.isNotEmpty() || m.current != null,
                    )
                }
                if (wide) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        DeskText("#", Desk.type.small.copy(fontWeight = FontWeight.SemiBold), color = c.tertiaryText, modifier = Modifier.width(30.dp))
                        DeskText("Title", Desk.type.small.copy(fontWeight = FontWeight.SemiBold), color = c.tertiaryText, modifier = Modifier.weight(1f))
                        DeskText("Album", Desk.type.small.copy(fontWeight = FontWeight.SemiBold), color = c.tertiaryText, modifier = Modifier.width(150.dp))
                    }
                }
                HSeparator()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (m.preparingLibrary && songs.isEmpty()) EmptyState(Glyph.Music, "Preparing library…", "Synthesizing original demo tracks.")
                    else if (songs.isEmpty()) EmptyState(Glyph.Music, "No songs", if (section == 1) "Add audio files from your device with the + button." else "No songs match your search.")
                    else LazyColumn(Modifier.fillMaxSize().testTag("music-list")) {
                        itemsIndexed(songs, key = { _, s -> s.id }) { i, s ->
                            val cur = m.current?.id == s.id
                            SongRow(
                                s = s, index = i, current = cur, playing = m.playing, wide = wide,
                                onPlay = { m.play(s) },
                                onSecondary = { at ->
                                    desk.showContextMenu(at, entries {
                                        item("Play") { m.play(s) }
                                        if (!s.generated) item("Remove from Library", destructive = true) { if (cur) m.pause(); m.library.remove(s) }
                                    })
                                },
                            )
                        }
                    }
                }
                NowPlayingBar(desk)
            }
        }
    }
}

@Composable
private fun SongRow(s: Song, index: Int, current: Boolean, playing: Boolean, wide: Boolean, onPlay: () -> Unit, onSecondary: (Offset) -> Unit) {
    val c = Desk.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (current) c.accent.copy(alpha = if (c.dark) 0.22f else 0.12f) else Color.Transparent)
            .desktopGestures(key = s.id, onTap = onPlay, onSecondary = onSecondary)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("song-${s.title}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(30.dp)) {
            when {
                current && playing -> GlyphIcon(Glyph.Speaker, c.accent, 14.dp)
                current -> GlyphIcon(Glyph.Play, c.accent, 11.dp)
                else -> DeskText("${index + 1}", Desk.type.small, color = c.tertiaryText)
            }
        }
        Artwork(s, 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            DeskText(
                s.title, Desk.type.body.copy(fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal),
                color = if (current) c.accent else c.text, maxLines = 1,
            )
            DeskText(s.artist, Desk.type.small, color = c.secondaryText, maxLines = 1)
        }
        if (wide) DeskText(s.album, Desk.type.small, color = c.secondaryText, maxLines = 1, modifier = Modifier.width(150.dp))
    }
}

@Composable
private fun NowPlayingBar(desk: DesktopController) {
    val m = desk.music
    val c = Desk.colors
    val frac = if (m.duration > 0) (m.position / m.duration.toFloat()).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        DeskSlider(
            frac, { v -> if (m.duration > 0) m.seekTo((v * m.duration).toInt()) },
            Modifier.fillMaxWidth().testTag("music-seek"), height = 4.dp,
        )
        GlassSurface(Modifier.fillMaxWidth(), cornerRadius = 0.dp, material = GlassMaterial.Regular, drawRim = false) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp)) {
                val wide = maxWidth >= 560.dp
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        val pulse by animateFloatAsState(if (m.playing) 1f else 0.94f, label = "art")
                        Artwork(m.current, 46.dp, if (m.playing) Modifier.scale(pulse) else Modifier)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            DeskText(m.current?.title ?: "Not Playing", Desk.type.bodyStrong, maxLines = 1)
                            DeskText(
                                m.current?.artist ?: "Choose a song to start listening",
                                Desk.type.small, color = c.secondaryText, maxLines = 1,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (wide) ToolbarButton(Glyph.Shuffle, { m.shuffle = !m.shuffle }, active = m.shuffle, description = "Shuffle")
                        ToolbarButton(Glyph.Prev, { m.previous() }, description = "Previous")
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(c.accent)
                                .desktopGestures(key = "music-bar-play", onTap = {
                                    if (m.current == null) m.library.firstOrNull()?.let { m.play(it) } else m.toggle()
                                })
                                .testTag("music-play"),
                            contentAlignment = Alignment.Center,
                        ) { GlyphIcon(if (m.playing) Glyph.Pause else Glyph.Play, Color.White, 15.dp) }
                        ToolbarButton(Glyph.Next, { m.next() }, description = "Next")
                        if (wide) ToolbarButton(Glyph.Repeat, { m.repeat = !m.repeat }, active = m.repeat, description = "Repeat")
                    }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        if (wide) {
                            if (m.duration > 0) {
                                DeskText(formatMs(m.position), Desk.type.small, color = c.secondaryText)
                                Spacer(Modifier.width(6.dp))
                            }
                            GlyphIcon(Glyph.SpeakerMute, c.secondaryText, 12.dp)
                            DeskSlider(m.volume, { m.setVol(it) }, Modifier.width(100.dp).padding(horizontal = 6.dp), height = 6.dp)
                            GlyphIcon(Glyph.Speaker, c.secondaryText, 12.dp)
                        }
                    }
                }
                m.lastError?.let { DeskText(it, Desk.type.small, color = Color(0xFFFF453A), modifier = Modifier.align(Alignment.TopCenter)) }
            }
        }
    }
}
