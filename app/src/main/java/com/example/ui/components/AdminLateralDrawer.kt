package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.UserProfileEntity
import com.example.domain.WatchSection
import com.example.ui.icons.AppIcons
import com.example.ui.screens.ProfileAvatarArt
import com.example.ui.state.AppMode
import com.example.ui.state.AppTab
import com.example.ui.theme.CinemaBlack
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaCard
import com.example.ui.theme.CinemaSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.NetflixRed
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.TextPrimary

/**
 * Clean hidden lateral drawer:
 * - Separate categorized navigation for TV Ao Vivo, Filmes VOD, and Séries VOD (all from the ONE active playlist).
 * - Playlist switching happens ONLY inside Settings ("Configurações").
 * - Exclusive ADM panel ("Menu ADM • Minha Conta") is rendered ONLY when `isOwnerAdminAccount == true`.
 */
@Composable
fun AdminLateralDrawerSheet(
    activeProfile: UserProfileEntity?,
    userEmail: String? = null,
    isOwnerAdminAccount: Boolean = false,
    appMode: AppMode,
    selectedWatchSection: WatchSection,
    selectedWatchCategory: String? = null,
    selectedAdminTab: AppTab,
    activePlaylistName: String? = null,
    liveCategories: List<Pair<String, Int>> = emptyList(),
    movieCategories: List<Pair<String, Int>> = emptyList(),
    seriesCategories: List<Pair<String, Int>> = emptyList(),
    hasUpdateAvailable: Boolean,
    onSelectWatchSection: (WatchSection) -> Unit,
    onSelectWatchCategory: (WatchSection, String?) -> Unit = { sec, _ -> onSelectWatchSection(sec) },
    onSelectAdminTab: (AppTab) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenProfilePicker: () -> Unit,
    onOpenUpdates: () -> Unit,
    isTvMirroringActive: Boolean = false,
    nearbyTvCount: Int = 0,
    onOpenTvMirroring: () -> Unit = {},
) {
    var expandLiveCats by remember { mutableStateOf(false) }
    var expandMovieCats by remember { mutableStateOf(false) }
    var expandSeriesCats by remember { mutableStateOf(false) }
    var expandOwnerAdminMenu by remember { mutableStateOf(appMode == AppMode.ADMIN) }

    ModalDrawerSheet(
        drawerContainerColor = CinemaSurface,
        drawerContentColor = TextPrimary,
        modifier = Modifier.width(312.dp).fillMaxHeight().testTag("adm_lateral_drawer"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Brand + Role Badge
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MINHA ", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.ExtraBold)
                    Text("TV", style = MaterialTheme.typography.titleLarge, color = NetflixRed, fontWeight = FontWeight.ExtraBold)
                }
                if (isOwnerAdminAccount) {
                    Surface(
                        color = ElectricCyan.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "CONTA ADM",
                            color = ElectricCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // Profile + Google Account card
            Surface(
                color = CinemaCard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CinemaBorder),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenProfilePicker)
                        .testTag("drawer_switch_profile_button"),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.5.dp, NetflixRed, RoundedCornerShape(10.dp)),
                    ) {
                        ProfileAvatarArt(
                            avatarKey = activeProfile?.avatarKey ?: "cinema_red",
                            accentColorHex = activeProfile?.accentColorHex ?: "#E50914",
                            name = activeProfile?.name ?: "P",
                            size = 44.dp,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeProfile?.name ?: "Selecionar perfil",
                            color = TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                userEmail?.takeIf { it.isNotBlank() }
                                    ?: if (activeProfile?.isKids == true) "Perfil Infantil" else "Trocar ou gerenciar perfis",
                            color = SilverMuted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(AppIcons.SwitchAccount, contentDescription = "Trocar perfil", tint = SilverMuted, modifier = Modifier.size(20.dp))
                }
            }

            // Read-only active playlist card -> routes to Settings to switch playlist
            if (!activePlaylistName.isNullOrBlank()) {
                Surface(
                    color = CinemaBlack.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CinemaBorder),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenSettings)
                            .testTag("drawer_active_playlist_settings_hint"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.FeaturedPlayList, contentDescription = null, tint = NetflixRed, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activePlaylistName,
                                color = TextPrimary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Trocar playlist em Configurações",
                                color = SilverMuted,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Icon(AppIcons.Settings, contentDescription = "Abrir configurações", tint = ElectricCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Prominent Watch Mode CTA when currently inside ADM
            if (appMode == AppMode.ADMIN) {
                Button(
                    onClick = { onSelectWatchSection(WatchSection.HOME) },
                    colors = ButtonDefaults.buttonColors(containerColor = NetflixRed, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("drawer_back_to_netflix_button"),
                ) {
                    Icon(AppIcons.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Voltar ao Modo Assistir", fontWeight = FontWeight.Bold)
                }
            }

            DrawerSectionHeader("NAVEGAÇÃO")
            DrawerNavItem(
                label = "Início (Destaques)",
                icon = AppIcons.Home,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.HOME && selectedWatchCategory == null,
                accentColor = NetflixRed,
                testTag = "drawer_watch_home",
                onClick = { onSelectWatchCategory(WatchSection.HOME, null) },
            )
            DrawerNavItem(
                label = "Canais Ao Vivo",
                icon = AppIcons.LiveTv,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.LIVE && selectedWatchCategory == null,
                accentColor = NetflixRed,
                testTag = "drawer_watch_live",
                onClick = { onSelectWatchCategory(WatchSection.LIVE, null) },
            )
            DrawerNavItem(
                label = "Filmes VOD",
                icon = AppIcons.Movie,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.MOVIES && selectedWatchCategory == null,
                accentColor = NetflixRed,
                testTag = "drawer_watch_movies",
                onClick = { onSelectWatchCategory(WatchSection.MOVIES, null) },
            )
            DrawerNavItem(
                label = "Séries VOD",
                icon = AppIcons.VideoLibrary,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.SERIES && selectedWatchCategory == null,
                accentColor = NetflixRed,
                testTag = "drawer_watch_series",
                onClick = { onSelectWatchCategory(WatchSection.SERIES, null) },
            )
            DrawerNavItem(
                label = "Minha Lista",
                icon = AppIcons.Bookmark,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.MY_LIST,
                accentColor = NetflixRed,
                testTag = "drawer_watch_mylist",
                onClick = { onSelectWatchCategory(WatchSection.MY_LIST, null) },
            )

            // Hidden Lateral Categories — strictly separated for TV, Movies VOD, and Series VOD!
            if (liveCategories.isNotEmpty() || movieCategories.isNotEmpty() || seriesCategories.isNotEmpty()) {
                HorizontalDivider(color = CinemaBorder, modifier = Modifier.padding(vertical = 4.dp))
                DrawerSectionHeader("CATEGORIAS POR TIPO")

                if (liveCategories.isNotEmpty()) {
                    CollapsibleCategoryGroup(
                        title = "TV Ao Vivo (${liveCategories.size})",
                        icon = AppIcons.LiveTv,
                        accent = NetflixRed,
                        expanded = expandLiveCats,
                        categories = liveCategories,
                        activeCategory = if (selectedWatchSection == WatchSection.LIVE) selectedWatchCategory else null,
                        groupTestTag = "drawer_cats_live_toggle",
                        itemTagPrefix = "drawer_cat_live_",
                        onToggle = { expandLiveCats = !expandLiveCats },
                        onSelectCategory = { cat -> onSelectWatchCategory(WatchSection.LIVE, cat) },
                    )
                }

                if (movieCategories.isNotEmpty()) {
                    CollapsibleCategoryGroup(
                        title = "Filmes VOD (${movieCategories.size})",
                        icon = AppIcons.Movie,
                        accent = ElectricCyan,
                        expanded = expandMovieCats,
                        categories = movieCategories,
                        activeCategory = if (selectedWatchSection == WatchSection.MOVIES) selectedWatchCategory else null,
                        groupTestTag = "drawer_cats_movies_toggle",
                        itemTagPrefix = "drawer_cat_movies_",
                        onToggle = { expandMovieCats = !expandMovieCats },
                        onSelectCategory = { cat -> onSelectWatchCategory(WatchSection.MOVIES, cat) },
                    )
                }

                if (seriesCategories.isNotEmpty()) {
                    CollapsibleCategoryGroup(
                        title = "Séries VOD (${seriesCategories.size})",
                        icon = AppIcons.VideoLibrary,
                        accent = Color(0xFFF59E0B),
                        expanded = expandSeriesCats,
                        categories = seriesCategories,
                        activeCategory = if (selectedWatchSection == WatchSection.SERIES) selectedWatchCategory else null,
                        groupTestTag = "drawer_cats_series_toggle",
                        itemTagPrefix = "drawer_cat_series_",
                        onToggle = { expandSeriesCats = !expandSeriesCats },
                        onSelectCategory = { cat -> onSelectWatchCategory(WatchSection.SERIES, cat) },
                    )
                }
            }

            // Settings & System (visible to ALL users)
            HorizontalDivider(color = CinemaBorder, modifier = Modifier.padding(vertical = 4.dp))
            DrawerSectionHeader("CONFIGURAÇÕES & TV")

            DrawerNavItem(
                label = "Configurações & Trocar Playlist",
                icon = AppIcons.Settings,
                selected = false,
                accentColor = ElectricCyan,
                testTag = "drawer_settings_button",
                onClick = onOpenSettings,
            )
            DrawerNavItem(
                label =
                    when {
                        isTvMirroringActive -> "Transmitindo na TV (Ativo)"
                        nearbyTvCount > 0 -> "Transmitir para TV ($nearbyTvCount)"
                        else -> "Transmitir / Espelhar na TV"
                    },
                icon = if (isTvMirroringActive) AppIcons.CastConnected else AppIcons.Cast,
                selected = isTvMirroringActive,
                accentColor = ElectricCyan,
                testTag = "adm_nav_mirror",
                onClick = onOpenTvMirroring,
            )
            DrawerNavItem(
                label = "Perfis (Quem está assistindo?)",
                icon = AppIcons.Person,
                selected = false,
                accentColor = SilverMuted,
                testTag = "drawer_manage_profiles",
                onClick = onOpenProfilePicker,
            )
            DrawerNavItem(
                label = if (hasUpdateAvailable) "Atualização disponível!" else "Atualizações do App",
                icon = AppIcons.SystemUpdate,
                selected = hasUpdateAvailable,
                accentColor = ElectricCyan,
                testTag = "drawer_updates_button",
                onClick = onOpenUpdates,
            )

            // EXCLUSIVE OWNER-ONLY ADM MENU: Completely hidden for non-admin accounts!
            if (isOwnerAdminAccount) {
                HorizontalDivider(color = CinemaBorder, modifier = Modifier.padding(vertical = 4.dp))
                Surface(
                    color = ElectricCyan.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { expandOwnerAdminMenu = !expandOwnerAdminMenu }
                            .testTag("owner_adm_menu_toggle"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(AppIcons.AdminPanelSettings, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Menu ADM (Minha Conta)",
                                color = ElectricCyan,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Text(
                                text = if (expandOwnerAdminMenu) "Toque para recolher ferramentas" else "Toque para abrir ferramentas ADM",
                                color = SilverMuted,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Text(
                            text = if (expandOwnerAdminMenu) "▲" else "▼",
                            color = ElectricCyan,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (expandOwnerAdminMenu) {
                    DrawerNavItem(
                        label = "Importar Listas (M3U / URL)",
                        icon = AppIcons.CloudDownload,
                        selected = appMode == AppMode.ADMIN && selectedAdminTab == AppTab.IMPORT,
                        accentColor = ElectricCyan,
                        testTag = "adm_nav_import",
                        onClick = { onSelectAdminTab(AppTab.IMPORT) },
                    )
                    DrawerNavItem(
                        label = "Canais & Teste em Lote",
                        icon = AppIcons.LiveTv,
                        selected = appMode == AppMode.ADMIN && selectedAdminTab == AppTab.CHANNELS,
                        accentColor = ElectricCyan,
                        testTag = "adm_nav_channels",
                        onClick = { onSelectAdminTab(AppTab.CHANNELS) },
                    )
                    DrawerNavItem(
                        label = "Fontes VOD",
                        icon = AppIcons.VideoLibrary,
                        selected = appMode == AppMode.ADMIN && selectedAdminTab == AppTab.VOD,
                        accentColor = ElectricCyan,
                        testTag = "adm_nav_vod",
                        onClick = { onSelectAdminTab(AppTab.VOD) },
                    )
                    DrawerNavItem(
                        label = "Catálogo TMDB",
                        icon = AppIcons.Movie,
                        selected = appMode == AppMode.ADMIN && selectedAdminTab == AppTab.CATALOG,
                        accentColor = ElectricCyan,
                        testTag = "adm_nav_catalog",
                        onClick = { onSelectAdminTab(AppTab.CATALOG) },
                    )
                    DrawerNavItem(
                        label = "Minhas Playlists & Divisões",
                        icon = AppIcons.FeaturedPlayList,
                        selected = appMode == AppMode.ADMIN && selectedAdminTab == AppTab.PLAYLISTS,
                        accentColor = ElectricCyan,
                        testTag = "adm_nav_playlists",
                        onClick = { onSelectAdminTab(AppTab.PLAYLISTS) },
                    )
                    DrawerNavItem(
                        label = "Estúdio de Curadoria",
                        icon = AppIcons.Tune,
                        selected = appMode == AppMode.ADMIN && selectedAdminTab == AppTab.CURATION,
                        accentColor = ElectricCyan,
                        testTag = "adm_nav_curation",
                        onClick = { onSelectAdminTab(AppTab.CURATION) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CollapsibleCategoryGroup(
    title: String,
    icon: ImageVector,
    accent: Color,
    expanded: Boolean,
    categories: List<Pair<String, Int>>,
    activeCategory: String?,
    groupTestTag: String,
    itemTagPrefix: String,
    onToggle: () -> Unit,
    onSelectCategory: (String?) -> Unit,
) {
    Surface(
        color = CinemaCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (activeCategory != null) accent.copy(alpha = 0.65f) else CinemaBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggle)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag(groupTestTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text(
                    text = title,
                    color = TextPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(text = if (expanded) "▲" else "▼", color = SilverMuted, fontSize = 11.sp)
            }
            if (expanded) {
                HorizontalDivider(color = CinemaBorder)
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    CategoryDrawerRow(
                        name = "Todas as categorias",
                        count = categories.sumOf { it.second },
                        selected = activeCategory == null,
                        accent = accent,
                        testTag = "${itemTagPrefix}all",
                        onClick = { onSelectCategory(null) },
                    )
                    categories.forEach { (catName, cnt) ->
                        CategoryDrawerRow(
                            name = catName,
                            count = cnt,
                            selected = activeCategory.equals(catName, ignoreCase = true),
                            accent = accent,
                            testTag = "$itemTagPrefix$catName",
                            onClick = { onSelectCategory(catName) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryDrawerRow(
    name: String,
    count: Int,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = name,
            color = if (selected) accent else TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count.toString(),
            color = if (selected) accent else SilverMuted,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun DrawerSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = SilverMuted,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun DrawerNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        },
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        selected = selected,
        onClick = onClick,
        colors =
            NavigationDrawerItemDefaults.colors(
                selectedContainerColor = accentColor.copy(alpha = 0.18f),
                selectedIconColor = accentColor,
                selectedTextColor = Color.White,
                unselectedContainerColor = Color.Transparent,
                unselectedIconColor = SilverMuted,
                unselectedTextColor = TextPrimary,
            ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.tvFocusRing().testTag(testTag),
    )
}
