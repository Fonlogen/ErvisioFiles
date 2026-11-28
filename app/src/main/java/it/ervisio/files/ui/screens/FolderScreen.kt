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
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import it.ervisio.files.data.SortBy
import it.ervisio.files.data.ViewMode
import it.ervisio.files.domain.FileKind
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.domain.Location
import it.ervisio.files.ui.AppStateViewModel
import it.ervisio.files.ui.ClipboardContent
import it.ervisio.files.ui.FileOpener
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.containerFactory
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileGridCell
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.ui.components.PropertiesDialog
import it.ervisio.files.ui.components.TextInputDialog
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.launch

private sealed interface FolderDialog {
    data object NewFolder : FolderDialog
    data class Rename(val entry: VfsEntry) : FolderDialog
    data object Delete : FolderDialog
    data object Compress : FolderDialog
    data class Properties(val entry: VfsEntry) : FolderDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderScreen(
    sourceId: String,
    startPath: String,
    appState: AppStateViewModel,
    onBack: () -> Unit,
    navigate: (String) -> Unit,
    openFile: (String, VfsEntry) -> Unit,
    shareFiles: (List<Location>) -> Unit,
) {
    val c = LocalContainer.current
    val vm: FolderViewModel = viewModel(key = "folder:$sourceId:$startPath", factory = containerFactory { FolderViewModel(it, sourceId, startPath) })
    val settings by vm.settings.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val entries = vm.visible(settings)
    val selecting = vm.selection.isNotEmpty()
    var dialog by remember { mutableStateOf<FolderDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var folderSize by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    // Restore scroll when entering a folder.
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
            searching -> { searching = false; vm.filter = "" }
            !vm.up() -> onBack()
        }
    }

