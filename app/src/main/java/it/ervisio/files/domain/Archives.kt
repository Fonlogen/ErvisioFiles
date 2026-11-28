package it.ervisio.files.domain

import it.ervisio.files.vfs.FileProvider
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

object Archives {
    /** Extracts a zip from [src] into the folder [destDir] on [dst]. Rejects entries escaping the folder (zip slip). */
    suspend fun unzip(
        src: FileProvider, zipPath: String, dst: FileProvider, destDir: String,
        onProgress: (String) -> Unit = {},
    ): Int = withContext(Dispatchers.IO) {
        var count = 0
        val createdDirs = mutableSetOf<String>()
        suspend fun ensureDir(path: String) {
            if (path in createdDirs || path == VPath.normalize(destDir)) return
            ensureDir(VPath.parent(path))
            if (dst.stat(path) == null) dst.mkdir(path)
            createdDirs += path
        }
        if (dst.stat(destDir) == null) dst.mkdir(destDir)
        ZipInputStream(BufferedInputStream(src.openRead(zipPath))).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                coroutineContext.ensureActive()
                val target = VPath.normalize(destDir + "/" + entry.name)
                if (!VPath.isWithin(target, destDir) || target == VPath.normalize(destDir)) {
                    if (entry.isDirectory && target == VPath.normalize(destDir)) continue
                    throw VfsException("Archivio non sicuro: ${entry.name}")
                }
                if (entry.isDirectory) {
                    ensureDir(target)
                } else {
                    ensureDir(VPath.parent(target))
                    onProgress(entry.name)
                    BufferedOutputStream(dst.openWrite(target)).use { out -> zin.copyTo(out) }
                    count++
                }
                zin.closeEntry()
            }
        }
        count
    }

    /** Compresses [paths] (files or folders) from [src] into a zip written at [zipPath] on [dst]. */
    suspend fun zip(
        src: FileProvider, paths: List<String>, dst: FileProvider, zipPath: String,
        onProgress: (String) -> Unit = {},
    ): Int = withContext(Dispatchers.IO) {
        var count = 0
        ZipOutputStream(BufferedOutputStream(dst.openWrite(zipPath))).use { zout ->
            suspend fun add(path: String, entryName: String) {
                coroutineContext.ensureActive()
                val st = src.stat(path) ?: return
                if (st.isDirectory) {
                    zout.putNextEntry(ZipEntry("$entryName/")); zout.closeEntry()
                    for (child in src.list(path)) add(child.path, "$entryName/${child.name}")
                } else {
                    onProgress(entryName)
                    zout.putNextEntry(ZipEntry(entryName).apply { if (st.lastModified > 0) time = st.lastModified })
                    BufferedInputStream(src.openRead(path)).use { it.copyTo(zout) }
                    zout.closeEntry()
                    count++
                }
            }
            for (p in paths) add(p, VPath.name(p))
        }
        count
    }
}
