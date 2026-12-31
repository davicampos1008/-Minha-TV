package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.domain.AdultContentDetector
import com.example.domain.LanguageFilterOption
import com.example.domain.WatchMediaCategory
import com.example.domain.WatchMediaItem
import com.example.ui.icons.AppIcons
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.TextPrimary

enum class ProSearchQualityFilter(val label: String) {
    ALL("Todas Qualidades"),
    UHD_4K("4K UHD"),
    FHD_1080("Full HD"),
    HD_720("HD 720p"),
}

enum class ProSearchYearFilter(val label: String) {
    ALL("Todos os Anos"),
    NEW_2025_PLUS("2025+"),
    RECENT_2020_2024("2020–2024"),
    MODERN_2010_2019("2010–2019"),
    CLASSICS("Clássicos (<2010)"),
}

enum class ProSearchSort(val label: String) {
    RELEVANCE("Relevância"),
    QUALITY("Melhor Qualidade"),
    NEWEST("Lançamentos"),
    ALPHA("A–Z"),
}

data class ProSearchFilterState(
    val category: WatchMediaCategory? = null,
    val subdivision: String? = null,
    val quality: ProSearchQualityFilter = ProSearchQualityFilter.ALL,
    val language: LanguageFilterOption = LanguageFilterOption.ALL,
    val yearRange: ProSearchYearFilter = ProSearchYearFilter.ALL,
    val onlyFunctional: Boolean = false,
    val sort: ProSearchSort = ProSearchSort.RELEVANCE,
) {
    val activeCount: Int
        get() {
            var c = 0
            if (category != null) c++
            if (!subdivision.isNullOrBlank()) c++
            if (quality != ProSearchQualityFilter.ALL) c++
            if (language != LanguageFilterOption.ALL) c++
            if (yearRange != ProSearchYearFilter.ALL) c++
            if (onlyFunctional) c++
            if (sort != ProSearchSort.RELEVANCE) c++
            return c
        }
}

object ProSearchFilterEngine {
    fun filterItems(
        allItems: List<WatchMediaItem>,
        query: String,
        filter: ProSearchFilterState,
        hideAdultInSearch: Boolean = false,
    ): List<WatchMediaItem> {
        val q = query.trim().lowercase()
        val filtered =
            allItems.filter { item ->
                if (hideAdultInSearch && AdultContentDetector.isAdultItem(item)) return@filter false
                if (filter.category != null && item.category != filter.category) return@filter false
                if (!filter.subdivision.isNullOrBlank() && !item.effectiveSubdivision.equals(filter.subdivision, ignoreCase = true)) {
                    return@filter false
                }
                if (filter.onlyFunctional && !item.isVerifiedFunctional) return@filter false

                val qualityOk =
                    when (filter.quality) {
                        ProSearchQualityFilter.ALL -> true
                        ProSearchQualityFilter.UHD_4K -> item.qualityBadge.contains("4K", true) || item.qualityBadge.contains("2160", true)
                        ProSearchQualityFilter.FHD_1080 -> item.qualityBadge.contains("FHD", true) || item.qualityBadge.contains("1080", true)
                        ProSearchQualityFilter.HD_720 -> item.qualityBadge.contains("HD", true) || item.qualityBadge.contains("720", true)
                    }
                if (!qualityOk) return@filter false

                val langOk =
                    when (filter.language) {
                        LanguageFilterOption.ALL -> true
                        LanguageFilterOption.PT_AND_SUBTITLED -> item.isPortuguese || item.isSubtitled
                        LanguageFilterOption.PORTUGUESE_ONLY -> item.isPortuguese
                        LanguageFilterOption.SUBTITLED_ONLY -> item.isSubtitled
                        LanguageFilterOption.OTHER_ONLY -> !item.isPortuguese && !item.isSubtitled
                    }
                if (!langOk) return@filter false

                val yearOk =
                    when (filter.yearRange) {
                        ProSearchYearFilter.ALL -> true
                        ProSearchYearFilter.NEW_2025_PLUS -> (item.year ?: 0) >= 2025
                        ProSearchYearFilter.RECENT_2020_2024 -> (item.year ?: 0) in 2020..2024
                        ProSearchYearFilter.MODERN_2010_2019 -> (item.year ?: 0) in 2010..2019
                        ProSearchYearFilter.CLASSICS -> item.year != null && item.year < 2010
                    }
                if (!yearOk) return@filter false

                if (q.isEmpty()) {
                    true
                } else {
                    item.title.lowercase().contains(q) ||
                        item.effectiveSubdivision.lowercase().contains(q) ||
                        item.groupTitle.lowercase().contains(q) ||
                        (item.seriesTitle?.lowercase()?.contains(q) == true) ||
                        (item.year?.toString()?.contains(q) == true) ||
                        item.qualityBadge.lowercase().contains(q) ||
                        item.synopsis.lowercase().contains(q)
                }
            }

        return when (filter.sort) {
            ProSearchSort.RELEVANCE ->
                filtered.sortedWith(
                    compareByDescending<WatchMediaItem> { q.isNotEmpty() && it.title.lowercase().startsWith(q) }
                        .thenByDescending { it.isVerifiedFunctional }
                        .thenByDescending { it.score }
                        .thenBy { it.title.lowercase() }
                )
            ProSearchSort.QUALITY ->
                filtered.sortedWith(
                    compareByDescending<WatchMediaItem> { qualityWeight(it.qualityBadge) }
                        .thenByDescending { it.score }
                )
            ProSearchSort.NEWEST ->
                filtered.sortedWith(
                    compareByDescending<WatchMediaItem> { it.year ?: 0 }
                        .thenByDescending { it.score }
                )
            ProSearchSort.ALPHA ->
                filtered.sortedBy { it.title.lowercase() }
        }
    }

