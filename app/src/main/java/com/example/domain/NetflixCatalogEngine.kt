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
    val liveChannels: List<WatchMediaItem> = emptyList(),
    val movies: List<WatchMediaItem> = emptyList(),
    val seriesGroups: List<WatchSeriesGroup> = emptyList(),
    val allItems: List<WatchMediaItem> = emptyList(),
    val shelves: List<WatchShelf> = emptyList(),
    val liveShelves: List<WatchShelf> = emptyList(),
    val movieShelves: List<WatchShelf> = emptyList(),
    val totalRawEntries: Int = 0,
    val filteredOutByRulesCount: Int = 0,
    val verifiedFunctionalCount: Int = 0,
)

/**
 * Builds the Netflix-style streaming catalog with CLEAN separation:
 * - Each user Custom Playlist ("Minha Playlist") is isolated individually.
 * - All imported M3U lists, VOD movies/series, and Curated Studio items are unified into
 *   ONE single clean playlist ("Catálogo Geral • Canais & Filmes") so the user never has to
 *   jump across 29 fragmented sources.
 * - Broken/offline/unverifiable/dangerous links are automatically excluded, and subdivisions
 *   are cleanly normalized so category filtering works reliably everywhere.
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

    private val SERIES_GROUP_HINTS =
        listOf("série", "serie", "novela", "temporada", "episódio", "episodio", "anime", "dorama", "tv show", "sitcom")

    private val MOVIE_GROUP_HINTS =
        listOf(
            "filme", "movie", "cinema", "vod", "lançamento", "lancamento", "ação", "acao",
            "comédia", "comedia", "terror", "drama", "ficção", "ficcao", "suspense",
            "documentário", "documentario", "clássico", "classico", "classic", "cine",
        )

    private val MOVIE_CHANNEL_TITLE_HINTS =
        listOf(
            "telecine", "megapix", "cinemax", "hbo ", "hbo2", "hbo+", "tnt novela", "tnt ",
            "space ", "paramount", "studio universal", "universal tv", "syfy", "amc ",
            "filmrise", "runtime", "pluto tv cine", "pluto tv filmes", "cine ", "filmes ",
            "movie", "cinema", "tcm ", "sony movies", "axn", "warner", "star channel",
            "fx ", "universal premiere", "universal cinema", "clássicos", "classicos",
        )

    private val SEASON_EP_REGEX =
        Regex("""(?i)\b(?:s(\d{1,2})\s*[.\-_x]?\s*e(\d{1,3})|t(\d{1,2})\s*[.\-_x]?\s*e(\d{1,3})|(\d{1,2})x(\d{1,3}))\b""")

    private val YEAR_REGEX = Regex("""\b(19\d{2}|20[0-3]\d)\b""")

    /**
     * Normalizes messy M3U group-title values (e.g. "PT • Movies;Drama", "Outras Línguas • News", "Undefined")
     * into crisp, human-friendly Portuguese subdivisions so filtering chips always work and never fragment.
     * Custom user playlist divisions (when [preserveCustomName] = true) are preserved verbatim.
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
        val withoutLangPrefix =
            trimmed
                .removePrefix("PT •")
                .removePrefix("LEG •")
                .removePrefix("Outras Línguas •")
                .trim()

        // iptv-org frequently joins multiple tags with ';' like "Movies;Drama" or "General;News"
        val primaryToken =
            withoutLangPrefix
                .split(';', '|', '/')
                .map { it.trim() }
                .firstOrNull { it.isNotBlank() && !it.equals("undefined", ignoreCase = true) && !it.equals("general", ignoreCase = true) }
                ?: withoutLangPrefix.split(';', '|', '/').firstOrNull()?.trim().orEmpty()

        val lower = primaryToken.lowercase()
        return when {
            lower.isBlank() || lower == "undefined" || lower == "sem grupo" || lower == "geral" || lower == "general" ->
                when (category) {
                    WatchMediaCategory.MOVIE -> "Filmes"
                    WatchMediaCategory.SERIES -> "Séries"
                    WatchMediaCategory.LIVE -> "Canais Abertos"
                }
            lower in setOf("movies", "movie", "cinema", "filmes", "filme", "films") -> "Filmes"
            lower in setOf("series", "séries", "tv shows", "shows", "novelas") -> "Séries"
            lower in setOf("sports", "sport", "esportes", "esporte") -> "Esportes"
            lower in setOf("news", "notícias", "noticias", "jornalismo") -> "Notícias"
            lower in setOf("animation", "animação", "animacao", "anime", "animes", "cartoons") -> "Animação"
            lower in setOf("kids", "infantil", "children", "family", "família", "familia") -> "Infantil"
            lower in setOf("documentary", "documentaries", "documentários", "documentarios") -> "Documentários"
            lower in setOf("classic", "classics", "clássicos", "classicos") -> "Clássicos"
            lower in setOf("entertainment", "entretenimento", "variedades", "variety") -> "Entretenimento"
            lower in setOf("music", "música", "musica") -> "Música"
            lower in setOf("comedy", "comédia", "comedia") -> "Comédia"
            lower in setOf("action", "ação", "acao") -> "Ação"
            lower in setOf("horror", "terror") -> "Terror"
            lower in setOf("religious", "religioso", "religião", "religiao") -> "Religioso"
            lower in setOf("education", "educação", "educacao", "culture", "cultura") -> "Cultura & Educação"
            lower in setOf("business", "economia", "negócios") -> "Negócios"
            lower in setOf("lifestyle", "estilo de vida", "cooking", "culinária") -> "Estilo de Vida"
            lower in setOf("science", "ciência", "ciencia", "tech", "tecnologia") -> "Ciência & Tech"
            lower in setOf("travel", "viagem", "viagens") -> "Viagens"
            lower in setOf("weather", "clima", "tempo") -> "Clima"
            lower in setOf("legislative", "legislativo", "public", "público") -> "TV Pública"
            else -> primaryToken.replaceFirstChar { it.uppercase() }
        }
    }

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
    ): NetflixCatalogSnapshot {
        val isKids = activeProfile?.isKids == true
        val myListKeys = myList.map { it.itemKey }.toSet()
        val historyByKey = watchHistory.associateBy { it.itemKey }
        val sourcesById = importedSources.associateBy { it.id }

        // Build CLEAN playlist options:
        // 1. User's own Custom Playlists ("Minha Playlist", isolated one at a time)
        // 2. ONE single Unified Catalog combining all imported M3U lists + VOD movies/series + curated items!
        val options = ArrayList<WatchPlaylistOption>()
        val entriesByPlaylist = allPlaylistEntries.groupBy { it.playlistId }
        customPlaylists.forEach { pl ->
            val count = entriesByPlaylist[pl.id]?.size ?: 0
            options +=
                WatchPlaylistOption(
                    key = customPlaylistKey(pl.id),
                    type = WatchPlaylistType.CUSTOM_PLAYLIST,
                    id = pl.id,
                    name = pl.name,
                    itemCount = count,
                )
        }

        val playableVods = allVodItems.filter { it.linkKind == VodLinkKind.DIRECT_STREAM }
        val unifiedRawCount = allChannels.size + playableVods.size + curatedContents.size
        if (unifiedRawCount > 0 || importedSources.isNotEmpty()) {
            options +=
                WatchPlaylistOption(
                    key = KEY_UNIFIED_CATALOG,
                    type = WatchPlaylistType.UNIFIED_CATALOG,
                    id = -1L,
                    name = "Catálogo Geral",
                    itemCount = unifiedRawCount,
                )
        }

        val channelsBySource = allChannels.groupBy { it.sourceId }

        // Resolve the SINGLE active playlist (never mixes Minha Playlist with Catálogo Geral!)
        val preferredKey = activeProfile?.preferredPlaylistId?.let { customPlaylistKey(it) }
        val activeOption: WatchPlaylistOption? =
            when {
                selectedPlaylistKey != null && selectedPlaylistKey.startsWith("source:") -> {
                    val sid = selectedPlaylistKey.removePrefix("source:").toLongOrNull()
                    val src = sid?.let { sourcesById[it] }
                    if (src != null) {
                        WatchPlaylistOption(
                            key = selectedPlaylistKey,
                            type = WatchPlaylistType.IMPORTED_SOURCE,
                            id = src.id,
                            name = src.name,
                            itemCount = channelsBySource[src.id]?.size ?: 0,
                        )
                    } else {
                        options.firstOrNull { it.key == KEY_UNIFIED_CATALOG }
                    }
                }
                selectedPlaylistKey == KEY_CURATED && curatedContents.isNotEmpty() ->
                    WatchPlaylistOption(KEY_CURATED, WatchPlaylistType.CURATED_STUDIO, -2L, "Catálogo Curado", curatedContents.size)
                selectedPlaylistKey == KEY_VOD && playableVods.isNotEmpty() ->
                    WatchPlaylistOption(KEY_VOD, WatchPlaylistType.VOD_SOURCE, -3L, "Acervo VOD", playableVods.size)
                else ->
                    options.firstOrNull { it.key == selectedPlaylistKey }
                        ?: options.firstOrNull { it.key == preferredKey }
                        ?: options.firstOrNull { it.type == WatchPlaylistType.CUSTOM_PLAYLIST && it.itemCount > 0 }
                        ?: options.firstOrNull { it.key == KEY_UNIFIED_CATALOG && it.itemCount > 0 }
                        ?: options.firstOrNull { it.itemCount > 0 }
                        ?: options.firstOrNull()
            }

        if (activeOption == null) {
            return NetflixCatalogSnapshot(
                availablePlaylists = emptyList(),
                activePlaylist = null,
                sourceLabel = "Crie ou importe uma playlist",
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
            val itemKey = "$keyPrefix:ch:${ch.id}"
            val history = historyByKey[itemKey] ?: historyByKey["ch:${ch.id}"]
            val effectiveUrl = ch.bestUrl.ifBlank { ch.url }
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
            val subdivision = normalizeSubdivision(ch.groupTitle, classification.category, preserveCustomName = false)
            val isVerified = ch.status == ChannelStatus.ONLINE || ch.curationStatus == CurationStatus.ADDED
            rawItems +=
                WatchMediaItem(
                    itemKey = itemKey,
                    category = classification.category,
                    title = ch.name,
                    seriesTitle = classification.seriesTitle,
                    season = classification.season,
                    episode = classification.episode,
                    year = classification.year,
                    groupTitle = ch.groupTitle.ifBlank { subdivision },
                    subdivision = subdivision,
                    posterUrl = ch.logoUrl,
                    streamUrl = effectiveUrl,
                    userAgent = ch.userAgent,
                    referrer = ch.referrer,
                    qualityBadge = buildQualityBadge(ch.resolution, ch.name),
                    score = ch.score + (if (isVerified) 25.0 else 0.0),
                    latencyMs = ch.latencyMs,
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
                val best =
                    playable.sortedWith(
                        compareByDescending<TriageStreamRow> { it.decision == StreamDecision.KEEP }
                            .thenByDescending { content.preferredServerId != null && it.serverId == content.preferredServerId }
                            .thenByDescending { it.status == StreamStatus.OK }
                            .thenByDescending { it.score }
                    ).first()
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
                val subdivision = normalizeSubdivision(effectiveGroup, category, preserveCustomName = false)
                val lang =
                    StreamLanguageClassifier.classify(
                        name = content.title,
                        groupTitle = effectiveGroup,
                        url = best.resolvedUrl.ifBlank { best.rawUrl },
                        sourceHint = best.serverLabel,
                    )
                val isVerified = best.status == StreamStatus.OK || best.decision == StreamDecision.KEEP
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
                        serverCount = playable.map { it.serverId }.distinct().size,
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
                val itemKey = "vod:${vod.id}"
                val history = historyByKey[itemKey]
                val se = parseSeasonEpisode(vod.seasonEpisode.ifBlank { vod.rawTitle })
                val category =
                    when {
                        vod.mediaType == VodMediaType.SERIES || se != null -> WatchMediaCategory.SERIES
                        else -> WatchMediaCategory.MOVIE
                    }
                val effectiveGroup = vod.category.ifBlank { category.label }
                val subdivision = normalizeSubdivision(effectiveGroup, category, preserveCustomName = false)
                val lang =
                    StreamLanguageClassifier.classify(
                        name = "${vod.title} ${vod.rawTitle}",
                        groupTitle = effectiveGroup,
                        url = vod.url,
                    )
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
                        qualityBadge = vod.quality.ifBlank { buildQualityBadge("", vod.rawTitle) },
                        score = 78.0,
                        isLive = false,
                        isInMyList = itemKey in myListKeys,
                        isVerifiedFunctional = true,
                        isPortuguese = lang.isPortuguese,
                        isSubtitled = lang.isSubtitled,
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
                    val subdivision = normalizeSubdivision(entry.customGroup, classification.category, preserveCustomName = true)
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
                            groupTitle = entry.customGroup.ifBlank { "Geral" },
                            subdivision = subdivision,
                            posterUrl = entry.customLogoUrl,
                            streamUrl = effectiveUrl,
                            userAgent = entry.userAgent,
                            referrer = entry.referrer,
                            qualityBadge = buildQualityBadge(entry.resolution, entry.customName),
                            score = entry.score + (if (isVerified) 25.0 else 0.0),
                            latencyMs = entry.latencyMs,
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

        // Deduplicate within the SINGLE active playlist keeping verified functional / highest score / poster presence
        val deduped =
            rawItems
                .groupBy { item ->
                    val norm = IdentityResolver.normalizeTitle(item.title)
                    val epTag = item.episodeCode ?: ""
                    "${item.category.name}|$norm|$epTag"
                }
                .values
                .map { group ->
                    group.maxByOrNull { item ->
                        item.score +
                            (if (item.isVerifiedFunctional) 40.0 else 0.0) +
                            (if (item.isPortuguese) 12.0 else if (item.isSubtitled) 8.0 else 0.0) +
                            (if (item.posterUrl.isNotBlank()) 15.0 else 0.0) +
                            (if (item.isFavorite) 5.0 else 0.0) +
                            (if (item.contentId != null) 4.0 else 0.0)
                    } ?: group.first()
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

        val continueWatching =
            watchHistory.mapNotNull { h ->
                itemByKey[h.itemKey]?.copy(resumePositionMs = h.positionMs, durationMs = h.durationMs)
            }

        val myListItems =
            myList.mapNotNull { m ->
                itemByKey[m.itemKey]?.copy(isInMyList = true)
            }

        val heroItem =
            (movies + seriesGroups.map { it.representativeItem })
                .maxByOrNull {
                    it.score +
                        (if (it.isVerifiedFunctional) 30.0 else 0.0) +
                        (if (it.posterUrl.isNotBlank()) 40.0 else 0.0) +
                        (if (it.synopsis.isNotBlank()) 10.0 else 0.0)
                }
                ?: liveChannels.maxByOrNull { it.score + (if (it.posterUrl.isNotBlank()) 30.0 else 0.0) }

        val topTenItems =
            (movies + seriesGroups.map { it.representativeItem } + liveChannels)
                .distinctBy { it.itemKey }
                .sortedByDescending {
                    it.score +
                        (if (it.isVerifiedFunctional) 20.0 else 0.0) +
                        (if (it.posterUrl.isNotBlank()) 12.0 else 0.0) +
                        (if (it.isFavorite) 10.0 else 0.0)
                }
                .take(10)

        val shelves = ArrayList<WatchShelf>()
        if (movies.isNotEmpty()) {
            shelves += WatchShelf("movies_featured", "Filmes em Destaque", movies.sortedByDescending { it.score }.take(24), isLandscape = false)
        }
        if (seriesGroups.isNotEmpty()) {
            shelves += WatchShelf("series_featured", "Séries para Maratonar", seriesGroups.map { it.representativeItem }.take(24), isLandscape = false)
        }
        if (liveChannels.isNotEmpty()) {
            shelves += WatchShelf("live_now", "Canais Ao Vivo", liveChannels.take(24), isLandscape = true)
        }
        deduped
            .groupBy { it.effectiveSubdivision }
            .entries
            .sortedByDescending { it.value.size }
            .take(14)
            .forEach { (subName, groupItems) ->
                val mostlyLive = groupItems.count { it.isLive } >= groupItems.size / 2
                shelves +=
                    WatchShelf(
                        id = "sub_$subName",
                        title = subName,
                        items = groupItems.take(24),
                        isLandscape = mostlyLive,
                    )
            }

        val liveShelves =
            liveChannels
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedByDescending { it.value.size }
                .map { (g, items) -> WatchShelf("live_$g", g, items, isLandscape = true) }

        val movieShelves =
            movies
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedByDescending { it.value.size }
                .map { (g, items) -> WatchShelf("movie_$g", g, items, isLandscape = false) }

        val verifiedCount = deduped.count { it.isVerifiedFunctional }

        return NetflixCatalogSnapshot(
            availablePlaylists = options,
            activePlaylist = activeOption,
            sourceLabel = activeOption.name,
            heroItem = heroItem,
            continueWatching = continueWatching,
            myListItems = myListItems,
            topTenItems = topTenItems,
            liveChannels = liveChannels,
            movies = movies,
            seriesGroups = seriesGroups,
            allItems = deduped,
            shelves = shelves,
            liveShelves = liveShelves,
            movieShelves = movieShelves,
            totalRawEntries = rawCount,
            filteredOutByRulesCount = filteredByRules,
            verifiedFunctionalCount = verifiedCount,
        )
    }

    private data class MediaClassification(
        val category: WatchMediaCategory,
        val seriesTitle: String?,
        val season: Int?,
        val episode: Int?,
        val year: Int?,
    )

    private fun classifyMedia(
        name: String,
        group: String,
        url: String,
        sourceHint: String = "",
    ): MediaClassification {
        val lowerName = name.lowercase()
        val lowerGroup = group.lowercase()
        val lowerUrl = url.lowercase()
        val lowerSource = sourceHint.lowercase()
        val se = parseSeasonEpisode(name) ?: parseSeasonEpisode(url)
        val year = YEAR_REGEX.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val isSeries =
            se != null ||
                lowerUrl.contains("/series/") ||
                lowerSource.contains("/categories/series") ||
                SERIES_GROUP_HINTS.any { lowerGroup.contains(it) }

        val isMovie =
            !isSeries && (
                lowerUrl.contains("/movie/") ||
                    lowerUrl.endsWith(".mp4") ||
                    lowerUrl.endsWith(".mkv") ||
                    lowerUrl.endsWith(".avi") ||
                    lowerSource.contains("/categories/movies") ||
                    lowerSource.contains("/categories/classic") ||
                    MOVIE_GROUP_HINTS.any { lowerGroup.contains(it) } ||
                    MOVIE_CHANNEL_TITLE_HINTS.any { lowerName.contains(it) }
                )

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

    fun parseSeasonEpisode(text: String): Pair<Int, Int>? {
        val m = SEASON_EP_REGEX.find(text) ?: return null
        val s = (m.groupValues[1].ifBlank { m.groupValues[3] }.ifBlank { m.groupValues[5] }).toIntOrNull() ?: return null
        val e = (m.groupValues[2].ifBlank { m.groupValues[4] }.ifBlank { m.groupValues[6] }).toIntOrNull() ?: return null
        return s to e
    }

    fun extractSeriesTitle(rawTitle: String): String {
        val stripped =
            SEASON_EP_REGEX.replace(rawTitle, " ")
                .replace(Regex("""\[[^\]]*]"""), " ")
                .replace(Regex("""\b(FHD|UHD|HD|SD|4K|1080p|720p|DUB|LEG|DUBLADO|LEGENDADO)\b""", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("""[\s\-|]+$"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
        return stripped.ifBlank { rawTitle.trim() }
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
