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

    private val subtitledTokens =
        setOf(
            "leg", "legendado", "legendada", "legendados", "legendadas",
            "sub", "subs", "subtitled", "subpt", "subbr", "subpor", "cc",
        )

    private val portugueseWordTokens =
        setOf(
            "ptbr", "ptpt", "por", "portugues", "português", "portuguese",
            "brasil", "brazil", "dub", "dublado", "dublada", "dublados", "dubladas",
            "nacional", "nacionais", "br", "pt",
        )

    private val dubbedPtTokens =
        setOf("dub", "dublado", "dublada", "dublados", "dubladas", "ptbr", "portugues", "português", "portuguese")

    private val foreignCountrySuffixes =
        setOf(
            ".us", ".uk", ".es", ".fr", ".de", ".it", ".jp", ".kr", ".ru", ".by", ".ua", ".kz",
            ".cn", ".ar", ".mx", ".co", ".ca", ".au", ".in", ".tr", ".nl", ".pl", ".se", ".no",
            ".ro", ".gr", ".bg", ".cz", ".hu", ".il", ".ir", ".sa", ".ae", ".pk", ".bd", ".vn",
            ".th", ".id", ".ph", ".tw", ".hk", ".za", ".ng", ".eg", ".ma", ".cl", ".pe", ".ve",
        )

    private val russianKeywords =
        listOf(
            "russia", "russian", "russiya", "rossiya", "russo", "russa", "rússia",
            "ntv ", "ren tv", "match tv", "pervy", "perviy", "karusel", "mir 24",
            "izvestia", "rt russian", "tnt russia", "sts ", "ctc ", "domashny",
            ".ru/", "/ru/", "_ru.", "-ru.",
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
            "novelas", "abertos", "ao vivo", "rede vida", "pai eterno", "cazetv",
            "tv senado", "tv câmara", "tv camara", "tv justiça", "tv justica",
        )

    private val foreignNetworkHints =
        listOf(
            "deluxe music", "deluxe lounge", "deluxe dance", "ard ", "zdf", "prosieben", "sat.1",
            "kabel eins", "servustv", "3sat", "kika", "n-tv", "welt ", "rtl ", "vox ", "super rtl",
            "adn tv", "adn noticias", "adn 40", "telemundo", "univision", "caracol", "rcn ",
            "azteca", "telefe", "el trece", "chilevision", "telesur", "antena 3", "la sexta",
            "telecinco", "cuatro", "canal sur", "tv3 cat", "rtve", "la 1 ", "la 2 ",
            "tf1", "france 2", "france 3", "france 5", "bfm", "cnews", "lci ", "w9 ",
            "rai 1", "rai 2", "rai 3", "canale 5", "italia 1", "rete 4", "la7",
            "bbc ", "sky news", "fox news", "msnbc", "cnbc", "al jazeera", "trt ", "zee ",
            "ndtv", "aaj tak", "dd news", "nhk ", "arirang", "cgtn", "cctv", "mtv germany",
            "mtv deutschland", "mtv france", "mtv italia", "mtv uk", "mtv usa", "mtv spain",
        )

    private val portugueseSourceHints =
        listOf(
            "/countries/br.m3u",
            "/countries/pt.m3u",
            "/languages/por.m3u",
            "/subdivisions/br-",
            "iptv-brasil",
        )

    fun isPortugueseSourceHint(sourceHint: String): Boolean {
        if (sourceHint.isBlank()) return false
        val lower = sourceHint.lowercase()
        return portugueseSourceHints.any { lower.contains(it) }
    }

    fun isRussianOrCyrillic(
        name: String,
        groupTitle: String = "",
        tvgId: String = "",
        rawExtinf: String = "",
        url: String = "",
    ): Boolean {
        if (containsCyrillic(name) || containsCyrillic(groupTitle) || containsCyrillic(rawExtinf)) return true
        val lowerTvg = tvgId.lowercase()
        if (lowerTvg.endsWith(".ru") || lowerTvg.endsWith(".by") || lowerTvg.endsWith(".ua") || lowerTvg.endsWith(".kz") ||
            lowerTvg.contains(".ru@") || lowerTvg.contains(".by@") || lowerTvg.contains(".ua@")
        ) {
            return true
        }
        val lowerExtinf = rawExtinf.lowercase()
        if (lowerExtinf.contains("tvg-country=\"ru\"") || lowerExtinf.contains("tvg-language=\"rus\"") ||
            lowerExtinf.contains("tvg-language=\"russian\"")
        ) {
            return true
        }
        val lowerAll = "$name $groupTitle $url".lowercase()
        return russianKeywords.any { lowerAll.contains(it) }
    }

    fun isRussianWithoutPortugueseDub(
        name: String,
        groupTitle: String = "",
        tvgId: String = "",
        rawExtinf: String = "",
        url: String = "",
    ): Boolean {
        if (!isRussianOrCyrillic(name, groupTitle, tvgId, rawExtinf, url)) return false
        val lowerName = name.lowercase()
        val lowerGroup = groupTitle.lowercase()
        val lowerUrl = url.lowercase()
        val explicitlyDubbedPt =
            hasAnyWordToken(lowerName, dubbedPtTokens) ||
                hasAnyWordToken(lowerGroup, dubbedPtTokens) ||
                lowerName.contains("pt-br") ||
                lowerName.contains("pt_br") ||
                lowerName.contains("áudio pt") ||
                lowerName.contains("audio pt") ||
                lowerUrl.contains("dublado") ||
                lowerUrl.contains("pt-br")
        return !explicitlyDubbedPt
    }

    fun classify(
        name: String,
        groupTitle: String = "",
        tvgId: String = "",
        rawExtinf: String = "",
        url: String = "",
        sourceHint: String = "",
    ): LanguageClassification {
        val lowerName = name.lowercase()
        val lowerGroup = groupTitle.lowercase()
        val lowerTvg = tvgId.lowercase()
        val lowerExtinf = rawExtinf.lowercase()
        val lowerUrl = url.lowercase()

        var isSub =
            lowerUrl.contains("legendado") ||
                lowerUrl.contains("_leg") ||
                lowerUrl.contains("-leg") ||
                lowerName.contains("pt-br sub") ||
                lowerName.contains("pt_br sub") ||
                lowerName.contains("dual audio leg") ||
                lowerName.contains("dual áudio leg") ||
                hasAnyWordToken(lowerName, subtitledTokens) ||
                hasAnyWordToken(lowerGroup, subtitledTokens)

        val explicitlyDubbedPt =
            hasAnyWordToken(lowerName, dubbedPtTokens) ||
                hasAnyWordToken(lowerGroup, dubbedPtTokens) ||
                lowerName.contains("pt-br") ||
                lowerName.contains("pt_br") ||
                lowerName.contains("áudio pt") ||
                lowerName.contains("audio pt") ||
                lowerUrl.contains("dublado") ||
                lowerUrl.contains("pt-br")

        // Strict Russian TV guard: NEVER allow Russian/Cyrillic TV unless explicitly dubbed in Portuguese!
        val isRussian = isRussianOrCyrillic(name, groupTitle, tvgId, rawExtinf, url)
        if (isRussian && !explicitlyDubbedPt) {
            return LanguageClassification(
                isPortuguese = false,
                isSubtitled = isSub,
                primary = if (isSub) StreamLanguageCategory.SUBTITLED else StreamLanguageCategory.OTHER,
            )
        }

        val hasExplicitBrMarker =
            lowerName.contains("brasil") ||
                lowerName.contains("brazil") ||
                lowerName.contains("pt-br") ||
                lowerName.contains("pt_br") ||
                lowerTvg.endsWith(".br") ||
                lowerTvg.contains(".br@") ||
                lowerUrl.contains(".br/")

        val matchesForeignNetwork =
            !explicitlyDubbedPt &&
                !hasExplicitBrMarker &&
                foreignNetworkHints.any { lowerName.contains(it) }

        val explicitlyForeign =
            matchesForeignNetwork ||
                lowerGroup.contains("outras línguas") ||
                lowerGroup.contains("outras linguas") ||
                hasForeignCountrySuffix(lowerTvg)

        val hasPtAttr =
            !matchesForeignNetwork &&
                (
                    hasAttrToken(lowerExtinf, "tvg-language=", setOf("por", "pt", "pt-br", "pt-pt", "portuguese", "português", "portugues")) ||
                        hasAttrToken(lowerExtinf, "tvg-country=", setOf("br", "pt", "ao", "mz", "cv"))
                    )

        var isPt =
            explicitlyDubbedPt ||
                hasPtAttr ||
                lowerTvg.endsWith(".br") ||
                lowerTvg.endsWith(".pt") ||
                lowerTvg.contains(".br@") ||
                lowerTvg.contains(".pt@") ||
                lowerUrl.contains(".br/") ||
                lowerUrl.contains("/br/") ||
                lowerUrl.contains("portugues") ||
                lowerName.startsWith("br:") ||
                lowerName.startsWith("pt:") ||
                lowerName.startsWith("br |") ||
                lowerName.startsWith("pt |") ||
                lowerName.startsWith("br -") ||
                lowerName.startsWith("pt -") ||
                (!explicitlyForeign && hasAnyWordToken(lowerName, portugueseWordTokens)) ||
                (!explicitlyForeign && hasAnyWordToken(lowerGroup, portugueseWordTokens)) ||
                (!explicitlyForeign && portugueseChannelKeywords.any { lowerName.contains(it) || lowerGroup.contains(it) })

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

    private fun containsCyrillic(text: String): Boolean {
        for (i in 0 until text.length) {
            val code = text[i].code
            if (code in 0x0400..0x04FF) return true
        }
        return false
    }

    private fun hasForeignCountrySuffix(lowerTvg: String): Boolean {
        if (lowerTvg.isEmpty()) return false
        val base = lowerTvg.substringBefore('@')
        for (suffix in foreignCountrySuffixes) {
            if (base.endsWith(suffix)) return true
        }
        return false
    }

    private fun hasAttrToken(lowerExtinf: String, attrPrefix: String, targets: Set<String>): Boolean {
        val idx = lowerExtinf.indexOf(attrPrefix)
        if (idx < 0) return false
        val startQuote = lowerExtinf.indexOf('"', idx + attrPrefix.length)
        if (startQuote < 0) return false
        val endQuote = lowerExtinf.indexOf('"', startQuote + 1)
        if (endQuote <= startQuote) return false
        val value = lowerExtinf.substring(startQuote + 1, endQuote)
        return hasAnyWordToken(value, targets)
    }

    private fun hasAnyWordToken(lowerText: String, targets: Set<String>): Boolean {
        if (lowerText.isEmpty()) return false
        val n = lowerText.length
        var i = 0
        while (i < n) {
            while (i < n && !isWordChar(lowerText[i])) i++
            if (i >= n) break
            val start = i
            while (i < n && isWordChar(lowerText[i])) i++
            val token = lowerText.substring(start, i)
            if (token in targets) return true
            // Check hyphenated compound like "pt-br" or "pt-pt"
            if (i < n && (lowerText[i] == '-' || lowerText[i] == '_') && i + 1 < n && isWordChar(lowerText[i + 1])) {
                val jStart = i + 1
                var j = jStart
                while (j < n && isWordChar(lowerText[j])) j++
                val joined = token + lowerText.substring(jStart, j)
                if (joined in targets) return true
            }
        }
        return false
    }

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit()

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
            "https://iptv-org.github.io/iptv/categories/entertainment.m3u",
            "https://iptv-org.github.io/iptv/categories/music.m3u",
            "https://iptv-org.github.io/iptv/categories/kids.m3u",
            "https://iptv-org.github.io/iptv/categories/movies.m3u",
            "https://iptv-org.github.io/iptv/categories/series.m3u",
            "https://iptv-org.github.io/iptv/categories/animation.m3u",
            "https://iptv-org.github.io/iptv/categories/documentary.m3u",
            "https://iptv-org.github.io/iptv/categories/sports.m3u",
            "https://iptv-org.github.io/iptv/categories/news.m3u",
            "https://iptv-org.github.io/iptv/categories/classic.m3u",
            "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8",
        )

    fun normalizeGithubAndCleanUrl(rawUrl: String): String {
        var cleaned = cleanGluedUrlTail(rawUrl.trim())
        // Convert GitHub web blob URL to raw content URL to prevent HTTP 404 / HTML page
        val ghBlobIdx = cleaned.indexOf("github.com/", ignoreCase = true)
        if (ghBlobIdx >= 0 && cleaned.contains("/blob/", ignoreCase = true)) {
            cleaned =
                cleaned
                    .replace("https://github.com/", "https://raw.githubusercontent.com/", ignoreCase = true)
                    .replace("http://github.com/", "https://raw.githubusercontent.com/", ignoreCase = true)
                    .replace("/blob/", "/", ignoreCase = true)
        }
        return cleaned
    }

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
