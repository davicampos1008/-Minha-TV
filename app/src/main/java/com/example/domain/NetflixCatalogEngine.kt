package com.example.domain

import com.example.curation.IdentityResolver
import com.example.data.local.ChannelEntity
import com.example.data.local.ContentEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.ProfileMyListEntity
import com.example.data.local.ProfileWatchHistoryEntity
import com.example.data.local.TriageStreamRow
import com.example.data.local.UserProfileEntity
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.ContentKind
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus

enum class WatchMediaCategory(val label: String) {
    LIVE("Ao Vivo"),
    MOVIE("Filmes"),
    SERIES("Séries"),
}

enum class WatchSection(val label: String) {
    HOME("Início"),
    LIVE("Ao Vivo"),
    MOVIES("Filmes"),
    SERIES("Séries"),
    MY_LIST("Minha Lista"),
}

enum class WatchPlaylistType(val badge: String) {
    CUSTOM_PLAYLIST("Minha Playlist"),
    UNIFIED_CATALOG("Catálogo Único"),
    IMPORTED_SOURCE("Lista Importada"),
    CURATED_STUDIO("Curadoria"),
    VOD_SOURCE("VOD"),
}

/**
 * Represents ONE isolated playlist selectable at a time in the Netflix Watch UI.
 */
data class WatchPlaylistOption(
    val key: String, // e.g., "custom:1", "unified_catalog"
    val type: WatchPlaylistType,
    val id: Long,
    val name: String,
    val itemCount: Int,
    val liveCount: Int = 0,
    val moviesCount: Int = 0,
    val seriesCount: Int = 0,
)

/**
 * Represents one selectable playback server / mirror (or language variant) for a VOD title or channel.
 */
data class WatchServerOption(
    val id: String,
    val label: String,
    val streamUrl: String,
    val qualityBadge: String = "",
    val languageLabel: String = "",
    val userAgent: String = "",
    val referrer: String = "",
    val extraHeaders: Map<String, String> = emptyMap(),
    val fileIdx: Int? = null,
    val score: Double = 0.0,
    val vodId: Long? = null,
    val channelId: Long? = null,
)

data class WatchMediaItem(
    val itemKey: String,
    val category: WatchMediaCategory,
    val title: String,
    val seriesTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    val groupTitle: String,
    val subdivision: String = "",
    val posterUrl: String,
    val synopsis: String = "",
    val streamUrl: String,
    val userAgent: String = "",
    val referrer: String = "",
    val qualityBadge: String = "",
    val score: Double = 0.0,
    val latencyMs: Long? = null,
    val serverCount: Int = 1,
    val alternateServers: List<WatchServerOption> = emptyList(),
    val activeServerLabel: String = "",
    val languageBadge: String = "",
    val isLive: Boolean = false,
    val isFavorite: Boolean = false,
    val isInMyList: Boolean = false,
    val isVerifiedFunctional: Boolean = false,
    val isPortuguese: Boolean = false,
    val isSubtitled: Boolean = false,
    val tvgId: String = "",
    val rawExtinf: String = "",
    val channelId: Long? = null,
    val vodId: Long? = null,
    val contentId: Long? = null,
    val playlistId: Long? = null,
    val resumePositionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val effectiveSubdivision: String
        get() = subdivision.ifBlank { groupTitle.ifBlank { category.label } }

    val progressFraction: Float
        get() =
            if (durationMs > 0L && resumePositionMs > 0L) {
                (resumePositionMs.toFloat() / durationMs.toFloat()).coerceIn(0.02f, 0.99f)
            } else {
                0f
            }

    val episodeCode: String?
        get() =
            if (season != null || episode != null) {
                "T${(season ?: 1).toString().padStart(2, '0')}E${(episode ?: 1).toString().padStart(2, '0')}"
            } else {
                null
            }

    fun withServer(option: WatchServerOption): WatchMediaItem =
        copy(
            streamUrl = option.streamUrl,
            userAgent = option.userAgent.ifBlank { userAgent },
            referrer = option.referrer.ifBlank { referrer },
            qualityBadge = option.qualityBadge.ifBlank { qualityBadge },
            activeServerLabel = option.label,
            languageBadge = option.languageLabel.ifBlank { languageBadge },
            vodId = option.vodId ?: vodId,
            channelId = option.channelId ?: channelId,
        )
}

data class WatchSeriesGroup(
    val seriesKey: String,
    val title: String,
    val posterUrl: String,
    val groupTitle: String,
    val year: Int?,
    val synopsis: String,
    val qualityBadge: String,
    val score: Double,
    val seasons: Map<Int, List<WatchMediaItem>>,
    val representativeItem: WatchMediaItem,
) {
    val episodeCount: Int get() = seasons.values.sumOf { it.size }
    val seasonCount: Int get() = seasons.size
}

data class WatchShelf(
    val id: String,
    val title: String,
    val items: List<WatchMediaItem>,
    val isLandscape: Boolean = false,
)

data class NetflixCatalogSnapshot(
    val availablePlaylists: List<WatchPlaylistOption> = emptyList(),
    val activePlaylist: WatchPlaylistOption? = null,
    val sourceLabel: String = "Nenhuma playlist selecionada",
    val heroItem: WatchMediaItem? = null,
    val continueWatching: List<WatchMediaItem> = emptyList(),
    val myListItems: List<WatchMediaItem> = emptyList(),
    val topTenItems: List<WatchMediaItem> = emptyList(),
    val famousLiveChannels: List<WatchMediaItem> = emptyList(),
    val movieReleases: List<WatchMediaItem> = emptyList(),
    val seriesReleases: List<WatchSeriesGroup> = emptyList(),
    val allCategoryCounts: List<Pair<String, Int>> = emptyList(),
    val liveCategoryCounts: List<Pair<String, Int>> = emptyList(),
    val movieCategoryCounts: List<Pair<String, Int>> = emptyList(),
    val seriesCategoryCounts: List<Pair<String, Int>> = emptyList(),
    val liveChannels: List<WatchMediaItem> = emptyList(),
    val movies: List<WatchMediaItem> = emptyList(),
    val seriesGroups: List<WatchSeriesGroup> = emptyList(),
    val allItems: List<WatchMediaItem> = emptyList(),
    val shelves: List<WatchShelf> = emptyList(),
    val liveShelves: List<WatchShelf> = emptyList(),
    val movieShelves: List<WatchShelf> = emptyList(),
    val seriesShelves: List<WatchShelf> = emptyList(),
    val totalRawEntries: Int = 0,
    val filteredOutByRulesCount: Int = 0,
    val verifiedFunctionalCount: Int = 0,
    val isFromStockCache: Boolean = false,
)

/**
 * Builds the Netflix-style streaming catalog with strict separation:
 * - Live TV ("Ao Vivo") = IPTV channels organized in commercial Brazilian IPTV categories
 *   (Canais Abertos, Filmes & Séries, Esportes, Notícias, Infantil & Animação, Documentários, etc.).
 * - Movies & Series ("Filmes" / "Séries") = real on-demand VOD movies & series (never live .m3u8 TV channels),
 *   automatically grouping multiple servers/mirrors of the same title into `alternateServers`.
 * - Zero Regex / ICU MatcherNative allocations in hot paths to prevent Android OOM crashes.
 */
object NetflixCatalogEngine {
    const val KEY_UNIFIED_CATALOG = "unified_catalog"
    const val KEY_CURATED = "curated"
    const val KEY_VOD = "vod"

    fun customPlaylistKey(playlistId: Long): String = "custom:$playlistId"
    fun importedSourceKey(sourceId: Long): String = "source:$sourceId"

    private val ADULT_KEYWORDS =
        listOf(
            "adulto", "adult", "+18", "18+", "xxx", "porn", "erotic", "erótico", "erotico",
            "sex", "playboy", "venus", "privê", "prive", "hustler", "brazzers", "hot ", "proibido",
        )

    private val KIDS_KEYWORDS =
        listOf(
            "kids", "infantil", "desenho", "anime", "cartoon", "disney", "pixar", "nick",
            "gloob", "discovery kids", "família", "familia", "animação", "animacao",
        )

