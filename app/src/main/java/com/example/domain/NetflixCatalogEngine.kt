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
    IMPORTED_SOURCE("Lista Importada"),
    CURATED_STUDIO("Curadoria"),
    VOD_SOURCE("VOD"),
}

/**
 * Represents ONE isolated playlist selectable at a time in the Netflix Watch UI.
 */
data class WatchPlaylistOption(
    val key: String, // e.g., "custom:1", "source:2", "curated", "vod"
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
    val channelId: Long? = null,
    val vodId: Long? = null,
    val contentId: Long? = null,
    val playlistId: Long? = null,
    val resumePositionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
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
)

/**
 * Builds the Netflix-style streaming catalog STRICTLY ISOLATED TO ONE PLAYLIST AT A TIME.
 * Supports switching between individual created Custom Playlists, individual Imported M3U Sources,
 * the Curated Studio catalog, or VOD library — never mixing two playlists together.
 */
object NetflixCatalogEngine {
    const val KEY_CURATED = "curated"
    const val KEY_VOD = "vod"

    fun customPlaylistKey(playlistId: Long): String = "custom:$playlistId"
    fun importedSourceKey(sourceId: Long): String = "source:$sourceId"

    private val ADULT_KEYWORDS =
        listOf(
            "adulto",
            "adult",
            "+18",
            "18+",
            "xxx",
            "porn",
            "erotic",
            "erótico",
            "erotico",
            "sex",
            "playboy",
            "venus",
            "privê",
            "prive",
            "hustler",
            "brazzers",
            "hot ",
            "proibido",
        )

    private val KIDS_KEYWORDS =
        listOf(
            "kids",
            "infantil",
            "desenho",
            "anime",
            "cartoon",
            "disney",
            "pixar",
            "nick",
            "gloob",
            "discovery kids",
            "família",
            "familia",
            "animação",
            "animacao",
        )

    private val SERIES_GROUP_HINTS =
        listOf("série", "serie", "novela", "temporada", "episódio", "episodio", "anime", "dorama", "tv show", "sitcom")

    private val MOVIE_GROUP_HINTS =
        listOf(
            "filme",
            "movie",
            "cinema",
            "vod",
            "lançamento",
            "lancamento",
            "ação",
            "acao",
            "comédia",
            "comedia",
            "terror",
            "drama",
            "ficção",
            "ficcao",
            "suspense",
            "documentário",
            "documentario",
        )

    private val SEASON_EP_REGEX =
        Regex("""(?i)\b(?:s(\d{1,2})\s*[.\-_x]?\s*e(\d{1,3})|t(\d{1,2})\s*[.\-_x]?\s*e(\d{1,3})|(\d{1,2})x(\d{1,3}))\b""")

    private val YEAR_REGEX = Regex("""\b(19\d{2}|20[0-3]\d)\b""")

