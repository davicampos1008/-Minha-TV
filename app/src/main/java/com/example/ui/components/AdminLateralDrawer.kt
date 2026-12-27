package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import com.example.domain.WatchPlaylistOption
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
import com.example.ui.theme.NetflixRedMuted
import com.example.ui.theme.SilverMuted
import com.example.ui.theme.TextPrimary

@Composable
fun AdminLateralDrawerSheet(
    activeProfile: UserProfileEntity?,
    appMode: AppMode,
    selectedWatchSection: WatchSection,
    selectedAdminTab: AppTab,
    availablePlaylists: List<WatchPlaylistOption>,
    activePlaylistKey: String?,
    hasUpdateAvailable: Boolean,
    onSelectWatchSection: (WatchSection) -> Unit,
    onSelectSinglePlaylist: (String) -> Unit,
    onSelectAdminTab: (AppTab) -> Unit,
    onOpenProfilePicker: () -> Unit,
    onOpenUpdates: () -> Unit,
    isTvMirroringActive: Boolean = false,
    nearbyTvCount: Int = 0,
    onOpenTvMirroring: () -> Unit = {},
) {
    ModalDrawerSheet(
        drawerContainerColor = CinemaSurface,
        drawerContentColor = TextPrimary,
        modifier = Modifier.width(308.dp).fillMaxHeight().testTag("adm_lateral_drawer"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Brand + Active Profile Card
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MINHA ", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.ExtraBold)
                    Text("TV", style = MaterialTheme.typography.titleLarge, color = NetflixRed, fontWeight = FontWeight.ExtraBold)
                }
                Surface(
                    color = ElectricCyan.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = "MENU ADM",
                        color = ElectricCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            // Profile card with quick switch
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
                                when {
                                    activeProfile?.isKids == true -> "Perfil Infantil • Trocar conta"
                                    activeProfile?.isAdmin == true -> "Administrador • Trocar conta"
                                    else -> "Trocar ou gerenciar perfis"
                                },
                            color = SilverMuted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                    Icon(AppIcons.SwitchAccount, contentDescription = "Trocar perfil", tint = SilverMuted, modifier = Modifier.size(20.dp))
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

            DrawerSectionHeader("MODO ASSISTIR (NETFLIX)")
            DrawerNavItem(
                label = "Início",
                icon = AppIcons.Home,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.HOME,
                accentColor = NetflixRed,
                testTag = "drawer_watch_home",
                onClick = { onSelectWatchSection(WatchSection.HOME) },
            )
            DrawerNavItem(
                label = "Canais Ao Vivo",
                icon = AppIcons.LiveTv,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.LIVE,
                accentColor = NetflixRed,
                testTag = "drawer_watch_live",
                onClick = { onSelectWatchSection(WatchSection.LIVE) },
            )
            DrawerNavItem(
                label = "Filmes",
                icon = AppIcons.Movie,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.MOVIES,
                accentColor = NetflixRed,
                testTag = "drawer_watch_movies",
                onClick = { onSelectWatchSection(WatchSection.MOVIES) },
            )
            DrawerNavItem(
                label = "Séries",
                icon = AppIcons.VideoLibrary,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.SERIES,
                accentColor = NetflixRed,
                testTag = "drawer_watch_series",
                onClick = { onSelectWatchSection(WatchSection.SERIES) },
            )
            DrawerNavItem(
                label = "Minha Lista",
                icon = AppIcons.Bookmark,
                selected = appMode == AppMode.WATCH && selectedWatchSection == WatchSection.MY_LIST,
                accentColor = NetflixRed,
                testTag = "drawer_watch_mylist",
                onClick = { onSelectWatchSection(WatchSection.MY_LIST) },
            )

            // Isolated Single-Playlist Switcher inside Drawer
            if (availablePlaylists.isNotEmpty()) {
                HorizontalDivider(color = CinemaBorder, modifier = Modifier.padding(vertical = 4.dp))
                DrawerSectionHeader("PLAYLIST ATIVA (1 POR VEZ)")
                availablePlaylists.forEach { opt ->
                    val isSelected = opt.key == activePlaylistKey
                    Surface(
                        color = if (isSelected) NetflixRedMuted.copy(alpha = 0.7f) else CinemaBlack.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isSelected) NetflixRed else CinemaBorder),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSinglePlaylist(opt.key) }
                                .testTag("drawer_playlist_${opt.key}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.FeaturedPlayList,
                                contentDescription = null,
                                tint = if (isSelected) Color.White else SilverMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = opt.name,
                                    color = if (isSelected) Color.White else TextPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${opt.type.badge} • ${opt.itemCount} itens",
                                    color = SilverMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = CinemaBorder, modifier = Modifier.padding(vertical = 4.dp))
            DrawerSectionHeader("PAINEL ADM & CURADORIA")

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

            HorizontalDivider(color = CinemaBorder, modifier = Modifier.padding(vertical = 4.dp))
            DrawerSectionHeader("SISTEMA & TV / PROJETOR")

            DrawerNavItem(
                label =
                    when {
                        isTvMirroringActive -> "Espelhando na TV (Ativo)"
                        nearbyTvCount > 0 -> "Espelhar tela ($nearbyTvCount TV${if (nearbyTvCount > 1) "s" else ""})"
                        else -> "Espelhar tela / TVs próximas"
                    },
                icon = if (isTvMirroringActive) AppIcons.CastConnected else AppIcons.Cast,
                selected = isTvMirroringActive,
                accentColor = ElectricCyan,
                testTag = "adm_nav_mirror",
                onClick = onOpenTvMirroring,
            )
            DrawerNavItem(
                label = "Perfis & Contas (Netflix)",
                icon = AppIcons.Person,
                selected = false,
                accentColor = SilverMuted,
                testTag = "drawer_manage_profiles",
                onClick = onOpenProfilePicker,
            )
            DrawerNavItem(
                label = if (hasUpdateAvailable) "Atualização disponível!" else "Atualizações & APK TV/Projetor",
                icon = AppIcons.SystemUpdate,
                selected = hasUpdateAvailable,
                accentColor = ElectricCyan,
                testTag = "drawer_updates_button",
                onClick = onOpenUpdates,
            )

            Spacer(Modifier.height(16.dp))
        }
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
