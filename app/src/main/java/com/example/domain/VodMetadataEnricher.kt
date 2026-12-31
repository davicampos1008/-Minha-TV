package com.example.domain

import com.example.curation.IdentityResolver
import com.example.data.local.ChannelEntity
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.TriageStreamRow
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.SecurityLevel
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class EnrichedVodMetadata(
    val imdbId: String = "",
    val title: String = "",
    val year: String = "",
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val synopsis: String = "",
    val rating: String = "",
    val genres: List<String> = emptyList(),
    val primaryCategory: String = "",
) {
    val hasUsefulData: Boolean
        get() = posterUrl.isNotBlank() || synopsis.isNotBlank() || imdbId.isNotBlank()
}

/**
 * Enriches imported Movies & Series with official covers, backdrops, synopses, IMDb ratings,
 * and clean Portuguese categories using Cinemeta (no API key required), with bounded HTTP reads
 * and in-memory caching.
 */
object VodMetadataEnricher {
    private const val MAX_RESPONSE_BYTES = 1L * 1024L * 1024L
    private const val MAX_CACHE_ENTRIES = 256
    private val cache = ConcurrentHashMap<String, EnrichedVodMetadata>()

    suspend fun enrichTitle(
        baseClient: OkHttpClient,
        title: String,
        year: Int? = null,
        isSeries: Boolean = false,
        explicitImdbId: String? = null,
    ): EnrichedVodMetadata? =
        withContext(Dispatchers.IO) {
            val cleanTitle = cleanSearchTitle(title)
            val imdb = explicitImdbId?.trim()?.takeIf { it.startsWith("tt", ignoreCase = true) }
            if (cleanTitle.isBlank() && imdb == null) return@withContext null

            val type = if (isSeries) "series" else "movie"
            val cacheKey = "$type|${imdb ?: cleanTitle.lowercase(Locale.ROOT)}|${year ?: 0}"
            cache[cacheKey]?.let { return@withContext it }

            val client =
                baseClient.newBuilder()
                    .connectTimeout(7, TimeUnit.SECONDS)
                    .readTimeout(9, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .build()

            val result: EnrichedVodMetadata? =
                if (imdb != null) {
                    fetchCinemetaMeta(client, type, imdb)
                } else {
                    val searchHit = searchCinemetaCatalog(client, type, cleanTitle, year)
                    if (searchHit != null && searchHit.imdbId.isNotBlank() && searchHit.synopsis.isBlank()) {
                        fetchCinemetaMeta(client, type, searchHit.imdbId)?.let { full ->
                            full.copy(
                                posterUrl = full.posterUrl.ifBlank { searchHit.posterUrl },
                                year = full.year.ifBlank { searchHit.year },
                            )
                        } ?: searchHit
                    } else {
                        searchHit
                    }
                }

            if (result != null && result.hasUsefulData) {
                if (cache.size >= MAX_CACHE_ENTRIES) {
                    cache.clear()
                }
                cache[cacheKey] = result
            }
            result
        }

    private fun fetchCinemetaMeta(
        client: OkHttpClient,
        type: String,
        imdbId: String,
    ): EnrichedVodMetadata? {
        val safeId = URLEncoder.encode(imdbId.trim(), "UTF-8")
        val url = "https://v3-cinemeta.strem.io/meta/$type/$safeId.json"
        val body = fetchBoundedJson(client, url) ?: return null
        return parseCinemetaMetaJson(body, isSeries = type == "series")
    }

    private fun searchCinemetaCatalog(
        client: OkHttpClient,
        type: String,
        cleanTitle: String,
        year: Int?,
    ): EnrichedVodMetadata? {
        val encoded = URLEncoder.encode(cleanTitle, "UTF-8").replace("+", "%20")
        val url = "https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json"
        val body = fetchBoundedJson(client, url) ?: return null
        return parseCinemetaSearchJson(body, queryTitle = cleanTitle, targetYear = year, isSeries = type == "series")
    }

    private fun fetchBoundedJson(client: OkHttpClient, url: String): String? {
        if (!StremioOnlineResolver.isSafeExternalHttpUrl(url)) return null
        return runCatching {
            val req =
                Request.Builder()
                    .url(url)
                    .header("User-Agent", "MinhaTV/1.0 (Android)")
                    .header("Accept", "application/json")
                    .get()
                    .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val source = body.source()
                source.request(MAX_RESPONSE_BYTES)
                source.buffer.clone().readUtf8(minOf(source.buffer.size, MAX_RESPONSE_BYTES))
            }
        }.getOrNull()
    }

