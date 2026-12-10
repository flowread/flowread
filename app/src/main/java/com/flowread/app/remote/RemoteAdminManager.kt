package com.flowread.app.remote

import com.flowread.app.data.ArticleImporter
import com.flowread.app.data.ArticleRepository
import com.flowread.app.data.SettingsRepository
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class RemoteAdminStatus(
    val enabled: Boolean = false,
    val running: Boolean = false,
    val port: Int = RemoteAdminManager.DEFAULT_PORT,
    val key: String = "",
    val urls: List<String> = emptyList(),
    val error: String? = null,
)

/**
 * Owns the optional LAN management server and keeps it in sync with the
 * persisted setting. The server lives as long as the app process; turning the
 * switch off closes the listening socket immediately.
 */
class RemoteAdminManager(
    private val repository: ArticleRepository,
    private val importer: ArticleImporter,
    private val settingsRepository: SettingsRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow(RemoteAdminStatus())
    val status: StateFlow<RemoteAdminStatus> = _status.asStateFlow()

    private var server: RemoteAdminServer? = null
    private var observerJob: Job? = null

    fun ensureStarted() {
        if (observerJob != null) return
        observerJob = scope.launch {
            settingsRepository.settings
                .map { settings -> settings.remoteAdmin to settings.remoteKey }
                .distinctUntilChanged()
                .collect { (enabled, key) ->
                    if (enabled) {
                        startServer(key)
                    } else {
                        stopServer()
                    }
                }
        }
    }

    private suspend fun startServer(storedKey: String) {
        if (server != null) return
        val key = storedKey.ifBlank { settingsRepository.ensureRemoteKey() }
        val candidate = RemoteAdminServer(
            repository = repository,
            importer = importer,
            accessKey = key,
            port = DEFAULT_PORT,
            scope = scope,
        )
        candidate.start()
            .onSuccess {
                server = candidate
                val urls = localUrls(key)
                _status.value = RemoteAdminStatus(
                    enabled = true,
                    running = true,
                    port = DEFAULT_PORT,
                    key = key,
                    urls = urls,
                )
            }
            .onFailure {
                _status.value = RemoteAdminStatus(
                    enabled = true,
                    running = false,
                    port = DEFAULT_PORT,
                    key = key,
                    error = "端口 $DEFAULT_PORT 无法监听，请确认没有被其他应用占用",
                )
            }
    }

    private fun stopServer() {
        server?.stop()
        server = null
        _status.value = RemoteAdminStatus()
    }

    private fun localUrls(key: String): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()
            .toList()
            .flatMap { network -> network.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { address -> !address.isLoopbackAddress && address.isSiteLocalAddress }
            .map { address -> "http://${address.hostAddress}:$DEFAULT_PORT/?key=$key" }
            .distinct()
    }.getOrDefault(emptyList())

    companion object {
        const val DEFAULT_PORT = 8765
    }
}
