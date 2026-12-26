package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ServerEntity
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun RecommendedSourcesSection(
    presets: List<ServerEntity>,
    onAdoptPreset: (Long) -> Unit,
    onAdoptAllByTag: (String) -> Unit,
    onConfigureDebridForPreset: (ServerEntity) -> Unit,
    onUnlinkPreset: (Long) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }

    val allTags =
        remember(presets) {
            presets
                .flatMap { it.presetTags.split(',') }
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        }

    val filtered =
        remember(presets, searchQuery, selectedTag) {
            val q = searchQuery.trim().lowercase()
            presets.filter { srv ->
                val matchesTag =
                    selectedTag == null ||
                        srv.presetTags.split(',').any { it.trim().equals(selectedTag, ignoreCase = true) }
                val matchesQuery =
                    q.isEmpty() ||
                        srv.label.contains(q, ignoreCase = true) ||
                        srv.presetNote.contains(q, ignoreCase = true) ||
                        srv.presetTags.contains(q, ignoreCase = true)
                matchesTag && matchesQuery
            }
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("recommended_sources_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Fontes recomendadas (${filtered.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Catálogo versionado em asset JSON. Servidores cadastrados por você nunca são sobrescritos.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Buscar fonte recomendada...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("recommended_search_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = selectedTag == null,
                        onClick = { selectedTag = null },
                        label = { Text("Todas tags") },
                        modifier = Modifier.testTag("recommended_tag_all"),
                    )
                    allTags.forEach { tag ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = { selectedTag = if (selectedTag == tag) null else tag },
                            label = { Text(tag) },
                            modifier = Modifier.testTag("recommended_tag_$tag"),
                        )
                    }
                }
                if (selectedTag != null) {
                    Button(
                        onClick = { onAdoptAllByTag(selectedTag.orEmpty()) },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBg),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("adopt_all_tag_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Adicionar todos da tag \"$selectedTag\"", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(color = CardElevated, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Nenhuma fonte recomendada encontrada para esse filtro.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { srv ->
                RecommendedPresetCard(
                    server = srv,
                    onAdopt = {
                        if (srv.needsDebrid) onConfigureDebridForPreset(srv)
                        else onAdoptPreset(srv.id)
                    },
                    onUnlink = { onUnlinkPreset(srv.id) },
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun RecommendedPresetCard(
    server: ServerEntity,
    onAdopt: () -> Unit,
    onUnlink: () -> Unit,
) {
    val tags = remember(server.presetTags) { server.presetTags.split(',').map { it.trim() }.filter { it.isNotBlank() } }
    Surface(
        color = CardElevated,
        shape = RoundedCornerShape(14.dp),
        border =
            BorderStroke(
                1.dp,
                when {
                    server.presetObsolete -> StatusOffline.copy(alpha = 0.4f)
                    server.userAdopted -> StatusOnline.copy(alpha = 0.4f)
                    else -> ElectricCyan.copy(alpha = 0.2f)
                },
            ),
        modifier = Modifier.fillMaxWidth().testTag("preset_card_${server.presetId ?: server.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(color = ElectricCyan.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = server.kind.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
                if (server.needsDebrid) {
                    Surface(color = StatusUnverifiable.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = "EXIGE DEBRID",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusUnverifiable,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
                if (server.presetObsolete) {
                    Surface(color = StatusOffline.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = "OBSOLETO",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusOffline,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Text(
                text = server.label,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (server.presetNote.isNotBlank()) {
                Text(server.presetNote, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            if (tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { t ->
                        Surface(color = SlateSurfaceVariant, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "#$t",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (server.userAdopted) {
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Adicionado")
                    }
                    IconButton(
                        onClick = onUnlink,
                        modifier = Modifier.testTag("unlink_preset_${server.presetId ?: server.id}"),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remover vínculo", tint = StatusOffline)
                    }
                } else {
                    Button(
                        onClick = onAdopt,
                        enabled = !server.presetObsolete,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBg),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("adopt_preset_${server.presetId ?: server.id}"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (server.needsDebrid) "Configurar com Debrid" else "Adicionar",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
