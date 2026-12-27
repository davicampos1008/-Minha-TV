package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import com.example.domain.StreamLanguageClassifier
import com.example.domain.WatchMediaCategory
import com.example.domain.WatchMediaItem
import com.example.domain.WatchPlaylistOption
import com.example.domain.WatchSection
import com.example.domain.WatchSeriesGroup
import com.example.domain.WatchShelf
import com.example.ui.components.HomeLiveTvGuideStrip
import com.example.ui.components.IptvChannelsGuideView
import com.example.ui.icons.AppIcons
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

@Composable
fun NetflixWatchScreen(
    activeProfile: UserProfileEntity?,
    catalog: NetflixCatalogSnapshot,
    selectedSection: WatchSection,
    searchQuery: String,
    onOpenAdmDrawer: () -> Unit,
    onOpenProfilePicker: () -> Unit,
    onSelectSection: (WatchSection) -> Unit,
    onSelectSinglePlaylist: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPlayItem: (WatchMediaItem) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onRemoveContinueWatching: (String) -> Unit,
    onGoToAdmImport: () -> Unit,
    onGoToAdmPlaylists: () -> Unit,
    isTvMirroringActive: Boolean = false,
    nearbyTvCount: Int = 0,
    onOpenTvMirroring: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showSearchBar by remember { mutableStateOf(false) }
    var showPlaylistDropdown by remember { mutableStateOf(false) }
    var selectedLanguageFilter by remember { mutableStateOf(LanguageFilterOption.ALL) }
    var detailItem by remember { mutableStateOf<WatchMediaItem?>(null) }
    var detailSeries by remember { mutableStateOf<WatchSeriesGroup?>(null) }

    val displayCatalog =
        remember(catalog, selectedLanguageFilter) {
            if (selectedLanguageFilter == LanguageFilterOption.ALL) {
                catalog
            } else {
                fun matchesItem(item: WatchMediaItem): Boolean =
                    StreamLanguageClassifier.matches(
                        name = item.title,
                        groupTitle = item.groupTitle,
                        url = item.streamUrl,
                        sourceHint = catalog.sourceLabel,
                        filter = selectedLanguageFilter,
                    )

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
                    movieShelves = filteredMovieShelves,
                )
            }
        }

    val searchResults =
        remember(searchQuery, displayCatalog.allItems) {
            val q = searchQuery.trim().lowercase()
            if (q.isBlank()) emptyList()
            else displayCatalog.allItems.filter {
                it.title.lowercase().contains(q) ||
                    it.groupTitle.lowercase().contains(q) ||
                    (it.seriesTitle?.lowercase()?.contains(q) == true)
            }
        }

    if (detailSeries != null) {
        SeriesDetailDialog(
            series = detailSeries!!,
            onPlayEpisode = { ep ->
                detailSeries = null
                onPlayItem(ep)
            },
            onToggleMyList = onToggleMyList,
            onDismiss = { detailSeries = null },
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
            SeriesDetailDialog(
                series = matchingSeries,
                onPlayEpisode = { ep ->
                    detailItem = null
                    onPlayItem(ep)
                },
                onToggleMyList = onToggleMyList,
                onDismiss = { detailItem = null },
            )
        } else {
            MediaDetailDialog(
                item = detailItem!!,
                onPlay = {
                    val target = detailItem!!
                    detailItem = null
                    onPlayItem(target)
                },
                onToggleMyList = {
                    onToggleMyList(detailItem!!)
                    detailItem = detailItem!!.copy(isInMyList = !detailItem!!.isInMyList)
                },
                onDismiss = { detailItem = null },
            )
        }
    }

    Column(
        modifier = modifier.fillMaxSize().background(CinemaBlack),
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

                // Dedicated Single-Playlist Strip (when multiple playlists exist, lets user tap 1 at a time!)
                if (catalog.availablePlaylists.size > 1 && !showSearchBar) {
                    SinglePlaylistIsolationBar(
                        playlists = catalog.availablePlaylists,
                        activeKey = catalog.activePlaylist?.key,
                        onSelect = onSelectSinglePlaylist,
                    )
                }

                // Netflix Category Pill Row: Início | Ao Vivo | Filmes | Séries | Minha Lista
                if (!showSearchBar) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WatchSection.entries.forEach { sec ->
                            val selected = selectedSection == sec
                            val countSuffix =
                                when (sec) {
                                    WatchSection.LIVE -> if (displayCatalog.liveChannels.isNotEmpty()) " (${displayCatalog.liveChannels.size})" else ""
                                    WatchSection.MOVIES -> if (displayCatalog.movies.isNotEmpty()) " (${displayCatalog.movies.size})" else ""
                                    WatchSection.SERIES -> if (displayCatalog.seriesGroups.isNotEmpty()) " (${displayCatalog.seriesGroups.size})" else ""
                                    WatchSection.MY_LIST -> if (displayCatalog.myListItems.isNotEmpty()) " (${displayCatalog.myListItems.size})" else ""
                                    WatchSection.HOME -> ""
                                }
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSection(sec) },
                                label = {
                                    Text(
                                        text = "${sec.label}$countSuffix",
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                                colors =
                                    FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NetflixRed,
                                        selectedLabelColor = Color.White,
                                        containerColor = CinemaCard,
                                        labelColor = SilverMuted,
                                    ),
                                border =
                                    FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = CinemaBorder,
                                        selectedBorderColor = NetflixRed,
                                    ),
                                modifier = Modifier.testTag("watch_tab_${sec.name.lowercase()}"),
                            )
                        }
                    }

                    // Compact Language Filter Strip (Português / Legendados / Outros)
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
                            LanguageFilterOption.entries.forEach { langOpt ->
                                val selected = selectedLanguageFilter == langOpt
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedLanguageFilter = langOpt },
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
                onOpenDetail = { detailItem = it },
                modifier = Modifier.weight(1f),
            )
        } else if (catalog.allItems.isEmpty()) {
            WatchEmptyPlaylistState(
                activePlaylist = catalog.activePlaylist,
                availableCount = catalog.availablePlaylists.size,
                filteredOutCount = catalog.filteredOutByRulesCount,
                onOpenAdmImport = onGoToAdmImport,
                onOpenAdmPlaylists = onGoToAdmPlaylists,
                onOpenAdmDrawer = onOpenAdmDrawer,
                modifier = Modifier.weight(1f),
            )
        } else if (displayCatalog.allItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    SectionEmptyMessage("Nenhum item em \"${selectedLanguageFilter.label}\" nesta playlist.")
                    OutlinedButton(onClick = { selectedLanguageFilter = LanguageFilterOption.ALL }) {
                        Text("Mostrar todos os idiomas", color = ElectricCyan)
                    }
                }
            }
        } else if (selectedSection == WatchSection.LIVE) {
            // Dedicated IPTV Channel App format (numbered TV channels + category/subdivision rail)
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
                    onOpenInfo = { detailItem = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("netflix_watch_feed"),
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                when (selectedSection) {
                    WatchSection.HOME -> {
                        // Netflix Cinema Hero Billboard (prefers Movies/Series; fallback to Live)
                        displayCatalog.heroItem?.let { hero ->
                            item(key = "hero_billboard") {
                                NetflixHeroBillboard(
                                    item = hero,
                                    playlistLabel = displayCatalog.sourceLabel,
                                    onPlay = { onPlayItem(hero) },
                                    onToggleMyList = { onToggleMyList(hero) },
                                    onOpenInfo = { detailItem = hero },
                                )
                            }
                        }

                        // Continue Watching for Active Profile
                        if (displayCatalog.continueWatching.isNotEmpty()) {
                            item(key = "continue_watching_shelf") {
                                ContinueWatchingShelf(
                                    profileName = activeProfile?.name ?: "você",
                                    items = displayCatalog.continueWatching,
                                    onPlay = onPlayItem,
                                    onRemove = onRemoveContinueWatching,
                                )
                            }
                        }

                        // Live Channels rendered in IPTV Channel App Guide format (distinct from Netflix movie posters)
                        if (displayCatalog.liveChannels.isNotEmpty()) {
                            item(key = "home_live_tv_guide_strip") {
                                HomeLiveTvGuideStrip(
                                    channels = displayCatalog.liveChannels,
                                    onPlayChannel = onPlayItem,
                                    onToggleMyList = onToggleMyList,
                                    onOpenInfo = { detailItem = it },
                                    onOpenFullGuide = { onSelectSection(WatchSection.LIVE) },
                                )
                            }
                        }

                        // My List quick row
                        if (displayCatalog.myListItems.isNotEmpty()) {
                            item(key = "home_my_list_shelf") {
                                NetflixHorizontalShelf(
                                    shelf = WatchShelf("my_list", "Minha Lista", displayCatalog.myListItems, isLandscape = false),
                                    onPlay = onPlayItem,
                                    onOpenInfo = { detailItem = it },
                                )
                            }
                        }

                        // Top 10 Ranked Row (Netflix style)
                        if (displayCatalog.topTenItems.size >= 3) {
                            item(key = "top_ten_shelf") {
                                TopTenShelf(
                                    playlistName = displayCatalog.sourceLabel,
                                    items = displayCatalog.topTenItems,
                                    onPlay = onPlayItem,
                                    onOpenInfo = { detailItem = it },
                                )
                            }
                        }

                        // Categorized Netflix Cinema Shelves (Movies, Series & Non-Live categories)
                        val cinemaShelves =
                            displayCatalog.shelves.filter { shelf ->
                                shelf.id != "live_now" && !shelf.items.all { it.isLive }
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
                                        if (s != null) detailSeries = s else detailItem = item
                                    } else {
                                        detailItem = item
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
                                SectionEmptyMessage("Nenhum filme encontrado em \"${displayCatalog.sourceLabel}\".")
                            }
                        } else {
                            // Dedicated Netflix Movie Hero Billboard
                            val featuredMovie =
                                displayCatalog.movies.maxByOrNull {
                                    it.score + (if (it.posterUrl.isNotBlank()) 40.0 else 0.0)
                                } ?: displayCatalog.movies.first()
                            item(key = "movies_hero_billboard") {
                                NetflixHeroBillboard(
                                    item = featuredMovie,
                                    playlistLabel = "Filmes • ${displayCatalog.sourceLabel}",
                                    onPlay = { onPlayItem(featuredMovie) },
                                    onToggleMyList = { onToggleMyList(featuredMovie) },
                                    onOpenInfo = { detailItem = featuredMovie },
                                )
                            }

                            if (displayCatalog.movies.size >= 3) {
                                item(key = "movies_top_ten_shelf") {
                                    TopTenShelf(
                                        playlistName = "Filmes em ${displayCatalog.sourceLabel}",
                                        items = displayCatalog.movies.sortedByDescending { it.score }.take(10),
                                        onPlay = onPlayItem,
                                        onOpenInfo = { detailItem = it },
                                    )
                                }
                            }

                            // Netflix 2:3 Poster Rows by Genre / Subdivision
                            items(displayCatalog.movieShelves, key = { it.id }) { shelf ->
                                NetflixHorizontalShelf(
                                    shelf = shelf.copy(isLandscape = false),
                                    onPlay = onPlayItem,
                                    onOpenInfo = { detailItem = it },
                                )
                            }
                        }
                    }

                    WatchSection.SERIES -> {
                        if (displayCatalog.seriesGroups.isEmpty()) {
                            item(key = "empty_series") {
                                SectionEmptyMessage("Nenhuma série encontrada em \"${displayCatalog.sourceLabel}\".")
                            }
                        } else {
                            val featuredSeries = displayCatalog.seriesGroups.first()
                            item(key = "series_hero_billboard") {
                                NetflixHeroBillboard(
                                    item = featuredSeries.representativeItem,
                                    playlistLabel = "Séries • ${displayCatalog.sourceLabel}",
                                    onPlay = { onPlayItem(featuredSeries.representativeItem) },
                                    onToggleMyList = { onToggleMyList(featuredSeries.representativeItem) },
                                    onOpenInfo = { detailSeries = featuredSeries },
                                )
                            }
                            items(displayCatalog.seriesGroups, key = { it.seriesKey }) { series ->
                                SeriesRowCard(
                                    series = series,
                                    onClick = { detailSeries = series },
                                    onPlayFirst = { onPlayItem(series.representativeItem) },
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
                                    onOpenInfo = { detailItem = item },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SinglePlaylistIsolationBar(
    playlists: List<WatchPlaylistOption>,
    activeKey: String?,
    onSelect: (String) -> Unit,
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
                text = "PLAYLIST:",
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
    val previewBackdrop = if (LocalInspectionMode.current) painterResource(R.drawable.img_netflix_hero_backdrop_1798290075703) else null
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(370.dp)
                .testTag("netflix_hero_billboard"),
    ) {
        AsyncImage(
            model = item.posterUrl.ifBlank { R.drawable.img_netflix_hero_backdrop_1798290075703 },
            contentDescription = item.title,
            placeholder = previewBackdrop,
            error = previewBackdrop,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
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
                    text = "${item.groupTitle} • $playlistLabel",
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
                    modifier = Modifier.weight(1f).height(48.dp).testTag("hero_play_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Assistir", fontWeight = FontWeight.ExtraBold)
                }

                Button(
                    onClick = onToggleMyList,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("hero_mylist_button"),
                ) {
                    Icon(
                        imageVector = if (item.isInMyList) Icons.Filled.Check else AppIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (item.isInMyList) "Na Lista" else "Minha Lista", fontWeight = FontWeight.Bold)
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
private fun NetflixHorizontalShelf(
    shelf: WatchShelf,
    onPlay: (WatchMediaItem) -> Unit,
    onOpenInfo: (WatchMediaItem) -> Unit,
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
            Text(
                text = "${shelf.items.size}",
                style = MaterialTheme.typography.labelSmall,
                color = SilverMuted,
            )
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
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CinemaBorder),
        modifier =
            Modifier
                .width(122.dp)
                .height(180.dp)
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
                                        0.0f to Color.Transparent,
                                        0.55f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.9f),
                                    )
                            )
                        ),
            )
            if (item.qualityBadge.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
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
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.year != null) {
                    Text(
                        text = item.year.toString(),
                        color = SilverMuted,
                        fontSize = 10.sp,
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
    if (item.posterUrl.isNotBlank()) {
        AsyncImage(
            model = item.posterUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        val gradient =
            when (item.category) {
                WatchMediaCategory.LIVE -> listOf(Color(0xFF281018), Color(0xFF141828))
                WatchMediaCategory.MOVIE -> listOf(Color(0xFF350B10), Color(0xFF13131A))
                WatchMediaCategory.SERIES -> listOf(Color(0xFF141F35), Color(0xFF12121A))
            }
        Box(
            modifier = modifier.background(Brush.linearGradient(gradient)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector =
                    when (item.category) {
                        WatchMediaCategory.LIVE -> AppIcons.LiveTv
                        WatchMediaCategory.MOVIE -> AppIcons.Movie
                        WatchMediaCategory.SERIES -> AppIcons.VideoLibrary
                    },
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.25f),
                modifier = Modifier.size(36.dp),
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
        Box(modifier = Modifier.fillMaxSize().background(CinemaBlack.copy(alpha = 0.78f)))
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text =
                    if (activePlaylist != null) "\"${activePlaylist.name}\" está sem itens ativos"
                    else "Sua sala de cinema IPTV está pronta",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text =
                    if (filteredOutCount > 0) "$filteredOutCount item(ns) foram filtrados pelas regras de curadoria/segurança ou modo Kids."
                    else "Abra o Menu ADM lateral para importar uma lista M3U, configurar servidores ou montar sua playlist personalizada.",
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
                Text("Importar Lista (ADM)", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = if (availableCount > 0) onOpenAdmPlaylists else onOpenAdmDrawer,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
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
    onPlay: () -> Unit,
    onToggleMyList: () -> Unit,
    onDismiss: () -> Unit,
) {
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
                if (item.serverCount > 1) {
                    Text("${item.serverCount} servidores ativos com failover automático", color = ElectricCyan, style = MaterialTheme.typography.bodySmall)
                }
                if (item.synopsis.isNotBlank()) {
                    Text(item.synopsis, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = onPlay,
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
