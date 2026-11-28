package it.ervisio.files.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import it.ervisio.files.AppContainer
import it.ervisio.files.domain.CleanAnalyzer
import it.ervisio.files.domain.CleanSuggestion
import it.ervisio.files.domain.Format
import it.ervisio.files.domain.Location
import it.ervisio.files.domain.StorageVolumeInfo
import it.ervisio.files.domain.SuggestionType
import it.ervisio.files.ui.Routes
import it.ervisio.files.R
import it.ervisio.files.domain.Sorting
import it.ervisio.files.ui.components.FilterBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FileRow
import it.ervisio.files.ui.components.StorageBar
import it.ervisio.files.ui.containerFactory
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class CleanViewModel(private val c: AppContainer) : ViewModel() {
    var suggestions by mutableStateOf<List<CleanSuggestion>?>(null)
        private set
    var volume by mutableStateOf<StorageVolumeInfo?>(null)
        private set
    var lastFreed by mutableStateOf(0L)

    init {
        refresh()
        viewModelScope.launch { c.transfers.completed.collect { refresh() } }
    }

    fun refresh() = viewModelScope.launch {
        volume = withContext(Dispatchers.IO) { c.media.volumes().firstOrNull() }
        suggestions = withContext(Dispatchers.IO) {
            runCatching { CleanAnalyzer().analyze(c.media.primaryRoot(), listOf(c.openCacheDir)) }.getOrDefault(emptyList())
        }
    }

    fun delete(files: List<VfsEntry>) {
        lastFreed = files.sumOf { it.size }
        c.transfers.delete(files.map { Location(LocalFileProvider.ID, it.path) })
    }
}

fun SuggestionType.titleRes() = when (this) {
    SuggestionType.JUNK -> R.string.clean_junk
    SuggestionType.DUPLICATES -> R.string.clean_duplicates
    SuggestionType.LARGE -> R.string.clean_large
    SuggestionType.OLD_SCREENSHOTS -> R.string.clean_screenshots
    SuggestionType.OLD_DOWNLOADS -> R.string.clean_downloads
    SuggestionType.APKS -> R.string.clean_apks
    SuggestionType.EMPTY_FOLDERS -> R.string.clean_empty
}

fun SuggestionType.descRes() = when (this) {
    SuggestionType.JUNK -> R.string.clean_junk_desc
    SuggestionType.DUPLICATES -> R.string.clean_duplicates_desc
    SuggestionType.LARGE -> R.string.clean_large_desc
    SuggestionType.OLD_SCREENSHOTS -> R.string.clean_screenshots_desc
    SuggestionType.OLD_DOWNLOADS -> R.string.clean_downloads_desc
    SuggestionType.APKS -> R.string.clean_apks_desc
    SuggestionType.EMPTY_FOLDERS -> R.string.clean_empty_desc
}

