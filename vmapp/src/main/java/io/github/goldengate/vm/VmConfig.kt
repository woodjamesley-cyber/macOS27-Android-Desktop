package io.github.goldengate.vm

import org.json.JSONObject
import java.io.File

/**
 * Defaults for a new virtual machine, based on the device's memory and CPU cores.
 * Software emulation (QEMU TCG) is slow, so 2-4 vCPUs and up to 2 GB of guest RAM
 * make a desktop system boot noticeably faster than the old 2 CPU / 1 GB defaults.
 */
data class VmDefaults(val ramMb: Int, val cpus: Int) {
    companion object {
        fun forDevice(totalRamMb: Long, cores: Int): VmDefaults {
            val ram = when {
                totalRamMb >= 7000 -> 2048
                totalRamMb >= 5000 -> 1536
                else -> 1024
            }
            val cpuCount = (cores / 2).coerceIn(2, 4)
            return VmDefaults(ram, cpuCount)
        }
    }
}

/** One virtual machine definition. Stored as JSON in filesDir/vms/<id>/config.json. */
data class VmConfig(
    val id: String,
    val name: String,
    val isoPath: String = "",
    val diskPath: String = "",
    /** When > 0 and the disk file does not exist yet, create a qcow2 disk of this size. */
    val diskGb: Int = 0,
    val ramMb: Int = 1024,
    val cpus: Int = 2,
    val machine: String = "q35",
    val firmware: String = "bios",
    val network: Boolean = true,
    /** auto | cd | disk */
    val boot: String = "auto",
    val extraArgs: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val configVersion: Int = 2,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("isoPath", isoPath)
        put("diskPath", diskPath)
        put("diskGb", diskGb)
        put("ramMb", ramMb)
        put("cpus", cpus)
        put("machine", machine)
        put("firmware", firmware)
        put("network", network)
        put("boot", boot)
        put("extraArgs", extraArgs)
        put("createdAt", createdAt)
        put("configVersion", configVersion)
    }.toString()

    fun summary(): String {
        val parts = ArrayList<String>()
        parts += "$ramMb MB"
        parts += "$cpus CPU" + (if (cpus > 1) "s" else "")
        parts += if (firmware == "uefi") "UEFI" else "BIOS"
        parts += if (machine == "q35") "q35" else "pc"
        if (isoPath.isNotBlank()) parts += File(isoPath).name else parts += "no CD"
        return parts.joinToString(" · ")
    }

    companion object {
        /**
         * Parse a stored config. Version 1 configs created with the app's old defaults
         * (1024 MB RAM, 2 CPUs) are upgraded to [defaults] when it is given.
         */
        fun fromJson(s: String, defaults: VmDefaults? = null): VmConfig {
            val o = JSONObject(s)
            val version = if (o.has("configVersion")) o.optInt("configVersion", 2) else 1
            var ramMb = o.optInt("ramMb", 1024)
            var cpus = o.optInt("cpus", 2)
            if (version < 2 && defaults != null && ramMb == 1024 && cpus == 2) {
                ramMb = defaults.ramMb
                cpus = defaults.cpus
            }
            return VmConfig(
                id = o.optString("id"),
                name = o.optString("name", "Virtual Machine"),
                isoPath = o.optString("isoPath", ""),
                diskPath = o.optString("diskPath", ""),
                diskGb = o.optInt("diskGb", 0),
                ramMb = ramMb,
                cpus = cpus,
                machine = o.optString("machine", "q35"),
                firmware = o.optString("firmware", "bios"),
                network = o.optBoolean("network", true),
                boot = o.optString("boot", "auto"),
                extraArgs = o.optString("extraArgs", ""),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                configVersion = 2,
            )
        }
        fun newId(): String = "vm-" + java.lang.Long.toHexString(System.currentTimeMillis()) + "-" + (1000..9999).random()
    }
}

class VmStore(filesDir: File, val defaults: VmDefaults? = null) {
    val root: File = File(filesDir, "vms").apply { mkdirs() }

    fun dirFor(id: String): File = File(root, id).apply { mkdirs() }

    fun list(): List<VmConfig> {
        val out = ArrayList<VmConfig>()
        root.listFiles()?.forEach { d ->
            val f = File(d, "config.json")
            if (f.isFile) runCatching { out += VmConfig.fromJson(f.readText(), defaults) }
        }
        out.sortByDescending { it.createdAt }
        return out
    }

    fun load(id: String): VmConfig? {
        val f = File(root, "$id/config.json")
        return if (f.isFile) runCatching { VmConfig.fromJson(f.readText(), defaults) }.getOrNull() else null
    }

    fun save(cfg: VmConfig) {
        val d = dirFor(cfg.id)
        File(d, "config.json").writeText(cfg.toJson())
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }
}
