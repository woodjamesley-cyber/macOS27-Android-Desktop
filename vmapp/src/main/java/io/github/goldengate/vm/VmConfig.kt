package io.github.goldengate.vm

import org.json.JSONObject
import java.io.File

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
        fun fromJson(s: String): VmConfig {
            val o = JSONObject(s)
            return VmConfig(
                id = o.optString("id"),
                name = o.optString("name", "Virtual Machine"),
                isoPath = o.optString("isoPath", ""),
                diskPath = o.optString("diskPath", ""),
                diskGb = o.optInt("diskGb", 0),
                ramMb = o.optInt("ramMb", 1024),
                cpus = o.optInt("cpus", 2),
                machine = o.optString("machine", "q35"),
                firmware = o.optString("firmware", "bios"),
                network = o.optBoolean("network", true),
                boot = o.optString("boot", "auto"),
                extraArgs = o.optString("extraArgs", ""),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            )
        }
        fun newId(): String = "vm-" + java.lang.Long.toHexString(System.currentTimeMillis()) + "-" + (1000..9999).random()
    }
}

class VmStore(filesDir: File) {
    val root: File = File(filesDir, "vms").apply { mkdirs() }

    fun dirFor(id: String): File = File(root, id).apply { mkdirs() }

    fun list(): List<VmConfig> {
        val out = ArrayList<VmConfig>()
        root.listFiles()?.forEach { d ->
            val f = File(d, "config.json")
            if (f.isFile) runCatching { out += VmConfig.fromJson(f.readText()) }
        }
        out.sortByDescending { it.createdAt }
        return out
    }

    fun load(id: String): VmConfig? {
        val f = File(root, "$id/config.json")
        return if (f.isFile) runCatching { VmConfig.fromJson(f.readText()) }.getOrNull() else null
    }

    fun save(cfg: VmConfig) {
        val d = dirFor(cfg.id)
        File(d, "config.json").writeText(cfg.toJson())
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }
}
