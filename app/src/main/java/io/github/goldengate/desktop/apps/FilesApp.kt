package io.github.goldengate.desktop.apps

import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.core.AppIds
import io.github.goldengate.desktop.core.DeskWindow
import io.github.goldengate.desktop.core.DesktopController
import io.github.goldengate.desktop.core.Shortcut
import io.github.goldengate.desktop.core.menu
import io.github.goldengate.desktop.fs.FileKind
import io.github.goldengate.desktop.fs.FileSystem
import io.github.goldengate.desktop.fs.FsRef
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.shell.WindowScaffold
import io.github.goldengate.desktop.shell.connectFolder
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.EmptyState
import io.github.goldengate.desktop.ui.FileIcon
import io.github.goldengate.desktop.ui.FormRow
import io.github.goldengate.desktop.ui.FormSection
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.HSeparator
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.PushButton
import io.github.goldengate.desktop.ui.SidebarHeader
import io.github.goldengate.desktop.ui.SidebarItem
import io.github.goldengate.desktop.ui.ToolbarButton
import io.github.goldengate.desktop.ui.desktopGestures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

private data class Usage(val label: String, val bytes: Long, val color: Color)

private data class Place(val label: String, val glyph: Glyph, val tint: Color, val dir: File)

private fun places(fs: FileSystem) = listOf(
    Place("Desktop", Glyph.Desktop, Color(0xFF0A84FF), fs.desktop),
    Place("Documents", Glyph.Doc, Color(0xFF0A84FF), fs.documents),
    Place("Downloads", Glyph.Download, Color(0xFF34C759), fs.downloads),
    Place("Pictures", Glyph.Image, Color(0xFFFF375F), fs.pictures),
    Place("Music", Glyph.Music, Color(0xFFFF375F), fs.music),
)

/** Import a single document chosen with the system picker into Downloads, then open it. */
fun importDocument(desk: DesktopController, uri: Uri) {
    runCatching {
        var name = "Document"
        desk.app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: name }
        val out = desk.fs.uniqueFile(desk.fs.downloads, name)
        desk.app.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
        desk.refreshFs()
        desk.openEntry(desk.fs.localEntry(out))
    }.onFailure { desk.error("Couldn't open the document: ${it.message}") }
}

