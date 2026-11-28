package it.ervisio.files.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import it.ervisio.files.domain.Category
import it.ervisio.files.domain.FileTypes
import it.ervisio.files.domain.Location
import it.ervisio.files.domain.SuggestionType
import it.ervisio.files.ui.components.ConfirmDialog
import it.ervisio.files.ui.components.EmptyState
import it.ervisio.files.ui.components.OperationCard
import it.ervisio.files.ui.components.ProgressDialog
import it.ervisio.files.ui.screens.BrowseScreen
import it.ervisio.files.ui.screens.CategoryScreen
import it.ervisio.files.ui.screens.CleanReviewScreen
import it.ervisio.files.ui.screens.CleanScreen
import it.ervisio.files.ui.screens.ConnectionEditScreen
import it.ervisio.files.ui.screens.FavoritesScreen
import it.ervisio.files.ui.screens.FolderScreen
import it.ervisio.files.ui.screens.NetworkScreen
import it.ervisio.files.ui.screens.SafeScreen
import it.ervisio.files.ui.screens.SearchScreen
import it.ervisio.files.ui.screens.SettingsScreen
import it.ervisio.files.ui.screens.ShareScreen
import it.ervisio.files.ui.screens.ViewerScreen
import it.ervisio.files.vfs.VPath
import it.ervisio.files.vfs.VfsEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab(Routes.CLEAN, "Pulisci", Icons.Outlined.CleaningServices, Icons.Filled.CleaningServices),
    Tab(Routes.BROWSE, "Sfoglia", Icons.Outlined.Folder, Icons.Filled.Folder),
    Tab(Routes.NETWORK, "Rete", Icons.Outlined.Lan, Icons.Filled.Lan),
    Tab(Routes.SHARE, "Condividi", Icons.Outlined.Share, Icons.Filled.Share),
)

fun hasStoragePermission(context: android.content.Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
    else ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

@Composable
fun AppRoot() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasStoragePermission(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = hasStoragePermission(context) }
    if (granted) MainNav() else PermissionScreen { granted = hasStoragePermission(context) }
}

@Composable
private fun PermissionScreen(onResult: () -> Unit) {
    val context = LocalContext.current
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onResult() }
    Scaffold { inner ->
        Box(Modifier.padding(inner)) {
            EmptyState(
                Icons.Outlined.FolderOpen, "Consenti l'accesso ai file",
                "Ervisio Files ha bisogno dell'accesso a tutti i file per sfogliare, organizzare e liberare spazio sul dispositivo.",
            ) {
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                        runCatching { context.startActivity(intent) }.onFailure { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                    } else legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }) { Text("Consenti") }
            }
        }
    }
}

