package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import kotlinx.coroutines.flow.Flow

@Dao
interface MinhaTvDao {

    @Query("SELECT * FROM playlist_sources ORDER BY lastUpdatedAt DESC")
    fun observeSources(): Flow<List<PlaylistSourceEntity>>

    @Query("SELECT * FROM playlist_sources WHERE autoUpdate = 1 AND sourceUrl IS NOT NULL")
    suspend fun getAutoUpdateSources(): List<PlaylistSourceEntity>

    @Query("SELECT * FROM playlist_sources WHERE id = :sourceId LIMIT 1")
    suspend fun getSourceById(sourceId: Long): PlaylistSourceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSource(source: PlaylistSourceEntity): Long

    @Update
    suspend fun updateSource(source: PlaylistSourceEntity)

    @Query("DELETE FROM playlist_sources WHERE id = :sourceId")
    suspend fun deleteSourceById(sourceId: Long)

    @Query("DELETE FROM channels WHERE sourceId = :sourceId")
    suspend fun deleteChannelsBySource(sourceId: Long)

    @Query("DELETE FROM channels")
    suspend fun deleteAllChannels()

    @Query("DELETE FROM playlist_sources")
    suspend fun deleteAllSources()

    @Query("SELECT * FROM channels ORDER BY id ASC")
    fun observeAllChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId")
    suspend fun getChannelsBySource(sourceId: Long): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE isFavorite = 1 ORDER BY name COLLATE NOCASE ASC")
    suspend fun getFavoriteChannels(): List<ChannelEntity>

