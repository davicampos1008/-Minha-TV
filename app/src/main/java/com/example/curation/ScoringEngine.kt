package com.example.curation

import com.example.data.local.ContentEntity
import com.example.data.local.ServerEntity
import com.example.data.local.StreamEntity
import com.example.data.model.AudioPreference
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus

data class StreamScoreBreakdown(
    val score: Double,
    val reason: String,
)

data class RankedStreamOption(
    val stream: StreamEntity,
    val server: ServerEntity,
    val effectiveScore: Double,
    val isPreferredServer: Boolean,
    val lowSuccessRateDemoted: Boolean,
    val justification: String,
)

/**
 * Computes transparent quality scores for streams and servers, and builds
 * failover-ordered stream queues honoring user preferred servers and score floors.
 */
object ScoringEngine {

    fun computeStreamScore(
        status: StreamStatus,
        height: Int?,
        bitrateKbps: Int?,
        latencyMs: Long?,
        audioLang: String,
        rawTitle: String,
        audioPreference: AudioPreference = AudioPreference.ORIGINAL,
    ): StreamScoreBreakdown {
        if (status == StreamStatus.DEAD) {
            return StreamScoreBreakdown(0.0, "0 (morto)")
        }
        if (status == StreamStatus.UNCHECKED) {
            return StreamScoreBreakdown(10.0, "10 (não testado)")
        }

        val parts = mutableListOf<String>()
        var total = 50.0
        parts += "+50 vivo"

        val resPts =
            when {
                (height ?: 0) >= 2160 -> 30.0
                (height ?: 0) >= 1080 -> 24.0
                (height ?: 0) >= 720 -> 16.0
                (height ?: 0) >= 480 -> 8.0
                height != null && height > 0 -> 4.0
                else -> 0.0
            }
        if (resPts > 0) {
            total += resPts
            parts += "+${resPts.toInt()} ${height}p"
        }

        val bw = bitrateKbps ?: 0
        val bwPts =
            when {
                bw >= 10_000 -> 10.0
                bw >= 6_000 -> 8.0
                bw >= 3_000 -> 6.0
                bw >= 1_500 -> 4.0
                bw > 0 -> 1.0
                else -> 0.0
            }
        if (bwPts > 0) {
            total += bwPts
            parts += "+${bwPts.toInt()} banda(${bw}kbps)"
        }

        val lat = latencyMs ?: Long.MAX_VALUE
        val latPts =
            when {
                lat <= 250L -> 10.0
                lat <= 700L -> 8.0
                lat <= 1500L -> 5.0
                lat <= 2500L -> 2.0
                else -> 0.0
            }
        if (latPts > 0) {
            total += latPts
            parts += "+${latPts.toInt()} latência(${lat}ms)"
        } else if (latencyMs != null && latencyMs > 2500L) {
            parts += "+0 lento(${latencyMs}ms)"
        }

        val isDubbed =
            audioLang.equals("dub", ignoreCase = true) ||
                Regex("""(?i)\b(dub|dublado|nacional)\b""").containsMatchIn(rawTitle)
        if (audioPreference == AudioPreference.ORIGINAL && isDubbed) {
            total -= 12.0
            parts += "-12 dublado"
        }

        return StreamScoreBreakdown(
            score = total.coerceIn(0.0, 100.0),
            reason = parts.joinToString(", "),
        )
    }

    /**
     * Ranks candidate streams for playback:
     * - Excludes disabled servers, killed streams, and servers below global_score floor.
     * - Pinned/preferred server for content always comes first.
     * - Servers with success_rate < 40% (and at least 3 checks) fall to the end even if a stream scored high.
     */
    fun buildPlaybackQueue(
        content: ContentEntity?,
        streams: List<StreamEntity>,
        serversById: Map<Long, ServerEntity>,
        minServerScoreFloor: Double = 0.0,
    ): List<RankedStreamOption> {
        val preferredServerId = content?.preferredServerId
        val eligible =
            streams.mapNotNull { stream ->
                val srv = serversById[stream.serverId] ?: return@mapNotNull null
                if (!srv.enabled) return@mapNotNull null
                if (stream.decision == StreamDecision.KILL) return@mapNotNull null
                if (srv.totalChecked > 0 && srv.globalScore < minServerScoreFloor && srv.id != preferredServerId) {
                    return@mapNotNull null
                }

                val isPreferred = preferredServerId != null && srv.id == preferredServerId
                val isLowSuccessDemoted = srv.totalChecked >= 3 && srv.successRate < 0.40
                val effectiveScore =
                    when {
                        stream.score > 0.0 -> stream.score
                        stream.status == StreamStatus.OK -> 50.0
                        stream.status == StreamStatus.SLOW -> 35.0
                        stream.status == StreamStatus.UNCHECKED -> 15.0
                        else -> 0.0
                    }

                val why =
                    buildString {
                        if (isPreferred) append("[Fixado] ")
                        append(srv.label)
                        append(" • Score ${effectiveScore.toInt()}")
                        if (stream.scoreReason.isNotBlank()) {
                            append(" (${stream.scoreReason})")
                        }
                        if (isLowSuccessDemoted) {
                            append(" • Taxa ${(srv.successRate * 100).toInt()}% (<40%, rebaixado)")
                        }
                    }

                RankedStreamOption(
                    stream = stream,
                    server = srv,
                    effectiveScore = effectiveScore,
                    isPreferredServer = isPreferred,
                    lowSuccessRateDemoted = isLowSuccessDemoted,
                    justification = why,
                )
            }

        return eligible.sortedWith(
            compareByDescending<RankedStreamOption> { it.isPreferredServer }
                .thenBy { it.lowSuccessRateDemoted } // false (0) before true (1)
                .thenBy { it.stream.status == StreamStatus.DEAD } // live/unchecked before dead
                .thenByDescending { it.effectiveScore }
                .thenByDescending { it.server.globalScore }
                .thenByDescending { it.server.priority }
        )
    }
}