    fun buildCatalog(
        activeProfile: UserProfileEntity?,
        selectedPlaylistKey: String?, // e.g., "custom:1", "source:2", "curated", "vod"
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

        // Build list of individual selectable playlists (one accessed at a time!)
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
        val channelsBySource = allChannels.groupBy { it.sourceId }
        importedSources.forEach { src ->
            val count = channelsBySource[src.id]?.size ?: 0
            options +=
                WatchPlaylistOption(
                    key = importedSourceKey(src.id),
                    type = WatchPlaylistType.IMPORTED_SOURCE,
                    id = src.id,
                    name = src.name,
                    itemCount = count,
                )
        }
        if (curatedContents.isNotEmpty()) {
            options +=
                WatchPlaylistOption(
                    key = KEY_CURATED,
                    type = WatchPlaylistType.CURATED_STUDIO,
                    id = -2L,
                    name = "Catálogo Curado (Estúdio)",
                    itemCount = curatedContents.size,
                )
        }
        val playableVods = allVodItems.filter { it.linkKind == VodLinkKind.DIRECT_STREAM }
        if (playableVods.isNotEmpty()) {
            options +=
                WatchPlaylistOption(
                    key = KEY_VOD,
                    type = WatchPlaylistType.VOD_SOURCE,
                    id = -3L,
                    name = "Acervo VOD (Filmes & Séries)",
                    itemCount = playableVods.size,
                )
        }

        // Resolve the SINGLE active playlist (never mixes multiple playlists!)
        val preferredKey = activeProfile?.preferredPlaylistId?.let { customPlaylistKey(it) }
        val activeOption =
            options.firstOrNull { it.key == selectedPlaylistKey }
                ?: options.firstOrNull { it.key == preferredKey }
                ?: options.firstOrNull { it.type == WatchPlaylistType.CUSTOM_PLAYLIST && it.itemCount > 0 }
                ?: options.firstOrNull { it.itemCount > 0 }
                ?: options.firstOrNull()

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

        when (activeOption.type) {
            WatchPlaylistType.CUSTOM_PLAYLIST -> {
                val entries = entriesByPlaylist[activeOption.id].orEmpty()
                rawCount = entries.size
                entries.forEach { entry ->
                    if (entry.curationStatus == CurationStatus.NOT_WORKING ||
                        entry.securityLevel == SecurityLevel.DANGEROUS ||
                        entry.status == ChannelStatus.OFFLINE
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
                            posterUrl = entry.customLogoUrl,
                            streamUrl = effectiveUrl,
                            userAgent = entry.userAgent,
                            referrer = entry.referrer,
                            qualityBadge = buildQualityBadge(entry.resolution, entry.customName),
                            score = entry.score,
                            latencyMs = entry.latencyMs,
                            isLive = classification.category == WatchMediaCategory.LIVE,
                            isFavorite = entry.isFavorite,
                            isInMyList = itemKey in myListKeys || "ch:${entry.channelId}" in myListKeys,
                            channelId = entry.channelId,
                            playlistId = entry.playlistId,
                            resumePositionMs = history?.positionMs ?: 0L,
                            durationMs = history?.durationMs ?: 0L,
                        )
                }
            }

            WatchPlaylistType.IMPORTED_SOURCE -> {
                val channels = channelsBySource[activeOption.id].orEmpty()
                rawCount = channels.size
                channels.forEach { ch ->
                    if (ch.curationStatus == CurationStatus.NOT_WORKING ||
                        ch.securityLevel == SecurityLevel.DANGEROUS ||
                        ch.status == ChannelStatus.OFFLINE
                    ) {
                        filteredByRules++
                        return@forEach
                    }
                    if (!passesKidsFilter(ch.name, ch.groupTitle)) {
                        filteredByRules++
                        return@forEach
                    }
                    val itemKey = "src:${activeOption.id}:ch:${ch.id}"
                    val history = historyByKey[itemKey] ?: historyByKey["ch:${ch.id}"]
                    val effectiveUrl = ch.bestUrl.ifBlank { ch.url }
                    val classification = classifyMedia(ch.name, ch.groupTitle, effectiveUrl)
                    rawItems +=
                        WatchMediaItem(
                            itemKey = itemKey,
                            category = classification.category,
                            title = ch.name,
                            seriesTitle = classification.seriesTitle,
                            season = classification.season,
                            episode = classification.episode,
                            year = classification.year,
                            groupTitle = ch.groupTitle.ifBlank { "Geral" },
                            posterUrl = ch.logoUrl,
                            streamUrl = effectiveUrl,
                            userAgent = ch.userAgent,
                            referrer = ch.referrer,
                            qualityBadge = buildQualityBadge(ch.resolution, ch.name),
                            score = ch.score,
                            latencyMs = ch.latencyMs,
                            isLive = classification.category == WatchMediaCategory.LIVE,
                            isFavorite = ch.isFavorite,
                            isInMyList = itemKey in myListKeys || "ch:${ch.id}" in myListKeys,
                            channelId = ch.id,
                            resumePositionMs = history?.positionMs ?: 0L,
                            durationMs = history?.durationMs ?: 0L,
                        )
                }
            }

            WatchPlaylistType.CURATED_STUDIO -> {
                val streamsByContent = triageStreams.groupBy { it.contentId }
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
                    rawItems +=
                        WatchMediaItem(
                            itemKey = itemKey,
                            category = category,
                            title = content.title,
                            seriesTitle = if (category == WatchMediaCategory.SERIES) extractSeriesTitle(content.title) else null,
                            season = content.season,
                            episode = content.episode,
                            year = content.year,
                            groupTitle = content.groupTitle.ifBlank { best.groupTitle.ifBlank { category.label } },
                            posterUrl = content.poster,
                            synopsis = content.plot,
                            streamUrl = best.resolvedUrl.ifBlank { best.rawUrl },
                            qualityBadge = qualityBadge,
                            score = best.score,
                            latencyMs = best.latencyMs,
                            serverCount = playable.map { it.serverId }.distinct().size,
                            isLive = category == WatchMediaCategory.LIVE,
                            isInMyList = itemKey in myListKeys,
                            contentId = content.id,
                            resumePositionMs = history?.positionMs ?: 0L,
                            durationMs = history?.durationMs ?: 0L,
                        )
                }
            }

            WatchPlaylistType.VOD_SOURCE -> {
                rawCount = allVodItems.size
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
                            vod.mediaType == VodMediaType.SERIES || se != null ->
                                WatchMediaCategory.SERIES
                            else -> WatchMediaCategory.MOVIE
                        }
                    rawItems +=
                        WatchMediaItem(
                            itemKey = itemKey,
                            category = category,
                            title = vod.title,
                            seriesTitle = if (category == WatchMediaCategory.SERIES) extractSeriesTitle(vod.title) else null,
                            season = se?.first,
                            episode = se?.second,
                            year = vod.year.toIntOrNull(),
                            groupTitle = vod.category.ifBlank { category.label },
                            posterUrl = vod.posterUrl,
                            synopsis = vod.synopsis,
                            streamUrl = vod.url,
                            userAgent = vod.userAgent,
                            referrer = vod.referrer,
                            qualityBadge = vod.quality.ifBlank { buildQualityBadge("", vod.rawTitle) },
                            score = 75.0,
                            isLive = false,
                            isInMyList = itemKey in myListKeys,
                            vodId = vod.id,
                            resumePositionMs = history?.positionMs ?: 0L,
                            durationMs = history?.durationMs ?: 0L,
                        )
                }
            }
        }

        // Deduplicate within the SINGLE active playlist keeping highest score / poster presence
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
                            (if (item.posterUrl.isNotBlank()) 15.0 else 0.0) +
                            (if (item.isFavorite) 5.0 else 0.0) +
                            (if (item.contentId != null) 4.0 else 0.0)
                    } ?: group.first()
                }
                .let { list ->
                    if (isKids) {
                        list.sortedByDescending { item ->
                            val hay = "${item.title} ${item.groupTitle}".lowercase()
                            val kidsBoost = if (KIDS_KEYWORDS.any { hay.contains(it) }) 100.0 else 0.0
                            kidsBoost + item.score
                        }
                    } else {
                        list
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
                        groupTitle = rep.groupTitle,
                        year = rep.year,
                        synopsis = rep.synopsis,
                        qualityBadge = rep.qualityBadge,
                        score = sortedEps.maxOf { it.score },
                        seasons = seasonsMap,
                        representativeItem = rep,
                    )
                }
                .sortedByDescending { it.score }

        // Scoped to the ACTIVE playlist so switching playlists strictly separates Continue Watching & My List!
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
                .maxByOrNull { it.score + (if (it.posterUrl.isNotBlank()) 40.0 else 0.0) + (if (it.synopsis.isNotBlank()) 10.0 else 0.0) }
                ?: liveChannels.maxByOrNull { it.score + (if (it.posterUrl.isNotBlank()) 30.0 else 0.0) }

        val topTenItems =
            (movies + seriesGroups.map { it.representativeItem } + liveChannels)
                .distinctBy { it.itemKey }
                .sortedByDescending {
                    it.score + (if (it.posterUrl.isNotBlank()) 12.0 else 0.0) + (if (it.isFavorite) 10.0 else 0.0)
                }
                .take(10)

        val shelves = ArrayList<WatchShelf>()
        if (liveChannels.isNotEmpty()) {
            shelves += WatchShelf("live_now", "Canais Ao Vivo", liveChannels.take(24), isLandscape = true)
        }
        if (movies.isNotEmpty()) {
            shelves += WatchShelf("movies_featured", "Filmes em Destaque", movies.sortedByDescending { it.score }.take(24), isLandscape = false)
        }
        if (seriesGroups.isNotEmpty()) {
            shelves += WatchShelf("series_featured", "Séries para Maratonar", seriesGroups.map { it.representativeItem }.take(24), isLandscape = false)
        }
        deduped
            .groupBy { it.groupTitle.ifBlank { "Geral" } }
            .entries
            .sortedByDescending { it.value.size }
            .take(12)
            .forEach { (groupName, groupItems) ->
                val mostlyLive = groupItems.count { it.isLive } >= groupItems.size / 2
                shelves +=
                    WatchShelf(
                        id = "group_$groupName",
                        title = groupName,
                        items = groupItems.take(24),
                        isLandscape = mostlyLive,
                    )
            }

        val liveShelves =
            liveChannels
                .groupBy { it.groupTitle.ifBlank { "Canais" } }
                .entries
                .sortedByDescending { it.value.size }
                .map { (g, items) -> WatchShelf("live_$g", g, items, isLandscape = true) }

        val movieShelves =
            movies
                .groupBy { it.groupTitle.ifBlank { "Filmes" } }
                .entries
                .sortedByDescending { it.value.size }
                .map { (g, items) -> WatchShelf("movie_$g", g, items, isLandscape = false) }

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
        )
    }

    private data class MediaClassification(
        val category: WatchMediaCategory,
        val seriesTitle: String?,
        val season: Int?,
        val episode: Int?,
        val year: Int?,
    )

    private fun classifyMedia(name: String, group: String, url: String): MediaClassification {
        val lowerGroup = group.lowercase()
        val lowerUrl = url.lowercase()
        val se = parseSeasonEpisode(name) ?: parseSeasonEpisode(url)
        val year = YEAR_REGEX.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val isSeries =
            se != null ||
                lowerUrl.contains("/series/") ||
                SERIES_GROUP_HINTS.any { lowerGroup.contains(it) }

        val isMovie =
            !isSeries && (
                lowerUrl.contains("/movie/") ||
                    lowerUrl.endsWith(".mp4") ||
                    lowerUrl.endsWith(".mkv") ||
                    lowerUrl.endsWith(".avi") ||
                    MOVIE_GROUP_HINTS.any { lowerGroup.contains(it) }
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
