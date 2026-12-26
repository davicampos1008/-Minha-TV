package com.example.domain

import com.example.data.local.MinhaTvDao
import com.example.data.model.ExportChannel
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class LocalServerStatus(
    val isRunning: Boolean = false,
    val port: Int = 8787,
    val allowLan: Boolean = false,
    val localIp: String = "127.0.0.1",
) {
    fun playlistUrl(playlistId: Long): String {
        val host = if (allowLan && localIp.isNotBlank()) localIp else "127.0.0.1"
        return "http://$host:$port/lista/$playlistId.m3u"
    }
}

/**
 * Lightweight HTTP server on the device so any external player (VLC, Kodi, TiviMate, Smart TV)
 * using the playlist link receives automatic real-time updates whenever the user edits or
 * refreshes playlists inside Minha TV.
 */
class LocalPlaylistServer(
    private val dao: MinhaTvDao,
    private val scope: CoroutineScope,
) {
    private val _status = MutableStateFlow(LocalServerStatus())
    val status: StateFlow<LocalServerStatus> = _status.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    fun start(allowLan: Boolean = _status.value.allowLan) {
        stop()
        acceptJob =
            scope.launch(Dispatchers.IO) {
                val bindAddr =
                    if (allowLan) InetAddress.getByName("0.0.0.0") else InetAddress.getByName("127.0.0.1")
                val socket =
                    runCatching { ServerSocket(8787, 16, bindAddr) }
                        .getOrElse { ServerSocket(0, 16, bindAddr) }
                serverSocket = socket
                val port = socket.localPort
                val lanIp = if (allowLan) findLocalIpv4() else "127.0.0.1"
                _status.value =
                    LocalServerStatus(
                        isRunning = true,
                        port = port,
                        allowLan = allowLan,
                        localIp = lanIp,
                    )

                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        handleClient(client)
                    }
                }
            }
    }

    fun setAllowLan(allowLan: Boolean) {
        if (_status.value.isRunning) {
            start(allowLan)
        } else {
            _status.value = _status.value.copy(allowLan = allowLan, localIp = if (allowLan) findLocalIpv4() else "127.0.0.1")
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        _status.value = _status.value.copy(isRunning = false)
    }

    private suspend fun handleClient(client: Socket) {
        client.use { socket ->
            socket.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val path = requestLine.split(' ').getOrNull(1)?.substringBefore('?') ?: "/"

            val responseBody: String
            val contentType: String
            var statusLine = "200 OK"

            when {
                path.startsWith("/lista/") && path.endsWith(".m3u") -> {
                    val idStr = path.removePrefix("/lista/").removeSuffix(".m3u")
                    val playlistId = idStr.toLongOrNull()
                    val playlist = if (playlistId != null) dao.getCustomPlaylistById(playlistId) else null
                    if (playlistId != null && playlist != null) {
                        val entries = dao.getPlaylistEntriesSync(playlistId)
                        val exportList =
                            entries.map {
                                ExportChannel(
                                    name = it.customName,
                                    url = it.bestUrl.ifBlank { it.url },
                                    logoUrl = it.customLogoUrl,
                                    groupTitle = it.customGroup,
                                    tvgId = it.tvgId,
                                    userAgent = it.userAgent,
                                    referrer = it.referrer,
                                )
                            }
                        responseBody = M3uParser.serializePlaylist(exportList, epgUrl = playlist.epgUrl)
                        contentType = "audio/x-mpegurl; charset=utf-8"
                    } else {
                        statusLine = "404 Not Found"
                        responseBody = "#EXTM3U\n# Playlist nao encontrada\n"
                        contentType = "text/plain; charset=utf-8"
                    }
                }
                else -> {
                    val playlists = dao.getAllCustomPlaylists()
                    val base = _status.value
                    responseBody =
                        buildString {
                            appendLine("Minha TV - Servidor Local de Playlists")
                            playlists.forEach { p ->
                                appendLine("- ${p.name}: ${base.playlistUrl(p.id)}")
                            }
                        }
                    contentType = "text/plain; charset=utf-8"
                }
            }

            val bytes = responseBody.toByteArray(Charsets.UTF_8)
            val headers =
                "HTTP/1.1 $statusLine\r\n" +
                    "Content-Type: $contentType\r\n" +
                    "Content-Length: ${bytes.size}\r\n" +
                    "Cache-Control: no-store, no-cache, must-revalidate\r\n" +
                    "Connection: close\r\n\r\n"
            socket.getOutputStream().apply {
                write(headers.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        }
    }

    private fun findLocalIpv4(): String {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.toList()
                ?.asSequence()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList().asSequence() }
                ?.filterIsInstance<Inet4Address>()
                ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress
                ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}
