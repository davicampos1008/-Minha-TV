package com.example.domain

import com.example.curation.CurationExporter
import com.example.data.local.CurationDao
import com.example.data.local.MinhaTvDao
import com.example.data.local.TriageStreamRow
import com.example.data.model.ContentKind
import com.example.data.model.ExportChannel
import com.example.data.model.SecurityLevel
import com.example.data.repository.CurationRepository
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class LocalServerStatus(
    val isRunning: Boolean = false,
    val port: Int = 8787,
    val allowLan: Boolean = false,
    val localIp: String = "127.0.0.1",
) {
    fun baseUrl(): String {
        val host = if (allowLan && localIp.isNotBlank()) localIp else "127.0.0.1"
        return "http://$host:$port"
    }

    fun playlistUrl(playlistId: Long): String = "${baseUrl()}/lista/$playlistId.m3u"

    fun curatedM3uUrl(): String = "${baseUrl()}/curado.m3u"

    fun curatedJsonUrl(): String = "${baseUrl()}/curado.json"

    fun xtreamApiUrl(): String = "${baseUrl()}/player_api.php"

    fun tvReceiverUrl(): String = "${baseUrl()}/tv"

    fun proxyUrlForStream(streamId: Long): String = "http://127.0.0.1:$port/proxy?streamId=$streamId"
}

enum class TvCastQualityProfile(val label: String, val maxBitrateKbps: Int, val targetBufferSec: Int) {
    AUTO_ADAPTIVE("Automático (Fluido + Qualidade)", 4500, 35),
    LOW_BANDWIDTH_FLUID("Internet Lenta (Anti-Travamento)", 1800, 50),
    HIGH_QUALITY("Máxima Qualidade (FHD / 4K)", 12000, 28),
}

data class TvCastStreamInfo(
    val title: String = "",
    val streamUrl: String = "",
    val groupTitle: String = "",
    val fallbackUrls: List<String> = emptyList(),
    val qualityProfile: TvCastQualityProfile = TvCastQualityProfile.AUTO_ADAPTIVE,
    val updatedAtMs: Long = 0L,
)

/**
 * Local loopback/LAN HTTP server providing:
 * 1. Live custom M3U playlists (/lista/{id}.m3u)
 * 2. Curated M3U (/curado.m3u, /get.php) & Internal JSON (/curado.json)
 * 3. Virtual Xtream panel endpoints (/player_api.php, /movie/..., /live/..., /series/...)
 * 4. Range-supporting local HTTP proxy (/proxy?streamId=...) injecting per-server headers
 */
