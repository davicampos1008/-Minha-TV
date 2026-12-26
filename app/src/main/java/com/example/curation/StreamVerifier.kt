package com.example.curation

import com.example.data.local.ServerEntity
import com.example.data.local.StreamEntity
import com.example.data.model.AudioPreference
import com.example.data.model.SecurityLevel
import com.example.data.model.StreamStatus
import com.example.data.repository.CurationRepository
import com.example.domain.LinkSecurityAnalyzer
import com.example.domain.M3uDoctorAnalyzer
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlinx.coroutines.delay
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class StreamProbeOutcome(
    val resolvedUrl: String,
    val container: String,
    val height: Int?,
    val bitrateKbps: Int?,
    val status: StreamStatus,
    val latencyMs: Long?,
    val score: Double,
    val scoreReason: String,
    val note: String,
    val consecutiveFailures: Int,
    val rateLimitedOrBackoff: Boolean = false,
    val debridAuthErrorCode: Int? = null,
)

/**
 * Verifies streams using real HTTP Range probes (bytes=0-2047, 8s timeout, <=3 redirects),
 * inspects HLS master playlists picking the highest BANDWIDTH variant, samples 512 KB for
 * bandwidth estimation, marks SLOW (>2500ms or <1500kbps), backs off on 429/503, and
 * marks DEAD only after 2 consecutive failures.
 */
