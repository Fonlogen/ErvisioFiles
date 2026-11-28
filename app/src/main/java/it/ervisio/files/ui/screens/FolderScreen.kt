package it.ervisio.files.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import it.ervisio.files.R
import it.ervisio.files.data.ViewMode
import it.ervisio.files.domain.Location
import it.ervisio.files.ui.AppStateViewModel
import it.ervisio.files.ui.ClipboardContent
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.LocalPicker
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.containerFactory
import it.ervisio.files.ui.components.CompressDialog
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileGridCell
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.ui.components.FilterBar
import it.ervisio.files.ui.components.LocalFileDisplay
import it.ervisio.files.ui.components.NewFileDialog
import it.ervisio.files.ui.components.PropertiesDialog
import it.ervisio.files.ui.components.RenameDialog
import it.ervisio.files.ui.components.TextInputDialog
import it.ervisio.files.ui.components.errorText
import it.ervisio.files.ui.components.nameError
import it.ervisio.files.ui.components.thumbModel
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import it.ervisio.files.vfs.archive.ArchiveFormat
import kotlinx.coroutines.launch

private sealed interface FolderDialog {
    data object NewFolder : FolderDialog
    data object NewFile : FolderDialog
    data class Rename(val entry: VfsEntry) : FolderDialog
    data class Delete(val items: List<Location>) : FolderDialog
    data class Compress(val items: List<Location>, val defaultName: String) : FolderDialog
    data class Properties(val entry: VfsEntry) : FolderDialog
}

