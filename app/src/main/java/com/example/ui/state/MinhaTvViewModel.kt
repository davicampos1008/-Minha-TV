package com.example.ui.state

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.AppContainer
import com.example.MinhaTvApplication
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import com.example.data.repository.ImportSummary
import com.example.data.repository.TmdbItem
import com.example.data.repository.TvRepository
import com.example.data.repository.WatchProvidersResult
import com.example.domain.BatchTestProgress
import com.example.domain.LocalServerStatus
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.VodRepositoryParser
import com.example.player.MinhaTvPlayerEngine
import com.example.player.PlayerUiState
import com.example.ui.screens.CatalogSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    IMPORT("Importar"),
    CHANNELS("Canais"),
    VOD("VOD"),
    CATALOG("Catálogo"),
    PLAYLISTS("Listas"),
}

data class VodFilterState(
    val searchQuery: String = "",
    val mediaType: VodMediaType? = null,
    val onlyDirectStreams: Boolean = false,
    val selectedCategory: String? = null,
)

data class CatalogUiState(
    val isConfigured: Boolean = false,
    val section: CatalogSection = CatalogSection.TRENDING_MOVIES,
    val searchQuery: String = "",
    val items: List<TmdbItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val selectedItem: TmdbItem? = null,
    val watchProviders: WatchProvidersResult? = null,
    val isLoadingProviders: Boolean = false,
)

data class CurationCounts(
    val total: Int = 0,
    val pending: Int = 0,
    val added: Int = 0,
    val notWorking: Int = 0,
)

data class ChannelsFilterState(
    val searchQuery: String = "",
    val selectedSourceId: Long? = null,
    val selectedGroup: String? = null,
    val selectedStatus: ChannelStatus? = null,
    val selectedCuration: CurationStatus? = null,
    val onlyFavorites: Boolean = false,
    val hideDangerous: Boolean = false,
    val sortByScore: Boolean = false,
)

