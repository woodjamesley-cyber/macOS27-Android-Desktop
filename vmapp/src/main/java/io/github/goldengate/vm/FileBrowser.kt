package io.github.goldengate.vm

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.io.File

private fun looksLikeImage(name: String): Boolean {
    val n = name.lowercase()
    return listOf(".iso", ".img", ".qcow2", ".qcow", ".raw", ".vmdk", ".vdi", ".vhdx", ".ima", ".bin", ".dmg").any { n.endsWith(it) }
}

@Composable
fun FileBrowser(
    title: String,
    initialDir: File?,
    onPick: (File) -> Unit,
    onCopyFromDevice: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val storage = Environment.getExternalStorageDirectory()
    var current by remember { mutableStateOf(initialDir ?: storage) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var permTick by remember { mutableIntStateOf(0) }
    var granted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 23 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        permTick++
    }
    LaunchedEffect(Unit) {
        if (!granted && Build.VERSION.SDK_INT >= 23) permLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    LaunchedEffect(current, granted, permTick) {
        error = null
        entries = runCatching {
            val list = (current.listFiles() ?: emptyArray()).filter { !it.name.startsWith(".") }
            list.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        }.getOrElse {
            error = "Cannot read ${current.absolutePath}: ${it.message ?: "permission denied"}"
            emptyList()
        }
    }
    val roots = listOf(
        "Storage" to storage,
        "Downloads" to File(storage, "Download"),
        "App files" to context.filesDir,
        "System tmp" to File("/data/local/tmp"),
    )
    Box(Modifier.fillMaxSize().background(Palette.Bg0).clickable(enabled = false) {}) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    GgText(title, size = 20, bold = true)
                    GgText(current.absolutePath, size = 12, color = Palette.Dim)
                }
                Spacer(Modifier.width(10.dp))
                GgButton("Close", onClose, compact = true)
            }
            Spacer(Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                roots.forEach { (label, dir) ->
                    Chip(label, current == dir || current.absolutePath.startsWith(dir.absolutePath + "/"), { current = dir })
                }
            }
            Spacer(Modifier.padding(top = 8.dp))
            if (current.parentFile != null && current != storage) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GgButton("↑ Up", { current = current.parentFile ?: current }, compact = true)
                    if (!granted) GgText("Storage permission not granted", size = 12, color = Palette.Danger)
                }
                Spacer(Modifier.padding(top = 6.dp))
            }
            val err = error
            if (err != null) {
                CardBox(Modifier.fillMaxWidth(), color = Color(0xFF3A1A22)) { GgText(err, size = 13, color = Color(0xFFFFC2C2)) }
                Spacer(Modifier.padding(top = 8.dp))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(entries) { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Palette.Card, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .clickable {
                                if (f.isDirectory) current = f else onPick(f)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GgText(if (f.isDirectory) "📁" else if (looksLikeImage(f.name)) "💿" else "📄", size = 18)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            GgText(f.name, size = 15, bold = f.isDirectory || looksLikeImage(f.name))
                            if (!f.isDirectory) GgText(formatSize(f.length()), size = 12, color = Palette.Dim)
                        }
                        if (f.isDirectory) GgText("›", size = 20, color = Palette.Dim) else GgText("Select", size = 12, color = Palette.Gold, bold = true)
                    }
                }
            }
            Spacer(Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GgButton("Copy from device…", onCopyFromDevice, compact = true)
                GgText("Free: ${formatSize(current.usableSpace.coerceAtLeast(0))}", size = 12, color = Palette.Dim)
            }
        }
    }
}
