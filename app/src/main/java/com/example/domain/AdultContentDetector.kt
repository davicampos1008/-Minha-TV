package com.example.domain

import java.security.MessageDigest

/**
 * Automatic +18 Adult Content detector, Parental Control PIN hasher/verifier,
 * and Brazilian / International famous live TV channel ranker for the Home screen.
 */
object AdultContentDetector {
    private val ADULT_CATEGORY_EXACT =
        setOf(
            "adulto",
            "adultos",
            "adult",
            "adults",
            "+18",
            "18+",
            "xxx",
            "proibido",
            "erotico",
            "erótico",
            "erotica",
            "erótica",
            "hentai",
            "porn",
            "porno",
            "pornô",
            "hot",
            "sexy",
            "sexo",
            "nsfw",
            "onlyfans",
            "camgirls",
        )

    private val ADULT_CONTAINS_TOKENS =
        listOf(
            "+18",
            "18+",
            "adulto",
            "adultos",
            "adult ",
            " adult",
            "xxx",
            "porno",
            "pornô",
            "porn",
            "erotic",
            "erótic",
            "playboy",
            "sextreme",
            "sex priv",
            "sexprive",
            "sexy hot",
            "sexyhot",
            "privê",
            "prive brasil",
            "venus tv",
            "canal venus",
            "hustler",
            "brazzers",
            "redtube",
            "xvideos",
            "xnxx",
            "xhamster",
            "pornhub",
            "spankbang",
            "chaturbate",
            "penthouse",
            "dorcel",
            "vivid tv",
            "vivid red",
            "blue hustler",
            "private tv",
            "manhandle",
            "hentai",
            "proibidao",
            "proibidão",
            "putaria",
            "hardcore xxx",
            "milf ",
            "nsfw",
        )

    fun isAdultContent(
        title: String,
        groupTitle: String = "",
        subdivision: String = "",
        streamUrl: String = "",
        synopsis: String = "",
    ): Boolean {
        val groupLower = groupTitle.trim().lowercase()
        val subLower = subdivision.trim().lowercase()
        if (groupLower in ADULT_CATEGORY_EXACT || subLower in ADULT_CATEGORY_EXACT) {
            return true
        }
        val combined = "$title $groupLower $subLower $streamUrl $synopsis".lowercase()
        if (ADULT_CONTAINS_TOKENS.any { combined.contains(it) }) {
            return true
        }
        // Check standalone word "sex" / "sexo" without false-positiving "Essex" or "Sussex"
        val tokens = combined.split(' ', '-', '_', '|', '/', '.', ':', '[', ']', '(', ')')
        return tokens.any { it == "sex" || it == "sexo" || it == "18+" || it == "+18" || it == "xxx" || it == "hot" }
    }

    fun isAdultItem(item: WatchMediaItem): Boolean =
        isAdultContent(
            title = item.title,
            groupTitle = item.groupTitle,
            subdivision = item.subdivision,
            streamUrl = item.streamUrl,
            synopsis = item.synopsis,
        )

    /**
     * SHA-256 salted hash for the 4-digit Parental Control PIN (never stored in plaintext).
     */
    fun hashParentalPin(pin: String): String {
        val normalized = pin.trim()
        val digest = MessageDigest.getInstance("SHA-256").digest("minhatv_parental_v1:$normalized".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyParentalPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank()) return false
        return hashParentalPin(pin).equals(storedHash, ignoreCase = true)
    }

    // Priority ranking for "Canais Mais Famosos" on the Home screen
    private val FAMOUS_CHANNEL_PATTERNS: List<Pair<String, Int>> =
        listOf(
            "globo" to 100,
            "sbt" to 96,
            "record" to 94,
            "band" to 92,
            "espn" to 90,
            "sportv" to 89,
            "premiere" to 88,
            "telecine" to 87,
            "hbo" to 86,
            "tnt sports" to 85,
            "tnt" to 84,
            "cnn brasil" to 83,
            "globonews" to 82,
            "megapix" to 80,
            "warner" to 79,
            "discovery" to 78,
            "cartoon network" to 77,
            "discovery kids" to 76,
            "disney" to 75,
            "combate" to 74,
            "cazetv" to 73,
            "cazétv" to 73,
            "jovem pan" to 72,
            "bandnews" to 71,
            "multishow" to 70,
            "gnt" to 69,
            "viva" to 68,
            "cinemax" to 67,
            "axn" to 66,
            "sony" to 65,
            "star channel" to 64,
            "universal" to 63,
            "history" to 62,
            "national geographic" to 61,
            "nat geo" to 61,
            "nickelodeon" to 60,
            "gloob" to 59,
            "redetv" to 58,
            "rede tv" to 58,
            "tv cultura" to 57,
            "cnn" to 56,
            "mtv" to 55,
            "paramount" to 54,
            "space" to 53,
        )

    fun famousChannelRank(title: String): Int {
        val lower = title.lowercase()
        var best = 0
        for ((pattern, rank) in FAMOUS_CHANNEL_PATTERNS) {
            if (lower.contains(pattern) && rank > best) {
                best = rank
            }
        }
        return best
    }
}
