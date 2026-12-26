package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.ChannelStatus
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
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "custom_playlists")
data class CustomPlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val autoSyncUri: String? = null,
    val lastSyncedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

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
)