/** Callbacks a folder screen needs from the navigation host. */
class FolderActions(
    val onBack: () -> Unit,
    val navigate: (String) -> Unit,
    val openFile: (String, VfsEntry) -> Unit,
    val shareFiles: (List<Location>) -> Unit,
    /** Opens [archive] (asking for a password if needed) and then runs the callback with its provider id. */
    val withArchive: (Location, (String) -> Unit) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderScreen(sourceId: String, startPath: String, appState: AppStateViewModel, actions: FolderActions) {
    val c = LocalContainer.current
    val vm: FolderViewModel = viewModel(key = "folder:$sourceId:$startPath", factory = containerFactory { FolderViewModel(it, sourceId, startPath) })
    val settings by vm.settings.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val picker = LocalPicker.current
    val entries = vm.visible(settings).let { list -> if (picker != null) list.filter { it.isDirectory || picker.accepts(it.name) } else list }
    val selecting = vm.selection.isNotEmpty()
    var dialog by remember { mutableStateOf<FolderDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var folderSize by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val showExt = LocalFileDisplay.current.showExtensions
    val toastErr: (Throwable) -> Unit = { e -> appState.toastError(e) }

    LaunchedEffect(vm.path, vm.loading) {
        if (!vm.loading) {
            val pos = vm.scrollPositions[vm.path] ?: 0
            if (settings.viewMode == ViewMode.LIST) listState.scrollToItem(pos) else gridState.scrollToItem(pos)
        }
    }
    fun openDir(path: String) {
        vm.scrollPositions[vm.path] = if (settings.viewMode == ViewMode.LIST) listState.firstVisibleItemIndex else gridState.firstVisibleItemIndex
        vm.open(path)
    }

    BackHandler(enabled = selecting || searching || vm.path != vm.rootPath) {
        when {
            selecting -> vm.clearSelection()
            searching -> { searching = false; vm.filter = vm.filter.copy(text = "") }
            !vm.up() -> actions.onBack()
        }
    }

    fun click(e: VfsEntry) {
        when {
            selecting -> vm.toggle(e)
            e.isDirectory -> openDir(e.path)
            else -> actions.openFile(sourceId, e)
        }
    }

    fun extract(e: VfsEntry) = actions.withArchive(Location(sourceId, e.path)) { vm.extract(e) }

    /** Actions shared by the per-row ⋮ menu and the selection bar. */
    @Composable
    fun EntryMenuItems(e: VfsEntry, close: () -> Unit) {
        val loc = listOf(Location(sourceId, e.path))
        DropdownMenuItem(text = { Text(stringResource(R.string.open)) }, onClick = { close(); click(e) })
        if (!vm.readOnly) DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { close(); dialog = FolderDialog.Rename(e) })
        DropdownMenuItem(text = { Text(stringResource(if (vm.isArchive) R.string.extract_to else R.string.copy)) }, onClick = {
            close(); appState.clipboard = ClipboardContent(loc, move = false); appState.toast(R.string.choose_destination)
        })
        if (!vm.readOnly) DropdownMenuItem(text = { Text(stringResource(R.string.move)) }, onClick = {
            close(); appState.clipboard = ClipboardContent(loc, move = true); appState.toast(R.string.choose_destination)
        })
        if (!e.isDirectory) DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = { close(); actions.shareFiles(loc) })
        if (!vm.readOnly && !e.isDirectory && ArchiveFormat.isArchive(e.name)) DropdownMenuItem(text = { Text(stringResource(R.string.extract_here)) }, onClick = { close(); extract(e) })
        if (!vm.readOnly) DropdownMenuItem(text = { Text(stringResource(R.string.compress)) }, onClick = {
            close(); dialog = FolderDialog.Compress(loc, e.name.substringBeforeLast('.').ifEmpty { e.name })
        })
        if (!vm.isArchive) DropdownMenuItem(
            text = { Text(stringResource(if ("$sourceId|${e.path}" in favorites) R.string.remove_favorite else R.string.add_favorite)) },
            onClick = { close(); vm.toggleFavorite(e.path) },
        )
        DropdownMenuItem(text = { Text(stringResource(R.string.info)) }, onClick = {
            close(); folderSize = null; dialog = FolderDialog.Properties(e)
            if (e.isDirectory) scope.launch { folderSize = vm.folderSize(e) }
        })
        if (!vm.readOnly) DropdownMenuItem(text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }, onClick = { close(); dialog = FolderDialog.Delete(loc) })
    }

    Scaffold(
        topBar = {
            if (selecting) {
                val single = vm.selectedEntries().singleOrNull()
                TopAppBar(
                    title = { Text(pluralStringResource(R.plurals.selected_count, vm.selection.size, vm.selection.size)) },
                    navigationIcon = { IconButton(onClick = vm::clearSelection) { Icon(Icons.Filled.Close, stringResource(R.string.clear_selection)) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    actions = {
                        if (picker != null && !picker.folder) {
                            TextButton(onClick = { picker.deliver(vm.selectedLocations()) }) { Text(stringResource(R.string.pick_attach)) }
                        } else {
                            if (single != null && !vm.readOnly) IconButton(onClick = { dialog = FolderDialog.Rename(single) }) {
                                Icon(Icons.Outlined.DriveFileRenameOutline, stringResource(R.string.rename))
                            }
                            IconButton(onClick = { actions.shareFiles(vm.selectedLocations()); vm.clearSelection() }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                            IconButton(onClick = { appState.clipboard = ClipboardContent(vm.selectedLocations(), move = false); vm.clearSelection(); appState.toast(R.string.choose_destination) }) {
                                Icon(if (vm.isArchive) Icons.Outlined.Unarchive else Icons.Outlined.ContentCopy, stringResource(if (vm.isArchive) R.string.extract_to else R.string.copy))
                            }
                            if (!vm.readOnly) IconButton(onClick = { dialog = FolderDialog.Delete(vm.selectedLocations()) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options)) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    if (!vm.readOnly) DropdownMenuItem(text = { Text(stringResource(R.string.move)) }, onClick = {
                                        menu = false; appState.clipboard = ClipboardContent(vm.selectedLocations(), move = true); vm.clearSelection(); appState.toast(R.string.choose_destination)
                                    })
                                    if (!vm.readOnly) DropdownMenuItem(text = { Text(stringResource(R.string.compress)) }, onClick = {
                                        menu = false
                                        dialog = FolderDialog.Compress(vm.selectedLocations(), single?.name?.substringBeforeLast('.') ?: VPath.name(vm.path).ifEmpty { "Archive" })
                                    })
                                    if (single != null && !vm.readOnly && ArchiveFormat.isArchive(single.name)) DropdownMenuItem(
                                        text = { Text(stringResource(R.string.extract_here)) }, onClick = { menu = false; extract(single); vm.clearSelection() },
                                    )
                                    if (single != null && !vm.isArchive) DropdownMenuItem(
                                        text = { Text(stringResource(if ("$sourceId|${single.path}" in favorites) R.string.remove_favorite else R.string.add_favorite)) },
                                        onClick = { menu = false; vm.toggleFavorite(single.path); vm.clearSelection() },
                                    )
                                    if (!vm.isSafe && !vm.readOnly) DropdownMenuItem(text = { Text(stringResource(R.string.move_to_safe)) }, onClick = { menu = false; vm.moveToSafe() })
                                    if (!vm.isRemote && !vm.isArchive) DropdownMenuItem(text = { Text(stringResource(R.string.share_wifi)) }, onClick = {
                                        menu = false; appState.pendingLanShare = vm.selectedLocations(); vm.clearSelection(); actions.navigate(Routes.SHARE)
                                    })
                                    if (single != null) DropdownMenuItem(text = { Text(stringResource(R.string.info)) }, onClick = {
                                        menu = false; folderSize = null; dialog = FolderDialog.Properties(single)
                                        if (single.isDirectory) scope.launch { folderSize = vm.folderSize(single) }
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.select_all)) }, onClick = { menu = false; vm.selectAll(entries) })
                                }
                            }
                        }
                    },
                )
            } else {
                Column {
                    TopAppBar(
                        title = {
                            if (searching) TextField(
                                value = vm.filter.text, onValueChange = { vm.filter = vm.filter.copy(text = it) },
                                placeholder = { Text(stringResource(R.string.filter_in_folder)) },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                            ) else Text(if (vm.path == vm.rootPath) folderTitle(vm) else VPath.name(vm.path), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        navigationIcon = {
                            IconButton(onClick = { if (searching) { searching = false; vm.filter = vm.filter.copy(text = "") } else if (!vm.up()) actions.onBack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                            }
                        },
                        actions = {
                            if (vm.isArchive) IconButton(onClick = { if (vm.extractAllNextToOrigin()) appState.toast(R.string.extracting) }) {
                                Icon(Icons.Outlined.Unarchive, stringResource(R.string.extract_all))
                            }
                            if (!searching) IconButton(onClick = { searching = true }) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
                            IconButton(onClick = { vm.setViewMode(if (settings.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST) }) {
                                Icon(if (settings.viewMode == ViewMode.LIST) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.ViewList, stringResource(R.string.change_view))
                            }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options)) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    if (!vm.readOnly) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.new_folder)) }, onClick = { menu = false; dialog = FolderDialog.NewFolder })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.new_file)) }, onClick = { menu = false; dialog = FolderDialog.NewFile })
                                    }
                                    DropdownMenuItem(text = { Text(stringResource(if (settings.showHidden) R.string.hide_hidden else R.string.show_hidden)) }, onClick = { menu = false; vm.setShowHidden(!settings.showHidden) })
                                    if (!vm.isArchive) DropdownMenuItem(
                                        text = { Text(stringResource(if ("$sourceId|${vm.path}" in favorites) R.string.remove_folder_favorite else R.string.add_folder_favorite)) },
                                        onClick = { menu = false; vm.toggleFavorite(vm.path) },
                                    )
                                    DropdownMenuItem(text = { Text(stringResource(R.string.refresh)) }, onClick = { menu = false; vm.reload() })
                                    if (entries.isNotEmpty()) DropdownMenuItem(text = { Text(stringResource(R.string.select_all)) }, onClick = { menu = false; vm.selectAll(entries) })
                                }
                            }
                        },
                    )
                    Breadcrumbs(vm, onOpen = { openDir(it) })
                    FilterBar(settings.sortBy, settings.sortAscending, { by, asc -> vm.setSort(by, asc) }, vm.filter, { vm.filter = it })
                }
            }
        },
        bottomBar = {
            val clip = appState.clipboard
            when {
                picker?.folder == true && !vm.isArchive -> BottomAppBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(stringResource(R.string.pick_folder_hint), modifier = Modifier.weight(1f).padding(start = 16.dp), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { picker.deliver(listOf(Location(sourceId, vm.path))) }, modifier = Modifier.padding(end = 12.dp)) { Text(stringResource(R.string.pick_use_folder)) }
                }
                clip != null && !selecting && !vm.readOnly -> BottomAppBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(
                        pluralStringResource(if (clip.move) R.plurals.move_n else R.plurals.copy_n, clip.items.size, clip.items.size),
                        modifier = Modifier.weight(1f).padding(start = 16.dp), style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { appState.clipboard = null }) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = { vm.paste(clip.items, clip.move); appState.clipboard = null }, modifier = Modifier.padding(end = 12.dp)) {
                        Text(stringResource(if (clip.move) R.string.move_here else R.string.paste_here))
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selecting && appState.clipboard == null && vm.error == null && !vm.readOnly && picker == null) {
                Box {
                    FloatingActionButton(onClick = { addMenu = true }, containerColor = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(Icons.Filled.Add, stringResource(R.string.new_item))
                    }
                    DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.new_folder)) }, leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) },
                            onClick = { addMenu = false; dialog = FolderDialog.NewFolder },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.new_file)) }, leadingIcon = { Icon(Icons.Outlined.NoteAdd, null) },
                            onClick = { addMenu = false; dialog = FolderDialog.NewFile },
                        )
                    }
                }
            }
        },
    ) { inner ->
        PullToRefreshBox(
            isRefreshing = vm.loading && vm.raw.isNotEmpty(),
            onRefresh = { vm.reload() },
            modifier = Modifier.fillMaxSize().padding(inner),
        ) {
            when {
                vm.loading && vm.raw.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                vm.error != null && vm.raw.isEmpty() -> EmptyState(
                    if (vm.isRemote) Icons.Outlined.CloudOff else Icons.Outlined.FolderOpen,
                    stringResource(R.string.cannot_open_folder), errorText(vm.error),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.reload() }) { Text(stringResource(R.string.retry)) }
                        if (vm.isRemote) Button(onClick = { actions.navigate(Routes.connection(sourceId)) }) { Text(stringResource(R.string.edit_connection)) }
                    }
                }
                entries.isEmpty() -> EmptyState(Icons.Outlined.FolderOpen, stringResource(if (vm.filter.isActive) R.string.no_results else R.string.empty_folder))
                settings.viewMode == ViewMode.GRID -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp), state = gridState,
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 88.dp),
                ) {
                    items(entries, key = { it.path }) { e ->
                        FileGridCell(e, thumbModel(e, vm.provider?.localFile(e.path), sourceId), e.path in vm.selection, onClick = { click(e) }, onLongClick = { vm.toggle(e) })
                    }
                }
                else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(entries, key = { it.path }) { e ->
                        FileRow(
                            e, thumbModel(e, vm.provider?.localFile(e.path), sourceId), e.path in vm.selection,
                            favorite = "$sourceId|${e.path}" in favorites,
                            onClick = { click(e) }, onLongClick = { vm.toggle(e) },
                            menu = if (selecting || picker != null) null else { close -> EntryMenuItems(e, close) },
                        )
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        FolderDialog.NewFolder -> TextInputDialog(
            title = stringResource(R.string.new_folder), confirm = stringResource(R.string.create),
            validate = { n -> nameError(n, vm.names) },
            onDismiss = { dialog = null },
            onConfirm = { vm.mkdir(it, toastErr); dialog = null },
        )
        FolderDialog.NewFile -> NewFileDialog(
            existing = vm.names,
            onDismiss = { dialog = null },
            onConfirm = { name, template ->
                dialog = null
                scope.launch { vm.createFile(name, template, toastErr)?.let { actions.navigate(Routes.editor(sourceId, it)) } }
            },
        )
        is FolderDialog.Rename -> RenameDialog(
            d.entry, vm.names, showExt,
            onDismiss = { dialog = null },
            onConfirm = { if (it != d.entry.name) vm.rename(d.entry, it, toastErr); dialog = null },
        )
        is FolderDialog.Delete -> {
            val n = d.items.size
            ConfirmDialog(
                title = pluralStringResource(R.plurals.delete_n_title, n, n),
                message = stringResource(if (vm.isRemote) R.string.delete_remote_message else R.string.delete_local_message),
                confirm = stringResource(R.string.delete), destructive = true,
                onDismiss = { dialog = null },
                onConfirm = { vm.delete(d.items); dialog = null },
            )
        }
        is FolderDialog.Compress -> CompressDialog(
            d.defaultName, vm.names,
            onDismiss = { dialog = null },
            onConfirm = { name, format, pw -> vm.compress(d.items, name, format, pw); dialog = null },
        )
        is FolderDialog.Properties -> PropertiesDialog(
            d.entry,
            location = (c.connections.get(sourceId)?.let { "${it.protocol.label} · ${it.host}" } ?: if (vm.isArchive) c.registry.get(sourceId).displayName else "") +
                VPath.parent(d.entry.path),
            folderSize = folderSize,
            onDismiss = { dialog = null; vm.clearSelection() },
        )
        null -> {}
    }
}

