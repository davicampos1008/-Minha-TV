package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.UserProfileEntity
import com.example.domain.LanguageFilterOption
import com.example.domain.NetflixCatalogSnapshot
import com.example.domain.WatchMediaCategory
import com.example.domain.WatchMediaItem
import com.example.domain.WatchPlaylistOption
import com.example.domain.WatchPlaylistType
import com.example.domain.WatchSection
import com.example.domain.WatchSeriesGroup
import com.example.domain.WatchShelf
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import com.example.ui.components.HomeLiveTvGuideStrip
import com.example.ui.components.IptvChannelsGuideView
import com.example.ui.components.MaxMediaDetailSheet
import com.example.ui.components.MaxSeriesDetailSheet
import com.example.ui.components.QuickCreatePlaylistDialog
import com.example.ui.icons.AppIcons
import com.example.ui.state.WatchDetailState
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.NetflixRedMuted
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextPrimary

private enum class CatalogSortMode(val label: String) {
    QUALITY("Melhor Qualidade"),
    RECENT("Mais Recentes"),
    ALPHA("A–Z"),
}

@Composable
fun NetflixWatchScreen(
    activeProfile: UserProfileEntity?,
    catalog: NetflixCatalogSnapshot,
    selectedSection: WatchSection,
    searchQuery: String,
    watchDetailState: WatchDetailState = WatchDetailState(),
    totalImportedVodCount: Int = 0,
    onOpenAdmDrawer: () -> Unit,
    onOpenProfilePicker: () -> Unit,
    onSelectSection: (WatchSection) -> Unit,
    onSelectSinglePlaylist: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenItemDetail: (WatchMediaItem) -> Unit = {},
    onPlayItem: (WatchMediaItem) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onRemoveContinueWatching: (String) -> Unit,
    onGoToAdmImport: () -> Unit,
    onGoToAdmPlaylists: () -> Unit,
    onImportAllVodsToPlaylist: () -> Unit = {},
    isTvMirroringActive: Boolean = false,
    nearbyTvCount: Int = 0,
    onOpenTvMirroring: () -> Unit = {},
    isBatchTesting: Boolean = false,
    onQuickTestFunctional: () -> Unit = {},
    isImportingVod: Boolean = false,
    isLoadingMoreVod: Boolean = false,
    onImportMultipleVodLinks: (rawText: String, sourceName: String, skipDangerous: Boolean) -> Unit = { _, _, _ -> },
    onImportVodLinksFile: (uri: Uri, sourceName: String, skipDangerous: Boolean) -> Unit = { _, _, _ -> },
    onLoadMoreVodCatalog: () -> Unit = {},
    onOpenAdmVod: () -> Unit = {},
    onCreatePlaylist: (name: String, divisions: List<String>) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var showSearchBar by remember { mutableStateOf(false) }
    var showPlaylistDropdown by remember { mutableStateOf(false) }
    var showAddVodLinksDialog by remember { mutableStateOf(false) }
    var showQuickCreatePlaylistDialog by remember { mutableStateOf(false) }
    var onlyFunctional by remember { mutableStateOf(true) }
    var selectedLanguageFilter by remember { mutableStateOf(LanguageFilterOption.PT_AND_SUBTITLED) }
    var userPickedLanguage by remember { mutableStateOf(false) }
    var selectedSubdivision by remember(catalog.activePlaylist?.key, selectedSection) { mutableStateOf<String?>(null) }
    var catalogSortMode by remember(selectedSection) { mutableStateOf(CatalogSortMode.QUALITY) }
    var detailItem by remember { mutableStateOf<WatchMediaItem?>(null) }
    var detailSeries by remember { mutableStateOf<WatchSeriesGroup?>(null) }

    fun openMediaDetails(item: WatchMediaItem) {
        onOpenItemDetail(item)
        detailItem = item
    }

    fun openSeriesDetails(series: WatchSeriesGroup) {
        onOpenItemDetail(series.representativeItem)
        detailSeries = series
    }

    val enforceStrictFunctional = onlyFunctional && catalog.verifiedFunctionalCount > 0

    val displayCatalog =
        remember(catalog, selectedLanguageFilter, enforceStrictFunctional, userPickedLanguage) {
            fun matchesLanguage(item: WatchMediaItem, filter: LanguageFilterOption): Boolean =
                when (filter) {
                    LanguageFilterOption.ALL -> true
                    LanguageFilterOption.PT_AND_SUBTITLED -> item.isPortuguese || item.isSubtitled
                    LanguageFilterOption.PORTUGUESE_ONLY -> item.isPortuguese
                    LanguageFilterOption.SUBTITLED_ONLY -> item.isSubtitled
                    LanguageFilterOption.OTHER_ONLY -> !item.isPortuguese && !item.isSubtitled
                }

            val isPersonalCustom = catalog.activePlaylist?.type == WatchPlaylistType.CUSTOM_PLAYLIST
            val effectiveLangFilter =
                if (!userPickedLanguage && isPersonalCustom && selectedLanguageFilter == LanguageFilterOption.PT_AND_SUBTITLED) {
                    val hasAnyPtInCustom =
                        catalog.allItems.any { item ->
                            (!enforceStrictFunctional || item.isVerifiedFunctional) && matchesLanguage(item, selectedLanguageFilter)
                        }
                    if (hasAnyPtInCustom) selectedLanguageFilter else LanguageFilterOption.ALL
                } else {
                    selectedLanguageFilter
                }

            if (effectiveLangFilter == LanguageFilterOption.ALL && !enforceStrictFunctional) {
                catalog
            } else {
                fun matchesItem(item: WatchMediaItem): Boolean {
                    val funcOk = !enforceStrictFunctional || item.isVerifiedFunctional
                    val langOk = matchesLanguage(item, effectiveLangFilter)
                    return funcOk && langOk
                }

                val filteredAll = catalog.allItems.filter(::matchesItem)
                val filteredLive = catalog.liveChannels.filter(::matchesItem)
                val filteredMovies = catalog.movies.filter(::matchesItem)
                val filteredSeries =
                    catalog.seriesGroups.mapNotNull { series ->
                        val filteredSeasons =
                            series.seasons.mapValues { (_, eps) -> eps.filter(::matchesItem) }
                                .filterValues { it.isNotEmpty() }
                        if (filteredSeasons.isEmpty()) null
                        else series.copy(
                            seasons = filteredSeasons,
                            representativeItem = filteredSeasons.values.flatten().first(),
                        )
                    }
                val filteredShelves =
                    catalog.shelves.mapNotNull { shelf ->
                        val items = shelf.items.filter(::matchesItem)
                        if (items.isEmpty()) null else shelf.copy(items = items)
                    }
                val filteredLiveShelves =
                    catalog.liveShelves.mapNotNull { shelf ->
                        val items = shelf.items.filter(::matchesItem)
                        if (items.isEmpty()) null else shelf.copy(items = items)
                    }
                val filteredMovieShelves =
                    catalog.movieShelves.mapNotNull { shelf ->
                        val items = shelf.items.filter(::matchesItem)
                        if (items.isEmpty()) null else shelf.copy(items = items)
                    }
                val filteredMyList = catalog.myListItems.filter(::matchesItem)
                val filteredContinue = catalog.continueWatching.filter(::matchesItem)
                val filteredTopTen = catalog.topTenItems.filter(::matchesItem)
                val filteredHero =
                    catalog.heroItem?.takeIf(::matchesItem)
                        ?: filteredMovies.firstOrNull()
                        ?: filteredSeries.firstOrNull()?.representativeItem
                        ?: filteredLive.firstOrNull()
                        ?: filteredAll.firstOrNull()

                catalog.copy(
                    heroItem = filteredHero,
                    continueWatching = filteredContinue,
                    myListItems = filteredMyList,
                    topTenItems = filteredTopTen,
                    liveChannels = filteredLive,
                    movies = filteredMovies,
                    seriesGroups = filteredSeries,
                    allItems = filteredAll,
                    shelves = filteredShelves,
                    liveShelves = filteredLiveShelves,
                    movieShelves = filteredMovieShelves,
                )
            }
        }

    // Working subdivisions for HOME, MOVIES, and SERIES (LIVE uses IptvChannelsGuideView)
    val sectionSubdivisions =
        remember(displayCatalog, selectedSection) {
            val sourceItems =
                when (selectedSection) {
                    WatchSection.HOME -> displayCatalog.allItems
                    WatchSection.MOVIES -> displayCatalog.movies
                    WatchSection.SERIES -> displayCatalog.seriesGroups.map { it.representativeItem }
                    else -> emptyList()
                }
            sourceItems
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedByDescending { it.value.size }
                .map { it.key to it.value.size }
        }

    val activeSubdivision =
        remember(selectedSubdivision, sectionSubdivisions) {
            selectedSubdivision?.takeIf { sel -> sectionSubdivisions.any { it.first.equals(sel, ignoreCase = true) } }
        }

    val searchResults =
        remember(searchQuery, displayCatalog.allItems) {
            val q = searchQuery.trim().lowercase()
            if (q.isBlank()) emptyList()
            else displayCatalog.allItems.filter {
                it.title.lowercase().contains(q) ||
                    it.effectiveSubdivision.lowercase().contains(q) ||
                    it.groupTitle.lowercase().contains(q) ||
                    (it.seriesTitle?.lowercase()?.contains(q) == true)
            }
        }

    if (showQuickCreatePlaylistDialog) {
        QuickCreatePlaylistDialog(
            onConfirm = { name, divisions ->
                onCreatePlaylist(name, divisions)
                showQuickCreatePlaylistDialog = false
            },
            onDismiss = { showQuickCreatePlaylistDialog = false },
        )
    }

    if (showAddVodLinksDialog) {
        AddVodLinksDialog(
            isImportingVod = isImportingVod,
            isLoadingMoreVod = isLoadingMoreVod,
            onImportText = { raw, name, skipDanger ->
                onImportMultipleVodLinks(raw, name, skipDanger)
            },
            onImportFile = { uri, name, skipDanger ->
                onImportVodLinksFile(uri, name, skipDanger)
            },
            onLoadMoreFreeCatalog = onLoadMoreVodCatalog,
            onOpenAdmVod = {
                showAddVodLinksDialog = false
                onOpenAdmVod()
            },
            onDismiss = { showAddVodLinksDialog = false },
        )
    }

    if (detailSeries != null) {
        MaxSeriesDetailSheet(
            series = detailSeries!!,
            detailState = watchDetailState,
            onDismiss = { detailSeries = null },
            onPlayEpisode = { ep ->
                detailSeries = null
                onPlayItem(ep)
            },
            onPlayEpisodeWithServer = { ep, srv ->
                detailSeries = null
                onPlayItem(ep.withServer(srv))
            },
            onInspectEpisode = { ep -> onOpenItemDetail(ep) },
            onToggleMyList = onToggleMyList,
        )
    }

    if (detailItem != null) {
        val matchingSeries =
            if (detailItem!!.category == WatchMediaCategory.SERIES) {
                displayCatalog.seriesGroups.firstOrNull { grp ->
                    grp.seasons.values.flatten().any { it.itemKey == detailItem!!.itemKey }
                }
            } else {
                null
            }
        if (matchingSeries != null) {
            MaxSeriesDetailSheet(
                series = matchingSeries,
                detailState = watchDetailState,
                onDismiss = { detailItem = null },
                onPlayEpisode = { ep ->
                    detailItem = null
                    onPlayItem(ep)
                },
                onPlayEpisodeWithServer = { ep, srv ->
                    detailItem = null
                    onPlayItem(ep.withServer(srv))
                },
                onInspectEpisode = { ep -> onOpenItemDetail(ep) },
                onToggleMyList = onToggleMyList,
            )
        } else {
            MaxMediaDetailSheet(
                item = detailItem!!,
                detailState = watchDetailState,
                onDismiss = { detailItem = null },
                onPlayBestServer = { chosenItem ->
                    detailItem = null
                    onPlayItem(chosenItem)
                },
                onPlayWithServer = { baseItem, srv ->
                    detailItem = null
                    onPlayItem(baseItem.withServer(srv))
                },
                onToggleMyList = { target ->
                    onToggleMyList(target)
                    detailItem = target.copy(isInMyList = !target.isInMyList)
                },
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(CinemaBlack),
    ) {
        val useNavRail = maxWidth >= 640.dp
        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail) {
                MaxPlayerNavigationRail(
                    selectedSection = selectedSection,
                    liveCount = displayCatalog.liveChannels.size,
                    moviesCount = displayCatalog.movies.size,
                    seriesCount = displayCatalog.seriesGroups.size,
                    myListCount = displayCatalog.myListItems.size,
                    onSelectSection = onSelectSection,
                )
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
        // 1. Netflix-style Floating Cinema Header
        Surface(
            color = CinemaBlack.copy(alpha = 0.96f),
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onOpenAdmDrawer,
                        modifier = Modifier.testTag("adm_menu_button"),
                    ) {
                        Icon(
                            imageVector = AppIcons.Menu,
                            contentDescription = "Abrir Menu ADM",
                            tint = TextPrimary,
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "MINHA ",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.2.sp,
                        )
                        Text(
                            text = "TV",
                            style = MaterialTheme.typography.titleLarge,
                            color = NetflixRed,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.2.sp,
                        )
                    }

                    if (activeProfile?.isKids == true) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = Color(0xFF0EA5E9),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = "KIDS",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    // Single-playlist dropdown pill button
                    if (catalog.availablePlaylists.isNotEmpty()) {
                        Box {
                            Surface(
                                color = CinemaCard,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, NetflixRed.copy(alpha = 0.7f)),
                                modifier =
                                    Modifier
                                        .clickable { showPlaylistDropdown = true }
                                        .testTag("single_playlist_selector_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = AppIcons.FeaturedPlayList,
                                        contentDescription = null,
                                        tint = NetflixRed,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = catalog.activePlaylist?.name ?: "Playlist",
                                        color = TextPrimary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.width(96.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showPlaylistDropdown,
                                onDismissRequest = { showPlaylistDropdown = false },
                                modifier = Modifier.background(CinemaSurface),
                            ) {
                                Text(
                                    text = "Acessar somente 1 playlist por vez",
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                                catalog.availablePlaylists.forEach { option ->
                                    val isSelected = option.key == catalog.activePlaylist?.key
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = option.name,
                                                        color = if (isSelected) NetflixRed else TextPrimary,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    )
                                                    Text(
                                                        text = "${option.type.badge} • ${option.itemCount} itens",
                                                        color = SilverMuted,
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                                if (isSelected) {
                                                    Icon(Icons.Filled.Check, contentDescription = null, tint = NetflixRed, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        },
                                        onClick = {
                                            onSelectSinglePlaylist(option.key)
                                            showPlaylistDropdown = false
                                        },
                                        modifier = Modifier.testTag("playlist_option_${option.key}"),
                                    )
                                }
                                HorizontalDivider(color = CinemaBorder)
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Add,
                                                contentDescription = null,
                                                tint = ElectricCyan,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = "Nova Playlist",
                                                color = ElectricCyan,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    },
                                    onClick = {
                                        showPlaylistDropdown = false
                                        showQuickCreatePlaylistDialog = true
                                    },
                                    modifier = Modifier.testTag("watch_dropdown_new_playlist"),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onOpenTvMirroring,
                        modifier = Modifier.testTag("watch_cast_button"),
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = if (isTvMirroringActive) AppIcons.CastConnected else AppIcons.Cast,
                                contentDescription = "Espelhar tela em TVs próximas",
                                tint = if (isTvMirroringActive) ElectricCyan else TextPrimary,
                            )
                            if (!isTvMirroringActive && nearbyTvCount > 0) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(ElectricCyan),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) onSearchQueryChange("")
                        },
                        modifier = Modifier.testTag("watch_search_button"),
                    ) {
                        Icon(
                            imageVector = if (showSearchBar) Icons.Filled.Close else AppIcons.Search,
                            contentDescription = "Buscar na playlist",
                            tint = TextPrimary,
                        )
                    }

                    // Active Profile Avatar (Netflix profile switcher)
                    Box(
                        modifier =
                            Modifier
                                .padding(end = 6.dp)
                                .size(48.dp)
                                .clickable(onClick = onOpenProfilePicker)
                                .testTag("profile_switcher_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.5.dp, NetflixRed, RoundedCornerShape(8.dp)),
                        ) {
                            ProfileAvatarArt(
                                avatarKey = activeProfile?.avatarKey ?: "cinema_red",
                                accentColorHex = activeProfile?.accentColorHex ?: "#E50914",
                                name = activeProfile?.name ?: "P",
                                size = 34.dp,
                            )
                        }
                    }
                }

                // Inline Search Bar
                if (showSearchBar) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text("Buscar canais, filmes ou séries em ${catalog.sourceLabel}...", color = SilverMuted) },
                        singleLine = true,
                        leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = NetflixRed) },
                        trailingIcon = {
                            if (searchQuery.isNotBlank()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Limpar", tint = SilverMuted)
                                }
                            }
                        },
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NetflixRed,
                                unfocusedBorderColor = CinemaBorder,
                                focusedContainerColor = CinemaCard,
                                unfocusedContainerColor = CinemaCard,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                            ),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("watch_search_input"),
                    )
                }

                // Dedicated Approved Playlists Strip + quick 1-tap "+ Nova" creator
                if (catalog.availablePlaylists.isNotEmpty() && !showSearchBar) {
                    SinglePlaylistIsolationBar(
                        playlists = catalog.availablePlaylists,
                        activeKey = catalog.activePlaylist?.key,
                        onSelect = onSelectSinglePlaylist,
                        onCreateNew = { showQuickCreatePlaylistDialog = true },
                    )
                }

                // Compact Functional + Language Filter Strip (MaxPlayer navigation tabs now live in BottomBar / Rail)
                if (!showSearchBar) {
                    if (catalog.allItems.isNotEmpty()) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = onlyFunctional,
                                onClick = { onlyFunctional = !onlyFunctional },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text =
                                            if (catalog.verifiedFunctionalCount > 0) "Funcionais (${catalog.verifiedFunctionalCount})"
                                            else "Somente funcionais",
                                        fontWeight = if (onlyFunctional) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                                colors =
                                    FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StatusOnline.copy(alpha = 0.22f),
                                        selectedLabelColor = StatusOnline,
                                        selectedLeadingIconColor = StatusOnline,
                                        containerColor = CinemaSurface,
                                        labelColor = SilverMuted,
                                    ),
                                border =
                                    FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = onlyFunctional,
                                        borderColor = CinemaBorder,
                                        selectedBorderColor = StatusOnline,
                                    ),
                                modifier = Modifier.testTag("watch_only_functional_chip"),
                            )

                            if (isBatchTesting || catalog.verifiedFunctionalCount == 0 || displayCatalog.liveChannels.size < 15) {
                                FilterChip(
                                    selected = isBatchTesting,
                                    onClick = onQuickTestFunctional,
                                    label = {
                                        Text(
                                            text = if (isBatchTesting) "Testando canais..." else "Testar canais",
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    },
                                    colors =
                                        FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = NetflixRedMuted,
                                            selectedLabelColor = Color.White,
                                            containerColor = CinemaCard,
                                            labelColor = ElectricCyan,
                                        ),
                                    border =
                                        FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = isBatchTesting,
                                            borderColor = ElectricCyan.copy(alpha = 0.5f),
                                            selectedBorderColor = NetflixRed,
                                        ),
                                    modifier = Modifier.testTag("watch_quick_test_chip"),
                                )
                            }

                            val orderedLangs =
                                listOf(
                                    LanguageFilterOption.PT_AND_SUBTITLED,
                                    LanguageFilterOption.PORTUGUESE_ONLY,
                                    LanguageFilterOption.SUBTITLED_ONLY,
                                    LanguageFilterOption.ALL,
                                    LanguageFilterOption.OTHER_ONLY,
                                )
                            orderedLangs.forEach { langOpt ->
                                val selected = selectedLanguageFilter == langOpt
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedLanguageFilter = langOpt
                                        userPickedLanguage = true
                                    },
                                    label = {
                                        Text(
                                            text = langOpt.shortLabel,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    },
                                    colors =
                                        FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                            selectedLabelColor = ElectricCyan,
                                            containerColor = CinemaSurface,
                                            labelColor = SilverMuted,
                                        ),
                                    border =
                                        FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = selected,
                                            borderColor = CinemaBorder,
                                            selectedBorderColor = ElectricCyan,
                                        ),
                                    modifier = Modifier.testTag("watch_lang_filter_${langOpt.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Main Streaming Content
        if (showSearchBar && searchQuery.isNotBlank()) {
            WatchSearchResultsList(
                query = searchQuery,
                results = searchResults,
                onPlay = onPlayItem,
                onOpenDetail = { openMediaDetails(it) },
                modifier = Modifier.weight(1f),
            )
        } else if (catalog.allItems.isEmpty()) {
            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (totalImportedVodCount > 0) {
                    VodQuickImportBanner(
                        totalImportedVodCount = totalImportedVodCount,
                        onImportAll = onImportAllVodsToPlaylist,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                WatchEmptyPlaylistState(
                    activePlaylist = catalog.activePlaylist,
                    availableCount = catalog.availablePlaylists.size,
                    filteredOutCount = catalog.filteredOutByRulesCount,
                    onCreatePlaylist = { showQuickCreatePlaylistDialog = true },
                    onOpenAdmImport = onGoToAdmImport,
                    onOpenAdmPlaylists = onGoToAdmPlaylists,
                    onOpenAdmDrawer = onOpenAdmDrawer,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (displayCatalog.allItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    SectionEmptyMessage(
                        if (enforceStrictFunctional) {
                            "Nenhum item funcional encontrado em \"${selectedLanguageFilter.label}\" nesta playlist."
                        } else {
                            "Nenhum item em \"${selectedLanguageFilter.label}\" nesta playlist."
                        }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (enforceStrictFunctional) {
                            OutlinedButton(onClick = { onlyFunctional = false }) {
                                Text("Incluir não testados", color = StatusOnline)
                            }
                        }
                        if (selectedLanguageFilter != LanguageFilterOption.ALL) {
                            OutlinedButton(
                                onClick = {
                                    selectedLanguageFilter = LanguageFilterOption.ALL
                                    userPickedLanguage = true
                                }
                            ) {
                                Text("Todos os idiomas", color = ElectricCyan)
                            }
                        }
                    }
                }
            }
        } else if (selectedSection == WatchSection.LIVE) {
            // Dedicated IPTV Channel App format (numbered TV channels + category/subdivision rail + inline filter)
            if (displayCatalog.liveChannels.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    SectionEmptyMessage("Nenhum canal ao vivo encontrado em \"${displayCatalog.sourceLabel}\".")
                }
            } else {
                IptvChannelsGuideView(
                    playlistName = displayCatalog.sourceLabel,
                    channels = displayCatalog.liveChannels,
                    onPlayChannel = onPlayItem,
                    onToggleMyList = onToggleMyList,
                    onOpenInfo = { openMediaDetails(it) },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("netflix_watch_feed"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (selectedSection) {
                    WatchSection.HOME -> {
                        val homeLive =
                            if (activeSubdivision == null) displayCatalog.liveChannels
                            else displayCatalog.liveChannels.filter { it.effectiveSubdivision.equals(activeSubdivision, ignoreCase = true) }
                        val homeMovies =
                            if (activeSubdivision == null) displayCatalog.movies
                            else displayCatalog.movies.filter { it.effectiveSubdivision.equals(activeSubdivision, ignoreCase = true) }
                        val homeHero =
                            if (activeSubdivision == null) displayCatalog.heroItem
                            else homeMovies.firstOrNull()
                                ?: displayCatalog.allItems.firstOrNull { it.effectiveSubdivision.equals(activeSubdivision, ignoreCase = true) }

                        if (sectionSubdivisions.size > 1) {
                            item(key = "home_subdivisions_strip") {
                                WatchSubdivisionsStrip(
                                    subdivisions = sectionSubdivisions,
                                    totalCount = displayCatalog.allItems.size,
                                    selectedSubdivision = activeSubdivision,
                                    onSelect = { selectedSubdivision = it },
                                )
                            }
                        }

                        homeHero?.let { hero ->
                            item(key = "hero_billboard") {
                                NetflixHeroBillboard(
                                    item = hero,
                                    playlistLabel = activeSubdivision ?: displayCatalog.sourceLabel,
                                    onPlay = { onPlayItem(hero) },
                                    onToggleMyList = { onToggleMyList(hero) },
                                    onOpenInfo = { openMediaDetails(hero) },
                                )
                            }
                        }

                        if (activeSubdivision == null && displayCatalog.continueWatching.isNotEmpty()) {
                            item(key = "continue_watching_shelf") {
                                ContinueWatchingShelf(
                                    profileName = activeProfile?.name ?: "você",
                                    items = displayCatalog.continueWatching,
                                    onPlay = onPlayItem,
                                    onRemove = onRemoveContinueWatching,
                                )
                            }
                        }

                        if (homeMovies.isNotEmpty()) {
                            item(key = "home_featured_movies_shelf") {
                                NetflixHorizontalShelf(
                                    shelf =
                                        WatchShelf(
                                            id = "home_movies",
                                            title = if (activeSubdivision != null) "Filmes • $activeSubdivision" else "Filmes em destaque",
                                            items = homeMovies.take(24),
                                            isLandscape = false,
                                        ),
                                    onPlay = onPlayItem,
                                    onOpenInfo = { openMediaDetails(it) },
                                    actionLabel = if (activeSubdivision == null) "Ver todos (${homeMovies.size})" else null,
                                    onActionClick = { onSelectSection(WatchSection.MOVIES) },
                                )
                            }
                        }

                        if (homeLive.isNotEmpty()) {
                            item(key = "home_live_tv_guide_strip") {
                                HomeLiveTvGuideStrip(
                                    channels = homeLive,
                                    onPlayChannel = onPlayItem,
                                    onToggleMyList = onToggleMyList,
                                    onOpenInfo = { openMediaDetails(it) },
                                    onOpenFullGuide = { onSelectSection(WatchSection.LIVE) },
                                )
                            }
                        }

                        if (activeSubdivision == null && displayCatalog.myListItems.isNotEmpty()) {
                            item(key = "home_my_list_shelf") {
                                NetflixHorizontalShelf(
                                    shelf = WatchShelf("my_list", "Minha Lista", displayCatalog.myListItems, isLandscape = false),
                                    onPlay = onPlayItem,
                                    onOpenInfo = { openMediaDetails(it) },
                                )
                            }
                        }

                        if (activeSubdivision == null && displayCatalog.topTenItems.size >= 3) {
                            item(key = "top_ten_shelf") {
                                TopTenShelf(
                                    playlistName = displayCatalog.sourceLabel,
                                    items = displayCatalog.topTenItems,
                                    onPlay = onPlayItem,
                                    onOpenInfo = { openMediaDetails(it) },
                                )
                            }
                        }

                        val cinemaShelves =
                            displayCatalog.shelves
                                .filter { shelf -> shelf.id != "live_now" && shelf.id != "movies_featured" && !shelf.items.all { it.isLive } }
                                .mapNotNull { shelf ->
                                    if (activeSubdivision == null) shelf
                                    else {
                                        val matching = shelf.items.filter { it.effectiveSubdivision.equals(activeSubdivision, ignoreCase = true) }
                                        if (matching.isEmpty()) null else shelf.copy(items = matching)
                                    }
                                }
                        items(cinemaShelves, key = { it.id }) { shelf ->
                            NetflixHorizontalShelf(
                                shelf = shelf,
                                onPlay = onPlayItem,
                                onOpenInfo = { item ->
                                    if (item.category == WatchMediaCategory.SERIES) {
                                        val s = displayCatalog.seriesGroups.firstOrNull { g ->
                                            g.seasons.values.flatten().any { it.itemKey == item.itemKey }
                                        }
                                        if (s != null) openSeriesDetails(s) else openMediaDetails(item)
                                    } else {
                                        openMediaDetails(item)
                                    }
                                },
                            )
                        }
                    }

                    WatchSection.LIVE -> {
                        // Handled above by dedicated IptvChannelsGuideView
                    }

                    WatchSection.MOVIES -> {
                        if (displayCatalog.movies.isEmpty()) {
                            item(key = "empty_movies") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SectionEmptyMessage("Nenhum filme aprovado em \"${displayCatalog.sourceLabel}\". Importe seus links VOD ou IPTV e envie para a playlist.")
                                    if (totalImportedVodCount > 0) {
                                        VodQuickImportBanner(
                                            totalImportedVodCount = totalImportedVodCount,
                                            onImportAll = onImportAllVodsToPlaylist,
                                        )
                                    }
                                }
                            }
                        } else {
                            val baseMovies =
                                if (activeSubdivision == null) displayCatalog.movies
                                else displayCatalog.movies.filter { it.effectiveSubdivision.equals(activeSubdivision, ignoreCase = true) }
                            val sortedMovies =
                                when (catalogSortMode) {
                                    CatalogSortMode.QUALITY ->
                                        baseMovies.sortedByDescending {
                                            it.score + (if (it.posterUrl.isNotBlank()) 20.0 else 0.0) + (it.serverCount * 8.0)
                                        }
                                    CatalogSortMode.RECENT ->
                                        baseMovies.sortedByDescending { it.year ?: 0 }
                                    CatalogSortMode.ALPHA ->
                                        baseMovies.sortedBy { it.title.lowercase() }
                                }

                            if (sectionSubdivisions.size > 1) {
                                item(key = "movies_subdivisions_strip") {
                                    WatchSubdivisionsStrip(
                                        subdivisions = sectionSubdivisions,
                                        totalCount = displayCatalog.movies.size,
                                        selectedSubdivision = activeSubdivision,
                                        onSelect = { selectedSubdivision = it },
                                    )
                                }
                            }

                            item(key = "movies_sort_bar") {
                                CatalogSortStrip(
                                    totalCount = sortedMovies.size,
                                    label = "Filmes",
                                    selectedSort = catalogSortMode,
                                    onSelectSort = { catalogSortMode = it },
                                )
                            }

                            val featuredMovie = sortedMovies.first()
                            item(key = "movies_hero_billboard") {
                                NetflixHeroBillboard(
                                    item = featuredMovie,
                                    playlistLabel = activeSubdivision?.let { "Filmes • $it" } ?: "Filmes • ${displayCatalog.sourceLabel}",
                                    onPlay = { openMediaDetails(featuredMovie) },
                                    onToggleMyList = { onToggleMyList(featuredMovie) },
                                    onOpenInfo = { openMediaDetails(featuredMovie) },
                                )
                            }

                            item(key = "movies_poster_grid") {
                                NetflixPosterGrid(
                                    items = sortedMovies,
                                    onSelect = { openMediaDetails(it) },
                                )
                            }
                        }
                    }

                    WatchSection.SERIES -> {
                        if (displayCatalog.seriesGroups.isEmpty()) {
                            item(key = "empty_series") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SectionEmptyMessage("Nenhuma série aprovada em \"${displayCatalog.sourceLabel}\". Importe seus links VOD ou IPTV e envie para a playlist.")
                                    if (totalImportedVodCount > 0) {
                                        VodQuickImportBanner(
                                            totalImportedVodCount = totalImportedVodCount,
                                            onImportAll = onImportAllVodsToPlaylist,
                                        )
                                    }
                                }
                            }
                        } else {
                            val baseSeries =
                                if (activeSubdivision == null) displayCatalog.seriesGroups
                                else displayCatalog.seriesGroups.filter {
                                    it.representativeItem.effectiveSubdivision.equals(activeSubdivision, ignoreCase = true)
                                }
                            val sortedSeries =
                                when (catalogSortMode) {
                                    CatalogSortMode.QUALITY ->
                                        baseSeries.sortedByDescending { it.score + (if (it.posterUrl.isNotBlank()) 20.0 else 0.0) }
                                    CatalogSortMode.RECENT ->
                                        baseSeries.sortedByDescending { it.year ?: 0 }
                                    CatalogSortMode.ALPHA ->
                                        baseSeries.sortedBy { it.title.lowercase() }
                                }

                            if (sectionSubdivisions.size > 1) {
                                item(key = "series_subdivisions_strip") {
                                    WatchSubdivisionsStrip(
                                        subdivisions = sectionSubdivisions,
                                        totalCount = displayCatalog.seriesGroups.size,
                                        selectedSubdivision = activeSubdivision,
                                        onSelect = { selectedSubdivision = it },
                                    )
                                }
                            }

                            item(key = "series_sort_bar") {
                                CatalogSortStrip(
                                    totalCount = sortedSeries.size,
                                    label = "Séries",
                                    selectedSort = catalogSortMode,
                                    onSelectSort = { catalogSortMode = it },
                                )
                            }

                            val featuredSeries = sortedSeries.first()
                            item(key = "series_hero_billboard") {
                                NetflixHeroBillboard(
                                    item = featuredSeries.representativeItem,
                                    playlistLabel = activeSubdivision?.let { "Séries • $it" } ?: "Séries • ${displayCatalog.sourceLabel}",
                                    onPlay = { openSeriesDetails(featuredSeries) },
                                    onToggleMyList = { onToggleMyList(featuredSeries.representativeItem) },
                                    onOpenInfo = { openSeriesDetails(featuredSeries) },
                                )
                            }

                            item(key = "series_poster_grid") {
                                NetflixPosterGrid(
                                    items = sortedSeries.map { grp ->
                                        grp.representativeItem.copy(
                                            title = grp.title,
                                            posterUrl = grp.posterUrl.ifBlank { grp.representativeItem.posterUrl },
                                        )
                                    },
                                    onSelect = { clicked ->
                                        val grp = sortedSeries.firstOrNull { it.representativeItem.itemKey == clicked.itemKey }
                                        if (grp != null) openSeriesDetails(grp) else openMediaDetails(clicked)
                                    },
                                )
                            }
                        }
                    }

                    WatchSection.MY_LIST -> {
                        if (displayCatalog.myListItems.isEmpty()) {
                            item(key = "empty_mylist") {
                                SectionEmptyMessage("Sua Lista está vazia nesta playlist. Toque em \"+ Minha Lista\" em qualquer título.")
                            }
                        } else {
                            items(displayCatalog.myListItems, key = { it.itemKey }) { item ->
                                MyListRowCard(
                                    item = item,
                                    onPlay = { onPlayItem(item) },
                                    onRemove = { onToggleMyList(item) },
                                    onOpenInfo = { openMediaDetails(item) },
                                )
                            }
                        }
                    }
                }
            }
        }

                // 3. MaxPlayer-style Bottom Navigation Bar on Portrait Phones
                if (!useNavRail) {
                    MaxPlayerBottomNavBar(
                        selectedSection = selectedSection,
                        liveCount = displayCatalog.liveChannels.size,
                        moviesCount = displayCatalog.movies.size,
                        seriesCount = displayCatalog.seriesGroups.size,
                        myListCount = displayCatalog.myListItems.size,
                        onSelectSection = onSelectSection,
                    )
                }
            }
        }
    }
}

