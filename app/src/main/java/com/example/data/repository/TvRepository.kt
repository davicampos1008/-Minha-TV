package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.CustomPlaylistEntryEntity
import com.example.data.local.MinhaTvDao
import com.example.data.local.MinhaTvDatabase
import com.example.data.local.PlaylistCountRow
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.ExportChannel
import com.example.data.model.SecurityLevel
import com.example.data.model.SecurityReport
import com.example.domain.BackupManager
import com.example.domain.CategorizedPlaylistCatalog
import com.example.domain.ContentCategorizer
import com.example.domain.LanguageFilterOption
import com.example.domain.LegalVodCatalog
import com.example.domain.LinkSecurityAnalyzer
import com.example.domain.M3uDoctorAnalyzer
import com.example.domain.M3uParser
import com.example.domain.MultiLinkExtractor
import com.example.domain.NetflixCatalogEngine
import com.example.domain.ParsedVodItem
import com.example.domain.PlaylistLanguageSection
import com.example.domain.StremioOnlineResolver
import com.example.domain.StreamLanguageClassifier
import com.example.domain.TrackerAuthCredentials
import com.example.domain.TrackerCatalogResolver
import com.example.domain.EnrichedVodMetadata
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.VodMetadataEnricher
import com.example.domain.VodRepositoryParser
import com.example.domain.WatchMediaItem
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class ImportSummary(
    val sourceName: String,
    val importedCount: Int,
    val blockedDangerCount: Int,
    val warningCount: Int,
    val warnings: List<String>,
    val sourceSecurity: SecurityReport,
    val filteredOutByLanguageCount: Int = 0,
    val linksProcessedCount: Int = 1,
    val failedLinksCount: Int = 0,
    val detectedAddonUrls: List<String> = emptyList(),
)

data class BatchLinkImportProgress(
    val isRunning: Boolean = false,
    val currentIndex: Int = 0,
    val totalLinks: Int = 0,
    val currentUrl: String = "",
    val importedChannels: Int = 0,
    val filteredByLanguage: Int = 0,
    val failedLinks: Int = 0,
)

data class SourceRefreshSummary(
    val sourceName: String,
    val addedCount: Int,
    val updatedCount: Int,
    val totalCount: Int,
)