    internal fun parseCinemetaMetaJson(rawJson: String, isSeries: Boolean): EnrichedVodMetadata? =
        runCatching {
            val meta = JSONObject(rawJson).optJSONObject("meta") ?: return@runCatching null
            parseMetaObject(meta, isSeries)
        }.getOrNull()

    internal fun parseCinemetaSearchJson(
        rawJson: String,
        queryTitle: String,
        targetYear: Int?,
        isSeries: Boolean,
    ): EnrichedVodMetadata? =
        runCatching {
            val metas = JSONObject(rawJson).optJSONArray("metas") ?: return@runCatching null
            if (metas.length() == 0) return@runCatching null
            val normQuery = IdentityResolver.normalizeTitle(queryTitle)
            var best: EnrichedVodMetadata? = null
            var bestScore = Int.MIN_VALUE
            val limit = minOf(metas.length(), 10)
            for (i in 0 until limit) {
                val obj = metas.optJSONObject(i) ?: continue
                val parsed = parseMetaObject(obj, isSeries) ?: continue
                val normName = IdentityResolver.normalizeTitle(parsed.title)
                var score = 0
                if (normName == normQuery) score += 100
                else if (normName.startsWith(normQuery) || normQuery.startsWith(normName)) score += 60
                else if (normName.contains(normQuery) || normQuery.contains(normName)) score += 35
                if (targetYear != null && parsed.year.toIntOrNull() == targetYear) score += 45
                if (parsed.posterUrl.isNotBlank()) score += 20
                if (parsed.synopsis.isNotBlank()) score += 10
                score -= i * 2
                if (score > bestScore) {
                    bestScore = score
                    best = parsed
                }
            }
            best
        }.getOrNull()

    private fun parseMetaObject(meta: JSONObject, isSeries: Boolean): EnrichedVodMetadata? {
        val imdbId = meta.optString("imdb_id").ifBlank { meta.optString("id") }.trim()
        val name = meta.optString("name", "").trim()
        if (name.isBlank() && imdbId.isBlank()) return null
        val poster = meta.optString("poster", "").trim()
        val background = meta.optString("background", "").trim()
        val description = meta.optString("description", "").trim()
        val rating = meta.optString("imdbRating", "").trim().takeIf { it.isNotBlank() && it != "0" }.orEmpty()
        val releaseRaw = meta.optString("releaseInfo").ifBlank { meta.optString("year") }.trim()
        val year = Regex("""\b(19\d{2}|20\d{2})\b""").find(releaseRaw)?.groupValues?.getOrNull(1).orEmpty()
        val genres = buildList {
            val arr = meta.optJSONArray("genres") ?: meta.optJSONArray("genre")
            if (arr != null) {
                for (g in 0 until arr.length()) {
                    arr.optString(g).trim().takeIf { it.isNotBlank() }?.let { add(translateGenrePt(it)) }
                }
            }
        }
        val primaryCategory =
            genres.firstOrNull()?.takeIf { it.isNotBlank() }
                ?: if (isSeries) "Séries" else "Filmes"
        return EnrichedVodMetadata(
            imdbId = if (imdbId.startsWith("tt", ignoreCase = true)) imdbId else "",
            title = name,
            year = year,
            posterUrl = poster,
            backdropUrl = background,
            synopsis = description,
            rating = rating,
            genres = genres,
            primaryCategory = primaryCategory,
        )
    }

    internal fun cleanSearchTitle(raw: String): String =
        raw
            .replace(Regex("""\[[^\]]*\]"""), " ")
            .replace(Regex("""\([^)]*\)"""), " ")
            .replace(Regex("""\bS\d{1,2}E\d{1,2}\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(2160p|1080p|720p|480p|4K|UHD|FHD|HD|SD|BluRay|WEB-DL|WEBRip|HDRip|DVDRip|x264|x265|HEVC|H\.?264|H\.?265|AAC|AC3|DTS|REMUX|DUBLADO|LEGENDADO|DUAL|NACIONAL|PT-?BR)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(19\d{2}|20\d{2})\b"""), " ")
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun translateGenrePt(genre: String): String =
        when (genre.trim().lowercase(Locale.ROOT)) {
            "action" -> "Ação"
            "adventure" -> "Aventura"
            "animation" -> "Animação"
            "comedy" -> "Comédia"
            "crime" -> "Policial"
            "documentary" -> "Documentários"
            "drama" -> "Drama"
            "family" -> "Família"
            "fantasy" -> "Fantasia"
            "history" -> "História"
            "horror" -> "Terror"
            "music" -> "Música"
            "mystery" -> "Mistério"
            "romance" -> "Romance"
            "sci-fi", "science fiction" -> "Ficção Científica"
            "thriller" -> "Suspense"
            "war" -> "Guerra"
            "western" -> "Faroeste"
            else -> genre.trim().replaceFirstChar { it.uppercase() }
        }
}

