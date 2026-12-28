package com.example.domain

import com.example.data.model.SecurityLevel
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class StremioManifestInfo(
    val manifestUrl: String,
    val baseUrl: String,
    val id: String,
    val name: String,
    val providesCatalog: Boolean,
    val providesStream: Boolean,
    val providesSubtitles: Boolean,
    val providesMeta: Boolean,
    val catalogs: List<StremioCatalogRef>,
)

data class StremioCatalogRef(
    val type: String,
    val id: String,
    val name: String,
)

data class StremioVirtualRef(
    val mediaType: String, // "movie" or "series"
    val imdbId: String,
    val season: Int? = null,
    val episode: Int? = null,
) {
    val streamId: String
        get() =
            if (mediaType.equals("series", ignoreCase = true) && season != null && episode != null) {
                "$imdbId:$season:$episode"
            } else {
                imdbId
            }
}

data class StremioResolvedStream(
    val id: String,
    val addonName: String,
    val label: String,
    val streamUrl: String,
    val isDirectHttp: Boolean,
    val infoHash: String = "",
    val fileIdx: Int? = null,
    val qualityBadge: String = "",
    val languageLabel: String = "",
    val isPortuguese: Boolean = false,
    val extraHeaders: Map<String, String> = emptyMap(),
    val score: Double = 0.0,
)

data class StremioSubtitleTrack(
    val id: String,
    val url: String,
    val languageCode: String,
    val label: String,
    val addonName: String,
)

/**
 * Native Stremio Addon Protocol client for on-demand online VOD streaming inside ExoPlayer
 * without downloading full movie files:
 * - Inspects user-registered `manifest.json` addons (catalog, meta, stream, subtitles).
 * - Imports Stremio catalog titles (e.g. Cinemeta) with official posters & IMDb IDs as lightweight
 *   `stremio://movie/tt...` / `stremio://series/tt...` entries.
 * - Queries enabled stream addons on demand at playback time and returns selectable HTTP/HLS/MP4/MKV
 *   servers (with `proxyHeaders`) as well as `infoHash`/magnet candidates for user Debrid accounts.
 * - Queries enabled subtitle addons (e.g. OpenSubtitles v3) for Portuguese/English/Spanish subtitles.
 */
object StremioOnlineResolver {
    const val CINEMETA_MANIFEST_URL = "https://v3-cinemeta.strem.io/manifest.json"
    const val OPENSUBTITLES_V3_MANIFEST_URL = "https://opensubtitles-v3.strem.io/manifest.json"

    private const val STREMIO_SCHEME = "stremio://"
    private val IMDB_ID_REGEX = Regex("""\b(tt\d{6,10})\b""", RegexOption.IGNORE_CASE)
    private val QUALITY_REGEX = Regex("""\b(2160p|4K|UHD|1080p|720p|480p|HDR10\+?|HDR|DV|BluRay|WEB-DL|WEBRip)\b""", RegexOption.IGNORE_CASE)
    private val PT_HINTS = listOf("pt-br", "ptbr", "portuguese", "português", "portugues", "dublado", "dual audio", "dual-audio", "nacional", "🇧🇷", "🇵🇹", " leg", "legendado")

    fun normalizeManifestUrl(rawUrl: String): String {
        val clean = rawUrl.trim().trimEnd('/')
        return when {
            clean.endsWith("/manifest.json", ignoreCase = true) -> clean
            clean.contains("/manifest.json", ignoreCase = true) -> clean
            else -> "$clean/manifest.json"
        }
    }

    fun buildVirtualUrl(
        mediaType: String,
        imdbId: String,
        season: Int? = null,
        episode: Int? = null,
    ): String {
        val type = if (mediaType.equals("series", ignoreCase = true)) "series" else "movie"
        return if (type == "series" && season != null && episode != null) {
            "$STREMIO_SCHEME$type/$imdbId:$season:$episode"
        } else {
            "$STREMIO_SCHEME$type/$imdbId"
        }
    }

    fun isStremioVirtualUrl(url: String): Boolean = url.trim().startsWith(STREMIO_SCHEME, ignoreCase = true)

