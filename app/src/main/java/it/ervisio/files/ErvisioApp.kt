package it.ervisio.files

import android.app.Application
import android.os.Environment
import it.ervisio.files.data.ConnectionRepository
import it.ervisio.files.data.KeystoreSecretBox
import it.ervisio.files.data.ProviderRegistry
import it.ervisio.files.data.SecretBox
import it.ervisio.files.data.SettingsRepository
import it.ervisio.files.domain.MediaRepository
import it.ervisio.files.domain.TransferManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.File
import java.security.Security

/** Manual dependency container. */
class AppContainer(app: Application, secretBox: SecretBox = KeystoreSecretBox()) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(app)
    val connections = ConnectionRepository(File(app.filesDir, "connections.json"), secretBox)
    val media = MediaRepository(app)
    val registry = ProviderRegistry(
        connections = connections,
        externalRoot = Environment.getExternalStorageDirectory(),
        safeRoot = File(app.filesDir, "safe"),
        cacheDir = app.cacheDir,
        scope = scope,
    )
    val transfers = TransferManager(registry, scope)
    val openCacheDir = File(app.cacheDir, "open")
}

open class ErvisioApp : Application() {
    lateinit var container: AppContainer
        private set

    /** Overridden in tests, where the Android Keystore is not available. */
    protected open fun createSecretBox(): SecretBox = KeystoreSecretBox()

    override fun onCreate() {
        super.onCreate()
        // Android ships a stripped-down BouncyCastle: replace it with the full one needed by sshj/smbj.
        Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
        Security.insertProviderAt(BouncyCastleProvider(), 1)
        container = AppContainer(this, createSecretBox())
        // Clear temporary files opened from network locations in previous sessions.
        container.openCacheDir.deleteRecursively()
    }
}
