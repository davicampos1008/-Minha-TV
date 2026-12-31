package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import com.example.ui.icons.AppIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.model.CurationStatus
import com.example.data.model.ExportChannel
import com.example.domain.LocalServerStatus
import com.example.domain.M3uParser
import com.example.ui.components.ChannelLogo
import com.example.ui.components.ClipboardHelper
import com.example.ui.components.CurationBadge
import com.example.ui.components.ShareHelper
import com.example.ui.components.StatusPill
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun PlaylistsScreen(
    playlists: List<CustomPlaylistEntity>,
    playlistCounts: Map<Long, Int>,
    selectedPlaylistId: Long?,
    entries: List<PlaylistEntryWithChannel>,
    localServerStatus: LocalServerStatus,
    onSelectPlaylist: (Long) -> Unit,
    onCreatePlaylist: (String, List<String>) -> Unit,
    onCreateFromFavorites: (String) -> Unit,
    onCreateCleanPlaylist: (String, Double) -> Unit,
    onSetPlaylistEpgUrl: (Long, String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onAddDivision: (Long, String) -> Unit,
    onRemoveDivision: (Long, String) -> Unit,
    onMoveEntryToDivision: (Long, Long, String) -> Unit,
    onGroupByDivision: (Long) -> Unit,
    onAutoCategorizePlaylist: (Long) -> Unit = {},
    onPlayEntry: (PlaylistEntryWithChannel) -> Unit,
    onEditEntry: (playlistId: Long, entryId: Long, name: String, group: String, logoUrl: String) -> Unit,
    onRemoveEntry: (playlistId: Long, entryId: Long) -> Unit,
    onReorderEntries: (playlistId: Long, orderedEntryIds: List<Long>) -> Unit,
    onRemoveDuplicates: (Long) -> Unit,
    onExportM3uToUri: (Long, Uri) -> Unit,
    onLinkAutoSyncUri: (Long, Uri) -> Unit,
    onUnlinkAutoSyncUri: (Long) -> Unit,
    onGetPlaylistM3uText: suspend (Long) -> String,
    onExportBackupJson: (Uri) -> Unit,
    onRestoreBackupJson: (Uri) -> Unit,
    onToggleLocalServer: (Boolean) -> Unit,
    onToggleLanServer: (Boolean) -> Unit,
    onSetChannelCuration: (Long, CurationStatus) -> Unit = { _, _ -> },
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showCreateFromFavDialog by remember { mutableStateOf(false) }
    var showCreateCleanDialog by remember { mutableStateOf(false) }
    var showEpgDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showNewDivisionDialog by remember { mutableStateOf(false) }
    var entryToEdit by remember { mutableStateOf<PlaylistEntryWithChannel?>(null) }
    var entryToMoveDivision by remember { mutableStateOf<PlaylistEntryWithChannel?>(null) }
    var selectedCategory by remember(selectedPlaylistId) { mutableStateOf<String?>(null) }
    var selectedEntryFilter by remember(selectedPlaylistId) { mutableStateOf<CurationStatus?>(null) }

    val selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId } ?: playlists.firstOrNull()

    val categories =
        remember(entries, selectedPlaylist?.divisionsRaw) {
            val defined = selectedPlaylist?.divisionsList().orEmpty()
            val fromEntries = entries.map { it.customGroup.trim().ifBlank { "Sem grupo" } }
            (defined + fromEntries).distinctBy { it.trim().lowercase() }
        }
    val categoryCounts =
        remember(entries) {
            entries.groupingBy { it.customGroup.trim().ifBlank { "Sem grupo" }.lowercase() }.eachCount()
        }
    val filteredEntries =
        remember(entries, selectedCategory, selectedEntryFilter) {
            entries.filter { e ->
                val matchesCat =
                    selectedCategory == null ||
                        e.customGroup.trim().ifBlank { "Sem grupo" }.equals(selectedCategory!!.trim(), ignoreCase = true)
                val matchesCuration = selectedEntryFilter == null || e.curationStatus == selectedEntryFilter
                matchesCat && matchesCuration
            }
        }

    // Local mutable reorder list synced with DB
    val reorderableEntries = remember { mutableStateListOf<PlaylistEntryWithChannel>() }
    LaunchedEffect(filteredEntries) {
        reorderableEntries.clear()
        reorderableEntries.addAll(filteredEntries)
    }

    val exportM3uLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
        ) { uri ->
            val pid = selectedPlaylist?.id
            if (uri != null && pid != null) {
                onExportM3uToUri(pid, uri)
            }
        }

    val autoSyncFileLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
        ) { uri ->
            val pid = selectedPlaylist?.id
            if (uri != null && pid != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                onLinkAutoSyncUri(pid, uri)
            }
        }

    val backupJsonLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            if (uri != null) onExportBackupJson(uri)
        }

    val restoreJsonLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) onRestoreBackupJson(uri)
        }

    if (showCreateDialog) {
        CreatePlaylistWithDivisionsDialog(
            onConfirm = { name, divisions ->
                onCreatePlaylist(name, divisions)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    if (showCreateFromFavDialog) {
        SimpleNameDialog(
            title = "Criar lista com meus favoritos",
            initialValue = "Meus Favoritos",
            placeholder = "Nome da lista",
            confirmText = "Montar lista",
            emptyFallback = "Meus Favoritos",
            onConfirm = {
                onCreateFromFavorites(it)
                showCreateFromFavDialog = false
            },
            onDismiss = { showCreateFromFavDialog = false },
        )
    }

    if (showRenameDialog && selectedPlaylist != null) {
        SimpleNameDialog(
            title = "Renomear playlist",
            initialValue = selectedPlaylist.name,
            placeholder = "Novo nome",
            confirmText = "Salvar",
            emptyFallback = null,
            onConfirm = {
                onRenamePlaylist(selectedPlaylist.id, it)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (showNewDivisionDialog && selectedPlaylist != null) {
        SimpleNameDialog(
            title = "Nova divisão na playlist",
            initialValue = "",
            placeholder = "Ex.: Filmes 4K, Esportes, Infantil",
            confirmText = "Criar divisão",
            emptyFallback = null,
            onConfirm = { divName ->
                onAddDivision(selectedPlaylist.id, divName)
                showNewDivisionDialog = false
            },
            onDismiss = { showNewDivisionDialog = false },
        )
    }

    if (showCreateCleanDialog) {
        CreateCleanPlaylistDialog(
            onConfirm = { name, minScore ->
                onCreateCleanPlaylist(name, minScore)
                showCreateCleanDialog = false
            },
            onDismiss = { showCreateCleanDialog = false },
        )
    }

    if (showEpgDialog && selectedPlaylist != null) {
        SimpleNameDialog(
            title = "Guia EPG (url-tvg)",
            initialValue = selectedPlaylist.epgUrl,
            placeholder = "https://exemplo.com/epg.xml (vazio para remover)",
            confirmText = "Salvar EPG",
            emptyFallback = "",
            allowBlankConfirm = true,
            onConfirm = { epg ->
                onSetPlaylistEpgUrl(selectedPlaylist.id, epg)
                showEpgDialog = false
            },
            onDismiss = { showEpgDialog = false },
        )
    }

    entryToEdit?.let { entry ->
        EditEntryDialog(
            entry = entry,
            availableDivisions = categories,
            onConfirm = { name, group, logo ->
                onEditEntry(entry.playlistId, entry.entryId, name, group, logo)
                entryToEdit = null
            },
            onDismiss = { entryToEdit = null },
        )
    }

    entryToMoveDivision?.let { entry ->
        MoveDivisionDialog(
            entry = entry,
            divisions = categories,
            onSelectDivision = { div ->
                onMoveEntryToDivision(entry.playlistId, entry.entryId, div)
                entryToMoveDivision = null
            },
            onDismiss = { entryToMoveDivision = null },
        )
    }

    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("playlists_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Minhas Playlists",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.tvFocusRing().testTag("new_playlist_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Nova lista")
                    }

                    FilledTonalButton(
                        onClick = { showCreateCleanDialog = true },
                        modifier = Modifier.tvFocusRing().testTag("build_clean_playlist_button"),
                    ) {
                        Icon(AppIcons.Speed, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Montar melhores")
                    }

                    FilledTonalButton(
                        onClick = { showCreateFromFavDialog = true },
                        modifier = Modifier.tvFocusRing().testTag("build_from_favorites_button"),
                    ) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, tint = StatusOffline, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Montar com favoritos")
                    }

                    OutlinedButton(
                        onClick = { backupJsonLauncher.launch("minha_tv_backup.json") },
                        modifier = Modifier.tvFocusRing().testTag("backup_json_button"),
                    ) {
                        Icon(AppIcons.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Backup JSON")
                    }

                    OutlinedButton(
                        onClick = { restoreJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.tvFocusRing().testTag("restore_json_button"),
                    ) {
                        Icon(AppIcons.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restaurar JSON")
                    }
                }
            }
        }

        if (playlists.isEmpty()) {
            item {
                Surface(
                    color = SlateSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Você ainda não criou nenhuma playlist",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Toque em \"Nova lista\", use \"Montar com favoritos\" ou clique em \"Funciona, adicionar\" durante a reprodução de qualquer canal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }
        } else {
            // Playlist Selector Chips
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    playlists.forEach { pl ->
                        val count = playlistCounts[pl.id] ?: 0
                        FilterChip(
                            selected = pl.id == selectedPlaylist?.id,
                            onClick = {
                                selectedCategory = null
                                onSelectPlaylist(pl.id)
                            },
                            label = { Text("${pl.name} ($count)") },
                            modifier = Modifier.tvFocusRing(),
                        )
                    }
                }
            }

            if (selectedPlaylist != null) {
                // Playlist Management & Export Actions
                item {
                    Surface(
                        color = SlateSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedPlaylist.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = "${entries.size} canais salvos • Sempre disponível para acessar e editar",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = { showRenameDialog = true },
                                        modifier = Modifier.tvFocusRing().testTag("rename_playlist_button"),
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Renomear lista", tint = ElectricCyan)
                                    }
                                    IconButton(
                                        onClick = { onDeletePlaylist(selectedPlaylist.id) },
                                        modifier = Modifier.tvFocusRing().testTag("delete_playlist_button"),
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Excluir lista", tint = StatusOffline)
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        val safeFile =
                                            selectedPlaylist.name
                                                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                                .ifBlank { "minha_lista" }
                                        exportM3uLauncher.launch("$safeFile.m3u")
                                    },
                                    enabled = entries.isNotEmpty(),
                                    modifier = Modifier.tvFocusRing().testTag("export_m3u_button"),
                                ) {
                                    Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Exportar .m3u")
                                }

                                FilledTonalButton(
                                    onClick = {
                                        scope.launch {
                                            val text = onGetPlaylistM3uText(selectedPlaylist.id)
                                            ShareHelper.shareM3uPlaylist(context, selectedPlaylist.name, text)
                                        }
                                    },
                                    enabled = entries.isNotEmpty(),
                                    modifier = Modifier.tvFocusRing().testTag("share_m3u_button"),
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Compartilhar")
                                }

                                OutlinedButton(
                                    onClick = { onRemoveDuplicates(selectedPlaylist.id) },
                                    enabled = entries.size > 1,
                                    modifier = Modifier.tvFocusRing().testTag("remove_duplicates_button"),
                                ) {
                                    Icon(AppIcons.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Remover duplicados")
                                }

                                OutlinedButton(
                                    onClick = { showEpgDialog = true },
                                    modifier = Modifier.tvFocusRing().testTag("epg_url_button"),
                                ) {
                                    Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (selectedPlaylist.epgUrl.isBlank()) "EPG (url-tvg)" else "EPG ativo")
                                }
                            }
                        }
                    }
                }

                // Live Auto-Update Card for External Players
                item {
                    val liveUrl = localServerStatus.playlistUrl(selectedPlaylist.id)
                    Surface(
                        color = CardElevated,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                                    Icon(AppIcons.Sync, contentDescription = null, tint = StatusOnline)
                                    Column {
                                        Text(
                                            text = "Atualização automática onde você usar",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                        )
                                        Text(
                                            text = "Use este link ao vivo em outro player (VLC, Kodi, Smart TV) para receber mudanças na hora.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary,
                                        )
                                    }
                                }
                                Switch(
                                    checked = localServerStatus.isRunning,
                                    onCheckedChange = onToggleLocalServer,
                                )
                            }

                            if (localServerStatus.isRunning) {
                                Surface(
                                    color = SlateSurfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = liveUrl,
                                            style = MonoTextStyle,
                                            color = ElectricCyan,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = {
                                                ClipboardHelper.copyText(context, "Link ao vivo", liveUrl)
                                                onToast("Link ao vivo copiado!")
                                            },
                                            modifier = Modifier.tvFocusRing(),
                                        ) {
                                            Icon(AppIcons.ContentCopy, contentDescription = "Copiar link ao vivo", tint = ElectricCyan)
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Compartilhar na rede Wi-Fi local (Smart TV / PC)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Switch(
                                        checked = localServerStatus.allowLan,
                                        onCheckedChange = onToggleLanServer,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Arquivo .m3u sincronizado no aparelho",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text =
                                            if (selectedPlaylist.autoSyncUri != null) {
                                                "Ativo — regravado automaticamente a cada alteração"
                                            } else {
                                                "Opcional — salva alterações direto num arquivo .m3u"
                                            },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                if (selectedPlaylist.autoSyncUri != null) {
                                    TextButton(onClick = { onUnlinkAutoSyncUri(selectedPlaylist.id) }) {
                                        Text("Desvincular")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            val safe =
                                                selectedPlaylist.name
                                                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                                    .ifBlank { "minha_lista" }
                                            autoSyncFileLauncher.launch("${safe}_sync.m3u")
                                        },
                                        modifier = Modifier.tvFocusRing(),
                                    ) {
                                        Text("Vincular .m3u")
                                    }
                                }
                            }
                        }
                    }
                }

                // Divisions / Categories inside playlist (mapped to #EXTINF group-title)
                item {
                    Surface(
                        color = SlateSurface,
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
                                        text = "Divisões da playlist (group-title)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = "Cada divisão separa seus canais/VODs em pastas ao exportar .m3u.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { showNewDivisionDialog = true },
                                    modifier = Modifier.tvFocusRing().testTag("new_division_button"),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Divisão")
                                }
                            }

                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                FilterChip(
                                    selected = selectedCategory == null,
                                    onClick = { selectedCategory = null },
                                    label = { Text("Todas (${entries.size})") },
                                    modifier = Modifier.testTag("playlist_division_chip_all"),
                                )
                                categories.forEach { cat ->
                                    val count = categoryCounts[cat.trim().lowercase()] ?: 0
                                    val isSelected = selectedCategory.equals(cat, ignoreCase = true)
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedCategory = if (isSelected) null else cat },
                                        label = { Text("$cat ($count)") },
                                        modifier = Modifier.testTag("playlist_division_chip_$cat"),
                                    )
                                }
                            }

                            if (entries.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            selectedCategory = null
                                            onAutoCategorizePlaylist(selectedPlaylist.id)
                                        },
                                        modifier = Modifier.tvFocusRing().testTag("auto_categorize_playlist_button"),
                                    ) {
                                        Icon(
                                            AppIcons.CleaningServices,
                                            contentDescription = null,
                                            tint = ElectricCyan,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Auto-organizar pastas")
                                    }
                                    if (entries.size > 1 && categories.size > 1) {
                                        OutlinedButton(
                                            onClick = { onGroupByDivision(selectedPlaylist.id) },
                                            modifier = Modifier.tvFocusRing().testTag("group_by_division_button"),
                                        ) {
                                            Text("Organizar ordem por divisões")
                                        }
                                    }
                                }
                            }

                            if (entries.isNotEmpty()) {
                                val addedCount = entries.count { it.curationStatus == CurationStatus.ADDED }
                                val pendingCount = entries.count { it.curationStatus == CurationStatus.PENDING }
                                val notWorkingCount = entries.count { it.curationStatus == CurationStatus.NOT_WORKING }
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilterChip(
                                        selected = selectedEntryFilter == null,
                                        onClick = { selectedEntryFilter = null },
                                        label = { Text("Todos (${entries.size})") },
                                    )
                                    FilterChip(
                                        selected = selectedEntryFilter == CurationStatus.ADDED,
                                        onClick = { selectedEntryFilter = CurationStatus.ADDED },
                                        label = { Text("Adicionados ($addedCount)") },
                                    )
                                    if (pendingCount > 0) {
                                        FilterChip(
                                            selected = selectedEntryFilter == CurationStatus.PENDING,
                                            onClick = { selectedEntryFilter = CurationStatus.PENDING },
                                            label = { Text("Pendentes ($pendingCount)") },
                                        )
                                    }
                                    FilterChip(
                                        selected = selectedEntryFilter == CurationStatus.NOT_WORKING,
                                        onClick = { selectedEntryFilter = CurationStatus.NOT_WORKING },
                                        label = { Text("Não funciona ($notWorkingCount)") },
                                    )
                                }
                            }
                        }
                    }
                }

                if (selectedCategory != null && reorderableEntries.isEmpty()) {
                    item {
                        Surface(
                            color = SlateSurfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Divisão \"$selectedCategory\" vazia",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Ao adicionar canais ou VODs escolha esta divisão, ou mova itens existentes pelo menu (⋮).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { selectedCategory = null }) {
                                        Text("Ver todos")
                                    }
                                    TextButton(
                                        onClick = {
                                            val toRemove = selectedCategory
                                            selectedCategory = null
                                            if (toRemove != null) onRemoveDivision(selectedPlaylist.id, toRemove)
                                        }
                                    ) {
                                        Text("Excluir divisão", color = StatusOffline)
                                    }
                                }
                            }
                        }
                    }
                }

                // Playlist Items (with drag-and-drop reorder when unfiltered)
                val canReorder = selectedCategory == null && selectedEntryFilter == null && reorderableEntries.size > 1
                itemsIndexed(
                    items = reorderableEntries,
                    key = { _, item -> item.entryId },
                ) { index, entry ->
                    val isDragging = draggedIndex == index
                    PlaylistEntryRow(
                        entry = entry,
                        canReorder = canReorder,
                        isFirst = index == 0,
                        isLast = index == reorderableEntries.lastIndex,
                        modifier =
                            Modifier
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer {
                                    translationY = if (isDragging) dragOffsetY else 0f
                                    scaleX = if (isDragging) 1.02f else 1f
                                    scaleY = if (isDragging) 1.02f else 1f
                                },
                        dragModifier =
                            if (canReorder) {
                                Modifier.pointerInput(reorderableEntries.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggedIndex = index
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            val rowHeightPx = 190f
                                            val current = draggedIndex ?: return@detectDragGesturesAfterLongPress
                                            if (dragOffsetY > rowHeightPx && current < reorderableEntries.lastIndex) {
                                                val moved = reorderableEntries.removeAt(current)
                                                reorderableEntries.add(current + 1, moved)
                                                draggedIndex = current + 1
                                                dragOffsetY -= rowHeightPx
                                            } else if (dragOffsetY < -rowHeightPx && current > 0) {
                                                val moved = reorderableEntries.removeAt(current)
                                                reorderableEntries.add(current - 1, moved)
                                                draggedIndex = current - 1
                                                dragOffsetY += rowHeightPx
                                            }
                                        },
                                        onDragEnd = {
                                            draggedIndex = null
                                            dragOffsetY = 0f
                                            onReorderEntries(
                                                selectedPlaylist.id,
                                                reorderableEntries.map { it.entryId },
                                            )
                                        },
                                        onDragCancel = {
                                            draggedIndex = null
                                            dragOffsetY = 0f
                                        },
                                    )
                                }
                            } else {
                                Modifier
                            },
                        onPlay = { onPlayEntry(entry) },
                        onMoveUp = {
                            if (index > 0) {
                                val moved = reorderableEntries.removeAt(index)
                                reorderableEntries.add(index - 1, moved)
                                onReorderEntries(selectedPlaylist.id, reorderableEntries.map { it.entryId })
                            }
                        },
                        onMoveDown = {
                            if (index < reorderableEntries.lastIndex) {
                                val moved = reorderableEntries.removeAt(index)
                                reorderableEntries.add(index + 1, moved)
                                onReorderEntries(selectedPlaylist.id, reorderableEntries.map { it.entryId })
                            }
                        },
                        onEdit = { entryToEdit = entry },
                        onMoveDivision = { entryToMoveDivision = entry },
                        onCopyUrl = {
                            ClipboardHelper.copyText(context, "Link", entry.url)
                            onToast("Link copiado")
                        },
                        onCopyExtinf = {
                            val block =
                                M3uParser.formatExtinfBlock(
                                    ExportChannel(
                                        name = entry.customName,
                                        url = entry.url,
                                        logoUrl = entry.customLogoUrl,
                                        groupTitle = entry.customGroup,
                                        tvgId = entry.tvgId,
                                        userAgent = entry.userAgent,
                                        referrer = entry.referrer,
                                    )
                                )
                            ClipboardHelper.copyText(context, "#EXTINF", block)
                            onToast("Bloco #EXTINF copiado")
                        },
                        onSetCuration = { curation -> onSetChannelCuration(entry.channelId, curation) },
                        onRemove = { onRemoveEntry(selectedPlaylist.id, entry.entryId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistEntryRow(
    entry: PlaylistEntryWithChannel,
    canReorder: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onMoveDivision: () -> Unit,
    onCopyUrl: () -> Unit,
    onCopyExtinf: () -> Unit,
    onSetCuration: (CurationStatus) -> Unit,
    onRemove: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = SlateSurface,
        shape = RoundedCornerShape(14.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .tvFocusRing(RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onPlay),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (canReorder) {
                Box(
                    modifier = Modifier.size(48.dp).then(dragModifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.DragHandle,
                        contentDescription = "Segure e arraste para reordenar",
                        tint = TextSecondary,
                    )
                }
            }

            ChannelLogo(logoUrl = entry.customLogoUrl, name = entry.customName, size = 44.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.customName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.customGroup,
                    style = MaterialTheme.typography.bodySmall,
                    color = ElectricCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    CurationBadge(curationStatus = entry.curationStatus)
                    StatusPill(status = entry.status, latencyMs = entry.latencyMs)
                    val resBadge = remember(entry.resolution) {
                        com.example.domain.M3uDoctorAnalyzer.formatResolutionBadge(entry.resolution)
                    }
                    if (resBadge.isNotBlank()) {
                        Text(
                            text = resBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                        )
                    }
                    if (entry.score > 0.0) {
                        Text(
                            text = "• ${entry.score.toInt()} pts",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusOnline,
                        )
                    }
                }
            }

            IconButton(onClick = onEdit, modifier = Modifier.tvFocusRing()) {
                Icon(Icons.Filled.Edit, contentDescription = "Editar canal", tint = ElectricCyan)
            }

            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.tvFocusRing()) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Opções do canal", tint = TextSecondary)
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Reproduzir") },
                        leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onPlay()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Marcar como Não funciona") },
                        leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null, tint = StatusOffline) },
                        onClick = {
                            menuExpanded = false
                            onSetCuration(CurationStatus.NOT_WORKING)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Marcar como Adicionado") },
                        leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null, tint = StatusOnline) },
                        onClick = {
                            menuExpanded = false
                            onSetCuration(CurationStatus.ADDED)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Mover para divisão") },
                        leadingIcon = { Icon(AppIcons.FolderOpen, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onMoveDivision()
                        },
                    )
                    if (canReorder && !isFirst) {
                        DropdownMenuItem(
                            text = { Text("Mover para cima") },
                            leadingIcon = { Icon(AppIcons.ArrowUpward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveUp()
                            },
                        )
                    }
                    if (canReorder && !isLast) {
                        DropdownMenuItem(
                            text = { Text("Mover para baixo") },
                            leadingIcon = { Icon(AppIcons.ArrowDownward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveDown()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Copiar link") },
                        leadingIcon = { Icon(AppIcons.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onCopyUrl()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Copiar #EXTINF") },
                        leadingIcon = { Icon(AppIcons.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onCopyExtinf()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Remover da playlist") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = StatusOffline) },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CreatePlaylistWithDivisionsDialog(
    onConfirm: (name: String, divisions: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var customDivisionsText by remember { mutableStateOf("") }
    val presets = remember { listOf("TV Ao Vivo", "Esportes", "Filmes", "Séries", "Infantil", "Notícias") }
    var selectedPresets by remember { mutableStateOf<Set<String>>(emptySet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova playlist") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome da playlist") },
                    placeholder = { Text("Ex.: Minha TV Completa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("playlist_name_dialog_input"),
                )
                Text(
                    text = "Divisões iniciais (opcionais — viram pastas no player):",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    presets.forEach { preset ->
                        val checked = preset in selectedPresets
                        FilterChip(
                            selected = checked,
                            onClick = {
                                selectedPresets = if (checked) selectedPresets - preset else selectedPresets + preset
                            },
                            label = { Text(preset) },
                            modifier = Modifier.testTag("division_preset_$preset"),
                        )
                    }
                }
                OutlinedTextField(
                    value = customDivisionsText,
                    onValueChange = { customDivisionsText = it },
                    label = { Text("Outras divisões (separadas por vírgula)") },
                    placeholder = { Text("Ex.: Animes, Documentários, 4K") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("playlist_custom_divisions_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val extras =
                        customDivisionsText
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                    val allDivs = (selectedPresets.toList() + extras).distinct()
                    onConfirm(name.trim().ifBlank { "Minha Playlist" }, allDivs)
                },
                modifier = Modifier.testTag("playlist_name_dialog_confirm"),
            ) {
                Text("Criar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun CreateCleanPlaylistDialog(
    onConfirm: (name: String, minScore: Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("Lista Limpa Online") }
    var minScore by remember { mutableStateOf(0.0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Montar lista limpa (Melhores)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Seleciona automaticamente os canais Online validados, remove duplicados (ex.: HD vs FHD) mantendo o melhor score e agrupa por divisão.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome da lista") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("clean_playlist_name_input"),
                )
                Text(
                    text = "Qualidade mínima:",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0.0 to "Todos Online", 65.0 to "Score ≥ 65", 80.0 to "Score ≥ 80 (HD+)").forEach { (value, label) ->
                        FilterChip(
                            selected = minScore == value,
                            onClick = { minScore = value },
                            label = { Text(label) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim().ifBlank { "Lista Limpa Online" }, minScore) },
                modifier = Modifier.testTag("clean_playlist_confirm_button"),
            ) {
                Text("Montar lista")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun SimpleNameDialog(
    title: String,
    initialValue: String,
    placeholder: String,
    confirmText: String,
    emptyFallback: String? = null,
    allowBlankConfirm: Boolean = false,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }
    val trimmed = text.trim()
    val canConfirm = allowBlankConfirm || trimmed.isNotEmpty() || emptyFallback != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(placeholder) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("playlist_name_dialog_input"),
            )
        },
        confirmButton = {
            Button(
                enabled = canConfirm,
                onClick = {
                    val finalVal = trimmed.ifBlank { emptyFallback.orEmpty() }
                    if (allowBlankConfirm || finalVal.isNotBlank()) onConfirm(finalVal)
                },
                modifier = Modifier.testTag("playlist_name_dialog_confirm"),
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun MoveDivisionDialog(
    entry: PlaylistEntryWithChannel,
    divisions: List<String>,
    onSelectDivision: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var customDiv by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover para divisão") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = entry.customName,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (divisions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        divisions.forEach { div ->
                            FilterChip(
                                selected = entry.customGroup.equals(div, ignoreCase = true),
                                onClick = { onSelectDivision(div) },
                                label = { Text(div) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = customDiv,
                    onValueChange = { customDiv = it },
                    label = { Text("Ou criar nova divisão") },
                    placeholder = { Text("Ex.: Filmes 4K") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = customDiv.trim().ifBlank { entry.customGroup }
                    onSelectDivision(chosen)
                },
            ) {
                Text("Mover")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
private fun EditEntryDialog(
    entry: PlaylistEntryWithChannel,
    availableDivisions: List<String>,
    onConfirm: (name: String, group: String, logoUrl: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(entry.customName) }
    var group by remember { mutableStateOf(entry.customGroup) }
    var logo by remember { mutableStateOf(entry.customLogoUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar canal na lista") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome do canal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("Divisão / Grupo (group-title)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (availableDivisions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        availableDivisions.forEach { div ->
                            FilterChip(
                                selected = group.equals(div, ignoreCase = true),
                                onClick = { group = div },
                                label = { Text(div) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = logo,
                    onValueChange = { logo = it },
                    label = { Text("URL do logo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(name, group, logo) }) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
