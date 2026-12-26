package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.repository.TmdbItem
import com.example.data.repository.TmdbMediaType
import com.example.data.repository.WatchProvidersResult
import com.example.ui.components.tvFocusRing
import com.example.ui.theme.CardElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SlateSurfaceVariant
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusUnverifiable
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

enum class CatalogSection(val label: String) {
    TRENDING_MOVIES("Filmes em alta"),
    POPULAR_TV("Séries populares"),
    SEARCH("Pesquisar"),
}

@Composable
fun CatalogScreen(
    isConfigured: Boolean,
    section: CatalogSection,
    searchQuery: String,
    items: List<TmdbItem>,
    isLoading: Boolean,
    errorMessage: String?,
    selectedItem: TmdbItem?,
    watchProviders: WatchProvidersResult?,
    isLoadingProviders: Boolean,
    onSelectSection: (CatalogSection) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectItem: (TmdbItem) -> Unit,
    onDismissItem: () -> Unit,
    onSearchInMyChannels: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(section, isConfigured) {
        if (isConfigured && section != CatalogSection.SEARCH && items.isEmpty() && !isLoading && errorMessage == null) {
            onSelectSection(section)
        }
    }

    selectedItem?.let { item ->
        TmdbDetailDialog(
            item = item,
            watchProviders = watchProviders,
            isLoadingProviders = isLoadingProviders,
            onSearchInMyChannels = {
                onDismissItem()
                onSearchInMyChannels(item.title)
            },
            onDismiss = onDismissItem,
        )
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Catálogo TMDB (pt-BR)",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Text(
                text = "Filmes em alta, séries populares, busca e onde assistir no Brasil.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            CatalogSection.entries.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = section == tab,
                    onClick = { onSelectSection(tab) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = CatalogSection.entries.size),
                    modifier = Modifier.tvFocusRing().testTag("catalog_tab_${tab.name.lowercase()}"),
                    icon = {
                        val icon =
                            when (tab) {
                                CatalogSection.TRENDING_MOVIES -> Icons.Filled.Whatshot
                                CatalogSection.POPULAR_TV -> Icons.Filled.Tv
                                CatalogSection.SEARCH -> Icons.Filled.Search
                            }
                        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                ) {
                    Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (section == CatalogSection.SEARCH) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Pesquisar filme ou série por nome...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Limpar")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("tmdb_search_input"),
                )
                Button(
                    onClick = onSubmitSearch,
                    enabled = searchQuery.isNotBlank() && !isLoading,
                    modifier = Modifier.height(52.dp).tvFocusRing().testTag("tmdb_search_button"),
                ) {
                    Text("Buscar")
                }
            }
        }

        if (!isConfigured) {
            Surface(
                color = SlateSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Configure a chave TMDB_API_KEY",
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricCyan,
                    )
                    Text(
                        text = "Para carregar filmes em alta, séries populares, pesquisa e streaming no Brasil em pt-BR, adicione sua chave TMDB_API_KEY no painel Secrets do AI Studio.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        } else if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ElectricCyan)
            }
        } else if (!errorMessage.isNullOrBlank()) {
            Surface(
                color = StatusOffline.copy(alpha = 0.14f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Erro ao consultar TMDB",
                        style = MaterialTheme.typography.titleSmall,
                        color = StatusOffline,
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                    )
                    OutlinedButton(onClick = { onSelectSection(section) }) {
                        Text("Tentar novamente")
                    }
                }
            }
        } else if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text =
                        if (section == CatalogSection.SEARCH) "Digite o nome de um filme ou série para pesquisar."
                        else "Nenhum título encontrado.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                contentPadding = PaddingValues(bottom = 80.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().testTag("tmdb_grid"),
            ) {
                items(items, key = { "${it.mediaType.name}_${it.id}" }) { item ->
                    TmdbCard(item = item, onClick = { onSelectItem(item) })
                }
            }
        }
    }
}

@Composable
private fun TmdbCard(
    item: TmdbItem,
    onClick: () -> Unit,
) {
    Surface(
        color = SlateSurface,
        shape = RoundedCornerShape(14.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .tvFocusRing(RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick),
    ) {
        Column {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .background(CardElevated),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (item.mediaType == TmdbMediaType.MOVIE) Icons.Filled.Movie else Icons.Filled.Tv,
                    contentDescription = null,
                    tint = ElectricCyan.copy(alpha = 0.45f),
                    modifier = Modifier.size(36.dp),
                )
                if (!item.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Surface(
                    color = SlateSurface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = StatusUnverifiable,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f", item.voteAverage),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.mediaType.label}${if (item.releaseDate.length >= 4) " • ${item.releaseDate.take(4)}" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun TmdbDetailDialog(
    item: TmdbItem,
    watchProviders: WatchProvidersResult?,
    isLoadingProviders: Boolean,
    onSearchInMyChannels: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = item.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${item.mediaType.label} • Nota ${String.format(Locale.US, "%.1f", item.voteAverage)}${if (item.releaseDate.isNotBlank()) " • ${item.releaseDate}" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan,
                )
                Text(
                    text = item.overview,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )

                Text(
                    text = "Onde assistir no Brasil",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                )

                if (isLoadingProviders) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Buscando provedores no Brasil...", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (watchProviders == null || watchProviders.providers.isEmpty()) {
                    Text(
                        text = "Nenhum provedor de streaming no Brasil informado no TMDB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        watchProviders.providers.take(10).forEach { prov ->
                            Surface(
                                color = SlateSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (!prov.logoUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = prov.logoUrl,
                                            contentDescription = prov.name,
                                            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
                                        )
                                    }
                                    Column {
                                        Text(prov.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                        Text(prov.category, style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onSearchInMyChannels) {
                Icon(Icons.Filled.LiveTv, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Buscar nos meus canais")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        },
    )
}