class StreamVerifier(
    baseHttpClient: OkHttpClient,
    private val repository: CurationRepository,
    private val onDebridAuthFailure: (suspend (serverId: Long, httpCode: Int, detail: String) -> Unit)? = null,
) {
    private val client =
        baseHttpClient.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    private val serverBackoffMs = ConcurrentHashMap<Long, Long>()

    suspend fun verifyAndPersistStream(
        stream: StreamEntity,
        server: ServerEntity,
        headers: Map<String, String>,
        audioPreference: AudioPreference,
    ): StreamProbeOutcome {
        val backoffUntil = serverBackoffMs[server.id] ?: 0L
        val waitMs = backoffUntil - System.currentTimeMillis()
        if (waitMs > 0L) {
            delay(min(waitMs, 8_000L))
        }

        val outcome = probeSingleStream(stream, headers, audioPreference)
        val now = System.currentTimeMillis()
        repository.updateStreamProbeResult(
            streamId = stream.id,
            resolvedUrl = outcome.resolvedUrl,
            container = outcome.container,
            height = outcome.height,
            bitrateKbps = outcome.bitrateKbps,
            status = outcome.status,
            latencyMs = outcome.latencyMs,
            score = outcome.score,
            scoreReason = outcome.scoreReason,
            note = outcome.note,
            consecutiveFailures = outcome.consecutiveFailures,
            checkedAt = now,
        )
        if (outcome.debridAuthErrorCode != null && (server.debridConfigId != null || server.needsDebrid)) {
            onDebridAuthFailure?.invoke(server.id, outcome.debridAuthErrorCode, outcome.note)
        } else if (outcome.status == StreamStatus.DEAD || outcome.rateLimitedOrBackoff) {
            repository.appendServerLog(
                serverId = server.id,
                level = if (outcome.rateLimitedOrBackoff) "WARN" else "ERROR",
                message = "${stream.rawTitle.ifBlank { stream.rawUrl.take(60) }}: ${outcome.note}",
                detail = "Falhas consecutivas: ${outcome.consecutiveFailures}",
            )
        }
        return outcome
    }

    suspend fun probeSingleStream(
        stream: StreamEntity,
        headers: Map<String, String>,
        audioPreference: AudioPreference,
    ): StreamProbeOutcome {
        val sec = LinkSecurityAnalyzer.analyzeUrl(stream.rawUrl)
        if (sec.level == SecurityLevel.DANGEROUS) {
            return recordFailureOutcome(
                stream = stream,
                reason = "Bloqueado por segurança: ${sec.summary}",
                latencyMs = null,
                audioPreference = audioPreference,
            )
        }

        val lower = stream.rawUrl.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return StreamProbeOutcome(
                resolvedUrl = stream.rawUrl,
                container = inferContainer(stream.rawUrl, ""),
                height = stream.height,
                bitrateKbps = stream.bitrateKbps,
                status = StreamStatus.UNCHECKED,
                latencyMs = null,
                score = 10.0,
                scoreReason = "Protocolo não-HTTP",
                note = "Protocolo não verificável por HTTP Range",
                consecutiveFailures = stream.consecutiveFailures,
            )
        }

        var attempt = 0
        var backoffDelayMs = 600L
        while (attempt < 3) {
            val startNs = System.nanoTime()
            val responseResult = runCatching { executeWithRedirects(stream.rawUrl, headers, rangeHeader = "bytes=0-2047", maxRedirects = 3) }
            val response =
                responseResult.getOrElse { err ->
                    val latency = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    return recordFailureOutcome(
                        stream = stream,
                        reason = err.localizedMessage ?: "Erro de rede/timeout",
                        latencyMs = latency,
                        audioPreference = audioPreference,
                    )
                }

            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            response.use { resp ->
                val code = resp.code
                if (code == 429 || code == 503) {
                    val retryAfter = resp.header("Retry-After")?.toLongOrNull()?.times(1000L)
                    val sleepMs = min(retryAfter ?: backoffDelayMs, 6_000L)
                    serverBackoffMs[stream.serverId] = System.currentTimeMillis() + sleepMs
                    attempt++
                    if (attempt < 3) {
                        delay(sleepMs)
                        backoffDelayMs *= 2
                        return@use
                    }
                    // Rule: 429/503 does NOT mark dead! Keep previous status or UNCHECKED with note.
                    val preservedStatus =
                        if (stream.status == StreamStatus.DEAD) StreamStatus.UNCHECKED else stream.status
                    val score =
                        ScoringEngine.computeStreamScore(
                            status = preservedStatus,
                            height = stream.height,
                            bitrateKbps = stream.bitrateKbps,
                            latencyMs = latencyMs,
                            audioLang = stream.audioLang,
                            rawTitle = stream.rawTitle,
                            audioPreference = audioPreference,
                        )
                    return StreamProbeOutcome(
                        resolvedUrl = stream.resolvedUrl.ifBlank { stream.rawUrl },
                        container = stream.container,
                        height = stream.height,
                        bitrateKbps = stream.bitrateKbps,
                        status = preservedStatus,
                        latencyMs = latencyMs,
                        score = score.score,
                        scoreReason = score.reason,
                        note = "Rate-limit HTTP $code após backoff (não marcado morto)",
                        consecutiveFailures = stream.consecutiveFailures,
                        rateLimitedOrBackoff = true,
                    )
                }

                if (code == 401 || code == 403) {
                    return recordFailureOutcome(
                        stream = stream,
                        reason = "HTTP $code (autenticação/Debrid recusada)",
                        latencyMs = latencyMs,
                        audioPreference = audioPreference,
                    ).copy(debridAuthErrorCode = code)
                }

                if (code != 200 && code != 206) {
                    return recordFailureOutcome(
                        stream = stream,
                        reason = "HTTP $code",
                        latencyMs = latencyMs,
                        audioPreference = audioPreference,
                    )
                }

                val finalUrl = resp.request.url.toString()
                val contentType = resp.header("Content-Type").orEmpty()
                val previewBytes = ByteArray(4096)
                var totalRead = 0
                resp.body?.byteStream()?.use { input ->
                    while (totalRead < previewBytes.size) {
                        val n = input.read(previewBytes, totalRead, previewBytes.size - totalRead)
                        if (n <= 0) break
                        totalRead += n
                    }
                }

                val isTsSync = totalRead > 0 && previewBytes[0] == 0x47.toByte()
                val previewText = if (totalRead > 0) String(previewBytes, 0, totalRead, Charsets.UTF_8) else ""
                val isExtM3u = previewText.trimStart().startsWith("#EXTM3U", ignoreCase = true)
                val ctLower = contentType.lowercase()
                val isMediaCt =
                    ctLower.startsWith("video/") ||
                        ctLower.contains("mpegurl") ||
                        ctLower.contains("mp2t") ||
                        ctLower.contains("dash+xml") ||
                        (ctLower.contains("octet-stream") && !previewText.trimStart().startsWith("<"))

                if (!isExtM3u && !isTsSync && !isMediaCt) {
                    return recordFailureOutcome(
                        stream = stream,
                        reason = "Corpo/Content-Type inválido ($contentType)",
                        latencyMs = latencyMs,
                        audioPreference = audioPreference,
                    )
                }

                // Resolve HLS master variant (highest BANDWIDTH) if applicable
                var resolvedUrl = finalUrl
                var detectedHeight = stream.height
                var declaredBitrateKbps = stream.bitrateKbps

                if (isExtM3u && previewText.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
                    val fullMasterText =
                        runCatching { fetchFullTextLimited(finalUrl, headers, maxBytes = 256 * 1024) }
                            .getOrDefault(previewText)
                    val inspection =
                        M3uDoctorAnalyzer.inspectStreamContent(
                            bytes = fullMasterText.toByteArray(Charsets.UTF_8),
                            readCount = fullMasterText.length,
                            contentType = contentType,
                            finalUrl = finalUrl,
                        )
                    if (inspection.bestUrl.isNotBlank()) {
                        resolvedUrl = inspection.bestUrl
                    }
                    parseHeightFromResolution(inspection.resolution)?.let { detectedHeight = it }
                    inspection.bandwidth?.let { bwBps ->
                        declaredBitrateKbps = (bwBps / 1000L).toInt().coerceAtLeast(1)
                    }
                }

                // Measure real download bandwidth on 512 KB sample
                val sampleUrl = if (isExtM3u) pickSampleSegmentOrTarget(resolvedUrl, headers) else resolvedUrl
                val sampledKbps =
                    runCatching { measureBandwidth512Kb(sampleUrl, headers) }.getOrNull()
                val effectiveBitrateKbps = sampledKbps ?: declaredBitrateKbps

                val isSlow =
                    latencyMs > 2500L || (effectiveBitrateKbps != null && effectiveBitrateKbps in 1 until 1500)
                val finalStatus = if (isSlow) StreamStatus.SLOW else StreamStatus.OK
                val container = inferContainer(resolvedUrl, contentType)
                val breakdown =
                    ScoringEngine.computeStreamScore(
                        status = finalStatus,
                        height = detectedHeight,
                        bitrateKbps = effectiveBitrateKbps,
                        latencyMs = latencyMs,
                        audioLang = stream.audioLang,
                        rawTitle = stream.rawTitle,
                        audioPreference = audioPreference,
                    )

                return StreamProbeOutcome(
                    resolvedUrl = resolvedUrl,
                    container = container,
                    height = detectedHeight,
                    bitrateKbps = effectiveBitrateKbps,
                    status = finalStatus,
                    latencyMs = latencyMs,
                    score = breakdown.score,
                    scoreReason = breakdown.reason,
                    note =
                        buildString {
                            append("HTTP $code")
                            if (detectedHeight != null) append(" • ${detectedHeight}p")
                            if (effectiveBitrateKbps != null) append(" • ${effectiveBitrateKbps} kbps")
                            append(" • ${latencyMs}ms")
                        },
                    consecutiveFailures = 0,
                )
            }
        }

        return recordFailureOutcome(stream, "Falha após retentativas", null, audioPreference)
    }

    private fun recordFailureOutcome(
        stream: StreamEntity,
        reason: String,
        latencyMs: Long?,
        audioPreference: AudioPreference,
    ): StreamProbeOutcome {
        val nextFailures = stream.consecutiveFailures + 1
        // Rule: Only mark DEAD after 2 consecutive failures
        val nextStatus =
            if (nextFailures >= 2) {
                StreamStatus.DEAD
            } else {
                if (stream.status == StreamStatus.DEAD) StreamStatus.DEAD else StreamStatus.UNCHECKED
            }
        val breakdown =
            ScoringEngine.computeStreamScore(
                status = nextStatus,
                height = stream.height,
                bitrateKbps = stream.bitrateKbps,
                latencyMs = latencyMs,
                audioLang = stream.audioLang,
                rawTitle = stream.rawTitle,
                audioPreference = audioPreference,
            )
        val note =
            if (nextStatus == StreamStatus.DEAD) "$reason (morto após ${nextFailures} falhas)"
            else "$reason (falha 1/2 — aguardando confirmação)"
        return StreamProbeOutcome(
            resolvedUrl = stream.resolvedUrl,
            container = stream.container,
            height = stream.height,
            bitrateKbps = stream.bitrateKbps,
            status = nextStatus,
            latencyMs = latencyMs,
            score = breakdown.score,
            scoreReason = breakdown.reason,
            note = note,
            consecutiveFailures = nextFailures,
        )
    }

    private fun executeWithRedirects(
        startUrl: String,
        headers: Map<String, String>,
        rangeHeader: String?,
        maxRedirects: Int = 3,
    ): Response {
        var currentUrl = startUrl
        for (hop in 0..maxRedirects) {
            val builder = Request.Builder().url(currentUrl).get()
            var hasUa = false
            headers.forEach { (k, v) ->
                if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                if (k.isNotBlank() && v.isNotBlank()) builder.header(k, v)
            }
            if (!hasUa) builder.header("User-Agent", "MinhaTV/1.0 (Android)")
            if (!rangeHeader.isNullOrBlank()) builder.header("Range", rangeHeader)

            val resp = client.newCall(builder.build()).execute()
            if (resp.code in 300..399) {
                val loc = resp.header("Location")
                resp.close()
                if (loc.isNullOrBlank() || hop >= maxRedirects) {
                    throw IOException("Limite de redirecionamentos atingido ($maxRedirects)")
                }
                val resolved = resp.request.url.resolve(loc)?.toString()
                    ?: throw IOException("Redirecionamento inválido")
                if (LinkSecurityAnalyzer.analyzeUrl(resolved).level == SecurityLevel.DANGEROUS) {
                    throw IOException("Redirecionamento bloqueado por segurança")
                }
                currentUrl = resolved
                continue
            }
            return resp
        }
        throw IOException("Limite de redirecionamentos ($maxRedirects)")
    }

    private fun fetchFullTextLimited(url: String, headers: Map<String, String>, maxBytes: Int): String {
        executeWithRedirects(url, headers, rangeHeader = null, maxRedirects = 3).use { resp ->
            val buf = ByteArray(maxBytes)
            var offset = 0
            resp.body?.byteStream()?.use { input ->
                while (offset < maxBytes) {
                    val n = input.read(buf, offset, maxBytes - offset)
                    if (n <= 0) break
                    offset += n
                }
            }
            return String(buf, 0, offset, Charsets.UTF_8)
        }
    }

    private fun pickSampleSegmentOrTarget(playlistUrl: String, headers: Map<String, String>): String {
        val text = runCatching { fetchFullTextLimited(playlistUrl, headers, 128 * 1024) }.getOrNull() ?: return playlistUrl
        val firstMediaLine =
            text.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                ?: return playlistUrl
        return runCatching {
            playlistUrl.toHttpUrlOrNull()?.resolve(firstMediaLine)?.toString() ?: firstMediaLine
        }.getOrDefault(playlistUrl)
    }

    private fun measureBandwidth512Kb(url: String, headers: Map<String, String>): Int? {
        val sampleMax = 512 * 1024
        val startNs = System.nanoTime()
        executeWithRedirects(url, headers, rangeHeader = "bytes=0-${sampleMax - 1}", maxRedirects = 3).use { resp ->
            if (!resp.isSuccessful) return null
            val buf = ByteArray(16 * 1024)
            var total = 0L
            resp.body?.byteStream()?.use { input ->
                while (total < sampleMax) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                }
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            if (total < 16 * 1024) return null
            return ((total * 8.0) / elapsedMs.toDouble()).toInt().coerceAtLeast(1)
        }
    }

    private fun parseHeightFromResolution(resolution: String): Int? {
        if (resolution.isBlank()) return null
        val xPart = resolution.substringAfter('x', "").trim().toIntOrNull()
        if (xPart != null && xPart in 144..4320) return xPart
        return Regex("""(\d{3,4})p""").find(resolution.lowercase())?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun inferContainer(url: String, contentType: String): String {
        val u = url.lowercase().substringBefore('?')
        return when {
            u.endsWith(".m3u8") || contentType.contains("mpegurl", true) -> "hls"
            u.endsWith(".ts") || contentType.contains("mp2t", true) -> "ts"
            u.endsWith(".mp4") || contentType.contains("mp4", true) -> "mp4"
            u.endsWith(".mkv") || contentType.contains("matroska", true) -> "mkv"
            else -> contentType.substringAfter('/', "").substringBefore(';').ifBlank { "stream" }
        }
    }
}
