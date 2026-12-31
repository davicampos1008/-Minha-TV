package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.curation.DebridManager
import com.example.curation.IdentityResolver
import com.example.curation.ScoringEngine
import com.example.data.local.ChannelEntity
import com.example.data.local.CustomPlaylistEntity
import com.example.data.local.MinhaTvDatabase
import com.example.data.local.PlaylistEntryWithChannel
import com.example.data.local.SchemaMigrationEngine
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.DebridProvider
import com.example.data.model.SecurityLevel
import com.example.data.model.StreamStatus
import com.example.data.repository.ProfileRepository
import com.example.domain.NetflixCatalogEngine
import com.example.domain.WatchMediaCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class NetflixAndCurationRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `netflix profiles seed defaults, enforce PIN hashing, isolate my list and continue watching`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MinhaTvDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = ProfileRepository(context, db.profileDao())
            val seeded = repo.ensureDefaultProfiles()
            assertEquals(2, seeded.size)
            assertTrue(seeded.any { it.name == "Principal" && it.isAdmin && !it.isKids })
            assertTrue(seeded.any { it.name == "Kids" && !it.isAdmin && it.isKids })

            // Create a PIN-protected profile
            val created =
                repo.createProfile(
                    name = "Davi",
                    avatarKey = "neon_cyan",
                    accentColorHex = "#06B6D4",
                    isKids = false,
                    isAdmin = true,
                    rawPin = "2468",
                    preferredPlaylistId = 10L,
                ).getOrThrow()
            assertTrue(created.hasPin)
            assertFalse(created.pinHash.contains("2468")) // Never stored in plaintext
            assertTrue(repo.verifyPin(created, "2468"))
            assertFalse(repo.verifyPin(created, "0000"))

            val principal = seeded.first { it.name == "Principal" }
            val kids = seeded.first { it.name == "Kids" }

            // Isolate My List per profile
            repo.toggleMyList(
                profileId = principal.id,
                itemKey = "ch:100",
                mediaCategory = "MOVIE",
                title = "Interestelar (2014)",
                posterUrl = "",
                groupTitle = "Filmes",
                streamUrl = "https://cdn.example.com/movie.mp4",
                channelId = 100L,
                vodId = null,
                contentId = null,
            )
            val principalList = repo.observeMyList(principal.id).first()
            val kidsList = repo.observeMyList(kids.id).first()
            assertEquals(1, principalList.size)
            assertEquals(0, kidsList.size)

            // Isolate Continue Watching per profile
            repo.recordWatchProgress(
                profileId = principal.id,
                itemKey = "ch:100",
                mediaCategory = "MOVIE",
                title = "Interestelar (2014)",
                subtitle = "Filmes",
                posterUrl = "",
                groupTitle = "Filmes",
                streamUrl = "https://cdn.example.com/movie.mp4",
                channelId = 100L,
                vodId = null,
                contentId = null,
                positionMs = 1_200_000L,
                durationMs = 7_200_000L,
            )
            assertEquals(1, repo.observeWatchHistory(principal.id).first().size)
            assertEquals(0, repo.observeWatchHistory(kids.id).first().size)

            // Cannot delete the last remaining admin if only 1 exists; deleting created works
            assertTrue(repo.deleteProfile(created.id).isSuccess)
            assertEquals(2, repo.profiles.first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `single playlist isolation shows ONLY one playlist at a time, separates Live Movies Series, and enforces Kids and curation rules`() {
        val plA = CustomPlaylistEntity(id = 1L, name = "Playlist A - Cinema e TV")
        val plB = CustomPlaylistEntity(id = 2L, name = "Playlist B - Esportes")

        fun makeEntry(
            entryId: Long,
            playlistId: Long,
            channelId: Long,
            sortOrder: Int,
            name: String,
            group: String,
            url: String,
            curationStatus: CurationStatus = CurationStatus.ADDED,
            securityLevel: SecurityLevel = SecurityLevel.SAFE,
        ) = PlaylistEntryWithChannel(
            entryId = entryId,
            playlistId = playlistId,
            channelId = channelId,
            customName = name,
            customGroup = group,
            customLogoUrl = "",
            sortOrder = sortOrder,
            url = url,
            tvgId = "",
            userAgent = "",
            referrer = "",
            status = ChannelStatus.ONLINE,
            statusReason = "OK",
            latencyMs = 120L,
            securityLevel = securityLevel,
            securitySummary = "Seguro",
            isFavorite = false,
            curationStatus = curationStatus,
        )

        val entries =
            listOf(
                makeEntry(1L, 1L, 10L, 0, "Globo SP HD", "Canais Abertos", "https://cdn.example.com/globo.m3u8"),
                makeEntry(2L, 1L, 11L, 1, "Matrix (1999) 1080p", "Filmes", "https://cdn.example.com/matrix.mp4"),
                makeEntry(3L, 1L, 12L, 2, "Dark S01E01", "Séries", "https://cdn.example.com/dark_s01e01.mp4"),
                makeEntry(4L, 1L, 13L, 3, "Dark S01E02", "Séries", "https://cdn.example.com/dark_s01e02.mp4"),
                // Must be filtered out by curation rule (NOT_WORKING)
                makeEntry(5L, 1L, 14L, 4, "Canal Quebrado", "Canais Abertos", "https://cdn.example.com/dead.m3u8", curationStatus = CurationStatus.NOT_WORKING),
                // Adult channel -> visible to Adult profile, blocked for Kids profile
                makeEntry(6L, 1L, 15L, 5, "Canal Privê +18", "Adulto XXX", "https://cdn.example.com/adult.m3u8"),
                // Playlist B items (MUST NOT leak when Playlist A is active!)
                makeEntry(7L, 2L, 20L, 0, "ESPN Brasil 4K", "Esportes", "https://cdn.example.com/espn.m3u8"),
            )

        val adultProfile = com.example.data.local.UserProfileEntity(id = 1L, name = "Principal", isKids = false, isAdmin = true)
        val kidsProfile = com.example.data.local.UserProfileEntity(id = 2L, name = "Kids", isKids = true, isAdmin = false)

        // 1. Access ONLY Playlist A
        val snapshotA =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = adultProfile,
                selectedPlaylistKey = NetflixCatalogEngine.customPlaylistKey(plA.id),
                customPlaylists = listOf(plA, plB),
                allPlaylistEntries = entries,
                importedSources = emptyList(),
                allChannels = emptyList(),
                allVodItems = emptyList(),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )
        assertEquals("Playlist A - Cinema e TV", snapshotA.activePlaylist?.name)
        assertTrue(snapshotA.allItems.none { it.title.contains("ESPN") }) // Playlist B strictly isolated!
        assertTrue(snapshotA.allItems.none { it.title.contains("Quebrado") }) // NOT_WORKING excluded!
        assertTrue(snapshotA.liveChannels.any { it.title == "Globo SP HD" })
        assertTrue(snapshotA.movies.any { it.title == "Matrix (1999) 1080p" })
        assertEquals(1, snapshotA.seriesGroups.size)
        assertEquals(2, snapshotA.seriesGroups.first().episodeCount)
        assertEquals(WatchMediaCategory.SERIES, snapshotA.seriesGroups.first().seasons[1]?.first()?.category)

        // 2. Switch to ONLY Playlist B
        val snapshotB =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = adultProfile,
                selectedPlaylistKey = NetflixCatalogEngine.customPlaylistKey(plB.id),
                customPlaylists = listOf(plA, plB),
                allPlaylistEntries = entries,
                importedSources = emptyList(),
                allChannels = emptyList(),
                allVodItems = emptyList(),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )
        assertEquals("Playlist B - Esportes", snapshotB.activePlaylist?.name)
        assertEquals(1, snapshotB.allItems.size)
        assertEquals("ESPN Brasil 4K", snapshotB.allItems.first().title)

        // 3. Kids profile on Playlist A blocks +18 / Adulto content automatically
        val snapshotKids =
            NetflixCatalogEngine.buildCatalog(
                activeProfile = kidsProfile,
                selectedPlaylistKey = NetflixCatalogEngine.customPlaylistKey(plA.id),
                customPlaylists = listOf(plA, plB),
                allPlaylistEntries = entries,
                importedSources = emptyList(),
                allChannels = emptyList(),
                allVodItems = emptyList(),
                curatedContents = emptyList(),
                triageStreams = emptyList(),
                myList = emptyList(),
                watchHistory = emptyList(),
            )
        assertTrue(snapshotKids.allItems.none { it.title.contains("Privê") || it.groupTitle.contains("Adulto") })
    }

    @Test
    fun `debrid addon URL builder, identity resolver, scoring engine, and schema migration dry-run work`() {
        // Debrid URL assembly & template stripping
        val assembled =
            DebridManager.buildAddonUrl(
                templateUrl = "https://torrentio.strem.fun/manifest.json",
                provider = DebridProvider.REAL_DEBRID,
                apiKey = "SECRET_RD_KEY_999",
                qualityFilters = listOf("4k", "1080p"),
                languageFilters = listOf("portuguese"),
            )
        assertTrue(assembled.contains("realdebrid=SECRET_RD_KEY_999"))
        assertTrue(assembled.endsWith("/manifest.json"))
        assertEquals("https://torrentio.strem.fun/manifest.json", DebridManager.stripConfigFromManifestUrl(assembled))

        // IdentityResolver normalizes year, resolution, and SxxExx across servers
        val p1 = IdentityResolver.parseIdentity("Matrix (1999) 1080p DUAL AUDIO")
        val p2 = IdentityResolver.parseIdentity("Matrix 1999 4K HDR")
        assertEquals(
            IdentityResolver.buildFallbackCanonicalKey(p1),
            IdentityResolver.buildFallbackCanonicalKey(p2),
        )

        // ScoringEngine gives higher score to fast 1080p than slow 480p
        val fastScore =
            ScoringEngine.computeStreamScore(
                status = StreamStatus.OK,
                height = 1080,
                bitrateKbps = 5000,
                latencyMs = 180L,
                audioLang = "pt",
                rawTitle = "Matrix 1080p",
            )
        val slowScore =
            ScoringEngine.computeStreamScore(
                status = StreamStatus.SLOW,
                height = 480,
                bitrateKbps = 800,
                latencyMs = 3500L,
                audioLang = "",
                rawTitle = "Matrix 480p",
            )
        assertTrue(fastScore.score > slowScore.score)

        // SchemaMigrationEngine target version is synced with Room v8
        assertEquals(8, SchemaMigrationEngine.TARGET_VERSION)
    }

    @Test
    fun `end to end UI enters Netflix Watch from Profile Picker, opens lateral ADM drawer, enters Curation Studio, and returns to Watch`() {
        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithTag("profile_card_Principal").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("profile_card_Kids").assertIsDisplayed()

        // Enter Principal profile -> Netflix Watch Mode
        composeRule.onNodeWithTag("profile_card_Principal").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("adm_menu_button").fetchSemanticsNodes().isNotEmpty()
        }

        // Open lateral drawer -> expand exclusive Owner ADM menu -> navigate to Estúdio de Curadoria
        composeRule.onNodeWithTag("adm_menu_button").performClick()
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithTag("adm_nav_curation").fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithTag("owner_adm_menu_toggle").performScrollTo().performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("adm_nav_curation").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("ADM • Curadoria").fetchSemanticsNodes().isNotEmpty()
        }

        // Return to Netflix Watch Mode via top CTA button
        composeRule.onNodeWithTag("adm_back_to_watch_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("adm_back_to_watch_button").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("adm_menu_button").assertIsDisplayed()
    }

    @Test
    fun `responsive curation shows player, subdivision picker, approve buttons, and channel list together and watch separates TV Guide from Netflix Movies`() {
        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithTag("profile_card_Principal").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("profile_card_Principal").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("adm_menu_button").fetchSemanticsNodes().isNotEmpty()
        }

        fun openAdmTab(navTag: String) {
            composeRule.onNodeWithTag("adm_menu_button").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            if (composeRule.onAllNodesWithTag(navTag).fetchSemanticsNodes().isEmpty()) {
                composeRule.onNodeWithTag("owner_adm_menu_toggle").performScrollTo().performClick()
                composeRule.mainClock.advanceTimeBy(250)
                composeRule.waitForIdle()
            }
            composeRule.onNodeWithTag(navTag).performScrollTo().performClick()
            composeRule.mainClock.advanceTimeBy(350)
            composeRule.waitForIdle()
        }

        fun dismissActiveSnackbarIfAny() {
            repeat(5) {
                if (composeRule.onAllNodesWithTag("snackbar_dismiss_button").fetchSemanticsNodes().isEmpty()) {
                    return
                }
                composeRule.onNodeWithTag("snackbar_dismiss_button").performClick()
                composeRule.mainClock.advanceTimeBy(250)
                composeRule.waitForIdle()
            }
        }

        // 1. Create a playlist with subdivisions Esportes and Filmes
        openAdmTab("adm_nav_playlists")
        composeRule.onNodeWithTag("new_playlist_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("playlist_name_dialog_input").performTextInput("Lista Guia e Cinema")
        composeRule.onNodeWithTag("division_preset_Esportes").performClick()
        composeRule.onNodeWithTag("division_preset_Filmes").performClick()
        composeRule.onNodeWithTag("playlist_name_dialog_confirm").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Lista Guia e Cinema (0)").fetchSemanticsNodes().isNotEmpty()
        }

        // 2. Import 1 live channel + 1 movie
        openAdmTab("adm_nav_import")
        dismissActiveSnackbarIfAny()
        composeRule.onNodeWithTag("import_mode_text").performClick()
        composeRule.waitForIdle()
        val m3u =
            """
            #EXTM3U
            #EXTINF:-1 group-title="Abertos",Globo Live HD
            https://stream.example.com/globo.m3u8
            #EXTINF:-1 group-title="Filmes",Interestelar (2014) 1080p
            https://stream.example.com/interestelar.mp4
            """.trimIndent()
        composeRule.onNodeWithTag("import_name_input").performTextReplacement("Fonte Mista")
        composeRule.onNodeWithTag("import_text_input").performTextReplacement(m3u)
        composeRule.onNodeWithTag("import_screen_list").performScrollToNode(androidx.compose.ui.test.hasTestTag("import_text_button"))
        dismissActiveSnackbarIfAny()
        composeRule.onNodeWithTag("import_text_button").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 10000) {
            composeRule.onAllNodesWithTag("import_triage_section").fetchSemanticsNodes().isNotEmpty()
        }
        dismissActiveSnackbarIfAny()
        openAdmTab("adm_nav_channels")
        composeRule.waitUntil(timeoutMillis = 6000) {
            composeRule.onAllNodesWithTag("channels_lazy_list").fetchSemanticsNodes().isNotEmpty()
        }

        // 3. Tap channel -> verify video, playlist+subdivision selectors, Funciona/Não funciona, AND channel list below are ALL present together
        composeRule.onNodeWithText("Globo Live HD").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("player_video_viewport").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("player_video_viewport").assertIsDisplayed()
        composeRule.onNodeWithTag("target_playlist_selector_button").assertIsDisplayed()
        composeRule.onNodeWithTag("target_division_selector_button").assertIsDisplayed()
        composeRule.onNodeWithTag("curation_approve_button").assertIsDisplayed()
        composeRule.onNodeWithTag("curation_not_working_button").assertIsDisplayed()
        composeRule.onNodeWithTag("channels_lazy_list").assertIsDisplayed()

        // Pick subdivision "Esportes" inside the playlist and approve Globo Live HD
        composeRule.onNodeWithTag("target_division_selector_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("target_division_option_Esportes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curation_approve_button").performClick()
        composeRule.waitForIdle()

        // Next channel (Interestelar) is now loaded; switch subdivision to "Filmes" and approve!
        composeRule.onNodeWithTag("target_division_selector_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("target_division_option_Filmes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("curation_approve_button").performClick()
        composeRule.waitForIdle()

        // 4. Return to Watch Mode -> Verify Live tab uses IPTV TV Channel Guide and Movies tab uses Netflix Cinema Hero
        composeRule.onNodeWithTag("adm_back_to_watch_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("watch_tab_live").fetchSemanticsNodes().isNotEmpty()
        }

        // Open Live Channels -> IPTV Channel App Guide with numbered 001 row and Esportes category chip
        composeRule.onNodeWithTag("watch_tab_live").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("iptv_channels_guide_root").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("iptv_live_channel_guide_list").assertIsDisplayed()
        composeRule.onNodeWithTag("iptv_cat_Esportes").assertIsDisplayed()
        composeRule.onNodeWithText("001").assertIsDisplayed()

        // Open Movies -> Netflix Cinema Hero Billboard + poster shelves
        composeRule.onNodeWithTag("watch_tab_movies").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("netflix_hero_billboard").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("netflix_hero_billboard").assertIsDisplayed()
    }
}

