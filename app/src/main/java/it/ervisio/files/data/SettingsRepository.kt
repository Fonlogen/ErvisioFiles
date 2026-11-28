package it.ervisio.files.data

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class SortBy { NAME, DATE, SIZE, TYPE }
enum class ViewMode { LIST, GRID }

/** How the accent color is chosen. */
enum class AccentMode { DYNAMIC, PRESET, CUSTOM }

/** Default accent: "Salvia" green. */
const val DEFAULT_ACCENT = 0xFF3B6939L

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val showHidden: Boolean = false,
    val sortBy: SortBy = SortBy.NAME,
    val sortAscending: Boolean = true,
    val viewMode: ViewMode = ViewMode.LIST,
    val foldersFirst: Boolean = true,
    val accentMode: AccentMode = AccentMode.PRESET,
    val accentColor: Long = DEFAULT_ACCENT,
    val showExtensions: Boolean = true,
    val remoteThumbnails: Boolean = false,
)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val hidden = booleanPreferencesKey("hidden")
        val sort = stringPreferencesKey("sort")
        val asc = booleanPreferencesKey("asc")
        val view = stringPreferencesKey("view")
        val foldersFirst = booleanPreferencesKey("folders_first")
        val favorites = stringSetPreferencesKey("favorites")
        val accentMode = stringPreferencesKey("accent_mode")
        val accentColor = androidx.datastore.preferences.core.longPreferencesKey("accent_color")
        val showExt = booleanPreferencesKey("show_ext")
        val remoteThumbs = booleanPreferencesKey("remote_thumbs")
        val pinSalt = stringPreferencesKey("pin_salt")
        val pinHash = stringPreferencesKey("pin_hash")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            showHidden = p[K.hidden] ?: false,
            sortBy = p[K.sort]?.let { runCatching { SortBy.valueOf(it) }.getOrNull() } ?: SortBy.NAME,
            sortAscending = p[K.asc] ?: true,
            viewMode = p[K.view]?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() } ?: ViewMode.LIST,
            foldersFirst = p[K.foldersFirst] ?: true,
            // Older installs used the "dynamic" switch: map it onto the accent mode.
            accentMode = p[K.accentMode]?.let { runCatching { AccentMode.valueOf(it) }.getOrNull() }
                ?: if (p[K.dynamic] == true) AccentMode.DYNAMIC else AccentMode.PRESET,
            accentColor = p[K.accentColor] ?: DEFAULT_ACCENT,
            showExtensions = p[K.showExt] ?: true,
            remoteThumbnails = p[K.remoteThumbs] ?: false,
        )
    }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    suspend fun setTheme(v: ThemeMode) = set(K.theme, v.name)
    suspend fun setShowHidden(v: Boolean) = set(K.hidden, v)
    suspend fun setSort(by: SortBy, ascending: Boolean) {
        context.dataStore.edit { it[K.sort] = by.name; it[K.asc] = ascending }
    }
    suspend fun setViewMode(v: ViewMode) = set(K.view, v.name)
    suspend fun setFoldersFirst(v: Boolean) = set(K.foldersFirst, v)
    suspend fun setAccent(mode: AccentMode, color: Long? = null) {
        context.dataStore.edit { p ->
            p[K.accentMode] = mode.name
            if (color != null) p[K.accentColor] = color
        }
    }
    suspend fun setShowExtensions(v: Boolean) = set(K.showExt, v)
    suspend fun setRemoteThumbnails(v: Boolean) = set(K.remoteThumbs, v)

    /** Favorites are stored as "sourceId|path". */
    val favorites: Flow<Set<String>> = context.dataStore.data.map { it[K.favorites] ?: emptySet() }

    suspend fun toggleFavorite(sourceId: String, path: String) {
        val key = "$sourceId|$path"
        context.dataStore.edit {
            val cur = it[K.favorites] ?: emptySet()
            it[K.favorites] = if (key in cur) cur - key else cur + key
        }
    }

    suspend fun hasPin(): Boolean = context.dataStore.data.first()[K.pinHash] != null

    suspend fun setPin(pin: String) {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash(pin, salt)
        context.dataStore.edit {
            it[K.pinSalt] = Base64.encodeToString(salt, Base64.NO_WRAP)
            it[K.pinHash] = Base64.encodeToString(hash, Base64.NO_WRAP)
        }
    }

    suspend fun checkPin(pin: String): Boolean {
        val p = context.dataStore.data.first()
        val salt = p[K.pinSalt] ?: return false
        val hash = p[K.pinHash] ?: return false
        return PinHasher.verify(pin, Base64.decode(salt, Base64.NO_WRAP), Base64.decode(hash, Base64.NO_WRAP))
    }
}
