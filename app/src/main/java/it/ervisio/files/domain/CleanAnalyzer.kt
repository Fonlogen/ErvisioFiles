package it.ervisio.files.domain

import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.ensureActive
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

enum class SuggestionType(val title: String, val description: String) {
    JUNK("File spazzatura", "File temporanei, miniature e cache non più necessari"),
    DUPLICATES("File duplicati", "Copie identiche dello stesso file: tieni solo l'originale"),
    LARGE("File di grandi dimensioni", "File più grandi di 100 MB"),
    OLD_SCREENSHOTS("Vecchi screenshot", "Screenshot più vecchi di 30 giorni"),
    OLD_DOWNLOADS("File scaricati", "Download più vecchi di 60 giorni"),
    APKS("File di installazione", "Pacchetti APK che puoi rimuovere dopo l'installazione"),
    EMPTY_FOLDERS("Cartelle vuote", "Cartelle che non contengono alcun file"),
}

data class CleanSuggestion(
    val type: SuggestionType,
    val files: List<VfsEntry>,
    /** For duplicates: groups of identical files; the first item of each group is the one to keep. */
    val groups: List<List<VfsEntry>> = emptyList(),
) {
    val totalSize: Long get() = files.sumOf { it.size }
    /** Files that are pre-selected for deletion. */
    val suggestedForDeletion: List<VfsEntry>
        get() = if (type == SuggestionType.DUPLICATES) groups.flatMap { it.drop(1) } else files
}

/** Scans a directory tree and produces cleaning suggestions. Pure JVM code, easy to test. */
class CleanAnalyzer(
    private val now: () -> Long = System::currentTimeMillis,
    private val largeThreshold: Long = 100L * 1024 * 1024,
    private val minDuplicateSize: Long = 1024,
) {
    private val day = 24L * 3600 * 1000
    private val junkExtensions = setOf("tmp", "temp", "part", "crdownload", "thumbdata", "log")
    private val junkDirs = setOf(".thumbnails", ".cache", "cache", ".tmp", "tmp", "lost.dir")

    suspend fun analyze(root: File, extraJunkDirs: List<File> = emptyList()): List<CleanSuggestion> {
        val files = mutableListOf<File>()
        val dirs = mutableListOf<File>()
        val junk = mutableListOf<File>()
        root.walkTopDown()
            .onEnter { d -> d == root || (d.name != "Android" || d.parentFile != root) }
            .forEach { f ->
                if (f == root) return@forEach
                if (f.isDirectory) dirs += f else {
                    files += f
                    val inJunkDir = generateSequence(f.parentFile) { it.parentFile }
                        .takeWhile { it != root }
                        .any { it.name.lowercase() in junkDirs }
                    if (inJunkDir || f.extension.lowercase() in junkExtensions || f.length() == 0L) junk += f
                }
            }
        coroutineContext.ensureActive()
        for (d in extraJunkDirs) d.walkTopDown().filter { it.isFile }.forEach { junk += it }

        val result = mutableListOf<CleanSuggestion>()
        fun add(type: SuggestionType, list: List<File>) {
            if (list.isNotEmpty()) result += CleanSuggestion(type, list.distinct().map { it.toEntry() }.sortedByDescending { it.size })
        }
        add(SuggestionType.JUNK, junk)

        val dupGroups = findDuplicates(files.filterNot { it in junk })
        if (dupGroups.isNotEmpty()) {
            val groups = dupGroups.map { g -> g.sortedBy { it.lastModified() }.map { it.toEntry() } }
            result += CleanSuggestion(SuggestionType.DUPLICATES, groups.flatten(), groups)
        }

        add(SuggestionType.LARGE, files.filter { it.length() >= largeThreshold })
        add(SuggestionType.OLD_SCREENSHOTS, files.filter { f ->
            f.parentFile?.name.equals("Screenshots", true) && now() - f.lastModified() > 30 * day
        })
        add(SuggestionType.OLD_DOWNLOADS, files.filter { f ->
            f.parentFile?.name.equals("Download", true) && f.parentFile?.parentFile == root && now() - f.lastModified() > 60 * day
        })
        add(SuggestionType.APKS, files.filter { it.extension.equals("apk", true) })

        val empty = dirs.filter { d -> d.walkTopDown().none { it.isFile } }
        // Report only the top-most empty folders.
        val topEmpty = empty.filter { d -> empty.none { o -> o != d && VPath.isWithin(d.absolutePath, o.absolutePath) } }
        if (topEmpty.isNotEmpty()) result += CleanSuggestion(SuggestionType.EMPTY_FOLDERS, topEmpty.map { it.toEntry() })
        return result
    }

    suspend fun findDuplicates(files: List<File>): List<List<File>> {
        val bySize = files.filter { it.length() >= minDuplicateSize }.groupBy { it.length() }.values.filter { it.size > 1 }
        val groups = mutableListOf<List<File>>()
        for (candidates in bySize) {
            coroutineContext.ensureActive()
            // First compare a fast partial hash, then the full hash.
            val byPartial = candidates.groupBy { hash(it, 64 * 1024) }.values.filter { it.size > 1 }
            for (pg in byPartial) {
                groups += pg.groupBy { hash(it, Long.MAX_VALUE) }.values.filter { it.size > 1 }
            }
        }
        return groups
    }

    private fun hash(f: File, limit: Long): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var remaining = limit
            while (remaining > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n < 0) break
                md.update(buf, 0, n)
                remaining -= n
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun File.toEntry() = VfsEntry(name, VPath.normalize(absolutePath), isDirectory, if (isFile) length() else 0, lastModified())
}
