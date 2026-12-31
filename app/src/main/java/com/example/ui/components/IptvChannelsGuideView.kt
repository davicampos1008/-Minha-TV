package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.WatchMediaItem
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextPrimary

/**
 * Dedicated IPTV / Smart TV Channel App Guide (EPG-style numbered channel rows + category/subdivision sidebar).
 * Keeps Live Channels feeling like a real TV Channel App, distinct from the Netflix-style Movies/Series catalog.
 */
@Composable
fun IptvChannelsGuideView(
    playlistName: String,
    channels: List<WatchMediaItem>,
    externalSelectedCategory: String? = null,
    onPlayChannel: (WatchMediaItem) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onOpenInfo: (WatchMediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val categoryBuckets =
        remember(channels) {
            channels
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedByDescending { it.value.size }
                .map { it.key to it.value.size }
        }
    var selectedCategory by remember(playlistName, externalSelectedCategory) { mutableStateOf(externalSelectedCategory) }
    var liveQuery by remember(playlistName) { mutableStateOf("") }
    var showCompactFilter by remember(playlistName) { mutableStateOf(false) }

    val activeCategory =
        remember(selectedCategory, categoryBuckets) {
            selectedCategory?.takeIf { sel -> categoryBuckets.any { it.first.equals(sel, ignoreCase = true) } }
        }

    val visibleChannels =
        remember(channels, activeCategory, liveQuery) {
            val q = liveQuery.trim().lowercase()
            channels.filter { ch ->
                val catOk = activeCategory == null || ch.effectiveSubdivision.equals(activeCategory, ignoreCase = true)
                val qOk =
                    q.isBlank() ||
                        ch.title.lowercase().contains(q) ||
                        ch.effectiveSubdivision.lowercase().contains(q)
                catOk && qOk
            }
        }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(CinemaBlack).testTag("iptv_channels_guide_root"),
    ) {
        val useSidebarLayout = maxWidth >= 640.dp

        if (useSidebarLayout) {
            // Wide / Tablet / TV / Landscape Phone: Classic 2-Pane IPTV Channel App (Categories Rail | Numbered Channels Guide)
            Row(modifier = Modifier.fillMaxSize()) {
                // Left Categories / Subdivisions Rail
                Surface(
                    color = CinemaSurface,
                    modifier = Modifier.width(216.dp).fillMaxHeight(),
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(AppIcons.LiveTv, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "GUIA DE CANAIS",
                                    color = ElectricCyan,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.8.sp,
                                )
                            }
                            Text(
                                text = playlistName,
                                color = SilverMuted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize().testTag("iptv_guide_categories_rail"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            item(key = "cat_all") {
                                CategorySidebarRow(
                                    label = "Todos os canais",
                                    count = channels.size,
                                    selected = activeCategory == null,
                                    onClick = { selectedCategory = null },
                                    tag = "iptv_cat_all",
                                )
                            }
                            itemsIndexed(categoryBuckets, key = { _, pair -> "cat_${pair.first}" }) { _, (cat, count) ->
                                CategorySidebarRow(
                                    label = cat,
                                    count = count,
                                    selected = activeCategory.equals(cat, ignoreCase = true),
                                    onClick = { selectedCategory = if (activeCategory.equals(cat, ignoreCase = true)) null else cat },
                                    tag = "iptv_cat_$cat",
                                )
                            }
                        }
                    }
                }

                // Right Numbered Channel List
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    BroadcastGuideHeader(
                        categoryTitle = activeCategory ?: "Todos os canais",
                        channelCount = visibleChannels.size,
                        playlistName = playlistName,
                    )
                    LiveChannelInlineFilterBar(
                        query = liveQuery,
                        onQueryChange = { liveQuery = it },
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth().testTag("iptv_live_channel_guide_list"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(visibleChannels, key = { _, ch -> "tv_ch_${ch.itemKey}" }) { index, item ->
                            IptvChannelGuideRow(
                                channelNumber = index + 1,
                                item = item,
                                onPlay = { onPlayChannel(item) },
                                onToggleMyList = { onToggleMyList(item) },
                                onOpenInfo = { onOpenInfo(item) },
                            )
                        }
                    }
                }
            }
        } else {
            // Compact Portrait Phone: Broadcast Header (with 1-tap filter toggle) + Category Chips + Numbered TV Channel Rows
            Column(modifier = Modifier.fillMaxSize()) {
                BroadcastGuideHeader(
                    categoryTitle = activeCategory ?: "Todos os canais",
                    channelCount = visibleChannels.size,
                    playlistName = playlistName,
                    showFilterToggle = true,
                    filterActive = showCompactFilter || liveQuery.isNotBlank(),
                    onToggleFilter = {
                        showCompactFilter = !showCompactFilter
                        if (!showCompactFilter) liveQuery = ""
                    },
                )
                if (showCompactFilter || liveQuery.isNotBlank()) {
                    LiveChannelInlineFilterBar(
                        query = liveQuery,
                        onQueryChange = { liveQuery = it },
                    )
                }

                // Subdivisions / Categories filter strip
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("iptv_guide_categories_strip"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = activeCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("Todos (${channels.size})") },
                        colors =
                            FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan,
                                selectedLabelColor = Color.Black,
                                containerColor = CinemaCard,
                                labelColor = SilverMuted,
                            ),
                        border =
                            FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = activeCategory == null,
                                borderColor = CinemaBorder,
                                selectedBorderColor = ElectricCyan,
                            ),
                        modifier = Modifier.tvFocusRing().testTag("iptv_cat_all"),
                    )
                    categoryBuckets.forEach { (cat, count) ->
                        val isSelected = activeCategory.equals(cat, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedCategory = if (isSelected) null else cat },
                            label = { Text("$cat ($count)") },
                            colors =
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricCyan,
                                    selectedLabelColor = Color.Black,
                                    containerColor = CinemaCard,
                                    labelColor = SilverMuted,
                                ),
                            border =
                                FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = CinemaBorder,
                                    selectedBorderColor = ElectricCyan,
                                ),
                            modifier = Modifier.tvFocusRing().testTag("iptv_cat_$cat"),
                        )
                    }
                }

                // Numbered IPTV Channel Guide Rows
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("iptv_live_channel_guide_list"),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(visibleChannels, key = { _, ch -> "tv_ch_${ch.itemKey}" }) { index, item ->
                        IptvChannelGuideRow(
                            channelNumber = index + 1,
                            item = item,
                            onPlay = { onPlayChannel(item) },
                            onToggleMyList = { onToggleMyList(item) },
                            onOpenInfo = { onOpenInfo(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BroadcastGuideHeader(
    categoryTitle: String,
    channelCount: Int,
    playlistName: String,
    showFilterToggle: Boolean = false,
    filterActive: Boolean = false,
    onToggleFilter: () -> Unit = {},
) {
    Surface(
        color = CinemaSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Surface(
                    color = NetflixRed,
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "● TV AO VIVO",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = categoryTitle,
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$channelCount canais • $playlistName",
                        color = SilverMuted,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showFilterToggle) {
                IconButton(
                    onClick = onToggleFilter,
                    modifier = Modifier.testTag("iptv_guide_filter_toggle"),
                ) {
                    Icon(
                        imageVector = if (filterActive) Icons.Filled.Close else AppIcons.Search,
                        contentDescription = if (filterActive) "Fechar filtro de canais" else "Filtrar canais ao vivo",
                        tint = if (filterActive) NetflixRed else ElectricCyan,
                    )
                }
            } else {
                Text(
                    text = "Toque para sintonizar",
                    color = ElectricCyan,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun CategorySidebarRow(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Surface(
        color = if (selected) ElectricCyan.copy(alpha = 0.16f) else CinemaCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) ElectricCyan else CinemaBorder),
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusRing(RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onClick)
                .testTag(tag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                imageVector = categoryIconFor(label),
                contentDescription = null,
                tint = if (selected) ElectricCyan else SilverMuted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = if (selected) ElectricCyan else TextPrimary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = count.toString(),
                color = if (selected) ElectricCyan else SilverMuted,
                style = MonoTextStyle,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun LiveChannelInlineFilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Filtrar canal ao vivo ou categoria...", color = SilverMuted, fontSize = 13.sp) },
        singleLine = true,
        leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
            if (query.isNotBlank()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Limpar filtro", tint = SilverMuted)
                }
            }
        },
        shape = RoundedCornerShape(12.dp),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricCyan,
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
                .testTag("iptv_guide_inline_search"),
    )
}

private fun categoryIconFor(label: String): ImageVector {
    val low = label.lowercase()
    return when {
        low.contains("todos") -> AppIcons.LiveTv
        low.contains("esport") || low.contains("sport") || low.contains("futebol") -> AppIcons.Whatshot
        low.contains("filme") || low.contains("cine") || low.contains("movie") -> AppIcons.Movie
        low.contains("série") || low.contains("serie") || low.contains("novela") -> AppIcons.VideoLibrary
        low.contains("notíc") || low.contains("news") || low.contains("jornal") -> AppIcons.ListAlt
        low.contains("aberta") || low.contains("tv") -> AppIcons.Tv
        else -> AppIcons.FolderOpen
    }
}

@Composable
fun IptvChannelGuideRow(
    channelNumber: Int,
    item: WatchMediaItem,
    onPlay: () -> Unit,
    onToggleMyList: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val numText = channelNumber.toString().padStart(3, '0')
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CinemaBorder),
        modifier =
            modifier
                .fillMaxWidth()
                .tvFocusRing(RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onPlay)
                .testTag("iptv_channel_row_${item.itemKey}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Top Row: Channel Number + Logo + Full-Width Title/Category + Play Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = CinemaSurface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.28f)),
                    modifier = Modifier.width(42.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = numText,
                            style = MonoTextStyle,
                            color = ElectricCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                ChannelLogo(
                    logoUrl = item.posterUrl,
                    name = item.title,
                    size = 44.dp,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = item.title,
                        color = TextPrimary,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(6.dp).clip(CircleShape).background(NetflixRed),
                        )
                        Text(
                            text = "AO VIVO",
                            color = NetflixRed,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = "• ${item.effectiveSubdivision}",
                            color = SilverMuted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }

                // Instant Zap / Play Button (48dp touch target)
                IconButton(
                    onClick = onPlay,
                    modifier = Modifier.tvFocusRing(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Assistir canal ${item.title}",
                        tint = Color.White,
                    )
                }
            }

            // Bottom Row: Crisp Non-Clipping Status Badges + Secondary 48dp Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier =
                        Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (item.isVerifiedFunctional) {
                        Surface(
                            color = StatusOnline.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = "ONLINE",
                                color = StatusOnline,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (item.isPortuguese || item.isSubtitled) {
                        Surface(
                            color = ElectricCyan.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = if (item.isPortuguese && item.isSubtitled) "PT-BR • LEG" else if (item.isPortuguese) "PT-BR" else "LEG PT",
                                color = ElectricCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (item.qualityBadge.isNotBlank()) {
                        Surface(
                            color = Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(4.dp),
                        ) {
                            Text(
                                text = item.qualityBadge,
                                color = TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (item.latencyMs != null && item.latencyMs > 0L) {
                        Text(
                            text = "${item.latencyMs} ms",
                            color = StatusOnline,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (item.serverCount > 1) {
                        Text(
                            text = "${item.serverCount} servidores",
                            color = SilverMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                // Quick My List Toggle (48dp touch target)
                IconButton(
                    onClick = onToggleMyList,
                    modifier = Modifier.tvFocusRing(),
                ) {
                    Icon(
                        imageVector = if (item.isInMyList) Icons.Filled.Check else AppIcons.Add,
                        contentDescription = if (item.isInMyList) "Remover da Minha Lista" else "Adicionar à Minha Lista",
                        tint = if (item.isInMyList) ElectricCyan else SilverMuted,
                    )
                }

                // Info action (48dp touch target)
                IconButton(
                    onClick = onOpenInfo,
                    modifier = Modifier.tvFocusRing(),
                ) {
                    Icon(
                        imageVector = AppIcons.Info,
                        contentDescription = "Detalhes do canal",
                        tint = SilverMuted,
                    )
                }
            }
        }
    }
}

/**
 * Compact IPTV Channel Guide Strip shown inside WatchSection.HOME so live channels
 * always have an unmistakable TV-channel-app look even on the home dashboard.
 */
@Composable
fun HomeLiveTvGuideStrip(
    channels: List<WatchMediaItem>,
    title: String = "Canais Mais Famosos",
    onPlayChannel: (WatchMediaItem) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onOpenInfo: (WatchMediaItem) -> Unit,
    onOpenFullGuide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("home_iptv_guide_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = NetflixRed,
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "● TV",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
            TextButton(
                onClick = onOpenFullGuide,
                modifier = Modifier.testTag("home_open_full_tv_guide_button"),
            ) {
                Text("Ver guia (${channels.size})", color = ElectricCyan, fontWeight = FontWeight.Bold)
            }
        }

        channels.take(6).forEachIndexed { index, item ->
            IptvChannelGuideRow(
                channelNumber = index + 1,
                item = item,
                onPlay = { onPlayChannel(item) },
                onToggleMyList = { onToggleMyList(item) },
                onOpenInfo = { onOpenInfo(item) },
            )
        }
    }
}
