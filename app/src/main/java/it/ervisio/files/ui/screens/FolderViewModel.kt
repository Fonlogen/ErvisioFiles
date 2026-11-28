package it.ervisio.files.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import it.ervisio.files.AppContainer
import it.ervisio.files.data.ProviderRegistry
import it.ervisio.files.data.Settings
import it.ervisio.files.data.SortBy
import it.ervisio.files.data.ViewMode
import it.ervisio.files.domain.FileFilter
import it.ervisio.files.domain.FileTemplate
import it.ervisio.files.domain.Location
import it.ervisio.files.domain.Sorting
import it.ervisio.files.vfs.FileProvider
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import it.ervisio.files.vfs.archive.ArchiveFormat
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FolderViewModel(
    private val c: AppContainer,
    val sourceId: String,
    startPath: String,
) : ViewModel() {
    val provider: FileProvider? = runCatching { c.registry.get(sourceId) }.getOrNull()
    val rootPath: String = provider?.rootPath ?: "/"

    var path by mutableStateOf(VPath.normalize(startPath.ifBlank { rootPath }))
        private set
    var raw by mutableStateOf<List<VfsEntry>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<Throwable?>(if (provider == null) it.ervisio.files.vfs.VfsException(it.ervisio.files.vfs.VfsError.NOT_FOUND) else null)
        private set
    var selection by mutableStateOf<Set<String>>(emptySet())
        private set
    var filter by mutableStateOf(FileFilter())

    val settings: StateFlow<Settings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val favorites: StateFlow<Set<String>> = c.settings.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Remembers the scroll position of each visited folder. */
    val scrollPositions = mutableMapOf<String, Int>()

    private var loadJob: Job? = null

    init {
        reload()
        viewModelScope.launch { c.transfers.completed.collect { reload(silent = true) } }
    }

    val isRemote get() = provider?.isRemote == true
    val isSafe get() = sourceId == ProviderRegistry.SAFE_ID
    val isArchive get() = c.registry.isArchive(sourceId)
    val readOnly get() = provider?.readOnly == true
    val names: Set<String> get() = raw.map { it.name }.toSet()

    fun visible(s: Settings): List<VfsEntry> {
        val base = raw.filter { s.showHidden || !it.isHidden }
        return Sorting.sort(filter.apply(base), s.sortBy, s.sortAscending, s.foldersFirst)
    }

    fun reload(silent: Boolean = false) {
        val p = provider ?: return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!silent) loading = true
            try {
                raw = p.list(path)
                error = null
            } catch (e: Exception) {
                if (!silent) raw = emptyList()
                error = e
            } finally {
                loading = false
            }
        }
    }

    fun open(dir: String) {
        selection = emptySet()
        filter = filter.copy(text = "")
        path = VPath.normalize(dir)
        reload()
    }

    /** Goes to the parent folder. Returns false when already at the provider root. */
    fun up(): Boolean {
        if (path == rootPath || !VPath.isWithin(path, rootPath) || path == "/") return false
        open(VPath.parent(path))
        return true
    }

    fun toggle(e: VfsEntry) {
        selection = if (e.path in selection) selection - e.path else selection + e.path
    }

    fun select(e: VfsEntry) { selection = setOf(e.path) }
    fun selectAll(list: List<VfsEntry>) { selection = list.map { it.path }.toSet() }
    fun clearSelection() { selection = emptySet() }

    fun selectedEntries(): List<VfsEntry> = raw.filter { it.path in selection }
    fun selectedLocations(): List<Location> = selection.map { Location(sourceId, it) }

    fun setSort(by: SortBy, asc: Boolean) = viewModelScope.launch { c.settings.setSort(by, asc) }
    fun setViewMode(v: ViewMode) = viewModelScope.launch { c.settings.setViewMode(v) }
    fun setShowHidden(v: Boolean) = viewModelScope.launch { c.settings.setShowHidden(v) }
    fun toggleFavorite(p: String) = viewModelScope.launch { c.settings.toggleFavorite(sourceId, p) }

    fun mkdir(name: String, onError: (Throwable) -> Unit) = viewModelScope.launch {
        runCatching { provider!!.mkdir(VPath.join(path, name)) }.onFailure(onError)
        reload(silent = true)
    }

    /** Creates a file from [template] and returns its path, or null on failure. */
    suspend fun createFile(name: String, template: FileTemplate, onError: (Throwable) -> Unit): String? {
        val target = VPath.join(path, name)
        return runCatching {
            provider!!.openWrite(target).use { it.write(template.content.toByteArray()) }
            target
        }.onFailure(onError).getOrNull().also { reload(silent = true) }
    }

    fun rename(e: VfsEntry, newName: String, onError: (Throwable) -> Unit) = viewModelScope.launch {
        runCatching { provider!!.rename(e.path, VPath.join(VPath.parent(e.path), newName)) }.onFailure(onError)
        selection = emptySet()
        reload(silent = true)
    }

    fun delete(items: List<Location> = selectedLocations()) {
        c.transfers.delete(items)
        selection = emptySet()
    }

    fun paste(items: List<Location>, move: Boolean) {
        c.transfers.copy(items, Location(sourceId, path), move)
    }

    fun moveToSafe(items: List<Location> = selectedLocations()) {
        c.transfers.copy(items, Location(ProviderRegistry.SAFE_ID, c.registry.safe.rootPath), move = true)
        selection = emptySet()
    }

    fun compress(items: List<Location>, fileName: String, format: ArchiveFormat, password: String?) {
        c.transfers.compress(items, Location(sourceId, VPath.join(path, fileName)), format, password)
        selection = emptySet()
    }

    /** Extracts an archive found in this folder into a new sibling folder. */
    fun extract(e: VfsEntry, password: String? = null) {
        val base = e.name.let { n -> ArchiveFormat.detect(n)?.let { f -> f.extensions.firstOrNull { n.lowercase().endsWith(".$it") }?.let { n.dropLast(it.length + 1) } } ?: n.substringBeforeLast('.') }
        val folder = VPath.uniqueName(base, names)
        c.transfers.extract(Location(sourceId, e.path), Location(sourceId, VPath.join(path, folder)), password)
    }

    /** For an opened archive: extracts everything next to the original archive file. */
    fun extractAllNextToOrigin(): Boolean {
        val (src, arcPath) = c.registry.archiveOrigin(sourceId) ?: return false
        val provider = runCatching { c.registry.get(src) }.getOrNull() ?: return false
        if (provider.readOnly) return false
        viewModelScope.launch {
            val siblings = runCatching { provider.list(VPath.parent(arcPath)).map { it.name }.toSet() }.getOrDefault(emptySet())
            val name = VPath.name(arcPath)
            val base = ArchiveFormat.detect(name)?.let { f -> f.extensions.firstOrNull { name.lowercase().endsWith(".$it") }?.let { name.dropLast(it.length + 1) } } ?: name
            c.transfers.extract(Location(src, arcPath), Location(src, VPath.join(VPath.parent(arcPath), VPath.uniqueName(base, siblings))))
        }
        return true
    }

    suspend fun folderSize(e: VfsEntry): Long {
        val p = provider ?: return 0
        suspend fun walk(x: VfsEntry): Long = if (!x.isDirectory) x.size else p.list(x.path).sumOf { walk(it) }
        return runCatching { walk(e) }.getOrDefault(0)
    }
}
