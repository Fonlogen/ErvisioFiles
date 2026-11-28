package it.ervisio.files.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.ervisio.files.domain.Format
import it.ervisio.files.domain.Operation
import it.ervisio.files.domain.OperationType
import it.ervisio.files.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, message: String? = null, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(96.dp).clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(44.dp)) }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}

@Composable
fun StorageBar(used: Long, total: Long, modifier: Modifier = Modifier) {
    val fraction = if (total > 0) used.toFloat() / total else 0f
    LinearProgressIndicator(
        progress = { fraction },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        drawStopIndicator = {},
        gapSize = 0.dp,
    )
}

@Composable
private fun opVerb(op: Operation): String = when (op.type) {
    OperationType.COPY -> stringResource(R.string.op_copy)
    OperationType.MOVE -> stringResource(R.string.op_move)
    OperationType.DELETE -> stringResource(R.string.op_delete)
    OperationType.EXTRACT -> stringResource(R.string.op_extract)
    OperationType.COMPRESS -> stringResource(R.string.op_compress)
    OperationType.DOWNLOAD -> stringResource(R.string.op_download)
}

/** Card showing a running or finished file operation (copy, move…). */
@Composable
fun OperationCard(op: Operation, onCancel: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val verb = opVerb(op)
    val subject = if (op.count > 1) pluralStringResource(R.plurals.items, op.count, op.count) else op.title
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            op.error != null -> stringResource(R.string.op_failed, verb)
                            op.cancelled -> stringResource(R.string.op_cancelled, verb)
                            op.finished -> stringResource(R.string.op_done, verb)
                            else -> "$verb · $subject"
                        },
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    val detail = when {
                        op.error != null -> errorText(op.failure)
                        op.finished -> subject
                        op.totalBytes > 0 -> stringResource(R.string.op_progress, (op.progress * 100).toInt(), Format.size(op.doneBytes), Format.size(op.totalBytes)) +
                            if (op.bytesPerSecond > 0) " · ${Format.size(op.bytesPerSecond)}/s" else ""
                        op.currentName.isNotEmpty() -> op.currentName
                        else -> stringResource(R.string.op_preparing)
                    }
                    Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (op.error != null) MaterialTheme.colorScheme.inversePrimary else MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f))
                }
                if (op.finished) TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok), color = MaterialTheme.colorScheme.inversePrimary) }
                else IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, stringResource(R.string.cancel_operation)) }
            }
            if (!op.finished) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.padding(end = 12.dp)) {
                    if (op.totalBytes > 0 || op.totalItems > 0) LinearProgressIndicator(
                        progress = { op.progress }, modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.inversePrimary, trackColor = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.2f),
                    ) else LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.inversePrimary)
                }
            }
        }
    }
}
