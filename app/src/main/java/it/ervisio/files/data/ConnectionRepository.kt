package it.ervisio.files.data

import it.ervisio.files.vfs.NetworkConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Persists network connections as JSON; secrets are encrypted with [box]. */
class ConnectionRepository(
    private val file: File,
    private val box: SecretBox,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val _connections = MutableStateFlow(load())
    val connections: StateFlow<List<NetworkConnection>> = _connections.asStateFlow()

    private fun load(): List<NetworkConnection> = runCatching {
        if (!file.exists()) return emptyList()
        json.decodeFromString<List<NetworkConnection>>(file.readText()).map {
            it.copy(password = box.decrypt(it.password), privateKey = box.decrypt(it.privateKey))
        }
    }.getOrDefault(emptyList())

    private fun persist(list: List<NetworkConnection>) {
        val encrypted = list.map { it.copy(password = box.encrypt(it.password), privateKey = box.encrypt(it.privateKey)) }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(encrypted))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText()); tmp.delete()
        }
    }

    fun get(id: String): NetworkConnection? = _connections.value.firstOrNull { it.id == id }

    /** Inserts or updates; returns the saved connection (with an id). */
    suspend fun save(connection: NetworkConnection): NetworkConnection = mutex.withLock {
        val c = if (connection.id.isBlank()) connection.copy(id = "net-" + UUID.randomUUID().toString().take(8)) else connection
        val list = _connections.value.toMutableList()
        val idx = list.indexOfFirst { it.id == c.id }
        if (idx >= 0) list[idx] = c else list += c
        withContext(Dispatchers.IO) { persist(list) }
        _connections.value = list
        c
    }

    suspend fun delete(id: String) = mutex.withLock {
        val list = _connections.value.filterNot { it.id == id }
        withContext(Dispatchers.IO) { persist(list) }
        _connections.value = list
    }

    suspend fun updateFingerprint(id: String, fingerprint: String) {
        get(id)?.let { save(it.copy(hostKeyFingerprint = fingerprint)) }
    }
}
