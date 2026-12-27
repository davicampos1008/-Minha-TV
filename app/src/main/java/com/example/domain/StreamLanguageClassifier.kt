package com.example.domain

enum class StreamLanguageCategory {
    PORTUGUESE,
    SUBTITLED,
    OTHER,
}

enum class LanguageFilterOption(
    val label: String,
    val shortLabel: String,
) {
    ALL("Todos os idiomas", "Todos"),
    PT_AND_SUBTITLED("Português + Legendados", "PT + LEG"),
    PORTUGUESE_ONLY("Somente Português", "Português"),
    SUBTITLED_ONLY("Somente Legendados", "Legendados"),
    OTHER_ONLY("Outros idiomas", "Outros"),
}

data class LanguageClassification(
    val isPortuguese: Boolean,
    val isSubtitled: Boolean,
    val primary: StreamLanguageCategory,
)

/**
 * Heuristic language & subtitle classifier for IPTV streams, channels, and VOD entries.
 * Distinguishes Portuguese (PT-BR / PT-PT / Dublado / Nacional), Subtitled (LEG / Sub / CC),
 * and Other languages so users can filter cleanly both on import and while browsing.
 */
object StreamLanguageClassifier {

    private val subtitledPatterns =
        listOf(
            Regex("""\bleg(?:endad[oa]s?)?\b""", RegexOption.IGNORE_CASE),
            Regex("""[\[\(\|\s\-_]leg[\]\)\|\s\-_]""", RegexOption.IGNORE_CASE),
            Regex("""\bsub(?:titled|s|pt|br|por)?\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(?:pt[-_ ]?br|pt[-_ ]?pt)\s*sub\b""", RegexOption.IGNORE_CASE),
            Regex("""\bdual\s*(?:audio|áudio)?\s*(?:leg|sub)\b""", RegexOption.IGNORE_CASE),
            Regex("""\bcc\b""", RegexOption.IGNORE_CASE),
        )

