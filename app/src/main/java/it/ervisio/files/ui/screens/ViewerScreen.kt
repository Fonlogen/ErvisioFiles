package it.ervisio.files.ui.screens

import it.ervisio.files.R
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.annotation.OptIn as AndroidXOptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import it.ervisio.files.domain.FileKind
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.domain.Location
import it.ervisio.files.domain.Sorting
import it.ervisio.files.data.SortBy
import it.ervisio.files.ui.FileOpener
import it.ervisio.files.ui.LocalContainer
import it.ervisio.files.vfs.VPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Returns a local copy of a file, downloading it from a network location when needed. */
@Composable
fun rememberLocalCopy(sourceId: String, path: String, onProgress: (Float?) -> Unit): Pair<File?, Throwable?> {
    val c = LocalContainer.current
    var result by remember(sourceId, path) { mutableStateOf<Pair<File?, Throwable?>>(null to null) }
    LaunchedEffect(sourceId, path) {
        val provider = runCatching { c.registry.get(sourceId) }.getOrElse { result = null to it; return@LaunchedEffect }
        val local = provider.localFile(path)
        if (local != null) { result = local to null; return@LaunchedEffect }
        val target = File(c.openCacheDir, sourceId + VPath.normalize(path))
        result = try {
            if (!target.exists()) c.transfers.download(Location(sourceId, path), target) { done, total ->
                onProgress(if (total > 0) done.toFloat() / total else null)
            }
            target to null
        } catch (e: Exception) {
            target.delete()
            null to e
        }
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(sourceId: String, path: String, onBack: () -> Unit, onEdit: () -> Unit = {}) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val kind = FileTypes.kindOf(VPath.name(path))
    var progress by remember { mutableStateOf<Float?>(null) }
    val provider = remember { runCatching { c.registry.get(sourceId) }.getOrNull() }
    // Sibling images for swiping (local folders only).
    var siblings by remember { mutableStateOf(listOf(path)) }
    LaunchedEffect(path) {
        if (kind == FileKind.IMAGE && provider?.isRemote == false) {
            val list = runCatching { provider.list(VPath.parent(path)) }.getOrDefault(emptyList())
                .filter { FileTypes.kindOf(it) == FileKind.IMAGE && !it.isHidden }
            if (list.isNotEmpty()) siblings = Sorting.sort(list, SortBy.NAME, true).map { it.path }
        }
    }
    val pager = rememberPagerState(initialPage = 0) { siblings.size }
    LaunchedEffect(siblings) { siblings.indexOf(path).takeIf { it >= 0 }?.let { pager.scrollToPage(it) } }
    val currentPath = siblings.getOrElse(pager.currentPage) { path }
    val (file, error) = rememberLocalCopy(sourceId, path) { progress = it }
    var chrome by remember { mutableStateOf(true) }
    val dark = kind == FileKind.IMAGE || kind == FileKind.VIDEO

    Scaffold(
        containerColor = if (dark) Color.Black else MaterialTheme.colorScheme.surface,
        topBar = {
            if (chrome) TopAppBar(
                title = { Text(VPath.name(currentPath), maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                colors = if (dark) TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.5f), titleContentColor = Color.White,
                    navigationIconContentColor = Color.White, actionIconContentColor = Color.White,
                ) else TopAppBarDefaults.topAppBarColors(),
                actions = {
                    val current = if (provider?.isRemote == false) File(currentPath) else file
                    if ((kind == FileKind.TEXT || kind == FileKind.CODE) && provider?.readOnly == false) {
                        IconButton(onClick = onEdit) { Icon(androidx.compose.material.icons.Icons.Outlined.Edit, stringResource(R.string.edit)) }
                    }
                    if (current != null) {
                        IconButton(onClick = { FileOpener.share(context, listOf(current)) }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                        IconButton(onClick = { FileOpener.openExternal(context, current) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.open_with)) }
                    }
                },
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(if (dark) androidx.compose.foundation.layout.PaddingValues() else inner), contentAlignment = Alignment.Center) {
            when {
                error != null -> Text(it.ervisio.files.ui.components.errorText(error), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp))
                file == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(32.dp)) {
                    if (provider?.isRemote == true) {
                        Text(stringResource(R.string.downloading_remote), color = if (dark) Color.White else MaterialTheme.colorScheme.onSurface)
                        progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth()) } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else CircularProgressIndicator()
                }
                kind == FileKind.IMAGE -> HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                    val p = siblings[page]
                    ZoomableImage(if (provider?.isRemote == false) File(p) else file, onTap = { chrome = !chrome })
                }
                kind == FileKind.VIDEO || kind == FileKind.AUDIO -> MediaPlayer(file)
                kind == FileKind.PDF -> PdfViewer(file)
                else -> TextViewer(file)
            }
        }
    }
}

@Composable
private fun ZoomableImage(file: File, onTap: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        offset = if (scale > 1f) offset + pan else Offset.Zero
    }
    AsyncImage(
        model = file, contentDescription = file.name, contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() }, onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f })
            }
            .transformable(state, canPan = { scale > 1f })
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
    )
}

@AndroidXOptIn(UnstableApi::class)
@Composable
private fun MediaPlayer(file: File) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(Unit) { onDispose { player.release() } }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player; setShowNextButton(false); setShowPreviousButton(false) } },
        modifier = Modifier.fillMaxSize().background(Color.Black),
    )
}

@Composable
private fun TextViewer(file: File) {
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        text = withContext(Dispatchers.IO) {
            runCatching {
                val max = 2 * 1024 * 1024
                val bytes = file.inputStream().use { input ->
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(64 * 1024)
                    while (buf.size() < max) {
                        val n = input.read(chunk, 0, minOf(chunk.size, max - buf.size()))
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                    }
                    buf.toByteArray()
                }
                String(bytes, Charsets.UTF_8) + if (file.length() > max) "\n\n… (file troncato, apri con un'altra app per vederlo tutto)" else ""
            }.getOrElse { "⚠ ${it.message}" }
        }
    }
    val t = text
    if (t == null) CircularProgressIndicator()
    else SelectionContainer {
        Text(
            t, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp,
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(16.dp),
        )
    }
}

@Composable
private fun PdfViewer(file: File) {
    val renderer = remember(file) {
        runCatching {
            android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY))
        }
    }
    DisposableEffect(renderer) { onDispose { renderer.getOrNull()?.close() } }
    val r = renderer.getOrNull()
    if (r == null) {
        Text(stringResource(R.string.pdf_error), modifier = Modifier.padding(24.dp))
        return
    }
    val lock = remember { Any() }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        val widthPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx().toInt() }.coerceAtMost(2000)
        androidx.compose.foundation.lazy.LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
        ) {
            items(r.pageCount) { index ->
                var bmp by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
                LaunchedEffect(index, widthPx) {
                    bmp = withContext(Dispatchers.IO) {
                        synchronized(lock) {
                            r.openPage(index).use { page ->
                                val h = (widthPx.toFloat() * page.height / page.width).toInt()
                                android.graphics.Bitmap.createBitmap(widthPx, h, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
                                    b.eraseColor(android.graphics.Color.WHITE)
                                    page.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        }
                    }
                }
                val b = bmp
                if (b != null) androidx.compose.foundation.Image(
                    b.asImageBitmap(), stringResource(R.string.page_n, index + 1),
                    modifier = Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth,
                ) else Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}
