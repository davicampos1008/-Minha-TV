package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.CurationJobStatus
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface CurationDao {

    // -------- Servers --------
    @Query("SELECT * FROM servers WHERE origin != 'PRESET' OR user_adopted = 1 ORDER BY priority DESC, global_score DESC, id ASC")
    fun observeAllServers(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE origin = 'PRESET' ORDER BY preset_obsolete ASC, user_adopted DESC, label COLLATE NOCASE ASC")
    fun observePresetServers(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE origin != 'PRESET' OR user_adopted = 1 ORDER BY priority DESC, global_score DESC, id ASC")
    suspend fun getAllServersSync(): List<ServerEntity>

    @Query("SELECT * FROM servers WHERE origin = 'PRESET'")
    suspend fun getAllPresetServersSync(): List<ServerEntity>

    @Query("SELECT * FROM servers WHERE debrid_config_id = :debridConfigId")
    suspend fun getServersByDebridConfigId(debridConfigId: Long): List<ServerEntity>

    @Query("SELECT * FROM servers WHERE id = :id LIMIT 1")
    suspend fun getServerById(id: Long): ServerEntity?

    @Query("SELECT * FROM servers WHERE preset_id = :presetId LIMIT 1")
    suspend fun getServerByPresetId(presetId: String): ServerEntity?

    @Insert
    suspend fun insertServer(server: ServerEntity): Long

    @Update
    suspend fun updateServer(server: ServerEntity)

    @Query("UPDATE servers SET enabled = :enabled WHERE id = :serverId")
    suspend fun setServerEnabled(serverId: Long, enabled: Boolean)

    @Query("UPDATE servers SET enabled = 1, user_adopted = 1 WHERE id = :serverId")
    suspend fun adoptPresetServer(serverId: Long)

    @Query("UPDATE servers SET base_url = :newBaseUrl WHERE id = :serverId")
    suspend fun updateServerBaseUrl(serverId: Long, newBaseUrl: String)

    @Query("UPDATE servers SET preset_obsolete = :obsolete WHERE id = :serverId")
    suspend fun markPresetObsolete(serverId: Long, obsolete: Boolean)

    @Query(
        """
        UPDATE servers SET
            global_score = :globalScore,
            success_rate = :successRate,
            ok_count = :okCount,
            total_checked = :totalChecked,
            last_check_summary = :summary,
            last_check_at = :checkedAt
        WHERE id = :serverId
        """
    )
    suspend fun updateServerStats(
        serverId: Long,
        globalScore: Double,
        successRate: Double,
        okCount: Int,
        totalChecked: Int,
        summary: String,
        checkedAt: Long,
    )

    @Query("DELETE FROM servers WHERE id = :serverId")
    suspend fun deleteServerById(serverId: Long)

    @Query("DELETE FROM servers")
    suspend fun deleteAllServers()

    @Query("DELETE FROM contents")
    suspend fun deleteAllContents()

    // -------- Preset Catalog State & Debrid Configs & Schema Version --------
    @Query("SELECT * FROM preset_catalog_state WHERE id = 1 LIMIT 1")
    suspend fun getPresetCatalogState(): PresetCatalogStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPresetCatalogState(state: PresetCatalogStateEntity)

    @Query("SELECT * FROM debrid_configs ORDER BY created_at DESC")
    fun observeDebridConfigs(): Flow<List<DebridConfigEntity>>

    @Query("SELECT * FROM debrid_configs ORDER BY created_at DESC")
    suspend fun getAllDebridConfigsSync(): List<DebridConfigEntity>

    @Query("SELECT * FROM debrid_configs WHERE id = :id LIMIT 1")
    suspend fun getDebridConfigById(id: Long): DebridConfigEntity?

    @Insert
    suspend fun insertDebridConfig(config: DebridConfigEntity): Long

    @Update
    suspend fun updateDebridConfig(config: DebridConfigEntity)

    @Query("UPDATE debrid_configs SET last_status = :status, last_validated_at = :validatedAt WHERE id = :configId")
    suspend fun updateDebridConfigStatus(configId: Long, status: String, validatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM schema_version ORDER BY version DESC")
    fun observeSchemaVersions(): Flow<List<SchemaVersionEntity>>

    @Query("SELECT * FROM schema_version ORDER BY version DESC LIMIT 1")
    suspend fun getLatestSchemaVersion(): SchemaVersionEntity?

    // -------- Contents --------
    @Query("SELECT * FROM contents ORDER BY updated_at DESC")
    fun observeAllContents(): Flow<List<ContentEntity>>

    @Query("SELECT * FROM contents ORDER BY title COLLATE NOCASE ASC LIMIT :limit OFFSET :offset")
    suspend fun getContentsPaged(limit: Int, offset: Int): List<ContentEntity>

    @Query("SELECT * FROM contents WHERE id = :id LIMIT 1")
    suspend fun getContentById(id: Long): ContentEntity?

    @Query("SELECT * FROM contents WHERE canonical_key = :canonicalKey LIMIT 1")
    suspend fun getContentByCanonicalKey(canonicalKey: String): ContentEntity?

    @Query("SELECT * FROM contents WHERE imdb_id = :imdbId LIMIT 1")
    suspend fun getContentByImdbId(imdbId: String): ContentEntity?

    @Query("SELECT * FROM contents WHERE tmdb_id = :tmdbId AND COALESCE(season, -1) = COALESCE(:season, -1) AND COALESCE(episode, -1) = COALESCE(:episode, -1) LIMIT 1")
    suspend fun getContentByTmdbId(tmdbId: Int, season: Int?, episode: Int?): ContentEntity?

    @Query("SELECT * FROM contents WHERE normalized_title = :normalizedTitle LIMIT 25")
    suspend fun findContentsByNormalizedTitle(normalizedTitle: String): List<ContentEntity>

    @Query("SELECT * FROM contents WHERE possible_duplicate_of IS NOT NULL ORDER BY updated_at DESC")
    fun observePossibleDuplicates(): Flow<List<ContentEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertContentIgnore(content: ContentEntity): Long

    @Update
    suspend fun updateContent(content: ContentEntity)

    @Query("UPDATE contents SET preferred_server_id = :serverId, updated_at = :now WHERE id = :contentId")
    suspend fun setPreferredServer(contentId: Long, serverId: Long?, now: Long = System.currentTimeMillis())

    @Query("UPDATE contents SET possible_duplicate_of = NULL, match_reason = :reason, updated_at = :now WHERE id = :contentId")
    suspend fun clearDuplicateFlag(contentId: Long, reason: String, now: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM contents")
    fun observeContentCount(): Flow<Int>

    // -------- Streams --------
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStreamIgnore(stream: StreamEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStreamsIgnore(streams: List<StreamEntity>): List<Long>

    @Query("SELECT * FROM streams WHERE server_id = :serverId AND raw_url = :rawUrl LIMIT 1")
    suspend fun getStreamByServerAndUrl(serverId: Long, rawUrl: String): StreamEntity?

    @Query("SELECT * FROM streams WHERE id = :streamId LIMIT 1")
    suspend fun getStreamById(streamId: Long): StreamEntity?

    @Query("SELECT * FROM streams WHERE content_id = :contentId ORDER BY score DESC")
    suspend fun getStreamsForContentSync(contentId: Long): List<StreamEntity>

    @Query("SELECT * FROM streams WHERE server_id = :serverId ORDER BY id ASC")
    suspend fun getStreamsForServerSync(serverId: Long): List<StreamEntity>

    @Query(
        """
        SELECT * FROM streams
        WHERE (:serverId IS NULL OR server_id = :serverId)
        ORDER BY
            CASE
                WHEN status = 'OK' AND (checked_at IS NULL OR checked_at < :todayStartMs) THEN 0
                WHEN status = 'UNCHECKED' THEN 1
                WHEN status = 'SLOW' THEN 2
                WHEN status = 'OK' THEN 3
                ELSE 4
            END ASC,
            checked_at ASC
        LIMIT :limit
        """
    )
    suspend fun getStreamsPrioritizedForProbe(
        serverId: Long?,
        todayStartMs: Long,
        limit: Int = 2000,
    ): List<StreamEntity>

    @Query(
        """
        UPDATE streams SET
            resolved_url = :resolvedUrl,
            container = :container,
            height = :height,
            bitrate_kbps = :bitrateKbps,
            status = :status,
            latency_ms = :latencyMs,
            score = :score,
            score_reason = :scoreReason,
            note = :note,
            consecutive_failures = :consecutiveFailures,
            checked_at = :checkedAt
        WHERE id = :streamId
        """
    )
    suspend fun updateStreamProbeResult(
        streamId: Long,
        resolvedUrl: String,
        container: String,
        height: Int?,
        bitrateKbps: Int?,
        status: StreamStatus,
        latencyMs: Long?,
        score: Double,
        scoreReason: String,
        note: String,
        consecutiveFailures: Int,
        checkedAt: Long,
    )

    @Query("UPDATE streams SET decision = :decision WHERE id = :streamId")
    suspend fun updateStreamDecision(streamId: Long, decision: StreamDecision)

    @Query("UPDATE streams SET status = 'DEAD', score = 0.0, note = :note, checked_at = :checkedAt WHERE server_id = :serverId")
    suspend fun markAllStreamsDeadForServer(
        serverId: Long,
        note: String,
        checkedAt: Long = System.currentTimeMillis(),
    ): Int

    @Query("UPDATE streams SET content_id = :targetContentId WHERE content_id = :sourceContentId")
    suspend fun reassignStreamsContent(sourceContentId: Long, targetContentId: Long)

    @Query("DELETE FROM contents WHERE id = :contentId")
    suspend fun deleteContentById(contentId: Long)

    @Query("UPDATE streams SET decision = 'KEEP' WHERE (:serverId IS NULL OR server_id = :serverId) AND status IN ('OK', 'SLOW')")
    suspend fun bulkKeepAlive(serverId: Long?)

    @Query("UPDATE streams SET decision = 'KILL' WHERE (:serverId IS NULL OR server_id = :serverId) AND status = 'DEAD'")
    suspend fun bulkKillDead(serverId: Long?)

    @Query("UPDATE streams SET decision = 'KILL' WHERE (:serverId IS NULL OR server_id = :serverId) AND latency_ms IS NOT NULL AND latency_ms > :maxLatencyMs")
    suspend fun bulkKillSlowAbove(serverId: Long?, maxLatencyMs: Long)

    @Query(
        """
        SELECT
            s.id AS streamId,
            s.content_id AS contentId,
            s.server_id AS serverId,
            srv.label AS serverLabel,
            srv.kind AS serverKind,
            c.title AS contentTitle,
            c.kind AS contentKind,
            c.year AS year,
            c.season AS season,
            c.episode AS episode,
            c.poster AS poster,
            c.canonical_key AS canonicalKey,
            c.possible_duplicate_of AS possibleDuplicateOf,
            c.preferred_server_id AS preferredServerId,
            s.raw_url AS rawUrl,
            s.resolved_url AS resolvedUrl,
            s.container AS container,
            s.height AS height,
            s.bitrate_kbps AS bitrateKbps,
            s.audio_lang AS audioLang,
            s.subs_lang AS subsLang,
            s.status AS status,
            s.latency_ms AS latencyMs,
            s.score AS score,
            s.score_reason AS scoreReason,
            s.decision AS decision,
            s.note AS note,
            s.group_title AS groupTitle,
            s.raw_title AS rawTitle,
            s.tvg_id AS tvgId,
            s.tvg_logo AS tvgLogo,
            s.checked_at AS checkedAt
        FROM streams s
        INNER JOIN servers srv ON srv.id = s.server_id
        INNER JOIN contents c ON c.id = s.content_id
        WHERE (:serverId IS NULL OR s.server_id = :serverId)
          AND (:status IS NULL OR s.status = :status)
          AND (:decision IS NULL OR s.decision = :decision)
          AND (:groupTitle IS NULL OR s.group_title = :groupTitle)
          AND (:minHeight IS NULL OR COALESCE(s.height, 0) >= :minHeight)
          AND (:query = '' OR c.title LIKE '%' || :query || '%' OR s.raw_title LIKE '%' || :query || '%' OR s.group_title LIKE '%' || :query || '%')
        ORDER BY s.score DESC, s.id ASC
        LIMIT :limit
        """
    )
    fun observeTriageStreams(
        serverId: Long?,
        status: StreamStatus?,
        decision: StreamDecision?,
        groupTitle: String?,
        minHeight: Int?,
        query: String,
        limit: Int = 5000,
    ): Flow<List<TriageStreamRow>>

    @Query(
        """
        SELECT
            s.id AS streamId,
            s.content_id AS contentId,
            s.server_id AS serverId,
            srv.label AS serverLabel,
            srv.kind AS serverKind,
            c.title AS contentTitle,
            c.kind AS contentKind,
            c.year AS year,
            c.season AS season,
            c.episode AS episode,
            c.poster AS poster,
            c.canonical_key AS canonicalKey,
            c.possible_duplicate_of AS possibleDuplicateOf,
            c.preferred_server_id AS preferredServerId,
            s.raw_url AS rawUrl,
            s.resolved_url AS resolvedUrl,
            s.container AS container,
            s.height AS height,
            s.bitrate_kbps AS bitrateKbps,
            s.audio_lang AS audioLang,
            s.subs_lang AS subsLang,
            s.status AS status,
            s.latency_ms AS latencyMs,
            s.score AS score,
            s.score_reason AS scoreReason,
            s.decision AS decision,
            s.note AS note,
            s.group_title AS groupTitle,
            s.raw_title AS rawTitle,
            s.tvg_id AS tvgId,
            s.tvg_logo AS tvgLogo,
            s.checked_at AS checkedAt
        FROM streams s
        INNER JOIN servers srv ON srv.id = s.server_id
        INNER JOIN contents c ON c.id = s.content_id
        WHERE s.decision = 'KEEP'
           OR (s.decision = 'AUTO' AND s.status = 'OK')
           OR (:includeDead = 1 AND s.status = 'DEAD' AND s.decision != 'KILL')
        ORDER BY s.group_title COLLATE NOCASE ASC, s.score DESC
        """
    )
    suspend fun getExportableStreamsSync(includeDead: Boolean = false): List<TriageStreamRow>

    @Query("SELECT DISTINCT group_title FROM streams WHERE group_title != '' ORDER BY group_title COLLATE NOCASE ASC")
    fun observeDistinctStreamGroups(): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM streams")
    fun observeStreamCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM streams WHERE server_id = :serverId")
    suspend fun countStreamsForServer(serverId: Long): Int

    @Query("SELECT COUNT(*) FROM streams WHERE server_id = :serverId AND status IN ('OK', 'SLOW')")
    suspend fun countWorkingStreamsForServer(serverId: Long): Int

    @Query("SELECT COUNT(*) FROM streams WHERE server_id = :serverId AND status != 'UNCHECKED'")
    suspend fun countCheckedStreamsForServer(serverId: Long): Int

    @Query("SELECT COALESCE(AVG(score), 0.0) FROM streams WHERE server_id = :serverId AND status = 'OK'")
    suspend fun avgOkScoreForServer(serverId: Long): Double

    @Query("DELETE FROM streams WHERE status = 'DEAD' AND decision != 'KEEP' AND COALESCE(checked_at, 0) < :olderThanMs")
    suspend fun pruneDeadStreamsOlderThan(olderThanMs: Long): Int

    @Query("DELETE FROM contents WHERE id NOT IN (SELECT DISTINCT content_id FROM streams)")
    suspend fun deleteOrphanContents(): Int

    // -------- Jobs --------
    @Query("SELECT * FROM curation_jobs ORDER BY created_at DESC LIMIT 60")
    fun observeJobs(): Flow<List<CurationJobEntity>>

    @Query("SELECT * FROM curation_jobs WHERE status IN ('QUEUED', 'RUNNING', 'PAUSED') ORDER BY created_at ASC")
    suspend fun getIncompleteJobsSync(): List<CurationJobEntity>

    @Query("SELECT * FROM curation_jobs WHERE id = :jobId LIMIT 1")
    suspend fun getJobById(jobId: Long): CurationJobEntity?

    @Insert
    suspend fun insertJob(job: CurationJobEntity): Long

    @Query(
        """
        UPDATE curation_jobs SET
            status = :status,
            processed_items = :processed,
            total_items = :total,
            offset_cursor = :offsetCursor,
            last_error = :lastError,
            updated_at = :updatedAt
        WHERE id = :jobId
        """
    )
    suspend fun updateJobProgress(
        jobId: Long,
        status: CurationJobStatus,
        processed: Int,
        total: Int,
        offsetCursor: Int,
        lastError: String?,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE curation_jobs SET status = 'PAUSED', updated_at = :now WHERE status = 'RUNNING'")
    suspend fun pauseInterruptedRunningJobs(now: Long = System.currentTimeMillis())

    // -------- Logs --------
    @Query("SELECT * FROM server_logs ORDER BY created_at DESC LIMIT 300")
    fun observeServerLogs(): Flow<List<ServerLogEntity>>

    @Insert
    suspend fun insertServerLog(log: ServerLogEntity): Long

    @Query(
        """
        DELETE FROM server_logs WHERE id NOT IN (
            SELECT id FROM server_logs ORDER BY created_at DESC LIMIT :maxRows
        )
        """
    )
    suspend fun trimLogs(maxRows: Int = 500)

    @Query("DELETE FROM server_logs WHERE (:serverId IS NULL OR server_id = :serverId)")
    suspend fun clearLogs(serverId: Long? = null)

    // -------- Export Snapshots --------
    @Query("SELECT * FROM export_snapshots ORDER BY created_at DESC LIMIT 50")
    fun observeExportSnapshots(): Flow<List<ExportSnapshotEntity>>

    @Insert
    suspend fun insertExportSnapshot(snapshot: ExportSnapshotEntity): Long

    // -------- Playback Positions --------
    @Query("SELECT * FROM playback_positions WHERE content_id = :contentId LIMIT 1")
    suspend fun getPlaybackPosition(contentId: Long): PlaybackPositionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaybackPosition(pos: PlaybackPositionEntity)
}
