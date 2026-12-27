package com.example.domain

import java.text.Normalizer

enum class StreamLanguageCategory(
    val label: String,
    val shortBadge: String,
) {
    PORTUGUESE("Português", "PT"),
    SUBTITLED("Legendado", "LEG"),
    OTHER("Outros idiomas", "Outro"),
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
    val primary: StreamLanguageCategory,
    val isPortuguese: Boolean,
    val isSubtitled: Boolean,
    val matchedReason: String = "",
)

data class ExtractedBatchLinks(
    val playlistOrStreamUrls: List<String>,
    val addonManifestUrls: List<String>,
    val inlineExtinfText: String,
    val ignoredNonPlaylistUrls: List<String>,
) {
    val totalActionableCount: Int
        get() = playlistOrStreamUrls.size + addonManifestUrls.size + (if (inlineExtinfText.isNotBlank()) 1 else 0)
}

/**
 * Classifies IPTV channels, VOD items, and playlist URLs into Português, Legendado, or Outros idiomas,
 * and extracts links cleanly from messy multi-link .txt files or pasted text.
 */
object StreamLanguageClassifier {

    private val SUBTITLED_REGEX =
        Regex(
            """(\bleg\b|\blegendad[oa]s?\b|\bsubtitulad[oa]s?\b|\bsubtitled\b|\bsubbed\b|\bpt[\s._-]?sub\b|\bsub[\s._-]?pt\b|\bsubs?\b|\bdual\b|\bclosed[\s._-]?caption\b|\[cc]|\(cc\)|\[leg]|\(leg\)|\[sub]|\(sub\))""",
            RegexOption.IGNORE_CASE,
        )

    private val PORTUGUESE_TAG_REGEX =
        Regex(
            """(\bpt[\s._-]?br\b|\bptbr\b|\bportugues[ae]?\b|\bportuguese\b|\bbrasil\b|\bbrazil\b|\bnacional\b|\bdublad[oa]s?\b|\bdub\b|\bdual\b|\[br]|\(br\)|\|br\||^br\s*[:|\-]|\[pt]|\(pt\)|\|pt\||^pt\s*[:|\-]|\bbr[\s._-]?(hd|fhd|sd|4k)\b)""",
            RegexOption.IGNORE_CASE,
        )

    private val PORTUGUESE_URL_OR_SOURCE_REGEX =
        Regex(
            """(/countries/(br|pt)\.m3u|/languages/por\.m3u|/subdivisions/br-[a-z]{2}\.m3u|iptv[\-_]?brasil|canais[\-_]?br|filmes[\-_]?series|[\-_](br|pt|por)\.m3u8?|\.(br|pt)(/|$)|tvg-language="por"|tvg-country="br"|tvg-country="pt")""",
            RegexOption.IGNORE_CASE,
        )

    private val BRAZILIAN_PORTUGUESE_BRANDS_REGEX =
        Regex(
            """(\bglobo\b|\bglobonews\b|\bsbt\b|\brecord\s*(tv|news)?\b|\bband\s*(tv|news|sports)?\b|\brede\s*tv\b|\bredetv\b|\bsportv\b|\bpremiere\b|\btelecine\b|\bcombate\b|\bcnn\s*brasil\b|\bjovem\s*pan\b|\btv\s*cultura\b|\bcanal\s*brasil\b|\bmultishow\b|\bgloob\b|\btv\s*brasil\b|\btv\s*camara\b|\btv\s*senado\b|\btv\s*justica\b|\btv\s*escola\b|\bpaulistao\b|\bbrasileirao\b|\bcaze\s*tv\b|\bmegapix\b|\bfutura\b|\brtp\s*[123]?\b|\bsic\s*noticias\b|\btvi\b|\bcanais\s*abertos\b|\bfilmes\s*dublados\b|\bseries\s*dubladas\b)""",
            RegexOption.IGNORE_CASE,
        )

    private val TVG_ID_PT_SUFFIX_REGEX =
        Regex("""\.(br|pt)(@.*)?$""", RegexOption.IGNORE_CASE)

