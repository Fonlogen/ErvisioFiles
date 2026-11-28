package it.ervisio.files.domain

import android.content.ContentUris
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class Category(val label: String) {
    DOWNLOADS("Download"), IMAGES("Immagini"), VIDEOS("Video"), AUDIO("Audio"), DOCUMENTS("Documenti"), APPS("App")
}

data class StorageVolumeInfo(
    val name: String,
    val path: String,
    val total: Long,
    val free: Long,
    val removable: Boolean,
) {
    val used get() = total - free
}

data class AppInfo(
    val packageName: String,
    val label: String,
    val apkPath: String,
    val size: Long,
    val installed: Long,
    val icon: Drawable?,
)

/** Queries MediaStore, storage volumes and installed apps. */
class MediaRepository(private val context: Context) {

    fun primaryRoot(): File = Environment.getExternalStorageDirectory()

    fun volumes(): List<StorageVolumeInfo> {
        val sm = context.getSystemService(StorageManager::class.java)
        val result = mutableListOf<StorageVolumeInfo>()
        for (v in sm.storageVolumes) {
            val dir: File? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) v.directory else runCatching {
                v.javaClass.getMethod("getPathFile").invoke(v) as File
            }.getOrNull()
            if (dir == null || !dir.exists()) continue
            val stat = runCatching { StatFs(dir.absolutePath) }.getOrNull() ?: continue
            result += StorageVolumeInfo(
                name = if (v.isPrimary) "Memoria interna" else v.getDescription(context) ?: "Scheda SD",
                path = dir.absolutePath,
                total = stat.totalBytes,
                free = stat.availableBytes,
                removable = v.isRemovable,
            )
        }
        if (result.isEmpty()) {
            val root = primaryRoot()
            val stat = StatFs(root.absolutePath)
            result += StorageVolumeInfo("Memoria interna", root.absolutePath, stat.totalBytes, stat.availableBytes, false)
        }
        return result
    }

    private fun filesUri(): Uri = MediaStore.Files.getContentUri("external")

    private fun query(uri: Uri, selection: String?, args: Array<String>?, sort: String = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC", limit: Int = 5000): List<VfsEntry> {
        val out = mutableListOf<VfsEntry>()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
        )
        runCatching {
            context.contentResolver.query(uri, projection, selection, args, sort)?.use { c ->
                val iData = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                while (c.moveToNext() && out.size < limit) {
                    val path = c.getString(iData) ?: continue
                    val f = File(path)
                    if (!f.exists() || f.isDirectory) continue
                    out += VfsEntry(
                        name = c.getString(iName) ?: f.name,
                        path = VPath.normalize(path),
                        isDirectory = false,
                        size = c.getLong(iSize).takeIf { it > 0 } ?: f.length(),
                        lastModified = c.getLong(iDate) * 1000L,
                    )
                }
            }
        }
        return out
    }

    suspend fun category(cat: Category): List<VfsEntry> = withContext(Dispatchers.IO) {
        when (cat) {
            Category.IMAGES -> query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null, null)
            Category.VIDEOS -> query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null, null)
            Category.AUDIO -> query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, null, null)
            Category.DOWNLOADS -> {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.walkTopDown().maxDepth(4).filter { it.isFile }.map {
                    VfsEntry(it.name, VPath.normalize(it.absolutePath), false, it.length(), it.lastModified(), it.name.startsWith("."))
                }.sortedByDescending { it.lastModified }.toList()
            }
            Category.DOCUMENTS -> {
                val exts = listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "rtf", "csv", "epub", "md")
                val sel = exts.joinToString(" OR ") { "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?" }
                query(filesUri(), sel, exts.map { "%.$it" }.toTypedArray())
            }
            Category.APPS -> emptyList()
        }
    }

    suspend fun categorySize(cat: Category): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (cat == Category.APPS) {
            val apps = userApps(loadIcons = false)
            apps.size to apps.sumOf { it.size }
        } else {
            val l = category(cat)
            l.size to l.sumOf { it.size }
        }
    }

    suspend fun recent(limit: Int = 30): List<VfsEntry> = withContext(Dispatchers.IO) {
        val cutoff = (System.currentTimeMillis() / 1000) - 30L * 24 * 3600
        query(
            filesUri(),
            "${MediaStore.MediaColumns.DATE_MODIFIED} > ? AND ${MediaStore.MediaColumns.SIZE} > 0",
            arrayOf(cutoff.toString()), limit = limit * 3,
        ).filterNot { "/." in it.path || "/Android/" in it.path }.take(limit)
    }

    suspend fun search(text: String, limit: Int = 500): List<VfsEntry> = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext emptyList()
        val escaped = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val viaStore = query(filesUri(), "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? ESCAPE '\\'", arrayOf("%$escaped%"), limit = limit)
        // MediaStore does not index folders and some file types: complement with a bounded file walk.
        val seen = viaStore.map { it.path }.toMutableSet()
        val walk = mutableListOf<VfsEntry>()
        primaryRoot().walkTopDown()
            .onEnter { !it.name.startsWith(".") && it.name != "Android" }
            .maxDepth(8)
            .forEach { f ->
                if (walk.size + viaStore.size >= limit) return@forEach
                if (f.name.contains(text, ignoreCase = true) && f.absolutePath !in seen && f != primaryRoot()) {
                    walk += VfsEntry(f.name, VPath.normalize(f.absolutePath), f.isDirectory, if (f.isFile) f.length() else 0, f.lastModified())
                }
            }
        (walk.filter { it.isDirectory } + viaStore + walk.filter { !it.isDirectory })
    }

    fun userApps(loadIcons: Boolean = true): List<AppInfo> {
        val pm = context.packageManager
        val list = if (Build.VERSION.SDK_INT >= 33) pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
        else @Suppress("DEPRECATION") pm.getInstalledApplications(0)
        return list.filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName }
            .map { ai ->
                val apk = File(ai.sourceDir)
                val installed = runCatching {
                    if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo(ai.packageName, PackageManager.PackageInfoFlags.of(0)).firstInstallTime
                    else @Suppress("DEPRECATION") pm.getPackageInfo(ai.packageName, 0).firstInstallTime
                }.getOrDefault(0L)
                AppInfo(
                    packageName = ai.packageName,
                    label = pm.getApplicationLabel(ai).toString(),
                    apkPath = ai.sourceDir,
                    size = apk.length() + (ai.splitSourceDirs?.sumOf { File(it).length() } ?: 0),
                    installed = installed,
                    icon = if (loadIcons) runCatching { pm.getApplicationIcon(ai) }.getOrNull() else null,
                )
            }.sortedBy { it.label.lowercase() }
    }

    fun mediaUriFor(path: String): Uri? = runCatching {
        context.contentResolver.query(filesUri(), arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DATA} = ?", arrayOf(path), null)?.use {
            if (it.moveToFirst()) ContentUris.withAppendedId(filesUri(), it.getLong(0)) else null
        }
    }.getOrNull()
}