/** macOS Finder-like file browser for the desktop's own storage, plus device folder grants. */
@Composable
fun FilesApp(win: DeskWindow) {
    val desk = LocalDesktop.current
    val fs = desk.fs
    val c = Desk.colors
    val usage by produceState(emptyList<Usage>(), desk.fsVersion) {
        value = withContext(Dispatchers.IO) {
            val by = HashMap<FileKind, Long>()
            fs.home.walkTopDown().filter { it.isFile }.forEach { f -> val k = FileKind.of(f.name, false, FileSystem.mimeOf(f.name)); by[k] = (by[k] ?: 0L) + f.length() }
            listOf(
                Usage("Images", by[FileKind.Image] ?: 0, Color(0xFFFF9F0A)),
                Usage("Audio", by[FileKind.Audio] ?: 0, Color(0xFFFF375F)),
                Usage("Documents", (by[FileKind.Text] ?: 0) + (by[FileKind.Markdown] ?: 0) + (by[FileKind.Csv] ?: 0) + (by[FileKind.Pdf] ?: 0), Color(0xFF0A84FF)),
                Usage("Other", by.filterKeys { it !in setOf(FileKind.Image, FileKind.Audio, FileKind.Text, FileKind.Markdown, FileKind.Csv, FileKind.Pdf) }.values.sum(), Color(0xFF8E8E93)),
            )
        }
    }
    val grants = remember(desk.fsVersion) { runCatching { fs.grantedTrees() }.getOrDefault(emptyList()) }
    fun openDoc() = desk.bridge?.pickDocument(arrayOf("*/*")) { uri -> if (uri != null) importDocument(desk, uri) }

    // null = the Storage overview; otherwise the folder being browsed in this window.
    var folder by remember { mutableStateOf<FsRef?>(null) }
    var history by remember { mutableStateOf(listOf<FsRef>()) }
    fun openFolder(ref: FsRef) {
        val cur = folder
        if (cur != null && cur != ref) history = history + cur
        folder = ref
    }
    fun goBack() {
        folder = history.lastOrNull()
        history = history.dropLast(1)
    }
    LaunchedEffect(folder) { win.title = folder?.name ?: "Files" }

    WindowMenus(win, listOf(menu("File") {
        item("Open Document…", Shortcut(Key.O)) { openDoc() }
        item("Connect Folder…", Shortcut(Key.K)) { connectFolder(desk) }
        item("Open Finder", Shortcut(Key.F, shift = true)) { desk.launch(AppIds.FINDER) }
    }))

    WindowScaffold(
        title = folder?.name ?: "Files",
        sidebarWidth = 196.dp,
        sidebar = {
            Column(Modifier.fillMaxSize().padding(top = 2.dp).verticalScroll(rememberScrollState())) {
                SidebarHeader("Files")
                SidebarItem(
                    "Storage", Glyph.House, Color(0xFF0A84FF), selected = folder == null,
                    onClick = { folder = null; history = emptyList() },
                    modifier = Modifier.testTag("files-overview"), filledIcon = true,
                )
                SidebarHeader("Favourites")
                places(fs).forEach { p ->
                    val ref = FsRef.Local(p.dir)
                    SidebarItem(
                        p.label, p.glyph, p.tint, selected = folder == ref,
                        onClick = { folder = ref; history = emptyList() },
                        modifier = Modifier.testTag("files-side-${p.label.lowercase()}"), filledIcon = true,
                    )
                }
                SidebarHeader("Locations")
                SidebarItem(
                    "Trash", Glyph.Trash, Color(0xFF8E8E93), selected = false,
                    onClick = { desk.launch(AppIds.FINDER, "trash", newWindow = true) }, filledIcon = true,
                )
                grants.forEach { u ->
                    val root = remember(u) { runCatching { fs.treeRoot(u) }.getOrNull() }
                    if (root != null) SidebarItem(
                        root.name, Glyph.Cloud, Color(0xFF30B0C7), selected = folder == root,
                        onClick = { folder = root; history = emptyList() }, filledIcon = true,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        },
        toolbar = {
            if (folder != null) ToolbarButton(Glyph.ChevronLeft, { goBack() }, description = "Back")
            ToolbarButton(
                Glyph.Folder,
                {
                    val arg = when (val f = folder) {
                        null -> "file:" + fs.home.absolutePath
                        is FsRef.Local -> "file:" + f.file.absolutePath
                        is FsRef.Saf -> f.key
                    }
                    desk.launch(AppIds.FINDER, arg, newWindow = true)
                },
                Modifier.testTag("files-open-finder"), description = "Open in Finder",
            )
            ToolbarButton(Glyph.Plus, { connectFolder(desk) }, Modifier.testTag("files-connect-toolbar"), description = "Connect Folder")
        },
    ) {
        val f = folder
        if (f == null) {
            OverviewPane(
                desk, usage, grants,
                onOpenPlace = { dir -> folder = FsRef.Local(dir); history = emptyList() },
                onConnect = { connectFolder(desk) },
                onOpenDoc = { openDoc() },
            )
        } else {
            FolderPane(desk, f, onOpenDir = { ref -> openFolder(ref) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewPane(
    desk: DesktopController,
    usage: List<Usage>,
    grants: List<Uri>,
    onOpenPlace: (File) -> Unit,
    onConnect: () -> Unit,
    onOpenDoc: () -> Unit,
) {
    val fs = desk.fs
    val c = Desk.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp).testTag("files-app")) {
        val total = usage.sumOf { it.bytes }
        FormSection(
            "Golden Gate Desktop Storage",
            footer = "Your home folder lives in app-private storage. Device free space: ${FileSystem.formatSize(fs.freeSpace())} of ${FileSystem.formatSize(fs.totalSpace())}.",
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                DeskText("${FileSystem.formatSize(total)} used", Desk.type.headline)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(6.dp)).background(c.controlFillPressed)) {
                    usage.filter { it.bytes > 0 }.forEach { u ->
                        Box(
                            Modifier.weight((u.bytes.toFloat() / total.coerceAtLeast(1)).coerceAtLeast(0.01f))
                                .fillMaxHeight().background(u.color),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    usage.forEach { u ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(u.color))
                            Spacer(Modifier.width(5.dp))
                            DeskText("${u.label} ${FileSystem.formatSize(u.bytes)}", Desk.type.small, color = c.secondaryText)
                        }
                    }
                }
            }
        }
        FormSection("Locations") {
            places(fs).forEach { p ->
                val count = p.dir.listFiles()?.count { !it.name.startsWith(".") } ?: 0
                FormRow(
                    p.label, detail = "$count items",
                    modifier = Modifier.desktopGestures(key = "files-place-${p.label}", onTap = { onOpenPlace(p.dir) }),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(24.dp).clip(RoundedCornerShape(6.dp))
                                .background(Brush.verticalGradient(listOf(p.tint.copy(alpha = 0.85f), p.tint))),
                            contentAlignment = Alignment.Center,
                        ) { GlyphIcon(p.glyph, Color.White, 14.dp, weight = 2f) }
                        Spacer(Modifier.width(8.dp))
                        PushButton("Open", { onOpenPlace(p.dir) })
                    }
                }
            }
            val trash = desk.trashCount
            FormRow(
                "Trash", detail = "$trash items", divider = false,
                modifier = Modifier.desktopGestures(key = "files-trash", onTap = { desk.launch(AppIds.FINDER, "trash", newWindow = true) }),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(24.dp).clip(RoundedCornerShape(6.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFB9BECB), Color(0xFF8E8E93)))),
                        contentAlignment = Alignment.Center,
                    ) { GlyphIcon(Glyph.Trash, Color.White, 14.dp, weight = 2f) }
                    Spacer(Modifier.width(8.dp))
                    PushButton("Open", { desk.launch(AppIds.FINDER, "trash", newWindow = true) })
                }
            }
        }
        FormSection(
            "Connected Device Folders",
            footer = "Android's Storage Access Framework lets you grant access to one folder at a time. Golden Gate Desktop never reads other files on your device.",
        ) {
            if (grants.isEmpty()) FormRow("No folders connected yet", divider = grants.isNotEmpty())
            grants.forEachIndexed { i, u ->
                val root = remember(u) { runCatching { fs.treeRoot(u) }.getOrNull() }
                FormRow(root?.name ?: (u.lastPathSegment ?: "Folder"), divider = i < grants.lastIndex) {
                    GlyphIcon(Glyph.Folder, Color(0xFF0A84FF), 16.dp)
                    Spacer(Modifier.width(8.dp))
                    PushButton("Open", { root?.let { desk.launch(AppIds.FINDER, it.key, newWindow = true) } })
                }
            }
            FormRow("Connect a Folder…", divider = false) {
                PushButton("Connect…", onConnect, Modifier.testTag("files-connect"), primary = true)
            }
        }
        FormSection(
            "Open a Single Document",
            footer = "The document is copied into Downloads and opened in the matching app (Notes, Photos, Music or Safari).",
        ) {
            FormRow("Choose a document from your device", divider = false) { PushButton("Open…", onOpenDoc) }
        }
        if (desk.recentItems.isNotEmpty()) {
            FormSection("Recent Items") {
                val recent = desk.recentItems.take(8)
                recent.forEachIndexed { i, key ->
                    val ref = desk.refFromKey(key)
                    FormRow(ref?.name ?: key, divider = i < recent.lastIndex) {
                        if (ref is FsRef.Local && ref.file.exists()) {
                            FileIcon(fs.localEntry(ref.file), 20.dp)
                            Spacer(Modifier.width(8.dp))
                            PushButton("Open", { desk.openEntry(fs.localEntry(ref.file)) })
                        }
                    }
                }
            }
        }
    }
}

