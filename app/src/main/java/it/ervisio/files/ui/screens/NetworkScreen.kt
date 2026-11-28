package it.ervisio.files.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import it.ervisio.files.R
import it.ervisio.files.data.Settings
import it.ervisio.files.data.SortBy
import it.ervisio.files.domain.FileFilter
import it.ervisio.files.domain.TypeFilter
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.FilterBar
import it.ervisio.files.ui.components.SectionHeader
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(navigate: (String) -> Unit) {
    val c = LocalContainer.current
    val connections by c.connections.connections.collectAsState()
    val settings by c.settings.settings.collectAsState(initial = Settings())
    var toDelete by remember { mutableStateOf<NetworkConnection?>(null) }
    var filter by remember { mutableStateOf(FileFilter()) }
    var searching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val visible = connections
        .filter { filter.text.isBlank() || it.name.contains(filter.text, true) || it.host.contains(filter.text, true) }
        .let { list ->
            val sorted = when (settings.sortBy) {
                SortBy.TYPE -> list.sortedWith(compareBy({ it.protocol }, { it.name.lowercase() }))
                else -> list.sortedBy { it.name.lowercase() }
            }
            if (settings.sortAscending) sorted else sorted.reversed()
        }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (searching) TextField(
                            value = filter.text, onValueChange = { filter = filter.copy(text = it) },
                            placeholder = { Text(stringResource(R.string.search)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                        ) else Text(stringResource(R.string.network_locations))
                    },
                    actions = {
                        if (connections.isNotEmpty()) IconButton(onClick = { searching = !searching; if (!searching) filter = FileFilter() }) {
                            Icon(Icons.Outlined.Search, stringResource(R.string.search))
                        }
                    },
                )
                if (connections.isNotEmpty()) FilterBar(
                    settings.sortBy, settings.sortAscending, { by, asc -> scope.launch { c.settings.setSort(by, asc) } },
                    filter, { filter = it }, types = listOf(TypeFilter.ALL), showDateSize = false,
                )
            }
        },
        floatingActionButton = {
            if (connections.isNotEmpty()) ExtendedFloatingActionButton(
                onClick = { navigate(Routes.connection(null)) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text(stringResource(R.string.add)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (connections.isEmpty()) {
                EmptyState(Icons.Outlined.Lan, stringResource(R.string.no_network), stringResource(R.string.no_network_hint)) {
                    Button(onClick = { navigate(Routes.connection(null)) }) { Text(stringResource(R.string.add_location)) }
                }
            } else LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val groups: List<Pair<String?, List<NetworkConnection>>> =
                    if (settings.sortBy == SortBy.TYPE) Protocol.entries.map { p -> p.label to visible.filter { it.protocol == p } }.filter { it.second.isNotEmpty() }
                    else listOf(null to visible)
                groups.forEach { (title, group) ->
                    if (title != null) item(key = "h$title") { SectionHeader(title) }
                    item(key = "l$title") {
                        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
                            Column {
                                group.forEach { conn ->
                                    var menu by remember { mutableStateOf(false) }
                                    NetworkRow(conn, onClick = { navigate(Routes.folder(conn.id, conn.path)) }, trailing = {
                                        Box {
                                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.options_for, conn.name)) }
                                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                                DropdownMenuItem(text = { Text(stringResource(R.string.edit)) }, onClick = { menu = false; navigate(Routes.connection(conn.id)) })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.disconnect)) }, onClick = { menu = false; c.registry.invalidate(conn.id) })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; toDelete = conn })
                                            }
                                        }
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    toDelete?.let { conn ->
        ConfirmDialog(
            stringResource(R.string.delete_location_title, conn.name), stringResource(R.string.delete_location_message), stringResource(R.string.delete), destructive = true,
            onDismiss = { toDelete = null },
            onConfirm = { scope.launch { c.registry.invalidate(conn.id); c.connections.delete(conn.id) }; toDelete = null },
        )
    }
}
