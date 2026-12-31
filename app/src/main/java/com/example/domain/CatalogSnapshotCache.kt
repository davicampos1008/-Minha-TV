package com.example.domain

import android.content.Context
import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight on-disk "stock image" snapshot cache for instant warm-start loading.
 * Stores the last built NetflixCatalogSnapshot (top items per section, playlists, hero,
 * famous channels, movie/series releases, shelves) so the app opens already populated
 * immediately while Room/Cloud refreshes smoothly in the background.
 */
class CatalogSnapshotCache(
    context: Context,
) {
    private val cacheFile = File(context.applicationContext.filesDir, "catalog_stock_snapshot_v1.json")

    fun loadSnapshot(): NetflixCatalogSnapshot? {
        if (!cacheFile.exists()) return null
        return runCatching {
            val raw = cacheFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return null
            val root = JSONObject(raw)
            val playlists = parsePlaylists(root.optJSONArray("availablePlaylists"))
            val activeKey = root.optString("activePlaylistKey", "")
            val activeOption = playlists.firstOrNull { it.key == activeKey } ?: playlists.firstOrNull()
            val allItems = parseItems(root.optJSONArray("allItems"))
            if (allItems.isEmpty() && playlists.isEmpty()) return null
            val itemByKey = allItems.associateBy { it.itemKey }
            val live = allItems.filter { it.category == WatchMediaCategory.LIVE }
            val movies = allItems.filter { it.category == WatchMediaCategory.MOVIE }
            val seriesEps = allItems.filter { it.category == WatchMediaCategory.SERIES }

            val famousLive =
                parseKeyList(root.optJSONArray("famousLiveKeys")).mapNotNull { itemByKey[it] }
                    .ifEmpty { live.sortedByDescending { AdultContentDetector.famousChannelRank(it.title) }.take(20) }
            val movieReleases =
                parseKeyList(root.optJSONArray("movieReleaseKeys")).mapNotNull { itemByKey[it] }
                    .ifEmpty { movies.sortedByDescending { it.year ?: 0 }.take(20) }
            val continueWatching =
                parseKeyList(root.optJSONArray("continueWatchingKeys")).mapNotNull { itemByKey[it] }
                    .filterNot { AdultContentDetector.isAdultItem(it) }
            val myList = parseKeyList(root.optJSONArray("myListKeys")).mapNotNull { itemByKey[it] }
            val topTen = parseKeyList(root.optJSONArray("topTenKeys")).mapNotNull { itemByKey[it] }
            val heroKey = root.optString("heroItemKey", "")
            val hero = itemByKey[heroKey] ?: movies.firstOrNull() ?: live.firstOrNull() ?: allItems.firstOrNull()

            val seriesGroups =
                seriesEps
                    .groupBy { ep -> (ep.seriesTitle?.ifBlank { ep.title } ?: ep.title).lowercase() }
                    .map { (key, eps) ->
                        val rep = eps.first()
                        WatchSeriesGroup(
                            seriesKey = key,
                            title = rep.seriesTitle?.ifBlank { rep.title } ?: rep.title,
                            posterUrl = rep.posterUrl,
                            groupTitle = rep.effectiveSubdivision,
                            year = rep.year,
                            synopsis = rep.synopsis,
                            qualityBadge = rep.qualityBadge,
                            score = eps.maxOf { it.score },
                            seasons = eps.groupBy { it.season ?: 1 }.toSortedMap(),
                            representativeItem = rep,
                        )
                    }
                    .sortedByDescending { it.score }

            val seriesReleases =
                seriesGroups
                    .filterNot { AdultContentDetector.isAdultItem(it.representativeItem) }
                    .sortedWith(compareByDescending<WatchSeriesGroup> { it.year ?: 0 }.thenByDescending { it.score })
                    .take(20)

            val categoryCounts =
                allItems
                    .groupBy { it.effectiveSubdivision }
                    .entries
                    .sortedByDescending { it.value.size }
                    .map { it.key to it.value.size }

            NetflixCatalogSnapshot(
                availablePlaylists = playlists,
                activePlaylist = activeOption,
                sourceLabel = root.optString("sourceLabel", activeOption?.name ?: "Minha TV"),
                heroItem = hero,
                continueWatching = continueWatching,
                myListItems = myList,
                topTenItems = topTen,
                famousLiveChannels = famousLive,
                movieReleases = movieReleases,
                seriesReleases = seriesReleases,
                allCategoryCounts = categoryCounts,
                liveChannels = live,
                movies = movies,
                seriesGroups = seriesGroups,
                allItems = allItems,
                shelves = buildQuickShelves(movies, seriesGroups, live),
                liveShelves = live.groupBy { it.effectiveSubdivision }.map { (g, list) -> WatchShelf("live_$g", g, list, true) },
                movieShelves = movies.groupBy { it.effectiveSubdivision }.map { (g, list) -> WatchShelf("movie_$g", g, list, false) },
                totalRawEntries = root.optInt("totalRawEntries", allItems.size),
                filteredOutByRulesCount = root.optInt("filteredOutByRulesCount", 0),
                verifiedFunctionalCount = root.optInt("verifiedFunctionalCount", allItems.count { it.isVerifiedFunctional }),
                isFromStockCache = true,
            )
        }.onFailure { err ->
            Log.w(TAG, "Ignoring corrupt stock snapshot cache", err)
        }.getOrNull()
    }

    fun saveSnapshot(snapshot: NetflixCatalogSnapshot) {
        if (snapshot.allItems.isEmpty() && snapshot.availablePlaylists.isEmpty()) return
        runCatching {
            // Keep snapshot fast & compact (< 260 items prioritized across sections for <30ms warm-start)
            val prioritizedItems =
                LinkedHashMap<String, WatchMediaItem>().apply {
                    snapshot.heroItem?.let { put(it.itemKey, it) }
                    snapshot.continueWatching.take(16).forEach { put(it.itemKey, it) }
                    snapshot.famousLiveChannels.take(30).forEach { put(it.itemKey, it) }
                    snapshot.movieReleases.take(40).forEach { put(it.itemKey, it) }
                    snapshot.seriesReleases.take(30).forEach { put(it.representativeItem.itemKey, it.representativeItem) }
                    snapshot.myListItems.take(30).forEach { put(it.itemKey, it) }
                    snapshot.topTenItems.take(10).forEach { put(it.itemKey, it) }
                    snapshot.liveChannels.take(50).forEach { putIfAbsent(it.itemKey, it) }
                    snapshot.movies.take(50).forEach { putIfAbsent(it.itemKey, it) }
                    snapshot.seriesGroups.take(30).forEach { putIfAbsent(it.representativeItem.itemKey, it.representativeItem) }
                }.values.toList()

            val root =
                JSONObject().apply {
                    put("savedAtMs", System.currentTimeMillis())
                    put("sourceLabel", snapshot.sourceLabel)
                    put("activePlaylistKey", snapshot.activePlaylist?.key.orEmpty())
                    put("heroItemKey", snapshot.heroItem?.itemKey.orEmpty())
                    put("totalRawEntries", snapshot.totalRawEntries)
                    put("filteredOutByRulesCount", snapshot.filteredOutByRulesCount)
                    put("verifiedFunctionalCount", snapshot.verifiedFunctionalCount)
                    put("availablePlaylists", serializePlaylists(snapshot.availablePlaylists))
                    put("allItems", serializeItems(prioritizedItems))
                    put("famousLiveKeys", JSONArray(snapshot.famousLiveChannels.take(30).map { it.itemKey }))
                    put("movieReleaseKeys", JSONArray(snapshot.movieReleases.take(40).map { it.itemKey }))
                    put("continueWatchingKeys", JSONArray(snapshot.continueWatching.take(16).map { it.itemKey }))
                    put("myListKeys", JSONArray(snapshot.myListItems.take(30).map { it.itemKey }))
                    put("topTenKeys", JSONArray(snapshot.topTenItems.take(10).map { it.itemKey }))
                }
            val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed writing stock snapshot cache", err)
        }
    }

    private fun buildQuickShelves(
        movies: List<WatchMediaItem>,
        seriesGroups: List<WatchSeriesGroup>,
        live: List<WatchMediaItem>,
    ): List<WatchShelf> =
        buildList {
            if (movies.isNotEmpty()) add(WatchShelf("movies_featured", "Filmes em Destaque", movies.take(20), false))
            if (seriesGroups.isNotEmpty()) add(WatchShelf("series_featured", "Séries para Maratonar", seriesGroups.map { it.representativeItem }.take(20), false))
            if (live.isNotEmpty()) add(WatchShelf("live_now", "Canais Ao Vivo", live.take(20), true))
        }

    private fun serializePlaylists(list: List<WatchPlaylistOption>): JSONArray =
        JSONArray().apply {
            list.forEach { opt ->
                put(
                    JSONObject().apply {
                        put("key", opt.key)
                        put("type", opt.type.name)
                        put("id", opt.id)
                        put("name", opt.name)
                        put("itemCount", opt.itemCount)
                        put("liveCount", opt.liveCount)
                        put("moviesCount", opt.moviesCount)
                        put("seriesCount", opt.seriesCount)
                    },
                )
            }
        }

    private fun parsePlaylists(arr: JSONArray?): List<WatchPlaylistOption> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val type = runCatching { WatchPlaylistType.valueOf(o.optString("type")) }.getOrDefault(WatchPlaylistType.CUSTOM_PLAYLIST)
            WatchPlaylistOption(
                key = o.optString("key"),
                type = type,
                id = o.optLong("id"),
                name = o.optString("name"),
                itemCount = o.optInt("itemCount"),
                liveCount = o.optInt("liveCount"),
                moviesCount = o.optInt("moviesCount"),
                seriesCount = o.optInt("seriesCount"),
            )
        }
    }

    private fun serializeItems(items: List<WatchMediaItem>): JSONArray =
        JSONArray().apply {
            items.forEach { it ->
                put(
                    JSONObject().apply {
                        put("itemKey", it.itemKey)
                        put("category", it.category.name)
                        put("title", it.title)
                        put("seriesTitle", it.seriesTitle ?: "")
                        put("season", it.season ?: -1)
                        put("episode", it.episode ?: -1)
                        put("year", it.year ?: -1)
                        put("groupTitle", it.groupTitle)
                        put("subdivision", it.subdivision)
                        put("posterUrl", it.posterUrl)
                        put("synopsis", it.synopsis.take(360))
                        put("streamUrl", it.streamUrl)
                        put("qualityBadge", it.qualityBadge)
                        put("score", it.score)
                        put("serverCount", it.serverCount)
                        put("activeServerLabel", it.activeServerLabel)
                        put("languageBadge", it.languageBadge)
                        put("isLive", it.isLive)
                        put("isFavorite", it.isFavorite)
                        put("isInMyList", it.isInMyList)
                        put("isVerifiedFunctional", it.isVerifiedFunctional)
                        put("isPortuguese", it.isPortuguese)
                        put("isSubtitled", it.isSubtitled)
                        put("resumePositionMs", it.resumePositionMs)
                        put("durationMs", it.durationMs)
                    },
                )
            }
        }

    private fun parseItems(arr: JSONArray?): List<WatchMediaItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val cat = runCatching { WatchMediaCategory.valueOf(o.optString("category")) }.getOrDefault(WatchMediaCategory.LIVE)
            val s = o.optInt("season", -1).takeIf { it >= 0 }
            val e = o.optInt("episode", -1).takeIf { it >= 0 }
            val y = o.optInt("year", -1).takeIf { it in 1900..2099 }
            WatchMediaItem(
                itemKey = o.optString("itemKey"),
                category = cat,
                title = o.optString("title"),
                seriesTitle = o.optString("seriesTitle").ifBlank { null },
                season = s,
                episode = e,
                year = y,
                groupTitle = o.optString("groupTitle"),
                subdivision = o.optString("subdivision"),
                posterUrl = o.optString("posterUrl"),
                synopsis = o.optString("synopsis"),
                streamUrl = o.optString("streamUrl"),
                qualityBadge = o.optString("qualityBadge"),
                score = o.optDouble("score", 0.0),
                serverCount = o.optInt("serverCount", 1),
                activeServerLabel = o.optString("activeServerLabel"),
                languageBadge = o.optString("languageBadge"),
                isLive = o.optBoolean("isLive", cat == WatchMediaCategory.LIVE),
                isFavorite = o.optBoolean("isFavorite", false),
                isInMyList = o.optBoolean("isInMyList", false),
                isVerifiedFunctional = o.optBoolean("isVerifiedFunctional", true),
                isPortuguese = o.optBoolean("isPortuguese", true),
                isSubtitled = o.optBoolean("isSubtitled", false),
                resumePositionMs = o.optLong("resumePositionMs", 0L),
                durationMs = o.optLong("durationMs", 0L),
            )
        }
    }

    private fun parseKeyList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
    }

    companion object {
        private const val TAG = "CatalogSnapshotCache"
    }
}
