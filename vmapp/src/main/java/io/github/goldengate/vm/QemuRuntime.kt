package io.github.goldengate.vm

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** QEMU runtime stored in the app's private folder (unpacked from assets/qemu-runtime.zip). */
class QemuRuntime(private val context: Context) {
    val filesDir: File = context.filesDir
    val qemuDir: File = File(filesDir, "qemu")
    val usrDir: File = File(qemuDir, "usr")
    val binDir: File = File(usrDir, "bin")
    val libDir: File = File(usrDir, "lib")
    val shareDir: File = File(usrDir, "share/qemu")
    val systemBinary: File = File(binDir, "qemu-system-x86_64")
    val imgBinary: File = File(binDir, "qemu-img")
    private val marker: File = File(qemuDir, ".ready")

    fun isReady(): Boolean = marker.isFile && systemBinary.isFile && imgBinary.isFile

    /** Unpack the bundled QEMU runtime (about 80 MB) and make the binaries executable. */
    @Synchronized
    fun ensureExtracted(onProgress: (Float) -> Unit = {}) {
        if (isReady()) {
            onProgress(1f)
            return
        }
        if (qemuDir.exists()) qemuDir.deleteRecursively()
        qemuDir.mkdirs()
        var count = 0
        context.assets.open("qemu-runtime.zip").use { raw ->
            ZipInputStream(BufferedInputStream(raw, 1 shl 16)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val out = File(filesDir, entry.name)
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it, 1 shl 16) }
                        if (entry.name.startsWith("qemu/usr/bin/") || entry.name.startsWith("qemu/usr/lib/")) {
                            out.setExecutable(true, false)
                        }
                    }
                    count++
                    onProgress((count / 140f).coerceIn(0f, 0.99f))
                    entry = zip.nextEntry
                }
            }
        }
        if (!systemBinary.isFile) throw IllegalStateException("The emulator engine could not be unpacked")
        marker.writeText("1")
        onProgress(1f)
    }

    /** Run qemu-img with the given arguments. */
    fun qemuImg(vararg args: String): String {
        val cmd = ArrayList<String>()
        cmd += imgBinary.absolutePath
        cmd += args
        val pb = ProcessBuilder(cmd).directory(usrDir).redirectErrorStream(true)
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
        val display = freeDisplay()
        val args = buildArgs(cfg, vmDir, diskPath, display)
        val errLog = File(vmDir, "qemu-stderr.log")
        val pb = ProcessBuilder(args)
        pb.directory(usrDir)
        pb.redirectErrorStream(true)
        pb.redirectOutput(ProcessBuilder.Redirect.to(errLog))
        pb.environment()["HOME"] = vmDir.absolutePath
        pb.environment()["TMPDIR"] = vmDir.absolutePath
        val p = pb.start()
        return RunningVm(cfg, vmDir, display, 5900 + display, p, errLog)
    }

    companion object {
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