    fun classify(
        name: String,
        groupTitle: String = "",
        tvgId: String = "",
        rawExtinf: String = "",
        url: String = "",
        sourceHint: String = "",
    ): LanguageClassification {
        val foldedText = foldAccents("$name | $groupTitle | $rawExtinf")
        val foldedSource = foldAccents("$url | $sourceHint")

        val isSub = SUBTITLED_REGEX.containsMatchIn(foldedText)
        val isPtTag = PORTUGUESE_TAG_REGEX.containsMatchIn(foldedText)
        val isPtBrand = BRAZILIAN_PORTUGUESE_BRANDS_REGEX.containsMatchIn(foldedText)
        val isPtTvg = TVG_ID_PT_SUFFIX_REGEX.containsMatchIn(tvgId.trim())
        val isPtUrl = PORTUGUESE_URL_OR_SOURCE_REGEX.containsMatchIn(foldedSource)

        val isPt = isPtTag || isPtBrand || isPtTvg || isPtUrl

        val primary =
            when {
                isSub && !isPt -> StreamLanguageCategory.SUBTITLED
                isSub && isExplicitlySubtitledOnly(foldedText) -> StreamLanguageCategory.SUBTITLED
                isPt -> StreamLanguageCategory.PORTUGUESE
                else -> StreamLanguageCategory.OTHER
            }

        val reason =
            when {
                isSub && isPt -> "Português + Legendado"
                isSub -> "Marcado como Legendado/Sub"
                isPtTag -> "Tag PT/BR/Dublado"
                isPtBrand -> "Canal/Rede PT-BR"
                isPtTvg -> "tvg-id .br/.pt"
                isPtUrl -> "Fonte PT/BR"
                else -> "Outro idioma"
            }

        return LanguageClassification(
            primary = primary,
            isPortuguese = isPt,
            isSubtitled = isSub,
            matchedReason = reason,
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
        return matches(classify(name, groupTitle, tvgId, rawExtinf, url, sourceHint), filter)
    }

    fun isPortugueseSourceHint(urlOrName: String): Boolean {
        val folded = foldAccents(urlOrName)
        return PORTUGUESE_URL_OR_SOURCE_REGEX.containsMatchIn(folded) ||
            PORTUGUESE_TAG_REGEX.containsMatchIn(folded)
    }

    private fun isExplicitlySubtitledOnly(folded: String): Boolean {
        val hasLeg = Regex("""(\bleg\b|\blegendad[oa]s?\b|\bsubtitled\b|\bsubbed\b|\bpt[\s._-]?sub\b|\[leg]|\(leg\))""", RegexOption.IGNORE_CASE).containsMatchIn(folded)
        val hasDub = Regex("""(\bdub\b|\bdublad[oa]s?\b|\bdual\b)""", RegexOption.IGNORE_CASE).containsMatchIn(folded)
        return hasLeg && !hasDub
    }

    private fun foldAccents(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "").lowercase()
    }
}

/**
 * Extracts multiple playlist / stream / addon URLs from raw `.txt` files or pasted text,
 * even when URLs are glued together without newlines or mixed with labels and inline `#EXTINF` lines.
 */
object MultiLinkExtractor {

    private val PLAYLIST_OR_STREAM_HINT =
        Regex(
            """(\.m3u8?($|\?)|\.ts($|\?)|\.mp4($|\?)|\.mkv($|\?)|\.mpd($|\?)|\.pls($|\?)|\.txt($|\?)|raw\.githubusercontent\.com|gist\.github\.com|gist\.githubusercontent\.com|supabase\.co/storage|get\.php|player_api\.php|/live/|/movie/|/series/|iptv-org\.github\.io)""",
            RegexOption.IGNORE_CASE,
        )

    private val NON_PLAYLIST_WEBSITE_HOST =
        Regex(
            """^https?://(www\.)?(github\.com/[^/]+/[^/]+/?$|1337x\.|torrentgalaxy\.|yts\.|eztv\.|rutracker\.|thepiratebay\.|torrentleech\.|privatehd\.|filelist\.|beyond-hd\.|nzbgeek\.|nzbfinder\.|drunkenslug\.|newshosting\.|eweka\.|real-debrid\.|alldebrid\.|premiumize\.|themoviedb\.org|archive\.org|rlsbb\.|scnlog\.|ddlbase\.|sanet\.|xtreamtech\.|andr4idtvapp\.|apkyukleme\.|playlistm3u\.)""",
            RegexOption.IGNORE_CASE,
        )