@Composable
private fun MaxPlayerBottomNavBar(
    selectedSection: WatchSection,
    liveCount: Int,
    moviesCount: Int,
    seriesCount: Int,
    myListCount: Int,
    onSelectSection: (WatchSection) -> Unit,
) {
    NavigationBar(
        containerColor = CinemaSurface,
        contentColor = TextPrimary,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.testTag("maxplayer_bottom_nav"),
    ) {
        WatchSection.entries.forEach { sec ->
            val selected = selectedSection == sec
            val shortLabel =
                when (sec) {
                    WatchSection.HOME -> "Início"
                    WatchSection.LIVE -> if (liveCount > 0) "TV ($liveCount)" else "TV Ao Vivo"
                    WatchSection.MOVIES -> if (moviesCount > 0) "Filmes ($moviesCount)" else "Filmes"
                    WatchSection.SERIES -> if (seriesCount > 0) "Séries ($seriesCount)" else "Séries"
                    WatchSection.MY_LIST -> if (myListCount > 0) "Lista ($myListCount)" else "Lista"
                }
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectSection(sec) },
                icon = {
                    Icon(
                        imageVector = watchSectionIcon(sec),
                        contentDescription = sec.label,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = {
                    Text(
                        text = shortLabel,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors =
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        indicatorColor = NetflixRed,
                        unselectedIconColor = SilverMuted,
                        unselectedTextColor = SilverMuted,
                    ),
                modifier = Modifier.testTag("watch_tab_${sec.name.lowercase()}"),
            )
        }
    }
}

@Composable
private fun MaxPlayerNavigationRail(
    selectedSection: WatchSection,
    liveCount: Int,
    moviesCount: Int,
    seriesCount: Int,
    myListCount: Int,
    onSelectSection: (WatchSection) -> Unit,
) {
    NavigationRail(
        containerColor = CinemaSurface,
        contentColor = TextPrimary,
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.testTag("maxplayer_nav_rail"),
    ) {
        Spacer(Modifier.height(10.dp))
        WatchSection.entries.forEach { sec ->
            val selected = selectedSection == sec
            val label =
                when (sec) {
                    WatchSection.HOME -> "Início"
                    WatchSection.LIVE -> if (liveCount > 0) "TV ($liveCount)" else "TV Ao Vivo"
                    WatchSection.MOVIES -> if (moviesCount > 0) "Filmes ($moviesCount)" else "Filmes"
                    WatchSection.SERIES -> if (seriesCount > 0) "Séries ($seriesCount)" else "Séries"
                    WatchSection.MY_LIST -> if (myListCount > 0) "Lista ($myListCount)" else "Lista"
                }
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectSection(sec) },
                icon = {
                    Icon(
                        imageVector = watchSectionIcon(sec),
                        contentDescription = sec.label,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = {
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors =
                    NavigationRailItemDefaults.colors(
                        selectedIconColor = Color.White,
                        selectedTextColor = Color.White,
                        indicatorColor = NetflixRed,
                        unselectedIconColor = SilverMuted,
                        unselectedTextColor = SilverMuted,
                    ),
                modifier = Modifier.testTag("watch_tab_${sec.name.lowercase()}"),
            )
        }
    }
}

private fun watchSectionIcon(section: WatchSection) =
    when (section) {
        WatchSection.HOME -> AppIcons.Home
        WatchSection.LIVE -> AppIcons.LiveTv
        WatchSection.MOVIES -> AppIcons.Movie
        WatchSection.SERIES -> AppIcons.VideoLibrary
        WatchSection.MY_LIST -> AppIcons.Bookmark
    }

@Composable
private fun CatalogSortStrip(
    totalCount: Int,
    label: String,
    selectedSort: CatalogSortMode,
    onSelectSort: (CatalogSortMode) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$label ($totalCount)",
            color = TextPrimary,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
        )
        CatalogSortMode.entries.forEach { mode ->
            val sel = mode == selectedSort
            FilterChip(
                selected = sel,
                onClick = { onSelectSort(mode) },
                label = { Text(mode.label, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium) },
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                        selectedLabelColor = ElectricCyan,
                        containerColor = CinemaCard,
                        labelColor = SilverMuted,
                    ),
                border =
                    FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = sel,
                        borderColor = CinemaBorder,
                        selectedBorderColor = ElectricCyan,
                    ),
                modifier = Modifier.testTag("catalog_sort_${mode.name.lowercase()}"),
            )
        }
    }
}