class TvRepository(
    private val context: Context,
    private val database: MinhaTvDatabase,
    private val dao: MinhaTvDao,
    private val httpClient: OkHttpClient,
) {
    val sources: Flow<List<PlaylistSourceEntity>> = dao.observeSources()
    val allChannels: Flow<List<ChannelEntity>> = dao.observeAllChannels()
    val distinctGroups: Flow<List<String>> = dao.observeDistinctGroups()
    val totalChannelCount: Flow<Int> = dao.observeTotalChannelCount()
    val customPlaylists: Flow<List<CustomPlaylistEntity>> = dao.observeCustomPlaylists()
    val allPlaylistEntries: Flow<List<PlaylistEntryWithChannel>> = dao.observeAllPlaylistEntries()
    val playlistCounts: Flow<List<PlaylistCountRow>> = dao.observePlaylistCounts()
    val vodSources: Flow<List<VodSourceEntity>> = dao.observeVodSources()
    val vodItems: Flow<List<VodItemEntity>> = dao.observeVodItems()

    fun observePlaylistEntries(playlistId: Long): Flow<List<PlaylistEntryWithChannel>> =
        dao.observePlaylistEntries(playlistId)

    suspend fun importFromUrl(
        rawUrl: String,
        sourceName: String,
        autoUpdate: Boolean,
        updateIntervalHours: Int,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmedInput = rawUrl.trim()
                // If the user accidentally pasted multiple URLs or a full text block into the single-URL field,
                // handle it seamlessly instead of failing with HTTP 404!
                val extractedBatch = MultiLinkExtractor.extract(trimmedInput)
                if (extractedBatch.playlistOrStreamUrls.size > 1) {
                    return@runCatching importMultipleLinksFromText(
                        rawText = trimmedInput,
                        sourceNamePrefix = sourceName,
                        replaceExisting = replaceExisting,
                        skipDangerousLinks = skipDangerousLinks,
                        languageFilter = languageFilter,
                    ).getOrThrow()
                }
                val candidateRaw = extractedBatch.playlistOrStreamUrls.firstOrNull() ?: trimmedInput
                val url = MultiLinkExtractor.normalizeGithubAndCleanUrl(candidateRaw)
                val staticSecurity = LinkSecurityAnalyzer.analyzeUrl(url)
                if (staticSecurity.level == SecurityLevel.DANGEROUS) {
                    error("Link bloqueado pelo verificador de segurança: ${staticSecurity.summary}")
                }

                val (rawContent, responseSecurity) = fetchPlaylistContent(url)
                if (responseSecurity.level == SecurityLevel.DANGEROUS) {
                    error("Arquivo remoto bloqueado por segurança: ${responseSecurity.summary}")
                }

                val finalName =
                    sourceName.trim().ifBlank {
                        deriveSourceNameFromUrl(url)
                    }

                saveParsedContent(
                    rawContent = rawContent,
                    sourceName = finalName,
                    sourceUrl = url,
                    autoUpdate = autoUpdate,
                    updateIntervalHours = updateIntervalHours,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    sourceSecurity = responseSecurity,
                    languageFilter = languageFilter,
                )
            }
        }

    suspend fun importFromUri(
        uri: Uri,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawContent =
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Não foi possível ler o arquivo selecionado.")
                val finalName = sourceName.trim().ifBlank { "Arquivo M3U" }
                saveParsedContent(
                    rawContent = rawContent,
                    sourceName = finalName,
                    sourceUrl = null,
                    autoUpdate = false,
                    updateIntervalHours = 12,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    sourceSecurity = SecurityReport(SecurityLevel.SAFE, 100, listOf("Arquivo local"), "Arquivo local"),
                    languageFilter = languageFilter,
                )
            }
        }

    suspend fun importFromText(
        rawContent: String,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val finalName = sourceName.trim().ifBlank { "Texto colado" }
                saveParsedContent(
                    rawContent = rawContent,
                    sourceName = finalName,
                    sourceUrl = null,
                    autoUpdate = false,
                    updateIntervalHours = 12,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    sourceSecurity = SecurityReport(SecurityLevel.SAFE, 100, listOf("Texto colado"), "Texto colado"),
                    languageFilter = languageFilter,
                )
            }
        }

    suspend fun importMultipleLinksFromUri(
        uri: Uri,
        sourceNamePrefix: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
        onProgress: (BatchLinkImportProgress) -> Unit = {},
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawText =
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Não foi possível ler o arquivo .txt selecionado.")
                importMultipleLinksFromText(
                    rawText = rawText,
                    sourceNamePrefix = sourceNamePrefix,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    languageFilter = languageFilter,
                    onProgress = onProgress,
                ).getOrThrow()
            }
        }

    suspend fun importMultipleLinksFromText(
        rawText: String,
        sourceNamePrefix: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
        onProgress: (BatchLinkImportProgress) -> Unit = {},
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val extracted = MultiLinkExtractor.extract(rawText)
                if (extracted.playlistOrStreamUrls.isEmpty() && extracted.inlineExtinfText.isBlank()) {
                    error("Nenhum link de playlist (.m3u/.m3u8) ou bloco #EXTINF foi encontrado no texto.")
                }

                if (replaceExisting) {
                    dao.deleteAllChannels()
                    dao.deleteAllSources()
                }

                var totalImported = 0
                var totalBlocked = 0
                var totalWarnings = 0
                var totalFilteredLang = 0
                var failedLinks = 0
                val summaryWarnings = mutableListOf<String>()
                val directStreamBuffer = mutableListOf<Pair<String, SecurityReport>>()
                val totalSteps =
                    extracted.playlistOrStreamUrls.size + (if (extracted.inlineExtinfText.isNotBlank()) 1 else 0)
                var currentStep = 0

                if (extracted.inlineExtinfText.isNotBlank()) {
                    currentStep++
                    onProgress(
                        BatchLinkImportProgress(
                            isRunning = true,
                            currentIndex = currentStep,
                            totalLinks = totalSteps,
                            currentUrl = "Canais #EXTINF do arquivo",
                            importedChannels = totalImported,
                            filteredByLanguage = totalFilteredLang,
                            failedLinks = failedLinks,
                        ),
                    )
                    runCatching {
                        saveParsedContent(
                            rawContent = extracted.inlineExtinfText,
                            sourceName = sourceNamePrefix.trim().ifBlank { "Canais do arquivo (.txt)" },
                            sourceUrl = null,
                            autoUpdate = false,
                            updateIntervalHours = 12,
                            replaceExisting = false,
                            skipDangerousLinks = skipDangerousLinks,
                            sourceSecurity = SecurityReport(SecurityLevel.SAFE, 100, listOf("Arquivo .txt"), "Arquivo .txt"),
                            languageFilter = languageFilter,
                            allowEmptyResult = true,
                        )
                    }.onSuccess { part ->
                        totalImported += part.importedCount
                        totalBlocked += part.blockedDangerCount
                        totalWarnings += part.warningCount
                        totalFilteredLang += part.filteredOutByLanguageCount
                    }.onFailure {
                        failedLinks++
                    }
                }

                for (url in extracted.playlistOrStreamUrls) {
                    currentStep++
                    onProgress(
                        BatchLinkImportProgress(
                            isRunning = true,
                            currentIndex = currentStep,
                            totalLinks = totalSteps,
                            currentUrl = url,
                            importedChannels = totalImported,
                            filteredByLanguage = totalFilteredLang,
                            failedLinks = failedLinks,
                        ),
                    )

                    val staticSec = LinkSecurityAnalyzer.analyzeUrl(url)
                    if (skipDangerousLinks && staticSec.level == SecurityLevel.DANGEROUS) {
                        totalBlocked++
                        continue
                    }

                    val lowerPath = url.substringBefore('?').lowercase()
                    if (lowerPath.endsWith(".mp4") || lowerPath.endsWith(".mkv") || lowerPath.endsWith(".ts") || lowerPath.endsWith(".avi")) {
                        directStreamBuffer += url to staticSec
                        continue
                    }

                    val fetched =
                        runCatching {
                            fetchPlaylistContent(url)
                        }.getOrNull()

                    if (fetched == null) {
                        failedLinks++
                        continue
                    }

                    val (rawContent, respSec) = fetched
                    if (skipDangerousLinks && respSec.level == SecurityLevel.DANGEROUS) {
                        totalBlocked++
                        continue
                    }

                    val isDirectHlsStream =
                        rawContent.contains("#EXT-X-TARGETDURATION", ignoreCase = true) ||
                            (rawContent.contains("#EXT-X-STREAM-INF", ignoreCase = true) && !rawContent.contains("#EXTINF:-1"))
                    if (isDirectHlsStream) {
                        directStreamBuffer += url to respSec
                        continue
                    }

                    val labelPrefix = sourceNamePrefix.trim()
                    val derivedName = deriveSourceNameFromUrl(url)
                    val finalSourceName =
                        if (labelPrefix.isNotBlank() && !derivedName.contains(labelPrefix, ignoreCase = true)) {
                            "$labelPrefix • $derivedName"
                        } else {
                            derivedName
                        }

                    val saved =
                        runCatching {
                            saveParsedContent(
                                rawContent = rawContent,
                                sourceName = finalSourceName,
                                sourceUrl = url,
                                autoUpdate = true,
                                updateIntervalHours = 12,
                                replaceExisting = false,
                                skipDangerousLinks = skipDangerousLinks,
                                sourceSecurity = respSec,
                                languageFilter = languageFilter,
                                allowEmptyResult = true,
                            )
                        }
                    saved.onSuccess { part ->
                        totalImported += part.importedCount
                        totalBlocked += part.blockedDangerCount
                        totalWarnings += part.warningCount
                        totalFilteredLang += part.filteredOutByLanguageCount
                        if (part.warnings.isNotEmpty() && summaryWarnings.size < 10) {
                            summaryWarnings += part.warnings.take(2)
                        }
                    }.onFailure {
                        failedLinks++
                    }
                }

                if (directStreamBuffer.isNotEmpty()) {
                    val syntheticM3u =
                        buildString {
                            appendLine("#EXTM3U")
                            directStreamBuffer.forEachIndexed { idx, (streamUrl, _) ->
                                val title = deriveSourceNameFromUrl(streamUrl).ifBlank { "Stream ${idx + 1}" }
                                appendLine("#EXTINF:-1 group-title=\"Streams do Lote\",$title")
                                appendLine(streamUrl)
                            }
                        }
                    runCatching {
                        saveParsedContent(
                            rawContent = syntheticM3u,
                            sourceName = sourceNamePrefix.trim().ifBlank { "Streams diretos (.txt)" },
                            sourceUrl = null,
                            autoUpdate = false,
                            updateIntervalHours = 12,
                            replaceExisting = false,
                            skipDangerousLinks = skipDangerousLinks,
                            sourceSecurity = SecurityReport(SecurityLevel.SAFE, 100, listOf("Streams diretos"), "Streams diretos"),
                            languageFilter = languageFilter,
                            allowEmptyResult = true,
                        )
                    }.onSuccess { part ->
                        totalImported += part.importedCount
                        totalFilteredLang += part.filteredOutByLanguageCount
                    }
                }

                onProgress(
                    BatchLinkImportProgress(
                        isRunning = false,
                        currentIndex = totalSteps,
                        totalLinks = totalSteps,
                        currentUrl = "",
                        importedChannels = totalImported,
                        filteredByLanguage = totalFilteredLang,
                        failedLinks = failedLinks,
                    ),
                )

                ImportSummary(
                    sourceName = sourceNamePrefix.trim().ifBlank { "Importação em lote (.txt)" },
                    importedCount = totalImported,
                    blockedDangerCount = totalBlocked,
                    warningCount = totalWarnings,
                    warnings = summaryWarnings,
                    sourceSecurity = SecurityReport(SecurityLevel.SAFE, 100, listOf("Lote de links"), "Lote de links"),
                    filteredOutByLanguageCount = totalFilteredLang,
                    linksProcessedCount = totalSteps,
                    failedLinksCount = failedLinks,
                    detectedAddonUrls = extracted.addonManifestUrls,
                )
            }
        }

    private fun deriveSourceNameFromUrl(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val lastSeg = clean.substringAfterLast('/').removeSuffix(".m3u8").removeSuffix(".m3u")
        val prevSeg = clean.substringBeforeLast('/', "").substringAfterLast('/')
        return when {
            lastSeg.isBlank() -> "Playlist Web"
            prevSeg.equals("countries", ignoreCase = true) -> "IPTV País (${lastSeg.uppercase()})"
            prevSeg.equals("categories", ignoreCase = true) -> "IPTV Categoria (${lastSeg.replaceFirstChar { it.uppercase() }})"
            prevSeg.equals("subdivisions", ignoreCase = true) -> "IPTV Região (${lastSeg.uppercase()})"
            prevSeg.equals("languages", ignoreCase = true) -> "IPTV Idioma (${lastSeg.uppercase()})"
            else -> lastSeg.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() }
        }
    }

    private fun buildPlaylistCandidateUrls(rawUrl: String): List<String> {
        val primary = MultiLinkExtractor.normalizeGithubAndCleanUrl(rawUrl)
        val candidates = linkedSetOf(primary)
        val lower = primary.lowercase()

        // Retired iptv-org subdivision URLs -> active Brasil playlist fallback
        if (lower.contains("iptv-org.github.io/iptv/subdivisions/br-")) {
            candidates += "https://iptv-org.github.io/iptv/countries/br.m3u"
        }
        // iptv-org languages/pt.m3u -> languages/por.m3u
        if (lower.endsWith("iptv-org.github.io/iptv/languages/pt.m3u")) {
            candidates += "https://iptv-org.github.io/iptv/languages/por.m3u"
        }
        // iptv-org categories/series.m3u fallback to entertainment.m3u if 404
        if (lower.endsWith("iptv-org.github.io/iptv/categories/series.m3u")) {
            candidates += "https://iptv-org.github.io/iptv/categories/entertainment.m3u"
        }
        // GitHub raw branch master <-> main fallback
        if (lower.contains("raw.githubusercontent.com/")) {
            if (lower.contains("/master/")) {
                candidates += primary.replace("/master/", "/main/", ignoreCase = true)
            } else if (lower.contains("/main/")) {
                candidates += primary.replace("/main/", "/master/", ignoreCase = true)
            }
        }
        // .m3u <-> .m3u8 extension fallback on 404
        if (lower.endsWith(".m3u8")) {
            candidates += primary.dropLast(1)
        } else if (lower.endsWith(".m3u")) {
            candidates += "${primary}8"
        }
        return candidates.toList()
    }

    private suspend fun fetchPlaylistContent(url: String): Pair<String, SecurityReport> {
        val fetchClient =
            httpClient.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()

        val candidates = buildPlaylistCandidateUrls(url)
        var lastHttpCode = 0
        var lastCandidate = candidates.first()

        for (candidate in candidates) {
            lastCandidate = candidate
            val request =
                Request.Builder()
                    .url(candidate)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36",
                    )
                    .header("Accept", "application/x-mpegURL, application/vnd.apple.mpegurl, text/plain, */*")
                    .get()
                    .build()

            fetchClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val contentType = response.header("Content-Type")
                    val finalUrl = response.request.url.toString()
                    val bodyText = response.body?.string().orEmpty()
                    val responseSecurity =
                        LinkSecurityAnalyzer.analyzeHttpResponse(
                            originalUrl = candidate,
                            finalUrl = finalUrl,
                            contentType = contentType,
                            bodyPreview = bodyText.take(1024),
                            expectPlaylist = true,
                        )
                    return bodyText to responseSecurity
                }
                lastHttpCode = response.code
                // Retry next fallback only on 404/410
                if (response.code != 404 && response.code != 410) {
                    error("Erro HTTP ${response.code} ao baixar a playlist.")
                }
            }
        }

        val host = runCatching { java.net.URI(lastCandidate).host.orEmpty() }.getOrDefault("")
        error(
            if (lastHttpCode == 404) {
                "Link não encontrado no servidor (HTTP 404${if (host.isNotBlank()) " em $host" else ""}). Verifique se a URL foi copiada completa ou se a lista expirou."
            } else {
                "Erro HTTP $lastHttpCode ao baixar a playlist."
            }
        )
    }

    private suspend fun saveParsedContent(
        rawContent: String,
        sourceName: String,
        sourceUrl: String?,
        autoUpdate: Boolean,
        updateIntervalHours: Int,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        sourceSecurity: SecurityReport,
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
        allowEmptyResult: Boolean = false,
    ): ImportSummary {
        val parsed = M3uParser.parse(rawContent)
        if (!parsed.isValid) {
            error(parsed.errorMessage ?: "Playlist inválida.")
        }

        val safeChannels =
            if (skipDangerousLinks) {
                parsed.channels.filter { it.securityReport.level != SecurityLevel.DANGEROUS }
            } else {
                parsed.channels
            }
        val blockedCount = parsed.channels.size - safeChannels.size

        if (safeChannels.isEmpty()) {
            if (allowEmptyResult) {
                return ImportSummary(
                    sourceName = sourceName,
                    importedCount = 0,
                    blockedDangerCount = blockedCount,
                    warningCount = 0,
                    warnings = parsed.warnings,
                    sourceSecurity = sourceSecurity,
                )
            }
            error("Todos os links desta playlist foram bloqueados pela verificação de segurança.")
        }

        val sourceHint = "$sourceName ${sourceUrl.orEmpty()}"
        val isPtSource = StreamLanguageClassifier.isPortugueseSourceHint(sourceHint)

        val languageFilteredChannels =
            safeChannels.filter { ch ->
                if (StreamLanguageClassifier.isRussianWithoutPortugueseDub(
                        name = ch.name,
                        groupTitle = ch.groupTitle,
                        tvgId = ch.tvgId,
                        rawExtinf = ch.rawExtinf,
                        url = ch.url,
                    )
                ) {
                    return@filter false
                }
                if (languageFilter == LanguageFilterOption.ALL) return@filter true
                StreamLanguageClassifier.matches(
                    name = ch.name,
                    groupTitle = ch.groupTitle,
                    tvgId = ch.tvgId,
                    rawExtinf = ch.rawExtinf,
                    url = ch.url,
                    sourceHint = if (isPtSource) sourceHint else "",
                    filter = languageFilter,
                )
            }
        val filteredOutByLanguageCount = safeChannels.size - languageFilteredChannels.size
        val warningCount = languageFilteredChannels.count { it.securityReport.level == SecurityLevel.WARNING }

        if (languageFilteredChannels.isEmpty()) {
            if (allowEmptyResult) {
                return ImportSummary(
                    sourceName = sourceName,
                    importedCount = 0,
                    blockedDangerCount = blockedCount,
                    warningCount = 0,
                    warnings = parsed.warnings,
                    sourceSecurity = sourceSecurity,
                    filteredOutByLanguageCount = filteredOutByLanguageCount,
                )
            }
            error("Nenhum canal corresponde ao filtro de idioma selecionado (${languageFilter.label}).")
        }

        if (replaceExisting) {
            dao.deleteAllChannels()
            dao.deleteAllSources()
        }

        val now = System.currentTimeMillis()
        val sourceId =
            dao.insertSource(
                PlaylistSourceEntity(
                    name = sourceName,
                    sourceUrl = sourceUrl,
                    autoUpdate = autoUpdate && !sourceUrl.isNullOrBlank(),
                    updateIntervalHours = updateIntervalHours,
                    lastUpdatedAt = now,
                    channelCount = languageFilteredChannels.size,
                )
            )

        val entities =
            languageFilteredChannels.map { ch ->
                val enrichedExtinf =
                    if (isPtSource && !ch.rawExtinf.contains("tvg-language=", ignoreCase = true)) {
                        if (ch.rawExtinf.isBlank()) "tvg-language=\"por\""
                        else "${ch.rawExtinf} tvg-language=\"por\""
                    } else {
                        ch.rawExtinf
                    }
                ChannelEntity(
                    sourceId = sourceId,
                    name = ch.name,
                    url = ch.url,
                    logoUrl = ch.logoUrl,
                    groupTitle = ch.groupTitle,
                    tvgId = ch.tvgId,
                    userAgent = ch.userAgent,
                    referrer = ch.referrer,
                    rawExtinf = enrichedExtinf,
                    securityLevel = ch.securityReport.level,
                    securitySummary = ch.securityReport.summary,
                    normKey = M3uDoctorAnalyzer.normalizeChannelKey(ch.name),
                    createdAt = now,
                    updatedAt = now,
                )
            }
        dao.insertChannelsChunked(entities)

        return ImportSummary(
            sourceName = sourceName,
            importedCount = entities.size,
            blockedDangerCount = blockedCount,
            warningCount = warningCount,
            warnings = parsed.warnings,
            sourceSecurity = sourceSecurity,
            filteredOutByLanguageCount = filteredOutByLanguageCount,
        )
    }

    suspend fun toggleSourceAutoUpdate(source: PlaylistSourceEntity, enabled: Boolean) =
        withContext(Dispatchers.IO) {
            dao.updateSource(source.copy(autoUpdate = enabled))
        }

    suspend fun deleteSource(sourceId: Long) =
        withContext(Dispatchers.IO) {
            dao.deleteChannelsBySource(sourceId)
            dao.deleteSourceById(sourceId)
        }

    suspend fun refreshSource(sourceId: Long): Result<SourceRefreshSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = dao.getSourceById(sourceId) ?: error("Fonte não encontrada.")
                val url = source.sourceUrl ?: error("Esta fonte não possui link HTTP para atualização.")

                val (rawContent, responseSecurity) = fetchPlaylistContent(url)
                if (responseSecurity.level == SecurityLevel.DANGEROUS) {
                    dao.updateSource(source.copy(lastError = responseSecurity.summary))
                    error("Atualização bloqueada por segurança: ${responseSecurity.summary}")
                }

                val parsed = M3uParser.parse(rawContent)
                if (!parsed.isValid) {
                    val msg = parsed.errorMessage ?: "Playlist inválida."
                    dao.updateSource(source.copy(lastError = msg))
                    error(msg)
                }

                val catalogEntry = CategorizedPlaylistCatalog.findEntryForSource(source)
                val effectiveLangFilter = catalogEntry?.languageFilter ?: LanguageFilterOption.ALL
                val sourceHint = "${source.name} $url"
                val isPtSource =
                    (catalogEntry?.section == PlaylistLanguageSection.PORTUGUESE &&
                        effectiveLangFilter == LanguageFilterOption.ALL) ||
                        StreamLanguageClassifier.isPortugueseSourceHint(url)

                val validParsed =
                    parsed.channels.filter { ch ->
                        if (ch.securityReport.level == SecurityLevel.DANGEROUS) return@filter false
                        if (StreamLanguageClassifier.isRussianWithoutPortugueseDub(
                                name = ch.name,
                                groupTitle = ch.groupTitle,
                                tvgId = ch.tvgId,
                                rawExtinf = ch.rawExtinf,
                                url = ch.url,
                            )
                        ) {
                            return@filter false
                        }
                        if (effectiveLangFilter == LanguageFilterOption.ALL) return@filter true
                        StreamLanguageClassifier.matches(
                            name = ch.name,
                            groupTitle = ch.groupTitle,
                            tvgId = ch.tvgId,
                            rawExtinf = ch.rawExtinf,
                            url = ch.url,
                            sourceHint = if (effectiveLangFilter == LanguageFilterOption.ALL) sourceHint else "",
                            filter = effectiveLangFilter,
                        )
                    }
                val existing = dao.getChannelsBySource(sourceId)
                val existingByUrl = existing.associateBy { it.url }

                val now = System.currentTimeMillis()
                var updated = 0
                var added = 0
                val toUpsert = mutableListOf<ChannelEntity>()

                validParsed.forEach { parsedCh ->
                    val enrichedExtinf =
                        if (isPtSource && !parsedCh.rawExtinf.contains("tvg-language=", ignoreCase = true)) {
                            if (parsedCh.rawExtinf.isBlank()) "tvg-language=\"por\""
                            else "${parsedCh.rawExtinf} tvg-language=\"por\""
                        } else {
                            parsedCh.rawExtinf
                        }
                    val langClass =
                        StreamLanguageClassifier.classify(
                            name = parsedCh.name,
                            groupTitle = parsedCh.groupTitle,
                            tvgId = parsedCh.tvgId,
                            rawExtinf = enrichedExtinf,
                            url = parsedCh.url,
                            sourceHint = if (isPtSource) sourceHint else "",
                        )
                    val boxCategory =
                        NetflixCatalogEngine.normalizeIptvBoxCategory(
                            name = parsedCh.name,
                            rawGroup = parsedCh.groupTitle,
                            preserveCustomName = false,
                        )
                    val categorizedGroup =
                        if (catalogEntry != null) {
                            CategorizedPlaylistCatalog.formatCategorizedGroupTitle(
                                rawGroup = boxCategory,
                                classification = langClass,
                                entry = catalogEntry,
                            )
                        } else {
                            boxCategory
                        }
                    val old = existingByUrl[parsedCh.url]
                    if (old != null) {
                        updated++
                        toUpsert +=
                            old.copy(
                                name = parsedCh.name,
                                logoUrl = parsedCh.logoUrl,
                                groupTitle = categorizedGroup,
                                tvgId = parsedCh.tvgId,
                                userAgent = parsedCh.userAgent,
                                referrer = parsedCh.referrer,
                                rawExtinf = enrichedExtinf,
                                securityLevel = parsedCh.securityReport.level,
                                securitySummary = parsedCh.securityReport.summary,
                                normKey = M3uDoctorAnalyzer.normalizeChannelKey(parsedCh.name),
                                updatedAt = now,
                            )
                    } else {
                        added++
                        toUpsert +=
                            ChannelEntity(
                                sourceId = sourceId,
                                name = parsedCh.name,
                                url = parsedCh.url,
                                logoUrl = parsedCh.logoUrl,
                                groupTitle = categorizedGroup,
                                tvgId = parsedCh.tvgId,
                                userAgent = parsedCh.userAgent,
                                referrer = parsedCh.referrer,
                                rawExtinf = enrichedExtinf,
                                securityLevel = parsedCh.securityReport.level,
                                securitySummary = parsedCh.securityReport.summary,
                                normKey = M3uDoctorAnalyzer.normalizeChannelKey(parsedCh.name),
                                createdAt = now,
                                updatedAt = now,
                            )
                    }
                }

                dao.insertChannelsChunked(toUpsert)
                dao.updateSource(
                    source.copy(
                        lastUpdatedAt = now,
                        lastError = null,
                        channelCount = validParsed.size,
                    )
                )

                // Sync all custom playlists that have a persistable SAF auto-sync M3U file
                syncAllLinkedPlaylistFiles()

                SourceRefreshSummary(
                    sourceName = source.name,
                    addedCount = added,
                    updatedCount = updated,
                    totalCount = validParsed.size,
                )
            }
        }

    /**
     * Registers all categorized public legal IPTV playlists (14 Português subcategories + 15 Outras Línguas)
     * idempotently into `playlist_sources`. Uses SharedPreferences so user deletions are respected unless `force = true`.
     */
    suspend fun seedCategorizedPublicPlaylistsIfNeeded(force: Boolean = false): Int =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("minhatv_catalog_prefs", Context.MODE_PRIVATE)
            if (!force && prefs.getBoolean("categorized_public_seeded_v1", false)) {
                return@withContext 0
            }
            val existing = dao.getAllSourcesSync()
            val existingKeys = existing.map { "${it.name.lowercase()}|${it.sourceUrl.orEmpty().lowercase()}" }.toMutableSet()
            var inserted = 0
            val now = System.currentTimeMillis()
            CategorizedPlaylistCatalog.ALL_ENTRIES.forEach { entry ->
                val key = "${entry.name.lowercase()}|${entry.url.lowercase()}"
                if (key !in existingKeys) {
                    dao.insertSource(
                        PlaylistSourceEntity(
                            name = entry.name,
                            sourceUrl = entry.url,
                            autoUpdate = false,
                            updateIntervalHours = 24,
                            lastUpdatedAt = now,
                            lastError = null,
                            channelCount = 0,
                        ),
                    )
                    existingKeys += key
                    inserted++
                }
            }
            prefs.edit().putBoolean("categorized_public_seeded_v1", true).apply()
            inserted
        }

    /**
     * Refreshes/downloads channels for all categorized public sources belonging to [section]
     * (Português subcategories, Outras Línguas, or both if null), preserving language separation.
     */
    suspend fun loadCategorizedSectionSources(
        section: PlaylistLanguageSection?,
        onlyFirstBootCore: Boolean = false,
        onProgress: (BatchLinkImportProgress) -> Unit = {},
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                seedCategorizedPublicPlaylistsIfNeeded(force = false)
                val allSources = dao.getAllSourcesSync()
                val targets =
                    allSources.mapNotNull { src ->
                        val entry = CategorizedPlaylistCatalog.findEntryForSource(src) ?: return@mapNotNull null
                        if (section != null && entry.section != section) return@mapNotNull null
                        if (onlyFirstBootCore && !entry.autoSyncOnFirstBoot) return@mapNotNull null
                        src to entry
                    }
                if (targets.isEmpty()) {
                    error("Nenhuma playlist categorizada encontrada para sincronizar.")
                }

                var importedTotal = 0
                var failedCount = 0
                targets.forEachIndexed { idx, (src, entry) ->
                    onProgress(
                        BatchLinkImportProgress(
                            isRunning = true,
                            currentIndex = idx,
                            totalLinks = targets.size,
                            currentUrl = entry.name,
                            importedChannels = importedTotal,
                            failedLinks = failedCount,
                        ),
                    )
                    refreshSource(src.id)
                        .onSuccess { summary -> importedTotal += summary.totalCount }
                        .onFailure { failedCount++ }
                }
                onProgress(
                    BatchLinkImportProgress(
                        isRunning = false,
                        currentIndex = targets.size,
                        totalLinks = targets.size,
                        currentUrl = "",
                        importedChannels = importedTotal,
                        failedLinks = failedCount,
                    ),
                )

                val sectionLabel =
                    when (section) {
                        PlaylistLanguageSection.PORTUGUESE -> "Português • Subcategorias"
                        PlaylistLanguageSection.OTHER_LANGUAGES -> "Outras Línguas"
                        null -> "Todas as Playlists Categorizadas"
                    }
                ImportSummary(
                    sourceName = sectionLabel,
                    importedCount = importedTotal,
                    blockedDangerCount = 0,
                    warningCount = 0,
                    warnings = emptyList(),
                    sourceSecurity = SecurityReport(SecurityLevel.SAFE, 100, listOf("Listas públicas oficiais"), "Listas públicas"),
                    linksProcessedCount = targets.size,
                    failedLinksCount = failedCount,
                )
            }
        }

    /**
     * Cleans memory & strictly separates:
     * 1. VOD Catalog: removes live IPTV movie TV channels (`iptv-org.github.io`, `.m3u8` TV channels)
     *    from `vod_sources`/`vod_items` and populates real multi-server legal on-demand VOD movies & series.
     * 2. Live TV IPTV: removes offline/unverifiable/non-Portuguese/Russian (non-dubbed) channels
     *    while preserving everything in the user's custom playlists ("Minha Playlist"), and upgrades
     *    broken 404 subdivision source URLs to active Portuguese IPTV sources.
     */
    suspend fun cleanAndSyncPtIptvAndLegalVodCatalog(force: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("minhatv_catalog_prefs", Context.MODE_PRIVATE)
            if (!force && prefs.getBoolean("clean_pt_iptv_vod_v4", false)) {
                return@withContext false
            }

            // 1. Purge live-IPTV sources mistakenly added to VOD AND refresh built-in VOD sources
            //    so every movie/series gets official IMDb/Metahub vertical posters (no Archive temple icons!)
            val managedVodUrls =
                setOf(
                    LegalVodCatalog.SOURCE_PRIMARY_URL.lowercase(),
                    LegalVodCatalog.SOURCE_MIRROR_URL.lowercase(),
                    LegalVodCatalog.SOURCE_OPEN_CINEMA_URL.lowercase(),
                    LegalVodCatalog.SOURCE_ARCHIVE_LIVE_URL.lowercase(),
                )
            val existingVodSources = dao.getAllVodSourcesSync()
            existingVodSources.forEach { vs ->
                val urlLower = vs.sourceUrl.orEmpty().lowercase()
                val shouldPurgeOrUpgrade =
                    LegalVodCatalog.isLiveIptvSourceMistakenlyInVod(vs.sourceUrl.orEmpty(), vs.name, vs.detectedFormat) ||
                        urlLower in managedVodUrls
                if (shouldPurgeOrUpgrade) {
                    dao.deleteVodItemsBySource(vs.id)
                    dao.deleteVodSourceById(vs.id)
                }
            }

            // 2. Seed rich multi-server legal VOD catalog (50+ movies + 10 complete classic series with real posters)
            val remainingVodSources = dao.getAllVodSourcesSync()
            val remainingUrls = remainingVodSources.mapNotNull { it.sourceUrl?.lowercase() }.toMutableSet()
            val now = System.currentTimeMillis()
            LegalVodCatalog.buildDefaultLegalVodSources().forEach { spec ->
                if (spec.sourceUrl.lowercase() !in remainingUrls) {
                    val srcId =
                        dao.insertVodSource(
                            VodSourceEntity(
                                name = spec.name,
                                sourceUrl = spec.sourceUrl,
                                detectedFormat = spec.detectedFormat,
                                autoUpdate = false,
                                lastUpdatedAt = now,
                                itemCount = spec.items.size,
                            )
                        )
                    dao.insertVodItemsChunked(LegalVodCatalog.toEntities(srcId, spec.items))
                    remainingUrls += spec.sourceUrl.lowercase()
                }
            }

            // 3. Upgrade any stale 404 subdivision URLs in playlist_sources
            dao.getAllSourcesSync().forEach { src ->
                val urlLower = src.sourceUrl.orEmpty().lowercase()
                when {
                    urlLower.contains("/subdivisions/br-sp.m3u") -> {
                        dao.updateSource(
                            src.copy(
                                name = "PT • Entretenimento (PT / LEG)",
                                sourceUrl = "https://iptv-org.github.io/iptv/categories/entertainment.m3u",
                                lastError = null,
                            )
                        )
                    }
                    urlLower.contains("/subdivisions/br-rj.m3u") -> {
                        dao.updateSource(
                            src.copy(
                                name = "PT • Música (PT / LEG)",
                                sourceUrl = "https://iptv-org.github.io/iptv/categories/music.m3u",
                                lastError = null,
                            )
                        )
                    }
                    urlLower.contains("/subdivisions/br-mg.m3u") -> {
                        dao.updateSource(
                            src.copy(
                                name = "PT • Infantil & Kids (PT / LEG)",
                                sourceUrl = "https://iptv-org.github.io/iptv/categories/kids.m3u",
                                lastError = null,
                            )
                        )
                    }
                }
            }

            // 4. Clean memory in `channels`: preserve user's custom playlist channels, remove broken/Russian/foreign clutter
            val protectedChannelIds = dao.getAllCustomPlaylistEntriesSync().map { it.channelId }.toHashSet()
            val allStoredChannels = dao.getAllChannelsSync()
            val idsToDelete =
                allStoredChannels.mapNotNull { ch ->
                    if (ch.id in protectedChannelIds) return@mapNotNull null
                    val isBroken =
                        ch.status == ChannelStatus.OFFLINE ||
                            ch.status == ChannelStatus.UNVERIFIABLE ||
                            ch.curationStatus == CurationStatus.NOT_WORKING ||
                            ch.securityLevel == SecurityLevel.DANGEROUS
                    val isRussianBlocked =
                        StreamLanguageClassifier.isRussianWithoutPortugueseDub(
                            name = ch.name,
                            groupTitle = ch.groupTitle,
                            tvgId = ch.tvgId,
                            rawExtinf = ch.rawExtinf,
                            url = ch.url,
                        )
                    val isPtOrSub =
                        StreamLanguageClassifier.matches(
                            name = ch.name,
                            groupTitle = ch.groupTitle,
                            tvgId = ch.tvgId,
                            rawExtinf = ch.rawExtinf,
                            url = ch.url,
                            filter = LanguageFilterOption.PT_AND_SUBTITLED,
                        )
                    if (isBroken || isRussianBlocked || !isPtOrSub) ch.id else null
                }
            if (idsToDelete.isNotEmpty()) {
                dao.deleteChannelsChunked(idsToDelete)
            }

            // 5. Sync core Portuguese-BR IPTV sources cleanly (organized in well-defined Brazilian IPTV subcategories)
            seedCategorizedPublicPlaylistsIfNeeded(force = false)
            runCatching {
                loadCategorizedSectionSources(
                    section = PlaylistLanguageSection.PORTUGUESE,
                    onlyFirstBootCore = true,
                )
            }

            // 6. Best-effort live fetch of additional Internet Archive public-domain movies WITH Cinemeta IMDb posters only
            runCatching {
                val archiveUrl = LegalVodCatalog.SOURCE_ARCHIVE_LIVE_URL
                if (archiveUrl.lowercase() !in remainingUrls) {
                    val fetched = LegalVodCatalog.fetchArchivePublicDomainMovies(httpClient, limit = 14)
                    if (fetched.isNotEmpty()) {
                        val srcId =
                            dao.insertVodSource(
                                VodSourceEntity(
                                    name = "Servidor 3 • Internet Archive VOD",
                                    sourceUrl = archiveUrl,
                                    detectedFormat = "Catálogo Internet Archive",
                                    autoUpdate = false,
                                    lastUpdatedAt = System.currentTimeMillis(),
                                    itemCount = fetched.size,
                                )
                            )
                        val entities =
                            fetched.map { item ->
                                VodItemEntity(
                                    sourceId = srcId,
                                    title = item.title,
                                    rawTitle = item.rawTitle,
                                    url = item.url,
                                    posterUrl = item.posterUrl,
                                    category = item.category,
                                    synopsis = item.synopsis,
                                    mediaType = item.mediaType,
                                    linkKind = item.linkKind,
                                    year = item.year,
                                    quality = item.quality,
                                    seasonEpisode = item.seasonEpisode,
                                    fileSize = item.fileSize,
                                    securityLevel = item.securityReport.level,
                                    securitySummary = item.securityReport.summary,
                                )
                            }
                        dao.insertVodItemsChunked(entities)
                    }
                }
            }

            prefs.edit().putBoolean("clean_pt_iptv_vod_v4", true).apply()
            true
        }

    suspend fun refreshDueAutoUpdateSources(): Int =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val sources = dao.getAutoUpdateSources()
            var refreshedCount = 0
            sources.forEach { source ->
                val intervalMs = source.updateIntervalHours.coerceAtLeast(1) * 3_600_000L
                if (now - source.lastUpdatedAt >= intervalMs) {
                    if (refreshSource(source.id).isSuccess) {
                        refreshedCount++
                    }
                }
            }
            refreshedCount
        }

    suspend fun setFavorite(channelId: Long, isFavorite: Boolean) =
        withContext(Dispatchers.IO) {
            dao.setFavorite(channelId, isFavorite)
        }

    suspend fun markChannelStatus(
        channelId: Long,
        status: ChannelStatus,
        reason: String,
    ) = withContext(Dispatchers.IO) {
        val current = dao.getAllChannelsSync().firstOrNull { it.id == channelId } ?: return@withContext
        val score =
            if (status == ChannelStatus.ONLINE && current.score <= 0.0) {
                M3uDoctorAnalyzer.computeQualityScore(current.latencyMs, current.resolution, current.bandwidth)
            } else {
                current.score
            }
        dao.updateChannelCheckResult(
            channelId = channelId,
            status = status,
            reason = reason,
            latencyMs = current.latencyMs,
            securityLevel = current.securityLevel,
            securitySummary = current.securitySummary,
            resolution = current.resolution,
            bandwidth = current.bandwidth,
            bestUrl = current.bestUrl,
            score = score,
        )
    }

    suspend fun setChannelCurationStatus(
        channelId: Long,
        curationStatus: CurationStatus,
    ) = withContext(Dispatchers.IO) {
        when (curationStatus) {
            CurationStatus.NOT_WORKING -> {
                dao.updateCurationAndChannelStatus(
                    channelId = channelId,
                    curationStatus = CurationStatus.NOT_WORKING,
                    status = ChannelStatus.OFFLINE,
                    reason = "Catalogado: Não funciona",
                )
            }
            CurationStatus.ADDED -> {
                dao.updateCurationStatus(channelId, CurationStatus.ADDED)
            }
            CurationStatus.PENDING -> {
                val current = dao.getAllChannelsSync().firstOrNull { it.id == channelId }
                if (current != null && current.statusReason == "Catalogado: Não funciona") {
                    dao.updateCurationAndChannelStatus(
                        channelId = channelId,
                        curationStatus = CurationStatus.PENDING,
                        status = ChannelStatus.UNCHECKED,
                        reason = "",
                    )
                } else {
                    dao.updateCurationStatus(channelId, CurationStatus.PENDING)
                }
            }
        }
    }

    // Custom Playlists
    suspend fun createCustomPlaylist(
        name: String,
        initialDivisions: List<String> = emptyList(),
    ): Long =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim().ifBlank { "Minha Playlist" }
            val cleanDivs =
                initialDivisions
                    .map { it.replace("|", " ").trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString("|")
            val now = System.currentTimeMillis()
            dao.insertCustomPlaylist(
                CustomPlaylistEntity(
                    name = cleanName,
                    divisionsRaw = cleanDivs,
                    createdAt = now,
                    updatedAt = now,
                )
            )
        }

    suspend fun addDivisionToPlaylist(playlistId: Long, divisionName: String): Boolean =
        withContext(Dispatchers.IO) {
            val clean = divisionName.replace("|", " ").trim()
            if (clean.isBlank()) return@withContext false
            val playlist = dao.getCustomPlaylistById(playlistId) ?: return@withContext false
            val current = playlist.divisionsList()
            if (current.any { it.equals(clean, ignoreCase = true) }) return@withContext false
            val updatedRaw = (current + clean).joinToString("|")
            dao.updateCustomPlaylist(
                playlist.copy(
                    divisionsRaw = updatedRaw,
                    updatedAt = System.currentTimeMillis(),
                )
            )
            true
        }

    suspend fun removeDivisionFromPlaylist(playlistId: Long, divisionName: String) =
        withContext(Dispatchers.IO) {
            val playlist = dao.getCustomPlaylistById(playlistId) ?: return@withContext
            val updatedRaw =
                playlist.divisionsList()
                    .filterNot { it.equals(divisionName.trim(), ignoreCase = true) }
                    .joinToString("|")
            dao.updateCustomPlaylist(
                playlist.copy(
                    divisionsRaw = updatedRaw,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }

    suspend fun moveEntryToDivision(playlistId: Long, entryId: Long, divisionName: String) =
        withContext(Dispatchers.IO) {
            val cleanDiv = divisionName.replace("|", " ").trim().ifBlank { "Sem grupo" }
            val entries = dao.getPlaylistEntriesSync(playlistId)
            val entry = entries.firstOrNull { it.entryId == entryId } ?: return@withContext
            dao.updatePlaylistEntryDetails(
                entryId = entryId,
                customName = entry.customName,
                customGroup = cleanDiv,
                customLogoUrl = entry.customLogoUrl,
            )
            addDivisionToPlaylist(playlistId, cleanDiv)
            touchPlaylistAndSync(playlistId)
        }

    suspend fun groupPlaylistEntriesByDivision(playlistId: Long) =
        withContext(Dispatchers.IO) {
            val playlist = dao.getCustomPlaylistById(playlistId) ?: return@withContext
            val entries = dao.getPlaylistEntriesSync(playlistId)
            if (entries.size <= 1) return@withContext
            val divisionOrder = playlist.divisionsList().withIndex().associate { it.value.lowercase() to it.index }
            val sortedIds =
                entries.sortedWith(
                    compareBy<PlaylistEntryWithChannel>(
                        { divisionOrder[it.customGroup.trim().lowercase()] ?: Int.MAX_VALUE },
                        { it.customGroup.lowercase() },
                        { it.sortOrder },
                    )
                ).map { it.entryId }
            dao.updateEntriesSortOrder(sortedIds)
            touchPlaylistAndSync(playlistId)
        }

    suspend fun createPlaylistFromFavorites(name: String): Result<Pair<Long, Int>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val favorites = dao.getFavoriteChannels()
                if (favorites.isEmpty()) {
                    error("Você ainda não favoritou nenhum canal. Toque na estrela dos canais que gostou primeiro.")
                }
                val categorizedFavorites =
                    favorites.map { ch ->
                        val folder =
                            ContentCategorizer.categorize(
                                name = ch.name,
                                rawGroup = ch.groupTitle,
                                url = ch.bestUrl.ifBlank { ch.url },
                                tvgId = ch.tvgId,
                            )
                        ch to folder
                    }.sortedWith(compareBy({ it.second.lowercase() }, { it.first.name.lowercase() }))
                val divisions = categorizedFavorites.map { it.second }.distinct()
                val playlistId = createCustomPlaylist(name.ifBlank { "Meus Favoritos" }, initialDivisions = divisions)
                val entries =
                    categorizedFavorites.mapIndexed { idx, (ch, folder) ->
                        CustomPlaylistEntryEntity(
                            playlistId = playlistId,
                            channelId = ch.id,
                            customName = ch.name,
                            customGroup = folder,
                            customLogoUrl = ch.logoUrl,
                            sortOrder = idx,
                        )
                    }
                dao.insertPlaylistEntries(entries)
                if (favorites.isNotEmpty()) {
                    dao.updateCurationStatusBatch(favorites.map { it.id }, CurationStatus.ADDED)
                }
                playlistId to entries.size
            }
        }

    suspend fun createCleanPlaylistFromBestChannels(
        name: String,
        minScore: Double = 0.0,
    ): Result<Pair<Long, Int>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val online =
                    dao.getChannelsByStatusSync(ChannelStatus.ONLINE)
                        .filter { it.securityLevel != SecurityLevel.DANGEROUS }
                        .filter { ch ->
                            val effectiveScore =
                                if (ch.score > 0.0) ch.score
                                else M3uDoctorAnalyzer.computeQualityScore(ch.latencyMs, ch.resolution, ch.bandwidth)
                            effectiveScore >= minScore
                        }
                if (online.isEmpty()) {
                    error("Nenhum canal Online encontrado com esses critérios. Rode o teste em lote primeiro ou reduza o score mínimo.")
                }

                // Smart quality-aware deduplication by normalized key (fallback to lowercase URL)
                val bestByNormKey = LinkedHashMap<String, ChannelEntity>()
                online.forEach { ch ->
                    val norm =
                        ch.normKey.ifBlank { M3uDoctorAnalyzer.normalizeChannelKey(ch.name) }
                            .ifBlank { ch.url.trim().lowercase() }
                    val existing = bestByNormKey[norm]
                    if (existing == null || isBetterChannel(ch, existing)) {
                        bestByNormKey[norm] = ch
                    }
                }

                val categorizedSorted =
                    bestByNormKey.values
                        .map { ch ->
                            val folder =
                                ContentCategorizer.categorize(
                                    name = ch.name,
                                    rawGroup = ch.groupTitle,
                                    url = ch.bestUrl.ifBlank { ch.url },
                                    tvgId = ch.tvgId,
                                )
                            ch to folder
                        }
                        .sortedWith(
                            compareBy<Pair<ChannelEntity, String>>(
                                { it.second.lowercase() },
                                { -effectiveChannelScore(it.first) },
                                { it.first.latencyMs ?: Long.MAX_VALUE },
                                { it.first.name.lowercase() },
                            )
                        )
                val divisions = categorizedSorted.map { it.second }.distinct()
                val playlistId =
                    createCustomPlaylist(
                        name = name.trim().ifBlank { "Lista Limpa (Melhores)" },
                        initialDivisions = divisions,
                    )
                val entries =
                    categorizedSorted.mapIndexed { idx, (ch, folder) ->
                        CustomPlaylistEntryEntity(
                            playlistId = playlistId,
                            channelId = ch.id,
                            customName = ch.name,
                            customGroup = folder,
                            customLogoUrl = ch.logoUrl,
                            sortOrder = idx,
                        )
                    }
                dao.insertPlaylistEntries(entries)
                if (categorizedSorted.isNotEmpty()) {
                    dao.updateCurationStatusBatch(categorizedSorted.map { it.first.id }, CurationStatus.ADDED)
                }
                playlistId to entries.size
            }
        }

    private fun effectiveChannelScore(ch: ChannelEntity): Double =
        if (ch.score > 0.0) ch.score
        else M3uDoctorAnalyzer.computeQualityScore(ch.latencyMs, ch.resolution, ch.bandwidth)

    private fun isBetterChannel(candidate: ChannelEntity, current: ChannelEntity): Boolean {
        val cScore = effectiveChannelScore(candidate)
        val oScore = effectiveChannelScore(current)
        if (cScore != oScore) return cScore > oScore
        if (candidate.isFavorite != current.isFavorite) return candidate.isFavorite
        return (candidate.latencyMs ?: Long.MAX_VALUE) < (current.latencyMs ?: Long.MAX_VALUE)
    }

    suspend fun setPlaylistEpgUrl(playlistId: Long, epgUrl: String) =
        withContext(Dispatchers.IO) {
            val existing = dao.getCustomPlaylistById(playlistId) ?: return@withContext
            dao.updateCustomPlaylist(
                existing.copy(
                    epgUrl = epgUrl.trim(),
                    updatedAt = System.currentTimeMillis(),
                )
            )
            autoSyncPlaylistFile(playlistId)
        }

    suspend fun renameCustomPlaylist(playlistId: Long, newName: String) =
        withContext(Dispatchers.IO) {
            val existing = dao.getCustomPlaylistById(playlistId) ?: return@withContext
            val clean = newName.trim().ifBlank { return@withContext }
            dao.updateCustomPlaylist(existing.copy(name = clean, updatedAt = System.currentTimeMillis()))
            autoSyncPlaylistFile(playlistId)
        }

    suspend fun deleteCustomPlaylist(playlistId: Long) =
        withContext(Dispatchers.IO) {
            dao.deleteCustomPlaylistById(playlistId)
        }

    suspend fun addChannelToPlaylist(
        playlistId: Long,
        channel: ChannelEntity,
        targetDivision: String? = null,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val alreadyExists = dao.countChannelInPlaylist(playlistId, channel.id) > 0
            if (alreadyExists) {
                dao.updateCurationStatus(channel.id, CurationStatus.ADDED)
                return@withContext false
            }
            val existingDivisions = dao.getCustomPlaylistById(playlistId)?.divisionsList().orEmpty()
            val groupToUse =
                ContentCategorizer.resolveFolderForPlaylist(
                    name = channel.name,
                    rawGroup = channel.groupTitle,
                    url = channel.bestUrl.ifBlank { channel.url },
                    tvgId = channel.tvgId,
                    explicitTargetDivision = targetDivision,
                    existingPlaylistDivisions = existingDivisions,
                )
            addDivisionToPlaylist(playlistId, groupToUse)
            val nextOrder = dao.getMaxSortOrder(playlistId) + 1
            dao.insertPlaylistEntry(
                CustomPlaylistEntryEntity(
                    playlistId = playlistId,
                    channelId = channel.id,
                    customName = channel.name,
                    customGroup = groupToUse,
                    customLogoUrl = channel.logoUrl,
                    sortOrder = nextOrder,
                )
            )
            dao.updateCurationStatus(channel.id, CurationStatus.ADDED)
            touchPlaylistAndSync(playlistId)
            true
        }

    /**
     * Re-identifies the real content of all saved channels/VODs in a playlist and consolidates them
     * into clean, unified folders (TV Aberta, Filmes, Séries, Esportes, Notícias, Infantil, etc.).
     */
    suspend fun autoCategorizePlaylistEntries(playlistId: Long): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            val playlist = dao.getCustomPlaylistById(playlistId) ?: return@withContext (0 to 0)
            val entries = dao.getPlaylistEntriesSync(playlistId)
            if (entries.isEmpty()) return@withContext (0 to 0)

            var movedCount = 0
            val usedFolders = linkedSetOf<String>()
            val entryFolders = HashMap<Long, String>(entries.size)

            entries.forEach { entry ->
                val bestFolder =
                    ContentCategorizer.categorize(
                        name = entry.customName,
                        rawGroup = entry.customGroup,
                        url = entry.bestUrl.ifBlank { entry.url },
                        tvgId = entry.tvgId,
                    )
                usedFolders += bestFolder
                entryFolders[entry.entryId] = bestFolder
                if (!entry.customGroup.trim().equals(bestFolder, ignoreCase = true)) {
                    dao.updatePlaylistEntryDetails(
                        entryId = entry.entryId,
                        customName = entry.customName,
                        customGroup = bestFolder,
                        customLogoUrl = entry.customLogoUrl,
                    )
                    movedCount++
                }
            }

            val canonicalOrder =
                ContentCategorizer.CANONICAL_FOLDERS.withIndex().associate { it.value.lowercase() to it.index }
            val orderedFolders =
                usedFolders.sortedWith(compareBy({ canonicalOrder[it.lowercase()] ?: Int.MAX_VALUE }, { it.lowercase() }))
            val folderIndex = orderedFolders.withIndex().associate { it.value.lowercase() to it.index }

            dao.updateCustomPlaylist(
                playlist.copy(
                    divisionsRaw = orderedFolders.joinToString("|"),
                    updatedAt = System.currentTimeMillis(),
                )
            )
            val sortedIds =
                entries.sortedWith(
                    compareBy<PlaylistEntryWithChannel>(
                        { folderIndex[entryFolders[it.entryId]?.lowercase()] ?: Int.MAX_VALUE },
                        { it.customName.lowercase() },
                    )
                ).map { it.entryId }
            dao.updateEntriesSortOrder(sortedIds)
            touchPlaylistAndSync(playlistId)
            movedCount to orderedFolders.size
        }

    suspend fun removeEntryFromPlaylist(playlistId: Long, entryId: Long) =
        withContext(Dispatchers.IO) {
            dao.deletePlaylistEntryById(entryId)
            touchPlaylistAndSync(playlistId)
        }

    suspend fun updatePlaylistEntry(
        playlistId: Long,
        entryId: Long,
        name: String,
        group: String,
        logoUrl: String,
    ) = withContext(Dispatchers.IO) {
        dao.updatePlaylistEntryDetails(
            entryId = entryId,
            customName = name.trim().ifBlank { "Canal" },
            customGroup = group.trim().ifBlank { "Sem grupo" },
            customLogoUrl = logoUrl.trim(),
        )
        touchPlaylistAndSync(playlistId)
    }

    suspend fun reorderPlaylistEntries(playlistId: Long, orderedEntryIds: List<Long>) =
        withContext(Dispatchers.IO) {
            dao.updateEntriesSortOrder(orderedEntryIds)
            touchPlaylistAndSync(playlistId)
        }

    suspend fun removeDuplicatesFromPlaylist(playlistId: Long): Int =
        withContext(Dispatchers.IO) {
            val entries = dao.getPlaylistEntriesSync(playlistId)
            if (entries.size <= 1) return@withContext 0

            val ranked =
                entries.sortedWith(
                    compareByDescending<PlaylistEntryWithChannel> { it.status == ChannelStatus.ONLINE }
                        .thenByDescending { it.score }
                        .thenBy { it.latencyMs ?: Long.MAX_VALUE }
                        .thenBy { it.sortOrder }
                )

            val seenUrls = HashSet<String>()
            val seenNormKeys = HashSet<String>()
            var removed = 0
            ranked.forEach { item ->
                val urlKey = item.bestUrl.ifBlank { item.url }.trim().lowercase()
                val rawNorm = item.normKey.ifBlank { M3uDoctorAnalyzer.normalizeChannelKey(item.customName) }
                val duplicateUrl = !seenUrls.add(urlKey)
                val duplicateNorm = rawNorm.isNotBlank() && !seenNormKeys.add(rawNorm)
                if (duplicateUrl || duplicateNorm) {
                    dao.deletePlaylistEntryById(item.entryId)
                    removed++
                }
            }
            if (removed > 0) {
                touchPlaylistAndSync(playlistId)
            }
            removed
        }

    suspend fun buildPlaylistM3u(playlistId: Long): String =
        withContext(Dispatchers.IO) {
            val playlist = dao.getCustomPlaylistById(playlistId)
            val entries = dao.getPlaylistEntriesSync(playlistId)
            val exportList =
                entries.map {
                    ExportChannel(
                        name = it.customName,
                        url = it.bestUrl.ifBlank { it.url },
                        logoUrl = it.customLogoUrl,
                        groupTitle = it.customGroup,
                        tvgId = it.tvgId,
                        userAgent = it.userAgent,
                        referrer = it.referrer,
                    )
                }
            M3uParser.serializePlaylist(exportList, epgUrl = playlist?.epgUrl.orEmpty())
        }

    suspend fun linkAutoSyncFile(playlistId: Long, uri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val playlist = dao.getCustomPlaylistById(playlistId) ?: error("Lista não encontrada.")
                dao.updateCustomPlaylist(
                    playlist.copy(
                        autoSyncUri = uri.toString(),
                        lastSyncedAt = System.currentTimeMillis(),
                    )
                )
                writePlaylistToUri(playlistId, uri)
            }
        }

    suspend fun unlinkAutoSyncFile(playlistId: Long) =
        withContext(Dispatchers.IO) {
            val playlist = dao.getCustomPlaylistById(playlistId) ?: return@withContext
            dao.updateCustomPlaylist(playlist.copy(autoSyncUri = null, lastSyncedAt = null))
        }

    private suspend fun touchPlaylistAndSync(playlistId: Long) {
        val playlist = dao.getCustomPlaylistById(playlistId) ?: return
        dao.updateCustomPlaylist(playlist.copy(updatedAt = System.currentTimeMillis()))
        autoSyncPlaylistFile(playlistId)
    }

    private suspend fun syncAllLinkedPlaylistFiles() {
        dao.getAllCustomPlaylists().forEach { p ->
            if (!p.autoSyncUri.isNullOrBlank()) {
                autoSyncPlaylistFile(p.id)
            }
        }
    }

    private suspend fun autoSyncPlaylistFile(playlistId: Long) {
        val playlist = dao.getCustomPlaylistById(playlistId) ?: return
        val uriStr = playlist.autoSyncUri ?: return
        runCatching {
            val uri = Uri.parse(uriStr)
            writePlaylistToUri(playlistId, uri)
            dao.updateCustomPlaylist(playlist.copy(lastSyncedAt = System.currentTimeMillis()))
        }
    }

    suspend fun writePlaylistToUri(playlistId: Long, uri: Uri) {
        val m3u = buildPlaylistM3u(playlistId)
        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { writer ->
            writer.write(m3u)
        } ?: error("Não foi possível gravar o arquivo .m3u selecionado.")
    }

    suspend fun exportBackupJson(): String =
        withContext(Dispatchers.IO) {
            val payload =
                com.example.domain.BackupPayload(
                    sources = dao.getAllSourcesSync(),
                    channels = dao.getAllChannelsSync(),
                    customPlaylists = dao.getAllCustomPlaylists(),
                    customPlaylistEntries = dao.getAllCustomPlaylistEntriesSync(),
                    vodSources = dao.getAllVodSourcesSync(),
                    vodItems = dao.getAllVodItemsSync(),
                )
            com.example.security.SecureCredentialStore.redactSecrets(BackupManager.toJson(payload))
        }

    suspend fun restoreBackupJson(rawJson: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = BackupManager.fromJson(rawJson).getOrThrow()

                dao.deleteAllChannels()
                dao.deleteAllSources()
                dao.deleteAllVodItems()
                dao.deleteAllVodSources()
                dao.getAllCustomPlaylists().forEach { dao.deleteCustomPlaylistById(it.id) }

                val sourceIdMap = HashMap<Long, Long>()
                payload.sources.forEach { src ->
                    val newId = dao.insertSource(src.copy(id = 0))
                    sourceIdMap[src.id] = newId
                }

                val channelIdMap = HashMap<Long, Long>()
                payload.channels.chunked(500).forEach { chunk ->
                    val mapped =
                        chunk.map { ch ->
                            ch.copy(
                                id = 0,
                                sourceId = sourceIdMap[ch.sourceId] ?: 0L,
                            )
                        }
                    val insertedIds = dao.insertChannelsBatch(mapped)
                    chunk.forEachIndexed { idx, old ->
                        channelIdMap[old.id] = insertedIds[idx]
                    }
                }

                val playlistIdMap = HashMap<Long, Long>()
                payload.customPlaylists.forEach { pl ->
                    val newId = dao.insertCustomPlaylist(pl.copy(id = 0, autoSyncUri = null))
                    playlistIdMap[pl.id] = newId
                }

                val restoredEntries =
                    payload.customPlaylistEntries.mapNotNull { entry ->
                        val newPl = playlistIdMap[entry.playlistId] ?: return@mapNotNull null
                        val newCh = channelIdMap[entry.channelId] ?: return@mapNotNull null
                        entry.copy(id = 0, playlistId = newPl, channelId = newCh)
                    }
                dao.insertPlaylistEntries(restoredEntries)

                val vodSourceIdMap = HashMap<Long, Long>()
                payload.vodSources.forEach { vs ->
                    val newId = dao.insertVodSource(vs.copy(id = 0))
                    vodSourceIdMap[vs.id] = newId
                }
                val restoredVodItems =
                    payload.vodItems.map { item ->
                        item.copy(
                            id = 0,
                            sourceId = vodSourceIdMap[item.sourceId] ?: 0L,
                        )
                    }
                dao.insertVodItemsChunked(restoredVodItems)

                "Backup restaurado: ${payload.channels.size} canais, ${restoredVodItems.size} VODs e ${payload.customPlaylists.size} listas."
            }
        }

    // VOD Repository Management
    data class VodImportSummary(
        val sourceName: String,
        val importedCount: Int,
        val directStreamCount: Int,
        val blockedCount: Int,
        val detectedFormat: String,
        val linksProcessedCount: Int = 1,
        val failedLinksCount: Int = 0,
        val detectedStremioAddonUrls: List<String> = emptyList(),
    )

    suspend fun importVodFromUrl(
        rawUrl: String,
        sourceName: String,
        customCookie: String,
        autoUpdate: Boolean,
        skipDangerousLinks: Boolean,
    ): Result<VodImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = rawUrl.trim()
                val batchPreview = VodRepositoryParser.extractBatchInput(trimmed)
                // If the user pasted multiple links, inline #EXTINF, direct .mp4/.mkv, or Stremio manifests into the URL box, handle automatically!
                if (!batchPreview.isRawDocument &&
                    (batchPreview.totalActionableLinks > 1 ||
                        batchPreview.directMediaUrls.isNotEmpty() ||
                        batchPreview.stremioAddonUrls.isNotEmpty() ||
                        batchPreview.inlineExtinfText.isNotBlank())
                ) {
                    return@runCatching importMultipleVodLinksFromText(
                        rawText = trimmed,
                        sourceName = sourceName,
                        skipDangerousLinks = skipDangerousLinks,
                        customCookie = customCookie,
                    ).getOrThrow()
                }

                val url = MultiLinkExtractor.normalizeGithubAndCleanUrl(trimmed)
                val staticSec = LinkSecurityAnalyzer.analyzeUrl(url)
                if (staticSec.level == SecurityLevel.DANGEROUS) {
                    error("URL bloqueada por segurança: ${staticSec.summary}")
                }
                val auth = TrackerAuthCredentials.decodeFromStorage(customCookie)
                val trackerResolved =
                    TrackerCatalogResolver.resolveTrackerCatalog(
                        baseClient = httpClient,
                        rawUrl = url,
                        credentials = auth,
                    )
                val specialResolved = if (trackerResolved == null) resolveSpecialVodFeedUrl(url) else null
                val (parsedItems, detectedFormat) =
                    when {
                        trackerResolved != null -> {
                            if (trackerResolved.items.isEmpty()) {
                                error("Nenhum filme ou série VOD encontrado neste tracker.")
                            }
                            trackerResolved.items to trackerResolved.formatLabel
                        }
                        specialResolved != null -> {
                            if (specialResolved.second.isEmpty()) {
                                error("Nenhum filme ou playlist VOD encontrado nesta URL.")
                            }
                            specialResolved.second to specialResolved.first
                        }
                        else -> {
                            val fetched = fetchVodContentSafe(url, auth.encodeForStorage())
                            if (fetched.isDirectMediaStream) {
                                listOf(VodRepositoryParser.buildDirectVodItem(fetched.finalUrl)) to "Stream Online Direto"
                            } else {
                                val parsed = VodRepositoryParser.parse(fetched.body, baseUrl = fetched.finalUrl)
                                if (!parsed.isValid) {
                                    error(parsed.errorMessage ?: "Não foi possível ler o catálogo VOD desta URL.")
                                }
                                parsed.items to parsed.detectedFormat
                            }
                        }
                    }

                val filtered =
                    if (skipDangerousLinks) {
                        parsedItems.filter { it.securityReport.level != SecurityLevel.DANGEROUS }
                    } else {
                        parsedItems
                    }
                if (filtered.isEmpty()) {
                    error("Todos os links encontrados foram bloqueados pela verificação de segurança.")
                }

                val enriched = enrichMissingVodPosters(filtered, maxLookups = 16)

                val resolvedName =
                    sourceName.trim().ifBlank {
                        trackerResolved?.resolvedHostOrLabel?.takeIf { it.isNotBlank() }
                            ?: runCatching { java.net.URI(url).host.orEmpty().removePrefix("www.") }
                                .getOrDefault("Fonte VOD")
                                .ifBlank { "Fonte VOD" }
                    }
                val now = System.currentTimeMillis()
                val sourceId =
                    dao.insertVodSource(
                        VodSourceEntity(
                            name = resolvedName,
                            sourceUrl = url,
                            customCookie = auth.encodeForStorage(),
                            detectedFormat = detectedFormat,
                            autoUpdate = autoUpdate,
                            lastUpdatedAt = now,
                            itemCount = enriched.size,
                        )
                    )
                val entities = toVodEntities(sourceId, enriched, now)
                dao.insertVodItemsChunked(entities)

                VodImportSummary(
                    sourceName = resolvedName,
                    importedCount = entities.size,
                    directStreamCount = entities.count { it.linkKind == VodLinkKind.DIRECT_STREAM },
                    blockedCount = parsedItems.size - filtered.size,
                    detectedFormat = detectedFormat,
                )
            }
        }

    suspend fun importMultipleVodLinksFromUri(
        uri: Uri,
        sourceName: String,
        skipDangerousLinks: Boolean = true,
    ): Result<VodImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawText =
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Não foi possível ler o arquivo de links VOD.")
                val fallbackName =
                    sourceName.trim().ifBlank {
                        uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                            ?.takeIf { it.isNotBlank() } ?: "Arquivo VOD"
                    }
                importMultipleVodLinksFromText(
                    rawText = rawText,
                    sourceName = fallbackName,
                    skipDangerousLinks = skipDangerousLinks,
                ).getOrThrow()
            }
        }

    suspend fun importMultipleVodLinksFromText(
        rawText: String,
        sourceName: String,
        skipDangerousLinks: Boolean = true,
        customCookie: String = "",
    ): Result<VodImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val extraction = VodRepositoryParser.extractBatchInput(rawText)
                if (extraction.isRawDocument) {
                    return@runCatching importVodFromText(
                        rawContent = rawText,
                        sourceName = sourceName,
                        baseUrl = "",
                        skipDangerousLinks = skipDangerousLinks,
                    ).getOrThrow()
                }

                if (extraction.totalActionableLinks == 0) {
                    error("Nenhum link VOD válido encontrado. Cole links de playlists M3U VOD, JSON, RSS, Stremio manifest.json ou vídeos diretos (.mp4/.mkv/.m3u8).")
                }

                val collected = mutableListOf<ParsedVodItem>()
                val seenUrls = HashSet<String>()
                var blockedCount = 0
                var failedLinks = 0
                var processedLinks = 0
                val detectedFormats = linkedSetOf<String>()

                fun addItems(items: List<ParsedVodItem>) {
                    items.forEach { item ->
                        if (skipDangerousLinks && item.securityReport.level == SecurityLevel.DANGEROUS) {
                            blockedCount++
                            return@forEach
                        }
                        val key = item.url.trim().lowercase()
                        if (key.isNotBlank() && seenUrls.add(key)) {
                            collected += item
                        }
                    }
                }

                // 1. Inline #EXTINF movie/series entries
                if (extraction.inlineExtinfText.isNotBlank()) {
                    processedLinks++
                    val parsedInline = VodRepositoryParser.parse(extraction.inlineExtinfText)
                    if (parsedInline.isValid) {
                        detectedFormats += parsedInline.detectedFormat
                        addItems(parsedInline.items)
                    }
                }

                // 2. Direct video stream / magnet URLs (added immediately without downloading huge video files)
                if (extraction.directMediaUrls.isNotEmpty()) {
                    detectedFormats += "Links VOD Diretos"
                    extraction.directMediaUrls.forEach { directUrl ->
                        processedLinks++
                        addItems(listOf(VodRepositoryParser.buildDirectVodItem(directUrl)))
                    }
                }

                // 3. Remote VOD feed / playlist / public & private tracker URLs
                val batchAuth = TrackerAuthCredentials.decodeFromStorage(customCookie)
                var lastFeedError: String? = null
                extraction.remoteFeedUrls.forEach { feedUrl ->
                    processedLinks++
                    val staticSec = LinkSecurityAnalyzer.analyzeUrl(feedUrl)
                    if (skipDangerousLinks && staticSec.level == SecurityLevel.DANGEROUS) {
                        blockedCount++
                        return@forEach
                    }
                    runCatching {
                        val trackerResolved =
                            TrackerCatalogResolver.resolveTrackerCatalog(
                                baseClient = httpClient,
                                rawUrl = feedUrl,
                                credentials = batchAuth,
                            )
                        if (trackerResolved != null) {
                            if (trackerResolved.items.isNotEmpty()) {
                                detectedFormats += trackerResolved.formatLabel
                                addItems(trackerResolved.items)
                            } else {
                                failedLinks++
                            }
                            return@runCatching
                        }
                        val specialItems = resolveSpecialVodFeedUrl(feedUrl)
                        if (specialItems != null) {
                            if (specialItems.second.isNotEmpty()) {
                                detectedFormats += specialItems.first
                                addItems(specialItems.second)
                            } else {
                                failedLinks++
                            }
                        } else {
                            val fetched = fetchVodContentSafe(feedUrl, batchAuth.encodeForStorage())
                            if (fetched.isDirectMediaStream) {
                                detectedFormats += "Stream Online Direto"
                                addItems(listOf(VodRepositoryParser.buildDirectVodItem(fetched.finalUrl)))
                            } else {
                                val parsed = VodRepositoryParser.parse(fetched.body, baseUrl = fetched.finalUrl)
                                if (parsed.isValid) {
                                    detectedFormats += parsed.detectedFormat
                                    addItems(parsed.items)
                                } else {
                                    failedLinks++
                                    lastFeedError = parsed.errorMessage
                                }
                            }
                        }
                    }.onFailure { err ->
                        failedLinks++
                        lastFeedError = err.message?.let { TrackerCatalogResolver.redactSensitiveUrl(it) }
                    }
                }

                // 4. Stremio Addons: import catalog titles from catalog-providing addons (e.g. Cinemeta)
                //    as lightweight online `stremio://` items (streamed on demand, zero download!)
                val addonUrls = extraction.stremioAddonUrls
                addonUrls.forEach { manifestUrl ->
                    runCatching {
                        val catalogItems =
                            StremioOnlineResolver.fetchCatalogItems(
                                baseClient = httpClient,
                                rawManifestUrl = manifestUrl,
                                maxCatalogs = 4,
                                maxItemsPerCatalog = 32,
                            )
                        if (catalogItems.isNotEmpty()) {
                            detectedFormats += "Catálogo Stremio"
                            addItems(catalogItems)
                        }
                    }
                }

                if (collected.isEmpty() && addonUrls.isEmpty()) {
                    if (extraction.serviceHintUrls.isNotEmpty()) {
                        error("Links de portal detectados (ex: Debrid/TMDB). Configure sua chave API em Curadoria > Debrid ou cole links de trackers, .m3u, .mp4 ou manifest.json.")
                    } else if (blockedCount > 0) {
                        error("Todos os links encontrados foram bloqueados pela verificação de segurança.")
                    } else if (!lastFeedError.isNullOrBlank()) {
                        error(lastFeedError!!)
                    } else {
                        error("Não foi possível extrair filmes ou séries dos links informados ($failedLinks falha(s)). Verifique se os links ou credenciais estão corretos.")
                    }
                }

                val resolvedName =
                    sourceName.trim().ifBlank {
                        when {
                            extraction.remoteFeedUrls.size == 1 ->
                                runCatching { java.net.URI(extraction.remoteFeedUrls.first()).host.orEmpty().removePrefix("www.") }
                                    .getOrDefault("Meus VODs")
                                    .ifBlank { "Meus VODs" }
                            else -> "Meus VODs (${processedLinks.coerceAtLeast(addonUrls.size)} links)"
                        }
                    }

                var insertedEntities = emptyList<VodItemEntity>()
                if (collected.isNotEmpty()) {
                    val enriched = enrichMissingVodPosters(collected, maxLookups = 16)
                    val now = System.currentTimeMillis()
                    val formatLabel = detectedFormats.joinToString(" + ").ifBlank { "Lote VOD" }
                    val sourceUrl =
                        extraction.remoteFeedUrls.firstOrNull()
                            ?: extraction.directMediaUrls.firstOrNull()
                            ?: addonUrls.firstOrNull()
                    val sourceId =
                        dao.insertVodSource(
                            VodSourceEntity(
                                name = resolvedName,
                                sourceUrl = sourceUrl,
                                customCookie = customCookie.trim(),
                                detectedFormat = formatLabel,
                                autoUpdate = extraction.remoteFeedUrls.size == 1 && extraction.directMediaUrls.isEmpty(),
                                lastUpdatedAt = now,
                                itemCount = enriched.size,
                            )
                        )
                    insertedEntities = toVodEntities(sourceId, enriched, now)
                    dao.insertVodItemsChunked(insertedEntities)
                }

                VodImportSummary(
                    sourceName = resolvedName,
                    importedCount = insertedEntities.size,
                    directStreamCount = insertedEntities.count { it.linkKind == VodLinkKind.DIRECT_STREAM },
                    blockedCount = blockedCount,
                    detectedFormat = detectedFormats.joinToString(" + ").ifBlank {
                        if (addonUrls.isNotEmpty()) "Stremio Addon" else "Lote VOD"
                    },
                    linksProcessedCount = processedLinks + addonUrls.size,
                    failedLinksCount = failedLinks,
                    detectedStremioAddonUrls = addonUrls,
                )
            }
        }

    /**
     * Loads the next page of 100% legal public-domain feature films & classic series
     * from Internet Archive + official IMDb/Cinemeta posters, appending without duplicates.
     */
    suspend fun loadMoreLegalVodCatalogPage(pageIndex: Int): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val existingItems = dao.getAllVodItemsSync()
                val existingUrls = existingItems.map { it.url.trim().lowercase() }.toHashSet()
                val fetched =
                    LegalVodCatalog.fetchArchiveCatalogPage(
                        client = httpClient,
                        pageIndex = pageIndex,
                        limit = 24,
                        existingUrls = existingUrls,
                    )
                if (fetched.isEmpty()) {
                    return@runCatching 0
                }
                val now = System.currentTimeMillis()
                val existingSource =
                    dao.getAllVodSourcesSync().firstOrNull {
                        it.sourceUrl.equals(LegalVodCatalog.SOURCE_ARCHIVE_EXTRA_URL, ignoreCase = true)
                    }
                val sourceId =
                    if (existingSource != null) {
                        dao.updateVodSource(
                            existingSource.copy(
                                lastUpdatedAt = now,
                                itemCount = existingSource.itemCount + fetched.size,
                            )
                        )
                        existingSource.id
                    } else {
                        dao.insertVodSource(
                            VodSourceEntity(
                                name = "Acervo Domínio Público • Extra",
                                sourceUrl = LegalVodCatalog.SOURCE_ARCHIVE_EXTRA_URL,
                                detectedFormat = "Catálogo VOD (Archive.org)",
                                autoUpdate = false,
                                lastUpdatedAt = now,
                                itemCount = fetched.size,
                            )
                        )
                    }
                val entities = toVodEntities(sourceId, fetched, now)
                dao.insertVodItemsChunked(entities)
                entities.size
            }
        }

    private fun enrichMissingVodPosters(items: List<ParsedVodItem>, maxLookups: Int): List<ParsedVodItem> {
        if (maxLookups <= 0 || items.none { it.posterUrl.isBlank() }) return items
        val fastClient =
            httpClient.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(4, TimeUnit.SECONDS)
                .build()
        var lookupsDone = 0
        return items.map { item ->
            if (item.posterUrl.isBlank() && lookupsDone < maxLookups && item.title.length >= 2) {
                lookupsDone++
                val match = LegalVodCatalog.lookupCinemetaPoster(fastClient, item.title, item.mediaType)
                if (match != null) {
                    item.copy(
                        posterUrl = match.posterUrl,
                        synopsis = item.synopsis.ifBlank { match.description },
                    )
                } else {
                    item
                }
            } else {
                item
            }
        }
    }

    private fun toVodEntities(sourceId: Long, items: List<ParsedVodItem>, now: Long): List<VodItemEntity> =
        items.map { item ->
            VodItemEntity(
                sourceId = sourceId,
                title = item.title,
                rawTitle = item.rawTitle,
                url = item.url,
                posterUrl = item.posterUrl,
                category = item.category,
                synopsis = item.synopsis,
                mediaType = item.mediaType,
                linkKind = item.linkKind,
                year = item.year,
                quality = item.quality,
                seasonEpisode = item.seasonEpisode,
                fileSize = item.fileSize,
                userAgent = item.userAgent,
                referrer = item.referrer,
                securityLevel = item.securityReport.level,
                securitySummary = item.securityReport.summary,
                createdAt = now,
            )
        }

    suspend fun importVodFromText(
        rawContent: String,
        sourceName: String,
        baseUrl: String,
        skipDangerousLinks: Boolean,
    ): Result<VodImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = VodRepositoryParser.parse(rawContent, baseUrl = baseUrl.trim().ifBlank { null })
                if (!parsed.isValid) {
                    error(parsed.errorMessage ?: "Conteúdo VOD inválido.")
                }
                val filtered =
                    if (skipDangerousLinks) {
                        parsed.items.filter { it.securityReport.level != SecurityLevel.DANGEROUS }
                    } else {
                        parsed.items
                    }
                if (filtered.isEmpty()) {
                    error("Todos os links encontrados foram bloqueados pela verificação de segurança.")
                }

                val resolvedName = sourceName.trim().ifBlank { "Catálogo VOD colado" }
                val now = System.currentTimeMillis()
                val sourceId =
                    dao.insertVodSource(
                        VodSourceEntity(
                            name = resolvedName,
                            sourceUrl = baseUrl.trim().ifBlank { null },
                            detectedFormat = parsed.detectedFormat,
                            autoUpdate = false,
                            lastUpdatedAt = now,
                            itemCount = filtered.size,
                        )
                    )
                val entities =
                    filtered.map { item ->
                        VodItemEntity(
                            sourceId = sourceId,
                            title = item.title,
                            rawTitle = item.rawTitle,
                            url = item.url,
                            posterUrl = item.posterUrl,
                            category = item.category,
                            synopsis = item.synopsis,
                            mediaType = item.mediaType,
                            linkKind = item.linkKind,
                            year = item.year,
                            quality = item.quality,
                            seasonEpisode = item.seasonEpisode,
                            fileSize = item.fileSize,
                            userAgent = item.userAgent,
                            referrer = item.referrer,
                            securityLevel = item.securityReport.level,
                            securitySummary = item.securityReport.summary,
                            createdAt = now,
                        )
                    }
                dao.insertVodItemsChunked(entities)

                VodImportSummary(
                    sourceName = resolvedName,
                    importedCount = entities.size,
                    directStreamCount = entities.count { it.linkKind == VodLinkKind.DIRECT_STREAM },
                    blockedCount = parsed.items.size - filtered.size,
                    detectedFormat = parsed.detectedFormat,
                )
            }
        }

    suspend fun refreshVodSource(sourceId: Long): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = dao.getVodSourceById(sourceId) ?: error("Fonte VOD não encontrada.")
                val url = source.sourceUrl ?: error("Esta fonte VOD não possui URL para atualização.")
                val auth = TrackerAuthCredentials.decodeFromStorage(source.customCookie)
                val trackerResolved =
                    TrackerCatalogResolver.resolveTrackerCatalog(
                        baseClient = httpClient,
                        rawUrl = url,
                        credentials = auth,
                    )
                val (rawItems, detectedFormat) =
                    if (trackerResolved != null && trackerResolved.items.isNotEmpty()) {
                        trackerResolved.items to trackerResolved.formatLabel
                    } else {
                        val (rawContent, finalUrl) = fetchVodContent(url, source.customCookie)
                        val parsed = VodRepositoryParser.parse(rawContent, baseUrl = finalUrl)
                        if (!parsed.isValid) {
                            val err = parsed.errorMessage ?: "Conteúdo VOD inválido."
                            dao.updateVodSource(source.copy(lastError = err))
                            error(err)
                        }
                        parsed.items to parsed.detectedFormat
                    }
                val safe = rawItems.filter { it.securityReport.level != SecurityLevel.DANGEROUS }
                val enriched = enrichMissingVodPosters(safe, maxLookups = 16)
                val now = System.currentTimeMillis()
                dao.deleteVodItemsBySource(sourceId)
                val entities = toVodEntities(sourceId, enriched, now)
                dao.insertVodItemsChunked(entities)
                dao.updateVodSource(
                    source.copy(
                        detectedFormat = detectedFormat,
                        lastUpdatedAt = now,
                        lastError = null,
                        itemCount = entities.size,
                    )
                )
                entities.size
            }
        }

    suspend fun deleteVodSource(sourceId: Long) =
        withContext(Dispatchers.IO) {
            dao.deleteVodItemsBySource(sourceId)
            dao.deleteVodSourceById(sourceId)
        }

    suspend fun deleteVodItem(vodId: Long) =
        withContext(Dispatchers.IO) {
            val target = dao.getVodItemById(vodId) ?: return@withContext
            dao.deleteVodItemById(vodId)
            val source = dao.getVodSourceById(target.sourceId)
            if (source != null) {
                val remaining = (source.itemCount - 1).coerceAtLeast(0)
                dao.updateVodSource(source.copy(itemCount = remaining))
            }
        }

    suspend fun ensureChannelForVod(vod: VodItemEntity): ChannelEntity =
        withContext(Dispatchers.IO) {
            dao.getChannelByUrl(vod.url)?.let { return@withContext it }
            val now = System.currentTimeMillis()
            val smartGroup =
                ContentCategorizer.categorize(
                    name = vod.title,
                    rawGroup = vod.category,
                    url = vod.url,
                    mediaTypeHint = vod.mediaType,
                )
            val extinf =
                M3uParser.formatExtinfBlock(
                    ExportChannel(
                        name = vod.title,
                        url = vod.url,
                        logoUrl = vod.posterUrl,
                        groupTitle = smartGroup,
                        tvgId = "",
                        userAgent = vod.userAgent,
                        referrer = vod.referrer,
                    )
                )
            val entity =
                ChannelEntity(
                    sourceId = 0L,
                    name = vod.title,
                    url = vod.url,
                    logoUrl = vod.posterUrl,
                    groupTitle = smartGroup,
                    tvgId = "",
                    userAgent = vod.userAgent,
                    referrer = vod.referrer,
                    rawExtinf = extinf,
                    securityLevel = vod.securityLevel,
                    securitySummary = vod.securitySummary,
                    normKey = M3uDoctorAnalyzer.normalizeChannelKey(vod.title),
                    createdAt = now,
                    updatedAt = now,
                )
            val insertedIds = dao.insertChannelsBatch(listOf(entity))
            entity.copy(id = insertedIds.first())
        }

    suspend fun addVodItemsToPlaylist(
        playlistId: Long,
        vods: List<VodItemEntity>,
        targetDivision: String? = null,
    ): Int =
        withContext(Dispatchers.IO) {
            var added = 0
            vods.forEach { vod ->
                val ch = ensureChannelForVod(vod)
                if (addChannelToPlaylist(playlistId, ch, targetDivision)) {
                    added++
                }
            }
            added
        }

    suspend fun addAllVodItemsToPlaylist(playlistId: Long): Int =
        withContext(Dispatchers.IO) {
            val allVods = dao.getAllVodItemsSync()
            if (allVods.isEmpty()) return@withContext 0
            addVodItemsToPlaylist(playlistId = playlistId, vods = allVods, targetDivision = null)
        }

    suspend fun enrichMissingVodCovers(limit: Int = 24): Int =
        withContext(Dispatchers.IO) {
            val candidates =
                dao.getAllVodItemsSync()
                    .filter { it.posterUrl.isBlank() || it.synopsis.isBlank() }
                    .take(limit.coerceIn(1, 60))
            if (candidates.isEmpty()) return@withContext 0
            var enrichedCount = 0
            for (vod in candidates) {
                val explicitImdb = StremioOnlineResolver.extractImdbId("${vod.rawTitle} ${vod.synopsis} ${vod.url}")
                val meta =
                    VodMetadataEnricher.enrichTitle(
                        baseClient = httpClient,
                        title = vod.title,
                        year = vod.year.toIntOrNull(),
                        isSeries = vod.mediaType == VodMediaType.SERIES,
                        explicitImdbId = explicitImdb,
                    ) ?: continue
                if (!meta.hasUsefulData) continue
                dao.updateVodItemMetadata(
                    id = vod.id,
                    posterUrl = meta.posterUrl,
                    synopsis = meta.synopsis,
                    year = meta.year,
                    category = meta.primaryCategory,
                )
                if (meta.posterUrl.isNotBlank()) {
                    dao.getChannelByUrl(vod.url)?.let { ch ->
                        dao.updateChannelLogoIfBlank(ch.id, meta.posterUrl)
                        dao.updatePlaylistEntryLogoIfBlank(ch.id, meta.posterUrl)
                    }
                }
                enrichedCount++
            }
            enrichedCount
        }

    suspend fun persistEnrichedMetadataForWatchItem(
        item: WatchMediaItem,
        meta: EnrichedVodMetadata,
    ) = withContext(Dispatchers.IO) {
        if (!meta.hasUsefulData) return@withContext
        val vodId = item.vodId
        if (vodId != null && vodId > 0L) {
            dao.updateVodItemMetadata(
                id = vodId,
                posterUrl = meta.posterUrl,
                synopsis = meta.synopsis,
                year = meta.year,
                category = meta.primaryCategory,
            )
        }
        val chId = item.channelId
        if (chId != null && chId > 0L && meta.posterUrl.isNotBlank()) {
            dao.updateChannelLogoIfBlank(chId, meta.posterUrl)
            dao.updatePlaylistEntryLogoIfBlank(chId, meta.posterUrl)
        }
    }

    fun serializeVodItemsToM3u(vods: List<VodItemEntity>): String =
        M3uParser.serializePlaylist(
            vods.map { v ->
                ExportChannel(
                    name = v.title,
                    url = v.url,
                    logoUrl = v.posterUrl,
                    groupTitle = v.category.ifBlank { v.mediaType.label },
                    tvgId = "",
                    userAgent = v.userAgent,
                    referrer = v.referrer,
                )
            }
        )

    private data class FetchedVodPayload(
        val body: String,
        val finalUrl: String,
        val isDirectMediaStream: Boolean = false,
    )

    private suspend fun resolveSpecialVodFeedUrl(rawUrl: String): Pair<String, List<ParsedVodItem>>? {
        val uri = runCatching { java.net.URI(rawUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val pathSegments = uri.path.orEmpty().trim('/').split('/').filter { it.isNotBlank() }

        // 1. Internet Archive movies collection or single movie details page -> streamable MP4/MKV online
        if (host == "archive.org" && pathSegments.firstOrNull()?.equals("details", true) == true) {
            val identifier = pathSegments.getOrNull(1).orEmpty()
            if (identifier.equals("movies", true) || identifier.equals("feature_films", true) || identifier.isBlank()) {
                val items =
                    LegalVodCatalog.fetchArchiveCatalogPage(
                        client = httpClient,
                        pageIndex = 0,
                        limit = 28,
                        existingUrls = emptySet(),
                    )
                return "Archive.org Online" to items
            }
            val metaRes =
                runCatching {
                    val req =
                        Request.Builder()
                            .url("https://archive.org/metadata/$identifier")
                            .header("Accept", "application/json")
                            .header("User-Agent", "MinhaTV-Android/1.0")
                            .get()
                            .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList<ParsedVodItem>()
                        val json = org.json.JSONObject(resp.body?.string().orEmpty())
                        val meta = json.optJSONObject("metadata")
                        val title = meta?.optString("title", identifier)?.ifBlank { identifier } ?: identifier
                        val desc = meta?.optString("description", "").orEmpty().replace(Regex("<[^>]+>"), " ").take(240).trim()
                        val year = meta?.optString("year", "").orEmpty().take(4)
                        val files = json.optJSONArray("files") ?: return@use emptyList<ParsedVodItem>()
                        val out = mutableListOf<ParsedVodItem>()
                        for (i in 0 until files.length()) {
                            val f = files.optJSONObject(i) ?: continue
                            val name = f.optString("name", "").trim()
                            val lower = name.lowercase()
                            if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".ogv") || lower.endsWith(".webm")) {
                                val encodedName = name.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                                val streamUrl = "https://archive.org/download/$identifier/$encodedName"
                                out +=
                                    ParsedVodItem(
                                        title = title,
                                        rawTitle = "$title ($year)".trim(),
                                        url = streamUrl,
                                        posterUrl = "https://archive.org/services/img/$identifier",
                                        category = "Domínio Público",
                                        synopsis = desc,
                                        mediaType = VodMediaType.MOVIE,
                                        linkKind = VodLinkKind.DIRECT_STREAM,
                                        year = year,
                                        quality = if (lower.endsWith(".mp4")) "MP4 • Online" else "HD • Online",
                                        seasonEpisode = "",
                                        fileSize = "",
                                        securityReport = LinkSecurityAnalyzer.analyzeUrl(streamUrl),
                                    )
                                if (out.size >= 3) break
                            }
                        }
                        out
                    }
                }.getOrDefault(emptyList())
            return "Archive.org Online" to metaRes
        }

        // 2. GitHub Gist URL -> fetch raw playlist/text files via GitHub Gists API
        if (host == "gist.github.com" && pathSegments.isNotEmpty()) {
            val gistId = pathSegments.lastOrNull()?.takeIf { it.length >= 8 } ?: return null
            val items =
                runCatching {
                    val req =
                        Request.Builder()
                            .url("https://api.github.com/gists/$gistId")
                            .header("Accept", "application/vnd.github+json")
                            .header("User-Agent", "MinhaTV-Android/1.0")
                            .get()
                            .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList<ParsedVodItem>()
                        val filesObj = org.json.JSONObject(resp.body?.string().orEmpty()).optJSONObject("files") ?: return@use emptyList<ParsedVodItem>()
                        val out = mutableListOf<ParsedVodItem>()
                        val keys = filesObj.keys()
                        while (keys.hasNext()) {
                            val fileObj = filesObj.optJSONObject(keys.next()) ?: continue
                            val rawFileUrl = fileObj.optString("raw_url", "").trim()
                            val inlineContent = fileObj.optString("content", "")
                            val contentToParse =
                                if (inlineContent.isNotBlank() && !fileObj.optBoolean("truncated", false)) {
                                    inlineContent
                                } else if (rawFileUrl.isNotBlank() && StremioOnlineResolver.isSafeExternalHttpUrl(rawFileUrl)) {
                                    runCatching { fetchVodContentSafe(rawFileUrl, "").body }.getOrDefault("")
                                } else {
                                    ""
                                }
                            if (contentToParse.isNotBlank()) {
                                val parsed = VodRepositoryParser.parse(contentToParse, baseUrl = rawFileUrl.ifBlank { rawUrl })
                                if (parsed.isValid) out += parsed.items
                            }
                        }
                        out
                    }
                }.getOrDefault(emptyList())
            return "GitHub Gist VOD" to items
        }

        // 3. GitHub Repository URL (https://github.com/owner/repo) -> discover .m3u/.m3u8 files automatically
        if (host == "github.com" && pathSegments.size == 2) {
            val owner = pathSegments[0]
            val repo = pathSegments[1].removeSuffix(".git")
            val items =
                runCatching {
                    val req =
                        Request.Builder()
                            .url("https://api.github.com/repos/$owner/$repo/contents")
                            .header("Accept", "application/vnd.github+json")
                            .header("User-Agent", "MinhaTV-Android/1.0")
                            .get()
                            .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList<ParsedVodItem>()
                        val arr = org.json.JSONArray(resp.body?.string().orEmpty())
                        val m3uUrls = mutableListOf<String>()
                        for (i in 0 until arr.length()) {
                            val entry = arr.optJSONObject(i) ?: continue
                            val name = entry.optString("name", "").lowercase()
                            val dlUrl = entry.optString("download_url", "").trim()
                            if (dlUrl.startsWith("https://") && (name.endsWith(".m3u") || name.endsWith(".m3u8"))) {
                                m3uUrls += dlUrl
                            }
                        }
                        // Prioritize VOD/movie/series playlists first, cap to 4 files for speed
                        val prioritized =
                            m3uUrls.sortedByDescending { u ->
                                val l = u.lowercase()
                                when {
                                    l.contains("filme") || l.contains("movie") || l.contains("vod") || l.contains("serie") -> 2
                                    else -> 1
                                }
                            }.take(4)
                        val out = mutableListOf<ParsedVodItem>()
                        prioritized.forEach { fileUrl ->
                            runCatching {
                                val fetched = fetchVodContentSafe(fileUrl, "")
                                if (!fetched.isDirectMediaStream) {
                                    val parsed = VodRepositoryParser.parse(fetched.body, baseUrl = fetched.finalUrl)
                                    if (parsed.isValid) out += parsed.items
                                }
                            }
                        }
                        out
                    }
                }.getOrDefault(emptyList())
            return "Repositório GitHub VOD" to items
        }

        return null
    }

    /**
     * Fetches text playlists/catalogs safely while NEVER downloading full movie files:
     * if the server responds with a video/audio stream or huge binary payload, closes the response
     * immediately and flags `isDirectMediaStream = true` so ExoPlayer streams it online on demand.
     */
    private suspend fun fetchVodContentSafe(url: String, customCookie: String): FetchedVodPayload {
        if (!StremioOnlineResolver.isSafeExternalHttpUrl(url)) {
            error("URL bloqueada por segurança (endereço local ou esquema inválido).")
        }
        val auth = TrackerAuthCredentials.decodeFromStorage(customCookie)
        val fetchClient =
            TrackerCatalogResolver.buildTrackerHttpClient(httpClient).newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        val builder =
            Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
                )
                .header("Accept", "application/rss+xml, application/atom+xml, application/json, text/html, */*")
                .get()
        if (auth.cookie.isNotBlank()) {
            builder.header("Cookie", auth.cookie)
        }
        if (auth.apiKeyOrPasskey.isNotBlank()) {
            builder.header("X-Api-Key", auth.apiKeyOrPasskey)
        }
        return fetchClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                error("Erro HTTP ${response.code} ao ler o link VOD.")
            }
            val finalUrl = response.request.url.toString()
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val contentLength = response.body?.contentLength() ?: -1L
            val isBinaryMedia =
                contentType.startsWith("video/") ||
                    contentType.startsWith("audio/") ||
                    contentType.contains("mp2t") ||
                    contentType.contains("matroska") ||
                    (contentType.contains("octet-stream") && contentLength > 2_000_000L)
            if (isBinaryMedia) {
                return@use FetchedVodPayload(body = "", finalUrl = finalUrl, isDirectMediaStream = true)
            }
            // Cap playlist text read to 10 MB to prevent OOM on giant files
            val source = response.body?.source() ?: return@use FetchedVodPayload("", finalUrl, false)
            val maxBytes = 10L * 1024L * 1024L
            val buffer = okio.Buffer()
            var totalRead = 0L
            while (totalRead < maxBytes) {
                val read = source.read(buffer, minOf(8192L, maxBytes - totalRead))
                if (read == -1L) break
                totalRead += read
            }
            FetchedVodPayload(body = buffer.readUtf8(), finalUrl = finalUrl, isDirectMediaStream = false)
        }
    }

    private suspend fun fetchVodContent(url: String, customCookie: String): Pair<String, String> {
        val safe = fetchVodContentSafe(url, customCookie)
        return safe.body to safe.finalUrl
    }

    /**
     * One-time clean wipe that removes all previously bundled/preloaded links, channels,
     * VODs, playlist entries, and curation servers so the user starts with a clean slate
     * containing only links they manually import and approve into their own playlists.
     */
    suspend fun purgeAllPreloadedLinksOnce(curationRepository: CurationRepository): Boolean =
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences("minhatv_catalog_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("manual_only_clean_wipe_v1", false)) {
                return@withContext false
            }
            dao.deleteAllCustomPlaylistEntries()
            dao.deleteAllChannels()
            dao.deleteAllSources()
            dao.deleteAllVodItems()
            dao.deleteAllVodSources()
            curationRepository.purgeAllServersAndContents()
            prefs.edit().putBoolean("manual_only_clean_wipe_v1", true).apply()
            true
        }

    suspend fun deleteChannel(channelId: Long) =
        withContext(Dispatchers.IO) {
            val all = dao.getAllChannelsSync()
            val target = all.firstOrNull { it.id == channelId } ?: return@withContext
            dao.deleteChannelsChunked(listOf(channelId))
            val source = dao.getSourceById(target.sourceId)
            if (source != null) {
                val remaining = dao.getChannelsBySource(source.id).size
                dao.updateSource(source.copy(channelCount = remaining))
            }
        }

    suspend fun deleteOfflineChannels(sourceId: Long? = null): Int =
        withContext(Dispatchers.IO) {
            val channels =
                if (sourceId != null) {
                    dao.getChannelsBySource(sourceId)
                } else {
                    dao.getAllChannelsSync()
                }
            val offlineIds =
                channels
                    .filter { it.status == ChannelStatus.OFFLINE || it.curationStatus == CurationStatus.NOT_WORKING }
                    .map { it.id }
            if (offlineIds.isEmpty()) return@withContext 0
            dao.deleteChannelsChunked(offlineIds)
            val affectedSourceIds =
                channels
                    .filter { it.id in offlineIds.toSet() }
                    .map { it.sourceId }
                    .distinct()
            affectedSourceIds.forEach { sid ->
                val src = dao.getSourceById(sid)
                if (src != null) {
                    val remaining = dao.getChannelsBySource(sid).size
                    dao.updateSource(src.copy(channelCount = remaining))
                }
            }
            offlineIds.size
        }
}