    fun click(e: VfsEntry) {
        if (selecting) vm.toggle(e)
        else if (e.isDirectory) openDir(e.path)
        else openFile(sourceId, e)
    }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text("${vm.selection.size} selezionati") },
                    navigationIcon = { IconButton(onClick = vm::clearSelection) { Icon(Icons.Filled.Close, "Annulla selezione") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    actions = {
                        IconButton(onClick = { shareFiles(vm.selectedLocations()); vm.clearSelection() }) { Icon(Icons.Outlined.Share, "Condividi") }
                        IconButton(onClick = { appState.clipboard = ClipboardContent(vm.selectedLocations(), move = false); vm.clearSelection(); appState.toast("Scegli dove incollare") }) {
                            Icon(Icons.Outlined.ContentCopy, "Copia")
                        }
                        IconButton(onClick = { dialog = FolderDialog.Delete }) { Icon(Icons.Outlined.Delete, "Elimina") }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Altre opzioni") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                val single = vm.selectedEntries().singleOrNull()
                                DropdownMenuItem(text = { Text("Sposta") }, onClick = {
                                    menu = false; appState.clipboard = ClipboardContent(vm.selectedLocations(), move = true); vm.clearSelection(); appState.toast("Scegli la cartella di destinazione")
                                })
                                if (single != null) DropdownMenuItem(text = { Text("Rinomina") }, onClick = { menu = false; dialog = FolderDialog.Rename(single) })
                                DropdownMenuItem(text = { Text("Comprimi (zip)") }, onClick = { menu = false; dialog = FolderDialog.Compress })
                                if (single != null && single.extension == "zip") DropdownMenuItem(text = { Text("Estrai qui") }, onClick = { menu = false; vm.extract(single); vm.clearSelection() })
                                if (single != null) DropdownMenuItem(text = { Text(if ("$sourceId|${single.path}" in favorites) "Rimuovi dai preferiti" else "Aggiungi ai preferiti") }, onClick = {
                                    menu = false; vm.toggleFavorite(single.path); vm.clearSelection()
                                })
                                if (!vm.isSafe) DropdownMenuItem(text = { Text("Sposta in Cartella protetta") }, onClick = { menu = false; vm.moveToSafe() })
                                if (!vm.isRemote) DropdownMenuItem(text = { Text("Condividi via Wi-Fi") }, onClick = {
                                    menu = false; appState.pendingLanShare = vm.selectedLocations(); vm.clearSelection(); navigate(Routes.SHARE)
                                })
                                if (single != null) DropdownMenuItem(text = { Text("Informazioni") }, onClick = {
                                    menu = false; folderSize = null; dialog = FolderDialog.Properties(single)
                                    if (single.isDirectory) scope.launch { folderSize = vm.folderSize(single) }
                                })
                                DropdownMenuItem(text = { Text("Seleziona tutto") }, onClick = { menu = false; vm.selectAll(entries) })
                            }
                        }
                    },
                )
            } else {
                Column {
                    TopAppBar(
                        title = {
                            if (searching) TextField(
                                value = vm.filter, onValueChange = { vm.filter = it }, placeholder = { Text("Filtra in questa cartella") },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                            ) else Text(vm.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        navigationIcon = {
                            IconButton(onClick = { if (searching) { searching = false; vm.filter = "" } else if (!vm.up()) onBack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro")
                            }
                        },
                        actions = {
                            if (!searching) IconButton(onClick = { searching = true }) { Icon(Icons.Outlined.Search, "Cerca") }
                            IconButton(onClick = { vm.setViewMode(if (settings.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST) }) {
                                Icon(if (settings.viewMode == ViewMode.LIST) Icons.Outlined.GridView else Icons.Outlined.ViewList, "Cambia visualizzazione")
                            }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Altre opzioni") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Nuova cartella") }, onClick = { menu = false; dialog = FolderDialog.NewFolder })
                                    DropdownMenuItem(text = { Text(if (settings.showHidden) "Nascondi file nascosti" else "Mostra file nascosti") }, onClick = { menu = false; vm.setShowHidden(!settings.showHidden) })
                                    DropdownMenuItem(text = { Text(if ("$sourceId|${vm.path}" in favorites) "Rimuovi cartella dai preferiti" else "Aggiungi cartella ai preferiti") }, onClick = { menu = false; vm.toggleFavorite(vm.path) })
                                    DropdownMenuItem(text = { Text("Aggiorna") }, onClick = { menu = false; vm.reload() })
                                    if (entries.isNotEmpty()) DropdownMenuItem(text = { Text("Seleziona tutto") }, onClick = { menu = false; vm.selectAll(entries) })
                                }
                            }
                        },
                    )
                    Breadcrumbs(vm, onOpen = { openDir(it) })
                    SortRow(settings.sortBy, settings.sortAscending, onSort = { by, asc -> vm.setSort(by, asc) })
                }
            }
        },
        bottomBar = {
            val clip = appState.clipboard
            if (clip != null && !selecting) {
                BottomAppBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(
                        "${if (clip.move) "Sposta" else "Copia"} ${clip.items.size} ${if (clip.items.size == 1) "elemento" else "elementi"}",
                        modifier = Modifier.weight(1f).padding(start = 16.dp), style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { appState.clipboard = null }) { Text("Annulla") }
                    Button(onClick = { vm.paste(clip.items, clip.move); appState.clipboard = null }, modifier = Modifier.padding(end = 12.dp)) {
                        Text(if (clip.move) "Sposta qui" else "Incolla qui")
                    }
                }
            }
        },
        floatingActionButton = {
            if (!selecting && appState.clipboard == null && vm.error == null) {
                FloatingActionButton(onClick = { dialog = FolderDialog.NewFolder }, containerColor = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(Icons.Filled.CreateNewFolder, "Nuova cartella")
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
                    "Impossibile aprire la cartella", vm.error,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.reload() }) { Text("Riprova") }
                        if (vm.isRemote) Button(onClick = { navigate(Routes.connection(sourceId)) }) { Text("Modifica connessione") }
                    }
                }
                entries.isEmpty() -> EmptyState(Icons.Outlined.FolderOpen, if (vm.filter.isNotBlank()) "Nessun risultato" else "Cartella vuota")
                settings.viewMode == ViewMode.GRID -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp), state = gridState,
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 88.dp),
                ) {
                    items(entries, key = { it.path }) { e ->
                        FileGridCell(e, vm.provider?.localFile(e.path), e.path in vm.selection, onClick = { click(e) }, onLongClick = { vm.toggle(e) })
                    }
                }
                else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(entries, key = { it.path }) { e ->
                        FileRow(
                            e, vm.provider?.localFile(e.path), e.path in vm.selection,
                            favorite = "$sourceId|${e.path}" in favorites,
                            onClick = { click(e) }, onLongClick = { vm.toggle(e) },
                        )
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        FolderDialog.NewFolder -> TextInputDialog(
            title = "Nuova cartella", initial = "", confirm = "Crea",
            validate = { n -> if (!VPath.isValidName(n)) "Nome non valido" else if (vm.raw.any { it.name == n }) "Esiste già un elemento con questo nome" else null },
            onDismiss = { dialog = null },
            onConfirm = { vm.mkdir(it) { e -> appState.toast(e) }; dialog = null },
        )
        is FolderDialog.Rename -> TextInputDialog(
            title = "Rinomina", initial = d.entry.name, confirm = "Rinomina",
            validate = { n -> if (!VPath.isValidName(n)) "Nome non valido" else if (n != d.entry.name && vm.raw.any { it.name == n }) "Esiste già un elemento con questo nome" else null },
            onDismiss = { dialog = null },
            onConfirm = { if (it != d.entry.name) vm.rename(d.entry, it) { e -> appState.toast(e) }; dialog = null },
        )
        FolderDialog.Delete -> {
            val n = vm.selection.size
            ConfirmDialog(
                title = "Eliminare $n ${if (n == 1) "elemento" else "elementi"}?",
                message = if (vm.isRemote) "Gli elementi verranno eliminati definitivamente dal server." else "Gli elementi verranno eliminati definitivamente dal dispositivo.",
                confirm = "Elimina", destructive = true,
                onDismiss = { dialog = null },
                onConfirm = { vm.delete(); dialog = null },
            )
        }
        FolderDialog.Compress -> TextInputDialog(
            title = "Comprimi", initial = (vm.selectedEntries().singleOrNull()?.name?.substringBeforeLast('.') ?: "Archivio") + ".zip",
            label = "Nome dell'archivio", confirm = "Comprimi",
            onDismiss = { dialog = null },
            onConfirm = { vm.compress(it); dialog = null },
        )
        is FolderDialog.Properties -> PropertiesDialog(
            d.entry,
            location = (if (vm.isRemote) c.connections.get(sourceId)?.uri?.substringBefore(VPath.normalize(c.connections.get(sourceId)?.path ?: "/")).orEmpty() else "") + VPath.parent(d.entry.path),
            folderSize = folderSize,
            onDismiss = { dialog = null; vm.clearSelection() },
        )
        null -> {}
    }
}

