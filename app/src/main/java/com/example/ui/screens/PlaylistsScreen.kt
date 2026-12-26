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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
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
import com.example.data.model.ExportChannel
import com.example.domain.LocalServerStatus
import com.example.domain.M3uParser
import com.example.ui.components.ChannelLogo
import com.example.ui.components.ClipboardHelper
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
    onCreatePlaylist: (String) -> Unit,
    onCreateFromFavorites: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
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
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showCreateFromFavDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var entryToEdit by remember { mutableStateOf<PlaylistEntryWithChannel?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    val selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }

    val categories =
        remember(entries) {
            entries.map { it.customGroup.ifBlank { "Sem grupo" } }.distinct().sorted()
        }
    val filteredEntries =
        remember(entries, selectedCategory) {
            if (selectedCategory == null) entries
            else entries.filter { it.customGroup.ifBlank { "Sem grupo" } == selectedCategory }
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
        SimpleNameDialog(
            title = "Nova playlist",
            initialValue = "",
            placeholder = "Ex.: Filmes e Séries",
            confirmText = "Criar",
            onConfirm = {
                onCreatePlaylist(it)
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
            onConfirm = {
                onRenamePlaylist(selectedPlaylist.id, it)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    entryToEdit?.let { entry ->
        EditEntryDialog(
            entry = entry,
            onConfirm = { name, group, logo ->
                onEditEntry(entry.playlistId, entry.entryId, name, group, logo)
                entryToEdit = null
            },
            onDismiss = { entryToEdit = null },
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
                        Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Backup JSON")
                    }

                    OutlinedButton(
                        onClick = { restoreJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.tvFocusRing().testTag("restore_json_button"),
                    ) {
                        Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                        text = "${entries.size} canais organizados • Arraste pelo ícone ≡ para reordenar",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = { showRenameDialog = true },
                                        modifier = Modifier.tvFocusRing(),
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Renomear lista", tint = ElectricCyan)
                                    }
                                    IconButton(
                                        onClick = { onDeletePlaylist(selectedPlaylist.id) },
                                        modifier = Modifier.tvFocusRing(),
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
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                    Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Remover duplicados")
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
                                    Icon(Icons.Filled.Sync, contentDescription = null, tint = StatusOnline)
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
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar link ao vivo", tint = ElectricCyan)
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

                // Category filter inside playlist
                if (categories.size > 1) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                label = { Text("Todas categorias (${entries.size})") },
                            )
                            categories.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat) },
                                )
                            }
                        }
                    }
                }

                // Playlist Items (with drag-and-drop reorder when unfiltered)
                val canReorder = selectedCategory == null && reorderableEntries.size > 1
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
    onCopyUrl: () -> Unit,
    onCopyExtinf: () -> Unit,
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
                        imageVector = Icons.Filled.DragHandle,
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
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusPill(status = entry.status, latencyMs = entry.latencyMs)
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
                    if (canReorder && !isFirst) {
                        DropdownMenuItem(
                            text = { Text("Mover para cima") },
                            leadingIcon = { Icon(Icons.Filled.ArrowUpward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveUp()
                            },
                        )
                    }
                    if (canReorder && !isLast) {
                        DropdownMenuItem(
                            text = { Text("Mover para baixo") },
                            leadingIcon = { Icon(Icons.Filled.ArrowDownward, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMoveDown()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Copiar link") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onCopyUrl()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Copiar #EXTINF") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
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
private fun SimpleNameDialog(
    title: String,
    initialValue: String,
    placeholder: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialValue) }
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
                onClick = { onConfirm(text.ifBlank { placeholder }) },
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
private fun EditEntryDialog(
    entry: PlaylistEntryWithChannel,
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
                    label = { Text("Categoria / Grupo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
