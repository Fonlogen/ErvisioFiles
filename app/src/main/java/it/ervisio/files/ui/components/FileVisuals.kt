package it.ervisio.files.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import it.ervisio.files.domain.FileKind
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.domain.Format
import it.ervisio.files.vfs.VfsEntry
import java.io.File

fun FileKind.icon(): ImageVector = when (this) {
    FileKind.FOLDER -> Icons.Outlined.Folder
    FileKind.IMAGE -> Icons.Outlined.Image
    FileKind.VIDEO -> Icons.Outlined.Movie
    FileKind.AUDIO -> Icons.Outlined.AudioFile
    FileKind.DOCUMENT -> Icons.Outlined.Description
    FileKind.PDF -> Icons.Outlined.PictureAsPdf
    FileKind.ARCHIVE -> Icons.Outlined.Archive
    FileKind.APK -> Icons.Outlined.Android
    FileKind.TEXT -> Icons.Outlined.TextSnippet
    FileKind.CODE -> Icons.Outlined.Code
    FileKind.OTHER -> Icons.Outlined.InsertDriveFile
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
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(kind.icon(), contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.55f))
    }
}

/** Shows a thumbnail for local images/videos, otherwise a tonal icon. */
@Composable
fun FileThumb(entry: VfsEntry, localFile: File?, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val kind = FileTypes.kindOf(entry)
    if (localFile != null && (kind == FileKind.IMAGE || kind == FileKind.VIDEO)) {
        Box(modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(kindColors(kind).first)) {
            Icon(kind.icon(), null, tint = kindColors(kind).second, modifier = Modifier.align(Alignment.Center).size(size * 0.5f))
            AsyncImage(
                model = localFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else FileIcon(kind, size, modifier)
}

fun entrySubtitle(e: VfsEntry): String =
    if (e.isDirectory) Format.date(e.lastModified)
    else listOf(Format.size(e.size), Format.date(e.lastModified)).filter { it.isNotEmpty() }.joinToString(" · ")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    entry: VfsEntry,
    localFile: File?,
    selected: Boolean,
    favorite: Boolean = false,
    subtitle: String = entrySubtitle(entry),
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) cs.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box {
            if (leading != null) leading() else FileThumb(entry, localFile, 44.dp)
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle, contentDescription = "Selezionato", tint = cs.primary,
                    modifier = Modifier.align(Alignment.BottomEnd).size(18.dp).background(cs.surface, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (entry.isHidden) cs.onSurfaceVariant else cs.onSurface, modifier = Modifier.weight(1f, fill = false),
                )
                if (favorite) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Filled.Star, contentDescription = "Preferito", tint = cs.primary, modifier = Modifier.size(14.dp))
                }
            }
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
        trailing?.invoke()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridCell(
    entry: VfsEntry,
    localFile: File?,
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
            if (localFile != null && (kind == FileKind.IMAGE || kind == FileKind.VIDEO)) {
                AsyncImage(model = localFile, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (selected) Icon(
                Icons.Filled.CheckCircle, "Selezionato", tint = cs.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).background(cs.surface, CircleShape),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(entry.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (entry.isDirectory) "Cartella" else Format.size(entry.size),
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1,
        )
    }
}
