package com.example.domain

import java.text.Normalizer
import java.util.Locale

/**
 * Smart content-aware categorizer for saved IPTV channels and VOD items.
 * Identifies the actual content (by channel/title identity, URL/VOD metadata, and cleaned group hints)
 * and consolidates items into clean, predictable folders so every channel doesn't spawn its own folder.
 */
object ContentCategorizer {

    const val FOLDER_OPEN_TV = "TV Aberta"
    const val FOLDER_MOVIES = "Filmes"
    const val FOLDER_SERIES = "Séries"
    const val FOLDER_SPORTS = "Esportes"
    const val FOLDER_NEWS = "Notícias"
    const val FOLDER_KIDS = "Infantil"
    const val FOLDER_DOCS = "Documentários"
    const val FOLDER_MUSIC = "Música"
    const val FOLDER_RELIGIOUS = "Religioso"
    const val FOLDER_VARIETY = "Variedades"
    const val FOLDER_ADULT = "Adulto"

    val CANONICAL_FOLDERS: List<String> =
        listOf(
            FOLDER_OPEN_TV,
            FOLDER_FILMS_ALIAS_REF,
            FOLDER_SERIES,
            FOLDER_SPORTS,
            FOLDER_NEWS,
            FOLDER_KIDS,
            FOLDER_DOCS,
            FOLDER_MUSIC,
            FOLDER_RELIGIOUS,
            FOLDER_VARIETY,
            FOLDER_ADULT,
        )

    private val ADULT_HINTS =
        listOf(
            "adulto", "adult", "+18", "18+", "xxx", "porn", "erotic", "sex ", "sexy",
            "playboy", "venus", "prive", "hustler", "brazzers", "proibido", "hot ",
        )

    private val SPORTS_HINTS =
        listOf(
            "espn", "sportv", "spor tv", "premiere", "combate", "bandsports", "band sports",
            "cazetv", "tnt sports", "fox sports", "dazn", "nosso futebol", "canal goat",
            "goltv", "nba", "nfl", "ufc", "formula 1", "f1 ", "futebol", "esporte", "sport",
            "tennis", "tenis", "luta", "fight", "bein", "eleven sports", "sport tv", "golf",
            "corrida", "motorsport", "olympic", "olimpic",
        )

    private val NEWS_HINTS =
        listOf(
            "globonews", "globo news", "cnn", "bandnews", "band news", "record news",
            "jovem pan", "jp news", "sbt news", "bmc news", "euronews", "bbc news",
            "bbc world", "france 24", "dw ", "bloomberg", "cnbc", "canal uol",
            "noticias", "noticia", "news", "jornalismo", "jornal", "economia", "tempo", "weather",
        )

    private val KIDS_HINTS =
        listOf(
            "gloob", "gloobinho", "cartoon", "disney", "nick", "nickelodeon", "discovery kids",
            "boomerang", "tooncast", "ra tim bum", "turma da monica", "kids", "infantil",
            "desenho", "anime", "crunchyroll", "baby tv", "zoomoo", "zoo moo", "nat geo kids",
            "dreamworks", "pixar", "animacao", "children", "junior", "looney", "peppa",
        )

    private val SERIES_CHANNEL_HINTS =
        listOf(
            "warner", "axn", "sony channel", "sony ", "star channel", "fx ", "universal tv",
            "tnt series", "canal viva", "viva ", "novela", "serie", "series", "a&e",
            "lifetime", "syfy", "amc", "cbs reality", "pluto tv series", "pluto tv novelas",
            "dorama", "k-drama", "sitcom", "seriado",
        )

