package it.ervisio.files.vfs

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mserref.NtStatus
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

class SmbFileProvider(
    private val conn: NetworkConnection,
    private val timeoutSec: Long = 20,
) : FileProvider {
    override val id = conn.id
    override val displayName = conn.name
    override val rootPath = VPath.normalize(conn.path)
    override val isRemote = true

    private val mutex = Mutex()
    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null

    private fun smbPath(path: String): String = VPath.normalize(path).trim('/').replace('/', '\\')

    private suspend fun disk(): DiskShare = mutex.withLock {
        share?.let { if (it.isConnected && connection?.isConnected == true) return@withLock it }
        closeQuietly()
        withContext(Dispatchers.IO) {
            val config = SmbConfig.builder()
                .withTimeout(timeoutSec, TimeUnit.SECONDS)
                .withSoTimeout(timeoutSec, TimeUnit.SECONDS)
                .withSecurityProvider(BCSecurityProvider())
                .withMultiProtocolNegotiate(true)
                .build()
            val c = SMBClient(config)
            try {
                val cn = c.connect(conn.host, conn.port)
                val auth = if (conn.username.isBlank()) AuthenticationContext.anonymous()
                else AuthenticationContext(conn.username, conn.password.toCharArray(), conn.domain.ifBlank { null })
                val s = cn.authenticate(auth)
                val sh = s.connectShare(conn.share) as? DiskShare
                    ?: throw VfsException(VfsError.NOT_A_SHARE, conn.share)
                client = c; connection = cn; session = s; share = sh
                sh
            } catch (e: VfsException) {
                runCatching { c.close() }
                throw e
            } catch (e: Exception) {
                runCatching { c.close() }
                throw friendly(e)
            }
        }
    }

    private fun friendly(e: Exception): VfsException = when {
        e is VfsException -> e
        e is SMBApiException && e.status == NtStatus.STATUS_LOGON_FAILURE -> VfsException(VfsError.AUTH_FAILED, null, e)
        e is SMBApiException && e.status == NtStatus.STATUS_ACCESS_DENIED -> VfsException(VfsError.PERMISSION_DENIED, null, e)
        e is SMBApiException && e.status == NtStatus.STATUS_BAD_NETWORK_NAME -> VfsException(VfsError.SHARE_NOT_FOUND, conn.share, e)
        e is SMBApiException && (e.status == NtStatus.STATUS_OBJECT_NAME_NOT_FOUND || e.status == NtStatus.STATUS_OBJECT_PATH_NOT_FOUND) -> VfsException(VfsError.NOT_FOUND, null, e)
        e is SMBApiException && e.status == NtStatus.STATUS_OBJECT_NAME_COLLISION -> VfsException(VfsError.ALREADY_EXISTS, null, e)
        e is SMBApiException && e.status == NtStatus.STATUS_DISK_FULL -> VfsException(VfsError.NO_SPACE, null, e)
        e is java.net.UnknownHostException -> VfsException(VfsError.UNKNOWN_HOST, conn.host, e)
        e is java.net.SocketTimeoutException -> VfsException(VfsError.TIMEOUT, null, e)
        e is java.net.ConnectException -> VfsException(VfsError.CONNECTION_REFUSED, null, e)
        else -> VfsException(VfsError.GENERIC, e.message ?: e.javaClass.simpleName, e)
    }

    private suspend fun <T> io(block: (DiskShare) -> T): T {
        val d = disk()
        return withContext(Dispatchers.IO) {
            try {
                block(d)
            } catch (e: VfsException) {
                throw e
            } catch (e: SMBApiException) {
                throw friendly(e)
            } catch (e: Exception) {
                closeQuietly()
                throw friendly(e)
            }
        }
    }

    private fun isDir(attrs: Long) = (attrs and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
    private fun isHiddenAttr(attrs: Long) = (attrs and FileAttributes.FILE_ATTRIBUTE_HIDDEN.value) != 0L

    override suspend fun list(path: String): List<VfsEntry> = io { d ->
        val base = VPath.normalize(path)
        d.list(smbPath(base))
            .filter { it.fileName != "." && it.fileName != ".." }
            .map {
                VfsEntry(
                    name = it.fileName,
                    path = VPath.join(base, it.fileName),
                    isDirectory = isDir(it.fileAttributes),
                    size = it.endOfFile,
                    lastModified = it.lastWriteTime.toEpochMillis(),
                    isHidden = it.fileName.startsWith(".") || isHiddenAttr(it.fileAttributes),
                )
            }
    }

    override suspend fun stat(path: String): VfsEntry? = io { d ->
        val p = VPath.normalize(path)
        val sp = smbPath(p)
        if (sp.isEmpty()) return@io VfsEntry(conn.share, "/", true, 0, 0)
        val exists = d.fileExists(sp) || d.folderExists(sp)
        if (!exists) return@io null
        val info = d.getFileInformation(sp)
        VfsEntry(
            name = VPath.name(p),
            path = p,
            isDirectory = info.standardInformation.isDirectory,
            size = info.standardInformation.endOfFile,
            lastModified = info.basicInformation.lastWriteTime.toEpochMillis(),
        )
    }

    override suspend fun openRead(path: String): InputStream = io { d ->
        val f = d.openFile(
            smbPath(path), EnumSet.of(AccessMask.GENERIC_READ), null,
            SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null
        )
        object : FilterInputStream(f.inputStream) {
            override fun close() {
                runCatching { super.close() }
                f.close()
            }
        }
    }

    override suspend fun openWrite(path: String): OutputStream = io { d ->
        val f = d.openFile(
            smbPath(path), EnumSet.of(AccessMask.GENERIC_WRITE), null,
            SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OVERWRITE_IF, null
        )
        object : FilterOutputStream(f.outputStream) {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() {
                runCatching { super.close() }
                f.close()
            }
        }
    }

    override suspend fun mkdir(path: String) = io { d ->
        val sp = smbPath(path)
        if (d.folderExists(sp) || d.fileExists(sp)) throw VfsException(VfsError.ALREADY_EXISTS, VPath.name(path))
        d.mkdir(sp)
    }

    override suspend fun delete(path: String) = io { d ->
        val sp = smbPath(path)
        when {
            d.folderExists(sp) -> d.rmdir(sp, true)
            d.fileExists(sp) -> d.rm(sp)
        }
    }

    override suspend fun rename(from: String, to: String) = io { d ->
        val src = smbPath(from)
        val isFolder = d.folderExists(src)
        val entry = d.open(
            src,
            EnumSet.of(AccessMask.DELETE, AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            if (isFolder) EnumSet.of(SMB2CreateOptions.FILE_DIRECTORY_FILE) else EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE),
        )
        entry.use { it.rename(smbPath(to), false) }
    }

    private fun closeQuietly() {
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        runCatching { client?.close() }
        share = null; session = null; connection = null; client = null
    }

    override fun close() = closeQuietly()
}
