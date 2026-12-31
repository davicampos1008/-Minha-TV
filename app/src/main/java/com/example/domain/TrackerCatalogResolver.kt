package com.example.domain

import com.example.data.model.SecurityLevel
import com.example.data.model.SecurityReport
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class TrackerAuthCredentials(
    val cookie: String = "",
    val apiKeyOrPasskey: String = "",
    val username: String = "",
) {
    val isEmpty: Boolean
        get() = cookie.isBlank() && apiKeyOrPasskey.isBlank() && username.isBlank()

    fun sanitized(): TrackerAuthCredentials =
        TrackerAuthCredentials(
            cookie = sanitizeHeaderValue(cookie),
            apiKeyOrPasskey = sanitizeHeaderValue(apiKeyOrPasskey),
            username = sanitizeHeaderValue(username),
        )

    /**
     * Serializes credentials safely into a compact string stored inside VodSourceEntity.customCookie
     * without requiring a Room schema change. Backwards-compatible with plain legacy cookie strings.
     */
    fun encodeForStorage(): String {
        val clean = sanitized()
        if (clean.apiKeyOrPasskey.isBlank() && clean.username.isBlank()) {
            return clean.cookie
        }
        return JSONObject().apply {
            put("v", 1)
            if (clean.cookie.isNotBlank()) put("cookie", clean.cookie)
            if (clean.apiKeyOrPasskey.isNotBlank()) put("key", clean.apiKeyOrPasskey)
            if (clean.username.isNotBlank()) put("user", clean.username)
        }.toString()
    }

    companion object {
        private fun sanitizeHeaderValue(raw: String): String =
            raw.replace("\r", "").replace("\n", "").trim()

        fun decodeFromStorage(raw: String): TrackerAuthCredentials {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return TrackerAuthCredentials()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val parsed =
                    runCatching {
                        val obj = JSONObject(trimmed)
                        if (obj.optInt("v", 0) == 1) {
                            TrackerAuthCredentials(
                                cookie = obj.optString("cookie", ""),
                                apiKeyOrPasskey = obj.optString("key", ""),
                                username = obj.optString("user", ""),
                            ).sanitized()
                        } else {
                            null
                        }
                    }.getOrNull()
                if (parsed != null) return parsed
            }
            return TrackerAuthCredentials(cookie = sanitizeHeaderValue(trimmed))
        }
    }
}

data class TrackerResolveResult(
    val formatLabel: String,
    val resolvedHostOrLabel: String,
    val items: List<ParsedVodItem>,
    val note: String = "",
)

/**
 * Resolves public & private VOD tracker catalogs (YTS, EZTV, The Pirate Bay, TorrentGalaxy, 1337x,
 * RuTracker, TorrentLeech, FileList, PrivateHD, Beyond-HD, UNIT3D, Torznab/Jackett/Prowlarr, RSS)
 * using DNS-over-HTTPS fallback, mirror rotation, official JSON/RSS APIs, and authenticated feeds
 * so tracker VOD catalogs import as effortlessly as IPTV lists.
 */