    private val portugueseTagPatterns =
        listOf(
            Regex("""tvg-language\s*=\s*"[^"]*\b(?:por|pt|pt-br|pt-pt|portuguese|portugu[eê]s)\b[^"]*"""", RegexOption.IGNORE_CASE),
            Regex("""tvg-country\s*=\s*"[^"]*\b(?:br|pt|ao|mz|cv)\b[^"]*"""", RegexOption.IGNORE_CASE),
            Regex("""\b(?:pt[-_ ]?br|pt[-_ ]?pt|portugu[eê]s|portuguese|brasil|brazil|dublad[oa]s?|dub|nacional)\b""", RegexOption.IGNORE_CASE),
            Regex("""[\[\(\|\s\-_](?:br|pt|por)[\]\)\|\s\-_]""", RegexOption.IGNORE_CASE),
            Regex("""^(?:br|pt)\s*[:\|\-•]""", RegexOption.IGNORE_CASE),
            Regex("""\.(?:br|pt)\b""", RegexOption.IGNORE_CASE),
        )

    private val portugueseChannelKeywords =
        listOf(
            "globo", "sbt", "record", "band", "bandnews", "bandsports", "redetv",
            "cultura", "tv brasil", "jovem pan", "cnn brasil", "espn brasil",
            "sportv", "premiere", "combate", "telecine", "megapix", "multishow",
            "gnt", "viva", "gloob", "canal brasil", "off ", "bis ", "futura",
            "gazeta", "aparecida", "canção nova", "cancao nova", "novo tempo",
            "rtp", "sic ", "tvi ", "porto canal", "são paulo", "sao paulo",
            "rio de janeiro", "minas gerais", "paraná", "bahia", "pernambuco",
            "nordeste", "sul ", "canais br", "filmes br", "séries br", "series br",
            "desenhos", "notícias", "noticias", "esportes", "documentários",
            "documentarios", "clássicos", "classicos", "animação", "animacao",
            "novelas", "abertos", "ao vivo",
        )

    private val portugueseSourceHints =
        listOf(
            "/countries/br.m3u",
            "/countries/pt.m3u",
            "/languages/por.m3u",
            "/subdivisions/br-",
            "iptv-brasil",
            "pt •",
            "brasil",
            "portugu",
        )

    fun isPortugueseSourceHint(sourceHint: String): Boolean {
        if (sourceHint.isBlank()) return false
        val lower = sourceHint.lowercase()
        return portugueseSourceHints.any { lower.contains(it) }
    }

    fun classify(
        name: String,
        groupTitle: String = "",
        tvgId: String = "",
        rawExtinf: String = "",
        url: String = "",
        sourceHint: String = "",
    ): LanguageClassification {
        val combined = "$name $groupTitle $tvgId $rawExtinf"
        val lowerCombined = combined.lowercase()
        val lowerUrl = url.lowercase()

        val isSub = subtitledPatterns.any { it.containsMatchIn(combined) } ||
            lowerUrl.contains("legendado") ||
            lowerUrl.contains("_leg") ||
            lowerUrl.contains("-leg")

        var isPt =
            portugueseTagPatterns.any { it.containsMatchIn(combined) } ||
                tvgId.endsWith(".br", ignoreCase = true) ||
                tvgId.endsWith(".pt", ignoreCase = true) ||
                lowerUrl.contains(".br/") ||
                lowerUrl.contains("/br/") ||
                lowerUrl.contains("pt-br") ||
                lowerUrl.contains("portugues") ||
                portugueseChannelKeywords.any { lowerCombined.contains(it) }

        val explicitlyForeign =
            groupTitle.contains("outras línguas", ignoreCase = true) ||
                groupTitle.contains("outras linguas", ignoreCase = true) ||
                Regex("""\.(?:us|uk|es|fr|de|it|jp|kr|ru|cn|ar|mx|co|ca|au|in|tr|nl|pl|se|no)\b""", RegexOption.IGNORE_CASE)
                    .containsMatchIn(tvgId)

        if (!isPt && !explicitlyForeign && isPortugueseSourceHint(sourceHint)) {
            isPt = true
        }

        val primary =
            when {
                isPt -> StreamLanguageCategory.PORTUGUESE
                isSub -> StreamLanguageCategory.SUBTITLED
                else -> StreamLanguageCategory.OTHER
            }

        return LanguageClassification(
            isPortuguese = isPt,
            isSubtitled = isSub,
            primary = primary,
        )
    }

    fun matches(
        classification: LanguageClassification,
        filter: LanguageFilterOption,
    ): Boolean =
        when (filter) {
            LanguageFilterOption.ALL -> true
            LanguageFilterOption.PT_AND_SUBTITLED -> classification.isPortuguese || classification.isSubtitled
            LanguageFilterOption.PORTUGUESE_ONLY -> classification.isPortuguese
            LanguageFilterOption.SUBTITLED_ONLY -> classification.isSubtitled
            LanguageFilterOption.OTHER_ONLY -> !classification.isPortuguese && !classification.isSubtitled
        }

    fun matches(
        name: String,
        groupTitle: String = "",
        tvgId: String = "",
        rawExtinf: String = "",
        url: String = "",
        sourceHint: String = "",
        filter: LanguageFilterOption,
    ): Boolean {
        if (filter == LanguageFilterOption.ALL) return true
        val cls = classify(name, groupTitle, tvgId, rawExtinf, url, sourceHint)
        return matches(cls, filter)
    }
}

data class ExtractedLinkBatch(
    val playlistOrStreamUrls: List<String>,
    val addonManifestUrls: List<String>,
    val inlineExtinfText: String,
    val ignoredNonPlaylistUrls: List<String>,
) {
    val totalActionableCount: Int
        get() = playlistOrStreamUrls.size + (if (inlineExtinfText.isNotBlank()) 1 else 0)
}

/**
 * Extracts playlist/stream URLs, Stremio addon manifests, and inline `#EXTINF` blocks
 * from raw `.txt` files or pasted text — even when links are glued together without line breaks.
 */
object MultiLinkExtractor {

    val PUBLIC_LEGAL_PACK_URLS: List<String> =
        listOf(
            "https://iptv-org.github.io/iptv/countries/br.m3u",
            "https://iptv-org.github.io/iptv/languages/por.m3u",
            "https://iptv-org.github.io/iptv/countries/pt.m3u",
            "https://iptv-org.github.io/iptv/subdivisions/br-sp.m3u",
            "https://iptv-org.github.io/iptv/subdivisions/br-rj.m3u",
            "https://iptv-org.github.io/iptv/subdivisions/br-mg.m3u",
            "https://iptv-org.github.io/iptv/categories/movies.m3u",
            "https://iptv-org.github.io/iptv/categories/series.m3u",
            "https://iptv-org.github.io/iptv/categories/animation.m3u",
            "https://iptv-org.github.io/iptv/categories/documentary.m3u",
            "https://iptv-org.github.io/iptv/categories/sports.m3u",
            "https://iptv-org.github.io/iptv/categories/news.m3u",
            "https://iptv-org.github.io/iptv/categories/classic.m3u",
            "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
        )

    private val urlStopBeforeGluedTextRegex =
        Regex("""(https?://[^\s"'<>\]\)]+?)((?=https?://)|(?=#EXTINF)|(?=\s)|(?=[A-Z][a-z]+\s)|$)""")

    private val knownPlaylistFileSuffixes =
        listOf(".m3u8", ".m3u", ".pls", ".xspf", ".txt", ".mp4", ".mkv", ".ts", ".mpd")

    private val knownPlaylistPathMarkers =
        listOf(
            "/playlist", "/iptv/", "raw.githubusercontent.com", "gist.githubusercontent.com",
            "get.php", "type=m3u", "output=ts", "output=hls", "/live/", "/movie/", "/series/",
        )

    fun extract(rawText: String): ExtractedLinkBatch {
        if (rawText.isBlank()) {
            return ExtractedLinkBatch(emptyList(), emptyList(), "", emptyList())
        }

        // 1. Separate inline #EXTINF blocks if present
        val normalized =
            rawText
                .replace("\r\n", "\n")
                .replace(Regex("(?<!\n)#EXTINF:"), "\n#EXTINF:")
                .replace(Regex("(https?://)"), "\n$1")

        val lines = normalized.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val inlineExtinfLines = mutableListOf<String>()
        val consumedUrls = mutableSetOf<String>()
        var pendingExtinf: String? = null

        for (line in lines) {
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                pendingExtinf = line
            } else if (pendingExtinf != null) {
                val firstUrl = extractUrlsFromLine(line).firstOrNull()
                if (firstUrl != null) {
                    inlineExtinfLines += pendingExtinf
                    inlineExtinfLines += firstUrl
                    consumedUrls += firstUrl
                }
                pendingExtinf = null
            }
        }

        // 2. Scan every remaining URL in the full text
        val playlistUrls = linkedSetOf<String>()
        val addonUrls = linkedSetOf<String>()
        val ignoredUrls = linkedSetOf<String>()

        for (line in lines) {
            for (rawUrl in extractUrlsFromLine(line)) {
                val cleanUrl = cleanGluedUrlTail(rawUrl)
                if (cleanUrl.isBlank() || cleanUrl in consumedUrls) continue
                val lower = cleanUrl.lowercase()
                val pathPart = lower.substringBefore('?').substringBefore('#')

                when {
                    pathPart.endsWith("/manifest.json") || pathPart.endsWith("manifest.json") -> {
                        addonUrls += cleanUrl
                    }
                    isLikelyPlaylistOrStreamUrl(cleanUrl, pathPart) -> {
                        playlistUrls += cleanUrl
                    }
                    else -> {
                        ignoredUrls += cleanUrl
                    }
                }
            }
        }

        val inlineText =
            if (inlineExtinfLines.isNotEmpty()) {
                "#EXTM3U\n" + inlineExtinfLines.joinToString("\n")
            } else {
                ""
            }

        return ExtractedLinkBatch(
            playlistOrStreamUrls = playlistUrls.toList(),
            addonManifestUrls = addonUrls.toList(),
            inlineExtinfText = inlineText,
            ignoredNonPlaylistUrls = ignoredUrls.toList(),
        )
    }

    private fun extractUrlsFromLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val regex = Regex("""https?://[^\s"'<>]+""")
        regex.findAll(line).forEach { match ->
            val chunk = match.value
            // Split glued URLs like "https://a.m3uhttps://b.m3u"
            val parts = chunk.split(Regex("(?=https?://)")).filter { it.startsWith("http", ignoreCase = true) }
            parts.forEach { part ->
                val cleaned = cleanGluedUrlTail(part)
                if (cleaned.startsWith("http://", ignoreCase = true) || cleaned.startsWith("https://", ignoreCase = true)) {
                    out += cleaned
                }
            }
        }
        return out
    }

