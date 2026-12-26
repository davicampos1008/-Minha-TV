package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.ContentKind
import com.example.data.model.CurationJobStatus
import com.example.data.model.CurationJobType
import com.example.data.model.DebridProvider
import com.example.data.model.ServerKind
import com.example.data.model.ServerOrigin
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus

@Entity(
    tableName = "servers",
    indices = [
        Index("kind"),
        Index("enabled"),
        Index("global_score"),
        Index("origin"),
        Index("preset_id"),
        Index("debrid_config_id"),
    ],
)
data class ServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val kind: ServerKind,
    @ColumnInfo(name = "base_url") val baseUrl: String,
    /** Encrypted via SecureCredentialStore (AndroidKeyStore AES-GCM). */
    val username: String = "",
    /** Encrypted via SecureCredentialStore (AndroidKeyStore AES-GCM). */
    val password: String = "",
    /** Encrypted via SecureCredentialStore (AndroidKeyStore AES-GCM). */
    val mac: String = "",
    /** Encrypted JSON map of custom HTTP headers (User-Agent, Referer, Cookie, etc). */
    @ColumnInfo(name = "headers_json") val headersJson: String = "",
    val enabled: Boolean = true,
    val priority: Int = 50,
    @ColumnInfo(name = "max_connections") val maxConnections: Int = 20,
    @ColumnInfo(name = "global_score") val globalScore: Double = 0.0,
    @ColumnInfo(name = "success_rate") val successRate: Double = 1.0,
    @ColumnInfo(name = "ok_count") val okCount: Int = 0,
    @ColumnInfo(name = "total_checked") val totalChecked: Int = 0,
    @ColumnInfo(name = "last_check_summary") val lastCheckSummary: String = "",
    @ColumnInfo(name = "last_check_at") val lastCheckAt: Long? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    val origin: ServerOrigin = ServerOrigin.USER,
    @ColumnInfo(name = "preset_id") val presetId: String? = null,
    @ColumnInfo(name = "preset_tags") val presetTags: String = "",
    @ColumnInfo(name = "needs_debrid") val needsDebrid: Boolean = false,
    @ColumnInfo(name = "preset_note") val presetNote: String = "",
    @ColumnInfo(name = "preset_obsolete") val presetObsolete: Boolean = false,
    @ColumnInfo(name = "user_adopted") val userAdopted: Boolean = true,
    @ColumnInfo(name = "debrid_config_id") val debridConfigId: Long? = null,
    @ColumnInfo(name = "base_url_template") val baseUrlTemplate: String = "",
)

@Entity(
    tableName = "debrid_configs",
    indices = [Index("provider")],
)
data class DebridConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val provider: DebridProvider,
    /** Encrypted API Key via SecureCredentialStore. Never stored in plaintext. */
    @ColumnInfo(name = "api_key_enc") val apiKeyEnc: String,
    @ColumnInfo(name = "quality_filters") val qualityFilters: String = "",
    @ColumnInfo(name = "language_filters") val languageFilters: String = "",
    val username: String = "",
    @ColumnInfo(name = "plan_name") val planName: String = "",
    @ColumnInfo(name = "expires_at_ms") val expiresAtMs: Long? = null,
    @ColumnInfo(name = "last_status") val lastStatus: String = "VALID",
    @ColumnInfo(name = "last_validated_at") val lastValidatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "preset_catalog_state")
data class PresetCatalogStateEntity(
    @PrimaryKey val id: Int = 1,
    val version: Int = 0,
    val checksum: String = "",
    @ColumnInfo(name = "imported_at") val importedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "schema_version")
