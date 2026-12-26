package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel

@Entity(tableName = "playlist_sources")
data class PlaylistSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sourceUrl: String?,
    val autoUpdate: Boolean = false,
    val updateIntervalHours: Int = 12,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val lastError: String? = null,
    val channelCount: Int = 0,
)

@Entity(
    tableName = "channels",
    indices = [
        Index("sourceId"),
        Index("groupTitle"),
        Index("status"),
        Index("isFavorite"),
        Index("name"),
        Index("url"),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val name: String,
    val url: String,
    val logoUrl: String,
    val groupTitle: String,
    val tvgId: String,
    val userAgent: String,
    val referrer: String,
    val rawExtinf: String,
    val status: ChannelStatus = ChannelStatus.UNCHECKED,
    val statusReason: String = "",
    val latencyMs: Long? = null,
    val securityLevel: SecurityLevel = SecurityLevel.SAFE,
    val securitySummary: String = "",
    val isFavorite: Boolean = false,
    val normKey: String = "",
    val resolution: String = "",
    val bandwidth: Long? = null,
    val bestUrl: String = "",
    val score: Double = 0.0,
    val curationStatus: CurationStatus = CurationStatus.PENDING,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_playlists")
data class CustomPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val autoSyncUri: String? = null,
    val lastSyncedAt: Long? = null,
    val divisionsRaw: String = "",
    val epgUrl: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    fun divisionsList(): List<String> =
        divisionsRaw.split("|").map { it.trim() }.filter { it.isNotBlank() }.distinct()
}

@Entity(
    tableName = "custom_playlist_entries",
    foreignKeys = [
        ForeignKey(
            entity = CustomPlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChannelEntity::class,
            parentColumns = ["id"],
            childColumns = ["channelId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("playlistId"),
        Index("channelId"),
        Index("sortOrder"),
    ],
)
data class CustomPlaylistEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val channelId: Long,
    val customName: String,
    val customGroup: String,
    val customLogoUrl: String,
    val sortOrder: Int,
    val addedAt: Long = System.currentTimeMillis(),
)

data class PlaylistEntryWithChannel(
    val entryId: Long,
    val playlistId: Long,
    val channelId: Long,
    val customName: String,
    val customGroup: String,
    val customLogoUrl: String,
    val sortOrder: Int,
    val url: String,
    val tvgId: String,
    val userAgent: String,
    val referrer: String,
    val status: ChannelStatus,
    val statusReason: String,
    val latencyMs: Long?,
    val securityLevel: SecurityLevel,
    val securitySummary: String,
    val isFavorite: Boolean,
    val normKey: String = "",
    val resolution: String = "",
    val bestUrl: String = "",
    val score: Double = 0.0,
    val curationStatus: CurationStatus = CurationStatus.PENDING,
)

@Entity(tableName = "vod_sources")
data class VodSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sourceUrl: String?,
    val customCookie: String = "",
    val detectedFormat: String = "",
    val autoUpdate: Boolean = false,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val lastError: String? = null,
    val itemCount: Int = 0,
)

@Entity(
    tableName = "vod_items",
    indices = [
        Index("sourceId"),
        Index("mediaType"),
        Index("linkKind"),
        Index("category"),
        Index("title"),
    ],
)
data class VodItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val title: String,
    val rawTitle: String,
    val url: String,
    val posterUrl: String = "",
    val category: String = "",
    val synopsis: String = "",
    val mediaType: com.example.domain.VodMediaType = com.example.domain.VodMediaType.OTHER,
    val linkKind: com.example.domain.VodLinkKind = com.example.domain.VodLinkKind.EXTERNAL_LINK,
    val year: String = "",
    val quality: String = "",
    val seasonEpisode: String = "",
    val fileSize: String = "",
    val userAgent: String = "",
    val referrer: String = "",
    val securityLevel: SecurityLevel = SecurityLevel.SAFE,
    val securitySummary: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

