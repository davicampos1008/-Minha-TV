package com.example.domain

import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.CustomPlaylistEntryEntity
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import org.json.JSONArray
import org.json.JSONObject

data class BackupPayload(
    val sources: List<PlaylistSourceEntity>,
    val channels: List<ChannelEntity>,
    val customPlaylists: List<CustomPlaylistEntity>,
    val customPlaylistEntries: List<CustomPlaylistEntryEntity>,
    val vodSources: List<VodSourceEntity> = emptyList(),
    val vodItems: List<VodItemEntity> = emptyList(),
)

object BackupManager {

    private const val BACKUP_VERSION = 1

    fun toJson(payload: BackupPayload): String {
        val root = JSONObject()
        root.put("app", "Minha TV")
        root.put("version", BACKUP_VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        val sourcesArr = JSONArray()
        payload.sources.forEach { s ->
            sourcesArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("sourceUrl", s.sourceUrl ?: JSONObject.NULL)
                    put("autoUpdate", s.autoUpdate)
                    put("updateIntervalHours", s.updateIntervalHours)
                    put("lastUpdatedAt", s.lastUpdatedAt)
                    put("channelCount", s.channelCount)
                }
            )
        }
        root.put("sources", sourcesArr)

        val channelsArr = JSONArray()
        payload.channels.forEach { c ->
            channelsArr.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("sourceId", c.sourceId)
                    put("name", c.name)
                    put("url", c.url)
                    put("logoUrl", c.logoUrl)
                    put("groupTitle", c.groupTitle)
                    put("tvgId", c.tvgId)
                    put("userAgent", c.userAgent)
                    put("referrer", c.referrer)
                    put("rawExtinf", c.rawExtinf)
                    put("status", c.status.name)
                    put("statusReason", c.statusReason)
                    put("latencyMs", c.latencyMs ?: JSONObject.NULL)
                    put("securityLevel", c.securityLevel.name)
                    put("securitySummary", c.securitySummary)
                    put("isFavorite", c.isFavorite)
                    put("normKey", c.normKey)
                    put("resolution", c.resolution)
                    put("bandwidth", c.bandwidth ?: JSONObject.NULL)
                    put("bestUrl", c.bestUrl)
                    put("score", c.score)
                    put("curationStatus", c.curationStatus.name)
                }
            )
        }
        root.put("channels", channelsArr)

        val playlistsArr = JSONArray()
        payload.customPlaylists.forEach { p ->
            playlistsArr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("divisionsRaw", p.divisionsRaw)
                    put("epgUrl", p.epgUrl)
                    put("createdAt", p.createdAt)
                    put("updatedAt", p.updatedAt)
                }
            )
        }
        root.put("customPlaylists", playlistsArr)

        val entriesArr = JSONArray()
        payload.customPlaylistEntries.forEach { e ->
            entriesArr.put(
                JSONObject().apply {
                    put("playlistId", e.playlistId)
                    put("channelId", e.channelId)
                    put("customName", e.customName)
                    put("customGroup", e.customGroup)
                    put("customLogoUrl", e.customLogoUrl)
                    put("sortOrder", e.sortOrder)
                }
            )
        }
        root.put("customPlaylistEntries", entriesArr)

        val vodSourcesArr = JSONArray()
        payload.vodSources.forEach { vs ->
            vodSourcesArr.put(
                JSONObject().apply {
                    put("id", vs.id)
                    put("name", vs.name)
                    put("sourceUrl", vs.sourceUrl ?: JSONObject.NULL)
                    put("detectedFormat", vs.detectedFormat)
                    put("autoUpdate", vs.autoUpdate)
                    put("lastUpdatedAt", vs.lastUpdatedAt)
                    put("itemCount", vs.itemCount)
                }
            )
        }
        root.put("vodSources", vodSourcesArr)

        val vodItemsArr = JSONArray()
        payload.vodItems.forEach { v ->
            vodItemsArr.put(
                JSONObject().apply {
                    put("id", v.id)
                    put("sourceId", v.sourceId)
                    put("title", v.title)
                    put("rawTitle", v.rawTitle)
                    put("url", v.url)
                    put("posterUrl", v.posterUrl)
                    put("category", v.category)
                    put("synopsis", v.synopsis)
                    put("mediaType", v.mediaType.name)
                    put("linkKind", v.linkKind.name)
                    put("year", v.year)
                    put("quality", v.quality)
                    put("seasonEpisode", v.seasonEpisode)
                    put("fileSize", v.fileSize)
                    put("userAgent", v.userAgent)
                    put("referrer", v.referrer)
                    put("securityLevel", v.securityLevel.name)
                    put("securitySummary", v.securitySummary)
                }
            )
        }
        root.put("vodItems", vodItemsArr)

        return root.toString(2)
    }

    fun fromJson(rawJson: String): Result<BackupPayload> =
        runCatching {
            val root = JSONObject(rawJson)
            if (!root.has("channels") && !root.has("customPlaylists") && !root.has("vodItems")) {
                error("Arquivo JSON inválido: não contém dados do Minha TV.")
            }

            val sources = mutableListOf<PlaylistSourceEntity>()
            val sourcesArr = root.optJSONArray("sources") ?: JSONArray()
            for (i in 0 until sourcesArr.length()) {
                val o = sourcesArr.getJSONObject(i)
                sources +=
                    PlaylistSourceEntity(
                        id = o.optLong("id", 0L),
                        name = o.optString("name", "Fonte importada"),
                        sourceUrl = if (o.isNull("sourceUrl")) null else o.optString("sourceUrl"),
                        autoUpdate = o.optBoolean("autoUpdate", false),
                        updateIntervalHours = o.optInt("updateIntervalHours", 12),
                        lastUpdatedAt = o.optLong("lastUpdatedAt", System.currentTimeMillis()),
                        channelCount = o.optInt("channelCount", 0),
                    )
            }

            val channels = mutableListOf<ChannelEntity>()
            val channelsArr = root.optJSONArray("channels") ?: JSONArray()
            for (i in 0 until channelsArr.length()) {
                val o = channelsArr.getJSONObject(i)
                val statusName = o.optString("status", ChannelStatus.UNCHECKED.name)
                val secName = o.optString("securityLevel", SecurityLevel.SAFE.name)
                channels +=
                    ChannelEntity(
                        id = o.optLong("id", 0L),
                        sourceId = o.optLong("sourceId", 0L),
                        name = o.optString("name", "Canal"),
                        url = o.getString("url"),
                        logoUrl = o.optString("logoUrl", ""),
                        groupTitle = o.optString("groupTitle", "Sem grupo"),
                        tvgId = o.optString("tvgId", ""),
                        userAgent = o.optString("userAgent", ""),
                        referrer = o.optString("referrer", ""),
                        rawExtinf = o.optString("rawExtinf", ""),
                        status = runCatching { ChannelStatus.valueOf(statusName) }.getOrDefault(ChannelStatus.UNCHECKED),
                        statusReason = o.optString("statusReason", ""),
                        latencyMs = if (o.isNull("latencyMs")) null else o.optLong("latencyMs"),
                        securityLevel = runCatching { SecurityLevel.valueOf(secName) }.getOrDefault(SecurityLevel.SAFE),
                        securitySummary = o.optString("securitySummary", ""),
                        isFavorite = o.optBoolean("isFavorite", false),
                        normKey = o.optString("normKey", "").ifBlank { M3uDoctorAnalyzer.normalizeChannelKey(o.optString("name", "")) },
                        resolution = o.optString("resolution", ""),
                        bandwidth = if (o.isNull("bandwidth")) null else o.optLong("bandwidth"),
                        bestUrl = o.optString("bestUrl", ""),
                        score = o.optDouble("score", 0.0),
                        curationStatus = runCatching {
                            CurationStatus.valueOf(o.optString("curationStatus", CurationStatus.PENDING.name))
                        }.getOrDefault(CurationStatus.PENDING),
                    )
            }

            val playlists = mutableListOf<CustomPlaylistEntity>()
            val playlistsArr = root.optJSONArray("customPlaylists") ?: JSONArray()
            for (i in 0 until playlistsArr.length()) {
                val o = playlistsArr.getJSONObject(i)
                playlists +=
                    CustomPlaylistEntity(
                        id = o.optLong("id", 0L),
                        name = o.optString("name", "Minha Lista"),
                        divisionsRaw = o.optString("divisionsRaw", ""),
                        epgUrl = o.optString("epgUrl", ""),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                    )
            }

            val entries = mutableListOf<CustomPlaylistEntryEntity>()
            val entriesArr = root.optJSONArray("customPlaylistEntries") ?: JSONArray()
            for (i in 0 until entriesArr.length()) {
                val o = entriesArr.getJSONObject(i)
                entries +=
                    CustomPlaylistEntryEntity(
                        playlistId = o.getLong("playlistId"),
                        channelId = o.getLong("channelId"),
                        customName = o.optString("customName", ""),
                        customGroup = o.optString("customGroup", "Sem grupo"),
                        customLogoUrl = o.optString("customLogoUrl", ""),
                        sortOrder = o.optInt("sortOrder", i),
                    )
            }

            val vodSources = mutableListOf<VodSourceEntity>()
            val vodSourcesArr = root.optJSONArray("vodSources") ?: JSONArray()
            for (i in 0 until vodSourcesArr.length()) {
                val o = vodSourcesArr.getJSONObject(i)
                vodSources +=
                    VodSourceEntity(
                        id = o.optLong("id", 0L),
                        name = o.optString("name", "Fonte VOD"),
                        sourceUrl = if (o.isNull("sourceUrl")) null else o.optString("sourceUrl"),
                        detectedFormat = o.optString("detectedFormat", ""),
                        autoUpdate = o.optBoolean("autoUpdate", false),
                        lastUpdatedAt = o.optLong("lastUpdatedAt", System.currentTimeMillis()),
                        itemCount = o.optInt("itemCount", 0),
                    )
            }

            val vodItems = mutableListOf<VodItemEntity>()
            val vodItemsArr = root.optJSONArray("vodItems") ?: JSONArray()
            for (i in 0 until vodItemsArr.length()) {
                val o = vodItemsArr.getJSONObject(i)
                vodItems +=
                    VodItemEntity(
                        id = o.optLong("id", 0L),
                        sourceId = o.optLong("sourceId", 0L),
                        title = o.optString("title", "Título VOD"),
                        rawTitle = o.optString("rawTitle", ""),
                        url = o.getString("url"),
                        posterUrl = o.optString("posterUrl", ""),
                        category = o.optString("category", ""),
                        synopsis = o.optString("synopsis", ""),
                        mediaType = runCatching { VodMediaType.valueOf(o.optString("mediaType")) }.getOrDefault(VodMediaType.OTHER),
                        linkKind = runCatching { VodLinkKind.valueOf(o.optString("linkKind")) }.getOrDefault(VodLinkKind.EXTERNAL_LINK),
                        year = o.optString("year", ""),
                        quality = o.optString("quality", ""),
                        seasonEpisode = o.optString("seasonEpisode", ""),
                        fileSize = o.optString("fileSize", ""),
                        userAgent = o.optString("userAgent", ""),
                        referrer = o.optString("referrer", ""),
                        securityLevel = runCatching { SecurityLevel.valueOf(o.optString("securityLevel")) }.getOrDefault(SecurityLevel.SAFE),
                        securitySummary = o.optString("securitySummary", ""),
                    )
            }

            BackupPayload(
                sources = sources,
                channels = channels,
                customPlaylists = playlists,
                customPlaylistEntries = entries,
                vodSources = vodSources,
                vodItems = vodItems,
            )
        }
}
