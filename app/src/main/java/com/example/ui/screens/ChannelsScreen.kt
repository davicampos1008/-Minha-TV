package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import com.example.ui.icons.AppIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.PlaylistSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.ExportChannel
import com.example.domain.BatchTestProgress
import com.example.domain.LanguageFilterOption
import com.example.domain.M3uParser
import com.example.domain.StreamLanguageClassifier
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.ChannelLogo
import com.example.ui.components.ClipboardHelper
import com.example.ui.components.CurationBadge
import com.example.ui.components.SecurityBadge
import com.example.ui.components.SecurityInspectionDialog
import com.example.ui.components.StatusPill
import com.example.ui.components.tvFocusRing
import com.example.ui.state.ChannelsFilterState
import com.example.ui.state.CurationCounts
import com.example.ui.state.LanguageCounts
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun ChannelsScreen(
    channels: List<ChannelEntity>,
    totalChannelCount: Int,
    sources: List<PlaylistSourceEntity> = emptyList(),
    curationCounts: CurationCounts = CurationCounts(),
    languageCounts: LanguageCounts = LanguageCounts(),
    groups: List<String>,
    filterState: ChannelsFilterState,
    activeChannelId: Long?,
    customPlaylists: List<CustomPlaylistEntity>,
    playlistCounts: Map<Long, Int>,
    batchProgress: BatchTestProgress,
    onSearchChange: (String) -> Unit,
    onSelectSource: (Long?) -> Unit = {},
    onSelectGroup: (String?) -> Unit,
    onSelectStatus: (ChannelStatus?) -> Unit,
    onSelectCuration: (CurationStatus?) -> Unit = {},
    onSelectLanguageFilter: (LanguageFilterOption) -> Unit = {},
    onSetChannelCuration: (Long, CurationStatus) -> Unit = { _, _ -> },
    onToggleOnlyFunctional: () -> Unit = {},
    onToggleFavorites: () -> Unit,
    onToggleHideDangerous: () -> Unit,
    onToggleSortByScore: () -> Unit,
    onClearFilters: () -> Unit,
    onPlayChannel: (ChannelEntity) -> Unit,
    onToggleFavorite: (ChannelEntity) -> Unit,
    onAddChannelToPlaylist: (Long, ChannelEntity, String?) -> Unit,
    onCreatePlaylistAndAdd: (String, ChannelEntity, String?) -> Unit,
    onStartBatchTest: (concurrency: Int, timeoutSeconds: Int, onlyUnchecked: Boolean) -> Unit,
    onToggleBatchPause: () -> Unit,
    onCancelBatchTest: () -> Unit,
    onGoToImport: () -> Unit,
    onToast: (String) -> Unit,
    compactHeaderMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showScrollToTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 12 } }
    var showFiltersInCompact by remember { mutableStateOf(false) }

    var showSourceDialog by remember { mutableStateOf(false) }
    var showGroupDialog by remember { mutableStateOf(false) }
    var showBatchConfigDialog by remember { mutableStateOf(false) }
    var channelForPlaylistPicker by remember { mutableStateOf<ChannelEntity?>(null) }
    var channelForSecurityInspect by remember { mutableStateOf<ChannelEntity?>(null) }

    if (showSourceDialog) {
        SourcePickerDialog(
            sources = sources,
            selectedSourceId = filterState.selectedSourceId,
            totalChannelCount = totalChannelCount,
            onSelect = {
                onSelectSource(it)
                showSourceDialog = false
            },
            onDismiss = { showSourceDialog = false },
        )
    }

    if (showGroupDialog) {
        GroupPickerDialog(
            groups = groups,
            selectedGroup = filterState.selectedGroup,
            onSelect = {
                onSelectGroup(it)
                showGroupDialog = false
            },
            onDismiss = { showGroupDialog = false },
        )
    }

    if (showBatchConfigDialog) {
        BatchTestConfigDialog(
            filteredCount = channels.size,
            onStart = { concurrency, timeout, onlyUnchecked ->
                showBatchConfigDialog = false
                onStartBatchTest(concurrency, timeout, onlyUnchecked)
            },
            onDismiss = { showBatchConfigDialog = false },
        )
    }

    channelForPlaylistPicker?.let { ch ->
        AddToPlaylistDialog(
            channel = ch,
            playlists = customPlaylists,
            playlistCounts = playlistCounts,
            onSelectPlaylistWithDivision = { playlistId, division ->
                onAddChannelToPlaylist(playlistId, ch, division)
            },
            onCreateAndAddWithDivision = { name, division ->
                onCreatePlaylistAndAdd(name, ch, division)
            },
            onDismiss = { channelForPlaylistPicker = null },
        )
    }

    channelForSecurityInspect?.let { ch ->
        SecurityInspectionDialog(
            channelName = ch.name,
            url = ch.url,
            summary = ch.securitySummary,
            onDismiss = { channelForSecurityInspect = null },
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (totalChannelCount == 0) {
            EmptyChannelsState(onGoToImport = onGoToImport)
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Search & Batch Action Header
                var showSearchInCompact by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compactHeaderMode) 2.dp else 6.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compactHeaderMode) 4.dp else 6.dp),
                ) {
                    if (compactHeaderMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Trocar canal (${channels.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { showSearchInCompact = !showSearchInCompact },
                                    modifier = Modifier.tvFocusRing().testTag("compact_search_toggle_button"),
                                ) {
                                    Icon(
                                        imageVector = if (showSearchInCompact) Icons.Filled.Close else Icons.Filled.Search,
                                        contentDescription = "Buscar canal",
                                        tint = if (showSearchInCompact || filterState.searchQuery.isNotBlank()) ElectricCyan else TextSecondary,
                                    )
                                }
                                IconButton(
                                    onClick = { showFiltersInCompact = !showFiltersInCompact },
                                    modifier = Modifier.tvFocusRing().testTag("compact_filters_toggle_button"),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.FilterList,
                                        contentDescription = "Filtros",
                                        tint = if (showFiltersInCompact) ElectricCyan else TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    if (!compactHeaderMode || showSearchInCompact) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = filterState.searchQuery,
                                onValueChange = onSearchChange,
                                placeholder = { Text(if (compactHeaderMode) "Buscar canal..." else "Buscar canal, grupo ou tvg-id...") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (filterState.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { onSearchChange("") }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Limpar busca")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).testTag("channel_search_input"),
                            )

                            if (!compactHeaderMode) {
                                FilledTonalButton(
                                    onClick = { showBatchConfigDialog = true },
                                    enabled = !batchProgress.isRunning && channels.isNotEmpty(),
                                    modifier = Modifier.height(52.dp).tvFocusRing().testTag("batch_test_open_button"),
                                ) {
                                    Icon(AppIcons.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Testar")
                                }
                            }
                        }
                    }

                    if (!compactHeaderMode || showFiltersInCompact) {
                    // 3-State Separation Strip (Todos, Pendentes, Adicionados, Não funciona)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = filterState.selectedCuration == null,
                            onClick = { onSelectCuration(null) },
                            label = { Text("Todos (${curationCounts.total})") },
                            modifier = Modifier.tvFocusRing().testTag("curation_filter_all"),
                        )
                        FilterChip(
                            selected = filterState.selectedCuration == CurationStatus.PENDING,
                            onClick = {
                                onSelectCuration(
                                    if (filterState.selectedCuration == CurationStatus.PENDING) null
                                    else CurationStatus.PENDING
                                )
                            },
                            label = { Text("Pendentes (${curationCounts.pending})") },
                            leadingIcon = {
                                Icon(AppIcons.HourglassEmpty, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.tvFocusRing().testTag("curation_filter_pending"),
                        )
                        FilterChip(
                            selected = filterState.selectedCuration == CurationStatus.ADDED,
                            onClick = {
                                onSelectCuration(
                                    if (filterState.selectedCuration == CurationStatus.ADDED) null
                                    else CurationStatus.ADDED
                                )
                            },
                            label = { Text("Adicionados (${curationCounts.added})") },
                            leadingIcon = {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.tvFocusRing().testTag("curation_filter_added"),
                        )
                        FilterChip(
                            selected = filterState.selectedCuration == CurationStatus.NOT_WORKING,
                            onClick = {
                                onSelectCuration(
                                    if (filterState.selectedCuration == CurationStatus.NOT_WORKING) null
                                    else CurationStatus.NOT_WORKING
                                )
                            },
                            label = { Text("Não funciona (${curationCounts.notWorking})") },
                            leadingIcon = {
                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.tvFocusRing().testTag("curation_filter_not_working"),
                        )
                    }

                    // Language Filter Strip (Português, Legendados, PT + LEG, Outros)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LanguageFilterOption.entries.forEach { langOpt ->
                            val count =
                                when (langOpt) {
                                    LanguageFilterOption.ALL -> languageCounts.all
                                    LanguageFilterOption.PT_AND_SUBTITLED -> languageCounts.ptAndSubtitled
                                    LanguageFilterOption.PORTUGUESE_ONLY -> languageCounts.portuguese
                                    LanguageFilterOption.SUBTITLED_ONLY -> languageCounts.subtitled
                                    LanguageFilterOption.OTHER_ONLY -> languageCounts.other
                                }
                            FilterChip(
                                selected = filterState.languageFilter == langOpt,
                                onClick = { onSelectLanguageFilter(langOpt) },
                                label = { Text("${langOpt.shortLabel} ($count)") },
                                leadingIcon =
                                    if (langOpt == LanguageFilterOption.SUBTITLED_ONLY || langOpt == LanguageFilterOption.PT_AND_SUBTITLED) {
                                        { Icon(AppIcons.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else {
                                        null
                                    },
                                modifier = Modifier.tvFocusRing().testTag("channel_lang_filter_${langOpt.name.lowercase()}"),
                            )
                        }
                    }

                    // Filter Chips Row (Somente Funcionais, Saved Source, Groups, Favorites, Technical Status, Score)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = filterState.onlyFunctional,
                            onClick = onToggleOnlyFunctional,
                            label = { Text("Somente funcionais") },
                            leadingIcon = {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.tvFocusRing().testTag("channels_only_functional_chip"),
                        )

                        if (sources.isNotEmpty()) {
                            val selectedSource = sources.firstOrNull { it.id == filterState.selectedSourceId }
                            FilterChip(
                                selected = selectedSource != null,
                                onClick = { showSourceDialog = true },
                                label = {
                                    Text(
                                        text = selectedSource?.name ?: "Playlist: Todas (${sources.size})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = {
                                    Icon(AppIcons.FeaturedPlayList, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                trailingIcon = {
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.tvFocusRing().testTag("source_filter_chip"),
                            )
                        }

                        FilterChip(
                            selected = filterState.selectedGroup != null,
                            onClick = { showGroupDialog = true },
                            label = {
                                Text(
                                    text = filterState.selectedGroup ?: "Grupos (${groups.size})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(AppIcons.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            trailingIcon = {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.tvFocusRing().testTag("group_filter_chip"),
                        )

                        FilterChip(
                            selected = filterState.onlyFavorites,
                            onClick = onToggleFavorites,
                            label = { Text("Favoritos") },
                            leadingIcon = {
                                Icon(
                                    if (filterState.onlyFavorites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.tvFocusRing().testTag("favorites_filter_chip"),
                        )

                        listOf(
                            null to "Todos",
                            ChannelStatus.ONLINE to "Online",
                            ChannelStatus.OFFLINE to "Offline",
                            ChannelStatus.UNVERIFIABLE to "Não verificável",
                            ChannelStatus.UNCHECKED to "Não testados",
                        ).forEach { (status, label) ->
                            FilterChip(
                                selected = filterState.selectedStatus == status,
                                onClick = { onSelectStatus(status) },
                                label = { Text(label) },
                                modifier = Modifier.tvFocusRing(),
                            )
                        }

                        FilterChip(
                            selected = filterState.sortByScore,
                            onClick = onToggleSortByScore,
                            label = { Text("Por Score") },
                            leadingIcon = {
                                Icon(AppIcons.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.tvFocusRing().testTag("sort_by_score_chip"),
                        )

                        FilterChip(
                            selected = filterState.hideDangerous,
                            onClick = onToggleHideDangerous,
                            label = { Text("Ocultar riscos") },
                            leadingIcon = {
                                Icon(AppIcons.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.tvFocusRing(),
                        )
                    }

                    // Count summary bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${channels.size} de $totalChannelCount canais",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                        if (filterState != ChannelsFilterState()) {
                            TextButton(onClick = onClearFilters) {
                                Text("Limpar filtros")
                            }
                        }
                    }
                    }

                    // Batch Testing Progress Banner
                    AnimatedVisibility(visible = batchProgress.isRunning) {
                        BatchProgressCard(
                            progress = batchProgress,
                            onTogglePause = onToggleBatchPause,
                            onCancel = onCancelBatchTest,
                        )
                    }
                }

                // Virtualized 20k+ LazyColumn
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("channels_lazy_list"),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = channels,
                        key = { it.id },
                        contentType = { "channel" },
                    ) { channel ->
                        ChannelListRow(
                            channel = channel,
                            isActive = channel.id == activeChannelId,
                            onClick = { onPlayChannel(channel) },
                            onToggleFavorite = { onToggleFavorite(channel) },
                            onAddToPlaylist = { channelForPlaylistPicker = channel },
                            onSetCuration = { curation -> onSetChannelCuration(channel.id, curation) },
                            onInspectSecurity = { channelForSecurityInspect = channel },
                            onCopyUrl = {
                                ClipboardHelper.copyText(context, "Link", channel.url)
                                onToast("Link copiado")
                            },
                            onCopyExtinf = {
                                val block =
                                    M3uParser.formatExtinfBlock(
                                        ExportChannel(
                                            name = channel.name,
                                            url = channel.url,
                                            logoUrl = channel.logoUrl,
                                            groupTitle = channel.groupTitle,
                                            tvgId = channel.tvgId,
                                            userAgent = channel.userAgent,
                                            referrer = channel.referrer,
                                        )
                                    )
                                ClipboardHelper.copyText(context, "#EXTINF", block)
                                onToast("Bloco #EXTINF copiado")
                            },
                        )
                    }
                }
            }

            if (showScrollToTop) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBg,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                ) {
                    Icon(AppIcons.ArrowUpward, contentDescription = "Voltar ao topo")
                }
            }
        }
    }
}

@Composable
private fun ChannelListRow(
    channel: ChannelEntity,
    isActive: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onSetCuration: (CurationStatus) -> Unit,
    onInspectSecurity: () -> Unit,
    onCopyUrl: () -> Unit,
    onCopyExtinf: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = if (isActive) CardElevated else SlateSurface,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = if (isActive) 4.dp else 0.dp,
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusRing(RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .testTag("channel_row_${channel.id}"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChannelLogo(logoUrl = channel.logoUrl, name = channel.name, size = 44.dp)

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isActive) ElectricCyan else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = channel.groupTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.tvFocusRing(),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Mais ações",
                            tint = TextSecondary,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                            DropdownMenuItem(
                                text = { Text("Reproduzir canal") },
                                leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onClick()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Catalogar: Adicionado") },
                                leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null, tint = StatusOnline) },
                                onClick = {
                                    menuExpanded = false
                                    onSetCuration(CurationStatus.ADDED)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Catalogar: Pendente") },
                                leadingIcon = { Icon(AppIcons.HourglassEmpty, contentDescription = null, tint = StatusUnverifiable) },
                                onClick = {
                                    menuExpanded = false
                                    onSetCuration(CurationStatus.PENDING)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Catalogar: Não funciona") },
                                leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null, tint = StatusOffline) },
                                onClick = {
                                    menuExpanded = false
                                    onSetCuration(CurationStatus.NOT_WORKING)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Copiar link") },
                                leadingIcon = { Icon(AppIcons.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onCopyUrl()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Copiar bloco #EXTINF") },
                                leadingIcon = { Icon(AppIcons.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onCopyExtinf()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Verificar segurança do link") },
                                leadingIcon = { Icon(AppIcons.Shield, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onInspectSecurity()
                                },
                            )
                        }
                    }
                }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                ) {
                    CurationBadge(curationStatus = channel.curationStatus)
                    StatusPill(status = channel.status, latencyMs = channel.latencyMs)
                    val langInfo =
                        remember(channel.id, channel.name, channel.groupTitle, channel.tvgId, channel.rawExtinf, channel.url) {
                            StreamLanguageClassifier.classify(
                                name = channel.name,
                                groupTitle = channel.groupTitle,
                                tvgId = channel.tvgId,
                                rawExtinf = channel.rawExtinf,
                                url = channel.url,
                            )
                        }
                    if (langInfo.isPortuguese || langInfo.isSubtitled) {
                        val langBadgeText =
                            when {
                                langInfo.isPortuguese && langInfo.isSubtitled -> "PT + LEG"
                                langInfo.isPortuguese -> "PT"
                                else -> "LEG"
                            }
                        val langBadgeColor = if (langInfo.isPortuguese) StatusOnline else ElectricCyan
                        Surface(
                            color = langBadgeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = langBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = langBadgeColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                    val resBadge = remember(channel.resolution) {
                        com.example.domain.M3uDoctorAnalyzer.formatResolutionBadge(channel.resolution)
                    }
                    if (resBadge.isNotBlank()) {
                        Surface(
                            color = ElectricCyan.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = resBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (channel.score > 0.0) {
                        Surface(
                            color = StatusOnline.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "${channel.score.toInt()} pts",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusOnline,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                    SecurityBadge(level = channel.securityLevel, onClick = onInspectSecurity)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onAddToPlaylist,
                        modifier = Modifier.tvFocusRing(),
                    ) {
                        Icon(
                            imageVector = AppIcons.PlaylistAdd,
                            contentDescription = "Adicionar à playlist",
                            tint = ElectricCyan,
                        )
                    }

                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.tvFocusRing(),
                    ) {
                        Icon(
                            imageVector = if (channel.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = if (channel.isFavorite) "Remover favorito" else "Favoritar",
                            tint = if (channel.isFavorite) StatusOffline else TextSecondary,
                        )
                    }

                    IconButton(
                        onClick = {
                            val next =
                                if (channel.curationStatus == CurationStatus.NOT_WORKING) CurationStatus.PENDING
                                else CurationStatus.NOT_WORKING
                            onSetCuration(next)
                        },
                        modifier = Modifier.tvFocusRing().testTag("channel_not_working_btn_${channel.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = if (channel.curationStatus == CurationStatus.NOT_WORKING) "Voltar para Pendente" else "Marcar Não funciona",
                            tint = if (channel.curationStatus == CurationStatus.NOT_WORKING) StatusOffline else TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchProgressCard(
    progress: BatchTestProgress,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit,
) {
    val ratio = if (progress.total > 0) progress.completed.toFloat() / progress.total.toFloat() else 0f
    Surface(
        color = CardElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text =
                            if (progress.isPaused) "Teste pausado (${progress.completed}/${progress.total})"
                            else "Testando canais (${progress.completed}/${progress.total})",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    if (progress.currentChannelName.isNotBlank()) {
                        Text(
                            text = progress.currentChannelName,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onTogglePause, modifier = Modifier.tvFocusRing()) {
                        Icon(
                            imageVector = if (progress.isPaused) Icons.Filled.PlayArrow else AppIcons.Pause,
                            contentDescription = if (progress.isPaused) "Retomar" else "Pausar",
                            tint = ElectricCyan,
                        )
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.tvFocusRing()) {
                        Icon(
                            imageVector = AppIcons.Stop,
                            contentDescription = "Cancelar teste",
                            tint = StatusOffline,
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                color = ElectricCyan,
                trackColor = SlateSurfaceVariant,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Online: ${progress.onlineCount}", style = MaterialTheme.typography.labelSmall, color = StatusOnline)
                Text("Offline: ${progress.offlineCount}", style = MaterialTheme.typography.labelSmall, color = StatusOffline)
                Text(
                    "Não verificável: ${progress.unverifiableCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusUnverifiable,
                )
            }
        }
    }
}

@Composable
private fun SourcePickerDialog(
    sources: List<PlaylistSourceEntity>,
    selectedSourceId: Long?,
    totalChannelCount: Int,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Abrir playlist salva") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Surface(
                        color = if (selectedSourceId == null) ElectricCyan.copy(alpha = 0.16f) else SlateSurfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(null) },
                    ) {
                        Text(
                            text = "Todas as playlists ($totalChannelCount canais)",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (selectedSourceId == null) ElectricCyan else TextPrimary,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                items(sources, key = { it.id }) { src ->
                    val selected = selectedSourceId == src.id
                    Surface(
                        color = if (selected) ElectricCyan.copy(alpha = 0.16f) else SlateSurfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(src.id) },
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = src.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) ElectricCyan else TextPrimary,
                            )
                            Text(
                                text = "${src.channelCount} canais salvos",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}

@Composable
private fun GroupPickerDialog(
    groups: List<String>,
    selectedGroup: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var groupSearch by remember { mutableStateOf("") }
    val filteredGroups =
        remember(groups, groupSearch) {
            if (groupSearch.isBlank()) groups
            else groups.filter { it.contains(groupSearch, ignoreCase = true) }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Filtrar por grupo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = groupSearch,
                    onValueChange = { groupSearch = it },
                    placeholder = { Text("Buscar grupo...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        Surface(
                            color = if (selectedGroup == null) ElectricCyan.copy(alpha = 0.16f) else SlateSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { onSelect(null) },
                        ) {
                            Text(
                                text = "Todos os grupos (${groups.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selectedGroup == null) ElectricCyan else TextPrimary,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    items(filteredGroups, key = { it }) { grp ->
                        val selected = selectedGroup == grp
                        Surface(
                            color = if (selected) ElectricCyan.copy(alpha = 0.16f) else SlateSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { onSelect(grp) },
                        ) {
                            Text(
                                text = grp,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) ElectricCyan else TextPrimary,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}

@Composable
private fun BatchTestConfigDialog(
    filteredCount: Int,
    onStart: (concurrency: Int, timeoutSeconds: Int, onlyUnchecked: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var concurrency by remember { mutableIntStateOf(6) }
    var timeoutSeconds by remember { mutableIntStateOf(6) }
    var onlyUnchecked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Teste automático em lote") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Verifica até $filteredCount canais filtrados com limite de conexões e tempo limite, respeitando cabeçalhos User-Agent/Referer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )

                Column {
                    Text(
                        text = "Conexões simultâneas: $concurrency",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Slider(
                        value = concurrency.toFloat(),
                        onValueChange = { concurrency = it.roundToInt().coerceIn(1, 20) },
                        valueRange = 1f..20f,
                    )
                }

                Column {
                    Text(
                        text = "Tempo limite por canal: ${timeoutSeconds}s",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Slider(
                        value = timeoutSeconds.toFloat(),
                        onValueChange = { timeoutSeconds = it.roundToInt().coerceIn(2, 15) },
                        valueRange = 2f..15f,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Apenas não testados",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                    Switch(
                        checked = onlyUnchecked,
                        onCheckedChange = { onlyUnchecked = it },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onStart(concurrency, timeoutSeconds, onlyUnchecked) },
                modifier = Modifier.testTag("start_batch_test_confirm_button"),
            ) {
                Text("Iniciar teste")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun EmptyChannelsState(onGoToImport: () -> Unit) {
    val previewPainter =
        if (LocalInspectionMode.current) painterResource(R.drawable.img_empty_tv_1798276359529) else null

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AsyncImage(
            model = R.drawable.img_empty_tv_1798276359529,
            contentDescription = "Ilustração Minha TV",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .fillMaxWidth(0.85f)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(18.dp)),
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Nenhum canal importado ainda",
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "O Minha TV começa vazio por segurança. Importe sua lista pessoal por link, arquivo .m3u/.m3u8 ou texto colado.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onGoToImport,
            modifier = Modifier.height(48.dp).tvFocusRing().testTag("empty_go_import_button"),
        ) {
            Text("Importar primeira playlist")
        }
    }
}
