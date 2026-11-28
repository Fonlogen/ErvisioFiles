package it.ervisio.files.domain

import it.ervisio.files.vfs.VfsEntry

enum class TypeFilter(val kinds: Set<FileKind>) {
    ALL(emptySet()),
    FOLDERS(setOf(FileKind.FOLDER)),
    IMAGES(setOf(FileKind.IMAGE)),
    VIDEOS(setOf(FileKind.VIDEO)),
    AUDIO(setOf(FileKind.AUDIO)),
    DOCUMENTS(setOf(FileKind.DOCUMENT, FileKind.PDF, FileKind.TEXT, FileKind.CODE)),
    ARCHIVES(setOf(FileKind.ARCHIVE)),
    APKS(setOf(FileKind.APK)),
    OTHER(setOf(FileKind.OTHER)),
}

/** Filters on the last modification date. */
enum class DateFilter(private val minAgeDays: Int?, private val maxAgeDays: Int?) {
    ANY(null, null),
    TODAY(null, 1),
    WEEK(null, 7),
    MONTH(null, 30),
    YEAR(null, 365),
    OLDER_THAN_YEAR(365, null);

    fun matches(lastModified: Long, now: Long): Boolean {
        if (this == ANY) return true
        if (lastModified <= 0) return false
        val ageMs = now - lastModified
        val day = 24L * 3600 * 1000
        if (maxAgeDays != null && ageMs > maxAgeDays * day) return false
        if (minAgeDays != null && ageMs <= minAgeDays * day) return false
        return true
    }
}

enum class SizeFilter(private val min: Long, private val max: Long) {
    ANY(0, Long.MAX_VALUE),
    SMALL(0, 1L shl 20),
    MEDIUM(1L shl 20, 100L shl 20),
    LARGE(100L shl 20, 1L shl 30),
    HUGE(1L shl 30, Long.MAX_VALUE);

    fun matches(e: VfsEntry) = this == ANY || (!e.isDirectory && e.size >= min && e.size < max)
}

data class FileFilter(
    val text: String = "",
    val type: TypeFilter = TypeFilter.ALL,
    val date: DateFilter = DateFilter.ANY,
    val size: SizeFilter = SizeFilter.ANY,
) {
    val isActive get() = text.isNotBlank() || type != TypeFilter.ALL || date != DateFilter.ANY || size != SizeFilter.ANY

    fun matches(e: VfsEntry, now: Long = System.currentTimeMillis()): Boolean =
        (text.isBlank() || e.name.contains(text.trim(), ignoreCase = true)) &&
            (type == TypeFilter.ALL || FileTypes.kindOf(e) in type.kinds) &&
            date.matches(e.lastModified, now) &&
            size.matches(e)

    fun apply(list: List<VfsEntry>, now: Long = System.currentTimeMillis()) = if (isActive) list.filter { matches(it, now) } else list
}