    private val MOVIES_HINTS =
        listOf(
            "telecine", "hbo", "megapix", "cinemax", "space", "paramount", "studio universal",
            "tcm", "filmrise", "runtime", "cine ", "cinema", "filmes", "filme", "movie",
            "box brasil", "prime box", "canal brasil", "film&arts", "pluto tv cine",
            "pluto tv filmes", "pluto tv acao", "pluto tv terror", "pluto tv comedia",
            "pluto tv drama", "pluto tv classicos", "starz", "mgm", "lionsgate", "cinecanal",
            "golden", "hollywood", "classicos", "acao", "terror", "suspense", "comedia",
            "ficcao", "aventura", "drama", "romance", "lancamento",
        )

    private val DOCS_HINTS =
        listOf(
            "discovery", "national geographic", "nat geo", "natgeo", "history", "animal planet",
            "smithsonian", "arte 1", "arte1", "curta!", "curta ", "investigacao", "id ",
            "ciencia", "nature", "documentar", "doc ", "h2 ", "canal off", "woohoo",
            "fish tv", "canal rural", "terra viva", "agro", "geo ", "mundo", "historia",
        )

    private val MUSIC_HINTS =
        listOf(
            "mtv", "multishow", "canal bis", "bis ", "vh1", "trace", "stingray", "vevo",
            "music", "musica", "sertanej", "rock", "pop ", "hits", "clip", "radio",
            "fm ", "karaoke", "bossa", "pagode", "samba", "mpb",
        )

    private val RELIGIOUS_HINTS =
        listOf(
            "cancao nova", "aparecida", "rede vida", "redevida", "novo tempo", "rit ",
            "gospel", "igreja", "evang", "catolic", "religios", "biblia", "pai eterno",
            "boa vontade", "rede gospel", "tv mundial", "seculo 21", "evangelizar",
            "god", "jesus", "cristo", "fe ", "missa", "culto",
        )

    private val OPEN_TV_HINTS =
        listOf(
            "globo", "sbt", "record", "band ", "bandeirantes", "redetv", "rede tv",
            "tv cultura", "tv brasil", "tv gazeta", "gazeta", "canal futura", "futura",
            "meio norte", "tv diario", "tv aratu", "tv bahia", "eptv", "rpc ", "rbs ",
            "nsctv", "tv liberal", "tv anhanguera", "tv vanguarda", "tv tem", "tv tribuna",
            "tv ver", "tv ponta negra", "tv jangadeiro", "tv tambau", "tv alterosa",
            "tv paranaiba", "tv cidade", "tv aberta", "canais abertos", "aberto", "regional",
            "regionais", "rtp", "sic ", "tvi ",
        )

    private val VARIETY_HINTS =
        listOf(
            "gnt", "e! ", "food network", "home & health", "h&h", "hgtv", "tlc",
            "travel", "modo viagem", "sabor & arte", "comedy central", "tbs",
            "shoptime", "polishop", "tv senado", "tv camara", "tv justica", "tv escola",
            "univesp", "alesp", "assembleia", "entretenimento", "variedades", "variety",
            "humor", "lifestyle", "culinaria", "cooking", "reality", "talk", "educa",
            "cultura", "legislativ", "publico", "familia",
        )

