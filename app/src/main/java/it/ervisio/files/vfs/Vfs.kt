package it.ervisio.files.vfs

import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** A file or directory exposed by any [FileProvider]. Paths always use "/" separators. */
data class VfsEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val isHidden: Boolean = name.startsWith("."),
) {
    val extension: String get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
}

/** Error categories, translated by the UI. */
enum class VfsError {
    GENERIC, NOT_FOUND, PERMISSION_DENIED, AUTH_FAILED, UNKNOWN_HOST, TIMEOUT, CONNECTION_REFUSED,
    ALREADY_EXISTS, HOST_KEY_CHANGED, TLS, SHARE_NOT_FOUND, NOT_A_SHARE, CONFLICT, NO_SPACE,
    READ_ONLY, PASSWORD_REQUIRED, WRONG_PASSWORD, UNSUPPORTED_ARCHIVE, COPY_INTO_ITSELF, INVALID_NAME,
}

/** A file system error. [detail] is an optional untranslated detail (host name, server message…). */
class VfsException(
    val error: VfsError,
    val detail: String? = null,
    cause: Throwable? = null,
) : Exception(detail?.let { "$error: $it" } ?: error.name, cause)

/** Common abstraction over local storage, SFTP, SMB and WebDAV. */
interface FileProvider : Closeable {
    /** Stable id of the source ("local", "safe" or a network connection id). */
    val id: String
    val displayName: String
    /** The path shown as the top-level folder of this provider. */
    val rootPath: String
    val isRemote: Boolean
    /** True for sources that cannot be modified (e.g. the inside of an archive). */
    val readOnly: Boolean get() = false

    suspend fun list(path: String): List<VfsEntry>
    suspend fun stat(path: String): VfsEntry?
    suspend fun openRead(path: String): InputStream
    /** Opens [path] for writing, creating or truncating it. */
    suspend fun openWrite(path: String): OutputStream
    suspend fun mkdir(path: String)
    /** Deletes a file or a directory recursively. */
    suspend fun delete(path: String)
    suspend fun rename(from: String, to: String)
    suspend fun exists(path: String): Boolean = stat(path) != null

    /** Returns the backing [File] when the provider is the local file system. */
    fun localFile(path: String): File? = null

    override fun close() {}
}

object VPath {
    fun normalize(path: String): String {
        val parts = ArrayDeque<String>()
        for (p in path.replace('\\', '/').split('/')) {
            when (p) {
                "", "." -> {}
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(p)
            }
        }
        return "/" + parts.joinToString("/")
    }

    fun join(parent: String, name: String): String = normalize("$parent/$name")

    fun parent(path: String): String {
        val n = normalize(path)
        if (n == "/") return "/"
        return n.substringBeforeLast('/').ifEmpty { "/" }
    }

    fun name(path: String): String = normalize(path).substringAfterLast('/')

    /** True when [child] equals [ancestor] or is inside it. */
    fun isWithin(child: String, ancestor: String): Boolean {
        val c = normalize(child)
        val a = normalize(ancestor)
        return c == a || a == "/" || c.startsWith("$a/")
    }

    /** Splits a path into breadcrumb segments relative to [root]. */
    fun segments(path: String, root: String): List<Pair<String, String>> {
        val r = normalize(root)
        val p = normalize(path)
        val result = mutableListOf<Pair<String, String>>()
        if (!isWithin(p, r)) return listOf(VPath.name(p) to p)
        val rel = if (r == "/") p.removePrefix("/") else p.removePrefix(r).removePrefix("/")
        var current = r
        if (rel.isEmpty()) return result
        for (seg in rel.split('/')) {
            current = join(current, seg)
            result += seg to current
        }
        return result
    }

    /** Returns a name not present in [existing], e.g. "foto (1).jpg". */
    fun uniqueName(name: String, existing: Set<String>): String {
        if (name !in existing) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = "$base ($i)$ext"
            if (candidate !in existing) return candidate
            i++
        }
    }

    fun isValidName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }
}
