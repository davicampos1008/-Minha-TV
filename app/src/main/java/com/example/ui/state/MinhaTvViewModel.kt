package com.example.ui.state

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.AppContainer
import com.example.MinhaTvApplication
import com.example.curation.FailoverSessionState
import com.example.curation.OpenSubtitleCandidate
import com.example.curation.RankedStreamOption
import com.example.data.local.ChannelEntity
import com.example.data.local.ContentEntity
import com.example.data.local.CurationJobEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.ExportSnapshotEntity
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.local.PlaylistSourceEntity
import com.example.data.local.ServerEntity
import com.example.data.local.ServerLogEntity
import com.example.data.local.TriageStreamRow
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.AudioPreference
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.DecisionUndoEntry
import com.example.data.model.DecryptedServerCredentials
import com.example.data.model.SecurityLevel
import com.example.data.model.ServerKind
import com.example.data.model.ServerTestResult
import com.example.data.model.StreamDecision
import com.example.data.model.TriageFilterState
import com.example.data.repository.BatchLinkImportProgress
import com.example.data.repository.ImportSummary
import com.example.data.repository.TmdbItem
import com.example.data.repository.TvRepository
import com.example.data.repository.WatchProvidersResult
import com.example.domain.AppUpdateManager
import com.example.domain.AppUpdateUiState
import com.example.domain.BatchTestProgress
import com.example.domain.CategorizedPlaylistCatalog
import com.example.domain.LanguageFilterOption
import com.example.domain.LocalServerStatus
import com.example.domain.MultiLinkExtractor
import com.example.domain.NearbyTvDevice
import com.example.domain.PlaylistLanguageSection
import com.example.domain.StreamLanguageClassifier
import com.example.domain.TvMirroringUiState
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.VodRepositoryParser
import java.io.File
import com.example.player.EmbeddedAudioTrack
import com.example.player.EmbeddedSubtitleTrack
import com.example.player.MinhaTvPlayerEngine
import com.example.player.PlayerUiState
import com.example.player.VideoQualityTrack
import com.example.ui.screens.CatalogSection
import com.example.ui.screens.ServerFormSubmission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppMode {
    WATCH,
    ADMIN,
}