@Composable
private fun Breadcrumbs(vm: FolderViewModel, onOpen: (String) -> Unit) {
    val segments = VPath.segments(vm.path, vm.rootPath)
    val scroll = rememberScrollState()
    LaunchedEffect(vm.path) { scroll.animateScrollTo(scroll.maxValue) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (vm.isRemote) {
            val proto = LocalContainer.current.connections.get(vm.sourceId)?.protocol?.label ?: ""
            Text(
                proto, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(end = 8.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        TextButton(onClick = { onOpen(vm.rootPath) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(vm.provider?.displayName ?: "", style = MaterialTheme.typography.bodyMedium, color = if (segments.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        segments.forEachIndexed { i, (name, p) ->
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { onOpen(p) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, color = if (i == segments.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SortRow(by: SortBy, asc: Boolean, onSort: (SortBy, Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            FilterChip(
                selected = true, onClick = { open = true },
                label = { Text(by.label) },
                trailingIcon = { Icon(if (asc) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, null, Modifier.size(16.dp)) },
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                SortBy.entries.forEach { s ->
                    DropdownMenuItem(text = { Text(s.label) }, onClick = { open = false; onSort(s, if (s == by) asc else s == SortBy.NAME || s == SortBy.TYPE) })
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text(if (asc) "Ordine decrescente" else "Ordine crescente") }, onClick = { open = false; onSort(by, !asc) })
            }
        }
    }
}
