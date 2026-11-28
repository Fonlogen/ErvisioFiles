package it.ervisio.files.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import it.ervisio.files.R
import it.ervisio.files.domain.FileKind
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.domain.Format
import it.ervisio.files.ui.thumbs.RemoteThumb
import it.ervisio.files.vfs.VfsEntry
import java.io.File

/** Display preferences shared by every file list. */
data class FileDisplay(val showExtensions: Boolean = true, val remoteThumbnails: Boolean = false)

val LocalFileDisplay = compositionLocalOf { FileDisplay() }

/** Name shown to the user, without extension when extensions are hidden. */
fun displayName(e: VfsEntry, showExtensions: Boolean): String =
    if (showExtensions || e.isDirectory || e.name.startsWith('.') || !e.name.contains('.')) e.name
    else e.name.substringBeforeLast('.')

fun FileKind.icon(): ImageVector = when (this) {
    FileKind.FOLDER -> Icons.Outlined.Folder
    FileKind.IMAGE -> Icons.Outlined.Image
    FileKind.VIDEO -> Icons.Outlined.Movie
    FileKind.AUDIO -> Icons.Outlined.AudioFile
    FileKind.DOCUMENT -> Icons.Outlined.Description
    FileKind.PDF -> Icons.Outlined.PictureAsPdf
    FileKind.ARCHIVE -> Icons.Outlined.Archive
    FileKind.APK -> Icons.Outlined.Android
    FileKind.TEXT -> Icons.AutoMirrored.Outlined.TextSnippet
    FileKind.CODE -> Icons.Outlined.Code
    FileKind.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

@Composable
fun kindColors(kind: FileKind): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return when (kind) {
        FileKind.FOLDER -> cs.primaryContainer to cs.onPrimaryContainer
        FileKind.IMAGE, FileKind.VIDEO -> cs.tertiaryContainer to cs.onTertiaryContainer
        FileKind.AUDIO -> cs.secondaryContainer to cs.onSecondaryContainer
        FileKind.PDF -> cs.errorContainer to cs.onErrorContainer
        else -> cs.surfaceContainerHighest to cs.onSurfaceVariant
    }
}

@Composable
fun FileIcon(kind: FileKind, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val (bg, fg) = kindColors(kind)
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(bg), contentAlignment = Alignment.Center) {
        Icon(kind.icon(), contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.55f))
    }
}

/** Image model for a thumbnail: a local file, a remote thumbnail request, or null for an icon only. */
@Composable
fun thumbModel(entry: VfsEntry, localFile: File?, sourceId: String?): Any? {
    val kind = FileTypes.kindOf(entry)
    if (kind != FileKind.IMAGE && kind != FileKind.VIDEO) return null
    if (localFile != null) return localFile
    if (sourceId != null && LocalFileDisplay.current.remoteThumbnails) return RemoteThumb(sourceId, entry.path, entry.size, entry.lastModified)
    return null
}

@Composable
fun FileThumb(entry: VfsEntry, model: Any?, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val kind = FileTypes.kindOf(entry)
    if (model == null) { FileIcon(kind, size, modifier); return }
    val (bg, fg) = kindColors(kind)
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(bg)) {
        Icon(kind.icon(), null, tint = fg, modifier = Modifier.align(Alignment.Center).size(size * 0.5f))
        AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (kind == FileKind.VIDEO && size >= 40.dp) Icon(
            Icons.Filled.PlayCircle, null, tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(size * 0.4f),
        )
    }
}

fun entrySubtitle(e: VfsEntry): String =
    if (e.isDirectory) Format.date(e.lastModified)
    else listOf(Format.size(e.size), Format.date(e.lastModified)).filter { it.isNotEmpty() }.joinToString(" · ")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    entry: VfsEntry,
    thumb: Any?,
    selected: Boolean,
    favorite: Boolean = false,
    subtitle: String = entrySubtitle(entry),
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    menu: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val showExt = LocalFileDisplay.current.showExtensions
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) cs.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 12.dp, end = if (menu != null) 0.dp else 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box {
            if (leading != null) leading() else FileThumb(entry, thumb, 44.dp)
            if (selected) Icon(
                Icons.Filled.CheckCircle, contentDescription = stringResource(R.string.selected), tint = cs.primary,
                modifier = Modifier.align(Alignment.BottomEnd).size(18.dp).background(cs.surface, CircleShape),
            )
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    displayName(entry, showExt), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (entry.isHidden) cs.onSurfaceVariant else cs.onSurface, modifier = Modifier.weight(1f, fill = false),
                )
                if (favorite) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Filled.Star, contentDescription = stringResource(R.string.favorite), tint = cs.primary, modifier = Modifier.size(14.dp))
                }
            }
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
        if (menu != null) RowMenu(entry, menu)
    }
}

@Composable
private fun RowMenu(entry: VfsEntry, menu: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, stringResource(R.string.options_for, entry.name), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) { menu { open = false } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridCell(
    entry: VfsEntry,
    thumb: Any?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val kind = FileTypes.kindOf(entry)
    Column(
        Modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) cs.secondaryContainer else cs.surfaceContainerLow)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(kindColors(kind).first),
            contentAlignment = Alignment.Center,
        ) {
            Icon(kind.icon(), null, tint = kindColors(kind).second, modifier = Modifier.size(36.dp))
            if (thumb != null) AsyncImage(model = thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (thumb != null && kind == FileKind.VIDEO) Icon(Icons.Filled.PlayCircle, null, tint = Color.White, modifier = Modifier.size(32.dp))
            if (selected) Icon(
                Icons.Filled.CheckCircle, stringResource(R.string.selected), tint = cs.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).background(cs.surface, CircleShape),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(displayName(entry, LocalFileDisplay.current.showExtensions), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (entry.isDirectory) stringResource(R.string.folder) else Format.size(entry.size),
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1,
        )
    }
}
