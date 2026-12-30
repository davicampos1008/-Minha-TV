package com.example.data.repository

import android.content.Context
import com.example.data.local.ContentEntity
import com.example.data.local.CurationDao
import com.example.data.local.CurationJobEntity
import com.example.data.local.ExportSnapshotEntity
import com.example.data.local.PlaybackPositionEntity
import com.example.data.local.ServerEntity
import com.example.data.local.ServerLogEntity
import com.example.data.local.StreamEntity
import com.example.data.local.TriageStreamRow
import com.example.data.model.AudioPreference
import com.example.data.model.CurationJobStatus
import com.example.data.model.CurationJobType
import com.example.data.model.DecisionUndoEntry
import com.example.data.model.DecryptedServerCredentials
import com.example.data.model.ServerKind
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus
import com.example.data.model.TriageFilterState
import com.example.security.SecureCredentialStore
import java.util.concurrent.TimeUnit
import kotlin.math.exp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single repository boundary for all SQLite persistence and OS Keystore credential wrapping.
 * UI components never execute raw SQL or touch DAO directly.
 */
class CurationRepository(
    context: Context,
    private val dao: CurationDao,
    val credentialStore: SecureCredentialStore = SecureCredentialStore(context),
) {
    private val prefs = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)

    private val _undoStack = MutableStateFlow<List<DecisionUndoEntry>>(emptyList())
    val undoStack: StateFlow<List<DecisionUndoEntry>> = _undoStack.asStateFlow()

    val servers: Flow<List<ServerEntity>> = dao.observeAllServers()
    val presetServers: Flow<List<ServerEntity>> = dao.observePresetServers()
    val debridConfigs: Flow<List<com.example.data.local.DebridConfigEntity>> = dao.observeDebridConfigs()
    val schemaVersions: Flow<List<com.example.data.local.SchemaVersionEntity>> = dao.observeSchemaVersions()
    val contents: Flow<List<ContentEntity>> = dao.observeAllContents()
    val possibleDuplicates: Flow<List<ContentEntity>> = dao.observePossibleDuplicates()
    val streamGroups: Flow<List<String>> = dao.observeDistinctStreamGroups()
    val contentCount: Flow<Int> = dao.observeContentCount()
    val streamCount: Flow<Int> = dao.observeStreamCount()
    val jobs: Flow<List<CurationJobEntity>> = dao.observeJobs()
    val serverLogs: Flow<List<ServerLogEntity>> = dao.observeServerLogs()
    val exportSnapshots: Flow<List<ExportSnapshotEntity>> = dao.observeExportSnapshots()

    fun observeTriageStreams(filter: TriageFilterState): Flow<List<TriageStreamRow>> =
        dao.observeTriageStreams(
            serverId = filter.serverId,
            status = filter.status,
            decision = filter.decision,
            groupTitle = filter.groupTitle?.takeIf { it.isNotBlank() },
            minHeight = filter.minHeight,
            query = filter.searchQuery.trim(),
            limit = 5000,
        )

    // -------- Settings --------
    fun getMinServerScoreFloor(): Double =
        prefs.getFloat(KEY_MIN_SERVER_SCORE, 0f).toDouble()

    fun setMinServerScoreFloor(floor: Double) {
        prefs.edit().putFloat(KEY_MIN_SERVER_SCORE, floor.coerceIn(0.0, 100.0).toFloat()).apply()
    }

    fun getAudioPreference(): AudioPreference {
        val raw = prefs.getString(KEY_AUDIO_PREF, AudioPreference.ORIGINAL.name)
        return runCatching { AudioPreference.valueOf(raw ?: "") }.getOrDefault(AudioPreference.ORIGINAL)
    }

    fun setAudioPreference(pref: AudioPreference) {
        prefs.edit().putString(KEY_AUDIO_PREF, pref.name).apply()
    }

    fun getMaxStorageMb(): Int = prefs.getInt(KEY_MAX_STORAGE_MB, 250)

    fun setMaxStorageMb(mb: Int) {
        prefs.edit().putInt(KEY_MAX_STORAGE_MB, mb.coerceIn(20, 4096)).apply()
    }

    fun getOpenSubtitlesApiKey(): String =
        credentialStore.decrypt(prefs.getString(KEY_OPENSUBTITLES_KEY, "").orEmpty())

    fun setOpenSubtitlesApiKey(rawKey: String) {
        val encrypted = if (rawKey.isBlank()) "" else credentialStore.encrypt(rawKey.trim())
        prefs.edit().putString(KEY_OPENSUBTITLES_KEY, encrypted).apply()
    }

    // -------- Servers CRUD (with OS Keystore encryption) --------
    suspend fun getAllServers(): List<ServerEntity> = dao.getAllServersSync()

    suspend fun getServerById(id: Long): ServerEntity? = dao.getServerById(id)

    fun decryptServerCredentials(server: ServerEntity): DecryptedServerCredentials =
        credentialStore.decryptCredentials(
            encryptedUsername = server.username,
            encryptedPassword = server.password,
            encryptedMac = server.mac,
            encryptedHeadersJson = server.headersJson,
        )

    suspend fun saveServer(
        existingId: Long? = null,
        label: String,
        kind: ServerKind,
        baseUrl: String,
        username: String = "",
        password: String = "",
        mac: String = "",
        headers: Map<String, String> = emptyMap(),
        enabled: Boolean = true,
        priority: Int = 50,
        maxConnections: Int = 20,
        lastCheckSummary: String = "",
        lastCheckAt: Long? = null,
    ): Long {
        val encUser = credentialStore.encrypt(username.trim())
        val encPass = credentialStore.encrypt(password.trim())
        val encMac = credentialStore.encrypt(mac.trim())
        val encHeaders = credentialStore.encodeHeadersEncrypted(headers)

        return if (existingId != null && existingId > 0L) {
            val prev = dao.getServerById(existingId)
            val updated =
                (prev ?: ServerEntity(label = label, kind = kind, baseUrl = baseUrl)).copy(
                    id = existingId,
                    label = label.trim(),
                    kind = kind,
                    baseUrl = baseUrl.trim(),
                    username = encUser,
                    password = encPass,
                    mac = encMac,
                    headersJson = encHeaders,
                    enabled = enabled,
                    priority = priority.coerceIn(1, 100),
                    maxConnections = maxConnections.coerceIn(1, 50),
                    lastCheckSummary = lastCheckSummary.ifBlank { prev?.lastCheckSummary.orEmpty() },
                    lastCheckAt = lastCheckAt ?: prev?.lastCheckAt,
                )
            dao.updateServer(updated)
            existingId
        } else {
            dao.insertServer(
                ServerEntity(
                    label = label.trim(),
                    kind = kind,
                    baseUrl = baseUrl.trim(),
                    username = encUser,
                    password = encPass,
                    mac = encMac,
                    headersJson = encHeaders,
                    enabled = enabled,
                    priority = priority.coerceIn(1, 100),
                    maxConnections = maxConnections.coerceIn(1, 50),
                    lastCheckSummary = lastCheckSummary,
                    lastCheckAt = lastCheckAt,
                )
            )
        }
    }

    suspend fun setServerEnabled(serverId: Long, enabled: Boolean) {
        dao.setServerEnabled(serverId, enabled)
    }

    suspend fun deleteServer(serverId: Long) {
        val srv = dao.getServerById(serverId)
        if (srv != null && srv.origin == com.example.data.model.ServerOrigin.PRESET) {
            // Preset is immutable in DB; removing only unlinks user adoption and disables it
            dao.updateServer(srv.copy(userAdopted = false, enabled = false))
        } else {
            dao.deleteServerById(serverId)
        }
        dao.deleteOrphanContents()
    }

    suspend fun markAllStreamsDeadForServer(serverId: Long, note: String): Int =
        dao.markAllStreamsDeadForServer(serverId, note)

    suspend fun purgeAllServersAndContents() {
        dao.deleteAllServers()
        dao.deleteAllContents()
    }

    fun decryptDebridKey(encryptedKey: String): String =
        credentialStore.decrypt(encryptedKey)

    suspend fun recomputeServerStats(serverId: Long, summaryNote: String? = null) {
        val server = dao.getServerById(serverId) ?: return
        val totalChecked = dao.countCheckedStreamsForServer(serverId)
        val okWorking = dao.countWorkingStreamsForServer(serverId)
        val avgOkScore = dao.avgOkScoreForServer(serverId)
        val successRate = if (totalChecked > 0) okWorking.toDouble() / totalChecked.toDouble() else 1.0
        val now = System.currentTimeMillis()
        val daysSince =
            server.lastCheckAt?.let {
                ((now - it).coerceAtLeast(0L).toDouble()) / TimeUnit.DAYS.toMillis(1).toDouble()
            } ?: 0.0
        val recencyWeight = exp(-daysSince / 7.0).coerceIn(0.25, 1.0)
        val weightedScore = (avgOkScore * (0.4 + 0.6 * successRate) * recencyWeight).coerceIn(0.0, 120.0)
        val summary = summaryNote ?: "$okWorking/$totalChecked ok (${(successRate * 100).toInt()}%)"
        dao.updateServerStats(
            serverId = serverId,
            globalScore = weightedScore,
            successRate = successRate,
            okCount = okWorking,
            totalChecked = totalChecked,
            summary = summary,
            checkedAt = now,
        )
    }

    // -------- Contents & Streams --------
    suspend fun getContentById(contentId: Long): ContentEntity? = dao.getContentById(contentId)

    suspend fun getStreamsForContent(contentId: Long): List<StreamEntity> = dao.getStreamsForContentSync(contentId)

    suspend fun getStreamsForServer(serverId: Long): List<StreamEntity> = dao.getStreamsForServerSync(serverId)

    suspend fun getStreamsPrioritizedForProbe(serverId: Long?, todayStartMs: Long, limit: Int = 2000): List<StreamEntity> =
        dao.getStreamsPrioritizedForProbe(serverId, todayStartMs, limit)

    suspend fun upsertResolvedContentAndInsertStream(
        contentCandidate: ContentEntity,
        streamCandidate: StreamEntity,
    ): Pair<Long, Long> {
        val existingByKey = dao.getContentByCanonicalKey(contentCandidate.canonicalKey)
        val contentId =
            if (existingByKey != null) {
                existingByKey.id
            } else {
                val inserted = dao.insertContentIgnore(contentCandidate)
                if (inserted > 0L) inserted
                else dao.getContentByCanonicalKey(contentCandidate.canonicalKey)?.id ?: 0L
            }
        if (contentId <= 0L) return 0L to 0L
        val streamId = dao.insertStreamIgnore(streamCandidate.copy(contentId = contentId))
        return contentId to streamId
    }

    suspend fun findContentByImdb(imdbId: String): ContentEntity? = dao.getContentByImdbId(imdbId)

    suspend fun findContentByTmdb(tmdbId: Int, season: Int?, episode: Int?): ContentEntity? =
        dao.getContentByTmdbId(tmdbId, season, episode)

    suspend fun findContentsByNormalizedTitle(normalizedTitle: String): List<ContentEntity> =
        dao.findContentsByNormalizedTitle(normalizedTitle)

    suspend fun mergeDuplicateContent(duplicateId: Long, targetId: Long) {
        if (duplicateId == targetId) return
        dao.reassignStreamsContent(sourceContentId = duplicateId, targetContentId = targetId)
        dao.deleteContentById(duplicateId)
    }

    suspend fun confirmDistinctContent(contentId: Long) {
        dao.clearDuplicateFlag(contentId, "Confirmado distinto pelo usuário")
    }

    suspend fun setPreferredServer(contentId: Long, serverId: Long?) {
        dao.setPreferredServer(contentId, serverId)
    }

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
    ) {
        dao.updateStreamProbeResult(
            streamId = streamId,
            resolvedUrl = resolvedUrl,
            container = container,
            height = height,
            bitrateKbps = bitrateKbps,
            status = status,
            latencyMs = latencyMs,
            score = score,
            scoreReason = scoreReason,
            note = note,
            consecutiveFailures = consecutiveFailures,
            checkedAt = checkedAt,
        )
    }

    suspend fun setStreamDecision(streamId: Long, decision: StreamDecision, labelForUndo: String = "") {
        val current = dao.getStreamById(streamId) ?: return
        if (current.decision == decision) return
        dao.updateStreamDecision(streamId, decision)
        val entry =
            DecisionUndoEntry(
                streamId = streamId,
                previousDecision = current.decision,
                newDecision = decision,
                label = labelForUndo.ifBlank { current.rawTitle.ifBlank { "Stream #$streamId" } },
            )
        _undoStack.value = (_undoStack.value + entry).takeLast(50)
    }

    suspend fun undoLastDecision(): DecisionUndoEntry? {
        val stack = _undoStack.value
        val last = stack.lastOrNull() ?: return null
        _undoStack.value = stack.dropLast(1)
        dao.updateStreamDecision(last.streamId, last.previousDecision)
        return last
    }

    suspend fun bulkKeepAlive(serverId: Long?) = dao.bulkKeepAlive(serverId)

    suspend fun bulkKillDead(serverId: Long?) = dao.bulkKillDead(serverId)

    suspend fun bulkKillSlowAbove(serverId: Long?, maxLatencyMs: Long) = dao.bulkKillSlowAbove(serverId, maxLatencyMs)

    suspend fun getExportableStreams(includeDead: Boolean = false): List<TriageStreamRow> =
        dao.getExportableStreamsSync(includeDead)

    // -------- Jobs, Rotating Logs, Pruning, Snapshots, Playback --------
    suspend fun createJob(
        jobType: CurationJobType,
        serverId: Long?,
        totalItems: Int = 0,
        payloadJson: String = "",
    ): Long =
        dao.insertJob(
            CurationJobEntity(
                jobType = jobType,
                serverId = serverId,
                status = CurationJobStatus.QUEUED,
                totalItems = totalItems,
                payloadJson = payloadJson,
            )
        )

    suspend fun updateJobProgress(
        jobId: Long,
        status: CurationJobStatus,
        processed: Int,
        total: Int,
        offsetCursor: Int,
        lastError: String? = null,
    ) {
        dao.updateJobProgress(
            jobId = jobId,
            status = status,
            processed = processed,
            total = total,
            offsetCursor = offsetCursor,
            lastError = lastError?.let { SecureCredentialStore.redactSecrets(it) },
        )
    }

    suspend fun getJobById(jobId: Long): CurationJobEntity? = dao.getJobById(jobId)

    suspend fun getIncompleteJobs(): List<CurationJobEntity> = dao.getIncompleteJobsSync()

    suspend fun pauseInterruptedJobsOnBoot() = dao.pauseInterruptedRunningJobs()

    suspend fun appendServerLog(serverId: Long?, level: String, message: String, detail: String = "") {
        dao.insertServerLog(
            ServerLogEntity(
                serverId = serverId,
                level = level,
                message = SecureCredentialStore.redactSecrets(message).take(280),
                detail = SecureCredentialStore.redactSecrets(detail).take(800),
            )
        )
        dao.trimLogs(maxRows = 500)
    }

    suspend fun clearLogs(serverId: Long? = null) = dao.clearLogs(serverId)

    suspend fun pruneDeadStreams(olderThanDays: Int = 7): Pair<Int, Int> {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(olderThanDays.toLong().coerceAtLeast(0L))
        val removedStreams = dao.pruneDeadStreamsOlderThan(cutoff)
        val removedContents = dao.deleteOrphanContents()
        dao.trimLogs(maxRows = 300)
        return removedStreams to removedContents
    }

    suspend fun recordExportSnapshot(
        format: String,
        title: String,
        itemCount: Int,
        outputUri: String = "",
        payloadSummary: String = "",
    ): Long =
        dao.insertExportSnapshot(
            ExportSnapshotEntity(
                format = format,
                title = title,
                itemCount = itemCount,
                outputUri = outputUri,
                payloadSummary = payloadSummary.take(400),
            )
        )

    suspend fun getPlaybackPosition(contentId: Long): PlaybackPositionEntity? =
        dao.getPlaybackPosition(contentId)

    suspend fun savePlaybackPosition(contentId: Long, positionMs: Long, durationMs: Long) {
        if (contentId <= 0L) return
        dao.upsertPlaybackPosition(
            PlaybackPositionEntity(
                contentId = contentId,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
            )
        )
    }

    companion object {
        private const val SETTINGS_PREFS = "minhatv_curation_settings"
        private const val KEY_MIN_SERVER_SCORE = "min_server_score"
        private const val KEY_AUDIO_PREF = "audio_pref"
        private const val KEY_MAX_STORAGE_MB = "max_storage_mb"
        private const val KEY_OPENSUBTITLES_KEY = "opensubtitles_key_enc"
    }
}