@Composable
private fun MainNav() {
    val c = LocalContainer.current
    val context = LocalContext.current
    val nav = rememberNavController()
    val appState: AppStateViewModel = viewModel()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val operations by c.transfers.operations.collectAsState()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBar = tabs.any { it.route == currentRoute }

    var downloading by remember { mutableStateOf<Pair<String, Float?>?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var extractAsk by remember { mutableStateOf<Location?>(null) }

    LaunchedEffect(Unit) { appState.messages.collect { snackbar.showSnackbar(it) } }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Not strictly required; ignore result.
        }
    }

    /** Copies remote files locally (with a progress dialog), then runs [then]. */
    fun withLocal(locations: List<Location>, then: (List<File>) -> Unit) {
        val locals = locations.map { c.registry.get(it.sourceId).localFile(it.path) }
        if (locals.all { it != null }) { then(locals.filterNotNull().filter { it.isFile }); return }
        downloadJob = scope.launch {
            val out = mutableListOf<File>()
            try {
                for ((i, loc) in locations.withIndex()) {
                    val local = locals[i]
                    if (local != null) { out += local; continue }
                    val target = File(c.openCacheDir, loc.sourceId + VPath.normalize(loc.path))
                    downloading = VPath.name(loc.path) to null
                    c.transfers.download(loc, target) { done, total -> downloading = VPath.name(loc.path) to (if (total > 0) done.toFloat() / total else null) }
                    out += target
                }
                downloading = null
                then(out)
            } catch (e: Exception) {
                downloading = null
                appState.toast(e.message ?: "Download non riuscito")
            }
        }
    }

    val picker = LocalPicker.current
    val openFile: (String, VfsEntry) -> Unit = { src, e ->
        when {
            e.isDirectory -> nav.navigate(Routes.folder(src, e.path))
            picker != null -> withLocal(listOf(Location(src, e.path))) { picker(it) }
            FileOpener.hasInternalViewer(e.name) -> nav.navigate(Routes.viewer(src, e.path))
            e.extension == "zip" -> extractAsk = Location(src, e.path)
            else -> withLocal(listOf(Location(src, e.path))) { files ->
                files.firstOrNull()?.let { if (!FileOpener.openExternal(context, it)) appState.toast("Nessuna app può aprire questo file") }
            }
        }
    }
    val shareFiles: (List<Location>) -> Unit = { locs -> withLocal(locs) { files -> FileOpener.share(context, files) } }
    val navigate: (String) -> Unit = { nav.navigate(it) }
    val back: () -> Unit = { if (!nav.popBackStack()) (context as? android.app.Activity)?.finish() }

    LaunchedEffect(picker) { if (picker != null) appState.toast("Scegli un file da allegare") }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showBar) NavigationBar {
                tabs.forEach { t ->
                    val selected = currentRoute == t.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = { nav.switchTab(t.route) },
                        icon = { Icon(if (selected) t.selectedIcon else t.icon, null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(bottom = if (showBar) inner.calculateBottomPadding() else 0.dp)) {
            NavHost(
                navController = nav, startDestination = Routes.BROWSE,
                enterTransition = { fadeIn() }, exitTransition = { fadeOut() },
                popEnterTransition = { fadeIn() }, popExitTransition = { fadeOut() },
            ) {
                composable(Routes.BROWSE) { BrowseScreen(navigate, openFile) }
                composable(Routes.CLEAN) { CleanScreen(navigate) }
                composable(Routes.NETWORK) { NetworkScreen(navigate) }
                composable(Routes.SHARE) { ShareScreen(appState) }
                composable(Routes.SEARCH) { SearchScreen(back, navigate, openFile) }
                composable(Routes.SETTINGS) { SettingsScreen(back) }
                composable(Routes.FAVORITES) { FavoritesScreen(back, navigate, openFile) }
                composable(Routes.SAFE) { SafeScreen(appState, back, navigate, openFile, shareFiles) }
                composable(
                    Routes.FOLDER,
                    arguments = listOf(navArgument("src") { type = NavType.StringType }, navArgument("path") { type = NavType.StringType }),
                ) { entry ->
                    FolderScreen(
                        entry.arguments?.getString("src")!!, entry.arguments?.getString("path")!!,
                        appState, back, navigate, openFile, shareFiles,
                    )
                }
                composable(Routes.CATEGORY, arguments = listOf(navArgument("cat") { type = NavType.StringType })) { entry ->
                    CategoryScreen(Category.valueOf(entry.arguments?.getString("cat")!!), appState, back, openFile, shareFiles)
                }
                composable(Routes.CONNECTION, arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null })) { entry ->
                    val id = entry.arguments?.getString("id")
                    ConnectionEditScreen(id, back) { saved ->
                        nav.popBackStack()
                        if (id == null) nav.navigate(Routes.folder(saved.id, saved.path))
                    }
                }
                composable(
                    Routes.VIEWER,
                    arguments = listOf(navArgument("src") { type = NavType.StringType }, navArgument("path") { type = NavType.StringType }),
                    enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
                ) { entry ->
                    ViewerScreen(entry.arguments?.getString("src")!!, entry.arguments?.getString("path")!!, back)
                }
                composable(Routes.CLEAN_REVIEW, arguments = listOf(navArgument("type") { type = NavType.StringType })) { entry ->
                    CleanReviewScreen(SuggestionType.valueOf(entry.arguments?.getString("type")!!), back, openFile)
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = if (showBar) 12.dp else 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                operations.takeLast(3).forEach { op ->
                    OperationCard(op, onCancel = { c.transfers.cancel(op.id) }, onDismiss = { c.transfers.dismiss(op.id) })
                    if (op.finished && op.error == null) LaunchedEffect(op.id) {
                        kotlinx.coroutines.delay(2500); c.transfers.dismiss(op.id)
                    }
                }
            }
        }
    }

    downloading?.let { (name, p) ->
        ProgressDialog("Download di $name", p) { downloadJob?.cancel(); downloading = null }
    }
    extractAsk?.let { zip ->
        ConfirmDialog(
            "Estrarre ${VPath.name(zip.path)}?", "Il contenuto verrà estratto in una nuova cartella accanto all'archivio.", "Estrai",
            onDismiss = { extractAsk = null },
            onConfirm = {
                val folder = VPath.join(VPath.parent(zip.path), VPath.name(zip.path).substringBeforeLast('.'))
                scope.launch {
                    val p = c.registry.get(zip.sourceId)
                    val existing = runCatching { p.list(VPath.parent(zip.path)).map { it.name }.toSet() }.getOrDefault(emptySet())
                    val unique = VPath.join(VPath.parent(zip.path), VPath.uniqueName(VPath.name(folder), existing))
                    c.transfers.extract(zip, Location(zip.sourceId, unique))
                }
                extractAsk = null
            },
        )
    }
}

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
