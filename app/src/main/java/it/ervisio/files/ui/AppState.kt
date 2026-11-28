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

/** Non-null when another app launched us to pick a file (ACTION_GET_CONTENT). */
val LocalPicker = compositionLocalOf<((List<java.io.File>) -> Unit)?> { null }

/** Items cut or copied, waiting to be pasted. */
data class ClipboardContent(val items: List<Location>, val move: Boolean)

/** Activity-wide UI state: clipboard and snackbar messages. */
class AppStateViewModel : ViewModel() {
    var clipboard by mutableStateOf<ClipboardContent?>(null)
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()
    /** Files that other apps asked us to share via Wi-Fi (from the Share tab or selection). */
    var pendingLanShare by mutableStateOf<List<Location>>(emptyList())
    var pendingLanShareUris by mutableStateOf<List<Uri>>(emptyList())

    fun toast(msg: String) { _messages.trySend(msg) }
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
