package com.example.curation

import com.example.data.local.ContentEntity
import com.example.data.local.StreamEntity
import com.example.data.model.StreamStatus
import com.example.data.repository.CurationRepository
import kotlin.math.min

/**
 * Pure failover state machine & telemetry handler for Module 7:
 * - play(content_id) starts from ranked stream queue (highest score first, preferred server pinned).
 * - Automatic failover on network error, 403, 404, 10s no-first-frame timeout, or >8s buffer stall.
 * - Up to 3 automatic failover attempts; manual switches never consume the auto retry budget.
 * - Emits discrete switch notices ("Servidor A falhou, tentando Servidor B") and logs failure telemetry.
 */
data class FailoverSessionState(
    val content: ContentEntity? = null,
    val queue: List<RankedStreamOption> = emptyList(),
    val currentIndex: Int = 0,
    val autoAttemptsUsed: Int = 0,
    val maxAutoAttempts: Int = 3,
    val allFailed: Boolean = false,
    val lastSwitchToast: String? = null,
    val lastErrorDetail: String = "",
    val resumePositionMs: Long = 0L,
) {
    val activeOption: RankedStreamOption?
        get() = queue.getOrNull(currentIndex)
}

class PlaybackFailoverController(
    private val repository: CurationRepository,
) {
    suspend fun prepareQueue(contentId: Long): FailoverSessionState {
        val content = repository.getContentById(contentId)
        val streams = repository.getStreamsForContent(contentId)
        val servers = repository.getAllServers().associateBy { it.id }
        val floor = repository.getMinServerScoreFloor()
        val ranked = ScoringEngine.buildPlaybackQueue(content, streams, servers, floor)
        val savedPos = repository.getPlaybackPosition(contentId)?.positionMs ?: 0L
        return FailoverSessionState(
            content = content,
            queue = ranked,
            currentIndex = 0,
            autoAttemptsUsed = 0,
            allFailed = ranked.isEmpty(),
            lastErrorDetail = if (ranked.isEmpty()) "Nenhum servidor ativo disponível para este conteúdo." else "",
            resumePositionMs = savedPos,
        )
    }

    suspend fun handleAutomaticFailure(
        current: FailoverSessionState,
        failureReason: String,
    ): FailoverSessionState {
        val failedOpt = current.activeOption ?: return current.copy(allFailed = true, lastErrorDetail = failureReason)

        // Feed telemetry back into SQLite logs & stream/server reliability score
        recordFailureTelemetry(failedOpt.stream, failedOpt.server.id, failureReason)

        val nextAutoAttempts = current.autoAttemptsUsed + 1
        val nextIndex = current.currentIndex + 1

        if (nextAutoAttempts > current.maxAutoAttempts || nextIndex >= current.queue.size) {
            return current.copy(
                autoAttemptsUsed = min(nextAutoAttempts, current.maxAutoAttempts),
                allFailed = true,
                lastSwitchToast = null,
                lastErrorDetail = "Falha após ${min(nextAutoAttempts, current.maxAutoAttempts)} tentativas automáticas ($failureReason).",
            )
        }

        val nextOpt = current.queue[nextIndex]
        val toast = "${failedOpt.server.label} falhou, tentando ${nextOpt.server.label}"
        return current.copy(
            currentIndex = nextIndex,
            autoAttemptsUsed = nextAutoAttempts,
            allFailed = false,
            lastSwitchToast = toast,
            lastErrorDetail = failureReason,
        )
    }

    fun switchManuallyToServer(
        current: FailoverSessionState,
        streamId: Long,
    ): FailoverSessionState {
        val idx = current.queue.indexOfFirst { it.stream.id == streamId }
        if (idx < 0) return current
        // Rule: Manual switch is immediate and does NOT count against auto failover attempts
        return current.copy(
            currentIndex = idx,
            allFailed = false,
            lastSwitchToast = null,
            lastErrorDetail = "",
        )
    }

    private suspend fun recordFailureTelemetry(
        stream: StreamEntity,
        serverId: Long,
        reason: String,
    ) {
        val nextFails = stream.consecutiveFailures + 1
        val nextStatus =
            if (nextFails >= 2) StreamStatus.DEAD
            else if (stream.status == StreamStatus.UNCHECKED) StreamStatus.UNCHECKED else stream.status
        val audioPref = repository.getAudioPreference()
        val breakdown =
            ScoringEngine.computeStreamScore(
                status = nextStatus,
                height = stream.height,
                bitrateKbps = stream.bitrateKbps,
                latencyMs = stream.latencyMs,
                audioLang = stream.audioLang,
                rawTitle = stream.rawTitle,
                audioPreference = audioPref,
            )
        repository.updateStreamProbeResult(
            streamId = stream.id,
            resolvedUrl = stream.resolvedUrl,
            container = stream.container,
            height = stream.height,
            bitrateKbps = stream.bitrateKbps,
            status = nextStatus,
            latencyMs = stream.latencyMs,
            score = breakdown.score,
            scoreReason = breakdown.reason,
            note = "Falha no player: $reason",
            consecutiveFailures = nextFails,
            checkedAt = System.currentTimeMillis(),
        )
        repository.appendServerLog(
            serverId = serverId,
            level = "ERROR",
            message = "Failover no player: $reason",
            detail = stream.rawTitle.ifBlank { stream.rawUrl.take(80) },
        )
        repository.recomputeServerStats(serverId)
    }
}
