package it.ervisio.files.ui

import android.net.Uri
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import it.ervisio.files.AppContainer
import it.ervisio.files.ErvisioApp
import it.ervisio.files.domain.Location
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

val LocalContainer = compositionLocalOf<AppContainer> { error("AppContainer not provided") }

/** Set when another app launched us to choose files or a folder. */
data class PickRequest(
    val folder: Boolean,
    val multiple: Boolean,
    val mimeTypes: List<String>,
    val deliver: (List<Location>) -> Unit,
) {
    /** Whether a file with this name can be returned, according to the requested MIME types. */
    fun accepts(name: String): Boolean {
        if (folder) return false
        if (mimeTypes.isEmpty() || mimeTypes.any { it == "*/*" }) return true
        val mime = it.ervisio.files.domain.FileTypes.mimeOf(name)
        return mimeTypes.any { m -> m == mime || (m.endsWith("/*") && mime.startsWith(m.removeSuffix("*"))) }
    }
}

val LocalPicker = compositionLocalOf<PickRequest?> { null }

/** What to open first when another app sent us a folder or a file ("Open with"). */
data class LaunchTarget(val location: Location?, val isFolder: Boolean, val uri: Uri? = null)

val LocalLaunchTarget = compositionLocalOf<LaunchTarget?> { null }

/** Items cut or copied, waiting to be pasted. */
data class ClipboardContent(val items: List<Location>, val move: Boolean)

/** Activity-wide UI state: clipboard and snackbar messages. */
class AppStateViewModel : ViewModel() {
    var clipboard by mutableStateOf<ClipboardContent?>(null)
    /** Snackbar messages: a string resource, or a throwable translated by the UI. */
    sealed interface Message {
        data class Res(val id: Int, val args: List<Any> = emptyList()) : Message
        data class Error(val error: Throwable) : Message
    }
    private val _messages = Channel<Message>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    /** Files that other apps asked us to share via Wi-Fi (from the Share tab or selection). */
    var pendingLanShare by mutableStateOf<List<Location>>(emptyList())
    var pendingLanShareUris by mutableStateOf<List<Uri>>(emptyList())

    fun toast(@androidx.annotation.StringRes id: Int, vararg args: Any) { _messages.trySend(Message.Res(id, args.toList())) }
    fun toastError(e: Throwable) { _messages.trySend(Message.Error(e)) }
}

/** Builds a ViewModel factory that receives the [AppContainer]. */
inline fun <reified VM : ViewModel> containerFactory(crossinline create: (AppContainer) -> VM) =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val app = extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as ErvisioApp
            return create(app.container) as T
        }
    }