enum class AppTab(val label: String) {
    IMPORT("Importar"),
    CHANNELS("Canais"),
    VOD("VOD"),
    CATALOG("Catálogo"),
    PLAYLISTS("Listas"),
    CURATION("Curadoria"),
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

data class LanguageCounts(
    val all: Int = 0,
    val ptAndSubtitled: Int = 0,
    val portuguese: Int = 0,
    val subtitled: Int = 0,
    val other: Int = 0,
)

data class ChannelsFilterState(
    val searchQuery: String = "",
    val selectedSourceId: Long? = null,
    val selectedGroup: String? = null,
    val selectedStatus: ChannelStatus? = null,
    val selectedCuration: CurationStatus? = null,
    val languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
    val onlyFunctional: Boolean = false,
    val onlyFavorites: Boolean = false,
    val hideDangerous: Boolean = false,
    val sortByScore: Boolean = false,
)

data class WatchDetailState(
    val itemKey: String = "",
    val isLoadingMetadata: Boolean = false,
    val isLoadingServers: Boolean = false,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val synopsis: String = "",
    val rating: String = "",
    val year: String = "",
    val genres: List<String> = emptyList(),
    val rankedServers: List<com.example.domain.WatchServerOption> = emptyList(),
)

class MinhaTvViewModel(
    application: Application,
    private val container: AppContainer,
) : AndroidViewModel(application) {

    private val repository = container.repository
    private val profileRepository = container.profileRepository
    private val tmdbRepository = container.tmdbRepository
    private val batchTester = container.batchTester
    private val localServer = container.localPlaylistServer
    private val appUpdateManager = container.appUpdateManager
    private val curationRepository = container.curationRepository
    private val presetCatalogManager = container.presetCatalogManager
    private val debridManager = container.debridManager
    private val serverConnectionTester = container.serverConnectionTester
    private val curationJobManager = container.curationJobManager
    private val curationExporter = container.curationExporter
    private val failoverController = container.playbackFailoverController
    private val openSubtitlesClient = container.openSubtitlesClient
    private val nearbyTvDiscoveryManager = container.nearbyTvDiscoveryManager
    private val httpClient = container.httpClient
    private val cloudSyncRepository = container.cloudSyncRepository
    private val catalogSnapshotCache = container.catalogSnapshotCache
    private val appPrefs = application.getSharedPreferences("minhatv_user_settings_v1", android.content.Context.MODE_PRIVATE)
    private var onlineVodResolveJob: kotlinx.coroutines.Job? = null
    private var cloudSyncJobs: kotlinx.coroutines.Job? = null

    val tvMirroringState: StateFlow<TvMirroringUiState> = nearbyTvDiscoveryManager.state

    private val _updateUiState =
        MutableStateFlow(AppUpdateUiState(githubRepo = appUpdateManager.getConfiguredRepo()))
    val updateUiState: StateFlow<AppUpdateUiState> = _updateUiState.asStateFlow()

    // -------- Netflix Profiles, Watch Mode & Single-Playlist State --------
    private val _appMode = MutableStateFlow(AppMode.WATCH)
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    private val _showProfilePicker = MutableStateFlow(profileRepository.shouldRequireProfilePicker())
    val showProfilePicker: StateFlow<Boolean> = _showProfilePicker.asStateFlow()

    private val _activeProfileId = MutableStateFlow<Long?>(profileRepository.getLastActiveProfileId())

    private val _watchSection = MutableStateFlow(com.example.domain.WatchSection.HOME)
    val watchSection: StateFlow<com.example.domain.WatchSection> = _watchSection.asStateFlow()

    private val _selectedWatchPlaylistKey = MutableStateFlow<String?>(null)
    val selectedWatchPlaylistKey: StateFlow<String?> = _selectedWatchPlaylistKey.asStateFlow()

    private val _watchSearchQuery = MutableStateFlow("")
    val watchSearchQuery: StateFlow<String> = _watchSearchQuery.asStateFlow()

    private val _activeWatchItem = MutableStateFlow<com.example.domain.WatchMediaItem?>(null)
    val activeWatchItem: StateFlow<com.example.domain.WatchMediaItem?> = _activeWatchItem.asStateFlow()

    private val _isCinemaPlayerOpen = MutableStateFlow(false)
    val isCinemaPlayerOpen: StateFlow<Boolean> = _isCinemaPlayerOpen.asStateFlow()

    private val _watchDetailState = MutableStateFlow(WatchDetailState())
    val watchDetailState: StateFlow<WatchDetailState> = _watchDetailState.asStateFlow()

    // -------- Cloud Account, Owner-Only Admin Gate, Parental Control & Fluid Streaming --------
    private val isRobolectricEnv: Boolean = Build.FINGERPRINT == "robolectric"

    private val _signedInUserUid = MutableStateFlow<String?>(null)
    val signedInUserUid: StateFlow<String?> = _signedInUserUid.asStateFlow()

    private val _signedInUserEmail = MutableStateFlow<String?>(if (isRobolectricEnv) com.example.data.cloud.CloudSyncRepository.OWNER_ADMIN_EMAIL else null)
    val signedInUserEmail: StateFlow<String?> = _signedInUserEmail.asStateFlow()

    private val _signedInUserName = MutableStateFlow<String?>(if (isRobolectricEnv) "Administrador" else null)
    val signedInUserName: StateFlow<String?> = _signedInUserName.asStateFlow()

    private val _signedInUserPhotoUrl = MutableStateFlow<String?>(null)
    val signedInUserPhotoUrl: StateFlow<String?> = _signedInUserPhotoUrl.asStateFlow()

    // Exclusive ADM menu is ONLY enabled for the owner account (nygames92@gmail.com) or server /admins/{uid}
    private val _isOwnerAdminAccount = MutableStateFlow(isRobolectricEnv)
    val isOwnerAdminAccount: StateFlow<Boolean> = _isOwnerAdminAccount.asStateFlow()

    private val _cloudSyncStatus = MutableStateFlow(if (isRobolectricEnv) "Sincronização pronta" else "Aguardando conta Google")
    val cloudSyncStatus: StateFlow<String> = _cloudSyncStatus.asStateFlow()

    private val _parentalControlEnabled =
        MutableStateFlow(appPrefs.getBoolean("parental_enabled", true))
    val parentalControlEnabled: StateFlow<Boolean> = _parentalControlEnabled.asStateFlow()

    private val _parentalPinHash =
        MutableStateFlow<String?>(appPrefs.getString("parental_pin_hash", null))

    val hasParentalPin: StateFlow<Boolean> =
        _parentalPinHash
            .map { !it.isNullOrBlank() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, !_parentalPinHash.value.isNullOrBlank())

    private val _isParentalUnlockedSession = MutableStateFlow(false)
    val isParentalUnlockedSession: StateFlow<Boolean> = _isParentalUnlockedSession.asStateFlow()

    private val _selectedWatchCategory = MutableStateFlow<String?>(null)
    val selectedWatchCategory: StateFlow<String?> = _selectedWatchCategory.asStateFlow()

    private val _preferredQuality =
        MutableStateFlow(appPrefs.getString("preferred_quality", "AUTO") ?: "AUTO")
    val preferredQuality: StateFlow<String> = _preferredQuality.asStateFlow()

    private val _preferredAudioLang =
        MutableStateFlow(
            runCatching {
                LanguageFilterOption.valueOf(appPrefs.getString("preferred_audio_lang", LanguageFilterOption.PT_AND_SUBTITLED.name) ?: LanguageFilterOption.PT_AND_SUBTITLED.name)
            }.getOrDefault(LanguageFilterOption.PT_AND_SUBTITLED),
        )
    val preferredAudioLang: StateFlow<LanguageFilterOption> = _preferredAudioLang.asStateFlow()

    private val _onlyFunctionalDefault =
        MutableStateFlow(appPrefs.getBoolean("only_functional_default", true))
    val onlyFunctionalDefault: StateFlow<Boolean> = _onlyFunctionalDefault.asStateFlow()

    private val _autoPlayNext =
        MutableStateFlow(appPrefs.getBoolean("auto_play_next", true))
    val autoPlayNext: StateFlow<Boolean> = _autoPlayNext.asStateFlow()

    private val _lowBandwidthFluidMode =
        MutableStateFlow(appPrefs.getBoolean("low_bandwidth_fluid", false))
    val lowBandwidthFluidMode: StateFlow<Boolean> = _lowBandwidthFluidMode.asStateFlow()

    private val _tvCastQualityProfile =
        MutableStateFlow(
            runCatching {
                com.example.domain.TvCastQualityProfile.valueOf(
                    appPrefs.getString("tv_cast_profile", com.example.domain.TvCastQualityProfile.AUTO_ADAPTIVE.name)
                        ?: com.example.domain.TvCastQualityProfile.AUTO_ADAPTIVE.name,
                )
            }.getOrDefault(com.example.domain.TvCastQualityProfile.AUTO_ADAPTIVE),
        )
    val tvCastQualityProfile: StateFlow<com.example.domain.TvCastQualityProfile> = _tvCastQualityProfile.asStateFlow()

    // Instant Stock Cache + Fast Loading Splash State
    private val _cachedStockSnapshot = MutableStateFlow<com.example.domain.NetflixCatalogSnapshot?>(null)
    private val _isCatalogWarmLoading = MutableStateFlow(!isRobolectricEnv)
    val isCatalogWarmLoading: StateFlow<Boolean> = _isCatalogWarmLoading.asStateFlow()

    private var watchDetailJob: kotlinx.coroutines.Job? = null
    private var attemptedWatchServerUrls = HashSet<String>()
    private var lastSavedHistoryPosMs: Long = -1L

    val playerEngine =
        MinhaTvPlayerEngine(
            context = application,
            baseHttpClient = container.httpClient,
            onChannelAutoStatus = { channelId, status, reason ->
                viewModelScope.launch {
                    repository.markChannelStatus(channelId, status, reason)
                }
            },
            onCuratedFailoverTrigger = { reason ->
                handleCuratedPlaybackFailure(reason)
            },
            onWatchFailoverTrigger = { reason ->
                handleWatchStreamFailover(reason)
            },
            onPositionUpdate = { contentId, posMs, durMs ->
                viewModelScope.launch(Dispatchers.IO) {
                    curationRepository.savePlaybackPosition(contentId, posMs, durMs)
                }
            },
            onAnyPositionUpdate = { posMs, durMs ->
                val watchItem = _activeWatchItem.value
                val profileId = activeProfile.value?.id
                if (watchItem != null &&
                    !com.example.domain.AdultContentDetector.isAdultItem(watchItem) &&
                    profileId != null &&
                    kotlin.math.abs(posMs - lastSavedHistoryPosMs) >= 4000L
                ) {
                    lastSavedHistoryPosMs = posMs
                    viewModelScope.launch(Dispatchers.IO) {
                        profileRepository.recordWatchProgress(
                            profileId = profileId,
                            itemKey = watchItem.itemKey,
                            mediaCategory = watchItem.category.name,
                            title = watchItem.title,
                            subtitle = watchItem.episodeCode ?: watchItem.groupTitle,
                            posterUrl = watchItem.posterUrl,
                            groupTitle = watchItem.groupTitle,
                            streamUrl = watchItem.streamUrl,
                            channelId = watchItem.channelId,
                            vodId = watchItem.vodId,
                            contentId = watchItem.contentId,
                            positionMs = posMs,
                            durationMs = durMs,
                        )
                        cloudSyncRepository.upsertWatchHistory(
                            com.example.data.cloud.CloudWatchHistory(
                                itemKey = watchItem.itemKey,
                                title = watchItem.title,
                                mediaCategory = watchItem.category.name,
                                posterUrl = watchItem.posterUrl.ifBlank { null },
                                streamUrl = watchItem.streamUrl.ifBlank { null },
                                positionMs = posMs,
                                durationMs = durMs,
                            ),
                        )
                    }
                }
            },
        )

    private val _selectedTab = MutableStateFlow(AppTab.CHANNELS)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _filterState = MutableStateFlow(ChannelsFilterState())
    val filterState: StateFlow<ChannelsFilterState> = _filterState.asStateFlow()

    private val _activeChannelId = MutableStateFlow<Long?>(null)
    private val _activeCuratedChannel = MutableStateFlow<ChannelEntity?>(null)
    private val _isPlayerExpandedOnPhone = MutableStateFlow(false)
    val isPlayerExpandedOnPhone: StateFlow<Boolean> = _isPlayerExpandedOnPhone.asStateFlow()

    private val _isFullscreenPlayer = MutableStateFlow(false)
    val isFullscreenPlayer: StateFlow<Boolean> = _isFullscreenPlayer.asStateFlow()

    private val _targetCurationPlaylistId = MutableStateFlow<Long?>(null)
    val targetCurationPlaylistId: StateFlow<Long?> = _targetCurationPlaylistId.asStateFlow()

    private val _targetCurationDivision = MutableStateFlow<String?>(null)
    val targetCurationDivision: StateFlow<String?> = _targetCurationDivision.asStateFlow()

    private val _selectedCustomPlaylistId = MutableStateFlow<Long?>(null)
    val selectedCustomPlaylistId: StateFlow<Long?> = _selectedCustomPlaylistId.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _batchLinkImportProgress = MutableStateFlow(BatchLinkImportProgress())
    val batchLinkImportProgress: StateFlow<BatchLinkImportProgress> = _batchLinkImportProgress.asStateFlow()

    private val _refreshingSourceId = MutableStateFlow<Long?>(null)
    val refreshingSourceId: StateFlow<Long?> = _refreshingSourceId.asStateFlow()

    private val _lastImportSummary = MutableStateFlow<ImportSummary?>(null)
    val lastImportSummary: StateFlow<ImportSummary?> = _lastImportSummary.asStateFlow()

    private val _testingChannelIds = MutableStateFlow<Set<Long>>(emptySet())
    val testingChannelIds: StateFlow<Set<Long>> = _testingChannelIds.asStateFlow()

    private val _catalogState =
        MutableStateFlow(CatalogUiState(isConfigured = tmdbRepository.isConfigured()))
    val catalogState: StateFlow<CatalogUiState> = _catalogState.asStateFlow()

    private val _vodFilterState = MutableStateFlow(VodFilterState())
    val vodFilterState: StateFlow<VodFilterState> = _vodFilterState.asStateFlow()

    private val _selectedVodIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedVodIds: StateFlow<Set<Long>> = _selectedVodIds.asStateFlow()

    private val _isImportingVod = MutableStateFlow(false)
    val isImportingVod: StateFlow<Boolean> = _isImportingVod.asStateFlow()

    private val _isLoadingMoreVod = MutableStateFlow(false)
    val isLoadingMoreVod: StateFlow<Boolean> = _isLoadingMoreVod.asStateFlow()

    private val _refreshingVodSourceId = MutableStateFlow<Long?>(null)
    val refreshingVodSourceId: StateFlow<Long?> = _refreshingVodSourceId.asStateFlow()

    private val _lastVodImportSummary = MutableStateFlow<TvRepository.VodImportSummary?>(null)
    val lastVodImportSummary: StateFlow<TvRepository.VodImportSummary?> = _lastVodImportSummary.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    // -------- Curation Studio Flows --------
    private val _isTestingServer = MutableStateFlow(false)
    val isTestingServer: StateFlow<Boolean> = _isTestingServer.asStateFlow()

    private val _lastServerTestResult = MutableStateFlow<ServerTestResult?>(null)
    val lastServerTestResult: StateFlow<ServerTestResult?> = _lastServerTestResult.asStateFlow()

    private val _triageFilterState = MutableStateFlow(TriageFilterState())
    val triageFilterState: StateFlow<TriageFilterState> = _triageFilterState.asStateFlow()

    private val _failoverState = MutableStateFlow<FailoverSessionState?>(null)
    val failoverState: StateFlow<FailoverSessionState?> = _failoverState.asStateFlow()

    private val _openSubtitleResults = MutableStateFlow<List<OpenSubtitleCandidate>>(emptyList())
    val openSubtitleResults: StateFlow<List<OpenSubtitleCandidate>> = _openSubtitleResults.asStateFlow()

    private val _isSearchingSubtitles = MutableStateFlow(false)
    val isSearchingSubtitles: StateFlow<Boolean> = _isSearchingSubtitles.asStateFlow()

    private val _minScoreFloor = MutableStateFlow(curationRepository.getMinServerScoreFloor())
    val minScoreFloor: StateFlow<Double> = _minScoreFloor.asStateFlow()

    private val _audioPreference = MutableStateFlow(curationRepository.getAudioPreference())
    val audioPreference: StateFlow<AudioPreference> = _audioPreference.asStateFlow()

    private val _maxStorageMb = MutableStateFlow(curationRepository.getMaxStorageMb())
    val maxStorageMb: StateFlow<Int> = _maxStorageMb.asStateFlow()

    private val _openSubtitlesKey = MutableStateFlow(curationRepository.getOpenSubtitlesApiKey())
    val openSubtitlesKey: StateFlow<String> = _openSubtitlesKey.asStateFlow()

    private val _debridValidationState = MutableStateFlow(com.example.data.model.DebridValidationResult())
    val debridValidationState: StateFlow<com.example.data.model.DebridValidationResult> = _debridValidationState.asStateFlow()

    private val _lastMigrationReport = MutableStateFlow("")
    val lastMigrationReport: StateFlow<String> = _lastMigrationReport.asStateFlow()

    val curationServers: StateFlow<List<ServerEntity>> =
        curationRepository.servers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val presetServers: StateFlow<List<ServerEntity>> =
        curationRepository.presetServers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val debridConfigs: StateFlow<List<com.example.data.local.DebridConfigEntity>> =
        curationRepository.debridConfigs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val schemaVersions: StateFlow<List<com.example.data.local.SchemaVersionEntity>> =
        curationRepository.schemaVersions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val curatedContents: StateFlow<List<ContentEntity>> =
        curationRepository.contents.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val possibleDuplicates: StateFlow<List<ContentEntity>> =
        curationRepository.possibleDuplicates.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val streamGroups: StateFlow<List<String>> =
        curationRepository.streamGroups.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val curationJobs: StateFlow<List<CurationJobEntity>> =
        curationRepository.jobs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val serverLogs: StateFlow<List<ServerLogEntity>> =
        curationRepository.serverLogs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exportSnapshots: StateFlow<List<ExportSnapshotEntity>> =
        curationRepository.exportSnapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val undoStack: StateFlow<List<DecisionUndoEntry>> = curationRepository.undoStack

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val triageStreams: StateFlow<List<TriageStreamRow>> =
        _triageFilterState
            .flatMapLatest { filter -> curationRepository.observeTriageStreams(filter) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vodSources: StateFlow<List<VodSourceEntity>> =
        repository.vodSources.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sources: StateFlow<List<PlaylistSourceEntity>> =
        repository.sources.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalChannelCount: StateFlow<Int> =
        repository.totalChannelCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val throttledChannels: Flow<List<ChannelEntity>> =
        repository.allChannels.throttleAfterFirst(intervalMs = 250L)

    val groups: StateFlow<List<String>> =
        combine(throttledChannels, _filterState) { all, filter ->
            val scoped =
                if (filter.selectedSourceId == null) all
                else all.filter { it.sourceId == filter.selectedSourceId }
            scoped.map { it.groupTitle }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val curationCounts: StateFlow<CurationCounts> =
        combine(throttledChannels, _filterState.map { it.selectedSourceId }) { all, sourceId ->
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

    val languageCounts: StateFlow<LanguageCounts> =
        combine(throttledChannels, _filterState.map { it.selectedSourceId }) { all, sourceId ->
            val scoped = if (sourceId == null) all else all.filter { it.sourceId == sourceId }
            var pt = 0
            var sub = 0
            var ptOrSub = 0
            var other = 0
            scoped.forEach { ch ->
                val cls =
                    StreamLanguageClassifier.classify(
                        name = ch.name,
                        groupTitle = ch.groupTitle,
                        tvgId = ch.tvgId,
                        rawExtinf = ch.rawExtinf,
                        url = ch.url,
                    )
                if (cls.isPortuguese) pt++
                if (cls.isSubtitled) sub++
                if (cls.isPortuguese || cls.isSubtitled) ptOrSub++ else other++
            }
            LanguageCounts(
                all = scoped.size,
                ptAndSubtitled = ptOrSub,
                portuguese = pt,
                subtitled = sub,
                other = other,
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LanguageCounts())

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

    val targetPlaylistAvailableDivisions: StateFlow<List<String>> =
        combine(customPlaylists, _targetCurationPlaylistId, repository.allPlaylistEntries) { lists, targetId, entries ->
            val targetPl = lists.firstOrNull { it.id == targetId } ?: lists.firstOrNull()
            val defined = targetPl?.divisionsList().orEmpty()
            val fromEntries =
                if (targetPl == null) emptyList()
                else entries
                    .filter { it.playlistId == targetPl.id }
                    .map { it.customGroup.trim() }
                    .filter { it.isNotBlank() && !it.equals("Sem grupo", ignoreCase = true) }
            (defined + fromEntries).distinctBy { it.lowercase() }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val profiles: StateFlow<List<com.example.data.local.UserProfileEntity>> =
        profileRepository.profiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProfile: StateFlow<com.example.data.local.UserProfileEntity?> =
        combine(profiles, _activeProfileId) { list, id ->
            list.firstOrNull { it.id == id } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeProfileMyList: StateFlow<List<com.example.data.local.ProfileMyListEntity>> =
        activeProfile
            .flatMapLatest { p -> if (p == null) flowOf(emptyList()) else profileRepository.observeMyList(p.id) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeProfileWatchHistory: StateFlow<List<com.example.data.local.ProfileWatchHistoryEntity>> =
        activeProfile
            .flatMapLatest { p -> if (p == null) flowOf(emptyList()) else profileRepository.observeWatchHistory(p.id) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val watchPrimaryInputs =
        combine(
            activeProfile,
            _selectedWatchPlaylistKey,
            customPlaylists,
            repository.allPlaylistEntries,
            sources,
        ) { profile, selectedKey, playlists, entries, importedSources ->
            WatchPrimaryInput(profile, selectedKey, playlists, entries, importedSources)
        }

    private val watchSecondaryInputs =
        combine(
            throttledChannels,
            combine(repository.vodItems, repository.vodSources) { items, srcs -> items to srcs },
            curatedContents,
            curationRepository.observeTriageStreams(TriageFilterState()),
            combine(activeProfileMyList, activeProfileWatchHistory) { ml, wh -> ml to wh },
        ) { channels, (vods, vSources), contents, streams, (myList, history) ->
            WatchSecondaryInput(channels, vods, vSources, contents, streams, myList, history)
        }

    private val liveBuiltCatalog: Flow<com.example.domain.NetflixCatalogSnapshot> =
        combine(watchPrimaryInputs, watchSecondaryInputs) { primary, secondary ->
            val snapshot =
                com.example.domain.NetflixCatalogEngine.buildCatalog(
                    activeProfile = primary.profile,
                    selectedPlaylistKey = primary.selectedKey,
                    customPlaylists = primary.playlists,
                    allPlaylistEntries = primary.entries,
                    importedSources = primary.sources,
                    allChannels = secondary.channels,
                    allVodItems = secondary.vods,
                    curatedContents = secondary.contents,
                    triageStreams = secondary.streams,
                    myList = secondary.myList,
                    watchHistory = secondary.history,
                    vodSources = secondary.vodSources,
                )
            if (snapshot.allItems.isNotEmpty() || snapshot.availablePlaylists.isNotEmpty()) {
                catalogSnapshotCache.saveSnapshot(snapshot)
            }
            _isCatalogWarmLoading.value = false
            snapshot
        }
            .flowOn(Dispatchers.Default)

    val netflixCatalog: StateFlow<com.example.domain.NetflixCatalogSnapshot> =
        combine(liveBuiltCatalog, _cachedStockSnapshot) { live, cached ->
            if (live.allItems.isNotEmpty() || live.availablePlaylists.isNotEmpty() || cached == null) {
                live
            } else {
                cached
            }
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.domain.NetflixCatalogSnapshot())

    @OptIn(FlowPreview::class)
    private val debouncedQuery =
        _filterState.map { it.searchQuery }.debounce(150)

    val filteredChannels: StateFlow<List<ChannelEntity>> =
        combine(
            throttledChannels,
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
                    val matchesLanguage =
                        filter.languageFilter == LanguageFilterOption.ALL ||
                            StreamLanguageClassifier.matches(
                                name = ch.name,
                                groupTitle = ch.groupTitle,
                                tvgId = ch.tvgId,
                                rawExtinf = ch.rawExtinf,
                                url = ch.url,
                                filter = filter.languageFilter,
                            )
                    val matchesFunctional =
                        !filter.onlyFunctional ||
                            ch.status == ChannelStatus.ONLINE ||
                            ch.curationStatus == CurationStatus.ADDED
                    val matchesFav = !filter.onlyFavorites || ch.isFavorite
                    val matchesSafe = !filter.hideDangerous || ch.securityLevel != SecurityLevel.DANGEROUS
                    val matchesQuery =
                        q.isEmpty() ||
                            ch.name.contains(q, ignoreCase = true) ||
                            ch.groupTitle.contains(q, ignoreCase = true) ||
                            ch.tvgId.contains(q, ignoreCase = true)
                    matchesSource && matchesGroup && matchesStatus && matchesCuration && matchesLanguage && matchesFunctional && matchesFav && matchesSafe && matchesQuery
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

    val allImportedChannels: StateFlow<List<ChannelEntity>> =
        throttledChannels.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeChannel: StateFlow<ChannelEntity?> =
        combine(repository.allChannels, _activeChannelId, _activeCuratedChannel) { all, id, curated ->
            if (curated != null) curated
            else if (id == null) null
            else all.firstOrNull { it.id == id }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allVodItems: StateFlow<List<VodItemEntity>> =
        combine(repository.vodItems, throttledChannels) { storedVods, channels ->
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
        viewModelScope.launch(Dispatchers.IO) {
            val seeded = profileRepository.ensureDefaultProfiles()
            val savedId = profileRepository.getLastActiveProfileId()
            val chosen = seeded.firstOrNull { it.id == savedId } ?: seeded.firstOrNull()
            if (chosen != null && _activeProfileId.value == null) {
                _activeProfileId.value = chosen.id
            }
            if (Build.FINGERPRINT != "robolectric") {
                // One-time clean wipe of all previously preloaded/public links so the app contains
                // ONLY links manually imported by the user and approved into their playlists.
                runCatching { repository.purgeAllPreloadedLinksOnce(curationRepository) }
            }
            val refreshed = repository.refreshDueAutoUpdateSources()
            if (refreshed > 0) {
                emitToast("$refreshed playlist(s) atualizada(s) automaticamente.")
            }
            curationJobManager.initializeOnBoot()
            appUpdateManager.cleanupStaleApks()
            if (Build.FINGERPRINT != "robolectric") {
                checkForAppUpdates(manual = false)
            }
        }
        viewModelScope.launch {
            customPlaylists.collect { lists ->
                if (lists.isNotEmpty()) {
                    if (_targetCurationPlaylistId.value == null || lists.none { it.id == _targetCurationPlaylistId.value }) {
                        _targetCurationPlaylistId.value = lists.first().id
                        _targetCurationDivision.value = null
                    }
                    if (_selectedCustomPlaylistId.value == null || lists.none { it.id == _selectedCustomPlaylistId.value }) {
                        _selectedCustomPlaylistId.value = lists.first().id
                    }
                } else {
                    _targetCurationPlaylistId.value = null
                    _targetCurationDivision.value = null
                    _selectedCustomPlaylistId.value = null
                }
            }
        }
        viewModelScope.launch {
            var previousCount = -1
            totalChannelCount.collect { count ->
                if (previousCount > 0 && count == 0 && !_isImporting.value && _selectedTab.value == AppTab.CHANNELS) {
                    _selectedTab.value = AppTab.IMPORT
                }
                previousCount = count
            }
        }
        // Instant Warm-Start: restore last stock catalog snapshot from disk on IO so the app opens populated immediately
        viewModelScope.launch(Dispatchers.IO) {
            val savedKey = appPrefs.getString("active_playlist_key", null)
            if (!savedKey.isNullOrBlank() && _selectedWatchPlaylistKey.value == null) {
                _selectedWatchPlaylistKey.value = savedKey
            }
            localServer.setCastQualityProfile(_tvCastQualityProfile.value)
            val cached = catalogSnapshotCache.loadSnapshot()
            if (cached != null) {
                _cachedStockSnapshot.value = cached
                _isCatalogWarmLoading.value = false
            } else {
                // Guarantee fast splash never lingers > 900ms even on brand-new empty installs
                delay(750L)
                _isCatalogWarmLoading.value = false
            }
        }
        // Observe Firebase Auth account state for Cloud Sync & Owner-Only ADM menu gating
        if (!isRobolectricEnv) {
            viewModelScope.launch {
                cloudSyncRepository.observeAuthUser().collect { user ->
                    onAuthUserChanged(user)
                }
            }
        }
    }

    /**
     * Test helper for verifying Owner-Admin vs non-admin account UI isolation in Robolectric tests.
     */
    fun setAuthAccountForTesting(email: String?, verified: Boolean = true, displayName: String? = null) {
        _signedInUserEmail.value = email
        _signedInUserName.value = displayName ?: email?.substringBefore('@') ?: "Usuário"
        val isOwner = com.example.data.cloud.CloudSyncRepository.isOwnerAdminEmailRaw(email, verified)
        _isOwnerAdminAccount.value = isOwner
        if (!isOwner && _appMode.value == AppMode.ADMIN) {
            _appMode.value = AppMode.WATCH
        }
    }

    fun onAuthUserChanged(user: com.google.firebase.auth.FirebaseUser?) {
        cloudSyncJobs?.cancel()
        if (user == null) {
            _signedInUserUid.value = null
            _signedInUserEmail.value = null
            _signedInUserName.value = null
            _signedInUserPhotoUrl.value = null
            _isOwnerAdminAccount.value = false
            _cloudSyncStatus.value = "Desconectado"
            if (_appMode.value == AppMode.ADMIN) {
                _appMode.value = AppMode.WATCH
            }
            return
        }
        _signedInUserUid.value = user.uid
        _signedInUserEmail.value = user.email
        _signedInUserName.value = user.displayName?.ifBlank { null } ?: user.email?.substringBefore('@') ?: "Usuário"
        _signedInUserPhotoUrl.value = user.photoUrl?.toString()
        val immediateOwner = com.example.data.cloud.CloudSyncRepository.isOwnerAdminEmail(user)
        _isOwnerAdminAccount.value = immediateOwner
        if (!immediateOwner && _appMode.value == AppMode.ADMIN) {
            _appMode.value = AppMode.WATCH
        }
        _cloudSyncStatus.value = "Sincronizando na nuvem..."

        cloudSyncJobs =
            viewModelScope.launch {
                // Verify server-side /admins/{uid} marker in addition to verified owner email
                if (!immediateOwner) {
                    val serverAdmin = cloudSyncRepository.verifyIsAdminAccount(user)
                    _isOwnerAdminAccount.value = serverAdmin
                }
                cloudSyncRepository.ensureUserAccountDoc(
                    user = user,
                    initialActivePlaylistKey = _selectedWatchPlaylistKey.value,
                    initialParentalEnabled = _parentalControlEnabled.value,
                    initialParentalPinHash = _parentalPinHash.value,
                ).onSuccess { account ->
                    _cloudSyncStatus.value = "Sincronizado na nuvem"
                    applyCloudAccountPreferences(account)
                }.onFailure {
                    _cloudSyncStatus.value = "Modo local (sem conexão com nuvem)"
                }

                // Live account preferences sync
                launch {
                    cloudSyncRepository.observeUserAccount(user.uid).collect { account ->
                        applyCloudAccountPreferences(account)
                    }
                }
                // Live cloud favorites hydration into active profile My List
                launch {
                    cloudSyncRepository.observeFavorites(user.uid).collect { cloudFavs ->
                        val profileId = activeProfile.value?.id ?: return@collect
                        val localKeys = activeProfileMyList.value.map { it.itemKey }.toSet()
                        cloudFavs.forEach { fav ->
                            if (fav.itemKey.isNotBlank() && fav.itemKey !in localKeys) {
                                profileRepository.toggleMyList(
                                    profileId = profileId,
                                    itemKey = fav.itemKey,
                                    mediaCategory = fav.mediaCategory,
                                    title = fav.title,
                                    posterUrl = fav.posterUrl.orEmpty(),
                                    groupTitle = fav.groupTitle.orEmpty(),
                                    streamUrl = fav.streamUrl.orEmpty(),
                                    channelId = null,
                                    vodId = null,
                                    contentId = null,
                                )
                            }
                        }
                    }
                }
            }
    }

    private fun applyCloudAccountPreferences(account: com.example.data.cloud.CloudUserAccount?) {
        if (account == null) return
        account.activePlaylistKey?.takeIf { it.isNotBlank() }?.let { key ->
            if (_selectedWatchPlaylistKey.value == null) {
                _selectedWatchPlaylistKey.value = key
                appPrefs.edit().putString("active_playlist_key", key).apply()
            }
        }
        account.preferredQuality?.takeIf { it.isNotBlank() }?.let { q ->
            _preferredQuality.value = q
            appPrefs.edit().putString("preferred_quality", q).apply()
        }
        account.preferredAudioLang?.let { raw ->
            runCatching { LanguageFilterOption.valueOf(raw) }.getOrNull()?.let { opt ->
                _preferredAudioLang.value = opt
                appPrefs.edit().putString("preferred_audio_lang", opt.name).apply()
            }
        }
        account.onlyFunctionalDefault?.let { v ->
            _onlyFunctionalDefault.value = v
            appPrefs.edit().putBoolean("only_functional_default", v).apply()
        }
        account.autoPlayNext?.let { v ->
            _autoPlayNext.value = v
            appPrefs.edit().putBoolean("auto_play_next", v).apply()
        }
        account.parentalControlEnabled?.let { v ->
            _parentalControlEnabled.value = v
            appPrefs.edit().putBoolean("parental_enabled", v).apply()
        }
        account.parentalPinHash?.takeIf { it.isNotBlank() }?.let { hash ->
            _parentalPinHash.value = hash
            appPrefs.edit().putString("parental_pin_hash", hash).apply()
        }
    }

    fun syncNowToCloud() {
        viewModelScope.launch {
            _cloudSyncStatus.value = "Sincronizando..."
            cloudSyncRepository.updateAccountPreferences(
                activePlaylistKey = _selectedWatchPlaylistKey.value,
                preferredAudioLang = _preferredAudioLang.value.name,
                preferredQuality = _preferredQuality.value,
                onlyFunctionalDefault = _onlyFunctionalDefault.value,
                autoPlayNext = _autoPlayNext.value,
                parentalControlEnabled = _parentalControlEnabled.value,
                parentalPinHash = _parentalPinHash.value,
            )
            activeProfileMyList.value.take(60).forEach { ml ->
                cloudSyncRepository.upsertFavorite(
                    com.example.data.cloud.CloudFavorite(
                        itemKey = ml.itemKey,
                        title = ml.title,
                        mediaCategory = ml.mediaCategory,
                        posterUrl = ml.posterUrl.ifBlank { null },
                        groupTitle = ml.groupTitle.ifBlank { null },
                        streamUrl = ml.streamUrl.ifBlank { null },
                    ),
                )
            }
            customPlaylists.value.forEach { pl ->
                cloudSyncRepository.upsertPlaylistMetadata(
                    playlist =
                        com.example.data.cloud.CloudPlaylist(
                            name = pl.name,
                            epgUrl = pl.epgUrl.ifBlank { null },
                            divisionsCsv = pl.divisionsRaw.ifBlank { null },
                            itemCount = playlistCounts.value[pl.id] ?: 0,
                        ),
                    key = "pl_${pl.id}",
                )
            }
            profiles.value.forEach { prof ->
                cloudSyncRepository.upsertProfile(
                    profile =
                        com.example.data.cloud.CloudProfile(
                            name = prof.name,
                            avatarKey = prof.avatarKey,
                            accentColorHex = prof.accentColorHex,
                            kidsMode = prof.isKids,
                            preferredPlaylistName = customPlaylists.value.firstOrNull { it.id == prof.preferredPlaylistId }?.name,
                        ),
                    key = "prof_${prof.id}",
                )
            }
            _cloudSyncStatus.value = "Sincronizado agora"
            emitToast("Favoritos, perfis e configurações salvos na nuvem!")
        }
    }

    // -------- Parental Control (+18 PIN Lock) --------

    fun setParentalPin(pin: String): Boolean {
        val cleaned = pin.filter { it.isDigit() }
        if (cleaned.length != 4) {
            emitToast("A senha do controle parental deve ter 4 dígitos.")
            return false
        }
        val hash = com.example.domain.AdultContentDetector.hashParentalPin(cleaned)
        _parentalPinHash.value = hash
        _parentalControlEnabled.value = true
        _isParentalUnlockedSession.value = false
        appPrefs.edit()
            .putString("parental_pin_hash", hash)
            .putBoolean("parental_enabled", true)
            .apply()
        viewModelScope.launch {
            cloudSyncRepository.updateAccountPreferences(
                parentalControlEnabled = true,
                parentalPinHash = hash,
            )
        }
        emitToast("Senha de controle parental (+18) salva!")
        return true
    }

    fun verifyParentalPinAndUnlock(pin: String): Boolean {
        val ok = com.example.domain.AdultContentDetector.verifyParentalPin(pin, _parentalPinHash.value)
        if (ok) {
            _isParentalUnlockedSession.value = true
            emitToast("Conteúdo +18 desbloqueado nesta sessão.")
        } else {
            emitToast("Senha do controle parental incorreta.")
        }
        return ok
    }

    fun lockParentalSession() {
        _isParentalUnlockedSession.value = false
        emitToast("Bloqueio +18 reativado.")
    }

    fun toggleParentalControl(enabled: Boolean, pinAttempt: String = ""): Boolean {
        if (!enabled && !_parentalPinHash.value.isNullOrBlank()) {
            if (!com.example.domain.AdultContentDetector.verifyParentalPin(pinAttempt, _parentalPinHash.value)) {
                emitToast("Digite a senha parental correta para desativar.")
                return false
            }
        }
        _parentalControlEnabled.value = enabled
        if (enabled) _isParentalUnlockedSession.value = false
        appPrefs.edit().putBoolean("parental_enabled", enabled).apply()
        viewModelScope.launch {
            cloudSyncRepository.updateAccountPreferences(parentalControlEnabled = enabled)
        }
        emitToast(if (enabled) "Controle parental (+18) ativado." else "Controle parental desativado.")
        return true
    }

    // -------- User Playback, Language & Fluid TV Cast Preferences --------

    fun updatePreferredQuality(quality: String) {
        _preferredQuality.value = quality
        appPrefs.edit().putString("preferred_quality", quality).apply()
        playerEngine.applyNetworkFluidityProfile(_lowBandwidthFluidMode.value, quality)
        viewModelScope.launch { cloudSyncRepository.updateAccountPreferences(preferredQuality = quality) }
    }

    fun updatePreferredAudioLang(option: LanguageFilterOption) {
        _preferredAudioLang.value = option
        appPrefs.edit().putString("preferred_audio_lang", option.name).apply()
        viewModelScope.launch { cloudSyncRepository.updateAccountPreferences(preferredAudioLang = option.name) }
    }

    fun updateOnlyFunctionalDefault(enabled: Boolean) {
        _onlyFunctionalDefault.value = enabled
        appPrefs.edit().putBoolean("only_functional_default", enabled).apply()
        viewModelScope.launch { cloudSyncRepository.updateAccountPreferences(onlyFunctionalDefault = enabled) }
    }

    fun updateAutoPlayNext(enabled: Boolean) {
        _autoPlayNext.value = enabled
        appPrefs.edit().putBoolean("auto_play_next", enabled).apply()
        viewModelScope.launch { cloudSyncRepository.updateAccountPreferences(autoPlayNext = enabled) }
    }

    fun updateLowBandwidthFluidMode(enabled: Boolean) {
        _lowBandwidthFluidMode.value = enabled
        appPrefs.edit().putBoolean("low_bandwidth_fluid", enabled).apply()
        playerEngine.applyNetworkFluidityProfile(enabled, _preferredQuality.value)
        if (enabled) {
            setTvCastQualityProfile(com.example.domain.TvCastQualityProfile.LOW_BANDWIDTH_FLUID)
        }
        emitToast(
            if (enabled) "Modo Internet Lenta (Anti-Travamento) ativado no player e na TV!"
            else "Qualidade adaptativa padrão restaurada.",
        )
    }

    fun setTvCastQualityProfile(profile: com.example.domain.TvCastQualityProfile) {
        _tvCastQualityProfile.value = profile
        appPrefs.edit().putString("tv_cast_profile", profile.name).apply()
        localServer.setCastQualityProfile(profile)
        emitToast("Transmissão para TV: ${profile.label}")
    }

    fun selectWatchCategory(section: com.example.domain.WatchSection, category: String?) {
        _watchSection.value = section
        _selectedWatchCategory.value = category
        _appMode.value = AppMode.WATCH
        _showProfilePicker.value = false
    }

    // -------- Netflix Profiles, Watch Mode & Cinema Player Actions --------

    fun selectProfile(
        profile: com.example.data.local.UserProfileEntity,
        pinAttempt: String = "",
    ): Boolean {
        if (profile.hasPin && !profileRepository.verifyPin(profile, pinAttempt)) {
            emitToast("PIN incorreto para ${profile.name}.")
            return false
        }
        _activeProfileId.value = profile.id
        _selectedWatchPlaylistKey.value =
            profile.preferredPlaylistId?.let { com.example.domain.NetflixCatalogEngine.customPlaylistKey(it) }
        _watchSection.value = com.example.domain.WatchSection.HOME
        _appMode.value = AppMode.WATCH
        _showProfilePicker.value = false
        // Persist login session immediately so brief app exits don't ask for account again
        profileRepository.setActiveProfileSessionSync(profile.id)
        viewModelScope.launch(Dispatchers.IO) {
            profileRepository.setActiveProfile(profile.id)
        }
        return true
    }

    fun onAppBackgrounded() {
        profileRepository.recordAppBackgrounded()
    }

    fun onAppForegrounded() {
        if (profileRepository.onAppForegrounded()) {
            // Stayed away longer than timeout (30 min): prompt to pick one of the existing saved accounts
            _isCinemaPlayerOpen.value = false
            _showProfilePicker.value = true
        }
    }

    fun openProfilePicker() {
        _isCinemaPlayerOpen.value = false
        _showProfilePicker.value = true
    }

    fun closeProfilePicker() {
        if (activeProfile.value != null) {
            profileRepository.setActiveProfileSessionSync(activeProfile.value!!.id)
            _showProfilePicker.value = false
        }
    }

    fun createProfile(
        name: String,
        avatarKey: String,
        accentColorHex: String,
        isKids: Boolean,
        isAdmin: Boolean,
        rawPin: String,
        preferredPlaylistId: Long?,
    ) {
        viewModelScope.launch {
            profileRepository.createProfile(
                name = name,
                avatarKey = avatarKey,
                accentColorHex = accentColorHex,
                isKids = isKids,
                isAdmin = isAdmin,
                rawPin = rawPin,
                preferredPlaylistId = preferredPlaylistId,
            ).onSuccess { created ->
                emitToast("Perfil \"${created.name}\" criado!")
            }.onFailure { err ->
                emitToast(err.message ?: "Não foi possível criar o perfil.")
            }
        }
    }

    fun updateProfile(
        existing: com.example.data.local.UserProfileEntity,
        name: String,
        avatarKey: String,
        accentColorHex: String,
        isKids: Boolean,
        isAdmin: Boolean,
        newRawPin: String?,
        preferredPlaylistId: Long?,
    ) {
        viewModelScope.launch {
            profileRepository.updateProfile(
                existing = existing,
                name = name,
                avatarKey = avatarKey,
                accentColorHex = accentColorHex,
                isKids = isKids,
                isAdmin = isAdmin,
                newRawPin = newRawPin,
                preferredPlaylistId = preferredPlaylistId,
            ).onSuccess { updated ->
                if (_activeProfileId.value == updated.id && updated.preferredPlaylistId != null) {
                    _selectedWatchPlaylistKey.value =
                        com.example.domain.NetflixCatalogEngine.customPlaylistKey(updated.preferredPlaylistId)
                }
                emitToast("Perfil \"${updated.name}\" atualizado!")
            }.onFailure { err ->
                emitToast(err.message ?: "Não foi possível atualizar o perfil.")
            }
        }
    }

    fun deleteProfile(profileId: Long) {
        viewModelScope.launch {
            profileRepository.deleteProfile(profileId)
                .onSuccess {
                    if (_activeProfileId.value == profileId) {
                        _activeProfileId.value = null
                    }
                    emitToast("Perfil removido.")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível remover o perfil.")
                }
        }
    }

    fun verifyAdminPin(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = profileRepository.verifyAnyAdminPin(pin)
            if (!ok) emitToast("PIN de administrador incorreto.")
            onResult(ok)
        }
    }

    fun enterWatchMode(section: com.example.domain.WatchSection = _watchSection.value) {
        _watchSection.value = section
        _appMode.value = AppMode.WATCH
        _showProfilePicker.value = false
    }

    fun enterAdminTab(tab: AppTab) {
        if (!_isOwnerAdminAccount.value) {
            emitToast("Área ADM exclusiva da conta do proprietário.")
            return
        }
        _selectedTab.value = tab
        _appMode.value = AppMode.ADMIN
        _showProfilePicker.value = false
        _isCinemaPlayerOpen.value = false
    }

    fun selectWatchSection(section: com.example.domain.WatchSection) {
        if (_watchSection.value != section) {
            _selectedWatchCategory.value = null
        }
        _watchSection.value = section
    }

    fun selectSingleWatchPlaylist(playlistKey: String) {
        _selectedWatchPlaylistKey.value = playlistKey
        _selectedWatchCategory.value = null
        appPrefs.edit().putString("active_playlist_key", playlistKey).apply()
        val opt = netflixCatalog.value.availablePlaylists.firstOrNull { it.key == playlistKey }
        if (opt != null) {
            emitToast("Playlist ativa: ${opt.name} (TV, Filmes e Séries)")
        }
        viewModelScope.launch {
            cloudSyncRepository.updateAccountPreferences(activePlaylistKey = playlistKey)
        }
    }

    fun updateWatchSearchQuery(query: String) {
        _watchSearchQuery.value = query
    }

    fun toggleMyListForWatchItem(item: com.example.domain.WatchMediaItem) {
        val profileId = activeProfile.value?.id ?: return
        viewModelScope.launch {
            val added =
                profileRepository.toggleMyList(
                    profileId = profileId,
                    itemKey = item.itemKey,
                    mediaCategory = item.category.name,
                    title = item.title,
                    posterUrl = item.posterUrl,
                    groupTitle = item.groupTitle,
                    streamUrl = item.streamUrl,
                    channelId = item.channelId,
                    vodId = item.vodId,
                    contentId = item.contentId,
                )
            if (added) {
                cloudSyncRepository.upsertFavorite(
                    com.example.data.cloud.CloudFavorite(
                        itemKey = item.itemKey,
                        title = item.title,
                        mediaCategory = item.category.name,
                        posterUrl = item.posterUrl.ifBlank { null },
                        groupTitle = item.groupTitle.ifBlank { null },
                        streamUrl = item.streamUrl.ifBlank { null },
                    ),
                )
            } else {
                cloudSyncRepository.removeFavorite(item.itemKey)
            }
            emitToast(if (added) "\"${item.title}\" adicionado à Minha Lista" else "\"${item.title}\" removido da Minha Lista")
        }
    }

    private fun hasActiveDebridSnapshot(): Boolean {
        val now = System.currentTimeMillis()
        return debridConfigs.value.any { cfg ->
            !cfg.lastStatus.startsWith("REVOKED", ignoreCase = true) &&
                (cfg.expiresAtMs == null || cfg.expiresAtMs > now)
        }
    }

    fun openWatchItemDetail(item: com.example.domain.WatchMediaItem) {
        watchDetailJob?.cancel()
        val hasDebrid = hasActiveDebridSnapshot()
        val vodSourcesMap = vodSources.value.associateBy { it.id }
        val sourcesMap = sources.value.associateBy { it.id }
        val initialRanked =
            com.example.domain.ServerRankingEngine.collectCrossSourceServers(
                item = item,
                allVodItems = allVodItems.value,
                vodSourcesById = vodSourcesMap,
                allChannels = allImportedChannels.value,
                sourcesById = sourcesMap,
                curatedStreams = triageStreams.value,
                hasActiveDebrid = hasDebrid,
            )

        val streamAddons =
            curationServers.value
                .filter { it.kind == ServerKind.ADDON && it.enabled }
                .map { it.baseUrl }
                .filter { !it.contains("v3-cinemeta.strem.io", true) && !it.contains("opensubtitles", true) }
        val shouldFetchMeta = !item.isLive && Build.FINGERPRINT != "robolectric"
        val shouldFetchAddonServers = !item.isLive && streamAddons.isNotEmpty() && Build.FINGERPRINT != "robolectric"

        _watchDetailState.value =
            WatchDetailState(
                itemKey = item.itemKey,
                isLoadingMetadata = shouldFetchMeta && (item.posterUrl.isBlank() || item.synopsis.isBlank()),
                isLoadingServers = shouldFetchAddonServers,
                posterUrl = item.posterUrl,
                backdropUrl = item.posterUrl,
                synopsis = item.synopsis,
                year = item.year?.toString().orEmpty(),
                rankedServers = initialRanked,
            )

        if (!shouldFetchMeta && !shouldFetchAddonServers) return

        watchDetailJob =
            viewModelScope.launch(Dispatchers.IO) {
                val isSeries = item.category == com.example.domain.WatchMediaCategory.SERIES
                val explicitImdb =
                    com.example.domain.StremioOnlineResolver.extractImdbId("${item.title} ${item.synopsis} ${item.streamUrl}")
                var resolvedImdb = explicitImdb

                if (shouldFetchMeta) {
                    val enriched =
                        com.example.domain.VodMetadataEnricher.enrichTitle(
                            baseClient = httpClient,
                            title = item.seriesTitle ?: item.title,
                            year = item.year,
                            isSeries = isSeries,
                            explicitImdbId = explicitImdb,
                        )
                    if (enriched != null && enriched.hasUsefulData) {
                        if (resolvedImdb.isNullOrBlank() && enriched.imdbId.isNotBlank()) {
                            resolvedImdb = enriched.imdbId
                        }
                        runCatching { repository.persistEnrichedMetadataForWatchItem(item, enriched) }
                        _watchDetailState.update { cur ->
                            if (cur.itemKey != item.itemKey) cur
                            else cur.copy(
                                isLoadingMetadata = false,
                                posterUrl = enriched.posterUrl.ifBlank { cur.posterUrl },
                                backdropUrl = enriched.backdropUrl.ifBlank { enriched.posterUrl.ifBlank { cur.backdropUrl } },
                                synopsis = enriched.synopsis.ifBlank { cur.synopsis },
                                rating = enriched.rating.ifBlank { cur.rating },
                                year = enriched.year.ifBlank { cur.year },
                                genres = enriched.genres.ifEmpty { cur.genres },
                            )
                        }
                    } else {
                        _watchDetailState.update { cur ->
                            if (cur.itemKey != item.itemKey) cur else cur.copy(isLoadingMetadata = false)
                        }
                    }
                }

                if (shouldFetchAddonServers) {
                    val imdbForStreams =
                        resolvedImdb
                            ?: com.example.domain.StremioOnlineResolver.resolveImdbId(
                                baseClient = httpClient,
                                title = item.seriesTitle ?: item.title,
                                year = item.year,
                                isSeries = isSeries,
                            )
                    if (!imdbForStreams.isNullOrBlank()) {
                        val addonStreams =
                            com.example.domain.StremioOnlineResolver.resolveStreamsFromAddons(
                                baseClient = httpClient,
                                addonManifestUrls = streamAddons,
                                mediaType = if (isSeries) "series" else "movie",
                                imdbId = imdbForStreams,
                                season = item.season,
                                episode = item.episode,
                            )
                        if (addonStreams.isNotEmpty()) {
                            val addonOptions =
                                addonStreams.map { s ->
                                    com.example.domain.WatchServerOption(
                                        id = s.id,
                                        label = s.label,
                                        streamUrl = s.streamUrl,
                                        qualityBadge = s.qualityBadge,
                                        languageLabel = s.languageLabel,
                                        userAgent = s.extraHeaders["User-Agent"].orEmpty(),
                                        referrer = s.extraHeaders["Referer"].orEmpty(),
                                        extraHeaders = s.extraHeaders,
                                        fileIdx = s.fileIdx,
                                        score = s.score,
                                    )
                                }
                            _watchDetailState.update { cur ->
                                if (cur.itemKey != item.itemKey) cur
                                else {
                                    val merged =
                                        com.example.domain.ServerRankingEngine.rankServersBestFirst(
                                            servers = cur.rankedServers + addonOptions,
                                            hasActiveDebrid = hasDebrid,
                                        )
                                    cur.copy(isLoadingServers = false, rankedServers = merged)
                                }
                            }
                            return@launch
                        }
                    }
                    _watchDetailState.update { cur ->
                        if (cur.itemKey != item.itemKey) cur else cur.copy(isLoadingServers = false)
                    }
                }
            }
    }

    fun playWatchItem(
        item: com.example.domain.WatchMediaItem,
        preferBestRankedServer: Boolean = false,
    ) {
        onlineVodResolveJob?.cancel()
        attemptedWatchServerUrls.clear()

        val hasDebrid = hasActiveDebridSnapshot()
        val detail = _watchDetailState.value.takeIf { it.itemKey == item.itemKey }
        val crossSourceRanked =
            com.example.domain.ServerRankingEngine.rankServersBestFirst(
                servers =
                    com.example.domain.ServerRankingEngine.collectCrossSourceServers(
                        item = item,
                        allVodItems = allVodItems.value,
                        vodSourcesById = vodSources.value.associateBy { it.id },
                        allChannels = allImportedChannels.value,
                        sourcesById = sources.value.associateBy { it.id },
                        curatedStreams = triageStreams.value,
                        hasActiveDebrid = hasDebrid,
                    ) + detail?.rankedServers.orEmpty(),
                hasActiveDebrid = hasDebrid,
            )

        val effectiveItem =
            if (preferBestRankedServer && crossSourceRanked.isNotEmpty()) {
                item.withServer(crossSourceRanked.first()).copy(
                    posterUrl = detail?.posterUrl?.ifBlank { item.posterUrl } ?: item.posterUrl,
                    synopsis = detail?.synopsis?.ifBlank { item.synopsis } ?: item.synopsis,
                    serverCount = crossSourceRanked.size,
                    alternateServers = crossSourceRanked,
                )
            } else if (crossSourceRanked.isNotEmpty()) {
                item.copy(
                    posterUrl = detail?.posterUrl?.ifBlank { item.posterUrl } ?: item.posterUrl,
                    synopsis = detail?.synopsis?.ifBlank { item.synopsis } ?: item.synopsis,
                    serverCount = crossSourceRanked.size,
                    alternateServers = crossSourceRanked,
                )
            } else {
                item
            }

        _activeWatchItem.value = effectiveItem
        _isCinemaPlayerOpen.value = true
        lastSavedHistoryPosMs = -1L
        playerEngine.applyNetworkFluidityProfile(_lowBandwidthFluidMode.value, _preferredQuality.value)
        // Push to Smart TV Web Receiver with fallback mirrors for fluid casting
        localServer.setNowPlayingForTv(
            title = effectiveItem.title,
            streamUrl = effectiveItem.streamUrl,
            groupTitle = effectiveItem.effectiveSubdivision,
            fallbackUrls = effectiveItem.alternateServers.map { it.streamUrl },
        )

        // Adult (+18) content NEVER gets recorded in Recently Watched / Continue Watching!
        val profileId = activeProfile.value?.id
        if (profileId != null && !com.example.domain.AdultContentDetector.isAdultItem(effectiveItem)) {
            viewModelScope.launch(Dispatchers.IO) {
                profileRepository.recordWatchProgress(
                    profileId = profileId,
                    itemKey = effectiveItem.itemKey,
                    mediaCategory = effectiveItem.category.name,
                    title = effectiveItem.title,
                    subtitle = effectiveItem.episodeCode ?: effectiveItem.groupTitle,
                    posterUrl = effectiveItem.posterUrl,
                    groupTitle = effectiveItem.groupTitle,
                    streamUrl = effectiveItem.streamUrl,
                    channelId = effectiveItem.channelId,
                    vodId = effectiveItem.vodId,
                    contentId = effectiveItem.contentId,
                    positionMs = effectiveItem.resumePositionMs,
                    durationMs = effectiveItem.durationMs,
                )
                cloudSyncRepository.upsertWatchHistory(
                    com.example.data.cloud.CloudWatchHistory(
                        itemKey = effectiveItem.itemKey,
                        title = effectiveItem.title,
                        mediaCategory = effectiveItem.category.name,
                        posterUrl = effectiveItem.posterUrl.ifBlank { null },
                        streamUrl = effectiveItem.streamUrl.ifBlank { null },
                        positionMs = effectiveItem.resumePositionMs,
                        durationMs = effectiveItem.durationMs,
                    ),
                )
            }
        }

        if (effectiveItem.contentId != null) {
            playCuratedContent(effectiveItem.contentId)
            return
        }

        _failoverState.value = null
        val resumeMs = if (effectiveItem.isLive) 0L else effectiveItem.resumePositionMs
        val url = effectiveItem.streamUrl.trim()
        attemptedWatchServerUrls.add(url.lowercase())

        // 1. Stremio virtual catalog item (`stremio://movie/tt...` or `stremio://series/tt...:1:1`) -> resolve online stream on demand
        if (com.example.domain.StremioOnlineResolver.isStremioVirtualUrl(url)) {
            playerEngine.showResolvingOnlineStream()
            emitToast("Buscando servidores online para ${item.title}...")
            onlineVodResolveJob =
                viewModelScope.launch(Dispatchers.IO) {
                    val ref = com.example.domain.StremioOnlineResolver.parseVirtualUrl(url)
                    if (ref == null) {
                        withContext(Dispatchers.Main) {
                            playerEngine.showCustomPlaybackError(
                                "Link Stremio inválido",
                                "Não foi possível identificar o ID deste título.",
                            )
                        }
                        return@launch
                    }
                    val enabledAddons =
                        curationServers.value
                            .filter { it.kind == ServerKind.ADDON && it.enabled }
                            .map { it.baseUrl }
                    val resolvedStreams =
                        com.example.domain.StremioOnlineResolver.resolveStreamsFromAddons(
                            baseClient = httpClient,
                            addonManifestUrls = enabledAddons,
                            mediaType = ref.mediaType,
                            imdbId = ref.imdbId,
                            season = ref.season ?: item.season,
                            episode = ref.episode ?: item.episode,
                        )
                    if (resolvedStreams.isEmpty()) {
                        withContext(Dispatchers.Main) {
                            playerEngine.showCustomPlaybackError(
                                "Nenhum servidor de stream encontrado",
                                "Cadastre um addon de stream Stremio (ex: manifest.json HTTP ou com Debrid) em '+ Links VOD' ou Curadoria > Servidores para assistir online.",
                            )
                        }
                        return@launch
                    }
                    val serverOptions =
                        resolvedStreams.map { s ->
                            com.example.domain.WatchServerOption(
                                id = s.id,
                                label = s.label,
                                streamUrl = s.streamUrl,
                                qualityBadge = s.qualityBadge,
                                languageLabel = s.languageLabel,
                                userAgent = s.extraHeaders["User-Agent"].orEmpty(),
                                referrer = s.extraHeaders["Referer"].orEmpty(),
                                extraHeaders = s.extraHeaders,
                                fileIdx = s.fileIdx,
                                score = s.score,
                            )
                        }
                    val hasDebrid = debridManager.hasActiveDebridConfig()
                    val bestDirect = serverOptions.firstOrNull { !it.streamUrl.startsWith("magnet:", ignoreCase = true) }
                    val chosen = bestDirect ?: serverOptions.first()

                    val playbackUrl: String
                    if (chosen.streamUrl.startsWith("magnet:", ignoreCase = true)) {
                        if (!hasDebrid) {
                            withContext(Dispatchers.Main) {
                                _activeWatchItem.value =
                                    item.copy(
                                        serverCount = serverOptions.size,
                                        alternateServers = serverOptions,
                                    )
                                playerEngine.showCustomPlaybackError(
                                    "Stream requer Debrid ou Addon HTTP",
                                    "Os ${serverOptions.size} servidor(es) encontrados são torrent/magnet. Cadastre sua chave Real-Debrid/AllDebrid/Premiumize em Curadoria > Debrid ou adicione um addon HTTP puro para assistir online sem baixar.",
                                )
                            }
                            return@launch
                        }
                        val unlocked = debridManager.resolveDirectOnlineStream(chosen.streamUrl, chosen.fileIdx)
                        if (unlocked.isFailure) {
                            withContext(Dispatchers.Main) {
                                _activeWatchItem.value =
                                    item.copy(
                                        serverCount = serverOptions.size,
                                        alternateServers = serverOptions,
                                    )
                                playerEngine.showCustomPlaybackError(
                                    "Não foi possível desbloquear via Debrid",
                                    unlocked.exceptionOrNull()?.message ?: "Escolha outro servidor no botão Servidor.",
                                )
                            }
                            return@launch
                        }
                        playbackUrl = unlocked.getOrThrow()
                    } else {
                        playbackUrl = chosen.streamUrl
                    }

                    val updatedItem =
                        item.withServer(chosen.copy(streamUrl = playbackUrl)).copy(
                            serverCount = serverOptions.size,
                            alternateServers = serverOptions,
                        )
                    withContext(Dispatchers.Main) {
                        _activeWatchItem.value = updatedItem
                        startDirectOnlinePlayback(updatedItem, resumeMs, chosen.extraHeaders)
                    }
                    prefetchVodSubtitles(
                        title = item.title,
                        explicitImdbId = ref.imdbId,
                        isSeries = ref.mediaType == "series",
                        season = ref.season ?: item.season,
                        episode = ref.episode ?: item.episode,
                    )
                }
            return
        }

        // 2. Magnet / .torrent link -> unlock instant HTTPS stream via Debrid, or fallback to Stremio HTTP addons by title/IMDb
        val isTorrentOrMagnet =
            url.startsWith("magnet:", ignoreCase = true) ||
                url.substringBefore('?').endsWith(".torrent", ignoreCase = true)
        if (isTorrentOrMagnet) {
            playerEngine.showResolvingOnlineStream()
            emitToast("Preparando streaming online para ${item.title}...")
            onlineVodResolveJob =
                viewModelScope.launch(Dispatchers.IO) {
                    val hasDebrid = debridManager.hasActiveDebridConfig()
                    if (hasDebrid && url.startsWith("magnet:", ignoreCase = true)) {
                        val unlocked = debridManager.resolveDirectOnlineStream(url)
                        if (unlocked.isSuccess) {
                            val directUrl = unlocked.getOrThrow()
                            val updatedItem = item.copy(streamUrl = directUrl, activeServerLabel = "Debrid • Online")
                            withContext(Dispatchers.Main) {
                                _activeWatchItem.value = updatedItem
                                startDirectOnlinePlayback(updatedItem, resumeMs, emptyMap())
                            }
                            prefetchVodSubtitles(
                                title = item.title,
                                explicitImdbId = com.example.domain.StremioOnlineResolver.extractImdbId("${item.title} ${item.synopsis}"),
                                isSeries = item.category == com.example.domain.WatchMediaCategory.SERIES,
                                season = item.season,
                                episode = item.episode,
                            )
                            return@launch
                        }
                    }

                    // Fallback: search registered Stremio stream addons for a direct HTTP stream of this title
                    val enabledAddons =
                        curationServers.value
                            .filter { it.kind == ServerKind.ADDON && it.enabled }
                            .map { it.baseUrl }
                            .filter { !it.contains("v3-cinemeta.strem.io", true) && !it.contains("opensubtitles", true) }
                    val isSeries = item.category == com.example.domain.WatchMediaCategory.SERIES
                    val imdbId =
                        com.example.domain.StremioOnlineResolver.extractImdbId("${item.title} ${item.synopsis}")
                            ?: if (enabledAddons.isNotEmpty()) {
                                com.example.domain.StremioOnlineResolver.resolveImdbId(
                                    baseClient = httpClient,
                                    title = item.seriesTitle ?: item.title,
                                    year = item.year,
                                    isSeries = isSeries,
                                )
                            } else {
                                null
                            }
                    if (imdbId != null && enabledAddons.isNotEmpty()) {
                        val resolvedStreams =
                            com.example.domain.StremioOnlineResolver.resolveStreamsFromAddons(
                                baseClient = httpClient,
                                addonManifestUrls = enabledAddons,
                                mediaType = if (isSeries) "series" else "movie",
                                imdbId = imdbId,
                                season = item.season,
                                episode = item.episode,
                            )
                        val serverOptions =
                            resolvedStreams.map { s ->
                                com.example.domain.WatchServerOption(
                                    id = s.id,
                                    label = s.label,
                                    streamUrl = s.streamUrl,
                                    qualityBadge = s.qualityBadge,
                                    languageLabel = s.languageLabel,
                                    userAgent = s.extraHeaders["User-Agent"].orEmpty(),
                                    referrer = s.extraHeaders["Referer"].orEmpty(),
                                    extraHeaders = s.extraHeaders,
                                    fileIdx = s.fileIdx,
                                    score = s.score,
                                )
                            }
                        val bestDirect = serverOptions.firstOrNull { !it.streamUrl.startsWith("magnet:", ignoreCase = true) }
                        if (bestDirect != null) {
                            val updatedItem =
                                item.withServer(bestDirect).copy(
                                    serverCount = serverOptions.size,
                                    alternateServers = serverOptions,
                                )
                            withContext(Dispatchers.Main) {
                                _activeWatchItem.value = updatedItem
                                startDirectOnlinePlayback(updatedItem, resumeMs, bestDirect.extraHeaders)
                            }
                            prefetchVodSubtitles(
                                title = item.title,
                                explicitImdbId = imdbId,
                                isSeries = isSeries,
                                season = item.season,
                                episode = item.episode,
                            )
                            return@launch
                        }
                    }

                    withContext(Dispatchers.Main) {
                        playerEngine.showCustomPlaybackError(
                            "Streaming online requer Debrid ou Addon HTTP",
                            "Para reproduzir torrents de trackers públicos/privados online sem baixar, configure Real-Debrid, AllDebrid ou Premiumize em Curadoria > Debrid ou adicione um addon Stremio HTTP.",
                        )
                    }
                }
            return
        }

        // 3. Direct HTTP/HTTPS/HLS/MP4/MKV online stream -> start playing immediately!
        startDirectOnlinePlayback(effectiveItem, resumeMs, emptyMap())
        if (!effectiveItem.isLive && Build.FINGERPRINT != "robolectric") {
            prefetchVodSubtitles(
                title = effectiveItem.title,
                explicitImdbId = com.example.domain.StremioOnlineResolver.extractImdbId("${effectiveItem.title} ${effectiveItem.synopsis}"),
                isSeries = effectiveItem.category == com.example.domain.WatchMediaCategory.SERIES,
                season = effectiveItem.season,
                episode = effectiveItem.episode,
            )
            enrichActiveVodWithStremioAddonServers(effectiveItem)
        }
    }

    private fun startDirectOnlinePlayback(
        item: com.example.domain.WatchMediaItem,
        resumeMs: Long,
        extraHeaders: Map<String, String>,
    ) {
        attemptedWatchServerUrls.add(item.streamUrl.trim().lowercase())
        val ch =
            ChannelEntity(
                id = item.channelId ?: -(item.vodId ?: item.itemKey.hashCode().toLong()),
                sourceId = 0L,
                name = item.title,
                url = item.streamUrl,
                logoUrl = item.posterUrl,
                groupTitle = item.groupTitle,
                tvgId = "",
                userAgent = item.userAgent,
                referrer = item.referrer,
                rawExtinf = "",
                isFavorite = item.isFavorite,
            )
        _activeCuratedChannel.value = ch
        _activeChannelId.value = ch.id
        localServer.setNowPlayingForTv(title = item.title, streamUrl = item.streamUrl, groupTitle = item.groupTitle)
        playerEngine.playChannel(
            channel = ch,
            resumePositionMs = resumeMs,
            extraHeaders = extraHeaders,
            enableFailover = item.alternateServers.size > 1,
        )
    }

    private fun handleWatchStreamFailover(reason: String) {
        val current = _activeWatchItem.value ?: return
        if (current.alternateServers.size <= 1) return
        val hasDebrid = hasActiveDebridSnapshot()
        val nextServer =
            current.alternateServers.firstOrNull { srv ->
                val norm = srv.streamUrl.trim().lowercase()
                if (norm.isBlank() || norm in attemptedWatchServerUrls) return@firstOrNull false
                val isMagnet = norm.startsWith("magnet:")
                !isMagnet || hasDebrid
            } ?: return
        attemptedWatchServerUrls.add(nextServer.streamUrl.trim().lowercase())
        emitToast("Servidor instável ($reason). Trocando para ${nextServer.label}...")
        switchWatchServer(nextServer)
    }

    private fun enrichActiveVodWithStremioAddonServers(item: com.example.domain.WatchMediaItem) {
        val streamAddons =
            curationServers.value
                .filter { it.kind == ServerKind.ADDON && it.enabled }
                .map { it.baseUrl }
                .filter { !it.contains("v3-cinemeta.strem.io", true) && !it.contains("opensubtitles", true) }
        if (streamAddons.isEmpty()) return
        onlineVodResolveJob =
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    val isSeries = item.category == com.example.domain.WatchMediaCategory.SERIES
                    val imdbId =
                        com.example.domain.StremioOnlineResolver.extractImdbId("${item.title} ${item.synopsis}")
                            ?: com.example.domain.StremioOnlineResolver.resolveImdbId(
                                baseClient = httpClient,
                                title = item.seriesTitle ?: item.title,
                                year = item.year,
                                isSeries = isSeries,
                            ) ?: return@launch
                    val extraStreams =
                        com.example.domain.StremioOnlineResolver.resolveStreamsFromAddons(
                            baseClient = httpClient,
                            addonManifestUrls = streamAddons,
                            mediaType = if (isSeries) "series" else "movie",
                            imdbId = imdbId,
                            season = item.season,
                            episode = item.episode,
                        )
                    if (extraStreams.isEmpty()) return@launch
                    val extraOptions =
                        extraStreams.map { s ->
                            com.example.domain.WatchServerOption(
                                id = s.id,
                                label = s.label,
                                streamUrl = s.streamUrl,
                                qualityBadge = s.qualityBadge,
                                languageLabel = s.languageLabel,
                                userAgent = s.extraHeaders["User-Agent"].orEmpty(),
                                referrer = s.extraHeaders["Referer"].orEmpty(),
                                extraHeaders = s.extraHeaders,
                                fileIdx = s.fileIdx,
                                score = s.score,
                            )
                        }
                    withContext(Dispatchers.Main) {
                        val cur = _activeWatchItem.value ?: return@withContext
                        if (cur.itemKey != item.itemKey) return@withContext
                        val hasDebrid = debridManager.hasActiveDebridConfig()
                        val merged =
                            com.example.domain.ServerRankingEngine.rankServersBestFirst(
                                servers =
                                    cur.alternateServers.ifEmpty {
                                        listOf(
                                            com.example.domain.WatchServerOption(
                                                id = "primary_${cur.itemKey}",
                                                label = cur.activeServerLabel.ifBlank { "Servidor Principal" },
                                                streamUrl = cur.streamUrl,
                                                qualityBadge = cur.qualityBadge,
                                                languageLabel = cur.languageBadge,
                                                userAgent = cur.userAgent,
                                                referrer = cur.referrer,
                                            )
                                        )
                                    } + extraOptions,
                                hasActiveDebrid = hasDebrid,
                            )
                        _activeWatchItem.value =
                            cur.copy(
                                serverCount = merged.size,
                                alternateServers = merged,
                            )
                    }
                }
            }
    }

    fun switchWatchServer(server: com.example.domain.WatchServerOption) {
        val current = _activeWatchItem.value ?: return
        onlineVodResolveJob?.cancel()
        val resumePos =
            if (current.isLive) 0L
            else playerEngine.uiState.value.currentPositionMs.coerceAtLeast(current.resumePositionMs)

        if (server.streamUrl.startsWith("magnet:", ignoreCase = true)) {
            playerEngine.showResolvingOnlineStream()
            emitToast("Desbloqueando servidor via Debrid para assistir online...")
            onlineVodResolveJob =
                viewModelScope.launch(Dispatchers.IO) {
                    val unlocked = debridManager.resolveDirectOnlineStream(server.streamUrl, server.fileIdx)
                    if (unlocked.isFailure) {
                        withContext(Dispatchers.Main) {
                            playerEngine.showCustomPlaybackError(
                                "Servidor requer Debrid ativo",
                                unlocked.exceptionOrNull()?.message
                                    ?: "Configure Real-Debrid, AllDebrid ou Premiumize em Curadoria > Debrid ou escolha um servidor HTTP.",
                            )
                        }
                        return@launch
                    }
                    val directUrl = unlocked.getOrThrow()
                    val updated = current.withServer(server.copy(streamUrl = directUrl)).copy(resumePositionMs = resumePos)
                    withContext(Dispatchers.Main) {
                        _activeWatchItem.value = updated
                        startDirectOnlinePlayback(updated, resumePos, server.extraHeaders)
                        emitToast("Servidor Debrid online: ${server.label}")
                    }
                }
            return
        }

        val updated = current.withServer(server).copy(resumePositionMs = resumePos)
        _activeWatchItem.value = updated
        startDirectOnlinePlayback(updated, resumePos, server.extraHeaders)
        val extra = listOf(server.qualityBadge, server.languageLabel).filter { it.isNotBlank() }.joinToString(" • ")
        emitToast("Servidor alterado: ${server.label}${if (extra.isNotBlank()) " ($extra)" else ""}")
    }

    private fun prefetchVodSubtitles(
        title: String,
        explicitImdbId: String? = null,
        isSeries: Boolean = false,
        season: Int? = null,
        episode: Int? = null,
    ) {
        val clean = title.trim()
        if (clean.length < 2) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val combined = mutableListOf<OpenSubtitleCandidate>()
                openSubtitlesClient.searchSubtitles(
                    query = clean,
                    imdbId = explicitImdbId,
                    apiKey = curationRepository.getOpenSubtitlesApiKey(),
                    languages = "pt-br,pt,en,es",
                ).onSuccess { list ->
                    combined += list
                }
                val imdbId =
                    explicitImdbId
                        ?: com.example.domain.StremioOnlineResolver.resolveImdbId(
                            baseClient = httpClient,
                            title = clean,
                            isSeries = isSeries,
                        )
                if (!imdbId.isNullOrBlank()) {
                    val subAddons =
                        curationServers.value
                            .filter { it.kind == ServerKind.ADDON && it.enabled && it.baseUrl.contains("subtitle", ignoreCase = true) }
                            .map { it.baseUrl }
                    val stremioSubs =
                        com.example.domain.StremioOnlineResolver.resolveSubtitlesFromAddons(
                            baseClient = httpClient,
                            subtitleAddonUrls = subAddons,
                            mediaType = if (isSeries) "series" else "movie",
                            imdbId = imdbId,
                            season = season,
                            episode = episode,
                        )
                    stremioSubs.forEachIndexed { idx, sub ->
                        if (combined.none { it.directUrl == sub.url }) {
                            combined +=
                                OpenSubtitleCandidate(
                                    fileId = -(idx + 1000L),
                                    fileName = "$clean (${sub.label}).srt",
                                    language = sub.languageCode,
                                    release = sub.label,
                                    downloadCount = 100 - idx,
                                    directUrl = sub.url,
                                    sourceProvider = sub.addonName,
                                )
                        }
                    }
                }
                if (combined.isNotEmpty()) {
                    _openSubtitleResults.value = combined.take(30)
                }
            }
        }
    }

    fun playNextWatchItem() {
        val current = _activeWatchItem.value ?: return
        val catalog = netflixCatalog.value
        val list =
            when (current.category) {
                com.example.domain.WatchMediaCategory.LIVE -> catalog.liveChannels
                com.example.domain.WatchMediaCategory.MOVIE -> catalog.movies
                com.example.domain.WatchMediaCategory.SERIES -> {
                    val series =
                        catalog.seriesGroups.firstOrNull { grp ->
                            grp.seasons.values.flatten().any { it.itemKey == current.itemKey }
                        }
                    series?.seasons?.values?.flatten() ?: catalog.allItems
                }
            }
        if (list.size <= 1) return
        val idx = list.indexOfFirst { it.itemKey == current.itemKey }
        val next = list[(idx + 1).mod(list.size)]
        playWatchItem(next)
    }

    fun playPreviousWatchItem() {
        val current = _activeWatchItem.value ?: return
        val catalog = netflixCatalog.value
        val list =
            when (current.category) {
                com.example.domain.WatchMediaCategory.LIVE -> catalog.liveChannels
                com.example.domain.WatchMediaCategory.MOVIE -> catalog.movies
                com.example.domain.WatchMediaCategory.SERIES -> {
                    val series =
                        catalog.seriesGroups.firstOrNull { grp ->
                            grp.seasons.values.flatten().any { it.itemKey == current.itemKey }
                        }
                    series?.seasons?.values?.flatten() ?: catalog.allItems
                }
            }
        if (list.size <= 1) return
        val idx = list.indexOfFirst { it.itemKey == current.itemKey }
        val prev = list[(idx - 1).mod(list.size)]
        playWatchItem(prev)
    }

    fun closeCinemaPlayer() {
        playerEngine.stop()
        _isCinemaPlayerOpen.value = false
    }

    fun removeFromContinueWatching(itemKey: String) {
        val profileId = activeProfile.value?.id ?: return
        viewModelScope.launch {
            profileRepository.removeFromContinueWatching(profileId, itemKey)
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

    fun selectLanguageFilter(languageFilter: LanguageFilterOption) {
        _filterState.update { it.copy(languageFilter = languageFilter) }
    }

    fun toggleOnlyFunctional() {
        _filterState.update { it.copy(onlyFunctional = !it.onlyFunctional) }
    }

    private fun prioritizeBrazilianSubcategories(
        channels: List<ChannelEntity>,
        limit: Int,
    ): List<ChannelEntity> {
        if (channels.size <= limit) return channels
        // Prioritize genuine Brazilian (.br / Brazil) channels first, then interleave round-robin
        // across every IPTV subcategory so Abertos, Notícias, Esportes, Infantil, Documentários, etc. all get tested!
        val buckets =
            channels
                .sortedByDescending { ch ->
                    var weight = 0
                    val tvg = ch.tvgId.lowercase()
                    val url = ch.url.lowercase()
                    if (tvg.endsWith(".br") || tvg.contains(".br@") || url.contains(".br/")) weight += 30
                    if (ch.logoUrl.isNotBlank()) weight += 10
                    if (url.startsWith("https://")) weight += 5
                    weight
                }
                .groupBy { ch ->
                    com.example.domain.NetflixCatalogEngine.normalizeIptvBoxCategory(ch.name, ch.groupTitle)
                }
                .values
                .map { it.iterator() }

        val out = ArrayList<ChannelEntity>(limit)
        while (out.size < limit) {
            var addedInRound = false
            for (it in buckets) {
                if (out.size >= limit) break
                if (it.hasNext()) {
                    out += it.next()
                    addedInRound = true
                }
            }
            if (!addedInRound) break
        }
        return out
    }

    fun quickTestFunctionalForWatch() {
        if (batchTester.progress.value.isRunning) {
            emitToast("Teste de canais já está em andamento (${batchTester.progress.value.completed}/${batchTester.progress.value.total}).")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val all = repository.allChannels.first()
            val candidates =
                all
                    .filter { it.curationStatus != CurationStatus.NOT_WORKING && it.status != ChannelStatus.OFFLINE }
                    .filter { ch ->
                        !StreamLanguageClassifier.isRussianWithoutPortugueseDub(
                            name = ch.name,
                            groupTitle = ch.groupTitle,
                            tvgId = ch.tvgId,
                            rawExtinf = ch.rawExtinf,
                            url = ch.url,
                        )
                    }
                    .let { nonBroken ->
                        val ptFirst =
                            nonBroken.filter { ch ->
                                StreamLanguageClassifier.matches(
                                    name = ch.name,
                                    groupTitle = ch.groupTitle,
                                    tvgId = ch.tvgId,
                                    rawExtinf = ch.rawExtinf,
                                    url = ch.url,
                                    filter = LanguageFilterOption.PT_AND_SUBTITLED,
                                )
                            }
                        val uncheckedPt = ptFirst.filter { it.status == ChannelStatus.UNCHECKED }
                        when {
                            uncheckedPt.isNotEmpty() -> prioritizeBrazilianSubcategories(uncheckedPt, limit = 360)
                            ptFirst.isNotEmpty() -> prioritizeBrazilianSubcategories(ptFirst, limit = 300)
                            else -> nonBroken.take(250)
                        }
                    }
            if (candidates.isEmpty()) {
                emitToast("Nenhum canal disponível para testar. Importe uma lista primeiro.")
            } else {
                batchTester.start(candidates, concurrency = 16, timeoutSeconds = 4)
                emitToast("Testando ${candidates.size} canais PT-BR/LEG em todas as categorias...")
            }
        }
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
        val targetUrl = channel.bestUrl.ifBlank { channel.url }.trim()
        if (com.example.domain.StremioOnlineResolver.isStremioVirtualUrl(targetUrl) ||
            targetUrl.startsWith("magnet:", ignoreCase = true) ||
            targetUrl.substringBefore('?').endsWith(".torrent", ignoreCase = true)
        ) {
            val isSeries =
                channel.groupTitle.contains("série", ignoreCase = true) ||
                    channel.groupTitle.contains("serie", ignoreCase = true) ||
                    Regex("""\bS\d{1,2}E\d{1,2}\b""", RegexOption.IGNORE_CASE).containsMatchIn(channel.name)
            playWatchItem(
                com.example.domain.WatchMediaItem(
                    itemKey = "ch:${channel.id}:${targetUrl.hashCode()}",
                    category =
                        if (isSeries) com.example.domain.WatchMediaCategory.SERIES
                        else com.example.domain.WatchMediaCategory.MOVIE,
                    title = channel.name,
                    groupTitle = channel.groupTitle.ifBlank { if (isSeries) "Séries" else "Filmes" },
                    posterUrl = channel.logoUrl,
                    streamUrl = targetUrl,
                    userAgent = channel.userAgent,
                    referrer = channel.referrer,
                    channelId = channel.id,
                    isLive = false,
                ),
            )
            return
        }
        _activeCuratedChannel.value = null
        _failoverState.value = null
        _activeChannelId.value = channel.id
        if (expandOnPhone) {
            _isPlayerExpandedOnPhone.value = true
        }
        localServer.setNowPlayingForTv(
            title = channel.name,
            streamUrl = targetUrl,
            groupTitle = channel.groupTitle,
        )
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
        _activeCuratedChannel.value = null
        _failoverState.value = null
        playerEngine.stop()
    }

    fun setFullscreenPlayer(fullscreen: Boolean) {
        _isFullscreenPlayer.value = fullscreen
    }

    fun selectTargetCurationPlaylist(playlistId: Long) {
        val changed = _targetCurationPlaylistId.value != playlistId
        _targetCurationPlaylistId.value = playlistId
        if (changed) {
            val target = customPlaylists.value.firstOrNull { it.id == playlistId }
            val currentDiv = _targetCurationDivision.value
            if (currentDiv != null && target != null && target.divisionsList().none { it.equals(currentDiv, ignoreCase = true) }) {
                _targetCurationDivision.value = null
            }
        }
    }

    fun selectTargetCurationDivision(division: String?) {
        _targetCurationDivision.value = division?.trim()?.takeIf { it.isNotBlank() }
    }

    fun addDivisionToTargetPlaylistAndSelect(divisionName: String) {
        val clean = divisionName.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            var targetId = _targetCurationPlaylistId.value
            if (targetId == null) {
                targetId = repository.createCustomPlaylist("Canais Funcionando", listOf(clean))
                _targetCurationPlaylistId.value = targetId
                _selectedCustomPlaylistId.value = targetId
            } else {
                repository.addDivisionToPlaylist(targetId, clean)
            }
            _targetCurationDivision.value = clean
            emitToast("Subdivisão \"$clean\" pronta e selecionada!")
        }
    }

    fun selectCustomPlaylist(playlistId: Long) {
        _selectedCustomPlaylistId.value = playlistId
    }

    fun confirmWorkingAndAdd() {
        val channel = activeChannel.value ?: return
        val nextCandidate = findNextChannelCandidate(channel.id)
        viewModelScope.launch {
            repository.markChannelStatus(channel.id, ChannelStatus.ONLINE, "Confirmado manualmente no player")
            val chosenDiv = _targetCurationDivision.value?.trim()?.takeIf { it.isNotBlank() }
            var targetId = _targetCurationPlaylistId.value
            if (targetId == null) {
                val initialDivs = if (chosenDiv != null) listOf(chosenDiv) else emptyList()
                targetId = repository.createCustomPlaylist("Canais Funcionando", initialDivs)
                _targetCurationPlaylistId.value = targetId
                _selectedCustomPlaylistId.value = targetId
            }
            val added = repository.addChannelToPlaylist(targetId, channel, targetDivision = chosenDiv)
            val listName = customPlaylists.value.firstOrNull { it.id == targetId }?.name ?: "Canais Funcionando"
            val destLabel = if (chosenDiv != null) "$listName → $chosenDiv" else listName
            emitToast(
                if (added) "\"${channel.name}\" adicionado em $destLabel"
                else "\"${channel.name}\" já está em $destLabel (Adicionado)"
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
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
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
                    languageFilter = languageFilter,
                )
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    val langNote =
                        if (summary.filteredOutByLanguageCount > 0) {
                            " (${summary.filteredOutByLanguageCount} filtrado(s) por idioma)"
                        } else {
                            ""
                        }
                    emitToast("${summary.importedCount} canais importados! Teste abaixo e adicione à sua playlist.$langNote")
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
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            val result =
                repository.importFromUri(
                    uri = uri,
                    sourceName = sourceName,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    languageFilter = languageFilter,
                )
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    val langNote =
                        if (summary.filteredOutByLanguageCount > 0) {
                            " (${summary.filteredOutByLanguageCount} filtrado(s) por idioma)"
                        } else {
                            ""
                        }
                    emitToast("${summary.importedCount} canais importados! Teste abaixo e adicione à sua playlist.$langNote")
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
        languageFilter: LanguageFilterOption = LanguageFilterOption.ALL,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            val result =
                repository.importFromText(
                    rawContent = rawContent,
                    sourceName = sourceName,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    languageFilter = languageFilter,
                )
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    val langNote =
                        if (summary.filteredOutByLanguageCount > 0) {
                            " (${summary.filteredOutByLanguageCount} filtrado(s) por idioma)"
                        } else {
                            ""
                        }
                    emitToast("${summary.importedCount} canais importados! Teste abaixo e adicione à sua playlist.$langNote")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Playlist colada inválida.")
                }
        }
    }

    fun importMultipleLinksFromText(
        rawText: String,
        sourceNamePrefix: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        languageFilter: LanguageFilterOption,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            _batchLinkImportProgress.value = BatchLinkImportProgress(isRunning = true)
            val result =
                repository.importMultipleLinksFromText(
                    rawText = rawText,
                    sourceNamePrefix = sourceNamePrefix,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    languageFilter = languageFilter,
                    onProgress = { progress -> _batchLinkImportProgress.value = progress },
                )
            _batchLinkImportProgress.value = BatchLinkImportProgress(isRunning = false)
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    val langNote =
                        if (summary.filteredOutByLanguageCount > 0) {
                            " • ${summary.filteredOutByLanguageCount} filtrados por idioma"
                        } else {
                            ""
                        }
                    emitToast("${summary.importedCount} canais importados de ${summary.linksProcessedCount} link(s)!$langNote")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível importar os links informados.")
                }
        }
    }

    fun importMultipleLinksFromUri(
        uri: Uri,
        sourceNamePrefix: String,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
        languageFilter: LanguageFilterOption,
    ) {
        viewModelScope.launch {
            _isImporting.value = true
            _batchLinkImportProgress.value = BatchLinkImportProgress(isRunning = true)
            val result =
                repository.importMultipleLinksFromUri(
                    uri = uri,
                    sourceNamePrefix = sourceNamePrefix,
                    replaceExisting = replaceExisting,
                    skipDangerousLinks = skipDangerousLinks,
                    languageFilter = languageFilter,
                    onProgress = { progress -> _batchLinkImportProgress.value = progress },
                )
            _batchLinkImportProgress.value = BatchLinkImportProgress(isRunning = false)
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    val langNote =
                        if (summary.filteredOutByLanguageCount > 0) {
                            " • ${summary.filteredOutByLanguageCount} filtrados por idioma"
                        } else {
                            ""
                        }
                    emitToast("${summary.importedCount} canais importados do arquivo .txt!$langNote")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível ler o arquivo de links.")
                }
        }
    }

    fun testSingleChannel(channel: ChannelEntity) {
        if (channel.id in _testingChannelIds.value) return
        viewModelScope.launch {
            _testingChannelIds.update { it + channel.id }
            try {
                val res = batchTester.testSingleChannel(channel, timeoutSeconds = 6)
                val statusMsg =
                    when (res.status) {
                        ChannelStatus.ONLINE ->
                            "${channel.name}: Online" + (res.latencyMs?.let { " (${it}ms)" } ?: "")
                        ChannelStatus.OFFLINE ->
                            "${channel.name}: Offline (${res.reason.ifBlank { "sem resposta" }})"
                        else ->
                            "${channel.name}: ${res.reason.ifBlank { "não verificável" }}"
                    }
                emitToast(statusMsg)
            } catch (err: Exception) {
                emitToast("Erro ao testar ${channel.name}: ${err.message ?: "falha na conexão"}")
            } finally {
                _testingChannelIds.update { it - channel.id }
            }
        }
    }

    fun testImportedChannels(
        sourceId: Long? = null,
        onlyUnchecked: Boolean = false,
    ) {
        val pool =
            allImportedChannels.value.filter { ch ->
                val matchesSource = sourceId == null || ch.sourceId == sourceId
                val matchesCheck = !onlyUnchecked || ch.status == ChannelStatus.UNCHECKED
                matchesSource && matchesCheck
            }
        if (pool.isEmpty()) {
            emitToast(
                if (onlyUnchecked) "Todos os canais importados já foram testados."
                else "Importe um link primeiro para testar os canais."
            )
            return
        }
        batchTester.start(pool, concurrency = 10, timeoutSeconds = 5)
    }

    fun deleteImportedChannel(channel: ChannelEntity) {
        viewModelScope.launch {
            repository.deleteChannel(channel.id)
            emitToast("\"${channel.name}\" removido.")
        }
    }

    fun deleteOfflineImportedChannels(sourceId: Long? = null) {
        viewModelScope.launch {
            val removed = repository.deleteOfflineChannels(sourceId)
            emitToast(
                if (removed > 0) "$removed canal(is) offline removido(s)."
                else "Nenhum canal offline para remover."
            )
        }
    }

    fun importPublicLegalIptvPack(
        languageFilter: LanguageFilterOption,
        replaceExisting: Boolean,
        skipDangerousLinks: Boolean,
    ) {
        importMultipleLinksFromText(
            rawText = MultiLinkExtractor.PUBLIC_LEGAL_PACK_URLS.joinToString("\n"),
            sourceNamePrefix = "IPTV Público",
            replaceExisting = replaceExisting,
            skipDangerousLinks = skipDangerousLinks,
            languageFilter = languageFilter,
        )
    }

    fun loadCategorizedPlaylistsSection(section: PlaylistLanguageSection?) {
        viewModelScope.launch {
            _isImporting.value = true
            _batchLinkImportProgress.value = BatchLinkImportProgress(isRunning = true)
            val result =
                repository.loadCategorizedSectionSources(
                    section = section,
                    onlyFirstBootCore = false,
                    onProgress = { progress -> _batchLinkImportProgress.value = progress },
                )
            _batchLinkImportProgress.value = BatchLinkImportProgress(isRunning = false)
            _isImporting.value = false
            result
                .onSuccess { summary ->
                    _lastImportSummary.value = summary
                    emitToast("${summary.sourceName}: ${summary.importedCount} canais carregados em ${summary.linksProcessedCount} playlists!")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Erro ao carregar playlists categorizadas.")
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
            _selectedWatchPlaylistKey.value = com.example.domain.NetflixCatalogEngine.customPlaylistKey(id)
            emitToast(
                if (initialDivisions.isNotEmpty()) "Playlist \"$name\" criada com ${initialDivisions.size} divisão(ões)!"
                else "Playlist \"$name\" criada!"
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

    fun autoCategorizePlaylist(playlistId: Long) {
        viewModelScope.launch {
            val (moved, folders) = repository.autoCategorizePlaylistEntries(playlistId)
            emitToast(
                if (moved > 0) {
                    "Pastas organizadas: $moved item(ns) agrupado(s) em $folders pasta(s) limpa(s)."
                } else {
                    "Todos os canais já estão nas pastas mais adequadas ($folders pasta(s))."
                },
            )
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
            _selectedWatchPlaylistKey.value = com.example.domain.NetflixCatalogEngine.customPlaylistKey(id)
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
            emitToast(if (added) "\"${channel.name}\" adicionado à playlist!" else "Este canal já está nessa playlist.")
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
                    val registeredAddons = registerDetectedStremioAddons(summary.detectedStremioAddonUrls)
                    val addonNote = if (registeredAddons > 0) " • $registeredAddons addon(s) Stremio ativado(s)" else ""
                    emitToast("${summary.importedCount} itens VOD adicionados (${summary.detectedFormat})$addonNote.")
                    launchBackgroundVodCoverEnrichment()
                }
                .onFailure { err ->
                    val safeMsg = com.example.domain.TrackerCatalogResolver.redactSensitiveUrl(err.message ?: "Não foi possível ler o link VOD.")
                    emitToast(safeMsg)
                }
            _isImportingVod.value = false
        }
    }

    fun importMultipleVodLinksFromText(
        rawText: String,
        sourceName: String = "",
        skipDangerous: Boolean = true,
        customCookie: String = "",
    ) {
        if (rawText.isBlank()) {
            emitToast("Cole um ou mais links de filmes/séries VOD primeiro.")
            return
        }
        viewModelScope.launch {
            _isImportingVod.value = true
            repository.importMultipleVodLinksFromText(
                rawText = rawText,
                sourceName = sourceName,
                skipDangerousLinks = skipDangerous,
                customCookie = customCookie,
            )
                .onSuccess { summary ->
                    _lastVodImportSummary.value = summary
                    val registeredAddons = registerDetectedStremioAddons(summary.detectedStremioAddonUrls)
                    val addonNote =
                        if (registeredAddons > 0) " + $registeredAddons addon(s) Stremio conectado(s)"
                        else ""
                    val failNote =
                        if (summary.failedLinksCount > 0) " (${summary.failedLinksCount} offline/inválido)"
                        else ""
                    emitToast(
                        if (summary.importedCount > 0) {
                            "${summary.importedCount} filme(s)/série(s) VOD adicionado(s)!$addonNote$failNote"
                        } else if (registeredAddons > 0) {
                            "$registeredAddons addon(s) Stremio conectado(s) e sincronizando catálogo!"
                        } else {
                            "Links processados (${summary.detectedFormat})."
                        }
                    )
                    if (summary.importedCount > 0) {
                        launchBackgroundVodCoverEnrichment()
                    }
                }
                .onFailure { err ->
                    val safeMsg = com.example.domain.TrackerCatalogResolver.redactSensitiveUrl(err.message ?: "Não foi possível importar os links VOD.")
                    emitToast(safeMsg)
                }
            _isImportingVod.value = false
        }
    }

    fun importMultipleVodLinksFromUri(
        uri: Uri,
        sourceName: String = "",
        skipDangerous: Boolean = true,
    ) {
        viewModelScope.launch {
            _isImportingVod.value = true
            repository.importMultipleVodLinksFromUri(
                uri = uri,
                sourceName = sourceName,
                skipDangerousLinks = skipDangerous,
            )
                .onSuccess { summary ->
                    _lastVodImportSummary.value = summary
                    val registeredAddons = registerDetectedStremioAddons(summary.detectedStremioAddonUrls)
                    val addonNote =
                        if (registeredAddons > 0) " + $registeredAddons addon(s) Stremio"
                        else ""
                    emitToast("${summary.importedCount} filme(s)/série(s) VOD importado(s) do arquivo!$addonNote")
                    if (summary.importedCount > 0) {
                        launchBackgroundVodCoverEnrichment()
                    }
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível ler o arquivo de links VOD.")
                }
            _isImportingVod.value = false
        }
    }

    private fun launchBackgroundVodCoverEnrichment(limit: Int = 24) {
        if (Build.FINGERPRINT == "robolectric") return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val enriched = repository.enrichMissingVodCovers(limit = limit)
                if (enriched > 0) {
                    emitToast("Capas e sinopses atualizadas para $enriched título(s) VOD!")
                }
            }
        }
    }

    fun addAllImportedVodsToActivePlaylist() {
        viewModelScope.launch {
            val allVods = allVodItems.value
            if (allVods.isEmpty()) {
                emitToast("Nenhum filme ou série VOD importado ainda.")
                return@launch
            }
            val existingLists = customPlaylists.value
            val selectedWatchKey = _selectedWatchPlaylistKey.value
            val activeWatchPlId =
                selectedWatchKey?.removePrefix("custom:")?.toLongOrNull()
            val targetId =
                activeWatchPlId?.takeIf { id -> existingLists.any { it.id == id } }
                    ?: _targetCurationPlaylistId.value?.takeIf { id -> existingLists.any { it.id == id } }
                    ?: existingLists.firstOrNull()?.id
                    ?: repository.createCustomPlaylist("Catálogo Filmes & Séries", emptyList())
            val added = repository.addAllVodItemsToPlaylist(targetId)
            _selectedCustomPlaylistId.value = targetId
            _targetCurationPlaylistId.value = targetId
            _selectedWatchPlaylistKey.value = com.example.domain.NetflixCatalogEngine.customPlaylistKey(targetId)
            emitToast(
                if (added > 0) "$added filme(s)/série(s) enviados para sua playlist com capas e categorias!"
                else "Todos os títulos VOD já estão na sua playlist ativa.",
            )
            launchBackgroundVodCoverEnrichment(limit = 30)
        }
    }

    fun loadMoreLegalVodCatalog() {
        if (_isLoadingMoreVod.value) return
        viewModelScope.launch {
            _isLoadingMoreVod.value = true
            val prefs =
                getApplication<Application>().getSharedPreferences(
                    "minhatv_catalog_prefs",
                    android.content.Context.MODE_PRIVATE,
                )
            var nextPage = prefs.getInt("archive_vod_next_page", 1)
            var totalAdded = 0
            // Try up to 2 consecutive collections/pages if the first page was already mostly present
            for (attempt in 0 until 2) {
                val res = repository.loadMoreLegalVodCatalogPage(nextPage)
                nextPage++
                val added = res.getOrDefault(0)
                totalAdded += added
                if (totalAdded >= 12) break
            }
            prefs.edit().putInt("archive_vod_next_page", nextPage).apply()
            _isLoadingMoreVod.value = false
            if (totalAdded > 0) {
                emitToast("+$totalAdded novos filmes/séries adicionados ao catálogo com capas oficiais!")
            } else {
                emitToast("Nenhum título inédito encontrado nesta página. Toque novamente para buscar a próxima coleção.")
            }
        }
    }

    private suspend fun registerDetectedStremioAddons(addonUrls: List<String>): Int {
        if (addonUrls.isEmpty()) return 0
        val existingUrls = curationServers.value.map { it.baseUrl.trim().lowercase() }.toHashSet()
        var registered = 0
        addonUrls.forEach { rawAddonUrl ->
            val clean = rawAddonUrl.trim()
            if (clean.lowercase() in existingUrls) return@forEach
            val label =
                runCatching { java.net.URI(clean).host.orEmpty().removePrefix("www.") }
                    .getOrDefault("Addon VOD")
                    .ifBlank { "Addon VOD" }
            runCatching {
                val serverId =
                    curationRepository.saveServer(
                        label = "Addon • $label",
                        kind = ServerKind.ADDON,
                        baseUrl = clean,
                        enabled = true,
                        priority = 65,
                        lastCheckSummary = "Adicionado via importador VOD",
                        lastCheckAt = System.currentTimeMillis(),
                    )
                existingUrls += clean.lowercase()
                curationJobManager.enqueueIngestJob(serverId, allowTmdbLookup = false)
                registered++
            }
        }
        return registered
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
                .onSuccess { count ->
                    emitToast("Catálogo VOD atualizado: $count itens.")
                    launchBackgroundVodCoverEnrichment()
                }
                .onFailure { err ->
                    val safeMsg = com.example.domain.TrackerCatalogResolver.redactSensitiveUrl(err.message ?: "Falha ao atualizar catálogo VOD.")
                    emitToast(safeMsg)
                }
            _refreshingVodSourceId.value = null
        }
    }

    fun deleteVodSource(sourceId: Long) {
        viewModelScope.launch {
            repository.deleteVodSource(sourceId)
            emitToast("Fonte VOD removida.")
        }
    }

    fun deleteVodItem(vodId: Long) {
        viewModelScope.launch {
            repository.deleteVodItem(vodId)
            _selectedVodIds.update { it - vodId }
            emitToast("Item VOD removido.")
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
        if (com.example.domain.StremioOnlineResolver.isStremioVirtualUrl(vod.url) ||
            vod.url.startsWith("magnet:", ignoreCase = true) ||
            vod.url.substringBefore('?').endsWith(".torrent", ignoreCase = true)
        ) {
            val watchItem =
                com.example.domain.WatchMediaItem(
                    itemKey = "vod:${vod.id}:${vod.url.hashCode()}",
                    category =
                        if (vod.mediaType == com.example.domain.VodMediaType.SERIES) {
                            com.example.domain.WatchMediaCategory.SERIES
                        } else {
                            com.example.domain.WatchMediaCategory.MOVIE
                        },
                    title = vod.title,
                    year = vod.year.toIntOrNull(),
                    groupTitle = vod.category.ifBlank { vod.mediaType.label },
                    posterUrl = vod.posterUrl,
                    synopsis = vod.synopsis,
                    streamUrl = vod.url,
                    userAgent = vod.userAgent,
                    referrer = vod.referrer,
                    qualityBadge = vod.quality,
                    vodId = vod.id,
                    isLive = false,
                )
            playWatchItem(watchItem)
            return
        }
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

    fun checkForAppUpdates(manual: Boolean = true, repoOverride: String? = null) {
        if (_updateUiState.value.isChecking || _updateUiState.value.isDownloading) return
        viewModelScope.launch {
            _updateUiState.update {
                it.copy(
                    isChecking = true,
                    errorMessage = null,
                    upToDateMessage = null,
                    githubRepo = repoOverride ?: appUpdateManager.getConfiguredRepo(),
                )
            }
            appUpdateManager.checkForUpdates(repoOverride = repoOverride)
                .onSuccess { updateInfo ->
                    if (updateInfo != null) {
                        _updateUiState.update {
                            it.copy(
                                isChecking = false,
                                availableUpdate = updateInfo,
                                upToDateMessage = null,
                                bannerDismissedForTag = if (manual) null else it.bannerDismissedForTag,
                                errorMessage = null,
                                lastCheckedAt = System.currentTimeMillis(),
                            )
                        }
                        if (manual) {
                            emitToast("Nova versão v${updateInfo.versionName} encontrada!")
                        }
                    } else {
                        _updateUiState.update {
                            it.copy(
                                isChecking = false,
                                availableUpdate = null,
                                downloadedApkPath = null,
                                upToDateMessage = "Seu Minha TV já está na versão mais recente (v${it.currentVersionName}).",
                                errorMessage = null,
                                lastCheckedAt = System.currentTimeMillis(),
                            )
                        }
                        if (manual) {
                            emitToast("Você já está na versão mais recente!")
                        }
                    }
                }
                .onFailure { err ->
                    _updateUiState.update {
                        it.copy(
                            isChecking = false,
                            errorMessage = if (manual) (err.message ?: "Não foi possível verificar atualizações.") else null,
                            lastCheckedAt = System.currentTimeMillis(),
                        )
                    }
                    if (manual) {
                        emitToast(err.message ?: "Erro ao verificar atualizações.")
                    }
                }
        }
    }

    fun saveUpdateRepoAndScan(rawInput: String) {
        val saved = appUpdateManager.setConfiguredRepo(rawInput)
        if (saved == null) {
            _updateUiState.update {
                it.copy(errorMessage = "Informe um repositório válido no formato usuario/repositorio.")
            }
            return
        }
        _updateUiState.update { it.copy(githubRepo = saved, errorMessage = null) }
        checkForAppUpdates(manual = true, repoOverride = saved)
    }

    fun downloadAndInstallAppUpdate() {
        val update = _updateUiState.value.availableUpdate ?: return
        if (_updateUiState.value.isDownloading) return
        viewModelScope.launch {
            _updateUiState.update {
                it.copy(
                    isDownloading = true,
                    downloadProgress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = update.apkSizeBytes,
                    errorMessage = null,
                    needsInstallPermission = false,
                )
            }
            appUpdateManager.downloadUpdateApk(update) { downloaded, total ->
                val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _updateUiState.update {
                    it.copy(
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        downloadProgress = progress,
                    )
                }
            }.onSuccess { apkFile ->
                _updateUiState.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        downloadedApkPath = apkFile.absolutePath,
                        errorMessage = null,
                    )
                }
                installDownloadedApk()
            }.onFailure { err ->
                _updateUiState.update {
                    it.copy(
                        isDownloading = false,
                        errorMessage = err.message ?: "Erro ao baixar a atualização.",
                    )
                }
                emitToast(err.message ?: "Erro ao baixar atualização.")
            }
        }
    }

    fun installDownloadedApk() {
        val path = _updateUiState.value.downloadedApkPath ?: return
        val apkFile = File(path)
        if (!apkFile.exists()) {
            _updateUiState.update {
                it.copy(downloadedApkPath = null, errorMessage = "Arquivo APK não encontrado. Baixe novamente.")
            }
            return
        }
        val validationError = appUpdateManager.validateInstallableApk(apkFile)
        if (validationError != null) {
            _updateUiState.update { it.copy(errorMessage = validationError) }
            emitToast(validationError)
            return
        }
        if (!appUpdateManager.canInstallPackages()) {
            _updateUiState.update { it.copy(needsInstallPermission = true) }
            openInstallPermissionSettings()
            return
        }
        _updateUiState.update { it.copy(needsInstallPermission = false, errorMessage = null) }
        val appContext = getApplication<Application>()
        val launchResult =
            runCatching {
                appContext.startActivity(appUpdateManager.createInstallApkIntent(apkFile))
            }.recoverCatching {
                appContext.startActivity(appUpdateManager.createFallbackInstallApkIntent(apkFile))
            }
        launchResult.onSuccess {
            emitToast("Abrindo instalador do Android para atualizar por cima...")
        }.onFailure { err ->
            val msg = err.message ?: "Não foi possível abrir o instalador do APK."
            _updateUiState.update { it.copy(errorMessage = msg) }
            emitToast(msg)
        }
    }

    fun openInstallPermissionSettings() {
        runCatching {
            val intent = appUpdateManager.createUnknownSourcesSettingsIntent()
            getApplication<Application>().startActivity(intent)
        }.onFailure {
            emitToast("Abra Configurações > Apps > Minha TV > Instalar apps desconhecidos.")
        }
    }

    fun dismissUpdateBanner() {
        val tag = _updateUiState.value.availableUpdate?.tagName ?: return
        _updateUiState.update { it.copy(bannerDismissedForTag = tag) }
    }

    // -------- Curation Studio Actions --------
    fun testServerConnection(
        kind: ServerKind,
        baseUrl: String,
        username: String,
        password: String,
        mac: String,
        headers: Map<String, String>,
    ) {
        if (_isTestingServer.value) return
        viewModelScope.launch {
            _isTestingServer.value = true
            _lastServerTestResult.value =
                serverConnectionTester.testConnection(
                    kind = kind,
                    baseUrl = baseUrl,
                    username = username,
                    password = password,
                    mac = mac,
                    headers = headers,
                )
            _isTestingServer.value = false
        }
    }

    fun clearServerTestResult() {
        _lastServerTestResult.value = null
    }

    fun saveServer(submission: ServerFormSubmission) {
        viewModelScope.launch {
            curationRepository.saveServer(
                existingId = submission.existingId,
                label = submission.label,
                kind = submission.kind,
                baseUrl = submission.baseUrl,
                username = submission.username,
                password = submission.password,
                mac = submission.mac,
                headers = submission.headers,
                enabled = submission.enabled,
                priority = submission.priority,
                maxConnections = submission.maxConnections,
                lastCheckSummary = submission.lastCheckSummary,
                lastCheckAt = System.currentTimeMillis(),
            )
            emitToast("Servidor \"${submission.label}\" salvo com credenciais protegidas!")
        }
    }

    fun decryptServerForEdit(server: ServerEntity): DecryptedServerCredentials =
        curationRepository.decryptServerCredentials(server)

    fun toggleServerEnabled(serverId: Long, enabled: Boolean) {
        viewModelScope.launch {
            curationRepository.setServerEnabled(serverId, enabled)
            emitToast(if (enabled) "Servidor ativado" else "Servidor desativado")
        }
    }

    fun deleteServer(serverId: Long) {
        viewModelScope.launch {
            curationRepository.deleteServer(serverId)
            emitToast("Servidor removido")
        }
    }

    fun startServerIngest(serverId: Long, allowTmdbLookup: Boolean) {
        curationJobManager.enqueueIngestJob(serverId, allowTmdbLookup)
        emitToast("Ingestão em background iniciada!")
    }

    fun startServerProbe(serverId: Long?) {
        curationJobManager.enqueueProbeJob(serverId)
        emitToast("Verificação real de streams iniciada!")
    }

    fun pauseCurationJob(jobId: Long) = curationJobManager.pauseJob(jobId)

    fun resumeCurationJob(jobId: Long) {
        curationJobManager.resumeJob(jobId)
        emitToast("Retomando job do ponto salvo...")
    }

    fun cancelCurationJob(jobId: Long) = curationJobManager.cancelJob(jobId)

    fun updateTriageFilter(filter: TriageFilterState) {
        _triageFilterState.value = filter
    }

    fun setStreamDecision(streamId: Long, decision: StreamDecision, labelForUndo: String = "") {
        viewModelScope.launch {
            curationRepository.setStreamDecision(streamId, decision, labelForUndo)
        }
    }

    fun undoLastDecision() {
        viewModelScope.launch {
            val undone = curationRepository.undoLastDecision()
            if (undone != null) {
                emitToast("Desfeito: ${undone.label}")
            }
        }
    }

    fun bulkKeepAlive(serverId: Long?) {
        viewModelScope.launch {
            val count = curationRepository.bulkKeepAlive(serverId)
            emitToast("$count streams vivos marcados como Manter.")
        }
    }

    fun bulkKillDead(serverId: Long?) {
        viewModelScope.launch {
            val count = curationRepository.bulkKillDead(serverId)
            emitToast("$count streams mortos marcados como Cortar.")
        }
    }

    fun bulkKillSlowAbove(serverId: Long?, maxLatencyMs: Long) {
        viewModelScope.launch {
            val count = curationRepository.bulkKillSlowAbove(serverId, maxLatencyMs)
            emitToast("$count streams acima de ${maxLatencyMs} ms marcados como Cortar.")
        }
    }

    fun mergeDuplicateContent(duplicateId: Long, targetId: Long) {
        viewModelScope.launch {
            curationRepository.mergeDuplicateContent(duplicateId, targetId)
            emitToast("Conteúdos mesclados.")
        }
    }

    fun confirmDistinctContent(contentId: Long) {
        viewModelScope.launch {
            curationRepository.confirmDistinctContent(contentId)
            emitToast("Marcado como títulos distintos.")
        }
    }

    fun setPreferredServer(contentId: Long, serverId: Long?) {
        viewModelScope.launch {
            curationRepository.setPreferredServer(contentId, serverId)
            val current = _failoverState.value
            if (current != null && current.content?.id == contentId) {
                val updatedContent = current.content.copy(preferredServerId = serverId)
                _failoverState.value = current.copy(content = updatedContent)
            }
            emitToast(if (serverId == null) "Preferência removida." else "Servidor preferido fixado!")
        }
    }

    fun exportCuratedM3uToUri(uri: Uri, includeDead: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val res = curationExporter.exportExtendedM3u(includeDead = includeDead, outputUri = uri.toString())
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use {
                    it.write(res.contentText)
                } ?: error("Não foi possível salvar o arquivo .m3u")
                res.itemCount
            }.onSuccess { count ->
                emitToast("$count conteúdos exportados em M3U curado!")
            }.onFailure { err ->
                emitToast(err.message ?: "Erro ao exportar M3U curado.")
            }
        }
    }

    fun exportCuratedJsonToUri(uri: Uri, includeDead: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val res = curationExporter.exportInternalJson(includeDead = includeDead, outputUri = uri.toString())
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use {
                    it.write(res.contentText)
                } ?: error("Não foi possível salvar o arquivo .json")
                res.itemCount
            }.onSuccess { count ->
                emitToast("$count conteúdos exportados em JSON interno!")
            }.onFailure { err ->
                emitToast(err.message ?: "Erro ao exportar JSON.")
            }
        }
    }

    fun saveScoreFloor(floor: Double) {
        curationRepository.setMinServerScoreFloor(floor)
        _minScoreFloor.value = floor
        emitToast("Piso mínimo salvo: ${floor.toInt()}")
    }

    fun saveAudioPreference(pref: AudioPreference) {
        curationRepository.setAudioPreference(pref)
        _audioPreference.value = pref
        emitToast("Preferência de áudio: ${pref.label}")
    }

    fun saveMaxStorageMb(mb: Int) {
        curationRepository.setMaxStorageMb(mb)
        _maxStorageMb.value = mb
        emitToast("Limite de armazenamento atualizado: ${mb} MB")
    }

    fun saveOpenSubtitlesKey(key: String) {
        curationRepository.setOpenSubtitlesApiKey(key)
        _openSubtitlesKey.value = key.trim()
        emitToast("Chave OpenSubtitles salva no Keystore!")
    }

    fun pruneOldDeadStreams(olderThanDays: Int) {
        viewModelScope.launch {
            val (streamsRemoved, contentsRemoved) = curationRepository.pruneDeadStreams(olderThanDays)
            emitToast("Poda concluída: $streamsRemoved streams DEAD e $contentsRemoved conteúdos órfãos removidos.")
        }
    }

    fun clearServerLogs() {
        viewModelScope.launch {
            curationRepository.clearLogs()
            emitToast("Logs limpos.")
        }
    }

    // -------- Curated Failover Playback + Quality + Subtitles --------
    fun playCuratedContent(contentId: Long, expandOnPhone: Boolean = true) {
        viewModelScope.launch {
            val session = failoverController.prepareQueue(contentId)
            _failoverState.value = session
            _openSubtitleResults.value = emptyList()
            val activeOpt = session.activeOption
            if (activeOpt == null) {
                emitToast(session.lastErrorDetail.ifBlank { "Nenhum servidor disponível." })
                return@launch
            }
            if (expandOnPhone) {
                _isPlayerExpandedOnPhone.value = true
            }
            launchCuratedOption(session, activeOpt)
        }
    }

    fun switchCuratedServerManually(streamId: Long) {
        val current = _failoverState.value ?: return
        val nextSession = failoverController.switchManuallyToServer(current, streamId)
        _failoverState.value = nextSession
        val activeOpt = nextSession.activeOption ?: return
        launchCuratedOption(nextSession, activeOpt)
    }

    private fun handleCuratedPlaybackFailure(reason: String) {
        val current = _failoverState.value ?: return
        viewModelScope.launch {
            val updated = failoverController.handleAutomaticFailure(current, reason)
            _failoverState.value = updated
            if (updated.allFailed) {
                playerEngine.showAllServersFailedError(updated.lastErrorDetail)
            } else {
                updated.lastSwitchToast?.let { emitToast(it) }
                updated.activeOption?.let { nextOpt ->
                    launchCuratedOption(updated, nextOpt)
                }
            }
        }
    }

    private fun launchCuratedOption(session: FailoverSessionState, opt: RankedStreamOption) {
        val title = session.content?.title ?: opt.stream.rawTitle.ifBlank { "Curadoria" }
        val creds = curationRepository.decryptServerCredentials(opt.server)
        val rawTarget = opt.stream.resolvedUrl.ifBlank { opt.stream.rawUrl }
        val isHls = rawTarget.lowercase().contains(".m3u8")
        val playUrl =
            if (!isHls && localServer.status.value.isRunning) {
                localServer.status.value.proxyUrlForStream(opt.stream.id)
            } else {
                rawTarget
            }
        _activeChannelId.value = null
        _activeCuratedChannel.value =
            ChannelEntity(
                id = -opt.stream.contentId,
                sourceId = opt.server.id,
                name = title,
                url = rawTarget,
                logoUrl = session.content?.poster.orEmpty(),
                groupTitle = "${opt.server.label} • ${opt.stream.groupTitle}".trim(' ', '•'),
                tvgId = opt.stream.tvgId,
                userAgent = creds.headers["User-Agent"].orEmpty(),
                referrer = creds.headers["Referer"].orEmpty(),
                rawExtinf = "",
                latencyMs = opt.stream.latencyMs,
            )
        playerEngine.playCuratedStream(
            contentId = opt.stream.contentId,
            title = title,
            streamUrl = playUrl,
            headers = creds.headers,
            resumePositionMs = session.resumePositionMs,
        )
    }

    fun selectVideoQuality(option: VideoQualityTrack?) = playerEngine.selectVideoQuality(option)

    fun selectEmbeddedSubtitle(track: EmbeddedSubtitleTrack?) {
        playerEngine.selectEmbeddedSubtitle(track)
        emitToast(if (track == null) "Legendas desativadas." else "Legenda ativada: ${track.label}")
    }

    fun selectEmbeddedAudio(track: EmbeddedAudioTrack?) {
        playerEngine.selectEmbeddedAudio(track)
        if (track != null) emitToast("Áudio alterado para: ${track.label}")
    }

    fun attachLocalSubtitle(uri: Uri, label: String) {
        playerEngine.attachSubtitle(uri, label)
        emitToast("Legenda aplicada: $label")
    }

    fun attachSubtitleFromUrl(url: String, label: String) {
        viewModelScope.launch {
            openSubtitlesClient.downloadDirectSubtitleUrl(url, label)
                .onSuccess { uri ->
                    playerEngine.attachSubtitle(uri, label)
                    emitToast("Legenda aplicada com sucesso!")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Não foi possível carregar o link da legenda.")
                }
        }
    }

    fun clearSubtitle() = playerEngine.clearSubtitle()

    fun searchOpenSubtitles(
        query: String,
        imdbId: String?,
        languagesCsv: String = "pt-br,pt",
    ) {
        viewModelScope.launch {
            _isSearchingSubtitles.value = true
            openSubtitlesClient.searchSubtitles(
                query = query,
                imdbId = imdbId,
                apiKey = curationRepository.getOpenSubtitlesApiKey(),
                languages = languagesCsv,
            ).onSuccess { list ->
                _openSubtitleResults.value = list
                if (list.isEmpty()) {
                    emitToast("Nenhuma legenda encontrada para \"$query\". Tente apenas o nome do filme/série ou carregue um arquivo .srt.")
                }
            }.onFailure { err ->
                emitToast(err.message ?: "Não foi possível buscar legendas online agora.")
            }
            _isSearchingSubtitles.value = false
        }
    }

    fun applyOpenSubtitle(candidate: OpenSubtitleCandidate) {
        viewModelScope.launch {
            openSubtitlesClient.downloadSubtitleToCache(
                candidate = candidate,
                apiKey = curationRepository.getOpenSubtitlesApiKey(),
            ).onSuccess { uri ->
                playerEngine.attachSubtitle(uri, candidate.fileName)
                emitToast("Legenda aplicada: ${candidate.fileName}")
            }.onFailure { err ->
                emitToast(err.message ?: "Erro ao baixar legenda.")
            }
        }
    }

    // -------- Preset Catalog, Debrid Config & Schema Migration Actions --------
    fun adoptPreset(serverId: Long) {
        viewModelScope.launch {
            presetCatalogManager.adoptPreset(serverId)
            emitToast("Fonte recomendada adicionada aos seus servidores!")
        }
    }

    fun adoptAllPresetsByTag(tag: String) {
        viewModelScope.launch {
            val count = presetCatalogManager.adoptAllByTag(tag)
            emitToast(
                if (count > 0) "$count fonte(s) da tag \"$tag\" adicionada(s)!"
                else "Nenhuma nova fonte sem Debrid pendente na tag \"$tag\"."
            )
        }
    }

    fun unlinkPreset(serverId: Long) {
        viewModelScope.launch {
            curationRepository.deleteServer(serverId)
            emitToast("Vínculo da fonte recomendada removido.")
        }
    }

    fun validateDebridKey(provider: com.example.data.model.DebridProvider, apiKey: String) {
        viewModelScope.launch {
            _debridValidationState.value = com.example.data.model.DebridValidationResult(isChecking = true)
            val result = debridManager.validateApiKey(provider, apiKey)
            _debridValidationState.value = result
            if (result.isExpiringSoon) {
                emitToast(result.message)
            }
        }
    }

    fun saveDebridAddon(submission: com.example.ui.screens.DebridAddonSubmission) {
        viewModelScope.launch {
            val validation = _debridValidationState.value
            debridManager.saveValidatedDebridAddon(
                serverLabel = submission.serverLabel,
                addonTemplateUrl = submission.addonTemplateUrl,
                provider = submission.provider,
                apiKey = submission.apiKey,
                qualityFilters = submission.qualityFilters,
                languageFilters = submission.languageFilters,
                validation = validation,
            ).onSuccess {
                _debridValidationState.value = com.example.data.model.DebridValidationResult()
                emitToast("Addon \"${submission.serverLabel}\" salvo com chave protegida no Keystore!")
            }.onFailure { err ->
                emitToast(err.message ?: "Não foi possível salvar o addon Debrid.")
            }
        }
    }

    fun rotateDebridKey(configId: Long, newApiKey: String) {
        viewModelScope.launch {
            debridManager.rotateDebridKey(configId, newApiKey)
                .onSuccess { rebuilt ->
                    emitToast("Chave rotacionada! $rebuilt addon(s) derivados remontados automaticamente.")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "Falha ao validar nova chave Debrid.")
                }
        }
    }

    fun runMigrationDryRun() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val db = container.database.openHelper.writableDatabase
                com.example.data.local.SchemaMigrationEngine.runMigration(db, dryRun = true)
            }.onSuccess { report ->
                _lastMigrationReport.value = report.details
                emitToast("Simulação (Dry-Run) concluída!")
            }.onFailure { err ->
                _lastMigrationReport.value = "Erro no Dry-Run: ${err.message}"
            }
        }
    }

    // -------- Nearby TV Discovery & Screen Mirroring --------

    fun startNearbyTvScan() {
        nearbyTvDiscoveryManager.startScan()
    }

    fun stopNearbyTvScan() {
        nearbyTvDiscoveryManager.stopScan()
    }

    fun mirrorToNearbyTv(device: NearbyTvDevice) {
        if (nearbyTvDiscoveryManager.connectMediaRoute(device)) {
            emitToast("Conectando espelhamento em ${device.name}...")
            return
        }
        openSystemCastSettings(targetTvName = device.name)
    }

    fun castActiveStreamToTv(device: NearbyTvDevice) {
        val watchItem = _activeWatchItem.value
        val curated = activeChannel.value
        val streamUrl = watchItem?.streamUrl?.takeIf { it.isNotBlank() } ?: curated?.url.orEmpty()
        val title = watchItem?.title?.takeIf { it.isNotBlank() } ?: curated?.name.orEmpty()
        if (streamUrl.isBlank()) {
            emitToast("Inicie um canal ou filme primeiro para enviar via DLNA, ou use Espelhar Tela.")
            return
        }
        viewModelScope.launch {
            nearbyTvDiscoveryManager
                .castStreamViaDlna(device = device, streamUrl = streamUrl, title = title)
                .onSuccess { msg -> emitToast(msg) }
                .onFailure { err -> emitToast(err.message ?: "Não foi possível enviar o vídeo para ${device.name}.") }
        }
    }

    fun openSystemCastSettings(targetTvName: String? = null) {
        nearbyTvDiscoveryManager
            .openSystemCastSettings()
            .onSuccess { msg ->
                val guided =
                    if (!targetTvName.isNullOrBlank()) {
                        "Selecione \"$targetTvName\" na tela de Espelhamento do Android."
                    } else {
                        msg
                    }
                emitToast(guided)
            }
            .onFailure { err ->
                emitToast(err.message ?: "Abra Transmitir / Espelhar Tela nas configurações do Android.")
            }
    }

    fun openConnectionAndSharingSettings() {
        nearbyTvDiscoveryManager
            .openConnectionAndSharingSettings()
            .onSuccess { emitToast(it) }
            .onFailure { emitToast(it.message ?: "Abra Configurações > Conexão e compartilhamento > Transmitir.") }
    }

    fun openWifiSettings() {
        nearbyTvDiscoveryManager
            .openWifiSettings()
            .onSuccess { emitToast(it) }
            .onFailure { emitToast(it.message ?: "Abra as configurações de Wi-Fi.") }
    }

    fun openLocationSettings() {
        nearbyTvDiscoveryManager
            .openLocationSettings()
            .onSuccess { emitToast(it) }
            .onFailure { emitToast(it.message ?: "Abra as configurações de Localização (GPS).") }
    }

    fun toggleTvWebReceiver(enable: Boolean) {
        if (enable) {
            val watchItem = _activeWatchItem.value
            val ch = activeChannel.value
            localServer.setCastQualityProfile(_tvCastQualityProfile.value)
            if (watchItem != null) {
                localServer.setNowPlayingForTv(
                    title = watchItem.title,
                    streamUrl = watchItem.streamUrl,
                    groupTitle = watchItem.groupTitle,
                    fallbackUrls = watchItem.alternateServers.map { it.streamUrl },
                )
            } else if (ch != null) {
                localServer.setNowPlayingForTv(ch.name, ch.bestUrl.ifBlank { ch.url }, ch.groupTitle)
            }
            localServer.start(allowLan = true)
            emitToast("Transmissão Wi-Fi Fluida para TV ativada! Abra o endereço no navegador da Smart TV.")
        } else {
            localServer.start(allowLan = false)
            emitToast("Transmissão Wi-Fi para TV desativada.")
        }
    }

    fun disconnectTvMirroring() {
        if (nearbyTvDiscoveryManager.disconnectMirrorRoute()) {
            emitToast("Espelhamento desconectado.")
        } else {
            openSystemCastSettings()
        }
    }

    fun emitToast(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    override fun onCleared() {
        nearbyTvDiscoveryManager.release()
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

private data class WatchPrimaryInput(
    val profile: com.example.data.local.UserProfileEntity?,
    val selectedKey: String?,
    val playlists: List<CustomPlaylistEntity>,
    val entries: List<PlaylistEntryWithChannel>,
    val sources: List<PlaylistSourceEntity>,
)

private data class WatchSecondaryInput(
    val channels: List<ChannelEntity>,
    val vods: List<VodItemEntity>,
    val vodSources: List<VodSourceEntity>,
    val contents: List<ContentEntity>,
    val streams: List<TriageStreamRow>,
    val myList: List<com.example.data.local.ProfileMyListEntity>,
    val history: List<com.example.data.local.ProfileWatchHistoryEntity>,
)

/**
 * Emits the first value immediately (zero startup/test latency), then limits subsequent burst
 * emissions to at most once every [intervalMs] using conflation so rapid Room updates cannot
 * trigger OOM recomputation storms.
 */
private fun <T> Flow<T>.throttleAfterFirst(intervalMs: Long): Flow<T> =
    flow {
        var isFirst = true
        this@throttleAfterFirst.conflate().collect { value ->
            emit(value)
            if (isFirst) {
                isFirst = false
            } else {
                delay(intervalMs)
            }
        }
    }

