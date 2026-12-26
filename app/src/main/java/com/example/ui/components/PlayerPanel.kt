package com.example.ui.components

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.example.ui.icons.AppIcons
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
import com.example.domain.M3uParser
import com.example.player.MinhaTvPlayerEngine
import com.example.player.PlayerUiState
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
) {
    val context = LocalContext.current
    var showSecurityModal by remember { mutableStateOf(false) }
    var showPlaylistDropdown by remember { mutableStateOf(false) }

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
                                    .background(ObsidianBg.copy(alpha = 0.90f))
                                    .padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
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
