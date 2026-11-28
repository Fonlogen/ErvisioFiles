package it.ervisio.files.domain

import it.ervisio.files.data.ProviderRegistry
import it.ervisio.files.vfs.FileProvider
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import it.ervisio.files.vfs.archive.ArchiveFormat
import it.ervisio.files.vfs.archive.ArchiveWriter
import it.ervisio.files.vfs.VfsError
import it.ervisio.files.vfs.VfsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

/** A source-qualified path. */
data class Location(val sourceId: String, val path: String)

enum class OperationType { COPY, MOVE, DELETE, EXTRACT, COMPRESS, DOWNLOAD }

data class Operation(
    val id: Long,
    val type: OperationType,
    /** Name of the (first) item involved. */
    val title: String,
    /** Number of top-level items the operation was started with. */
    val count: Int = 1,
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    val totalItems: Int = 0,
    val doneItems: Int = 0,
    val currentName: String = "",
    val bytesPerSecond: Long = 0,
    val finished: Boolean = false,
    val error: String? = null,
    /** Structured failure, translated by the UI. */
    val failure: VfsException? = null,
    val cancelled: Boolean = false,
) {
    val progress: Float get() = when {
        totalBytes > 0 -> (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
        totalItems > 0 -> (doneItems.toFloat() / totalItems).coerceIn(0f, 1f)
        else -> 0f
    }
}

enum class ConflictPolicy { RENAME, OVERWRITE, SKIP }

/** Runs file operations between any providers and publishes their progress. */
class TransferManager(
    private val registry: ProviderRegistry,
    private val scope: CoroutineScope,
    private val tempDir: java.io.File = java.io.File(System.getProperty("java.io.tmpdir") ?: "/tmp"),
) {
    private val ids = AtomicLong(1)
    private val _operations = MutableStateFlow<List<Operation>>(emptyList())
    val operations: StateFlow<List<Operation>> = _operations.asStateFlow()
    private val jobs = mutableMapOf<Long, Job>()
    private val _completed = MutableSharedFlow<Operation>(extraBufferCapacity = 8)
    /** Emits each operation once it finishes (successfully or not). */
    val completed: SharedFlow<Operation> = _completed.asSharedFlow()

    private fun update(id: Long, f: (Operation) -> Operation) {
        _operations.update { list -> list.map { if (it.id == id) f(it) else it } }
    }

    /** Suspends until operation [id] has finished and returns its final state. */
    suspend fun await(id: Long): Operation =
        operations.mapNotNull { list -> list.firstOrNull { it.id == id && it.finished } }.first()

    fun dismiss(id: Long) {
        _operations.update { list -> list.filterNot { it.id == id } }
    }

    fun cancel(id: Long) {
        jobs[id]?.cancel()
    }

    private fun start(type: OperationType, title: String, count: Int = 1, block: suspend (Long) -> Unit): Long {
        val id = ids.getAndIncrement()
        _operations.update { it + Operation(id, type, title, count) }
        val job = scope.launch(Dispatchers.IO) {
            try {
                block(id)
                update(id) { it.copy(finished = true, doneBytes = it.totalBytes, doneItems = it.totalItems) }
            } catch (e: CancellationException) {
                update(id) { it.copy(finished = true, cancelled = true) }
            } catch (e: Exception) {
                update(id) { it.copy(finished = true, error = e.message ?: e.javaClass.simpleName, failure = e as? VfsException ?: VfsException(VfsError.GENERIC, e.message ?: e.javaClass.simpleName, e)) }
            } finally {
                jobs.remove(id)
                _operations.value.firstOrNull { it.id == id }?.let { _completed.tryEmit(it) }
            }
        }
        jobs[id] = job
        return id
    }

    private suspend fun measure(p: FileProvider, e: VfsEntry): Pair<Long, Int> {
        if (!e.isDirectory) return e.size to 1
        var bytes = 0L
        var count = 0
        for (c in p.list(e.path)) {
            val (b, n) = measure(p, c)
            bytes += b; count += n
        }
        return bytes to count
    }

    fun copy(sources: List<Location>, dest: Location, move: Boolean, policy: ConflictPolicy = ConflictPolicy.RENAME): Long {
        val type = if (move) OperationType.MOVE else OperationType.COPY
        return start(type, VPath.name(sources.firstOrNull()?.path ?: ""), sources.size) { id ->
            val dst = registry.get(dest.sourceId)
            val entries = sources.map { loc ->
                val p = registry.get(loc.sourceId)
                Triple(loc, p, p.stat(loc.path) ?: throw it.ervisio.files.vfs.VfsException(it.ervisio.files.vfs.VfsError.NOT_FOUND, VPath.name(loc.path)))
            }
            var totalBytes = 0L
            var totalItems = 0
            for ((_, p, e) in entries) {
                val (b, n) = measure(p, e); totalBytes += b; totalItems += n
            }
            update(id) { it.copy(totalBytes = totalBytes, totalItems = totalItems) }
            val existing = dst.list(dest.path).map { it.name }.toMutableSet()
            val meter = Meter { done, speed -> update(id) { it.copy(doneBytes = done, bytesPerSecond = speed) } }
            for ((loc, src, entry) in entries) {
                coroutineContext.ensureActive()
                if (VPath.isWithin(dest.path, loc.path) && loc.sourceId == dest.sourceId && entry.isDirectory) {
                    throw it.ervisio.files.vfs.VfsException(it.ervisio.files.vfs.VfsError.COPY_INTO_ITSELF)
                }
                var name = entry.name
                if (name in existing) {
                    when (policy) {
                        ConflictPolicy.SKIP -> continue
                        ConflictPolicy.OVERWRITE -> if (!(move && loc.sourceId == dest.sourceId && VPath.parent(loc.path) == VPath.normalize(dest.path))) dst.delete(VPath.join(dest.path, name))
                        ConflictPolicy.RENAME -> name = VPath.uniqueName(name, existing)
                    }
                }
                existing += name
                val target = VPath.join(dest.path, name)
                if (move && loc.sourceId == dest.sourceId) {
                    if (VPath.normalize(loc.path) == target) continue
                    src.rename(loc.path, target)
                    val (b, n) = measure(dst, entry.copy(path = target))
                    meter.add(b)
                    update(id) { it.copy(doneItems = it.doneItems + n) }
                } else {
                    copyTree(id, src, entry, dst, target, meter)
                    if (move) src.delete(loc.path)
                }
            }
        }
    }

    private suspend fun copyTree(id: Long, src: FileProvider, e: VfsEntry, dst: FileProvider, target: String, meter: Meter) {
        coroutineContext.ensureActive()
        if (e.isDirectory) {
            if (dst.stat(target) == null) dst.mkdir(target)
            for (child in src.list(e.path)) copyTree(id, src, child, dst, VPath.join(target, child.name), meter)
        } else {
            update(id) { it.copy(currentName = e.name) }
            src.openRead(e.path).use { input -> dst.openWrite(target).use { out -> pump(input, out, meter) } }
            dst.localFile(target)?.let { if (e.lastModified > 0) it.setLastModified(e.lastModified) }
            update(id) { it.copy(doneItems = it.doneItems + 1) }
        }
    }

    fun delete(items: List<Location>): Long {
        return start(OperationType.DELETE, VPath.name(items.firstOrNull()?.path ?: ""), items.size) { id ->
            update(id) { it.copy(totalItems = items.size) }
            for (loc in items) {
                coroutineContext.ensureActive()
                update(id) { it.copy(currentName = VPath.name(loc.path)) }
                registry.get(loc.sourceId).delete(loc.path)
                update(id) { it.copy(doneItems = it.doneItems + 1) }
            }
        }
    }

    /** Extracts a whole archive into [destFolder] (created if needed). */
    fun extract(archive: Location, destFolder: Location, password: String? = null): Long =
        start(OperationType.EXTRACT, VPath.name(archive.path)) { id ->
            val arcId = registry.openArchive(archive.sourceId, archive.path, password)
            val src = registry.get(arcId)
            val dst = registry.get(destFolder.sourceId)
            val root = src.list("/")
            var bytes = 0L; var count = 0
            for (e in root) { val (b, n) = measure(src, e); bytes += b; count += n }
            update(id) { it.copy(totalBytes = bytes, totalItems = count) }
            if (dst.stat(destFolder.path) == null) dst.mkdir(destFolder.path)
            val meter = Meter { done, speed -> update(id) { it.copy(doneBytes = done, bytesPerSecond = speed) } }
            for (e in root) copyTree(id, src, e, dst, VPath.join(destFolder.path, e.name), meter)
        }

    /** Creates an archive of [items] at [target]. */
    fun compress(items: List<Location>, target: Location, format: ArchiveFormat = ArchiveFormat.ZIP, password: String? = null): Long =
        start(OperationType.COMPRESS, VPath.name(target.path), items.size) { id ->
            val src = registry.get(items.first().sourceId)
            val dst = registry.get(target.sourceId)
            ArchiveWriter.create(src, items.map { it.path }, dst, target.path, format, password, tempDir) { n ->
                update(id) { it.copy(currentName = n, doneItems = it.doneItems + 1) }
            }
        }

    /** Copies a single remote file to a local file, reporting progress; used to open remote files. */
    suspend fun download(src: Location, target: java.io.File, onProgress: (Long, Long) -> Unit = { _, _ -> }) = withContext(Dispatchers.IO) {
        val p = registry.get(src.sourceId)
        val size = p.stat(src.path)?.size ?: -1
        target.parentFile?.mkdirs()
        val tmp = java.io.File(target.parentFile, target.name + ".part")
        p.openRead(src.path).use { input ->
            tmp.outputStream().use { out -> pump(input, out, Meter { d, _ -> onProgress(d, size) }) }
        }
        target.delete()
        tmp.renameTo(target)
    }

    private class Meter(private val onUpdate: (Long, Long) -> Unit) {
        private var done = 0L
        private var lastTime = System.nanoTime()
        private var lastBytes = 0L
        private var speed = 0L
        fun add(bytes: Long) {
            done += bytes
            val now = System.nanoTime()
            val dt = now - lastTime
            if (dt > 300_000_000L) {
                speed = ((done - lastBytes) * 1_000_000_000L / dt)
                lastTime = now; lastBytes = done
                onUpdate(done, speed)
            }
        }
        fun flush() = onUpdate(done, speed)
    }

    private suspend fun pump(input: InputStream, out: OutputStream, meter: Meter) {
        val buf = ByteArray(256 * 1024)
        while (true) {
            coroutineContext.ensureActive()
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            meter.add(n.toLong())
        }
        meter.flush()
    }
}