    fun extract(rawText: String): ExtractedBatchLinks {
        if (rawText.isBlank()) {
            return ExtractedBatchLinks(emptyList(), emptyList(), "", emptyList())
        }

        // 1. Insert line breaks before glued `#EXTINF:` and `http://` / `https://` boundaries
        val separated =
            rawText
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replace(Regex("""(?<!\n)(#EXTINF:)"""), "\n$1")
                .replace(Regex("""(?<!\s|["'=])(https?://)""", RegexOption.IGNORE_CASE), "\n$1")

        val inlineExtinfLines = mutableListOf<String>()
        val lines = separated.lines()
        val consumedAsInline = HashSet<Int>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                var nextIdx = i + 1
                while (nextIdx < lines.size && lines[nextIdx].trim().isBlank()) nextIdx++
                val candidateUrl = lines.getOrNull(nextIdx)?.trim().orEmpty()
                if (candidateUrl.startsWith("http://", ignoreCase = true) ||
                    candidateUrl.startsWith("https://", ignoreCase = true)
                ) {
                    val cleanUrl = cleanExtractedUrl(candidateUrl)
                    if (cleanUrl != null) {
                        inlineExtinfLines += line
                        inlineExtinfLines += cleanUrl
                        consumedAsInline += i
                        consumedAsInline += nextIdx
                        i = nextIdx + 1
                        continue
                    }
                }
            }
            i++
        }

        // 2. Extract standalone URLs from all remaining lines
        val urlRegex = Regex("""https?://[^\s<>"'\]\)\\]+""", RegexOption.IGNORE_CASE)
        val playlistUrls = LinkedHashSet<String>()
        val addonUrls = LinkedHashSet<String>()
        val ignoredUrls = LinkedHashSet<String>()

        lines.forEachIndexed { idx, rawLine ->
            if (idx in consumedAsInline) return@forEachIndexed
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("#EXT")) return@forEachIndexed
            urlRegex.findAll(rawLine).forEach { match ->
                val cleaned = cleanExtractedUrl(match.value) ?: return@forEach
                when {
                    cleaned.endsWith("/manifest.json", ignoreCase = true) ||
                        cleaned.contains("manifest.json", ignoreCase = true) -> {
                        addonUrls += cleaned
                    }
                    NON_PLAYLIST_WEBSITE_HOST.containsMatchIn(cleaned) &&
                        !PLAYLIST_OR_STREAM_HINT.containsMatchIn(cleaned) -> {
                        ignoredUrls += cleaned
                    }
                    else -> {
                        playlistUrls += cleaned
                    }
                }
            }
        }

        val inlineBlock =
            if (inlineExtinfLines.isNotEmpty()) {
                "#EXTM3U\n" + inlineExtinfLines.joinToString("\n")
            } else {
                ""
            }

        return ExtractedBatchLinks(
            playlistOrStreamUrls = playlistUrls.toList(),
            addonManifestUrls = addonUrls.toList(),
            inlineExtinfText = inlineBlock,
            ignoredNonPlaylistUrls = ignoredUrls.toList(),
        )
    }

    /**
     * Trims trailing label text accidentally glued right after `.m3u` / `.m3u8` / `.json`
     * (e.g., `https://iptv-org.github.io/iptv/index.m3uPor` -> `https://iptv-org.github.io/iptv/index.m3u`).
     */
    fun cleanExtractedUrl(raw: String): String? {
        var url = raw.trim().trimEnd(',', '.', ';', ')', ']', '}', '"', '\'')
        val extGluedMatch =
            Regex("""^(https?://.+?\.(?:m3u8|m3u|json|mp4|mkv|ts|mpd))([A-ZÀ-Ý].*)$""")
                .find(url)
        if (extGluedMatch != null) {
            url = extGluedMatch.groupValues[1]
        }
        // Also strip Portuguese/English descriptive words glued immediately after a trailing slash or TLD
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        if (url.length < 10) return null
        return url
    }

    /**
     * Public legal free-to-air IPTV lists from iptv-org & Free-TV (Portuguese, Brazil & Categories).
     */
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
}
