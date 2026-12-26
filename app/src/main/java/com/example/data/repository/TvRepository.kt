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
import com.example.data.model.ExportChannel
import com.example.data.model.SecurityLevel
import com.example.data.model.SecurityReport
import com.example.domain.BackupManager
import com.example.domain.LinkSecurityAnalyzer
import com.example.domain.M3uParser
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
    val playlistCounts: Flow<List<PlaylistCountRow>> = dao.observePlaylistCounts()

    fun observePlaylistEntries(playlistId: Long): Flow<List<PlaylistEntryWithChannel>> =
        dao.observePlaylistEntries(playlistId)

    suspend fun importFromUrl(
        rawUrl: String,
        sourceName: String,
        autoUpdate: Boolean,
        updateIntervalHours: Int,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
    ): Result<ImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = rawUrl.trim()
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
                        url.substringBefore('?').substringAfterLast('/').ifBlank { "Playlist Web" }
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
                )
            }
        }

    suspend fun importFromUri(
        uri: Uri,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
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
                )
            }
        }

    suspend fun importFromText(
        rawContent: String,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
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
                )
            }
        }

    private suspend fun fetchPlaylistContent(url: String): Pair<String, SecurityReport> {
        val fetchClient =
            httpClient.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        val request =
            Request.Builder()
                .url(url)
                .header("User-Agent", "MinhaTV/1.0 (Android)")
                .get()
                .build()

        return fetchClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("Erro HTTP ${response.code} ao baixar a playlist.")
            }
            val contentType = response.header("Content-Type")
            val finalUrl = response.request.url.toString()
            val bodyText = response.body?.string().orEmpty()
            val responseSecurity =
                LinkSecurityAnalyzer.analyzeHttpResponse(
                    originalUrl = url,
                    finalUrl = finalUrl,
                    contentType = contentType,
                    bodyPreview = bodyText.take(1024),
                    expectPlaylist = true,
                )
            bodyText to responseSecurity
        }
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
        val warningCount = safeChannels.count { it.securityReport.level == SecurityLevel.WARNING }

        if (safeChannels.isEmpty()) {
            error("Todos os links desta playlist foram bloqueados pela verificação de segurança.")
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
                    channelCount = safeChannels.size,
                )
            )

        val entities =
            safeChannels.map { ch ->
                ChannelEntity(
                    sourceId = sourceId,
                    name = ch.name,
                    url = ch.url,
                    logoUrl = ch.logoUrl,
                    groupTitle = ch.groupTitle,
                    tvgId = ch.tvgId,
                    userAgent = ch.userAgent,
                    referrer = ch.referrer,
                    rawExtinf = ch.rawExtinf,
                    securityLevel = ch.securityReport.level,
                    securitySummary = ch.securityReport.summary,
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

                val validParsed = parsed.channels.filter { it.securityReport.level != SecurityLevel.DANGEROUS }
                val existing = dao.getChannelsBySource(sourceId)
                val existingByUrl = existing.associateBy { it.url }

                val now = System.currentTimeMillis()
                var updated = 0
                var added = 0
                val toUpsert = mutableListOf<ChannelEntity>()

                validParsed.forEach { parsedCh ->
                    val old = existingByUrl[parsedCh.url]
                    if (old != null) {
                        updated++
                        toUpsert +=
                            old.copy(
                                name = parsedCh.name,
                                logoUrl = parsedCh.logoUrl,
                                groupTitle = parsedCh.groupTitle,
                                tvgId = parsedCh.tvgId,
                                userAgent = parsedCh.userAgent,
                                referrer = parsedCh.referrer,
                                rawExtinf = parsedCh.rawExtinf,
                                securityLevel = parsedCh.securityReport.level,
                                securitySummary = parsedCh.securityReport.summary,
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
                                groupTitle = parsedCh.groupTitle,
                                tvgId = parsedCh.tvgId,
                                userAgent = parsedCh.userAgent,
                                referrer = parsedCh.referrer,
                                rawExtinf = parsedCh.rawExtinf,
                                securityLevel = parsedCh.securityReport.level,
                                securitySummary = parsedCh.securityReport.summary,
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
        status: com.example.data.model.ChannelStatus,
        reason: String,
    ) = withContext(Dispatchers.IO) {
        val current = dao.getAllChannelsSync().firstOrNull { it.id == channelId } ?: return@withContext
        dao.updateChannelCheckResult(
            channelId = channelId,
            status = status,
            reason = reason,
            latencyMs = current.latencyMs,
            securityLevel = current.securityLevel,
            securitySummary = current.securitySummary,
        )
    }

    // Custom Playlists
    suspend fun createCustomPlaylist(name: String): Long =
        withContext(Dispatchers.IO) {
            val cleanName = name.trim().ifBlank { "Minha Playlist" }
            val now = System.currentTimeMillis()
            dao.insertCustomPlaylist(
                CustomPlaylistEntity(
                    name = cleanName,
                    createdAt = now,
                    updatedAt = now,
                )
            )
        }

    suspend fun createPlaylistFromFavorites(name: String): Result<Pair<Long, Int>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val favorites = dao.getFavoriteChannels()
                if (favorites.isEmpty()) {
                    error("Você ainda não favoritou nenhum canal. Toque na estrela dos canais que gostou primeiro.")
                }
                val playlistId = createCustomPlaylist(name.ifBlank { "Meus Favoritos" })
                val entries =
                    favorites.mapIndexed { idx, ch ->
                        CustomPlaylistEntryEntity(
                            playlistId = playlistId,
                            channelId = ch.id,
                            customName = ch.name,
                            customGroup = ch.groupTitle,
                            customLogoUrl = ch.logoUrl,
                            sortOrder = idx,
                        )
                    }
                dao.insertPlaylistEntries(entries)
                playlistId to entries.size
            }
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

    suspend fun addChannelToPlaylist(playlistId: Long, channel: ChannelEntity): Boolean =
        withContext(Dispatchers.IO) {
            val alreadyExists = dao.countChannelInPlaylist(playlistId, channel.id) > 0
            if (alreadyExists) return@withContext false
            val nextOrder = dao.getMaxSortOrder(playlistId) + 1
            dao.insertPlaylistEntry(
                CustomPlaylistEntryEntity(
                    playlistId = playlistId,
                    channelId = channel.id,
                    customName = channel.name,
                    customGroup = channel.groupTitle,
                    customLogoUrl = channel.logoUrl,
                    sortOrder = nextOrder,
                )
            )
            touchPlaylistAndSync(playlistId)
            true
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
            val seenUrls = HashSet<String>()
            var removed = 0
            entries.forEach { item ->
                val key = item.url.trim().lowercase()
                if (!seenUrls.add(key)) {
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
            val entries = dao.getPlaylistEntriesSync(playlistId)
            val exportList =
                entries.map {
                    ExportChannel(
                        name = it.customName,
                        url = it.url,
                        logoUrl = it.customLogoUrl,
                        groupTitle = it.customGroup,
                        tvgId = it.tvgId,
                        userAgent = it.userAgent,
                        referrer = it.referrer,
                    )
                }
            M3uParser.serializePlaylist(exportList)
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
                )
            BackupManager.toJson(payload)
        }

    suspend fun restoreBackupJson(rawJson: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = BackupManager.fromJson(rawJson).getOrThrow()

                dao.deleteAllChannels()
                dao.deleteAllSources()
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

                "Backup restaurado: ${payload.channels.size} canais e ${payload.customPlaylists.size} listas."
            }
        }
}
