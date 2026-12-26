package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "user_profiles",
    indices = [
        Index(value = ["last_active_at"]),
    ],
)
data class UserProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "avatar_key") val avatarKey: String = "cinema_red",
    @ColumnInfo(name = "accent_color_hex") val accentColorHex: String = "#E50914",
    @ColumnInfo(name = "is_kids") val isKids: Boolean = false,
    @ColumnInfo(name = "is_admin") val isAdmin: Boolean = false,
    @ColumnInfo(name = "pin_hash") val pinHash: String = "",
    @ColumnInfo(name = "preferred_playlist_id") val preferredPlaylistId: Long? = null,
    @ColumnInfo(name = "auto_play_next") val autoPlayNext: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "last_active_at") val lastActiveAt: Long = System.currentTimeMillis(),
) {
    val hasPin: Boolean get() = pinHash.isNotBlank()
}

@Entity(
    tableName = "profile_my_list",
    foreignKeys = [
        ForeignKey(
            entity = UserProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["profile_id", "item_key"], unique = true),
        Index(value = ["profile_id"]),
    ],
)
data class ProfileMyListEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "profile_id") val profileId: Long,
    @ColumnInfo(name = "item_key") val itemKey: String,
    @ColumnInfo(name = "media_category") val mediaCategory: String,
    val title: String,
    @ColumnInfo(name = "poster_url") val posterUrl: String = "",
    @ColumnInfo(name = "group_title") val groupTitle: String = "",
    @ColumnInfo(name = "stream_url") val streamUrl: String = "",
    @ColumnInfo(name = "channel_id") val channelId: Long? = null,
    @ColumnInfo(name = "vod_id") val vodId: Long? = null,
    @ColumnInfo(name = "content_id") val contentId: Long? = null,
    @ColumnInfo(name = "added_at") val addedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "profile_watch_history",
    foreignKeys = [
        ForeignKey(
            entity = UserProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["profile_id", "item_key"], unique = true),
        Index(value = ["profile_id", "watched_at"]),
    ],
)
data class ProfileWatchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "profile_id") val profileId: Long,
    @ColumnInfo(name = "item_key") val itemKey: String,
    @ColumnInfo(name = "media_category") val mediaCategory: String,
    val title: String,
    val subtitle: String = "",
    @ColumnInfo(name = "poster_url") val posterUrl: String = "",
    @ColumnInfo(name = "group_title") val groupTitle: String = "",
    @ColumnInfo(name = "stream_url") val streamUrl: String = "",
    @ColumnInfo(name = "channel_id") val channelId: Long? = null,
    @ColumnInfo(name = "vod_id") val vodId: Long? = null,
    @ColumnInfo(name = "content_id") val contentId: Long? = null,
    @ColumnInfo(name = "position_ms") val positionMs: Long = 0L,
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0L,
    @ColumnInfo(name = "watched_at") val watchedAt: Long = System.currentTimeMillis(),
)
