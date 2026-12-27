package com.example.curation

import com.example.data.local.ContentEntity
import com.example.data.model.ContentKind
import com.example.data.repository.CurationRepository
import com.example.data.repository.TmdbMediaType
import com.example.data.repository.TmdbRepository
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class ParsedMediaIdentity(
    val rawTitle: String,
    val cleanTitle: String,
    val normalizedTitle: String,
    val kind: ContentKind,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val durationSec: Int?,
    val imdbId: String?,
    val tmdbId: Int?,
)

data class IdentityResolutionOutcome(
    val canonicalKey: String,
    val parsed: ParsedMediaIdentity,
    val matchedExistingId: Long? = null,
    val possibleDuplicateOf: Long? = null,
    val confidence: Double,
    val reason: String,
)

/**
 * Normalizes titles and resolves canonical content identity across heterogeneous servers:
 * 1. imdb_id / tmdb_id (from tvg-id, filename, or addon id)
 * 2. Optional TMDB lookup by title + year (high match threshold)
 * 3. Deterministic fallback hash of (normalizedTitle + year + season + episode + roundedDuration60s)
 * Never merges distinct seasons/episodes; flags low-confidence similarities for human review.
 */
object IdentityResolver {

    private val IMDB_REGEX = Regex("""\b(tt\d{6,9})\b""", RegexOption.IGNORE_CASE)
    private val TMDB_TAG_REGEX = Regex("""\btmdb[:\-_\s/]*?(\d{2,9})\b""", RegexOption.IGNORE_CASE)
    private val SEASON_EP_REGEX = Regex("""(?i)\b(?:s(\d{1,2})\s*[.\-_x]?\s*e(\d{1,3})|t(\d{1,2})\s*[.\-_x]?\s*e(\d{1,3})|(\d{1,2})x(\d{1,3}))\b""")
    private val YEAR_REGEX = Regex("""\b(19\d{2}|20[0-3]\d)\b""")
    private val QUALITY_TAGS_REGEX =
        Regex(
            """(?i)\b(fhd|uhd|hd|sd|4k|8k|2160p|1080p|720p|480p|360p|dual[\-\s]?audio|dual|audio|dub|dublado|leg|legendado|nacional|x264|x265|h\.?264|h\.?265|hevc|avc|web[\-\s]?dl|webrip|bluray|blu[\-\s]?ray|bdrip|hdrip|dvdrip|hdcam|cam|ts|telesync|aac|ac3|eac3|ddp5\.?1|dts|atmos|hdr|hdr10|10bit|remux|proper|repack|extended|uncut|pt[\-\s]?br|eng|spa|multi)\b"""
        )
    private val RELEASE_GROUP_SUFFIX_REGEX = Regex("""(?:\-[A-Za-z0-9]{2,14}|\[[^\]]{1,40}\]|\((?!19\d{2}|20[0-3]\d)[^)]{1,40}\))\s*$""")
    private val BRACKETS_REGEX = Regex("""\[[^\]]{1,48}\]|\((?!19\d{2}|20[0-3]\d)[^)]{1,48}\)""")
    private val PUNCT_REGEX = Regex("""[^a-z0-9\s]+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    private val QUALITY_STOP_TOKENS =
        hashSetOf(
            "fhd", "uhd", "hd", "sd", "4k", "8k", "2160p", "1080p", "720p", "480p", "360p",
            "dual", "audio", "dub", "dublado", "dublada", "leg", "legendado", "legendada",
            "nacional", "x264", "x265", "h264", "h265", "hevc", "avc", "web", "dl", "webdl",
            "webrip", "bluray", "bdrip", "hdrip", "dvdrip", "hdcam", "cam", "ts", "telesync",
            "aac", "ac3", "eac3", "ddp5", "ddp51", "dts", "atmos", "hdr", "hdr10", "10bit",
            "remux", "proper", "repack", "extended", "uncut", "pt", "br", "ptbr", "eng", "spa", "multi",
        )

    fun normalizeTitle(raw: String): String {
        if (raw.isBlank()) return ""
        // 1. Strip bracketed tags [...] and non-year parentheticals (...) without Regex
        val stripped = StringBuilder(raw.length)
        var i = 0
        val n = raw.length
        while (i < n) {
            val c = raw[i]
            if (c == '[') {
                val close = raw.indexOf(']', i + 1)
                if (close > i && close - i <= 50) {
                    stripped.append(' ')
                    i = close + 1
                    continue
                }
            } else if (c == '(') {
                val close = raw.indexOf(')', i + 1)
                if (close > i && close - i <= 50) {
                    val inside = raw.substring(i + 1, close).trim()
                    if (!isFourDigitYear(inside)) {
                        stripped.append(' ')
                        i = close + 1
                        continue
                    }
                }
            }
            stripped.append(c)
            i++
        }

        // 2. Strip diacritics via NFD without Regex(\p{Mn}+)
        val nfd = Normalizer.normalize(stripped.toString(), Normalizer.Form.NFD)
        val ascii = StringBuilder(nfd.length)
        for (k in 0 until nfd.length) {
            val ch = nfd[k]
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                val lower = ch.lowercaseChar()
                if (lower in 'a'..'z' || lower in '0'..'9') {
                    ascii.append(lower)
                } else {
                    ascii.append(' ')
                }
            }
        }

        // 3. Filter out years, S01E02/1x02 markers, and quality/release tokens
        val out = StringBuilder(ascii.length)
        val len = ascii.length
        var p = 0
        while (p < len) {
            while (p < len && ascii[p] == ' ') p++
            if (p >= len) break
            val start = p
            while (p < len && ascii[p] != ' ') p++
            val token = ascii.substring(start, p)
            if (isFourDigitYear(token) || isSeasonEpToken(token) || token in QUALITY_STOP_TOKENS) {
                continue
            }
            if (out.isNotEmpty()) out.append(' ')
            out.append(token)
        }
        return out.toString()
    }

    private fun isFourDigitYear(s: String): Boolean {
        if (s.length != 4) return false
        if (!s.all { it in '0'..'9' }) return false
        val y = s.toIntOrNull() ?: return false
        return y in 1900..2039
    }

    private fun isSeasonEpToken(token: String): Boolean {
        val len = token.length
        if (len < 3 || len > 7) return false
        // s01e02 or t01e02
        if ((token[0] == 's' || token[0] == 't') && token[1] in '0'..'9') {
            val eIdx = token.indexOf('e', startIndex = 2)
            if (eIdx in 2..3 && eIdx + 1 < len) {
                val sPart = token.substring(1, eIdx)
                val ePart = token.substring(eIdx + 1)
                if (sPart.all { it in '0'..'9' } && ePart.all { it in '0'..'9' }) return true
            }
        }
        // 1x02 or 01x12
        val xIdx = token.indexOf('x')
        if (xIdx in 1..2 && xIdx + 1 < len) {
            val sPart = token.substring(0, xIdx)
            val ePart = token.substring(xIdx + 1)
            if (sPart.all { it in '0'..'9' } && ePart.all { it in '0'..'9' }) return true
        }
        return false
    }

    fun parseIdentity(
        rawTitle: String,
        tvgId: String = "",
        rawUrl: String = "",
        addonId: String = "",
        explicitKind: ContentKind? = null,
        explicitYear: Int? = null,
        explicitSeason: Int? = null,
        explicitEpisode: Int? = null,
        durationSec: Int? = null,
        explicitImdbId: String? = null,
        explicitTmdbId: Int? = null,
    ): ParsedMediaIdentity {
        val combinedSources = "$tvgId $rawTitle $addonId $rawUrl"
        val imdbId =
            explicitImdbId?.takeIf { it.isNotBlank() }?.lowercase()
                ?: IMDB_REGEX.find(combinedSources)?.groupValues?.getOrNull(1)?.lowercase()
        val tmdbId =
            explicitTmdbId?.takeIf { it > 0 }
                ?: TMDB_TAG_REGEX.find(combinedSources)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val seMatch = SEASON_EP_REGEX.find(rawTitle) ?: SEASON_EP_REGEX.find(rawUrl)
        val parsedSeason =
            explicitSeason ?: seMatch?.let { m ->
                (m.groupValues[1].ifBlank { m.groupValues[3] }.ifBlank { m.groupValues[5] }).toIntOrNull()
            }
        val parsedEpisode =
            explicitEpisode ?: seMatch?.let { m ->
                (m.groupValues[2].ifBlank { m.groupValues[4] }.ifBlank { m.groupValues[6] }).toIntOrNull()
            }

        val parsedYear =
            explicitYear?.takeIf { it in 1900..2035 }
                ?: YEAR_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val inferredKind =
            explicitKind ?: when {
                parsedSeason != null || parsedEpisode != null -> ContentKind.EPISODE
                rawUrl.lowercase().contains("/series/") -> ContentKind.SERIES
                rawUrl.lowercase().contains("/movie/") || parsedYear != null -> ContentKind.MOVIE
                else -> ContentKind.CHANNEL
            }

        val normalized = normalizeTitle(rawTitle).ifBlank {
            normalizeTitle(rawUrl.substringAfterLast('/').substringBefore('?')).ifBlank { "sem titulo" }
        }
        val cleanTitle =
            rawTitle
                .replace(BRACKETS_REGEX, " ")
                .replace(QUALITY_TAGS_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
                .ifBlank { rawTitle.trim().ifBlank { "Sem título" } }

        return ParsedMediaIdentity(
            rawTitle = rawTitle,
            cleanTitle = cleanTitle,
            normalizedTitle = normalized,
            kind = inferredKind,
            year = parsedYear,
            season = parsedSeason,
            episode = parsedEpisode,
            durationSec = durationSec,
            imdbId = imdbId,
            tmdbId = tmdbId,
        )
    }

    fun buildFallbackCanonicalKey(parsed: ParsedMediaIdentity): String {
        val roundedDur = parsed.durationSec?.takeIf { it > 0 }?.let { ((it + 30) / 60) * 60 } ?: 0
        val base =
            "${parsed.kind.wire}|${parsed.normalizedTitle}|${parsed.year ?: 0}|${parsed.season ?: -1}|${parsed.episode ?: -1}|$roundedDur"
        val digest = MessageDigest.getInstance("SHA-256").digest(base.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
        return "hash:$hex"
    }

    suspend fun resolveIdentity(
        parsed: ParsedMediaIdentity,
        repository: CurationRepository,
        tmdbRepository: TmdbRepository? = null,
        allowRemoteTmdbLookup: Boolean = false,
    ): IdentityResolutionOutcome {
        val episodeSuffix =
            if (parsed.season != null || parsed.episode != null) {
                ":s${parsed.season ?: 0}e${parsed.episode ?: 0}"
            } else {
                ""
            }

        // 1. Precedence 1: IMDb ID
        parsed.imdbId?.let { imdb ->
            val key = "imdb:$imdb:${parsed.kind.wire}$episodeSuffix"
            val existing = repository.findContentByImdb(imdb)
                ?.takeIf { it.season == parsed.season && it.episode == parsed.episode }
            return IdentityResolutionOutcome(
                canonicalKey = existing?.canonicalKey ?: key,
                parsed = parsed,
                matchedExistingId = existing?.id,
                confidence = 1.0,
                reason = "ID IMDb ($imdb)${if (episodeSuffix.isNotEmpty()) " $episodeSuffix" else ""}",
            )
        }

        // 1b. Precedence 1: TMDB ID
        parsed.tmdbId?.let { tmdb ->
            val key = "tmdb:$tmdb:${parsed.kind.wire}$episodeSuffix"
            val existing = repository.findContentByTmdb(tmdb, parsed.season, parsed.episode)
            return IdentityResolutionOutcome(
                canonicalKey = existing?.canonicalKey ?: key,
                parsed = parsed,
                matchedExistingId = existing?.id,
                confidence = 1.0,
                reason = "ID TMDB ($tmdb)${if (episodeSuffix.isNotEmpty()) " $episodeSuffix" else ""}",
            )
        }

        // 2. Precedence 2: TMDB lookup by normalized title + year (only high-confidence matches)
        if (allowRemoteTmdbLookup && tmdbRepository != null && tmdbRepository.isConfigured() &&
            (parsed.kind == ContentKind.MOVIE || parsed.kind == ContentKind.EPISODE || parsed.kind == ContentKind.SERIES)
        ) {
            val query = listOfNotNull(parsed.normalizedTitle.takeIf { it.isNotBlank() }, parsed.year?.toString()).joinToString(" ")
            val tmdbResult = tmdbRepository.searchMulti(query).getOrNull().orEmpty()
            val best =
                tmdbResult.maxByOrNull { item ->
                    val itemNorm = normalizeTitle(item.title)
                    val sim = titleSimilarity(parsed.normalizedTitle, itemNorm)
                    val itemYear = item.releaseDate.take(4).toIntOrNull()
                    val yearBonus =
                        when {
                            parsed.year != null && itemYear == parsed.year -> 0.15
                            parsed.year != null && itemYear != null && abs(parsed.year - itemYear) > 1 -> -0.35
                            else -> 0.0
                        }
                    val typePenalty =
                        if (parsed.kind == ContentKind.MOVIE && item.mediaType != TmdbMediaType.MOVIE) -0.3 else 0.0
                    sim + yearBonus + typePenalty
                }
            if (best != null) {
                val sim = titleSimilarity(parsed.normalizedTitle, normalizeTitle(best.title))
                val itemYear = best.releaseDate.take(4).toIntOrNull()
                val yearOk = parsed.year == null || itemYear == null || abs(parsed.year - itemYear) <= 1
                if (sim >= 0.85 && yearOk) {
                    val enriched = parsed.copy(tmdbId = best.id, year = parsed.year ?: itemYear)
                    val key = "tmdb:${best.id}:${parsed.kind.wire}$episodeSuffix"
                    val existing = repository.findContentByTmdb(best.id, parsed.season, parsed.episode)
                    return IdentityResolutionOutcome(
                        canonicalKey = existing?.canonicalKey ?: key,
                        parsed = enriched,
                        matchedExistingId = existing?.id,
                        confidence = sim.coerceIn(0.85, 0.99),
                        reason = "Match TMDB (${(sim * 100).roundToInt()}%) -> ${best.title}",
                    )
                }
            }
        }

        // 3. Precedence 3: Local database candidate check + deterministic fallback hash
        val candidates = repository.findContentsByNormalizedTitle(parsed.normalizedTitle)
        for (cand in candidates) {
            // Rule: NEVER group episodes of different seasons or episodes!
            if (cand.season != parsed.season || cand.episode != parsed.episode) {
                continue
            }
            if (cand.kind != parsed.kind && !(cand.kind == ContentKind.CHANNEL && parsed.kind == ContentKind.CHANNEL)) {
                continue
            }
            val yearMatch =
                when {
                    cand.year == null || parsed.year == null -> true
                    cand.year == parsed.year -> true
                    abs(cand.year - parsed.year) == 1 -> true
                    else -> false
                }
            val durationMatch =
                when {
                    cand.durationSec == null || parsed.durationSec == null -> true
                    abs(cand.durationSec - parsed.durationSec) <= 120 -> true
                    else -> false
                }
            if (yearMatch && durationMatch && (cand.year != null || parsed.kind == ContentKind.CHANNEL || cand.season != null)) {
                return IdentityResolutionOutcome(
                    canonicalKey = cand.canonicalKey,
                    parsed = parsed,
                    matchedExistingId = cand.id,
                    confidence = 0.92,
                    reason = "Mesclado por título normalizado + ano/temporada",
                )
            }
            // Low confidence (same normalized title but conflicting year or missing metadata) -> keep separate & flag!
            if (!yearMatch || !durationMatch) {
                val separateKey = "${buildFallbackCanonicalKey(parsed)}:sep:${cand.id}:${parsed.year ?: 0}"
                return IdentityResolutionOutcome(
                    canonicalKey = separateKey,
                    parsed = parsed,
                    possibleDuplicateOf = cand.id,
                    confidence = 0.60,
                    reason = "Possível duplicata (título igual, ano/duração divergente: ${cand.year ?: "?"} vs ${parsed.year ?: "?"})",
                )
            }
        }

        val fallbackKey = buildFallbackCanonicalKey(parsed)
        return IdentityResolutionOutcome(
            canonicalKey = fallbackKey,
            parsed = parsed,
            confidence = 0.90,
            reason = "Chave determinística (título+ano+S/E+duração60s)",
        )
    }

    fun titleSimilarity(a: String, b: String): Double {
        if (a == b) return if (a.isEmpty()) 0.0 else 1.0
        if (a.isBlank() || b.isBlank()) return 0.0
        val tokensA = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotBlank() }.toSet()
        val union = (tokensA + tokensB).size
        val jaccard = if (union == 0) 0.0 else tokensA.intersect(tokensB).size.toDouble() / union.toDouble()
        val maxLen = max(a.length, b.length)
        val lev = levenshtein(a, b)
        val levSim = 1.0 - (lev.toDouble() / maxLen.toDouble())
        return (jaccard * 0.55 + levSim * 0.45).coerceIn(0.0, 1.0)
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }
}
