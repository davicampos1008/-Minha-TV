package com.example.curation

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import com.example.data.local.ContentEntity
import com.example.data.local.ServerEntity
import com.example.data.local.StreamEntity
import com.example.data.model.ContentKind
import com.example.data.model.SecurityLevel
import com.example.data.model.ServerKind
import com.example.data.repository.CurationRepository
import com.example.data.repository.TmdbRepository
import com.example.domain.LinkSecurityAnalyzer
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class IngestionResultSummary(
    val serverId: Long,
    val totalSeen: Int,
    val insertedStreams: Int,
    val itemErrors: Int,
    val finalCursor: Int,
)

/**
 * Streaming, offset-resumable, deduplicated ingestion pipeline for M3U, Xtream, Stalker, Addon, and JSON servers.
 * Never loads huge M3U/JSON payloads wholly into RAM when streaming is available.
 * Single-item failures are logged per server without aborting the batch.
 */
class ServerIngestionEngine(
    private val context: Context,
    baseHttpClient: OkHttpClient,
    private val repository: CurationRepository,
    private val tmdbRepository: TmdbRepository,
    private val onDebridAuthFailure: (suspend (serverId: Long, httpCode: Int, detail: String) -> Unit)? = null,
) {
    private val client =
        baseHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    private val attrRegex = Regex("""([A-Za-z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")

    suspend fun ingestServer(
        server: ServerEntity,
        startOffset: Int,
        allowTmdbLookup: Boolean,
        shouldPauseOrCancel: () -> Boolean,
        onProgress: suspend (processed: Int, total: Int, cursor: Int) -> Unit,
    ): IngestionResultSummary {
        val creds = repository.decryptServerCredentials(server)
        return when (server.kind) {
            ServerKind.M3U ->
                ingestM3uStreaming(
                    server = server,
                    headers = creds.headers,
                    startOffset = startOffset,
                    allowTmdbLookup = allowTmdbLookup,
                    shouldStop = shouldPauseOrCancel,
                    onProgress = onProgress,
                )
            ServerKind.XTREAM ->
                ingestXtream(
                    server = server,
                    username = creds.username,
                    password = creds.password,
                    headers = creds.headers,
                    startOffset = startOffset,
                    allowTmdbLookup = allowTmdbLookup,
                    shouldStop = shouldPauseOrCancel,
                    onProgress = onProgress,
                )
            ServerKind.STALKER ->
                ingestStalker(
                    server = server,
                    mac = creds.mac,
                    headers = creds.headers,
                    startOffset = startOffset,
                    allowTmdbLookup = allowTmdbLookup,
                    shouldStop = shouldPauseOrCancel,
                    onProgress = onProgress,
                )
            ServerKind.ADDON ->
                ingestAddon(
                    server = server,
                    headers = creds.headers,
                    startOffset = startOffset,
                    allowTmdbLookup = allowTmdbLookup,
                    shouldStop = shouldPauseOrCancel,
                    onProgress = onProgress,
                )
            ServerKind.JSON ->
                ingestJsonStreaming(
                    server = server,
                    headers = creds.headers,
                    startOffset = startOffset,
                    allowTmdbLookup = allowTmdbLookup,
                    shouldStop = shouldPauseOrCancel,
                    onProgress = onProgress,
                )
        }
    }

    private suspend fun ingestM3uStreaming(
        server: ServerEntity,
        headers: Map<String, String>,
        startOffset: Int,
        allowTmdbLookup: Boolean,
        shouldStop: () -> Boolean,
        onProgress: suspend (Int, Int, Int) -> Unit,
    ): IngestionResultSummary {
        val inputStream: InputStream =
            if (server.baseUrl.startsWith("content://", ignoreCase = true)) {
                context.contentResolver.openInputStream(Uri.parse(server.baseUrl))
                    ?: error("Não foi possível abrir o arquivo M3U local.")
            } else {
                val resp = client.newCall(buildRequest(server.baseUrl, headers)).execute()
                if (!resp.isSuccessful) {
                    resp.close()
                    error("Falha ao baixar M3U (HTTP ${resp.code})")
                }
                val bodyStream = resp.body?.byteStream() ?: run {
                    resp.close()
                    error("Resposta M3U vazia")
                }
                object : InputStream() {
                    override fun read(): Int = bodyStream.read()
                    override fun read(b: ByteArray, off: Int, len: Int): Int = bodyStream.read(b, off, len)
                    override fun close() {
                        runCatching { bodyStream.close() }
                        runCatching { resp.close() }
                    }
                }
            }

        var itemIndex = 0
        var inserted = 0
        var errors = 0

        inputStream.use { stream ->
            val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8), 32 * 1024)
            var pendingName = ""
            var pendingLogo = ""
            var pendingGroup = ""
            var pendingTvgId = ""

            fun resetMeta() {
                pendingName = ""
                pendingLogo = ""
                pendingGroup = ""
                pendingTvgId = ""
            }

            while (true) {
                if (shouldStop()) throw CancellationException("Pausado/cancelado no offset $itemIndex")
                val rawLine = reader.readLine() ?: break
                val line = rawLine.trim().removePrefix("\uFEFF")
                if (line.isEmpty()) continue

                when {
                    line.startsWith("#EXTM3U", ignoreCase = true) -> Unit
                    line.startsWith("#EXTINF", ignoreCase = true) -> {
                        resetMeta()
                        val commaIdx = findTitleCommaIndex(line)
                        val meta = if (commaIdx >= 0) line.substring(0, commaIdx) else line
                        val title = if (commaIdx >= 0) line.substring(commaIdx + 1).trim() else ""
                        val attrs = LinkedHashMap<String, String>()
                        attrRegex.findAll(meta).forEach { m ->
                            val k = m.groupValues[1].lowercase()
                            val v = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
                            attrs[k] = v.trim()
                        }
                        pendingTvgId = attrs["tvg-id"].orEmpty()
                        pendingLogo = attrs["tvg-logo"].orEmpty().ifBlank { attrs["logo"].orEmpty() }
                        pendingGroup = attrs["group-title"].orEmpty()
                        pendingName = title.ifBlank { attrs["tvg-name"].orEmpty() }
                    }
                    line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        if (pendingGroup.isBlank()) pendingGroup = line.substringAfter(':', "").trim()
                    }
                    line.startsWith("#") -> Unit
                    else -> {
                        val url = line.substringBefore('|').trim()
                        if (url.contains("://")) {
                            val currentIdx = itemIndex++
                            if (currentIdx >= startOffset) {
                                val ok =
                                    persistSingleItemSafely(
                                        serverId = server.id,
                                        rawTitle = pendingName.ifBlank { url.substringAfterLast('/').substringBefore('?') },
                                        rawUrl = url,
                                        poster = pendingLogo,
                                        groupTitle = pendingGroup.ifBlank { "Sem grupo" },
                                        tvgId = pendingTvgId,
                                        allowTmdbLookup = allowTmdbLookup,
                                    )
                                if (ok == true) inserted++ else if (ok == null) errors++
                                if (itemIndex % 25 == 0) {
                                    onProgress(itemIndex, 0, itemIndex)
                                }
                            }
                        }
                        resetMeta()
                    }
                }
            }
        }

        onProgress(itemIndex, itemIndex, itemIndex)
        return IngestionResultSummary(server.id, itemIndex, inserted, errors, itemIndex)
    }

    private suspend fun ingestXtream(
        server: ServerEntity,
        username: String,
        password: String,
        headers: Map<String, String>,
        startOffset: Int,
        allowTmdbLookup: Boolean,
        shouldStop: () -> Boolean,
        onProgress: suspend (Int, Int, Int) -> Unit,
    ): IngestionResultSummary {
        val base = server.baseUrl.trimEnd('/')
        val userEnc = Uri.encode(username)
        val passEnc = Uri.encode(password)

        val vodList =
            runCatching {
                fetchJsonArray("$base/player_api.php?username=$userEnc&password=$passEnc&action=get_vod_streams", headers)
            }.getOrElse { err ->
                repository.appendServerLog(server.id, "WARN", "Xtream get_vod_streams falhou", err.message.orEmpty())
                JSONArray()
            }

        val seriesList =
            runCatching {
                fetchJsonArray("$base/player_api.php?username=$userEnc&password=$passEnc&action=get_series", headers)
            }.getOrElse { err ->
                repository.appendServerLog(server.id, "WARN", "Xtream get_series falhou", err.message.orEmpty())
                JSONArray()
            }

        var cursor = 0
        var inserted = 0
        var errors = 0
        val estimatedTotal = vodList.length() + seriesList.length() * 5

        // VOD Movies
        for (i in 0 until vodList.length()) {
            if (shouldStop()) throw CancellationException("Pausado no offset $cursor")
            val obj = vodList.optJSONObject(i) ?: continue
            val idx = cursor++
            if (idx < startOffset) continue

            val streamId = obj.optString("stream_id").ifBlank { obj.optInt("stream_id", 0).toString() }
            val ext = obj.optString("container_extension", "mp4").ifBlank { "mp4" }
            val name = obj.optString("name", "Filme #$streamId")
            val poster = obj.optString("stream_icon", "")
            val tmdbId = obj.optString("tmdb").toIntOrNull() ?: obj.optInt("tmdb", 0).takeIf { it > 0 }
            val rawUrl = "$base/movie/$userEnc/$passEnc/$streamId.$ext"

            val res =
                persistSingleItemSafely(
                    serverId = server.id,
                    rawTitle = name,
                    rawUrl = rawUrl,
                    poster = poster,
                    groupTitle = obj.optString("category_name", "Filmes"),
                    tvgId = "",
                    explicitKind = ContentKind.MOVIE,
                    explicitTmdbId = tmdbId,
                    allowTmdbLookup = allowTmdbLookup,
                )
            if (res == true) inserted++ else if (res == null) errors++
            if (cursor % 25 == 0) onProgress(cursor, maxOf(estimatedTotal, cursor), cursor)
        }

        // Series -> get_series_info per series_id
        for (i in 0 until seriesList.length()) {
            if (shouldStop()) throw CancellationException("Pausado no offset $cursor")
            val seriesObj = seriesList.optJSONObject(i) ?: continue
            val seriesId = seriesObj.optString("series_id").ifBlank { seriesObj.optInt("series_id", 0).toString() }
            val seriesName = seriesObj.optString("name", "Série #$seriesId")
            val seriesPoster = seriesObj.optString("cover", "")
            val seriesTmdb = seriesObj.optString("tmdb").toIntOrNull() ?: seriesObj.optInt("tmdb", 0).takeIf { it > 0 }

            val infoJson =
                runCatching {
                    fetchJsonObject(
                        "$base/player_api.php?username=$userEnc&password=$passEnc&action=get_series_info&series_id=$seriesId",
                        headers,
                    )
                }.getOrElse { err ->
                    errors++
                    repository.appendServerLog(server.id, "WARN", "Falha get_series_info($seriesId)", err.message.orEmpty())
                    null
                } ?: continue

            val episodesObj = infoJson.optJSONObject("episodes") ?: continue
            val seasonKeys = episodesObj.keys()
            while (seasonKeys.hasNext()) {
                val seasonKey = seasonKeys.next()
                val epArray = episodesObj.optJSONArray(seasonKey) ?: continue
                for (j in 0 until epArray.length()) {
                    if (shouldStop()) throw CancellationException("Pausado no offset $cursor")
                    val ep = epArray.optJSONObject(j) ?: continue
                    val idx = cursor++
                    if (idx < startOffset) continue

                    val epId = ep.optString("id").ifBlank { ep.optInt("id", 0).toString() }
                    val ext = ep.optString("container_extension", "mp4").ifBlank { "mp4" }
                    val seasonNum = ep.optInt("season", seasonKey.toIntOrNull() ?: 1)
                    val epNum = ep.optInt("episode_num", j + 1)
                    val epTitle = "$seriesName S${seasonNum.toString().padStart(2, '0')}E${epNum.toString().padStart(2, '0')}"
                    val rawUrl = "$base/series/$userEnc/$passEnc/$epId.$ext"
                    val info = ep.optJSONObject("info")
                    val durationSec = info?.optInt("duration_secs", 0)?.takeIf { it > 0 }

                    val res =
                        persistSingleItemSafely(
                            serverId = server.id,
                            rawTitle = epTitle,
                            rawUrl = rawUrl,
                            poster = info?.optString("movie_image").orEmpty().ifBlank { seriesPoster },
                            plot = info?.optString("plot").orEmpty(),
                            groupTitle = "Séries • $seriesName",
                            tvgId = "",
                            explicitKind = ContentKind.EPISODE,
                            explicitSeason = seasonNum,
                            explicitEpisode = epNum,
                            durationSec = durationSec,
                            explicitTmdbId = seriesTmdb,
                            allowTmdbLookup = allowTmdbLookup,
                        )
                    if (res == true) inserted++ else if (res == null) errors++
                    if (cursor % 25 == 0) onProgress(cursor, maxOf(estimatedTotal, cursor), cursor)
                }
            }
        }

        onProgress(cursor, cursor, cursor)
        return IngestionResultSummary(server.id, cursor, inserted, errors, cursor)
    }

    private suspend fun ingestStalker(
        server: ServerEntity,
        mac: String,
        headers: Map<String, String>,
        startOffset: Int,
        allowTmdbLookup: Boolean,
        shouldStop: () -> Boolean,
        onProgress: suspend (Int, Int, Int) -> Unit,
    ): IngestionResultSummary {
        val portal = ServerConnectionTester.normalizeStalkerPortalEndpoint(server.baseUrl)
        val stalkerHeaders = LinkedHashMap(headers)
        val existingCookie = stalkerHeaders.entries.firstOrNull { it.key.equals("Cookie", ignoreCase = true) }?.value.orEmpty()
        val macCookie = "mac=${mac.trim()}; stb_lang=en; timezone=UTC"
        stalkerHeaders["Cookie"] = if (existingCookie.isBlank()) macCookie else "$macCookie; $existingCookie"

        val handshake = fetchJsonObject("$portal?type=stb&action=handshake&token=&JsHttpRequest=1-xml", stalkerHeaders)
        val token = handshake.optJSONObject("js")?.optString("token").orEmpty()
        if (token.isNotBlank()) {
            stalkerHeaders["Authorization"] = "Bearer $token"
        }

        val catsJson = fetchJsonObject("$portal?type=vod&action=get_categories&JsHttpRequest=1-xml", stalkerHeaders)
        val cats = catsJson.optJSONArray("js") ?: JSONArray()

        var cursor = 0
        var inserted = 0
        var errors = 0

        for (c in 0 until cats.length()) {
            val cat = cats.optJSONObject(c) ?: continue
            val catId = cat.optString("id", "*")
            val catTitle = cat.optString("title", "VOD")
            var page = 1
            var totalPages = 1
            while (page <= totalPages && page <= 30) {
                if (shouldStop()) throw CancellationException("Pausado no offset $cursor")
                val listObj =
                    runCatching {
                        fetchJsonObject(
                            "$portal?type=vod&action=get_ordered_list&category=$catId&p=$page&JsHttpRequest=1-xml",
                            stalkerHeaders,
                        ).optJSONObject("js")
                    }.getOrElse { err ->
                        errors++
                        repository.appendServerLog(server.id, "WARN", "Stalker cat=$catId p=$page", err.message.orEmpty())
                        null
                    } ?: break

                val totalItems = listObj.optInt("total_items", 0)
                val maxPageItems = listObj.optInt("max_page_items", 14).coerceAtLeast(1)
                totalPages = ((totalItems + maxPageItems - 1) / maxPageItems).coerceAtLeast(1)
                val dataArr = listObj.optJSONArray("data") ?: break
                for (i in 0 until dataArr.length()) {
                    if (shouldStop()) throw CancellationException("Pausado no offset $cursor")
                    val item = dataArr.optJSONObject(i) ?: continue
                    val idx = cursor++
                    if (idx < startOffset) continue

                    val name = item.optString("name", "VOD #$idx")
                    val cmd = item.optString("cmd", "").removePrefix("ffmpeg ").trim()
                    val streamUrl =
                        if (cmd.startsWith("http://", true) || cmd.startsWith("https://", true)) {
                            cmd
                        } else {
                            // Resolve via create_link when cmd is opaque Stalker token
                            runCatching {
                                val linkRes =
                                    fetchJsonObject(
                                        "$portal?type=vod&action=create_link&cmd=${Uri.encode(cmd)}&JsHttpRequest=1-xml",
                                        stalkerHeaders,
                                    )
                                linkRes.optJSONObject("js")?.optString("cmd").orEmpty().removePrefix("ffmpeg ").trim()
                            }.getOrDefault(cmd)
                        }
                    if (!streamUrl.contains("://")) continue

                    val res =
                        persistSingleItemSafely(
                            serverId = server.id,
                            rawTitle = name,
                            rawUrl = streamUrl,
                            poster = item.optString("screenshot_uri", ""),
                            plot = item.optString("description", ""),
                            groupTitle = catTitle,
                            tvgId = "",
                            explicitKind = ContentKind.MOVIE,
                            explicitYear = item.optString("year").toIntOrNull(),
                            allowTmdbLookup = allowTmdbLookup,
                        )
                    if (res == true) inserted++ else if (res == null) errors++
                    if (cursor % 20 == 0) onProgress(cursor, totalItems.coerceAtLeast(cursor), cursor)
                }
                page++
            }
        }

        onProgress(cursor, cursor, cursor)
        return IngestionResultSummary(server.id, cursor, inserted, errors, cursor)
    }

    private suspend fun ingestAddon(
        server: ServerEntity,
        headers: Map<String, String>,
        startOffset: Int,
        allowTmdbLookup: Boolean,
        shouldStop: () -> Boolean,
        onProgress: suspend (Int, Int, Int) -> Unit,
    ): IngestionResultSummary {
        val manifestUrl =
            if (server.baseUrl.endsWith("manifest.json", ignoreCase = true)) server.baseUrl
            else server.baseUrl.trimEnd('/') + "/manifest.json"
        val base = manifestUrl.substringBeforeLast('/')
        val manifest =
            try {
                fetchJsonObject(manifestUrl, headers)
            } catch (err: Exception) {
                val msg = err.message.orEmpty()
                if ((msg.contains("HTTP 401") || msg.contains("HTTP 403")) && (server.debridConfigId != null || server.needsDebrid)) {
                    val code = if (msg.contains("401")) 401 else 403
                    onDebridAuthFailure?.invoke(server.id, code, "Manifesto Debrid retornou HTTP $code")
                }
                throw err
            }
        val catalogs = manifest.optJSONArray("catalogs") ?: JSONArray()

        var cursor = 0
        var inserted = 0
        var errors = 0

        for (c in 0 until catalogs.length()) {
            val cat = catalogs.optJSONObject(c) ?: continue
            val type = cat.optString("type", "movie")
            val id = cat.optString("id", "top")
            val catName = cat.optString("name", "$type/$id")
            val catalogObj =
                runCatching { fetchJsonObject("$base/catalog/$type/$id.json", headers) }
                    .getOrElse { err ->
                        errors++
                        repository.appendServerLog(server.id, "WARN", "Addon catalog $type/$id falhou", err.message.orEmpty())
                        null
                    } ?: continue
            val metas = catalogObj.optJSONArray("metas") ?: continue

            for (m in 0 until metas.length()) {
                if (shouldStop()) throw CancellationException("Pausado no offset $cursor")
                val meta = metas.optJSONObject(m) ?: continue
                val metaId = meta.optString("id", "")
                if (metaId.isBlank()) continue
                val title = meta.optString("name", metaId)
                val poster = meta.optString("poster", "")
                val plot = meta.optString("description", "")
                val year = meta.optString("releaseInfo").take(4).toIntOrNull()

                val streamsArr =
                    runCatching {
                        fetchJsonObject("$base/stream/$type/${Uri.encode(metaId)}.json", headers).optJSONArray("streams")
                    }.getOrElse { err ->
                        errors++
                        repository.appendServerLog(server.id, "WARN", "Addon stream $metaId falhou", err.message.orEmpty())
                        null
                    } ?: continue

                for (s in 0 until streamsArr.length()) {
                    val streamObj = streamsArr.optJSONObject(s) ?: continue
                    val streamUrl = streamObj.optString("url", "").trim()
                    if (!streamUrl.contains("://")) continue
                    val idx = cursor++
                    if (idx < startOffset) continue

                    val streamLabel = streamObj.optString("title", streamObj.optString("name", title))
                    val kind = if (type.equals("series", true)) ContentKind.EPISODE else ContentKind.MOVIE
                    val res =
                        persistSingleItemSafely(
                            serverId = server.id,
                            rawTitle = "$title $streamLabel".trim(),
                            rawUrl = streamUrl,
                            poster = poster,
                            plot = plot,
                            groupTitle = catName,
                            tvgId = metaId,
                            addonId = metaId,
                            explicitKind = kind,
                            explicitYear = year,
                            allowTmdbLookup = allowTmdbLookup,
                        )
                    if (res == true) inserted++ else if (res == null) errors++
                    if (cursor % 15 == 0) onProgress(cursor, metas.length(), cursor)
                }
            }
        }

        onProgress(cursor, cursor, cursor)
        return IngestionResultSummary(server.id, cursor, inserted, errors, cursor)
    }

    private suspend fun ingestJsonStreaming(
        server: ServerEntity,
        headers: Map<String, String>,
        startOffset: Int,
        allowTmdbLookup: Boolean,
        shouldStop: () -> Boolean,
        onProgress: suspend (Int, Int, Int) -> Unit,
    ): IngestionResultSummary {
        val resp = client.newCall(buildRequest(server.baseUrl, headers)).execute()
        if (!resp.isSuccessful) {
            resp.close()
            error("JSON retornou HTTP ${resp.code}")
        }
        val stream = resp.body?.byteStream() ?: run {
            resp.close()
            error("Resposta JSON vazia")
        }

        var cursor = 0
        var inserted = 0
        var errors = 0

        resp.use {
            JsonReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                reader.isLenient = true
                reader.beginArray()
                while (reader.hasNext()) {
                    if (shouldStop()) throw CancellationException("Pausado no offset $cursor")
                    var title = ""
                    var year: Int? = null
                    var url = ""
                    var poster = ""
                    var group = "JSON"
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "title", "name" -> title = safeNextString(reader)
                            "year" -> year = safeNextString(reader).toIntOrNull()
                            "url" -> url = safeNextString(reader)
                            "poster", "logo" -> poster = safeNextString(reader)
                            "group", "category" -> group = safeNextString(reader).ifBlank { "JSON" }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()

                    val idx = cursor++
                    if (idx >= startOffset && url.contains("://")) {
                        val res =
                            persistSingleItemSafely(
                                serverId = server.id,
                                rawTitle = title.ifBlank { "Item #$idx" },
                                rawUrl = url,
                                poster = poster,
                                groupTitle = group,
                                tvgId = "",
                                explicitYear = year,
                                allowTmdbLookup = allowTmdbLookup,
                            )
                        if (res == true) inserted++ else if (res == null) errors++
                        if (cursor % 25 == 0) onProgress(cursor, 0, cursor)
                    }
                }
                reader.endArray()
            }
        }

        onProgress(cursor, cursor, cursor)
        return IngestionResultSummary(server.id, cursor, inserted, errors, cursor)
    }

    /**
     * Returns: true = inserted new stream, false = duplicate skipped safely, null = item failed and logged.
     */
    private suspend fun persistSingleItemSafely(
        serverId: Long,
        rawTitle: String,
        rawUrl: String,
        poster: String = "",
        plot: String = "",
        groupTitle: String = "",
        tvgId: String = "",
        addonId: String = "",
        explicitKind: ContentKind? = null,
        explicitYear: Int? = null,
        explicitSeason: Int? = null,
        explicitEpisode: Int? = null,
        durationSec: Int? = null,
        explicitTmdbId: Int? = null,
        allowTmdbLookup: Boolean = false,
    ): Boolean? {
        return runCatching {
            if (LinkSecurityAnalyzer.analyzeUrl(rawUrl).level == SecurityLevel.DANGEROUS) {
                repository.appendServerLog(serverId, "WARN", "URL bloqueada na ingestão: $rawTitle", rawUrl.take(120))
                return false
            }
            val parsed =
                IdentityResolver.parseIdentity(
                    rawTitle = rawTitle,
                    tvgId = tvgId,
                    rawUrl = rawUrl,
                    addonId = addonId,
                    explicitKind = explicitKind,
                    explicitYear = explicitYear,
                    explicitSeason = explicitSeason,
                    explicitEpisode = explicitEpisode,
                    durationSec = durationSec,
                    explicitTmdbId = explicitTmdbId,
                )
            val resolved =
                IdentityResolver.resolveIdentity(
                    parsed = parsed,
                    repository = repository,
                    tmdbRepository = tmdbRepository,
                    allowRemoteTmdbLookup = allowTmdbLookup,
                )
            val contentCandidate =
                ContentEntity(
                    canonicalKey = resolved.canonicalKey,
                    kind = resolved.parsed.kind,
                    title = resolved.parsed.cleanTitle,
                    year = resolved.parsed.year,
                    season = resolved.parsed.season,
                    episode = resolved.parsed.episode,
                    durationSec = resolved.parsed.durationSec,
                    imdbId = resolved.parsed.imdbId,
                    tmdbId = resolved.parsed.tmdbId,
                    poster = poster,
                    plot = plot,
                    groupTitle = groupTitle,
                    normalizedTitle = resolved.parsed.normalizedTitle,
                    matchConfidence = resolved.confidence,
                    matchReason = resolved.reason,
                    possibleDuplicateOf = resolved.possibleDuplicateOf,
                )
            val streamCandidate =
                StreamEntity(
                    contentId = 0L,
                    serverId = serverId,
                    rawUrl = rawUrl.trim(),
                    groupTitle = groupTitle,
                    rawTitle = rawTitle.trim(),
                    tvgId = tvgId,
                    tvgLogo = poster,
                )
            val (_, streamId) = repository.upsertResolvedContentAndInsertStream(contentCandidate, streamCandidate)
            streamId > 0L
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            repository.appendServerLog(
                serverId = serverId,
                level = "ERROR",
                message = "Erro ao ingerir item '$rawTitle'",
                detail = err.localizedMessage ?: "Falha desconhecida",
            )
            null
        }
    }

    private fun safeNextString(reader: JsonReader): String {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                ""
            }
            JsonToken.NUMBER -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean().toString()
            else -> reader.nextString()
        }
    }

    private fun fetchJsonObject(url: String, headers: Map<String, String>): JSONObject {
        client.newCall(buildRequest(url, headers)).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} em $url")
            return JSONObject(resp.body?.string().orEmpty())
        }
    }

    private fun fetchJsonArray(url: String, headers: Map<String, String>): JSONArray {
        client.newCall(buildRequest(url, headers)).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} em $url")
            return JSONArray(resp.body?.string().orEmpty())
        }
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request {
        val b = Request.Builder().url(url).get()
        var hasUa = false
        headers.forEach { (k, v) ->
            if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
            if (k.isNotBlank() && v.isNotBlank()) b.header(k, v)
        }
        if (!hasUa) b.header("User-Agent", "MinhaTV/1.0 (Android)")
        return b.build()
    }

    private fun findTitleCommaIndex(line: String): Int {
        var inDouble = false
        var inSingle = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> if (!inSingle) inDouble = !inDouble
                '\'' -> if (!inDouble) inSingle = !inSingle
                ',' -> if (!inDouble && !inSingle) return i
            }
        }
        return -1
    }
}
