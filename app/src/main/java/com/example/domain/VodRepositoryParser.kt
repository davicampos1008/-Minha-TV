package com.example.domain

import com.example.data.model.SecurityLevel
import com.example.data.model.SecurityReport
import java.net.URI
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

enum class VodMediaType(val label: String) {
    MOVIE("Filme"),
    SERIES("Série"),
    OTHER("VOD"),
}

enum class VodLinkKind(val label: String) {
    DIRECT_STREAM("Stream direto"),
    EXTERNAL_LINK("Link externo / catálogo"),
}

data class ParsedVodItem(
    val title: String,
    val rawTitle: String,
    val url: String,
    val posterUrl: String,
    val category: String,
    val synopsis: String,
    val mediaType: VodMediaType,
    val linkKind: VodLinkKind,
    val year: String,
    val quality: String,
    val seasonEpisode: String,
    val fileSize: String,
    val userAgent: String = "",
    val referrer: String = "",
    val securityReport: SecurityReport,
)

data class VodParseResult(
    val items: List<ParsedVodItem>,
    val detectedFormat: String,
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null,
) {
    val isValid: Boolean get() = errorMessage == null && items.isNotEmpty()
}

object VodRepositoryParser {

    private val videoExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "m3u8", "mpd", "ts", "flv", "m4v", "mpg", "mpeg", "wmv"
    )
    private val yearRegex = Regex("""\b(19\d{2}|20[0-3]\d)\b""")
    private val seasonEpisodeRegex = Regex("""\b[Ss](\d{1,2})[Ee](\d{1,3})\b|\b(\d{1,2})x(\d{1,2})\b""")
    private val seasonOnlyRegex = Regex("""\b(?:S|Season|Temporada)\s*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val qualityRegex = Regex(
        """\b(2160p|4K|UHD|1080p|720p|480p|WEB-DL|WEBRip|BluRay|BDRip|HDRip|HDTV|REMUX|x265|HEVC|x264|H\.?264|H\.?265|DUAL|DUBLADO|LEGENDADO)\b""",
        RegexOption.IGNORE_CASE
    )
    private val sizeRegex = Regex("""\b(\d+(?:[.,]\d+)?\s*(?:GB|MB|TB|GiB|MiB))\b""", RegexOption.IGNORE_CASE)
    private val anchorRegex = Regex(
        """<a\b[^>]*href\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s>]+))[^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val imgSrcRegex = Regex(
        """<img\b[^>]*(?:data-src|data-original|src)\s*=\s*(?:"([^"]+)"|'([^']+)')""",
        RegexOption.IGNORE_CASE
    )
    private val magnetInTextRegex = Regex("""magnet:\?xt=urn:btih:[A-Za-z0-9]{32,64}[^\s"'<>]*""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("""<[^>]+>""")

    fun parse(rawContent: String, baseUrl: String? = null): VodParseResult {
        val cleaned = rawContent.removePrefix("\uFEFF").trim()
        if (cleaned.isBlank()) {
            return VodParseResult(emptyList(), "Vazio", errorMessage = "O conteúdo da fonte VOD está vazio.")
        }

        val head = cleaned.take(1024).lowercase()

        // 0. HLS master/media playlist (.m3u8 direct video stream, NOT an IPTV/VOD catalog)
        if ((head.contains("#ext-x-stream-inf") || head.contains("#ext-x-targetduration")) && !baseUrl.isNullOrBlank()) {
            val rawTitle = inferNameFromUrl(baseUrl)
            val meta = extractMetadata(rawTitle, "", baseUrl)
            val item =
                ParsedVodItem(
                    title = meta.cleanTitle,
                    rawTitle = rawTitle,
                    url = baseUrl,
                    posterUrl = "",
                    category = if (meta.mediaType == VodMediaType.SERIES) "Séries" else "Filmes",
                    synopsis = "",
                    mediaType = if (meta.mediaType == VodMediaType.OTHER) VodMediaType.MOVIE else meta.mediaType,
                    linkKind = VodLinkKind.DIRECT_STREAM,
                    year = meta.year,
                    quality = meta.quality.ifBlank { "HLS • HD" },
                    seasonEpisode = meta.seasonEpisode,
                    fileSize = "",
                    securityReport = analyzeVodUrlSecurity(baseUrl),
                )
            return VodParseResult(listOf(item), "Stream HLS Direto")
        }

        // 1. M3U / M3U8 playlist
        if (head.startsWith("#extm3u") || head.contains("#extinf:")) {
            val m3u = M3uParser.parse(cleaned)
            if (m3u.isValid) {
                val items = m3u.channels.map { ch ->
                    val meta = extractMetadata(ch.name, ch.groupTitle, ch.url)
                    ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = ch.name,
                        url = ch.url,
                        posterUrl = ch.logoUrl,
                        category = ch.groupTitle.ifBlank { meta.mediaType.label },
                        synopsis = "",
                        mediaType = meta.mediaType,
                        linkKind = classifyLinkKind(ch.url),
                        year = meta.year,
                        quality = meta.quality,
                        seasonEpisode = meta.seasonEpisode,
                        fileSize = "",
                        userAgent = ch.userAgent,
                        referrer = ch.referrer,
                        securityReport = ch.securityReport,
                    )
                }
                return VodParseResult(items, "M3U VOD", m3u.warnings)
            }
        }

        // 2. JSON catalog
        if (head.startsWith("{") || head.startsWith("[")) {
            val jsonResult = parseJsonCatalog(cleaned, baseUrl)
            if (jsonResult.items.isNotEmpty() || jsonResult.errorMessage != null) {
                return jsonResult
            }
        }

        // 3. RSS / Atom XML feed
        if (head.contains("<rss") || head.contains("<feed") || head.contains("<channel>") || head.startsWith("<?xml")) {
            val xmlResult = parseRssOrAtom(cleaned, baseUrl)
            if (xmlResult.items.isNotEmpty()) {
                return xmlResult
            }
        }

        // 4. HTML catalog / directory index / page links
        if (head.contains("<html") || head.contains("<!doctype") || head.contains("<a ")) {
            val htmlResult = parseHtmlCatalog(cleaned, baseUrl)
            if (htmlResult.items.isNotEmpty() || htmlResult.errorMessage != null) {
                return htmlResult
            }
        }

        // 5. Fallback: plain list of URLs (one per line)
        val plainUrls = cleaned.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) || it.startsWith("magnet:", true) }
            .distinct()
            .toList()
        if (plainUrls.isNotEmpty()) {
            val items = plainUrls.map { url ->
                val rawTitle = inferNameFromUrl(url)
                val meta = extractMetadata(rawTitle, "", url)
                ParsedVodItem(
                    title = meta.cleanTitle,
                    rawTitle = rawTitle,
                    url = url,
                    posterUrl = "",
                    category = meta.mediaType.label,
                    synopsis = "",
                    mediaType = meta.mediaType,
                    linkKind = classifyLinkKind(url),
                    year = meta.year,
                    quality = meta.quality,
                    seasonEpisode = meta.seasonEpisode,
                    fileSize = "",
                    securityReport = analyzeVodUrlSecurity(url),
                )
            }
            return VodParseResult(items, "Lista de links")
        }

        return VodParseResult(
            items = emptyList(),
            detectedFormat = "Desconhecido",
            errorMessage = "Não foi possível identificar filmes, séries ou links VOD neste conteúdo. Formatos aceitos: RSS/Atom, JSON, M3U ou página HTML com links.",
        )
    }

    private fun parseRssOrAtom(xml: String, baseUrl: String?): VodParseResult {
        val items = mutableListOf<ParsedVodItem>()
        val warnings = mutableListOf<String>()
        runCatching {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(xml.reader())

            var inItem = false
            var tag = ""
            var title = ""
            var link = ""
            var guid = ""
            var enclosureUrl = ""
            var magnetUrl = ""
            var infoHash = ""
            var imdbId = ""
            var thumbUrl = ""
            var description = ""
            var category = ""
            var sizeStr = ""

            fun flushItem() {
                val rawName = decodeHtmlEntities(title).trim()
                val magnetFromText =
                    magnetUrl.ifBlank {
                        magnetInTextRegex.find(description)?.value
                            ?: magnetInTextRegex.find(guid)?.value
                            ?: magnetInTextRegex.find(link)?.value
                            ?: if (infoHash.isNotBlank()) TrackerCatalogResolver.buildMagnetFromHash(infoHash, rawName) else ""
                    }
                val chosenUrl =
                    when {
                        enclosureUrl.isNotBlank() && classifyLinkKind(enclosureUrl) == VodLinkKind.DIRECT_STREAM ->
                            resolveUrl(enclosureUrl, baseUrl)
                        magnetFromText.isNotBlank() -> decodeHtmlEntities(magnetFromText).trim()
                        enclosureUrl.isNotBlank() -> resolveUrl(enclosureUrl, baseUrl)
                        else -> resolveUrl(link, baseUrl)
                    }
                if (chosenUrl.isNotBlank() && rawName.isNotBlank()) {
                    val cleanDesc = decodeHtmlEntities(description.replace(htmlTagRegex, " ")).replace(Regex("\\s+"), " ").trim()
                    val imdbTag =
                        imdbId.trim().takeIf { it.isNotBlank() }?.let { raw ->
                            val normalized = if (raw.startsWith("tt", true)) raw else "tt${raw.padStart(7, '0')}"
                            "IMDb $normalized"
                        }.orEmpty()
                    val fullSynopsis = listOf(cleanDesc.take(440), imdbTag).filter { it.isNotBlank() }.joinToString(" • ")
                    val combinedText = "$rawName $cleanDesc"
                    val meta = extractMetadata(rawName, category, chosenUrl)
                    val detectedSize = sizeStr.ifBlank { sizeRegex.find(combinedText)?.groupValues?.getOrNull(1).orEmpty() }
                    items += ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = if (imdbTag.isNotBlank()) "$rawName [$imdbTag]" else rawName,
                        url = chosenUrl,
                        posterUrl = resolveUrl(thumbUrl, baseUrl),
                        category = category.ifBlank { meta.mediaType.label },
                        synopsis = fullSynopsis.take(500),
                        mediaType = meta.mediaType,
                        linkKind = classifyLinkKind(chosenUrl),
                        year = meta.year,
                        quality = meta.quality,
                        seasonEpisode = meta.seasonEpisode,
                        fileSize = detectedSize,
                        securityReport = analyzeVodUrlSecurity(chosenUrl),
                    )
                }
            }

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.orEmpty().lowercase()
                        if (tag == "item" || tag == "entry") {
                            inItem = true
                            title = ""
                            link = ""
                            guid = ""
                            enclosureUrl = ""
                            magnetUrl = ""
                            infoHash = ""
                            imdbId = ""
                            thumbUrl = ""
                            description = ""
                            category = ""
                            sizeStr = ""
                        } else if (inItem) {
                            when (tag) {
                                "enclosure", "media:content" -> {
                                    val u = parser.getAttributeValue(null, "url").orEmpty()
                                    val type = parser.getAttributeValue(null, "type").orEmpty().lowercase()
                                    val len = parser.getAttributeValue(null, "length")?.toLongOrNull()
                                    if (u.isNotBlank() && (enclosureUrl.isBlank() || type.startsWith("video/"))) {
                                        enclosureUrl = u
                                    }
                                    if (len != null && len > 0L && sizeStr.isBlank()) {
                                        sizeStr = formatBytes(len)
                                    }
                                }
                                "media:thumbnail", "itunes:image" -> {
                                    val u = parser.getAttributeValue(null, "url").orEmpty()
                                        .ifBlank { parser.getAttributeValue(null, "href").orEmpty() }
                                    if (u.isNotBlank()) thumbUrl = u
                                }
                                "link" -> {
                                    val href = parser.getAttributeValue(null, "href").orEmpty()
                                    if (href.isNotBlank() && link.isBlank()) link = href
                                }
                                "torznab:attr", "newznab:attr" -> {
                                    val attrName = parser.getAttributeValue(null, "name").orEmpty().lowercase(Locale.ROOT)
                                    val attrVal = parser.getAttributeValue(null, "value").orEmpty().trim()
                                    if (attrVal.isNotBlank()) {
                                        when (attrName) {
                                            "magneturl" -> if (magnetUrl.isBlank()) magnetUrl = attrVal
                                            "infohash" -> if (infoHash.isBlank()) infoHash = attrVal
                                            "imdb", "imdbid" -> if (imdbId.isBlank()) imdbId = attrVal
                                            "coverurl", "poster" -> if (thumbUrl.isBlank()) thumbUrl = attrVal
                                            "size" -> {
                                                val b = attrVal.toLongOrNull()
                                                if (b != null && b > 0L && sizeStr.isBlank()) sizeStr = formatBytes(b)
                                            }
                                            "category" -> {
                                                if (category.isBlank()) {
                                                    category = mapTorznabCategoryCode(attrVal)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inItem) {
                            val text = parser.text.orEmpty()
                            when (tag) {
                                "title" -> title += text
                                "link" -> if (text.isNotBlank()) link += text.trim()
                                "guid" -> if (text.isNotBlank()) guid += text.trim()
                                "torrent:magneturi", "magneturi" -> if (text.isNotBlank()) magnetUrl += text.trim()
                                "torrent:infohash", "infohash" -> if (text.isNotBlank()) infoHash += text.trim()
                                "torrent:contentlength", "size" -> {
                                    val b = text.trim().toLongOrNull()
                                    if (b != null && b > 0L && sizeStr.isBlank()) sizeStr = formatBytes(b)
                                }
                                "description", "summary", "content", "content:encoded" -> description += text
                                "category" -> if (text.isNotBlank() && category.isBlank()) category = text.trim()
                            }
                            if (thumbUrl.isBlank() && text.contains("<img", ignoreCase = true)) {
                                imgSrcRegex.find(text)?.let { m ->
                                    thumbUrl = m.groupValues[1].ifBlank { m.groupValues[2] }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val endTag = parser.name.orEmpty().lowercase()
                        if (inItem && (endTag == "item" || endTag == "entry")) {
                            flushItem()
                            inItem = false
                        }
                        tag = ""
                    }
                }
                event = parser.next()
            }
        }.onFailure { err ->
            warnings += "Aviso ao ler XML/RSS: ${err.message.orEmpty()}"
        }
        return VodParseResult(items, "Feed RSS / Torznab", warnings)
    }

    private fun mapTorznabCategoryCode(code: String): String {
        val numeric = code.trim().toIntOrNull() ?: return code.trim()
        return when (numeric / 1000) {
            2 -> "Filmes"
            5 -> "Séries"
            else -> ""
        }
    }

    private fun parseJsonCatalog(rawJson: String, baseUrl: String?): VodParseResult {
        val items = mutableListOf<ParsedVodItem>()
        val warnings = mutableListOf<String>()
        runCatching {
            val tokener = JSONTokener(rawJson).nextValue()
            // Internet Archive advancedsearch.php JSON format: { "response": { "docs": [ ... ] } }
            val archiveDocs =
                if (tokener is JSONObject) {
                    tokener.optJSONObject("response")?.optJSONArray("docs")
                } else {
                    null
                }
            if (archiveDocs != null && archiveDocs.length() > 0) {
                for (i in 0 until archiveDocs.length()) {
                    val doc = archiveDocs.optJSONObject(i) ?: continue
                    val identifier = doc.optString("identifier").trim()
                    if (identifier.isBlank()) continue
                    val rawTitle = doc.optString("title").trim().ifBlank { identifier }
                    val year = doc.optString("year").trim()
                    val desc = doc.optString("description").trim()
                    val streamUrl = "https://archive.org/download/$identifier/$identifier.mp4"
                    val posterUrl = "https://archive.org/services/img/$identifier"
                    val meta = extractMetadata(rawTitle, "Filme", streamUrl)
                    items += ParsedVodItem(
                        title = meta.cleanTitle,
                        rawTitle = rawTitle,
                        url = streamUrl,
                        posterUrl = posterUrl,
                        category = "Clássicos • Domínio Público",
                        synopsis = desc.take(500),
                        mediaType = if (meta.seasonEpisode.isNotBlank()) VodMediaType.SERIES else VodMediaType.MOVIE,
                        linkKind = VodLinkKind.DIRECT_STREAM,
                        year = year.ifBlank { meta.year },
                        quality = meta.quality.ifBlank { "HD" },
                        seasonEpisode = meta.seasonEpisode,
                        fileSize = "",
                        securityReport = analyzeVodUrlSecurity(streamUrl),
                    )
                }
                if (items.isNotEmpty()) {
                    return VodParseResult(items, "Catálogo Internet Archive", warnings)
                }
            }

            // Dedicated Tracker JSON APIs (YTS, EZTV, Knaben, Beyond-HD, ApiBay/TPB, FileList, UNIT3D)
            if (tokener is JSONObject) {
                if (tokener.optJSONObject("data")?.optJSONArray("movies") != null) {
                    val ytsItems = TrackerCatalogResolver.parseYtsMoviesJson(rawJson)
                    if (ytsItems.isNotEmpty()) return VodParseResult(ytsItems, "Tracker YTS JSON", warnings)
                }
                if (tokener.optJSONArray("torrents") != null) {
                    val eztvItems = TrackerCatalogResolver.parseEztvJson(rawJson)
                    if (eztvItems.isNotEmpty()) return VodParseResult(eztvItems, "Tracker EZTV JSON", warnings)
                }
                if (tokener.optJSONArray("hits") != null) {
                    val knabenItems = TrackerCatalogResolver.parseKnabenJson(rawJson, "Tracker", onlyMovies = null)
                    if (knabenItems.isNotEmpty()) return VodParseResult(knabenItems, "Catálogo Tracker JSON", warnings)
                }
                if (tokener.optJSONArray("results") != null &&
                    tokener.optJSONArray("results")?.optJSONObject(0)?.has("info_hash") == true
                ) {
                    val bhdItems = TrackerCatalogResolver.parseBeyondHdJson(rawJson)
                    if (bhdItems.isNotEmpty()) return VodParseResult(bhdItems, "Tracker Privado JSON", warnings)
                }
            } else if (tokener is JSONArray && tokener.length() > 0) {
                val firstObj = tokener.optJSONObject(0)
                if (firstObj != null && firstObj.has("info_hash")) {
                    val tpbItems = TrackerCatalogResolver.parseApiBayJson(rawJson, VodMediaType.OTHER)
                    if (tpbItems.isNotEmpty()) return VodParseResult(tpbItems, "Tracker TPB JSON", warnings)
                }
                if (firstObj != null && firstObj.has("download_link")) {
                    val flItems = TrackerCatalogResolver.parseFileListJson(rawJson)
                    if (flItems.isNotEmpty()) return VodParseResult(flItems, "Tracker Privado JSON", warnings)
                }
            }

            val array: JSONArray? = when (tokener) {
                is JSONArray -> tokener
                is JSONObject -> {
                    listOf("items", "streams", "metas", "movies", "series", "results", "data", "vod", "channels", "entries")
                        .firstNotNullOfOrNull { key -> tokener.optJSONArray(key) }
                }
                else -> null
            }

            if (array == null) {
                return VodParseResult(emptyList(), "JSON", errorMessage = "JSON não contém lista de itens VOD reconhecida.")
            }

            for (i in 0 until array.length()) {
                val rawObj = array.optJSONObject(i) ?: continue
                // Support UNIT3D private tracker JSON structure: { "attributes": { "name": ..., "download_link": ..., "info_hash": ... } }
                val obj = rawObj.optJSONObject("attributes") ?: rawObj
                val rawTitle = listOf("title", "name", "releaseName", "filename")
                    .firstNotNullOfOrNull { k -> obj.optString(k).takeIf { it.isNotBlank() } }
                    ?: continue

                val explicitHash = obj.optString("info_hash").ifBlank { obj.optString("hash") }.trim()
                val url = listOf("url", "streamUrl", "stream_url", "videoUrl", "download_link", "download_url", "magnet_url", "link", "href", "magnet")
                    .firstNotNullOfOrNull { k -> obj.optString(k).takeIf { it.isNotBlank() } }
                    ?.let { resolveUrl(it, baseUrl) }
                    ?: if (explicitHash.length >= 32) TrackerCatalogResolver.buildMagnetFromHash(explicitHash, rawTitle) else null
                    ?: continue

                val poster = listOf("poster", "posterUrl", "cover", "image", "thumbnail", "logo", "background")
                    .firstNotNullOfOrNull { k -> obj.optString(k).takeIf { it.isNotBlank() } }
                    ?.let { resolveUrl(it, baseUrl) }
                    .orEmpty()

                val category = listOf("category", "genre", "group", "groupTitle", "type")
                    .firstNotNullOfOrNull { k -> obj.optString(k).takeIf { it.isNotBlank() } }
                    .orEmpty()

                val synopsis = listOf("overview", "description", "synopsis", "plot")
                    .firstNotNullOfOrNull { k -> obj.optString(k).takeIf { it.isNotBlank() } }
                    .orEmpty()

                val explicitSize = obj.optString("size").ifBlank { obj.optString("fileSize") }
                val meta = extractMetadata(rawTitle, category, url)
                val year = obj.optString("year").ifBlank { meta.year }
                val quality = obj.optString("quality").ifBlank { meta.quality }

                items += ParsedVodItem(
                    title = meta.cleanTitle,
                    rawTitle = rawTitle,
                    url = url,
                    posterUrl = poster,
                    category = category.ifBlank { meta.mediaType.label },
                    synopsis = synopsis.take(500),
                    mediaType = meta.mediaType,
                    linkKind = classifyLinkKind(url),
                    year = year,
                    quality = quality,
                    seasonEpisode = meta.seasonEpisode,
                    fileSize = explicitSize,
                    userAgent = obj.optString("userAgent"),
                    referrer = obj.optString("referrer"),
                    securityReport = analyzeVodUrlSecurity(url),
                )
            }
        }.onFailure { err ->
            warnings += "Erro ao ler JSON: ${err.message.orEmpty()}"
        }

        return VodParseResult(items, "Catálogo JSON", warnings)
    }

    private fun parseHtmlCatalog(html: String, baseUrl: String?): VodParseResult {
        val lower = html.lowercase()
        val hasLoginForm = lower.contains("<input") &&
            lower.contains("type=\"password\"") ||
            lower.contains("type='password'")
        val hasBotGate = lower.contains("cf-browser-verification") ||
            lower.contains("just a moment...") ||
            lower.contains("attention required! | cloudflare")

        val items = mutableListOf<ParsedVodItem>()
        val seenUrls = HashSet<String>()

        anchorRegex.findAll(html).forEach { match ->
            val rawHref = decodeHtmlEntities(
                match.groupValues[1].ifBlank {
                    match.groupValues[2].ifBlank { match.groupValues[3] }
                }
            ).trim()

            if (rawHref.isBlank() ||
                rawHref.startsWith("#") ||
                rawHref.startsWith("javascript:", true) ||
                rawHref.startsWith("mailto:", true) ||
                rawHref.startsWith("?")
            ) {
                return@forEach
            }

            val innerHtml = match.groupValues[4]
            val innerText = decodeHtmlEntities(innerHtml.replace(htmlTagRegex, " "))
                .replace(Regex("\\s+"), " ")
                .trim()

            val resolvedUrl = resolveUrl(rawHref, baseUrl)
            if (!resolvedUrl.contains("://") && !resolvedUrl.startsWith("magnet:", true)) return@forEach

            val ext = extractExtension(resolvedUrl)
            if (ext in setOf("css", "js", "png", "jpg", "jpeg", "gif", "webp", "svg", "ico", "woff", "woff2", "ttf", "map")) {
                return@forEach
            }

            val urlLower = resolvedUrl.lowercase()
            val isDirect = ext in videoExtensions || resolvedUrl.contains("m3u8", true)
            val isLikelyVodLink =
                isDirect ||
                    urlLower.startsWith("magnet:") ||
                    ext == "torrent" ||
                    urlLower.contains("/movie") ||
                    urlLower.contains("/film") ||
                    urlLower.contains("/serie") ||
                    urlLower.contains("/series") ||
                    urlLower.contains("/tv/") ||
                    urlLower.contains("/vod") ||
                    urlLower.contains("/torrent/") ||
                    urlLower.contains("/details") ||
                    urlLower.contains("/watch") ||
                    seasonEpisodeRegex.containsMatchIn(innerText) ||
                    yearRegex.containsMatchIn(innerText)

            if (!isLikelyVodLink) return@forEach
            if (innerText.equals("Parent Directory", true) || innerText.equals("../")) return@forEach
            if (!seenUrls.add(resolvedUrl)) return@forEach

            val poster = imgSrcRegex.find(innerHtml)?.let { m ->
                resolveUrl(m.groupValues[1].ifBlank { m.groupValues[2] }, baseUrl)
            }.orEmpty()

            val rawName = innerText.ifBlank { inferNameFromUrl(resolvedUrl) }
            if (rawName.length < 2) return@forEach
            if (isNavigationNoise(rawName)) return@forEach

            val meta = extractMetadata(rawName, "", resolvedUrl)
            val detectedSize = sizeRegex.find(rawName)?.groupValues?.getOrNull(1).orEmpty()

            items += ParsedVodItem(
                title = meta.cleanTitle,
                rawTitle = rawName,
                url = resolvedUrl,
                posterUrl = poster,
                category = meta.mediaType.label,
                synopsis = "",
                mediaType = meta.mediaType,
                linkKind = classifyLinkKind(resolvedUrl),
                year = meta.year,
                quality = meta.quality,
                seasonEpisode = meta.seasonEpisode,
                fileSize = detectedSize,
                securityReport = analyzeVodUrlSecurity(resolvedUrl),
            )
        }

        if (items.isEmpty()) {
            val message = when {
                hasBotGate -> "O site retornou verificação anti-bot (Cloudflare) e bloqueou a leitura automática. Use um feed RSS/JSON autorizado ou cole o HTML da página em 'Colar conteúdo'."
                hasLoginForm -> "Esta página exige login (formulário de senha). Para repositórios privados, use o link de feed RSS/JSON com sua chave ou cole o código HTML da página após abrir no navegador."
                else -> "Nenhum link de filme, série ou mídia VOD foi encontrado nesta página HTML."
            }
            return VodParseResult(emptyList(), "HTML", errorMessage = message)
        }

        return VodParseResult(items, "Catálogo / Índice HTML")
    }

    fun analyzeVodUrlSecurity(rawUrl: String): SecurityReport {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            return SecurityReport(
                level = SecurityLevel.WARNING,
                score = 72,
                reasons = listOf("Link magnet não reproduz diretamente no player — requer cliente externo compatível."),
                summary = "Link externo (magnet)",
            )
        }
        return LinkSecurityAnalyzer.analyzeUrl(trimmed)
    }

    fun classifyLinkKind(url: String): VodLinkKind {
        val lower = url.trim().lowercase()
        if (lower.startsWith("magnet:")) return VodLinkKind.EXTERNAL_LINK
        val ext = extractExtension(lower)
        if (ext in videoExtensions || lower.contains(".m3u8") || lower.contains(".mpd") || lower.contains("/movie/") || lower.contains("/series/")) {
            return VodLinkKind.DIRECT_STREAM
        }
        return VodLinkKind.EXTERNAL_LINK
    }

    fun isM3uChannelVod(name: String, groupTitle: String, url: String): Boolean {
        val ext = extractExtension(url)
        if (ext in setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "mpg", "mpeg", "wmv")) return true
        val urlLower = url.lowercase()
        // Never treat live IPTV streams (.m3u8 / .ts from live TV channels like Zee Cinema / iptv-org) as VOD!
        if (urlLower.contains("/movie/") || urlLower.contains("/series/") || urlLower.contains("/vod/")) return true
        if (ext == "m3u8" || ext == "ts") return false
        return seasonEpisodeRegex.containsMatchIn(name)
    }

    data class ExtractedMetadata(
        val cleanTitle: String,
        val mediaType: VodMediaType,
        val year: String,
        val quality: String,
        val seasonEpisode: String,
    )

    fun extractMetadata(rawTitle: String, groupOrCategory: String, url: String): ExtractedMetadata {
        val combined = "$rawTitle $groupOrCategory $url"
        val seMatch = seasonEpisodeRegex.find(rawTitle) ?: seasonEpisodeRegex.find(url)
        val seasonEpisode = when {
            seMatch != null && seMatch.groupValues[1].isNotBlank() ->
                "S${seMatch.groupValues[1].padStart(2, '0')}E${seMatch.groupValues[2].padStart(2, '0')}"
            seMatch != null && seMatch.groupValues[3].isNotBlank() ->
                "S${seMatch.groupValues[3].padStart(2, '0')}E${seMatch.groupValues[4].padStart(2, '0')}"
            else -> {
                val sOnly = seasonOnlyRegex.find(rawTitle)
                if (sOnly != null) "T${sOnly.groupValues[1].padStart(2, '0')}" else ""
            }
        }

        val qualities = qualityRegex.findAll(combined)
            .map { it.groupValues[1].uppercase(Locale.US) }
            .distinct()
            .take(3)
            .joinToString(" • ")

        val year = yearRegex.find(rawTitle)?.groupValues?.getOrNull(1).orEmpty()

        val catLower = groupOrCategory.lowercase()
        val urlLower = url.lowercase()
        val mediaType = when {
            seasonEpisode.isNotBlank() ||
                catLower.contains("série") || catLower.contains("serie") || catLower.contains("tv") ||
                catLower.contains("episod") || catLower.contains("anime") || catLower.contains("novela") ||
                urlLower.contains("/series/") -> VodMediaType.SERIES

            catLower.contains("filme") || catLower.contains("movie") || catLower.contains("cinema") ||
                catLower.contains("lançamento") || urlLower.contains("/movie/") ||
                year.isNotBlank() || qualities.isNotBlank() ||
                extractExtension(url) in setOf("mp4", "mkv", "avi", "mov", "webm") -> VodMediaType.MOVIE

            else -> VodMediaType.OTHER
        }

        val clean = rawTitle
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { inferNameFromUrl(url) }

        return ExtractedMetadata(
            cleanTitle = clean,
            mediaType = mediaType,
            year = year,
            quality = qualities,
            seasonEpisode = seasonEpisode,
        )
    }

    private fun extractExtension(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val lastSeg = path.substringAfterLast('/', "")
        return if ('.' in lastSeg) lastSeg.substringAfterLast('.').lowercase() else ""
    }

    private fun inferNameFromUrl(url: String): String {
        if (url.startsWith("magnet:", true)) {
            val dn = Regex("""[?&]dn=([^&]+)""").find(url)?.groupValues?.getOrNull(1)
            if (!dn.isNullOrBlank()) {
                return runCatching { java.net.URLDecoder.decode(dn, "UTF-8") }.getOrDefault(dn)
            }
            return "Link Magnet"
        }
        return url.substringBefore('?').substringBefore('#').substringAfterLast('/').trim().ifBlank { "Título VOD" }
    }

    private fun resolveUrl(raw: String, baseUrl: String?): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.contains("://") || trimmed.startsWith("magnet:", true)) return trimmed
        if (baseUrl.isNullOrBlank()) return trimmed
        return runCatching {
            URI(baseUrl).resolve(trimmed).toString()
        }.getOrDefault(trimmed)
    }

    private fun isNavigationNoise(label: String): Boolean {
        val l = label.lowercase().trim()
        return l in setOf("login", "entrar", "register", "registrar", "home", "início", "inicio", "contato", "contact", "faq", "help", "ajuda", "logout", "sair")
    }

    private fun decodeHtmlEntities(input: String): String =
        input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")

    private fun formatBytes(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.0f MB", mb)
    }

    data class VodBatchExtraction(
        val isRawDocument: Boolean = false,
        val inlineExtinfText: String = "",
        val directMediaUrls: List<String> = emptyList(),
        val remoteFeedUrls: List<String> = emptyList(),
        val stremioAddonUrls: List<String> = emptyList(),
        val serviceHintUrls: List<String> = emptyList(),
    ) {
        val totalActionableLinks: Int
            get() =
                directMediaUrls.size +
                    remoteFeedUrls.size +
                    stremioAddonUrls.size +
                    (if (inlineExtinfText.isNotBlank()) 1 else 0) +
                    (if (isRawDocument) 1 else 0)
    }

    private val directFileExtensions =
        setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "mpg", "mpeg", "wmv", "flv", "mpd")

    private val debridOrMetaPortalHosts =
        setOf(
            "real-debrid.com",
            "alldebrid.com",
            "premiumize.me",
            "debrid-link.com",
            "themoviedb.org",
        )

    private val knownStremioBaseHosts =
        setOf(
            "v3-cinemeta.strem.io",
            "opensubtitles-v3.strem.io",
            "cinemeta-live.strem.io",
        )

    private fun isKnownServiceHintHomepage(url: String): Boolean {
        return runCatching {
            val uri = URI(url)
            val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return false
            if (host in debridOrMetaPortalHosts) return true
            // Public & private trackers are ALWAYS actionable VOD catalog URLs now!
            if (TrackerCatalogResolver.isKnownTrackerUrl(url)) return false
            false
        }.getOrDefault(false)
    }

    /**
     * Parses arbitrary pasted VOD text or `.txt`/`.m3u` files containing one or many VOD links
     * (even glued together without line breaks), separating:
     * - raw JSON/XML/HTML catalogs
     * - inline `#EXTINF` movie/series entries
     * - direct playable video/magnet links (streamed on demand, never downloaded in full)
     * - Stremio addon manifests (`manifest.json` or known Stremio addon roots)
     * - remote M3U/JSON/RSS/HTML/GitHub/Gist/Archive VOD feed URLs to fetch and parse
     * - informational service portals (Debrid / TMDB / root index homepages).
     */
    fun extractBatchInput(rawText: String): VodBatchExtraction {
        val cleaned = rawText.removePrefix("\uFEFF").trim()
        if (cleaned.isBlank()) return VodBatchExtraction()

        val head = cleaned.take(1024).lowercase()
        if (head.startsWith("{") ||
            head.startsWith("[") ||
            head.contains("<rss") ||
            head.contains("<feed") ||
            head.startsWith("<?xml") ||
            head.contains("<html") ||
            head.contains("<!doctype") ||
            head.contains("<a ")
        ) {
            return VodBatchExtraction(isRawDocument = true)
        }

        // Normalize glued #EXTINF directives while preserving tvg-logo="https://..." inside #EXTINF lines
        val rawLines =
            cleaned
                .replace("\r\n", "\n")
                .replace(Regex("(?<!\n)#EXTINF:"), "\n#EXTINF:")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }

        val lines =
            rawLines.flatMap { line ->
                if (line.startsWith("#")) {
                    listOf(line)
                } else {
                    line
                        .replace(Regex("(https?://)"), "\n$1")
                        .replace(Regex("(magnet:\\?)"), "\n$1")
                        .lines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                }
            }

        val inlineExtinfLines = mutableListOf<String>()
        val consumedUrls = mutableSetOf<String>()
        var pendingExtinf: String? = null

        val urlRegex = Regex("""(?:https?://|magnet:\?)[^\s"'<>]+""")

        fun extractCleanedUrls(line: String): List<String> {
            val out = mutableListOf<String>()
            urlRegex.findAll(line).forEach { m ->
                val chunk = m.value
                val parts =
                    chunk.split(Regex("(?=https?://|magnet:\\?)"))
                        .filter { it.startsWith("http", ignoreCase = true) || it.startsWith("magnet:", ignoreCase = true) }
                parts.forEach { part ->
                    val finalUrl =
                        if (part.startsWith("magnet:", ignoreCase = true)) {
                            part.trim().trimEnd(',', ';', ')', ']', '}')
                        } else {
                            MultiLinkExtractor.normalizeGithubAndCleanUrl(part)
                        }
                    if (finalUrl.length > 8) out += finalUrl
                }
            }
            return out
        }

        for (line in lines) {
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                pendingExtinf = line
            } else if (pendingExtinf != null && !line.startsWith("#")) {
                val firstUrl = extractCleanedUrls(line).firstOrNull()
                if (firstUrl != null) {
                    inlineExtinfLines += pendingExtinf
                    inlineExtinfLines += firstUrl
                    consumedUrls += firstUrl
                }
                pendingExtinf = null
            }
        }

        val directUrls = linkedSetOf<String>()
        val feedUrls = linkedSetOf<String>()
        val addonUrls = linkedSetOf<String>()
        val serviceHintUrls = linkedSetOf<String>()

        for (line in lines) {
            if (line.startsWith("#")) continue
            for (u in extractCleanedUrls(line)) {
                if (u in consumedUrls) continue
                val lower = u.lowercase()
                val pathPart = lower.substringBefore('?').substringBefore('#')
                val ext = extractExtension(lower)
                val host = runCatching { URI(u).host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty() }.getOrDefault("")
                when {
                    lower.startsWith("magnet:") -> directUrls += u
                    pathPart.endsWith("/manifest.json") || pathPart.endsWith("manifest.json") -> addonUrls += u
                    host in knownStremioBaseHosts -> addonUrls += StremioOnlineResolver.normalizeManifestUrl(u)
                    ext in directFileExtensions -> directUrls += u
                    ext == "m3u8" && !lower.contains("playlist") && !lower.contains("iptv") &&
                        (lower.contains("/movie/") || lower.contains("/vod/") || lower.contains("/series/") ||
                            lower.contains("master.m3u8") || lower.contains("index.m3u8")) -> directUrls += u
                    isKnownServiceHintHomepage(u) -> serviceHintUrls += u
                    else -> feedUrls += u
                }
            }
        }

        val inlineText =
            if (inlineExtinfLines.isNotEmpty()) "#EXTM3U\n" + inlineExtinfLines.joinToString("\n")
            else ""

        return VodBatchExtraction(
            isRawDocument = false,
            inlineExtinfText = inlineText,
            directMediaUrls = directUrls.toList(),
            remoteFeedUrls = feedUrls.toList(),
            stremioAddonUrls = addonUrls.toList(),
            serviceHintUrls = serviceHintUrls.toList(),
        )
    }

    fun buildDirectVodItem(url: String): ParsedVodItem {
        val rawTitle = inferNameFromUrl(url)
        val meta = extractMetadata(rawTitle, "", url)
        val resolvedType = if (meta.mediaType == VodMediaType.OTHER) VodMediaType.MOVIE else meta.mediaType
        return ParsedVodItem(
            title = meta.cleanTitle,
            rawTitle = rawTitle,
            url = url,
            posterUrl = "",
            category = if (resolvedType == VodMediaType.SERIES) "Séries" else "Filmes",
            synopsis = "",
            mediaType = resolvedType,
            linkKind = classifyLinkKind(url),
            year = meta.year,
            quality = meta.quality.ifBlank { "HD" },
            seasonEpisode = meta.seasonEpisode,
            fileSize = "",
            securityReport = analyzeVodUrlSecurity(url),
        )
    }
}