    fun parseVirtualUrl(url: String): StremioVirtualRef? {
        val trimmed = url.trim()
        if (!trimmed.startsWith(STREMIO_SCHEME, ignoreCase = true)) return null
        val rest = trimmed.substring(STREMIO_SCHEME.length).trim('/')
        val slash = rest.indexOf('/')
        if (slash <= 0) return null
        val type = rest.substring(0, slash).lowercase(Locale.ROOT)
        val rawId = rest.substring(slash + 1).trim()
        if (rawId.isBlank()) return null
        val parts = rawId.split(':')
        val imdbId = parts[0].trim()
        if (imdbId.isBlank()) return null
        val season = parts.getOrNull(1)?.toIntOrNull()
        val episode = parts.getOrNull(2)?.toIntOrNull()
        return StremioVirtualRef(
            mediaType = if (type == "series") "series" else "movie",
            imdbId = imdbId,
            season = season,
            episode = episode,
        )
    }

    fun extractImdbId(text: String): String? = IMDB_ID_REGEX.find(text)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)

    fun isSafeExternalHttpUrl(rawUrl: String): Boolean {
        return runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            if (host == "localhost" ||
                host == "127.0.0.1" ||
                host == "0.0.0.0" ||
                host == "::1" ||
                host.startsWith("169.254.") ||
                host.startsWith("10.") ||
                host.startsWith("192.168.") ||
                Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\.").containsMatchIn(host)
            ) {
                return false
            }
            LinkSecurityAnalyzer.analyzeUrl(rawUrl).level != SecurityLevel.DANGEROUS
        }.getOrDefault(false)
    }

    suspend fun inspectManifest(
        baseClient: OkHttpClient,
        rawManifestUrl: String,
    ): StremioManifestInfo? =
        withContext(Dispatchers.IO) {
            val manifestUrl = normalizeManifestUrl(rawManifestUrl)
            if (!isSafeExternalHttpUrl(manifestUrl)) return@withContext null
            val client = shortTimeoutClient(baseClient)
            runCatching {
                val json = fetchJsonObject(client, manifestUrl) ?: return@runCatching null
                parseManifestJson(manifestUrl, json)
            }.getOrNull()
        }

    fun parseManifestJson(manifestUrl: String, json: JSONObject): StremioManifestInfo {
        val baseUrl = manifestUrl.substringBeforeLast('/')
        val id = json.optString("id", "").ifBlank { runCatching { URI(manifestUrl).host.orEmpty() }.getOrDefault("addon") }
        val name = json.optString("name", id).ifBlank { id }

        val resourceNames = linkedSetOf<String>()
        val resourcesArr = json.optJSONArray("resources")
        if (resourcesArr != null) {
            for (i in 0 until resourcesArr.length()) {
                val entry = resourcesArr.opt(i)
                when (entry) {
                    is String -> resourceNames += entry.lowercase(Locale.ROOT)
                    is JSONObject -> {
                        val n = entry.optString("name", "").lowercase(Locale.ROOT)
                        if (n.isNotBlank()) resourceNames += n
                    }
                }
            }
        }

        val catalogRefs = mutableListOf<StremioCatalogRef>()
        val catalogsArr = json.optJSONArray("catalogs")
        if (catalogsArr != null) {
            for (i in 0 until catalogsArr.length()) {
                val c = catalogsArr.optJSONObject(i) ?: continue
                val type = c.optString("type", "").lowercase(Locale.ROOT)
                val catId = c.optString("id", "").trim()
                if (type !in setOf("movie", "series") || catId.isBlank()) continue
                // Skip catalogs that strictly require a search query
                val extras = c.optJSONArray("extra")
                var searchRequired = false
                if (extras != null) {
                    for (j in 0 until extras.length()) {
                        val ex = extras.optJSONObject(j) ?: continue
                        if (ex.optString("name").equals("search", true) && ex.optBoolean("isRequired", false)) {
                            searchRequired = true
                        }
                    }
                }
                if (searchRequired) continue
                val catName = c.optString("name", "$type/$catId").ifBlank { "$type/$catId" }
                catalogRefs += StremioCatalogRef(type = type, id = catId, name = catName)
            }
        }

        return StremioManifestInfo(
            manifestUrl = manifestUrl,
            baseUrl = baseUrl,
            id = id,
            name = name,
            providesCatalog = catalogRefs.isNotEmpty() && (resourceNames.isEmpty() || "catalog" in resourceNames),
            providesStream = "stream" in resourceNames,
            providesSubtitles = "subtitles" in resourceNames,
            providesMeta = "meta" in resourceNames,
            catalogs = catalogRefs,
        )
    }

    /**
     * Fetches movies and series from a Stremio Catalog Addon (such as Cinemeta) as lightweight
     * online VOD items (`stremio://movie/tt...`, `stremio://series/tt...`) with real posters,
     * years, genres, and synopses.
     */
    suspend fun fetchCatalogItems(
        baseClient: OkHttpClient,
        rawManifestUrl: String,
        maxCatalogs: Int = 4,
        maxItemsPerCatalog: Int = 36,
    ): List<ParsedVodItem> =
        withContext(Dispatchers.IO) {
            val info = inspectManifest(baseClient, rawManifestUrl) ?: return@withContext emptyList()
            if (!info.providesCatalog || info.catalogs.isEmpty()) return@withContext emptyList()
            val client = shortTimeoutClient(baseClient)
            val collected = mutableListOf<ParsedVodItem>()
            val seenIds = HashSet<String>()

            // Prioritize 2 movie catalogs and 2 series catalogs
            val movieCats = info.catalogs.filter { it.type == "movie" }.take(maxCatalogs / 2)
            val seriesCats = info.catalogs.filter { it.type == "series" }.take(maxCatalogs / 2)
            val selectedCatalogs = (movieCats + seriesCats).ifEmpty { info.catalogs.take(maxCatalogs) }

            for (cat in selectedCatalogs) {
                val catalogUrl = "${info.baseUrl}/catalog/${cat.type}/${URLEncoder.encode(cat.id, "UTF-8")}.json"
                val obj = runCatching { fetchJsonObject(client, catalogUrl) }.getOrNull() ?: continue
                val metas = obj.optJSONArray("metas") ?: continue
                var countInCat = 0
                for (i in 0 until metas.length()) {
                    if (countInCat >= maxItemsPerCatalog) break
                    val m = metas.optJSONObject(i) ?: continue
                    val metaId = m.optString("id", "").trim()
                    if (metaId.isBlank()) continue
                    val dedupKey = "${cat.type}:$metaId"
                    if (!seenIds.add(dedupKey)) continue

                    val title = m.optString("name", "").trim()
                    if (title.isBlank()) continue
                    val poster = m.optString("poster", "").trim().ifBlank { m.optString("background", "").trim() }
                    val description = m.optString("description", "").trim()
                    val releaseInfo = m.optString("releaseInfo", m.optString("year", "")).trim()
                    val year = Regex("(19\\d{2}|20[0-3]\\d)").find(releaseInfo)?.groupValues?.getOrNull(1).orEmpty()
                    val genres = buildList {
                        val arr = m.optJSONArray("genres") ?: m.optJSONArray("genre")
                        if (arr != null) {
                            for (g in 0 until arr.length()) {
                                val gText = arr.optString(g, "").trim()
                                if (gText.isNotBlank()) add(gText)
                            }
                        }
                    }
                    val translatedGenre = translateGenreToPt(genres.firstOrNull().orEmpty(), isSeries = cat.type == "series")
                    val virtualUrl =
                        if (cat.type == "series") {
                            buildVirtualUrl("series", metaId, season = 1, episode = 1)
                        } else {
                            buildVirtualUrl("movie", metaId)
                        }
                    val imdbTag = if (metaId.startsWith("tt", true)) "IMDb $metaId" else ""
                    val fullSynopsis =
                        listOf(description, imdbTag)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")

                    collected +=
                        ParsedVodItem(
                            title = title,
                            rawTitle = if (cat.type == "series") "$title S01E01 ($metaId)" else "$title ($year) [$metaId]".trim(),
                            url = virtualUrl,
                            posterUrl = poster,
                            category = translatedGenre,
                            synopsis = fullSynopsis,
                            mediaType = if (cat.type == "series") VodMediaType.SERIES else VodMediaType.MOVIE,
                            linkKind = VodLinkKind.DIRECT_STREAM,
                            year = year,
                            quality = "HD • Online",
                            seasonEpisode = if (cat.type == "series") "S01E01" else "",
                            fileSize = "",
                            securityReport = LinkSecurityAnalyzer.analyzeUrl(info.manifestUrl),
                        )
                    countInCat++
                }
            }
            collected
        }

    /**
     * Resolves an IMDb ID (`tt...`) from title/year via public Cinemeta metadata so any VOD title
     * can also query enabled Stremio stream & subtitle addons on demand.
     */
    suspend fun resolveImdbId(
        baseClient: OkHttpClient,
        title: String,
        year: Int? = null,
        isSeries: Boolean = false,
    ): String? =
        withContext(Dispatchers.IO) {
            extractImdbId(title)?.let { return@withContext it }
            val clean =
                title
                    .replace(Regex("""\bS\d{1,2}E\d{1,3}\b""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
            if (clean.length < 2) return@withContext null
            val typeSegment = if (isSeries) "series" else "movie"
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = "https://v3-cinemeta.strem.io/catalog/$typeSegment/top/search=$encoded.json"
            val client = shortTimeoutClient(baseClient, readSec = 8)
            runCatching {
                val obj = fetchJsonObject(client, url) ?: return@runCatching null
                val metas = obj.optJSONArray("metas") ?: return@runCatching null
                if (metas.length() == 0) return@runCatching null
                var bestId: String? = null
                for (i in 0 until minOf(metas.length(), 6)) {
                    val m = metas.optJSONObject(i) ?: continue
                    val id = m.optString("id", "").trim()
                    if (!id.startsWith("tt", ignoreCase = true)) continue
                    if (bestId == null) bestId = id
                    val mYear = Regex("(19\\d{2}|20[0-3]\\d)").find(m.optString("releaseInfo", ""))?.value?.toIntOrNull()
                    if (year != null && mYear == year) {
                        return@runCatching id
                    }
                }
                bestId
            }.getOrNull()
        }

    /**
     * Queries all enabled user-registered Stremio stream addons in parallel for online playback streams.
     * Prioritizes direct HTTP/HLS/MP4/MKV streams (instant ExoPlayer streaming, zero full download)
     * and Portuguese/Dublado/Dual Audio options, while also returning `infoHash`/magnet candidates
     * for users with a Debrid account.
     */
    suspend fun resolveStreamsFromAddons(
        baseClient: OkHttpClient,
        addonManifestUrls: List<String>,
        mediaType: String,
        imdbId: String,
        season: Int? = null,
        episode: Int? = null,
    ): List<StremioResolvedStream> =
        withContext(Dispatchers.IO) {
            if (addonManifestUrls.isEmpty() || imdbId.isBlank()) return@withContext emptyList()
            val normalizedType = if (mediaType.equals("series", ignoreCase = true)) "series" else "movie"
            val streamId =
                if (normalizedType == "series") {
                    "$imdbId:${season ?: 1}:${episode ?: 1}"
                } else {
                    imdbId
                }
            val encodedId = URLEncoder.encode(streamId, "UTF-8")
            val client = shortTimeoutClient(baseClient, readSec = 10)

            val perAddon =
                coroutineScope {
                    addonManifestUrls
                        .map { normalizeManifestUrl(it) }
                        .distinctBy { it.lowercase(Locale.ROOT) }
                        .filter { url ->
                            isSafeExternalHttpUrl(url) &&
                                !url.contains("v3-cinemeta.strem.io", ignoreCase = true) &&
                                !url.contains("opensubtitles", ignoreCase = true)
                        }
                        .map { manifestUrl ->
                            async {
                                val baseUrl = manifestUrl.substringBeforeLast('/')
                                val addonName =
                                    runCatching { URI(manifestUrl).host.orEmpty().removePrefix("www.") }
                                        .getOrDefault("Addon")
                                val streamEndpoint = "$baseUrl/stream/$normalizedType/$encodedId.json"
                                val obj = runCatching { fetchJsonObject(client, streamEndpoint) }.getOrNull()
                                    ?: return@async emptyList()
                                parseStreamsArray(addonName, obj.optJSONArray("streams"))
                            }
                        }
                        .awaitAll()
                }

            perAddon
                .flatten()
                .distinctBy { it.streamUrl.lowercase(Locale.ROOT) }
                .sortedWith(
                    compareByDescending<StremioResolvedStream> { it.isDirectHttp }
                        .thenByDescending { it.isPortuguese }
                        .thenByDescending { it.score }
                )
        }

    fun parseStreamsArray(addonName: String, streamsArr: JSONArray?): List<StremioResolvedStream> {
        if (streamsArr == null || streamsArr.length() == 0) return emptyList()
        val out = mutableListOf<StremioResolvedStream>()
        for (i in 0 until streamsArr.length()) {
            val s = streamsArr.optJSONObject(i) ?: continue
            val directUrl = s.optString("url", "").trim()
            val infoHash = s.optString("infoHash", "").trim().lowercase(Locale.ROOT)
            val fileIdx = if (s.has("fileIdx") && !s.isNull("fileIdx")) s.optInt("fileIdx", -1).takeIf { it >= 0 } else null

            val isDirectHttp = directUrl.startsWith("http://", true) || directUrl.startsWith("https://", true)
            if (isDirectHttp && !isSafeExternalHttpUrl(directUrl)) continue

            val resolvedUrl =
                when {
                    isDirectHttp -> directUrl
                    infoHash.length in 32..64 && infoHash.all { it.isLetterOrDigit() } -> {
                        val trackers = buildList {
                            val srcs = s.optJSONArray("sources")
                            if (srcs != null) {
                                for (t in 0 until srcs.length()) {
                                    val src = srcs.optString(t, "").trim()
                                    if (src.startsWith("tracker:", true)) {
                                        add("&tr=${URLEncoder.encode(src.removePrefix("tracker:"), "UTF-8")}")
                                    }
                                }
                            }
                        }.take(5).joinToString("")
                        "magnet:?xt=urn:btih:$infoHash$trackers"
                    }
                    else -> ""
                }
            if (resolvedUrl.isBlank()) continue

            val rawName = s.optString("name", "").replace("\n", " • ").trim()
            val rawTitle = s.optString("title", s.optString("description", "")).replace("\n", " • ").trim()
            val combinedText = "$rawName $rawTitle".trim()
            val quality = QUALITY_REGEX.find(combinedText)?.value?.uppercase(Locale.ROOT).orEmpty()
                .ifBlank { if (isDirectHttp) "HD" else "P2P" }
            val lower = combinedText.lowercase(Locale.ROOT)
            val isPt = PT_HINTS.any { lower.contains(it) }
            val langLabel =
                when {
                    lower.contains("dual") && isPt -> "Dual PT-BR"
                    lower.contains("dublado") || lower.contains("pt-br") || lower.contains("🇧🇷") -> "PT-BR"
                    lower.contains("portug") || lower.contains("🇵🇹") -> "PT"
                    lower.contains("legendado") -> "Legendado"
                    lower.contains("multi") -> "Multi Áudio"
                    else -> ""
                }

            val headers = LinkedHashMap<String, String>()
            val proxyHeaders = s.optJSONObject("behaviorHints")?.optJSONObject("proxyHeaders")?.optJSONObject("request")
            if (proxyHeaders != null) {
                val keys = proxyHeaders.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = proxyHeaders.optString(k, "").trim()
                    if (k.isNotBlank() && v.isNotBlank()) headers[k] = v
                }
            }

            val labelParts =
                listOf(
                    addonName.substringBefore('.').replaceFirstChar { it.uppercase() },
                    rawName.take(28),
                    if (!isDirectHttp) "Debrid" else "Online",
                ).filter { it.isNotBlank() }
            val displayLabel = labelParts.distinct().joinToString(" • ").take(54)

            var score = if (isDirectHttp) 100.0 else 40.0
            if (isPt) score += 35.0
            if (quality.contains("1080") || quality.contains("HD")) score += 15.0
            if (quality.contains("4K") || quality.contains("2160")) score += 12.0
            if (resolvedUrl.contains(".m3u8", true) || resolvedUrl.contains(".mp4", true)) score += 10.0

            out +=
                StremioResolvedStream(
                    id = "stremio_${addonName.hashCode()}_$i",
                    addonName = addonName,
                    label = displayLabel.ifBlank { "Servidor Online #${i + 1}" },
                    streamUrl = resolvedUrl,
                    isDirectHttp = isDirectHttp,
                    infoHash = infoHash,
                    fileIdx = fileIdx,
                    qualityBadge = quality,
                    languageLabel = langLabel,
                    isPortuguese = isPt,
                    extraHeaders = headers,
                    score = score,
                )
        }
        return out
    }

    /**
     * Queries Stremio subtitle addons (such as OpenSubtitles v3) for direct `.srt`/`.vtt` subtitles
     * prioritized in Portuguese (PT-BR / PT), then English and Spanish.
     */
    suspend fun resolveSubtitlesFromAddons(
        baseClient: OkHttpClient,
        subtitleAddonUrls: List<String>,
        mediaType: String,
        imdbId: String,
        season: Int? = null,
        episode: Int? = null,
    ): List<StremioSubtitleTrack> =
        withContext(Dispatchers.IO) {
            if (imdbId.isBlank()) return@withContext emptyList()
            val normalizedType = if (mediaType.equals("series", ignoreCase = true)) "series" else "movie"
            val streamId =
                if (normalizedType == "series") {
                    "$imdbId:${season ?: 1}:${episode ?: 1}"
                } else {
                    imdbId
                }
            val encodedId = URLEncoder.encode(streamId, "UTF-8")
            val effectiveAddons =
                (subtitleAddonUrls + OPENSUBTITLES_V3_MANIFEST_URL)
                    .map { normalizeManifestUrl(it) }
                    .distinctBy { it.lowercase(Locale.ROOT) }
                    .filter { isSafeExternalHttpUrl(it) }

            val client = shortTimeoutClient(baseClient, readSec = 8)
            val allSubs =
                coroutineScope {
                    effectiveAddons.map { manifestUrl ->
                        async {
                            val baseUrl = manifestUrl.substringBeforeLast('/')
                            val addonName = runCatching { URI(manifestUrl).host.orEmpty() }.getOrDefault("Subtitles")
                            val obj =
                                runCatching {
                                    fetchJsonObject(client, "$baseUrl/subtitles/$normalizedType/$encodedId.json")
                                }.getOrNull() ?: return@async emptyList()
                            parseSubtitlesArray(addonName, obj.optJSONArray("subtitles"))
                        }
                    }.awaitAll()
                }

            allSubs
                .flatten()
                .distinctBy { it.url }
                .sortedBy { langPriority(it.languageCode) }
                .take(24)
        }

    fun parseSubtitlesArray(addonName: String, arr: JSONArray?): List<StremioSubtitleTrack> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = mutableListOf<StremioSubtitleTrack>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val url = s.optString("url", "").trim()
            if (!isSafeExternalHttpUrl(url)) continue
            val lang = s.optString("lang", "").trim().lowercase(Locale.ROOT)
            if (lang.isNotBlank() && langPriority(lang) > 5) continue
            val id = s.optString("id", "sub_$i")
            val friendlyLang =
                when (lang) {
                    "pob", "pt-br", "pb", "pt_br" -> "Português (Brasil)"
                    "por", "pt" -> "Português"
                    "eng", "en" -> "Inglês"
                    "spa", "es" -> "Espanhol"
                    else -> lang.uppercase(Locale.ROOT).ifBlank { "Legenda" }
                }
            out +=
                StremioSubtitleTrack(
                    id = id,
                    url = url,
                    languageCode = lang.ifBlank { "por" },
                    label = "$friendlyLang • Stremio",
                    addonName = addonName,
                )
        }
        return out
    }

    private fun langPriority(lang: String): Int =
        when (lang.lowercase(Locale.ROOT)) {
            "pob", "pt-br", "pb", "pt_br" -> 0
            "por", "pt" -> 1
            "spa", "es" -> 2
            "eng", "en" -> 3
            else -> 9
        }

    private fun translateGenreToPt(raw: String, isSeries: Boolean): String {
        val g = raw.trim().lowercase(Locale.ROOT)
        val mapped =
            when {
                g.contains("action") || g.contains("adventure") -> "Ação & Aventura"
                g.contains("comedy") -> "Comédia"
                g.contains("horror") || g.contains("thriller") -> "Terror & Suspense"
                g.contains("sci-fi") || g.contains("science") || g.contains("fantasy") -> "Ficção & Fantasia"
                g.contains("animation") || g.contains("family") -> "Animação & Família"
                g.contains("documentary") -> "Documentários"
                g.contains("drama") || g.contains("romance") -> "Drama & Romance"
                g.contains("crime") || g.contains("mystery") -> "Crime & Mistério"
                else -> if (isSeries) "Séries • Catálogo Online" else "Filmes • Catálogo Online"
            }
        return if (isSeries && !mapped.startsWith("Séries")) "Séries • $mapped" else mapped
    }

    private fun shortTimeoutClient(base: OkHttpClient, readSec: Long = 12): OkHttpClient =
        base.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(readSec, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    private fun fetchJsonObject(client: OkHttpClient, url: String): JSONObject? {
        val req =
            Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "MinhaTV-Android/1.0 (StremioClient)")
                .get()
                .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) null else JSONObject(body)
        }
    }
}
