package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ContentEntity
import com.example.data.local.CurationJobEntity
import com.example.data.local.ExportSnapshotEntity
import com.example.data.local.ServerEntity
import com.example.data.local.ServerLogEntity
import com.example.data.local.TriageStreamRow
import com.example.data.model.AudioPreference
import com.example.data.model.CurationJobStatus
import com.example.data.model.DecisionUndoEntry
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus
import com.example.data.model.TriageFilterState
import com.example.domain.LocalServerStatus
import com.example.ui.components.ClipboardHelper
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MonoTextStyle
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TriageViewMode(val label: String) {
    BY_SERVER("Por Servidor"),
    BY_CONTENT("Por Conteúdo"),
}

@Composable
fun TriageSection(
    streams: List<TriageStreamRow>,
    contents: List<ContentEntity>,
    possibleDuplicates: List<ContentEntity>,
    servers: List<ServerEntity>,
    groups: List<String>,
    filterState: TriageFilterState,
    undoStack: List<DecisionUndoEntry>,
    onUpdateFilter: (TriageFilterState) -> Unit,
    onSetDecision: (Long, StreamDecision, String) -> Unit,
    onUndo: () -> Unit,
    onBulkKeepAlive: (Long?) -> Unit,
    onBulkKillDead: (Long?) -> Unit,
    onBulkKillSlowAbove: (Long?, Long) -> Unit,
    onMergeDuplicate: (Long, Long) -> Unit,
    onConfirmDistinct: (Long) -> Unit,
    onSetPreferredServer: (Long, Long?) -> Unit,
    onPlayContent: (Long) -> Unit,
) {
    var viewMode by remember { mutableStateOf(TriageViewMode.BY_SERVER) }
    var showServerMenu by remember { mutableStateOf(false) }
    var showGroupMenu by remember { mutableStateOf(false) }
    var maxLatencyText by remember(filterState.maxLatencyCutMs) {
        mutableStateOf(filterState.maxLatencyCutMs.toString())
    }
    val streamsByContent = remember(streams) { streams.groupBy { it.contentId } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("triage_lazy_list"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TriageViewMode.entries.forEach { mode ->
                    FilterChip(
                        selected = viewMode == mode,
                        onClick = { viewMode = mode },
                        label = { Text(mode.label) },
                        modifier = Modifier.testTag("triage_mode_${mode.name.lowercase()}"),
                    )
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    onClick = onUndo,
                    enabled = undoStack.isNotEmpty(),
                    modifier = Modifier.height(48.dp).testTag("triage_undo_button"),
                ) {
                    Icon(AppIcons.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Desfazer (${undoStack.size})")
                }
            }
        }

        item {
            OutlinedTextField(
                value = filterState.searchQuery,
                onValueChange = { onUpdateFilter(filterState.copy(searchQuery = it)) },
                label = { Text("Buscar título ou canal...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("triage_search_input"),
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    val srvLabel =
                        servers.firstOrNull { it.id == filterState.serverId }?.label ?: "Todos servidores"
                    FilterChip(
                        selected = filterState.serverId != null,
                        onClick = { showServerMenu = true },
                        label = { Text(srvLabel) },
                        modifier = Modifier.testTag("triage_server_filter"),
                    )
                    DropdownMenu(expanded = showServerMenu, onDismissRequest = { showServerMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Todos servidores") },
                            onClick = {
                                onUpdateFilter(filterState.copy(serverId = null))
                                showServerMenu = false
                            },
                        )
                        servers.forEach { srv ->
                            DropdownMenuItem(
                                text = { Text(srv.label) },
                                onClick = {
                                    onUpdateFilter(filterState.copy(serverId = srv.id))
                                    showServerMenu = false
                                },
                            )
                        }
                    }
                }

                Box {
                    FilterChip(
                        selected = filterState.groupTitle != null,
                        onClick = { showGroupMenu = true },
                        label = { Text(filterState.groupTitle ?: "Todos grupos") },
                    )
                    DropdownMenu(expanded = showGroupMenu, onDismissRequest = { showGroupMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Todos grupos") },
                            onClick = {
                                onUpdateFilter(filterState.copy(groupTitle = null))
                                showGroupMenu = false
                            },
                        )
                        groups.take(40).forEach { grp ->
                            DropdownMenuItem(
                                text = { Text(grp) },
                                onClick = {
                                    onUpdateFilter(filterState.copy(groupTitle = grp))
                                    showGroupMenu = false
                                },
                            )
                        }
                    }
                }

                StreamStatus.entries.forEach { st ->
                    FilterChip(
                        selected = filterState.status == st,
                        onClick = {
                            onUpdateFilter(filterState.copy(status = if (filterState.status == st) null else st))
                        },
                        label = { Text(st.label) },
                        modifier = Modifier.testTag("triage_status_${st.wire}"),
                    )
                }

                FilterChip(
                    selected = filterState.minHeight == 1080,
                    onClick = {
                        onUpdateFilter(filterState.copy(minHeight = if (filterState.minHeight == 1080) null else 1080))
                    },
                    label = { Text("1080p+") },
                )
            }
        }

        if (viewMode == TriageViewMode.BY_SERVER) {
            item {
                Surface(color = SlateSurfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Ações em lote explícitas (nunca automáticas)",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { onBulkKeepAlive(filterState.serverId) },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("bulk_keep_alive_button"),
                            ) {
                                Text("Manter vivos", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onBulkKillDead(filterState.serverId) },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("bulk_kill_dead_button"),
                            ) {
                                Text("Cortar mortos", maxLines = 1)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = maxLatencyText,
                                onValueChange = { maxLatencyText = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Latência máx (ms)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    val cutoff = maxLatencyText.toLongOrNull()?.coerceAtLeast(100L) ?: 2500L
                                    onBulkKillSlowAbove(filterState.serverId, cutoff)
                                },
                                modifier = Modifier.height(48.dp).testTag("bulk_kill_slow_button"),
                            ) {
                                Text("Cortar > ms")
                            }
                        }
                    }
                }
            }

            if (streams.isEmpty()) {
                item {
                    EmptyTriageCard("Nenhum stream encontrado com os filtros atuais.")
                }
            } else {
                items(streams, key = { it.streamId }) { row ->
                    TriageStreamCard(
                        row = row,
                        onSetDecision = { dec -> onSetDecision(row.streamId, dec, row.contentTitle) },
                        onPlay = { onPlayContent(row.contentId) },
                    )
                }
            }
        } else {
            if (possibleDuplicates.isNotEmpty()) {
                item {
                    Surface(
                        color = StatusUnverifiable.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusUnverifiable.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().testTag("duplicate_review_panel"),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Possíveis duplicatas para revisão humana (${possibleDuplicates.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusUnverifiable,
                                fontWeight = FontWeight.Bold,
                            )
                            possibleDuplicates.take(10).forEach { dup ->
                                val targetId = dup.possibleDuplicateOf ?: 0L
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dup.title, color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                                        Text(dup.matchReason, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (targetId > 0L) {
                                        TextButton(onClick = { onMergeDuplicate(dup.id, targetId) }) {
                                            Text("Mesclar")
                                        }
                                    }
                                    TextButton(onClick = { onConfirmDistinct(dup.id) }) {
                                        Text("São distintos")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val groupedContents =
                contents.filter { c -> streamsByContent.containsKey(c.id) || filterState.searchQuery.isBlank() }
            if (groupedContents.isEmpty()) {
                item { EmptyTriageCard("Nenhum conteúdo agrupado ainda. Ingira um servidor primeiro.") }
            } else {
                items(groupedContents, key = { it.id }) { content ->
                    val contentStreams = streamsByContent[content.id].orEmpty().sortedByDescending { it.score }
                    TriageContentGroupCard(
                        content = content,
                        streams = contentStreams,
                        onSetDecision = { streamId, dec -> onSetDecision(streamId, dec, content.title) },
                        onPinPreferred = { serverId -> onSetPreferredServer(content.id, serverId) },
                        onPlay = { onPlayContent(content.id) },
                    )
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TriageStreamCard(
    row: TriageStreamRow,
    onSetDecision: (StreamDecision) -> Unit,
    onPlay: () -> Unit,
) {
    val statusColor =
        when (row.status) {
            StreamStatus.OK -> StatusOnline
            StreamStatus.SLOW -> StatusUnverifiable
            StreamStatus.DEAD -> StatusOffline
            StreamStatus.UNCHECKED -> TextSecondary
        }

    Surface(
        color = CardElevated,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("triage_stream_card_${row.streamId}"),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.contentTitle + (row.season?.let { s -> " S${s.toString().padStart(2, '0')}E${(row.episode ?: 1).toString().padStart(2, '0')}" } ?: ""),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${row.serverLabel} • ${row.groupTitle.ifBlank { row.contentKind.label }} • ${row.height ?: "?"}p • ${row.latencyMs ?: "-"} ms • Score ${row.score.toInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }
                IconButton(onClick = onPlay, modifier = Modifier.testTag("triage_play_content_${row.contentId}")) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Reproduzir", tint = ElectricCyan)
                }
            }
            if (row.scoreReason.isNotBlank()) {
                Text(row.scoreReason, style = MonoTextStyle, color = TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                StreamDecision.entries.forEach { dec ->
                    val selected = row.decision == dec
                    FilterChip(
                        selected = selected,
                        onClick = { onSetDecision(dec) },
                        label = { Text(dec.label) },
                        modifier = Modifier.weight(1f).testTag("decision_${dec.wire}_${row.streamId}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun TriageContentGroupCard(
    content: ContentEntity,
    streams: List<TriageStreamRow>,
    onSetDecision: (Long, StreamDecision) -> Unit,
    onPinPreferred: (Long?) -> Unit,
    onPlay: () -> Unit,
) {
    Surface(
        color = CardElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("triage_content_card_${content.id}"),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = content.title + (content.year?.let { " ($it)" } ?: ""),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${content.kind.label} • ${streams.size} fonte(s) • ${content.matchReason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
                Button(
                    onClick = onPlay,
                    enabled = streams.isNotEmpty(),
                    modifier = Modifier.height(48.dp).testTag("content_play_button_${content.id}"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Assistir")
                }
            }

            streams.forEach { s ->
                val isPinned = content.preferredServerId == s.serverId
                Surface(color = SlateSurfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${s.serverLabel} (${s.status.label})",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (s.status == StreamStatus.OK) StatusOnline else TextPrimary,
                            )
                            Text(
                                text = "${s.height ?: "?"}p • ${s.bitrateKbps ?: "?"} kbps • ${s.latencyMs ?: "-"} ms • Score ${s.score.toInt()} (${s.decision.label})",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                        IconButton(
                            onClick = { onPinPreferred(if (isPinned) null else s.serverId) },
                            modifier = Modifier.testTag("pin_server_${content.id}_${s.serverId}"),
                        ) {
                            Icon(
                                AppIcons.PushPin,
                                contentDescription = if (isPinned) "Remover preferência" else "Preferir este servidor",
                                tint = if (isPinned) ElectricCyan else TextSecondary,
                            )
                        }
                        IconButton(onClick = { onSetDecision(s.streamId, StreamDecision.KEEP) }) {
                            Icon(Icons.Filled.Check, contentDescription = "Manter", tint = StatusOnline)
                        }
                        IconButton(onClick = { onSetDecision(s.streamId, StreamDecision.KILL) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Cortar", tint = StatusOffline)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExportSection(
    localServerStatus: LocalServerStatus,
    snapshots: List<ExportSnapshotEntity>,
    onToggleLocalServer: (Boolean) -> Unit,
    onToggleLan: (Boolean) -> Unit,
    onExportM3uToUri: (android.net.Uri, Boolean) -> Unit,
    onExportJsonToUri: (android.net.Uri, Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    var includeDead by remember { mutableStateOf(false) }

    val m3uLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
            if (uri != null) onExportM3uToUri(uri, includeDead)
        }
    val jsonLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) onExportJsonToUri(uri, includeDead)
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("export_lazy_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(color = CardElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Saídas Curadas (M3U, JSON & Xtream Virtual)",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Exporta KEEP e AUTO+OK deduplicados por canonical_key (maior score).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Incluir streams DEAD na exportação", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = includeDead, onCheckedChange = { includeDead = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { m3uLauncher.launch("minhatv_curado.m3u") },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_curated_m3u_button"),
                        ) {
                            Text("Exportar M3U", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { jsonLauncher.launch("minhatv_curado.json") },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("export_curated_json_button"),
                        ) {
                            Text("Exportar JSON", maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            Surface(color = CardElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Servidor Local (Loopback / LAN)", style = MaterialTheme.typography.titleSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                        Switch(checked = localServerStatus.isRunning, onCheckedChange = onToggleLocalServer)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Expor na rede local (LAN)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Switch(checked = localServerStatus.allowLan, onCheckedChange = onToggleLan)
                    }
                    if (localServerStatus.isRunning) {
                        val urls =
                            listOf(
                                "M3U Curado" to localServerStatus.curatedM3uUrl(),
                                "JSON Interno" to localServerStatus.curatedJsonUrl(),
                                "Xtream Virtual (player_api.php)" to localServerStatus.xtreamApiUrl(),
                            )
                        urls.forEach { (label, url) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    Text(url, style = MonoTextStyle, color = TextPrimary)
                                }
                                IconButton(onClick = {
                                    ClipboardHelper.copyText(context, label, url)
                                    onToast("URL copiada!")
                                }) {
                                    Icon(AppIcons.ContentCopy, contentDescription = "Copiar $label", tint = ElectricCyan)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Snapshots recentes (${snapshots.size})",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
            )
        }
        items(snapshots, key = { it.id }) { snap ->
            Surface(color = CardElevated, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("${snap.format} • ${snap.title} (${snap.itemCount} itens)", color = TextPrimary, style = MaterialTheme.typography.labelLarge)
                    Text(snap.payloadSummary, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun DiagnosticsSection(
    jobs: List<CurationJobEntity>,
    logs: List<ServerLogEntity>,
    schemaVersions: List<com.example.data.local.SchemaVersionEntity> = emptyList(),
    lastMigrationReport: String = "",
    minScoreFloor: Double,
    audioPreference: AudioPreference,
    maxStorageMb: Int,
    openSubtitlesKey: String,
    onProbeAllServers: () -> Unit,
    onPauseJob: (Long) -> Unit,
    onResumeJob: (Long) -> Unit,
    onCancelJob: (Long) -> Unit,
    onSaveScoreFloor: (Double) -> Unit,
    onSaveAudioPreference: (AudioPreference) -> Unit,
    onSaveMaxStorageMb: (Int) -> Unit,
    onSaveOpenSubtitlesKey: (String) -> Unit,
    onPruneDeadStreams: (Int) -> Unit,
    onRunMigrationDryRun: () -> Unit = {},
    onClearLogs: () -> Unit,
) {
    var floorSlider by remember(minScoreFloor) { mutableFloatStateOf(minScoreFloor.toFloat()) }
    var storageText by remember(maxStorageMb) { mutableStateOf(maxStorageMb.toString()) }
    var osKeyText by remember(openSubtitlesKey) { mutableStateOf(openSubtitlesKey) }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale("pt", "BR")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("diagnostics_lazy_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(color = CardElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Jobs e Verificação", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = onProbeAllServers,
                            modifier = Modifier.height(48.dp).testTag("probe_all_servers_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Verificar todos")
                        }
                    }

                    if (jobs.isEmpty()) {
                        Text("Nenhum job executado ainda.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        jobs.take(15).forEach { job ->
                            Surface(color = SlateSurfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "${job.jobType.label} • ${job.status.label} (${job.processedItems}/${job.totalItems})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                        )
                                        Row {
                                            if (job.status == CurationJobStatus.RUNNING) {
                                                TextButton(onClick = { onPauseJob(job.id) }) { Text("Pausar") }
                                            }
                                            if (job.status == CurationJobStatus.PAUSED || job.status == CurationJobStatus.QUEUED) {
                                                TextButton(onClick = { onResumeJob(job.id) }) { Text("Retomar") }
                                            }
                                            if (job.status == CurationJobStatus.RUNNING || job.status == CurationJobStatus.PAUSED) {
                                                TextButton(onClick = { onCancelJob(job.id) }) { Text("Cancelar", color = StatusOffline) }
                                            }
                                        }
                                    }
                                    if (job.totalItems > 0) {
                                        val pct = (job.processedItems.toFloat() / job.totalItems.toFloat()).coerceIn(0f, 1f)
                                        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth(), color = ElectricCyan)
                                    }
                                    job.lastError?.takeIf { it.isNotBlank() }?.let { err ->
                                        Text(err, style = MaterialTheme.typography.labelSmall, color = StatusUnverifiable)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(color = CardElevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Preferências & Manutenção", style = MaterialTheme.typography.titleSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                    Text("Piso mínimo de score do servidor: ${floorSlider.toInt()}", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = floorSlider,
                        onValueChange = { floorSlider = it },
                        valueRange = 0f..90f,
                        onValueChangeFinished = { onSaveScoreFloor(floorSlider.toDouble()) },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        AudioPreference.entries.forEach { pref ->
                            FilterChip(
                                selected = audioPreference == pref,
                                onClick = { onSaveAudioPreference(pref) },
                                label = { Text(pref.label) },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = storageText,
                            onValueChange = { storageText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Limite cache/BD (MB)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { onSaveMaxStorageMb(storageText.toIntOrNull() ?: 250) },
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Salvar")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = osKeyText,
                            onValueChange = { osKeyText = it },
                            label = { Text("Chave OpenSubtitles (opcional)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { onSaveOpenSubtitlesKey(osKeyText) },
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Salvar")
                        }
                    }
                    OutlinedButton(
                        onClick = { onPruneDeadStreams(7) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("prune_dead_button"),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Podar streams DEAD (+7 dias) e órfãos")
                    }
                    OutlinedButton(
                        onClick = onRunMigrationDryRun,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("migration_dry_run_button"),
                    ) {
                        Text("Simular migração do banco (Dry-Run)")
                    }
                    if (lastMigrationReport.isNotBlank()) {
                        Surface(color = SlateSurfaceVariant, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(lastMigrationReport, style = MonoTextStyle, color = TextPrimary, modifier = Modifier.padding(10.dp))
                        }
                    }
                    schemaVersions.firstOrNull()?.let { sv ->
                        Text(
                            text = "Schema atual: v${sv.version} • Aplicado em ${dateFmt.format(Date(sv.appliedAt))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                        )
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("Log rotativo de servidores (${logs.size})", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClearLogs) { Text("Limpar logs") }
            }
        }
        items(logs.take(60), key = { it.id }) { log ->
            Surface(color = CardElevated, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = "[${log.level}] ${dateFmt.format(Date(log.createdAt))} • ${log.message}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (log.level == "ERROR") StatusOffline else TextPrimary,
                    )
                    if (log.detail.isNotBlank()) {
                        Text(log.detail, style = MonoTextStyle, color = TextSecondary)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun EmptyTriageCard(text: String) {
    Surface(color = CardElevated, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary, modifier = Modifier.padding(20.dp))
    }
}