    private val VOD_FILE_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "mpg", "mpeg", "wmv")

    private val SERIES_STRIP_TOKENS =
        setOf("fhd", "uhd", "hd", "sd", "4k", "1080p", "720p", "480p", "dub", "leg", "dublado", "legendado", "pt", "pt-br")

    // Commercial Brazilian IPTV box category classification hints (for Live TV channels)
    private val IPTV_OPEN_TV_HINTS =
        listOf(
            "globo", "sbt", "record", "band", "redetv", "rede tv", "tv cultura", "tv brasil",
            "gazeta", "tv aparecida", "rede vida", "redevida", "tv câmara", "tv camara", "tv senado",
            "canal futura", "futura", "meio norte", "tv diário", "tv diario", "tv aratu", "tv bahia",
        )
    private val IPTV_MOVIES_SERIES_HINTS =
        listOf(
            "telecine", "megapix", "cinemax", "hbo", "tnt ", "space", "paramount", "studio universal",
            "universal", "syfy", "amc", "filmrise", "runtime", "cine ", "filmes", "movie", "cinema",
            "tcm", "sony", "axn", "warner", "star channel", "fx ", "clássicos", "classicos",
            "série", "serie", "novela", "pluto tv cine", "pluto tv filmes", "pluto tv séries",
        )
    private val IPTV_SPORTS_HINTS =
        listOf(
            "sport", "esporte", "espn", "premiere", "combate", "band sports", "bandsports",
            "cazétv", "cazetv", "nosso futebol", "fox sports", "dazn", "futebol", "ufc", "nba",
            "nfl", "tnt sports", "gol ", "pluto tv esportes", "canal goat",
        )
    private val IPTV_NEWS_HINTS =
        listOf(
            "news", "notícia", "noticia", "jornal", "cnn", "globonews", "bandnews", "record news",
            "jovem pan", "jp news", "bmc news", "euronews", "bbc", "france 24", "dw ", "bloomberg",
            "sbt news", "canal uol",
        )
    private val IPTV_KIDS_HINTS =
        listOf(
            "kids", "infantil", "cartoon", "disney", "nick", "gloob", "tooncast", "boomerang",
            "discovery kids", "animação", "animacao", "anime", "desenho", "tv rá tim bum", "ra tim bum",
            "pluto tv kids", "pluto tv junior", "pluto tv anime", "turma da mônica",
        )
    private val IPTV_DOC_HINTS =
        listOf(
            "discovery", "national geographic", "nat geo", "natgeo", "history", "animal planet",
            "documentár", "documentar", "curta!", "arte 1", "smithsonian", "h&h", "tlc",
            "investigação", "investigacao", "id ", "ciência", "ciencia", "nature",
        )
    private val IPTV_MUSIC_HINTS =
        listOf(
            "music", "música", "musica", "mtv", "multishow", "bis", "vh1", "trace", "stingray",
            "sertanej", "rock", "pop", "hits", "vevo", "radio", "rádio", "fm ", "clip",
        )
    private val IPTV_RELIGIOUS_HINTS =
        listOf(
            "gospel", "igreja", "canção nova", "cancao nova", "novo tempo", "rit ", "evang",
            "católic", "catolic", "religios", "bíblia", "biblia", "pai eterno", "aparecida",
            "boa vontade", "mundial", "universal", "fé ", "god", "jesus", "cristo",
        )
    private val IPTV_PORTUGAL_HINTS =
        listOf(
            "rtp ", "rtp1", "rtp2", "rtp3", "sic ", "tvi ", "porto canal", "cmtv", "sport tv",
            "portugal", "açores", "madeira", "kuriakos",
        )
    private val IPTV_PUBLIC_EDU_HINTS =
        listOf(
            "tv justiça", "tv justica", "tv senado", "tv câmara", "tv camara", "tv escola",
            "univesp", "universit", "educa", "assembleia", "alsp", "alesp", "nbr", "legislativ",
            "públic", "public", "cultura",
        )
    private val IPTV_REGIONAL_BR_HINTS =
        listOf(
            "são paulo", "sao paulo", "rio de janeiro", "minas gerais", "bahia", "paraná", "parana",
            "ceará", "ceara", "pernambuco", "amaz", "gaúcha", "gaucha", "catarina", "goiás", "goias",
            "nordeste", "sul ", "norte ", "interior", "litoral", "tv ver", "tv liberal", "tv anhanguera",
            "eptv", "rpc ", "rbs ", "nsctv", "tv vanguarda", "tv tem", "tv tribuna", "br-sp", "br-rj", "br-mg",
        )

    /**
     * Commercial Brazilian IPTV-style category organizer ("como as listas de IPTV vendidas organizam").
     * Keeps live TV organized into clean, familiar Brazilian IPTV sections.
     */
    fun normalizeIptvBoxCategory(
        name: String,
        rawGroup: String,
        preserveCustomName: Boolean = false,
    ): String {
        val trimmed = rawGroup.trim()
        if (preserveCustomName && trimmed.isNotBlank()) return trimmed

        val cleanedGroup = stripLangPrefixes(trimmed)
        val nameLower = name.lowercase()
        val hay = "$nameLower ${cleanedGroup.lowercase()}"

        return when {
            IPTV_PORTUGAL_HINTS.any { hay.contains(it) } -> "Portugal"
            IPTV_SPORTS_HINTS.any { nameLower.contains(it) } -> "Esportes"
            IPTV_NEWS_HINTS.any { nameLower.contains(it) } -> "Notícias"
            IPTV_KIDS_HINTS.any { nameLower.contains(it) } -> "Infantil & Animação"
            IPTV_MOVIES_SERIES_HINTS.any { nameLower.contains(it) } -> "Filmes & Séries"
            IPTV_DOC_HINTS.any { nameLower.contains(it) } -> "Documentários"
            IPTV_MUSIC_HINTS.any { nameLower.contains(it) } -> "Música"
            IPTV_RELIGIOUS_HINTS.any { nameLower.contains(it) } -> "Religioso"
            IPTV_OPEN_TV_HINTS.any { nameLower.contains(it) } -> "Canais Abertos"
            IPTV_PUBLIC_EDU_HINTS.any { nameLower.contains(it) } -> "Educação & TV Pública"
            IPTV_SPORTS_HINTS.any { hay.contains(it) } -> "Esportes"
            IPTV_NEWS_HINTS.any { hay.contains(it) } -> "Notícias"
            IPTV_KIDS_HINTS.any { hay.contains(it) } -> "Infantil & Animação"
            IPTV_MOVIES_SERIES_HINTS.any { hay.contains(it) } -> "Filmes & Séries"
            IPTV_DOC_HINTS.any { hay.contains(it) } -> "Documentários"
            IPTV_MUSIC_HINTS.any { hay.contains(it) } -> "Música"
            IPTV_RELIGIOUS_HINTS.any { hay.contains(it) } -> "Religioso"
            IPTV_OPEN_TV_HINTS.any { hay.contains(it) } -> "Canais Abertos"
            IPTV_PUBLIC_EDU_HINTS.any { hay.contains(it) } -> "Educação & TV Pública"
            IPTV_REGIONAL_BR_HINTS.any { hay.contains(it) } -> "Regionais BR"
            else -> normalizeSubdivision(cleanedGroup, WatchMediaCategory.LIVE, preserveCustomName = false)
        }
    }

    /**
     * Normalizes messy M3U/VOD group-title values into crisp Portuguese subdivisions.
     */
    fun normalizeSubdivision(
        rawGroup: String,
        category: WatchMediaCategory,
        preserveCustomName: Boolean = false,
    ): String {
        val trimmed = rawGroup.trim()
        if (preserveCustomName && trimmed.isNotBlank()) {
            return trimmed
        }
        val withoutLangPrefix = stripLangPrefixes(trimmed)

        val primaryToken =
            withoutLangPrefix
                .split(';', '|', '/')
                .map { it.trim() }
                .firstOrNull {
                    it.isNotBlank() &&
                        !it.equals("undefined", ignoreCase = true) &&
                        !it.equals("general", ignoreCase = true)
                }
                ?: withoutLangPrefix.split(';', '|', '/').firstOrNull()?.trim().orEmpty()

        val lower = primaryToken.lowercase()
        return when {
            lower.isBlank() || lower == "undefined" || lower == "sem grupo" || lower == "geral" || lower == "general" ->
                when (category) {
                    WatchMediaCategory.MOVIE -> "Filmes"
                    WatchMediaCategory.SERIES -> "Séries"
                    WatchMediaCategory.LIVE -> "Canais Abertos"
                }
            lower in setOf("movies", "movie", "cinema", "filmes", "filme", "films") ->
                if (category == WatchMediaCategory.LIVE) "Filmes & Séries" else "Filmes"
            lower in setOf("series", "séries", "tv shows", "shows", "novelas") ->
                if (category == WatchMediaCategory.LIVE) "Filmes & Séries" else "Séries"
            lower in setOf("sports", "sport", "esportes", "esporte") -> "Esportes"
            lower in setOf("news", "notícias", "noticias", "jornalismo") -> "Notícias"
            lower in setOf("animation", "animação", "animacao", "anime", "animes", "cartoons") -> "Infantil & Animação"
            lower in setOf("kids", "infantil", "children", "family", "família", "familia") -> "Infantil & Animação"
            lower in setOf("documentary", "documentaries", "documentários", "documentarios") -> "Documentários"
            lower in setOf("classic", "classics", "clássicos", "classicos") -> "Clássicos"
            lower in setOf("entertainment", "entretenimento", "variedades", "variety") -> "Entretenimento & Variedades"
            lower in setOf("music", "música", "musica") -> "Música"
            lower in setOf("comedy", "comédia", "comedia") -> "Comédia"
            lower in setOf("action", "ação", "acao") -> "Ação & Aventura"
            lower in setOf("horror", "terror") -> "Terror & Suspense"
            lower in setOf("religious", "religioso", "religião", "religiao") -> "Religioso"
            lower in setOf("education", "educação", "educacao", "culture", "cultura") -> "Educação & TV Pública"
            lower in setOf("business", "economia", "negócios") -> "Notícias"
            lower in setOf("lifestyle", "estilo de vida", "cooking", "culinária") -> "Entretenimento & Variedades"
            lower in setOf("science", "ciência", "ciencia", "tech", "tecnologia") -> "Documentários"
            lower in setOf("travel", "viagem", "viagens") -> "Entretenimento & Variedades"
            lower in setOf("weather", "clima", "tempo") -> "Notícias"
            lower in setOf("legislative", "legislativo", "public", "público") -> "Educação & TV Pública"
            else -> primaryToken.replaceFirstChar { it.uppercase() }
        }
    }

    /**
     * Dedicated categorizer for VOD Movies (strictly separated from Live TV channel categories).
     */
    fun normalizeVodMovieCategory(
        title: String,
        rawGroup: String,
        synopsis: String = "",
    ): String {
        if (AdultContentDetector.isAdultContent(title = title, groupTitle = rawGroup, synopsis = synopsis)) {
            return "Adulto (+18)"
        }
        val cleaned = stripLangPrefixes(rawGroup)
        val hay = "$cleaned $title $synopsis".lowercase()
        return when {
            hay.contains("lançamento") || hay.contains("lancamento") || hay.contains("estreia") || hay.contains("2025") || hay.contains("2026") -> "Lançamentos"
            hay.contains("terror") || hay.contains("horror") || hay.contains("suspense") || hay.contains("thriller") -> "Terror & Suspense"
            hay.contains("ação") || hay.contains("acao") || hay.contains("action") || hay.contains("aventura") || hay.contains("adventure") || hay.contains("guerra") -> "Ação & Aventura"
            hay.contains("comédia") || hay.contains("comedia") || hay.contains("comedy") || hay.contains("humor") -> "Comédia"
            hay.contains("ficção") || hay.contains("ficcao") || hay.contains("sci-fi") || hay.contains("fantasia") || hay.contains("fantasy") || hay.contains("marvel") || hay.contains("dc ") -> "Ficção & Fantasia"
            hay.contains("animação") || hay.contains("animacao") || hay.contains("animation") || hay.contains("infantil") || hay.contains("kids") || hay.contains("disney") || hay.contains("pixar") -> "Animação & Família"
            hay.contains("romance") || hay.contains("romântic") || hay.contains("romantic") -> "Romance"
            hay.contains("crime") || hay.contains("policial") || hay.contains("máfia") || hay.contains("mafia") -> "Crime & Policial"
            hay.contains("documentár") || hay.contains("documentar") || hay.contains("documentary") -> "Documentários"
            hay.contains("nacional") || hay.contains("brasil") -> "Filmes Nacionais"
            hay.contains("clássic") || hay.contains("classic") || hay.contains("retrô") || hay.contains("retro") -> "Clássicos"
            hay.contains("drama") -> "Drama"
            else -> {
                val base = normalizeSubdivision(cleaned, WatchMediaCategory.MOVIE, preserveCustomName = false)
                if (base.equals("Canais Abertos", ignoreCase = true) || base.equals("Filmes & Séries", ignoreCase = true)) {
                    "Filmes Gerais"
                } else {
                    base
                }
            }
        }
    }

    /**
     * Dedicated categorizer for VOD Series (strictly separated from Live TV and Movie categories).
     */
    fun normalizeVodSeriesCategory(
        title: String,
        rawGroup: String,
        synopsis: String = "",
    ): String {
        if (AdultContentDetector.isAdultContent(title = title, groupTitle = rawGroup, synopsis = synopsis)) {
            return "Adulto (+18)"
        }
        val cleaned = stripLangPrefixes(rawGroup)
        val hay = "$cleaned $title $synopsis".lowercase()
        return when {
            hay.contains("anime") || hay.contains("animação") || hay.contains("animacao") || hay.contains("desenho") -> "Animes & Animação"
            hay.contains("dorama") || hay.contains("k-drama") || hay.contains("kdrama") || hay.contains("corean") || hay.contains("asiátic") -> "Doramas & Asiáticas"
            hay.contains("novela") || hay.contains("telenovela") -> "Novelas"
            hay.contains("reality") || hay.contains("documentár") || hay.contains("documentar") -> "Reality & Documental"
            hay.contains("infantil") || hay.contains("kids") || hay.contains("família") || hay.contains("familia") -> "Séries Infantis"
            hay.contains("terror") || hay.contains("horror") || hay.contains("suspense") || hay.contains("thriller") -> "Suspense & Terror"
            hay.contains("ação") || hay.contains("acao") || hay.contains("action") || hay.contains("aventura") -> "Ação & Aventura"
            hay.contains("comédia") || hay.contains("comedia") || hay.contains("sitcom") || hay.contains("comedy") -> "Comédia"
            hay.contains("ficção") || hay.contains("ficcao") || hay.contains("sci-fi") || hay.contains("fantasia") -> "Ficção & Fantasia"
            hay.contains("crime") || hay.contains("policial") || hay.contains("investiga") -> "Crime & Investigação"
            hay.contains("drama") || hay.contains("romance") -> "Drama & Romance"
            else -> {
                val base = normalizeSubdivision(cleaned, WatchMediaCategory.SERIES, preserveCustomName = false)
                if (base.equals("Canais Abertos", ignoreCase = true) || base.equals("Filmes & Séries", ignoreCase = true)) {
                    "Séries Gerais"
                } else {
                    base
                }
            }
        }
    }

    private fun stripLangPrefixes(raw: String): String =
        raw.trim()
            .removePrefix("PT •")
            .removePrefix("LEG •")
            .removePrefix("Outras Línguas •")
            .trim()

    fun buildCatalog(
        activeProfile: UserProfileEntity?,
        selectedPlaylistKey: String?,
        customPlaylists: List<CustomPlaylistEntity>,
        allPlaylistEntries: List<PlaylistEntryWithChannel>,
        importedSources: List<PlaylistSourceEntity>,
        allChannels: List<ChannelEntity>,
        allVodItems: List<VodItemEntity>,
        curatedContents: List<ContentEntity>,
        triageStreams: List<TriageStreamRow>,
        myList: List<ProfileMyListEntity>,
        watchHistory: List<ProfileWatchHistoryEntity>,
        vodSources: List<VodSourceEntity> = emptyList(),
    ): NetflixCatalogSnapshot {
        val isKids = activeProfile?.isKids == true
        val myListKeys = myList.map { it.itemKey }.toSet()
        val historyByKey = watchHistory.associateBy { it.itemKey }
        val sourcesById = importedSources.associateBy { it.id }
        val vodSourcesById = vodSources.associateBy { it.id }

        val options = ArrayList<WatchPlaylistOption>()
        val entriesByPlaylist = allPlaylistEntries.groupBy { it.playlistId }
        customPlaylists.forEach { pl ->
            val plEntries = entriesByPlaylist[pl.id].orEmpty()
            var plLive = 0
            var plMovies = 0
            var plSeries = 0
            plEntries.forEach { entry ->
                val effUrl = entry.bestUrl.ifBlank { entry.url }
                when (classifyMedia(entry.customName, entry.customGroup, effUrl).category) {
                    WatchMediaCategory.LIVE -> plLive++
                    WatchMediaCategory.MOVIE -> plMovies++
                    WatchMediaCategory.SERIES -> plSeries++
                }
            }
            options +=
                WatchPlaylistOption(
                    key = customPlaylistKey(pl.id),
                    type = WatchPlaylistType.CUSTOM_PLAYLIST,
                    id = pl.id,
                    name = pl.name,
                    itemCount = plEntries.size,
                    liveCount = plLive,
                    moviesCount = plMovies,
                    seriesCount = plSeries,
                )
        }

        val playableVods =
            allVodItems.filter { vod ->
                val isOnlineResolvable =
                    StremioOnlineResolver.isStremioVirtualUrl(vod.url) ||
                        vod.url.startsWith("magnet:", ignoreCase = true)
                val isDirect = vod.linkKind == VodLinkKind.DIRECT_STREAM
                (isOnlineResolvable || isDirect) &&
                    !isLiveIptvUrlMistakenlyInVod(vod.url, vod.sourceId, vod.year, vod.seasonEpisode)
            }
        val channelsBySource = allChannels.groupBy { it.sourceId }

        val preferredKey = activeProfile?.preferredPlaylistId?.let { customPlaylistKey(it) }
        val activeOption: WatchPlaylistOption? =
            options.firstOrNull { it.key == selectedPlaylistKey }
                ?: options.firstOrNull { it.key == preferredKey }
                ?: options.firstOrNull { it.itemCount > 0 }
                ?: options.firstOrNull()

        if (activeOption == null) {
            return NetflixCatalogSnapshot(
                availablePlaylists = emptyList(),
                activePlaylist = null,
                sourceLabel = "Crie sua primeira playlist",
            )
        }

        var rawCount = 0
        var filteredByRules = 0
        val rawItems = ArrayList<WatchMediaItem>()

        fun passesKidsFilter(title: String, group: String): Boolean {
            if (!isKids) return true
            val combined = "$title $group".lowercase()
            return ADULT_KEYWORDS.none { combined.contains(it) }
        }

        fun appendChannel(ch: ChannelEntity, keyPrefix: String, sourceHint: String) {
            if (ch.curationStatus == CurationStatus.NOT_WORKING ||
                ch.securityLevel == SecurityLevel.DANGEROUS ||
                ch.status == ChannelStatus.OFFLINE ||
                ch.status == ChannelStatus.UNVERIFIABLE
            ) {
                filteredByRules++
                return
            }
            if (!passesKidsFilter(ch.name, ch.groupTitle)) {
                filteredByRules++
                return
            }
            val effectiveUrl = ch.bestUrl.ifBlank { ch.url }
            // Never allow Russian/Cyrillic TV unless explicitly dubbed in Portuguese
            if (StreamLanguageClassifier.isRussianWithoutPortugueseDub(
                    name = ch.name,
                    groupTitle = ch.groupTitle,
                    tvgId = ch.tvgId,
                    rawExtinf = ch.rawExtinf,
                    url = effectiveUrl,
                )
            ) {
                filteredByRules++
                return
            }
            val itemKey = "$keyPrefix:ch:${ch.id}"
            val history = historyByKey[itemKey] ?: historyByKey["ch:${ch.id}"]
            val classification = classifyMedia(ch.name, ch.groupTitle, effectiveUrl, sourceHint)
            val lang =
                StreamLanguageClassifier.classify(
                    name = ch.name,
                    groupTitle = ch.groupTitle,
                    tvgId = ch.tvgId,
                    rawExtinf = ch.rawExtinf,
                    url = effectiveUrl,
                    sourceHint = sourceHint,
                )
            val subdivision =
                when (classification.category) {
                    WatchMediaCategory.LIVE ->
                        if (AdultContentDetector.isAdultContent(ch.name, ch.groupTitle, streamUrl = effectiveUrl)) {
                            "Adulto (+18)"
                        } else {
                            normalizeIptvBoxCategory(ch.name, ch.groupTitle, preserveCustomName = false)
                        }
                    WatchMediaCategory.MOVIE -> normalizeVodMovieCategory(ch.name, ch.groupTitle)
                    WatchMediaCategory.SERIES -> normalizeVodSeriesCategory(ch.name, ch.groupTitle)
                }
            val isVerified = ch.status == ChannelStatus.ONLINE || ch.curationStatus == CurationStatus.ADDED
            val sourceLabel = sourcesById[ch.sourceId]?.name?.ifBlank { "Servidor IPTV" } ?: "Servidor IPTV"
            val qBadge = buildQualityBadge(ch.resolution, ch.name)
            val langBadge = buildLanguageBadge(lang, ch.name)
            rawItems +=
                WatchMediaItem(
                    itemKey = itemKey,
                    category = classification.category,
                    title = ch.name,
                    seriesTitle = classification.seriesTitle,
                    season = classification.season,
                    episode = classification.episode,
                    year = classification.year,
                    groupTitle = subdivision,
                    subdivision = subdivision,
                    posterUrl = ch.logoUrl,
                    streamUrl = effectiveUrl,
                    userAgent = ch.userAgent,
                    referrer = ch.referrer,
                    qualityBadge = qBadge,
                    score = ch.score + (if (isVerified) 25.0 else 0.0),
                    latencyMs = ch.latencyMs,
                    activeServerLabel = sourceLabel,
                    languageBadge = langBadge,
                    isLive = classification.category == WatchMediaCategory.LIVE,
                    isFavorite = ch.isFavorite,
                    isInMyList = itemKey in myListKeys || "ch:${ch.id}" in myListKeys,
                    isVerifiedFunctional = isVerified,
                    isPortuguese = lang.isPortuguese,
                    isSubtitled = lang.isSubtitled,
                    tvgId = ch.tvgId,
                    rawExtinf = ch.rawExtinf,
                    channelId = ch.id,
                    resumePositionMs = history?.positionMs ?: 0L,
                    durationMs = history?.durationMs ?: 0L,
                )
        }

        fun appendCuratedContent(streamsByContent: Map<Long, List<TriageStreamRow>>) {
            curatedContents.forEach { content ->
                val streams = streamsByContent[content.id].orEmpty()
                rawCount += streams.size.coerceAtLeast(1)
                val playable = streams.filter { s -> s.status != StreamStatus.DEAD && s.decision != StreamDecision.KILL }
                if (playable.isEmpty()) {
                    filteredByRules++
                    return@forEach
                }
                if (!passesKidsFilter(content.title, content.groupTitle)) {
                    filteredByRules++
                    return@forEach
                }
                val rankedPlayable =
                    playable.sortedWith(
                        compareByDescending<TriageStreamRow> { it.decision == StreamDecision.KEEP }
                            .thenByDescending { content.preferredServerId != null && it.serverId == content.preferredServerId }
                            .thenByDescending { it.status == StreamStatus.OK }
                            .thenByDescending { it.score }
                    )
                val best = rankedPlayable.first()
                val category =
                    when (content.kind) {
                        ContentKind.MOVIE -> WatchMediaCategory.MOVIE
                        ContentKind.SERIES, ContentKind.EPISODE -> WatchMediaCategory.SERIES
                        ContentKind.CHANNEL -> WatchMediaCategory.LIVE
                    }
                val itemKey = "curated:${content.id}"
                val history = historyByKey[itemKey]
                val qualityBadge =
                    when {
                        (best.height ?: 0) >= 2160 -> "4K"
                        (best.height ?: 0) >= 1080 -> "FHD"
                        (best.height ?: 0) >= 720 -> "HD"
                        else -> buildQualityBadge("", content.title)
                    }
                val effectiveGroup = content.groupTitle.ifBlank { best.groupTitle.ifBlank { category.label } }
                val subdivision =
                    when (category) {
                        WatchMediaCategory.LIVE ->
                            if (AdultContentDetector.isAdultContent(content.title, effectiveGroup)) "Adulto (+18)"
                            else normalizeIptvBoxCategory(content.title, effectiveGroup, preserveCustomName = false)
                        WatchMediaCategory.MOVIE -> normalizeVodMovieCategory(content.title, effectiveGroup, content.plot)
                        WatchMediaCategory.SERIES -> normalizeVodSeriesCategory(content.title, effectiveGroup, content.plot)
                    }
                val lang =
                    StreamLanguageClassifier.classify(
                        name = content.title,
                        groupTitle = effectiveGroup,
                        url = best.resolvedUrl.ifBlank { best.rawUrl },
                        sourceHint = best.serverLabel,
                    )
                val isVerified = best.status == StreamStatus.OK || best.decision == StreamDecision.KEEP
                val curatedServers =
                    rankedPlayable.mapIndexed { idx, row ->
                        WatchServerOption(
                            id = "curated_srv_${row.streamId}",
                            label = row.serverLabel.ifBlank { "Servidor ${idx + 1}" },
                            streamUrl = row.resolvedUrl.ifBlank { row.rawUrl },
                            qualityBadge =
                                when {
                                    (row.height ?: 0) >= 2160 -> "4K"
                                    (row.height ?: 0) >= 1080 -> "FHD"
                                    (row.height ?: 0) >= 720 -> "HD"
                                    else -> ""
                                },
                            languageLabel = buildLanguageBadge(lang, row.rawTitle),
                            score = row.score,
                        )
                    }.distinctBy { it.streamUrl }
                rawItems +=
                    WatchMediaItem(
                        itemKey = itemKey,
                        category = category,
                        title = content.title,
                        seriesTitle = if (category == WatchMediaCategory.SERIES) extractSeriesTitle(content.title) else null,
                        season = content.season,
                        episode = content.episode,
                        year = content.year,
                        groupTitle = effectiveGroup,
                        subdivision = subdivision,
                        posterUrl = content.poster,
                        synopsis = content.plot,
                        streamUrl = best.resolvedUrl.ifBlank { best.rawUrl },
                        qualityBadge = qualityBadge,
                        score = best.score + (if (isVerified) 25.0 else 0.0),
                        latencyMs = best.latencyMs,
                        serverCount = curatedServers.size.coerceAtLeast(1),
                        alternateServers = curatedServers,
                        activeServerLabel = curatedServers.firstOrNull()?.label.orEmpty(),
                        languageBadge = buildLanguageBadge(lang, content.title),
                        isLive = category == WatchMediaCategory.LIVE,
                        isInMyList = itemKey in myListKeys,
                        isVerifiedFunctional = isVerified,
                        isPortuguese = lang.isPortuguese,
                        isSubtitled = lang.isSubtitled,
                        contentId = content.id,
                        resumePositionMs = history?.positionMs ?: 0L,
                        durationMs = history?.durationMs ?: 0L,
                    )
            }
        }

        fun appendPlayableVods() {
            playableVods.forEach { vod ->
                if (vod.securityLevel == SecurityLevel.DANGEROUS) {
                    filteredByRules++
                    return@forEach
                }
                if (!passesKidsFilter(vod.title, vod.category)) {
                    filteredByRules++
                    return@forEach
                }
                if (StreamLanguageClassifier.isRussianWithoutPortugueseDub(
                        name = "${vod.title} ${vod.rawTitle}",
                        groupTitle = vod.category,
                        tvgId = "",
                        rawExtinf = "",
                        url = vod.url,
                    )
                ) {
                    filteredByRules++
                    return@forEach
                }
                val itemKey = "vod:${vod.id}"
                val history = historyByKey[itemKey]
                val se = parseSeasonEpisode(vod.seasonEpisode.ifBlank { vod.rawTitle })
                val category =
                    when {
                        vod.mediaType == VodMediaType.SERIES || se != null -> WatchMediaCategory.SERIES
                        else -> WatchMediaCategory.MOVIE
                    }
                val effectiveGroup = vod.category.ifBlank { "VOD" }
                val subdivision =
                    when (category) {
                        WatchMediaCategory.SERIES -> normalizeVodSeriesCategory(vod.title, effectiveGroup, vod.synopsis)
                        else -> normalizeVodMovieCategory(vod.title, effectiveGroup, vod.synopsis)
                    }
                val sourceName = vodSourcesById[vod.sourceId]?.name?.ifBlank { "Servidor VOD" } ?: "Servidor VOD"
                val lang =
                    StreamLanguageClassifier.classify(
                        name = "${vod.title} ${vod.rawTitle} ${vod.quality}",
                        groupTitle = effectiveGroup,
                        url = vod.url,
                        sourceHint = sourceName,
                    )
                val qBadge = vod.quality.ifBlank { buildQualityBadge("", vod.rawTitle) }
                val langBadge = buildLanguageBadge(lang, "${vod.rawTitle} ${vod.quality}")
                rawItems +=
                    WatchMediaItem(
                        itemKey = itemKey,
                        category = category,
                        title = vod.title,
                        seriesTitle = if (category == WatchMediaCategory.SERIES) extractSeriesTitle(vod.title) else null,
                        season = se?.first,
                        episode = se?.second,
                        year = vod.year.toIntOrNull(),
                        groupTitle = effectiveGroup,
                        subdivision = subdivision,
                        posterUrl = vod.posterUrl,
                        synopsis = vod.synopsis,
                        streamUrl = vod.url,
                        userAgent = vod.userAgent,
                        referrer = vod.referrer,
                        qualityBadge = qBadge,
                        score = 80.0 + (if (qBadge.contains("1080") || qBadge.contains("4K")) 8.0 else 0.0),
                        activeServerLabel = sourceName,
                        languageBadge = langBadge,
                        isLive = false,
                        isInMyList = itemKey in myListKeys,
                        isVerifiedFunctional = true,
                        isPortuguese = lang.isPortuguese,
                        isSubtitled = lang.isSubtitled || true, // VODs support built-in multi-language OpenSubtitles
                        vodId = vod.id,
                        resumePositionMs = history?.positionMs ?: 0L,
                        durationMs = history?.durationMs ?: 0L,
                    )
            }
        }

        when (activeOption.type) {
            WatchPlaylistType.CUSTOM_PLAYLIST -> {
                val entries = entriesByPlaylist[activeOption.id].orEmpty()
                rawCount = entries.size
                entries.forEach { entry ->
                    if (entry.curationStatus == CurationStatus.NOT_WORKING ||
                        entry.securityLevel == SecurityLevel.DANGEROUS ||
                        entry.status == ChannelStatus.OFFLINE ||
                        entry.status == ChannelStatus.UNVERIFIABLE
                    ) {
                        filteredByRules++
                        return@forEach
                    }
                    if (!passesKidsFilter(entry.customName, entry.customGroup)) {
                        filteredByRules++
                        return@forEach
                    }
                    val itemKey = "pl:${activeOption.id}:ch:${entry.channelId}"
                    val history = historyByKey[itemKey] ?: historyByKey["ch:${entry.channelId}"]
                    val effectiveUrl = entry.bestUrl.ifBlank { entry.url }
                    val classification = classifyMedia(entry.customName, entry.customGroup, effectiveUrl)
                    val lang =
                        StreamLanguageClassifier.classify(
                            name = entry.customName,
                            groupTitle = entry.customGroup,
                            tvgId = entry.tvgId,
                            url = effectiveUrl,
                        )
                    val subdivision =
                        when (classification.category) {
                            WatchMediaCategory.LIVE ->
                                if (AdultContentDetector.isAdultContent(entry.customName, entry.customGroup, streamUrl = effectiveUrl)) {
                                    "Adulto (+18)"
                                } else if (ContentCategorizer.isMessyOrGenericGroup(entry.customGroup)) {
                                    normalizeIptvBoxCategory(entry.customName, entry.customGroup, preserveCustomName = false)
                                } else {
                                    normalizeSubdivision(entry.customGroup, WatchMediaCategory.LIVE, preserveCustomName = true)
                                }
                            WatchMediaCategory.MOVIE -> normalizeVodMovieCategory(entry.customName, entry.customGroup)
                            WatchMediaCategory.SERIES -> normalizeVodSeriesCategory(entry.customName, entry.customGroup)
                        }
                    val isVerified = entry.status == ChannelStatus.ONLINE || entry.curationStatus == CurationStatus.ADDED
                    rawItems +=
                        WatchMediaItem(
                            itemKey = itemKey,
                            category = classification.category,
                            title = entry.customName.ifBlank { "Sem título" },
                            seriesTitle = classification.seriesTitle,
                            season = classification.season,
                            episode = classification.episode,
                            year = classification.year,
                            groupTitle = subdivision,
                            subdivision = subdivision,
                            posterUrl = entry.customLogoUrl,
                            streamUrl = effectiveUrl,
                            userAgent = entry.userAgent,
                            referrer = entry.referrer,
                            qualityBadge = buildQualityBadge(entry.resolution, entry.customName),
                            score = entry.score + (if (isVerified) 25.0 else 0.0),
                            latencyMs = entry.latencyMs,
                            activeServerLabel = activeOption.name,
                            languageBadge = buildLanguageBadge(lang, entry.customName),
                            isLive = classification.category == WatchMediaCategory.LIVE,
                            isFavorite = entry.isFavorite,
                            isInMyList = itemKey in myListKeys || "ch:${entry.channelId}" in myListKeys,
                            isVerifiedFunctional = isVerified,
                            isPortuguese = lang.isPortuguese,
                            isSubtitled = lang.isSubtitled,
                            tvgId = entry.tvgId,
                            channelId = entry.channelId,
                            playlistId = entry.playlistId,
                            resumePositionMs = history?.positionMs ?: 0L,
                            durationMs = history?.durationMs ?: 0L,
                        )
                }
            }

            WatchPlaylistType.UNIFIED_CATALOG -> {
                rawCount = allChannels.size + playableVods.size
                allChannels.forEach { ch ->
                    val src = sourcesById[ch.sourceId]
                    val sourceHint = "${src?.name.orEmpty()} ${src?.sourceUrl.orEmpty()}"
                    appendChannel(ch, keyPrefix = "unified", sourceHint = sourceHint)
                }
                appendPlayableVods()
                if (curatedContents.isNotEmpty()) {
                    appendCuratedContent(triageStreams.groupBy { it.contentId })
                }
            }

            WatchPlaylistType.IMPORTED_SOURCE -> {
                val channels = channelsBySource[activeOption.id].orEmpty()
                val src = sourcesById[activeOption.id]
                val sourceHint = "${src?.name.orEmpty()} ${src?.sourceUrl.orEmpty()}"
                rawCount = channels.size
                channels.forEach { ch ->
                    appendChannel(ch, keyPrefix = "src:${activeOption.id}", sourceHint = sourceHint)
                }
            }

            WatchPlaylistType.CURATED_STUDIO -> {
                appendCuratedContent(triageStreams.groupBy { it.contentId })
            }

            WatchPlaylistType.VOD_SOURCE -> {
                rawCount = allVodItems.size
                appendPlayableVods()
            }
        }

        // Deduplicate & merge multi-server links for the SAME title/episode into `alternateServers`
        val deduped =
            rawItems
                .groupBy { item ->
                    val norm = IdentityResolver.normalizeTitle(item.title)
                    val epTag = item.episodeCode ?: ""
                    "${item.category.name}|$norm|$epTag"
                }
                .values
                .map { group ->
                    val ranked =
                        group.sortedByDescending { item ->
                            item.score +
                                (if (item.isVerifiedFunctional) 40.0 else 0.0) +
                                (if (item.isPortuguese) 12.0 else if (item.isSubtitled) 8.0 else 0.0) +
                                (if (item.posterUrl.isNotBlank()) 15.0 else 0.0) +
                                (if (item.synopsis.isNotBlank()) 6.0 else 0.0) +
                                (if (item.isFavorite) 5.0 else 0.0) +
                                (if (item.contentId != null) 4.0 else 0.0)
                        }
                    val best = ranked.first()
                    val mergedServers = ArrayList<WatchServerOption>()
                    val seenUrls = HashSet<String>()
                    ranked.forEachIndexed { idx, candidate ->
                        if (candidate.alternateServers.isNotEmpty()) {
                            candidate.alternateServers.forEach { opt ->
                                val key = opt.streamUrl.trim()
                                if (key.isNotBlank() && seenUrls.add(key)) {
                                    mergedServers += opt
                                }
                            }
                        } else {
                            val key = candidate.streamUrl.trim()
                            if (key.isNotBlank() && seenUrls.add(key)) {
                                val baseLabel =
                                    candidate.activeServerLabel.ifBlank { "Servidor ${mergedServers.size + 1}" }
                                val uniqueLabel =
                                    if (mergedServers.any { it.label.equals(baseLabel, ignoreCase = true) }) {
                                        "$baseLabel #${idx + 1}"
                                    } else {
                                        baseLabel
                                    }
                                mergedServers +=
                                    WatchServerOption(
                                        id = "srv_${candidate.itemKey}_${mergedServers.size}",
                                        label = uniqueLabel,
                                        streamUrl = candidate.streamUrl,
                                        qualityBadge = candidate.qualityBadge,
                                        languageLabel = candidate.languageBadge,
                                        userAgent = candidate.userAgent,
                                        referrer = candidate.referrer,
                                        score = candidate.score,
                                        vodId = candidate.vodId,
                                        channelId = candidate.channelId,
                                    )
                            }
                        }
                    }
                    val bestPoster = ranked.firstOrNull { it.posterUrl.isNotBlank() }?.posterUrl ?: best.posterUrl
                    val bestSynopsis = ranked.firstOrNull { it.synopsis.isNotBlank() }?.synopsis ?: best.synopsis
                    best.copy(
                        posterUrl = bestPoster,
                        synopsis = bestSynopsis,
                        serverCount = mergedServers.size.coerceAtLeast(best.serverCount).coerceAtLeast(1),
                        alternateServers = mergedServers,
                        activeServerLabel = mergedServers.firstOrNull()?.label ?: best.activeServerLabel,
                        isPortuguese = ranked.any { it.isPortuguese },
                        isSubtitled = ranked.any { it.isSubtitled },
                        isFavorite = ranked.any { it.isFavorite },
                        isInMyList = ranked.any { it.isInMyList },
                    )
                }
                .let { list ->
                    if (isKids) {
                        list.sortedByDescending { item ->
                            val hay = "${item.title} ${item.groupTitle} ${item.subdivision}".lowercase()
                            val kidsBoost = if (KIDS_KEYWORDS.any { hay.contains(it) }) 100.0 else 0.0
                            kidsBoost + item.score
                        }
                    } else {
                        list.sortedWith(
                            compareByDescending<WatchMediaItem> { it.isVerifiedFunctional }
                                .thenByDescending { it.isPortuguese || it.isSubtitled }
                                .thenByDescending { it.score }
                                .thenBy { it.title.lowercase() }
                        )
                    }
                }

        val itemByKey = deduped.associateBy { it.itemKey }
        val liveChannels = deduped.filter { it.category == WatchMediaCategory.LIVE }
        val movies = deduped.filter { it.category == WatchMediaCategory.MOVIE }
        val seriesEpisodes = deduped.filter { it.category == WatchMediaCategory.SERIES }

        val seriesGroups =
            seriesEpisodes
                .groupBy { ep ->
                    val baseName = ep.seriesTitle?.ifBlank { ep.title } ?: extractSeriesTitle(ep.title)
                    IdentityResolver.normalizeTitle(baseName).ifBlank { ep.title.lowercase() }
                }
                .map { (key, eps) ->
                    val sortedEps =
                        eps.sortedWith(compareBy<WatchMediaItem>({ it.season ?: 1 }, { it.episode ?: 0 }, { it.title }))
                    val rep = sortedEps.firstOrNull { it.posterUrl.isNotBlank() } ?: sortedEps.first()
                    val seasonsMap = sortedEps.groupBy { it.season ?: 1 }.toSortedMap()
                    WatchSeriesGroup(
                        seriesKey = key,
                        title = rep.seriesTitle?.ifBlank { extractSeriesTitle(rep.title) } ?: rep.title,
                        posterUrl = rep.posterUrl,
                        groupTitle = rep.effectiveSubdivision,
                        year = rep.year,
                        synopsis = rep.synopsis,
                        qualityBadge = rep.qualityBadge,
                        score = sortedEps.maxOf { it.score },
                        seasons = seasonsMap,
                        representativeItem = rep,
                    )
                }
                .sortedByDescending { it.score }

        // Adult (+18) content NEVER appears in Continue Watching / Recently Watched
        val continueWatching =
            watchHistory.mapNotNull { h ->
                itemByKey[h.itemKey]
                    ?.takeUnless { AdultContentDetector.isAdultItem(it) }
                    ?.copy(resumePositionMs = h.positionMs, durationMs = h.durationMs)
            }

        val myListItems =
            myList.mapNotNull { m ->
                itemByKey[m.itemKey]?.copy(isInMyList = true)
            }

        val nonAdultMovies = movies.filterNot { AdultContentDetector.isAdultItem(it) }
        val nonAdultSeries = seriesGroups.filterNot { AdultContentDetector.isAdultItem(it.representativeItem) }
        val nonAdultLive = liveChannels.filterNot { AdultContentDetector.isAdultItem(it) }

        val heroItem =
            (nonAdultMovies + nonAdultSeries.map { it.representativeItem })
                .maxByOrNull {
                    it.score +
                        (if (it.isVerifiedFunctional) 30.0 else 0.0) +
                        (if (it.posterUrl.isNotBlank()) 40.0 else 0.0) +
                        (if (it.synopsis.isNotBlank()) 10.0 else 0.0) +
                        (if ((it.year ?: 0) >= 2024) 15.0 else 0.0)
                }
                ?: nonAdultLive.maxByOrNull {
                    AdultContentDetector.famousChannelRank(it.title) * 2.0 +
                        it.score +
                        (if (it.posterUrl.isNotBlank()) 30.0 else 0.0)
                }

        val famousLiveChannels =
            nonAdultLive
                .sortedWith(
                    compareByDescending<WatchMediaItem> { AdultContentDetector.famousChannelRank(it.title) }
                        .thenByDescending { it.isVerifiedFunctional }
                        .thenByDescending { it.score }
                        .thenBy { it.title.lowercase() }
                )
                .take(24)

        val movieReleases =
            nonAdultMovies
                .sortedWith(
                    compareByDescending<WatchMediaItem> { it.year ?: 0 }
                        .thenByDescending { it.posterUrl.isNotBlank() }
                        .thenByDescending { it.score }
                )
                .take(24)

        val seriesReleases =
            nonAdultSeries
                .sortedWith(
                    compareByDescending<WatchSeriesGroup> { it.year ?: 0 }
                        .thenByDescending { it.posterUrl.isNotBlank() }
                        .thenByDescending { it.score }
                )
                .take(24)

        val topTenItems =
            (nonAdultMovies + nonAdultSeries.map { it.representativeItem } + famousLiveChannels)
                .distinctBy { it.itemKey }
                .sortedByDescending {
                    it.score +
                        (if (it.isVerifiedFunctional) 20.0 else 0.0) +
                        (if (it.posterUrl.isNotBlank()) 12.0 else 0.0) +
                        (if (it.isFavorite) 10.0 else 0.0)
                }
                .take(10)

        val shelves = ArrayList<WatchShelf>()
        if (nonAdultMovies.isNotEmpty()) {
            shelves += WatchShelf("movies_featured", "Filmes em Destaque", nonAdultMovies.sortedByDescending { it.score }.take(24), isLandscape = false)
        }
        if (nonAdultSeries.isNotEmpty()) {
            shelves += WatchShelf("series_featured", "Séries para Maratonar", nonAdultSeries.map { it.representativeItem }.take(24), isLandscape = false)
        }
        if (famousLiveChannels.isNotEmpty()) {
            shelves += WatchShelf("live_now", "Canais Ao Vivo", famousLiveChannels.take(24), isLandscape = true)
        }
        (nonAdultMovies + nonAdultSeries.map { it.representativeItem })
            .groupBy { it.effectiveSubdivision }
            .entries
            .sortedByDescending { it.value.size }
            .take(12)
            .forEach { (subName, groupItems) ->
                shelves +=
                    WatchShelf(
                        id = "sub_$subName",
                        title = subName,
                        items = groupItems.take(24),
                        isLandscape = false,
                    )
            }

        // Order Live TV shelves like commercial Brazilian IPTV boxes (separate from VOD genres!)
        val iptvOrder =
            listOf(
                "Canais Abertos",
                "Filmes & Séries",
                "Esportes",
                "Notícias",
                "Infantil & Animação",
                "Documentários",
                "Entretenimento & Variedades",
                "Música",
                "Regionais BR",
                "Portugal",
                "Educação & TV Pública",
                "Religioso",
                "Adulto (+18)",
            )
        val liveShelves =
            liveChannels
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedWith(
                    compareBy<Map.Entry<String, List<WatchMediaItem>>> {
                        val idx = iptvOrder.indexOf(it.key)
                        if (idx >= 0) idx else Int.MAX_VALUE
                    }.thenByDescending { it.value.size }
                )
                .map { (g, items) -> WatchShelf("live_$g", g, items, isLandscape = true) }

        val movieShelves =
            movies
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedWith(
                    compareBy<Map.Entry<String, List<WatchMediaItem>>> { it.key == "Adulto (+18)" }
                        .thenByDescending { it.value.size }
                )
                .map { (g, items) -> WatchShelf("movie_$g", g, items, isLandscape = false) }

        val seriesShelves =
            seriesGroups
                .groupBy { it.representativeItem.effectiveSubdivision }
                .entries
                .sortedWith(
                    compareBy<Map.Entry<String, List<WatchSeriesGroup>>> { it.key == "Adulto (+18)" }
                        .thenByDescending { it.value.size }
                )
                .map { (g, items) -> WatchShelf("series_$g", g, items.map { it.representativeItem }, isLandscape = false) }

        val liveCategoryCounts = liveShelves.map { it.title to it.items.size }
        val movieCategoryCounts = movieShelves.map { it.title to it.items.size }
        val seriesCategoryCounts = seriesShelves.map { it.title to it.items.size }
        val allCategoryCounts =
            deduped
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedWith(
                    compareBy<Map.Entry<String, List<WatchMediaItem>>> { it.key == "Adulto (+18)" }
                        .thenByDescending { it.value.size }
                )
                .map { it.key to it.value.size }

        val verifiedCount = deduped.count { it.isVerifiedFunctional }

        return NetflixCatalogSnapshot(
            availablePlaylists = options,
            activePlaylist = activeOption,
            sourceLabel = activeOption.name,
            heroItem = heroItem,
            continueWatching = continueWatching,
            myListItems = myListItems,
            topTenItems = topTenItems,
            famousLiveChannels = famousLiveChannels,
            movieReleases = movieReleases,
            seriesReleases = seriesReleases,
            allCategoryCounts = allCategoryCounts,
            liveCategoryCounts = liveCategoryCounts,
            movieCategoryCounts = movieCategoryCounts,
            seriesCategoryCounts = seriesCategoryCounts,
            liveChannels = liveChannels,
            movies = movies,
            seriesGroups = seriesGroups,
            allItems = deduped,
            shelves = shelves,
            liveShelves = liveShelves,
            movieShelves = movieShelves,
            seriesShelves = seriesShelves,
            totalRawEntries = rawCount,
            filteredOutByRulesCount = filteredByRules,
            verifiedFunctionalCount = verifiedCount,
            isFromStockCache = false,
        )
    }

    private data class MediaClassification(
        val category: WatchMediaCategory,
        val seriesTitle: String?,
        val season: Int?,
        val episode: Int?,
        val year: Int?,
    )

    private fun isLiveIptvUrlMistakenlyInVod(
        url: String,
        sourceId: Long = 0L,
        year: String = "",
        seasonEpisode: String = "",
    ): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("stremio://") || lower.startsWith("magnet:")) return false
        val ext = extractExtensionFast(lower)
        if (lower.contains("/movie/") || lower.contains("/series/") || lower.contains("/vod/") || lower.contains("/hls/")) return false
        if (ext in VOD_FILE_EXTENSIONS) return false
        if (lower.contains("iptv-org") || lower.contains("free-tv/iptv")) return true
        // User-imported VOD entries (sourceId > 0) with explicit movie year or S01E01 tag are genuine HLS VOD streams
        if (sourceId > 0L && (year.isNotBlank() || seasonEpisode.isNotBlank() || lower.contains("master.m3u8"))) {
            return false
        }
        return ext == "m3u8" || ext == "ts"
    }

    private fun classifyMedia(
        name: String,
        group: String,
        url: String,
        sourceHint: String = "",
    ): MediaClassification {
        val lowerUrl = url.lowercase()
        val ext = extractExtensionFast(lowerUrl)
        val se = parseSeasonEpisode(name) ?: parseSeasonEpisode(url)
        val year = extractYearFast(name)

        // Strict Live TV vs On-Demand VOD separation:
        // Live IPTV streams (.m3u8 / .ts without /movie/ or /series/ or /vod/ or S01E01) MUST stay LIVE TV!
        val isVodPath =
            lowerUrl.startsWith("magnet:") ||
                lowerUrl.startsWith("stremio://") ||
                ext == "torrent" ||
                lowerUrl.contains("/movie/") ||
                lowerUrl.contains("/series/") ||
                lowerUrl.contains("/vod/") ||
                ext in VOD_FILE_EXTENSIONS

        val isSeries =
            se != null ||
                lowerUrl.startsWith("stremio://series/") ||
                lowerUrl.contains("/series/") ||
                ((lowerUrl.startsWith("magnet:") || ext == "torrent") &&
                    (group.contains("série", ignoreCase = true) || group.contains("serie", ignoreCase = true)))

        val isMovie =
            !isSeries && isVodPath

        val category =
            when {
                isSeries -> WatchMediaCategory.SERIES
                isMovie -> WatchMediaCategory.MOVIE
                else -> WatchMediaCategory.LIVE
            }

        return MediaClassification(
            category = category,
            seriesTitle = if (category == WatchMediaCategory.SERIES) extractSeriesTitle(name) else null,
            season = se?.first,
            episode = se?.second,
            year = year,
        )
    }

    /**
     * Zero-Regex S01E02 / T01E02 / 1x02 parser (prevents ICU MatcherNative OOM).
     */
    fun parseSeasonEpisode(text: String): Pair<Int, Int>? {
        val n = text.length
        if (n < 3) return null
        var i = 0
        while (i < n) {
            val prevBoundary = i == 0 || !text[i - 1].isLetterOrDigit()
            if (prevBoundary) {
                val c = text[i].lowercaseChar()
                // Pattern 1: S01E02 or T01E02 (with optional '.', '-', '_', ' ')
                if (c == 's' || c == 't') {
                    var j = i + 1
                    val sStart = j
                    while (j < n && text[j].isDigit() && j - sStart < 2) j++
                    val sLen = j - sStart
                    if (sLen in 1..2) {
                        while (j < n && (text[j] == ' ' || text[j] == '.' || text[j] == '-' || text[j] == '_')) j++
                        if (j < n && text[j].lowercaseChar() == 'e') {
                            j++
                            val eStart = j
                            while (j < n && text[j].isDigit() && j - eStart < 3) j++
                            val eLen = j - eStart
                            val nextBoundary = j == n || !text[j].isLetterOrDigit()
                            if (eLen in 1..3 && nextBoundary) {
                                val s = text.substring(sStart, sStart + sLen).toIntOrNull()
                                val e = text.substring(eStart, eStart + eLen).toIntOrNull()
                                if (s != null && e != null) return s to e
                            }
                        }
                    }
                }
                // Pattern 2: 1x02 or 01x12
                if (c.isDigit()) {
                    var j = i
                    val sStart = j
                    while (j < n && text[j].isDigit() && j - sStart < 2) j++
                    val sLen = j - sStart
                    if (sLen in 1..2 && j < n && text[j].lowercaseChar() == 'x') {
                        j++
                        val eStart = j
                        while (j < n && text[j].isDigit() && j - eStart < 3) j++
                        val eLen = j - eStart
                        val nextBoundary = j == n || !text[j].isLetterOrDigit()
                        if (eLen in 1..3 && nextBoundary) {
                            val s = text.substring(sStart, sStart + sLen).toIntOrNull()
                            val e = text.substring(eStart, eStart + eLen).toIntOrNull()
                            if (s != null && e != null) return s to e
                        }
                    }
                }
            }
            i++
        }
        return null
    }

    /**
     * Zero-Regex 4-digit year finder (1900..2039).
     */
    private fun extractYearFast(text: String): Int? {
        val n = text.length
        if (n < 4) return null
        var i = 0
        while (i <= n - 4) {
            val prevOk = i == 0 || !text[i - 1].isDigit()
            val nextOk = i + 4 == n || !text[i + 4].isDigit()
            if (prevOk && nextOk &&
                text[i].isDigit() && text[i + 1].isDigit() &&
                text[i + 2].isDigit() && text[i + 3].isDigit()
            ) {
                val yr =
                    (text[i] - '0') * 1000 +
                        (text[i + 1] - '0') * 100 +
                        (text[i + 2] - '0') * 10 +
                        (text[i + 3] - '0')
                if (yr in 1900..2039) return yr
            }
            i++
        }
        return null
    }

    /**
     * Zero-Regex series title extractor (strips [tags], S01E01, quality tokens, trailing punctuation).
     */
    fun extractSeriesTitle(rawTitle: String): String {
        val sb = StringBuilder(rawTitle.length)
        var inBracket = false
        for (ch in rawTitle) {
            if (ch == '[') {
                inBracket = true
                sb.append(' ')
            } else if (ch == ']') {
                inBracket = false
                sb.append(' ')
            } else if (!inBracket) {
                sb.append(ch)
            }
        }
        val words = sb.toString().split(' ', '\t', '|').filter { it.isNotBlank() }
        val kept = ArrayList<String>(words.size)
        for (w in words) {
            val cleanLower = w.trim('-', '_', '.', ':', '(', ')').lowercase()
            if (cleanLower.isEmpty()) continue
            if (parseSeasonEpisode(cleanLower) != null) break // stop at S01E01
            if (cleanLower in SERIES_STRIP_TOKENS) continue
            kept.add(w)
        }
        val result = kept.joinToString(" ").trimEnd(' ', '-', '|', ':')
        return result.ifBlank { rawTitle.trim() }
    }

    private fun extractExtensionFast(lowerUrl: String): String {
        var end = lowerUrl.indexOf('?')
        if (end < 0) end = lowerUrl.length
        val hash = lowerUrl.indexOf('#')
        if (hash in 0 until end) end = hash
        val slash = lowerUrl.lastIndexOf('/', end - 1)
        val dot = lowerUrl.lastIndexOf('.', end - 1)
        return if (dot > slash && dot >= 0 && dot + 1 < end) {
            lowerUrl.substring(dot + 1, end)
        } else {
            ""
        }
    }

    private fun buildLanguageBadge(lang: LanguageClassification, rawHint: String): String {
        val lower = rawHint.lowercase()
        return when {
            lower.contains("dual") -> "Dual Áudio"
            lower.contains("dublado") || lower.contains(" dub") -> "Dublado PT"
            lower.contains("orig en") || lower.contains("original en") -> "Original EN + Legendas"
            lang.isPortuguese && lang.isSubtitled -> "PT • Legendado"
            lang.isPortuguese -> "Português"
            lang.isSubtitled -> "Legendado PT"
            else -> "Original + Legendas"
        }
    }

    private fun buildQualityBadge(resolution: String, title: String): String {
        val res = M3uDoctorAnalyzer.formatResolutionBadge(resolution)
        if (res.isNotBlank()) return res
        val upper = title.uppercase()
        return when {
            upper.contains("4K") || upper.contains("UHD") || upper.contains("2160") -> "4K"
            upper.contains("FHD") || upper.contains("1080") -> "FHD"
            upper.contains("HD") || upper.contains("720") -> "HD"
            else -> ""
        }
    }
}
