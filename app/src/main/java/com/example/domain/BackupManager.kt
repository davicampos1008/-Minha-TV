package com.example.domain

import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.CustomPlaylistEntryEntity
import com.example.data.local.PlaylistSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.SecurityLevel
import org.json.JSONArray
import org.json.JSONObject

data class BackupPayload(
    val sources: List<PlaylistSourceEntity>,
    val channels: List<ChannelEntity>,
    val customPlaylists: List<CustomPlaylistEntity>,
    val customPlaylistEntries: List<CustomPlaylistEntryEntity>,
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

        return root.toString(2)
    }

    fun fromJson(rawJson: String): Result<BackupPayload> =
        runCatching {
            val root = JSONObject(rawJson)
            if (!root.has("channels") && !root.has("customPlaylists")) {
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

            BackupPayload(
                sources = sources,
                channels = channels,
                customPlaylists = playlists,
                customPlaylistEntries = entries,
            )
        }
}
