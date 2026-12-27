package com.example.ui.components

import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.curation.FailoverSessionState
import com.example.curation.OpenSubtitleCandidate
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.model.ExportChannel
import com.example.domain.M3uParser
import com.example.player.MinhaTvPlayerEngine
import com.example.player.PlayerUiState
import com.example.player.VideoQualityTrack
import com.example.ui.icons.AppIcons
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
    targetDivision: String? = null,
    onSelectTargetDivision: (String?) -> Unit = {},
    onCreateDivisionForTargetPlaylist: (String) -> Unit = {},
    compactMode: Boolean = false,
    ultraCompactMode: Boolean = false,
    useFlexibleVideoHeight: Boolean = false,
    videoMaxHeight: Dp = 200.dp,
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
    var showDivisionDropdown by remember { mutableStateOf(false) }
    var showCreateDivisionDialog by remember { mutableStateOf(false) }
    var newDivisionText by remember { mutableStateOf("") }
    var showToolsMenu by remember { mutableStateOf(false) }
    var showServerMenu by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var subtitleQuery by remember(channel?.name) { mutableStateOf(channel?.name.orEmpty()) }

    val selectedPlaylist =
        remember(customPlaylists, targetPlaylistId) {
            customPlaylists.firstOrNull { it.id == targetPlaylistId } ?: customPlaylists.firstOrNull()
        }
    val playlistDivisions =
        remember(selectedPlaylist) {
            selectedPlaylist?.divisionsList().orEmpty()
        }

    val localSubtitlePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                onAttachLocalSubtitle(uri, uri.lastPathSegment ?: "Legenda local")
                showSubtitleDialog = false
            }
        }

    if (showCreateDivisionDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDivisionDialog = false
                newDivisionText = ""
            },
            containerColor = SlateSurface,
            title = {
                Text(
                    text = "Nova subdivisão na playlist",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Crie uma subdivisão em \"${selectedPlaylist?.name ?: "Canais Funcionando"}\" para organizar seus canais (ex.: Esportes, Filmes, Infantil, Abertos).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    OutlinedTextField(
                        value = newDivisionText,
                        onValueChange = { newDivisionText = it },
                        label = { Text("Nome da subdivisão") },
                        placeholder = { Text("Ex.: Esportes") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("player_new_division_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newDivisionText.trim()
                        if (trimmed.isNotBlank()) {
                            onCreateDivisionForTargetPlaylist(trimmed)
                        }
                        showCreateDivisionDialog = false
                        newDivisionText = ""
                    },
                    enabled = newDivisionText.isNotBlank(),
                    modifier = Modifier.testTag("player_new_division_confirm"),
                ) {
                    Text("Criar e usar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDivisionDialog = false
                        newDivisionText = ""
                    },
                ) {
                    Text("Cancelar")
                }
            },
        )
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

    val fillParent = isFullscreen || useFlexibleVideoHeight
    Surface(
        modifier = if (fillParent) modifier.fillMaxSize() else modifier.fillMaxWidth(),
        color = SlateSurface,
        shape = if (isFullscreen) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .then(if (fillParent) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                    .padding(
                        horizontal = if (ultraCompactMode) 8.dp else if (compactMode) 10.dp else 12.dp,
                        vertical = if (ultraCompactMode) 4.dp else if (compactMode) 8.dp else 10.dp,
                    ),
            verticalArrangement = Arrangement.spacedBy(if (ultraCompactMode) 4.dp else if (compactMode) 6.dp else 10.dp),
        ) {
            // 1. Adaptive Video Viewport — scales cleanly on every Android screen size without hiding controls!
            val videoBoxModifier =
                when {
                    isFullscreen || useFlexibleVideoHeight ->
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .heightIn(min = 96.dp)
                    ultraCompactMode ->
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 76.dp, max = videoMaxHeight)
                            .aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)
                    compactMode ->
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = videoMaxHeight)
                            .aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)
                    else ->
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                }

            Box(
                modifier =
                    videoBoxModifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .testTag("player_video_viewport"),
                contentAlignment = Alignment.Center,
            ) {
                if (channel == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(20.dp),
                    ) {
                        Icon(
                            imageVector = AppIcons.Tv,
                            contentDescription = null,
                            tint = ElectricCyan.copy(alpha = 0.7f),
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = "Selecione um canal para assistir e testar",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Use os botões abaixo do vídeo para aprovar na subdivisão da playlist ou marcar como Não funciona.",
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
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CircularProgressIndicator(color = ElectricCyan, modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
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
                                    .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                            ) {
                                Icon(
                                    imageVector = AppIcons.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (diag.isProtocolOrCorsNote) StatusUnverifiable else StatusOffline,
                                    modifier = Modifier.size(28.dp),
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
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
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
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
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
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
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
                                        imageVector = if (isFullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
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
                // 2. Compact Channel Title + Instant Transport Controls (Play/Pause, Mute, Favorite, Tools)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChannelLogo(
                        logoUrl = channel.logoUrl,
                        name = channel.name,
                        size = if (compactMode) 34.dp else 40.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            style = if (compactMode) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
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
                            style = MaterialTheme.typography.labelSmall,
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
                            imageVector = if (playerUiState.isMuted) AppIcons.VolumeOff else AppIcons.VolumeUp,
                            contentDescription = if (playerUiState.isMuted) "Ativar som" else "Mudo",
                            tint = TextPrimary,
                        )
                    }
                    IconButton(
                        onClick = { onToggleFavorite(channel) },
                        modifier = Modifier.tvFocusRing().testTag("player_favorite_button"),
                    ) {
                        Icon(
                            imageVector = if (channel.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = "Favoritar",
                            tint = if (channel.isFavorite) StatusOffline else TextSecondary,
                        )
                    }

                    if (compactMode) {
                        Box {
                            IconButton(
                                onClick = { showToolsMenu = true },
                                modifier = Modifier.tvFocusRing().testTag("player_more_tools_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "Mais opções do player",
                                    tint = TextSecondary,
                                )
                            }
                            DropdownMenu(
                                expanded = showToolsMenu,
                                onDismissRequest = { showToolsMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Legendas (.srt / OpenSubtitles)") },
                                    leadingIcon = { Icon(AppIcons.Subtitles, contentDescription = null) },
                                    onClick = {
                                        showToolsMenu = false
                                        showSubtitleDialog = true
                                    },
                                )
                                if (playerUiState.videoQualities.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Qualidade de vídeo") },
                                        leadingIcon = { Icon(AppIcons.HighQuality, contentDescription = null) },
                                        onClick = {
                                            showToolsMenu = false
                                            showQualityMenu = true
                                        },
                                    )
                                }
                                if (failoverState != null && failoverState.queue.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("Trocar servidor (${failoverState.queue.size})") },
                                        leadingIcon = { Icon(AppIcons.Dns, contentDescription = null) },
                                        onClick = {
                                            showToolsMenu = false
                                            showServerMenu = true
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Copiar link do canal") },
                                    leadingIcon = { Icon(AppIcons.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        showToolsMenu = false
                                        ClipboardHelper.copyText(context, "Link do canal", channel.url)
                                        onCopyFeedback("Link copiado")
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Copiar bloco #EXTINF") },
                                    leadingIcon = { Icon(AppIcons.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        showToolsMenu = false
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
                                )
                            }
                        }
                    }
                }

                // 3. Target Playlist + Subdivision Selector Bar (ALWAYS visible on every screen!)
                val selectedPlaylistName = selectedPlaylist?.name ?: "Canais Funcionando (auto)"
                val selectedDivisionLabel = targetDivision?.takeIf { it.isNotBlank() } ?: "Grupo original"

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Playlist Selector Pill
                    Box {
                        Surface(
                            modifier =
                                Modifier
                                    .heightIn(min = 48.dp)
                                    .tvFocusRing(RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = customPlaylists.isNotEmpty()) {
                                        showPlaylistDropdown = true
                                    }
                                    .testTag("target_playlist_selector_button"),
                            color = SlateSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.FeaturedPlayList,
                                    contentDescription = null,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Lista: $selectedPlaylistName",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricCyan,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                )
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = "Escolher playlist",
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showPlaylistDropdown,
                            onDismissRequest = { showPlaylistDropdown = false },
                        ) {
                            customPlaylists.forEach { playlist ->
                                val isSelected = playlist.id == selectedPlaylist?.id
                                val divCount = playlist.divisionsList().size
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = playlist.name,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) ElectricCyan else TextPrimary,
                                            )
                                            if (divCount > 0) {
                                                Text(
                                                    text = "$divCount subdivisão(ões): ${playlist.divisionsList().joinToString(", ")}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    },
                                    trailingIcon = {
                                        if (isSelected) {
                                            Icon(Icons.Filled.Check, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                        }
                                    },
                                    onClick = {
                                        onSelectTargetPlaylist(playlist.id)
                                        showPlaylistDropdown = false
                                    },
                                    modifier = Modifier.testTag("target_playlist_option_${playlist.id}"),
                                )
                            }
                        }
                    }

                    // Subdivision (Divisão) Selector Pill inside the target playlist!
                    Box {
                        val hasChosenDivision = !targetDivision.isNullOrBlank()
                        Surface(
                            modifier =
                                Modifier
                                    .heightIn(min = 48.dp)
                                    .tvFocusRing(RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showDivisionDropdown = true }
                                    .testTag("target_division_selector_button"),
                            color = if (hasChosenDivision) StatusOnline.copy(alpha = 0.16f) else SlateSurfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border =
                                BorderStroke(
                                    1.dp,
                                    if (hasChosenDivision) StatusOnline.copy(alpha = 0.65f) else ElectricCyan.copy(alpha = 0.3f),
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.FilterList,
                                    contentDescription = null,
                                    tint = if (hasChosenDivision) StatusOnline else TextPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Subdivisão: $selectedDivisionLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (hasChosenDivision) StatusOnline else TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 165.dp),
                                )
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = "Escolher subdivisão da playlist",
                                    tint = if (hasChosenDivision) StatusOnline else TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showDivisionDropdown,
                            onDismissRequest = { showDivisionDropdown = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Grupo original (${channel.groupTitle.ifBlank { "Geral" }})",
                                        fontWeight = if (targetDivision == null) FontWeight.Bold else FontWeight.Normal,
                                        color = if (targetDivision == null) ElectricCyan else TextPrimary,
                                    )
                                },
                                trailingIcon = {
                                    if (targetDivision == null) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                    }
                                },
                                onClick = {
                                    onSelectTargetDivision(null)
                                    showDivisionDropdown = false
                                },
                                modifier = Modifier.testTag("target_division_option_original"),
                            )
                            playlistDivisions.forEach { division ->
                                val isSelected = targetDivision.equals(division, ignoreCase = true)
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = division,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) StatusOnline else TextPrimary,
                                        )
                                    },
                                    trailingIcon = {
                                        if (isSelected) {
                                            Icon(Icons.Filled.Check, contentDescription = null, tint = StatusOnline, modifier = Modifier.size(16.dp))
                                        }
                                    },
                                    onClick = {
                                        onSelectTargetDivision(division)
                                        showDivisionDropdown = false
                                    },
                                    modifier = Modifier.testTag("target_division_option_$division"),
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Nova subdivisão...",
                                        color = ElectricCyan,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                                },
                                onClick = {
                                    showDivisionDropdown = false
                                    showCreateDivisionDialog = true
                                },
                                modifier = Modifier.testTag("target_division_create_option"),
                            )
                        }
                    }

                    // On non-compact screens (tablet/TV/wide), keep extra server/quality/subtitles/copy controls inline
                    if (!compactMode) {
                        if (failoverState != null && failoverState.queue.isNotEmpty()) {
                            val activeOpt = failoverState.activeOption
                            Box {
                                OutlinedButton(
                                    onClick = { showServerMenu = true },
                                    modifier = Modifier.height(48.dp).testTag("player_server_selector_button"),
                                ) {
                                    Icon(AppIcons.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Servidor: ${activeOpt?.server?.label ?: "Padrão"} (${failoverState.queue.size})", maxLines = 1)
                                }
                            }
                        }

                        if (playerUiState.videoQualities.isNotEmpty()) {
                            val selectedQualityLabel = playerUiState.videoQualities.firstOrNull { it.isSelected }?.label ?: "Auto"
                            OutlinedButton(
                                onClick = { showQualityMenu = true },
                                modifier = Modifier.height(48.dp).testTag("player_quality_selector_button"),
                            ) {
                                Icon(AppIcons.HighQuality, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Qualidade: $selectedQualityLabel", maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = { showSubtitleDialog = true },
                            modifier = Modifier.height(48.dp).testTag("player_subtitles_button"),
                        ) {
                            Icon(AppIcons.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(playerUiState.activeSubtitleLabel?.let { "Legenda: $it" } ?: "Legendas", maxLines = 1)
                        }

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

                    // Shared Server & Quality Dropdowns anchored cleanly
                    if (failoverState != null && failoverState.queue.isNotEmpty()) {
                        val activeOpt = failoverState.activeOption
                        val contentId = failoverState.content?.id ?: 0L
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

                // 4. Pinned Curation Action Dock: "Funciona, adicionar" / "Não funciona" + "Pular" / "Próximo"
                if (ultraCompactMode) {
                    // Single 48dp row for ultra-short / split-screen Android displays so channel list underneath stays clearly visible!
                    Row(
                        modifier = Modifier.fillMaxWidth().testTag("player_curation_dock"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onConfirmWorkingAndAdd,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = StatusOnline,
                                    contentColor = ObsidianBg,
                                ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier =
                                Modifier
                                    .weight(1.25f)
                                    .height(48.dp)
                                    .tvFocusRing()
                                    .testTag("curation_approve_button"),
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text =
                                    if (!targetDivision.isNullOrBlank()) "Add → $targetDivision"
                                    else "Funciona",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = onMarkNotWorkingAndNext,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusOffline),
                            border = BorderStroke(1.dp, StatusOffline.copy(alpha = 0.7f)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier =
                                Modifier
                                    .weight(0.95f)
                                    .height(48.dp)
                                    .tvFocusRing()
                                    .testTag("curation_not_working_button"),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "Não",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }

                        OutlinedButton(
                            onClick = onSkip,
                            contentPadding = PaddingValues(0.dp),
                            modifier =
                                Modifier
                                    .size(48.dp)
                                    .tvFocusRing()
                                    .testTag("curation_skip_button"),
                        ) {
                            Icon(AppIcons.FastForward, contentDescription = "Pular", modifier = Modifier.size(18.dp))
                        }

                        FilledTonalButton(
                            onClick = onNext,
                            contentPadding = PaddingValues(0.dp),
                            modifier =
                                Modifier
                                    .size(48.dp)
                                    .tvFocusRing()
                                    .testTag("curation_next_button"),
                        ) {
                            Icon(AppIcons.SkipNext, contentDescription = "Próximo", modifier = Modifier.size(20.dp))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("player_curation_dock"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onConfirmWorkingAndAdd,
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor = StatusOnline,
                                        contentColor = ObsidianBg,
                                    ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier =
                                    Modifier
                                        .weight(1.18f)
                                        .height(48.dp)
                                        .tvFocusRing()
                                        .testTag("curation_approve_button"),
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text =
                                        if (!targetDivision.isNullOrBlank()) "Funciona → $targetDivision"
                                        else "Funciona, adicionar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            OutlinedButton(
                                onClick = onMarkNotWorkingAndNext,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusOffline),
                                border = BorderStroke(1.dp, StatusOffline.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier =
                                    Modifier
                                        .weight(0.92f)
                                        .height(48.dp)
                                        .tvFocusRing()
                                        .testTag("curation_not_working_button"),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Não funciona",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onSkip,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .tvFocusRing()
                                        .testTag("curation_skip_button"),
                            ) {
                                Icon(AppIcons.FastForward, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (compactMode) "Pular" else "Pular (Pendente)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            FilledTonalButton(
                                onClick = onNext,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .tvFocusRing()
                                        .testTag("curation_next_button"),
                            ) {
                                Icon(AppIcons.SkipNext, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Próximo", maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (showKeyboardLegend && !isFullscreen && !compactMode) {
                Surface(
                    color = CardElevated.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.Keyboard, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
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