class MinhaTvViewModel(
    application: Application,
    private val container: AppContainer,
) : AndroidViewModel(application) {

    private val repository = container.repository
    private val tmdbRepository = container.tmdbRepository
    private val batchTester = container.batchTester
    private val localServer = container.localPlaylistServer

    val playerEngine =
        MinhaTvPlayerEngine(
            context = application,
            baseHttpClient = container.httpClient,
            onChannelAutoStatus = { channelId, status, reason ->
                viewModelScope.launch {
                    repository.markChannelStatus(channelId, status, reason)
                }
            },
        )

    private val _selectedTab = MutableStateFlow(AppTab.CHANNELS)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _filterState = MutableStateFlow(ChannelsFilterState())
    val filterState: StateFlow<ChannelsFilterState> = _filterState.asStateFlow()

    private val _activeChannelId = MutableStateFlow<Long?>(null)
    private val _isPlayerExpandedOnPhone = MutableStateFlow(false)
    val isPlayerExpandedOnPhone: StateFlow<Boolean> = _isPlayerExpandedOnPhone.asStateFlow()

    private val _isFullscreenPlayer = MutableStateFlow(false)
    val isFullscreenPlayer: StateFlow<Boolean> = _isFullscreenPlayer.asStateFlow()

    private val _targetCurationPlaylistId = MutableStateFlow<Long?>(null)
    val targetCurationPlaylistId: StateFlow<Long?> = _targetCurationPlaylistId.asStateFlow()

    private val _selectedCustomPlaylistId = MutableStateFlow<Long?>(null)
    val selectedCustomPlaylistId: StateFlow<Long?> = _selectedCustomPlaylistId.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _refreshingSourceId = MutableStateFlow<Long?>(null)
    val refreshingSourceId: StateFlow<Long?> = _refreshingSourceId.asStateFlow()

    private val _lastImportSummary = MutableStateFlow<ImportSummary?>(null)
    val lastImportSummary: StateFlow<ImportSummary?> = _lastImportSummary.asStateFlow()

    private val _catalogState =
        MutableStateFlow(CatalogUiState(isConfigured = tmdbRepository.isConfigured()))
    val catalogState: StateFlow<CatalogUiState> = _catalogState.asStateFlow()

    private val _vodFilterState = MutableStateFlow(VodFilterState())
    val vodFilterState: StateFlow<VodFilterState> = _vodFilterState.asStateFlow()

    private val _selectedVodIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedVodIds: StateFlow<Set<Long>> = _selectedVodIds.asStateFlow()

    private val _isImportingVod = MutableStateFlow(false)
    val isImportingVod: StateFlow<Boolean> = _isImportingVod.asStateFlow()

    private val _refreshingVodSourceId = MutableStateFlow<Long?>(null)
    val refreshingVodSourceId: StateFlow<Long?> = _refreshingVodSourceId.asStateFlow()

    private val _lastVodImportSummary = MutableStateFlow<TvRepository.VodImportSummary?>(null)
    val lastVodImportSummary: StateFlow<TvRepository.VodImportSummary?> = _lastVodImportSummary.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val vodSources: StateFlow<List<VodSourceEntity>> =
        repository.vodSources.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sources: StateFlow<List<PlaylistSourceEntity>> =
        repository.sources.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalChannelCount: StateFlow<Int> =
        repository.totalChannelCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val groups: StateFlow<List<String>> =
        combine(repository.allChannels, _filterState) { all, filter ->
            val scoped =
                if (filter.selectedSourceId == null) all
                else all.filter { it.sourceId == filter.selectedSourceId }
            scoped.map { it.groupTitle }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val curationCounts: StateFlow<CurationCounts> =
        combine(repository.allChannels, _filterState.map { it.selectedSourceId }) { all, sourceId ->
            val scoped = if (sourceId == null) all else all.filter { it.sourceId == sourceId }
            var pending = 0
            var added = 0
            var notWorking = 0
            scoped.forEach { ch ->
                when (ch.curationStatus) {
                    CurationStatus.PENDING -> pending++
                    CurationStatus.ADDED -> added++
                    CurationStatus.NOT_WORKING -> notWorking++
                }
            }
            CurationCounts(
                total = scoped.size,
                pending = pending,
                added = added,
                notWorking = notWorking,
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CurationCounts())

    val customPlaylists: StateFlow<List<CustomPlaylistEntity>> =
        repository.customPlaylists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlistCounts: StateFlow<Map<Long, Int>> =
        repository.playlistCounts
            .map { rows -> rows.associate { it.playlistId to it.count } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedPlaylistEntries: StateFlow<List<PlaylistEntryWithChannel>> =
        _selectedCustomPlaylistId
            .flatMapLatest { id ->
                if (id == null) flowOf(emptyList()) else repository.observePlaylistEntries(id)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(FlowPreview::class)
    private val debouncedQuery =
        _filterState.map { it.searchQuery }.debounce(150)

    val filteredChannels: StateFlow<List<ChannelEntity>> =
        combine(
            repository.allChannels,
            debouncedQuery,
            _filterState,
        ) { all, query, filter ->
            val q = query.trim().lowercase()
            val filtered =
                all.filter { ch ->
                    val matchesSource = filter.selectedSourceId == null || ch.sourceId == filter.selectedSourceId
                    val matchesGroup = filter.selectedGroup == null || ch.groupTitle == filter.selectedGroup
                    val matchesStatus = filter.selectedStatus == null || ch.status == filter.selectedStatus
                    val matchesCuration = filter.selectedCuration == null || ch.curationStatus == filter.selectedCuration
                    val matchesFav = !filter.onlyFavorites || ch.isFavorite
                    val matchesSafe = !filter.hideDangerous || ch.securityLevel != SecurityLevel.DANGEROUS
                    val matchesQuery =
                        q.isEmpty() ||
                            ch.name.contains(q, ignoreCase = true) ||
                            ch.groupTitle.contains(q, ignoreCase = true) ||
                            ch.tvgId.contains(q, ignoreCase = true)
                    matchesSource && matchesGroup && matchesStatus && matchesCuration && matchesFav && matchesSafe && matchesQuery
                }
            if (filter.sortByScore) {
                filtered.sortedWith(
                    compareByDescending<ChannelEntity> { it.status == ChannelStatus.ONLINE }
                        .thenByDescending { it.score }
                        .thenBy { it.latencyMs ?: Long.MAX_VALUE }
                        .thenBy { it.name.lowercase() }
                )
            } else {
                filtered
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeChannel: StateFlow<ChannelEntity?> =
        combine(repository.allChannels, _activeChannelId) { all, id ->
            if (id == null) null else all.firstOrNull { it.id == id }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allVodItems: StateFlow<List<VodItemEntity>> =
        combine(repository.vodItems, repository.allChannels) { storedVods, channels ->
            val fromChannels =
                channels
                    .asSequence()
                    .filter { VodRepositoryParser.isM3uChannelVod(it.name, it.groupTitle, it.url) }
                    .map { ch ->
                        val meta = VodRepositoryParser.extractMetadata(ch.name, ch.groupTitle, ch.url)
                        VodItemEntity(
                            id = -ch.id,
                            sourceId = -ch.sourceId,
                            title = meta.cleanTitle,
                            rawTitle = ch.name,
                            url = ch.url,
                            posterUrl = ch.logoUrl,
                            category = ch.groupTitle.ifBlank { meta.mediaType.label },
                            synopsis = "",
                            mediaType = meta.mediaType,
                            linkKind = VodRepositoryParser.classifyLinkKind(ch.url),
                            year = meta.year,
                            quality = meta.quality,
                            seasonEpisode = meta.seasonEpisode,
                            fileSize = "",
                            userAgent = ch.userAgent,
                            referrer = ch.referrer,
                            securityLevel = ch.securityLevel,
                            securitySummary = ch.securitySummary,
                            createdAt = ch.createdAt,
                        )
                    }
                    .toList()
            val existingUrls = storedVods.asSequence().map { it.url }.toHashSet()
            storedVods + fromChannels.filter { it.url !in existingUrls }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vodCategories: StateFlow<List<String>> =
        allVodItems
            .map { items ->
                items.mapNotNull { it.category.trim().takeIf { c -> c.isNotBlank() } }
                    .distinct()
                    .sorted()
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(FlowPreview::class)
    private val debouncedVodQuery =
        _vodFilterState.map { it.searchQuery }.debounce(150)

    val filteredVodItems: StateFlow<List<VodItemEntity>> =
        combine(allVodItems, debouncedVodQuery, _vodFilterState) { all, query, filter ->
            val q = query.trim().lowercase()
            all.filter { item ->
                val matchesType = filter.mediaType == null || item.mediaType == filter.mediaType
                val matchesDirect = !filter.onlyDirectStreams || item.linkKind == VodLinkKind.DIRECT_STREAM
                val matchesCat = filter.selectedCategory == null || item.category == filter.selectedCategory
                val matchesQuery =
                    q.isEmpty() ||
                        item.title.contains(q, ignoreCase = true) ||
                        item.rawTitle.contains(q, ignoreCase = true) ||
                        item.category.contains(q, ignoreCase = true) ||
                        item.quality.contains(q, ignoreCase = true) ||
                        item.year.contains(q, ignoreCase = true)
                matchesType && matchesDirect && matchesCat && matchesQuery
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playerUiState: StateFlow<PlayerUiState> = playerEngine.uiState
    val batchProgress: StateFlow<BatchTestProgress> = batchTester.progress
    val localServerStatus: StateFlow<LocalServerStatus> = localServer.status

    init {
        localServer.start(allowLan = false)
        viewModelScope.launch {
            val refreshed = repository.refreshDueAutoUpdateSources()
            if (refreshed > 0) {
                emitToast("$refreshed playlist(s) atualizada(s) automaticamente.")
            }
        }
        viewModelScope.launch {
            customPlaylists.collect { lists ->
                if (lists.isNotEmpty()) {
                    if (_targetCurationPlaylistId.value == null || lists.none { it.id == _targetCurationPlaylistId.value }) {
                        _targetCurationPlaylistId.value = lists.first().id
                    }
                    if (_selectedCustomPlaylistId.value == null || lists.none { it.id == _selectedCustomPlaylistId.value }) {
                        _selectedCustomPlaylistId.value = lists.first().id
                    }
                } else {
                    _targetCurationPlaylistId.value = null
                    _selectedCustomPlaylistId.value = null
                }
            }
        }
        viewModelScope.launch {
            totalChannelCount.collect { count ->
                if (count == 0 && _selectedTab.value == AppTab.CHANNELS) {
                    _selectedTab.value = AppTab.IMPORT
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun updateSearchQuery(query: String) {
        _filterState.update { it.copy(searchQuery = query) }
    }

    fun selectSourceFilter(sourceId: Long?) {
        _filterState.update { it.copy(selectedSourceId = sourceId, selectedGroup = null) }
    }

    fun openSourceForCuration(sourceId: Long) {
        _filterState.update { it.copy(selectedSourceId = sourceId, selectedGroup = null) }
        _selectedTab.value = AppTab.CHANNELS
    }

    fun selectGroupFilter(group: String?) {
        _filterState.update { it.copy(selectedGroup = group) }
    }

    fun selectStatusFilter(status: ChannelStatus?) {
        _filterState.update { it.copy(selectedStatus = status) }
    }

    fun selectCurationFilter(curation: CurationStatus?) {
        _filterState.update { it.copy(selectedCuration = curation) }
    }

    fun toggleFavoritesFilter() {
        _filterState.update { it.copy(onlyFavorites = !it.onlyFavorites) }
    }

    fun toggleHideDangerousFilter() {
        _filterState.update { it.copy(hideDangerous = !it.hideDangerous) }
    }

    fun toggleSortByScore() {
        _filterState.update { it.copy(sortByScore = !it.sortByScore) }
    }

    fun clearAllFilters() {
        _filterState.value = ChannelsFilterState()
    }

    fun setChannelCuration(channelId: Long, curation: CurationStatus) {
        viewModelScope.launch {
            repository.setChannelCurationStatus(channelId, curation)
            emitToast(
                when (curation) {
                    CurationStatus.ADDED -> "Catalogado como Adicionado"
                    CurationStatus.PENDING -> "Catalogado como Pendente"
                    CurationStatus.NOT_WORKING -> "Catalogado como Não funciona"
                }
            )
        }
    }

    fun playChannel(channel: ChannelEntity, expandOnPhone: Boolean = true) {
        _activeChannelId.value = channel.id
        if (expandOnPhone) {
            _isPlayerExpandedOnPhone.value = true
        }
        playerEngine.playChannel(channel)
    }

    fun playChannelById(channelId: Long, expandOnPhone: Boolean = true) {
        viewModelScope.launch {
            val ch = filteredChannels.value.firstOrNull { it.id == channelId }
                ?: repository.allChannels.let { null }
            if (ch != null) {
                playChannel(ch, expandOnPhone)
            }
        }
    }

    fun closePhonePlayer() {
        _isPlayerExpandedOnPhone.value = false
        _isFullscreenPlayer.value = false
        playerEngine.stop()
    }

    fun setFullscreenPlayer(fullscreen: Boolean) {
        _isFullscreenPlayer.value = fullscreen
    }

    fun selectTargetCurationPlaylist(playlistId: Long) {
        _targetCurationPlaylistId.value = playlistId
    }

    fun selectCustomPlaylist(playlistId: Long) {
        _selectedCustomPlaylistId.value = playlistId
    }

    fun confirmWorkingAndAdd() {
        val channel = activeChannel.value ?: return
        val nextCandidate = findNextChannelCandidate(channel.id)
        viewModelScope.launch {
            repository.markChannelStatus(channel.id, ChannelStatus.ONLINE, "Confirmado manualmente no player")
            var targetId = _targetCurationPlaylistId.value
            if (targetId == null) {
                targetId = repository.createCustomPlaylist("Canais Funcionando")
                _targetCurationPlaylistId.value = targetId
                _selectedCustomPlaylistId.value = targetId
            }
            val added = repository.addChannelToPlaylist(targetId, channel)
            val listName = customPlaylists.value.firstOrNull { it.id == targetId }?.name ?: "Minha Lista"
            emitToast(
                if (added) "\"${channel.name}\" adicionado em $listName"
                else "\"${channel.name}\" já está em $listName (Adicionado)"
            )
            if (nextCandidate != null) {
                playChannel(nextCandidate, expandOnPhone = _isPlayerExpandedOnPhone.value)
            } else {
                playNextChannel()
            }
        }
    }

    fun markNotWorkingAndNext() {
        val channel = activeChannel.value ?: return
        val nextCandidate = findNextChannelCandidate(channel.id)
        viewModelScope.launch {
            repository.setChannelCurationStatus(channel.id, CurationStatus.NOT_WORKING)
            emitToast("\"${channel.name}\" marcado como Não funciona")
            if (nextCandidate != null) {
                playChannel(nextCandidate, expandOnPhone = _isPlayerExpandedOnPhone.value)
            } else {
                playNextChannel()
            }
        }
    }

    fun skipCurrentChannel() {
        playNextChannel()
    }

    private fun findNextChannelCandidate(currentId: Long): ChannelEntity? {
        val list = filteredChannels.value
        if (list.size <= 1) return null
        val currentIndex = list.indexOfFirst { it.id == currentId }
        val nextIndex = if (currentIndex in 0 until list.lastIndex) currentIndex + 1 else 0
        val candidate = list[nextIndex]
        return if (candidate.id == currentId) null else candidate
    }

    fun playNextChannel() {
        val list = filteredChannels.value
        if (list.isEmpty()) return
        val currentId = _activeChannelId.value
        val currentIndex = list.indexOfFirst { it.id == currentId }
        val nextIndex = if (currentIndex in 0 until list.lastIndex) currentIndex + 1 else 0
        playChannel(list[nextIndex], expandOnPhone = _isPlayerExpandedOnPhone.value)
    }

    fun playPreviousChannel() {
        val list = filteredChannels.value
        if (list.isEmpty()) return
        val currentId = _activeChannelId.value
        val currentIndex = list.indexOfFirst { it.id == currentId }
        val prevIndex = if (currentIndex > 0) currentIndex - 1 else list.lastIndex
        playChannel(list[prevIndex], expandOnPhone = _isPlayerExpandedOnPhone.value)
    }

    fun toggleFavorite(channel: ChannelEntity) {
        viewModelScope.launch {
            val next = !channel.isFavorite
            repository.setFavorite(channel.id, next)
            emitToast(if (next) "Adicionado aos favoritos" else "Removido dos favoritos")
        }
    }

    fun importFromUrl(
        url: String,
        sourceName: String,
        autoUpdate: Boolean,
        updateIntervalHours: Int,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            val result =
                repository.importFromUrl(
                    rawUrl = url,
                    sourceName = sourceName,
                    autoUpdate = autoUpdate,
                    updateIntervalHours = updateIntervalHours,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                )
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    _selectedTab.value = AppTab.CHANNELS
                    emitToast("${summary.importedCount} canais importados!")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Erro ao importar URL.")
                }
        }
    }

    fun importFromFileUri(
        uri: Uri,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            val result =
                repository.importFromUri(
                    uri = uri,
                    sourceName = sourceName,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                )
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    _selectedTab.value = AppTab.CHANNELS
                    emitToast("${summary.importedCount} canais importados do arquivo!")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Erro ao ler arquivo M3U.")
                }
        }
    }

    fun importFromText(
        rawContent: String,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            val result =
                repository.importFromText(
                    rawContent = rawContent,
                    sourceName = sourceName,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                )
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    _selectedTab.value = AppTab.CHANNELS
                    emitToast("${summary.importedCount} canais importados!")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Playlist colada inválida.")
                }
        }
    }

    fun refreshSource(sourceId: Long) {
        viewModelScope.launch {
            _refreshingSourceId.value = sourceId
            val result = repository.refreshSource(sourceId)
            _refreshingSourceId.value = null
            result
                .onSuccess { summary ->
                    emitToast("${summary.sourceName}: ${summary.addedCount} novos, ${summary.updatedCount} atualizados.")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Falha ao atualizar playlist.")
                }
        }
    }

    fun toggleSourceAutoUpdate(source: PlaylistSourceEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleSourceAutoUpdate(source, enabled)
            emitToast(if (enabled) "Atualização automática ativada" else "Atualização automática desativada")
        }
    }

    fun deleteSource(sourceId: Long) {
        viewModelScope.launch {
            repository.deleteSource(sourceId)
            emitToast("Fonte removida")
        }
    }

    fun startBatchTest(concurrency: Int, timeoutSeconds: Int, onlyUnchecked: Boolean) {
        val list =
            filteredChannels.value.let { current ->
                if (onlyUnchecked) current.filter { it.status == ChannelStatus.UNCHECKED } else current
            }
        if (list.isEmpty()) {
            emitToast("Nenhum canal para testar com os filtros atuais.")
            return
        }
        batchTester.start(list, concurrency = concurrency, timeoutSeconds = timeoutSeconds)
    }

    fun toggleBatchPause() = batchTester.togglePause()

    fun cancelBatchTest() = batchTester.cancel()

    // Custom playlists actions
    fun createPlaylist(name: String, initialDivisions: List<String> = emptyList()) {
        viewModelScope.launch {
            val id = repository.createCustomPlaylist(name, initialDivisions)
            _selectedCustomPlaylistId.value = id
            _targetCurationPlaylistId.value = id
            emitToast(
                if (initialDivisions.isNotEmpty()) "Playlist criada com ${initialDivisions.size} divisão(ões)!"
                else "Playlist criada!"
            )
        }
    }

    fun addDivisionToPlaylist(playlistId: Long, divisionName: String) {
        viewModelScope.launch {
            val added = repository.addDivisionToPlaylist(playlistId, divisionName)
            emitToast(
                if (added) "Divisão \"$divisionName\" criada na playlist!"
                else "Divisão já existe ou está vazia."
            )
        }
    }

    fun removeDivisionFromPlaylist(playlistId: Long, divisionName: String) {
        viewModelScope.launch {
            repository.removeDivisionFromPlaylist(playlistId, divisionName)
            emitToast("Divisão \"$divisionName\" removida.")
        }
    }

    fun moveEntryToDivision(playlistId: Long, entryId: Long, divisionName: String) {
        viewModelScope.launch {
            repository.moveEntryToDivision(playlistId, entryId, divisionName)
            emitToast("Movido para divisão \"$divisionName\"")
        }
    }

    fun groupPlaylistByDivision(playlistId: Long) {
        viewModelScope.launch {
            repository.groupPlaylistEntriesByDivision(playlistId)
            emitToast("Lista organizada por divisões!")
        }
    }

    fun createPlaylistAndAddChannel(
        name: String,
        channel: ChannelEntity,
        targetDivision: String? = null,
    ) {
        viewModelScope.launch {
            val divList = targetDivision?.trim()?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
            val id = repository.createCustomPlaylist(name, divList)
            _selectedCustomPlaylistId.value = id
            _targetCurationPlaylistId.value = id
            repository.addChannelToPlaylist(id, channel, targetDivision)
            emitToast("\"${channel.name}\" adicionado à nova lista $name")
        }
    }

    fun createPlaylistFromFavorites(name: String) {
        viewModelScope.launch {
            repository.createPlaylistFromFavorites(name)
                .onSuccess { (id, count) ->
                    _selectedCustomPlaylistId.value = id
                    _targetCurationPlaylistId.value = id
                    _selectedTab.value = AppTab.PLAYLISTS
                    emitToast("Lista criada com $count favoritos!")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível criar lista com favoritos.")
                }
        }
    }

    fun createCleanPlaylistFromBest(name: String, minScore: Double) {
        viewModelScope.launch {
            repository.createCleanPlaylistFromBestChannels(name, minScore)
                .onSuccess { (id, count) ->
                    _selectedCustomPlaylistId.value = id
                    _targetCurationPlaylistId.value = id
                    _selectedTab.value = AppTab.PLAYLISTS
                    emitToast("Lista limpa criada com $count canais únicos e Online!")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível montar lista limpa.")
                }
        }
    }

    fun setPlaylistEpgUrl(playlistId: Long, epgUrl: String) {
        viewModelScope.launch {
            repository.setPlaylistEpgUrl(playlistId, epgUrl)
            emitToast(
                if (epgUrl.isBlank()) "Link EPG removido da lista."
                else "EPG (url-tvg) salvo para exportação .m3u!"
            )
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameCustomPlaylist(playlistId, newName)
            emitToast("Playlist renomeada")
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deleteCustomPlaylist(playlistId)
            emitToast("Playlist removida")
        }
    }

    fun addChannelToPlaylist(
        playlistId: Long,
        channel: ChannelEntity,
        targetDivision: String? = null,
    ) {
        viewModelScope.launch {
            val added = repository.addChannelToPlaylist(playlistId, channel, targetDivision)
            emitToast(if (added) "Canal adicionado à playlist!" else "Este canal já está nessa playlist.")
        }
    }

    fun removeEntryFromPlaylist(playlistId: Long, entryId: Long) {
        viewModelScope.launch {
            repository.removeEntryFromPlaylist(playlistId, entryId)
            emitToast("Canal removido da lista")
        }
    }

    fun updatePlaylistEntry(
        playlistId: Long,
        entryId: Long,
        name: String,
        group: String,
        logoUrl: String,
    ) {
        viewModelScope.launch {
            repository.updatePlaylistEntry(playlistId, entryId, name, group, logoUrl)
            emitToast("Canal atualizado")
        }
    }

    fun reorderPlaylistEntries(playlistId: Long, orderedEntryIds: List<Long>) {
        viewModelScope.launch {
            repository.reorderPlaylistEntries(playlistId, orderedEntryIds)
        }
    }

    fun removeDuplicates(playlistId: Long) {
        viewModelScope.launch {
            val removed = repository.removeDuplicatesFromPlaylist(playlistId)
            emitToast(
                if (removed > 0) "$removed canal(is) duplicado(s) removido(s)."
                else "Nenhum canal duplicado encontrado."
            )
        }
    }

    fun linkAutoSyncUri(playlistId: Long, uri: Uri) {
        viewModelScope.launch {
            repository.linkAutoSyncFile(playlistId, uri)
                .onSuccess { emitToast("Arquivo .m3u vinculado! Será atualizado automaticamente.") }
                .onFailure { emitToast(it.message ?: "Erro ao vincular arquivo.") }
        }
    }

    fun unlinkAutoSyncUri(playlistId: Long) {
        viewModelScope.launch {
            repository.unlinkAutoSyncFile(playlistId)
            emitToast("Sincronização automática do arquivo desativada.")
        }
    }

    fun exportPlaylistToUri(playlistId: Long, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.writePlaylistToUri(playlistId, uri) }
                .onSuccess { emitToast("Playlist exportada em .m3u!") }
                .onFailure { emitToast(it.message ?: "Erro ao exportar .m3u") }
        }
    }

    suspend fun getPlaylistM3uText(playlistId: Long): String = repository.buildPlaylistM3u(playlistId)

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val json = repository.exportBackupJson()
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use {
                    it.write(json)
                } ?: error("Não foi possível salvar o arquivo JSON.")
            }.onSuccess {
                emitToast("Backup JSON salvo com sucesso!")
            }.onFailure {
                emitToast(it.message ?: "Falha ao salvar backup.")
            }
        }
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw =
                    getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                        it.readText()
                    } ?: error("Não foi possível ler o arquivo JSON.")
                repository.restoreBackupJson(raw).getOrThrow()
            }.onSuccess { msg ->
                emitToast(msg)
            }.onFailure {
                emitToast(it.message ?: "Backup JSON inválido.")
            }
        }
    }

    fun toggleLocalServer(running: Boolean) {
        if (running) {
            localServer.start(localServer.status.value.allowLan)
        } else {
            localServer.stop()
        }
    }

    fun setLocalServerAllowLan(allowLan: Boolean) {
        localServer.setAllowLan(allowLan)
    }

    fun selectCatalogSection(section: CatalogSection) {
        _catalogState.update { it.copy(section = section, errorMessage = null) }
        if (section != CatalogSection.SEARCH && tmdbRepository.isConfigured()) {
            loadCatalogSection(section)
        }
    }

    fun updateCatalogSearchQuery(query: String) {
        _catalogState.update { it.copy(searchQuery = query) }
    }

    fun submitCatalogSearch() {
        val query = _catalogState.value.searchQuery.trim()
        if (query.isBlank() || !tmdbRepository.isConfigured()) return
        viewModelScope.launch {
            _catalogState.update { it.copy(isLoading = true, errorMessage = null) }
            tmdbRepository.searchMulti(query)
                .onSuccess { list ->
                    _catalogState.update { it.copy(items = list, isLoading = false) }
                }
                .onFailure { err ->
                    _catalogState.update { it.copy(isLoading = false, errorMessage = err.message) }
                }
        }
    }

    private fun loadCatalogSection(section: CatalogSection) {
        viewModelScope.launch {
            _catalogState.update { it.copy(isLoading = true, errorMessage = null) }
            val result =
                when (section) {
                    CatalogSection.TRENDING_MOVIES -> tmdbRepository.getTrendingMovies()
                    CatalogSection.POPULAR_TV -> tmdbRepository.getPopularSeries()
                    CatalogSection.SEARCH -> Result.success(_catalogState.value.items)
                }
            result
                .onSuccess { list ->
                    _catalogState.update { it.copy(items = list, isLoading = false) }
                }
                .onFailure { err ->
                    _catalogState.update { it.copy(isLoading = false, errorMessage = err.message) }
                }
        }
    }

    fun selectCatalogItem(item: TmdbItem) {
        _catalogState.update {
            it.copy(selectedItem = item, watchProviders = null, isLoadingProviders = true)
        }
        viewModelScope.launch {
            tmdbRepository.getWatchProvidersBrazil(item.id, item.mediaType)
                .onSuccess { providers ->
                    _catalogState.update {
                        it.copy(watchProviders = providers, isLoadingProviders = false)
                    }
                }
                .onFailure {
                    _catalogState.update { it.copy(isLoadingProviders = false) }
                }
        }
    }

    fun dismissCatalogItem() {
        _catalogState.update { it.copy(selectedItem = null, watchProviders = null, isLoadingProviders = false) }
    }

    fun searchTitleInMyChannels(title: String) {
        _filterState.update { it.copy(searchQuery = title) }
        _vodFilterState.update { it.copy(searchQuery = title) }
        _selectedTab.value = if (allVodItems.value.isNotEmpty()) AppTab.VOD else AppTab.CHANNELS
    }

    // VOD Browser & Selection Actions
    fun updateVodSearchQuery(query: String) {
        _vodFilterState.update { it.copy(searchQuery = query) }
    }

    fun selectVodMediaType(type: VodMediaType?) {
        _vodFilterState.update { it.copy(mediaType = type) }
    }

    fun toggleVodOnlyDirect() {
        _vodFilterState.update { it.copy(onlyDirectStreams = !it.onlyDirectStreams) }
    }

    fun selectVodCategory(category: String?) {
        _vodFilterState.update { it.copy(selectedCategory = category) }
    }

    fun clearVodFilters() {
        _vodFilterState.value = VodFilterState()
    }

    fun importVodFromUrl(
        url: String,
        sourceName: String,
        customCookie: String,
        autoUpdate: Boolean,
        skipDangerous: Boolean,
    ) {
        if (url.isBlank()) {
            emitToast("Cole a URL do repositório ou feed VOD.")
            return
        }
        viewModelScope.launch {
            _isImportingVod.value = true
            repository.importVodFromUrl(url, sourceName, customCookie, autoUpdate, skipDangerous)
                .onSuccess { summary ->
                    _lastVodImportSummary.value = summary
                    emitToast("${summary.importedCount} itens VOD lidos (${summary.detectedFormat}).")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível ler o link VOD.")
                }
            _isImportingVod.value = false
        }
    }

    fun importVodFromText(
        rawContent: String,
        sourceName: String,
        baseUrl: String,
        skipDangerous: Boolean,
    ) {
        if (rawContent.isBlank()) {
            emitToast("Cole o conteúdo HTML, RSS, JSON ou M3U primeiro.")
            return
        }
        viewModelScope.launch {
            _isImportingVod.value = true
            repository.importVodFromText(rawContent, sourceName, baseUrl, skipDangerous)
                .onSuccess { summary ->
                    _lastVodImportSummary.value = summary
                    emitToast("${summary.importedCount} itens VOD lidos (${summary.detectedFormat}).")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível analisar o conteúdo VOD.")
                }
            _isImportingVod.value = false
        }
    }

    fun refreshVodSource(sourceId: Long) {
        viewModelScope.launch {
            _refreshingVodSourceId.value = sourceId
            repository.refreshVodSource(sourceId)
                .onSuccess { count -> emitToast("Catálogo VOD atualizado: $count itens.") }
                .onFailure { err -> emitToast(err.message ?: "Falha ao atualizar catálogo VOD.") }
            _refreshingVodSourceId.value = null
        }
    }

    fun deleteVodSource(sourceId: Long) {
        viewModelScope.launch {
            repository.deleteVodSource(sourceId)
            emitToast("Fonte VOD removida.")
        }
    }

    fun toggleVodSelection(vodId: Long) {
        _selectedVodIds.update { set ->
            if (vodId in set) set - vodId else set + vodId
        }
    }

    fun selectAllVisibleVods() {
        val visibleIds = filteredVodItems.value.map { it.id }.toSet()
        _selectedVodIds.value = visibleIds
    }

    fun clearVodSelection() {
        _selectedVodIds.value = emptySet()
    }

    fun playVodItem(vod: VodItemEntity, expandOnPhone: Boolean = true) {
        viewModelScope.launch {
            val ch = repository.ensureChannelForVod(vod)
            playChannel(ch, expandOnPhone = expandOnPhone)
        }
    }

    fun addSingleVodToPlaylist(
        playlistId: Long,
        vod: VodItemEntity,
        targetDivision: String? = null,
    ) {
        viewModelScope.launch {
            val count = repository.addVodItemsToPlaylist(playlistId, listOf(vod), targetDivision)
            emitToast(if (count > 0) "${vod.title} adicionado à playlist!" else "Item já estava na playlist.")
        }
    }

    fun createPlaylistAndAddSingleVod(
        playlistName: String,
        vod: VodItemEntity,
        targetDivision: String? = null,
    ) {
        viewModelScope.launch {
            val divList = targetDivision?.trim()?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
            val playlistId = repository.createCustomPlaylist(playlistName, divList)
            val added = repository.addVodItemsToPlaylist(playlistId, listOf(vod), targetDivision)
            _selectedCustomPlaylistId.value = playlistId
            _targetCurationPlaylistId.value = playlistId
            emitToast(
                if (added > 0) "\"${vod.title}\" adicionado à nova lista $playlistName"
                else "Lista $playlistName criada."
            )
        }
    }

    fun addSelectedVodsToPlaylist(
        playlistId: Long,
        targetDivision: String? = null,
    ) {
        val ids = _selectedVodIds.value
        if (ids.isEmpty()) return
        val selected = allVodItems.value.filter { it.id in ids }
        viewModelScope.launch {
            val added = repository.addVodItemsToPlaylist(playlistId, selected, targetDivision)
            _selectedVodIds.value = emptySet()
            emitToast("$added item(ns) VOD adicionado(s) à playlist!")
        }
    }

    fun createPlaylistAndAddSelectedVods(
        playlistName: String,
        targetDivision: String? = null,
    ) {
        val ids = _selectedVodIds.value
        val selected = allVodItems.value.filter { it.id in ids }
        if (selected.isEmpty()) return
        viewModelScope.launch {
            val divList = targetDivision?.trim()?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
            val playlistId = repository.createCustomPlaylist(playlistName, divList)
            val added = repository.addVodItemsToPlaylist(playlistId, selected, targetDivision)
            _selectedCustomPlaylistId.value = playlistId
            _selectedVodIds.value = emptySet()
            emitToast("Lista criada com $added item(ns) VOD!")
        }
    }

    fun exportSelectedVodsM3uToUri(uri: Uri) {
        val ids = _selectedVodIds.value
        val selected = allVodItems.value.filter { it.id in ids }
        if (selected.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val text = repository.serializeVodItemsToM3u(selected)
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use {
                    it.write(text)
                } ?: error("Não foi possível salvar o arquivo .m3u.")
            }.onSuccess {
                emitToast("${selected.size} links VOD exportados em .m3u!")
            }.onFailure { err ->
                emitToast(err.message ?: "Erro ao exportar VODs.")
            }
        }
    }

    fun emitToast(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    override fun onCleared() {
        playerEngine.release()
        super.onCleared()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app =
                    this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as MinhaTvApplication
                MinhaTvViewModel(app, app.container)
            }
        }
    }
}