    private val SEASON_EPISODE_REGEX = Regex("""\b(?:s\d{1,2}\s*e\d{1,3}|\d{1,2}x\d{1,2}|temporada\s*\d{1,2}|season\s*\d{1,2})\b""")
    private val VOD_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "mpg", "mpeg", "wmv")

    /**
     * Classifies a channel or VOD item into a clean, canonical folder based on its content.
     */
    fun categorize(
        name: String,
        rawGroup: String = "",
        url: String = "",
        tvgId: String = "",
        mediaTypeHint: VodMediaType? = null,
    ): String {
        val normName = normalizeForMatch(name)
        val normGroup = normalizeForMatch(stripNoisePrefixes(rawGroup))
        val normTvg = normalizeForMatch(tvgId)
        val urlLower = url.trim().lowercase(Locale.ROOT)
        val combinedAll = "$normName $normGroup $normTvg"

        // 1. Adult isolation first
        if (containsAnyHint(combinedAll, ADULT_HINTS)) {
            return FOLDER_ADULT
        }

        // 2. Explicit VOD Series / Movie detection
        val isVodUrl = isLikelyVodUrl(urlLower)
        if (mediaTypeHint == VodMediaType.SERIES ||
            urlLower.startsWith("stremio://series/") ||
            urlLower.contains("/series/") ||
            SEASON_EPISODE_REGEX.containsMatchIn(normName)
        ) {
            return if (containsAnyHint("$normName $normGroup", KIDS_HINTS)) FOLDER_KIDS else FOLDER_SERIES
        }

        if (mediaTypeHint == VodMediaType.MOVIE ||
            urlLower.startsWith("stremio://movie/") ||
            urlLower.contains("/movie/") ||
            isVodUrl
        ) {
            return when {
                containsAnyHint("$normName $normGroup", KIDS_HINTS) -> FOLDER_KIDS
                containsAnyHint("$normName $normGroup", DOCS_HINTS) -> FOLDER_DOCS
                else -> FOLDER_MOVIES
            }
        }

        // 3. Identify live channel content by CHANNEL NAME / TVG-ID FIRST (beats messy M3U group-titles!)
        val nameAndTvg = "$normName $normTvg"
        matchLiveBucket(nameAndTvg)?.let { return it }

        // 4. Fallback to cleaned group-title keywords
        if (normGroup.isNotBlank()) {
            matchLiveBucket(normGroup)?.let { return it }
        }

        // 5. Clean fallback folder (never scatter into random 1-item folders)
        return FOLDER_VARIETY
    }

    /**
     * Resolves the best folder inside a specific user playlist:
     * - If the user explicitly chose a target folder, uses it.
     * - Otherwise identifies the content and reuses the best matching existing folder in that
     *   playlist (e.g. "Meus Esportes" for an ESPN channel) before falling back to the clean canonical folder.
     */
    fun resolveFolderForPlaylist(
        name: String,
        rawGroup: String,
        url: String = "",
        tvgId: String = "",
        explicitTargetDivision: String? = null,
        existingPlaylistDivisions: List<String> = emptyList(),
        mediaTypeHint: VodMediaType? = null,
    ): String {
        val explicit = explicitTargetDivision?.replace("|", " ")?.trim()?.takeIf { it.isNotBlank() }
        if (explicit != null) return explicit

        val canonical = categorize(
            name = name,
            rawGroup = rawGroup,
            url = url,
            tvgId = tvgId,
            mediaTypeHint = mediaTypeHint,
        )

        if (existingPlaylistDivisions.isEmpty()) return canonical

        // Exact case-insensitive match with an existing playlist folder
        existingPlaylistDivisions.firstOrNull { it.trim().equals(canonical, ignoreCase = true) }
            ?.let { return it.trim() }

        // Semantic match with a user's existing custom folder (e.g. "Futebol" -> Esportes, "Cinema 4K" -> Filmes)
        existingPlaylistDivisions.firstOrNull { existing ->
            val existingCanonical = categorizeFolderName(existing)
            existingCanonical != null && existingCanonical.equals(canonical, ignoreCase = true)
        }?.let { return it.trim() }

        return canonical
    }

    /**
     * Maps a folder/division title (like "Meus Filmes 4K" or "Canais de Futebol") to its canonical
     * category bucket if recognizable, or null if it's a custom unrelated folder like "Favoritos".
     */
    fun categorizeFolderName(folderName: String): String? {
        val norm = normalizeForMatch(folderName)
        if (norm.isBlank()) return null
        return when {
            containsAnyHint(norm, ADULT_HINTS) -> FOLDER_ADULT
            containsAnyHint(norm, SPORTS_HINTS) -> FOLDER_SPORTS
            containsAnyHint(norm, NEWS_HINTS) -> FOLDER_NEWS
            containsAnyHint(norm, KIDS_HINTS) -> FOLDER_KIDS
            containsAnyHint(norm, RELIGIOUS_HINTS) -> FOLDER_RELIGIOUS
            containsAnyHint(norm, MUSIC_HINTS) -> FOLDER_MUSIC
            containsAnyHint(norm, DOCS_HINTS) -> FOLDER_DOCS
            containsAnyHint(norm, SERIES_CHANNEL_HINTS) -> FOLDER_SERIES
            containsAnyHint(norm, MOVIES_HINTS) -> FOLDER_MOVIES
            containsAnyHint(norm, OPEN_TV_HINTS) -> FOLDER_OPEN_TV
            containsAnyHint(norm, VARIETY_HINTS) -> FOLDER_VARIETY
            else -> null
        }
    }

    /**
     * Returns true if a stored customGroup looks like a raw/messy M3U import tag (e.g. "PT • Brasil;News",
     * "Sem grupo", "General", "BR | HD", "Undefined") rather than a clean organized folder.
     */
    fun isMessyOrGenericGroup(rawGroup: String): Boolean {
        val trimmed = rawGroup.trim()
        if (trimmed.isBlank()) return true
        val lower = normalizeForMatch(trimmed)
        if (lower in setOf("sem grupo", "geral", "general", "undefined", "outros", "other", "misc", "vod", "iptv", "canais", "channels", "brasil", "brazil", "br", "pt")) {
            return true
        }
        return trimmed.contains(';') ||
            trimmed.contains('|') ||
            trimmed.startsWith("PT •", ignoreCase = true) ||
            trimmed.startsWith("LEG •", ignoreCase = true) ||
            trimmed.startsWith("Outras Línguas", ignoreCase = true)
    }

    private fun matchLiveBucket(text: String): String? {
        if (text.isBlank()) return null
        return when {
            containsAnyHint(text, SPORTS_HINTS) -> FOLDER_SPORTS
            containsAnyHint(text, NEWS_HINTS) -> FOLDER_NEWS
            containsAnyHint(text, KIDS_HINTS) -> FOLDER_KIDS
            containsAnyHint(text, RELIGIOUS_HINTS) -> FOLDER_RELIGIOUS
            containsAnyHint(text, MUSIC_HINTS) -> FOLDER_MUSIC
            containsAnyHint(text, DOCS_HINTS) -> FOLDER_DOCS
            containsAnyHint(text, SERIES_CHANNEL_HINTS) -> FOLDER_SERIES
            containsAnyHint(text, MOVIES_HINTS) -> FOLDER_MOVIES
            containsAnyHint(text, OPEN_TV_HINTS) -> FOLDER_OPEN_TV
            containsAnyHint(text, VARIETY_HINTS) -> FOLDER_VARIETY
            else -> null
        }
    }

    private fun isLikelyVodUrl(urlLower: String): Boolean {
        if (urlLower.startsWith("magnet:") || urlLower.startsWith("stremio://")) return true
        val clean = urlLower.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('/', "").substringAfterLast('.', "")
        if (ext in VOD_EXTENSIONS) return true
        return urlLower.contains("/vod/") || urlLower.contains("/movie/") || urlLower.contains("/series/")
    }

    private fun stripNoisePrefixes(raw: String): String =
        raw.trim()
            .removePrefix("PT •")
            .removePrefix("LEG •")
            .removePrefix("Outras Línguas •")
            .replace(Regex("""^(?:BR|PT|PT-BR|BRA|BRAZIL|BRASIL)\s*[:|\-•/]\s*""", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun normalizeForMatch(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("""[._|/;:\-\[\]()]"""), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun containsAnyHint(normalizedText: String, hints: List<String>): Boolean {
        if (normalizedText.isBlank()) return false
        val padded = " $normalizedText "
        return hints.any { hint ->
            val h = hint.trim()
            if (h.length <= 3) {
                padded.contains(" $h ")
            } else {
                padded.contains(h)
            }
        }
    }

    private const val FOLDER_FILMS_ALIAS_REF = FOLDER_MOVIES
}
