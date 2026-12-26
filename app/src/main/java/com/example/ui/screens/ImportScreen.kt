package com.example.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.icons.AppIcons
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PlaylistSourceEntity
import com.example.data.model.SecurityLevel
import com.example.data.repository.ImportSummary
import com.example.domain.LinkSecurityAnalyzer
import com.example.ui.components.SecurityBadge
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SecurityDanger
import com.example.ui.theme.SecuritySafe
import com.example.ui.theme.SecurityWarning
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ImportMode(val label: String) {
    URL("Link"),
    FILE("Arquivo"),
    TEXT("Colar texto"),
}

@Composable
fun ImportScreen(
    sources: List<PlaylistSourceEntity>,
    isImporting: Boolean,
    refreshingSourceId: Long?,
    lastImportSummary: ImportSummary?,
    onImportUrl: (
        url: String,
        sourceName: String,
        autoUpdate: Boolean,
        intervalHours: Int,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
    ) -> Unit,
    onImportFile: (
        uri: android.net.Uri,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
    ) -> Unit,
    onImportText: (
        rawText: String,
        sourceName: String,
        replaceExisting: Boolean,
        skipDangerous: Boolean,
    ) -> Unit,
    onRefreshSource: (Long) -> Unit,
    onToggleAutoUpdate: (PlaylistSourceEntity, Boolean) -> Unit,
    onDeleteSource: (Long) -> Unit,
    onOpenSource: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(ImportMode.URL) }
    var urlInput by remember { mutableStateOf("") }
    var sourceNameInput by remember { mutableStateOf("") }
    var pastedText by remember { mutableStateOf("") }
    var autoUpdate by remember { mutableStateOf(true) }
    var updateIntervalHours by remember { mutableIntStateOf(12) }
    var replaceExisting by remember { mutableStateOf(false) }
    var skipDangerousLinks by remember { mutableStateOf(true) }

    val urlSecurityReport =
        remember(urlInput) {
            if (urlInput.isBlank()) null else LinkSecurityAnalyzer.analyzeUrl(urlInput)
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
                )
            }
        }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("import_screen_list"),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Importar Playlist IPTV",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                Text(
                    text = "O app não vem com canais embutidos. Suas listas e verificações ficam salvas apenas no aparelho.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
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
                                }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                    ) {
                        Text(item.label, maxLines = 1)
                    }
                }
            }
        }

        item {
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
                            text = "${lastImportSummary.importedCount} canais carregados • ${lastImportSummary.warningCount} com alerta • ${lastImportSummary.blockedDangerCount} bloqueados por risco.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                }
            }
        }

        if (sources.isNotEmpty()) {
            item {
                Text(
                    text = "Fontes salvas (${sources.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            items(sources, key = { it.id }) { source ->
                SourceCard(
                    source = source,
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
private fun SourceCard(
    source: PlaylistSourceEntity,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${source.channelCount} canais • Atualizada $dateLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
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
                horizontalArrangement = Arrangement.End,
            ) {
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
