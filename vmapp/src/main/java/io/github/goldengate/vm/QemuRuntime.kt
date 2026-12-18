package io.github.goldengate.vm

import android.content.Context
import android.os.Build
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * QEMU runtime stored in the app's private folder.
 *
 * The APK bundles two engines: `qemu-runtime-x86_64.zip` (for x86_64 devices and emulators)
 * and `qemu-runtime-arm64.zip` (for 64-bit ARM phones and tablets). The one that matches the
 * device CPU is unpacked into `files/qemu-<abi>/` on first start.
 */
class QemuRuntime(
    private val context: Context,
    abis: List<String> = Build.SUPPORTED_ABIS.toList(),
) {
    val filesDir: File = context.filesDir
    val deviceAbis: List<String> = abis
    /** "x86_64", "arm64", or null when this device has no supported 64-bit CPU. */
    val abi: String? = selectAbi(abis)
    val runtimeAsset: String? = abi?.let { "qemu-runtime-$it.zip" }
    val qemuDir: File = File(filesDir, "qemu-${abi ?: "unsupported"}")
    val binDir: File = File(qemuDir, "bin")
    val libDir: File = File(qemuDir, "lib")
    val shareDir: File = File(qemuDir, "share/qemu")
    val systemBinary: File = File(binDir, "qemu-system-x86_64")
    val imgBinary: File = File(binDir, "qemu-img")
    private val marker: File = File(qemuDir, ".ready")

    fun unsupportedMessage(): String =
        "GoldenGateVM needs a 64-bit ARM (arm64-v8a) or x86_64 device. This device reports: " +
            deviceAbis.joinToString(", ").ifEmpty { "unknown" } + "."

    fun isReady(): Boolean = abi != null && marker.isFile &&
        elfAbi(systemBinary) == abi && elfAbi(imgBinary) == abi

    /** Unpack the bundled QEMU runtime for this device (about 80 MB) and make the binaries executable. */
    @Synchronized
    fun ensureExtracted(onProgress: (Float) -> Unit = {}) {
        val abi = abi ?: throw IllegalStateException(unsupportedMessage())
        if (isReady()) {
            onProgress(1f)
            return
        }
        removeOldRuntimes(abi)
        if (qemuDir.exists()) qemuDir.deleteRecursively()
        qemuDir.mkdirs()
        val asset = runtimeAsset!!
        val total = runCatching { context.assets.openFd(asset).length }.getOrDefault(0L)
        var read = 0L
        val counter = object : FilterInputStream(BufferedInputStream(context.assets.open(asset), 1 shl 16)) {
            override fun read(): Int {
                val r = super.read()
                if (r >= 0) read++
                return r
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val r = super.read(b, off, len)
                if (r > 0) read += r
                return r
            }
        }
        counter.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val out = File(qemuDir, entry.name)
                    if (entry.name.contains("..") ||
                        !out.canonicalPath.startsWith(qemuDir.canonicalPath + File.separator)
                    ) {
                        throw IllegalStateException("Invalid entry in the emulator engine: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it, 1 shl 16) }
                        if (entry.name.startsWith("bin/") || entry.name.startsWith("lib/")) {
                            out.setExecutable(true, false)
                        }
                    }
                    if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 0.99f))
                    entry = zip.nextEntry
                }
            }
        }
        if (!systemBinary.isFile || !imgBinary.isFile) {
            throw IllegalStateException("The emulator engine could not be unpacked")
        }
        if (elfAbi(systemBinary) != abi || elfAbi(imgBinary) != abi) {
            qemuDir.deleteRecursively()
            throw IllegalStateException("The bundled emulator engine does not match this device CPU ($abi).")
        }
        marker.writeText(abi)
        onProgress(1f)
    }

    /** Remove engines unpacked by older app versions or for another CPU type. */
    private fun removeOldRuntimes(keepAbi: String) {
        for (name in listOf("qemu", "qemu-x86_64", "qemu-arm64", "qemu-unsupported")) {
            if (name == "qemu-$keepAbi") continue
            val dir = File(filesDir, name)
            if (dir.exists()) runCatching { dir.deleteRecursively() }
        }
    }

    /** Run qemu-img with the given arguments. */
    fun qemuImg(vararg args: String): String {
        if (abi == null) throw IllegalStateException(unsupportedMessage())
        val cmd = ArrayList<String>()
        cmd += imgBinary.absolutePath
        cmd += args
        val pb = ProcessBuilder(cmd).directory(qemuDir).redirectErrorStream(true)
        pb.environment()["HOME"] = filesDir.absolutePath
        val p = pb.start()
        val text = p.inputStream.bufferedReader().use { it.readText() }
        if (!p.waitFor(120, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            throw IllegalStateException("qemu-img timed out")
        }
        if (p.exitValue() != 0) throw IllegalStateException("qemu-img failed: ${text.trim().takeLast(400)}")
        return text
    }

    /** Create the virtual disk for this VM if it does not exist yet. Returns the disk path or "". */
    fun ensureDisk(cfg: VmConfig, vmDir: File): String {
        if (cfg.diskPath.isBlank()) return ""
        val disk = File(cfg.diskPath)
        if (disk.isFile) return disk.absolutePath
        if (cfg.diskGb <= 0) return ""
        disk.parentFile?.mkdirs()
        qemuImg("create", "-f", "qcow2", disk.absolutePath, "${cfg.diskGb}G")
        return disk.absolutePath
    }

    private fun freeDisplay(): Int {
        for (n in 10..90) {
            try {
                ServerSocket(5900 + n).use { }
                return n
            } catch (_: Exception) {
            }
        }
        return 10
    }

    fun buildArgs(cfg: VmConfig, vmDir: File, diskPath: String, vncDisplay: Int): List<String> {
        val args = ArrayList<String>()
        args += systemBinary.absolutePath
        args += listOf("-L", shareDir.absolutePath)
        args += listOf("-machine", if (cfg.machine == "pc") "pc" else "q35")
        args += listOf("-m", cfg.ramMb.coerceIn(128, 8192).toString())
        args += listOf("-smp", cfg.cpus.coerceIn(1, 8).toString())
        args += listOf("-accel", "tcg,thread=multi")
        args += listOf("-cpu", "max")
        args += listOf("-vga", "std")
        args += listOf("-display", "vnc=127.0.0.1:$vncDisplay")
        // USB 2.0 tablet + keyboard (EHCI is supported by Windows 7+, Linux and Android).
        args += listOf(
            "-device", "usb-ehci,id=ehci",
            "-device", "usb-tablet,bus=ehci.0",
            "-device", "usb-kbd,bus=ehci.0",
        )
        args += listOf("-rtc", "base=localtime")

        val iso = cfg.isoPath.takeIf { it.isNotBlank() && File(it).isFile }
        val hasDisk = diskPath.isNotBlank() && File(diskPath).isFile
        val order = when (cfg.boot) {
            "cd" -> "d"
            "disk" -> "c"
            else -> if (iso != null && hasDisk) "dc" else if (iso != null) "d" else "c"
        }
        args += listOf("-boot", "order=$order")
        if (iso != null) args += listOf("-cdrom", iso)
        if (hasDisk) {
            val fmt = diskFormat(diskPath)
            args += listOf("-drive", "file=$diskPath,format=$fmt,if=ide,index=0,media=disk,cache=writeback")
        }
        if (cfg.network) {
            args += listOf("-netdev", "user,id=n1", "-device", "e1000,netdev=n1")
        } else {
            args += listOf("-nic", "none")
        }
        if (cfg.firmware == "uefi") {
            val vars = File(vmDir, "efivars.fd")
            if (!vars.isFile) File(shareDir, "edk2-x86_64-vars.fd").copyTo(vars)
            args += listOf(
                "-drive", "if=pflash,format=raw,readonly=on,file=${File(shareDir, "edk2-x86_64-code.fd").absolutePath}",
                "-drive", "if=pflash,format=raw,file=${vars.absolutePath}",
            )
        }
        args += listOf("-serial", "file:${File(vmDir, "console.log").absolutePath}")
        args += listOf("-D", File(vmDir, "qemu.log").absolutePath)
        args += splitArgs(cfg.extraArgs)
        return args
    }

    fun startVm(cfg: VmConfig, vmDir: File, diskPath: String): RunningVm {
        if (abi == null) throw IllegalStateException(unsupportedMessage())
        val display = freeDisplay()
        val args = buildArgs(cfg, vmDir, diskPath, display)
        val errLog = File(vmDir, "qemu-stderr.log")
        val pb = ProcessBuilder(args)
        pb.directory(qemuDir)
        pb.redirectErrorStream(true)
        pb.redirectOutput(ProcessBuilder.Redirect.to(errLog))
        pb.environment()["HOME"] = vmDir.absolutePath
        pb.environment()["TMPDIR"] = vmDir.absolutePath
        val p = pb.start()
        return RunningVm(cfg, vmDir, display, 5900 + display, p, errLog)
    }

    companion object {
        /** Pick the runtime that matches the device CPU. `abis` is in preference order. */
        fun selectAbi(abis: List<String>): String? {
            for (a in abis) {
                when (a) {
                    "x86_64" -> return "x86_64"
                    "arm64-v8a" -> return "arm64"
                }
            }
            return null
        }

        /** Read the ABI token ("x86_64" or "arm64") from a 64-bit ELF file header, or null. */
        fun elfAbi(file: File): String? = runCatching {
            if (!file.isFile) return null
            val h = ByteArray(20)
            val n = file.inputStream().use { it.read(h) }
            if (n < 20) null else elfAbiOf(h)
        }.getOrNull()

        fun elfAbiOf(h: ByteArray): String? {
            if (h.size < 20) return null
            if (h[0] != 0x7f.toByte() || h[1] != 'E'.code.toByte() ||
                h[2] != 'L'.code.toByte() || h[3] != 'F'.code.toByte()
            ) return null
            if (h[4].toInt() != 2) return null // ELFCLASS64
            val data = h[5].toInt() and 0xff
            val machine = when (data) {
                1 -> (h[18].toInt() and 0xff) or ((h[19].toInt() and 0xff) shl 8)
                2 -> ((h[18].toInt() and 0xff) shl 8) or (h[19].toInt() and 0xff)
                else -> return null
            }
            return when (machine) {
                0x3E -> "x86_64"
                0xB7 -> "arm64"
                else -> null
            }
        }

        fun diskFormat(path: String): String {
            val p = path.lowercase()
            return when {
                p.endsWith(".qcow2") || p.endsWith(".qcow") -> "qcow2"
                p.endsWith(".vmdk") -> "vmdk"
                p.endsWith(".vdi") -> "vdi"
                p.endsWith(".vhdx") -> "vhdx"
                else -> "raw"
            }
        }

        /** Split a command line into arguments, honouring single and double quotes. */
        fun splitArgs(s: String): List<String> {
            val out = ArrayList<String>()
            val cur = StringBuilder()
            var quote = ' '
            var started = false
            for (c in s) {
                when {
                    quote != ' ' -> if (c == quote) quote = ' ' else cur.append(c)
                    c == '"' || c == '\'' -> {
                        quote = c
                        started = true
                    }
                    c.isWhitespace() -> if (cur.isNotEmpty() || started) {
                        out += cur.toString()
                        cur.setLength(0)
                        started = false
                    }
                    else -> cur.append(c)
                }
            }
            if (cur.isNotEmpty() || started) out += cur.toString()
            return out
        }
    }
}

class RunningVm(
    val config: VmConfig,
    val dir: File,
    val display: Int,
    val vncPort: Int,
    val process: Process,
    val errLog: File,
) {
    fun stop() {
        runCatching { process.destroy() }
        try {
            if (!process.waitFor(3, TimeUnit.SECONDS)) process.destroyForcibly()
        } catch (_: Exception) {
            runCatching { process.destroyForcibly() }
        }
    }
}