    private fun cleanGluedUrlTail(url: String): String {
        var trimmed = url.trim().trimEnd(',', ';', '.', ')', ']', '}')
        // Cut off trailing glued labels right after known file extensions like ".m3uPor" or ".m3u8EPG"
        val extRegex = Regex("""^(https?://.+?\.(?:m3u8|m3u|json|txt|mp4|mkv|ts|mpd))([A-ZÀ-Ú].*)$""")
        val extMatch = extRegex.find(trimmed)
        if (extMatch != null) {
            trimmed = extMatch.groupValues[1]
        }
        // Also strip trailing #EXTINF glued directly to a URL
        val extinfIdx = trimmed.indexOf("#EXTINF", ignoreCase = true)
        if (extinfIdx > 0) {
            trimmed = trimmed.substring(0, extinfIdx)
        }
        return trimmed.trim()
    }

    private fun isLikelyPlaylistOrStreamUrl(url: String, lowerPath: String): Boolean {
        val lower = url.lowercase()
        if (knownPlaylistFileSuffixes.any { lowerPath.endsWith(it) }) return true
        if (knownPlaylistPathMarkers.any { lower.contains(it) }) return true
        if (lower.contains("m3u") || lower.contains("hls") || lower.contains("stream")) return true
        return false
    }
}
