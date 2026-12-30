package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.icons.AppIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.PlaylistSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import com.example.data.repository.BatchLinkImportProgress
import com.example.data.repository.ImportSummary
import com.example.domain.BatchTestProgress
import com.example.domain.LanguageFilterOption
import com.example.domain.LinkSecurityAnalyzer
import com.example.domain.MultiLinkExtractor
import com.example.domain.PlaylistLanguageSection
import com.example.ui.components.QuickCreatePlaylistDialog
import com.example.ui.components.SecurityBadge
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.CardElevated
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SecurityDanger
import com.example.ui.theme.SecuritySafe
import com.example.ui.theme.SecurityWarning
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ImportMode(val label: String) {
    URL("Link"),
    FILE("Arquivo"),
    TEXT("Colar M3U"),
    MULTI_LINKS("Lote .txt"),
}

private enum class ImportStatusFilter(val label: String) {
    ALL("Todos"),
    ONLINE("Online"),
    UNCHECKED("Pendentes"),
    OFFLINE("Offline"),
}

@Composable
fun ImportScreen(
    sources: List<PlaylistSourceEntity>,
    isImporting: Boolean,
    refreshingSourceId: Long?,
    lastImportSummary: ImportSummary?,
    batchImportProgress: BatchLinkImportProgress = BatchLinkImportProgress(),
    importedChannels: List<ChannelEntity> = emptyList(),
    customPlaylists: List<CustomPlaylistEntity> = emptyList(),
    playlistCounts: Map<Long, Int> = emptyMap(),
    targetPlaylistId: Long? = null,
    testingChannelIds: Set<Long> = emptySet(),
    batchProgress: BatchTestProgress = BatchTestProgress(),
    onImportUrl: (
        url: String,
        sourceName: String,
        autoUpdate: Boolean,
        intervalHours: Int,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
        languageFilter: LanguageFilterOption,
    ) -> Unit,
    onImportFile: (
        uri: android.net.Uri,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
        languageFilter: LanguageFilterOption,
    ) -> Unit,
    onImportText: (
        rawText: String,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
        languageFilter: LanguageFilterOption,
    ) -> Unit,
    onImportMultipleLinksText: (
        rawText: String,
        sourceNamePrefix: String,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
        languageFilter: LanguageFilterOption,
    ) -> Unit = { _, _, _, _, _ -> },
    onImportMultipleLinksFile: (
        uri: android.net.Uri,
        sourceNamePrefix: String,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
        languageFilter: LanguageFilterOption,
    ) -> Unit = { _, _, _, _, _ -> },
    onImportPublicPack: (
        languageFilter: LanguageFilterOption,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
    ) -> Unit = { _, _, _ -> },
    onLoadCategorizedSection: (PlaylistLanguageSection?) -> Unit = {},
    onRefreshSource: (Long) -> Unit,
    onToggleAutoUpdate: (PlaylistSourceEntity, Boolean) -> Unit,
    onDeleteSource: (Long) -> Unit,
    onOpenSource: (Long) -> Unit = {},
    onSelectTargetPlaylist: (Long) -> Unit = {},
    onCreatePlaylist: (name: String, divisions: List<String>) -> Unit = { _, _ -> },
    onCreatePlaylistAndAddChannel: (name: String, channel: ChannelEntity, division: String?) -> Unit = { _, _, _ -> },
    onAddChannelToPlaylist: (playlistId: Long, channel: ChannelEntity, division: String?) -> Unit = { _, _, _ -> },
    onTestSingleChannel: (ChannelEntity) -> Unit = {},
    onTestImportedChannels: (sourceId: Long?, onlyUnchecked: Boolean) -> Unit = { _, _ -> },
    onToggleBatchPause: () -> Unit = {},
    onCancelBatchTest: () -> Unit = {},
    onPlayChannel: (ChannelEntity) -> Unit = {},
    onRemoveImportedChannel: (ChannelEntity) -> Unit = {},
    onRemoveOfflineChannels: (sourceId: Long?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(ImportMode.URL) }
    var urlInput by remember { mutableStateOf("") }
    var sourceNameInput by remember { mutableStateOf("") }
    var pastedText by remember { mutableStateOf("") }
    var multiLinksText by remember { mutableStateOf("") }
    var autoUpdate by remember { mutableStateOf(true) }
    var updateIntervalHours by remember { mutableIntStateOf(12) }
    var replaceExisting by remember { mutableStateOf(false) }
    var skipDangerousLinks by remember { mutableStateOf(true) }
    var selectedLanguageFilter by remember { mutableStateOf(LanguageFilterOption.ALL) }

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var pendingChannelForNewPlaylist by remember { mutableStateOf<ChannelEntity?>(null) }
    var channelSearchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(ImportStatusFilter.ALL) }
    var selectedSourceFilterId by remember { mutableStateOf<Long?>(null) }
    var visibleLimit by remember { mutableIntStateOf(60) }

    val activeTargetPlaylist =
        remember(customPlaylists, targetPlaylistId) {
            customPlaylists.firstOrNull { it.id == targetPlaylistId } ?: customPlaylists.firstOrNull()
        }

    val filteredImportedChannels =
        remember(importedChannels, channelSearchQuery, statusFilter, selectedSourceFilterId) {
            val q = channelSearchQuery.trim().lowercase()
            importedChannels.filter { ch ->
                val matchesSource = selectedSourceFilterId == null || ch.sourceId == selectedSourceFilterId
                val matchesStatus =
                    when (statusFilter) {
                        ImportStatusFilter.ALL -> true
                        ImportStatusFilter.ONLINE -> ch.status == ChannelStatus.ONLINE
                        ImportStatusFilter.UNCHECKED -> ch.status == ChannelStatus.UNCHECKED
                        ImportStatusFilter.OFFLINE ->
                            ch.status == ChannelStatus.OFFLINE || ch.status == ChannelStatus.UNVERIFIABLE
                    }
                val matchesQuery =
                    q.isEmpty() ||
                        ch.name.lowercase().contains(q) ||
                        ch.groupTitle.lowercase().contains(q)
                matchesSource && matchesStatus && matchesQuery
            }
        }
    val onlineCount = remember(importedChannels) { importedChannels.count { it.status == ChannelStatus.ONLINE } }
    val offlineCount =
        remember(importedChannels) {
            importedChannels.count { it.status == ChannelStatus.OFFLINE || it.curationStatus == CurationStatus.NOT_WORKING }
        }
    val uncheckedCount = remember(importedChannels) { importedChannels.count { it.status == ChannelStatus.UNCHECKED } }

    val urlSecurityReport =
        remember(urlInput) {
            if (urlInput.isBlank()) null else LinkSecurityAnalyzer.analyzeUrl(urlInput)
        }

    val extractedBatchPreview =
        remember(multiLinksText) {
            if (multiLinksText.isBlank()) null else MultiLinkExtractor.extract(multiLinksText)
        }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) {
                onImportFile(
                    uri,
                    sourceNameInput.ifBlank { "Arquivo M3U" },
                    replaceExisting,
                    skipDangerousLinks,
                    selectedLanguageFilter,
                )
            }
        }

    val multiLinksFilePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) {
                onImportMultipleLinksFile(
                    uri,
                    sourceNameInput.ifBlank { "Lote .txt" },
                    replaceExisting,
                    skipDangerousLinks,
                    selectedLanguageFilter,
                )
            }
        }

    if (showCreatePlaylistDialog || pendingChannelForNewPlaylist != null) {
        val pendingCh = pendingChannelForNewPlaylist
        QuickCreatePlaylistDialog(
            title = if (pendingCh != null) "Criar Playlist e Adicionar" else "Nova Playlist",
            subtitle =
                if (pendingCh != null) "Crie sua playlist para aprovar e adicionar \"${pendingCh.name}\"."
                else "Dê um nome e escolha divisões opcionais para organizar seus canais aprovados.",
            confirmLabel = if (pendingCh != null) "Criar e Adicionar" else "Criar Playlist",
            onConfirm = { name, divisions ->
                if (pendingCh != null) {
                    onCreatePlaylistAndAddChannel(name, pendingCh, divisions.firstOrNull())
                } else {
                    onCreatePlaylist(name, divisions)
                }
                showCreatePlaylistDialog = false
                pendingChannelForNewPlaylist = null
            },
            onDismiss = {
                showCreatePlaylistDialog = false
                pendingChannelForNewPlaylist = null
            },
        )
    }

    val listState = rememberLazyListState()
    LaunchedEffect(lastImportSummary) {
        if (lastImportSummary != null && lastImportSummary.importedCount > 0) {
            val targetIdx = if (mode == ImportMode.FILE) 5 else 6
            val maxIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            if (maxIdx >= targetIdx) {
                runCatching { listState.animateScrollToItem(index = targetIdx) }
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().testTag("import_screen_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Importar e Testar",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Cole seus links, teste cada canal aqui mesmo e adicione só os aprovados nas suas playlists.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        // Quick Playlist Creator & Target Selector Bar
        item(key = "import_quick_playlists_card") {
            Surface(
                color = SlateSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, CinemaBorder),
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
                                text = "Minhas Playlists (${customPlaylists.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text =
                                    if (activeTargetPlaylist != null) {
                                        "Destino ao aprovar: ${activeTargetPlaylist.name}"
                                    } else {
                                        "Crie uma playlist para guardar seus canais aprovados"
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
                            colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.height(48.dp).tvFocusRing().testTag("import_quick_create_playlist_button"),
                        ) {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                    label = { Text("${pl.name} ($count)", fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                                    colors =
                                        FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = NetflixRed.copy(alpha = 0.2f),
                                            selectedLabelColor = Color.White,
                                            selectedLeadingIconColor = NetflixRed,
                                        ),
                                    modifier = Modifier.tvFocusRing().testTag("import_target_playlist_${pl.id}"),
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ImportMode.entries.forEachIndexed { index, item ->
                    SegmentedButton(
                        selected = mode == item,
                        onClick = { mode = item },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = ImportMode.entries.size),
                        modifier = Modifier.tvFocusRing().testTag("import_mode_${item.name.lowercase()}"),
                        icon = {
                            val icon =
                                when (item) {
                                    ImportMode.URL -> AppIcons.Link
                                    ImportMode.FILE -> AppIcons.FolderOpen
                                    ImportMode.TEXT -> AppIcons.Description
                                    ImportMode.MULTI_LINKS -> AppIcons.ListAlt
                                }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                    ) {
                        Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        item(key = "import_input_card") {
            Surface(
                color = SlateSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = sourceNameInput,
                        onValueChange = { sourceNameInput = it },
                        label = { Text("Nome da fonte (opcional)") },
                        placeholder = { Text("Ex.: Minha Lista Principal") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("import_name_input"),
                    )

                    when (mode) {
                        ImportMode.URL -> {
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                label = { Text("Link da playlist (.m3u / .m3u8)") },
                                placeholder = { Text("https://exemplo.com/lista.m3u8") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("import_url_input"),
                            )

                            // Real-time Link Security Checker Card
                            if (urlSecurityReport != null) {
                                val accentColor =
                                    when (urlSecurityReport.level) {
                                        SecurityLevel.SAFE -> SecuritySafe
                                        SecurityLevel.WARNING -> SecurityWarning
                                        SecurityLevel.DANGEROUS -> SecurityDanger
                                    }
                                Surface(
                                    color = accentColor.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = AppIcons.Shield,
                                                contentDescription = null,
                                                tint = accentColor,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = "Verificador de link: ${urlSecurityReport.level.label}",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = accentColor,
                                            )
                                        }
                                        urlSecurityReport.reasons.forEach { reason ->
                                            Text(
                                                text = "• $reason",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextPrimary,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Atualizar playlist automaticamente",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = "Sincroniza novos canais sem perder seus favoritos",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Switch(
                                    checked = autoUpdate,
                                    onCheckedChange = { autoUpdate = it },
                                    modifier = Modifier.testTag("import_auto_update_switch"),
                                )
                            }

                            if (autoUpdate) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Intervalo:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary,
                                    )
                                    listOf(6, 12, 24).forEach { hours ->
                                        FilterChip(
                                            selected = updateIntervalHours == hours,
                                            onClick = { updateIntervalHours = hours },
                                            label = { Text("${hours}h") },
                                        )
                                    }
                                }
                            }
                        }

                        ImportMode.FILE -> {
                            Text(
                                text = "Escolha um arquivo .m3u ou .m3u8 salvo no aparelho. Nenhuma permissão ampla de armazenamento é necessária.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                            Button(
                                onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                enabled = !isImporting,
                                modifier = Modifier.fillMaxWidth().height(50.dp).tvFocusRing().testTag("import_pick_file_button"),
                            ) {
                                Icon(AppIcons.FolderOpen, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Selecionar arquivo .m3u / .m3u8")
                            }
                        }

                        ImportMode.TEXT -> {
                            OutlinedTextField(
                                value = pastedText,
                                onValueChange = { pastedText = it },
                                label = { Text("Conteúdo #EXTM3U") },
                                placeholder = { Text("#EXTM3U\n#EXTINF:-1 group-title=\"TV\",Canal Exemplo\nhttps://...") },
                                minLines = 5,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth().testTag("import_text_input"),
                            )
                            OutlinedButton(
                                onClick = {
                                    val clipboard =
                                        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val text =
                                        clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    if (text.isNotBlank()) pastedText = text
                                },
                                modifier = Modifier.tvFocusRing().testTag("import_paste_clipboard_button"),
                            ) {
                                Icon(AppIcons.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Colar da área de transferência")
                            }
                        }
                        ImportMode.MULTI_LINKS -> {
                            Text(
                                text = "Importe um arquivo .txt ou cole vários links (.m3u, .m3u8, streams ou blocos #EXTINF) todos de uma vez. Mesmo links colados sem quebra de linha são detectados automaticamente.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { multiLinksFilePickerLauncher.launch(arrayOf("text/plain", "*/*")) },
                                    enabled = !isImporting,
                                    modifier = Modifier.weight(1f).height(48.dp).tvFocusRing().testTag("import_pick_txt_links_button"),
                                ) {
                                    Icon(AppIcons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Abrir .txt", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val clipboard =
                                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        val text =
                                            clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                        if (text.isNotBlank()) multiLinksText = text
                                    },
                                    enabled = !isImporting,
                                    modifier = Modifier.weight(1f).height(48.dp).tvFocusRing().testTag("import_multi_paste_button"),
                                ) {
                                    Icon(AppIcons.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Colar links", maxLines = 1)
                                }
                            }
                            OutlinedTextField(
                                value = multiLinksText,
                                onValueChange = { multiLinksText = it },
                                label = { Text("Vários links ou conteúdo de arquivo .txt") },
                                placeholder = {
                                    Text("https://iptv-org.github.io/iptv/countries/br.m3u\nhttps://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8")
                                },
                                minLines = 5,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth().testTag("import_multi_links_input"),
                            )
                            if (extractedBatchPreview != null) {
                                Surface(
                                    color = ElectricCyan.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "Detectados: ${extractedBatchPreview.playlistOrStreamUrls.size} link(s) de playlist/stream" +
                                                (if (extractedBatchPreview.inlineExtinfText.isNotBlank()) " + blocos #EXTINF diretos" else ""),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ElectricCyan,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        if (extractedBatchPreview.addonManifestUrls.isNotEmpty()) {
                                            Text(
                                                text = "• ${extractedBatchPreview.addonManifestUrls.size} addon(s) Stremio detectado(s) (cadastre na aba Curadoria > Servidores).",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                            )
                                        }
                                        if (extractedBatchPreview.ignoredNonPlaylistUrls.isNotEmpty()) {
                                            Text(
                                                text = "• ${extractedBatchPreview.ignoredNonPlaylistUrls.size} site(s) comum(ns) ignorado(s) automaticamente.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "import_options_card") {
            Surface(
                color = SlateSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Language filter selector on import (PT, Legendados, PT+LEG, Outros, Todos)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Filtro de idioma na importação",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Separe automaticamente canais em Português e Legendados dos outros idiomas ao importar:",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LanguageFilterOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = selectedLanguageFilter == opt,
                                    onClick = { selectedLanguageFilter = opt },
                                    label = { Text(opt.shortLabel) },
                                    modifier = Modifier.tvFocusRing().testTag("import_lang_filter_${opt.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = SlateSurfaceVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bloquear links suspeitos (.apk, .exe, phishing)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Protege contra links disfarçados que não são vídeo",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Switch(
                            checked = skipDangerousLinks,
                            onCheckedChange = { skipDangerousLinks = it },
                            modifier = Modifier.testTag("import_security_filter_switch"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Substituir canais importados antes",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Desligado = soma à lista atual",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Switch(
                            checked = replaceExisting,
                            onCheckedChange = { replaceExisting = it },
                        )
                    }
                }
            }
        }

        if (batchImportProgress.isRunning) {
            item {
                val ratio =
                    if (batchImportProgress.totalLinks > 0) {
                        batchImportProgress.currentIndex.toFloat() / batchImportProgress.totalLinks.toFloat()
                    } else {
                        0f
                    }
                Surface(
                    color = CardElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("batch_link_import_progress_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Importando links (${batchImportProgress.currentIndex}/${batchImportProgress.totalLinks})...",
                            style = MaterialTheme.typography.titleSmall,
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold,
                        )
                        if (batchImportProgress.currentUrl.isNotBlank()) {
                            Text(
                                text = batchImportProgress.currentUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { ratio.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                            color = ElectricCyan,
                            trackColor = SlateSurfaceVariant,
                        )
                        Text(
                            text = "${batchImportProgress.importedChannels} canais carregados • ${batchImportProgress.filteredByLanguage} filtrados por idioma • ${batchImportProgress.failedLinks} falhas",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                        )
                    }
                }
            }
        }

        if (mode == ImportMode.URL) {
            item {
                Button(
                    onClick = {
                        onImportUrl(
                            urlInput,
                            sourceNameInput,
                            autoUpdate,
                            updateIntervalHours,
                            replaceExisting,
                            skipDangerousLinks,
                            selectedLanguageFilter,
                        )
                    },
                    enabled = !isImporting && urlInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(50.dp).tvFocusRing().testTag("import_url_button"),
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Verificando e importando...")
                    } else {
                        Text("Verificar e importar link")
                    }
                }
            }
        } else if (mode == ImportMode.TEXT) {
            item {
                Button(
                    onClick = {
                        onImportText(
                            pastedText,
                            sourceNameInput,
                            replaceExisting,
                            skipDangerousLinks,
                            selectedLanguageFilter,
                        )
                    },
                    enabled = !isImporting && pastedText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(50.dp).tvFocusRing().testTag("import_text_button"),
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Importando...")
                    } else {
                        Text("Importar texto colado")
                    }
                }
            }
        } else if (mode == ImportMode.MULTI_LINKS) {
            item {
                Button(
                    onClick = {
                        onImportMultipleLinksText(
                            multiLinksText,
                            sourceNameInput,
                            replaceExisting,
                            skipDangerousLinks,
                            selectedLanguageFilter,
                        )
                    },
                    enabled = !isImporting && multiLinksText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(50.dp).tvFocusRing().testTag("import_multi_links_button"),
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Importando lote de links...")
                    } else {
                        val count = extractedBatchPreview?.totalActionableCount ?: 0
                        Text(
                            if (count > 0) "Importar todos os links ($count) • ${selectedLanguageFilter.shortLabel}"
                            else "Importar todos os links",
                        )
                    }
                }
            }
        }

        if (lastImportSummary != null) {
            item {
                Surface(
                    color = StatusOnline.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Última importação: ${lastImportSummary.sourceName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusOnline,
                                fontWeight = FontWeight.Bold,
                            )
                            SecurityBadge(level = lastImportSummary.sourceSecurity.level)
                        }
                        Text(
                            text = buildString {
                                append("${lastImportSummary.importedCount} canais carregados")
                                if (lastImportSummary.filteredOutByLanguageCount > 0) {
                                    append(" • ${lastImportSummary.filteredOutByLanguageCount} filtrados por idioma")
                                }
                                if (lastImportSummary.linksProcessedCount > 1) {
                                    append(" • ${lastImportSummary.linksProcessedCount} links")
                                }
                                if (lastImportSummary.failedLinksCount > 0) {
                                    append(" • ${lastImportSummary.failedLinksCount} falhas")
                                }
                                append(" • ${lastImportSummary.warningCount} alerta(s) • ${lastImportSummary.blockedDangerCount} bloqueado(s).")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                        if (lastImportSummary.detectedAddonUrls.isNotEmpty()) {
                            Text(
                                text = "Addons Stremio detectados (${lastImportSummary.detectedAddonUrls.size}): cadastre-os em Curadoria > Servidores.",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusUnverifiable,
                            )
                        }
                    }
                }
            }
        }

        // Inline Channel Tester & Approval Section right inside ImportScreen
        if (importedChannels.isNotEmpty()) {
            item(key = "imported_channels_header") {
                Surface(
                    color = SlateSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CinemaBorder),
                    modifier = Modifier.fillMaxWidth().testTag("import_triage_section"),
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
                                    text = "Canais importados (${importedChannels.size})",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "$onlineCount online • $uncheckedCount pendente(s) • $offlineCount offline",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }

                        if (batchProgress.isRunning) {
                            val fraction =
                                if (batchProgress.total > 0) batchProgress.completed.toFloat() / batchProgress.total.toFloat()
                                else 0f
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Testando ${batchProgress.completed}/${batchProgress.total} • ${batchProgress.currentChannelName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricCyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${batchProgress.onlineCount} OK / ${batchProgress.offlineCount} OFF",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusOnline,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { fraction.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                    color = ElectricCyan,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = onToggleBatchPause,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) {
                                        Icon(AppIcons.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (batchProgress.isPaused) "Continuar" else "Pausar")
                                    }
                                    OutlinedButton(
                                        onClick = onCancelBatchTest,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) {
                                        Icon(AppIcons.Stop, contentDescription = null, modifier = Modifier.size(16.dp), tint = StatusOffline)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Parar", color = StatusOffline)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        onTestImportedChannels(selectedSourceFilterId, uncheckedCount > 0)
                                    },
                                    modifier = Modifier.weight(1f).height(48.dp).tvFocusRing().testTag("import_test_all_button"),
                                ) {
                                    Icon(AppIcons.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (uncheckedCount > 0) "Testar ($uncheckedCount)" else "Retestar todos",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (offlineCount > 0) {
                                    OutlinedButton(
                                        onClick = { onRemoveOfflineChannels(selectedSourceFilterId) },
                                        modifier = Modifier.height(48.dp).tvFocusRing().testTag("import_remove_offline_button"),
                                    ) {
                                        Icon(AppIcons.CleaningServices, contentDescription = null, tint = StatusOffline, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Limpar OFF ($offlineCount)", color = StatusOffline, maxLines = 1)
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = channelSearchQuery,
                            onValueChange = {
                                channelSearchQuery = it
                                visibleLimit = 60
                            },
                            placeholder = { Text("Filtrar canais importados por nome ou grupo...") },
                            leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = ElectricCyan) },
                            trailingIcon = {
                                if (channelSearchQuery.isNotBlank()) {
                                    IconButton(onClick = { channelSearchQuery = "" }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Limpar busca")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("import_channel_search_input"),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ImportStatusFilter.entries.forEach { st ->
                                val selected = statusFilter == st
                                val countLabel =
                                    when (st) {
                                        ImportStatusFilter.ALL -> "${importedChannels.size}"
                                        ImportStatusFilter.ONLINE -> "$onlineCount"
                                        ImportStatusFilter.UNCHECKED -> "$uncheckedCount"
                                        ImportStatusFilter.OFFLINE -> "$offlineCount"
                                    }
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        statusFilter = st
                                        visibleLimit = 60
                                    },
                                    label = { Text("${st.label} ($countLabel)") },
                                    modifier = Modifier.testTag("import_status_filter_${st.name.lowercase()}"),
                                )
                            }
                        }

                        if (sources.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = selectedSourceFilterId == null,
                                    onClick = { selectedSourceFilterId = null },
                                    label = { Text("Todas as fontes") },
                                )
                                sources.forEach { src ->
                                    FilterChip(
                                        selected = selectedSourceFilterId == src.id,
                                        onClick = { selectedSourceFilterId = src.id },
                                        label = { Text(src.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val visibleChannels = filteredImportedChannels.take(visibleLimit)
            items(visibleChannels, key = { "imp_ch_${it.id}" }) { channel ->
                ImportChannelTriageCard(
                    channel = channel,
                    isTesting = channel.id in testingChannelIds,
                    customPlaylists = customPlaylists,
                    activeTargetPlaylist = activeTargetPlaylist,
                    onTest = { onTestSingleChannel(channel) },
                    onPreview = { onPlayChannel(channel) },
                    onAddToPlaylist = { playlistId ->
                        onAddChannelToPlaylist(playlistId, channel, null)
                    },
                    onRequestCreatePlaylistForChannel = {
                        pendingChannelForNewPlaylist = channel
                    },
                    onRemove = { onRemoveImportedChannel(channel) },
                )
            }

            if (filteredImportedChannels.size > visibleLimit) {
                item(key = "import_load_more_channels") {
                    OutlinedButton(
                        onClick = { visibleLimit += 80 },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("Mostrar mais canais (${filteredImportedChannels.size - visibleLimit} restantes)")
                    }
                }
            }
        }

        if (sources.isNotEmpty()) {
            item(key = "section_user_sources") {
                Text(
                    text = "Fontes importadas (${sources.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(sources, key = { it.id }) { source ->
                SourceCard(
                    source = source,
                    sectionBadge = null,
                    isRefreshing = refreshingSourceId == source.id,
                    onOpen = { onOpenSource(source.id) },
                    onRefresh = { onRefreshSource(source.id) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(source, enabled) },
                    onDelete = { onDeleteSource(source.id) },
                )
            }
        }
    }
}

@Composable
private fun ImportChannelTriageCard(
    channel: ChannelEntity,
    isTesting: Boolean,
    customPlaylists: List<CustomPlaylistEntity>,
    activeTargetPlaylist: CustomPlaylistEntity?,
    onTest: () -> Unit,
    onPreview: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onRequestCreatePlaylistForChannel: () -> Unit,
    onRemove: () -> Unit,
) {
    var showPlaylistMenu by remember { mutableStateOf(false) }

    val (statusLabel, statusColor) =
        when (channel.status) {
            ChannelStatus.ONLINE ->
                (channel.latencyMs?.let { "ONLINE ${it}ms" } ?: "ONLINE") to StatusOnline
            ChannelStatus.OFFLINE -> "OFFLINE" to StatusOffline
            ChannelStatus.UNVERIFIABLE -> "VERIFICAR NO PLAYER" to StatusUnverifiable
            ChannelStatus.UNCHECKED -> "PENDENTE" to TextSecondary
        }

    Surface(
        color = CardElevated,
        shape = RoundedCornerShape(14.dp),
        border =
            BorderStroke(
                1.dp,
                when {
                    channel.curationStatus == CurationStatus.ADDED -> StatusOnline.copy(alpha = 0.55f)
                    channel.status == ChannelStatus.OFFLINE -> StatusOffline.copy(alpha = 0.4f)
                    else -> CinemaBorder
                },
            ),
        modifier = Modifier.fillMaxWidth().testTag("import_channel_card_${channel.id}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = channel.groupTitle.ifBlank { "Sem categoria" },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (channel.curationStatus == CurationStatus.ADDED) {
                    Surface(
                        color = StatusOnline.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "APROVADO",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusOnline,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }

                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }

            if (channel.status == ChannelStatus.OFFLINE && channel.statusReason.isNotBlank()) {
                Text(
                    text = channel.statusReason,
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusOffline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onTest,
                    enabled = !isTesting,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(48.dp).tvFocusRing().testTag("import_test_channel_${channel.id}"),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ElectricCyan)
                    } else {
                        Icon(AppIcons.Speed, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(if (isTesting) "..." else "Testar", color = ElectricCyan, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onPreview,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f).height(48.dp).tvFocusRing().testTag("import_preview_channel_${channel.id}"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("Assistir", color = TextPrimary, maxLines = 1)
                }

                Box(modifier = Modifier.weight(1.25f)) {
                    Button(
                        onClick = {
                            when {
                                customPlaylists.isEmpty() -> onRequestCreatePlaylistForChannel()
                                customPlaylists.size == 1 -> onAddToPlaylist(customPlaylists.first().id)
                                activeTargetPlaylist != null -> showPlaylistMenu = true
                                else -> showPlaylistMenu = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusOnline, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).tvFocusRing().testTag("import_add_channel_${channel.id}"),
                    ) {
                        Icon(AppIcons.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text =
                                if (activeTargetPlaylist != null && customPlaylists.size == 1) "+ ${activeTargetPlaylist.name}"
                                else "+ Playlist",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    DropdownMenu(
                        expanded = showPlaylistMenu,
                        onDismissRequest = { showPlaylistMenu = false },
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)),
                    ) {
                        customPlaylists.forEach { pl ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = pl.name,
                                        fontWeight = if (pl.id == activeTargetPlaylist?.id) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    showPlaylistMenu = false
                                    onAddToPlaylist(pl.id)
                                },
                                modifier = Modifier.testTag("import_pick_playlist_${pl.id}"),
                            )
                        }
                        HorizontalDivider(color = CinemaBorder)
                        DropdownMenuItem(
                            text = { Text("+ Criar nova playlist", color = ElectricCyan, fontWeight = FontWeight.Bold) },
                            onClick = {
                                showPlaylistMenu = false
                                onRequestCreatePlaylistForChannel()
                            },
                        )
                    }
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.tvFocusRing().testTag("import_remove_channel_${channel.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Remover canal",
                        tint = StatusOffline,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceCard(
    source: PlaylistSourceEntity,
    sectionBadge: PlaylistLanguageSection?,
    isRefreshing: Boolean,
    onOpen: () -> Unit,
    onRefresh: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val dateLabel =
        remember(source.lastUpdatedAt) {
            SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(source.lastUpdatedAt))
        }

    Surface(
        color = CardElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (sectionBadge != null) {
                            val badgeColor =
                                if (sectionBadge == PlaylistLanguageSection.PORTUGUESE) StatusOnline else ElectricCyan
                            Surface(
                                color = badgeColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = sectionBadge.shortBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = source.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Text(
                        text =
                            if (source.channelCount > 0) "${source.channelCount} canais • Atualizada $dateLabel"
                            else "Pronta para carregar • Toque em Carregar canais",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (source.channelCount > 0) TextSecondary else ElectricCyan,
                    )
                    if (!source.sourceUrl.isNullOrBlank()) {
                        Text(
                            text = source.sourceUrl,
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!source.lastError.isNullOrBlank()) {
                        Text(
                            text = source.lastError,
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusOffline,
                        )
                    }
                }

                Row {
                    if (!source.sourceUrl.isNullOrBlank()) {
                        IconButton(
                            onClick = onRefresh,
                            enabled = !isRefreshing,
                            modifier = Modifier.tvFocusRing(),
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = "Atualizar agora", tint = ElectricCyan)
                            }
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.tvFocusRing(),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remover fonte", tint = StatusOffline)
                    }
                }
            }

            if (!source.sourceUrl.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(AppIcons.Sync, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Atualização automática (${source.updateIntervalHours}h)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Switch(
                        checked = source.autoUpdate,
                        onCheckedChange = onToggleAutoUpdate,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                if (source.channelCount == 0 && !source.sourceUrl.isNullOrBlank()) {
                    FilledTonalButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        modifier = Modifier.tvFocusRing().testTag("load_source_channels_${source.id}"),
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(AppIcons.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRefreshing) "Carregando..." else "Carregar canais")
                    }
                }
                OutlinedButton(
                    onClick = onOpen,
                    modifier = Modifier.tvFocusRing().testTag("open_source_curation_${source.id}"),
                ) {
                    Icon(AppIcons.FeaturedPlayList, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir e catalogar")
                }
            }
        }
    }
}
