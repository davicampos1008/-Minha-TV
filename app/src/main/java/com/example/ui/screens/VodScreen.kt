package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.repository.TvRepository
import com.example.domain.TrackerAuthCredentials
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.ui.components.PlaylistPickerDialog
import com.example.ui.components.QuickCreatePlaylistDialog
import com.example.ui.components.SecurityBadge
import com.example.ui.components.tvFocusRing
import com.example.ui.icons.AppIcons
import com.example.ui.state.VodFilterState
import com.example.ui.theme.CardElevated
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color

private enum class VodInputTab(val label: String) {
    LINK("Links VOD (1 ou vários)"),
    PASTE("Colar HTML / RSS / JSON"),
}

@Composable
fun VodScreen(
    vodSources: List<VodSourceEntity>,
    vodItems: List<VodItemEntity>,
    totalVodCount: Int,
    categories: List<String>,
    filterState: VodFilterState,
    selectedIds: Set<Long>,
    isImporting: Boolean,
    refreshingSourceId: Long?,
    lastImportSummary: TvRepository.VodImportSummary?,
    customPlaylists: List<CustomPlaylistEntity>,
    playlistCounts: Map<Long, Int>,
    targetPlaylistId: Long? = null,
    onSelectTargetPlaylist: (Long) -> Unit = {},
    onCreatePlaylist: (name: String, divisions: List<String>) -> Unit = { _, _ -> },
    onImportVodUrl: (url: String, name: String, cookie: String, autoUpdate: Boolean, skipDangerous: Boolean) -> Unit,
    onImportVodText: (raw: String, name: String, baseUrl: String, skipDangerous: Boolean) -> Unit,
    onImportMultipleVodLinks: (rawText: String, name: String, skipDangerous: Boolean, encodedAuth: String) -> Unit = { raw, name, skip, auth ->
        onImportVodUrl(raw, name, auth, false, skip)
    },
    onImportVodLinksFile: (uri: Uri, name: String, skipDangerous: Boolean) -> Unit = { _, _, _ -> },
    isLoadingMoreVod: Boolean = false,
    onLoadMoreVodCatalog: () -> Unit = {},
    onRefreshVodSource: (Long) -> Unit,
    onDeleteVodSource: (Long) -> Unit,
    onDeleteVodItem: (Long) -> Unit = {},
    onSearchChange: (String) -> Unit,
    onSelectMediaType: (VodMediaType?) -> Unit,
    onToggleOnlyDirect: () -> Unit,
    onSelectCategory: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onToggleSelectVod: (Long) -> Unit,
    onSelectAllVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onPlayVod: (VodItemEntity) -> Unit,
    onAddVodToPlaylist: (Long, VodItemEntity, String?) -> Unit,
    onCreatePlaylistAndAddSingleVod: (String, VodItemEntity, String?) -> Unit,
    onAddSelectedToPlaylist: (Long, String?) -> Unit,
    onCreatePlaylistWithSelected: (String, String?) -> Unit,
    onAddAllVodsToPlaylist: () -> Unit = {},
    onExportSelectedM3u: (Uri) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showImporter by remember(totalVodCount == 0) { mutableStateOf(totalVodCount == 0) }
    var inputTab by remember { mutableStateOf(VodInputTab.LINK) }
    var vodUrl by remember { mutableStateOf("") }
    var vodName by remember { mutableStateOf("") }
    var vodApiKeyOrPasskey by remember { mutableStateOf("") }
    var vodUsername by remember { mutableStateOf("") }
    var vodCookie by remember { mutableStateOf("") }
    var showAdvancedAuth by remember { mutableStateOf(false) }
    var autoUpdate by remember { mutableStateOf(true) }
    var skipDangerous by remember { mutableStateOf(true) }
    var pastedContent by remember { mutableStateOf("") }
    var pastedBaseUrl by remember { mutableStateOf("") }

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var detailVod by remember { mutableStateOf<VodItemEntity?>(null) }
    var pickerForSingleVod by remember { mutableStateOf<VodItemEntity?>(null) }
    var pickerForBulk by remember { mutableStateOf(false) }

    val activeTargetPlaylist =
        remember(customPlaylists, targetPlaylistId) {
            customPlaylists.firstOrNull { it.id == targetPlaylistId } ?: customPlaylists.firstOrNull()
        }

    if (showCreatePlaylistDialog) {
        QuickCreatePlaylistDialog(
            title = "Nova Playlist VOD",
            subtitle = "Crie uma playlist para organizar seus filmes e séries aprovados.",
            confirmLabel = "Criar Playlist",
            onConfirm = { name, divisions ->
                onCreatePlaylist(name, divisions)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false },
        )
    }

    val exportM3uLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
            if (uri != null) onExportSelectedM3u(uri)
        }

    val pickVodFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onImportVodLinksFile(uri, vodName, skipDangerous)
        }

    detailVod?.let { item ->
        VodDetailDialog(
            item = item,
            onPlay = {
                detailVod = null
                onPlayVod(item)
            },
            onAddToPlaylist = {
                detailVod = null
                pickerForSingleVod = item
            },
            onCopyUrl = {
                copyText(context, "URL VOD", item.url)
                onToast("Link VOD copiado!")
            },
            onOpenExternal = {
                openExternalUrl(context, item.url, onToast)
            },
            onDismiss = { detailVod = null },
        )
    }

    pickerForSingleVod?.let { vod ->
        PlaylistPickerDialog(
            channelName = vod.title,
            playlists = customPlaylists,
            playlistCounts = playlistCounts,
            onSelectPlaylistWithDivision = { pid, div ->
                onAddVodToPlaylist(pid, vod, div)
                pickerForSingleVod = null
            },
            onCreateAndAddWithDivision = { name, div ->
                onCreatePlaylistAndAddSingleVod(name, vod, div)
                pickerForSingleVod = null
            },
            onDismiss = { pickerForSingleVod = null },
        )
    }

    if (pickerForBulk) {
        PlaylistPickerDialog(
            channelName = "${selectedIds.size} títulos VOD selecionados",
            playlists = customPlaylists,
            playlistCounts = playlistCounts,
            onSelectPlaylistWithDivision = { pid, div ->
                onAddSelectedToPlaylist(pid, div)
                pickerForBulk = false
            },
            onCreateAndAddWithDivision = { name, div ->
                onCreatePlaylistWithSelected(name, div)
                pickerForBulk = false
            },
            onDismiss = { pickerForBulk = false },
        )
    }

    if (showCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("Filtrar categoria VOD") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    item {
                        TextButton(
                            onClick = {
                                onSelectCategory(null)
                                showCategoryDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Todas (${totalVodCount})")
                        }
                    }
                    items(categories) { cat ->
                        TextButton(
                            onClick = {
                                onSelectCategory(cat)
                                showCategoryDialog = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(cat, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCategoryDialog = false }) { Text("Fechar") }
            },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 14.dp).testTag("vod_screen_list"),
        contentPadding = PaddingValues(top = 10.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Repertório VOD ($totalVodCount)",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Trackers públicos e privados, feeds RSS/Torznab, Stremio, JSON e playlists M3U.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                FilledTonalButton(
                    onClick = { showImporter = !showImporter },
                    modifier = Modifier.tvFocusRing().testTag("toggle_vod_importer_button"),
                ) {
                    Icon(
                        imageVector = if (showImporter) Icons.Filled.Close else Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (showImporter) "Fechar" else "Novo link VOD")
                }
            }
        }

        // Quick Playlist Creator & Target Bar (same seamless approval flow as IPTV)
        item(key = "vod_quick_playlists_card") {
            Surface(
                color = SlateSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, CinemaBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Minhas Playlists (${customPlaylists.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text =
                                    if (activeTargetPlaylist != null) {
                                        "Ao aprovar vai para: ${activeTargetPlaylist.name}"
                                    } else {
                                        "Crie uma playlist para salvar filmes e séries aprovados"
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (activeTargetPlaylist != null) ElectricCyan else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { showCreatePlaylistDialog = true },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = NetflixRed,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.height(48.dp).tvFocusRing().testTag("vod_quick_create_playlist_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Nova Playlist", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    if (customPlaylists.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            customPlaylists.forEach { pl ->
                                val selected = pl.id == activeTargetPlaylist?.id
                                val count = playlistCounts[pl.id] ?: 0
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectTargetPlaylist(pl.id) },
                                    leadingIcon =
                                        if (selected) {
                                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        } else null,
                                    label = { Text("${pl.name} ($count)") },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showImporter) {
            item {
                Surface(
                    color = SlateSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            VodInputTab.entries.forEachIndexed { idx, tab ->
                                SegmentedButton(
                                    selected = inputTab == tab,
                                    onClick = { inputTab = tab },
                                    shape = SegmentedButtonDefaults.itemShape(idx, VodInputTab.entries.size),
                                    modifier = Modifier.testTag("vod_input_tab_${tab.name.lowercase()}"),
                                ) {
                                    Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        OutlinedTextField(
                            value = vodName,
                            onValueChange = { vodName = it },
                            label = { Text("Nome da fonte VOD (opcional)") },
                            placeholder = { Text("Ex.: Meu Acervo, Feed RSS Filmes") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("vod_source_name_input"),
                        )

                        if (inputTab == VodInputTab.LINK) {
                            OutlinedTextField(
                                value = vodUrl,
                                onValueChange = { vodUrl = it },
                                label = { Text("Cole links de Trackers (públicos/privados), RSS, Torznab, M3U, Stremio ou .mp4") },
                                placeholder = {
                                    Text("https://yts.mx\nhttps://torrentgalaxy.to\nhttps://1337x.to\nhttps://rss.torrentleech.org/SUA_PASSKEY\nhttps://exemplo.com/filmes.m3u")
                                },
                                minLines = 3,
                                maxLines = 7,
                                modifier = Modifier.fillMaxWidth().testTag("vod_url_input"),
                            )

                            OutlinedButton(
                                onClick = { pickVodFileLauncher.launch(arrayOf("text/*", "audio/x-mpegurl", "application/json", "*/*")) },
                                enabled = !isImporting,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vod_pick_file_button"),
                            ) {
                                Text("Carregar arquivo .txt / .m3u", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            TextButton(
                                onClick = { showAdvancedAuth = !showAdvancedAuth },
                                modifier = Modifier.align(Alignment.Start).testTag("vod_private_auth_toggle"),
                            ) {
                                Text(
                                    if (showAdvancedAuth) "Ocultar credenciais para trackers privados"
                                    else "+ Credenciais para trackers privados (Passkey / API Key / Cookie)",
                                    color = ElectricCyan,
                                )
                            }

                            AnimatedVisibility(visible = showAdvancedAuth) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = vodApiKeyOrPasskey,
                                        onValueChange = { vodApiKeyOrPasskey = it },
                                        label = { Text("Passkey / API Key (TorrentLeech, FileList, Beyond-HD, Torznab)") },
                                        placeholder = { Text("Cole sua passkey ou API key pessoal") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("vod_passkey_input"),
                                    )
                                    OutlinedTextField(
                                        value = vodUsername,
                                        onValueChange = { vodUsername = it },
                                        label = { Text("Usuário do tracker (opcional — ex.: FileList)") },
                                        placeholder = { Text("Seu usuário no tracker privado") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("vod_username_input"),
                                    )
                                    OutlinedTextField(
                                        value = vodCookie,
                                        onValueChange = { vodCookie = it },
                                        label = { Text("Cabeçalho Cookie de sessão (opcional)") },
                                        placeholder = { Text("uid=...; pass=... (uso pessoal local)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("vod_cookie_input"),
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Atualizar fonte automaticamente", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                Switch(checked = autoUpdate, onCheckedChange = { autoUpdate = it })
                            }
                        } else {
                            OutlinedTextField(
                                value = pastedBaseUrl,
                                onValueChange = { pastedBaseUrl = it },
                                label = { Text("URL base do site (opcional, resolve links relativos)") },
                                placeholder = { Text("https://site.exemplo") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = pastedContent,
                                onValueChange = { pastedContent = it },
                                label = { Text("Cole HTML da página, XML/RSS, JSON ou links") },
                                minLines = 4,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth().testTag("vod_paste_input"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Bloquear links de risco (.apk/.exe)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Switch(checked = skipDangerous, onCheckedChange = { skipDangerous = it })
                        }

                        lastImportSummary?.let { s ->
                            Surface(color = CardElevated, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "${s.sourceName} (${s.detectedFormat}): ${s.importedCount} itens lidos • ${s.directStreamCount} reproduzíveis diretamente.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusOnline,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        if (inputTab == VodInputTab.LINK) {
                            val trimmed = vodUrl.trim()
                            val encodedAuth =
                                TrackerAuthCredentials(
                                    cookie = vodCookie,
                                    apiKeyOrPasskey = vodApiKeyOrPasskey,
                                    username = vodUsername,
                                ).encodeForStorage()
                            if (trimmed.contains('\n') || trimmed.split("http").size > 2) {
                                onImportMultipleVodLinks(trimmed, vodName, skipDangerous, encodedAuth)
                            } else {
                                onImportVodUrl(trimmed, vodName, encodedAuth, autoUpdate, skipDangerous)
                            }
                        } else {
                            onImportVodText(pastedContent, vodName, pastedBaseUrl, skipDangerous)
                        }
                    },
                    enabled = !isImporting,
                    modifier = Modifier.fillMaxWidth().height(50.dp).tvFocusRing().testTag("vod_import_submit_button"),
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Lendo repertório VOD...")
                    } else {
                        Icon(AppIcons.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Importar filmes e séries VOD")
                    }
                }
            }
        }

        if (totalVodCount > 0) {
            item(key = "vod_send_all_to_playlist_item") {
                FilledTonalButton(
                    onClick = onAddAllVodsToPlaylist,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vod_send_all_to_playlist_button"),
                ) {
                    Icon(AppIcons.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Enviar todo o catálogo ($totalVodCount) para ${activeTargetPlaylist?.name ?: "Playlist"}",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (vodSources.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    vodSources.forEach { src ->
                        Surface(
                            color = SlateSurface,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Column {
                                    Text(src.name, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                    Text(
                                        "${src.itemCount} itens • ${src.detectedFormat}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (src.lastError != null) StatusOffline else TextSecondary,
                                    )
                                }
                                if (!src.sourceUrl.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { onRefreshVodSource(src.id) },
                                        enabled = refreshingSourceId != src.id,
                                    ) {
                                        if (refreshingSourceId == src.id) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Filled.Refresh, contentDescription = "Atualizar", tint = ElectricCyan)
                                        }
                                    }
                                }
                                IconButton(onClick = { onDeleteVodSource(src.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Excluir fonte VOD", tint = StatusOffline)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Search & Filter Bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = filterState.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Buscar filme, série, ano ou qualidade (1080p, 4K)...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (filterState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Limpar")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("vod_search_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filterState.mediaType == null,
                        onClick = { onSelectMediaType(null) },
                        label = { Text("Todos") },
                        modifier = Modifier.testTag("vod_filter_all"),
                    )
                    FilterChip(
                        selected = filterState.mediaType == VodMediaType.MOVIE,
                        onClick = { onSelectMediaType(VodMediaType.MOVIE) },
                        label = { Text("Filmes") },
                        leadingIcon = { Icon(AppIcons.Movie, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("vod_filter_movie"),
                    )
                    FilterChip(
                        selected = filterState.mediaType == VodMediaType.SERIES,
                        onClick = { onSelectMediaType(VodMediaType.SERIES) },
                        label = { Text("Séries") },
                        leadingIcon = { Icon(AppIcons.Tv, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("vod_filter_series"),
                    )
                    FilterChip(
                        selected = filterState.onlyDirectStreams,
                        onClick = onToggleOnlyDirect,
                        label = { Text("Só reproduzíveis") },
                        modifier = Modifier.testTag("vod_filter_direct"),
                    )
                    FilterChip(
                        selected = filterState.selectedCategory != null,
                        onClick = { showCategoryDialog = true },
                        label = { Text(filterState.selectedCategory ?: "Categorias (${categories.size})") },
                        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
        }

        // Bulk selection bar
        if (selectedIds.isNotEmpty()) {
            item {
                Surface(
                    color = ElectricCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${selectedIds.size} link(s) VOD selecionado(s)",
                                style = MaterialTheme.typography.titleSmall,
                                color = ElectricCyan,
                            )
                            Row {
                                TextButton(
                                    onClick = onSelectAllVisible,
                                    modifier = Modifier.testTag("vod_select_all_button"),
                                ) { Text("Todos visíveis") }
                                TextButton(
                                    onClick = onClearSelection,
                                    modifier = Modifier.testTag("vod_clear_selection_button"),
                                ) { Text("Limpar") }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { pickerForBulk = true },
                                modifier = Modifier.testTag("vod_bulk_add_button"),
                            ) {
                                Icon(AppIcons.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("+ Minha Playlist")
                            }
                            FilledTonalButton(
                                onClick = { exportM3uLauncher.launch("vod_selecionados.m3u") },
                                modifier = Modifier.testTag("vod_bulk_export_button"),
                            ) {
                                Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Exportar .m3u")
                            }
                        }
                    }
                }
            }
        }

        if (vodItems.isEmpty()) {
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
                            text = if (totalVodCount == 0) "Nenhum catálogo VOD carregado" else "Nenhum resultado para os filtros",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text =
                                if (totalVodCount == 0) {
                                    "Adicione acima um link RSS, JSON, página HTML ou playlist .m3u com filmes e séries para ler, selecionar e assistir."
                                } else {
                                    "Limpe a busca ou altere os filtros para ver os títulos disponíveis."
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        if (totalVodCount > 0) {
                            OutlinedButton(onClick = onClearFilters) { Text("Limpar filtros") }
                        }
                    }
                }
            }
        } else {
            items(vodItems, key = { it.id }, contentType = { "vod_row" }) { item ->
                VodItemCard(
                    item = item,
                    isSelected = item.id in selectedIds,
                    activeTargetPlaylistName = activeTargetPlaylist?.name,
                    onToggleSelect = { onToggleSelectVod(item.id) },
                    onOpenDetail = { detailVod = item },
                    onPlay = { onPlayVod(item) },
                    onQuickAddPlaylist = {
                        if (activeTargetPlaylist != null) {
                            onAddVodToPlaylist(activeTargetPlaylist.id, item, null)
                        } else {
                            pickerForSingleVod = item
                        }
                    },
                    onChoosePlaylist = { pickerForSingleVod = item },
                    onDelete = { onDeleteVodItem(item.id) },
                    onCopyLink = {
                        copyText(context, "URL VOD", item.url)
                        onToast("Link VOD copiado!")
                    },
                    onOpenExternal = { openExternalUrl(context, item.url, onToast) },
                )
            }
        }
    }
}

private fun isVodPlayableOnline(item: VodItemEntity): Boolean {
    val lower = item.url.trim().lowercase()
    return item.linkKind == VodLinkKind.DIRECT_STREAM ||
        lower.startsWith("magnet:") ||
        lower.startsWith("stremio://") ||
        lower.endsWith(".torrent")
}

@Composable
private fun VodItemCard(
    item: VodItemEntity,
    isSelected: Boolean,
    activeTargetPlaylistName: String?,
    onToggleSelect: () -> Unit,
    onOpenDetail: () -> Unit,
    onPlay: () -> Unit,
    onQuickAddPlaylist: () -> Unit,
    onChoosePlaylist: () -> Unit,
    onDelete: () -> Unit,
    onCopyLink: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val isPlayable = isVodPlayableOnline(item)
    val isMagnetOrTorrent = item.url.startsWith("magnet:", true) || item.url.lowercase().endsWith(".torrent")
    Surface(
        color = if (isSelected) ElectricCyan.copy(alpha = 0.12f) else SlateSurface,
        shape = RoundedCornerShape(14.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusRing(RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenDetail),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                )

                Box(
                    modifier =
                        Modifier
                            .size(width = 52.dp, height = 74.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardElevated),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (item.mediaType == VodMediaType.SERIES) AppIcons.Tv else AppIcons.Movie,
                        contentDescription = null,
                        tint = ElectricCyan.copy(alpha = 0.65f),
                        modifier = Modifier.size(26.dp),
                    )
                    if (item.posterUrl.isNotBlank()) {
                        AsyncImage(
                            model = item.posterUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    val metaParts = buildList {
                        add(item.mediaType.label)
                        if (item.seasonEpisode.isNotBlank()) add(item.seasonEpisode)
                        if (item.year.isNotBlank()) add(item.year)
                        if (item.quality.isNotBlank()) add(item.quality)
                        if (item.fileSize.isNotBlank()) add(item.fileSize)
                    }
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = (if (isPlayable) StatusOnline else StatusUnverifiable).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text =
                                    when {
                                        isMagnetOrTorrent -> "Tracker • Online/Debrid"
                                        isPlayable -> "Stream direto"
                                        else -> "Link externo"
                                    },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPlayable) StatusOnline else StatusUnverifiable,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        SecurityBadge(level = item.securityLevel)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isPlayable) {
                    FilledTonalButton(
                        onClick = onPlay,
                        modifier = Modifier.height(48.dp).testTag("vod_play_${item.id}"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Assistir")
                    }
                } else {
                    FilledTonalButton(
                        onClick = onOpenExternal,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Abrir")
                    }
                }
                Button(
                    onClick = onQuickAddPlaylist,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = NetflixRed,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.height(48.dp).testTag("vod_add_playlist_${item.id}"),
                ) {
                    Icon(AppIcons.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (!activeTargetPlaylistName.isNullOrBlank()) "+ $activeTargetPlaylistName" else "+ Playlist",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onChoosePlaylist) {
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = "Escolher outra playlist", tint = ElectricCyan)
                }
                IconButton(onClick = onCopyLink) {
                    Icon(AppIcons.ContentCopy, contentDescription = "Copiar link", tint = TextSecondary)
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("vod_delete_${item.id}"),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remover VOD", tint = StatusOffline)
                }
            }
        }
    }
}

@Composable
private fun VodDetailDialog(
    item: VodItemEntity,
    onPlay: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onCopyUrl: () -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isDirect = isVodPlayableOnline(item)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = listOfNotNull(
                        item.mediaType.label,
                        item.seasonEpisode.takeIf { it.isNotBlank() },
                        item.year.takeIf { it.isNotBlank() },
                        item.quality.takeIf { it.isNotBlank() },
                        item.fileSize.takeIf { it.isNotBlank() },
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan,
                )
                if (item.category.isNotBlank()) {
                    Text("Categoria: ${item.category}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                if (item.synopsis.isNotBlank()) {
                    HorizontalDivider(color = SlateSurfaceVariant)
                    Text(item.synopsis, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                }
                HorizontalDivider(color = SlateSurfaceVariant)
                Text(
                    text = if (isDirect) "Reproduzível online no player integrado (stream direto, Stremio ou Debrid)." else "Link externo de catálogo/página (copie ou abra no navegador/app compatível).",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDirect) StatusOnline else StatusUnverifiable,
                )
                Text(
                    text = "Segurança: ${item.securitySummary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Text(
                    text = com.example.domain.TrackerCatalogResolver.redactSensitiveUrl(item.url),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCopyUrl) {
                        Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copiar")
                    }
                    OutlinedButton(onClick = onAddToPlaylist) {
                        Icon(AppIcons.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+ Playlist")
                    }
                }
            }
        },
        confirmButton = {
            if (isDirect) {
                Button(onClick = onPlay) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Assistir agora")
                }
            } else {
                Button(onClick = onOpenExternal) {
                    Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Abrir link")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        },
    )
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun openExternalUrl(context: Context, url: String, onToast: (String) -> Unit) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    }.onFailure {
        onToast("Nenhum app compatível encontrado para abrir este link.")
    }
}
