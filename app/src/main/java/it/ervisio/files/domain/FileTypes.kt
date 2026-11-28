package it.ervisio.files.domain

import it.ervisio.files.data.SortBy
import it.ervisio.files.vfs.VfsEntry
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileKind { FOLDER, IMAGE, VIDEO, AUDIO, DOCUMENT, PDF, ARCHIVE, APK, TEXT, CODE, OTHER }

object FileTypes {
    private val image = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg")
    private val video = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "wmv", "flv")
    private val audio = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "amr", "mid")
    private val document = setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "csv", "epub")
    private val archive = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz")
    private val text = setOf("txt", "md", "log", "ini", "cfg", "conf", "srt", "vtt", "nfo")
    private val code = setOf("json", "xml", "html", "htm", "css", "js", "kt", "java", "py", "sh", "yaml", "yml", "c", "cpp", "h", "ts", "sql", "properties", "gradle")

    private val mimes = mapOf(
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif",
        "webp" to "image/webp", "bmp" to "image/bmp", "heic" to "image/heic", "heif" to "image/heif",
        "avif" to "image/avif", "svg" to "image/svg+xml",
        "mp4" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "avi" to "video/x-msvideo",
        "mov" to "video/quicktime", "3gp" to "video/3gpp", "m4v" to "video/mp4", "ts" to "video/mp2t",
        "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "flac" to "audio/flac",
        "wav" to "audio/wav", "ogg" to "audio/ogg", "opus" to "audio/opus", "amr" to "audio/amr",
        "pdf" to "application/pdf", "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "odt" to "application/vnd.oasis.opendocument.text", "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "rtf" to "application/rtf", "csv" to "text/csv", "epub" to "application/epub+zip",
        "zip" to "application/zip", "rar" to "application/vnd.rar", "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar", "gz" to "application/gzip",
        "apk" to "application/vnd.android.package-archive",
        "txt" to "text/plain", "md" to "text/markdown", "log" to "text/plain", "srt" to "application/x-subrip",
        "json" to "application/json", "xml" to "text/xml", "html" to "text/html", "htm" to "text/html",
        "css" to "text/css", "js" to "text/javascript",
    )

    fun kindOf(name: String, isDirectory: Boolean = false): FileKind {
        if (isDirectory) return FileKind.FOLDER
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in image -> FileKind.IMAGE
            in video -> FileKind.VIDEO
            in audio -> FileKind.AUDIO
            "pdf" -> FileKind.PDF
            in document -> FileKind.DOCUMENT
            in archive -> FileKind.ARCHIVE
            "apk" -> FileKind.APK
            in text -> FileKind.TEXT
            in code -> FileKind.CODE
            else -> FileKind.OTHER
        }
    }

    fun kindOf(e: VfsEntry) = kindOf(e.name, e.isDirectory)

    fun mimeOf(name: String): String = mimes[name.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

    fun isPreviewableText(name: String) = kindOf(name).let { it == FileKind.TEXT || it == FileKind.CODE }
}

object Format {
    private val df get() = DecimalFormat("#,##0.#", java.text.DecimalFormatSymbols(Locale.getDefault()))

    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = bytes / 1024.0
        var i = 0
        while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
        return df.format(v) + " " + units[i]
    }

    fun date(millis: Long): String =
        if (millis <= 0) "" else java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, Locale.getDefault()).format(Date(millis))

    fun dateTime(millis: Long): String =
        if (millis <= 0) "" else java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, Locale.getDefault()).format(Date(millis))
}

object Sorting {
    fun sort(entries: List<VfsEntry>, by: SortBy, ascending: Boolean, foldersFirst: Boolean = true): List<VfsEntry> {
        val base: Comparator<VfsEntry> = when (by) {
            SortBy.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortBy.DATE -> compareBy<VfsEntry> { it.lastModified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortBy.SIZE -> compareBy<VfsEntry> { it.size }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortBy.TYPE -> compareBy<VfsEntry> { it.extension }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val dir = if (ascending) base else base.reversed()
        val cmp = if (foldersFirst) compareBy<VfsEntry> { !it.isDirectory }.then(dir) else dir
        return entries.sortedWith(cmp)
    }
}
