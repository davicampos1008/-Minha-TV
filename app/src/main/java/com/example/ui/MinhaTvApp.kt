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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.domain.WatchMediaCategory
import com.example.domain.WatchSection
import com.example.ui.components.AdminLateralDrawerSheet
import com.example.ui.components.CinemaPlayerOverlay
import com.example.ui.components.PlayerPanel
import com.example.ui.components.TvMirroringDialog
import com.example.ui.components.UpdateCenterDialog
import com.example.ui.components.UpdateNotificationBanner
import com.example.ui.components.tvFocusRing
import com.example.ui.icons.AppIcons
import com.example.ui.screens.CatalogScreen
import com.example.ui.screens.ChannelsScreen
import com.example.ui.screens.CurationStudioScreen
import com.example.ui.screens.ImportScreen
import com.example.ui.screens.NetflixWatchScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.ProfilePickerScreen
import com.example.ui.screens.ProfilePinDialog
import com.example.ui.screens.VodScreen
import com.example.ui.state.AppMode
import com.example.ui.state.AppTab
import com.example.ui.state.CatalogUiState
import com.example.ui.state.MinhaTvViewModel
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.auth.auth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MinhaTvApp(
    viewModel: MinhaTvViewModel = viewModel(factory = MinhaTvViewModel.Factory),
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isRobolectric = remember { android.os.Build.FINGERPRINT == "robolectric" }
    val signedInUid by viewModel.signedInUserUid.collectAsStateWithLifecycle()
    val signedInEmail by viewModel.signedInUserEmail.collectAsStateWithLifecycle()
    val signedInName by viewModel.signedInUserName.collectAsStateWithLifecycle()
    val isOwnerAdminAccount by viewModel.isOwnerAdminAccount.collectAsStateWithLifecycle()
    val cloudSyncStatus by viewModel.cloudSyncStatus.collectAsStateWithLifecycle()
    val isCatalogWarmLoading by viewModel.isCatalogWarmLoading.collectAsStateWithLifecycle()

    // Enforce Google Sign-In Gate on real Android devices before accessing Cloud Sync / Firestore
    if (!isRobolectric && signedInUid == null) {
        com.example.ui.auth.AuthScreen(
            onSignedIn = {
                val user = runCatching { com.google.firebase.Firebase.auth.currentUser }.getOrNull()
                viewModel.onAuthUserChanged(user)
            },
        )
        return
    }

    androidx.compose.runtime.key(signedInUid ?: "local_test_session") {
        AuthenticatedMinhaTvContent(
            viewModel = viewModel,
            signedInEmail = signedInEmail,
            signedInName = signedInName,
            isOwnerAdminAccount = isOwnerAdminAccount,
            cloudSyncStatus = cloudSyncStatus,
            isCatalogWarmLoading = isCatalogWarmLoading,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedMinhaTvContent(
    viewModel: MinhaTvViewModel,
    signedInEmail: String?,
    signedInName: String?,
    isOwnerAdminAccount: Boolean,
    cloudSyncStatus: String,
    isCatalogWarmLoading: Boolean,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appMode by viewModel.appMode.collectAsStateWithLifecycle()
    val showProfilePicker by viewModel.showProfilePicker.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()
    val watchSection by viewModel.watchSection.collectAsStateWithLifecycle()
    val selectedWatchCategory by viewModel.selectedWatchCategory.collectAsStateWithLifecycle()
    val watchSearchQuery by viewModel.watchSearchQuery.collectAsStateWithLifecycle()
    val netflixCatalog by viewModel.netflixCatalog.collectAsStateWithLifecycle()
    val activeWatchItem by viewModel.activeWatchItem.collectAsStateWithLifecycle()
    val isCinemaPlayerOpen by viewModel.isCinemaPlayerOpen.collectAsStateWithLifecycle()
    val watchDetailState by viewModel.watchDetailState.collectAsStateWithLifecycle()
    val parentalControlEnabled by viewModel.parentalControlEnabled.collectAsStateWithLifecycle()
    val hasParentalPin by viewModel.hasParentalPin.collectAsStateWithLifecycle()
    val isParentalUnlockedSession by viewModel.isParentalUnlockedSession.collectAsStateWithLifecycle()
    val preferredQuality by viewModel.preferredQuality.collectAsStateWithLifecycle()
    val preferredAudioLang by viewModel.preferredAudioLang.collectAsStateWithLifecycle()
    val onlyFunctionalDefault by viewModel.onlyFunctionalDefault.collectAsStateWithLifecycle()
    val autoPlayNext by viewModel.autoPlayNext.collectAsStateWithLifecycle()
    val lowBandwidthFluidMode by viewModel.lowBandwidthFluidMode.collectAsStateWithLifecycle()
    val tvCastQualityProfile by viewModel.tvCastQualityProfile.collectAsStateWithLifecycle()

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val sources by viewModel.sources.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val refreshingSourceId by viewModel.refreshingSourceId.collectAsStateWithLifecycle()
    val lastImportSummary by viewModel.lastImportSummary.collectAsStateWithLifecycle()
    val batchLinkImportProgress by viewModel.batchLinkImportProgress.collectAsStateWithLifecycle()

    val filteredChannels by viewModel.filteredChannels.collectAsStateWithLifecycle()
    val allImportedChannels by viewModel.allImportedChannels.collectAsStateWithLifecycle()
    val testingChannelIds by viewModel.testingChannelIds.collectAsStateWithLifecycle()
    val totalChannelCount by viewModel.totalChannelCount.collectAsStateWithLifecycle()
    val curationCounts by viewModel.curationCounts.collectAsStateWithLifecycle()
    val languageCounts by viewModel.languageCounts.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val activeChannel by viewModel.activeChannel.collectAsStateWithLifecycle()
    val playerUiState by viewModel.playerUiState.collectAsStateWithLifecycle()
    val isPlayerExpandedOnPhone by viewModel.isPlayerExpandedOnPhone.collectAsStateWithLifecycle()
    val isFullscreenPlayer by viewModel.isFullscreenPlayer.collectAsStateWithLifecycle()

    val customPlaylists by viewModel.customPlaylists.collectAsStateWithLifecycle()
    val playlistCounts by viewModel.playlistCounts.collectAsStateWithLifecycle()
    val targetCurationPlaylistId by viewModel.targetCurationPlaylistId.collectAsStateWithLifecycle()
    val targetCurationDivision by viewModel.targetCurationDivision.collectAsStateWithLifecycle()
    val targetPlaylistAvailableDivisions by viewModel.targetPlaylistAvailableDivisions.collectAsStateWithLifecycle()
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
    val isLoadingMoreVod by viewModel.isLoadingMoreVod.collectAsStateWithLifecycle()
    val refreshingVodSourceId by viewModel.refreshingVodSourceId.collectAsStateWithLifecycle()
    val lastVodImportSummary by viewModel.lastVodImportSummary.collectAsStateWithLifecycle()
    val updateUiState by viewModel.updateUiState.collectAsStateWithLifecycle()
    val tvMirroringState by viewModel.tvMirroringState.collectAsStateWithLifecycle()
    val failoverState by viewModel.failoverState.collectAsStateWithLifecycle()
    val openSubtitleResults by viewModel.openSubtitleResults.collectAsStateWithLifecycle()
    val isSearchingSubtitles by viewModel.isSearchingSubtitles.collectAsStateWithLifecycle()

    var showUpdateDialog by remember { mutableStateOf(false) }
    var showTvMirrorDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var pendingAdminTabAfterPin by remember { mutableStateOf<AppTab?>(null) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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

    if (showSettingsDialog) {
        com.example.ui.components.SettingsAndAccountSheet(
            userName = signedInName,
            userEmail = signedInEmail,
            isOwnerAdmin = isOwnerAdminAccount,
            cloudSyncStatus = cloudSyncStatus,
            activeProfile = activeProfile,
            availablePlaylists = netflixCatalog.availablePlaylists,
            activePlaylistKey = netflixCatalog.activePlaylist?.key,
            parentalEnabled = parentalControlEnabled,
            hasParentalPin = hasParentalPin,
            isParentalUnlocked = isParentalUnlockedSession,
            preferredQuality = preferredQuality,
            preferredAudioLang = preferredAudioLang,
            onlyFunctionalDefault = onlyFunctionalDefault,
            autoPlayNext = autoPlayNext,
            lowBandwidthFluidMode = lowBandwidthFluidMode,
            tvCastQualityProfile = tvCastQualityProfile,
            hasUpdateAvailable = updateUiState.availableUpdate != null,
            onSelectPlaylist = { key -> viewModel.selectSingleWatchPlaylist(key) },
            onOpenProfilePicker = {
                showSettingsDialog = false
                viewModel.openProfilePicker()
            },
            onSyncNow = viewModel::syncNowToCloud,
            onSignOut = {
                showSettingsDialog = false
                coroutineScope.launch {
                    com.example.ui.auth.GoogleSignInHelper.signOutWithCleanup(context)
                    viewModel.onAuthUserChanged(null)
                }
            },
            onSetParentalPin = viewModel::setParentalPin,
            onToggleParentalControl = viewModel::toggleParentalControl,
            onLockParentalSession = viewModel::lockParentalSession,
            onUpdatePreferredQuality = viewModel::updatePreferredQuality,
            onUpdatePreferredAudioLang = viewModel::updatePreferredAudioLang,
            onUpdateOnlyFunctionalDefault = viewModel::updateOnlyFunctionalDefault,
            onUpdateAutoPlayNext = viewModel::updateAutoPlayNext,
            onUpdateLowBandwidthFluidMode = viewModel::updateLowBandwidthFluidMode,
            onSetTvCastQualityProfile = viewModel::setTvCastQualityProfile,
            onOpenTvMirroring = { showTvMirrorDialog = true },
            onOpenUpdates = {
                showUpdateDialog = true
                if (!updateUiState.isChecking && !updateUiState.isDownloading && updateUiState.availableUpdate == null) {
                    viewModel.checkForAppUpdates(manual = true)
                }
            },
            onDismiss = { showSettingsDialog = false },
        )
    }

    if (showUpdateDialog) {
        UpdateCenterDialog(
            state = updateUiState,
            onScanNow = { viewModel.checkForAppUpdates(manual = true) },
            onSaveRepoAndScan = viewModel::saveUpdateRepoAndScan,
            onDownloadAndInstall = viewModel::downloadAndInstallAppUpdate,
            onInstallDownloadedApk = viewModel::installDownloadedApk,
            onOpenPermissionSettings = viewModel::openInstallPermissionSettings,
            onDismiss = { showUpdateDialog = false },
        )
    }

    if (showTvMirrorDialog) {
        TvMirroringDialog(
            state = tvMirroringState,
            activeStreamTitle = activeWatchItem?.title ?: activeChannel?.name,
            localServerStatus = localServerStatus,
            tvCastQualityProfile = tvCastQualityProfile,
            onSelectTvCastQualityProfile = viewModel::setTvCastQualityProfile,
            onStartScan = viewModel::startNearbyTvScan,
            onStopScan = viewModel::stopNearbyTvScan,
            onMirrorToDevice = viewModel::mirrorToNearbyTv,
            onCastDlnaToDevice = viewModel::castActiveStreamToTv,
            onOpenSystemCastSettings = { viewModel.openSystemCastSettings() },
            onOpenConnectionSettings = viewModel::openConnectionAndSharingSettings,
            onOpenWifiSettings = viewModel::openWifiSettings,
            onOpenLocationSettings = viewModel::openLocationSettings,
            onToggleTvWebReceiver = viewModel::toggleTvWebReceiver,
            onCopyFeedback = viewModel::emitToast,
            onDisconnect = viewModel::disconnectTvMirroring,
            onDismiss = { showTvMirrorDialog = false },
        )
    }

    if (pendingAdminTabAfterPin != null) {
        val targetTab = pendingAdminTabAfterPin!!
        ProfilePinDialog(
            title = "Acesso ao Painel ADM",
            subtitle = "Este perfil não é ADM. Digite o PIN de um administrador para continuar.",
            onConfirm = { pin ->
                viewModel.verifyAdminPin(pin) { ok ->
                    if (ok) {
                        pendingAdminTabAfterPin = null
                        viewModel.enterAdminTab(targetTab)
                    }
                }
            },
            onDismiss = { pendingAdminTabAfterPin = null },
        )
    }

    fun requestAdminTab(tab: AppTab) {
        if (!isOwnerAdminAccount) return
        val prof = activeProfile
        val hasAdminWithPin = profiles.any { it.isAdmin && it.hasPin }
        if (prof != null && !prof.isAdmin && hasAdminWithPin) {
            pendingAdminTabAfterPin = tab
        } else {
            viewModel.enterAdminTab(tab)
        }
    }

    // 1. Netflix "Quem está assistindo?" Profile Gate
    if (showProfilePicker) {
        Scaffold(
            containerColor = CinemaBlack,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            ProfilePickerScreen(
                profiles = profiles,
                customPlaylists = customPlaylists,
                canDismiss = activeProfile != null,
                onSelectProfile = viewModel::selectProfile,
                onCreateProfile = viewModel::createProfile,
                onUpdateProfile = viewModel::updateProfile,
                onDeleteProfile = viewModel::deleteProfile,
                onDismiss = viewModel::closeProfilePicker,
                modifier = Modifier.padding(innerPadding),
            )
        }
        return
    }

    // 2. Unified Netflix Cinema Player Overlay
    if (isCinemaPlayerOpen && activeWatchItem != null) {
        BackHandler { viewModel.closeCinemaPlayer() }
        val watchItem = activeWatchItem!!
        val queue =
            remember(watchItem, netflixCatalog) {
                when (watchItem.category) {
                    WatchMediaCategory.LIVE -> netflixCatalog.liveChannels
                    WatchMediaCategory.MOVIE -> netflixCatalog.movies
                    WatchMediaCategory.SERIES ->
                        netflixCatalog.seriesGroups
                            .firstOrNull { grp -> grp.seasons.values.flatten().any { it.itemKey == watchItem.itemKey } }
                            ?.seasons?.values?.flatten() ?: netflixCatalog.allItems
                }
            }
        val cinemaKeyModifier =
            Modifier.onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (ev.key) {
                    Key.Spacebar, Key.MediaPlayPause -> {
                        viewModel.playerEngine.togglePlayPause()
                        true
                    }
                    Key.MediaNext -> {
                        viewModel.playNextWatchItem()
                        true
                    }
                    Key.MediaPrevious -> {
                        viewModel.playPreviousWatchItem()
                        true
                    }
                    Key.M -> {
                        viewModel.playerEngine.toggleMute()
                        true
                    }
                    Key.Escape, Key.Back -> {
                        viewModel.closeCinemaPlayer()
                        true
                    }
                    else -> false
                }
            }
        CinemaPlayerOverlay(
            item = watchItem,
            queueItems = queue,
            playerEngine = viewModel.playerEngine,
            playerUiState = playerUiState,
            failoverState = failoverState,
            openSubtitleResults = openSubtitleResults,
            isSearchingSubtitles = isSearchingSubtitles,
            onClose = viewModel::closeCinemaPlayer,
            onPlayItem = viewModel::playWatchItem,
            onNext = viewModel::playNextWatchItem,
            onPrevious = viewModel::playPreviousWatchItem,
            onToggleMyList = viewModel::toggleMyListForWatchItem,
            onSwitchServerManually = viewModel::switchCuratedServerManually,
            onSwitchWatchServer = viewModel::switchWatchServer,
            onPinPreferredServer = viewModel::setPreferredServer,
            onSelectVideoQuality = viewModel::selectVideoQuality,
            onSelectEmbeddedSubtitle = viewModel::selectEmbeddedSubtitle,
            onSelectEmbeddedAudio = viewModel::selectEmbeddedAudio,
            onAttachLocalSubtitle = viewModel::attachLocalSubtitle,
            onAttachSubtitleUrl = viewModel::attachSubtitleFromUrl,
            onSearchOpenSubtitles = viewModel::searchOpenSubtitles,
            onApplyOpenSubtitle = viewModel::applyOpenSubtitle,
            onClearSubtitle = viewModel::clearSubtitle,
            isTvMirroringActive = tvMirroringState.isMirroringActive,
            onOpenTvMirroring = { showTvMirrorDialog = true },
            modifier = cinemaKeyModifier,
        )
        return
    }

    // 3. Fullscreen Player from ADM Curation Mode
    if (isFullscreenPlayer && activeChannel != null) {
        BackHandler { viewModel.setFullscreenPlayer(false) }
        Box(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
            PlayerPanel(
                channel = activeChannel,
                playerEngine = viewModel.playerEngine,
                playerUiState = playerUiState,
                customPlaylists = customPlaylists,
                targetPlaylistId = targetCurationPlaylistId,
                targetDivision = targetCurationDivision,
                availableDivisionsOverride = targetPlaylistAvailableDivisions,
                isFullscreen = true,
                showCloseButton = true,
                showKeyboardLegend = false,
                onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                onSelectTargetDivision = viewModel::selectTargetCurationDivision,
                onCreateDivisionForTargetPlaylist = viewModel::addDivisionToTargetPlaylistAndSelect,
                onConfirmWorkingAndAdd = viewModel::confirmWorkingAndAdd,
                onMarkNotWorkingAndNext = viewModel::markNotWorkingAndNext,
                onSkip = viewModel::skipCurrentChannel,
                onNext = viewModel::playNextChannel,
                onToggleFavorite = viewModel::toggleFavorite,
                onToggleFullscreen = { viewModel.setFullscreenPlayer(false) },
                onClose = { viewModel.setFullscreenPlayer(false) },
                onCopyFeedback = viewModel::emitToast,
                failoverState = failoverState,
                openSubtitleResults = openSubtitleResults,
                isSearchingSubtitles = isSearchingSubtitles,
                onSwitchServerManually = viewModel::switchCuratedServerManually,
                onPinPreferredServer = viewModel::setPreferredServer,
                onSelectVideoQuality = viewModel::selectVideoQuality,
                onSelectEmbeddedSubtitle = viewModel::selectEmbeddedSubtitle,
                onSelectEmbeddedAudio = viewModel::selectEmbeddedAudio,
                onAttachLocalSubtitle = viewModel::attachLocalSubtitle,
                onAttachSubtitleUrl = viewModel::attachSubtitleFromUrl,
                onSearchOpenSubtitles = viewModel::searchOpenSubtitles,
                onApplyOpenSubtitle = viewModel::applyOpenSubtitle,
                onClearSubtitle = viewModel::clearSubtitle,
            )
        }
        return
    }

    // Back handling: close drawer -> close phone player -> return from ADM to Netflix Watch -> return to HOME section
    BackHandler(
        enabled = drawerState.isOpen || isPlayerExpandedOnPhone || appMode == AppMode.ADMIN || watchSection != WatchSection.HOME,
    ) {
        when {
            drawerState.isOpen -> coroutineScope.launch { drawerState.close() }
            isPlayerExpandedOnPhone -> viewModel.closePhonePlayer()
            appMode == AppMode.ADMIN -> viewModel.enterWatchMode(WatchSection.HOME)
            watchSection != WatchSection.HOME -> viewModel.selectWatchSection(WatchSection.HOME)
        }
    }

    // 4. Main App Shell wrapped in the Hidden Lateral Drawer
    Box(modifier = Modifier.fillMaxSize()) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AdminLateralDrawerSheet(
                activeProfile = activeProfile,
                userEmail = signedInEmail,
                isOwnerAdminAccount = isOwnerAdminAccount,
                appMode = appMode,
                selectedWatchSection = watchSection,
                selectedWatchCategory = selectedWatchCategory,
                selectedAdminTab = selectedTab,
                activePlaylistName = netflixCatalog.activePlaylist?.name,
                liveCategories = netflixCatalog.liveCategoryCounts,
                movieCategories = netflixCatalog.movieCategoryCounts,
                seriesCategories = netflixCatalog.seriesCategoryCounts,
                hasUpdateAvailable = updateUiState.availableUpdate != null,
                onSelectWatchSection = { sec ->
                    viewModel.enterWatchMode(sec)
                    coroutineScope.launch { drawerState.close() }
                },
                onSelectWatchCategory = { sec, cat ->
                    viewModel.selectWatchCategory(sec, cat)
                    coroutineScope.launch { drawerState.close() }
                },
                onSelectAdminTab = { tab ->
                    coroutineScope.launch { drawerState.close() }
                    requestAdminTab(tab)
                },
                onOpenSettings = {
                    coroutineScope.launch { drawerState.close() }
                    showSettingsDialog = true
                },
                onOpenProfilePicker = {
                    coroutineScope.launch { drawerState.close() }
                    viewModel.openProfilePicker()
                },
                onOpenUpdates = {
                    coroutineScope.launch { drawerState.close() }
                    showUpdateDialog = true
                    if (!updateUiState.isChecking && !updateUiState.isDownloading && updateUiState.availableUpdate == null) {
                        viewModel.checkForAppUpdates(manual = true)
                    }
                },
                isTvMirroringActive = tvMirroringState.isMirroringActive,
                nearbyTvCount = tvMirroringState.devices.size,
                onOpenTvMirroring = {
                    coroutineScope.launch { drawerState.close() }
                    showTvMirrorDialog = true
                },
            )
        },
    ) {
        Scaffold(
            containerColor = if (appMode == AppMode.WATCH) CinemaBlack else ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = if (appMode == AppMode.WATCH) 84.dp else 0.dp),
                ) { data ->
                    Snackbar(
                        modifier = Modifier.padding(12.dp),
                        action = {
                            TextButton(
                                onClick = { data.dismiss() },
                                modifier = Modifier.testTag("snackbar_dismiss_button"),
                            ) {
                                Text("OK", color = if (appMode == AppMode.WATCH) NetflixRed else ElectricCyan)
                            }
                        },
                    ) {
                        Text(data.visuals.message)
                    }
                }
            },
            topBar = {
                if (appMode == AppMode.ADMIN) {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(
                                onClick = { coroutineScope.launch { drawerState.open() } },
                                modifier = Modifier.tvFocusRing().testTag("adm_menu_button"),
                            ) {
                                Icon(AppIcons.Menu, contentDescription = "Abrir Menu ADM", tint = TextPrimary)
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = "ADM • ${selectedTab.label}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        actions = {
                            FilledTonalButton(
                                onClick = { viewModel.enterWatchMode(WatchSection.HOME) },
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = NetflixRed, contentColor = Color.White),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.padding(end = 4.dp).testTag("adm_back_to_watch_button"),
                            ) {
                                Icon(AppIcons.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Assistir", fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { showTvMirrorDialog = true },
                                modifier = Modifier.tvFocusRing().testTag("adm_cast_button"),
                            ) {
                                BadgedBox(
                                    badge = {
                                        if (!tvMirroringState.isMirroringActive && tvMirroringState.devices.isNotEmpty()) {
                                            Badge(containerColor = ElectricCyan)
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = if (tvMirroringState.isMirroringActive) AppIcons.CastConnected else AppIcons.Cast,
                                        contentDescription = "Espelhar tela em TVs próximas",
                                        tint = if (tvMirroringState.isMirroringActive) ElectricCyan else TextSecondary,
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    showUpdateDialog = true
                                    if (!updateUiState.isChecking && !updateUiState.isDownloading && updateUiState.availableUpdate == null) {
                                        viewModel.checkForAppUpdates(manual = true)
                                    }
                                },
                                modifier = Modifier.tvFocusRing().testTag("check_updates_button"),
                            ) {
                                if (updateUiState.isChecking || updateUiState.isDownloading) {
                                    CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                } else {
                                    BadgedBox(
                                        badge = {
                                            if (updateUiState.availableUpdate != null) Badge(containerColor = ElectricCyan)
                                        },
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.SystemUpdate,
                                            contentDescription = "Verificar atualizações",
                                            tint = if (updateUiState.availableUpdate != null) ElectricCyan else TextSecondary,
                                        )
                                    }
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianBg),
                    )
                }
            },
        ) { innerPadding ->
            if (appMode == AppMode.WATCH) {
                Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    UpdateNotificationBanner(
                        state = updateUiState,
                        onOpenDialog = { showUpdateDialog = true },
                        onDismiss = viewModel::dismissUpdateBanner,
                    )
                    NetflixWatchScreen(
                        activeProfile = activeProfile,
                        catalog = netflixCatalog,
                        selectedSection = watchSection,
                        selectedCategoryFromDrawer = selectedWatchCategory,
                        searchQuery = watchSearchQuery,
                        watchDetailState = watchDetailState,
                        totalImportedVodCount = allVodItems.size,
                        isOwnerAdminAccount = isOwnerAdminAccount,
                        parentalControlEnabled = parentalControlEnabled,
                        hasParentalPin = hasParentalPin,
                        isParentalUnlockedSession = isParentalUnlockedSession,
                        preferredOnlyFunctional = onlyFunctionalDefault,
                        preferredLanguageFilter = preferredAudioLang,
                        onOpenAdmDrawer = { coroutineScope.launch { drawerState.open() } },
                        onOpenSettings = { showSettingsDialog = true },
                        onOpenProfilePicker = viewModel::openProfilePicker,
                        onSelectSection = viewModel::selectWatchSection,
                        onClearSelectedCategory = { viewModel.selectWatchCategory(watchSection, null) },
                        onSelectSinglePlaylist = viewModel::selectSingleWatchPlaylist,
                        onSearchQueryChange = viewModel::updateWatchSearchQuery,
                        onVerifyParentalPin = viewModel::verifyParentalPinAndUnlock,
                        onCreateParentalPin = viewModel::setParentalPin,
                        onOpenItemDetail = viewModel::openWatchItemDetail,
                        onPlayItem = { item -> viewModel.playWatchItem(item) },
                        onToggleMyList = viewModel::toggleMyListForWatchItem,
                        onRemoveContinueWatching = viewModel::removeFromContinueWatching,
                        onGoToAdmImport = { requestAdminTab(AppTab.IMPORT) },
                        onGoToAdmPlaylists = { requestAdminTab(AppTab.PLAYLISTS) },
                        onImportAllVodsToPlaylist = viewModel::addAllImportedVodsToActivePlaylist,
                        isTvMirroringActive = tvMirroringState.isMirroringActive,
                        nearbyTvCount = tvMirroringState.devices.size,
                        onOpenTvMirroring = { showTvMirrorDialog = true },
                        isBatchTesting = batchProgress.isRunning,
                        onQuickTestFunctional = viewModel::quickTestFunctionalForWatch,
                        isImportingVod = isImportingVod,
                        isLoadingMoreVod = isLoadingMoreVod,
                        onImportMultipleVodLinks = { raw, name, skip ->
                            viewModel.importMultipleVodLinksFromText(raw, name, skip)
                        },
                        onImportVodLinksFile = viewModel::importMultipleVodLinksFromUri,
                        onLoadMoreVodCatalog = viewModel::loadMoreLegalVodCatalog,
                        onOpenAdmVod = { requestAdminTab(AppTab.VOD) },
                        onCreatePlaylist = viewModel::createPlaylist,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                // ADM Mode: Responsive All-Screen Split Layout (Portrait Phone, Landscape Phone, Tablet, Android TV)
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize().padding(innerPadding).background(ObsidianBg),
                ) {
                    val availableWidth = maxWidth
                    val availableHeight = maxHeight
                    val isSideBySideLayout = availableWidth >= 600.dp || (availableWidth > availableHeight && availableWidth >= 520.dp)
                    val isShortHeight = availableHeight < 520.dp
                    val showWideLegend = !isShortHeight && availableWidth >= 840.dp
                    if (isSideBySideLayout) {
                        val listWeight = if (availableWidth >= 840.dp) 0.46f else 0.43f
                        val playerWeight = 1f - listWeight
                        Row(modifier = Modifier.fillMaxSize()) {
                            Column(modifier = Modifier.weight(listWeight).fillMaxHeight()) {
                                UpdateNotificationBanner(
                                    state = updateUiState,
                                    onOpenDialog = { showUpdateDialog = true },
                                    onDismiss = viewModel::dismissUpdateBanner,
                                )
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    AdminTabContent(
                                        selectedTab = selectedTab,
                                        viewModel = viewModel,
                                        sources = sources,
                                        isImporting = isImporting,
                                        refreshingSourceId = refreshingSourceId,
                                        lastImportSummary = lastImportSummary,
                                        batchLinkImportProgress = batchLinkImportProgress,
                                        filteredChannels = filteredChannels,
                                        allImportedChannels = allImportedChannels,
                                        testingChannelIds = testingChannelIds,
                                        targetCurationPlaylistId = targetCurationPlaylistId,
                                        totalChannelCount = totalChannelCount,
                                        curationCounts = curationCounts,
                                        languageCounts = languageCounts,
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
                                        isLoadingMoreVod = isLoadingMoreVod,
                                        refreshingVodSourceId = refreshingVodSourceId,
                                        lastVodImportSummary = lastVodImportSummary,
                                        expandPlayerOnPhone = false,
                                        compactChannelHeader = isShortHeight,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.weight(playerWeight).fillMaxHeight().padding(end = 10.dp, top = 6.dp, bottom = 6.dp)) {
                                PlayerPanel(
                                    channel = activeChannel,
                                    playerEngine = viewModel.playerEngine,
                                    playerUiState = playerUiState,
                                    customPlaylists = customPlaylists,
                                    targetPlaylistId = targetCurationPlaylistId,
                                    targetDivision = targetCurationDivision,
                                    availableDivisionsOverride = targetPlaylistAvailableDivisions,
                                    isFullscreen = false,
                                    showCloseButton = false,
                                    showKeyboardLegend = showWideLegend,
                                    compactMode = isShortHeight,
                                    ultraCompactMode = isShortHeight,
                                    useFlexibleVideoHeight = true,
                                    onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                                    onSelectTargetDivision = viewModel::selectTargetCurationDivision,
                                    onCreateDivisionForTargetPlaylist = viewModel::addDivisionToTargetPlaylistAndSelect,
                                    onConfirmWorkingAndAdd = viewModel::confirmWorkingAndAdd,
                                    onMarkNotWorkingAndNext = viewModel::markNotWorkingAndNext,
                                    onSkip = viewModel::skipCurrentChannel,
                                    onNext = viewModel::playNextChannel,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onToggleFullscreen = { viewModel.setFullscreenPlayer(true) },
                                    onClose = {},
                                    onCopyFeedback = viewModel::emitToast,
                                    failoverState = failoverState,
                                    openSubtitleResults = openSubtitleResults,
                                    isSearchingSubtitles = isSearchingSubtitles,
                                    onSwitchServerManually = viewModel::switchCuratedServerManually,
                                    onPinPreferredServer = viewModel::setPreferredServer,
                                    onSelectVideoQuality = viewModel::selectVideoQuality,
                                    onSelectEmbeddedSubtitle = viewModel::selectEmbeddedSubtitle,
                                    onSelectEmbeddedAudio = viewModel::selectEmbeddedAudio,
                                    onAttachLocalSubtitle = viewModel::attachLocalSubtitle,
                                    onAttachSubtitleUrl = viewModel::attachSubtitleFromUrl,
                                    onSearchOpenSubtitles = viewModel::searchOpenSubtitles,
                                    onApplyOpenSubtitle = viewModel::applyOpenSubtitle,
                                    onClearSubtitle = viewModel::clearSubtitle,
                                )
                            }
                        }
                    } else {
                        val playerDocked = isPlayerExpandedOnPhone && activeChannel != null
                        val isUltraCompactHeight = availableHeight < 560.dp
                        val adaptiveVideoMaxHeight =
                            if (isUltraCompactHeight) (availableHeight * 0.22f).coerceIn(78.dp, 108.dp)
                            else (availableHeight * 0.25f).coerceIn(124.dp, 200.dp)
                        Column(modifier = Modifier.fillMaxSize()) {
                            UpdateNotificationBanner(
                                state = updateUiState,
                                onOpenDialog = { showUpdateDialog = true },
                                onDismiss = viewModel::dismissUpdateBanner,
                            )
                            if (playerDocked) {
                                PlayerPanel(
                                    channel = activeChannel,
                                    playerEngine = viewModel.playerEngine,
                                    playerUiState = playerUiState,
                                    customPlaylists = customPlaylists,
                                    targetPlaylistId = targetCurationPlaylistId,
                                    targetDivision = targetCurationDivision,
                                    availableDivisionsOverride = targetPlaylistAvailableDivisions,
                                    isFullscreen = false,
                                    showCloseButton = true,
                                    showKeyboardLegend = false,
                                    compactMode = true,
                                    ultraCompactMode = isUltraCompactHeight,
                                    useFlexibleVideoHeight = false,
                                    videoMaxHeight = adaptiveVideoMaxHeight,
                                    onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                                    onSelectTargetDivision = viewModel::selectTargetCurationDivision,
                                    onCreateDivisionForTargetPlaylist = viewModel::addDivisionToTargetPlaylistAndSelect,
                                    onConfirmWorkingAndAdd = viewModel::confirmWorkingAndAdd,
                                    onMarkNotWorkingAndNext = viewModel::markNotWorkingAndNext,
                                    onSkip = viewModel::skipCurrentChannel,
                                    onNext = viewModel::playNextChannel,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onToggleFullscreen = { viewModel.setFullscreenPlayer(true) },
                                    onClose = viewModel::closePhonePlayer,
                                    onCopyFeedback = viewModel::emitToast,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (isUltraCompactHeight) 2.dp else 4.dp),
                                    failoverState = failoverState,
                                    openSubtitleResults = openSubtitleResults,
                                    isSearchingSubtitles = isSearchingSubtitles,
                                    onSwitchServerManually = viewModel::switchCuratedServerManually,
                                    onPinPreferredServer = viewModel::setPreferredServer,
                                    onSelectVideoQuality = viewModel::selectVideoQuality,
                                    onSelectEmbeddedSubtitle = viewModel::selectEmbeddedSubtitle,
                                    onSelectEmbeddedAudio = viewModel::selectEmbeddedAudio,
                                    onAttachLocalSubtitle = viewModel::attachLocalSubtitle,
                                    onAttachSubtitleUrl = viewModel::attachSubtitleFromUrl,
                                    onSearchOpenSubtitles = viewModel::searchOpenSubtitles,
                                    onApplyOpenSubtitle = viewModel::applyOpenSubtitle,
                                    onClearSubtitle = viewModel::clearSubtitle,
                                )
                            }
                            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                                AdminTabContent(
                                    selectedTab = selectedTab,
                                    viewModel = viewModel,
                                    sources = sources,
                                    isImporting = isImporting,
                                    refreshingSourceId = refreshingSourceId,
                                    lastImportSummary = lastImportSummary,
                                    batchLinkImportProgress = batchLinkImportProgress,
                                    filteredChannels = filteredChannels,
                                    allImportedChannels = allImportedChannels,
                                    testingChannelIds = testingChannelIds,
                                    targetCurationPlaylistId = targetCurationPlaylistId,
                                    totalChannelCount = totalChannelCount,
                                    curationCounts = curationCounts,
                                    languageCounts = languageCounts,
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
                                    isLoadingMoreVod = isLoadingMoreVod,
                                    refreshingVodSourceId = refreshingVodSourceId,
                                    lastVodImportSummary = lastVodImportSummary,
                                    expandPlayerOnPhone = true,
                                    compactChannelHeader = playerDocked,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    com.example.ui.components.FastCatalogSplashOverlay(
        visible = isCatalogWarmLoading && netflixCatalog.allItems.isEmpty(),
        statusLabel = "Carregando catálogo em cache...",
    )
    }
}

@Composable
private fun AdminTabContent(
    selectedTab: AppTab,
    viewModel: MinhaTvViewModel,
    sources: List<com.example.data.local.PlaylistSourceEntity>,
    isImporting: Boolean,
    refreshingSourceId: Long?,
    lastImportSummary: com.example.data.repository.ImportSummary?,
    batchLinkImportProgress: com.example.data.repository.BatchLinkImportProgress,
    filteredChannels: List<com.example.data.local.ChannelEntity>,
    allImportedChannels: List<com.example.data.local.ChannelEntity>,
    testingChannelIds: Set<Long>,
    targetCurationPlaylistId: Long?,
    totalChannelCount: Int,
    curationCounts: com.example.ui.state.CurationCounts,
    languageCounts: com.example.ui.state.LanguageCounts,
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
    isLoadingMoreVod: Boolean,
    refreshingVodSourceId: Long?,
    lastVodImportSummary: com.example.data.repository.TvRepository.VodImportSummary?,
    expandPlayerOnPhone: Boolean,
    compactChannelHeader: Boolean = false,
) {
    when (selectedTab) {
        AppTab.IMPORT ->
            ImportScreen(
                sources = sources,
                isImporting = isImporting,
                refreshingSourceId = refreshingSourceId,
                lastImportSummary = lastImportSummary,
                batchImportProgress = batchLinkImportProgress,
                importedChannels = allImportedChannels,
                customPlaylists = customPlaylists,
                playlistCounts = playlistCounts,
                targetPlaylistId = targetCurationPlaylistId,
                testingChannelIds = testingChannelIds,
                batchProgress = batchProgress,
                onImportUrl = viewModel::importFromUrl,
                onImportFile = viewModel::importFromFileUri,
                onImportText = viewModel::importFromText,
                onImportMultipleLinksText = viewModel::importMultipleLinksFromText,
                onImportMultipleLinksFile = viewModel::importMultipleLinksFromUri,
                onImportPublicPack = viewModel::importPublicLegalIptvPack,
                onLoadCategorizedSection = viewModel::loadCategorizedPlaylistsSection,
                onRefreshSource = viewModel::refreshSource,
                onToggleAutoUpdate = viewModel::toggleSourceAutoUpdate,
                onDeleteSource = viewModel::deleteSource,
                onOpenSource = viewModel::openSourceForCuration,
                onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                onCreatePlaylist = viewModel::createPlaylist,
                onCreatePlaylistAndAddChannel = viewModel::createPlaylistAndAddChannel,
                onAddChannelToPlaylist = viewModel::addChannelToPlaylist,
                onTestSingleChannel = viewModel::testSingleChannel,
                onTestImportedChannels = viewModel::testImportedChannels,
                onToggleBatchPause = viewModel::toggleBatchPause,
                onCancelBatchTest = viewModel::cancelBatchTest,
                onPlayChannel = { ch -> viewModel.playChannel(ch, expandOnPhone = expandPlayerOnPhone) },
                onRemoveImportedChannel = viewModel::deleteImportedChannel,
                onRemoveOfflineChannels = viewModel::deleteOfflineImportedChannels,
            )

        AppTab.CHANNELS ->
            ChannelsScreen(
                channels = filteredChannels,
                totalChannelCount = totalChannelCount,
                sources = sources,
                curationCounts = curationCounts,
                languageCounts = languageCounts,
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
                onSelectLanguageFilter = viewModel::selectLanguageFilter,
                onSetChannelCuration = viewModel::setChannelCuration,
                onToggleOnlyFunctional = viewModel::toggleOnlyFunctional,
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
                onGoToImport = { viewModel.enterAdminTab(AppTab.IMPORT) },
                onToast = viewModel::emitToast,
                compactHeaderMode = compactChannelHeader,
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
                targetPlaylistId = targetCurationPlaylistId,
                onSelectTargetPlaylist = viewModel::selectTargetCurationPlaylist,
                onCreatePlaylist = viewModel::createPlaylist,
                onImportVodUrl = viewModel::importVodFromUrl,
                onImportVodText = viewModel::importVodFromText,
                onImportMultipleVodLinks = viewModel::importMultipleVodLinksFromText,
                onImportVodLinksFile = viewModel::importMultipleVodLinksFromUri,
                isLoadingMoreVod = isLoadingMoreVod,
                onLoadMoreVodCatalog = viewModel::loadMoreLegalVodCatalog,
                onRefreshVodSource = viewModel::refreshVodSource,
                onDeleteVodSource = viewModel::deleteVodSource,
                onDeleteVodItem = viewModel::deleteVodItem,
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
                onAddAllVodsToPlaylist = viewModel::addAllImportedVodsToActivePlaylist,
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
                onAutoCategorizePlaylist = viewModel::autoCategorizePlaylist,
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

        AppTab.CURATION -> {
            val curationServers by viewModel.curationServers.collectAsStateWithLifecycle()
            val presetServers by viewModel.presetServers.collectAsStateWithLifecycle()
            val debridConfigs by viewModel.debridConfigs.collectAsStateWithLifecycle()
            val debridValidationState by viewModel.debridValidationState.collectAsStateWithLifecycle()
            val schemaVersions by viewModel.schemaVersions.collectAsStateWithLifecycle()
            val lastMigrationReport by viewModel.lastMigrationReport.collectAsStateWithLifecycle()
            val isTestingServer by viewModel.isTestingServer.collectAsStateWithLifecycle()
            val lastServerTestResult by viewModel.lastServerTestResult.collectAsStateWithLifecycle()
            val triageStreams by viewModel.triageStreams.collectAsStateWithLifecycle()
            val curatedContents by viewModel.curatedContents.collectAsStateWithLifecycle()
            val possibleDuplicates by viewModel.possibleDuplicates.collectAsStateWithLifecycle()
            val streamGroups by viewModel.streamGroups.collectAsStateWithLifecycle()
            val triageFilter by viewModel.triageFilterState.collectAsStateWithLifecycle()
            val undoStack by viewModel.undoStack.collectAsStateWithLifecycle()
            val curationJobs by viewModel.curationJobs.collectAsStateWithLifecycle()
            val serverLogs by viewModel.serverLogs.collectAsStateWithLifecycle()
            val exportSnapshots by viewModel.exportSnapshots.collectAsStateWithLifecycle()
            val minScoreFloor by viewModel.minScoreFloor.collectAsStateWithLifecycle()
            val audioPreference by viewModel.audioPreference.collectAsStateWithLifecycle()
            val maxStorageMb by viewModel.maxStorageMb.collectAsStateWithLifecycle()
            val openSubtitlesKey by viewModel.openSubtitlesKey.collectAsStateWithLifecycle()

            CurationStudioScreen(
                servers = curationServers,
                presetServers = presetServers,
                debridConfigs = debridConfigs,
                debridValidationState = debridValidationState,
                schemaVersions = schemaVersions,
                lastMigrationReport = lastMigrationReport,
                isTestingServer = isTestingServer,
                lastServerTestResult = lastServerTestResult,
                triageStreams = triageStreams,
                contents = curatedContents,
                possibleDuplicates = possibleDuplicates,
                streamGroups = streamGroups,
                triageFilter = triageFilter,
                undoStack = undoStack,
                jobs = curationJobs,
                logs = serverLogs,
                snapshots = exportSnapshots,
                localServerStatus = localServerStatus,
                minScoreFloor = minScoreFloor,
                audioPreference = audioPreference,
                maxStorageMb = maxStorageMb,
                openSubtitlesKey = openSubtitlesKey,
                onTestServerConnection = viewModel::testServerConnection,
                onSaveServer = viewModel::saveServer,
                onClearServerTestResult = viewModel::clearServerTestResult,
                onToggleServerEnabled = viewModel::toggleServerEnabled,
                onDeleteServer = viewModel::deleteServer,
                onStartIngest = viewModel::startServerIngest,
                onStartProbe = viewModel::startServerProbe,
                onDecryptServerForEdit = viewModel::decryptServerForEdit,
                onAdoptPreset = viewModel::adoptPreset,
                onAdoptAllPresetsByTag = viewModel::adoptAllPresetsByTag,
                onUnlinkPreset = viewModel::unlinkPreset,
                onValidateDebridKey = viewModel::validateDebridKey,
                onSaveDebridAddon = viewModel::saveDebridAddon,
                onRotateDebridKey = viewModel::rotateDebridKey,
                onUpdateTriageFilter = viewModel::updateTriageFilter,
                onSetStreamDecision = viewModel::setStreamDecision,
                onUndoDecision = viewModel::undoLastDecision,
                onBulkKeepAlive = viewModel::bulkKeepAlive,
                onBulkKillDead = viewModel::bulkKillDead,
                onBulkKillSlowAbove = viewModel::bulkKillSlowAbove,
                onMergeDuplicate = viewModel::mergeDuplicateContent,
                onConfirmDistinct = viewModel::confirmDistinctContent,
                onSetPreferredServer = viewModel::setPreferredServer,
                onPlayContent = { cid -> viewModel.playCuratedContent(cid, expandOnPhone = expandPlayerOnPhone) },
                onToggleLocalServer = viewModel::toggleLocalServer,
                onToggleLan = viewModel::setLocalServerAllowLan,
                onExportM3uToUri = viewModel::exportCuratedM3uToUri,
                onExportJsonToUri = viewModel::exportCuratedJsonToUri,
                onPauseJob = viewModel::pauseCurationJob,
                onResumeJob = viewModel::resumeCurationJob,
                onCancelJob = viewModel::cancelCurationJob,
                onSaveScoreFloor = viewModel::saveScoreFloor,
                onSaveAudioPreference = viewModel::saveAudioPreference,
                onSaveMaxStorageMb = viewModel::saveMaxStorageMb,
                onSaveOpenSubtitlesKey = viewModel::saveOpenSubtitlesKey,
                onPruneDeadStreams = viewModel::pruneOldDeadStreams,
                onRunMigrationDryRun = viewModel::runMigrationDryRun,
                onClearLogs = viewModel::clearServerLogs,
                onToast = viewModel::emitToast,
            )
        }
    }
}
