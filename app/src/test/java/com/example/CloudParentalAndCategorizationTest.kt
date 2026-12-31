package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.CloudFavorite
import com.example.data.cloud.CloudUserAccount
import com.example.data.cloud.CloudWatchHistory
import com.example.data.cloud.sanitizeFirestoreDocId
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.local.ProfileWatchHistoryEntity
import com.example.data.local.VodItemEntity
import com.example.data.local.VodSourceEntity
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import com.example.domain.AdultContentDetector
import com.example.domain.CatalogSnapshotCache
import com.example.domain.LanguageFilterOption
import com.example.domain.NetflixCatalogEngine
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import com.example.domain.WatchMediaCategory
import com.example.domain.WatchMediaItem
import com.example.domain.WatchSection
import com.example.ui.components.AdminLateralDrawerSheet
import com.example.ui.components.ProSearchFilterEngine
import com.example.ui.components.ProSearchFilterState
import com.example.ui.components.ProSearchQualityFilter
import com.example.ui.components.ProSearchSort
import com.example.ui.components.ProSearchYearFilter
import com.example.ui.state.AppMode
import com.example.ui.state.AppTab
import com.example.ui.theme.MinhaTvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloudParentalAndCategorizationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `AdultContentDetector detects +18 content, hashes PIN with SHA-256, and ranks famous channels`() {
        assertTrue(AdultContentDetector.isAdultContent("Sexy Hot HD", "Adulto +18"))
        assertTrue(AdultContentDetector.isAdultContent("Playboy TV", "Canais"))
        assertTrue(AdultContentDetector.isAdultContent("Canal XXX Privado", "Geral"))
        assertFalse(AdultContentDetector.isAdultContent("Globo SP HD", "Abertos"))
        assertFalse(AdultContentDetector.isAdultContent("Interestelar (2014)", "Ficção Científica"))

        val hash = AdultContentDetector.hashParentalPin("2580")
        assertEquals(64, hash.length)
        assertTrue(AdultContentDetector.verifyParentalPin("2580", hash))
        assertFalse(AdultContentDetector.verifyParentalPin("1234", hash))

        assertTrue(AdultContentDetector.famousChannelRank("TV Globo SP HD") > AdultContentDetector.famousChannelRank("Canal Desconhecido Local"))
        assertTrue(AdultContentDetector.famousChannelRank("ESPN Brasil 4K") > 0)
    }

    @Test
    fun `NetflixCatalogEngine separates TV, Movie VOD, and Series VOD categories inside ONE playlist and excludes +18 from continueWatching`() {
        val playlist = CustomPlaylistEntity(id = 1L, name = "Minha Lista Completa")
        val globoEntry =
            PlaylistEntryWithChannel(
                entryId = 1L,
                playlistId = 1L,
                channelId = 10L,
                customName = "TV Globo SP FHD",
                customGroup = "Abertos",
                customLogoUrl = "",
                sortOrder = 0,
                url = "https://stream.example.com/globo.m3u8",
                tvgId = "",
                userAgent = "",
                referrer = "",
                status = ChannelStatus.ONLINE,
                statusReason = "OK",
                latencyMs = 120L,
                securityLevel = SecurityLevel.SAFE,
                securitySummary = "Seguro",
                isFavorite = false,
                score = 95.0,
                curationStatus = CurationStatus.ADDED,
            )
        val espnEntry =
            globoEntry.copy(
                entryId = 2L,
                channelId = 11L,
                customName = "ESPN Brasil HD",
                customGroup = "Esportes",
                sortOrder = 1,
                url = "https://stream.example.com/espn.m3u8",
                score = 92.0,
            )
        val adultEntry =
            globoEntry.copy(
                entryId = 3L,
                channelId = 12L,
                customName = "Sexy Hot +18 HD",
                customGroup = "Adultos +18",
                sortOrder = 2,
                url = "https://stream.example.com/adult.m3u8",
                score = 80.0,
            )
        val movieNewEntry =
            globoEntry.copy(
                entryId = 4L,
                channelId = 100L,
                customName = "Duna Parte Dois (2025) Dublado 4K",
                customGroup = "Ficção Científica",
                sortOrder = 3,
                url = "https://vod.example.com/duna2.mp4",
                resolution = "4K",
                score = 94.0,
            )
        val movieOldEntry =
            globoEntry.copy(
                entryId = 5L,
                channelId = 101L,
                customName = "O Poderoso Chefão (1972) Dublado 1080p",
                customGroup = "Drama",
                sortOrder = 4,
                url = "https://vod.example.com/chefao.mp4",
                resolution = "1080p",
                score = 88.0,
            )
        val seriesEpEntry =
            globoEntry.copy(
                entryId = 6L,
                channelId = 200L,
                customName = "The Last of Us S02E01 (2025) Dublado 1080p",
                customGroup = "Suspense",
                sortOrder = 5,
                url = "https://vod.example.com/tlou_s02e01.mp4",
                resolution = "1080p",
                score = 91.0,
            )
        val history =
            listOf(
                ProfileWatchHistoryEntity(
                    id = 1L,
                    profileId = 1L,
                    itemKey = "pl:1:ch:12",
                    mediaCategory = "LIVE",
                    title = "Sexy Hot +18 HD",
                    subtitle = "Adultos +18",
                    posterUrl = "",
                    groupTitle = "Adultos +18",
                    streamUrl = adultEntry.url,
                    positionMs = 30_000L,
                    durationMs = 120_000L,
                    watchedAt = 2000L,
                ),
                ProfileWatchHistoryEntity(
                    id = 2L,
                    profileId = 1L,
                    itemKey = "pl:1:ch:100",
                    mediaCategory = "MOVIE",
                    title = "Duna Parte Dois",
                    subtitle = "Ficção Científica",
                    posterUrl = "",
                    groupTitle = "Ficção Científica",
                    streamUrl = movieNewEntry.url,
                    positionMs = 60_000L,
                    durationMs = 3_600_000L,
                    watchedAt = 1000L,
                ),
            )

        val snapshot =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = null,
                selectedPlaylistKey = "custom:1",
                customPlaylists = listOf(playlist),
                allPlaylistEntries = listOf(globoEntry, espnEntry, adultEntry, movieNewEntry, movieOldEntry, seriesEpEntry),
                importedSources = emptyList(),
                allChannels = emptyList(),
                allVodItems = emptyList(),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = history,
            )

        // All 3 types coexist inside the ONE active playlist, with separate category lists
        assertEquals("Minha Lista Completa", snapshot.activePlaylist?.name)
        assertTrue(snapshot.liveChannels.any { it.title.contains("Globo") })
        assertTrue(snapshot.movies.any { it.title.contains("Duna") })
        assertTrue(snapshot.seriesGroups.isNotEmpty())
        assertTrue(snapshot.liveCategoryCounts.isNotEmpty())
        assertTrue(snapshot.movieCategoryCounts.isNotEmpty())
        assertTrue(snapshot.seriesCategoryCounts.isNotEmpty())

        // Adult +18 NEVER appears in Continue Watching or Home Famous/Highlights!
        assertTrue(snapshot.continueWatching.none { AdultContentDetector.isAdultItem(it) })
        assertTrue(snapshot.continueWatching.any { it.title.contains("Duna") })
        assertTrue(snapshot.famousLiveChannels.none { AdultContentDetector.isAdultItem(it) })
        assertEquals("TV Globo SP FHD", snapshot.famousLiveChannels.first().title)

        // Movie releases sort newest year first (2025 before 1972)
        assertTrue(snapshot.movieReleases.first().title.contains("Duna Parte Dois"))
        assertTrue(snapshot.seriesReleases.isNotEmpty())
    }

    @Test
    fun `ProSearchFilterEngine filters by type, quality, language, year, and hides adult when requested`() {
        val items =
            listOf(
                WatchMediaItem(
                    itemKey = "m1",
                    category = WatchMediaCategory.MOVIE,
                    title = "Ação Explosiva",
                    year = 2025,
                    groupTitle = "Ação",
                    subdivision = "Ação e Aventura",
                    posterUrl = "",
                    qualityBadge = "4K",
                    isPortuguese = true,
                    isVerifiedFunctional = true,
                    streamUrl = "https://ex.com/1.mp4",
                ),
                WatchMediaItem(
                    itemKey = "m2",
                    category = WatchMediaCategory.MOVIE,
                    title = "Clássico Antigo",
                    year = 1995,
                    groupTitle = "Drama",
                    subdivision = "Drama",
                    posterUrl = "",
                    qualityBadge = "720p",
                    isPortuguese = false,
                    isSubtitled = true,
                    isVerifiedFunctional = true,
                    streamUrl = "https://ex.com/2.mp4",
                ),
                WatchMediaItem(
                    itemKey = "a1",
                    category = WatchMediaCategory.LIVE,
                    title = "Sexy Privado +18",
                    groupTitle = "Adulto +18",
                    subdivision = "Adulto +18",
                    posterUrl = "",
                    qualityBadge = "1080p",
                    isLive = true,
                    isPortuguese = true,
                    isVerifiedFunctional = true,
                    streamUrl = "https://ex.com/3.m3u8",
                ),
            )

        val filtered =
            ProSearchFilterEngine.filterItems(
                allItems = items,
                query = "",
                filter =
                    ProSearchFilterState(
                        category = WatchMediaCategory.MOVIE,
                        quality = ProSearchQualityFilter.UHD_4K,
                        language = LanguageFilterOption.PORTUGUESE_ONLY,
                        yearRange = ProSearchYearFilter.NEW_2025_PLUS,
                        sort = ProSearchSort.NEWEST,
                    ),
                hideAdultInSearch = true,
            )
        assertEquals(1, filtered.size)
        assertEquals("m1", filtered.first().itemKey)

        val noAdults =
            ProSearchFilterEngine.filterItems(
                allItems = items,
                query = "Sexy",
                filter = ProSearchFilterState(),
                hideAdultInSearch = true,
            )
        assertTrue(noAdults.isEmpty())
    }

    @Test
    fun `CloudSyncModels maps never emit DocumentId or nulls and sanitizeFirestoreDocId stays valid`() {
        val accountMap =
            CloudUserAccount(
                id = "should_not_appear",
                userId = "uid123",
                displayName = "Usuário Teste",
                email = "teste@example.com",
                parentalControlEnabled = true,
            ).toCreateMap()
        assertFalse(accountMap.containsKey("id"))
        assertEquals("uid123", accountMap["userId"])
        assertTrue(accountMap.values.none { it == null })

        val favMap =
            CloudFavorite(
                id = "ignore_me",
                itemKey = "vod:42",
                title = "Filme Favorito",
                mediaCategory = "MOVIE",
            ).toCreateMap()
        assertFalse(favMap.containsKey("id"))
        assertEquals("MOVIE", favMap["mediaCategory"])

        val histMap =
            CloudWatchHistory(
                id = "ignore_me",
                itemKey = "vod:42",
                title = "Filme Favorito",
                mediaCategory = "MOVIE",
                positionMs = 15000L,
                durationMs = 90000L,
            ).toCreateMap()
        assertFalse(histMap.containsKey("id"))

        val safeId = sanitizeFirestoreDocId("vod:https://example.com/a/b?x=1&y=2")
        assertTrue(safeId.matches(Regex("^[a-zA-Z0-9_\\-]+$")))
        assertTrue(safeId.length <= 128)
    }

    @Test
    fun `CatalogSnapshotCache persists and reloads instant stock snapshot`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = CatalogSnapshotCache(context)

        val cachedEntry =
            PlaylistEntryWithChannel(
                entryId = 55L,
                playlistId = 1L,
                channelId = 55L,
                customName = "Filme Cacheado (2025) 1080p",
                customGroup = "Ação",
                customLogoUrl = "",
                sortOrder = 0,
                url = "https://vod.example.com/cached.mp4",
                tvgId = "",
                userAgent = "",
                referrer = "",
                status = ChannelStatus.ONLINE,
                statusReason = "OK",
                latencyMs = 90L,
                securityLevel = SecurityLevel.SAFE,
                securitySummary = "Seguro",
                isFavorite = false,
                resolution = "1080p",
                score = 92.0,
                curationStatus = CurationStatus.ADDED,
            )
        val sample =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = null,
                selectedPlaylistKey = "custom:1",
                customPlaylists = listOf(CustomPlaylistEntity(id = 1L, name = "Estoque Rápido")),
                allPlaylistEntries = listOf(cachedEntry),
                importedSources = emptyList(),
                allChannels = emptyList(),
                allVodItems = emptyList(),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )

        cache.saveSnapshot(sample)
        val restored = cache.loadSnapshot()
        assertNotNull(restored)
        assertTrue(restored!!.movies.any { it.title.contains("Filme Cacheado") })
    }

    @Test
    fun `Non-admin account hides ADM menu completely and shows only Settings and separated categories`() {
        composeRule.setContent {
            MinhaTvTheme {
                AdminLateralDrawerSheet(
                    activeProfile = null,
                    userEmail = "amigo@gmail.com",
                    isOwnerAdminAccount = false,
                    appMode = AppMode.WATCH,
                    selectedWatchSection = WatchSection.HOME,
                    selectedAdminTab = AppTab.IMPORT,
                    activePlaylistName = "Lista Família",
                    liveCategories = listOf("Esportes" to 5, "Abertos" to 8),
                    movieCategories = listOf("Ação e Aventura" to 12),
                    seriesCategories = listOf("Suspense e Mistério" to 4),
                    hasUpdateAvailable = false,
                    onSelectWatchSection = {},
                    onSelectAdminTab = {},
                    onOpenSettings = {},
                    onOpenProfilePicker = {},
                    onOpenUpdates = {},
                )
            }
        }

        // ADM menu MUST NOT exist for non-admin accounts
        assertTrue(composeRule.onAllNodesWithTag("owner_adm_menu_toggle").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("adm_nav_import").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("adm_nav_playlists").fetchSemanticsNodes().isEmpty())

        // Settings button (where playlists, profile, parental control live) MUST be displayed
        composeRule.onNodeWithTag("drawer_settings_button").performScrollTo().assertIsDisplayed()
        // Separate category accordions MUST exist
        composeRule.onNodeWithTag("drawer_cats_live_toggle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_cats_movies_toggle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_cats_series_toggle").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `Owner account sees collapsible ADM menu containing all ADM tools`() {
        composeRule.setContent {
            MinhaTvTheme {
                AdminLateralDrawerSheet(
                    activeProfile = null,
                    userEmail = "nygames92@gmail.com",
                    isOwnerAdminAccount = true,
                    appMode = AppMode.WATCH,
                    selectedWatchSection = WatchSection.HOME,
                    selectedAdminTab = AppTab.IMPORT,
                    activePlaylistName = "Lista ADM",
                    hasUpdateAvailable = false,
                    onSelectWatchSection = {},
                    onSelectAdminTab = {},
                    onOpenSettings = {},
                    onOpenProfilePicker = {},
                    onOpenUpdates = {},
                )
            }
        }

        // Collapsed by default in WATCH mode
        composeRule.onNodeWithTag("owner_adm_menu_toggle").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("adm_nav_import").fetchSemanticsNodes().isEmpty())

        // Expand Owner ADM menu -> all ADM tools appear
        composeRule.onNodeWithTag("owner_adm_menu_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("adm_nav_import").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("adm_nav_playlists").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("adm_nav_vod").performScrollTo().assertIsDisplayed()
    }
}
