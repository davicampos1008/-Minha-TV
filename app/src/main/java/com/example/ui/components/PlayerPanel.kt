package com.example.ui.components

import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import com.example.curation.FailoverSessionState
import com.example.curation.OpenSubtitleCandidate
import com.example.ui.icons.AppIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.model.ExportChannel
import com.example.data.model.StreamStatus
import com.example.domain.M3uParser
import com.example.player.MinhaTvPlayerEngine
import com.example.player.PlayerUiState
import com.example.player.VideoQualityTrack
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(UnstableApi::class)
@Composable
fun PlayerPanel(
    channel: ChannelEntity?,
    playerEngine: MinhaTvPlayerEngine,
    playerUiState: PlayerUiState,
    customPlaylists: List<CustomPlaylistEntity>,
    targetPlaylistId: Long?,
    isFullscreen: Boolean,
    showCloseButton: Boolean,
    showKeyboardLegend: Boolean,
    onSelectTargetPlaylist: (Long) -> Unit,
    onConfirmWorkingAndAdd: () -> Unit,
    onMarkNotWorkingAndNext: () -> Unit = {},
    onSkip: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: (ChannelEntity) -> Unit,
    onToggleFullscreen: () -> Unit,
    onClose: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
    failoverState: FailoverSessionState? = null,
    openSubtitleResults: List<OpenSubtitleCandidate> = emptyList(),
    isSearchingSubtitles: Boolean = false,
    onSwitchServerManually: (Long) -> Unit = {},
    onPinPreferredServer: (Long, Long?) -> Unit = { _, _ -> },
    onSelectVideoQuality: (VideoQualityTrack?) -> Unit = { playerEngine.selectVideoQuality(it) },
    onAttachLocalSubtitle: (Uri, String) -> Unit = { uri, label -> playerEngine.attachSubtitle(uri, label) },
    onSearchOpenSubtitles: (String, String?) -> Unit = { _, _ -> },
    onApplyOpenSubtitle: (OpenSubtitleCandidate) -> Unit = {},
    onClearSubtitle: () -> Unit = { playerEngine.clearSubtitle() },
) {
    val context = LocalContext.current
    var showSecurityModal by remember { mutableStateOf(false) }
    var showPlaylistDropdown by remember { mutableStateOf(false) }
    var showServerMenu by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var subtitleQuery by remember(channel?.name) { mutableStateOf(channel?.name.orEmpty()) }

    val localSubtitlePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                onAttachLocalSubtitle(uri, uri.lastPathSegment ?: "Legenda local")
                showSubtitleDialog = false
            }
        }

    if (showSubtitleDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            containerColor = SlateSurface,
            title = { Text("Legendas (.srt / .vtt / .ass)", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { localSubtitlePicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("subtitle_pick_local_button"),
                    ) {
                        Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Carregar arquivo local (.srt / .vtt / .ass)")
                    }
                    if (playerUiState.activeSubtitleLabel != null) {
                        TextButton(
                            onClick = {
                                onClearSubtitle()
                                showSubtitleDialog = false
                            },
                        ) {
                            Text("Remover legenda ativa (${playerUiState.activeSubtitleLabel})", color = StatusOffline)
                        }
                    }
                    OutlinedTextField(
                        value = subtitleQuery,
                        onValueChange = { subtitleQuery = it },
                        label = { Text("Buscar no OpenSubtitles") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onSearchOpenSubtitles(subtitleQuery, failoverState?.content?.imdbId)
                        },
                        enabled = !isSearchingSubtitles && subtitleQuery.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("subtitle_search_opensub_button"),
                    ) {
                        Text(if (isSearchingSubtitles) "Buscando..." else "Buscar OpenSubtitles")
                    }
                    openSubtitleResults.forEach { candidate ->
                        Surface(
                            color = SlateSurfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onApplyOpenSubtitle(candidate)
                                        showSubtitleDialog = false
                                    },
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(candidate.fileName, color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                                Text(
                                    text = "${candidate.language.uppercase()} • ${candidate.release} • ${candidate.downloadCount}x",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSubtitleDialog = false }) { Text("Fechar") }
            },
        )
    }

    if (channel != null && showSecurityModal) {
        SecurityInspectionDialog(
            channelName = channel.name,
            url = channel.url,
            summary = channel.securitySummary,
            onDismiss = { showSecurityModal = false },
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = SlateSurface,
        shape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(if (!isFullscreen) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(if (isFullscreen) 8.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Video Viewport
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (isFullscreen) Modifier.weight(1f) else Modifier.aspectRatio(16f / 9f))
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (channel == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Tv,
                            contentDescription = null,
                            tint = ElectricCyan.copy(alpha = 0.7f),
                            modifier = Modifier.size(48.dp),
                        )
                        Text(
                            text = "Selecione um canal para assistir e testar",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Use os botões grandes abaixo do vídeo para montar suas playlists rapidamente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                } else {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                layoutParams =
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                keepScreenOn = true
                                player = playerEngine.getOrCreatePlayer()
                            }
                        },
                        update = { view ->
                            val player = playerEngine.getOrCreatePlayer()
                            if (view.player !== player) {
                                view.player = player
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (playerUiState.isBuffering && playerUiState.error == null) {
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(color = ElectricCyan)
                                Text(
                                    text = "Carregando fluxo...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                )
                            }
                        }
                    }

                    playerUiState.error?.let { diag ->
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(ObsidianBg.copy(alpha = 0.92f))
                                    .padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                            ) {
                                Icon(
                                    imageVector = AppIcons.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (diag.isProtocolOrCorsNote) StatusUnverifiable else StatusOffline,
                                    modifier = Modifier.size(34.dp),
                                )
                                Text(
                                    text = diag.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = diag.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                if (failoverState != null && failoverState.allFailed && failoverState.queue.isNotEmpty()) {
                                    Text(
                                        text = "Escolha manualmente outro servidor disponível:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ElectricCyan,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    failoverState.queue.forEach { opt ->
                                        OutlinedButton(
                                            onClick = { onSwitchServerManually(opt.stream.id) },
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("all_failed_server_${opt.server.id}"),
                                        ) {
                                            Text("${opt.server.label} • ${opt.stream.status.label} • Score ${opt.effectiveScore.toInt()}")
                                        }
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { playerEngine.reload() },
                                    modifier = Modifier.tvFocusRing().testTag("player_retry_button"),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tentar novamente")
                                }
                            }
                        }
                    }

                    // Top floating badge & close/fullscreen controls
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                                    )
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                StatusPill(status = channel.status, latencyMs = channel.latencyMs)
                                CurationBadge(curationStatus = channel.curationStatus)
                                SecurityBadge(
                                    level = channel.securityLevel,
                                    onClick = { showSecurityModal = true },
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = onToggleFullscreen,
                                    modifier = Modifier.tvFocusRing().testTag("player_fullscreen_button"),
                                ) {
                                    Icon(
                                        imageVector =
                                            if (isFullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
                                        contentDescription = if (isFullscreen) "Sair da tela cheia" else "Tela cheia",
                                        tint = TextPrimary,
                                    )
                                }
                                if (showCloseButton) {
                                    IconButton(
                                        onClick = onClose,
                                        modifier = Modifier.tvFocusRing().testTag("player_close_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Fechar player",
                                            tint = TextPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (channel != null) {
                // Channel Title + Transport Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ChannelLogo(logoUrl = channel.logoUrl, name = channel.name, size = 44.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                buildString {
                                    append(channel.groupTitle)
                                    if (playerUiState.videoWidth > 0) {
                                        append(" • ${playerUiState.videoWidth}x${playerUiState.videoHeight}")
                                    }
                                    if (channel.userAgent.isNotBlank()) {
                                        append(" • UA")
                                    }
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    IconButton(
                        onClick = { playerEngine.togglePlayPause() },
                        modifier = Modifier.tvFocusRing().testTag("player_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (playerUiState.isPlaying) AppIcons.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playerUiState.isPlaying) "Pausar" else "Reproduzir",
                            tint = ElectricCyan,
                        )
                    }
                    IconButton(
                        onClick = { playerEngine.toggleMute() },
                        modifier = Modifier.tvFocusRing().testTag("player_mute_button"),
                    ) {
                        Icon(
                            imageVector =
                                if (playerUiState.isMuted) AppIcons.VolumeOff
                                else AppIcons.VolumeUp,
                            contentDescription = if (playerUiState.isMuted) "Ativar som" else "Mudo",
                            tint = TextPrimary,
                        )
                    }
                    IconButton(
                        onClick = { onToggleFavorite(channel) },
                        modifier = Modifier.tvFocusRing().testTag("player_favorite_button"),
                    ) {
                        Icon(
                            imageVector =
                                if (channel.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = "Favoritar",
                            tint = if (channel.isFavorite) StatusOffline else TextSecondary,
                        )
                    }
                }

                // Server Failover Selector + Video Quality + Subtitles Bar
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (failoverState != null && failoverState.queue.isNotEmpty()) {
                        val activeOpt = failoverState.activeOption
                        val contentId = failoverState.content?.id ?: 0L
                        Box {
                            OutlinedButton(
                                onClick = { showServerMenu = true },
                                modifier = Modifier.height(48.dp).testTag("player_server_selector_button"),
                            ) {
                                Icon(AppIcons.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Servidor: ${activeOpt?.server?.label ?: "Padrão"} (${failoverState.queue.size})",
                                    maxLines = 1,
                                )
                            }
                            DropdownMenu(expanded = showServerMenu, onDismissRequest = { showServerMenu = false }) {
                                failoverState.queue.forEachIndexed { idx, opt ->
                                    val isCurrent = idx == failoverState.currentIndex
                                    val isPinned = failoverState.content?.preferredServerId == opt.server.id
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${if (isCurrent) "▶ " else ""}${opt.server.label} • ${opt.stream.height ?: "?"}p • ${opt.stream.latencyMs ?: "-"} ms • Score ${opt.effectiveScore.toInt()}" +
                                                    if (isPinned) " (Fixado)" else ""
                                            )
                                        },
                                        onClick = {
                                            onSwitchServerManually(opt.stream.id)
                                            showServerMenu = false
                                        },
                                    )
                                }
                                activeOpt?.let { opt ->
                                    val currentlyPinned = failoverState.content?.preferredServerId == opt.server.id
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (currentlyPinned) "Remover fixação de ${opt.server.label}" else "Preferir sempre ${opt.server.label}")
                                        },
                                        onClick = {
                                            onPinPreferredServer(contentId, if (currentlyPinned) null else opt.server.id)
                                            showServerMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Box {
                        val selectedQualityLabel =
                            playerUiState.videoQualities.firstOrNull { it.isSelected }?.label ?: "Auto"
                        OutlinedButton(
                            onClick = { showQualityMenu = true },
                            enabled = playerUiState.videoQualities.isNotEmpty(),
                            modifier = Modifier.height(48.dp).testTag("player_quality_selector_button"),
                        ) {
                            Icon(AppIcons.HighQuality, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Qualidade: $selectedQualityLabel", maxLines = 1)
                        }
                        DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Automática") },
                                onClick = {
                                    onSelectVideoQuality(null)
                                    showQualityMenu = false
                                },
                            )
                            playerUiState.videoQualities.forEach { q ->
                                DropdownMenuItem(
                                    text = { Text("${if (q.isSelected) "✓ " else ""}${q.label}") },
                                    onClick = {
                                        onSelectVideoQuality(q)
                                        showQualityMenu = false
                                    },
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showSubtitleDialog = true },
                        modifier = Modifier.height(48.dp).testTag("player_subtitles_button"),
                    ) {
                        Icon(AppIcons.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = playerUiState.activeSubtitleLabel?.let { "Legenda: $it" } ?: "Legendas",
                            maxLines = 1,
                        )
                    }
                }

                // Target Playlist Selector for quick curation
                val selectedPlaylistName =
                    customPlaylists.firstOrNull { it.id == targetPlaylistId }?.name ?: "Canais Funcionando (auto)"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box {
                        Surface(
                            modifier =
                                Modifier
                                    .tvFocusRing()
                                    .clickable(enabled = customPlaylists.isNotEmpty()) {
                                        showPlaylistDropdown = true
                                    },
                            color = SlateSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = "Salvando em: $selectedPlaylistName",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = showPlaylistDropdown,
                            onDismissRequest = { showPlaylistDropdown = false },
                        ) {
                            customPlaylists.forEach { playlist ->
                                DropdownMenuItem(
                                    text = { Text(playlist.name) },
                                    onClick = {
                                        onSelectTargetPlaylist(playlist.id)
                                        showPlaylistDropdown = false
                                    },
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                ClipboardHelper.copyText(context, "Link do canal", channel.url)
                                onCopyFeedback("Link copiado")
                            },
                            modifier = Modifier.tvFocusRing().testTag("player_copy_link_button"),
                        ) {
                            Icon(AppIcons.ContentCopy, contentDescription = "Copiar link", tint = TextSecondary)
                        }
                        TextButton(
                            onClick = {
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
                                onCopyFeedback("Bloco #EXTINF copiado")
                            },
                            modifier = Modifier.tvFocusRing().testTag("player_copy_extinf_button"),
                        ) {
                            Text("#EXTINF")
                        }
                    }
                }

                // Curation Separation Dock: "Funciona, adicionar", "Não funciona", "Pular", "Próximo"
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onConfirmWorkingAndAdd,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = StatusOnline,
                                    contentColor = ObsidianBg,
                                ),
                            modifier =
                                Modifier
                                    .weight(1.15f)
                                    .height(50.dp)
                                    .tvFocusRing()
                                    .testTag("curation_approve_button"),
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Funciona, adicionar",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = onMarkNotWorkingAndNext,
                            colors =
                                ButtonDefaults.outlinedButtonColors(
                                    contentColor = StatusOffline,
                                ),
                            modifier =
                                Modifier
                                    .weight(0.95f)
                                    .height(50.dp)
                                    .tvFocusRing()
                                    .testTag("curation_not_working_button"),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Não funciona",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onSkip,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .tvFocusRing()
                                    .testTag("curation_skip_button"),
                        ) {
                            Icon(AppIcons.FastForward, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pular (Pendente)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        FilledTonalButton(
                            onClick = onNext,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .tvFocusRing()
                                    .testTag("curation_next_button"),
                        ) {
                            Icon(AppIcons.SkipNext, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Próximo", maxLines = 1)
                        }
                    }
                }
            }

            if (showKeyboardLegend && !isFullscreen) {
                Surface(
                    color = CardElevated.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.Keyboard, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Atalhos: Espaço Pausa • A Funciona/Add • X Não funciona • P Pular • N Próximo • F Tela cheia • L Favoritar • M Mudo",
                            style = MonoTextStyle,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}