/**
 * Ranks all registered playback servers for a Movie, Series episode, or Live Channel so the
 * smoothest, highest-quality, immediately-playable server is ALWAYS ordered #1 ("Melhor Servidor"),
 * while allowing the user to switch to any registered server at any time.
 */
object ServerRankingEngine {

    fun scoreServer(
        server: WatchServerOption,
        hasActiveDebrid: Boolean = false,
    ): Double {
        val url = server.streamUrl.trim().lowercase(Locale.ROOT)
        val isMagnet = url.startsWith("magnet:")
        val isTorrentFile = url.substringBefore('?').endsWith(".torrent")
        val isStremioVirtual = url.startsWith("stremio://")
        val isDirectHttp = (url.startsWith("http://") || url.startsWith("https://")) && !isTorrentFile

        var pts = 0.0
        // 1. Direct instant HTTP/HLS/MP4/MKV playback ranks highest (zero download, fastest start)
        pts +=
            when {
                isDirectHttp -> 60.0
                isMagnet && hasActiveDebrid -> 44.0
                isStremioVirtual -> 32.0
                isMagnet -> 16.0
                isTorrentFile -> 12.0
                else -> 20.0
            }

        // 2. Quality preference (4K > 1080p/FHD > 720p/HD > SD)
        val q = "${server.qualityBadge} ${server.label}".uppercase(Locale.ROOT)
        pts +=
            when {
                q.contains("4K") || q.contains("2160") || q.contains("UHD") -> 30.0
                q.contains("1080") || q.contains("FHD") -> 24.0
                q.contains("720") || q.contains("HD") -> 15.0
                q.contains("480") || q.contains("SD") -> 6.0
                else -> 10.0
            }

        // 3. Portuguese / Dubbed / Subtitled boost
        val lang = "${server.languageLabel} ${server.label}".uppercase(Locale.ROOT)
        pts +=
            when {
                lang.contains("PT-BR") || lang.contains("DUB") || lang.contains("PORTUGU") || lang.contains("DUAL") -> 22.0
                lang.contains("LEG") || lang.contains("PT") -> 14.0
                else -> 0.0
            }

        // 4. Historical stream reliability/latency score
        pts += server.score.coerceIn(0.0, 120.0) * 0.45

        return pts
    }

    fun rankServersBestFirst(
        servers: List<WatchServerOption>,
        hasActiveDebrid: Boolean = false,
    ): List<WatchServerOption> {
        if (servers.isEmpty()) return emptyList()
        val deduped = LinkedHashMap<String, WatchServerOption>()
        servers.forEach { srv ->
            val key = srv.streamUrl.trim().lowercase(Locale.ROOT)
            if (key.isBlank()) return@forEach
            val existing = deduped[key]
            if (existing == null || scoreServer(srv, hasActiveDebrid) > scoreServer(existing, hasActiveDebrid)) {
                deduped[key] = srv
            }
        }
        return deduped.values.sortedByDescending { scoreServer(it, hasActiveDebrid) }
    }