class LocalPlaylistServer(
    private val dao: MinhaTvDao,
    private val scope: CoroutineScope,
    private val curationDao: CurationDao? = null,
    private val curationRepository: CurationRepository? = null,
    private val curationExporter: CurationExporter? = null,
    baseHttpClient: OkHttpClient = OkHttpClient(),
) {
    private val _status = MutableStateFlow(LocalServerStatus())
    val status: StateFlow<LocalServerStatus> = _status.asStateFlow()

    private val proxyClient =
        baseHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    private var activeTvStream: TvCastStreamInfo = TvCastStreamInfo()

    @Volatile
    private var castQualityProfile: TvCastQualityProfile = TvCastQualityProfile.AUTO_ADAPTIVE

    fun setCastQualityProfile(profile: TvCastQualityProfile) {
        castQualityProfile = profile
        val cur = activeTvStream
        if (cur.streamUrl.isNotBlank()) {
            activeTvStream = cur.copy(qualityProfile = profile, updatedAtMs = System.currentTimeMillis())
        }
    }

    fun getCastQualityProfile(): TvCastQualityProfile = castQualityProfile

    fun setNowPlayingForTv(
        title: String,
        streamUrl: String,
        groupTitle: String = "",
        fallbackUrls: List<String> = emptyList(),
    ) {
        if (streamUrl.isBlank()) return
        val effectiveProfile = castQualityProfile
        val ordered = selectOptimalTvStreamOrder(streamUrl, fallbackUrls, effectiveProfile)
        activeTvStream =
            TvCastStreamInfo(
                title = title.ifBlank { "Minha TV" },
                streamUrl = ordered.first(),
                groupTitle = groupTitle,
                fallbackUrls = ordered.drop(1).take(5),
                qualityProfile = effectiveProfile,
                updatedAtMs = System.currentTimeMillis(),
            )
    }

    fun getNowPlayingForTv(): TvCastStreamInfo = activeTvStream

    /**
     * Picks the smoothest stream order for TV playback:
     * on slow internet / LOW_BANDWIDTH_FLUID, prefers adaptive HLS (.m3u8) or HD/720p mirrors
     * over heavy raw 4K/.mkv streams so the TV stays fluid without freezing.
     */
    private fun selectOptimalTvStreamOrder(
        primaryUrl: String,
        fallbackUrls: List<String>,
        profile: TvCastQualityProfile,
    ): List<String> {
        val all = (listOf(primaryUrl) + fallbackUrls).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (all.size <= 1 || profile == TvCastQualityProfile.HIGH_QUALITY) return all
        return all.sortedByDescending { u ->
            val l = u.lowercase()
            var score = 0
            if (l.contains(".m3u8")) score += 30 // Adaptive bitrate HLS
            if (profile == TvCastQualityProfile.LOW_BANDWIDTH_FLUID) {
                if (l.contains("720") || l.contains("480") || l.contains("sd") || l.contains("hd")) score += 18
                if (l.contains("4k") || l.contains("2160") || l.contains("uhd") || l.endsWith(".mkv")) score -= 25
            }
            if (u == primaryUrl) score += 5
            score
        }
    }

    fun start(allowLan: Boolean = _status.value.allowLan) {
        stop()
        acceptJob =
            scope.launch(Dispatchers.IO) {
                val bindAddr =
                    if (allowLan) InetAddress.getByName("0.0.0.0") else InetAddress.getByName("127.0.0.1")
                val socket =
                    runCatching { ServerSocket(8787, 32, bindAddr) }
                        .getOrElse { ServerSocket(0, 32, bindAddr) }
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
            _status.value =
                _status.value.copy(
                    allowLan = allowLan,
                    localIp = if (allowLan) findLocalIpv4() else "127.0.0.1",
                )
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
            socket.soTimeout = 15_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val rawTarget = requestLine.split(' ').getOrNull(1) ?: "/"
            val path = rawTarget.substringBefore('?')
            val queryParams = parseQuery(rawTarget.substringAfter('?', ""))

            val requestHeaders = LinkedHashMap<String, String>()
            while (true) {
                val hLine = reader.readLine() ?: break
                if (hLine.isBlank()) break
                val colon = hLine.indexOf(':')
                if (colon > 0) {
                    requestHeaders[hLine.substring(0, colon).trim().lowercase()] =
                        hLine.substring(colon + 1).trim()
                }
            }

            if (path == "/proxy") {
                handleProxyStream(socket, queryParams, requestHeaders)
                return
            }

            var statusLine = "200 OK"
            var contentType = "text/plain; charset=utf-8"
            var extraHeader = ""
            val responseBody: String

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
                    }
                }

                path == "/curado.m3u" || path == "/get.php" -> {
                    val includeDead = queryParams["includeDead"] == "1"
                    val res = curationExporter?.exportExtendedM3u(includeDead = includeDead)
                    responseBody = res?.contentText ?: "#EXTM3U\n"
                    contentType = "audio/x-mpegurl; charset=utf-8"
                }

                path == "/curado.json" -> {
                    val includeDead = queryParams["includeDead"] == "1"
                    val res = curationExporter?.exportInternalJson(includeDead = includeDead)
                    responseBody = res?.contentText ?: "[]"
                    contentType = "application/json; charset=utf-8"
                }

                path == "/player_api.php" -> {
                    responseBody = buildVirtualXtreamResponse(queryParams)
                    contentType = "application/json; charset=utf-8"
                }

                path.startsWith("/movie/") || path.startsWith("/live/") || path.startsWith("/series/") -> {
                    val lastSeg = path.substringAfterLast('/').substringBefore('.')
                    val streamId = lastSeg.toLongOrNull()
                    val stream = if (streamId != null) curationDao?.getStreamById(streamId) else null
                    if (stream != null) {
                        val target = "${_status.value.baseUrl()}/proxy?streamId=${stream.id}"
                        statusLine = "302 Found"
                        extraHeader = "Location: $target\r\n"
                        responseBody = ""
                    } else {
                        statusLine = "404 Not Found"
                        responseBody = "Stream nao encontrado"
                    }
                }

                path == "/tv-now.json" -> {
                    val info = activeTvStream
                    responseBody =
                        JSONObject().apply {
                            put("title", info.title)
                            put("url", info.streamUrl)
                            put("group", info.groupTitle)
                            put("profile", info.qualityProfile.name)
                            put("profileLabel", info.qualityProfile.label)
                            put("maxBitrateKbps", info.qualityProfile.maxBitrateKbps)
                            put("targetBufferSec", info.qualityProfile.targetBufferSec)
                            put("fallbacks", JSONArray(info.fallbackUrls))
                            put("updatedAtMs", info.updatedAtMs)
                        }.toString()
                    contentType = "application/json; charset=utf-8"
                    extraHeader = "Access-Control-Allow-Origin: *\r\n"
                }

                path == "/tv" -> {
                    responseBody = buildSmartTvReceiverHtml()
                    contentType = "text/html; charset=utf-8"
                }

                else -> {
                    val playlists = dao.getAllCustomPlaylists()
                    val base = _status.value
                    responseBody =
                        buildString {
                            appendLine("Minha TV - Servidor Local (Curadoria & Xtream Virtual)")
                            appendLine("- Assistir na TV (Navegador): ${base.tvReceiverUrl()}")
                            appendLine("- Curado M3U: ${base.curatedM3uUrl()}")
                            appendLine("- Curado JSON: ${base.curatedJsonUrl()}")
                            appendLine("- Xtream Virtual API: ${base.xtreamApiUrl()}")
                            playlists.forEach { p ->
                                appendLine("- ${p.name}: ${base.playlistUrl(p.id)}")
                            }
                        }
                }
            }

            val bytes = responseBody.toByteArray(Charsets.UTF_8)
            val headers =
                "HTTP/1.1 $statusLine\r\n" +
                    extraHeader +
                    "Content-Type: $contentType\r\n" +
                    "Content-Length: ${bytes.size}\r\n" +
                    "Access-Control-Allow-Origin: *\r\n" +
                    "Cache-Control: no-store, no-cache, must-revalidate\r\n" +
                    "Connection: close\r\n\r\n"
            socket.getOutputStream().apply {
                write(headers.toByteArray(Charsets.US_ASCII))
                if (bytes.isNotEmpty()) write(bytes)
                flush()
            }
        }
    }

    private suspend fun buildVirtualXtreamResponse(params: Map<String, String>): String {
        val action = params["action"].orEmpty().lowercase()
        val rows = curationDao?.getExportableStreamsSync(includeDead = false).orEmpty()
        val bestByContent = deduplicateBest(rows)

        return when (action) {
            "get_vod_categories", "get_live_categories", "get_series_categories" -> {
                val targetKinds =
                    when (action) {
                        "get_live_categories" -> setOf(ContentKind.CHANNEL)
                        "get_series_categories" -> setOf(ContentKind.SERIES, ContentKind.EPISODE)
                        else -> setOf(ContentKind.MOVIE)
                    }
                val groups =
                    bestByContent
                        .filter { it.contentKind in targetKinds }
                        .map { it.groupTitle.ifBlank { "Geral" } }
                        .distinct()
                        .sorted()
                val arr = JSONArray()
                groups.forEachIndexed { idx, grp ->
                    arr.put(
                        JSONObject()
                            .put("category_id", "${idx + 1}")
                            .put("category_name", grp)
                            .put("parent_id", 0)
                    )
                }
                arr.toString()
            }

            "get_vod_streams" -> {
                val arr = JSONArray()
                bestByContent
                    .filter { it.contentKind == ContentKind.MOVIE }
                    .forEach { row ->
                        arr.put(
                            JSONObject()
                                .put("num", row.streamId)
                                .put("name", row.contentTitle)
                                .put("stream_type", "movie")
                                .put("stream_id", row.streamId)
                                .put("stream_icon", row.tvgLogo.ifBlank { row.poster })
                                .put("category_id", "1")
                                .put("container_extension", row.container.ifBlank { "mp4" })
                                .put("rating", (row.score / 10.0))
                        )
                    }
                arr.toString()
            }

            "get_live_streams" -> {
                val arr = JSONArray()
                bestByContent
                    .filter { it.contentKind == ContentKind.CHANNEL }
                    .forEach { row ->
                        arr.put(
                            JSONObject()
                                .put("num", row.streamId)
                                .put("name", row.contentTitle)
                                .put("stream_type", "live")
                                .put("stream_id", row.streamId)
                                .put("stream_icon", row.tvgLogo.ifBlank { row.poster })
                                .put("epg_channel_id", row.tvgId)
                                .put("category_id", "1")
                        )
                    }
                arr.toString()
            }

            "get_series" -> {
                val arr = JSONArray()
                bestByContent
                    .filter { it.contentKind == ContentKind.SERIES || it.contentKind == ContentKind.EPISODE }
                    .groupBy { it.contentTitle }
                    .entries
                    .forEachIndexed { idx, (title, eps) ->
                        val first = eps.first()
                        arr.put(
                            JSONObject()
                                .put("num", idx + 1)
                                .put("series_id", first.contentId)
                                .put("name", title)
                                .put("cover", first.poster)
                                .put("category_id", "1")
                        )
                    }
                arr.toString()
            }

            "get_series_info" -> {
                val seriesId = params["series_id"]?.toLongOrNull()
                val targetContent = if (seriesId != null) curationDao?.getContentById(seriesId) else null
                val matchingEps =
                    if (targetContent != null) {
                        bestByContent.filter {
                            it.contentTitle.equals(targetContent.title, ignoreCase = true) &&
                                (it.contentKind == ContentKind.EPISODE || it.contentKind == ContentKind.SERIES)
                        }
                    } else {
                        emptyList()
                    }
                val episodesObj = JSONObject()
                matchingEps.groupBy { it.season ?: 1 }.forEach { (season, list) ->
                    val epArr = JSONArray()
                    list.sortedBy { it.episode ?: 0 }.forEach { ep ->
                        epArr.put(
                            JSONObject()
                                .put("id", ep.streamId.toString())
                                .put("episode_num", ep.episode ?: 1)
                                .put("season", season)
                                .put("title", ep.contentTitle)
                                .put("container_extension", ep.container.ifBlank { "mp4" })
                        )
                    }
                    episodesObj.put(season.toString(), epArr)
                }
                JSONObject()
                    .put("episodes", episodesObj)
                    .put("info", JSONObject().put("name", targetContent?.title.orEmpty()))
                    .toString()
            }

            else -> {
                // Standard Xtream Auth Handshake Info
                val status = _status.value
                JSONObject()
                    .put(
                        "user_info",
                        JSONObject()
                            .put("username", "minhatv")
                            .put("status", "Active")
                            .put("auth", 1)
                            .put("exp_date", "4102444800")
                            .put("max_connections", "10")
                            .put("active_cons", "1"),
                    )
                    .put(
                        "server_info",
                        JSONObject()
                            .put("url", status.localIp)
                            .put("port", status.port.toString())
                            .put("server_protocol", "http"),
                    )
                    .toString()
            }
        }
    }

    /**
     * Local HTTP proxy with Range passthrough and per-server decrypted header injection.
     * Restricted strictly to streams registered in the local SQLite database.
     */
    private suspend fun handleProxyStream(
        socket: Socket,
        queryParams: Map<String, String>,
        inboundHeaders: Map<String, String>,
    ) {
        val streamId = queryParams["streamId"]?.toLongOrNull()
        val stream = if (streamId != null) curationDao?.getStreamById(streamId) else null
        if (stream == null) {
            writeErrorResponse(socket, "404 Not Found", "Stream nao encontrado no banco")
            return
        }
        val targetUrl = stream.resolvedUrl.ifBlank { stream.rawUrl }
        if (LinkSecurityAnalyzer.analyzeUrl(targetUrl).level == SecurityLevel.DANGEROUS) {
            writeErrorResponse(socket, "403 Forbidden", "URL bloqueada por seguranca")
            return
        }

        val server = curationDao?.getServerById(stream.serverId)
        val serverHeaders =
            if (server != null && curationRepository != null) {
                curationRepository.decryptServerCredentials(server).headers
            } else {
                emptyMap()
            }

        val reqBuilder = Request.Builder().url(targetUrl).get()
        var hasUa = false
        serverHeaders.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }
        if (!hasUa) reqBuilder.header("User-Agent", "MinhaTV/1.0 (Android Proxy)")
        inboundHeaders["range"]?.let { reqBuilder.header("Range", it) }

        runCatching {
            proxyClient.newCall(reqBuilder.build()).execute().use { upstream ->
                val out = socket.getOutputStream()
                val ct = upstream.header("Content-Type") ?: "application/octet-stream"
                val contentRange = upstream.header("Content-Range")
                val acceptRanges = upstream.header("Accept-Ranges") ?: "bytes"
                val contentLen = upstream.header("Content-Length")

                val headerBlock =
                    buildString {
                        append("HTTP/1.1 ${upstream.code} ${upstream.message.ifBlank { "OK" }}\r\n")
                        append("Content-Type: $ct\r\n")
                        append("Accept-Ranges: $acceptRanges\r\n")
                        if (!contentRange.isNullOrBlank()) append("Content-Range: $contentRange\r\n")
                        if (!contentLen.isNullOrBlank()) append("Content-Length: $contentLen\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                out.write(headerBlock.toByteArray(Charsets.US_ASCII))

                val buf = ByteArray(32 * 1024)
                upstream.body?.byteStream()?.use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                }
                out.flush()
            }
        }.onFailure {
            runCatching { writeErrorResponse(socket, "502 Bad Gateway", it.message ?: "Erro proxy") }
        }
    }

    private fun writeErrorResponse(socket: Socket, status: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers =
            "HTTP/1.1 $status\r\n" +
                "Content-Type: text/plain; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(headers.toByteArray(Charsets.US_ASCII))
            write(bytes)
            flush()
        }
    }

    private fun deduplicateBest(rows: List<TriageStreamRow>): List<TriageStreamRow> {
        val best = LinkedHashMap<String, TriageStreamRow>()
        for (row in rows) {
            val cur = best[row.canonicalKey]
            if (cur == null || row.score > cur.score) {
                best[row.canonicalKey] = row
            }
        }
        return best.values.toList()
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                map[k] = v
            }
        }
        return map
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

    private fun buildSmartTvReceiverHtml(): String =
        """<!DOCTYPE html>
<html lang="pt-BR">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>Minha TV • Receptor Smart TV Fluido</title>
<style>
  html,body{margin:0;padding:0;width:100%;height:100%;background:#06080d;color:#f8fafc;font-family:system-ui,-apple-system,sans-serif;overflow:hidden}
  #wrap{position:relative;width:100%;height:100%;display:flex;align-items:center;justify-content:center}
  video{width:100%;height:100%;background:#000;object-fit:contain}
  #hud{position:absolute;top:16px;left:16px;right:16px;display:flex;justify-content:space-between;align-items:center;pointer-events:none;transition:opacity .4s}
  .pill{background:rgba(12,18,28,.82);border:1px solid rgba(56,189,248,.35);padding:10px 16px;border-radius:12px;backdrop-filter:blur(8px)}
  .title{font-size:18px;font-weight:700;color:#fff}
  .sub{font-size:13px;color:#94a3b8;margin-top:2px}
  .badge{font-size:12px;font-weight:700;color:#22d3ee;background:rgba(34,211,238,.12);border:1px solid rgba(34,211,238,.4);padding:6px 12px;border-radius:999px}
  #empty{position:absolute;text-align:center;padding:32px;max-width:560px}
  #empty h1{color:#e50914;margin:0 0 10px 0;font-size:32px}
  #empty p{color:#cbd5e1;font-size:16px;line-height:1.5}
</style>
<script src="https://cdn.jsdelivr.net/npm/hls.js@latest"></script>
</head>
<body>
<div id="wrap">
  <video id="player" controls autoplay playsinline preload="auto"></video>
  <div id="hud">
    <div class="pill">
      <div class="title" id="chTitle">Minha TV • Conectado</div>
      <div class="sub" id="chSub">Aguardando canal ou filme do celular...</div>
    </div>
    <div class="badge" id="netBadge">Modo Fluido • Adaptativo</div>
  </div>
  <div id="empty">
    <h1>MINHA TV</h1>
    <p>TV conectada com sucesso na rede Wi-Fi!<br/>Dê Play em qualquer canal, filme ou série no celular e o vídeo abrirá com buffer inteligente anti-travamento aqui.</p>
  </div>
</div>
<script>
  const video = document.getElementById('player');
  const titleEl = document.getElementById('chTitle');
  const subEl = document.getElementById('chSub');
  const netBadge = document.getElementById('netBadge');
  const emptyEl = document.getElementById('empty');
  let currentUrl = '';
  let fallbackQueue = [];
  let currentTitle = '';
  let currentGroup = '';
  let currentProfile = 'AUTO_ADAPTIVE';
  let currentBufferSec = 35;
  let currentMaxBitrate = 4500;
  let hls = null;

  function loadStream(url, title, group, profile, bufferSec, maxBitrateKbps, fallbacks) {
    if (!url || (url === currentUrl && profile === currentProfile)) return;
    currentUrl = url;
    currentTitle = title || 'Minha TV';
    currentGroup = group || 'Transmitindo pelo Wi-Fi local';
    currentProfile = profile || 'AUTO_ADAPTIVE';
    currentBufferSec = bufferSec || 35;
    currentMaxBitrate = maxBitrateKbps || 4500;
    fallbackQueue = Array.isArray(fallbacks) ? fallbacks.slice() : [];
    emptyEl.style.display = 'none';
    titleEl.textContent = currentTitle;
    subEl.textContent = currentGroup;
    netBadge.textContent = currentProfile === 'LOW_BANDWIDTH_FLUID'
      ? 'Modo Internet Lenta • Anti-Travamento'
      : (currentProfile === 'HIGH_QUALITY' ? 'Máxima Qualidade' : 'Fluido Adaptativo');
    attachUrl(url);
  }

  function tryNextFallback() {
    if (fallbackQueue.length === 0) return;
    const nextUrl = fallbackQueue.shift();
    subEl.textContent = currentGroup + ' • Alternando servidor reserva...';
    attachUrl(nextUrl);
  }

  function attachUrl(url) {
    if (hls) { hls.destroy(); hls = null; }
    if (window.Hls && Hls.isSupported() && (url.includes('.m3u8') || url.includes('m3u'))) {
      const lowNet = currentProfile === 'LOW_BANDWIDTH_FLUID';
      hls = new Hls({
        enableWorker: true,
        lowLatencyMode: false,
        startLevel: lowNet ? 0 : -1,
        capLevelToPlayerSize: true,
        autoStartLoad: true,
        maxBufferLength: currentBufferSec,
        maxMaxBufferLength: Math.max(currentBufferSec * 2, 75),
        backBufferLength: 15,
        abrEwmaDefaultEstimate: lowNet ? 450000 : 1200000,
        abrBandWidthFactor: 0.78,
        abrBandWidthUpFactor: 0.65,
        fragLoadingMaxRetry: 6,
        manifestLoadingMaxRetry: 4,
        levelLoadingMaxRetry: 4,
      });
      hls.loadSource(url);
      hls.attachMedia(video);
      hls.on(Hls.Events.MANIFEST_PARSED, (_, data) => {
        if (lowNet && data && data.levels && data.levels.length > 1) {
          const capIdx = data.levels.findIndex(l => (l.bitrate || 0) <= currentMaxBitrate * 1000);
          if (capIdx >= 0) hls.autoLevelCapping = capIdx;
        }
        video.play().catch(() => {});
      });
      hls.on(Hls.Events.ERROR, (_, err) => {
        if (!err.fatal) return;
        if (err.type === Hls.ErrorTypes.NETWORK_ERROR) {
          hls.startLoad();
        } else if (err.type === Hls.ErrorTypes.MEDIA_ERROR) {
          hls.recoverMediaError();
        } else {
          tryNextFallback();
        }
      });
    } else {
      video.src = url;
      video.onerror = () => tryNextFallback();
      video.play().catch(() => {});
    }
  }

  setInterval(() => {
    try {
      if (video.buffered && video.buffered.length > 0 && !video.paused) {
        const ahead = Math.max(0, Math.round(video.buffered.end(video.buffered.length - 1) - video.currentTime));
        netBadge.textContent = (currentProfile === 'LOW_BANDWIDTH_FLUID' ? 'Internet Lenta' : 'Fluido') + ' • Buffer ' + ahead + 's';
      }
    } catch (e) {}
  }, 3000);

  async function poll() {
    try {
      const r = await fetch('/tv-now.json?t=' + Date.now(), { cache: 'no-store' });
      const data = await r.json();
      if (data && data.url) {
        loadStream(data.url, data.title, data.group, data.profile, data.targetBufferSec, data.maxBitrateKbps, data.fallbacks);
      }
    } catch (e) {}
  }
  poll();
  setInterval(poll, 2500);
</script>
</body>
</html>"""
}