object TrackerCatalogResolver {

    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val DEFAULT_PUBLIC_TRACKERS =
        listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
        )

    private val YTS_HOSTS = setOf("yts.mx", "yts.lt", "yts.bz", "yts.ag", "yts.am", "yts.rs", "yts.do")
    private val YTS_MIRRORS = listOf("https://yts.mx", "https://yts.lt", "https://yts.bz", "https://yts.am")

    private val EZTV_HOSTS = setOf("eztv.re", "eztvx.to", "eztv.tf", "eztv.yt", "eztv.wf", "eztv.ag", "eztv.io")
    private val EZTV_MIRRORS = listOf("https://eztvx.to", "https://eztv.re", "https://eztv.tf", "https://eztv.yt")

    private val TPB_HOSTS = setOf("thepiratebay.org", "thepiratebay.party", "tpb.party", "apibay.org", "piratebay.org", "thepiratebay10.org")

    private val TGX_HOSTS =
        setOf(
            "torrentgalaxy.to",
            "torrentgalaxy.one",
            "torrentgalaxy.mx",
            "torrentgalaxy.stream",
            "tgx.rs",
            "tgx.sb",
        )
    private val TGX_MIRRORS =
        listOf(
            "https://torrentgalaxy.one",
            "https://tgx.rs",
            "https://torrentgalaxy.mx",
            "https://torrentgalaxy.to",
        )

    private val X1337_HOSTS =
        setOf(
            "1337x.to",
            "1337x.st",
            "1337x.gd",
            "1337x.so",
            "x1337x.ws",
            "x1337x.eu",
            "1337xx.to",
        )
    private val X1337_MIRRORS =
        listOf(
            "https://1337x.to",
            "https://1337x.st",
            "https://x1337x.ws",
            "https://1337x.gd",
        )

    private val RUTRACKER_HOSTS = setOf("rutracker.org", "rutracker.net", "rutracker.nl")
    private val PRIVATE_TRACKER_HOSTS =
        setOf(
            "torrentleech.org",
            "rss.torrentleech.org",
            "privatehd.to",
            "filelist.io",
            "beyond-hd.me",
            "iptorrents.com",
            "iptorrents.me",
            "hd-torrents.org",
            "avistaz.to",
            "cinemaz.to",
            "blutopia.cc",
            "aither.cc",
            "fearnopeer.com",
            "passthepopcorn.me",
            "broadcasthe.net",
        )

    private val KNOWN_TRACKER_HOSTS: Set<String> =
        YTS_HOSTS + EZTV_HOSTS + TPB_HOSTS + TGX_HOSTS + X1337_HOSTS + RUTRACKER_HOSTS + PRIVATE_TRACKER_HOSTS

    private val RSS_ALTERNATE_REGEX =
        Regex(
            """<link\b[^>]*type\s*=\s*["']application/(?:rss|atom)\+xml["'][^>]*href\s*=\s*["']([^"']+)["']|<link\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*type\s*=\s*["']application/(?:rss|atom)\+xml["']""",
            RegexOption.IGNORE_CASE,
        )

    fun isKnownTrackerUrl(rawUrl: String): Boolean {
        val host = extractHost(rawUrl) ?: return false
        if (host in KNOWN_TRACKER_HOSTS) return true
        val lower = rawUrl.lowercase(Locale.ROOT)
        return host.contains("torrent") ||
            host.contains("tracker") ||
            host.contains("torznab") ||
            host.contains("jackett") ||
            host.contains("prowlarr") ||
            lower.contains("torznab") ||
            lower.contains("/rss") ||
            lower.contains("passkey=") ||
            lower.contains("apikey=")
    }

    fun isPrivateTrackerHost(rawUrl: String): Boolean {
        val host = extractHost(rawUrl) ?: return false
        return host in PRIVATE_TRACKER_HOSTS ||
            rawUrl.lowercase(Locale.ROOT).let {
                it.contains("passkey=") || it.contains("api_token=") || it.contains("apikey=") || it.contains("torznab")
            }
    }

    fun redactSensitiveUrl(rawUrl: String): String =
        rawUrl
            .replace(Regex("([?&](?:passkey|apikey|api_key|api_token|token|pass|auth|key)=)([^&\\s]+)", RegexOption.IGNORE_CASE), "$1***")
            .replace(Regex("(rss\\.torrentleech\\.org/)([A-Za-z0-9_-]{8,})", RegexOption.IGNORE_CASE), "$1***")
            .replace(Regex("(beyond-hd\\.me/api/torrents/)([A-Za-z0-9_-]{8,})", RegexOption.IGNORE_CASE), "$1***")
            .replace(Regex("(privatehd\\.to/rss/download/)([A-Za-z0-9_-]{8,})", RegexOption.IGNORE_CASE), "$1***")

    fun buildMagnetFromHash(infoHash: String, title: String): String {
        val cleanHash = infoHash.trim().lowercase(Locale.ROOT)
        if (cleanHash.length !in 32..64 || !cleanHash.all { it.isLetterOrDigit() }) return ""
        val encodedDn = URLEncoder.encode(title.trim().ifBlank { "VOD" }, "UTF-8")
        val trParams = DEFAULT_PUBLIC_TRACKERS.joinToString("") { "&tr=${URLEncoder.encode(it, "UTF-8")}" }
        return "magnet:?xt=urn:btih:$cleanHash&dn=$encodedDn$trParams"
    }

    /**
     * Builds an OkHttpClient equipped with DNS-over-HTTPS fallback so ISP-blocked public/private
     * tracker domains resolve reliably on Android devices.
     */
    fun buildTrackerHttpClient(baseClient: OkHttpClient): OkHttpClient =
        baseClient.newBuilder()
            .dns(DohFallbackDns(baseClient))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

    suspend fun resolveTrackerCatalog(
        baseClient: OkHttpClient,
        rawUrl: String,
        credentials: TrackerAuthCredentials = TrackerAuthCredentials(),
    ): TrackerResolveResult? =
        withContext(Dispatchers.IO) {
            val cleanUrl = rawUrl.trim()
            if (!StremioOnlineResolver.isSafeExternalHttpUrl(cleanUrl)) return@withContext null
            val host = extractHost(cleanUrl) ?: return@withContext null
            val auth = credentials.sanitized()
            val client = buildTrackerHttpClient(baseClient)

            // 1. Public Trackers with dedicated official JSON APIs / mirrors
            when {
                host in YTS_HOSTS -> resolveYts(client, cleanUrl)
                host in EZTV_HOSTS -> resolveEztv(client, cleanUrl)
                host in TPB_HOSTS -> resolvePirateBay(client)
                host in TGX_HOSTS -> resolveTorrentGalaxy(client, cleanUrl, auth)
                host in X1337_HOSTS -> resolve1337x(client, cleanUrl, auth)
                host in RUTRACKER_HOSTS -> resolveRuTracker(client, cleanUrl, auth)
                host in PRIVATE_TRACKER_HOSTS -> resolvePrivateTracker(client, host, cleanUrl, auth)
                isDirectTrackerFeedUrl(cleanUrl) -> resolveGenericAuthenticatedFeed(client, host, cleanUrl, auth)
                !auth.isEmpty -> resolveGenericAuthenticatedFeed(client, host, cleanUrl, auth)
                else -> null
            }
        }

    private fun isDirectTrackerFeedUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("torznab") ||
            lower.contains("newznab") ||
            lower.contains("jackett") ||
            lower.contains("prowlarr") ||
            lower.contains("/rss") ||
            lower.contains("rss.php") ||
            lower.contains("passkey=") ||
            lower.contains("api_token=") ||
            lower.contains("/api/torrents")
    }

    private fun resolveYts(client: OkHttpClient, originalUrl: String): TrackerResolveResult {
        val candidateBases = buildList {
            val origin = extractOrigin(originalUrl)
            if (origin != null) add(origin)
            YTS_MIRRORS.forEach { if (!it.equals(origin, ignoreCase = true)) add(it) }
        }
        for (base in candidateBases) {
            val apiUrl = "$base/api/v2/list_movies.json?limit=50&sort_by=download_count"
            val body = fetchText(client, apiUrl, TrackerAuthCredentials()) ?: continue
            val items = parseYtsMoviesJson(body)
            if (items.isNotEmpty()) {
                return TrackerResolveResult(
                    formatLabel = "Tracker YTS API",
                    resolvedHostOrLabel = extractHost(base) ?: "yts.mx",
                    items = items,
                )
            }
        }
        val knaben = fetchKnabenPublicIndex(client, query = "1080p YTS", sourceLabel = "YTS", onlyMovies = true)
        if (knaben.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Índice Público (YTS)",
                resolvedHostOrLabel = "yts.mx",
                items = knaben,
                note = "Domínio principal indisponível — carregado via índice público YTS.",
            )
        }
        error("Não foi possível conectar aos espelhos do YTS (yts.mx / yts.lt). Tente novamente ou cole um link RSS/M3U.")
    }

    private fun resolveEztv(client: OkHttpClient, originalUrl: String): TrackerResolveResult {
        val candidateBases = buildList {
            val origin = extractOrigin(originalUrl)
            if (origin != null) add(origin)
            EZTV_MIRRORS.forEach { if (!it.equals(origin, ignoreCase = true)) add(it) }
        }
        for (base in candidateBases) {
            val apiUrl = "$base/api/get-torrents?limit=50&page=1"
            val body = fetchText(client, apiUrl, TrackerAuthCredentials()) ?: continue
            val items = parseEztvJson(body)
            if (items.isNotEmpty()) {
                return TrackerResolveResult(
                    formatLabel = "Tracker EZTV Séries",
                    resolvedHostOrLabel = extractHost(base) ?: "eztvx.to",
                    items = items,
                )
            }
        }
        val knaben = fetchKnabenPublicIndex(client, query = "S01E01 1080p", sourceLabel = "EZTV", onlyMovies = false)
        if (knaben.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Índice Público (EZTV Séries)",
                resolvedHostOrLabel = "eztv.re",
                items = knaben,
                note = "Espelho EZTV indisponível — carregado via índice público de séries.",
            )
        }
        error("Não foi possível conectar aos espelhos do EZTV (eztv.re / eztvx.to).")
    }

    private fun resolvePirateBay(client: OkHttpClient): TrackerResolveResult {
        val items = mutableListOf<ParsedVodItem>()
        val endpoints =
            listOf(
                "https://apibay.org/precompiled/data_top100_207.json" to VodMediaType.MOVIE,
                "https://apibay.org/precompiled/data_top100_208.json" to VodMediaType.SERIES,
                "https://apibay.org/precompiled/data_top100_201.json" to VodMediaType.MOVIE,
            )
        endpoints.forEach { (url, hintType) ->
            val body = fetchText(client, url, TrackerAuthCredentials()) ?: return@forEach
            items += parseApiBayJson(body, hintType)
        }
        val deduped = items.distinctBy { it.url.lowercase(Locale.ROOT) }.take(80)
        if (deduped.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Tracker TPB (ApiBay)",
                resolvedHostOrLabel = "thepiratebay.org",
                items = deduped,
            )
        }
        val knaben = fetchKnabenPublicIndex(client, query = "1080p", sourceLabel = "TPB", onlyMovies = null)
        if (knaben.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Índice Público (TPB)",
                resolvedHostOrLabel = "thepiratebay.org",
                items = knaben,
            )
        }
        error("Não foi possível conectar à API do The Pirate Bay (apibay.org).")
    }

    private fun resolveTorrentGalaxy(
        client: OkHttpClient,
        originalUrl: String,
        auth: TrackerAuthCredentials,
    ): TrackerResolveResult {
        val path = runCatching { URI(originalUrl).rawPath.orEmpty() }.getOrDefault("")
        val candidateUrls = buildList {
            if (path.length > 1) add(originalUrl)
            TGX_MIRRORS.forEach { base ->
                add("$base/rss")
                add("$base/torrents.php?c3=1&c42=1&c41=1")
            }
        }.distinct()

        for (candidate in candidateUrls) {
            val body = fetchText(client, candidate, auth) ?: continue
            val parsed = VodRepositoryParser.parse(body, baseUrl = candidate)
            val usable = parsed.items.filter { isTrackerPlayableOrDetailItem(it) }
            if (usable.isNotEmpty()) {
                return TrackerResolveResult(
                    formatLabel = "TorrentGalaxy (${parsed.detectedFormat})",
                    resolvedHostOrLabel = extractHost(candidate) ?: "torrentgalaxy",
                    items = usable.take(80),
                )
            }
        }

        // TorrentGalaxy primary domains frequently suffer DNS/shutdown outages; use live public meta-index (Knaben + ApiBay)
        val metaItems =
            (fetchKnabenPublicIndex(client, query = "1080p", sourceLabel = "TorrentGalaxy", onlyMovies = true) +
                fetchKnabenPublicIndex(client, query = "S01E01", sourceLabel = "TorrentGalaxy", onlyMovies = false))
                .distinctBy { it.url.lowercase(Locale.ROOT) }
                .take(60)
        if (metaItems.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Catálogo Tracker Público (TGx / Índice)",
                resolvedHostOrLabel = "torrentgalaxy.to",
                items = metaItems,
                note = "Domínio torrentgalaxy.to fora do ar — títulos carregados automaticamente via índice público compatível.",
            )
        }

        val apiBayFallback =
            (fetchText(client, "https://apibay.org/precompiled/data_top100_207.json", TrackerAuthCredentials())
                ?.let { parseApiBayJson(it, VodMediaType.MOVIE) }.orEmpty() +
                fetchText(client, "https://apibay.org/precompiled/data_top100_208.json", TrackerAuthCredentials())
                    ?.let { parseApiBayJson(it, VodMediaType.SERIES) }.orEmpty())
                .distinctBy { it.url.lowercase(Locale.ROOT) }
                .take(60)
        if (apiBayFallback.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Catálogo Tracker Público (Fallback)",
                resolvedHostOrLabel = "torrentgalaxy.to",
                items = apiBayFallback,
                note = "torrentgalaxy.to está fora do ar — carregado catálogo de filmes/séries HD via índice público ativo.",
            )
        }

        error("Os domínios do TorrentGalaxy (torrentgalaxy.to / tgx.rs / torrentgalaxy.one) estão fora do ar no momento. Tente yts.mx, eztv.re, thepiratebay.org ou um feed RSS/Torznab.")
    }

    private fun resolve1337x(
        client: OkHttpClient,
        originalUrl: String,
        auth: TrackerAuthCredentials,
    ): TrackerResolveResult {
        val path = runCatching { URI(originalUrl).rawPath.orEmpty() }.getOrDefault("")
        val candidates = buildList {
            if (path.length > 1) add(originalUrl)
            X1337_MIRRORS.forEach { base ->
                add("$base/popular-movies")
                add("$base/popular-tv")
            }
        }.distinct()

        val collected = mutableListOf<ParsedVodItem>()
        for (candidate in candidates) {
            val body = fetchText(client, candidate, auth) ?: continue
            val parsed = VodRepositoryParser.parse(body, baseUrl = candidate)
            if (parsed.isValid) {
                collected += parsed.items
                if (collected.size >= 40) break
            }
        }
        if (collected.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Tracker 1337x",
                resolvedHostOrLabel = "1337x.to",
                items = collected.distinctBy { it.url.lowercase(Locale.ROOT) }.take(70),
            )
        }

        val knaben =
            (fetchKnabenPublicIndex(client, query = "1080p", sourceLabel = "1337x", onlyMovies = true) +
                fetchKnabenPublicIndex(client, query = "S01E01 1080p", sourceLabel = "1337x", onlyMovies = false))
                .distinctBy { it.url.lowercase(Locale.ROOT) }
                .take(60)
        if (knaben.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Índice Público (1337x)",
                resolvedHostOrLabel = "1337x.to",
                items = knaben,
                note = "1337x com bloqueio anti-bot — títulos carregados via índice público compatível.",
            )
        }
        error("Não foi possível ler o catálogo do 1337x (bloqueio anti-bot ou espelho offline). Use um feed Torznab/Jackett ou outro tracker.")
    }

    private fun resolveRuTracker(
        client: OkHttpClient,
        originalUrl: String,
        auth: TrackerAuthCredentials,
    ): TrackerResolveResult {
        val body = fetchText(client, originalUrl, auth)
        if (!body.isNullOrBlank()) {
            val parsed = VodRepositoryParser.parse(body, baseUrl = originalUrl)
            if (parsed.isValid) {
                return TrackerResolveResult(
                    formatLabel = "RuTracker (${parsed.detectedFormat})",
                    resolvedHostOrLabel = extractHost(originalUrl) ?: "rutracker.org",
                    items = parsed.items.take(70),
                )
            }
        }
        val knaben = fetchKnabenPublicIndex(client, query = "1080p", sourceLabel = "RuTracker", onlyMovies = true)
        if (knaben.isNotEmpty()) {
            return TrackerResolveResult(
                formatLabel = "Índice Público (RuTracker)",
                resolvedHostOrLabel = "rutracker.org",
                items = knaben,
            )
        }
        error("RuTracker exige Cookie de sessão válido ou link RSS autenticado. Informe o Cookie nas credenciais privadas.")
    }

    private fun resolvePrivateTracker(
        client: OkHttpClient,
        host: String,
        originalUrl: String,
        auth: TrackerAuthCredentials,
    ): TrackerResolveResult {
        val path = runCatching { URI(originalUrl).rawPath.orEmpty() }.getOrDefault("")
        val hasQueryOrPath = path.length > 1 || originalUrl.contains("?")

        // 1. TorrentLeech: https://rss.torrentleech.org/<passkey>
        if (host == "torrentleech.org" || host == "rss.torrentleech.org") {
            val rssUrl =
                when {
                    host == "rss.torrentleech.org" && path.length > 4 -> originalUrl
                    auth.apiKeyOrPasskey.isNotBlank() ->
                        "https://rss.torrentleech.org/${URLEncoder.encode(auth.apiKeyOrPasskey, "UTF-8")}"
                    else -> null
                }
            if (rssUrl != null) {
                val body = fetchText(client, rssUrl, auth)
                if (!body.isNullOrBlank()) {
                    val parsed = VodRepositoryParser.parse(body, baseUrl = rssUrl)
                    if (parsed.isValid) {
                        return TrackerResolveResult(
                            formatLabel = "TorrentLeech RSS Privado",
                            resolvedHostOrLabel = "torrentleech.org",
                            items = parsed.items.take(100),
                        )
                    }
                }
            }
            if (auth.isEmpty && !hasQueryOrPath) {
                error("TorrentLeech é um tracker privado. Informe sua Passkey RSS no campo 'Credenciais privadas' ou cole o link https://rss.torrentleech.org/SUA_PASSKEY.")
            }
        }

        // 2. FileList: https://filelist.io/api.php?action=latest-torrents&username=...&passkey=...
        if (host == "filelist.io") {
            if (auth.apiKeyOrPasskey.isNotBlank() && auth.username.isNotBlank()) {
                val apiUrl =
                    "https://filelist.io/api.php?action=latest-torrents" +
                        "&username=${URLEncoder.encode(auth.username, "UTF-8")}" +
                        "&passkey=${URLEncoder.encode(auth.apiKeyOrPasskey, "UTF-8")}"
                val body = fetchText(client, apiUrl, auth)
                if (!body.isNullOrBlank()) {
                    val items = parseFileListJson(body)
                    if (items.isNotEmpty()) {
                        return TrackerResolveResult(
                            formatLabel = "FileList API Privada",
                            resolvedHostOrLabel = "filelist.io",
                            items = items.take(100),
                        )
                    }
                }
            }
            if (auth.isEmpty && !hasQueryOrPath) {
                error("FileList é um tracker privado. Informe Usuário + Passkey nas 'Credenciais privadas' ou cole o link do seu Feed RSS privado (filelist.io/rss.php?...).")
            }
        }

        // 3. Beyond-HD: POST https://beyond-hd.me/api/torrents/<apiKey>
        if (host == "beyond-hd.me") {
            if (auth.apiKeyOrPasskey.isNotBlank()) {
                val apiUrl = "https://beyond-hd.me/api/torrents/${URLEncoder.encode(auth.apiKeyOrPasskey, "UTF-8")}"
                val body = postJson(client, apiUrl, """{"action":"search","live":1}""", auth)
                if (!body.isNullOrBlank()) {
                    val items = parseBeyondHdJson(body)
                    if (items.isNotEmpty()) {
                        return TrackerResolveResult(
                            formatLabel = "Beyond-HD API Privada",
                            resolvedHostOrLabel = "beyond-hd.me",
                            items = items.take(100),
                        )
                    }
                }
            }
            if (auth.isEmpty && !hasQueryOrPath) {
                error("Beyond-HD é um tracker privado. Informe sua API Key nas 'Credenciais privadas' ou cole seu link RSS privado.")
            }
        }

        // 4. PrivateHD / AvistaZ / CinemaZ: RSS download feed or Cookie/HTML
        if (host == "privatehd.to" || host == "avistaz.to" || host == "cinemaz.to") {
            if (auth.apiKeyOrPasskey.isNotBlank()) {
                val rssUrl = "https://$host/rss/download/${URLEncoder.encode(auth.apiKeyOrPasskey, "UTF-8")}"
                val body = fetchText(client, rssUrl, auth)
                if (!body.isNullOrBlank()) {
                    val parsed = VodRepositoryParser.parse(body, baseUrl = rssUrl)
                    if (parsed.isValid) {
                        return TrackerResolveResult(
                            formatLabel = "$host RSS Privado",
                            resolvedHostOrLabel = host,
                            items = parsed.items.take(100),
                        )
                    }
                }
            }
            if (auth.isEmpty && !hasQueryOrPath) {
                error("$host é um tracker privado. Informe seu Cookie de sessão ou chave RSS nas 'Credenciais privadas', ou cole o link direto do feed RSS.")
            }
        }

        // 5. Generic Private Tracker (UNIT3D API, Torznab, RSS auto-discovery, or authenticated HTML)
        return resolveGenericAuthenticatedFeed(client, host, originalUrl, auth)
            ?: error(
                "Tracker privado ($host) exige autenticação. Cole o link direto do Feed RSS / Torznab (Jackett/Prowlarr) ou informe sua API Key / Passkey / Cookie nas credenciais privadas."
            )
    }

    private fun resolveGenericAuthenticatedFeed(
        client: OkHttpClient,
        host: String,
        originalUrl: String,
        auth: TrackerAuthCredentials,
    ): TrackerResolveResult? {
        // A. If user supplied an API key/token on a UNIT3D-style root URL, try /api/torrents/filter
        val origin = extractOrigin(originalUrl)
        val path = runCatching { URI(originalUrl).rawPath.orEmpty() }.getOrDefault("")
        if (auth.apiKeyOrPasskey.isNotBlank() && origin != null && path.length <= 1) {
            val unit3dUrl = "$origin/api/torrents/filter?api_token=${URLEncoder.encode(auth.apiKeyOrPasskey, "UTF-8")}&perPage=50"
            val unitBody = fetchText(client, unit3dUrl, auth)
            if (!unitBody.isNullOrBlank()) {
                val parsedUnit = VodRepositoryParser.parse(unitBody, baseUrl = origin)
                if (parsedUnit.isValid) {
                    return TrackerResolveResult(
                        formatLabel = "API Tracker Privado (UNIT3D)",
                        resolvedHostOrLabel = host,
                        items = parsedUnit.items.take(100),
                    )
                }
            }
        }

        // B. Direct URL fetch (append apikey for Torznab URLs if missing and user provided a key)
        val effectiveUrl =
            if (auth.apiKeyOrPasskey.isNotBlank() &&
                originalUrl.lowercase(Locale.ROOT).let { it.contains("torznab") || it.contains("newznab") } &&
                !originalUrl.contains("apikey=", ignoreCase = true)
            ) {
                val sep = if (originalUrl.contains("?")) "&" else "?"
                "${originalUrl}${sep}apikey=${URLEncoder.encode(auth.apiKeyOrPasskey, "UTF-8")}"
            } else {
                originalUrl
            }

        val body = fetchText(client, effectiveUrl, auth) ?: return null
        val parsed = VodRepositoryParser.parse(body, baseUrl = effectiveUrl)
        if (parsed.isValid) {
            return TrackerResolveResult(
                formatLabel = parsed.detectedFormat,
                resolvedHostOrLabel = host,
                items = parsed.items.take(120),
            )
        }

        // C. Auto-discover <link rel="alternate" type="application/rss+xml"> from HTML page
        val discoveredRss = discoverRssUrlFromHtml(body, effectiveUrl)
        if (discoveredRss != null && StremioOnlineResolver.isSafeExternalHttpUrl(discoveredRss)) {
            val rssHost = extractHost(discoveredRss)
            val rssAuth = if (rssHost != null && rssHost.equals(host, ignoreCase = true)) auth else TrackerAuthCredentials()
            val rssBody = fetchText(client, discoveredRss, rssAuth)
            if (!rssBody.isNullOrBlank()) {
                val rssParsed = VodRepositoryParser.parse(rssBody, baseUrl = discoveredRss)
                if (rssParsed.isValid) {
                    return TrackerResolveResult(
                        formatLabel = "RSS Descoberto ($host)",
                        resolvedHostOrLabel = host,
                        items = rssParsed.items.take(100),
                    )
                }
            }
        }
        return null
    }

    internal fun discoverRssUrlFromHtml(html: String, baseUrl: String): String? {
        val m = RSS_ALTERNATE_REGEX.find(html) ?: return null
        val href = m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
        if (href.isBlank()) return null
        return runCatching { URI(baseUrl).resolve(href).toString() }.getOrNull()
    }

    internal fun parseYtsMoviesJson(rawJson: String): List<ParsedVodItem> {
        val out = mutableListOf<ParsedVodItem>()
        runCatching {
            val root = JSONObject(rawJson)
            val movies = root.optJSONObject("data")?.optJSONArray("movies") ?: return@runCatching
            for (i in 0 until movies.length()) {
                val m = movies.optJSONObject(i) ?: continue
                val title = m.optString("title_english").ifBlank { m.optString("title") }.trim()
                if (title.isBlank()) continue
                val year = m.optInt("year", 0).takeIf { it in 1900..2035 }?.toString().orEmpty()
                val imdbCode = m.optString("imdb_code", "").trim()
                val poster =
                    m.optString("large_cover_image")
                        .ifBlank { m.optString("medium_cover_image") }
                        .trim()
                val synopsis = m.optString("summary").ifBlank { m.optString("description_full") }.trim()
                val genres = buildList {
                    val arr = m.optJSONArray("genres")
                    if (arr != null) {
                        for (g in 0 until arr.length()) {
                            arr.optString(g).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }
                val torrents = m.optJSONArray("torrents") ?: continue
                // Pick the best quality torrent (prefer 1080p, then 2160p, then 720p)
                var bestTorrent: JSONObject? = null
                var bestRank = -1
                for (t in 0 until torrents.length()) {
                    val tobj = torrents.optJSONObject(t) ?: continue
                    val hash = tobj.optString("hash", "").trim()
                    if (hash.length < 32) continue
                    val q = tobj.optString("quality", "").lowercase(Locale.ROOT)
                    val rank = when {
                        q.contains("1080") -> 3
                        q.contains("2160") || q.contains("4k") -> 2
                        q.contains("720") -> 1
                        else -> 0
                    }
                    if (rank > bestRank) {
                        bestRank = rank
                        bestTorrent = tobj
                    }
                }
                val chosen = bestTorrent ?: continue
                val hash = chosen.optString("hash", "").trim()
                val quality = chosen.optString("quality", "1080p").trim().uppercase(Locale.ROOT)
                val size = chosen.optString("size", "").trim()
                val magnet = buildMagnetFromHash(hash, "$title $year $quality")
                if (magnet.isBlank()) continue
                val imdbSuffix = if (imdbCode.isNotBlank()) "IMDb $imdbCode" else ""
                val fullSynopsis = listOf(synopsis.take(360), imdbSuffix).filter { it.isNotBlank() }.joinToString(" • ")

                out +=
                    ParsedVodItem(
                        title = title,
                        rawTitle = "$title ($year) [$quality] $imdbCode".trim(),
                        url = magnet,
                        posterUrl = poster,
                        category = mapGenreToPtFolder(genres.firstOrNull().orEmpty(), isSeries = false),
                        synopsis = fullSynopsis,
                        mediaType = VodMediaType.MOVIE,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                        year = year,
                        quality = quality.ifBlank { "1080P" },
                        seasonEpisode = "",
                        fileSize = size,
                        securityReport = SecurityReport(SecurityLevel.SAFE, 92, listOf("Tracker YTS (magnet online/Debrid)"), "YTS Tracker"),
                    )
            }
        }
        return out
    }

    internal fun parseEztvJson(rawJson: String): List<ParsedVodItem> {
        val out = mutableListOf<ParsedVodItem>()
        runCatching {
            val root = JSONObject(rawJson)
            val torrents = root.optJSONArray("torrents") ?: return@runCatching
            for (i in 0 until torrents.length()) {
                val t = torrents.optJSONObject(i) ?: continue
                val rawTitle = t.optString("title").ifBlank { t.optString("filename") }.trim()
                if (rawTitle.isBlank()) continue
                val hash = t.optString("hash", "").trim()
                val magnet = t.optString("magnet_url", "").trim().ifBlank { buildMagnetFromHash(hash, rawTitle) }
                if (magnet.isBlank()) continue
                val imdbRaw = t.optString("imdb_id", "").trim()
                val imdbCode = if (imdbRaw.isNotBlank() && imdbRaw != "0") {
                    if (imdbRaw.startsWith("tt", true)) imdbRaw else "tt${imdbRaw.padStart(7, '0')}"
                } else {
                    ""
                }
                val posterRaw = t.optString("large_screenshot", "").ifBlank { t.optString("small_screenshot", "") }.trim()
                val poster = when {
                    posterRaw.startsWith("//") -> "https:$posterRaw"
                    posterRaw.startsWith("http", true) -> posterRaw
                    else -> ""
                }
                val sizeBytes = t.optString("size_bytes", "0").toLongOrNull() ?: 0L
                val meta = VodRepositoryParser.extractMetadata(rawTitle, "Séries", magnet)
                val season = t.optString("season", "").toIntOrNull()
                val episode = t.optString("episode", "").toIntOrNull()
                val seCode =
                    if (season != null && episode != null && season > 0 && episode > 0) {
                        "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
                    } else {
                        meta.seasonEpisode
                    }
                out +=
                    ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = "$rawTitle $imdbCode".trim(),
                        url = magnet,
                        posterUrl = poster,
                        category = "Séries",
                        synopsis = if (imdbCode.isNotBlank()) "EZTV • IMDb $imdbCode" else "EZTV Séries",
                        mediaType = VodMediaType.SERIES,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                        year = meta.year,
                        quality = meta.quality.ifBlank { "HD" },
                        seasonEpisode = seCode,
                        fileSize = formatSizeBytes(sizeBytes),
                        securityReport = SecurityReport(SecurityLevel.SAFE, 90, listOf("Tracker EZTV (magnet online/Debrid)"), "EZTV Tracker"),
                    )
            }
        }
        return out
    }

    internal fun parseApiBayJson(rawJson: String, mediaTypeHint: VodMediaType): List<ParsedVodItem> {
        val out = mutableListOf<ParsedVodItem>()
        runCatching {
            val arr = JSONArray(rawJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawName = obj.optString("name", "").trim()
                val infoHash = obj.optString("info_hash", "").trim()
                if (rawName.isBlank() || infoHash.length < 32 || infoHash.all { it == '0' }) continue
                val magnet = buildMagnetFromHash(infoHash, rawName)
                if (magnet.isBlank()) continue
                val imdb = obj.optString("imdb", "").trim()
                val sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L
                val seeders = obj.optString("seeders", "").trim()
                val meta = VodRepositoryParser.extractMetadata(rawName, mediaTypeHint.label, magnet)
                val finalType =
                    if (meta.seasonEpisode.isNotBlank()) VodMediaType.SERIES
                    else if (mediaTypeHint != VodMediaType.OTHER) mediaTypeHint
                    else meta.mediaType
                val synopsisParts = buildList {
                    if (imdb.startsWith("tt", true)) add("IMDb $imdb")
                    if (seeders.isNotBlank()) add("$seeders seeds")
                }
                out +=
                    ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = if (imdb.isNotBlank()) "$rawName [$imdb]" else rawName,
                        url = magnet,
                        posterUrl = "",
                        category = if (finalType == VodMediaType.SERIES) "Séries" else "Filmes",
                        synopsis = synopsisParts.joinToString(" • "),
                        mediaType = finalType,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                        year = meta.year,
                        quality = meta.quality.ifBlank { "HD" },
                        seasonEpisode = meta.seasonEpisode,
                        fileSize = formatSizeBytes(sizeBytes),
                        securityReport = SecurityReport(SecurityLevel.SAFE, 88, listOf("Índice público TPB/ApiBay"), "TPB Tracker"),
                    )
            }
        }
        return out
    }

    internal fun parseFileListJson(rawJson: String): List<ParsedVodItem> {
        val out = mutableListOf<ParsedVodItem>()
        runCatching {
            val arr = JSONArray(rawJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawName = obj.optString("name", "").trim()
                val dlLink = obj.optString("download_link", "").trim()
                if (rawName.isBlank() || dlLink.isBlank()) continue
                val cat = obj.optString("category", "").trim()
                val imdb = obj.optString("imdb", "").trim()
                val sizeBytes = obj.optLong("size", 0L)
                val meta = VodRepositoryParser.extractMetadata(rawName, cat, dlLink)
                val finalType =
                    when {
                        meta.seasonEpisode.isNotBlank() || cat.contains("serial", true) || cat.contains("tv", true) ->
                            VodMediaType.SERIES
                        else -> VodMediaType.MOVIE
                    }
                out +=
                    ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = if (imdb.isNotBlank()) "$rawName [$imdb]" else rawName,
                        url = dlLink,
                        posterUrl = "",
                        category = if (finalType == VodMediaType.SERIES) "Séries" else "Filmes",
                        synopsis = listOfNotNull(cat.takeIf { it.isNotBlank() }, imdb.takeIf { it.isNotBlank() }?.let { "IMDb $it" }).joinToString(" • "),
                        mediaType = finalType,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                        year = meta.year,
                        quality = meta.quality.ifBlank { "HD" },
                        seasonEpisode = meta.seasonEpisode,
                        fileSize = formatSizeBytes(sizeBytes),
                        securityReport = SecurityReport(SecurityLevel.SAFE, 92, listOf("FileList API Privada"), "Tracker Privado"),
                    )
            }
        }
        return out
    }

    internal fun parseBeyondHdJson(rawJson: String): List<ParsedVodItem> {
        val out = mutableListOf<ParsedVodItem>()
        runCatching {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("results") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawName = obj.optString("name", "").trim()
                val infoHash = obj.optString("info_hash", "").trim()
                val dlLink = obj.optString("download_url", "").trim()
                val resolvedUrl = if (infoHash.length >= 32) buildMagnetFromHash(infoHash, rawName) else dlLink
                if (rawName.isBlank() || resolvedUrl.isBlank()) continue
                val cat = obj.optString("category", "").trim()
                val imdb = obj.optString("imdb_id", "").trim()
                val sizeBytes = obj.optLong("size", 0L)
                val meta = VodRepositoryParser.extractMetadata(rawName, cat, resolvedUrl)
                val finalType = if (cat.contains("tv", true) || meta.seasonEpisode.isNotBlank()) VodMediaType.SERIES else VodMediaType.MOVIE
                out +=
                    ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = if (imdb.isNotBlank()) "$rawName [$imdb]" else rawName,
                        url = resolvedUrl,
                        posterUrl = "",
                        category = if (finalType == VodMediaType.SERIES) "Séries" else "Filmes",
                        synopsis = listOfNotNull(cat.takeIf { it.isNotBlank() }, imdb.takeIf { it.isNotBlank() }?.let { "IMDb $it" }).joinToString(" • "),
                        mediaType = finalType,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                        year = meta.year,
                        quality = meta.quality.ifBlank { "HD" },
                        seasonEpisode = meta.seasonEpisode,
                        fileSize = formatSizeBytes(sizeBytes),
                        securityReport = SecurityReport(SecurityLevel.SAFE, 94, listOf("Beyond-HD API Privada"), "Tracker Privado"),
                    )
            }
        }
        return out
    }

    internal fun parseKnabenJson(rawJson: String, sourceLabel: String, onlyMovies: Boolean?): List<ParsedVodItem> {
        val out = mutableListOf<ParsedVodItem>()
        runCatching {
            val root = JSONObject(rawJson)
            val hits = root.optJSONArray("hits") ?: return@runCatching
            for (i in 0 until hits.length()) {
                val h = hits.optJSONObject(i) ?: continue
                val rawTitle = h.optString("title", "").trim()
                if (rawTitle.isBlank()) continue
                val hash = h.optString("hash", "").trim()
                val magnet =
                    h.optString("magnetUrl", "").trim()
                        .ifBlank { buildMagnetFromHash(hash, rawTitle) }
                if (magnet.isBlank()) continue
                val sizeBytes = h.optLong("bytes", 0L)
                val seeders = h.optInt("seeders", 0)
                val origin = h.optString("cachedOrigin", sourceLabel).trim().ifBlank { sourceLabel }
                val meta = VodRepositoryParser.extractMetadata(rawTitle, "", magnet)
                val finalType =
                    when {
                        meta.seasonEpisode.isNotBlank() -> VodMediaType.SERIES
                        onlyMovies == true -> VodMediaType.MOVIE
                        onlyMovies == false -> VodMediaType.SERIES
                        else -> if (meta.mediaType == VodMediaType.OTHER) VodMediaType.MOVIE else meta.mediaType
                    }
                out +=
                    ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = rawTitle,
                        url = magnet,
                        posterUrl = "",
                        category = if (finalType == VodMediaType.SERIES) "Séries" else "Filmes",
                        synopsis = "$origin • $seeders seeds",
                        mediaType = finalType,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                        year = meta.year,
                        quality = meta.quality.ifBlank { "HD" },
                        seasonEpisode = meta.seasonEpisode,
                        fileSize = formatSizeBytes(sizeBytes),
                        securityReport = SecurityReport(SecurityLevel.SAFE, 88, listOf("Índice público ($origin)"), origin),
                    )
            }
        }
        return out
    }

    private fun fetchKnabenPublicIndex(
        client: OkHttpClient,
        query: String,
        sourceLabel: String,
        onlyMovies: Boolean?,
    ): List<ParsedVodItem> {
        val payload =
            JSONObject().apply {
                put("search_type", "100%")
                put("search_field", "title")
                put("query", query)
                put("order_by", "seeders")
                put("order_direction", "desc")
                put("from", 0)
                put("size", 40)
                put("hide_unsafe", true)
                put("hide_xxx", true)
                when (onlyMovies) {
                    true -> put("categories", JSONArray(listOf(3000000))) // Movies
                    false -> put("categories", JSONArray(listOf(2000000))) // TV
                    null -> {}
                }
            }.toString()
        val body = postJson(client, "https://api.knaben.org/v1", payload, TrackerAuthCredentials()) ?: return emptyList()
        return parseKnabenJson(body, sourceLabel, onlyMovies)
    }

    private fun isTrackerPlayableOrDetailItem(item: ParsedVodItem): Boolean {
        val lower = item.url.lowercase(Locale.ROOT)
        return item.linkKind == VodLinkKind.DIRECT_STREAM ||
            lower.startsWith("magnet:") ||
            lower.endsWith(".torrent") ||
            lower.contains("/torrent/") ||
            lower.contains("/movie/")
    }

    private const val MAX_RESPONSE_BYTES = 4L * 1024L * 1024L

    private fun readBoundedBody(resp: okhttp3.Response): String? {
        if (!resp.isSuccessful) return null
        if (!StremioOnlineResolver.isSafeExternalHttpUrl(resp.request.url.toString())) return null
        val body = resp.body ?: return null
        val source = body.source()
        source.request(MAX_RESPONSE_BYTES)
        val text = source.buffer.clone().readUtf8(minOf(source.buffer.size, MAX_RESPONSE_BYTES))
        return text.takeIf { it.isNotBlank() }
    }

    private fun fetchText(
        client: OkHttpClient,
        url: String,
        auth: TrackerAuthCredentials,
    ): String? {
        if (!StremioOnlineResolver.isSafeExternalHttpUrl(url)) return null
        return runCatching {
            val reqBuilder =
                Request.Builder()
                    .url(url)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", "application/json, application/rss+xml, application/xml, text/html, */*")
                    .get()
            applyAuthHeaders(reqBuilder, auth)
            client.newCall(reqBuilder.build()).execute().use { resp ->
                readBoundedBody(resp)
            }
        }.getOrNull()
    }

    private fun postJson(
        client: OkHttpClient,
        url: String,
        jsonBody: String,
        auth: TrackerAuthCredentials,
    ): String? {
        if (!StremioOnlineResolver.isSafeExternalHttpUrl(url)) return null
        return runCatching {
            val reqBuilder =
                Request.Builder()
                    .url(url)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", "application/json")
                    .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            applyAuthHeaders(reqBuilder, auth)
            client.newCall(reqBuilder.build()).execute().use { resp ->
                readBoundedBody(resp)
            }
        }.getOrNull()
    }

    private fun applyAuthHeaders(builder: Request.Builder, auth: TrackerAuthCredentials) {
        if (auth.cookie.isNotBlank()) {
            builder.header("Cookie", auth.cookie)
        }
        if (auth.apiKeyOrPasskey.isNotBlank()) {
            builder.header("X-Api-Key", auth.apiKeyOrPasskey)
        }
    }

    private fun extractHost(rawUrl: String): String? =
        runCatching { URI(rawUrl.trim()).host?.lowercase(Locale.ROOT)?.removePrefix("www.") }.getOrNull()
            ?.takeIf { it.isNotBlank() }

    private fun extractOrigin(rawUrl: String): String? =
        runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return@runCatching null
            val host = uri.host ?: return@runCatching null
            val port = if (uri.port > 0) ":${uri.port}" else ""
            "$scheme://$host$port"
        }.getOrNull()

    private fun mapGenreToPtFolder(rawGenre: String, isSeries: Boolean): String {
        if (isSeries) return "Séries"
        val g = rawGenre.lowercase(Locale.ROOT)
        return when {
            g.contains("action") || g.contains("adventure") -> "Filmes"
            g.contains("animation") || g.contains("family") -> "Infantil"
            g.contains("documentary") -> "Documentários"
            else -> "Filmes"
        }
    }

    private fun formatSizeBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f MB", mb)
    }

    /**
     * System DNS with automatic Cloudflare / Google DNS-over-HTTPS fallback when an ISP blocks
     * public or private tracker domains with NXDOMAIN.
     */
    private class DohFallbackDns(baseClient: OkHttpClient) : Dns {
        private val dohClient: OkHttpClient =
            baseClient.newBuilder()
                .dns(Dns.SYSTEM)
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()

        override fun lookup(hostname: String): List<InetAddress> {
            val systemResult =
                runCatching { Dns.SYSTEM.lookup(hostname) }
                    .getOrNull()
                    ?.filter { isSafePublicAddress(it) }
            if (!systemResult.isNullOrEmpty()) return systemResult

            val dohEndpoints =
                listOf(
                    "https://1.1.1.1/dns-query?name=${URLEncoder.encode(hostname, "UTF-8")}&type=A",
                    "https://dns.google/resolve?name=${URLEncoder.encode(hostname, "UTF-8")}&type=A",
                )
            for (endpoint in dohEndpoints) {
                val resolved =
                    runCatching {
                        val req =
                            Request.Builder()
                                .url(endpoint)
                                .header("Accept", "application/dns-json")
                                .get()
                                .build()
                        dohClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use emptyList<InetAddress>()
                            val json = JSONObject(resp.body?.string().orEmpty())
                            val answers = json.optJSONArray("Answer") ?: return@use emptyList<InetAddress>()
                            val ips = mutableListOf<InetAddress>()
                            for (i in 0 until answers.length()) {
                                val a = answers.optJSONObject(i) ?: continue
                                if (a.optInt("type", -1) == 1) {
                                    val ip = a.optString("data", "").trim()
                                    if (ip.isNotBlank() && isPublicIpv4(ip)) {
                                        val addr = InetAddress.getByName(ip)
                                        if (isSafePublicAddress(addr)) ips += addr
                                    }
                                }
                            }
                            ips
                        }
                    }.getOrNull()
                if (!resolved.isNullOrEmpty()) return resolved
            }
            throw UnknownHostException("Unable to resolve host \"$hostname\"")
        }

        private fun isSafePublicAddress(addr: InetAddress): Boolean {
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress || addr.isMulticastAddress
            ) {
                return false
            }
            val hostAddr = addr.hostAddress.orEmpty()
            return if (hostAddr.contains('.')) isPublicIpv4(hostAddr) else true
        }

        private fun isPublicIpv4(ip: String): Boolean {
            val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
            if (parts.size != 4) return false
            val (a, b, _, _) = parts
            if (a == 10 || a == 127 || a == 0) return false
            if (a == 100 && b in 64..127) return false // CGNAT 100.64.0.0/10
            if (a == 169 && b == 254) return false
            if (a == 192 && b == 168) return false
            if (a == 172 && b in 16..31) return false
            return true
        }
    }
}
