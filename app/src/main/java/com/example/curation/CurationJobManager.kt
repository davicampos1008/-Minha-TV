package com.example.curation

import com.example.data.local.CurationJobEntity
import com.example.data.model.CurationJobStatus
import com.example.data.model.CurationJobType
import com.example.data.repository.CurationRepository
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Coordinates durable, resumable background jobs (INGEST, PROBE).
 * Scheduling policy: sequential per server_id, parallel across different servers.
 * Surviving jobs paused or interrupted on restart can resume directly from offset_cursor.
 */
class CurationJobManager(
    private val repository: CurationRepository,
    private val ingestionEngine: ServerIngestionEngine,
    private val streamVerifier: StreamVerifier,
    private val scope: CoroutineScope,
) {
    private val serverLocks = ConcurrentHashMap<Long, Mutex>()
    private val activeRunners = ConcurrentHashMap<Long, Job>()
    private val pauseFlags = ConcurrentHashMap<Long, AtomicBoolean>()

    private fun lockForServer(serverId: Long): Mutex =
        serverLocks.computeIfAbsent(serverId) { Mutex() }

    suspend fun initializeOnBoot(autoResumePaused: Boolean = false) {
        repository.pauseInterruptedJobsOnBoot()
        if (autoResumePaused) {
            val incomplete = repository.getIncompleteJobs()
            incomplete.filter { it.status == CurationJobStatus.QUEUED || it.status == CurationJobStatus.PAUSED }
                .forEach { resumeJob(it.id) }
        }
    }

    fun enqueueIngestJob(serverId: Long, allowTmdbLookup: Boolean = false) {
        scope.launch(Dispatchers.IO) {
            val payload = if (allowTmdbLookup) "tmdb=1" else "tmdb=0"
            val jobId = repository.createJob(CurationJobType.INGEST, serverId, payloadJson = payload)
            launchJobExecution(jobId)
        }
    }

    fun enqueueProbeJob(serverId: Long? = null) {
        scope.launch(Dispatchers.IO) {
            if (serverId == null) {
                val servers = repository.getAllServers().filter { it.enabled }
                servers.forEach { srv ->
                    val jobId = repository.createJob(CurationJobType.PROBE, srv.id)
                    launchJobExecution(jobId)
                }
            } else {
                val jobId = repository.createJob(CurationJobType.PROBE, serverId)
                launchJobExecution(jobId)
            }
        }
    }

    fun pauseJob(jobId: Long) {
        pauseFlags[jobId]?.set(true)
        activeRunners[jobId]?.cancel()
    }

    fun cancelJob(jobId: Long) {
        pauseFlags[jobId]?.set(false)
        activeRunners[jobId]?.cancel()
        scope.launch(Dispatchers.IO) {
            val cur = repository.getJobById(jobId) ?: return@launch
            repository.updateJobProgress(
                jobId = jobId,
                status = CurationJobStatus.CANCELLED,
                processed = cur.processedItems,
                total = cur.totalItems,
                offsetCursor = cur.offsetCursor,
                lastError = "Cancelado pelo usuário",
            )
        }
    }

    fun resumeJob(jobId: Long) {
        scope.launch(Dispatchers.IO) {
            launchJobExecution(jobId)
        }
    }

    private fun launchJobExecution(jobId: Long) {
        if (activeRunners.containsKey(jobId)) return
        val pauseFlag = pauseFlags.computeIfAbsent(jobId) { AtomicBoolean(false) }
        pauseFlag.set(false)

        val runner =
            scope.launch(Dispatchers.IO) {
                val job = repository.getJobById(jobId) ?: return@launch
                val lockKey = job.serverId ?: -1L
                lockForServer(lockKey).withLock {
                    val fresh = repository.getJobById(jobId) ?: return@withLock
                    if (fresh.status == CurationJobStatus.COMPLETED || fresh.status == CurationJobStatus.CANCELLED) {
                        return@withLock
                    }
                    when (fresh.jobType) {
                        CurationJobType.INGEST -> runIngestJob(fresh, pauseFlag)
                        CurationJobType.PROBE -> runProbeJob(fresh, pauseFlag)
                        CurationJobType.EXPORT -> Unit
                    }
                }
            }
        activeRunners[jobId] = runner
        runner.invokeOnCompletion {
            activeRunners.remove(jobId)
        }
    }

    private suspend fun runIngestJob(job: CurationJobEntity, pauseFlag: AtomicBoolean) {
        val srvId = job.serverId ?: run {
            repository.updateJobProgress(job.id, CurationJobStatus.FAILED, 0, 0, 0, "Servidor não especificado")
            return
        }
        val server = repository.getServerById(srvId) ?: run {
            repository.updateJobProgress(job.id, CurationJobStatus.FAILED, 0, 0, 0, "Servidor #$srvId removido")
            return
        }
        var lastProcessed = job.processedItems
        var lastTotal = job.totalItems
        var lastCursor = job.offsetCursor
        val allowTmdb = job.payloadJson.contains("tmdb=1")

        repository.updateJobProgress(job.id, CurationJobStatus.RUNNING, lastProcessed, lastTotal, lastCursor, null)

        try {
            val summary =
                ingestionEngine.ingestServer(
                    server = server,
                    startOffset = job.offsetCursor,
                    allowTmdbLookup = allowTmdb,
                    shouldPauseOrCancel = { pauseFlag.get() },
                    onProgress = { processed, total, cursor ->
                        lastProcessed = processed
                        lastTotal = total
                        lastCursor = cursor
                        repository.updateJobProgress(job.id, CurationJobStatus.RUNNING, processed, total, cursor, null)
                    },
                )
            repository.recomputeServerStats(srvId, summaryNote = "Ingeridos ${summary.insertedStreams} novos streams")
            repository.updateJobProgress(
                jobId = job.id,
                status = CurationJobStatus.COMPLETED,
                processed = summary.totalSeen,
                total = summary.totalSeen,
                offsetCursor = summary.finalCursor,
                lastError = if (summary.itemErrors > 0) "${summary.itemErrors} item(ns) com aviso no log" else null,
            )
        } catch (ce: CancellationException) {
            val nextStatus = if (pauseFlag.get()) CurationJobStatus.PAUSED else CurationJobStatus.CANCELLED
            repository.updateJobProgress(job.id, nextStatus, lastProcessed, lastTotal, lastCursor, ce.message)
        } catch (err: Exception) {
            repository.appendServerLog(srvId, "ERROR", "Falha na ingestão", err.message.orEmpty())
            repository.updateJobProgress(job.id, CurationJobStatus.FAILED, lastProcessed, lastTotal, lastCursor, err.message)
        }
    }

    private suspend fun runProbeJob(job: CurationJobEntity, pauseFlag: AtomicBoolean) {
        val srvId = job.serverId ?: return
        val server = repository.getServerById(srvId) ?: return
        val creds = repository.decryptServerCredentials(server)
        val audioPref = repository.getAudioPreference()
        val todayStart = startOfTodayMs()
        val allTargets = repository.getStreamsPrioritizedForProbe(srvId, todayStart, limit = 5000)
        val remaining = allTargets.drop(job.offsetCursor.coerceAtLeast(0))
        val total = allTargets.size
        val processedCounter = AtomicInteger(job.offsetCursor.coerceAtLeast(0))
        val semaphore = Semaphore(server.maxConnections.coerceIn(1, 30))

        repository.updateJobProgress(job.id, CurationJobStatus.RUNNING, processedCounter.get(), total, processedCounter.get(), null)

        try {
            coroutineScope {
                remaining.map { stream ->
                    async {
                        if (pauseFlag.get()) throw CancellationException("Verificação pausada")
                        semaphore.withPermit {
                            if (pauseFlag.get()) throw CancellationException("Verificação pausada")
                            streamVerifier.verifyAndPersistStream(
                                stream = stream,
                                server = server,
                                headers = creds.headers,
                                audioPreference = audioPref,
                            )
                            val done = processedCounter.incrementAndGet()
                            if (done % 10 == 0 || done == total) {
                                repository.updateJobProgress(job.id, CurationJobStatus.RUNNING, done, total, done, null)
                            }
                        }
                    }
                }.awaitAll()
            }
            repository.recomputeServerStats(srvId)
            repository.updateJobProgress(job.id, CurationJobStatus.COMPLETED, total, total, total, null)
        } catch (ce: CancellationException) {
            val cur = processedCounter.get()
            repository.recomputeServerStats(srvId)
            val nextStatus = if (pauseFlag.get()) CurationJobStatus.PAUSED else CurationJobStatus.CANCELLED
            repository.updateJobProgress(job.id, nextStatus, cur, total, cur, ce.message)
        } catch (err: Exception) {
            val cur = processedCounter.get()
            repository.appendServerLog(srvId, "ERROR", "Falha na verificação em lote", err.message.orEmpty())
            repository.updateJobProgress(job.id, CurationJobStatus.FAILED, cur, total, cur, err.message)
        }
    }

    private fun startOfTodayMs(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
