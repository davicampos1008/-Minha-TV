package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import com.example.ui.icons.AppIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import com.example.domain.LinkSecurityAnalyzer
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.FocusRingColor
import com.example.ui.theme.SecurityDanger
import com.example.ui.theme.SecuritySafe
import com.example.ui.theme.SecurityWarning
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnchecked
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File

fun Modifier.tvFocusRing(
    shape: Shape = RoundedCornerShape(12.dp),
    ringColor: Color = FocusRingColor,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this
        .onFocusChanged { focused = it.isFocused || it.hasFocus }
        .then(
            if (focused) {
                Modifier.border(width = 2.dp, color = ringColor, shape = shape)
            } else {
                Modifier
            }
        )
}

@Composable
fun ChannelLogo(
    logoUrl: String,
    name: String,
    size: Dp = 46.dp,
    modifier: Modifier = Modifier,
) {
    val initials =
        remember(name) {
            name.trim()
                .split(Regex("\\s+"))
                .take(2)
                .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                .joinToString("")
                .ifBlank { "TV" }
        }

    Box(
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(12.dp))
                .background(CardElevated)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.titleSmall,
            color = ElectricCyan,
            fontWeight = FontWeight.Bold,
        )
        if (logoUrl.isNotBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = "Logo de $name",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size).padding(4.dp),
            )
        }
    }
}

