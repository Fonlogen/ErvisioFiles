package it.ervisio.files.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.ervisio.files.domain.Category
import it.ervisio.files.domain.Format
import it.ervisio.files.domain.StorageVolumeInfo
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.ui.Routes
import it.ervisio.files.ui.components.FileThumb
import it.ervisio.files.ui.components.thumbModel
import it.ervisio.files.R
import androidx.compose.ui.res.stringResource
import it.ervisio.files.ui.components.SectionHeader
import it.ervisio.files.ui.components.StorageBar
import it.ervisio.files.vfs.LocalFileProvider
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun Category.labelRes() = when (this) {
    Category.DOWNLOADS -> R.string.cat_downloads
    Category.IMAGES -> R.string.cat_images
    Category.VIDEOS -> R.string.cat_videos
    Category.AUDIO -> R.string.cat_audio
    Category.DOCUMENTS -> R.string.cat_documents
    Category.APPS -> R.string.cat_apps
}

fun Category.icon(): ImageVector = when (this) {
    Category.DOWNLOADS -> Icons.Outlined.Download
    Category.IMAGES -> Icons.Outlined.Image
    Category.VIDEOS -> Icons.Outlined.Movie
    Category.AUDIO -> Icons.Outlined.AudioFile
    Category.DOCUMENTS -> Icons.Outlined.Description
    Category.APPS -> Icons.Outlined.Android
}

@Composable
fun BrowseScreen(navigate: (String) -> Unit, openFile: (String, VfsEntry) -> Unit) {
    val c = LocalContainer.current
    val connections by c.connections.connections.collectAsState()
    var volumes by remember { mutableStateOf<List<StorageVolumeInfo>>(emptyList()) }
    var recent by remember { mutableStateOf<List<VfsEntry>>(emptyList()) }
    val catInfo = remember { mutableStateMapOf<Category, String>() }
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(Unit) {
        volumes = withContext(Dispatchers.IO) { c.media.volumes() }
        recent = c.media.recent(12)
        for (cat in Category.entries) {
            val (n, size) = c.media.categorySize(cat)
            catInfo[cat] = if (cat == Category.APPS) context.resources.getQuantityString(R.plurals.apps_count, n, n) else Format.size(size)
        }
    }

    Scaffold { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SearchPill(onClick = { navigate(Routes.SEARCH) }, onSettings = { navigate(Routes.SETTINGS) })
            }
            if (recent.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.recent)) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recent, key = { it.path }) { e ->
                            Column(
                                Modifier.size(width = 104.dp, height = 136.dp).clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .clickable { openFile(LocalFileProvider.ID, e) }.padding(8.dp)
                            ) {
                                FileThumb(e, thumbModel(e, File(e.path), null), size = 88.dp)
                                Spacer(Modifier.height(6.dp))
                                Text(e.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.categories)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { cat ->
                                CategoryTile(cat, catInfo[cat] ?: "", Modifier.weight(1f)) { navigate(Routes.category(cat)) }
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.collections)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CollectionTile(Icons.Outlined.StarOutline, stringResource(R.string.favorites), Modifier.weight(1f)) { navigate(Routes.FAVORITES) }
                    CollectionTile(Icons.Outlined.Lock, stringResource(R.string.safe_folder), Modifier.weight(1f)) { navigate(Routes.SAFE) }
                }
            }
            item { SectionHeader(stringResource(R.string.storage)) }
            items(volumes, key = { it.path }) { v ->
                GroupCard(onClick = { navigate(Routes.folder(LocalFileProvider.ID, v.path)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TonalIcon(if (v.removable) Icons.Outlined.SdStorage else Icons.Outlined.PhoneAndroid)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row {
                                Text(v.name.ifEmpty { stringResource(R.string.internal_storage) }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text(stringResource(R.string.used_of, Format.size(v.used), Format.size(v.total)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StorageBar(v.used, v.total)
                        }
                    }
                }
            }
            item {
                SectionHeader(stringResource(R.string.network_locations), action = {
                    TextButton(onClick = { navigate(Routes.NETWORK) }) { Text(stringResource(R.string.manage)) }
                })
            }
            val visible = connections.filter { it.showInBrowse }
            if (visible.isEmpty()) {
                item {
                    GroupCard(onClick = { navigate(Routes.connection(null)) }) {
                        Text(stringResource(R.string.network_hint_short), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else item {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Column {
                        visible.forEach { conn ->
                            NetworkRow(conn, onClick = { navigate(Routes.folder(conn.id, conn.path)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SearchPill(onClick: () -> Unit, onSettings: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(56.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.size(12.dp))
            Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
fun TonalIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun CategoryTile(cat: Category, info: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.height(64.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TonalIcon(cat.icon())
            Column {
                Text(stringResource(cat.labelRes()), style = MaterialTheme.typography.titleSmall)
                Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CollectionTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.height(64.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TonalIcon(icon)
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun GroupCard(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val mod = Modifier.fillMaxWidth()
    if (onClick != null) Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = mod) {
        Box(Modifier.padding(16.dp)) { content() }
    } else Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = mod) {
        Box(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
fun ProtocolBadge(label: String, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            when (label) { "WebDAV" -> "DAV"; else -> label },
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
fun NetworkRow(conn: it.ervisio.files.vfs.NetworkConnection, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProtocolBadge(conn.protocol.label)
        Column(Modifier.weight(1f)) {
            Text(conn.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(conn.uri, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}