data class SchemaVersionEntity(
    @PrimaryKey val version: Int,
    val checksum: String,
    @ColumnInfo(name = "migration_summary") val migrationSummary: String,
    @ColumnInfo(name = "backup_path") val backupPath: String = "",
    @ColumnInfo(name = "applied_at") val appliedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "contents",
    indices = [
        Index(value = ["canonical_key"], unique = true),
        Index("kind"),
        Index("normalized_title"),
        Index("imdb_id"),
        Index("tmdb_id"),
        Index("possible_duplicate_of"),
    ],
)
data class ContentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "canonical_key") val canonicalKey: String,
    val kind: ContentKind,
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    @ColumnInfo(name = "duration_sec") val durationSec: Int? = null,
    @ColumnInfo(name = "imdb_id") val imdbId: String? = null,
    @ColumnInfo(name = "tmdb_id") val tmdbId: Int? = null,
    val poster: String = "",
    val plot: String = "",
    @ColumnInfo(name = "group_title") val groupTitle: String = "",
    @ColumnInfo(name = "normalized_title") val normalizedTitle: String = "",
    @ColumnInfo(name = "match_confidence") val matchConfidence: Double = 1.0,
    @ColumnInfo(name = "match_reason") val matchReason: String = "",
    @ColumnInfo(name = "possible_duplicate_of") val possibleDuplicateOf: Long? = null,
    @ColumnInfo(name = "preferred_server_id") val preferredServerId: Long? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "streams",
    foreignKeys = [
        ForeignKey(
            entity = ContentEntity::class,
            parentColumns = ["id"],
            childColumns = ["content_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ServerEntity::class,
            parentColumns = ["id"],
            childColumns = ["server_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["server_id", "raw_url"], unique = true),
        Index("content_id"),
        Index("server_id"),
        Index("status"),
        Index("decision"),
        Index("score"),
        Index("group_title"),
        Index("checked_at"),
    ],
)
data class StreamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "content_id") val contentId: Long,
    @ColumnInfo(name = "server_id") val serverId: Long,
    @ColumnInfo(name = "raw_url") val rawUrl: String,
    @ColumnInfo(name = "resolved_url") val resolvedUrl: String = "",
    val container: String = "",
    val height: Int? = null,
    @ColumnInfo(name = "bitrate_kbps") val bitrateKbps: Int? = null,
    @ColumnInfo(name = "audio_lang") val audioLang: String = "",
    @ColumnInfo(name = "subs_lang") val subsLang: String = "",
    val status: StreamStatus = StreamStatus.UNCHECKED,
    @ColumnInfo(name = "latency_ms") val latencyMs: Long? = null,
    val score: Double = 0.0,
    val decision: StreamDecision = StreamDecision.AUTO,
    val note: String = "",
    @ColumnInfo(name = "score_reason") val scoreReason: String = "",
    @ColumnInfo(name = "consecutive_failures") val consecutiveFailures: Int = 0,
    @ColumnInfo(name = "group_title") val groupTitle: String = "",
    @ColumnInfo(name = "raw_title") val rawTitle: String = "",
    @ColumnInfo(name = "tvg_id") val tvgId: String = "",
    @ColumnInfo(name = "tvg_logo") val tvgLogo: String = "",
    @ColumnInfo(name = "checked_at") val checkedAt: Long? = null,
)

@Entity(
    tableName = "curation_jobs",
    indices = [
        Index("server_id"),
        Index("status"),
        Index("job_type"),
    ],
)
data class CurationJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "job_type") val jobType: CurationJobType,
    @ColumnInfo(name = "server_id") val serverId: Long?,
    val status: CurationJobStatus = CurationJobStatus.QUEUED,
    @ColumnInfo(name = "processed_items") val processedItems: Int = 0,
    @ColumnInfo(name = "total_items") val totalItems: Int = 0,
    @ColumnInfo(name = "offset_cursor") val offsetCursor: Int = 0,
    @ColumnInfo(name = "last_error") val lastError: String? = null,
    @ColumnInfo(name = "payload_json") val payloadJson: String = "",
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "server_logs",
    indices = [
        Index("server_id"),
        Index("created_at"),
    ],
)
data class ServerLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "server_id") val serverId: Long?,
    val level: String = "ERROR",
    val message: String,
    val detail: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "export_snapshots",
    indices = [Index("created_at")],
)
data class ExportSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val format: String,
    val title: String,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "output_uri") val outputUri: String = "",
    @ColumnInfo(name = "payload_summary") val payloadSummary: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "playback_positions")
data class PlaybackPositionEntity(
    @PrimaryKey @ColumnInfo(name = "content_id") val contentId: Long,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
)

data class TriageStreamRow(
    val streamId: Long,
    val contentId: Long,
    val serverId: Long,
    val serverLabel: String,
    val serverKind: ServerKind,
    val contentTitle: String,
    val contentKind: ContentKind,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val poster: String,
    val canonicalKey: String,
    val possibleDuplicateOf: Long?,
    val preferredServerId: Long?,
    val rawUrl: String,
    val resolvedUrl: String,
    val container: String,
    val height: Int?,
    val bitrateKbps: Int?,
    val audioLang: String,
    val subsLang: String,
    val status: StreamStatus,
    val latencyMs: Long?,
    val score: Double,
    val scoreReason: String,
    val decision: StreamDecision,
    val note: String,
    val groupTitle: String,
    val rawTitle: String,
    val tvgId: String,
    val tvgLogo: String,
    val checkedAt: Long?,
)