    private fun qualityWeight(badge: String): Int {
        val u = badge.uppercase()
        return when {
            u.contains("4K") || u.contains("2160") || u.contains("UHD") -> 4
            u.contains("FHD") || u.contains("1080") -> 3
            u.contains("HD") || u.contains("720") -> 2
            else -> 1
        }
    }
}

/**
 * YouCine / Netflix / IPTV Pro Search & Multi-Filter experience.
 */
@Composable
fun CinemaSearchAndFilterOverlay(
    playlistName: String,
    allItems: List<WatchMediaItem>,
    query: String,
    parentalLocked: Boolean,
    onQueryChange: (String) -> Unit,
    onPlayItem: (WatchMediaItem) -> Unit,
    onOpenDetail: (WatchMediaItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by remember { mutableStateOf(ProSearchFilterState()) }
    var showAdvancedFilters by remember { mutableStateOf(true) }

    val availableSubdivisions =
        remember(allItems, filter.category) {
            allItems
                .filter { filter.category == null || it.category == filter.category }
                .groupBy { it.effectiveSubdivision }
                .entries
                .sortedByDescending { it.value.size }
                .take(18)
                .map { it.key to it.value.size }
        }

    val results =
        remember(allItems, query, filter) {
            ProSearchFilterEngine.filterItems(
                allItems = allItems,
                query = query,
                filter = filter,
                hideAdultInSearch = false,
            )
        }

    Column(
        modifier = modifier.fillMaxSize().background(CinemaBlack).testTag("pro_search_overlay"),
    ) {
        // Search Header + Filter Toggle
        Surface(color = CinemaSurface, tonalElevation = 0.dp) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text("Buscar filmes, séries, canais, gênero ou ano...", color = SilverMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = NetflixRed) },
                        trailingIcon = {
                            if (query.isNotBlank()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Limpar busca", tint = SilverMuted)
                                }
                            }
                        },
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NetflixRed,
                                unfocusedBorderColor = CinemaBorder,
                                focusedContainerColor = CinemaCard,
                                unfocusedContainerColor = CinemaCard,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                            ),
                        modifier = Modifier.weight(1f).testTag("watch_search_input"),
                    )
                    IconButton(
                        onClick = { showAdvancedFilters = !showAdvancedFilters },
                        modifier = Modifier.testTag("pro_search_toggle_filters_button"),
                    ) {
                        Icon(
                            imageVector = AppIcons.Tune,
                            contentDescription = "Filtros avançados",
                            tint = if (filter.activeCount > 0 || showAdvancedFilters) ElectricCyan else SilverMuted,
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("pro_search_close_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Fechar busca", tint = TextPrimary)
                    }
                }

                // Content-Type Strip (Todos / TV / Filmes / Séries)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProFilterChip(
                        label = "Todos (${allItems.size})",
                        selected = filter.category == null,
                        accent = NetflixRed,
                        testTag = "search_type_all",
                        onClick = { filter = filter.copy(category = null, subdivision = null) },
                    )
                    WatchMediaCategory.entries.forEach { cat ->
                        val count = allItems.count { it.category == cat }
                        ProFilterChip(
                            label = "${cat.label} ($count)",
                            selected = filter.category == cat,
                            accent = NetflixRed,
                            testTag = "search_type_${cat.name.lowercase()}",
                            onClick = { filter = filter.copy(category = cat, subdivision = null) },
                        )
                    }
                }

                if (showAdvancedFilters) {
                    // Category / Genre Strip
                    if (availableSubdivisions.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ProFilterChip(
                                label = "Todas Categorias",
                                selected = filter.subdivision == null,
                                accent = ElectricCyan,
                                testTag = "search_cat_all",
                                onClick = { filter = filter.copy(subdivision = null) },
                            )
                            availableSubdivisions.forEach { (catName, cnt) ->
                                ProFilterChip(
                                    label = "$catName ($cnt)",
                                    selected = filter.subdivision.equals(catName, ignoreCase = true),
                                    accent = ElectricCyan,
                                    testTag = "search_cat_$catName",
                                    onClick = {
                                        filter =
                                            filter.copy(
                                                subdivision = if (filter.subdivision.equals(catName, true)) null else catName,
                                            )
                                    },
                                )
                            }
                        }
                    }

                    // Quality + Language + Year + Functional + Sort Strip
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ProSearchQualityFilter.entries.filter { it != ProSearchQualityFilter.ALL }.forEach { qOpt ->
                            ProFilterChip(
                                label = qOpt.label,
                                selected = filter.quality == qOpt,
                                accent = ElectricCyan,
                                testTag = "search_quality_${qOpt.name.lowercase()}",
                                onClick = {
                                    filter = filter.copy(quality = if (filter.quality == qOpt) ProSearchQualityFilter.ALL else qOpt)
                                },
                            )
                        }
                        listOf(
                            LanguageFilterOption.PT_AND_SUBTITLED,
                            LanguageFilterOption.PORTUGUESE_ONLY,
                            LanguageFilterOption.SUBTITLED_ONLY,
                        ).forEach { lOpt ->
                            ProFilterChip(
                                label = lOpt.shortLabel,
                                selected = filter.language == lOpt,
                                accent = StatusOnline,
                                testTag = "search_lang_${lOpt.name.lowercase()}",
                                onClick = {
                                    filter = filter.copy(language = if (filter.language == lOpt) LanguageFilterOption.ALL else lOpt)
                                },
                            )
                        }
                        ProSearchYearFilter.entries.filter { it != ProSearchYearFilter.ALL }.forEach { yOpt ->
                            ProFilterChip(
                                label = yOpt.label,
                                selected = filter.yearRange == yOpt,
                                accent = Color(0xFFF59E0B),
                                testTag = "search_year_${yOpt.name.lowercase()}",
                                onClick = {
                                    filter = filter.copy(yearRange = if (filter.yearRange == yOpt) ProSearchYearFilter.ALL else yOpt)
                                },
                            )
                        }
                        ProFilterChip(
                            label = "Só funcionais",
                            selected = filter.onlyFunctional,
                            accent = StatusOnline,
                            testTag = "search_only_functional",
                            onClick = { filter = filter.copy(onlyFunctional = !filter.onlyFunctional) },
                        )
                    }

                    // Sort + Result Count + Clear
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ProSearchSort.entries.forEach { sOpt ->
                                ProFilterChip(
                                    label = sOpt.label,
                                    selected = filter.sort == sOpt,
                                    accent = NetflixRed,
                                    testTag = "search_sort_${sOpt.name.lowercase()}",
                                    onClick = { filter = filter.copy(sort = sOpt) },
                                )
                            }
                        }
                        if (filter.activeCount > 0 || query.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    filter = ProSearchFilterState()
                                    onQueryChange("")
                                },
                                modifier = Modifier.testTag("pro_search_clear_filters"),
                            ) {
                                Text("Limpar (${filter.activeCount})", color = NetflixRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Results Summary
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${results.size} resultado(s) em $playlistName",
                color = SilverMuted,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (filter.activeCount > 0) {
                Text(
                    text = "${filter.activeCount} filtro(s) ativo(s)",
                    color = ElectricCyan,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        if (results.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = "Nenhum título encontrado com os filtros selecionados.",
                    color = SilverMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(24.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("pro_search_results_list"),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(results.take(150), key = { it.itemKey }) { item ->
                    val isLockedAdult = parentalLocked && AdultContentDetector.isAdultItem(item)
                    Surface(
                        color = CinemaCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isLockedAdult) NetflixRed.copy(alpha = 0.5f) else CinemaBorder),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDetail(item) }
                                .testTag("search_result_${item.itemKey}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(width = 62.dp, height = 84.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(CinemaSurface),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (item.posterUrl.isNotBlank() && !isLockedAdult) {
                                    AsyncImage(
                                        model = item.posterUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isLockedAdult) AppIcons.Lock else AppIcons.Movie,
                                        contentDescription = null,
                                        tint = if (isLockedAdult) NetflixRed else SilverMuted,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = item.title,
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text =
                                        listOfNotNull(
                                            item.category.label,
                                            item.effectiveSubdivision,
                                            item.year?.toString(),
                                            item.qualityBadge.takeIf { it.isNotBlank() },
                                        ).joinToString(" • "),
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (isLockedAdult) {
                                        Surface(color = NetflixRed.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                                            Text(
                                                text = "+18 • PIN",
                                                color = NetflixRed,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    if (item.languageBadge.isNotBlank()) {
                                        Surface(color = ElectricCyan.copy(alpha = 0.14f), shape = RoundedCornerShape(4.dp)) {
                                            Text(
                                                text = item.languageBadge,
                                                color = ElectricCyan,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            IconButton(
                                onClick = { onPlayItem(item) },
                                modifier = Modifier.testTag("search_play_${item.itemKey}"),
                            ) {
                                Icon(
                                    imageVector = if (isLockedAdult) AppIcons.Lock else Icons.Filled.PlayArrow,
                                    contentDescription = "Reproduzir ${item.title}",
                                    tint = NetflixRed,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        },
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = accent.copy(alpha = 0.22f),
                selectedLabelColor = accent,
                containerColor = CinemaCard,
                labelColor = SilverMuted,
            ),
        border =
            FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = selected,
                borderColor = CinemaBorder,
                selectedBorderColor = accent,
            ),
        modifier = Modifier.testTag(testTag),
    )
}
