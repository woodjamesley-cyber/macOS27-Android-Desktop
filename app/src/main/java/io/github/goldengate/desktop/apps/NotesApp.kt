package io.github.goldengate.desktop.apps

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.goldengate.desktop.core.AppIds
import io.github.goldengate.desktop.core.DeskWindow
import io.github.goldengate.desktop.core.Shortcut
import io.github.goldengate.desktop.core.entries
import io.github.goldengate.desktop.core.menu
import io.github.goldengate.desktop.fs.FsRef
import io.github.goldengate.desktop.glass.Desk
import io.github.goldengate.desktop.shell.WindowScaffold
import io.github.goldengate.desktop.ui.DeskText
import io.github.goldengate.desktop.ui.DeskTextField
import io.github.goldengate.desktop.ui.EmptyState
import io.github.goldengate.desktop.ui.Glyph
import io.github.goldengate.desktop.ui.GlyphIcon
import io.github.goldengate.desktop.ui.LocalDesktop
import io.github.goldengate.desktop.ui.SidebarHeader
import io.github.goldengate.desktop.ui.SidebarItem
import io.github.goldengate.desktop.ui.ToolbarButton
import io.github.goldengate.desktop.ui.desktopGestures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val NotesYellow = Color(0xFFFFC83D)

@Composable
fun NotesApp(win: DeskWindow) {
    val desk = LocalDesktop.current
    val fs = desk.fs
    val c = Desk.colors
    val arg = rememberWindowArgument(win)
    val notesDir = remember { File(fs.documents, "Notes").apply { mkdirs() } }
    var current by remember { mutableStateOf<FsRef?>(null) }
    var text by remember { mutableStateOf("") }
    var loadedText by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var fontSize by remember { mutableStateOf(15f) }
    var error by remember { mutableStateOf<String?>(null) }
    // Narrow windows show the note list and the editor one at a time, like Notes on a small Mac display.
    var showList by remember { mutableStateOf(false) }
    val narrow = win.w < 520f

    val notes = remember(desk.fsVersion, search) {
        (notesDir.listFiles() ?: emptyArray()).filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in setOf("txt", "md") }
            .filter { search.isBlank() || it.name.contains(search, true) || runCatching { it.readText().contains(search, true) }.getOrDefault(false) }
            .sortedByDescending { it.lastModified() }
    }

    suspend fun load(ref: FsRef) {
        current = ref
        val t = withContext(Dispatchers.IO) { runCatching { fs.readText(ref) } }
        t.onSuccess { text = it; loadedText = it; error = null }.onFailure { error = it.message ?: "Couldn't open this file."; text = ""; loadedText = "" }
        win.title = ref.name.substringBeforeLast('.')
    }
    fun save() {
        val ref = current ?: return
        if (text == loadedText) return
        runCatching { fs.writeText(ref, text) }.onSuccess { loadedText = text; win.documentEdited = false; desk.refreshFs() }.onFailure { desk.error("Couldn't save: ${it.message}") }
    }
    fun newNote() {
        save()
        val f = fs.uniqueFile(notesDir, "New Note.txt")
        f.writeText("")
        current = FsRef.Local(f); text = ""; loadedText = ""; win.title = f.nameWithoutExtension
        showList = false
        desk.refreshFs()
    }
    fun trashCurrent() {
        current?.let { desk.trash(listOf(it)) }
        current = null; text = ""; loadedText = ""
        showList = true
    }

    LaunchedEffect(arg) {
        val ref = arg?.let { desk.refFromKey(it) }
        if (ref != null) { load(ref); showList = false } else if (current == null) notes.firstOrNull()?.let { load(FsRef.Local(it)) }
        if (current == null) win.title = "Notes"
    }
    // Autosave after a short pause, and rename local notes after their first line.
    LaunchedEffect(text) {
        win.documentEdited = text != loadedText
        if (text == loadedText) return@LaunchedEffect
        delay(800)
        save()
        val ref = current
        if (ref is FsRef.Local && ref.file.parentFile == notesDir) {
            val first = text.lineSequence().firstOrNull()?.trim()?.take(40)?.replace(Regex("[/\\\\:*?\"<>|]"), "")?.trim().orEmpty()
            if (first.isNotEmpty() && first != ref.file.nameWithoutExtension) {
                val target = fs.uniqueFile(notesDir, "$first.${ref.file.extension}")
                if (ref.file.renameTo(target)) { current = FsRef.Local(target); win.title = target.nameWithoutExtension; desk.refreshFs() }
            }
        }
    }

    WindowMenus(win, listOf(
        menu("File") {
            item("New Note", Shortcut(Key.N)) { newNote() }
            item("Save", Shortcut(Key.S), enabled = current != null) { save() }
            separator()
            item("Show in Finder", enabled = current is FsRef.Local) { (current as? FsRef.Local)?.file?.parentFile?.let { desk.launch(AppIds.FINDER, "file:" + it.absolutePath, newWindow = true) } }
            item("Move to Trash", enabled = current != null) { trashCurrent() }
        },
        menu("Format") {
            item("Bigger", Shortcut(Key.Equals, keyLabel = "+")) { fontSize = (fontSize + 1).coerceAtMost(30f) }
            item("Smaller", Shortcut(Key.Minus)) { fontSize = (fontSize - 1).coerceAtLeast(10f) }
            separator()
            item("Insert Checklist Item", Shortcut(Key.L, shift = true)) { text += (if (text.isEmpty() || text.endsWith("\n")) "" else "\n") + "☐ " }
            item("Insert Date") { text += SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(System.currentTimeMillis()) }
        },
    ))

    var pendingLoad by remember { mutableStateOf<FsRef?>(null) }
    LaunchedEffect(pendingLoad) { pendingLoad?.let { save(); load(it); pendingLoad = null } }

    WindowScaffold(
        title = current?.name?.substringBeforeLast('.') ?: "Notes",
        sidebarWidth = 190.dp,
        sidebar = { NotesSidebar(notes.size) },
        toolbar = {
            if (narrow) ToolbarButton(Glyph.ListView, { showList = !showList }, active = showList, description = "Notes List")
            ToolbarButton(Glyph.Pencil, { newNote() }, Modifier.testTag("notes-new"), description = "New Note")
            ToolbarButton(Glyph.Check, { text += (if (text.isEmpty() || text.endsWith("\n")) "" else "\n") + "☐ " }, description = "Checklist")
            ToolbarButton(Glyph.Trash, { trashCurrent() }, enabled = current != null, description = "Delete")
        },
    ) {
        val selectNote: (File) -> Unit = { f -> pendingLoad = FsRef.Local(f); showList = false }
        val listPane: @Composable (Modifier) -> Unit = { m ->
            NoteListPane(
                modifier = m, notes = notes, current = current, search = search, onSearch = { search = it },
                onSelect = selectNote,
                onSecondary = { f, at ->
                    desk.showContextMenu(at, entries {
                        item("Open in New Window") { desk.launch(AppIds.NOTES, "file:" + f.absolutePath, newWindow = true) }
                        item("Move to Trash", destructive = true) {
                            desk.trash(listOf(FsRef.Local(f)))
                            if ((current as? FsRef.Local)?.file == f) { current = null; text = ""; loadedText = "" }
                        }
                    })
                },
            )
        }
        val dateLabel = SimpleDateFormat("d MMMM yyyy 'at' HH:mm", Locale.getDefault())
            .format((current as? FsRef.Local)?.file?.lastModified() ?: System.currentTimeMillis())
        val editorPane: @Composable (Modifier) -> Unit = { m ->
            NoteEditorPane(m, current, error, text, { text = it.replace("\n- [ ] ", "\n☐ ") }, fontSize, dateLabel)
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 470.dp
            when {
                wide -> Row(Modifier.fillMaxSize()) {
                    listPane(Modifier.width(238.dp).fillMaxHeight())
                    Box(Modifier.width(0.5.dp).fillMaxHeight().background(c.separator))
                    editorPane(Modifier.weight(1f).fillMaxHeight())
                }
                showList || current == null -> listPane(Modifier.fillMaxSize())
                else -> editorPane(Modifier.fillMaxSize())
            }
        }
    }
}

