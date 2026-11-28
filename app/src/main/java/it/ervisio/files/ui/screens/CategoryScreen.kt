package it.ervisio.files.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import it.ervisio.files.R
import it.ervisio.files.data.Settings
import it.ervisio.files.data.SortBy
import it.ervisio.files.data.ViewMode
import it.ervisio.files.domain.AppInfo
import it.ervisio.files.domain.Category
import it.ervisio.files.domain.FileFilter
import it.ervisio.files.domain.Format
import it.ervisio.files.domain.Location
import it.ervisio.files.domain.Sorting
import it.ervisio.files.domain.TypeFilter
import it.ervisio.files.ui.AppStateViewModel
import it.ervisio.files.ui.ClipboardContent
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.LocalPicker
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileGridCell
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.ui.components.FilterBar
import it.ervisio.files.ui.components.LocalFileDisplay
import it.ervisio.files.ui.components.RenameDialog
import it.ervisio.files.ui.components.thumbModel
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private fun Set<String>.toggle(p: String) = if (p in this) this - p else this + p

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(category: Category, appState: AppStateViewModel, actions: FolderActions) {
    val c = LocalContainer.current
    val settings by c.settings.settings.collectAsState(initial = Settings())
    var items by remember { mutableStateOf<List<VfsEntry>?>(null) }
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf<List<String>?>(null) }
    var renaming by remember { mutableStateOf<VfsEntry?>(null) }
    var filter by remember { mutableStateOf(FileFilter()) }
    var menu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val picker = LocalPicker.current

    suspend fun load() {
        if (category == Category.APPS) apps = withContext(Dispatchers.IO) { c.media.userApps() }
        else items = c.media.category(category)
    }
    LaunchedEffect(category) {
        load()
        c.transfers.completed.collect { load() }
    }
    val sorted = items?.let { list ->
        Sorting.sort(filter.apply(list.filter { e -> (settings.showHidden || !e.isHidden) && (picker == null || picker.accepts(e.name)) }), settings.sortBy, settings.sortAscending, false)
    }
    val types = if (category == Category.DOWNLOADS || category == Category.DOCUMENTS) TypeFilter.entries.filter { it != TypeFilter.FOLDERS } else listOf(TypeFilter.ALL)

    fun open(e: VfsEntry) {
        when {
            selection.isNotEmpty() -> selection = selection.toggle(e.path)
            else -> actions.openFile(LocalFileProvider.ID, e)
        }
    }

    Scaffold(
        topBar = {
            Column {
                if (selection.isNotEmpty()) TopAppBar(
                    title = { Text(pluralStringResource(R.plurals.selected_count, selection.size, selection.size)) },
                    navigationIcon = { IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Filled.Close, stringResource(R.string.clear_selection)) } },
                    actions = {
                        val locs = selection.map { Location(LocalFileProvider.ID, it) }
                        if (picker != null) {
                            androidx.compose.material3.TextButton(onClick = { picker.deliver(locs) }) { Text(stringResource(R.string.pick_attach)) }
                        } else {
                            val single = sorted?.firstOrNull { it.path == selection.singleOrNull() }
                            if (single != null) IconButton(onClick = { renaming = single }) { Icon(Icons.Outlined.DriveFileRenameOutline, stringResource(R.string.rename)) }
                            IconButton(onClick = { actions.shareFiles(locs); selection = emptySet() }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                            IconButton(onClick = { appState.clipboard = ClipboardContent(locs, false); selection = emptySet(); appState.toast(R.string.choose_destination) }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.copy)) }
                            IconButton(onClick = { confirmDelete = selection.toList() }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options)) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.move)) }, onClick = { menu = false; appState.clipboard = ClipboardContent(locs, true); selection = emptySet(); appState.toast(R.string.choose_destination) })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.select_all)) }, onClick = { menu = false; selection = sorted.orEmpty().map { it.path }.toSet() })
                                }
                            }
                        }
                    },
                ) else TopAppBar(
                    title = { Text(stringResource(category.labelRes())) },
                    navigationIcon = { IconButton(onClick = actions.onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                )
                if (category != Category.APPS) FilterBar(
                    settings.sortBy, settings.sortAscending, { by, asc -> scope.launch { c.settings.setSort(by, asc) } },
                    filter, { filter = it }, types = types,
                )
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (category == Category.APPS) {
                val list = apps?.let { a ->
                    when (settings.sortBy) {
                        SortBy.SIZE -> a.sortedBy { it.size }
                        SortBy.DATE -> a.sortedBy { it.installed }
                        else -> a.sortedBy { it.label.lowercase() }
                    }.let { if (settings.sortAscending) it else it.reversed() }
                }
                if (list == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else if (list.isEmpty()) EmptyState(Icons.Outlined.Inbox, stringResource(R.string.no_apps))
                else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        FilterBar(settings.sortBy, settings.sortAscending, { by, asc -> scope.launch { c.settings.setSort(by, asc) } }, FileFilter(), {}, types = listOf(TypeFilter.ALL))
                    }
                    items(list, key = { it.packageName }) { app ->
                        AppRow(app, onUninstall = {
                            context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }, onBackup = {
                            scope.launch {
                                val dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                                val target = File(dl, "${app.label.replace(Regex("[^A-Za-z0-9 ._-]"), "_")}.apk")
                                runCatching { withContext(Dispatchers.IO) { File(app.apkPath).copyTo(target, overwrite = true) } }
                                    .onSuccess { appState.toast(R.string.apk_saved) }
                                    .onFailure { appState.toastError(it) }
                            }
                        })
                    }
                }
            } else {
                val list = sorted
                val grid = category == Category.IMAGES || category == Category.VIDEOS || settings.viewMode == ViewMode.GRID
                if (list == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
                else if (list.isEmpty()) EmptyState(Icons.Outlined.Inbox, stringResource(if (filter.isActive) R.string.no_results else R.string.no_files_in, stringResource(category.labelRes())))
                else if (grid) LazyVerticalGrid(columns = GridCells.Adaptive(112.dp), contentPadding = PaddingValues(8.dp)) {
                    items(list, key = { it.path }) { e ->
                        FileGridCell(e, thumbModel(e, File(e.path), null), e.path in selection, onClick = { open(e) }, onLongClick = { selection = selection.toggle(e.path) })
                    }
                } else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(list, key = { it.path }) { e ->
                        FileRow(
                            e, thumbModel(e, File(e.path), null), e.path in selection,
                            onClick = { open(e) }, onLongClick = { selection = selection.toggle(e.path) },
                            menu = if (selection.isNotEmpty() || picker != null) null else { close ->
                                DropdownMenuItem(text = { Text(stringResource(R.string.open)) }, onClick = { close(); open(e) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.open_folder)) }, onClick = { close(); actions.navigate(Routes.folder(LocalFileProvider.ID, VPath.parent(e.path))) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = { close(); renaming = e })
                                DropdownMenuItem(text = { Text(stringResource(R.string.share)) }, onClick = { close(); actions.shareFiles(listOf(Location(LocalFileProvider.ID, e.path))) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }, onClick = { close(); confirmDelete = listOf(e.path) })
                            },
                        )
                    }
                }
            }
        }
    }
    confirmDelete?.let { paths ->
        ConfirmDialog(
            pluralStringResource(R.plurals.delete_n_title, paths.size, paths.size), stringResource(R.string.delete_local_message), stringResource(R.string.delete), destructive = true,
            onDismiss = { confirmDelete = null },
            onConfirm = { c.transfers.delete(paths.map { Location(LocalFileProvider.ID, it) }); selection = emptySet(); confirmDelete = null },
        )
    }
    renaming?.let { e ->
        RenameDialog(
            e, File(e.path).parentFile?.list()?.toSet() ?: emptySet(), LocalFileDisplay.current.showExtensions,
            onDismiss = { renaming = null },
            onConfirm = { n ->
                renaming = null; selection = emptySet()
                scope.launch {
                    runCatching { c.registry.local.rename(e.path, VPath.join(VPath.parent(e.path), n)) }.onFailure { appState.toastError(it) }
                    load()
                }
            },
        )
    }
}

@Composable
private fun AppRow(app: AppInfo, onUninstall: () -> Unit, onBackup: () -> Unit) {
    val entry = VfsEntry(app.label, app.apkPath, false, app.size, app.installed)
    FileRow(
        entry, null, false,
        subtitle = "${Format.size(app.size)} · ${app.packageName}",
        onClick = {}, onLongClick = {},
        leading = app.icon?.let { d -> { Image(remember(d) { d.toBitmap(96, 96).asImageBitmap() }, null, Modifier.size(44.dp)) } },
        menu = { close ->
            DropdownMenuItem(text = { Text(stringResource(R.string.uninstall)) }, onClick = { close(); onUninstall() })
            DropdownMenuItem(text = { Text(stringResource(R.string.save_apk)) }, onClick = { close(); onBackup() })
        },
    )
}