    @Query("SELECT DISTINCT groupTitle FROM channels ORDER BY groupTitle COLLATE NOCASE ASC")
    fun observeDistinctGroups(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM channels")
    fun observeTotalChannelCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannelsBatch(channels: List<ChannelEntity>): List<Long>

    @Update
    suspend fun updateChannel(channel: ChannelEntity)

    @Transaction
    suspend fun insertChannelsChunked(channels: List<ChannelEntity>) {
        channels.chunked(500).forEach { chunk ->
            insertChannelsBatch(chunk)
        }
    }

    @Query("SELECT * FROM channels WHERE status = :status ORDER BY score DESC, latencyMs ASC")
    suspend fun getChannelsByStatusSync(status: ChannelStatus = ChannelStatus.ONLINE): List<ChannelEntity>

    @Query(
        """
        UPDATE channels
        SET status = :status,
            statusReason = :reason,
            latencyMs = :latencyMs,
            securityLevel = :securityLevel,
            securitySummary = :securitySummary,
            resolution = :resolution,
            bandwidth = :bandwidth,
            bestUrl = :bestUrl,
            score = :score,
            updatedAt = :updatedAt
        WHERE id = :channelId
        """
    )
    suspend fun updateChannelCheckResult(
        channelId: Long,
        status: ChannelStatus,
        reason: String,
        latencyMs: Long?,
        securityLevel: SecurityLevel,
        securitySummary: String,
        resolution: String = "",
        bandwidth: Long? = null,
        bestUrl: String = "",
        score: Double = 0.0,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM channels WHERE id IN (:channelIds)")
    suspend fun deleteChannelsByIds(channelIds: List<Long>)

    @Transaction
    suspend fun deleteChannelsChunked(channelIds: List<Long>) {
        channelIds.chunked(400).forEach { chunk ->
            deleteChannelsByIds(chunk)
        }
    }

    @Transaction
    suspend fun updateChannelCheckResultsBatch(updates: List<ChannelCheckUpdate>) {
        val now = System.currentTimeMillis()
        updates.forEach { u ->
            updateChannelCheckResult(
                channelId = u.channelId,
                status = u.status,
                reason = u.reason,
                latencyMs = u.latencyMs,
                securityLevel = u.securityLevel,
                securitySummary = u.securitySummary,
                resolution = u.resolution,
                bandwidth = u.bandwidth,
                bestUrl = u.bestUrl,
                score = u.score,
                updatedAt = now,
            )
        }
    }

    @Query("UPDATE channels SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :channelId")
    suspend fun setFavorite(
        channelId: Long,
        isFavorite: Boolean,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE channels SET curationStatus = :curationStatus, updatedAt = :updatedAt WHERE id = :channelId")
    suspend fun updateCurationStatus(
        channelId: Long,
        curationStatus: CurationStatus,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE channels SET curationStatus = :curationStatus, updatedAt = :updatedAt WHERE id IN (:channelIds)")
    suspend fun updateCurationStatusBatch(
        channelIds: List<Long>,
        curationStatus: CurationStatus,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        UPDATE channels
        SET curationStatus = :curationStatus,
            status = :status,
            statusReason = :reason,
            updatedAt = :updatedAt
        WHERE id = :channelId
        """
    )
    suspend fun updateCurationAndChannelStatus(
        channelId: Long,
        curationStatus: CurationStatus,
        status: ChannelStatus,
        reason: String,
        updatedAt: Long = System.currentTimeMillis(),
    )

    // Custom playlists
    @Query("SELECT * FROM custom_playlists ORDER BY updatedAt DESC")
    fun observeCustomPlaylists(): Flow<List<CustomPlaylistEntity>>

    @Query("SELECT * FROM custom_playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getCustomPlaylistById(playlistId: Long): CustomPlaylistEntity?

    @Query("SELECT * FROM custom_playlists")
    suspend fun getAllCustomPlaylists(): List<CustomPlaylistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomPlaylist(playlist: CustomPlaylistEntity): Long

    @Update
    suspend fun updateCustomPlaylist(playlist: CustomPlaylistEntity)

    @Query("DELETE FROM custom_playlists WHERE id = :playlistId")
    suspend fun deleteCustomPlaylistById(playlistId: Long)

    @Query("SELECT COUNT(*) FROM custom_playlist_entries WHERE playlistId = :playlistId AND channelId = :channelId")
    suspend fun countChannelInPlaylist(playlistId: Long, channelId: Long): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM custom_playlist_entries WHERE playlistId = :playlistId")
    suspend fun getMaxSortOrder(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistEntry(entry: CustomPlaylistEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistEntries(entries: List<CustomPlaylistEntryEntity>)

    @Query("DELETE FROM custom_playlist_entries WHERE id = :entryId")
    suspend fun deletePlaylistEntryById(entryId: Long)

    @Query("DELETE FROM custom_playlist_entries")
    suspend fun deleteAllCustomPlaylistEntries()

    @Query(
        """
        UPDATE custom_playlist_entries
        SET customName = :customName, customGroup = :customGroup, customLogoUrl = :customLogoUrl
        WHERE id = :entryId
        """
    )
    suspend fun updatePlaylistEntryDetails(
        entryId: Long,
        customName: String,
        customGroup: String,
        customLogoUrl: String,
    )

    @Query("UPDATE custom_playlist_entries SET sortOrder = :sortOrder WHERE id = :entryId")
    suspend fun updateEntrySortOrder(entryId: Long, sortOrder: Int)

    @Transaction
    suspend fun updateEntriesSortOrder(orderedEntryIds: List<Long>) {
        orderedEntryIds.forEachIndexed { index, entryId ->
            updateEntrySortOrder(entryId, index)
        }
    }

    @Query(
        """
        SELECT
            e.id AS entryId,
            e.playlistId AS playlistId,
            e.channelId AS channelId,
            e.customName AS customName,
            e.customGroup AS customGroup,
            e.customLogoUrl AS customLogoUrl,
            e.sortOrder AS sortOrder,
            c.url AS url,
            c.tvgId AS tvgId,
            c.userAgent AS userAgent,
            c.referrer AS referrer,
            c.status AS status,
            c.statusReason AS statusReason,
            c.latencyMs AS latencyMs,
            c.securityLevel AS securityLevel,
            c.securitySummary AS securitySummary,
            c.isFavorite AS isFavorite,
            c.normKey AS normKey,
            c.resolution AS resolution,
            c.bestUrl AS bestUrl,
            c.score AS score,
            c.curationStatus AS curationStatus
        FROM custom_playlist_entries e
        INNER JOIN channels c ON e.channelId = c.id
        WHERE e.playlistId = :playlistId
        ORDER BY e.sortOrder ASC
        """
    )
    fun observePlaylistEntries(playlistId: Long): Flow<List<PlaylistEntryWithChannel>>

    @Query(
        """
        SELECT
            e.id AS entryId,
            e.playlistId AS playlistId,
            e.channelId AS channelId,
            e.customName AS customName,
            e.customGroup AS customGroup,
            e.customLogoUrl AS customLogoUrl,
            e.sortOrder AS sortOrder,
            c.url AS url,
            c.tvgId AS tvgId,
            c.userAgent AS userAgent,
            c.referrer AS referrer,
            c.status AS status,
            c.statusReason AS statusReason,
            c.latencyMs AS latencyMs,
            c.securityLevel AS securityLevel,
            c.securitySummary AS securitySummary,
            c.isFavorite AS isFavorite,
            c.normKey AS normKey,
            c.resolution AS resolution,
            c.bestUrl AS bestUrl,
            c.score AS score,
            c.curationStatus AS curationStatus
        FROM custom_playlist_entries e
        INNER JOIN channels c ON e.channelId = c.id
        ORDER BY e.playlistId ASC, e.sortOrder ASC
        """
    )
    fun observeAllPlaylistEntries(): Flow<List<PlaylistEntryWithChannel>>

    @Query(
        """
        SELECT
            e.id AS entryId,
            e.playlistId AS playlistId,
            e.channelId AS channelId,
            e.customName AS customName,
            e.customGroup AS customGroup,
            e.customLogoUrl AS customLogoUrl,
            e.sortOrder AS sortOrder,
            c.url AS url,
            c.tvgId AS tvgId,
            c.userAgent AS userAgent,
            c.referrer AS referrer,
            c.status AS status,
            c.statusReason AS statusReason,
            c.latencyMs AS latencyMs,
            c.securityLevel AS securityLevel,
            c.securitySummary AS securitySummary,
            c.isFavorite AS isFavorite,
            c.normKey AS normKey,
            c.resolution AS resolution,
            c.bestUrl AS bestUrl,
            c.score AS score,
            c.curationStatus AS curationStatus
        FROM custom_playlist_entries e
        INNER JOIN channels c ON e.channelId = c.id
        WHERE e.playlistId = :playlistId
        ORDER BY e.sortOrder ASC
        """
    )
    suspend fun getPlaylistEntriesSync(playlistId: Long): List<PlaylistEntryWithChannel>

    @Query("SELECT playlistId, COUNT(*) as count FROM custom_playlist_entries GROUP BY playlistId")
    fun observePlaylistCounts(): Flow<List<PlaylistCountRow>>

    @Query("SELECT * FROM custom_playlist_entries")
    suspend fun getAllCustomPlaylistEntriesSync(): List<CustomPlaylistEntryEntity>

    @Query("SELECT * FROM channels")
    suspend fun getAllChannelsSync(): List<ChannelEntity>

    @Query("SELECT * FROM playlist_sources")
    suspend fun getAllSourcesSync(): List<PlaylistSourceEntity>

    @Query("SELECT * FROM channels WHERE url = :url LIMIT 1")
    suspend fun getChannelByUrl(url: String): ChannelEntity?

    // VOD Sources & Items
    @Query("SELECT * FROM vod_sources ORDER BY lastUpdatedAt DESC")
    fun observeVodSources(): Flow<List<VodSourceEntity>>

    @Query("SELECT * FROM vod_sources")
    suspend fun getAllVodSourcesSync(): List<VodSourceEntity>

    @Query("SELECT * FROM vod_sources WHERE id = :sourceId LIMIT 1")
    suspend fun getVodSourceById(sourceId: Long): VodSourceEntity?

    @Query("SELECT * FROM vod_sources WHERE autoUpdate = 1 AND sourceUrl IS NOT NULL")
    suspend fun getAutoUpdateVodSources(): List<VodSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVodSource(source: VodSourceEntity): Long

    @Update
    suspend fun updateVodSource(source: VodSourceEntity)

    @Query("DELETE FROM vod_sources WHERE id = :sourceId")
    suspend fun deleteVodSourceById(sourceId: Long)

    @Query("DELETE FROM vod_sources")
    suspend fun deleteAllVodSources()

    @Query("SELECT * FROM vod_items ORDER BY id DESC")
    fun observeVodItems(): Flow<List<VodItemEntity>>

    @Query("SELECT * FROM vod_items")
    suspend fun getAllVodItemsSync(): List<VodItemEntity>

    @Query("SELECT * FROM vod_items WHERE id = :id LIMIT 1")
    suspend fun getVodItemById(id: Long): VodItemEntity?

    @Query("DELETE FROM vod_items WHERE id = :id")
    suspend fun deleteVodItemById(id: Long)

    @Query("DELETE FROM vod_items WHERE sourceId = :sourceId")
    suspend fun deleteVodItemsBySource(sourceId: Long)

    @Query("DELETE FROM vod_items")
    suspend fun deleteAllVodItems()

    @Query(
        """
        UPDATE vod_items
        SET posterUrl = CASE WHEN :posterUrl != '' THEN :posterUrl ELSE posterUrl END,
            synopsis = CASE WHEN :synopsis != '' THEN :synopsis ELSE synopsis END,
            year = CASE WHEN :year != '' THEN :year ELSE year END,
            category = CASE WHEN :category != '' AND (category = '' OR category = 'Filmes' OR category = 'Séries' OR category = 'VOD' OR category = 'Outros') THEN :category ELSE category END
        WHERE id = :id
        """,
    )
    suspend fun updateVodItemMetadata(
        id: Long,
        posterUrl: String,
        synopsis: String,
        year: String,
        category: String,
    )

    @Query("UPDATE channels SET logoUrl = :logoUrl WHERE id = :id AND logoUrl = ''")
    suspend fun updateChannelLogoIfBlank(id: Long, logoUrl: String)

    @Query("UPDATE custom_playlist_entries SET customLogoUrl = :logoUrl WHERE channelId = :channelId AND customLogoUrl = ''")
    suspend fun updatePlaylistEntryLogoIfBlank(channelId: Long, logoUrl: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVodItemsBatch(items: List<VodItemEntity>)

    @Transaction
    suspend fun insertVodItemsChunked(items: List<VodItemEntity>) {
        items.chunked(500).forEach { chunk ->
            insertVodItemsBatch(chunk)
        }
    }
}

data class PlaylistCountRow(
    val playlistId: Long,
    val count: Int,
)

data class ChannelCheckUpdate(
    val channelId: Long,
    val status: ChannelStatus,
    val reason: String,
    val latencyMs: Long?,
    val securityLevel: SecurityLevel,
    val securitySummary: String,
    val resolution: String = "",
    val bandwidth: Long? = null,
    val bestUrl: String = "",
    val score: Double = 0.0,
)
