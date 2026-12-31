package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.domain.WatchMediaItem
import com.example.domain.WatchSeriesGroup
import com.example.domain.WatchServerOption
import com.example.ui.icons.AppIcons
import com.example.ui.state.WatchDetailState
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary

/**
 * Full-bleed Netflix / MaxPlayer-inspired detail sheet for Movies & VOD titles:
 * - Official backdrop + 2:3 poster artwork
 * - Title, Year, IMDb rating, Quality & Language badges, Genre chips, Full Synopsis
 * - Primary 1-tap CTA launching the #1 best-ranked server directly inside the internal player
 * - Full ranked list of ALL registered servers across imported sources/addons so the user
 *   can choose any server at any time (with #1 MELHOR highlighted at the top)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaxMediaDetailSheet(
    item: WatchMediaItem,
    detailState: WatchDetailState,
    onDismiss: () -> Unit,
    onPlayBestServer: (WatchMediaItem) -> Unit,
    onPlayWithServer: (WatchMediaItem, WatchServerOption) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
) {
    val activeDetail = detailState.takeIf { it.itemKey == item.itemKey }
    val posterUrl = activeDetail?.posterUrl?.ifBlank { item.posterUrl } ?: item.posterUrl
    val backdropUrl = activeDetail?.backdropUrl?.ifBlank { posterUrl } ?: posterUrl
    val synopsis = activeDetail?.synopsis?.ifBlank { item.synopsis } ?: item.synopsis
    val year = activeDetail?.year?.ifBlank { item.year?.toString().orEmpty() } ?: item.year?.toString().orEmpty()
    val rating = activeDetail?.rating.orEmpty()
    val genres = activeDetail?.genres.orEmpty()
    val rankedServers =
        activeDetail?.rankedServers?.takeIf { it.isNotEmpty() }
            ?: item.alternateServers.ifEmpty {
                listOf(
                    WatchServerOption(
                        id = "primary_${item.itemKey}",
                        label = item.activeServerLabel.ifBlank { "Servidor Principal" },
                        streamUrl = item.streamUrl,
                        qualityBadge = item.qualityBadge,
                        languageLabel = item.languageBadge,
                        userAgent = item.userAgent,
                        referrer = item.referrer,
                        score = item.score,
                        vodId = item.vodId,
                        channelId = item.channelId,
                    )
                )
            }
    val bestServer = rankedServers.firstOrNull()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CinemaBlack,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, CinemaBorder),
            modifier =
                Modifier
                    .fillMaxWidth(0.95f)
                    .heightIn(max = 760.dp)
                    .testTag("max_media_detail_sheet"),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. Cinematic Hero Backdrop + Overlaid 2:3 Poster + Close Button
                item {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(230.dp)
                                .background(CinemaSurface),
                    ) {
                        if (backdropUrl.isNotBlank()) {
                            AsyncImage(
                                model = backdropUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops =
                                                arrayOf(
                                                    0.0f to Color.Black.copy(alpha = 0.25f),
                                                    0.55f to CinemaBlack.copy(alpha = 0.72f),
                                                    1.0f to CinemaBlack,
                                                )
                                        )
                                    ),
                        )

                        // Close button (48.dp touch target)
                        Surface(
                            color = Color.Black.copy(alpha = 0.65f),
                            shape = CircleShape,
                            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("detail_close_button"),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Fechar detalhes", tint = Color.White)
                            }
                        }

                        // Poster + Title Meta anchored at bottom of hero
                        Row(
                            modifier =
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Surface(
                                color = CinemaCard,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier.width(92.dp).aspectRatio(2f / 3f),
                            ) {
                                if (posterUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = posterUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(AppIcons.Movie, contentDescription = null, tint = SilverMuted, modifier = Modifier.size(34.dp))
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = item.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (rating.isNotBlank()) {
                                        DetailMetaPill("★ $rating", StatusUnverifiable)
                                    }
                                    if (year.isNotBlank()) {
                                        DetailMetaPill(year, Color.White.copy(alpha = 0.85f))
                                    }
                                    val bestQ = bestServer?.qualityBadge?.ifBlank { item.qualityBadge } ?: item.qualityBadge
                                    if (bestQ.isNotBlank()) {
                                        DetailMetaPill(bestQ, ElectricCyan)
                                    }
                                    val bestLang = bestServer?.languageLabel?.ifBlank { item.languageBadge } ?: item.languageBadge
                                    if (bestLang.isNotBlank()) {
                                        DetailMetaPill(bestLang, StatusOnline)
                                    }
                                    if (item.groupTitle.isNotBlank()) {
                                        DetailMetaPill(item.groupTitle, SilverMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Primary Action Bar: Play Best Server (#1) + My List
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                onDismiss()
                                if (bestServer != null) {
                                    onPlayWithServer(
                                        item.copy(
                                            posterUrl = posterUrl,
                                            synopsis = synopsis,
                                            alternateServers = rankedServers,
                                            serverCount = rankedServers.size,
                                        ),
                                        bestServer,
                                    )
                                } else {
                                    onPlayBestServer(item)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                            shape = RoundedCornerShape(10.dp),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("detail_play_best_server_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(8.dp))
                            val btnLabel =
                                if (bestServer != null && rankedServers.size > 1) {
                                    "Assistir • Melhor Servidor (#1)"
                                } else {
                                    "Assistir no Player Interno"
                                }
                            Text(btnLabel, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        }

                        OutlinedButton(
                            onClick = { onToggleMyList(item) },
                            border = BorderStroke(1.dp, CinemaBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("detail_mylist_button"),
                        ) {
                            Icon(
                                imageVector = if (item.isInMyList) Icons.Filled.Check else AppIcons.Add,
                                contentDescription = null,
                                tint = if (item.isInMyList) StatusOnline else Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (item.isInMyList) "Salvo na Minha Lista" else "Adicionar à Minha Lista",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // 3. Genres & Synopsis
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (genres.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                genres.take(5).forEach { g ->
                                    Surface(
                                        color = CinemaCard,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, CinemaBorder),
                                    ) {
                                        Text(
                                            text = g,
                                            color = TextPrimary,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }

                        if (activeDetail?.isLoadingMetadata == true && synopsis.isBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                Text("Buscando sinopse e capa oficial...", color = SilverMuted, style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (synopsis.isNotBlank()) {
                            Text(
                                text = synopsis,
                                color = TextPrimary.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.bodyMedium,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                }

                // 4. Ranked Servers Section (Best First)
                item {
                    HorizontalDivider(color = CinemaBorder.copy(alpha = 0.6f), modifier = Modifier.padding(horizontal = 16.dp))
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Servidores Cadastrados (${rankedServers.size})",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = "Ordenados automaticamente do melhor para o reserva • player interno",
                                color = SilverMuted,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (activeDetail?.isLoadingServers == true) {
                            CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                items(rankedServers.take(15).withIndex().toList(), key = { "srv_${it.value.id}_${it.index}" }) { (idx, srv) ->
                    RankedServerRowCard(
                        rankIndex = idx,
                        server = srv,
                        onSelect = {
                            onDismiss()
                            onPlayWithServer(
                                item.copy(
                                    posterUrl = posterUrl,
                                    synopsis = synopsis,
                                    alternateServers = rankedServers,
                                    serverCount = rankedServers.size,
                                ),
                                srv,
                            )
                        },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Full MaxPlayer / Netflix-style Series Detail Sheet with backdrop, cover, synopsis,
 * Season picker pills, Episode cards, and Best-Server-First selection for the active episode.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaxSeriesDetailSheet(
    series: WatchSeriesGroup,
    detailState: WatchDetailState,
    onDismiss: () -> Unit,
    onPlayEpisode: (WatchMediaItem) -> Unit,
    onPlayEpisodeWithServer: (WatchMediaItem, WatchServerOption) -> Unit,
    onInspectEpisode: (WatchMediaItem) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
) {
    val seasonNumbers = remember(series) { series.seasons.keys.sorted() }
    var selectedSeason by remember(series.seriesKey) { mutableIntStateOf(seasonNumbers.firstOrNull() ?: 1) }
    val episodes = series.seasons[selectedSeason].orEmpty()
    val leadEpisode = episodes.firstOrNull() ?: series.seasons.values.flatten().firstOrNull()
    val activeDetail = detailState.takeIf { leadEpisode != null && it.itemKey == leadEpisode.itemKey }
    val posterUrl = activeDetail?.posterUrl?.ifBlank { series.posterUrl } ?: series.posterUrl
    val backdropUrl = activeDetail?.backdropUrl?.ifBlank { posterUrl } ?: posterUrl
    val synopsis = activeDetail?.synopsis?.ifBlank { series.synopsis } ?: series.synopsis
    val rating = activeDetail?.rating.orEmpty()
    val rankedServers = activeDetail?.rankedServers.orEmpty()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = CinemaBlack,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, CinemaBorder),
            modifier =
                Modifier
                    .fillMaxWidth(0.95f)
                    .heightIn(max = 780.dp)
                    .testTag("max_series_detail_sheet"),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Hero Banner
                item {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(215.dp)
                                .background(CinemaSurface),
                    ) {
                        if (backdropUrl.isNotBlank()) {
                            AsyncImage(
                                model = backdropUrl,
                                contentDescription = series.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colorStops =
                                                arrayOf(
                                                    0.0f to Color.Black.copy(alpha = 0.25f),
                                                    0.55f to CinemaBlack.copy(alpha = 0.72f),
                                                    1.0f to CinemaBlack,
                                                )
                                        )
                                    ),
                        )

                        Surface(
                            color = Color.Black.copy(alpha = 0.65f),
                            shape = CircleShape,
                            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                        ) {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("series_detail_close_button"),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Fechar série", tint = Color.White)
                            }
                        }

                        Row(
                            modifier =
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Surface(
                                color = CinemaCard,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier.width(84.dp).aspectRatio(2f / 3f),
                            ) {
                                if (posterUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = posterUrl,
                                        contentDescription = series.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(AppIcons.LiveTv, contentDescription = null, tint = SilverMuted, modifier = Modifier.size(30.dp))
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = series.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (rating.isNotBlank()) {
                                        DetailMetaPill("★ $rating", StatusUnverifiable)
                                    }
                                    DetailMetaPill("${series.seasons.size} Temp.", ElectricCyan)
                                    DetailMetaPill("${series.episodeCount} Episódios", StatusOnline)
                                }
                            }
                        }
                    }
                }

                // Quick Play Lead Episode + Synopsis
                if (leadEpisode != null) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = {
                                        onDismiss()
                                        val best = rankedServers.firstOrNull()
                                        if (best != null) {
                                            onPlayEpisodeWithServer(
                                                leadEpisode.copy(alternateServers = rankedServers, serverCount = rankedServers.size),
                                                best,
                                            )
                                        } else {
                                            onPlayEpisode(leadEpisode)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("series_play_best_button"),
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White)
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Assistir ${leadEpisode.episodeCode ?: "Ep. 1"}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onToggleMyList(leadEpisode) },
                                    border = BorderStroke(1.dp, CinemaBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(
                                        imageVector = if (leadEpisode.isInMyList) Icons.Filled.Check else AppIcons.Add,
                                        contentDescription = "Minha Lista",
                                        tint = if (leadEpisode.isInMyList) StatusOnline else Color.White,
                                    )
                                }
                            }

                            if (synopsis.isNotBlank()) {
                                Text(
                                    text = synopsis,
                                    color = TextPrimary.copy(alpha = 0.88f),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Season Tabs
                if (seasonNumbers.size > 1) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(seasonNumbers, key = { "season_$it" }) { sNum ->
                                val isSel = sNum == selectedSeason
                                Surface(
                                    color = if (isSel) NetflixRed else CinemaCard,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, if (isSel) NetflixRed else CinemaBorder),
                                    modifier =
                                        Modifier
                                            .height(48.dp)
                                            .clickable {
                                                selectedSeason = sNum
                                                series.seasons[sNum]?.firstOrNull()?.let(onInspectEpisode)
                                            },
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    ) {
                                        Text(
                                            text = "Temporada $sNum",
                                            color = Color.White,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Episodes List
                item {
                    Text(
                        text = "Episódios • Temporada $selectedSeason (${episodes.size})",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }

                items(episodes, key = { "ep_${it.itemKey}" }) { ep ->
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CinemaBorder),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clickable {
                                    onDismiss()
                                    onPlayEpisode(ep)
                                }
                                .testTag("series_episode_${ep.episodeCode ?: ep.itemKey}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .width(96.dp)
                                        .height(58.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(CinemaSurface),
                                contentAlignment = Alignment.Center,
                            ) {
                                val thumb = ep.posterUrl.ifBlank { posterUrl }
                                if (thumb.isNotBlank()) {
                                    AsyncImage(
                                        model = thumb,
                                        contentDescription = ep.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Surface(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    shape = CircleShape,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = ep.episodeCode?.let { "$it • ${ep.title}" } ?: ep.title,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta =
                                    listOf(
                                        ep.qualityBadge,
                                        ep.languageBadge,
                                        if (ep.serverCount > 1) "${ep.serverCount} servidores" else ep.activeServerLabel,
                                    ).filter { it.isNotBlank() }.joinToString(" • ")
                                if (meta.isNotBlank()) {
                                    Text(meta, color = ElectricCyan, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RankedServerRowCard(
    rankIndex: Int,
    server: WatchServerOption,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBest = rankIndex == 0
    val lowerUrl = server.streamUrl.trim().lowercase()
    val isMagnetOrTorrent = lowerUrl.startsWith("magnet:") || lowerUrl.substringBefore('?').endsWith(".torrent")
    val deliveryLabel = if (isMagnetOrTorrent) "Debrid / Torrent" else "Online Direto"
    val deliveryColor = if (isMagnetOrTorrent) StatusUnverifiable else StatusOnline

    Surface(
        color = if (isBest) NetflixRed.copy(alpha = 0.14f) else CinemaCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isBest) NetflixRed.copy(alpha = 0.8f) else CinemaBorder),
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect)
                .testTag("detail_server_chip_${server.id}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = if (isBest) NetflixRed else CinemaSurface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (isBest) NetflixRed else CinemaBorder),
                modifier = Modifier.size(38.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "#${rankIndex + 1}",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 13.sp,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = server.label.ifBlank { "Servidor #${rankIndex + 1}" },
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isBest) {
                        Surface(
                            color = StatusOnline.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, StatusOnline.copy(alpha = 0.65f)),
                        ) {
                            Text(
                                text = "MELHOR",
                                color = StatusOnline,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(deliveryLabel, color = deliveryColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    if (server.qualityBadge.isNotBlank()) {
                        Text("• ${server.qualityBadge}", color = ElectricCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (server.languageLabel.isNotBlank()) {
                        Text("• ${server.languageLabel}", color = TextPrimary, fontSize = 11.sp)
                    }
                }
            }

            Surface(
                color = if (isBest) NetflixRed else CinemaSurface,
                shape = CircleShape,
                modifier = Modifier.size(40.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Reproduzir neste servidor", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun DetailMetaPill(
    text: String,
    accent: Color,
) {
    Surface(
        color = accent.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}