@Composable
private fun VodQuickImportBanner(
    totalImportedVodCount: Int,
    onImportAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Você já importou $totalImportedVodCount filme(s)/série(s) VOD!",
                color = Color.White,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Envie todo o catálogo importado para esta playlist com capas, sinopses e melhor servidor automático.",
                color = SilverMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = onImportAll,
                colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("watch_bring_all_vod_button"),
            ) {
                Icon(AppIcons.PlaylistAdd, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("Trazer catálogo VOD ($totalImportedVodCount) para cá", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SinglePlaylistIsolationBar(
    playlists: List<WatchPlaylistOption>,
    activeKey: String?,
    onSelect: (String) -> Unit,
    onCreateNew: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp)
                    .testTag("single_playlist_bar"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "PLAYLISTS:",
                color = SilverMuted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
            playlists.forEach { opt ->
                val active = opt.key == activeKey
                Surface(
                    color = if (active) NetflixRedMuted else CinemaSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (active) NetflixRed else CinemaBorder),
                    modifier =
                        Modifier
                            .clickable { onSelect(opt.key) }
                            .testTag("single_playlist_chip_${opt.key}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (active) NetflixRed else SilverMuted.copy(alpha = 0.4f)),
                        )
                        Text(
                            text = "${opt.name} (${opt.itemCount})",
                            color = if (active) Color.White else SilverMuted,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
            Surface(
                color = ElectricCyan.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                modifier =
                    Modifier
                        .clickable(onClick = onCreateNew)
                        .testTag("watch_quick_new_playlist_chip"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = "Criar nova playlist",
                        tint = ElectricCyan,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Nova",
                        color = ElectricCyan,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun NetflixHeroBillboard(
    item: WatchMediaItem,
    playlistLabel: String,
    onPlay: () -> Unit,
    onToggleMyList: () -> Unit,
    onOpenInfo: () -> Unit,
) {
    val fallbackBackdrop = painterResource(R.drawable.img_netflix_hero_backdrop_1798290075703)
    var heroImageFailed by remember(item.posterUrl) { mutableStateOf(false) }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(370.dp)
                .testTag("netflix_hero_billboard"),
    ) {
        if (item.posterUrl.isNotBlank() && !heroImageFailed) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                placeholder = fallbackBackdrop,
                error = fallbackBackdrop,
                onError = { heroImageFailed = true },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AsyncImage(
                model = R.drawable.img_netflix_hero_backdrop_1798290075703,
                contentDescription = item.title,
                placeholder = fallbackBackdrop,
                error = fallbackBackdrop,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Dramatic Netflix cinema gradient vignette
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops =
                                arrayOf(
                                    0.0f to CinemaBlack.copy(alpha = 0.45f),
                                    0.35f to Color.Transparent,
                                    0.72f to CinemaBlack.copy(alpha = 0.86f),
                                    1.0f to CinemaBlack,
                                )
                        )
                    ),
        )

        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                Surface(
                    color = NetflixRed,
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = if (item.isLive) "● AO VIVO" else item.category.label.uppercase(),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (item.isVerifiedFunctional) {
                    Surface(
                        color = StatusOnline.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = "ONLINE",
                            color = StatusOnline,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
                if (item.isPortuguese || item.isSubtitled) {
                    Surface(
                        color = ElectricCyan.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = if (item.isPortuguese && item.isSubtitled) "PT • LEG" else if (item.isPortuguese) "PT" else "LEG",
                            color = ElectricCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
                if (item.qualityBadge.isNotBlank()) {
                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = item.qualityBadge,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
                Text(
                    text = "${item.effectiveSubdivision} • $playlistLabel",
                    color = SilverMuted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = item.title,
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("hero_play_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Assistir",
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Button(
                    onClick = onToggleMyList,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("hero_mylist_button"),
                ) {
                    Icon(
                        imageVector = if (item.isInMyList) Icons.Filled.Check else AppIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (item.isInMyList) "Na Lista" else "Minha Lista",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(48.dp).clickable(onClick = onOpenInfo).testTag("hero_info_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(AppIcons.Info, contentDescription = "Detalhes", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueWatchingShelf(
    profileName: String,
    items: List<WatchMediaItem>,
    onPlay: (WatchMediaItem) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Continuar assistindo para $profileName",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { "cw_${it.itemKey}" }) { item ->
                Surface(
                    color = CinemaCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CinemaBorder),
                    modifier = Modifier.width(204.dp).clickable { onPlay(item) },
                ) {
                    Column {
                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                            PosterArtwork(item = item, modifier = Modifier.fillMaxSize())
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    shape = CircleShape,
                                    border = BorderStroke(1.5.dp, Color.White),
                                ) {
                                    Icon(
                                        Icons.Filled.PlayArrow,
                                        contentDescription = "Continuar",
                                        tint = Color.White,
                                        modifier = Modifier.padding(8.dp).size(22.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemove(item.itemKey) },
                                modifier = Modifier.align(Alignment.TopEnd),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Remover do histórico", tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                        LinearProgressIndicator(
                            progress = { if (item.isLive) 1f else item.progressFraction.coerceAtLeast(0.08f) },
                            color = NetflixRed,
                            trackColor = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                        )
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                text = item.title,
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.episodeCode ?: item.groupTitle,
                                color = SilverMuted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopTenShelf(
    playlistName: String,
    items: List<WatchMediaItem>,
    onPlay: (WatchMediaItem) -> Unit,
    onOpenInfo: (WatchMediaItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Top 10 em $playlistName",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(items, key = { _, it -> "top_${it.itemKey}" }) { index, item ->
                Box(
                    modifier =
                        Modifier
                            .width(152.dp)
                            .height(186.dp)
                            .clickable { onOpenInfo(item) },
                ) {
                    Text(
                        text = "${index + 1}",
                        fontSize = 84.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.align(Alignment.BottomStart).offset(x = (-4).dp, y = 10.dp),
                    )
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier =
                            Modifier
                                .align(Alignment.CenterEnd)
                                .width(116.dp)
                                .height(172.dp)
                                .clickable { onPlay(item) },
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            PosterArtwork(item = item, modifier = Modifier.fillMaxSize())
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                            )
                                        ),
                            )
                            Text(
                                text = item.title,
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchSubdivisionsStrip(
    subdivisions: List<Pair<String, Int>>,
    totalCount: Int,
    selectedSubdivision: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .testTag("watch_subdivision_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = selectedSubdivision == null,
            onClick = { onSelect(null) },
            label = {
                Text(
                    text = "Todas ($totalCount)",
                    fontWeight = if (selectedSubdivision == null) FontWeight.Bold else FontWeight.Medium,
                )
            },
            colors =
                FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color.White,
                    selectedLabelColor = Color.Black,
                    containerColor = CinemaCard,
                    labelColor = SilverMuted,
                ),
            border =
                FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selectedSubdivision == null,
                    borderColor = CinemaBorder,
                    selectedBorderColor = Color.White,
                ),
            modifier = Modifier.testTag("watch_sub_all"),
        )
        subdivisions.forEach { (name, count) ->
            val selected = selectedSubdivision.equals(name, ignoreCase = true)
            FilterChip(
                selected = selected,
                onClick = { onSelect(if (selected) null else name) },
                label = {
                    Text(
                        text = "$name ($count)",
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                },
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color.White,
                        selectedLabelColor = Color.Black,
                        containerColor = CinemaCard,
                        labelColor = SilverMuted,
                    ),
                border =
                    FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = CinemaBorder,
                        selectedBorderColor = Color.White,
                    ),
                modifier = Modifier.testTag("watch_sub_$name"),
            )
        }
    }
}

@Composable
private fun NetflixPosterGrid(
    items: List<WatchMediaItem>,
    onSelect: (WatchMediaItem) -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("netflix_movies_poster_grid"),
    ) {
        val columns =
            when {
                maxWidth >= 900.dp -> 6
                maxWidth >= 600.dp -> 4
                else -> 3
            }
        val rows = remember(items, columns) { items.chunked(columns) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { item ->
                        PosterPortraitCard(
                            item = item,
                            onClick = { onSelect(item) },
                            modifier = Modifier.weight(1f).aspectRatio(2f / 3f),
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixHorizontalShelf(
    shelf: WatchShelf,
    onPlay: (WatchMediaItem) -> Unit,
    onOpenInfo: (WatchMediaItem) -> Unit,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = shelf.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onActionClick != null) {
                TextButton(onClick = onActionClick) {
                    Text(actionLabel, color = ElectricCyan, fontWeight = FontWeight.Bold)
                }
            } else {
                Text(
                    text = "${shelf.items.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SilverMuted,
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shelf.items, key = { "${shelf.id}_${it.itemKey}" }) { item ->
                if (shelf.isLandscape || item.isLive) {
                    LiveLandscapeCard(item = item, onPlay = { onPlay(item) }, onOpenInfo = { onOpenInfo(item) })
                } else {
                    PosterPortraitCard(item = item, onClick = { onOpenInfo(item) })
                }
            }
        }
    }
}

@Composable
private fun LiveLandscapeCard(
    item: WatchMediaItem,
    onPlay: () -> Unit,
    onOpenInfo: () -> Unit,
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CinemaBorder),
        modifier =
            Modifier
                .width(196.dp)
                .clickable(onClick = onPlay)
                .testTag("watch_live_card_${item.itemKey}"),
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                PosterArtwork(item = item, modifier = Modifier.fillMaxSize())
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.72f)))),
                )
                Surface(
                    color = NetflixRed,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                ) {
                    Text(
                        text = "● AO VIVO",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
                if (item.qualityBadge.isNotBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    ) {
                        Text(
                            text = item.qualityBadge,
                            color = ElectricCyan,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onOpenInfo,
                    modifier = Modifier.align(Alignment.BottomEnd),
                ) {
                    Icon(AppIcons.Info, contentDescription = "Info", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = item.title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.groupTitle,
                    color = SilverMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PosterPortraitCard(
    item: WatchMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(126.dp).height(188.dp),
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (item.isVerifiedFunctional) StatusOnline.copy(alpha = 0.35f) else CinemaBorder),
        modifier =
            modifier
                .clickable(onClick = onClick)
                .testTag("watch_poster_card_${item.itemKey}"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            PosterArtwork(item = item, modifier = Modifier.fillMaxSize())
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops =
                                    arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.25f),
                                        0.48f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.94f),
                                    )
                            )
                        ),
            )
            // Top-left language & online indicator
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.isVerifiedFunctional) {
                    Box(
                        modifier = Modifier.size(7.dp).clip(CircleShape).background(StatusOnline),
                    )
                }
                if (item.isPortuguese || item.isSubtitled) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = if (item.isPortuguese) "PT" else "LEG",
                            color = ElectricCyan,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            if (item.qualityBadge.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.76f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    Text(
                        text = item.qualityBadge,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitleLine =
                    buildString {
                        if (item.year != null) append(item.year)
                        if (item.effectiveSubdivision.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(item.effectiveSubdivision)
                        }
                    }
                if (subtitleLine.isNotBlank()) {
                    Text(
                        text = subtitleLine,
                        color = SilverMuted,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PosterArtwork(
    item: WatchMediaItem,
    modifier: Modifier = Modifier,
) {
    var loadFailed by remember(item.posterUrl) { mutableStateOf(false) }
    var loadSucceeded by remember(item.posterUrl) { mutableStateOf(false) }

    val paletteIndex = remember(item.title) { kotlin.math.abs(item.title.hashCode()) % 6 }
    val gradient =
        when (item.category) {
            WatchMediaCategory.LIVE -> listOf(Color(0xFF2B111C), Color(0xFF141B2D), Color(0xFF0E0F16))
            WatchMediaCategory.MOVIE ->
                when (paletteIndex) {
                    0 -> listOf(Color(0xFF6B0F1A), Color(0xFF2B0E1E), Color(0xFF0F0E15))
                    1 -> listOf(Color(0xFF133B5C), Color(0xFF1E2022), Color(0xFF0D0E14))
                    2 -> listOf(Color(0xFF4A2511), Color(0xFF241612), Color(0xFF0E0E14))
                    3 -> listOf(Color(0xFF1B4332), Color(0xFF122620), Color(0xFF0C1012))
                    4 -> listOf(Color(0xFF3C1642), Color(0xFF1D1128), Color(0xFF0E0E14))
                    else -> listOf(Color(0xFF5A1818), Color(0xFF1C1722), Color(0xFF0D0E14))
                }
            WatchMediaCategory.SERIES ->
                when (paletteIndex % 3) {
                    0 -> listOf(Color(0xFF0B3954), Color(0xFF161D2F), Color(0xFF0C0E15))
                    1 -> listOf(Color(0xFF2D1E5F), Color(0xFF15162A), Color(0xFF0C0E15))
                    else -> listOf(Color(0xFF16425B), Color(0xFF15202B), Color(0xFF0C0E15))
                }
        }

    Box(modifier = modifier.background(Brush.linearGradient(gradient))) {
        // Stylized cinema poster fallback underneath (visible while loading or if remote image fails)
        if (!loadSucceeded) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            if (item.category == WatchMediaCategory.MOVIE) NetflixRed
                            else if (item.category == WatchMediaCategory.SERIES) ElectricCyan
                            else NetflixRed.copy(alpha = 0.7f)
                        ),
            )
            Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector =
                        when (item.category) {
                            WatchMediaCategory.LIVE -> AppIcons.LiveTv
                            WatchMediaCategory.MOVIE -> AppIcons.Movie
                            WatchMediaCategory.SERIES -> AppIcons.VideoLibrary
                        },
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.32f),
                    modifier = Modifier.size(34.dp),
                )
                if (item.year != null) {
                    Text(
                        text = item.year.toString(),
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
            }
        }

        if (item.posterUrl.isNotBlank() && !loadFailed) {
            AsyncImage(
                model = item.posterUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                onSuccess = { loadSucceeded = true },
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SeriesRowCard(
    series: WatchSeriesGroup,
    onClick: () -> Unit,
    onPlayFirst: () -> Unit,
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CinemaBorder),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(width = 76.dp, height = 106.dp).clip(RoundedCornerShape(8.dp))) {
                PosterArtwork(item = series.representativeItem, modifier = Modifier.fillMaxSize())
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(series.title, color = TextPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
                Text(
                    text = "${series.seasonCount} temporada(s) • ${series.episodeCount} episódio(s)",
                    color = NetflixRed,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(series.groupTitle, color = SilverMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            IconButton(onClick = onPlayFirst) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Assistir série", tint = Color.White)
            }
        }
    }
}

@Composable
private fun MyListRowCard(
    item: WatchMediaItem,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onOpenInfo: () -> Unit,
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CinemaBorder),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onOpenInfo),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(width = 96.dp, height = 58.dp).clip(RoundedCornerShape(8.dp))) {
                PosterArtwork(item = item, modifier = Modifier.fillMaxSize())
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, color = TextPrimary, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${item.category.label} • ${item.groupTitle}", color = SilverMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Assistir", tint = Color.White)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = "Remover da lista", tint = SilverMuted)
            }
        }
    }
}

@Composable
private fun WatchSearchResultsList(
    query: String,
    results: List<WatchMediaItem>,
    onPlay: (WatchMediaItem) -> Unit,
    onOpenDetail: (WatchMediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (results.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Nenhum resultado para \"$query\" nesta playlist.", color = SilverMuted)
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(results, key = { "sr_${it.itemKey}" }) { item ->
                Surface(
                    color = CinemaCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CinemaBorder),
                    modifier = Modifier.fillMaxWidth().clickable { onPlay(item) },
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(width = 84.dp, height = 50.dp).clip(RoundedCornerShape(6.dp))) {
                            PosterArtwork(item = item, modifier = Modifier.fillMaxSize())
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, color = TextPrimary, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${item.category.label} • ${item.groupTitle}", color = SilverMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        IconButton(onClick = { onOpenDetail(item) }) {
                            Icon(AppIcons.Info, contentDescription = "Detalhes", tint = SilverMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchEmptyPlaylistState(
    activePlaylist: WatchPlaylistOption?,
    availableCount: Int,
    filteredOutCount: Int,
    onCreatePlaylist: () -> Unit,
    onOpenAdmImport: () -> Unit,
    onOpenAdmPlaylists: () -> Unit,
    onOpenAdmDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewBackdrop = if (LocalInspectionMode.current) painterResource(R.drawable.img_netflix_hero_backdrop_1798290075703) else null
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = R.drawable.img_netflix_hero_backdrop_1798290075703,
            contentDescription = null,
            placeholder = previewBackdrop,
            error = previewBackdrop,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(modifier = Modifier.fillMaxSize().background(CinemaBlack.copy(alpha = 0.82f)))
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text =
                    if (activePlaylist != null) "\"${activePlaylist.name}\" ainda está vazia"
                    else "Apenas suas playlists aprovadas",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text =
                    if (filteredOutCount > 0) {
                        "$filteredOutCount item(ns) foram filtrados por estarem offline ou pelas regras de segurança/Kids."
                    } else if (activePlaylist != null) {
                        "Vá em Importar, cole seus links, teste os canais e toque em + Playlist para adicioná-los em \"${activePlaylist.name}\"."
                    } else {
                        "Todos os links pré-carregados foram removidos. Crie uma playlist e importe seus próprios links para testar e aprovar."
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = SilverMuted,
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onOpenAdmImport,
                colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("empty_watch_import_button"),
            ) {
                Icon(AppIcons.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Importar Links e Testar", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onCreatePlaylist,
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("empty_watch_create_playlist_button"),
            ) {
                Icon(AppIcons.PlaylistAdd, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Criar Nova Playlist", color = ElectricCyan, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = if (availableCount > 0) onOpenAdmPlaylists else onOpenAdmDrawer,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("empty_watch_adm_button"),
            ) {
                Icon(AppIcons.AdminPanelSettings, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (availableCount > 0) "Gerenciar Minhas Playlists" else "Abrir Menu ADM Lateral", color = Color.White)
            }
        }
    }
}

@Composable
private fun SectionEmptyMessage(text: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = SilverMuted, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MediaDetailDialog(
    item: WatchMediaItem,
    onPlay: (WatchMediaItem) -> Unit,
    onToggleMyList: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedServer by remember(item.itemKey) {
        mutableStateOf(
            item.alternateServers.firstOrNull { it.streamUrl == item.streamUrl }
                ?: item.alternateServers.firstOrNull()
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        title = {
            Text(item.title, color = TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
                    PosterArtwork(item = item, modifier = Modifier.fillMaxSize())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(color = NetflixRed, shape = RoundedCornerShape(4.dp)) {
                        Text(item.category.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                    if (item.qualityBadge.isNotBlank()) {
                        Surface(color = CinemaCard, shape = RoundedCornerShape(4.dp)) {
                            Text(item.qualityBadge, color = ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                    if (item.score > 0.0) {
                        Surface(color = CinemaCard, shape = RoundedCornerShape(4.dp)) {
                            Text("Score ${item.score.toInt()}", color = StatusOnline, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                }
                Text("Categoria: ${item.groupTitle}", color = SilverMuted, style = MaterialTheme.typography.bodySmall)
                if (item.alternateServers.size > 1) {
                    Text(
                        text = "${item.alternateServers.size} servidores disponíveis (escolha qual deseja usar):",
                        color = ElectricCyan,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item.alternateServers.forEach { srv ->
                            val isSelected = selectedServer?.streamUrl == srv.streamUrl
                            val meta = listOf(srv.qualityBadge, srv.languageLabel).filter { it.isNotBlank() }.joinToString(" • ")
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedServer = srv },
                                label = {
                                    Text(
                                        text = if (meta.isNotBlank()) "${srv.label} ($meta)" else srv.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors =
                                    FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NetflixRed,
                                        selectedLabelColor = Color.White,
                                        containerColor = CinemaCard,
                                        labelColor = SilverMuted,
                                    ),
                                modifier = Modifier.testTag("detail_server_chip_${srv.id}"),
                            )
                        }
                    }
                } else if (item.serverCount > 1) {
                    Text("${item.serverCount} servidores ativos com failover automático", color = ElectricCyan, style = MaterialTheme.typography.bodySmall)
                }
                if (item.synopsis.isNotBlank()) {
                    Text(item.synopsis, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = { onPlay(selectedServer?.let { item.withServer(it) } ?: item) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Assistir agora", fontWeight = FontWeight.ExtraBold)
                }
                OutlinedButton(
                    onClick = onToggleMyList,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(if (item.isInMyList) Icons.Filled.Check else AppIcons.Add, contentDescription = null, tint = TextPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (item.isInMyList) "Remover da Minha Lista" else "Adicionar à Minha Lista", color = TextPrimary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar", color = SilverMuted) }
        },
    )
}

@Composable
private fun SeriesDetailDialog(
    series: WatchSeriesGroup,
    onPlayEpisode: (WatchMediaItem) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val seasonNumbers = remember(series) { series.seasons.keys.toList() }
    var selectedSeason by remember(series) { mutableStateOf(seasonNumbers.firstOrNull() ?: 1) }
    val episodes = series.seasons[selectedSeason].orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        title = {
            Column {
                Text(series.title, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text("${series.seasonCount} temporada(s) • ${series.episodeCount} episódio(s)", color = SilverMuted, style = MaterialTheme.typography.labelMedium)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
                    PosterArtwork(item = series.representativeItem, modifier = Modifier.fillMaxSize())
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    seasonNumbers.forEach { sNum ->
                        val active = sNum == selectedSeason
                        FilterChip(
                            selected = active,
                            onClick = { selectedSeason = sNum },
                            label = { Text("Temporada $sNum") },
                            colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NetflixRed,
                                    selectedLabelColor = Color.White,
                                    containerColor = CinemaCard,
                                    labelColor = SilverMuted,
                                ),
                        )
                    }
                }
                episodes.forEach { ep ->
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier = Modifier.fillMaxWidth().clickable { onPlayEpisode(ep) },
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = ep.episodeCode ?: "EP",
                                    color = NetflixRed,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = ep.title,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Reproduzir", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            if (ep.progressFraction > 0f) {
                                LinearProgressIndicator(
                                    progress = { ep.progressFraction },
                                    color = NetflixRed,
                                    trackColor = Color.White.copy(alpha = 0.15f),
                                    modifier = Modifier.fillMaxWidth().height(3.dp),
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { onToggleMyList(series.representativeItem) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(if (series.representativeItem.isInMyList) Icons.Filled.Check else AppIcons.Add, contentDescription = null, tint = TextPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (series.representativeItem.isInMyList) "Na Minha Lista" else "Adicionar à Minha Lista", color = TextPrimary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar", color = SilverMuted) }
        },
    )
}

@Composable
private fun WatchVodExpansionCard(
    totalCount: Int,
    isImportingVod: Boolean,
    isLoadingMoreVod: Boolean,
    onAddVodLinks: () -> Unit,
    onLoadMoreFree: () -> Unit,
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CinemaBorder),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .testTag("watch_expand_vod_card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Adicionar mais filmes e séries ($totalCount no catálogo)",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Cole quantos links VOD quiser (M3U VOD, JSON, RSS, Stremio manifest.json ou links .mp4/.mkv/.m3u8) ou carregue mais títulos gratuitos.",
                style = MaterialTheme.typography.bodySmall,
                color = SilverMuted,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onAddVodLinks,
                    enabled = !isImportingVod,
                    colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("watch_open_vod_dialog_btn"),
                ) {
                    if (isImportingVod) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text("Lendo...", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Colar links VOD", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onLoadMoreFree,
                    enabled = !isLoadingMoreVod,
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("watch_load_more_vod_btn"),
                ) {
                    if (isLoadingMoreVod) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ElectricCyan)
                        Spacer(Modifier.width(6.dp))
                        Text("Buscando...", color = ElectricCyan, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                    } else {
                        Text("+ Filmes grátis", color = ElectricCyan, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddVodLinksDialog(
    isImportingVod: Boolean,
    isLoadingMoreVod: Boolean,
    onImportText: (rawText: String, sourceName: String, skipDangerous: Boolean) -> Unit,
    onImportFile: (uri: Uri, sourceName: String, skipDangerous: Boolean) -> Unit,
    onLoadMoreFreeCatalog: () -> Unit,
    onOpenAdmVod: () -> Unit,
    onDismiss: () -> Unit,
) {
    var sourceName by remember { mutableStateOf("") }
    var linksInput by remember { mutableStateOf("") }
    var skipDangerous by remember { mutableStateOf(true) }

    val pickVodFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                onImportFile(uri, sourceName, skipDangerous)
            }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Adicionar links VOD",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Fechar", tint = SilverMuted)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Cole 1 ou vários links para assistir online dentro do app (sem baixar o filme): addons Stremio (manifest.json), listas .m3u/.m3u8 VOD, repositórios GitHub/Gist, Archive.org, vídeos diretos (.mp4/.mkv) ou links magnet (com Debrid). Títulos repetidos viram múltiplos servidores.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SilverMuted,
                )

                OutlinedTextField(
                    value = sourceName,
                    onValueChange = { sourceName = it },
                    label = { Text("Nome da fonte VOD (opcional)", color = SilverMuted) },
                    placeholder = { Text("Ex: Meus Filmes HD", color = SilverMuted.copy(alpha = 0.7f)) },
                    singleLine = true,
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NetflixRed,
                            unfocusedBorderColor = CinemaBorder,
                            focusedContainerColor = CinemaCard,
                            unfocusedContainerColor = CinemaCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("watch_vod_name_input"),
                )

                OutlinedTextField(
                    value = linksInput,
                    onValueChange = { linksInput = it },
                    label = { Text("Cole seus links VOD aqui (1 ou vários)", color = SilverMuted) },
                    placeholder = {
                        Text(
                            "https://exemplo.com/filmes.m3u\nhttps://exemplo.com/filme.mp4\nhttps://addon.exemplo/manifest.json",
                            color = SilverMuted.copy(alpha = 0.65f),
                        )
                    },
                    minLines = 4,
                    maxLines = 8,
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NetflixRed,
                            unfocusedBorderColor = CinemaBorder,
                            focusedContainerColor = CinemaCard,
                            unfocusedContainerColor = CinemaCard,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("watch_vod_links_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { pickVodFileLauncher.launch(arrayOf("text/*", "audio/x-mpegurl", "application/json", "*/*")) },
                        enabled = !isImportingVod,
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("watch_vod_pick_file_button"),
                    ) {
                        Text("Arquivo .txt/.m3u", color = TextPrimary, maxLines = 1, softWrap = false, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onLoadMoreFreeCatalog,
                        enabled = !isLoadingMoreVod,
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("watch_vod_load_more_dialog_button"),
                    ) {
                        Text(
                            text = if (isLoadingMoreVod) "Carregando..." else "+ Filmes grátis",
                            color = ElectricCyan,
                            maxLines = 1,
                            softWrap = false,
                            fontSize = 12.sp,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Bloquear links de risco (.apk/.exe)",
                        style = MaterialTheme.typography.bodySmall,
                        color = SilverMuted,
                    )
                    Switch(checked = skipDangerous, onCheckedChange = { skipDangerous = it })
                }

                if (isImportingVod || isLoadingMoreVod) {
                    LinearProgressIndicator(
                        color = NetflixRed,
                        trackColor = CinemaBorder,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                TextButton(
                    onClick = onOpenAdmVod,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Gerenciar fontes VOD no ADM", color = ElectricCyan)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (linksInput.isNotBlank()) {
                        onImportText(linksInput, sourceName, skipDangerous)
                        linksInput = ""
                        sourceName = ""
                    }
                },
                enabled = !isImportingVod && linksInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                modifier = Modifier.height(48.dp).testTag("watch_vod_submit_button"),
            ) {
                Text(if (isImportingVod) "Importando..." else "Importar VODs", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp),
            ) {
                Text("Fechar", color = SilverMuted)
            }
        },
    )
}
