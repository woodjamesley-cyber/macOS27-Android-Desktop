package io.github.goldengate.vm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
fun HomeScreen(
    runtime: QemuRuntime,
    store: VmStore,
    engineReady: Boolean,
    engineProgress: Float,
    engineError: String?,
    onNew: () -> Unit,
    onEdit: (VmConfig) -> Unit,
    onStart: (VmConfig) -> Unit,
) {
    var vms by remember { mutableStateOf(store.list()) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(Palette.Gold),
                contentAlignment = Alignment.Center,
            ) { GgText("VM", size = 16, color = Color(0xFF1A1204), bold = true) }
            Spacer(Modifier.width(12.dp))
            Column {
                GgText("Golden Gate VM", size = 24, bold = true)
                GgText("x86 / x86_64 virtual machines · QEMU engine", size = 12, color = Palette.Dim)
            }
        }
        Spacer(Modifier.height(16.dp))

        if (!engineReady) {
            CardBox(Modifier.fillMaxWidth(), color = Palette.CardHi) {
                Column {
                    GgText(if (engineError != null) "Emulator engine error" else "Preparing the emulator engine…", size = 15, bold = true, color = if (engineError != null) Palette.Danger else Palette.Text)
                    Spacer(Modifier.height(8.dp))
                    if (engineError != null) {
                        GgText(engineError, size = 13, color = Palette.Dim)
                    } else {
                        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF0C1428))) {
                            Box(Modifier.fillMaxWidth(engineProgress.coerceIn(0f, 1f)).height(8.dp).background(Palette.Gold))
                        }
                        Spacer(Modifier.height(6.dp))
                        GgText("${(engineProgress * 100).toInt()}% · unpacking QEMU (about 80 MB, one time only)", size = 12, color = Palette.Dim)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GgText("Virtual machines", size = 17, bold = true, color = Palette.Text)
            Spacer(Modifier.weight(1f))
            GgButton("+ New virtual machine", onNew, primary = true)
        }
        Spacer(Modifier.height(12.dp))

        if (vms.isEmpty()) {
            CardBox(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(4.dp)) {
                    GgText("No virtual machines yet", size = 16, bold = true)
                    Spacer(Modifier.height(6.dp))
                    GgText(
                        "Create a machine, choose any x86 or x86_64 OS file (Windows, Linux, BSD, DOS or GoldenGateDesktop-x86_64.iso) and press Start.",
                        size = 13, color = Palette.Dim,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                vms.forEach { vm ->
                    CardBox(Modifier.fillMaxWidth()) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    GgText(vm.name, size = 17, bold = true)
                                    Spacer(Modifier.height(2.dp))
                                    GgText(vm.summary(), size = 12, color = Palette.Dim)
                                }
                                val status = when {
                                    runtime.isReady() -> ""
                                    else -> ""
                                }
                                if (status.isNotEmpty()) GgText(status, size = 11, color = Palette.Gold)
                            }
                            Spacer(Modifier.height(10.dp))
                            if (confirmDelete == vm.id) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GgText("Delete this machine and its disk?", size = 13, color = Palette.Danger)
                                    Spacer(Modifier.weight(1f))
                                    GgButton("Delete", { store.delete(vm.id); vms = store.list(); confirmDelete = null }, danger = true, compact = true)
                                    GgButton("Cancel", { confirmDelete = null }, compact = true)
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GgButton("▶ Start", { onStart(vm) }, primary = true, enabled = engineReady)
                                    GgButton("Edit", { onEdit(vm) }, compact = true)
                                    Spacer(Modifier.weight(1f))
                                    GgButton("Delete", { confirmDelete = vm.id }, danger = true, compact = true)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        CardBox(Modifier.fillMaxWidth(), color = Color(0xFF101A33)) {
            Column {
                GgText("What this app can run", size = 14, bold = true, color = Palette.Gold)
                Spacer(Modifier.height(6.dp))
                GgText(
                    "• 64-bit and 32-bit x86 PC operating systems: Windows, Linux, BSD, DOS, and the GoldenGateDesktop ISO.\n" +
                        "• Boot from an ISO file, a disk image, or both. BIOS or UEFI firmware, IDE disk and CD-ROM, e1000 network.\n" +
                        "• The VM runs in software emulation (QEMU TCG), so it is slower than a real PC and uses the phone/tablet CPU.\n" +
                        "• ARM OS files (for example Raspberry Pi or Apple Silicon images) are not supported: the virtual PC is x86.\n" +
                        "• Files are kept in the app folder. Press Back or Stop in a running VM to end it; disks stay saved.\n" +
                        "• Emulator engine: QEMU (GPL-2.0, bundled from Termux packages). App code: MIT.",
                    size = 12, color = Palette.Dim,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