/** macOS Notes folder sidebar: an iCloud section with the default Notes folder. */
@Composable
private fun NotesSidebar(count: Int) {
    val c = Desk.colors
    Column(Modifier.fillMaxSize().padding(top = 2.dp)) {
        SidebarHeader("iCloud")
        SidebarItem(
            "Notes", Glyph.Folder, NotesYellow, selected = true, onClick = {}, filledIcon = true,
            badge = count.toString(), modifier = Modifier.testTag("notes-folder"),
        )
        SidebarHeader("Folders")
        DeskText(
            "One folder on this device. New notes are saved in Documents ▸ Notes.",
            Desk.type.caption, color = c.tertiaryText, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
        Spacer(Modifier.weight(1f))
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.Lock, c.tertiaryText, 11.dp)
            Spacer(Modifier.width(5.dp))
            DeskText("Stored only on this device", Desk.type.small, color = c.tertiaryText)
        }
    }
}

/** The middle column: search field, "Notes" heading, and notes grouped by date like macOS Notes. */
@Composable
private fun NoteListPane(
    modifier: Modifier,
    notes: List<File>,
    current: FsRef?,
    search: String,
    onSearch: (String) -> Unit,
    onSelect: (File) -> Unit,
    onSecondary: (File, Offset) -> Unit,
) {
    val c = Desk.colors
    val listBg = if (c.dark) Color(0xFF232325) else Color(0xFFF6F6F8)
    val midnight = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val dayMs = 86_400_000L
    fun groupOf(t: Long): String = when {
        t >= midnight -> "Today"
        t >= midnight - dayMs -> "Yesterday"
        t >= midnight - 7 * dayMs -> "Previous 7 Days"
        t >= midnight - 30 * dayMs -> "Previous 30 Days"
        else -> "Older"
    }
    val currentFile = (current as? FsRef.Local)?.file

    Column(modifier.background(listBg)) {
        DeskTextField(
            search, onSearch, Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 2.dp),
            placeholder = "Search", glyph = Glyph.Search, rounded = 7.dp,
        )
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            DeskText("Notes", Desk.type.headline.copy(fontSize = 19.sp), modifier = Modifier.weight(1f))
            DeskText("${notes.size} ${if (notes.size == 1) "note" else "notes"}", Desk.type.caption, color = c.tertiaryText)
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.separator))
        if (notes.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                DeskText(if (search.isBlank()) "No Notes" else "No Results", Desk.type.bodyStrong, color = c.secondaryText)
                if (search.isBlank()) {
                    DeskText("Tap the compose button to write one.", Desk.type.caption, color = c.tertiaryText, modifier = Modifier.padding(top = 4.dp))
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp).padding(bottom = 12.dp)) {
                var lastGroup = ""
                notes.forEach { f ->
                    val group = groupOf(f.lastModified())
                    if (group != lastGroup) {
                        DeskText(
                            group, Desk.type.small.copy(fontWeight = FontWeight.SemiBold), color = c.tertiaryText,
                            modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
                        )
                        lastGroup = group
                    }
                    val preview = remember(f, f.lastModified()) {
                        runCatching { f.readText().lineSequence().drop(1).firstOrNull { it.isNotBlank() } ?: "No additional text" }.getOrDefault("")
                    }
                    NoteRow(
                        f = f, selected = currentFile == f, isToday = f.lastModified() >= midnight, preview = preview,
                        onTap = { onSelect(f) }, onSecondary = { at -> onSecondary(f, at) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteRow(f: File, selected: Boolean, isToday: Boolean, preview: String, onTap: () -> Unit, onSecondary: (Offset) -> Unit) {
    val c = Desk.colors
    val shape = RoundedCornerShape(8.dp)
    val selBg = if (c.dark) NotesYellow.copy(alpha = 0.26f) else NotesYellow.copy(alpha = 0.40f)
    val time = SimpleDateFormat(if (isToday) "h:mm a" else "d/M/yy", Locale.getDefault()).format(f.lastModified())
    Column(
        Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(shape)
            .background(if (selected) selBg else Color.Transparent)
            .desktopGestures(key = f.absolutePath, onTap = onTap, onSecondary = onSecondary)
            .padding(horizontal = 10.dp, vertical = 8.dp).testTag("note-${f.nameWithoutExtension}"),
    ) {
        DeskText(f.nameWithoutExtension, Desk.type.bodyStrong.copy(fontSize = 13.sp), maxLines = 1)
        DeskText(time, Desk.type.small, color = c.secondaryText, modifier = Modifier.padding(top = 1.dp))
        if (preview.isNotBlank()) {
            DeskText(preview, Desk.type.small, color = c.secondaryText, maxLines = 1, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

/** The right column: warm paper, centred date line, editable body and a word count. */
@Composable
private fun NoteEditorPane(
    modifier: Modifier,
    ref: FsRef?,
    error: String?,
    text: String,
    onText: (String) -> Unit,
    fontSize: Float,
    dateLabel: String,
) {
    val c = Desk.colors
    val paper = if (c.dark) Color(0xFF211F1C) else Color(0xFFFFFEF8)
    Box(modifier.background(paper)) {
        when {
            error != null -> EmptyState(Glyph.Doc, "Can't open note", error, Modifier.align(Alignment.Center))
            ref == null -> EmptyState(Glyph.Note, "No note selected", "Create a note with the pencil button or ⌘N.", Modifier.align(Alignment.Center))
            else -> {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 16.dp)) {
                    DeskText(
                        dateLabel, Desk.type.small.copy(textAlign = TextAlign.Center), color = c.tertiaryText,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    )
                    BasicTextField(
                        text, onText,
                        Modifier.fillMaxWidth().testTag("notes-editor"),
                        textStyle = Desk.type.body.copy(color = c.text, fontSize = fontSize.sp, lineHeight = (fontSize * 1.5f).sp),
                        cursorBrush = SolidColor(c.tertiaryText),
                    )
                }
                DeskText(
                    "${text.split(Regex("\\s+")).count { it.isNotEmpty() }} words", Desk.type.small, color = c.tertiaryText,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                )
            }
        }
    }
}
