package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import com.example.ui.icons.AppIcons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.PlayerPanel
import com.example.ui.components.tvFocusRing
import com.example.ui.screens.CatalogScreen
import com.example.ui.screens.ChannelsScreen
import com.example.ui.screens.ImportScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.VodScreen
import com.example.ui.state.AppTab
import com.example.ui.state.CatalogUiState
import com.example.ui.state.MinhaTvViewModel
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MinhaTvApp(
    viewModel: MinhaTvViewModel = viewModel(factory = MinhaTvViewModel.Factory),
) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val refreshingSourceId by viewModel.refreshingSourceId.collectAsStateWithLifecycle()
    val lastImportSummary by viewModel.lastImportSummary.collectAsStateWithLifecycle()

    val filteredChannels by viewModel.filteredChannels.collectAsStateWithLifecycle()
    val totalChannelCount by viewModel.totalChannelCount.collectAsStateWithLifecycle()
    val curationCounts by viewModel.curationCounts.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val activeChannel by viewModel.activeChannel.collectAsStateWithLifecycle()
    val playerUiState by viewModel.playerUiState.collectAsStateWithLifecycle()
    val isPlayerExpandedOnPhone by viewModel.isPlayerExpandedOnPhone.collectAsStateWithLifecycle()
    val isFullscreenPlayer by viewModel.isFullscreenPlayer.collectAsStateWithLifecycle()

    val customPlaylists by viewModel.customPlaylists.collectAsStateWithLifecycle()
    val playlistCounts by viewModel.playlistCounts.collectAsStateWithLifecycle()
    val targetCurationPlaylistId by viewModel.targetCurationPlaylistId.collectAsStateWithLifecycle()
    val selectedCustomPlaylistId by viewModel.selectedCustomPlaylistId.collectAsStateWithLifecycle()
    val selectedPlaylistEntries by viewModel.selectedPlaylistEntries.collectAsStateWithLifecycle()
    val batchProgress by viewModel.batchProgress.collectAsStateWithLifecycle()
    val localServerStatus by viewModel.localServerStatus.collectAsStateWithLifecycle()
    val catalogState by viewModel.catalogState.collectAsStateWithLifecycle()

    val vodSources by viewModel.vodSources.collectAsStateWithLifecycle()
    val allVodItems by viewModel.allVodItems.collectAsStateWithLifecycle()
    val filteredVodItems by viewModel.filteredVodItems.collectAsStateWithLifecycle()
    val vodCategories by viewModel.vodCategories.collectAsStateWithLifecycle()
    val vodFilterState by viewModel.vodFilterState.collectAsStateWithLifecycle()
    val selectedVodIds by viewModel.selectedVodIds.collectAsStateWithLifecycle()
    val isImportingVod by viewModel.isImportingVod.collectAsStateWithLifecycle()
    val refreshingVodSourceId by viewModel.refreshingVodSourceId.collectAsStateWithLifecycle()
    val lastVodImportSummary by viewModel.lastVodImportSummary.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        var activeSnackbarJob: Job? = null
        viewModel.snackbarMessages.collect { message ->
            activeSnackbarJob?.cancel()
            snackbarHostState.currentSnackbarData?.dismiss()
            activeSnackbarJob = launch {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    // Handle Back button when fullscreen or phone player overlay is active
    BackHandler(enabled = isFullscreenPlayer || isPlayerExpandedOnPhone) {
        if (isFullscreenPlayer) {
            viewModel.setFullscreenPlayer(false)
        } else if (isPlayerExpandedOnPhone) {
            viewModel.closePhonePlayer()
        }
    }

    // Keyboard & Remote Control shortcuts (only unconsumed key events so TextFields remain free to type)
    val rootKeyModifier =
        Modifier.onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || activeChannel == null) return@onKeyEvent false
            when (event.key) {
                Key.Spacebar, Key.MediaPlayPause -> {
                    viewModel.playerEngine.togglePlayPause()
                    true
                }
                Key.A -> {
                    viewModel.confirmWorkingAndAdd()
                    true
                }
                Key.X -> {
                    viewModel.markNotWorkingAndNext()
                    true
                }
                Key.P -> {
                    viewModel.skipCurrentChannel()
                    true
                }
                Key.N, Key.MediaNext -> {
                    viewModel.playNextChannel()
                    true
                }
                Key.MediaPrevious -> {
                    viewModel.playPreviousChannel()
                    true
                }
                Key.F -> {
                    viewModel.setFullscreenPlayer(!isFullscreenPlayer)
                    true
                }
                Key.M -> {
                    viewModel.playerEngine.toggleMute()
                    true
                }
                Key.L -> {
                    activeChannel?.let { viewModel.toggleFavorite(it) }
                    true
                }
                Key.Escape, Key.Back -> {
                    if (isFullscreenPlayer) {
                        viewModel.setFullscreenPlayer(false)
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

    if (isFullscreenPlayer && activeChannel != null) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(ObsidianBg)
                    .then(rootKeyModifier),
        ) {
            PlayerPanel(
                channel = activeChannel,
                playerEngine = viewModel.playerEngine,
                playerUiState = playerUiState,
                customPlaylists = customPlaylists,
                targetPlaylistId = targetCurationPlaylistId,
                isFullscreen = true,
                showCloseButton = true,
                showKeyboardLegend = false,
                onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                onConfirmWorkingAndAdd = viewModel::confirmWorkingAndAdd,
                onMarkNotWorkingAndNext = viewModel::markNotWorkingAndNext,
                onSkip = viewModel::skipCurrentChannel,
                onNext = viewModel::playNextChannel,
                onToggleFavorite = viewModel::toggleFavorite,
                onToggleFullscreen = { viewModel.setFullscreenPlayer(false) },
                onClose = { viewModel.setFullscreenPlayer(false) },
                onCopyFeedback = viewModel::emitToast,
            )
        }
        return
    }

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .then(rootKeyModifier),
    ) {
        val isWideLayout = maxWidth >= 840.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        modifier = Modifier.padding(12.dp),
                        action = {
                            TextButton(
                                onClick = { data.dismiss() },
                                modifier = Modifier.testTag("snackbar_dismiss_button"),
                            ) {
                                Text("OK", color = ElectricCyan)
                            }
                        },
                    ) {
                        Text(data.visuals.message)
                    }
                }
            },
            topBar = {
                if (!isWideLayout && !(isPlayerExpandedOnPhone && activeChannel != null)) {
                    TopAppBar(
                        title = {
                            Row {
                                Text(
                                    text = "Minha ",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "TV",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        },
                        colors =
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = ObsidianBg,
                                titleContentColor = TextPrimary,
                            ),
                    )
                }
            },
            bottomBar = {
                if (!isWideLayout) {
                    NavigationBar(containerColor = SlateSurface) {
                        AppTab.entries.forEach { tab ->
                            val icon = tabIcon(tab)
                            NavigationBarItem(
                                selected = selectedTab == tab,
                                onClick = {
                                    viewModel.selectTab(tab)
                                    if (isPlayerExpandedOnPhone && tab != AppTab.CHANNELS && tab != AppTab.VOD) {
                                        viewModel.closePhonePlayer()
                                    }
                                },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.tvFocusRing().testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            if (isWideLayout) {
                // Wide / PC / Tablet / Landscape Layout: NavigationRail + List Left + Player Right
                Row(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                ) {
                    NavigationRail(
                        containerColor = SlateSurface,
                        header = {
                            Text(
                                text = "TV",
                                style = MaterialTheme.typography.titleLarge,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        },
                    ) {
                        AppTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(tabIcon(tab), contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.tvFocusRing().testTag("rail_${tab.name.lowercase()}"),
                            )
                        }
                    }

                    // Left Pane (Import / Channels / My Lists)
                    Box(
                        modifier = Modifier.weight(0.45f).fillMaxHeight(),
                    ) {
                        TabContent(
                            selectedTab = selectedTab,
                            viewModel = viewModel,
                            sources = sources,
                            isImporting = isImporting,
                            refreshingSourceId = refreshingSourceId,
                            lastImportSummary = lastImportSummary,
                            filteredChannels = filteredChannels,
                            totalChannelCount = totalChannelCount,
                            curationCounts = curationCounts,
                            groups = groups,
                            filterState = filterState,
                            activeChannelId = activeChannel?.id,
                            customPlaylists = customPlaylists,
                            playlistCounts = playlistCounts,
                            selectedCustomPlaylistId = selectedCustomPlaylistId,
                            selectedPlaylistEntries = selectedPlaylistEntries,
                            batchProgress = batchProgress,
                            localServerStatus = localServerStatus,
                            catalogState = catalogState,
                            vodSources = vodSources,
                            vodItems = filteredVodItems,
                            totalVodCount = allVodItems.size,
                            vodCategories = vodCategories,
                            vodFilterState = vodFilterState,
                            selectedVodIds = selectedVodIds,
                            isImportingVod = isImportingVod,
                            refreshingVodSourceId = refreshingVodSourceId,
                            lastVodImportSummary = lastVodImportSummary,
                            expandPlayerOnPhone = false,
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    // Right Pane: Persistent Player + Curation Panel
                    Box(
                        modifier = Modifier.weight(0.55f).fillMaxHeight().padding(end = 12.dp, top = 8.dp, bottom = 8.dp),
                    ) {
                        PlayerPanel(
                            channel = activeChannel,
                            playerEngine = viewModel.playerEngine,
                            playerUiState = playerUiState,
                            customPlaylists = customPlaylists,
                            targetPlaylistId = targetCurationPlaylistId,
                            isFullscreen = false,
                            showCloseButton = false,
                            showKeyboardLegend = true,
                            onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                            onConfirmWorkingAndAdd = viewModel::confirmWorkingAndAdd,
                            onMarkNotWorkingAndNext = viewModel::markNotWorkingAndNext,
                            onSkip = viewModel::skipCurrentChannel,
                            onNext = viewModel::playNextChannel,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onToggleFullscreen = { viewModel.setFullscreenPlayer(true) },
                            onClose = {},
                            onCopyFeedback = viewModel::emitToast,
                        )
                    }
                }
            } else {
                // Phone / Compact Layout
                Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (isPlayerExpandedOnPhone && activeChannel != null) {
                        PlayerPanel(
                            channel = activeChannel,
                            playerEngine = viewModel.playerEngine,
                            playerUiState = playerUiState,
                            customPlaylists = customPlaylists,
                            targetPlaylistId = targetCurationPlaylistId,
                            isFullscreen = false,
                            showCloseButton = true,
                            showKeyboardLegend = false,
                            onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                            onConfirmWorkingAndAdd = viewModel::confirmWorkingAndAdd,
                            onMarkNotWorkingAndNext = viewModel::markNotWorkingAndNext,
                            onSkip = viewModel::skipCurrentChannel,
                            onNext = viewModel::playNextChannel,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onToggleFullscreen = { viewModel.setFullscreenPlayer(true) },
                            onClose = viewModel::closePhonePlayer,
                            onCopyFeedback = viewModel::emitToast,
                            modifier = Modifier.fillMaxWidth().weight(0.56f).padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                    }

                    Box(modifier = Modifier.fillMaxWidth().weight(if (isPlayerExpandedOnPhone && activeChannel != null) 0.44f else 1f)) {
                        TabContent(
                            selectedTab = selectedTab,
                            viewModel = viewModel,
                            sources = sources,
                            isImporting = isImporting,
                            refreshingSourceId = refreshingSourceId,
                            lastImportSummary = lastImportSummary,
                            filteredChannels = filteredChannels,
                            totalChannelCount = totalChannelCount,
                            curationCounts = curationCounts,
                            groups = groups,
                            filterState = filterState,
                            activeChannelId = activeChannel?.id,
                            customPlaylists = customPlaylists,
                            playlistCounts = playlistCounts,
                            selectedCustomPlaylistId = selectedCustomPlaylistId,
                            selectedPlaylistEntries = selectedPlaylistEntries,
                            batchProgress = batchProgress,
                            localServerStatus = localServerStatus,
                            catalogState = catalogState,
                            vodSources = vodSources,
                            vodItems = filteredVodItems,
                            totalVodCount = allVodItems.size,
                            vodCategories = vodCategories,
                            vodFilterState = vodFilterState,
                            selectedVodIds = selectedVodIds,
                            isImportingVod = isImportingVod,
                            refreshingVodSourceId = refreshingVodSourceId,
                            lastVodImportSummary = lastVodImportSummary,
                            expandPlayerOnPhone = true,
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab) =
    when (tab) {
        AppTab.IMPORT -> AppIcons.CloudDownload
        AppTab.CHANNELS -> AppIcons.LiveTv
        AppTab.VOD -> AppIcons.VideoLibrary
        AppTab.CATALOG -> AppIcons.Movie
        AppTab.PLAYLISTS -> AppIcons.FeaturedPlayList
    }

@Composable
private fun TabContent(
    selectedTab: AppTab,
    viewModel: MinhaTvViewModel,
    sources: List<com.example.data.local.PlaylistSourceEntity>,
    isImporting: Boolean,
    refreshingSourceId: Long?,
    lastImportSummary: com.example.data.repository.ImportSummary?,
    filteredChannels: List<com.example.data.local.ChannelEntity>,
    totalChannelCount: Int,
    curationCounts: com.example.ui.state.CurationCounts,
    groups: List<String>,
    filterState: com.example.ui.state.ChannelsFilterState,
    activeChannelId: Long?,
    customPlaylists: List<com.example.data.local.CustomPlaylistEntity>,
    playlistCounts: Map<Long, Int>,
    selectedCustomPlaylistId: Long?,
    selectedPlaylistEntries: List<com.example.data.local.PlaylistEntryWithChannel>,
    batchProgress: com.example.domain.BatchTestProgress,
    localServerStatus: com.example.domain.LocalServerStatus,
    catalogState: CatalogUiState,
    vodSources: List<com.example.data.local.VodSourceEntity>,
    vodItems: List<com.example.data.local.VodItemEntity>,
    totalVodCount: Int,
    vodCategories: List<String>,
    vodFilterState: com.example.ui.state.VodFilterState,
    selectedVodIds: Set<Long>,
    isImportingVod: Boolean,
    refreshingVodSourceId: Long?,
    lastVodImportSummary: com.example.data.repository.TvRepository.VodImportSummary?,
    expandPlayerOnPhone: Boolean,
) {
    when (selectedTab) {
        AppTab.IMPORT ->
            ImportScreen(
                sources = sources,
                isImporting = isImporting,
                refreshingSourceId = refreshingSourceId,
                lastImportSummary = lastImportSummary,
                onImportUrl = viewModel::importFromUrl,
                onImportFile = viewModel::importFromFileUri,
                onImportText = viewModel::importFromText,
                onRefreshSource = viewModel::refreshSource,
                onToggleAutoUpdate = viewModel::toggleSourceAutoUpdate,
                onDeleteSource = viewModel::deleteSource,
                onOpenSource = viewModel::openSourceForCuration,
            )

        AppTab.CHANNELS ->
            ChannelsScreen(
                channels = filteredChannels,
                totalChannelCount = totalChannelCount,
                sources = sources,
                curationCounts = curationCounts,
                groups = groups,
                filterState = filterState,
                activeChannelId = activeChannelId,
                customPlaylists = customPlaylists,
                playlistCounts = playlistCounts,
                batchProgress = batchProgress,
                onSearchChange = viewModel::updateSearchQuery,
                onSelectSource = viewModel::selectSourceFilter,
                onSelectGroup = viewModel::selectGroupFilter,
                onSelectStatus = viewModel::selectStatusFilter,
                onSelectCuration = viewModel::selectCurationFilter,
                onSetChannelCuration = viewModel::setChannelCuration,
                onToggleFavorites = viewModel::toggleFavoritesFilter,
                onToggleHideDangerous = viewModel::toggleHideDangerousFilter,
                onToggleSortByScore = viewModel::toggleSortByScore,
                onClearFilters = viewModel::clearAllFilters,
                onPlayChannel = { ch -> viewModel.playChannel(ch, expandOnPhone = expandPlayerOnPhone) },
                onToggleFavorite = viewModel::toggleFavorite,
                onAddChannelToPlaylist = viewModel::addChannelToPlaylist,
                onCreatePlaylistAndAdd = viewModel::createPlaylistAndAddChannel,
                onStartBatchTest = viewModel::startBatchTest,
                onToggleBatchPause = viewModel::toggleBatchPause,
                onCancelBatchTest = viewModel::cancelBatchTest,
                onGoToImport = { viewModel.selectTab(AppTab.IMPORT) },
                onToast = viewModel::emitToast,
            )

        AppTab.VOD ->
            VodScreen(
                vodSources = vodSources,
                vodItems = vodItems,
                totalVodCount = totalVodCount,
                categories = vodCategories,
                filterState = vodFilterState,
                selectedIds = selectedVodIds,
                isImporting = isImportingVod,
                refreshingSourceId = refreshingVodSourceId,
                lastImportSummary = lastVodImportSummary,
                customPlaylists = customPlaylists,
                playlistCounts = playlistCounts,
                onImportVodUrl = viewModel::importVodFromUrl,
                onImportVodText = viewModel::importVodFromText,
                onRefreshVodSource = viewModel::refreshVodSource,
                onDeleteVodSource = viewModel::deleteVodSource,
                onSearchChange = viewModel::updateVodSearchQuery,
                onSelectMediaType = viewModel::selectVodMediaType,
                onToggleOnlyDirect = viewModel::toggleVodOnlyDirect,
                onSelectCategory = viewModel::selectVodCategory,
                onClearFilters = viewModel::clearVodFilters,
                onToggleSelectVod = viewModel::toggleVodSelection,
                onSelectAllVisible = viewModel::selectAllVisibleVods,
                onClearSelection = viewModel::clearVodSelection,
                onPlayVod = { vod -> viewModel.playVodItem(vod, expandOnPhone = expandPlayerOnPhone) },
                onAddVodToPlaylist = viewModel::addSingleVodToPlaylist,
                onCreatePlaylistAndAddSingleVod = viewModel::createPlaylistAndAddSingleVod,
                onAddSelectedToPlaylist = viewModel::addSelectedVodsToPlaylist,
                onCreatePlaylistWithSelected = viewModel::createPlaylistAndAddSelectedVods,
                onExportSelectedM3u = viewModel::exportSelectedVodsM3uToUri,
                onToast = viewModel::emitToast,
            )

        AppTab.CATALOG ->
            CatalogScreen(
                isConfigured = catalogState.isConfigured,
                section = catalogState.section,
                searchQuery = catalogState.searchQuery,
                items = catalogState.items,
                isLoading = catalogState.isLoading,
                errorMessage = catalogState.errorMessage,
                selectedItem = catalogState.selectedItem,
                watchProviders = catalogState.watchProviders,
                isLoadingProviders = catalogState.isLoadingProviders,
                onSelectSection = viewModel::selectCatalogSection,
                onSearchQueryChange = viewModel::updateCatalogSearchQuery,
                onSubmitSearch = viewModel::submitCatalogSearch,
                onSelectItem = viewModel::selectCatalogItem,
                onDismissItem = viewModel::dismissCatalogItem,
                onSearchInMyChannels = viewModel::searchTitleInMyChannels,
            )

        AppTab.PLAYLISTS ->
            PlaylistsScreen(
                playlists = customPlaylists,
                playlistCounts = playlistCounts,
                selectedPlaylistId = selectedCustomPlaylistId,
                entries = selectedPlaylistEntries,
                localServerStatus = localServerStatus,
                onSelectPlaylist = viewModel::selectCustomPlaylist,
                onCreatePlaylist = viewModel::createPlaylist,
                onCreateFromFavorites = viewModel::createPlaylistFromFavorites,
                onCreateCleanPlaylist = viewModel::createCleanPlaylistFromBest,
                onSetPlaylistEpgUrl = viewModel::setPlaylistEpgUrl,
                onRenamePlaylist = viewModel::renamePlaylist,
                onDeletePlaylist = viewModel::deletePlaylist,
                onAddDivision = viewModel::addDivisionToPlaylist,
                onRemoveDivision = viewModel::removeDivisionFromPlaylist,
                onMoveEntryToDivision = viewModel::moveEntryToDivision,
                onGroupByDivision = viewModel::groupPlaylistByDivision,
                onPlayEntry = { entry ->
                    val ch = filteredChannels.firstOrNull { it.id == entry.channelId }
                    if (ch != null) {
                        viewModel.playChannel(ch, expandOnPhone = expandPlayerOnPhone)
                    } else {
                        viewModel.playChannel(
                            com.example.data.local.ChannelEntity(
                                id = entry.channelId,
                                sourceId = 0L,
                                name = entry.customName,
                                url = entry.url,
                                logoUrl = entry.customLogoUrl,
                                groupTitle = entry.customGroup,
                                tvgId = entry.tvgId,
                                userAgent = entry.userAgent,
                                referrer = entry.referrer,
                                rawExtinf = "",
                                status = entry.status,
                                statusReason = entry.statusReason,
                                latencyMs = entry.latencyMs,
                                securityLevel = entry.securityLevel,
                                securitySummary = entry.securitySummary,
                                isFavorite = entry.isFavorite,
                            ),
                            expandOnPhone = expandPlayerOnPhone,
                        )
                    }
                },
                onEditEntry = viewModel::updatePlaylistEntry,
                onRemoveEntry = viewModel::removeEntryFromPlaylist,
                onReorderEntries = viewModel::reorderPlaylistEntries,
                onRemoveDuplicates = viewModel::removeDuplicates,
                onExportM3uToUri = viewModel::exportPlaylistToUri,
                onLinkAutoSyncUri = viewModel::linkAutoSyncUri,
                onUnlinkAutoSyncUri = viewModel::unlinkAutoSyncUri,
                onGetPlaylistM3uText = viewModel::getPlaylistM3uText,
                onExportBackupJson = viewModel::exportBackupToUri,
                onRestoreBackupJson = viewModel::restoreBackupFromUri,
                onToggleLocalServer = viewModel::toggleLocalServer,
                onToggleLanServer = viewModel::setLocalServerAllowLan,
                onSetChannelCuration = viewModel::setChannelCuration,
                onToast = viewModel::emitToast,
            )
    }
}