    /**
     * Aggregates all registered servers across the item's existing alternates, all imported VOD
     * sources, all imported channels, and all curated streams matching the same normalized title.
     */
    fun collectCrossSourceServers(
        item: WatchMediaItem,
        allVodItems: List<VodItemEntity>,
        vodSourcesById: Map<Long, VodSourceEntity>,
        allChannels: List<ChannelEntity>,
        sourcesById: Map<Long, PlaylistSourceEntity>,
        curatedStreams: List<TriageStreamRow>,
        hasActiveDebrid: Boolean = false,
    ): List<WatchServerOption> {
        val normTarget = IdentityResolver.normalizeTitle(item.seriesTitle?.takeIf { item.episodeCode != null } ?: item.title)
        val normExact = IdentityResolver.normalizeTitle(item.title)
        val targetEp = item.episodeCode?.uppercase(Locale.ROOT).orEmpty()

        val candidates = mutableListOf<WatchServerOption>()

        // Always include the item's own existing server(s)
        if (item.alternateServers.isNotEmpty()) {
            candidates += item.alternateServers
        } else if (item.streamUrl.isNotBlank()) {
            candidates +=
                WatchServerOption(
                    id = "primary_${item.itemKey}",
                    label = item.activeServerLabel.ifBlank { "Servidor Principal" },
                    streamUrl = item.streamUrl,
                    qualityBadge = item.qualityBadge,
                    languageLabel = item.languageBadge,
                    userAgent = item.userAgent,
                    referrer = item.referrer,
                    score = item.score,
                    vodId = item.vodId,
                    channelId = item.channelId,
                )
        }

        // Cross-match all imported VOD items from any registered VOD source/tracker
        if (normExact.isNotBlank() && !item.isLive) {
            allVodItems.forEach { vod ->
                if (vod.securityLevel == SecurityLevel.DANGEROUS || vod.url.isBlank()) return@forEach
                val vodNorm = IdentityResolver.normalizeTitle(vod.title)
                val matchesTitle = vodNorm == normExact || (normTarget.isNotBlank() && vodNorm == normTarget)
                if (!matchesTitle) return@forEach
                if (targetEp.isNotBlank()) {
                    val vodEp = vod.seasonEpisode.uppercase(Locale.ROOT).replace("S", "T")
                    if (vodEp.isNotBlank() && vodEp != targetEp) return@forEach
                }
                val srcName = vodSourcesById[vod.sourceId]?.name?.ifBlank { "Servidor VOD" } ?: "Servidor VOD"
                val lang = StreamLanguageClassifier.classify(vod.rawTitle, vod.category, url = vod.url, sourceHint = srcName)
                val langBadge =
                    when {
                        lang.isPortuguese && lang.isSubtitled -> "PT-BR • LEG"
                        lang.isPortuguese -> "PT-BR"
                        lang.isSubtitled -> "LEG PT"
                        else -> ""
                    }
                candidates +=
                    WatchServerOption(
                        id = "vod_srv_${vod.id}",
                        label = srcName,
                        streamUrl = vod.url,
                        qualityBadge = vod.quality,
                        languageLabel = langBadge,
                        userAgent = vod.userAgent,
                        referrer = vod.referrer,
                        score = 82.0,
                        vodId = vod.id,
                    )
            }
        }

        // Cross-match all functional channels (live TV mirrors or M3U VOD duplicates)
        if (normExact.isNotBlank()) {
            allChannels.forEach { ch ->
                if (ch.securityLevel == SecurityLevel.DANGEROUS || ch.status == ChannelStatus.OFFLINE) return@forEach
                val chNorm = IdentityResolver.normalizeTitle(ch.name)
                if (chNorm != normExact) return@forEach
                val url = ch.bestUrl.ifBlank { ch.url }
                if (url.isBlank()) return@forEach
                val srcName = sourcesById[ch.sourceId]?.name?.ifBlank { "Servidor IPTV" } ?: "Servidor IPTV"
                candidates +=
                    WatchServerOption(
                        id = "ch_srv_${ch.id}",
                        label = srcName,
                        streamUrl = url,
                        qualityBadge = ch.resolution,
                        userAgent = ch.userAgent,
                        referrer = ch.referrer,
                        score = ch.score + (if (ch.status == ChannelStatus.ONLINE) 25.0 else 0.0),
                        channelId = ch.id,
                    )
            }
        }

        // Cross-match curated streams if present
        if (normExact.isNotBlank()) {
            curatedStreams.forEach { row ->
                if (row.status == StreamStatus.DEAD || row.decision == StreamDecision.KILL) return@forEach
                val rowNorm = IdentityResolver.normalizeTitle(row.rawTitle)
                if (rowNorm != normExact) return@forEach
                val url = row.resolvedUrl.ifBlank { row.rawUrl }
                if (url.isBlank()) return@forEach
                val q =
                    when {
                        (row.height ?: 0) >= 2160 -> "4K"
                        (row.height ?: 0) >= 1080 -> "FHD"
                        (row.height ?: 0) >= 720 -> "HD"
                        else -> ""
                    }
                candidates +=
                    WatchServerOption(
                        id = "cur_srv_${row.streamId}",
                        label = row.serverLabel.ifBlank { "Servidor Curado" },
                        streamUrl = url,
                        qualityBadge = q,
                        score = row.score + (if (row.status == StreamStatus.OK) 25.0 else 0.0),
                    )
            }
        }

        return rankServersBestFirst(candidates, hasActiveDebrid = hasActiveDebrid)
    }
}
