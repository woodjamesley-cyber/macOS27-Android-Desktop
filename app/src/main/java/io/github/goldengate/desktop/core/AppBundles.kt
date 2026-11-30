package io.github.goldengate.desktop.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.system.Os
import org.json.JSONObject
import java.io.File

/**
 * One app the desktop installed, kept as a folder inside the app's own storage:
 * `files/home/Applications/<label> (<package>)/` holds the download, the real launcher icon and a
 * small manifest. It is the desktop's equivalent of a Mac's Applications folder, and it shows up
 * in the Files app. Android still installs the runnable copy itself — an app can't put another
 * app's code into its own data — so this is everything the desktop is allowed to own.
 */
data class AppBundle(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val installedAt: Long,
    val folder: File,
    val apk: File?,
    val iconFile: File?,
) {
    val sizeBytes: Long get() = folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

object AppBundles {
    private const val MANIFEST = "bundle.json"

    fun root(context: Context): File = File(File(context.filesDir, "home"), "Applications").apply { mkdirs() }

    /**
     * Records an install inside the desktop. The APK is hard-linked instead of copied when the
     * filesystem allows it, so retaining it costs no extra space.
     */
    fun adopt(context: Context, packageName: String, label: String, versionName: String?, apk: File?): AppBundle? = runCatching {
        val folder = folderFor(context, label, packageName)
        val kept = apk?.let { source ->
            val dest = File(folder, "$packageName.apk")
            if (!dest.isFile || dest.length() != source.length()) {
                dest.delete()
                val linked = runCatching { Os.link(source.absolutePath, dest.absolutePath) }.isSuccess
                if (!linked) source.copyTo(dest, overwrite = true)
            }
            dest.takeIf { it.isFile }
        }
        val iconFile = File(folder, "icon.png")
        if (!iconFile.isFile) {
            iconOf(context, packageName, apk)?.let { bitmap ->
                runCatching { iconFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
        }
        File(folder, MANIFEST).writeText(
            JSONObject().apply {
                put("packageName", packageName)
                put("label", label)
                put("versionName", versionName ?: "")
                put("installedAt", System.currentTimeMillis())
                put("apk", kept?.name ?: "")
            }.toString(2),
        )
        read(folder)
    }.getOrNull()

    fun list(context: Context): List<AppBundle> = (root(context).listFiles() ?: emptyArray())
        .filter { it.isDirectory && File(it, MANIFEST).isFile }
        .mapNotNull { read(it) }
        .sortedByDescending { it.installedAt }

    fun read(folder: File): AppBundle? = runCatching {
        val json = JSONObject(File(folder, MANIFEST).readText())
        val pkg = json.optString("packageName").takeIf { it.isNotBlank() } ?: return null
        AppBundle(
            packageName = pkg,
            label = json.optString("label").takeIf { it.isNotBlank() } ?: pkg,
            versionName = json.optString("versionName").takeIf { it.isNotBlank() },
            installedAt = json.optLong("installedAt"),
            folder = folder,
            apk = File(folder, json.optString("apk")).takeIf { it.isFile },
            iconFile = File(folder, "icon.png").takeIf { it.isFile },
        )
    }.getOrNull()

    fun remove(context: Context, packageName: String): Boolean =
        list(context).firstOrNull { it.packageName == packageName }?.folder?.deleteRecursively() == true

    fun totalSize(context: Context): Long = list(context).sumOf { it.sizeBytes }

    private fun folderFor(context: Context, label: String, packageName: String): File {
        list(context).firstOrNull { it.packageName == packageName }?.let { return it.folder }
        val safe = label.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifBlank { packageName }
        return File(root(context), "$safe ($packageName)").apply { mkdirs() }
    }

    /** The real launcher icon, from the installed app or straight out of the APK. */
    private fun iconOf(context: Context, packageName: String, apk: File?): Bitmap? {
        val pm = context.packageManager
        var drawable = runCatching { pm.getApplicationIcon(packageName) }.getOrNull()
        if (drawable == null && apk != null) {
            runCatching {
                val info = pm.getPackageArchiveInfo(apk.absolutePath, 0) ?: return@runCatching
                val app = info.applicationInfo ?: return@runCatching
                app.sourceDir = apk.absolutePath
                app.publicSourceDir = apk.absolutePath
                drawable = pm.getApplicationIcon(app)
            }
        }
        val icon = drawable ?: return null
        val width = icon.intrinsicWidth.takeIf { it > 0 } ?: 96
        val height = icon.intrinsicHeight.takeIf { it > 0 } ?: 96
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            icon.setBounds(0, 0, width, height)
            icon.draw(Canvas(bitmap))
        }
    }
}
