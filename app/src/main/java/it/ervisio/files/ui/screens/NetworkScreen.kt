package it.ervisio.files.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Lan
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.SectionHeader
import it.ervisio.files.vfs.NetworkConnection
import it.ervisio.files.vfs.Protocol
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(navigate: (String) -> Unit) {
    val c = LocalContainer.current
    val connections by c.connections.connections.collectAsState()
    var toDelete by remember { mutableStateOf<NetworkConnection?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Percorsi di rete") }) },
        floatingActionButton = {
            if (connections.isNotEmpty()) ExtendedFloatingActionButton(
                onClick = { navigate(Routes.connection(null)) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Aggiungi") },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner)) {
            if (connections.isEmpty()) {
                EmptyState(
                    Icons.Outlined.Lan, "Nessun percorso di rete",
                    "Collega un server SFTP, una condivisione SMB (Windows, NAS) o un server WebDAV (Nextcloud, ownCloud…)",
                ) { Button(onClick = { navigate(Routes.connection(null)) }) { Text("Aggiungi percorso") } }
            } else LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Protocol.entries.forEach { proto ->
                    val group = connections.filter { it.protocol == proto }
                    if (group.isNotEmpty()) {
                        item(key = proto.name) { SectionHeader(proto.label) }
                        item(key = proto.name + "-list") {
                            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                                Column {
                                    group.forEach { conn ->
                                        var menu by remember { mutableStateOf(false) }
                                        NetworkRow(conn, onClick = { navigate(Routes.folder(conn.id, conn.path)) }, trailing = {
                                            Box {
                                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Opzioni per ${conn.name}") }
                                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                                    DropdownMenuItem(text = { Text("Modifica") }, onClick = { menu = false; navigate(Routes.connection(conn.id)) })
                                                    DropdownMenuItem(text = { Text("Disconnetti") }, onClick = { menu = false; c.registry.invalidate(conn.id) })
                                                    DropdownMenuItem(text = { Text("Elimina") }, onClick = { menu = false; toDelete = conn })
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
    }
    toDelete?.let { conn ->
        ConfirmDialog(
            "Eliminare \"${conn.name}\"?", "Il percorso verrà rimosso dall'app. I file sul server non vengono toccati.", "Elimina", destructive = true,
            onDismiss = { toDelete = null },
            onConfirm = { scope.launch { c.registry.invalidate(conn.id); c.connections.delete(conn.id) }; toDelete = null },
        )
    }
}
