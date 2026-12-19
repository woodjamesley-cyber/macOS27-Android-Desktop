package io.github.goldengate.vm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun copyUriToAppFiles(context: Context, uri: Uri): String {
    var name = "image.img"
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.let { name = it }
            }
        }
    }
    name = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "image.img" }
    val dir = File(context.filesDir, "images").apply { mkdirs() }
    var target = File(dir, name)
    var n = 1
    while (target.exists()) {
        target = File(dir, "${n}_$name")
        n++
    }
    val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot open the selected file")
    input.use { ins -> target.outputStream().use { outs -> ins.copyTo(outs, 1 shl 16) } }
    return target.absolutePath
}

@Composable
fun EditorScreen(
    runtime: QemuRuntime,
    store: VmStore,
    existing: VmConfig?,
    engineReady: Boolean,
    onBack: () -> Unit,
    onStart: (VmConfig) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(existing?.name ?: "New Virtual Machine") }
    var isoPath by remember { mutableStateOf(existing?.isoPath ?: "") }
    var diskMode by remember {
        mutableStateOf(
            when {
                existing == null -> 0
                existing.diskGb > 0 -> 1
                existing.diskPath.isNotBlank() -> 2
                else -> 0
            }
        )
    }
    var diskGb by remember { mutableStateOf(if (existing != null && existing.diskGb > 0) existing.diskGb else 8) }
    var existingDisk by remember { mutableStateOf(if (existing != null && existing.diskGb <= 0) existing.diskPath else "") }
    val deviceDefaults = store.defaults ?: VmDefaults(2048, 4)
    var ramMb by remember { mutableStateOf(existing?.ramMb ?: deviceDefaults.ramMb) }
    var cpus by remember { mutableStateOf(existing?.cpus ?: deviceDefaults.cpus) }
    var machine by remember { mutableStateOf(existing?.machine ?: "q35") }
    var firmware by remember { mutableStateOf(existing?.firmware ?: "bios") }
    var network by remember { mutableStateOf(existing?.network ?: true) }
    var boot by remember { mutableStateOf(existing?.boot ?: "auto") }
    var extraArgs by remember { mutableStateOf(existing?.extraArgs ?: "") }
    var browserTarget by remember { mutableStateOf(0) } // 0 none, 1 iso, 2 disk
    var copyTarget by remember { mutableStateOf(1) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val copyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            note = "Copying the file into the app folder…"
            scope.launch {
                val res = withContext(Dispatchers.IO) { runCatching { copyUriToAppFiles(context, uri) } }
                busy = false
                res.onSuccess { p ->
                    note = "Copied to ${File(p).name}"
                    if (copyTarget == 2) { existingDisk = p; diskMode = 2 } else isoPath = p
                }.onFailure { note = "Copy failed: ${it.message}" }
            }
        }
    }

    fun buildConfig(): VmConfig {
        val id = existing?.id ?: VmConfig.newId()
        val dir = store.dirFor(id)
        val diskPathFinal = when (diskMode) {
            0 -> ""
            1 -> File(dir, "disk.qcow2").absolutePath
            else -> existingDisk
        }
        return VmConfig(
            id = id,
            name = name.trim().ifEmpty { "Virtual Machine" },
            isoPath = isoPath.trim(),
            diskPath = diskPathFinal,
            diskGb = if (diskMode == 1) diskGb else 0,
            ramMb = ramMb,
            cpus = cpus,
            machine = machine,
            firmware = firmware,
            network = network,
            boot = boot,
            extraArgs = extraArgs.trim(),
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
        )
    }

    fun save(start: Boolean) {
        val cfg = buildConfig()
        store.save(cfg)
        if (start) onStart(cfg) else onBack()
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GgButton("← Back", onBack, compact = true)
                Spacer(Modifier.width(12.dp))
                GgText(if (existing == null) "New virtual machine" else "Edit virtual machine", size = 20, bold = true)
            }
            Spacer(Modifier.height(14.dp))

            CardBox(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label("Name")
                    GgInput(name, { name = it }, Modifier.fillMaxWidth(), placeholder = "Virtual machine name")

                    Label("OS file — CD-ROM / ISO or bootable image (optional if a disk has an OS)")
                    GgText(if (isoPath.isBlank()) "No file selected" else isoPath, size = 13, color = if (isoPath.isBlank()) Palette.Dim else Palette.Text)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GgButton("Browse files", { browserTarget = 1 }, compact = true)
                        GgButton("Copy from device…", { copyTarget = 1; copyLauncher.launch(arrayOf("*/*")) }, compact = true)
                        if (isoPath.isNotBlank()) GgButton("Clear", { isoPath = "" }, compact = true)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            CardBox(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label("Hard disk")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("No disk (live)", diskMode == 0, { diskMode = 0 })
                        Chip("New disk (qcow2)", diskMode == 1, { diskMode = 1 })
                        Chip("Use existing image", diskMode == 2, { diskMode = 2 })
                    }
                    when (diskMode) {
                        1 -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                GgText("Size", size = 14, color = Palette.Dim)
                                Stepper(
                                    value = "$diskGb GB",
                                    onDec = { diskGb = (diskGb - 1).coerceAtLeast(1) },
                                    onInc = { diskGb = (diskGb + 1).coerceAtMost(64) },
                                    canDec = diskGb > 1,
                                    canInc = diskGb < 64,
                                )
                            }
                            GgText("The disk grows as data is written. Windows needs 32 GB or more; Linux 8–16 GB is enough.", size = 12, color = Palette.Dim)
                        }
                        2 -> {
                            GgText(if (existingDisk.isBlank()) "No disk image selected" else existingDisk, size = 13, color = if (existingDisk.isBlank()) Palette.Dim else Palette.Text)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GgButton("Browse disk image", { browserTarget = 2 }, compact = true)
                                GgButton("Copy from device…", { copyTarget = 2; copyLauncher.launch(arrayOf("*/*")) }, compact = true)
                            }
                        }
                        else -> GgText("Runs from the ISO/CD only. Changes are lost when the VM stops.", size = 12, color = Palette.Dim)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            CardBox(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Label("Hardware")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GgText("Memory", size = 14, color = Palette.Dim, modifier = Modifier.width(86.dp))
                        Stepper(
                            value = "$ramMb MB",
                            onDec = { ramMb = (ramMb - 256).coerceAtLeast(256) },
                            onInc = { ramMb = (ramMb + 256).coerceAtMost(4096) },
                            canDec = ramMb > 256,
                            canInc = ramMb < 4096,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GgText("CPUs", size = 14, color = Palette.Dim, modifier = Modifier.width(86.dp))
                        Stepper(
                            value = "$cpus",
                            onDec = { cpus = (cpus - 1).coerceAtLeast(1) },
                            onInc = { cpus = (cpus + 1).coerceAtMost(8) },
                            canDec = cpus > 1,
                            canInc = cpus < 8,
                        )
                    }
                    GgText("Memory above 2048 MB needs a device with enough free RAM. For desktop systems use 2048 MB and 4 CPUs if possible: software emulation is slow and the first start can take several minutes.", size = 12, color = Palette.Dim)

                    Label("Machine")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("q35 (modern PC)", machine == "q35", { machine = "q35" })
                        Chip("pc (i440fx, best for old OS)", machine == "pc", { machine = "pc" })
                    }
                    Label("Firmware")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("BIOS (SeaBIOS)", firmware == "bios", { firmware = "bios" })
                        Chip("UEFI (EDK2) — Windows 11, modern Linux", firmware == "uefi", { firmware = "uefi" })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GgText("Network", size = 14, color = Palette.Dim, modifier = Modifier.width(86.dp))
                        Chip("On (user-mode NAT, e1000)", network, { network = !network })
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GgText("Boot", size = 14, color = Palette.Dim)
                        Chip("Auto", boot == "auto", { boot = "auto" })
                        Chip("CD-ROM first", boot == "cd", { boot = "cd" })
                        Chip("Hard disk first", boot == "disk", { boot = "disk" })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            CardBox(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Extra QEMU arguments (advanced, optional)")
                    GgInput(extraArgs, { extraArgs = it }, Modifier.fillMaxWidth(), placeholder = "for example: -smp 4 -device intel-hda")
                    GgText("Added to the QEMU command line. The display, firmware and disk options above are set for you.", size = 12, color = Palette.Dim)
                }
            }
            Spacer(Modifier.height(14.dp))

            val n = note
            if (n != null) {
                CardBox(Modifier.fillMaxWidth(), color = Palette.CardHi) { GgText(n, size = 13, color = Palette.Teal) }
                Spacer(Modifier.height(10.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                GgButton("Save", { save(false) }, modifier = Modifier.weight(1f), enabled = !busy)
                GgButton("Save & Start ▶", { save(true) }, modifier = Modifier.weight(1f), primary = true, enabled = !busy && engineReady)
            }
            if (!engineReady) {
                Spacer(Modifier.height(6.dp))
                GgText("The emulator engine is still being unpacked. Wait for it to finish before starting a VM.", size = 12, color = Palette.Dim)
            }
            Spacer(Modifier.height(20.dp))
        }

        if (browserTarget != 0) {
            FileBrowser(
                title = if (browserTarget == 2) "Choose a disk image" else "Choose an OS file (ISO or image)",
                initialDir = null,
                onPick = { f ->
                    if (browserTarget == 2) { existingDisk = f.absolutePath; diskMode = 2 } else isoPath = f.absolutePath
                    browserTarget = 0
                },
                onCopyFromDevice = { copyTarget = browserTarget; browserTarget = 0; copyLauncher.launch(arrayOf("*/*")) },
                onClose = { browserTarget = 0 },
            )
        }
    }
}