@Composable
private fun folderTitle(vm: FolderViewModel): String = when {
    vm.isSafe -> stringResource(R.string.safe_folder)
    vm.sourceId == it.ervisio.files.vfs.LocalFileProvider.ID -> storageName(vm.path)
    else -> vm.provider?.displayName ?: ""
}

@Composable
fun storageName(path: String): String {
    val primary = LocalContainer.current.media.primaryRoot().absolutePath
    return if (path == primary || path == "/") stringResource(R.string.internal_storage) else VPath.name(path)
}

@Composable
private fun Breadcrumbs(vm: FolderViewModel, onOpen: (String) -> Unit) {
    val segments = VPath.segments(vm.path, vm.rootPath)
    val scroll = rememberScrollState()
    LaunchedEffect(vm.path) { scroll.animateScrollTo(scroll.maxValue) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val badge = when {
            vm.isRemote -> LocalContainer.current.connections.get(vm.sourceId)?.protocol?.label
            vm.isArchive -> stringResource(R.string.archive_badge)
            else -> null
        }
        if (badge != null) Text(
            badge, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(end = 8.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        )
        TextButton(onClick = { onOpen(vm.rootPath) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(folderTitle(vm), style = MaterialTheme.typography.bodyMedium, color = if (segments.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        segments.forEachIndexed { i, (name, p) ->
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { onOpen(p) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, color = if (i == segments.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
