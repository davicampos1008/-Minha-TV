package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.curation.OpenSubtitleCandidate
import com.example.domain.WatchServerOption
import com.example.player.EmbeddedAudioTrack
import com.example.player.EmbeddedSubtitleTrack
import com.example.player.PlayerUiState
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextPrimary

@Composable
fun SubtitleManagerDialog(
    initialQuery: String,
    imdbId: String?,
    playerUiState: PlayerUiState,
    openSubtitleResults: List<OpenSubtitleCandidate>,
    isSearchingSubtitles: Boolean,
    onSelectEmbeddedSubtitle: (EmbeddedSubtitleTrack?) -> Unit,
    onSelectEmbeddedAudio: (EmbeddedAudioTrack?) -> Unit,
    onAttachLocalSubtitle: (Uri, String) -> Unit,
    onAttachSubtitleUrl: (String, String) -> Unit,
    onSearchOnlineSubtitles: (query: String, imdbId: String?, languagesCsv: String) -> Unit,
    onApplyOnlineSubtitle: (OpenSubtitleCandidate) -> Unit,
    onClearSubtitle: () -> Unit,
    onDismiss: () -> Unit,
    accentColor: Color = ElectricCyan,
    alternateLanguageServers: List<WatchServerOption> = emptyList(),
    activeStreamUrl: String = "",
    onSelectLanguageServer: (WatchServerOption) -> Unit = {},
) {
    var subtitleQuery by remember(initialQuery) { mutableStateOf(initialQuery) }
    var directSubtitleUrl by remember { mutableStateOf("") }
    var selectedLangsCsv by remember { mutableStateOf("pt-br,pt") }

    val localSubtitlePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                onAttachLocalSubtitle(uri, uri.lastPathSegment ?: "Legenda local")
                onDismiss()
            }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CinemaSurface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(AppIcons.Subtitles, contentDescription = null, tint = accentColor)
                Text(
                    text = "Legendas & Idioma do Vídeo",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .testTag("subtitle_manager_dialog_body"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Active subtitle pill + disable action
                if (playerUiState.activeSubtitleLabel != null) {
                    Surface(
                        color = StatusOnline.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StatusOnline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Ativa: ${playerUiState.activeSubtitleLabel}",
                                color = StatusOnline,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    onClearSubtitle()
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("subtitle_disable_button"),
                            ) {
                                Text("Desativar", color = StatusOffline, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // 1. Embedded Subtitles from Stream (HLS / MPEG-TS / MKV)
                if (playerUiState.embeddedSubtitles.isNotEmpty()) {
                    Text(
                        text = "LEGENDAS EMBUTIDAS NO CANAL / VÍDEO",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                    )
                    playerUiState.embeddedSubtitles.forEach { track ->
                        Surface(
                            color = if (track.isSelected) accentColor.copy(alpha = 0.18f) else CinemaCard,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (track.isSelected) accentColor else CinemaBorder),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectEmbeddedSubtitle(track)
                                        onDismiss()
                                    }
                                    .testTag("embedded_subtitle_${track.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = track.label,
                                    color = if (track.isSelected) Color.White else TextPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (track.isSelected) FontWeight.Bold else FontWeight.Medium,
                                )
                                if (track.isSelected) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = CinemaBorder)
                }

                // 2. Audio Language Tracks (embedded tracks OR alternate language VOD servers)
                if (playerUiState.embeddedAudioTracks.isNotEmpty() || alternateLanguageServers.size > 1) {
                    Text(
                        text = "IDIOMA / FAIXA DE ÁUDIO",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                    )
                    if (playerUiState.embeddedAudioTracks.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            playerUiState.embeddedAudioTracks.forEach { aud ->
                                FilterChip(
                                    selected = aud.isSelected,
                                    onClick = {
                                        onSelectEmbeddedAudio(aud)
                                        onDismiss()
                                    },
                                    label = { Text(aud.label) },
                                )
                            }
                        }
                    }
                    if (alternateLanguageServers.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            alternateLanguageServers.forEach { srv ->
                                val isCurrent = srv.streamUrl == activeStreamUrl
                                val chipLabel =
                                    if (srv.languageLabel.isNotBlank()) "${srv.label} • ${srv.languageLabel}"
                                    else srv.label
                                FilterChip(
                                    selected = isCurrent,
                                    onClick = {
                                        onSelectLanguageServer(srv)
                                        onDismiss()
                                    },
                                    label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = CinemaBorder)
                }

                // 3. Free Online Subtitle Search (OpenSubtitles v3 — NO API KEY NEEDED!)
                Text(
                    text = "BUSCAR LEGENDA ONLINE (GRÁTIS)",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        "pt-br,pt" to "Português (BR/PT)",
                        "pt-br,pt,en" to "PT + Inglês",
                        "en" to "Inglês",
                        "es" to "Espanhol",
                        "all" to "Todos",
                    ).forEach { (csv, label) ->
                        FilterChip(
                            selected = selectedLangsCsv == csv,
                            onClick = { selectedLangsCsv = csv },
                            label = { Text(label) },
                            modifier = Modifier.testTag("subtitle_lang_chip_${csv.replace(',', '_')}"),
                        )
                    }
                }
                OutlinedTextField(
                    value = subtitleQuery,
                    onValueChange = { subtitleQuery = it },
                    label = { Text("Nome do filme, série ou anime") },
                    placeholder = { Text("Ex.: Interestelar, Naruto, Matrix") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("subtitle_search_input"),
                )
                Button(
                    onClick = { onSearchOnlineSubtitles(subtitleQuery, imdbId, selectedLangsCsv) },
                    enabled = !isSearchingSubtitles && (subtitleQuery.isNotBlank() || !imdbId.isNullOrBlank()),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = if (accentColor == NetflixRed) Color.White else Color.Black,
                        ),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("subtitle_search_opensub_button"),
                ) {
                    Text(
                        text = if (isSearchingSubtitles) "Buscando legendas..." else "Buscar legendas (OpenSubtitles Grátis)",
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (openSubtitleResults.isNotEmpty()) {
                    openSubtitleResults.take(12).forEach { candidate ->
                        Surface(
                            color = CinemaCard,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CinemaBorder),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onApplyOnlineSubtitle(candidate)
                                        onDismiss()
                                    },
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = candidate.fileName,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${candidate.language.uppercase()} • ${candidate.sourceProvider}",
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = CinemaBorder)

                // 4. Local file (.srt / .vtt / .ass) or Direct URL
                Text(
                    text = "ARQUIVO LOCAL OU LINK DIRETO (.SRT / .VTT / .ASS)",
                    style = MaterialTheme.typography.labelSmall,
                    color = SilverMuted,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                )
                OutlinedButton(
                    onClick = { localSubtitlePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("subtitle_pick_local_button"),
                ) {
                    Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Carregar arquivo local (.srt / .vtt / .ass)")
                }
                OutlinedTextField(
                    value = directSubtitleUrl,
                    onValueChange = { directSubtitleUrl = it },
                    label = { Text("Ou cole um link direto da legenda") },
                    placeholder = { Text("https://.../legenda.srt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("subtitle_url_input"),
                )
                if (directSubtitleUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            onAttachSubtitleUrl(directSubtitleUrl.trim(), "Legenda URL")
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("subtitle_apply_url_button"),
                    ) {
                        Text("Aplicar legenda por link")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar", color = SilverMuted)
            }
        },
    )
}