/** A Finder-style list of one folder inside the desktop's storage. */
@Composable
private fun FolderPane(desk: DesktopController, dir: FsRef, onOpenDir: (FsRef) -> Unit) {
    val fs = desk.fs
    val c = Desk.colors
    val entries = remember(dir, desk.fsVersion) {
        runCatching { fs.list(dir) }.getOrDefault(emptyList())
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()) }
    Column(Modifier.fillMaxSize().testTag("files-app")) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                DeskText(dir.name, Desk.type.headline.copy(fontSize = 20.sp), maxLines = 1)
                DeskText(if (dir is FsRef.Local) "This Device" else "Connected Folder", Desk.type.caption, color = c.secondaryText, maxLines = 1)
            }
            DeskText("${entries.size} ${if (entries.size == 1) "item" else "items"}", Desk.type.caption, color = c.secondaryText, maxLines = 1)
        }
        HSeparator()
        if (entries.isEmpty()) {
            EmptyState(Glyph.Folder, "This Folder Is Empty", "Files you add appear here.", Modifier.align(Alignment.CenterHorizontally).padding(top = 56.dp))
        } else {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
                entries.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp))
                            .desktopGestures(key = e.ref.key, onTap = { if (e.isDirectory) onOpenDir(e.ref) else desk.openEntry(e) })
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FileIcon(e, 26.dp)
                        Spacer(Modifier.width(9.dp))
                        DeskText(e.name, Desk.type.body, maxLines = 1, modifier = Modifier.weight(1f))
                        if (!e.isDirectory) {
                            DeskText(
                                FileSystem.formatSize(e.size), Desk.type.caption.copy(textAlign = TextAlign.End),
                                color = c.secondaryText, modifier = Modifier.width(72.dp), maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        DeskText(
                            fmt.format(e.modified), Desk.type.caption.copy(textAlign = TextAlign.End),
                            color = c.secondaryText, modifier = Modifier.width(126.dp), maxLines = 1,
                        )
                    }
                    HSeparator(Modifier.padding(start = 43.dp))
                }
            }
            HSeparator()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                DeskText(
                    "${entries.size} items · ${FileSystem.formatSize(fs.freeSpace())} available",
                    Desk.type.caption.copy(fontWeight = FontWeight.Medium), color = c.secondaryText,
                )
            }
        }
    }
}
