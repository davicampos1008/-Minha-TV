package com.example.domain

import com.example.data.local.ChannelCheckUpdate
import com.example.data.local.ChannelEntity
import com.example.data.local.MinhaTvDao
import com.example.data.model.ChannelStatus
import com.example.data.model.SecurityLevel
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class BatchTestProgress(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val total: Int = 0,
    val completed: Int = 0,
    val onlineCount: Int = 0,
    val offlineCount: Int = 0,
    val unverifiableCount: Int = 0,
    val currentChannelName: String = "",
)

data class ChannelProbeResult(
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

class BatchTester(
    private val dao: MinhaTvDao,
    private val baseHttpClient: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val _progress = MutableStateFlow(BatchTestProgress())
    val progress: StateFlow<BatchTestProgress> = _progress.asStateFlow()

    private val pausedFlow = MutableStateFlow(false)
    private var activeJob: Job? = null

    fun start(
        channels: List<ChannelEntity>,
        concurrency: Int,
        timeoutSeconds: Int,
    ) {
        if (channels.isEmpty()) return
        activeJob?.cancel()
        pausedFlow.value = false

        val clampedConcurrency = concurrency.coerceIn(1, 20)
        val clampedTimeout = timeoutSeconds.coerceIn(2, 20)

        val testClient =
            baseHttpClient.newBuilder()
                .connectTimeout(clampedTimeout.toLong(), TimeUnit.SECONDS)
                .readTimeout(clampedTimeout.toLong(), TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

        _progress.value =
            BatchTestProgress(
                isRunning = true,
                isPaused = false,
                total = channels.size,
                completed = 0,
                onlineCount = 0,
                offlineCount = 0,
                unverifiableCount = 0,
                currentChannelName = "",
            )

        activeJob =
            scope.launch(Dispatchers.IO) {
                val semaphore = Semaphore(clampedConcurrency)
                val completed = AtomicInteger(0)
                val online = AtomicInteger(0)
                val offline = AtomicInteger(0)
                val unverifiable = AtomicInteger(0)
                val writeMutex = Mutex()
                val pendingUpdates = ArrayList<ChannelCheckUpdate>(32)
                val lastFlushMs = AtomicLong(System.currentTimeMillis())

                suspend fun flushPending(force: Boolean) {
                    val toWrite: List<ChannelCheckUpdate> =
                        writeMutex.withLock {
                            val now = System.currentTimeMillis()
                            val shouldFlush =
                                pendingUpdates.isNotEmpty() &&
                                    (force || pendingUpdates.size >= 12 || (now - lastFlushMs.get()) >= 600L)
                            if (!shouldFlush) {
                                emptyList()
                            } else {
                                lastFlushMs.set(now)
                                val snapshot = pendingUpdates.toList()
                                pendingUpdates.clear()
                                snapshot
                            }
                        }
                    if (toWrite.isNotEmpty()) {
                        dao.updateChannelCheckResultsBatch(toWrite)
                    }
                }

                try {
                    coroutineScope {
                        channels.map { channel ->
                            async {
                                if (!isActive) return@async
                                // Wait while paused
                                pausedFlow.first { !it }
                                if (!isActive) return@async

                                semaphore.withPermit {
                                    pausedFlow.first { !it }
                                    if (!isActive) return@withPermit

                                    _progress.update { it.copy(currentChannelName = channel.name) }
                                    val result = probeChannel(testClient, channel)
                                    writeMutex.withLock {
                                        pendingUpdates.add(
                                            ChannelCheckUpdate(
                                                channelId = channel.id,
                                                status = result.status,
                                                reason = result.reason,
                                                latencyMs = result.latencyMs,
                                                securityLevel = result.securityLevel,
                                                securitySummary = result.securitySummary,
                                                resolution = result.resolution,
                                                bandwidth = result.bandwidth,
                                                bestUrl = result.bestUrl,
                                                score = result.score,
                                            )
                                        )
                                    }
                                    flushPending(force = false)

                                    when (result.status) {
                                        ChannelStatus.ONLINE -> online.incrementAndGet()
                                        ChannelStatus.OFFLINE -> offline.incrementAndGet()
                                        ChannelStatus.UNVERIFIABLE, ChannelStatus.UNCHECKED ->
                                            unverifiable.incrementAndGet()
                                    }
                                    val done = completed.incrementAndGet()
                                    _progress.update {
                                        it.copy(
                                            completed = done,
                                            onlineCount = online.get(),
                                            offlineCount = offline.get(),
                                            unverifiableCount = unverifiable.get(),
                                        )
                                    }
                                    // Brief yield so DB writes and UI updates remain smooth
                                    delay(5)
                                }
                            }
                        }.awaitAll()
                    }
                } finally {
                    withContext(NonCancellable) {
                        runCatching { flushPending(force = true) }
                    }
                    pausedFlow.value = false
                    _progress.update {
                        it.copy(
                            isRunning = false,
                            isPaused = false,
                            currentChannelName = "",
                        )
                    }
                }
            }
    }

    fun togglePause() {
        if (!_progress.value.isRunning) return
        val next = !pausedFlow.value
        pausedFlow.value = next
        _progress.update { it.copy(isPaused = next) }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        pausedFlow.value = false
        _progress.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                currentChannelName = "",
            )
        }
    }

    suspend fun testSingleChannel(
        channel: ChannelEntity,
        timeoutSeconds: Int = 6,
    ): ChannelProbeResult =
        withContext(Dispatchers.IO) {
            val clampedTimeout = timeoutSeconds.coerceIn(2, 20)
            val testClient =
                baseHttpClient.newBuilder()
                    .connectTimeout(clampedTimeout.toLong(), TimeUnit.SECONDS)
                    .readTimeout(clampedTimeout.toLong(), TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .build()
            val result = probeChannel(testClient, channel)
            dao.updateChannelCheckResult(
                channelId = channel.id,
                status = result.status,
                reason = result.reason,
                latencyMs = result.latencyMs,
                securityLevel = result.securityLevel,
                securitySummary = result.securitySummary,
                resolution = result.resolution,
                bandwidth = result.bandwidth,
                bestUrl = result.bestUrl,
                score = result.score,
            )
            result
        }

    fun probeChannel(client: OkHttpClient, channel: ChannelEntity): ChannelProbeResult {
        val urlSecurity = LinkSecurityAnalyzer.analyzeUrl(channel.url)
        if (urlSecurity.level == SecurityLevel.DANGEROUS) {
            return ChannelProbeResult(
                status = ChannelStatus.UNVERIFIABLE,
                reason = "Bloqueado por segurança: ${urlSecurity.summary}",
                latencyMs = null,
                securityLevel = urlSecurity.level,
                securitySummary = urlSecurity.summary,
            )
        }

        val lowerUrl = channel.url.lowercase()
        if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) {
            return ChannelProbeResult(
                status = ChannelStatus.UNVERIFIABLE,
                reason = "Protocolo não-HTTP (não verificável via HTTP/navegador; teste direto no player).",
                latencyMs = null,
                securityLevel = urlSecurity.level,
                securitySummary = urlSecurity.summary,
            )
        }

        val requestBuilder =
            Request.Builder()
                .url(channel.url)
                .get()
        if (channel.userAgent.isNotBlank()) {
            requestBuilder.header("User-Agent", channel.userAgent)
        } else {
            requestBuilder.header("User-Agent", "MinhaTV/1.0 (Android)")
        }
        if (channel.referrer.isNotBlank()) {
            requestBuilder.header("Referer", channel.referrer)
        }

        val startNs = System.nanoTime()
        return try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val latency = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val code = response.code
                val contentType = response.header("Content-Type").orEmpty()
                val finalUrl = response.request.url.toString()

                // Read up to 4KB preview to validate real HLS/MPEG-TS streams without downloading the stream
                val previewBytes = ByteArray(4096)
                var totalRead = 0
                response.body?.byteStream()?.use { stream ->
                    while (totalRead < previewBytes.size) {
                        val n = stream.read(previewBytes, totalRead, previewBytes.size - totalRead)
                        if (n <= 0) break
                        totalRead += n
                    }
                }
                val previewText =
                    if (totalRead > 0) String(previewBytes, 0, totalRead, Charsets.UTF_8) else ""

                val httpSecurity =
                    LinkSecurityAnalyzer.analyzeHttpResponse(
                        originalUrl = channel.url,
                        finalUrl = finalUrl,
                        contentType = contentType,
                        bodyPreview = previewText,
                        expectPlaylist = false,
                    )

                if (httpSecurity.level == SecurityLevel.DANGEROUS) {
                    return ChannelProbeResult(
                        status = ChannelStatus.UNVERIFIABLE,
                        reason = "Bloqueado por segurança: ${httpSecurity.summary}",
                        latencyMs = latency,
                        securityLevel = httpSecurity.level,
                        securitySummary = httpSecurity.summary,
                    )
                }

                when {
                    code in 200..299 -> {
                        val inspection =
                            M3uDoctorAnalyzer.inspectStreamContent(
                                bytes = previewBytes,
                                readCount = totalRead,
                                contentType = contentType,
                                finalUrl = finalUrl,
                            )
                        when {
                            inspection.isHtmlPage -> {
                                ChannelProbeResult(
                                    status = ChannelStatus.UNVERIFIABLE,
                                    reason = "Retornou HTML em vez de fluxo de mídia (HTTP $code).",
                                    latencyMs = latency,
                                    securityLevel = httpSecurity.level,
                                    securitySummary = httpSecurity.summary,
                                )
                            }
                            !inspection.isConfirmedStream -> {
                                ChannelProbeResult(
                                    status = ChannelStatus.UNVERIFIABLE,
                                    reason = "HTTP $code mas resposta não parece stream HLS/TS (${inspection.streamKindLabel}).",
                                    latencyMs = latency,
                                    securityLevel = httpSecurity.level,
                                    securitySummary = httpSecurity.summary,
                                )
                            }
                            else -> {
                                val score =
                                    M3uDoctorAnalyzer.computeQualityScore(
                                        latencyMs = latency,
                                        resolution = inspection.resolution,
                                        bandwidth = inspection.bandwidth,
                                    )
                                val resBadge =
                                    M3uDoctorAnalyzer.formatResolutionBadge(inspection.resolution)
                                        .ifBlank { inspection.streamKindLabel }
                                ChannelProbeResult(
                                    status = ChannelStatus.ONLINE,
                                    reason = "HTTP $code • $resBadge • Score ${score.toInt()}",
                                    latencyMs = latency,
                                    securityLevel = httpSecurity.level,
                                    securitySummary = httpSecurity.summary,
                                    resolution = inspection.resolution,
                                    bandwidth = inspection.bandwidth,
                                    bestUrl = inspection.bestUrl,
                                    score = score,
                                )
                            }
                        }
                    }
                    code == 401 || code == 403 || code == 429 -> {
                        ChannelProbeResult(
                            status = ChannelStatus.UNVERIFIABLE,
                            reason = "HTTP $code (exige cabeçalho, token ou bloqueio por região/CORS no navegador).",
                            latencyMs = latency,
                            securityLevel = httpSecurity.level,
                            securitySummary = httpSecurity.summary,
                        )
                    }
                    code == 404 || code == 410 || code >= 500 -> {
                        ChannelProbeResult(
                            status = ChannelStatus.OFFLINE,
                            reason = "HTTP $code (canal indisponível no servidor).",
                            latencyMs = latency,
                            securityLevel = httpSecurity.level,
                            securitySummary = httpSecurity.summary,
                        )
                    }
                    else -> {
                        ChannelProbeResult(
                            status = ChannelStatus.UNVERIFIABLE,
                            reason = "Resposta HTTP $code não conclusiva.",
                            latencyMs = latency,
                            securityLevel = httpSecurity.level,
                            securitySummary = httpSecurity.summary,
                        )
                    }
                }
            }
        } catch (e: UnknownHostException) {
            ChannelProbeResult(
                status = ChannelStatus.OFFLINE,
                reason = "Servidor não encontrado (DNS falhou).",
                latencyMs = null,
                securityLevel = urlSecurity.level,
                securitySummary = urlSecurity.summary,
            )
        } catch (e: SocketTimeoutException) {
            ChannelProbeResult(
                status = ChannelStatus.OFFLINE,
                reason = "Tempo limite esgotado sem resposta.",
                latencyMs = null,
                securityLevel = urlSecurity.level,
                securitySummary = urlSecurity.summary,
            )
        } catch (e: ConnectException) {
            ChannelProbeResult(
                status = ChannelStatus.OFFLINE,
                reason = "Conexão recusada pelo servidor.",
                latencyMs = null,
                securityLevel = urlSecurity.level,
                securitySummary = urlSecurity.summary,
            )
        } catch (e: SSLException) {
            ChannelProbeResult(
                status = ChannelStatus.UNVERIFIABLE,
                reason = "Falha de certificado SSL/TLS (${e.localizedMessage ?: "HTTPS"}).",
                latencyMs = null,
                securityLevel = SecurityLevel.WARNING,
                securitySummary = "Certificado SSL/TLS inválido ou incompatível",
            )
        } catch (e: IOException) {
            ChannelProbeResult(
                status = ChannelStatus.OFFLINE,
                reason = e.localizedMessage ?: "Erro de rede ao conectar.",
                latencyMs = null,
                securityLevel = urlSecurity.level,
                securitySummary = urlSecurity.summary,
            )
        }
    }
}
