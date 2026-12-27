package com.example.ui.components

import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.curation.FailoverSessionState
import com.example.curation.OpenSubtitleCandidate
import com.example.data.model.StreamStatus
import com.example.domain.WatchMediaItem
import com.example.domain.WatchServerOption
import com.example.player.EmbeddedAudioTrack
import com.example.player.EmbeddedSubtitleTrack
import com.example.player.MinhaTvPlayerEngine
import com.example.player.PlayerUiState
import com.example.player.VideoQualityTrack
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay

/**
 * Unified Netflix-inspired Cinema Player with:
 * - Single Media3 ExoPlayer surface supporting HLS, MP4, MPEG-TS, custom headers, Range proxy & resume
 * - Auto-hiding translucent cinema HUD (tap to toggle)
 * - Screen lock, aspect ratio/zoom toggle, speed control, 10s rewind/forward or Live TV prev/next zap
 * - Always-accessible Server selector (with manual switch + pin preferred) & Quality selector
 * - Local (.srt/.vtt/.ass) + OpenSubtitles subtitle dialog
 * - In-player quick channel/episode drawer so users can switch without leaving the stream
 * - Full failover banner & all-servers-failed manual chooser
 */
@OptIn(UnstableApi::class)
@Composable
fun CinemaPlayerOverlay(
    item: WatchMediaItem,
    queueItems: List<WatchMediaItem>,
    playerEngine: MinhaTvPlayerEngine,
    playerUiState: PlayerUiState,
    failoverState: FailoverSessionState?,
    openSubtitleResults: List<OpenSubtitleCandidate>,
    isSearchingSubtitles: Boolean,
    onClose: () -> Unit,
    onPlayItem: (WatchMediaItem) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onSwitchServerManually: (Long) -> Unit,
    onSwitchWatchServer: (WatchServerOption) -> Unit = {},
    onPinPreferredServer: (Long, Long?) -> Unit,
    onSelectVideoQuality: (VideoQualityTrack?) -> Unit,
    onSelectEmbeddedSubtitle: (EmbeddedSubtitleTrack?) -> Unit = { playerEngine.selectEmbeddedSubtitle(it) },
    onSelectEmbeddedAudio: (EmbeddedAudioTrack?) -> Unit = { playerEngine.selectEmbeddedAudio(it) },
    onAttachLocalSubtitle: (Uri, String) -> Unit,
    onAttachSubtitleUrl: (String, String) -> Unit = { _, _ -> },
    onSearchOpenSubtitles: (String, String?, String) -> Unit,
    onApplyOpenSubtitle: (OpenSubtitleCandidate) -> Unit,
    onClearSubtitle: () -> Unit,
    isTvMirroringActive: Boolean = false,
    onOpenTvMirroring: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var resizeModeIndex by remember { mutableIntStateOf(0) } // 0=FIT, 1=ZOOM, 2=FILL
    var showServerMenu by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showQuickQueueDialog by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    val resizeModes =
        remember {
            listOf(
                AspectRatioFrameLayout.RESIZE_MODE_FIT to "Ajustar",
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom",
                AspectRatioFrameLayout.RESIZE_MODE_FILL to "Esticar",
            )
        }

    // Auto-hide HUD after 4.5s while playing
    LaunchedEffect(controlsVisible, playerUiState.isPlaying, interactionNonce, isLocked) {
        if (controlsVisible && playerUiState.isPlaying && !isLocked && playerUiState.error == null) {
            delay(4500L)
            controlsVisible = false
        }
    }

    if (showSubtitleDialog) {
        SubtitleManagerDialog(
            initialQuery = item.title,
            imdbId = failoverState?.content?.imdbId,
            playerUiState = playerUiState,
            openSubtitleResults = openSubtitleResults,
            isSearchingSubtitles = isSearchingSubtitles,
            onSelectEmbeddedSubtitle = onSelectEmbeddedSubtitle,
            onSelectEmbeddedAudio = onSelectEmbeddedAudio,
            onAttachLocalSubtitle = onAttachLocalSubtitle,
            onAttachSubtitleUrl = onAttachSubtitleUrl,
            onSearchOnlineSubtitles = onSearchOpenSubtitles,
            onApplyOnlineSubtitle = onApplyOpenSubtitle,
            onClearSubtitle = onClearSubtitle,
            onDismiss = { showSubtitleDialog = false },
            accentColor = NetflixRed,
            alternateLanguageServers = item.alternateServers,
            activeStreamUrl = item.streamUrl,
            onSelectLanguageServer = onSwitchWatchServer,
        )
    }

    if (showQuickQueueDialog) {
        AlertDialog(
            onDismissRequest = { showQuickQueueDialog = false },
            containerColor = CinemaSurface,
            title = {
                Text(
                    text = if (item.isLive) "Guia Rápido de Canais" else "Episódios & Lista",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(queueItems.take(80), key = { "q_${it.itemKey}" }) { entry ->
                        val isCurrent = entry.itemKey == item.itemKey
                        Surface(
                            color = if (isCurrent) NetflixRed.copy(alpha = 0.22f) else CinemaCard,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (isCurrent) NetflixRed else CinemaBorder),
                            modifier =
                                Modifier.fillMaxWidth().clickable {
                                    showQuickQueueDialog = false
                                    onPlayItem(entry)
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (isCurrent) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = NetflixRed, modifier = Modifier.size(18.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        color = if (isCurrent) Color.White else TextPrimary,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = entry.episodeCode ?: entry.groupTitle,
                                        color = SilverMuted,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQuickQueueDialog = false }) { Text("Fechar", color = SilverMuted) }
            },
        )
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    controlsVisible = !controlsVisible
                    interactionNonce++
                }
                .testTag("cinema_player_overlay"),
    ) {
        // 1. Unified Media3 ExoPlayer Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = resizeModes[resizeModeIndex].first
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    player = playerEngine.getOrCreatePlayer()
                }
            },
            update = { view ->
                view.resizeMode = resizeModes[resizeModeIndex].first
                if (view.player == null) {
                    view.player = playerEngine.getOrCreatePlayer()
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Buffering Indicator
        if (playerUiState.isBuffering && playerUiState.error == null) {
            CircularProgressIndicator(
                color = NetflixRed,
                strokeWidth = 3.5.dp,
                modifier = Modifier.align(Alignment.Center).size(52.dp),
            )
        }

        // 3. Error / All-Servers-Failed Overlay
        playerUiState.error?.let { err ->
            Surface(
                color = CinemaBlack.copy(alpha = 0.92f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, NetflixRed.copy(alpha = 0.7f)),
                modifier = Modifier.align(Alignment.Center).padding(24.dp).fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(AppIcons.ErrorOutline, contentDescription = null, tint = NetflixRed, modifier = Modifier.size(34.dp))
                    Text(err.title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(err.detail, color = SilverMuted, style = MaterialTheme.typography.bodySmall)
                    if (failoverState != null && failoverState.allFailed && failoverState.queue.isNotEmpty()) {
                        Text("Escolha outro servidor manualmente:", color = ElectricCyan, style = MaterialTheme.typography.labelMedium)
                        failoverState.queue.take(5).forEach { opt ->
                            OutlinedButton(
                                onClick = { onSwitchServerManually(opt.stream.id) },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text("${opt.server.label} • Score ${opt.stream.score.toInt()}", color = Color.White)
                            }
                        }
                    } else if (item.alternateServers.size > 1) {
                        Text("Tentar em outro servidor:", color = ElectricCyan, style = MaterialTheme.typography.labelMedium)
                        item.alternateServers.filter { it.streamUrl != item.streamUrl }.take(4).forEach { srv ->
                            OutlinedButton(
                                onClick = { onSwitchWatchServer(srv) },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                val meta = listOf(srv.qualityBadge, srv.languageLabel).filter { it.isNotBlank() }.joinToString(" • ")
                                Text(
                                    text = if (meta.isNotBlank()) "${srv.label} ($meta)" else srv.label,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { playerEngine.reload() },
                            colors = ButtonDefaults.buttonColors(containerColor = NetflixRed),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Tentar novamente", color = Color.White)
                        }
                        OutlinedButton(
                            onClick = onClose,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Voltar", color = Color.White)
                        }
                    }
                }
            }
        }

        // 4. Locked Screen Unlock Pill
        if (isLocked && controlsVisible) {
            Surface(
                color = Color.Black.copy(alpha = 0.75f),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, NetflixRed),
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .safeDrawingPadding()
                        .padding(bottom = 28.dp)
                        .clickable {
                            isLocked = false
                            interactionNonce++
                        }
                        .testTag("cinema_unlock_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(AppIcons.LockOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Text("Tela bloqueada — tocar para desbloquear", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 5. Full Cinematic HUD Controls
        AnimatedVisibility(
            visible = controlsVisible && !isLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops =
                                    arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.85f),
                                        0.28f to Color.Black.copy(alpha = 0.18f),
                                        0.68f to Color.Black.copy(alpha = 0.22f),
                                        1.0f to Color.Black.copy(alpha = 0.92f),
                                    )
                            )
                        )
                        .safeDrawingPadding(),
            ) {
                // TOP BAR: Back + Title + Server + Quality + Subtitles + Lock
                Row(
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("cinema_close_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Sair do player", tint = Color.White)
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (item.isLive) {
                                Surface(color = NetflixRed, shape = RoundedCornerShape(4.dp)) {
                                    Text("● AO VIVO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                                }
                            }
                            Text(
                                text = item.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val subLine =
                            buildString {
                                item.episodeCode?.let { append("$it • ") }
                                append(item.groupTitle)
                                if (playerUiState.videoHeight > 0) append(" • ${playerUiState.videoHeight}p")
                                val srvLabel = failoverState?.activeOption?.server?.label ?: item.activeServerLabel
                                if (srvLabel.isNotBlank()) append(" • $srvLabel")
                            }
                        Text(subLine, color = SilverMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    // Server Switcher (for multi-server VODs, channels & curated items)
                    val hasCuratedQueue = failoverState != null && failoverState.queue.isNotEmpty()
                    val hasVodAlternates = item.alternateServers.size > 1
                    if (hasCuratedQueue || hasVodAlternates) {
                        Box {
                            IconButton(
                                onClick = {
                                    showServerMenu = true
                                    interactionNonce++
                                },
                                modifier = Modifier.testTag("cinema_server_selector_button"),
                            ) {
                                Icon(AppIcons.Dns, contentDescription = "Trocar servidor", tint = ElectricCyan)
                            }
                            DropdownMenu(
                                expanded = showServerMenu,
                                onDismissRequest = { showServerMenu = false },
                                modifier = Modifier.background(CinemaSurface),
                            ) {
                                if (hasCuratedQueue && failoverState != null) {
                                    failoverState.queue.forEach { opt ->
                                        val isActive = opt.stream.id == failoverState.activeOption?.stream?.id
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${if (isActive) "▶ " else ""}${opt.server.label} (${opt.stream.score.toInt()} pts)",
                                                    color = if (isActive) ElectricCyan else TextPrimary,
                                                )
                                            },
                                            onClick = {
                                                onSwitchServerManually(opt.stream.id)
                                                showServerMenu = false
                                            },
                                        )
                                    }
                                    val activeContentId = failoverState.content?.id
                                    val cur = failoverState.activeOption
                                    if (activeContentId != null && cur != null) {
                                        DropdownMenuItem(
                                            text = { Text("Fixar ${cur.server.label} como preferido", color = StatusOnline) },
                                            onClick = {
                                                onPinPreferredServer(activeContentId, cur.stream.serverId)
                                                showServerMenu = false
                                            },
                                        )
                                    }
                                } else {
                                    item.alternateServers.forEach { srv ->
                                        val isActive = srv.streamUrl == item.streamUrl
                                        val meta =
                                            listOf(srv.qualityBadge, srv.languageLabel)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" • ")
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${if (isActive) "▶ " else ""}${srv.label}${if (meta.isNotBlank()) " ($meta)" else ""}",
                                                    color = if (isActive) ElectricCyan else TextPrimary,
                                                )
                                            },
                                            onClick = {
                                                onSwitchWatchServer(srv)
                                                showServerMenu = false
                                            },
                                            modifier = Modifier.testTag("cinema_vod_server_option_${srv.id}"),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Video Quality Selector
                    Box {
                        IconButton(
                            onClick = {
                                showQualityMenu = true
                                interactionNonce++
                            },
                            modifier = Modifier.testTag("cinema_quality_button"),
                        ) {
                            Icon(AppIcons.HighQuality, contentDescription = "Qualidade do vídeo", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = showQualityMenu,
                            onDismissRequest = { showQualityMenu = false },
                            modifier = Modifier.background(CinemaSurface),
                        ) {
                            DropdownMenuItem(
                                text = { Text("Automática (Adaptativa)", color = ElectricCyan) },
                                onClick = {
                                    onSelectVideoQuality(null)
                                    showQualityMenu = false
                                },
                            )
                            playerUiState.videoQualities.forEach { q ->
                                DropdownMenuItem(
                                    text = { Text(q.label, color = if (q.isSelected) NetflixRed else TextPrimary) },
                                    onClick = {
                                        onSelectVideoQuality(q)
                                        showQualityMenu = false
                                    },
                                )
                            }
                        }
                    }

                    // Subtitles (CC)
                    IconButton(
                        onClick = {
                            showSubtitleDialog = true
                            interactionNonce++
                        },
                        modifier = Modifier.testTag("cinema_subtitles_button"),
                    ) {
                        Icon(
                            AppIcons.Subtitles,
                            contentDescription = "Legendas",
                            tint = if (playerUiState.activeSubtitleLabel != null) NetflixRed else Color.White,
                        )
                    }

                    // Cast / Mirror to Nearby TV
                    IconButton(
                        onClick = {
                            onOpenTvMirroring()
                            interactionNonce++
                        },
                        modifier = Modifier.testTag("cinema_cast_button"),
                    ) {
                        Icon(
                            imageVector = if (isTvMirroringActive) AppIcons.CastConnected else AppIcons.Cast,
                            contentDescription = "Espelhar tela em TV próxima",
                            tint = if (isTvMirroringActive) ElectricCyan else Color.White,
                        )
                    }

                    // Screen Lock
                    IconButton(
                        onClick = {
                            isLocked = true
                            controlsVisible = true
                        },
                        modifier = Modifier.testTag("cinema_lock_button"),
                    ) {
                        Icon(AppIcons.Lock, contentDescription = "Bloquear tela", tint = Color.White)
                    }
                }

                // CENTER CONTROLS: Prev/Rew10 • Play/Pause • Next/Fwd10
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = CircleShape,
                        modifier = Modifier.size(56.dp),
                    ) {
                        IconButton(
                            onClick = {
                                if (item.isLive) onPrevious() else playerEngine.seekBy(-10_000L)
                                interactionNonce++
                            },
                            modifier = Modifier.fillMaxSize().testTag("cinema_prev_or_rew_button"),
                        ) {
                            Icon(
                                imageVector = if (item.isLive) AppIcons.SkipPrevious else AppIcons.Replay10,
                                contentDescription = if (item.isLive) "Canal anterior" else "Voltar 10s",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }

                    Surface(
                        color = NetflixRed.copy(alpha = 0.92f),
                        shape = CircleShape,
                        modifier = Modifier.size(72.dp),
                    ) {
                        IconButton(
                            onClick = {
                                playerEngine.togglePlayPause()
                                interactionNonce++
                            },
                            modifier = Modifier.fillMaxSize().testTag("cinema_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (playerUiState.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playerUiState.isPlaying) "Pausar" else "Reproduzir",
                                tint = Color.White,
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }

                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = CircleShape,
                        modifier = Modifier.size(56.dp),
                    ) {
                        IconButton(
                            onClick = {
                                if (item.isLive) onNext() else playerEngine.seekBy(10_000L)
                                interactionNonce++
                            },
                            modifier = Modifier.fillMaxSize().testTag("cinema_next_or_fwd_button"),
                        ) {
                            Icon(
                                imageVector = if (item.isLive) AppIcons.SkipNext else AppIcons.Forward10,
                                contentDescription = if (item.isLive) "Próximo canal" else "Avançar 10s",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                }

                // BOTTOM CONTROLS: Seekbar + Speed + Aspect + Mute + Queue + MyList + Next
                Column(
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Failover status badge if active
                    failoverState?.lastSwitchToast?.takeIf { it.isNotBlank() }?.let { msg ->
                        Text(msg, color = StatusUnverifiable, style = MaterialTheme.typography.labelSmall)
                    }

                    if (!item.isLive && playerUiState.durationMs > 0L) {
                        val dur = playerUiState.durationMs.coerceAtLeast(1L)
                        val pos = playerUiState.currentPositionMs.coerceIn(0L, dur)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(formatDurationMs(pos), color = Color.White, style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = pos.toFloat() / dur.toFloat(),
                                onValueChange = { frac ->
                                    playerEngine.seekTo((frac * dur).toLong())
                                    interactionNonce++
                                },
                                colors =
                                    SliderDefaults.colors(
                                        thumbColor = NetflixRed,
                                        activeTrackColor = NetflixRed,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                                    ),
                                modifier = Modifier.weight(1f).testTag("cinema_seekbar"),
                            )
                            Text(formatDurationMs(dur), color = SilverMuted, style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(NetflixRed))
                            Text(
                                text = if (item.isLive) "Transmissão Ao Vivo" else "Carregando linha do tempo...",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Mute
                        IconButton(
                            onClick = {
                                playerEngine.toggleMute()
                                interactionNonce++
                            },
                            modifier = Modifier.testTag("cinema_mute_button"),
                        ) {
                            Icon(
                                imageVector = if (playerUiState.isMuted) AppIcons.VolumeOff else AppIcons.VolumeUp,
                                contentDescription = "Mudo",
                                tint = Color.White,
                            )
                        }

                        // Speed (VOD)
                        if (!item.isLive) {
                            Box {
                                TextButton(
                                    onClick = {
                                        showSpeedMenu = true
                                        interactionNonce++
                                    },
                                    modifier = Modifier.testTag("cinema_speed_button"),
                                ) {
                                    Text("${playerUiState.playbackSpeed}x", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                                DropdownMenu(
                                    expanded = showSpeedMenu,
                                    onDismissRequest = { showSpeedMenu = false },
                                    modifier = Modifier.background(CinemaSurface),
                                ) {
                                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                        DropdownMenuItem(
                                            text = { Text("${spd}x", color = if (playerUiState.playbackSpeed == spd) NetflixRed else TextPrimary) },
                                            onClick = {
                                                playerEngine.setPlaybackSpeed(spd)
                                                showSpeedMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // Aspect Ratio / Zoom
                        TextButton(
                            onClick = {
                                resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                                interactionNonce++
                            },
                            modifier = Modifier.testTag("cinema_aspect_button"),
                        ) {
                            Icon(AppIcons.AspectRatio, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(resizeModes[resizeModeIndex].second, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }

                        // Quick Channel / Episode List
                        if (queueItems.size > 1) {
                            TextButton(
                                onClick = {
                                    showQuickQueueDialog = true
                                    interactionNonce++
                                },
                                modifier = Modifier.testTag("cinema_queue_button"),
                            ) {
                                Icon(AppIcons.ListAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (item.isLive) "Canais" else "Episódios", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        // My List toggle
                        IconButton(
                            onClick = {
                                onToggleMyList(item)
                                interactionNonce++
                            },
                            modifier = Modifier.testTag("cinema_mylist_button"),
                        ) {
                            Icon(
                                imageVector = if (item.isInMyList) Icons.Filled.Check else AppIcons.Add,
                                contentDescription = "Minha Lista",
                                tint = if (item.isInMyList) NetflixRed else Color.White,
                            )
                        }

                        // Next channel / episode
                        if (queueItems.size > 1) {
                            IconButton(
                                onClick = {
                                    onNext()
                                    interactionNonce++
                                },
                                modifier = Modifier.testTag("cinema_next_button"),
                            ) {
                                Icon(AppIcons.SkipNext, contentDescription = "Próximo", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