fun SuggestionType.icon(): ImageVector = when (this) {
    SuggestionType.JUNK -> Icons.Outlined.CleaningServices
    SuggestionType.DUPLICATES -> Icons.Outlined.ContentCopy
    SuggestionType.LARGE -> Icons.Outlined.SdCard
    SuggestionType.OLD_SCREENSHOTS -> Icons.Outlined.Screenshot
    SuggestionType.OLD_DOWNLOADS -> Icons.Outlined.Download
    SuggestionType.APKS -> Icons.Outlined.Android
    SuggestionType.EMPTY_FOLDERS -> Icons.Outlined.FolderOff
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanScreen(navigate: (String) -> Unit) {
    val vm: CleanViewModel = viewModel(viewModelStoreOwner = LocalContext.current as androidx.activity.ComponentActivity, factory = containerFactory { CleanViewModel(it) })
    val list = vm.suggestions
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_clean)) }) }) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            vm.volume?.let { v ->
                item {
                    GroupCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("${(v.used * 100 / v.total.coerceAtLeast(1))}%", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                                Text(" " + stringResource(R.string.used), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 6.dp))
                            }
                            StorageBar(v.used, v.total)
                            Text(stringResource(R.string.free_of, Format.size(v.free), Format.size(v.total)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            when {
                list == null -> item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(); Text(stringResource(R.string.analyzing), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                list.isEmpty() -> item {
                    Box(Modifier.fillMaxWidth().padding(top = 32.dp)) { EmptyState(Icons.Outlined.TaskAlt, stringResource(R.string.all_clean), stringResource(R.string.all_clean_desc)) }
                }
                else -> items(list, key = { it.type.name }) { s -> SuggestionCard(s) { navigate(Routes.cleanReview(s.type)) } }
            }
        }
    }
}

@Composable
private fun SuggestionCard(s: CleanSuggestion, onOpen: () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TonalIcon(s.type.icon())
                Column(Modifier.weight(1f)) {
                    Text(stringResource(s.type.titleRes()), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(s.type.descRes()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val n = if (s.type == SuggestionType.DUPLICATES) s.suggestedForDeletion.size else s.files.size
                Text(
                    pluralStringResource(R.plurals.items, n, n) + if (s.type != SuggestionType.EMPTY_FOLDERS) " · ${Format.size(s.suggestedForDeletion.sumOf { it.size })}" else "",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = onOpen) {
                    Text(if (s.type == SuggestionType.EMPTY_FOLDERS) stringResource(R.string.remove) else stringResource(R.string.free_up, Format.size(s.suggestedForDeletion.sumOf { it.size })))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanReviewScreen(type: SuggestionType, onBack: () -> Unit, openFile: (String, VfsEntry) -> Unit) {
    val vm: CleanViewModel = viewModel(viewModelStoreOwner = LocalContext.current as androidx.activity.ComponentActivity, factory = containerFactory { CleanViewModel(it) })
    val s = vm.suggestions?.firstOrNull { it.type == type }
    var selected by remember(s) { mutableStateOf(s?.suggestedForDeletion?.map { it.path }?.toSet() ?: emptySet()) }
    var confirm by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(it.ervisio.files.domain.FileFilter()) }
    val c = it.ervisio.files.ui.LocalContainer.current
    val settings by c.settings.settings.collectAsState(initial = it.ervisio.files.data.Settings())
    val scope = rememberCoroutineScope()
    val chosen = s?.files?.filter { it.path in selected }.orEmpty().distinctBy { it.path }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(type.titleRes())) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (s != null) TextButton(onClick = {
                        selected = if (selected.size == s.files.size) emptySet() else s.files.map { it.path }.toSet()
                    }) { Text(stringResource(if (selected.size == s.files.size) R.string.select_none else R.string.select_all_short)) }
                },
            )
        },
        bottomBar = {
            if (s != null) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.selected_count, chosen.size, chosen.size) + " · ${Format.size(chosen.sumOf { it.size })}", modifier = Modifier.weight(1f))
                    Button(enabled = chosen.isNotEmpty(), onClick = { confirm = true }) { Text(stringResource(R.string.delete)) }
                }
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            when {
                vm.suggestions == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                s == null -> EmptyState(Icons.Outlined.TaskAlt, stringResource(R.string.nothing_to_clean))
                else -> LazyColumn {
                    if (type == SuggestionType.DUPLICATES) {
                        s.groups.forEachIndexed { gi, group ->
                            item(key = "h$gi") {
                                Text(
                                    "${group.first().name} · " + pluralStringResource(R.plurals.copies, group.size, group.size),
                                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
                                )
                            }
                            items(group, key = { "g$gi" + it.path }) { e -> ReviewRow(e, e.path in selected, { selected = selected.toggle(e.path) }, openFile) }
                        }
                    } else {
                        item { FilterBar(settings.sortBy, settings.sortAscending, { by, asc -> scope.launch { c.settings.setSort(by, asc) } }, filter, { filter = it }) }
                        items(Sorting.sort(filter.apply(s.files), settings.sortBy, settings.sortAscending, false), key = { it.path }) { e -> ReviewRow(e, e.path in selected, { selected = selected.toggle(e.path) }, openFile) }
                    }
                }
            }
        }
    }
    if (confirm) ConfirmDialog(
        pluralStringResource(R.plurals.delete_n_title, chosen.size, chosen.size), stringResource(R.string.free_up_message, Format.size(chosen.sumOf { it.size })), stringResource(R.string.delete), destructive = true,
        onDismiss = { confirm = false },
        onConfirm = { vm.delete(chosen); confirm = false; onBack() },
    )
}

private fun Set<String>.toggle(p: String) = if (p in this) this - p else this + p

@Composable
private fun ReviewRow(e: VfsEntry, checked: Boolean, onToggle: () -> Unit, openFile: (String, VfsEntry) -> Unit) {
    FileRow(
        e, it.ervisio.files.ui.components.thumbModel(e, File(e.path), null), false,
        subtitle = listOf(Format.size(e.size), Format.date(e.lastModified), e.path.substringBeforeLast('/').substringAfterLast('/')).filter { it.isNotBlank() }.joinToString(" · "),
        onClick = { if (e.isDirectory) onToggle() else openFile(LocalFileProvider.ID, e) },
        onLongClick = onToggle,
        trailing = { Checkbox(checked = checked, onCheckedChange = { onToggle() }, modifier = Modifier.size(40.dp)) },
    )
}