@Composable
fun StatusPill(
    status: ChannelStatus,
    latencyMs: Long? = null,
    modifier: Modifier = Modifier,
) {
    val (color, icon, label) =
        when (status) {
            ChannelStatus.ONLINE ->
                Triple(
                    StatusOnline,
                    Icons.Filled.CheckCircle,
                    if (latencyMs != null) "Online • ${latencyMs}ms" else "Online",
                )
            ChannelStatus.OFFLINE -> Triple(StatusOffline, AppIcons.Error, "Offline")
            ChannelStatus.UNVERIFIABLE ->
                Triple(StatusUnverifiable, AppIcons.HelpOutline, "Não verificável")
            ChannelStatus.UNCHECKED -> Triple(StatusUnchecked, AppIcons.HourglassEmpty, "Não testado")
        }

    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun CurationBadge(
    curationStatus: CurationStatus,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val (color, icon, label) =
        when (curationStatus) {
            CurationStatus.ADDED -> Triple(StatusOnline, Icons.Filled.Check, "Adicionado")
            CurationStatus.PENDING -> Triple(StatusUnverifiable, AppIcons.HourglassEmpty, "Pendente")
            CurationStatus.NOT_WORKING -> Triple(StatusOffline, Icons.Filled.Close, "Não funciona")
        }

    Surface(
        modifier =
            modifier.then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            ),
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun SecurityBadge(
    level: SecurityLevel,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val (color, icon, text) =
        when (level) {
            SecurityLevel.SAFE -> Triple(SecuritySafe, AppIcons.Shield, "Seguro")
            SecurityLevel.WARNING -> Triple(SecurityWarning, Icons.Filled.Warning, "Atenção")
            SecurityLevel.DANGEROUS -> Triple(SecurityDanger, AppIcons.Error, "Risco")
        }

    Surface(
        modifier =
            modifier
                .then(
                    if (onClick != null) {
                        Modifier.clickable(onClick = onClick)
                    } else {
                        Modifier
                    }
                ),
        color = color.copy(alpha = 0.15f),
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "Segurança: $text",
                tint = color,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun SecurityInspectionDialog(
    channelName: String,
    url: String,
    summary: String,
    onDismiss: () -> Unit,
) {
    val report = remember(url) { LinkSecurityAnalyzer.analyzeUrl(url) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verificação de Segurança") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = channelName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                SecurityBadge(level = report.level)
                if (summary.isNotBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                report.reasons.forEach { reason ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier =
                                Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(ElectricCyan)
                        )
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
                Text(
                    text = "Nota: O verificador inspeciona protocolo, domínio, redirecionamentos, extensões executáveis (.apk/.exe) e tipo MIME retornado pelo servidor.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        },
    )
}

@Composable
fun AddToPlaylistDialog(
    channel: ChannelEntity,
    playlists: List<CustomPlaylistEntity>,
    playlistCounts: Map<Long, Int>,
    onSelectPlaylist: (Long) -> Unit = {},
    onCreateAndAdd: (String) -> Unit = {},
    onSelectPlaylistWithDivision: ((Long, String?) -> Unit)? = null,
    onCreateAndAddWithDivision: ((String, String?) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    PlaylistPickerDialog(
        channelName = channel.name,
        playlists = playlists,
        playlistCounts = playlistCounts,
        onSelectPlaylist = onSelectPlaylist,
        onCreateAndAdd = onCreateAndAdd,
        onSelectPlaylistWithDivision = onSelectPlaylistWithDivision,
        onCreateAndAddWithDivision = onCreateAndAddWithDivision,
        onDismiss = onDismiss,
    )
}

@Composable
fun PlaylistPickerDialog(
    channelName: String,
    playlists: List<CustomPlaylistEntity>,
    playlistCounts: Map<Long, Int>,
    onSelectPlaylist: (Long) -> Unit = {},
    onCreateAndAdd: (String) -> Unit = {},
    onSelectPlaylistWithDivision: ((Long, String?) -> Unit)? = null,
    onCreateAndAddWithDivision: ((String, String?) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var newListName by remember { mutableStateOf("") }
    var targetDivision by remember { mutableStateOf("") }
    val allKnownDivisions =
        remember(playlists) {
            playlists.flatMap { it.divisionsList() }.distinct()
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(AppIcons.PlaylistAdd, contentDescription = null, tint = ElectricCyan)
                Text("Adicionar à playlist", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = channelName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                OutlinedTextField(
                    value = targetDivision,
                    onValueChange = { targetDivision = it },
                    label = { Text("Divisão / Categoria (group-title)") },
                    placeholder = { Text("Opcional — vazio usa o grupo original") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (allKnownDivisions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = targetDivision.isBlank(),
                            onClick = { targetDivision = "" },
                            label = { Text("Original") },
                        )
                        allKnownDivisions.forEach { div ->
                            FilterChip(
                                selected = targetDivision.equals(div, ignoreCase = true),
                                onClick = { targetDivision = div },
                                label = { Text(div) },
                            )
                        }
                    }
                }

                val chosenDiv = targetDivision.trim().takeIf { it.isNotBlank() }

                if (playlists.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        playlists.forEach { playlist ->
                            val count = playlistCounts[playlist.id] ?: 0
                            val divs = playlist.divisionsList()
                            Surface(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .tvFocusRing()
                                        .clickable {
                                            if (onSelectPlaylistWithDivision != null) {
                                                onSelectPlaylistWithDivision(playlist.id, chosenDiv)
                                            } else {
                                                onSelectPlaylist(playlist.id)
                                            }
                                            onDismiss()
                                        },
                                color = SlateSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                        )
                                        if (divs.isNotEmpty()) {
                                            Text(
                                                text = "Divisões: ${divs.joinToString(", ")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElectricCyan,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "$count itens",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Nenhuma playlist criada ainda. Crie uma abaixo:",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }

                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { newListName = it },
                    label = { Text("Nova playlist") },
                    placeholder = { Text("Ex.: Filmes 4K ou Esportes") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_playlist_inline_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val listName = newListName.ifBlank { "Minha Lista" }
                    val chosenDiv = targetDivision.trim().takeIf { it.isNotBlank() }
                    if (onCreateAndAddWithDivision != null) {
                        onCreateAndAddWithDivision(listName, chosenDiv)
                    } else {
                        onCreateAndAdd(listName)
                    }
                    onDismiss()
                },
                modifier = Modifier.testTag("create_and_add_playlist_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Criar e adicionar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}

object ClipboardHelper {
    fun copyText(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

object ShareHelper {
    fun shareM3uPlaylist(context: Context, playlistName: String, m3uContent: String) {
        val fileUri =
            runCatching {
                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val safeName = playlistName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "playlist" }
                val file = File(exportDir, "$safeName.m3u")
                file.writeText(m3uContent, Charsets.UTF_8)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()

        val sendIntent =
            if (fileUri != null) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "audio/x-mpegurl"
                    putExtra(Intent.EXTRA_STREAM, fileUri)
                    putExtra(Intent.EXTRA_SUBJECT, "Playlist $playlistName")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, m3uContent)
                    putExtra(Intent.EXTRA_SUBJECT, "Playlist $playlistName")
                }
            }
        context.startActivity(Intent.createChooser(sendIntent, "Compartilhar playlist"))
    }
}
