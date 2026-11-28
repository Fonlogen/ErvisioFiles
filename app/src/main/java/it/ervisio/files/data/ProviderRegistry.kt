package it.ervisio.files.data

import it.ervisio.files.vfs.FileProvider
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import it.ervisio.files.vfs.SftpFileProvider
import it.ervisio.files.vfs.SmbFileProvider
import it.ervisio.files.vfs.VfsException
import it.ervisio.files.vfs.WebDavFileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.archive.ArchiveFileProvider
import it.ervisio.files.vfs.archive.ArchiveFormat
import it.ervisio.files.vfs.archive.ArchiveReaders
import it.ervisio.files.vfs.archive.RarReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Resolves a source id to a live [FileProvider], caching network sessions. */
class ProviderRegistry(
    private val connections: ConnectionRepository,
    private val externalRoot: File,
    private val safeRoot: File,
    private val cacheDir: File,
    private val scope: CoroutineScope,
) {
    val local = LocalFileProvider(rootPath = externalRoot.absolutePath)
    val safe = LocalFileProvider(id = SAFE_ID, displayName = "Safe folder", rootPath = safeRoot.absolutePath.also { safeRoot.mkdirs() })

    private val cache = ConcurrentHashMap<String, Pair<NetworkConnection, FileProvider>>()

    private val archives = ConcurrentHashMap<String, ArchiveFileProvider>()
    private val archiveOrigins = ConcurrentHashMap<String, Pair<String, String>>()

    /** Where an opened archive comes from (source id, path), to extract it next to the original. */
    fun archiveOrigin(archiveId: String): Pair<String, String>? = archiveOrigins[archiveId]

    fun isArchive(sourceId: String) = sourceId.startsWith(ARCHIVE_PREFIX)

    /**
     * Opens the archive at [path] on [sourceId] as a read-only provider and returns its id.
     * Remote archives are first downloaded to the cache. Throws PASSWORD_REQUIRED / WRONG_PASSWORD.
     */
    suspend fun openArchive(sourceId: String, path: String, password: String? = null): String = withContext(Dispatchers.IO) {
        val key = ARCHIVE_PREFIX + sha1("$sourceId|$path").take(16)
        if (password == null) archives[key]?.let { return@withContext key }
        val name = VPath.name(path)
        val format = ArchiveFormat.detect(name) ?: throw VfsException(VfsError.UNSUPPORTED_ARCHIVE, name)
        val src = get(sourceId)
        val local = src.localFile(path) ?: File(cacheDir, "archives/$key/$name").also { target ->
            if (!target.exists()) {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "$name.part")
                src.openRead(path).use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(target)
            }
        }
        val reader = ArchiveReaders.open(local, format, password) { f, pw -> RarReader(f, pw) }
        try {
            val items = reader.items()
            // Check the password early by reading a few bytes of the smallest file.
            items.filter { !it.isDirectory }.minByOrNull { it.size }?.let { first ->
                reader.open(first.path).use { it.read(ByteArray(16)) }
            }
        } catch (e: Exception) {
            runCatching { reader.close() }
            throw e
        }
        archives.put(key, ArchiveFileProvider(key, name, reader))?.close()
        archiveOrigins[key] = sourceId to path
        key
    }

    private fun sha1(s: String) = java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray())
        .joinToString("") { "%02x".format(it) }

    fun get(sourceId: String): FileProvider = when {
        sourceId == LocalFileProvider.ID -> local
        sourceId == SAFE_ID -> safe
        isArchive(sourceId) -> archives[sourceId] ?: throw VfsException(VfsError.NOT_FOUND, sourceId)
        else -> {
            val conn = connections.get(sourceId) ?: throw VfsException(VfsError.NOT_FOUND, sourceId)
            val cached = cache[sourceId]
            if (cached != null && cached.first == conn) cached.second
            else {
                cached?.second?.close()
                val p = create(conn)
                cache[sourceId] = conn to p
                p
            }
        }
    }

    fun create(conn: NetworkConnection, onFingerprint: ((String) -> Unit)? = null): FileProvider = when (conn.protocol) {
        Protocol.SFTP -> SftpFileProvider(conn, onNewHostKey = { fp ->
            onFingerprint?.invoke(fp)
            if (conn.id.isNotBlank()) scope.launch { connections.updateFingerprint(conn.id, fp) }
        })
        Protocol.SMB -> SmbFileProvider(conn)
        Protocol.WEBDAV -> WebDavFileProvider(conn, File(cacheDir, "webdav"))
    }

    fun invalidate(sourceId: String) {
        cache.remove(sourceId)?.second?.close()
    }

    fun displayName(sourceId: String): String = runCatching { get(sourceId).displayName }.getOrDefault(sourceId)

    companion object {
        const val SAFE_ID = "safe"
        const val ARCHIVE_PREFIX = "arc-"
    }
}
