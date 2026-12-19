package io.github.goldengate.vm

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    data object Home : Screen
    data class Edit(val config: VmConfig?) : Screen
    data class Run(val config: VmConfig) : Screen
}

class MainActivity : ComponentActivity() {
    private lateinit var runtime: QemuRuntime
    private lateinit var store: VmStore
    private val intentScreen = mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runtime = QemuRuntime(applicationContext)
        val mem = ActivityManager.MemoryInfo()
        (getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(mem)
        val totalRamMb = if (mem.totalMem > 0) mem.totalMem / (1024L * 1024L) else 4096L
        val defaults = VmDefaults.forDevice(totalRamMb, Runtime.getRuntime().availableProcessors())
        store = VmStore(filesDir, defaults)
        intentScreen.value = screenFromIntent(intent)
        setContent {
            GgVmApp(runtime, store, intentScreen) { intentScreen.value = null }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentScreen.value = screenFromIntent(intent)
    }

    /** Automation / shortcut extras: --es iso_path <file> [--es vm_name ..] [--ei ram_mb ..] [--ez auto_start false]. */
    private fun screenFromIntent(intent: Intent?): Screen? {
        if (intent == null) return null
        val hasIso = intent.hasExtra("iso_path")
        val hasName = intent.hasExtra("vm_name")
        val vmId = intent.getStringExtra("vm_id")
        if (!hasIso && !hasName && vmId == null) return null
        val prev = vmId?.let { store.load(it) }
        val id = vmId ?: prev?.id ?: ("auto-" + (intent.getStringExtra("vm_name") ?: "vm").lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "vm" })
        val name = if (hasName) intent.getStringExtra("vm_name")!! else prev?.name ?: "Virtual Machine"
        val iso = if (hasIso) intent.getStringExtra("iso_path") ?: "" else prev?.isoPath ?: ""
        var diskPath = prev?.diskPath ?: ""
        var diskGb = prev?.diskGb ?: 0
        if (intent.hasExtra("disk_gb")) {
            val gb = intent.getIntExtra("disk_gb", 0)
            if (gb > 0) {
                diskPath = File(store.dirFor(id), "disk.qcow2").absolutePath
                diskGb = gb
            } else {
                diskPath = ""
                diskGb = 0
            }
        }
        val d = store.defaults ?: VmDefaults(2048, 4)
        val cfg = VmConfig(
            id = id,
            name = name,
            isoPath = iso,
            diskPath = diskPath,
            diskGb = diskGb,
            ramMb = if (intent.hasExtra("ram_mb")) intent.getIntExtra("ram_mb", d.ramMb) else prev?.ramMb ?: d.ramMb,
            cpus = if (intent.hasExtra("cpus")) intent.getIntExtra("cpus", d.cpus) else prev?.cpus ?: d.cpus,
            machine = if (intent.hasExtra("machine")) intent.getStringExtra("machine") ?: "q35" else prev?.machine ?: "q35",
            firmware = if (intent.hasExtra("firmware")) intent.getStringExtra("firmware") ?: "bios" else prev?.firmware ?: "bios",
            network = if (intent.hasExtra("network")) intent.getBooleanExtra("network", true) else prev?.network ?: true,
            boot = if (intent.hasExtra("boot")) intent.getStringExtra("boot") ?: "auto" else prev?.boot ?: "auto",
            extraArgs = if (intent.hasExtra("extra_args")) intent.getStringExtra("extra_args") ?: "" else prev?.extraArgs ?: "",
            createdAt = prev?.createdAt ?: System.currentTimeMillis(),
        )
        store.save(cfg)
        return if (intent.getBooleanExtra("auto_start", true)) Screen.Run(cfg) else Screen.Edit(cfg)
    }
}

@Composable
fun GgVmApp(runtime: QemuRuntime, store: VmStore, intentScreen: MutableState<Screen?>, onIntentConsumed: () -> Unit) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var engineReady by remember { mutableStateOf(runtime.isReady()) }
    var engineProgress by remember { mutableFloatStateOf(if (engineReady) 1f else 0f) }
    var engineError by remember { mutableStateOf<String?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(Unit) {
        if (!runtime.isReady()) {
            val err = withContext(Dispatchers.IO) {
                runCatching {
                    runtime.ensureExtracted { p -> mainHandler.post { engineProgress = p } }
                }.exceptionOrNull()
            }
            engineReady = runtime.isReady()
            if (!engineReady) engineError = err?.message ?: "The emulator engine could not be unpacked"
        }
    }

    LaunchedEffect(intentScreen.value) {
        val s = intentScreen.value
        if (s != null) {
            screen = s
            onIntentConsumed()
        }
    }

    Box(Modifier.fillMaxSize().background(Palette.BgBrush)) {
        when (val s = screen) {
            is Screen.Home -> HomeScreen(
                runtime = runtime,
                store = store,
                engineReady = engineReady,
                engineProgress = engineProgress,
                engineError = engineError,
                onNew = { screen = Screen.Edit(null) },
                onEdit = { screen = Screen.Edit(it) },
                onStart = { screen = Screen.Run(it) },
            )
            is Screen.Edit -> key(s.config?.id ?: "new") {
                EditorScreen(
                    runtime = runtime,
                    store = store,
                    existing = s.config,
                    engineReady = engineReady,
                    onBack = { screen = Screen.Home },
                    onStart = { screen = Screen.Run(it) },
                )
            }
            is Screen.Run -> key(s.config.id) {
                VmScreen(
                    runtime = runtime,
                    config = s.config,
                    onBack = { screen = Screen.Home },
                )
            }
        }
    }
}
